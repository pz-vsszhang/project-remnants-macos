package npcfw.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.HashMap;
import se.krka.kahlua.j2se.KahluaTableImpl;
import zombie.iso.objects.IsoDeadBody;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehiclePart;
import npcfw.inventory.NPCContainerAccess;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWorldInventoryObject;

/** Party haul. Never manufacture replacements or match cargo by type. */
final class PartyHaul {
    static final IdentityHashMap<IsoNPC,PartyHaul> jobs = new IdentityHashMap<>();
    final ArrayDeque<IsoDeadBody> bodies = new ArrayDeque<>();
    private boolean dragging, interrupted;
    private ItemContainer draggedInventory;
    final IsoNPC npc;
    final End source;
    End dest;
    final ArrayDeque<Load> pending = new ArrayDeque<>(), cargo = new ArrayDeque<>();
    private final ArrayList<IsoGridSquare> floors = new ArrayList<>();
    private int scanned, delivered, skipped, trips, total;
    private boolean unloading, moved;
    private int retries;
    private NPCTask action;
    private IsoGridSquare floor;
    private String paused, result;

    private PartyHaul(IsoNPC npc, End source, End dest) {
        this.npc = npc;
        this.source = source;
        this.dest = dest;
    }

    static final class End {
        final int x1, y1, x2, y2, z;
        final ItemContainer box;
        final VehiclePart part;
        final BaseVehicle car;
        final float carX, carY, direction;
        End(KahluaTable t) { this(t,(ItemContainer)t.rawget("box")); }

        End(KahluaTable t, ItemContainer container) {
            x1 = coord(t,"x1"); x2 = coord(t,"x2");
            y1 = coord(t,"y1"); y2 = coord(t,"y2"); z = coord(t,"z");
            box = container;
            part = box == null ? null : box.getVehiclePart();
            car = part == null ? null : part.getVehicle();
            carX = car == null ? 0 : car.getX();
            carY = car == null ? 0 : car.getY();
            direction = car == null ? 0 : car.getAngleZ();
            if (x2 < x1 || y2 < y1 || (long)(x2-x1+1)*(y2-y1+1) > 4096
                    || box != null && size() != 1) throw new IllegalArgumentException();
        }

        private static int coord(KahluaTable t, String name) {
            double v = ((Number)t.rawget(name)).doubleValue();
            if (Math.abs(v)>1000000 || v != (int)v) throw new IllegalArgumentException();
            return (int)v;
        }

        int size() { return (x2-x1+1)*(y2-y1+1); }
        IsoGridSquare tile(IsoNPC npc, int i) {
            int width = x2-x1+1;
            return npc.getCell().getGridSquare(x1+i%width, y1+i/width, z);
        }

        boolean contains(IsoGridSquare sq) {
            return sq != null && z == sq.getZ() && sq.getX() >= x1 && sq.getX() <= x2
                && sq.getY() >= y1 && sq.getY() <= y2;
        }

        boolean conflicts(End other) {
            if (box != null && other.box != null) return box == other.box;
            // A fixed cupboard can share a tile with loose items. A ground bag is itself cargo.
            if (box != null && box.getContainingItem() == null || other.box != null && other.box.getContainingItem() == null) return false;
            return z == other.z && x1 <= other.x2 && other.x1 <= x2 && y1 <= other.y2 && other.y1 <= y2;
        }

        String problem(IsoNPC npc) {
            if (box == null) return null;
            IsoGridSquare sq = tile(npc, 0);
            if (car != null) {
                if (sq == null || car.isRemovedFromWorld() || part != car.getPartById("TruckBed")
                        || part.getItemContainer() != box || part.getArea() == null
                        || moved(car.getX()-carX,car.getY()-carY,car.getAngleZ()-direction,car.getCurrentSpeedKmHour())) return "moved";
                VehiclePart door = car.getPartById("TrunkDoor");
                if (door == null) door = car.getPartById("DoorRear");
                if (door == null) door = car.getPartById("TrunkDoorOpened");
                if (door != null && door.getInventoryItem() != null && door.getDoor() != null && !door.getDoor().isOpen())
                    return car.isTrunkLocked() || door.getDoor().isLocked() ? "locked" : "closed";
                if (car.isInArea(part.getArea(),npc) && !car.canAccessContainer(part.getIndex(),npc)) return "locked";
                return null;
            }
            if (sq == null || box.isCorpse() || box.getCharacter() != null || box.getVehiclePart() != null || box.isInCharacterInventory(npc)
                    || NPCContainerAccess.containerSquare(box) != sq) return "missing";
            InventoryItem bag = box.getContainingItem();
            if (bag != null) {
                if (bag.getWorldItem() == null || bag.getWorldItem().getSquare() != sq
                        || !sq.getWorldObjects().contains(bag.getWorldItem())) return "missing";
            } else {
                IsoObject parent = box.getParent();
                if (parent == null || !sq.getObjects().contains(parent) || parent.getContainerIndex(box)<0) return "missing";
                if (parent instanceof IsoThumpable && ((IsoThumpable)parent).isLockedToCharacter(npc)) return "locked";
            }
            return box.isLockedToCharacter(npc) ? "locked" : null;
        }
    }

    static boolean moved(float dx, float dy, float turn, float speed) {
        return dx*dx+dy*dy > 0.0625F || Math.abs(turn)>0.1F || Math.abs(speed)>0.1F;
    }

    static String category(String role) {
        if (role.startsWith("WEAPONS")) return "weapon";
        if (role.startsWith("AMMO")) return "ammo";
        if (role.equals("FOOD_DRINKS") || role.equals("FOOD_ALCOHOL") || role.startsWith("WATER")) return "drink";
        if (role.startsWith("FOOD")) return "food";
        if (role.startsWith("MEDICAL")) return "medical";
        if (role.startsWith("CLOTHING") || role.startsWith("GEAR")) return "clothing";
        if (role.startsWith("TOOLS") || role.startsWith("FARMING")) return "tool";
        if (role.startsWith("MATERIAL")) return "material";
        return "other";
    }

    static final class Load {
        final InventoryItem item;
        final int count;
        final String group;
        final IsoWorldInventoryObject world;
        Load(InventoryItem item) {
            this.item = item;
            count = item.getCount();
            world = item.getWorldItem();
            group = item.getScriptItem() == null ? "other" : category(SafehouseHaulerJob.classifyRole(item));
        }
        boolean at(End end) {
            if (item.getCount() != count) return false;
            if (end.box != null) return item.getContainer() == end.box && end.box.contains(item);
            return world != null && item.getWorldItem() == world && world.getItem() == item
                && end.contains(world.getSquare()) && world.getSquare().getWorldObjects().contains(world);
        }
        boolean inInventory(ItemContainer inventory) {
            return item.getCount() == count && item.getContainer() != null
                && inventory.getItemWithIDRecursiv(item.getID()) == item;
        }
        boolean held(IsoNPC npc) {
            return inInventory(npc.getInventory()) && !NPCItemTransferExecutor.isProtectedEquippedItem(npc,item);
        }
    }

    static boolean ordinary(InventoryItem item) {
        return item != null && !item.getType().startsWith("Corpse") && !"Animal".equals(item.getType());
    }

    private String scan() {
        int limit = Math.min(source.size(), scanned + 64);
        while (scanned < limit) {
            IsoGridSquare sq = source.tile(npc, scanned++);
            if (sq == null) return "missing";
            if (source.box != null) {
                for (InventoryItem it : source.box.getItems())
                    if (ordinary(it) && source.box.isRemoveItemAllowed(it)) pending.add(new Load(it));
            } else {
                for (IsoDeadBody body : sq.getDeadBodys())
                    if (SafehouseHaulerJob.isHaulableCorpse(body)) bodies.add(body);
                for (IsoWorldInventoryObject obj : sq.getWorldObjects())
                    if (ordinary(obj.getItem())) pending.add(new Load(obj.getItem()));
            }
        }
        return scanned < source.size() ? "scan" : pending.isEmpty() && bodies.isEmpty() ? "empty" : "preview";
    }

    static boolean eligible(IsoNPC npc) {
        return npc != null && NPCManager.isActivePartyMember(npc) && !npc.isPossessed()
            && npc.isAlive() && !npc.isAsleep() && npc.getVehicle() == null;
    }

    static final String SAVE = "ProjectRemnantsMacOS.Haul.v1";

    private static KahluaTable table() {
        return new KahluaTableImpl(new HashMap<>());
    }

    // Store only world references and progress, never duplicate inventory or queued actions.
    static KahluaTable endpoint(End e) {
        KahluaTable t = table();
        t.rawset("x1",(double)e.x1); t.rawset("y1",(double)e.y1);
        t.rawset("x2",(double)e.x2); t.rawset("y2",(double)e.y2);
        t.rawset("z",(double)e.z);
        if (e.box == null) t.rawset("kind","floor");
        else if (e.car != null) {
            t.rawset("kind","truck");
            t.rawset("id",(double)e.car.getSqlId());
            t.rawset("x",(double)e.carX); t.rawset("y",(double)e.carY);
            t.rawset("angle",(double)e.direction);
        } else if (e.box.getContainingItem() != null) {
            t.rawset("kind","bag");
            t.rawset("id",(double)e.box.getContainingItem().getID());
        } else {
            IsoObject o = e.box.getParent();
            t.rawset("kind","fixed");
            t.rawset("index",o == null ? -1.0 : (double)o.getObjectIndex());
            t.rawset("slot",o == null ? -1.0 : (double)o.getContainerIndex(e.box));
            t.rawset("sprite",o == null ? "" : String.valueOf(o.getSpriteName()));
            t.rawset("type",e.box.getType());
        }
        return t;
    }

    private static int number(KahluaTable t, String key) {
        double n = ((Number)t.rawget(key)).doubleValue();
        if (n != (int)n) throw new IllegalArgumentException();
        return (int)n;
    }

    static End resolve(IsoNPC actor, KahluaTable t) {
        End bounds = new End(t,null);
        if ("floor".equals(t.rawget("kind"))) return bounds;
        IsoGridSquare sq = bounds.tile(actor,0);
        if (sq == null) return null;
        ItemContainer container = null;
        if ("truck".equals(t.rawget("kind"))) {
            BaseVehicle car = sq.getVehicleContainer();
            if (car == null || car.getSqlId()<0 || car.getSqlId()!=number(t,"id")
                    || moved(car.getX()-((Double)t.rawget("x")).floatValue(),
                        car.getY()-((Double)t.rawget("y")).floatValue(),
                        car.getAngleZ()-((Double)t.rawget("angle")).floatValue(),0)) return null;
            VehiclePart part = car.getPartById("TruckBed");
            if (part != null) container = part.getItemContainer();
        } else if ("bag".equals(t.rawget("kind"))) {
            for (IsoWorldInventoryObject w : sq.getWorldObjects()) {
                InventoryItem item = w.getItem();
                if (item instanceof zombie.inventory.types.InventoryContainer && item.getID()==number(t,"id"))
                    container = ((zombie.inventory.types.InventoryContainer)item).getInventory();
            }
        } else if ("fixed".equals(t.rawget("kind"))) {
            int i = number(t,"index"), slot = number(t,"slot");
            if (i<0 || i>=sq.getObjects().size()) return null;
            IsoObject o = sq.getObjects().get(i);
            if (slot<0 || slot>=o.getContainerCount() || !String.valueOf(o.getSpriteName()).equals(t.rawget("sprite"))) return null;
            container = o.getContainerByIndex(slot);
            if (container == null || !container.getType().equals(t.rawget("type"))) return null;
        }
        return container == null ? null : new End(t,container);
    }

    static KahluaTable record(Load v) {
        KahluaTable t = table();
        t.rawset("id",(double)v.item.getID());
        t.rawset("type",v.item.getFullType());
        t.rawset("count",(double)v.count);
        return t;
    }

    static boolean matches(KahluaTable t, InventoryItem item) {
        return item != null && item.getID()==number(t,"id") && item.getCount()==number(t,"count")
            && item.getFullType().equals(t.rawget("type"));
    }

    boolean started() { return total > 0; }

    KahluaTable checkpoint() {
        KahluaTable t = info();
        t.rawset("paused",true);
        t.rawset("state","saved");
        KahluaTable todo = table(), carried = table(), corpses = table();
        int i=0;
        for (Load v : pending) todo.rawset(++i,record(v));
        i=0;
        for (Load v : cargo) carried.rawset(++i,record(v));
        i=0;
        for (IsoDeadBody body : bodies) {
            if (i==0 && draggedInventory != null && draggedInventory.getParent() instanceof IsoDeadBody)
                body = (IsoDeadBody)draggedInventory.getParent();
            KahluaTable entry = table();
            entry.rawset("id",Long.toString(body.getObjectIDAsLong()));
            entry.rawset("time",(double)body.getDeathTime());
            entry.rawset("x",(double)Math.floor(body.getX()));
            entry.rawset("y",(double)Math.floor(body.getY()));
            entry.rawset("z",(double)Math.floor(body.getZ()));
            corpses.rawset(++i,entry);
        }
        t.rawset("todo",todo); t.rawset("carried",carried); t.rawset("corpses",corpses);
        return t;
    }

    static boolean validProgress(KahluaTable t) {
        try {
            int total = number(t,"total"), done = number(t,"delivered"), skipped = number(t,"skipped");
            int cargo = ((KahluaTable)t.rawget("carried")).len();
            return total>0 && done>=0 && skipped>=0 && number(t,"trips")>=0 && cargo==number(t,"cargo")
                && total==(long)done+skipped+cargo+((KahluaTable)t.rawget("todo")).len()
                    +((KahluaTable)t.rawget("corpses")).len()
                && "saved".equals(t.rawget("state")) && Boolean.TRUE.equals(t.rawget("paused"))
                && t.rawget("source") instanceof KahluaTable && t.rawget("dest") instanceof KahluaTable;
        } catch (RuntimeException badRecord) {
            return false;
        }
    }

    private static String restore(IsoNPC actor, KahluaTable t) {
        End src = resolve(actor,(KahluaTable)t.rawget("source"));
        End dst = resolve(actor,(KahluaTable)t.rawget("dest"));
        if (src == null || dst == null || src.conflicts(dst)) return "missing";
        String problem = src.problem(actor);
        if (problem == null) problem = dst.problem(actor);
        if (problem != null) return problem;
        PartyHaul job = new PartyHaul(actor,src,dst);
        job.total=number(t,"total"); job.delivered=number(t,"delivered");
        job.skipped=number(t,"skipped"); job.trips=number(t,"trips");
        KahluaTable carried=(KahluaTable)t.rawget("carried"), todo=(KahluaTable)t.rawget("todo"),
            corpses=(KahluaTable)t.rawget("corpses");
        if (dst.box!=null && corpses.len()>0) return "bodyFloor";
        HashSet<Integer> ids = new HashSet<>();
        for (int i=1;i<=carried.len();i++) {
            KahluaTable row = (KahluaTable)carried.rawget(i);
            InventoryItem item = actor.getInventory().getItemWithIDRecursiv(number(row,"id"));
            if (!matches(row,item) || !ids.add(item.getID())) return "changed";
            Load load = new Load(item);
            if (!load.held(actor)) return "changed";
            job.cargo.add(load);
        }
        if (todo.len()>0) {
            if (src.box!=null && !SafehouseStorageAccess.allowsTaking(SafehouseManager.getInstance().getBaseForNPC(actor),src.box))
                return "locked";
            HashMap<Integer,InventoryItem> found = new HashMap<>();
            if (src.box!=null) {
                for (InventoryItem it : src.box.getItems()) found.put(it.getID(),it);
            } else for (int i=0;i<src.size();i++) {
                IsoGridSquare sq=src.tile(actor,i);
                if (sq==null) return "missing";
                for (IsoWorldInventoryObject w : sq.getWorldObjects())
                    if (w.getItem()!=null) found.put(w.getItem().getID(),w.getItem());
            }
            for (int i=1;i<=todo.len();i++) {
                KahluaTable row=(KahluaTable)todo.rawget(i);
                InventoryItem it=found.get(number(row,"id"));
                if (!matches(row,it) || !ids.add(it.getID())) return "changed";
                job.pending.add(new Load(it));
            }
        }
        for (int i=1;i<=corpses.len();i++) {
            KahluaTable row=(KahluaTable)corpses.rawget(i);
            IsoGridSquare sq=actor.getCell().getGridSquare(number(row,"x"),number(row,"y"),number(row,"z"));
            if (sq==null) return "missing";
            IsoDeadBody match=null;
            for (IsoDeadBody body : sq.getDeadBodys())
                if (Long.toString(body.getObjectIDAsLong()).equals(row.rawget("id"))
                        && Double.valueOf(body.getDeathTime()).equals(row.rawget("time"))) match=body;
            if (match==null || !SafehouseHaulerJob.isHaulableCorpse(match)) return "changed";
            if (!src.contains(sq)) {
                if (i!=1 || match.getContainer()==null) return "changed";
                job.draggedInventory=match.getContainer();
            }
            job.bodies.add(match);
        }
        for (PartyHaul other : jobs.values()) if (other.total>0) {
            for (Load load : other.pending) if (ids.contains(load.item.getID())) return "busy";
            for (IsoDeadBody body : other.bodies) if (job.bodies.contains(body)) return "busy";
        }
        String reply=PartyCommandCoordinator.beginHaul(actor);
        if ("accepted".equals(reply)) {
            job.unloading=!job.cargo.isEmpty();
            jobs.put(actor,job);
            actor.getModData().rawset(SAVE,null);
            actor.getTaskRunner().reset(actor);
        }
        return reply;
    }

    static Object command(IsoNPC actor, String op, KahluaTable data) {
        PartyHaul job = jobs.get(actor);
        Object saved = actor.getModData().rawget(SAVE);
        if (job == null && saved instanceof KahluaTable) {
            if ("cancel".equals(op)) {
                actor.getModData().rawset(SAVE,null);
                return "cancelled";
            }
            if (!validProgress((KahluaTable)saved)) return "changed";
            if ("status".equals(op)) return saved;
            if ("resume".equals(op) && eligible(actor)) return restore(actor,(KahluaTable)saved);
            return "busy";
        }
        if ("cancel".equals(op) && job != null && job.npc == actor) {
            if (job.total == 0) jobs.remove(actor);
            else PartyCommandCoordinator.cancel(actor,false);
            return "cancelled";
        }
        if (!eligible(actor)) return "invalid";
        if ("validate".equals(op)) {
            String problem = new End(data).problem(actor);
            return problem == null ? "accepted" : problem;
        }
        if ("preview".equals(op)) {
            if (job != null) return "busy";
            End a = new End((KahluaTable)data.rawget("source"));
            End b = new End((KahluaTable)data.rawget("dest"));
            if (a.conflicts(b)) return "overlap";
            String problem = a.problem(actor);
            if (problem == null && a.box != null && !SafehouseStorageAccess.allowsTaking(
                    SafehouseManager.getInstance().getBaseForNPC(actor),a.box)) return "locked";
            if (problem == null) problem = b.problem(actor);
            if (problem != null) return problem;
            job = new PartyHaul(actor,a,b);
        }
        if (job == null || job.npc != actor) return "invalid";
        if ("status".equals(op)) return job.info();
        if (job.total == 0) {
            if ("preview".equals(op) || "scan".equals(op)) {
                String state = job.scan();
                if ("preview".equals(state)) {
                    KahluaTable info = job.info();
                    jobs.put(actor,job);
                    return info;
                }
                if ("scan".equals(state)) jobs.put(actor,job); else jobs.remove(actor);
                return state;
            }
            if (!"begin".equals(op) || job.scanned != job.source.size()) return "invalid";
            return job.begin(data);
        }
        if ("pause".equals(op)) return job.pause("paused");
        if ("change".equals(op)) {
            End b = new End(data);
            if (b.box != null && !job.bodies.isEmpty()) return "bodyFloor";
            if (job.source.conflicts(b)) return "overlap";
            String problem = b.problem(actor);
            if (problem != null) return problem;
            job.pause("paused");
            job.dest = b;
            job.floors.clear();
            job.floor = null;
            job.unloading = !job.cargo.isEmpty();
        } else if (!"resume".equals(op)) return "invalid";
        job.paused = null;
        return "accepted";
    }

    static <T> void divide(ArrayDeque<T> queue, java.util.List<ArrayDeque<T>> targets, int offset) {
        for (T item : queue) targets.get(offset++ % targets.size()).add(item);
    }

    private String begin(KahluaTable data) {
        String problem = source.problem(npc);
        if (problem == null) problem = dest.problem(npc);
        if (problem != null) return problem;
        if (dest.box != null && Boolean.TRUE.equals(data.rawget("body"))) return "bodyFloor";
        IdentityHashMap<Object,Boolean> taken = new IdentityHashMap<>();
        for (PartyHaul other : jobs.values()) {
            if (other.total == 0) continue;
            for (Load v : other.pending) taken.put(v.item,true);
            for (IsoDeadBody body : other.bodies) taken.put(body,true);
            if (other.draggedInventory != null) taken.put(other.draggedInventory.getParent(),true);
        }
        ArrayDeque<Load> selected = new ArrayDeque<>();
        for (Load v : pending)
            if (Boolean.TRUE.equals(data.rawget(v.group)) && !taken.containsKey(v.item)) selected.add(v);
        ArrayDeque<IsoDeadBody> selectedBodies = new ArrayDeque<>();
        if (Boolean.TRUE.equals(data.rawget("body")))
            for (IsoDeadBody body : bodies) if (!taken.containsKey(body)) selectedBodies.add(body);
        int count = selected.size()+selectedBodies.size();
        if (count == 0) return "empty";
        String response = PartyCommandCoordinator.beginHaul(npc);
        if (!"accepted".equals(response)) return response;
        pending.clear();
        bodies.clear();
        ArrayList<PartyHaul> crew = new ArrayList<>();
        crew.add(this);
        if (data.rawget("crew") instanceof KahluaTable) {
            KahluaTable members = (KahluaTable)data.rawget("crew");
            for (int i=1;i<=members.len() && crew.size()<count;i++) {
                Object member = members.rawget(i);
                if (!(member instanceof IsoNPC) || jobs.containsKey(member)) continue;
                IsoNPC helper = (IsoNPC)member;
                if (!eligible(helper) || helper.getModData().rawget(SAVE)!=null || !"accepted".equals(PartyCommandCoordinator.beginHaul(helper))) continue;
                PartyHaul job = new PartyHaul(helper,source,dest);
                jobs.put(helper,job);
                crew.add(job);
            }
        }
        ArrayList<ArrayDeque<Load>> items = new ArrayList<>();
        ArrayList<ArrayDeque<IsoDeadBody>> corpses = new ArrayList<>();
        for (PartyHaul job : crew) { items.add(job.pending); corpses.add(job.bodies); }
        // ponytail: split once by item count. Dynamic work stealing can follow if unequal loads matter.
        divide(selectedBodies,corpses,selected.size());
        divide(selected,items,0);
        for (PartyHaul job : crew) {
            job.total = job.pending.size()+job.bodies.size();
            job.npc.getTaskRunner().reset(job.npc);
        }
        return response;
    }

    private KahluaTable info() {
        KahluaTable t = LuaManager.platform.newTable();
        if (total == 0) {
            t.rawset("body",(double)bodies.size());
            for (Load v : pending) {
                Double n = (Double)t.rawget(v.group);
                t.rawset(v.group, n == null ? 1.0 : n+1);
                String key = v.group+"Weight";
                Double w = (Double)t.rawget(key);
                t.rawset(key, (w == null ? 0.0 : w) + v.item.getUnequippedWeight());
            }
        }
        if (total>0) {
            t.rawset("source",endpoint(source));
            t.rawset("dest",endpoint(dest));
        }
        t.rawset("state", paused != null ? paused : interrupted ? "combat" : dragging ? "body" : unloading ? "unload" : "load");
        t.rawset("paused", paused != null);
        t.rawset("total",(double)total);
        t.rawset("delivered",(double)delivered);
        t.rawset("cargo",(double)cargo.size());
        t.rawset("skipped",(double)skipped);
        t.rawset("trips",(double)trips);
        return t;
    }

    private void stop() {
        if (dragging) {
            if (npc.isDraggingCorpse()) draggedInventory = SafehouseHaulerJob.partyBodyInventory(npc);
            SafehouseHaulerJob.stopPartyBody(npc);
            deadline = System.currentTimeMillis() + 5000;
            dragging = false;
        }
        if (action != null) {
            npc.getTaskRunner().reset(npc);
            npcfw.vehicle.VehicleAccess.cancelPath(npc);
            action = null;
        }
        moved = false;
    }

    private String pause(String reason) {
        stop();
        retries = 0;
        paused = reason;
        npc.Say(NPCTranslation.text("IGUI_Haul_"+reason,reason));
        return reason;
    }

    void close() {
        stop();
        jobs.remove(npc);
        npc.getModData().rawset(SAVE,null);
        if (npc.isAlive()) {
            String key = result == null ? "cancelled" : result;
            npc.Say(NPCTranslation.text("IGUI_Haul_"+key,key) + " " + delivered + "/" + total
                + (cargo.isEmpty() ? "" : " · " + NPCTranslation.text("IGUI_Haul_cargo","Carried") + " " + cargo.size()));
        }
    }

    private long deadline;
    private void queue(NPCTask task) {
        action = task;
        task.setExtra("source","party-haul");
        deadline = System.currentTimeMillis() + 60000;
        npc.getTaskRunner().addTask(npc, task);
    }

    // An NPC can drift across a tile boundary between approach and transfer.
    private void retryApproach() {
        moved = false;
        if (++retries > 2) pause("blocked");
    }

    private void walk(NPCMoveTargets.Point p) {
        if (p == null || moved) { retryApproach(); return; }
        moved = true;
        queue(NPCMoveTargets.moveToPreciseInteractionPoint(p,"party-haul"));
    }

    private boolean fits(IsoGridSquare sq, InventoryItem item) {
        return sq != null && sq.TreatAsSolidFloor() && !sq.isSolid() && !sq.isSolidTrans()
            && sq.getVehicleContainer() == null && ItemContainer.floatingPointCorrection(sq.getTotalWeightOfItemsOnFloor())
                + item.getUnequippedWeight() <= 50F;
    }

    private IsoGridSquare dropTile(InventoryItem item) {
        if (floors.isEmpty()) {
            for (int i=0; i<dest.size(); i++) {
                IsoGridSquare sq = dest.tile(npc,i);
                if (sq != null) floors.add(sq);
            }
            floors.sort(Comparator.comparingDouble(sq -> NPCMoveTargets.distanceSq(
                npc.getX(),npc.getY(),sq.getX()+0.5F,sq.getY()+0.5F)));
        }
        for (IsoGridSquare sq : floors) {
            if (npc.getCell().getGridSquare(sq.getX(),sq.getY(),sq.getZ()) == sq && fits(sq,item)) return sq;
        }
        return null;
    }

    private boolean received(Load load) {
        if (load.item.getCount() != load.count) return false;
        if (dest.box != null) return load.item.getContainer() == dest.box && dest.box.contains(load.item);
        IsoWorldInventoryObject w = load.item.getWorldItem();
        return w != null && w.getItem() == load.item && w.getSquare() == floor;
    }

    private void transfer(Load load) {
        InventoryItem item = load.item;
        End end = unloading ? dest : source;
        if (end.box != null && !NPCContainerAccess.canReachContainer(npc,end.box)) {
            walk(NPCContainerAccess.bestContainerInteractionPoint(npc,end.box));
            return;
        }
        if (unloading) {
            if (end.box == null) {
                floor = dropTile(item);
                if (floor == null) { pause("full"); return; }
                if (!NPCMoveTargets.canInteractFrom(npc.getCurrentSquare(),floor)) {
                    walk(NPCMoveTargets.resolveInteractionPoint(npc,floor.getX(),floor.getY(),floor.getZ(),true));
                    return;
                }
                queue(NPCItemTransferExecutor.placeOnFloor(item,floor,0.5F,0.5F,0F,0F));
            } else {
                if (!end.box.isItemAllowed(item) || !end.box.hasRoomFor(npc,item)) { pause("full"); return; }
                queue(NPCItemTransferExecutor.storeInContainer(item,end.box));
            }
            action.setExtra("haul.cargo",item);
        } else {
            if (end.box == null && !NPCContainerAccess.canReachWorldItem(npc,load.world)) {
                walk(NPCContainerAccess.bestWorldItemInteractionPoint(npc,load.world));
                return;
            }
            queue(end.box == null ? NPCItemTransferExecutor.pickupWorld(load.world,item)
                : NPCItemTransferExecutor.takeFromContainer(item,end.box));
            action.setExtra("loot.pack",true);
        }
    }

    private void skip() {
        pending.removeFirst();
        skipped++;
        retries = 0;
        moved = false;
    }

    private void step(float delta) {
        if (pending.isEmpty() && cargo.isEmpty()) {
            if (!bodies.isEmpty()) {
                IsoDeadBody body = bodies.getFirst();
                if (!dragging) {
                    // Releasing a drag may replace the world body. Only its original inventory can identify it.
                    if (draggedInventory != null) {
                        if (!(draggedInventory.getParent() instanceof IsoDeadBody)
                                || !SafehouseHaulerJob.isHaulableCorpse((IsoDeadBody)draggedInventory.getParent())) {
                            if (System.currentTimeMillis() > deadline) pause("changed");
                            return;
                        }
                        body = (IsoDeadBody)draggedInventory.getParent();
                        bodies.removeFirst();
                        bodies.addFirst(body);
                    }
                    if (!SafehouseHaulerJob.isHaulableCorpse(body)
                            || (!source.contains(body.getSquare()) && (draggedInventory == null || body.getContainer() != draggedInventory))) {
                        draggedInventory = null;
                        bodies.removeFirst(); skipped++; return;
                    }
                    floor = null;
                    for (int i=0;i<dest.size();i++) {
                        IsoGridSquare sq = dest.tile(npc,i);
                        if (sq != null && sq.getVehicleContainer()==null && npcfw.nav.NavGrid.isWalkable(sq)) { floor=sq; break; }
                    }
                    if (floor == null) { pause("blocked"); return; }
                }
                String state = SafehouseHaulerJob.haulBody(npc,body,floor,delta);
                dragging = "running".equals(state);
                if (dragging && npc.isDraggingCorpse() && draggedInventory == null) draggedInventory = SafehouseHaulerJob.partyBodyInventory(npc);
                if ("done".equals(state)) { draggedInventory = null; bodies.removeFirst(); delivered++; trips++; }
                else if (!dragging) pause(state);
                return;
            }
            result = skipped == 0 ? "done" : "partial";
            return;
        }
        if (pending.isEmpty()) unloading = true;
        String problem = dest.problem(npc);
        if (problem == null && !unloading) problem = source.problem(npc);
        if (problem != null) { pause(problem); return; }
        Load load = (unloading ? cargo : pending).getFirst();
        if (unloading && !load.held(npc)) { pause("changed"); return; }
        if (!unloading && !load.at(source)) { stop(); skip(); return; }
        // A teammate can occupy the precise path target. Stop as soon as the native
        // transfer is legal from the current square, without reaching its centre.
        if (action != null && !NPCItemTransferExecutor.isTransferTask(action)) {
            End target = unloading ? dest : source;
            boolean reachable = target.box != null ? NPCContainerAccess.canReachContainer(npc,target.box)
                : unloading ? NPCMoveTargets.canInteractFrom(npc.getCurrentSquare(),floor)
                : NPCContainerAccess.canReachWorldItem(npc,load.world);
            if (reachable) stop();
        }
        if (action == null) {
            if (!unloading) {
                if (dest.box != null && !dest.box.isItemAllowed(load.item)) { skip(); return; }
                if (!new LootPacking(npc).reserve(load.item)) {
                    if (cargo.isEmpty()) skip();
                    else { unloading = true; moved = false; }
                    return;
                }
                if (dest.box != null && !dest.box.hasRoomFor(npc,load.item)) {
                    if (cargo.isEmpty()) pause("full");
                    else unloading = true;
                    return;
                }
            }
            transfer(load);
            return;
        }
        if (System.currentTimeMillis() > deadline) { pause("blocked"); return; }
        npc.getTaskRunner().tick(npc,delta);
        if (action.isActive()) return;
        boolean ok = action.status == NPCTask.Status.COMPLETED;
        boolean transferring = NPCItemTransferExecutor.isTransferTask(action);
        npc.getTaskRunner().reset(npc);
        action = null;
        if (!transferring) {
            if (!ok) retryApproach();
            return;
        }
        moved = false;
        // Verify the actual instance after the native action, including a late failure.
        if (unloading && received(load)) {
            retries = 0;
            delivered++;
            cargo.removeFirst();
            if (cargo.isEmpty()) { trips++; unloading = false; }
        } else if (!unloading && load.held(npc)) {
            retries = 0;
            cargo.add(pending.removeFirst());
            if (npc.getInventoryWeight() > LootPacking.limit(npc)) pause("changed");
        } else {
            if (unloading ? load.held(npc) : load.at(source)) retryApproach();
            else pause("changed");
        }
    }

    boolean tick(float delta, boolean threat) {
        if (!eligible(npc)) { PartyCommandCoordinator.cancel(npc,false); return false; }
        if (threat) { stop(); interrupted=true; return false; }
        if (paused != null) return false;
        if (interrupted) {
            if (!npc.getCharacterActions().isEmpty()) return false;
            npc.getTaskRunner().reset(npc);
            interrupted=false;
        }
        step(delta);
        if (result != null) { PartyCommandCoordinator.cancel(npc,false); return false; }
        return true;
    }
}
