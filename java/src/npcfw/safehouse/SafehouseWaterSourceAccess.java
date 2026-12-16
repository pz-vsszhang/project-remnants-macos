package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import npcfw.core.IsoNPC;
import npcfw.inventory.NPCContainerAccess;
import npcfw.tasks.NPCMoveTargets;
import zombie.entity.components.fluids.FluidCategory;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;

public final class SafehouseWaterSourceAccess {
   private SafehouseWaterSourceAccess() {
   }

   public static IsoObject resolveSource(FactionBase.WaterSourceAssignment var0) {
      if (var0 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         IsoGridSquare var1 = IsoWorld.instance.currentCell.getGridSquare(var0.x, var0.y, var0.z);
         if (var1 != null && var1.getObjects() != null) {
            IsoObject var2 = objectAt(var1, var0.objectIndex);
            if (isUsableWaterSource(var2)) {
               return var2;
            } else {
               for (int var3 = 0; var3 < var1.getObjects().size(); var3++) {
                  IsoObject var4 = var1.getObjects().get(var3);
                  if (isUsableWaterSource(var4) && matchesSavedSource(var4, var0)) {
                     return var4;
                  }
               }

               for (int var5 = 0; var5 < var1.getObjects().size(); var5++) {
                  IsoObject var6 = var1.getObjects().get(var5);
                  if (isUsableWaterSource(var6)) {
                     return var6;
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

   public static boolean hasUsableSource(FactionBase var0) {
      if (var0 != null && var0.waterSources != null) {
         for (FactionBase.WaterSourceAssignment var2 : var0.waterSources) {
            if (resolveSource(var2) != null) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean hasUsableSource(FactionBase var0, SafehouseWaterSourceAccess.Usage var1) {
      if (var0 != null && var0.waterSources != null) {
         for (FactionBase.WaterSourceAssignment var3 : var0.waterSources) {
            if (allows(var3, var1) && usableFor(resolveSource(var3), var1)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean allows(FactionBase.WaterSourceAssignment var0, SafehouseWaterSourceAccess.Usage var1) {
      if (var0 != null && var1 != null) {
         switch (var1) {
            case COOKING:
               return var0.allowCooking;
            case DRINKING:
               return var0.allowDrinking;
            case BATHING:
               return var0.allowBathing;
            default:
               return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isAssigned(FactionBase var0, FactionBase.WaterSourceAssignment var1) {
      return var0 != null && var1 != null && var0.waterSources != null && var0.waterSources.contains(var1);
   }

   public static SafehouseWaterSourceAccess.SourceCandidate nearestUsableSource(FactionBase var0, IsoNPC var1, InventoryItem var2, NPCMoveTargets.Point var3) {
      return nearestUsableSource(var0, var1, var2, var3, null);
   }

   public static SafehouseWaterSourceAccess.SourceCandidate nearestUsableSource(
      FactionBase var0, IsoNPC var1, InventoryItem var2, NPCMoveTargets.Point var3, SafehouseWaterSourceAccess.Usage var4
   ) {
      if (var0 != null && var1 != null && var2 != null && var2.getFluidContainer() != null) {
         if (var0.waterSources != null && !var0.waterSources.isEmpty()) {
            float var5 = var3 != null ? var3.x : var1.getX();
            float var6 = var3 != null ? var3.y : var1.getY();
            ArrayList var7 = new ArrayList();
            Iterator var8 = var0.waterSources.iterator();

            while (true) {
               FactionBase.WaterSourceAssignment var9;
               IsoObject var10;
               while (true) {
                  if (!var8.hasNext()) {
                     return firstReachable(var7, var1, var3);
                  }

                  var9 = (FactionBase.WaterSourceAssignment)var8.next();
                  if (var4 == null || allows(var9, var4)) {
                     var10 = resolveSource(var9);
                     if (usableFor(var10, var4)) {
                        try {
                           if (!var10.canTransferFluidTo(var2.getFluidContainer())) {
                              continue;
                           }
                           break;
                        } catch (Throwable var12) {
                        }
                     }
                  }
               }

               var7.add(new SafehouseWaterSourceAccess.ScoredSource(var9, var10, approachScore(var10, var5, var6, var3)));
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static float approachScore(IsoObject var0, float var1, float var2, NPCMoveTargets.Point var3) {
      IsoGridSquare var4 = var0 != null ? var0.getSquare() : null;
      if (var4 == null) {
         return Float.MAX_VALUE;
      } else {
         float var5 = NPCMoveTargets.distanceSq(var1, var2, var4.getX() + 0.5F, var4.getY() + 0.5F);
         if (var3 != null && var3.z != var4.getZ()) {
            var5 += 64.0F * Math.abs(var3.z - var4.getZ());
         }

         return var5;
      }
   }

   private static SafehouseWaterSourceAccess.SourceCandidate firstReachable(
      ArrayList<SafehouseWaterSourceAccess.ScoredSource> var0, IsoNPC var1, NPCMoveTargets.Point var2
   ) {
      if (var0.isEmpty()) {
         return null;
      } else {
         var0.sort(Comparator.comparingDouble(var0x -> var0x.score));

         for (SafehouseWaterSourceAccess.ScoredSource var4 : var0) {
            if (var4.score != Float.MAX_VALUE) {
               NPCMoveTargets.Point var5 = NPCContainerAccess.bestReachableObjectInteractionPoint(var1, var4.object);
               if (var5 != null) {
                  return new SafehouseWaterSourceAccess.SourceCandidate(var4.assignment, var4.object, var5);
               }
            }
         }

         return null;
      }
   }

   public static SafehouseWaterSourceAccess.SourceCandidate nearestUsableSource(
      FactionBase var0, IsoNPC var1, NPCMoveTargets.Point var2, SafehouseWaterSourceAccess.Usage var3
   ) {
      if (var0 != null && var1 != null && var3 != null && var0.waterSources != null && !var0.waterSources.isEmpty()) {
         float var4 = var2 != null ? var2.x : var1.getX();
         float var5 = var2 != null ? var2.y : var1.getY();
         ArrayList var6 = new ArrayList();

         for (FactionBase.WaterSourceAssignment var8 : var0.waterSources) {
            if (allows(var8, var3)) {
               IsoObject var9 = resolveSource(var8);
               if (usableFor(var9, var3)) {
                  var6.add(new SafehouseWaterSourceAccess.ScoredSource(var8, var9, approachScore(var9, var4, var5, var2)));
               }
            }
         }

         return firstReachable(var6, var1, var2);
      } else {
         return null;
      }
   }

   public static boolean isSafeDrinkingSource(IsoObject var0) {
      if (!isUsableWaterSource(var0)) {
         return false;
      } else {
         try {
            if (!var0.hasFluid() || var0.getFluidAmount() <= 0.001F || var0.isTaintedWater()) {
               return false;
            }
         } catch (Throwable var3) {
            return false;
         }

         try {
            FluidContainer var1 = var0.getFluidContainer();
            if (var1 == null) {
               return var0.hasWater();
            } else if (var1.isEmpty() || var1.isTainted() || var1.isPoisonous()) {
               return false;
            } else {
               return !var1.isCategory(FluidCategory.Hazardous) && !var1.isCategory(FluidCategory.Alcoholic) ? var1.isWaterSource() : false;
            }
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static boolean usableFor(IsoObject var0, SafehouseWaterSourceAccess.Usage var1) {
      if (var0 == null) {
         return false;
      } else if (var1 == SafehouseWaterSourceAccess.Usage.DRINKING) {
         return isSafeDrinkingSource(var0);
      } else {
         try {
            return var0.getFluidAmount() > 0.001F;
         } catch (Throwable var3) {
            return false;
         }
      }
   }

   public static boolean canReachSource(IsoNPC var0, IsoObject var1) {
      return NPCContainerAccess.canReachObject(var0, var1);
   }

   public static boolean isUsableWaterSource(IsoObject var0) {
      return var0 == null ? false : SafehouseManager.getInstance().isSafehouseWaterSourceCandidate(var0);
   }

   private static IsoObject objectAt(IsoGridSquare var0, int var1) {
      if (var0 == null || var1 < 0 || var0.getObjects() == null) {
         return null;
      } else {
         return var1 >= var0.getObjects().size() ? null : var0.getObjects().get(var1);
      }
   }

   private static boolean matchesSavedSource(IsoObject var0, FactionBase.WaterSourceAssignment var1) {
      if (var0 != null && var1 != null) {
         String var2 = safeString(var0.getSpriteName());
         String var3 = safeString(var0.getObjectName());
         return !safeString(var1.spriteName).isEmpty() && safeString(var1.spriteName).equals(var2)
            || !safeString(var1.objectName).isEmpty() && safeString(var1.objectName).equals(var3);
      } else {
         return false;
      }
   }

   private static String safeString(String var0) {
      return var0 != null ? var0 : "";
   }

   private static final class ScoredSource {
      final FactionBase.WaterSourceAssignment assignment;
      final IsoObject object;
      final float score;

      ScoredSource(FactionBase.WaterSourceAssignment var1, IsoObject var2, float var3) {
         this.assignment = var1;
         this.object = var2;
         this.score = var3;
      }
   }

   public static final class SourceCandidate {
      public final FactionBase.WaterSourceAssignment assignment;
      public final IsoObject object;
      public final NPCMoveTargets.Point point;

      SourceCandidate(FactionBase.WaterSourceAssignment var1, IsoObject var2, NPCMoveTargets.Point var3) {
         this.assignment = var1;
         this.object = var2;
         this.point = var3;
      }
   }

   public static enum Usage {
      COOKING,
      DRINKING,
      BATHING;
   }
}
