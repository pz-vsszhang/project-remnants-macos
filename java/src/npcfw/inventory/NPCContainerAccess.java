package npcfw.inventory;

import java.util.ArrayList;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.tasks.NPCMoveTargets;
import org.joml.Vector3f;
import zombie.characters.IsoPlayer;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.seating.SeatingManager;

public final class NPCContainerAccess {
   private static final float CONTAINER_TOUCH_DIST_SQ = 2.1025002F;
   private static final float WORLD_ITEM_TOUCH_DIST_SQ = 2.4025F;
   private static final int[][] CARDINAL_OFFSETS = new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   private NPCContainerAccess() {
   }

   public static boolean canReachContainer(IsoPlayer var0, ItemContainer var1) {
      if (var0 != null && var1 != null && var1.getVehiclePart() != null) {
         zombie.vehicles.VehiclePart part = var1.getVehiclePart();
         return part.getItemContainer() == var1 && part.getVehicle().canAccessContainer(part.getIndex(),var0);
      }
      if (var0 != null && var1 != null) {
         try {
            if (var1.isInCharacterInventory(var0)) {
               return true;
            }
         } catch (Throwable var6) {
         }

         IsoGridSquare var2 = var0.getCurrentSquare();
         IsoGridSquare var3 = containerSquare(var1);
         if (!NPCMoveTargets.canInteractFrom(var2, var3)) {
            return false;
         } else {
            float var4 = var3.getX() + 0.5F;
            float var5 = var3.getY() + 0.5F;
            return distSq(var0.getX(), var0.getY(), var4, var5) <= 2.1025002F;
         }
      } else {
         return false;
      }
   }

   public static boolean canReachWorldItem(IsoPlayer var0, IsoWorldInventoryObject var1) {
      if (var0 != null && var1 != null) {
         IsoGridSquare var2 = var0.getCurrentSquare();
         IsoGridSquare var3 = var1.getSquare();
         if (!NPCMoveTargets.canInteractFrom(var2, var3)) {
            return false;
         } else {
            float var4 = worldItemX(var1, var3);
            float var5 = worldItemY(var1, var3);
            return distSq(var0.getX(), var0.getY(), var4, var5) <= 2.4025F;
         }
      } else {
         return false;
      }
   }

   public static boolean canReachObject(IsoPlayer var0, IsoObject var1) {
      if (var0 != null && var1 != null) {
         IsoGridSquare var2 = var0.getCurrentSquare();
         IsoGridSquare var3 = var1.getSquare();
         if (!NPCMoveTargets.canInteractFrom(var2, var3)) {
            return false;
         } else {
            float var4 = var3.getX() + 0.5F;
            float var5 = var3.getY() + 0.5F;
            return distSq(var0.getX(), var0.getY(), var4, var5) <= 2.1025002F;
         }
      } else {
         return false;
      }
   }

   public static NPCMoveTargets.Point bestContainerInteractionPoint(IsoPlayer var0, ItemContainer var1) {
      if (var1 != null && var1.getVehiclePart() != null) {
         zombie.vehicles.VehiclePart part = var1.getVehiclePart();
         zombie.iso.Vector2 point = part.getVehicle().getAreaCenter(part.getArea());
         return point == null ? null : new NPCMoveTargets.Point(point.x, point.y, NavGrid.levelOf(part.getVehicle()));
      }
      if (var0 == null || var1 == null) {
         return null;
      } else if (canReachContainer(var0, var1)) {
         return new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
      } else {
         IsoGridSquare var2 = containerSquare(var1);
         return var2 == null ? null : bestTouchPoint(var0, var2, false, var2.getX() + 0.5F, var2.getY() + 0.5F, false);
      }
   }

   public static NPCMoveTargets.Point bestReachableContainerInteractionPoint(IsoPlayer var0, ItemContainer var1) {
      if (var0 == null || var1 == null) {
         return null;
      } else if (canReachContainer(var0, var1)) {
         return new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
      } else {
         IsoGridSquare var2 = containerSquare(var1);
         return var2 == null ? null : bestTouchPoint(var0, var2, false, var2.getX() + 0.5F, var2.getY() + 0.5F, true);
      }
   }

   public static NPCMoveTargets.Point bestWorldItemInteractionPoint(IsoPlayer var0, IsoWorldInventoryObject var1) {
      if (var0 == null || var1 == null) {
         return null;
      } else if (canReachWorldItem(var0, var1)) {
         return new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
      } else {
         IsoGridSquare var2 = var1.getSquare();
         return var2 == null ? null : bestTouchPoint(var0, var2, true, worldItemX(var1, var2), worldItemY(var1, var2), false);
      }
   }

   public static NPCMoveTargets.Point bestObjectInteractionPoint(IsoPlayer var0, IsoObject var1) {
      if (var0 == null || var1 == null) {
         return null;
      } else if (canReachObject(var0, var1)) {
         return new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
      } else {
         IsoGridSquare var2 = var1.getSquare();
         return var2 == null ? null : bestTouchPoint(var0, var2, false, var2.getX() + 0.5F, var2.getY() + 0.5F, false);
      }
   }

   public static NPCMoveTargets.Point bestSeatInteractionPoint(IsoPlayer var0, IsoObject var1) {
      return bestSeatInteractionPoint(var0, var1, false);
   }

   public static NPCMoveTargets.Point bestPathConfirmedSeatInteractionPoint(IsoPlayer var0, IsoObject var1) {
      return bestSeatInteractionPoint(var0, var1, true);
   }

   private static NPCMoveTargets.Point bestSeatInteractionPoint(IsoPlayer var0, IsoObject var1, boolean var2) {
      if (var0 != null && var1 != null && var1.getSquare() != null) {
         SeatingManager var3 = SeatingManager.getInstance();
         if (var3 != null && var3.getTilePositionCount(var1) > 0) {
            ArrayList<NPCMoveTargets.Point> var4 = new ArrayList();

            for (String var8 : new String[]{"N", "S", "W", "E"}) {
               for (String var12 : new String[]{"Front", "Left", "Right"}) {
                  Vector3f var13 = new Vector3f();

                  boolean var14;
                  try {
                     var14 = var3.getAdjacentPosition(var0, var1, var8, var12, "sitonfurniture", "SitOnFurniture" + var12, var13);
                  } catch (Throwable var17) {
                     var14 = false;
                  }

                  if (var14) {
                     int var15 = var1.getSquare().getZ();
                     IsoGridSquare var16 = getSquare((int)Math.floor(var13.x), (int)Math.floor(var13.y), var15);
                     if (NavGrid.isNavigationFloor(var16)) {
                        var4.add(new NPCMoveTargets.Point(var13.x, var13.y, var15));
                     }
                  }
               }
            }

            var4.sort((var1x, var2x) -> Float.compare(distSq(var0.getX(), var0.getY(), var1x.x, var1x.y), distSq(var0.getX(), var0.getY(), var2x.x, var2x.y)));

            for (NPCMoveTargets.Point var19 : var4) {
               if (!var2 || hasPath(var0, var19)) {
                  return var19;
               }
            }

            return null;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   public static NPCMoveTargets.Point bestReachableObjectInteractionPoint(IsoPlayer var0, IsoObject var1) {
      if (var0 == null || var1 == null) {
         return null;
      } else if (canReachObject(var0, var1)) {
         return new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
      } else {
         IsoGridSquare var2 = var1.getSquare();
         return var2 == null ? null : bestTouchPoint(var0, var2, false, var2.getX() + 0.5F, var2.getY() + 0.5F, true);
      }
   }

   public static NPCMoveTargets.Point bestPathConfirmedObjectInteractionPoint(IsoPlayer var0, IsoObject var1) {
      if (var0 == null || var1 == null) {
         return null;
      } else if (canReachObject(var0, var1)) {
         return new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
      } else {
         IsoGridSquare var2 = var1.getSquare();
         return var2 == null ? null : bestTouchPoint(var0, var2, false, var2.getX() + 0.5F, var2.getY() + 0.5F, true);
      }
   }

   public static IsoGridSquare containerSquare(ItemContainer var0) {
      if (var0 == null) {
         return null;
      } else {
         ItemContainer var1 = var0.getOutermostContainer();
         if (var1 != null) {
            var0 = var1;
         }

         try {
            IsoGridSquare var2 = var0.getSquare();
            if (var2 != null) {
               return var2;
            }
         } catch (Throwable var6) {
         }

         try {
            IsoGridSquare var7 = var0.getSourceGrid();
            if (var7 != null) {
               return var7;
            }
         } catch (Throwable var5) {
         }

         try {
            IsoObject var8 = var0.getParent();
            if (var8 != null && var8.getSquare() != null) {
               return var8.getSquare();
            }
         } catch (Throwable var4) {
         }

         try {
            IsoWorldInventoryObject var9 = var0.getWorldItem();
            if (var9 != null && var9.getSquare() != null) {
               return var9.getSquare();
            }
         } catch (Throwable var3) {
         }

         return null;
      }
   }

   private static NPCMoveTargets.Point bestTouchPoint(IsoPlayer var0, IsoGridSquare var1, boolean var2, float var3, float var4, boolean var5) {
      if (var1 == null) {
         return null;
      } else {
         ArrayList<NPCMoveTargets.Point> var6 = new ArrayList(5);
         if (var2) {
            NPCMoveTargets.Point var7 = pointIfStandable(var0, var1.getX(), var1.getY(), var1.getZ());
            if (var7 != null) {
               var6.add(var7);
            }
         }

         for (int[] var10 : CARDINAL_OFFSETS) {
            int var11 = var1.getX() + var10[0];
            int var12 = var1.getY() + var10[1];
            int var13 = var1.getZ();
            NPCMoveTargets.Point var14 = pointIfStandable(var0, var11, var12, var13);
            if (var14 != null) {
               IsoGridSquare var15 = getSquare(var11, var12, var13);
               if (NPCMoveTargets.canInteractFrom(var15, var1)) {
                  var6.add(var14);
               }
            }
         }

         var6.sort(
            (var1x, var2x) -> Float.compare(
               NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1x.x, var1x.y), NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var2x.x, var2x.y)
            )
         );

         for (NPCMoveTargets.Point var18 : var6) {
            if (!var5 || hasPath(var0, var18)) {
               return var18;
            }
         }

         return null;
      }
   }

   private static boolean hasPath(IsoPlayer var0, NPCMoveTargets.Point var1) {
      if (var0 != null && var1 != null) {
         int var2 = (int)Math.floor(var0.getX());
         int var3 = (int)Math.floor(var0.getY());
         int var4 = currentZ(var0);
         int var5 = (int)Math.floor(var1.x);
         int var6 = (int)Math.floor(var1.y);
         if (var2 == var5 && var3 == var6 && var4 == var1.z) {
            return true;
         } else {
            try {
               return NPCPathfinder.canPlanRoute(var0, var2, var3, var4, var5, var6, var1.z);
            } catch (Throwable var8) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static NPCMoveTargets.Point pointIfStandable(IsoPlayer var0, int var1, int var2, int var3) {
      IsoGridSquare var4 = getSquare(var1, var2, var3);
      if (var4 == null) {
         return null;
      } else {
         boolean var5 = (int)Math.floor(var0.getX()) == var1 && (int)Math.floor(var0.getY()) == var2 && currentZ(var0) == var3;
         if (!var5 && !var4.isFree(true)) {
            return null;
         } else {
            try {
               if (!var5 && !var0.canStandAt(var1 + 0.5F, var2 + 0.5F, var3)) {
                  return null;
               }
            } catch (Throwable var7) {
               if (!var5 && !var4.hasFloor()) {
                  return null;
               }
            }

            return new NPCMoveTargets.Point(var1 + 0.5F, var2 + 0.5F, var3);
         }
      }
   }

   private static IsoGridSquare getSquare(int var0, int var1, int var2) {
      return IsoWorld.instance != null && IsoWorld.instance.currentCell != null ? IsoWorld.instance.currentCell.getGridSquare(var0, var1, var2) : null;
   }

   private static int currentZ(IsoPlayer var0) {
      return (int)Math.floor(var0.getZ());
   }

   private static float finite(float var0, float var1) {
      return Float.isFinite(var0) ? var0 : var1;
   }

   private static float worldItemX(IsoWorldInventoryObject var0, IsoGridSquare var1) {
      float var2 = var1.getX() + 0.5F;
      float var3 = finite(var0.getWorldPosX(), var2);
      return var3 >= var1.getX() - 0.25F && var3 <= var1.getX() + 1.25F ? var3 : var2;
   }

   private static float worldItemY(IsoWorldInventoryObject var0, IsoGridSquare var1) {
      float var2 = var1.getY() + 0.5F;
      float var3 = finite(var0.getWorldPosY(), var2);
      return var3 >= var1.getY() - 0.25F && var3 <= var1.getY() + 1.25F ? var3 : var2;
   }

   private static float distSq(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }
}
