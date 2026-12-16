package npcfw.safehouse.leisure;

import java.util.List;
import java.util.function.IntPredicate;
import npcfw.core.IsoNPC;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Radio;
import zombie.radio.devices.DeviceData;
import zombie.scripting.objects.ItemBodyLocation;
import zombie.scripting.objects.ItemTag;

public final class SafehouseResidentUpkeep {
   public static final float HEAVILY_WET = 70.0F;
   public static final float DRY_SPARE_MAX = 20.0F;
   public static final float DEPLETED_DEVICE_POWER = 0.1F;
   public static final float USABLE_BATTERY_POWER = 0.35F;

   private SafehouseResidentUpkeep() {
   }

   public static SafehouseResidentUpkeep.WetClothingPlan selectWetClothing(IsoNPC var0, List<SafehouseLeisureIndex.StoredItem> var1, IntPredicate var2) {
      if (var0 != null && var0.getWornItems() != null) {
         Clothing var3 = null;

         for (int var4 = 0; var4 < var0.getWornItems().size(); var4++) {
            InventoryItem var5 = var0.getWornItems().getItemByIndex(var4);
            if (var5 instanceof Clothing) {
               Clothing var6 = (Clothing)var5;
               if (!(var6.getWetness() < 70.0F)
                  && !var6.isBroken()
                  && var6.getBodyLocation() != null
                  && (var2 == null || !var2.test(var6.getID()))
                  && (var3 == null || var6.getWetness() > var3.getWetness())) {
                  var3 = var6;
               }
            }
         }

         if (var3 == null) {
            return null;
         } else {
            Clothing var7 = bestCarriedReplacement(var0, var3);
            if (var7 != null) {
               return new SafehouseResidentUpkeep.WetClothingPlan(var3, var7, null);
            } else {
               SafehouseLeisureIndex.StoredItem var8 = bestStoredReplacement(var0, var3, var1);
               return new SafehouseResidentUpkeep.WetClothingPlan(var3, var8 != null ? (Clothing)var8.item : null, var8);
            }
         }
      } else {
         return null;
      }
   }

   public static SafehouseResidentUpkeep.DevicePlan selectDevice(IsoNPC var0, List<SafehouseLeisureIndex.StoredItem> var1) {
      return selectDevice(var0, var1, null);
   }

   public static SafehouseResidentUpkeep.DevicePlan selectDevice(IsoNPC var0, List<SafehouseLeisureIndex.StoredItem> var1, InventoryItem var2) {
      if (var0 == null) {
         return null;
      } else {
         SafehouseResidentUpkeep.BatteryChoice var3 = bestBattery(var0, var1);
         SafehouseResidentUpkeep.DevicePlan var4 = null;

         for (InventoryItem var6 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
            if (var6 != null && (var2 == null || var6 == var2)) {
               if (var6 instanceof Radio) {
                  DeviceData var10 = ((Radio)var6).getDeviceData();
                  if (var10 != null && var10.isInventoryDevice()) {
                     boolean var11 = var10.getIsTurnedOn();
                     boolean var9 = var10.getIsBatteryPowered() && (!var10.getHasBattery() || var10.getPower() <= 0.1F) && var3 != null;
                     if (var11) {
                        return new SafehouseResidentUpkeep.DevicePlan(
                           var6, SafehouseResidentUpkeep.DeviceKind.RADIO, true, var9, batteryItem(var3), batteryRef(var3)
                        );
                     }

                     if (var9 && var4 == null) {
                        var4 = new SafehouseResidentUpkeep.DevicePlan(
                           var6, SafehouseResidentUpkeep.DeviceKind.RADIO, false, true, batteryItem(var3), batteryRef(var3)
                        );
                     }
                  }
               } else if (isBatteryFlashlight(var6)) {
                  boolean var7 = var6.isActivated();
                  boolean var8 = var6.getCurrentUsesFloat() <= 0.1F && var3 != null;
                  if (var7) {
                     return new SafehouseResidentUpkeep.DevicePlan(
                        var6, SafehouseResidentUpkeep.DeviceKind.FLASHLIGHT, true, var8, batteryItem(var3), batteryRef(var3)
                     );
                  }

                  if (var8 && var4 == null) {
                     var4 = new SafehouseResidentUpkeep.DevicePlan(
                        var6, SafehouseResidentUpkeep.DeviceKind.FLASHLIGHT, false, true, batteryItem(var3), batteryRef(var3)
                     );
                  }
               }
            }
         }

         return var4;
      }
   }

   public static boolean isBattery(InventoryItem var0) {
      return var0 != null && "Base.Battery".equalsIgnoreCase(var0.getFullType());
   }

   public static float batteryPower(InventoryItem var0) {
      if (!isBattery(var0)) {
         return 0.0F;
      } else {
         try {
            return Math.max(0.0F, Math.min(1.0F, var0.getCurrentUsesFloat()));
         } catch (Throwable var2) {
            return 0.0F;
         }
      }
   }

   private static Clothing bestCarriedReplacement(IsoNPC var0, Clothing var1) {
      Clothing var2 = null;

      for (InventoryItem var4 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
         if (var4 instanceof Clothing && var4 != var1 && !var0.getWornItems().contains(var4)) {
            Clothing var5 = (Clothing)var4;
            if (compatibleDrySpare(var1, var5) && (var2 == null || var5.getCondition() > var2.getCondition())) {
               var2 = var5;
            }
         }
      }

      return var2;
   }

   private static SafehouseLeisureIndex.StoredItem bestStoredReplacement(IsoNPC var0, Clothing var1, List<SafehouseLeisureIndex.StoredItem> var2) {
      SafehouseLeisureIndex.StoredItem var3 = null;
      if (var2 == null) {
         return null;
      } else {
         for (SafehouseLeisureIndex.StoredItem var5 : var2) {
            if (var5 != null
               && var5.isStillStored()
               && var5.item instanceof Clothing
               && compatibleDrySpare(var1, (Clothing)var5.item)
               && (var3 == null || var5.item.getCondition() > var3.item.getCondition())) {
               var3 = var5;
            }
         }

         return var3;
      }
   }

   private static boolean compatibleDrySpare(Clothing var0, Clothing var1) {
      if (var0 != null && var1 != null && !var1.isBroken() && var1.getCondition() > 0 && !(var1.getWetness() > 20.0F)) {
         ItemBodyLocation var2 = var0.getBodyLocation();
         return var2 != null && var2 == var1.getBodyLocation();
      } else {
         return false;
      }
   }

   private static boolean isBatteryFlashlight(InventoryItem var0) {
      try {
         return var0.hasTag(ItemTag.FLASHLIGHT) || var0.hasTag(ItemTag.USES_BATTERY);
      } catch (Throwable var2) {
         return false;
      }
   }

   private static SafehouseResidentUpkeep.BatteryChoice bestBattery(IsoNPC var0, List<SafehouseLeisureIndex.StoredItem> var1) {
      SafehouseResidentUpkeep.BatteryChoice var2 = null;

      for (InventoryItem var4 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
         if (var4 == null || !var4.isFavorite()) {
            float var5 = batteryPower(var4);
            if (!(var5 < 0.35F) && (var2 == null || var5 > var2.power)) {
               var2 = new SafehouseResidentUpkeep.BatteryChoice(var4, null, var5);
            }
         }
      }

      if (var1 == null) {
         return var2;
      } else {
         for (SafehouseLeisureIndex.StoredItem var7 : var1) {
            if (var7 != null && var7.isStillStored() && !var7.item.isFavorite()) {
               float var8 = batteryPower(var7.item);
               if (!(var8 < 0.35F) && (var2 == null || var8 > var2.power)) {
                  var2 = new SafehouseResidentUpkeep.BatteryChoice(var7.item, var7, var8);
               }
            }
         }

         return var2;
      }
   }

   private static InventoryItem batteryItem(SafehouseResidentUpkeep.BatteryChoice var0) {
      return var0 != null ? var0.item : null;
   }

   private static SafehouseLeisureIndex.StoredItem batteryRef(SafehouseResidentUpkeep.BatteryChoice var0) {
      return var0 != null ? var0.ref : null;
   }

   private static final class BatteryChoice {
      final InventoryItem item;
      final SafehouseLeisureIndex.StoredItem ref;
      final float power;

      BatteryChoice(InventoryItem var1, SafehouseLeisureIndex.StoredItem var2, float var3) {
         this.item = var1;
         this.ref = var2;
         this.power = var3;
      }
   }

   public static enum DeviceKind {
      RADIO("radio"),
      FLASHLIGHT("flashlight");

      public final String luaMode;

      private DeviceKind(String nullxx) {
         this.luaMode = nullxx;
      }
   }

   public static final class DevicePlan {
      public final InventoryItem device;
      public final SafehouseResidentUpkeep.DeviceKind kind;
      public final boolean turnOff;
      public final boolean replaceBattery;
      public final InventoryItem replacementBattery;
      public final SafehouseLeisureIndex.StoredItem replacementBatteryRef;

      DevicePlan(
         InventoryItem var1, SafehouseResidentUpkeep.DeviceKind var2, boolean var3, boolean var4, InventoryItem var5, SafehouseLeisureIndex.StoredItem var6
      ) {
         this.device = var1;
         this.kind = var2;
         this.turnOff = var3;
         this.replaceBattery = var4;
         this.replacementBattery = var5;
         this.replacementBatteryRef = var6;
      }
   }

   public static final class WetClothingPlan {
      public final Clothing wetItem;
      public final Clothing replacement;
      public final SafehouseLeisureIndex.StoredItem replacementRef;

      WetClothingPlan(Clothing var1, Clothing var2, SafehouseLeisureIndex.StoredItem var3) {
         this.wetItem = var1;
         this.replacement = var2;
         this.replacementRef = var3;
      }

      public boolean swapsClothing() {
         return this.replacement != null;
      }
   }
}
