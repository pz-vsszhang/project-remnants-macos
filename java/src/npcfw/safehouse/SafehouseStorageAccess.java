package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.inventory.NPCContainerAccess;
import npcfw.tasks.NPCMoveTargets;
import zombie.characters.IsoGameCharacter;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoDeadBody;

public final class SafehouseStorageAccess {
   private static final int PARSE_CACHE_LIMIT = 256;
   private static final int MAX_CACHED_TEXT_LENGTH = 4096;
   private static final Map<String, List<String>> ROLE_CACHE = parseCache();
   private static final Map<String, List<String>> ITEM_FILTER_CACHE = parseCache();

   private SafehouseStorageAccess() {
   }

   private static Map<String, List<String>> parseCache() {
      return new LinkedHashMap<String, List<String>>(16, 0.75F, true) {
         @Override
         protected boolean removeEldestEntry(Entry<String, List<String>> var1) {
            return this.size() > 256;
         }
      };
   }

   public static ItemContainer resolveStorage(FactionBase.StorageAssignment var0) {
      if (var0 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         IsoGridSquare var1 = IsoWorld.instance.currentCell.getGridSquare(var0.x, var0.y, var0.z);
         if (var1 != null && var1.getObjects() != null) {
            ItemContainer var2 = containerAt(var1, var0.objectIndex, var0.containerIndex);
            if (matchesStorageIdentity(var2, var0)) {
               return var2;
            } else {
               for (int var3 = 0; var3 < var1.getObjects().size(); var3++) {
                  IsoObject var4 = var1.getObjects().get(var3);
                  if (var4 != null) {
                     for (int var5 = 0; var5 < var4.getContainerCount(); var5++) {
                        ItemContainer var6 = var4.getContainerByIndex(var5);
                        if (matchesStorageIdentity(var6, var0)) {
                           return var6;
                        }
                     }
                  }
               }

               return null;
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   public static boolean allowsTaking(FactionBase.StorageAssignment var0) {
      return var0 != null && var0.allowTakingItems;
   }

   public static boolean allowsTaking(ItemContainer var0) {
      return allowsTaking(SafehouseManager.getInstance().getPlayerBase(), var0);
   }

   public static boolean allowsTaking(FactionBase var0, ItemContainer var1) {
      if (var1 == null) {
         return false;
      } else if (var0 == null) {
         return true;
      } else {
         for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
            if (var3 != null && !var3.allowTakingItems) {
               ItemContainer var4 = resolveStorage(var3);
               ItemContainer var5 = var1;

               while (var5 != null) {
                  if (var5 == var4) {
                     return false;
                  }

                  InventoryItem var6 = var5.getContainingItem();
                  var5 = var6 != null ? var6.getContainer() : null;
               }
            }
         }

         return true;
      }
   }

   private static boolean matchesStorageIdentity(ItemContainer var0, FactionBase.StorageAssignment var1) {
      if (var0 != null && var1 != null) {
         try {
            if (var1.containerType != null && !var1.containerType.isEmpty() && !var1.containerType.equals(var0.getType())) {
               return false;
            } else {
               IsoObject var2 = var0.getParent();
               return var1.spriteName == null || var1.spriteName.isEmpty() || var2 != null && var1.spriteName.equals(var2.getSpriteName());
            }
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static ItemContainer containerAt(IsoGridSquare var0, int var1, int var2) {
      if (var0 == null || var1 < 0 || var2 < 0) {
         return null;
      } else if (var1 >= var0.getObjects().size()) {
         return null;
      } else {
         IsoObject var3 = var0.getObjects().get(var1);
         return var3 != null && var3.getContainerCount() > var2 ? var3.getContainerByIndex(var2) : null;
      }
   }

   public static NPCMoveTargets.Point storagePoint(IsoNPC var0, FactionBase.StorageAssignment var1) {
      ItemContainer var2 = resolveStorage(var1);
      return var2 == null ? null : NPCContainerAccess.bestContainerInteractionPoint(var0, var2);
   }

   public static NPCMoveTargets.Point reachableStoragePoint(IsoNPC var0, FactionBase.StorageAssignment var1) {
      ItemContainer var2 = resolveStorage(var1);
      return var2 == null ? null : NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var2);
   }

   public static boolean storageCanAccept(ItemContainer var0, InventoryItem var1, IsoNPC var2) {
      if (var0 == null || var1 == null) {
         return false;
      } else {
         return !storageAllows(var0, var1) ? false : var0.hasRoomFor(var2, var1);
      }
   }

   public static boolean storageAllows(ItemContainer var0, InventoryItem var1) {
      if (var0 != null && var1 != null) {
         try {
            if (!var0.isItemAllowed(var1)) {
               return false;
            }
         } catch (Throwable var3) {
         }

         return true;
      } else {
         return false;
      }
   }

   public static String storageKey(FactionBase.StorageAssignment var0) {
      if (var0 == null) {
         return null;
      } else {
         return var0.key != null && !var0.key.isEmpty() ? var0.key : var0.x + "," + var0.y + "," + var0.z + ":" + var0.objectIndex + ":" + var0.containerIndex;
      }
   }

   public static String normalizeRole(String var0) {
      return var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "GENERAL";
   }

   public static List<String> roles(String var0) {
      return new ArrayList<>(parsedRoles(var0));
   }

   private static List<String> parsedRoles(String var0) {
      if (var0 != null && var0.length() > 4096) {
         return parseRoles(var0);
      } else {
         synchronized (ROLE_CACHE) {
            List var2 = ROLE_CACHE.get(var0);
            if (var2 == null) {
               var2 = parseRoles(var0);
               ROLE_CACHE.put(var0, var2);
            }

            return var2;
         }
      }
   }

   private static List<String> parseRoles(String var0) {
      ArrayList var1 = new ArrayList();
      if (var0 != null && !var0.trim().isEmpty()) {
         LinkedHashSet var2 = new LinkedHashSet();
         String[] var3 = var0.split("[,;|]");

         for (String var7 : var3) {
            String var8 = normalizeRole(var7);
            if (!var8.isEmpty()) {
               var2.add(var8);
            }
         }

         if (var2.isEmpty()) {
            var2.add("GENERAL");
         }

         var1.addAll(var2);
         return Collections.unmodifiableList(var1);
      } else {
         var1.add("GENERAL");
         return Collections.unmodifiableList(var1);
      }
   }

   public static boolean hasRole(FactionBase.StorageAssignment var0, String var1) {
      return hasRole(var0 != null ? var0.role : null, var1);
   }

   public static boolean hasRole(String var0, String var1) {
      return parsedRoles(var0).contains(normalizeRole(var1));
   }

   public static boolean hasAnyFoodRole(FactionBase.StorageAssignment var0) {
      if (var0 == null) {
         return false;
      } else {
         for (String var2 : parsedRoles(var0.role)) {
            if (SafehouseFoodRole.isFoodStorageRole(var2)) {
               return true;
            }
         }

         return false;
      }
   }

   public static boolean hasAnyMaterialRole(FactionBase.StorageAssignment var0) {
      if (var0 == null) {
         return false;
      } else {
         for (String var2 : parsedRoles(var0.role)) {
            if (SafehouseMaterialRole.isMaterialStorageRole(var2)) {
               return true;
            }
         }

         return false;
      }
   }

   public static boolean hasAnyToolRole(FactionBase.StorageAssignment var0) {
      if (var0 == null) {
         return false;
      } else {
         for (String var2 : parsedRoles(var0.role)) {
            if (SafehouseToolRole.isToolStorageRole(var2)) {
               return true;
            }
         }

         return false;
      }
   }

   public static boolean hasOnlyRole(FactionBase.StorageAssignment var0, String var1) {
      if (var0 == null) {
         return false;
      } else {
         List var2 = parsedRoles(var0.role);
         return var2.size() == 1 && normalizeRole(var1).equals(var2.get(0));
      }
   }

   public static boolean acceptsRole(FactionBase.StorageAssignment var0, String var1) {
      if (var0 == null) {
         return false;
      } else {
         String var2 = normalizeRole(var1);
         if (var2.isEmpty()) {
            return true;
         } else if (hasRole(var0, var2)) {
            return true;
         } else if (("BOOKS".equals(var2) || "BOOKS_TRAINING".equals(var2) || "BOOKS_RECIPES".equals(var2)) && hasRole(var0, "RECREATION")) {
            return true;
         } else {
            String var3 = SafehouseSupplyRole.parentRole(var2);
            if (var3 != null) {
               return hasRole(var0, var3);
            } else if ("FOOD_GENERAL".equals(var2)) {
               return hasRole(var0, "FOOD");
            } else if ("TOOLS_GENERAL".equals(var2)) {
               return hasRole(var0, "TOOLS");
            } else if ("MATERIALS_GENERAL".equals(var2)) {
               return hasRole(var0, "MATERIALS");
            } else if (SafehouseFoodRole.isSpecificFoodRole(var2)) {
               return hasRole(var0, "FOOD_GENERAL") || hasRole(var0, "FOOD");
            } else if ("FOOD".equals(var2)) {
               return hasAnyFoodRole(var0);
            } else if (SafehouseMaterialRole.isSpecificMaterialRole(var2)) {
               return hasRole(var0, "MATERIALS_GENERAL") || hasRole(var0, "MATERIALS");
            } else if ("MATERIALS".equals(var2)) {
               return hasAnyMaterialRole(var0);
            } else if (!SafehouseToolRole.isSpecificToolRole(var2)) {
               if ("TOOLS".equals(var2)) {
                  return hasAnyToolRole(var0);
               } else if (SafehouseEquipmentRole.isSpecificRole(var2)) {
                  return hasRole(var0, SafehouseEquipmentRole.parentRole(var2));
               } else if ("FARMING_SEEDS".equals(var2)) {
                  return hasRole(var0, "TOOLS_FARMING");
               } else {
                  return "FARMING_SUPPLIES".equals(var2) ? hasRole(var0, "TOOLS_FARMING") : false;
               }
            } else {
               return hasRole(var0, "TOOLS_GENERAL") || hasRole(var0, "TOOLS");
            }
         }
      }
   }

   public static float roleMatchPenalty(FactionBase.StorageAssignment var0, String var1) {
      if (var0 != null && var1 != null && !var1.trim().isEmpty()) {
         String var2 = normalizeRole(var1);
         if (hasRole(var0, var2)) {
            return 0.0F;
         } else {
            String var3 = SafehouseSupplyRole.parentRole(var2);
            if (var3 != null && hasRole(var0, var3)) {
               return 10000.0F;
            } else if (SafehouseFoodRole.isSpecificFoodRole(var2) && hasRole(var0, "FOOD_GENERAL")) {
               return 10000.0F;
            } else if (SafehouseFoodRole.isSpecificFoodRole(var2) && hasRole(var0, "FOOD")) {
               return 12000.0F;
            } else if (SafehouseMaterialRole.isSpecificMaterialRole(var2) && hasRole(var0, "MATERIALS_GENERAL")) {
               return 10000.0F;
            } else if (SafehouseMaterialRole.isSpecificMaterialRole(var2) && hasRole(var0, "MATERIALS")) {
               return 12000.0F;
            } else if (SafehouseToolRole.isSpecificToolRole(var2) && hasRole(var0, "TOOLS_GENERAL")) {
               return 10000.0F;
            } else if (SafehouseToolRole.isSpecificToolRole(var2) && hasRole(var0, "TOOLS")) {
               return 12000.0F;
            } else if (SafehouseEquipmentRole.isSpecificRole(var2) && hasRole(var0, SafehouseEquipmentRole.parentRole(var2))) {
               return 10000.0F;
            } else if ("FARMING_SEEDS".equals(var2) && hasRole(var0, "TOOLS_FARMING")) {
               return 10000.0F;
            } else {
               return "FARMING_SUPPLIES".equals(var2) && hasRole(var0, "TOOLS_FARMING") ? 10000.0F : 0.0F;
            }
         }
      } else {
         return 0.0F;
      }
   }

   public static boolean acceptsDeposit(FactionBase.StorageAssignment var0, String var1) {
      String var2 = normalizeRole(var1);
      return var0 != null
         && !var2.isEmpty()
         && !"GENERAL".equals(var2)
         && !hasRole(var0, "GENERAL")
         && !hasOnlyRole(var0, "COOKING")
         && acceptsRole(var0, var2);
   }

   public static boolean hasItemFilter(FactionBase.StorageAssignment var0) {
      return var0 != null && var0.itemTypes != null && !var0.itemTypes.trim().isEmpty();
   }

   public static boolean isOnlyItemFilter(FactionBase.StorageAssignment var0) {
      return hasItemFilter(var0) && "ONLY".equalsIgnoreCase(var0.filterMode != null ? var0.filterMode : "ONLY");
   }

   public static boolean itemFilterMatches(FactionBase.StorageAssignment var0, InventoryItem var1) {
      if (hasItemFilter(var0) && var1 != null) {
         String var2 = safeFullType(var1);
         if (var2.isEmpty()) {
            return false;
         } else {
            for (String var4 : parsedItemTypes(var0.itemTypes)) {
               if (var4.equalsIgnoreCase(var2)) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static List<String> parsedItemTypes(String var0) {
      if (var0.length() > 4096) {
         return parseItemTypes(var0);
      } else {
         synchronized (ITEM_FILTER_CACHE) {
            List var2 = ITEM_FILTER_CACHE.get(var0);
            if (var2 == null) {
               var2 = parseItemTypes(var0);
               ITEM_FILTER_CACHE.put(var0, var2);
            }

            return var2;
         }
      }
   }

   private static List<String> parseItemTypes(String var0) {
      ArrayList var1 = new ArrayList();

      for (String var5 : var0.split("[;,]")) {
         String var6 = var5.trim();
         if (!var6.isEmpty()) {
            var1.add(var6);
         }
      }

      return Collections.unmodifiableList(var1);
   }

   private static String safeFullType(InventoryItem var0) {
      try {
         String var1 = var0.getFullType();
         return var1 != null ? var1.trim() : "";
      } catch (Throwable var2) {
         return "";
      }
   }

   public static boolean acceptsDeposit(FactionBase.StorageAssignment var0, String var1, InventoryItem var2) {
      if (var0 == null) {
         return false;
      } else if (var2 != null && itemFilterMatches(var0, var2)) {
         return true;
      } else {
         return isOnlyItemFilter(var0) ? false : acceptsDeposit(var0, var1);
      }
   }

   public static boolean acceptsItem(FactionBase.StorageAssignment var0, InventoryItem var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else {
         return itemFilterMatches(var0, var1) ? true : !isOnlyItemFilter(var0) && acceptsDeposit(var0, SafehouseHaulerJob.classifyRole(var1));
      }
   }

   public static boolean acceptsAssignedItem(ItemContainer var0, InventoryItem var1) {
      return acceptsAssignedItem(SafehouseManager.getInstance().getPlayerBase(), var0, var1);
   }

   public static boolean acceptsAssignedItem(FactionBase var0, ItemContainer var1, InventoryItem var2) {
      if (var0 != null && var1 != null && var2 != null) {
         for (FactionBase.StorageAssignment var4 : var0.storageAssignments) {
            if (acceptsItem(var4, var2) && resolveStorage(var4) == var1) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean betterDestination(FactionBase.StorageAssignment var0, String var1, float var2, FactionBase.StorageAssignment var3, float var4) {
      return betterDestination(var0, var1, null, var2, var3, var4);
   }

   public static boolean betterDestination(
      FactionBase.StorageAssignment var0, String var1, InventoryItem var2, float var3, FactionBase.StorageAssignment var4, float var5
   ) {
      if (!acceptsDeposit(var0, var1, var2)) {
         return false;
      } else if (var4 == null) {
         return true;
      } else {
         int var6 = Float.compare(destinationPenalty(var0, var1, var2), destinationPenalty(var4, var1, var2));
         return var6 < 0 || var6 == 0 && var3 < var5;
      }
   }

   public static float destinationPenalty(FactionBase.StorageAssignment var0, String var1, InventoryItem var2) {
      if (var0 == null) {
         return Float.MAX_VALUE;
      } else if (var2 != null && itemFilterMatches(var0, var2)) {
         return isOnlyItemFilter(var0) ? -20000.0F : -18000.0F;
      } else {
         return isOnlyItemFilter(var0) ? Float.MAX_VALUE : roleMatchPenalty(var0, var1);
      }
   }

   public static FactionBase.StorageAssignment findDestination(FactionBase var0, InventoryItem var1, IsoNPC var2, NPCMoveTargets.Point var3) {
      if (var0 != null && var1 != null && var2 != null) {
         String var4 = SafehouseHaulerJob.classifyRole(var1);
         FactionBase.StorageAssignment var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var8 : var0.storageAssignments) {
            if (acceptsDeposit(var8, var4, var1)) {
               ItemContainer var9 = resolveStorage(var8);
               if (storageCanAccept(var9, var1, var2)) {
                  NPCMoveTargets.Point var10 = reachableStoragePoint(var2, var8);
                  if (var10 != null) {
                     float var11 = var10.x - (var3 != null ? var3.x : var2.getX());
                     float var12 = var10.y - (var3 != null ? var3.y : var2.getY());
                     float var13 = var11 * var11 + var12 * var12;
                     if (betterDestination(var8, var4, var1, var13, var5, var6)) {
                        var5 = var8;
                        var6 = var13;
                     }
                  }
               }
            }
         }

         return var5;
      } else {
         return null;
      }
   }

   public static boolean isStrictRoleImprovement(FactionBase.StorageAssignment var0, FactionBase.StorageAssignment var1, String var2) {
      return isStrictRoleImprovement(var0, var1, var2, null);
   }

   public static boolean isStrictRoleImprovement(FactionBase.StorageAssignment var0, FactionBase.StorageAssignment var1, String var2, InventoryItem var3) {
      if (var0 != null && var1 != null) {
         boolean var4 = var3 != null && itemFilterMatches(var1, var3);
         if (!var4 && !acceptsRole(var1, var2)) {
            return false;
         } else if (var3 != null && itemFilterMatches(var0, var3) && !var4) {
            return false;
         } else if (itemFilterMatches(var0, var3) && var4) {
            return isOnlyItemFilter(var1) && !isOnlyItemFilter(var0);
         } else if (hasRole(var0, "GENERAL")) {
            return true;
         } else if (!var4 && !acceptsRole(var0, var2)) {
            return true;
         } else {
            return var4 && !itemFilterMatches(var0, var3) ? true : destinationPenalty(var1, var2, var3) + 0.001F < destinationPenalty(var0, var2, var3);
         }
      } else {
         return false;
      }
   }

   public static final class CapacityProbe {
      private final IsoNPC actor;
      private final IdentityHashMap<ItemContainer, Float> weights = new IdentityHashMap<>();

      public CapacityProbe(IsoNPC var1) {
         this.actor = var1;
      }

      public boolean canAccept(ItemContainer var1, InventoryItem var2) {
         if (var1 != null && var2 != null) {
            IsoObject var3 = var1.getParent();
            if (var3 != null
               && !(var3 instanceof IsoGameCharacter)
               && !(var3 instanceof IsoDeadBody)
               && var1.getContainingItem() == null
               && var1.getVehiclePart() == null
               && !var1.hasWorldItem()
               && !"floor".equals(var1.getType())) {
               Float var4 = this.weights.get(var1);
               if (var4 == null) {
                  var4 = ItemContainer.floatingPointCorrection(var1.getCapacityWeight());
                  this.weights.put(var1, var4);
               }

               if (var4 + var2.getUnequippedWeight() > var1.getEffectiveCapacity(this.actor)) {
                  return false;
               }
            }

            return SafehouseStorageAccess.storageCanAccept(var1, var2, this.actor);
         } else {
            return false;
         }
      }
   }
}
