package npcfw.safehouse;

import java.util.Locale;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.Literature;
import zombie.scripting.objects.ItemTag;

public final class SafehouseEquipmentRole {
   public static final String WEAPONS = "WEAPONS";
   public static final String WEAPONS_MELEE = "WEAPONS_MELEE";
   public static final String WEAPONS_FIREARMS = "WEAPONS_FIREARMS";
   public static final String AMMO = "AMMO";
   public static final String AMMO_MAGAZINES = "AMMO_MAGAZINES";
   public static final String CLOTHING = "CLOTHING";
   public static final String CLOTHING_PROTECTIVE = "CLOTHING_PROTECTIVE";
   public static final String GEAR_BAGS = "GEAR_BAGS";

   private SafehouseEquipmentRole() {
   }

   public static boolean isWearableBag(InventoryItem var0) {
      if (!(var0 instanceof InventoryContainer)) {
         return false;
      } else {
         try {
            return ((InventoryContainer)var0).canBeEquipped() != null;
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static String storageRoleFor(InventoryItem var0) {
      if (isMagazine(var0)) {
         return "AMMO_MAGAZINES";
      } else if (isAmmo(var0)) {
         return "AMMO";
      } else if (var0 instanceof InventoryContainer) {
         return isWearableBag(var0) ? "GEAR_BAGS" : "GEAR_CONTAINERS";
      } else if (var0 instanceof Clothing) {
         return isProtective((Clothing)var0) ? "CLOTHING_PROTECTIVE" : "CLOTHING";
      } else {
         if (var0 instanceof HandWeapon) {
            if (((HandWeapon)var0).isRanged()) {
               return "WEAPONS_FIREARMS";
            }

            if (SafehouseToolRole.storageRoleFor(var0) == null) {
               return "WEAPONS_MELEE";
            }
         }

         return null;
      }
   }

   public static boolean isSpecificRole(String var0) {
      String var1 = normalize(var0);
      return "WEAPONS_MELEE".equals(var1)
         || "WEAPONS_FIREARMS".equals(var1)
         || "AMMO_MAGAZINES".equals(var1)
         || "CLOTHING_PROTECTIVE".equals(var1)
         || "GEAR_BAGS".equals(var1);
   }

   public static String parentRole(String var0) {
      String var1 = normalize(var0);
      if ("WEAPONS_MELEE".equals(var1) || "WEAPONS_FIREARMS".equals(var1)) {
         return "WEAPONS";
      } else if ("AMMO_MAGAZINES".equals(var1)) {
         return "AMMO";
      } else {
         return !"CLOTHING_PROTECTIVE".equals(var1) && !"GEAR_BAGS".equals(var1) ? var1 : "CLOTHING";
      }
   }

   private static boolean isMagazine(InventoryItem var0) {
      if (var0 instanceof Literature) {
         return false;
      } else {
         try {
            return var0 != null
               && (
                  var0.hasTag(ItemTag.MAGAZINE)
                     || var0.hasTag(ItemTag.PISTOL_MAGAZINE)
                     || var0.hasTag(ItemTag.RIFLE_MAGAZINE)
                     || var0.getMaxAmmo() > 0 && var0.getGunType() != null && !var0.getGunType().isEmpty()
               );
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static boolean isAmmo(InventoryItem var0) {
      try {
         return var0 != null && (var0.hasTag(ItemTag.AMMO) || var0.hasTag(ItemTag.AMMO_CASE) || "ammo".equals(safeLower(var0.getDisplayCategory())));
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isProtective(Clothing var0) {
      String var1 = safeLower(var0.getDisplayCategory());
      if (!var1.contains("protective") && !var1.contains("armor") && !var1.contains("armour")) {
         try {
            return var0.getBulletDefense() > 0.0F;
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return true;
      }
   }

   private static String normalize(String var0) {
      return var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "";
   }

   private static String safeLower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }
}
