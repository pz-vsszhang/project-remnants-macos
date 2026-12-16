package npcfw.safehouse.leisure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import npcfw.ai.combat.WeaponSelector;
import npcfw.core.IsoNPC;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseToolRole;
import se.krka.kahlua.vm.KahluaTable;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;

public final class SafehouseEquipmentReadiness {
   private static final String[] BORROWED_TOOL_ORIGIN_MARKERS = new String[]{
      "npcfwLumberAxeOrigin", "npcfwLumberSawOrigin", "npcfwFarmerDigToolOrigin", "npcfwFarmerCareOrigin"
   };

   private SafehouseEquipmentReadiness() {
   }

   public static HandWeapon selectInspectionWeapon(IsoNPC var0) {
      if (var0 == null) {
         return null;
      } else {
         InventoryItem var1 = var0.getPrimaryHandItem();
         if (var1 instanceof HandWeapon) {
            return (HandWeapon)var1;
         } else {
            InventoryItem var2 = var0.getSecondaryHandItem();
            if (var2 instanceof HandWeapon) {
               return (HandWeapon)var2;
            } else {
               HandWeapon var3 = null;
               float var4 = -Float.MAX_VALUE;

               for (InventoryItem var6 : inventoryItems(var0)) {
                  if (var6 instanceof HandWeapon) {
                     HandWeapon var7 = (HandWeapon)var6;
                     float var8 = conditionRatio(var7) + (var7.isRanged() ? 0.2F : 0.0F) + (var6.getContainer() == var0.getInventory() ? 0.1F : 0.0F);
                     if (var8 > var4) {
                        var4 = var8;
                        var3 = var7;
                     }
                  }
               }

               return var3;
            }
         }
      }
   }

   public static HandWeapon selectAmmoWeapon(IsoNPC var0) {
      if (var0 == null) {
         return null;
      } else {
         ArrayList<HandWeapon> var1 = new ArrayList();
         InventoryItem var2 = var0.getPrimaryHandItem();
         InventoryItem var3 = var0.getSecondaryHandItem();
         if (var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged()) {
            var1.add((HandWeapon)var2);
         }

         if (var3 instanceof HandWeapon && var3 != var2 && ((HandWeapon)var3).isRanged()) {
            var1.add((HandWeapon)var3);
         }

         for (InventoryItem var5 : rootInventoryItems(var0)) {
            if (var5 instanceof HandWeapon && ((HandWeapon)var5).isRanged() && !var1.contains(var5)) {
               var1.add((HandWeapon)var5);
            }
         }

         for (HandWeapon var7 : var1) {
            if (var7.getCondition() > 0 && nextAmmoPlan(var0, var7) != null) {
               return var7;
            }
         }

         return null;
      }
   }

   public static String ammoBlocker(IsoNPC var0) {
      if (var0 == null) {
         return "";
      } else {
         boolean var1 = false;

         for (InventoryItem var3 : inventoryItems(var0)) {
            if (var3 instanceof HandWeapon && ((HandWeapon)var3).isRanged()) {
               var1 = true;
               if (WeaponSelector.rangedUsable(var0, (HandWeapon)var3)) {
                  return "";
               }
            }
         }

         if (!var1) {
            return "";
         } else {
            for (InventoryItem var6 : inventoryItems(var0)) {
               if (var6 != null && !(var6 instanceof HandWeapon)) {
                  String var4 = (safe(var6.getFullType()) + " " + safe(var6.getDisplayCategory())).toLowerCase(Locale.ROOT);
                  if (var6.getMaxAmmo() > 0
                     || var6.getAmmoType() != null
                     || var4.contains("ammo")
                     || var4.contains("bullet")
                     || var4.contains("shell")
                     || var4.contains("magazine")
                     || var4.contains("clip")) {
                     return "incompatible";
                  }
               }
            }

            return "empty";
         }
      }
   }

   public static SafehouseEquipmentReadiness.AmmoPlan nextAmmoPlan(IsoNPC var0, HandWeapon var1) {
      if (var0 != null && var1 != null && var1.isRanged() && var1.getCondition() > 0 && var1.getMaxAmmo() > 0 && !var1.isJammed()) {
         int var2 = carriedRoundCount(var0, ammoType(var1));
         boolean var3 = var1.usesExternalMagazine() && !safe(var1.getMagazineType()).isEmpty();
         boolean var4 = var3 && var1.isContainsClip() && var1.getCurrentAmmoCount() > 0;
         if (!var3 && var1.getCurrentAmmoCount() < var1.getMaxAmmo() && var2 > 0) {
            return new SafehouseEquipmentReadiness.AmmoPlan(SafehouseEquipmentReadiness.AmmoAction.TOP_UP_WEAPON, var1);
         } else if (!var3 || var4 || !hasLoadedCompatibleMagazine(var0, var1) && (!var1.isContainsClip() || var2 <= 0)) {
            InventoryItem var5 = findCompatibleMagazineNeedingRounds(var0, var1);
            if (var5 != null && var2 > 0) {
               return new SafehouseEquipmentReadiness.AmmoPlan(SafehouseEquipmentReadiness.AmmoAction.LOAD_MAGAZINE, var5);
            } else {
               InventoryItem var6 = findReusableIncompatibleMagazine(var0, var1);
               return var6 != null ? new SafehouseEquipmentReadiness.AmmoPlan(SafehouseEquipmentReadiness.AmmoAction.UNLOAD_MAGAZINE, var6) : null;
            }
         } else {
            return new SafehouseEquipmentReadiness.AmmoPlan(SafehouseEquipmentReadiness.AmmoAction.TOP_UP_WEAPON, var1);
         }
      } else {
         return null;
      }
   }

   public static InventoryItem selectAssignedTool(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null) {
         List var1 = toolRolesForJob(var0.getNPCData().safehouseJob);
         if (var1.isEmpty()) {
            return null;
         } else {
            InventoryItem var2 = null;
            float var3 = -Float.MAX_VALUE;

            for (InventoryItem var5 : inventoryItems(var0)) {
               String var6 = SafehouseToolRole.storageRoleFor(var5);
               if (var1.contains(var6)) {
                  float var7 = conditionRatio(var5)
                     + (hasBorrowedToolOrigin(var5) ? 2.0F : 0.0F)
                     + (var5 == var0.getPrimaryHandItem() ? 0.5F : 0.0F)
                     + (var5 == var0.getSecondaryHandItem() ? 0.4F : 0.0F)
                     + (var5.getContainer() == var0.getInventory() ? 0.1F : 0.0F);
                  if (var7 > var3) {
                     var3 = var7;
                     var2 = var5;
                  }
               }
            }

            return var2;
         }
      } else {
         return null;
      }
   }

   public static List<String> toolRolesForJob(String var0) {
      SafehouseJob var1 = SafehouseJob.fromString(var0);
      switch (var1) {
         case COOK:
            return Collections.singletonList("TOOLS_COOKING");
         case FARMER:
            return Collections.singletonList("TOOLS_FARMING");
         case LUMBERJACK:
            ArrayList var2 = new ArrayList();
            var2.add("TOOLS_FARMING");
            var2.add("TOOLS_BUILDING");
            return var2;
         default:
            return Collections.emptyList();
      }
   }

   public static FactionBase.StorageAssignment borrowedToolOrigin(FactionBase var0, InventoryItem var1) {
      if (var0 != null && var1 != null && var0.storageAssignments != null) {
         String var2 = borrowedToolOriginKey(var1);
         if (var2.isEmpty()) {
            return null;
         } else {
            String var3 = SafehouseToolRole.storageRoleFor(var1);

            for (FactionBase.StorageAssignment var5 : var0.storageAssignments) {
               if (var2.equals(SafehouseStorageAccess.storageKey(var5))) {
                  return var3 != null && !SafehouseStorageAccess.acceptsRole(var5, var3) ? null : var5;
               }
            }

            return null;
         }
      } else {
         return null;
      }
   }

   public static void clearBorrowedToolOrigin(InventoryItem var0) {
      if (var0 != null) {
         try {
            KahluaTable var1 = var0.getModData();
            if (var1 == null) {
               return;
            }

            for (String var5 : BORROWED_TOOL_ORIGIN_MARKERS) {
               var1.rawset(var5, null);
            }
         } catch (Throwable var6) {
         }
      }
   }

   public static boolean isInventoryOwned(IsoNPC var0, InventoryItem var1) {
      if (var0 != null && var1 != null && var1.getContainer() != null) {
         if (var1.getContainer() == var0.getInventory()) {
            return true;
         } else {
            try {
               return var1.getContainer().isInCharacterInventory(var0);
            } catch (Throwable var3) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static ArrayList<InventoryItem> inventoryItems(IsoNPC var0) {
      ArrayList var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);
      return var1;
   }

   public static ArrayList<InventoryItem> rootInventoryItems(IsoNPC var0) {
      return var0 != null && var0.getInventory() != null ? new ArrayList<>(var0.getInventory().getItems()) : new ArrayList<>();
   }

   public static String ammoType(HandWeapon var0) {
      return var0 != null && var0.getAmmoType() != null ? safe(var0.getAmmoType().getItemKey()) : "";
   }

   public static int attachmentCount(HandWeapon var0) {
      try {
         return var0 != null && var0.getAllWeaponParts() != null ? var0.getAllWeaponParts().size() : 0;
      } catch (Throwable var2) {
         return 0;
      }
   }

   private static InventoryItem findCompatibleMagazineNeedingRounds(IsoNPC var0, HandWeapon var1) {
      if (var1 != null && var1.usesExternalMagazine()) {
         String var2 = safe(var1.getMagazineType());
         if (var2.isEmpty()) {
            return null;
         } else {
            InventoryItem var3 = null;
            int var4 = -1;

            for (InventoryItem var6 : inventoryItems(var0)) {
               if (!(var6 instanceof HandWeapon) && sameType(var6.getFullType(), var2)) {
                  int var7 = Math.max(0, var6.getMaxAmmo());
                  int var8 = Math.max(0, var6.getCurrentAmmoCount());
                  if (var7 > 0 && var8 < var7 && var8 > var4) {
                     var4 = var8;
                     var3 = var6;
                  }
               }
            }

            return var3;
         }
      } else {
         return null;
      }
   }

   private static InventoryItem findReusableIncompatibleMagazine(IsoNPC var0, HandWeapon var1) {
      String var2 = ammoType(var1);
      String var3 = safe(var1.getMagazineType());
      if (var2.isEmpty()) {
         return null;
      } else {
         for (InventoryItem var5 : inventoryItems(var0)) {
            if (!(var5 instanceof HandWeapon)
               && var5.getMaxAmmo() > 0
               && var5.getCurrentAmmoCount() > 0
               && !sameType(var5.getFullType(), var3)
               && var5.getAmmoType() != null
               && sameType(var5.getAmmoType().getItemKey(), var2)
               && !hasCarriedWeaponForMagazine(var0, var5.getFullType())) {
               return var5;
            }
         }

         return null;
      }
   }

   private static boolean hasCarriedWeaponForMagazine(IsoNPC var0, String var1) {
      if (safe(var1).isEmpty()) {
         return false;
      } else {
         for (InventoryItem var3 : inventoryItems(var0)) {
            if (var3 instanceof HandWeapon && sameType(((HandWeapon)var3).getMagazineType(), var1)) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean hasLoadedCompatibleMagazine(IsoNPC var0, HandWeapon var1) {
      String var2 = safe(var1 != null ? var1.getMagazineType() : null);
      if (var2.isEmpty()) {
         return false;
      } else {
         for (InventoryItem var4 : inventoryItems(var0)) {
            if (!(var4 instanceof HandWeapon) && sameType(var4.getFullType(), var2) && var4.getCurrentAmmoCount() > 0) {
               return true;
            }
         }

         return false;
      }
   }

   private static int carriedRoundCount(IsoNPC var0, String var1) {
      if (var0 != null && var0.getInventory() != null && !safe(var1).isEmpty()) {
         try {
            return Math.max(0, var0.getInventory().getCountTypeRecurse(var1));
         } catch (Throwable var6) {
            int var3 = 0;

            for (InventoryItem var5 : inventoryItems(var0)) {
               if (sameType(var5.getFullType(), var1)) {
                  var3 += Math.max(1, var5.getCount());
               }
            }

            return Math.max(0, var3);
         }
      } else {
         return 0;
      }
   }

   private static boolean hasBorrowedToolOrigin(InventoryItem var0) {
      return !borrowedToolOriginKey(var0).isEmpty();
   }

   private static String borrowedToolOriginKey(InventoryItem var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            KahluaTable var1 = var0.getModData();
            if (var1 == null) {
               return "";
            }

            for (String var5 : BORROWED_TOOL_ORIGIN_MARKERS) {
               Object var6 = var1.rawget(var5);
               if (var6 != null && !String.valueOf(var6).trim().isEmpty()) {
                  return String.valueOf(var6);
               }
            }
         } catch (Throwable var7) {
         }

         return "";
      }
   }

   private static void collectItems(ItemContainer var0, List<InventoryItem> var1, int var2) {
      if (var0 != null && var0.getItems() != null && var2 <= 4) {
         Set var3 = Collections.newSetFromMap(new IdentityHashMap());
         var3.addAll(var1);

         for (InventoryItem var5 : new ArrayList<>(var0.getItems())) {
            if (var5 != null && var3.add(var5)) {
               var1.add(var5);
               if (var5 instanceof InventoryContainer) {
                  collectItems(((InventoryContainer)var5).getInventory(), var1, var2 + 1);
               }
            }
         }
      }
   }

   private static float conditionRatio(InventoryItem var0) {
      if (var0 == null) {
         return 0.0F;
      } else {
         int var1 = Math.max(1, var0.getConditionMax());
         return Math.max(0.0F, Math.min(1.0F, (float)Math.max(0, var0.getCondition()) / var1));
      }
   }

   private static String safe(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   private static boolean sameType(String var0, String var1) {
      String var2 = safe(var0);
      String var3 = safe(var1);
      return !var2.isEmpty() && var2.toLowerCase(Locale.ROOT).equals(var3.toLowerCase(Locale.ROOT));
   }

   public static enum AmmoAction {
      LOAD_MAGAZINE("loadMagazine"),
      UNLOAD_MAGAZINE("unloadMagazine"),
      TOP_UP_WEAPON("topUpWeapon");

      public final String luaMode;

      private AmmoAction(String nullxx) {
         this.luaMode = nullxx;
      }
   }

   public static final class AmmoPlan {
      public final SafehouseEquipmentReadiness.AmmoAction action;
      public final InventoryItem item;

      AmmoPlan(SafehouseEquipmentReadiness.AmmoAction var1, InventoryItem var2) {
         this.action = var1;
         this.item = var2;
      }
   }
}
