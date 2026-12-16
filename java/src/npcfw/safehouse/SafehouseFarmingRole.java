package npcfw.safehouse;

import java.util.Locale;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Food;
import zombie.scripting.objects.ItemTag;

public final class SafehouseFarmingRole {
   public static final String FARMING_SEEDS = "FARMING_SEEDS";
   public static final String FARMING_SUPPLIES = "FARMING_SUPPLIES";

   private SafehouseFarmingRole() {
   }

   public static boolean isSeedItem(InventoryItem var0) {
      if (var0 == null || var0.getFullType() == null) {
         return false;
      } else {
         if (var0 instanceof Food) {
            try {
               if (var0.getScriptItem() == null || !Boolean.TRUE.equals(var0.getScriptItem().isCantEat())) {
                  return false;
               }
            } catch (Throwable var3) {
               return false;
            }
         }

         try {
            if (var0.hasTag(ItemTag.IS_SEED)) {
               return true;
            }
         } catch (Throwable var2) {
         }

         FarmingCatalog.Snapshot var1 = FarmingCatalog.getInstance().snapshot();
         return var1.available && var1.forFarmingOutputType(var0.getFullType()) != null || isSeedPacket(var0);
      }
   }

   public static boolean isSeedPacket(InventoryItem var0) {
      if (var0 != null && var0.getScriptItem() != null) {
         try {
            String var1 = var0.getScriptItem().getDoubleClickRecipe();
            return var1 != null && "OpenPacketOfSeeds".equalsIgnoreCase(var1.trim());
         } catch (Throwable var2) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isSeedStorageRole(String var0) {
      return "FARMING_SEEDS".equals(normalize(var0));
   }

   public static boolean isSupplyStorageRole(String var0) {
      return "FARMING_SUPPLIES".equals(normalize(var0));
   }

   public static boolean isCareSupplyItem(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0.hasTag(ItemTag.FERTILIZER) || var0.hasTag(ItemTag.COMPOST)) {
               return var0.getCurrentUses() > 0;
            }
         } catch (Throwable var2) {
         }

         String var1 = var0.getType();
         return var1 != null && var0.getCurrentUses() > 0
            ? "GardeningSprayMilk".equalsIgnoreCase(var1)
               || "GardeningSprayAphids".equalsIgnoreCase(var1)
               || "GardeningSprayCigarettes".equalsIgnoreCase(var1)
               || "SlugRepellent".equalsIgnoreCase(var1)
            : false;
      }
   }

   public static boolean isCareRemainderItem(InventoryItem var0) {
      if (var0 != null && var0.getType() != null) {
         String var1 = var0.getType();
         return "GardeningSprayEmpty".equalsIgnoreCase(var1) || "FertilizerEmpty".equalsIgnoreCase(var1) || "EmptySandbag".equalsIgnoreCase(var1);
      } else {
         return false;
      }
   }

   private static String normalize(String var0) {
      return var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "";
   }
}
