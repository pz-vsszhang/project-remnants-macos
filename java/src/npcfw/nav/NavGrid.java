package npcfw.nav;

import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.iso.SpriteDetails.IsoObjectType;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWindow;
import zombie.iso.objects.IsoWindowFrame;
import zombie.pathfind.PolygonalMap2;
import zombie.vehicles.BaseVehicle;

public final class NavGrid {
   public static final int DOOR_PENALTY = 5;
   public static final int LOW_FENCE_PENALTY = 25;
   public static final int WINDOW_PENALTY = 45;
   public static final int CLOSED_WINDOW_PENALTY = 65;
   public static final int TALL_FENCE_PENALTY = 120;
   public static final int GARAGE_DOOR_PENALTY = 40;
   public static final int EDGE_BLOCKED = -1;
   public static final int DOOR_BLOCKED = -1;
   private static final int STAIR_FENCE_GUARD_RADIUS = 1;
   private static final float VEHICLE_BODY_HALF_WIDTH = 0.22F;

   private NavGrid() {
   }

   public static IsoGridSquare getSquare(int var0, int var1, int var2) {
      IsoWorld var3 = IsoWorld.instance;
      if (var3 == null) {
         return null;
      } else {
         IsoCell var4 = var3.getCell();
         return var4 == null ? null : var4.getGridSquare(var0, var1, var2);
      }
   }

   public static int levelOf(IsoMovingObject var0) {
      if (var0 == null) {
         return 0;
      } else {
         IsoGridSquare var1 = var0.getCurrentSquare();
         return var1 != null ? var1.getZ() : levelOf(var0.getZ());
      }
   }

   public static int levelOf(float var0) {
      return !Float.isFinite(var0) ? 0 : (int)Math.floor(var0);
   }

   public static float surfaceHeight(float var0, float var1, int var2) {
      IsoGridSquare var3 = getSquare((int)Math.floor(var0), (int)Math.floor(var1), var2);
      return var3 == null ? var2 : var3.getApparentZ(var0 - var3.getX(), var1 - var3.getY());
   }

   public static boolean sameStairFlight(IsoGridSquare var0, IsoGridSquare var1) {
      IsoGridSquare var2 = staircaseTopForSurface(var0);
      return var2 != null && var2 == staircaseTopForSurface(var1);
   }

   public static boolean isWalkable(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else if (var0.isSolid() || var0.isSolidTrans()) {
         return false;
      } else if (var0.HasTree()) {
         return false;
      } else {
         return !var0.haveFire() && !var0.hasFireObject() && !var0.hasLitCampfire() ? var0.TreatAsSolidFloor() : false;
      }
   }

   public static boolean isNavigationFloor(IsoGridSquare var0) {
      return isWalkable(var0) && !var0.HasStairs();
   }

   public static boolean canStep(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else if (!isWalkable(var1)) {
         return false;
      } else if (var0.getZ() != var1.getZ()) {
         return false;
      } else {
         int var2 = var1.getX() - var0.getX();
         int var3 = var1.getY() - var0.getY();
         if (Math.abs(var2) <= 1 && Math.abs(var3) <= 1) {
            NavGrid.FenceKind var4 = fenceEdgeKind(var0, var1);
            boolean var5 = var4 == NavGrid.FenceKind.LOW;
            boolean var6 = var4 == NavGrid.FenceKind.TALL;
            boolean var7 = var0.getDoorTo(var1) != null;
            boolean var8 = windowEdgeObject(var0, var1) != null;
            boolean var9 = garageDoorTo(var0, var1) != null;
            boolean var10 = var7 || var5 || var6 || var8 || var9;
            boolean var11 = var0.HasStairs() || var1.HasStairs();
            if (var8 && windowEdgeCost(null, var0, var1) == -1) {
               return false;
            } else if (var9 && garageDoorEdgeCost(null, var0, var1) == -1) {
               return false;
            } else if (var11 && !isAlignedStairStep(var0, var1, var2, var3)) {
               return false;
            } else if (var5 && isUnsafeLowFenceEdge(var0, var1)) {
               return false;
            } else if (var6 && isUnsafeTallFenceEdge(var0, var1)) {
               return false;
            } else if (!var10 && var0.isWallTo(var1)) {
               return false;
            } else if (!var8 && var0.isWindowBlockedTo(var1)) {
               return false;
            } else if (var0.isStairBlockedTo(var1)) {
               return false;
            } else {
               if (var2 != 0 && var3 != 0) {
                  IsoGridSquare var12 = getSquare(var0.getX() + var2, var0.getY(), var0.getZ());
                  IsoGridSquare var13 = getSquare(var0.getX(), var0.getY() + var3, var0.getZ());
                  if (!isWalkable(var12) || !isWalkable(var13)) {
                     return false;
                  }

                  if (cornerWallBlocked(var0, var12) || cornerWallBlocked(var0, var13)) {
                     return false;
                  }

                  if (cornerWallBlocked(var12, var1) || cornerWallBlocked(var13, var1)) {
                     return false;
                  }
               }

               if (!var10 && !var11) {
                  float var16 = var0.getX() + 0.5F;
                  float var18 = var0.getY() + 0.5F;
                  float var14 = var1.getX() + 0.5F;
                  float var15 = var1.getY() + 0.5F;
                  if (lineBlockedIgnoringDoors(var16, var18, var14, var15, var0.getZ())) {
                     return false;
                  }
               }

               float var17 = var0.getX() + 0.5F;
               float var19 = var0.getY() + 0.5F;
               float var20 = var1.getX() + 0.5F;
               float var21 = var1.getY() + 0.5F;
               return !VehicleAccess.corridorIntersectsVehicle(var17, var19, var20, var21, var0.getZ(), null, 0.22F);
            }
         } else {
            return false;
         }
      }
   }

   private static boolean isAlignedStairStep(IsoGridSquare var0, IsoGridSquare var1, int var2, int var3) {
      boolean var4 = var0.HasStairsNorth() || var1.HasStairsNorth();
      boolean var5 = var0.HasStairsWest() || var1.HasStairsWest();
      if (var4 && var5) {
         return false;
      } else if (!var4 || var2 == 0 && Math.abs(var3) == 1) {
         if (!var5 || var3 == 0 && Math.abs(var2) == 1) {
            boolean var6 = var0.HasStairs();
            boolean var7 = var1.HasStairs();
            if (var6 && var7) {
               return var0.isSameStaircase(var1.getX(), var1.getY(), var1.getZ());
            } else if (!var6 && var7) {
               if (var1.has(IsoObjectType.stairsBN)) {
                  return var0.getX() == var1.getX() && var0.getY() == var1.getY() + 1;
               } else {
                  return !var1.has(IsoObjectType.stairsBW) ? false : var0.getX() == var1.getX() + 1 && var0.getY() == var1.getY();
               }
            } else if (!var6 || var7) {
               return var2 == 0 || var3 == 0;
            } else if (var0.has(IsoObjectType.stairsBN)) {
               return var1.getX() == var0.getX() && var1.getY() == var0.getY() + 1;
            } else {
               return !var0.has(IsoObjectType.stairsBW) ? false : var1.getX() == var0.getX() + 1 && var1.getY() == var0.getY();
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean cornerWallBlocked(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 == null || var1 == null) {
         return true;
      } else {
         return requiresInteraction(var0, var1) ? true : var0.isWallTo(var1) || var0.isWindowBlockedTo(var1) || var0.isStairBlockedTo(var1);
      }
   }

   public static int doorEdgeCost(IsoGridSquare var0, IsoGridSquare var1) {
      return doorEdgeCost(null, var0, var1);
   }

   public static int doorEdgeCost(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      if (var1 != null && var2 != null) {
         IsoObject var3 = var1.getDoorTo(var2);
         if (var3 == null) {
            return 0;
         } else if (var3 instanceof IsoDoor) {
            IsoDoor var5 = (IsoDoor)var3;
            if (var5.IsOpen()) {
               return 0;
            } else {
               return doorBlocked(var0, var1, var5) ? -1 : 5;
            }
         } else if (var3 instanceof IsoThumpable) {
            IsoThumpable var4 = (IsoThumpable)var3;
            if (!var4.isDoor()) {
               return 0;
            } else if (var4.IsOpen()) {
               return 0;
            } else {
               return doorBlocked(var0, var1, var4) ? -1 : 5;
            }
         } else {
            return 5;
         }
      } else {
         return 0;
      }
   }

   static IsoObject garageDoorTo(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null && var0.getZ() == var1.getZ()) {
         int var2 = var1.getX() - var0.getX();
         int var3 = var1.getY() - var0.getY();
         if (Math.abs(var2) <= 1 && Math.abs(var3) <= 1 && (var2 == 0 || var3 == 0)) {
            IsoObject var4 = var0.getGarageDoor(true);
            if (var4 != null && var3 != 0) {
               return var4;
            } else {
               IsoObject var5 = var0.getGarageDoor(false);
               return var5 != null && var2 != 0 ? var5 : null;
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   static int garageDoorEdgeCost(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      IsoObject var3 = garageDoorTo(var1, var2);
      if (var3 == null) {
         return 0;
      } else {
         try {
            if (var3 instanceof IsoDoor && ((IsoDoor)var3).IsOpen()) {
               return 0;
            }

            if (var3 instanceof IsoThumpable && ((IsoThumpable)var3).IsOpen()) {
               return 0;
            }
         } catch (Throwable var5) {
            return 40;
         }

         return garageDoorBlocked(var0, var1, var3) ? -1 : 40;
      }
   }

   static boolean garageDoorBlocked(IsoPlayer var0, IsoGridSquare var1, IsoObject var2) {
      try {
         if (var2 instanceof IsoDoor) {
            return doorBlocked(var0, var1, (IsoDoor)var2);
         } else {
            return var2 instanceof IsoThumpable ? doorBlocked(var0, var1, (IsoThumpable)var2) : false;
         }
      } catch (Throwable var4) {
         return true;
      }
   }

   private static boolean doorBlocked(IsoPlayer var0, IsoGridSquare var1, IsoDoor var2) {
      if (var2 == null) {
         return false;
      } else if (!var2.isBarricaded() && !var2.isObstructed()) {
         boolean var3 = isExterior(var1);
         boolean var4 = var2.getProperties() != null && var2.getProperties().has("forceLocked");
         if (!var3 && !var4) {
            return false;
         } else if (var4) {
            return !hasKey(var0, var2.getKeyId());
         } else if (var2.isLockedByKey()) {
            return !hasKey(var0, var2.getKeyId());
         } else {
            return var2.isLocked() && var3 ? !hasKey(var0, var2.getKeyId()) : false;
         }
      } else {
         return true;
      }
   }

   private static boolean doorBlocked(IsoPlayer var0, IsoGridSquare var1, IsoThumpable var2) {
      if (var2 == null) {
         return false;
      } else if (var2.isBarricaded() || var2.isObstructed()) {
         return true;
      } else if (var2.getLockedByCode() > 0) {
         return true;
      } else {
         boolean var3 = isExterior(var1);
         if (!var3 && !var2.isLockedByPadlock()) {
            return false;
         } else if (var2.isLockedByPadlock()) {
            return !hasKey(var0, var2.getKeyId());
         } else if (var2.isLockedByKey()) {
            return !hasKey(var0, var2.getKeyId());
         } else {
            return var2.isLocked() && var3 ? !hasKey(var0, var2.getKeyId()) : false;
         }
      }
   }

   public static boolean isBeyondEdge(float var0, float var1, int var2, int var3, int var4, int var5) {
      int var6 = var4 - var2;
      int var7 = var5 - var3;
      if (Math.abs(var6) + Math.abs(var7) != 1) {
         return false;
      } else {
         float var8 = (var2 + var4 + 1.0F) * 0.5F;
         float var9 = (var3 + var5 + 1.0F) * 0.5F;
         return (var0 - var8) * var6 + (var1 - var9) * var7 > 0.0F;
      }
   }

   public static NavGrid.FenceKind fenceEdgeKind(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         int var2 = var1.getX() - var0.getX();
         int var3 = var1.getY() - var0.getY();
         if (var2 != 0 && var3 != 0) {
            return NavGrid.FenceKind.NONE;
         } else {
            if (var3 != 0) {
               IsoGridSquare var4 = var3 > 0 ? var1 : var0;
               if (var4.getProperties().has(IsoFlagType.HoppableN)) {
                  return NavGrid.FenceKind.LOW;
               }

               if (var4.getProperties().has(IsoFlagType.TallHoppableN)) {
                  return NavGrid.FenceKind.TALL;
               }
            } else {
               IsoGridSquare var5 = var2 > 0 ? var1 : var0;
               if (var5.getProperties().has(IsoFlagType.HoppableW)) {
                  return NavGrid.FenceKind.LOW;
               }

               if (var5.getProperties().has(IsoFlagType.TallHoppableW)) {
                  return NavGrid.FenceKind.TALL;
               }
            }

            return NavGrid.FenceKind.NONE;
         }
      } else {
         return NavGrid.FenceKind.NONE;
      }
   }

   public static boolean hasFenceBetween(IsoMovingObject var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null && levelOf(var0) == levelOf(var1)) {
         float var2 = var0.getX();
         float var3 = var0.getY();
         float var4 = var1.getX();
         float var5 = var1.getY();
         int var6 = (int)Math.floor(var2);
         int var7 = (int)Math.floor(var3);
         int var8 = (int)Math.floor(var4);
         int var9 = (int)Math.floor(var5);
         if (var6 == var8 && var7 == var9) {
            return false;
         } else {
            float var10 = var4 - var2;
            float var11 = var5 - var3;
            int var12 = var10 > 0.0F ? 1 : (var10 < 0.0F ? -1 : 0);
            int var13 = var11 > 0.0F ? 1 : (var11 < 0.0F ? -1 : 0);
            float var14 = var12 == 0 ? Float.POSITIVE_INFINITY : Math.abs(1.0F / var10);
            float var15 = var13 == 0 ? Float.POSITIVE_INFINITY : Math.abs(1.0F / var11);
            float var16 = var12 > 0
               ? ((float)Math.floor(var2) + 1.0F - var2) / var10
               : (var12 < 0 ? (var2 - (float)Math.floor(var2)) / -var10 : Float.POSITIVE_INFINITY);
            float var17 = var13 > 0
               ? ((float)Math.floor(var3) + 1.0F - var3) / var11
               : (var13 < 0 ? (var3 - (float)Math.floor(var3)) / -var11 : Float.POSITIVE_INFINITY);
            int var18 = levelOf(var0);
            int var19 = Math.abs(var8 - var6) + Math.abs(var9 - var7) + 4;

            while (var19-- > 0 && (var6 != var8 || var7 != var9)) {
               IsoGridSquare var20 = getSquare(var6, var7, var18);
               if (var16 < var17) {
                  IsoGridSquare var25 = getSquare(var6 + var12, var7, var18);
                  if (fenceEdgeKind(var20, var25) != NavGrid.FenceKind.NONE) {
                     return true;
                  }

                  var6 += var12;
                  var16 += var14;
               } else if (var17 < var16) {
                  IsoGridSquare var24 = getSquare(var6, var7 + var13, var18);
                  if (fenceEdgeKind(var20, var24) != NavGrid.FenceKind.NONE) {
                     return true;
                  }

                  var7 += var13;
                  var17 += var15;
               } else {
                  IsoGridSquare var21 = getSquare(var6 + var12, var7, var18);
                  IsoGridSquare var22 = getSquare(var6, var7 + var13, var18);
                  IsoGridSquare var23 = getSquare(var6 + var12, var7 + var13, var18);
                  if (fenceEdgeKind(var20, var21) != NavGrid.FenceKind.NONE
                     || fenceEdgeKind(var20, var22) != NavGrid.FenceKind.NONE
                     || fenceEdgeKind(var21, var23) != NavGrid.FenceKind.NONE
                     || fenceEdgeKind(var22, var23) != NavGrid.FenceKind.NONE) {
                     return true;
                  }

                  var6 += var12;
                  var7 += var13;
                  var16 += var14;
                  var17 += var15;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   public static int fenceEdgeCost(IsoGridSquare var0, IsoGridSquare var1) {
      NavGrid.FenceKind var2 = fenceEdgeKind(var0, var1);
      if (var2 == NavGrid.FenceKind.LOW) {
         return 25;
      } else if (var2 == NavGrid.FenceKind.TALL) {
         return isUnsafeTallFenceEdge(var0, var1) ? -1 : 120;
      } else {
         return 0;
      }
   }

   public static IsoObject windowEdgeObject(IsoGridSquare var0, IsoGridSquare var1) {
      if (!isCardinalNeighbor(var0, var1)) {
         return null;
      } else {
         IsoWindow var2 = var0.getWindowTo(var1);
         if (var2 != null) {
            return var2;
         } else {
            IsoThumpable var3 = var0.getWindowThumpableTo(var1);
            if (var3 != null && var3.isWindow()) {
               return var3;
            } else {
               IsoWindowFrame var4 = var0.getWindowFrameTo(var1);
               return var4 != null ? var4 : null;
            }
         }
      }
   }

   public static int windowEdgeCost(IsoGridSquare var0, IsoGridSquare var1) {
      return windowEdgeCost(null, var0, var1);
   }

   public static int windowEdgeCost(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      IsoObject var3 = windowEdgeObject(var1, var2);
      if (var3 == null) {
         return 0;
      } else if (var0 instanceof IsoNPC
         && NPCManager.isBaseResident((IsoNPC)var0)
         && ((IsoNPC)var0).getBlackboard() != null
         && ((IsoNPC)var0).getBlackboard().getBool("inCombat", false)) {
         return -1;
      } else if (!isSafeWindowTraversal(var1, var2)) {
         return -1;
      } else if (NavInteract.isWindowTemporarilyBlocked(var0, var3)) {
         return -1;
      } else if (var3 instanceof IsoWindow) {
         IsoWindow var6 = (IsoWindow)var3;
         if (isUsableOpenWindow(var6)) {
            return 45;
         } else {
            return isOpenableWindowFrom(var1, var6) ? 65 : -1;
         }
      } else if (var3 instanceof IsoThumpable) {
         IsoThumpable var5 = (IsoThumpable)var3;
         return var5.canClimbThrough(actorForCurrentEdge(var0, var1)) ? 45 : -1;
      } else if (var3 instanceof IsoWindowFrame) {
         IsoWindowFrame var4 = (IsoWindowFrame)var3;
         return var4.canClimbThrough(actorForCurrentEdge(var0, var1)) ? 45 : -1;
      } else {
         return -1;
      }
   }

   public static boolean isSafeWindowTraversal(IsoGridSquare var0, IsoGridSquare var1) {
      if (!isCardinalNeighbor(var0, var1)) {
         return false;
      } else if (var0.getZ() > 0 || var1.getZ() > 0) {
         return false;
      } else {
         return isNavigationFloor(var0) && isNavigationFloor(var1) ? !var0.has(IsoFlagType.water) && !var1.has(IsoFlagType.water) : false;
      }
   }

   public static boolean requiresInteraction(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else if (var0.getDoorTo(var1) != null) {
         return true;
      } else if (garageDoorTo(var0, var1) != null) {
         return true;
      } else {
         return fenceEdgeKind(var0, var1) != NavGrid.FenceKind.NONE ? true : windowEdgeObject(var0, var1) != null;
      }
   }

   public static boolean isUnsafeLowFenceEdge(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         if (fenceEdgeKind(var0, var1) != NavGrid.FenceKind.LOW) {
            return false;
         } else if (var0.getZ() > 0 || var1.getZ() > 0) {
            return true;
         } else {
            return !var1.TreatAsSolidFloor() ? true : isStairRelated(var0) || isStairRelated(var1);
         }
      } else {
         return true;
      }
   }

   public static boolean isUnsafeTallFenceEdge(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         if (fenceEdgeKind(var0, var1) != NavGrid.FenceKind.TALL) {
            return false;
         } else if (var0.getZ() > 0 || var1.getZ() > 0) {
            return true;
         } else if (!var1.TreatAsSolidFloor()) {
            return true;
         } else if (isStairRelated(var0) || isStairRelated(var1)) {
            return true;
         } else if (var0.haveRoof || var1.haveRoof) {
            return true;
         } else {
            return var0.getBuilding() == null && var1.getBuilding() == null ? var1.isSolid() || var1.isSolidTrans() : true;
         }
      } else {
         return true;
      }
   }

   private static boolean isUsableOpenWindow(IsoWindow var0) {
      if (var0 == null || var0.isInvincible() || var0.isBarricaded()) {
         return false;
      } else {
         return var0.isSmashed() && !var0.isGlassRemoved() ? false : var0.IsOpen() || var0.isDestroyed();
      }
   }

   private static boolean isOpenableWindowFrom(IsoGridSquare var0, IsoWindow var1) {
      if (var1 == null || var0 == null) {
         return false;
      } else if (var1.isInvincible() || var1.isBarricaded() || var1.isPermaLocked()) {
         return false;
      } else {
         return !var1.IsOpen() && !var1.isDestroyed() && var1.getHealth() > 0 ? !var1.isLocked() || !isExterior(var0) : false;
      }
   }

   private static boolean isCardinalNeighbor(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         int var2 = var1.getX() - var0.getX();
         int var3 = var1.getY() - var0.getY();
         return var0.getZ() == var1.getZ() && Math.abs(var2) + Math.abs(var3) == 1;
      } else {
         return false;
      }
   }

   private static boolean isExterior(IsoGridSquare var0) {
      return var0 != null && var0.has(IsoFlagType.exterior);
   }

   private static boolean hasKey(IsoPlayer var0, int var1) {
      return var0 != null && var1 != -1 && var0.getInventory() != null ? var0.getInventory().haveThisKeyId(var1) != null : false;
   }

   private static IsoPlayer actorForCurrentEdge(IsoPlayer var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         return var0.getCurrentSquare() == var1 ? var0 : null;
      } else {
         return null;
      }
   }

   private static boolean isStairRelated(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else if (isStairTraversalSquare(var0)) {
         return true;
      } else {
         int var1 = var0.getX();
         int var2 = var0.getY();
         int var3 = var0.getZ();

         for (int var4 = -1; var4 <= 1; var4++) {
            for (int var5 = -1; var5 <= 1; var5++) {
               if ((var5 != 0 || var4 != 0) && isStairTraversalSquare(getSquare(var1 + var5, var2 + var4, var3))) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   public static boolean isStairTraversalSquare(IsoGridSquare var0) {
      return var0 != null && var0.HasStairs();
   }

   public static boolean isStair(IsoGridSquare var0) {
      return var0 != null && var0.HasStairs();
   }

   public static IsoGridSquare stairUp(IsoGridSquare var0) {
      if (var0 == null) {
         return null;
      } else {
         IsoGridSquare var1;
         if (var0.HasStairTopNorth()) {
            var1 = getSquare(var0.getX(), var0.getY() - 1, var0.getZ() + 1);
         } else {
            if (!var0.HasStairTopWest()) {
               return null;
            }

            var1 = getSquare(var0.getX() - 1, var0.getY(), var0.getZ() + 1);
         }

         return isWalkable(var1) ? var1 : null;
      }
   }

   public static IsoGridSquare stairDown(IsoGridSquare var0) {
      if (var0 == null) {
         return null;
      } else {
         IsoGridSquare var1 = getSquare(var0.getX(), var0.getY() + 1, var0.getZ() - 1);
         if (var1 != null && var1.HasStairTopNorth()) {
            return var1;
         } else {
            IsoGridSquare var2 = getSquare(var0.getX() + 1, var0.getY(), var0.getZ() - 1);
            return var2 != null && var2.HasStairTopWest() ? var2 : null;
         }
      }
   }

   public static IsoGridSquare stairBottomApproach(IsoGridSquare var0) {
      IsoGridSquare var1 = staircaseTop(var0);
      if (!completeStair(var1)) {
         return null;
      } else {
         IsoGridSquare var2;
         if (var1.HasStairTopNorth()) {
            var2 = getSquare(var1.getX(), var1.getY() + 3, var1.getZ());
         } else {
            if (!var1.HasStairTopWest()) {
               return null;
            }

            var2 = getSquare(var1.getX() + 3, var1.getY(), var1.getZ());
         }

         return isNavigationFloor(var2) ? var2 : null;
      }
   }

   public static IsoGridSquare stairUpperLanding(IsoGridSquare var0) {
      IsoGridSquare var1 = staircaseTop(var0);
      return completeStair(var1) ? stairUp(var1) : null;
   }

   private static boolean completeStair(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else {
         boolean var1 = var0.HasStairTopNorth();
         if (!var1 && !var0.HasStairTopWest()) {
            return false;
         } else {
            IsoGridSquare var2 = getSquare(var0.getX() + (var1 ? 0 : 1), var0.getY() + (var1 ? 1 : 0), var0.getZ());
            IsoGridSquare var3 = getSquare(var0.getX() + (var1 ? 0 : 2), var0.getY() + (var1 ? 2 : 0), var0.getZ());
            return var2 != null
               && var3 != null
               && var2.has(var1 ? IsoObjectType.stairsMN : IsoObjectType.stairsMW)
               && var3.has(var1 ? IsoObjectType.stairsBN : IsoObjectType.stairsBW)
               && isWalkable(var0)
               && isWalkable(var2)
               && isWalkable(var3)
               && canStep(var3, var2)
               && canStep(var2, var0);
         }
      }
   }

   public static IsoGridSquare stairLandingAbove(IsoGridSquare var0) {
      if (!isNavigationFloor(var0)) {
         return null;
      } else {
         IsoGridSquare var1 = getSquare(var0.getX(), var0.getY() - 1, var0.getZ());
         if (var1 != null && var1.has(IsoObjectType.stairsBN)) {
            IsoGridSquare var2 = staircaseTop(var1);
            IsoGridSquare var3 = stairBottomApproach(var2);
            if (sameSquare(var0, var3)) {
               return stairUp(var2);
            }
         }

         IsoGridSquare var5 = getSquare(var0.getX() - 1, var0.getY(), var0.getZ());
         if (var5 != null && var5.has(IsoObjectType.stairsBW)) {
            IsoGridSquare var6 = staircaseTop(var5);
            IsoGridSquare var4 = stairBottomApproach(var6);
            if (sameSquare(var0, var4)) {
               return stairUp(var6);
            }
         }

         return null;
      }
   }

   public static IsoGridSquare stairApproachBelow(IsoGridSquare var0) {
      if (!isNavigationFloor(var0)) {
         return null;
      } else {
         IsoGridSquare var1 = stairDown(var0);
         return var1 != null ? stairBottomApproach(var1) : null;
      }
   }

   public static IsoGridSquare staircaseTopForSurface(IsoGridSquare var0) {
      if (var0 == null) {
         return null;
      } else if (var0.HasStairs()) {
         return staircaseTop(var0);
      } else {
         IsoGridSquare var1 = stairDown(var0);
         if (var1 != null) {
            return var1;
         } else {
            IsoGridSquare var2 = stairLandingAbove(var0);
            return var2 != null ? stairDown(var2) : null;
         }
      }
   }

   private static IsoGridSquare staircaseTop(IsoGridSquare var0) {
      if (var0 == null || !var0.HasStairs()) {
         return null;
      } else if (var0.HasStairTop()) {
         return var0;
      } else {
         IsoGridSquare var1 = null;
         if (var0.has(IsoObjectType.stairsMN)) {
            var1 = getSquare(var0.getX(), var0.getY() - 1, var0.getZ());
         } else if (var0.has(IsoObjectType.stairsBN)) {
            var1 = getSquare(var0.getX(), var0.getY() - 2, var0.getZ());
         } else if (var0.has(IsoObjectType.stairsMW)) {
            var1 = getSquare(var0.getX() - 1, var0.getY(), var0.getZ());
         } else if (var0.has(IsoObjectType.stairsBW)) {
            var1 = getSquare(var0.getX() - 2, var0.getY(), var0.getZ());
         }

         return var1 != null && var1.HasStairTop() && var0.isSameStaircase(var1.getX(), var1.getY(), var1.getZ()) ? var1 : null;
      }
   }

   private static boolean sameSquare(IsoGridSquare var0, IsoGridSquare var1) {
      return var0 != null && var1 != null && var0.getX() == var1.getX() && var0.getY() == var1.getY() && var0.getZ() == var1.getZ();
   }

   public static boolean lineBlocked(float var0, float var1, float var2, float var3, int var4) {
      return lineBlocked(var0, var1, var2, var3, var4, null);
   }

   static boolean lineBlocked(float var0, float var1, float var2, float var3, int var4, BaseVehicle var5) {
      if (var5 != null) {
         return PolygonalMap2.instance.lineClearCollide(var0, var1, var2, var3, var4, var5, false, true);
      } else if (!PolygonalMap2.instance.lineClearCollide(var0, var1, var2, var3, var4, null, false, true)) {
         return false;
      } else {
         BaseVehicle var6 = VehicleAccess.findVehicleEgress(var0, var1, var2, var3, var4, null);
         return var6 == null || PolygonalMap2.instance.lineClearCollide(var0, var1, var2, var3, var4, var6, false, true);
      }
   }

   public static boolean lineBlockedIgnoringDoors(float var0, float var1, float var2, float var3, int var4) {
      if (!PolygonalMap2.instance.lineClearCollide(var0, var1, var2, var3, var4, null, true, true)) {
         return false;
      } else {
         BaseVehicle var5 = VehicleAccess.findVehicleEgress(var0, var1, var2, var3, var4, null);
         return var5 == null || PolygonalMap2.instance.lineClearCollide(var0, var1, var2, var3, var4, var5, true, true);
      }
   }

   public static enum FenceKind {
      NONE,
      LOW,
      TALL;
   }
}
