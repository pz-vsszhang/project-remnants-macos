package npcfw.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import se.krka.kahlua.j2se.KahluaTableImpl;
import se.krka.kahlua.luaj.compiler.LuaCompiler;
import se.krka.kahlua.vm.KahluaTable;
import zombie.inventory.ItemContainer;

public final class PartyHaulRegression {
    private static PartyHaul.End area(double x, int y, int width, int height, int z, ItemContainer box) {
        KahluaTable t = new KahluaTableImpl(new HashMap<>());
        t.rawset("x1", x);
        t.rawset("x2", x+width-1);
        t.rawset("y1", (double)y);
        t.rawset("y2", (double)y+height-1);
        t.rawset("z", (double)z);
        if (box != null) t.rawset("box",box);
        return new PartyHaul.End(t);
    }

    private static void invalid(Runnable r) {
        try { r.run(); throw new AssertionError("accepted invalid endpoint"); }
        catch (IllegalArgumentException expected) {}
    }

    public static void main(String[] args) throws Exception {
        for (String file : args) {
            try (var in = Files.newInputStream(Path.of(file))) {
                if (LuaCompiler.loadis(in,file,null) == null) throw new AssertionError(file);
            }
        }
        assert !PartyHaul.moved(0,0,0,0);
        assert PartyHaul.moved(0.5F,0,0,0);
        assert PartyHaul.moved(0,0,-0.2F,0);
        assert PartyHaul.moved(0,0,0,-1);
        var crew = java.util.List.of(new java.util.ArrayDeque<Integer>(),new java.util.ArrayDeque<Integer>());
        PartyHaul.divide(new java.util.ArrayDeque<>(java.util.List.of(1,2,3)),crew,0);
        PartyHaul.divide(new java.util.ArrayDeque<>(java.util.List.of(4,5)),crew,3);
        assert java.util.List.copyOf(crew.get(0)).equals(java.util.List.of(1,3,5));
        assert java.util.List.copyOf(crew.get(1)).equals(java.util.List.of(2,4));
        var a = area(1,2,4,6,0,null);
        assert a.size() == 24;
        assert a.conflicts(area(4,7,1,1,0,null));
        assert !a.conflicts(area(5,7,1,1,0,null));
        assert !a.conflicts(area(1,2,1,1,1,null));
        assert area(1,1,64,64,0,null).size() == 4096;
        invalid(() -> area(1,1,65,64,0,null));
        invalid(() -> area(2,1,0,5,0,null));
        invalid(() -> area(2.5,1,1,1,0,null));
        invalid(() -> area(Double.NaN,1,1,1,0,null));
        assert PartyHaul.category("WEAPONS_MELEE").equals("weapon");
        assert PartyHaul.category("FOOD_DRINKS").equals("drink");
        assert PartyHaul.category("FOOD_FRESH").equals("food");
        assert PartyHaul.category("MATERIALS_GENERAL").equals("material");
        assert PartyHaul.category("GENERAL").equals("other");
        var box = new ItemContainer();
        var b = area(1,2,1,1,0,box);
        assert !b.conflicts(a) && !a.conflicts(b);
        assert b.conflicts(area(1,2,1,1,0,box));
        assert !b.conflicts(area(1,2,1,1,0,new ItemContainer()));
        invalid(() -> area(1,1,2,1,0,box));
        zombie.ZomboidFileSystem.instance.init();
        var bag = new zombie.inventory.types.InventoryContainer("Base","Bag","Bag","Bag");
        var groundBag = area(1,2,1,1,0,bag.getInventory());
        assert groundBag.conflicts(a) && a.conflicts(groundBag);
        var inventory = new ItemContainer();
        var personal = new zombie.inventory.types.InventoryContainer("Base","Bag","Bag","Bag");
        var cargo = new zombie.inventory.types.InventoryContainer("Base","Bag","Bag","Bag");
        bag.setID(1);
        personal.setID(2);
        cargo.setID(3);
        inventory.AddItem(bag);
        inventory.AddItem(personal);
        box.AddItem(cargo);
        var load = new PartyHaul.Load(cargo);
        var snapshot = PartyHaul.endpoint(a);
        var items = new KahluaTableImpl(new HashMap<>());
        items.rawset(1,PartyHaul.record(load));
        snapshot.rawset("carried",items);
        snapshot.rawset("cargo",1.0);
        snapshot.rawset("total",4.0);
        snapshot.rawset("delivered",2.0);
        snapshot.rawset("skipped",1.0);
        snapshot.rawset("trips",1.0);
        snapshot.rawset("source",PartyHaul.endpoint(a));
        snapshot.rawset("dest",PartyHaul.endpoint(area(7,7,1,1,0,null)));
        snapshot.rawset("state","saved");
        snapshot.rawset("paused",true);
        snapshot.rawset("todo",new KahluaTableImpl(new HashMap<>()));
        assert !PartyHaul.validProgress(snapshot);
        snapshot.rawset("corpses",new KahluaTableImpl(new HashMap<>()));
        var buffer = java.nio.ByteBuffer.allocate(8192);
        snapshot.save(buffer);
        buffer.flip();
        KahluaTable restored = new KahluaTableImpl(new HashMap<>());
        restored.load(buffer,200);
        var restoredArea = PartyHaul.resolve(null,restored);
        assert restoredArea.x1==1 && restoredArea.y1==2 && restoredArea.size()==24;
        assert PartyHaul.validProgress(restored);
        restored.rawset("total",5.0);
        assert !PartyHaul.validProgress(restored);
        var saved = (KahluaTable)((KahluaTable)restored.rawget("carried")).rawget(1);
        assert PartyHaul.matches(saved,cargo);
        assert !PartyHaul.matches(saved,personal);
        saved.rawset("count",99.0);
        assert !PartyHaul.matches(saved,cargo);
        assert load.at(b) && !load.inInventory(inventory);
        bag.getInventory().AddItem(cargo);
        assert !load.at(b) && load.inInventory(inventory);
        inventory.AddItem(cargo);
        assert load.inInventory(inventory) && !bag.getInventory().contains(cargo);
        box.AddItem(cargo);
        assert load.at(b) && !load.inInventory(inventory) && inventory.contains(personal);
        assert PartyHaul.ordinary(cargo);
        System.out.println("Party haul endpoints, filters and " + args.length + " Lua compilations passed");
    }
}
