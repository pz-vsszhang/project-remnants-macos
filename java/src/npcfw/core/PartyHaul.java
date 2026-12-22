package npcfw.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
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

/** Session-only party haul. Never manufacture replacements or match cargo by type. */
final class PartyHaul {
    // ponytail: one active hauler in Alpha 1. Replace this slot with per-NPC jobs and reservations for co-op.
    static PartyHaul current;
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
        End(KahluaTable t) {
            x1 = coord(t,"x1"); x2 = coord(t,"x2");
            y1 = coord(t,"y1"); y2 = coord(t,"y2"); z = coord(t,"z");
            box = (ItemContainer)t.rawget("box");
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
                for (IsoWorldInventoryObject obj : sq.getWorldObjects())
                    if (ordinary(obj.getItem())) pending.add(new Load(obj.getItem()));
            }
        }
        return scanned < source.size() ? "scan" : pending.isEmpty() ? "empty" : "preview";
    }

    static boolean eligible(IsoNPC npc) {
        return npc != null && NPCManager.isActivePartyMember(npc) && !npc.isPossessed()
            && npc.isAlive() && !npc.isAsleep() && npc.getVehicle() == null;
    }

    static Object command(IsoNPC actor, String op, KahluaTable data) {
        PartyHaul job = current;
        if ("cancel".equals(op) && job != null && job.npc == actor) {
            if (job.total == 0) current = null;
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
                    current = job;
                    return info;
                }
                current = "scan".equals(state) ? job : null;
                return state;
            }
            if (!"begin".equals(op) || job.scanned != job.source.size()) return "invalid";
            if (job.pending.stream().noneMatch(v -> Boolean.TRUE.equals(data.rawget(v.group)))) return "empty";
            String response = PartyCommandCoordinator.beginHaul(actor);
            if ("accepted".equals(response)) {
                job.pending.removeIf(v -> !Boolean.TRUE.equals(data.rawget(v.group)));
                job.total = job.pending.size();
                actor.getTaskRunner().reset(actor);
            }
            return response;
        }
        if ("pause".equals(op)) return job.pause("paused");
        if ("change".equals(op)) {
            End b = new End(data);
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

    private KahluaTable info() {
        KahluaTable t = LuaManager.platform.newTable();
        if (total == 0) {
            for (Load v : pending) {
                Double n = (Double)t.rawget(v.group);
                t.rawset(v.group, n == null ? 1.0 : n+1);
                String key = v.group+"Weight";
                Double w = (Double)t.rawget(key);
                t.rawset(key, (w == null ? 0.0 : w) + v.item.getUnequippedWeight());
            }
        }
        t.rawset("state", paused != null ? paused : unloading ? "unload" : "load");
        t.rawset("paused", paused != null);
        t.rawset("total",(double)total);
        t.rawset("delivered",(double)delivered);
        t.rawset("cargo",(double)cargo.size());
        t.rawset("skipped",(double)skipped);
        t.rawset("trips",(double)trips);
        return t;
    }

    private void stop() {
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
        current = null;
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
        if (threat) { stop(); return false; }
        if (paused != null) return false;
        step(delta);
        if (result != null) { PartyCommandCoordinator.cancel(npc,false); return false; }
        return true;
    }
}
