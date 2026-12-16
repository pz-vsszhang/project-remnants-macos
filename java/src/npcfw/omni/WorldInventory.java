package npcfw.omni;

import java.io.IOException;
import java.nio.BufferOverflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import npcfw.core.IsoNPC;
import npcfw.data.NPCData;
import org.json.JSONObject;
import zombie.characters.CharacterStat;
import zombie.characters.Stats;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoWorld;

public final class WorldInventory {
   private static final Map<String, WorldInventory.Pod> cache = new HashMap<>();

   public static byte[] encode(WorldInventory.Encoder var0) throws IOException {
      for (short var1 = 4096; var1 <= 33554432; var1 *= 2) {
         ByteBuffer var2 = ByteBuffer.allocate(var1);

         try {
            var0.write(var2);
            return Arrays.copyOf(var2.array(), var2.position());
         } catch (BufferOverflowException var4) {
         }
      }

      throw new IOException("Inventory snapshot exceeds 32 MiB");
   }

   public static ItemContainer decode(byte[] var0, int var1) throws IOException {
      ItemContainer var2 = new ItemContainer();
      if (var0 != null) {
         var2.load(ByteBuffer.wrap(var0), var1 > 0 ? var1 : IsoWorld.getWorldVersion());
      }

      return var2;
   }

   public static byte[] encode(ItemContainer var0) throws IOException {
      return encode(var1 -> var0.save(var1));
   }

   public static ItemContainer get(WorldState.Actor var0) throws IOException {
      WorldInventory.Pod var1 = cache.get(var0.npc.npcId);
      if (var1 != null && var1.snapshot == var0.npc.inventoryData) {
         return var1.container;
      } else {
         var1 = new WorldInventory.Pod();
         var1.container = new ItemContainer();
         if (var0.npc.inventoryData != null) {
            var1.order = var1.container
               .load(ByteBuffer.wrap(var0.npc.inventoryData), var0.npc.characterWorldVersion > 0 ? var0.npc.characterWorldVersion : IsoWorld.getWorldVersion());
         } else {
            var1.order = new ArrayList<>();
            LinkedHashMap<String, Integer> var2 = new LinkedHashMap();

            for (Object var4 : var0.loadout) {
               JSONObject var5 = (JSONObject)var4;

               for (int var6 = 0; var6 < var5.optInt("count", 1); var6++) {
                  InventoryItem var7 = InventoryItemFactory.CreateItem(var5.getString("type"));
                  if (var7 == null) {
                     throw new IOException("Unavailable roster item " + var5.getString("type"));
                  }

                  var1.container.AddItem(var7);
                  var1.order.add(var7);
                  String var8 = var5.optString("equip", "AUTO");
                  int var9 = var1.order.size() - 1;
                  if ((var8.equals("WEAR") || var8.equals("AUTO")) && var7.getBodyLocation() != null) {
                     var2.put(var7.getBodyLocation().toString(), var9);
                  }

                  if (var8.equals("PRIMARY") || var8.equals("AUTO") && var7 instanceof HandWeapon && var0.npc.primaryItemIndex < 0) {
                     var0.npc.primaryItemIndex = var9;
                  }

                  if (var8.equals("SECONDARY")) {
                     var0.npc.secondaryItemIndex = var9;
                  }

                  if (var0.npc.primaryItemIndex == var9 && var7 instanceof HandWeapon && ((HandWeapon)var7).isTwoHandWeapon()) {
                     var0.npc.secondaryItemIndex = var9;
                  }
               }
            }

            var0.npc.wornLocations = var2.keySet().toArray(new String[0]);
            var0.npc.wornItemIndexes = var2.values().stream().mapToInt(Integer::intValue).toArray();
            var0.initialized = true;
         }

         var1.snapshot = var0.npc.inventoryData;
         cache.put(var0.npc.npcId, var1);
         if (var0.npc.inventoryData == null) {
            store(var0);
         }

         return var1.container;
      }
   }

   public static void store(WorldState.Actor var0) throws IOException {
      WorldInventory.Pod var1 = cache.get(var0.npc.npcId);
      if (var1 == null) {
         get(var0);
         var1 = cache.get(var0.npc.npcId);
      }

      NPCData var2 = var0.npc;
      ArrayList var3 = var1.order;
      InventoryItem var4 = at(var3, var2.primaryItemIndex);
      InventoryItem var5 = at(var3, var2.secondaryItemIndex);
      ArrayList var6 = new ArrayList();
      if (var2.wornItemIndexes != null) {
         for (int var10 : var2.wornItemIndexes) {
            var6.add(at(var3, var10));
         }
      }

      ItemContainer var11 = var1.container;
      ArrayList[] var12 = new ArrayList[1];
      byte[] var13 = encode(var2x -> var12[0] = var11.save(var2x));
      var1.order = var12[0];
      var2.primaryItemIndex = var1.order.indexOf(var4);
      var2.secondaryItemIndex = var1.order.indexOf(var5);

      for (int var14 = 0; var14 < var6.size(); var14++) {
         var2.wornItemIndexes[var14] = var1.order.indexOf(var6.get(var14));
      }

      var2.inventoryData = var13;
      var2.characterWorldVersion = IsoWorld.getWorldVersion();
      var1.snapshot = var13;
      equipment(var0, var1.container);
   }

   private static InventoryItem at(List<InventoryItem> var0, int var1) {
      return var1 >= 0 && var1 < var0.size() ? (InventoryItem)var0.get(var1) : null;
   }

   public static List<InventoryItem> items(ItemContainer var0) {
      ArrayList var1 = new ArrayList();
      collect(var0, var1, 0);
      return var1;
   }

   private static void collect(ItemContainer var0, List<InventoryItem> var1, int var2) {
      if (var2 > 16) {
         throw new IllegalStateException("Nested inventory depth exceeded");
      } else {
         for (InventoryItem var4 : var0.getItems()) {
            var1.add(var4);
            if (var4 instanceof InventoryContainer) {
               collect(((InventoryContainer)var4).getInventory(), var1, var2 + 1);
            }
         }
      }
   }

   public static boolean useful(InventoryItem var0) {
      return var0 instanceof Food
         || var0 instanceof HandWeapon
         || var0 instanceof Clothing
         || var0.getFluidContainerFromSelfOrWorldItem() != null
         || var0.getCategory().equals("Ammo")
         || var0 instanceof InventoryContainer
         || var0.getType().contains("Bandage");
   }

   public static void needs(WorldState.Actor var0, double var1, float var3, float var4, float var5) throws IOException {
      if (!(var1 <= 0.0)) {
         var0.hunger = unit(var0.hunger + (float)var1 * 0.025F * var3);
         var0.thirst = unit(var0.thirst + (float)var1 * 0.055F * var4);
         var0.fatigue = unit(var0.fatigue + (float)var1 * (var0.activity == WorldState.Activity.REST ? -0.15F : 0.035F * var5));
         if (!(var0.hunger < 0.25F) || !(var0.thirst < 0.2F)) {
            ItemContainer var6 = get(var0);
            boolean var7 = false;

            for (InventoryItem var9 : items(var6)) {
               if (var0.hunger > 0.25F && var9 instanceof Food) {
                  Food var10 = (Food)var9;
                  var10.updateAge();
                  if (!var10.isRotten()
                     && !var10.isPoison()
                     && !var10.isTainted()
                     && (!var10.isbDangerousUncooked() || !var10.isUncooked())
                     && var10.getHungerChange() < 0.0F) {
                     var0.hunger = unit(var0.hunger + var10.getHungerChange());
                     var0.thirst = unit(var0.thirst + var10.getThirstChange());
                     var9.Use(true);
                     var7 = true;
                  }
               }

               FluidContainer var12 = var9.getFluidContainerFromSelfOrWorldItem();
               if (var0.thirst > 0.2F && var12 != null && var12.isPrimaryFluidType("Water") && !var12.isTainted() && !var12.isPoisonous()) {
                  float var11 = Math.min(var12.getAmount(), var0.thirst * 0.25F);
                  if (var11 > 0.0F) {
                     var12.removeFluid(var11);
                     var0.thirst = unit(var0.thirst - var11 * 4.0F);
                     var7 = true;
                  }
               }
            }

            if (var7) {
               store(var0);
            }
         }
      }
   }

   public static void capture(WorldState.Actor var0, IsoNPC var1) {
      var0.hunger = var1.getStats().get(CharacterStat.HUNGER);
      var0.thirst = var1.getStats().get(CharacterStat.THIRST);
      var0.fatigue = var1.getStats().get(CharacterStat.FATIGUE);
      var0.injury = Math.max(0.0F, Math.min(1.0F, var1.getStats().get(CharacterStat.PAIN) / 60.0F));
      var0.vitality = Math.max(0.0F, Math.min(var1.getHealth(), var1.getBodyDamage().getOverallBodyHealth() / 100.0F));
      equipment(var0, var1.getInventory());
      invalidate(var0.npc.npcId);
   }

   public static void restore(WorldState.Actor var0, IsoNPC var1) {
      Stats var2 = var1.getStats();
      var2.set(CharacterStat.HUNGER, var0.hunger);
      var2.set(CharacterStat.THIRST, var0.thirst);
      var2.set(CharacterStat.FATIGUE, var0.fatigue);
      float var3 = var1.getBodyDamage().getOverallBodyHealth();
      if (var3 > var0.vitality * 100.0F) {
         var1.getBodyDamage().ReduceGeneralHealth(var3 - var0.vitality * 100.0F);
      }

      var1.setHealth(var0.vitality);
      if (var0.injury > 0.0F) {
         var2.set(CharacterStat.PAIN, Math.max(var2.get(CharacterStat.PAIN), var0.injury * 60.0F));
      }

      if (var0.npc.xpData == null) {
         for (String var5 : var0.skills.keySet()) {
            var1.setPerkLevelDebug(Perks.FromString(var5), var0.skills.getInt(var5));
         }
      }

      if (var0.npc.humanVisualData == null && var1.getHumanVisual() != null) {
         if (var0.npc.hairStyle != null && !var0.npc.hairStyle.isEmpty()) {
            var1.getHumanVisual().setHairModel(var0.npc.hairStyle);
         }

         if (var0.npc.beardStyle != null && !var0.npc.beardStyle.isEmpty()) {
            var1.getHumanVisual().setBeardModel(var0.npc.beardStyle);
         }
      }
   }

   private static void equipment(WorldState.Actor var0, ItemContainer var1) {
      var0.damage = 0.04F;
      var0.armor = 0.0F;
      var0.ranged = false;
      var0.ammunition = 0;

      for (InventoryItem var3 : items(var1)) {
         if (var3 instanceof HandWeapon && var3.getCondition() > 0) {
            HandWeapon var4 = (HandWeapon)var3;
            float var5 = Math.min(0.4F, var4.getMaxDamage() * 0.12F);
            if (var5 > var0.damage) {
               var0.damage = var5;
               var0.ranged = var4.isRanged();
            }

            var0.ammunition = var0.ammunition + var4.getCurrentAmmoCount();
         }

         if (var3 instanceof Clothing) {
            var0.armor = Math.max(var0.armor, ((Clothing)var3).getBiteDefense() / 100.0F);
         }
      }

      var0.skill = Math.min(1.0F, 0.2F + var0.skills.optInt(var0.ranged ? "Aiming" : "Axe", 0) * 0.075F);
   }

   public static boolean shot(WorldState.Actor var0) throws IOException {
      for (InventoryItem var2 : items(get(var0))) {
         if (var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged()) {
            if (var2.getCurrentAmmoCount() > 0) {
               var2.setCurrentAmmoCount(var2.getCurrentAmmoCount() - 1);
               store(var0);
               return true;
            }

            if (var2.getAmmoType() != null) {
               for (InventoryItem var4 : items(get(var0))) {
                  if (var4.getFullType().equals(var2.getAmmoType().getItemKey())) {
                     var4.getContainer().Remove(var4);
                     store(var0);
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   public static float weight(ItemContainer var0) {
      float var1 = 0.0F;

      for (InventoryItem var3 : var0.getItems()) {
         var1 += var3.getActualWeight();
      }

      return var1;
   }

   public static Map<String, InventoryItem> worn(WorldState.Actor var0) throws IOException {
      get(var0);
      LinkedHashMap var1 = new LinkedHashMap();
      WorldInventory.Pod var2 = cache.get(var0.npc.npcId);
      if (var0.npc.wornLocations != null && var0.npc.wornItemIndexes != null) {
         for (int var3 = 0; var3 < Math.min(var0.npc.wornLocations.length, var0.npc.wornItemIndexes.length); var3++) {
            InventoryItem var4 = at(var2.order, var0.npc.wornItemIndexes[var3]);
            if (var4 != null) {
               var1.put(var0.npc.wornLocations[var3], var4);
            }
         }
      }

      return var1;
   }

   public static void invalidate(String var0) {
      cache.remove(var0);
   }

   public static void reset() {
      cache.clear();
   }

   private static float unit(float var0) {
      return Math.max(0.0F, Math.min(1.0F, var0));
   }

   public interface Encoder {
      void write(ByteBuffer var1) throws IOException;
   }

   private static final class Pod {
      ItemContainer container;
      ArrayList<InventoryItem> order;
      byte[] snapshot;
   }
}
