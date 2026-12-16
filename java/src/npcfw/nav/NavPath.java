package npcfw.nav;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import npcfw.tasks.NPCMoveTargets;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoGridSquare;
import zombie.iso.Vector2;
import zombie.vehicles.BaseVehicle;

public final class NavPath {
   private final List<NavPath.Waypoint> waypoints;
   private final boolean strictSequence;
   private boolean committedRoute;
   private int index = 0;
   private int forcedWaypointIndex;
   private int lastObservedLevel = Integer.MIN_VALUE;
   private float lastObservedX;
   private float lastObservedY;
   private boolean hasObservedPosition;
   private float segmentStartX;
   private float segmentStartY;
   private int segmentStartZ = Integer.MIN_VALUE;
   private boolean hasSegmentStart;
   private static final float LOOKAHEAD_DIST = 3.5F;
   private static final float MAX_ADAPTIVE_ROUTE_SPAN = 3.75F;
   private static final float CORRIDOR_HALF_WIDTH = 0.18F;
   private static final float PASSED_FORWARD_EPSILON = 0.05F;
   private static final float NEXT_CLOSER_MARGIN = 0.05F;
   private static final float MAX_SWEPT_STEP_SQ = 16.0F;
   private static final float STAIR_CENTERING_GAIN = 1.5F;
   private static final float STAIR_MAX_LATERAL = 0.45F;
   private static final float STAIR_RECOVERY_CENTERING_GAIN = 2.4F;
   private static final float STAIR_RECOVERY_MAX_LATERAL = 0.7F;

   NavPath(List<NavPath.Waypoint> var1) {
      this(var1, false, false);
   }

   NavPath(List<NavPath.Waypoint> var1, boolean var2, boolean var3) {
      this.waypoints = var1;
      this.strictSequence = var2;
      this.forcedWaypointIndex = var3 && !var1.isEmpty() ? 0 : -1;
   }

   public int size() {
      return this.waypoints.size();
   }

   public static boolean canTraverseInteraction(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      return var1 != null
         && var2 != null
         && var1.getZ() == var2.getZ()
         && Math.abs(var1.getX() - var2.getX()) + Math.abs(var1.getY() - var2.getY()) == 1
         && NavGrid.requiresInteraction(var1, var2)
         && NavGrid.canStep(var1, var2)
         && NavGrid.doorEdgeCost(var0, var1, var2) != -1
         && NavGrid.windowEdgeCost(var0, var1, var2) != -1
         && NavGrid.fenceEdgeCost(var1, var2) != -1
         && NavGrid.garageDoorEdgeCost(var0, var1, var2) != -1;
   }

   public static NavPath committed(List<NavPath.Waypoint> var0) {
      ArrayList var1 = new ArrayList();

      for (NavPath.Waypoint var3 : var0) {
         var1.add(new NavPath.Waypoint(var3.x, var3.y, var3.z, true));
      }

      NavPath var4 = new NavPath(var1, true, false);
      var4.committedRoute = true;
      return var4;
   }

   public List<NavPath.Waypoint> getWaypoints() {
      return Collections.unmodifiableList(this.waypoints);
   }

   public boolean isEmpty() {
      return this.waypoints.isEmpty();
   }

   public boolean isComplete() {
      return this.index >= this.waypoints.size();
   }

   public int getIndex() {
      return this.index;
   }

   public boolean isVerticalTransition(int var1) {
      return var1 != Integer.MIN_VALUE && !this.isComplete() ? this.waypoints.get(this.index).z != var1 : false;
   }

   public boolean isVerticalTransition(float var1, float var2, int var3, float var4) {
      if (var3 != Integer.MIN_VALUE && !this.isComplete()) {
         for (int var5 = this.index; var5 < this.waypoints.size(); var5++) {
            NavPath.Waypoint var6 = this.waypoints.get(var5);
            if (var6.z != var3) {
               return isOnTransitionSurface(var1, var2, var3);
            }

            float var7 = var6.x - var1;
            float var8 = var6.y - var2;
            float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
            if (var9 > var4) {
               return false;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public NavPath.Waypoint getCurrent() {
      return this.isComplete() ? null : this.waypoints.get(this.index);
   }

   public NavPath.Waypoint getLast() {
      return this.waypoints.isEmpty() ? null : this.waypoints.get(this.waypoints.size() - 1);
   }

   public float currentWaypointDistance(float var1, float var2, int var3) {
      NavPath.Waypoint var4 = this.getCurrent();
      if (var4 != null && (var3 == Integer.MIN_VALUE || var4.z == var3)) {
         float var5 = var4.x - var1;
         float var6 = var4.y - var2;
         return (float)Math.sqrt(var5 * var5 + var6 * var6);
      } else {
         return Float.NaN;
      }
   }

   public Vector2 directionFrom(float var1, float var2, float var3) {
      return this.directionFrom(var1, var2, Integer.MIN_VALUE, var3);
   }

   public Vector2 directionFrom(float var1, float var2, int var3, float var4) {
      return this.directionFrom(var1, var2, var3, var4, 0.08F);
   }

   public Vector2 directionFrom(float var1, float var2, int var3, float var4, float var5) {
      float var6 = this.lastObservedX;
      float var7 = this.lastObservedY;
      int var8 = this.lastObservedLevel;
      float var9 = var1 - var6;
      float var10 = var2 - var7;
      boolean var11 = this.hasObservedPosition && (var3 == Integer.MIN_VALUE || var8 == var3) && var9 * var9 + var10 * var10 <= 16.0F;
      if (!this.hasSegmentStart) {
         this.segmentStartX = var1;
         this.segmentStartY = var2;
         this.segmentStartZ = var3;
         this.hasSegmentStart = true;
      }

      if (var3 != Integer.MIN_VALUE) {
         if (this.lastObservedLevel != Integer.MIN_VALUE && this.lastObservedLevel != var3) {
            this.resyncAfterLevelChange(var1, var2, var3);
         }

         this.lastObservedLevel = var3;
      }

      this.lastObservedX = var1;
      this.lastObservedY = var2;
      this.hasObservedPosition = true;

      while (this.index < this.waypoints.size()) {
         NavPath.Waypoint var12 = this.waypoints.get(this.index);
         float var13 = var12.x - var1;
         float var14 = var12.y - var2;
         float var15 = (float)Math.sqrt(var13 * var13 + var14 * var14);
         boolean var16 = var3 == Integer.MIN_VALUE || var12.z == var3;
         boolean var17 = this.index + 1 < this.waypoints.size() && this.waypoints.get(this.index + 1).z != var12.z;
         boolean var18 = this.index > 0 && this.waypoints.get(this.index - 1).z != var12.z;
         boolean var19 = this.index == this.forcedWaypointIndex;
         boolean var20 = var17 || var18;
         boolean var21 = this.index > 0 && isInteractionEdge(this.waypoints.get(this.index - 1), var12);
         boolean var22 = this.index + 1 < this.waypoints.size() && isInteractionEdge(var12, this.waypoints.get(this.index + 1));
         boolean var23 = var21 || var22;
         boolean var24 = var20 || var23 || this.committedRoute && var12.mandatory;
         boolean var25 = (var18 || var21) && !var17 && !var22;
         boolean var26 = var22
            && var16
            && floorTile(var1) == floorTile(this.waypoints.get(this.index + 1).x)
            && floorTile(var2) == floorTile(this.waypoints.get(this.index + 1).y);
         float var27 = this.committedRoute && this.index == this.waypoints.size() - 1
            ? Math.min(var4, 0.05F)
            : (var19 ? var5 : (var24 ? Math.min(var4, 0.18F) : var4));
         boolean var28 = var11 && var16 && !var17 && segmentPassesWithin(var6, var7, var1, var2, var12.x, var12.y, var27);
         boolean var29 = var16
            && !var19
            && (!var24 || var25 && (!this.committedRoute || var21 && this.index + 1 < this.waypoints.size()))
            && floorTile(var1) == floorTile(var12.x)
            && floorTile(var2) == floorTile(var12.y);
         boolean var30 = var11
            && var16
            && !var19
            && (!var24 || var25 && (!this.committedRoute || var21 && this.index + 1 < this.waypoints.size()))
            && NPCMoveTargets.segmentIntersectsTargetTile(var6, var7, var1, var2, var12.x, var12.y);
         boolean var31 = var16 && (var26 || var15 <= var27 || var28 || var29 || var30);
         if (!var31 && var16 && !var17 && (!this.committedRoute || var11)) {
            NavPath.OvershootDecision var32 = this.overshootDecision(var1, var2, var3, var12, var15);
            if (var32 == NavPath.OvershootDecision.REPATH) {
               return null;
            }

            var31 = var32 == NavPath.OvershootDecision.ADVANCE;
         }

         if (!var31) {
            break;
         }

         this.advanceWaypoint(var12);
      }

      if (this.index >= this.waypoints.size()) {
         return null;
      } else {
         NavPath.Waypoint var33 = this.waypoints.get(this.index);
         if (var3 != Integer.MIN_VALUE && var33.z != var3) {
            return this.verticalTransitionDirection(var1, var2, var3, var33, var4);
         } else {
            if (var3 != Integer.MIN_VALUE) {
               IsoGridSquare var34 = NavGrid.getSquare(floorTile(var1), floorTile(var2), var3);
               if (var34 != null && var34.HasStairs()) {
                  Vector2 var37 = stairAxisDirection(var1, var2, var3, var33.z);
                  if (var37 != null) {
                     return alignForStair(var1, var2, var3, var37);
                  }
               }
            }

            if (var3 != Integer.MIN_VALUE && this.index + 1 < this.waypoints.size() && var33.z == var3 && this.waypoints.get(this.index + 1).z != var3) {
               IsoGridSquare var35 = NavGrid.getSquare(floorTile(var1), floorTile(var2), var3);
               Vector2 var38 = this.stairDirectionFromSquare(var35, this.waypoints.get(this.index + 1).z - var3);
               if (var38 != null) {
                  return alignForStair(var1, var2, var3, var38);
               }
            }

            int var36 = var33.z;
            int var39 = -1;
            int var40 = this.strictSequence ? this.index : this.waypoints.size() - 1;
            if (var3 == Integer.MIN_VALUE || var36 == var3) {
               for (int var41 = this.index; var41 <= var40; var39 = var41++) {
                  NavPath.Waypoint var43 = this.waypoints.get(var41);
                  if (var43.z != var36) {
                     break;
                  }

                  float var45 = var43.x - var1;
                  float var47 = var43.y - var2;
                  float var49 = (float)Math.sqrt(var45 * var45 + var47 * var47);
                  if (var41 > this.index && var49 > 3.5F) {
                     break;
                  }

                  if (!lineWalkable(var1, var2, var43.x, var43.y, var36)) {
                     if (var41 == this.index && isAdjacentInteractionSegment(var1, var2, var3, var43)) {
                        var39 = var41;
                     }
                     break;
                  }
               }
            }

            if (var39 < 0) {
               return null;
            } else {
               NavPath.Waypoint var42 = this.waypoints.get(var39);
               float var44 = var42.x - var1;
               float var46 = var42.y - var2;
               float var48 = (float)Math.sqrt(var44 * var44 + var46 * var46);
               return var48 < 0.001F ? null : new Vector2(var44 / var48, var46 / var48);
            }
         }
      }
   }

   private static boolean segmentPassesWithin(float var0, float var1, float var2, float var3, float var4, float var5, float var6) {
      float var7 = var2 - var0;
      float var8 = var3 - var1;
      float var9 = var7 * var7 + var8 * var8;
      if (var9 <= 1.0E-6F) {
         return false;
      } else {
         float var10 = ((var4 - var0) * var7 + (var5 - var1) * var8) / var9;
         if (!(var10 < 0.0F) && !(var10 > 1.0F)) {
            float var11 = var0 + var7 * var10;
            float var12 = var1 + var8 * var10;
            float var13 = var4 - var11;
            float var14 = var5 - var12;
            return var13 * var13 + var14 * var14 <= var6 * var6;
         } else {
            return false;
         }
      }
   }

   private NavPath.OvershootDecision overshootDecision(float var1, float var2, int var3, NavPath.Waypoint var4, float var5) {
      if (this.hasSegmentStart
         && this.index + 1 < this.waypoints.size()
         && (this.segmentStartZ == Integer.MIN_VALUE || var3 == Integer.MIN_VALUE || this.segmentStartZ == var3)) {
         NavPath.Waypoint var6 = this.waypoints.get(this.index + 1);
         if (var4.z == var6.z && (var3 == Integer.MIN_VALUE || var6.z == var3)) {
            float var7 = var4.x - this.segmentStartX;
            float var8 = var4.y - this.segmentStartY;
            float var9 = var7 * var7 + var8 * var8;
            if (var9 <= 1.0E-4F) {
               return NavPath.OvershootDecision.NONE;
            } else {
               float var10 = (float)Math.sqrt(var9);
               float var11 = ((var1 - var4.x) * var7 + (var2 - var4.y) * var8) / var10;
               float var12 = var6.x - var1;
               float var13 = var6.y - var2;
               float var14 = (float)Math.sqrt(var12 * var12 + var13 * var13);
               if (!var4.mandatory && var14 <= 3.5F && corridorWalkable(var1, var2, var6.x, var6.y, var6.z)) {
                  return NavPath.OvershootDecision.ADVANCE;
               } else {
                  boolean var15 = var11 >= 0.05F;
                  boolean var16 = var14 + 0.05F < var5;
                  if (var15 || !this.committedRoute && var16) {
                     return corridorWalkable(var1, var2, var6.x, var6.y, var6.z) ? NavPath.OvershootDecision.ADVANCE : NavPath.OvershootDecision.REPATH;
                  } else {
                     return NavPath.OvershootDecision.NONE;
                  }
               }
            }
         } else {
            return NavPath.OvershootDecision.NONE;
         }
      } else {
         return NavPath.OvershootDecision.NONE;
      }
   }

   private void advanceWaypoint(NavPath.Waypoint var1) {
      this.segmentStartX = var1.x;
      this.segmentStartY = var1.y;
      this.segmentStartZ = var1.z;
      this.hasSegmentStart = true;
      if (this.index == this.forcedWaypointIndex) {
         this.forcedWaypointIndex = -1;
      }

      this.index++;
   }

   private static boolean isInteractionEdge(NavPath.Waypoint var0, NavPath.Waypoint var1) {
      if (var0 != null && var1 != null && var0.z == var1.z) {
         IsoGridSquare var2 = NavGrid.getSquare(floorTile(var0.x), floorTile(var0.y), var0.z);
         IsoGridSquare var3 = NavGrid.getSquare(floorTile(var1.x), floorTile(var1.y), var1.z);
         if (var2 != null && var3 != null) {
            int var4 = Math.abs(var3.getX() - var2.getX());
            int var5 = Math.abs(var3.getY() - var2.getY());
            return var4 + var5 == 1 && NavGrid.requiresInteraction(var2, var3);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private Vector2 verticalTransitionDirection(float var1, float var2, int var3, NavPath.Waypoint var4, float var5) {
      float var6 = var4.x - var1;
      float var7 = var4.y - var2;
      float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
      boolean var9 = isOnTransitionSurface(var1, var2, var3);
      if (!var9) {
         return null;
      } else {
         Vector2 var10 = stairAxisDirection(var1, var2, var3, var4.z);
         if (var10 != null) {
            return alignForStair(var1, var2, var3, var10);
         } else {
            Vector2 var11 = this.stairDirectionForLevelChange(var4, var3);
            if (var11 != null) {
               return alignForStair(var1, var2, var3, var11);
            } else {
               Vector2 var12 = this.pathTransitionDirection(this.index);
               return var12 != null ? alignForStair(var1, var2, var3, var12) : null;
            }
         }
      }
   }

   private static Vector2 stairAxisDirection(float var0, float var1, int var2, int var3) {
      IsoGridSquare var4 = NavGrid.getSquare(floorTile(var0), floorTile(var1), var2);
      IsoGridSquare var5 = NavGrid.staircaseTopForSurface(var4);
      if (var5 == null) {
         return null;
      } else {
         IsoGridSquare var6 = var3 > var2 ? NavGrid.stairUpperLanding(var5) : NavGrid.stairBottomApproach(var5);
         return var6 == null ? null : unit(centerX(var6) - var0, centerY(var6) - var1);
      }
   }

   private static boolean isAdjacentInteractionSegment(float var0, float var1, int var2, NavPath.Waypoint var3) {
      if (var3 != null && var2 != Integer.MIN_VALUE && var3.z == var2) {
         IsoGridSquare var4 = NavGrid.getSquare(floorTile(var0), floorTile(var1), var2);
         IsoGridSquare var5 = NavGrid.getSquare(floorTile(var3.x), floorTile(var3.y), var3.z);
         if (var4 != null && var5 != null) {
            int var6 = Math.abs(var5.getX() - var4.getX());
            int var7 = Math.abs(var5.getY() - var4.getY());
            return var6 + var7 == 1 && NavGrid.requiresInteraction(var4, var5) && NavGrid.canStep(var4, var5);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public IsoGridSquare nextInteractionSquare(float var1, float var2, int var3) {
      if (this.isComplete()) {
         return null;
      } else {
         NavPath.Waypoint var4 = this.waypoints.get(this.index);
         if (var4.z != var3) {
            return null;
         } else {
            IsoGridSquare var5 = NavGrid.getSquare(floorTile(var1), floorTile(var2), var3);
            IsoGridSquare var6 = NavGrid.getSquare(floorTile(var4.x), floorTile(var4.y), var4.z);
            if (var5 != null && var6 != null) {
               int var7 = Math.abs(var6.getX() - var5.getX());
               int var8 = Math.abs(var6.getY() - var5.getY());
               return var7 + var8 == 1 && NavGrid.requiresInteraction(var5, var6) ? var6 : null;
            } else {
               return null;
            }
         }
      }
   }

   private void resyncAfterLevelChange(float var1, float var2, int var3) {
      if (!this.isComplete() && this.waypoints.get(this.index).z != var3) {
         for (int var4 = this.index + 1; var4 < this.waypoints.size(); var4++) {
            if (this.waypoints.get(var4).z == var3) {
               this.index = var4;
               this.forcedWaypointIndex = -1;
               this.segmentStartX = var1;
               this.segmentStartY = var2;
               this.segmentStartZ = var3;
               this.hasSegmentStart = true;
               return;
            }
         }
      }
   }

   private Vector2 pathTransitionDirection(int var1) {
      NavPath.Waypoint var2 = this.waypoints.get(var1);
      if (var1 > 0) {
         NavPath.Waypoint var3 = this.waypoints.get(var1 - 1);
         Vector2 var4 = unit(var2.x - var3.x, var2.y - var3.y);
         if (var4 != null) {
            return var4;
         }
      }

      for (int var6 = var1 + 1; var6 < this.waypoints.size(); var6++) {
         NavPath.Waypoint var7 = this.waypoints.get(var6);
         Vector2 var5 = unit(var7.x - var2.x, var7.y - var2.y);
         if (var5 != null) {
            return var5;
         }
      }

      return null;
   }

   private Vector2 stairDirectionForLevelChange(NavPath.Waypoint var1, int var2) {
      int var3 = var1.z;
      int var4 = var3 - var2;
      if (var4 == 0) {
         return null;
      } else {
         int var5 = floorTile(var1.x);
         int var6 = floorTile(var1.y);
         IsoGridSquare var7 = NavGrid.getSquare(var5, var6, var3);
         if (var4 > 0) {
            IsoGridSquare var8 = NavGrid.stairDown(var7);
            if (var8 != null && var8.getZ() == var2) {
               return unit(var1.x - centerX(var8), var1.y - centerY(var8));
            }
         } else {
            IsoGridSquare var10 = NavGrid.stairUp(var7);
            if (var10 != null && var10.getZ() == var2) {
               return unit(var1.x - centerX(var10), var1.y - centerY(var10));
            }
         }

         IsoGridSquare var11 = NavGrid.getSquare(var5, var6, var2);
         Vector2 var9 = this.stairDirectionFromSquare(var11, var4);
         if (var9 != null) {
            return var9;
         } else {
            if (var11 != null && var11.HasStairsBelow()) {
               var9 = this.stairDirectionFromSquare(NavGrid.getSquare(var5, var6, var11.getZ() - 1), var4);
               if (var9 != null) {
                  return var9;
               }
            }

            return null;
         }
      }
   }

   private Vector2 stairDirectionFromSquare(IsoGridSquare var1, int var2) {
      if (var1 == null) {
         return null;
      } else if (var1.HasStairsNorth()) {
         return var2 > 0 ? new Vector2(0.0F, -1.0F) : new Vector2(0.0F, 1.0F);
      } else if (var1.HasStairsWest()) {
         return var2 > 0 ? new Vector2(-1.0F, 0.0F) : new Vector2(1.0F, 0.0F);
      } else {
         return null;
      }
   }

   private static Vector2 unit(float var0, float var1) {
      float var2 = (float)Math.sqrt(var0 * var0 + var1 * var1);
      return var2 < 0.001F ? null : new Vector2(var0 / var2, var1 / var2);
   }

   public static Vector2 alignForStair(float var0, float var1, int var2, Vector2 var3) {
      if (var3 == null) {
         return null;
      } else {
         IsoGridSquare var4 = NavGrid.getSquare(floorTile(var0), floorTile(var1), var2);
         if (var4 == null) {
            return var3;
         } else {
            boolean var5 = var4.HasStairs();
            boolean var6 = !var5 && NavGrid.stairDown(var4) != null;
            boolean var7 = !var5 && NavGrid.stairLandingAbove(var4) != null;
            IsoGridSquare var8 = NavGrid.staircaseTopForSurface(var4);
            if (var8 == null) {
               return var3;
            } else if (var8.HasStairsNorth() && Math.abs(var3.y) > 0.01F) {
               if (var6 && var3.y <= 0.0F) {
                  return var3;
               } else if (var7 && var3.y >= 0.0F) {
                  return var3;
               } else {
                  float var11 = clamp((var8.getX() + 0.5F - var0) * 1.5F, -0.45F, 0.45F);
                  Vector2 var12 = unit(var11, Math.signum(var3.y));
                  return var12 != null ? var12 : var3;
               }
            } else if (!var8.HasStairsWest() || !(Math.abs(var3.x) > 0.01F)) {
               return var3;
            } else if (var6 && var3.x <= 0.0F) {
               return var3;
            } else if (var7 && var3.x >= 0.0F) {
               return var3;
            } else {
               float var9 = clamp((var8.getY() + 0.5F - var1) * 1.5F, -0.45F, 0.45F);
               Vector2 var10 = unit(Math.signum(var3.x), var9);
               return var10 != null ? var10 : var3;
            }
         }
      }
   }

   public static Vector2 stairRecoveryDirection(float var0, float var1, int var2, Vector2 var3) {
      IsoGridSquare var4 = NavGrid.getSquare(floorTile(var0), floorTile(var1), var2);
      if (var4 == null) {
         return null;
      } else {
         boolean var5 = var4.HasStairs();
         boolean var6 = !var5 && NavGrid.stairLandingAbove(var4) != null;
         IsoGridSquare var7 = NavGrid.staircaseTopForSurface(var4);
         if (var7 == null) {
            return null;
         } else if (var7.HasStairsNorth()) {
            float var11 = var3 != null ? var3.y : 0.0F;
            float var12 = Math.abs(var11) > 0.01F ? -Math.signum(var11) : (!var5 && !var6 ? -1.0F : 1.0F);
            float var13 = clamp((var7.getX() + 0.5F - var0) * 2.4F, -0.7F, 0.7F);
            return unit(var13, var12);
         } else if (var7.HasStairsWest()) {
            float var8 = var3 != null ? var3.x : 0.0F;
            float var9 = Math.abs(var8) > 0.01F ? -Math.signum(var8) : (!var5 && !var6 ? -1.0F : 1.0F);
            float var10 = clamp((var7.getY() + 0.5F - var1) * 2.4F, -0.7F, 0.7F);
            return unit(var9, var10);
         } else {
            return null;
         }
      }
   }

   public static boolean isStairRecoverySurface(float var0, float var1, int var2) {
      IsoGridSquare var3 = NavGrid.getSquare(floorTile(var0), floorTile(var1), var2);
      return var3 != null && NavGrid.staircaseTopForSurface(var3) != null;
   }

   public float verticalProgressDistance(float var1, float var2, int var3) {
      if (this.isComplete()) {
         return Float.NaN;
      } else {
         NavPath.Waypoint var4 = null;

         for (int var5 = this.index; var5 < this.waypoints.size(); var5++) {
            NavPath.Waypoint var6 = this.waypoints.get(var5);
            var4 = var6;
            if (var6.z != var3) {
               break;
            }
         }

         if (var4 == null) {
            return Float.NaN;
         } else {
            float var7 = var4.x - var1;
            float var8 = var4.y - var2;
            return (float)Math.sqrt(var7 * var7 + var8 * var8);
         }
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static boolean isOnTransitionSurface(float var0, float var1, int var2) {
      IsoGridSquare var3 = NavGrid.getSquare(floorTile(var0), floorTile(var1), var2);
      return var3 != null && NavGrid.staircaseTopForSurface(var3) != null;
   }

   private static int floorTile(float var0) {
      return (int)Math.floor(var0);
   }

   private static float centerX(IsoGridSquare var0) {
      return var0.getX() + 0.5F;
   }

   private static float centerY(IsoGridSquare var0) {
      return var0.getY() + 0.5F;
   }

   static List<NavPath.Waypoint> smooth(List<NavPath.Waypoint> var0) {
      if (var0.isEmpty()) {
         return var0;
      } else if (var0.size() == 1) {
         return var0;
      } else if (var0.size() == 2) {
         ArrayList var7 = new ArrayList(1);
         var7.add((NavPath.Waypoint)var0.get(1));
         return var7;
      } else {
         ArrayList var1 = new ArrayList();
         int var2 = 0;

         while (var2 < var0.size() - 1) {
            int var3 = var2 + 1;

            for (int var4 = var0.size() - 1; var4 > var2 + 1; var4--) {
               NavPath.Waypoint var5 = (NavPath.Waypoint)var0.get(var2);
               NavPath.Waypoint var6 = (NavPath.Waypoint)var0.get(var4);
               if (var5.z == var6.z && lineWalkable(var5.x, var5.y, var6.x, var6.y, var5.z)) {
                  var3 = var4;
                  break;
               }
            }

            var1.add((NavPath.Waypoint)var0.get(var3));
            var2 = var3;
         }

         return var1;
      }
   }

   static List<NavPath.Waypoint> adaptiveCheckpoints(List<NavPath.Waypoint> var0) {
      if (var0 != null && var0.size() >= 2) {
         boolean[] var1 = mandatoryAnchors(var0);
         ArrayList var2 = new ArrayList();
         int var3 = 0;

         while (var3 < var0.size() - 1) {
            int var4 = var3 + 1;
            float var5 = 0.0F;

            for (int var6 = var3 + 1; var6 < var0.size(); var6++) {
               NavPath.Waypoint var7 = (NavPath.Waypoint)var0.get(var6 - 1);
               NavPath.Waypoint var8 = (NavPath.Waypoint)var0.get(var6);
               if (var7.z != var8.z) {
                  if (var6 == var3 + 1) {
                     var4 = var6;
                  }
                  break;
               }

               var5 += distance(var7, var8);
               if (var5 > 3.75F
                  || var6 != var3 + 1 && !corridorWalkable(((NavPath.Waypoint)var0.get(var3)).x, ((NavPath.Waypoint)var0.get(var3)).y, var8.x, var8.y, var8.z)) {
                  break;
               }

               var4 = var6;
               if (var1[var6]) {
                  break;
               }
            }

            NavPath.Waypoint var9 = (NavPath.Waypoint)var0.get(var4);
            var2.add(new NavPath.Waypoint(var9.x, var9.y, var9.z, var1[var4]));
            var3 = var4;
         }

         return var2;
      } else {
         return new ArrayList<>();
      }
   }

   private static boolean[] mandatoryAnchors(List<NavPath.Waypoint> var0) {
      boolean[] var1 = new boolean[var0.size()];
      var1[var0.size() - 1] = true;

      for (int var2 = 1; var2 < var0.size(); var2++) {
         NavPath.Waypoint var3 = (NavPath.Waypoint)var0.get(var2 - 1);
         NavPath.Waypoint var4 = (NavPath.Waypoint)var0.get(var2);
         if (var3.z != var4.z || isInteractionEdge(var3, var4)) {
            var1[var2 - 1] = true;
            var1[var2] = true;
         }
      }

      return var1;
   }

   private static float distance(NavPath.Waypoint var0, NavPath.Waypoint var1) {
      float var2 = var1.x - var0.x;
      float var3 = var1.y - var0.y;
      return (float)Math.sqrt(var2 * var2 + var3 * var3);
   }

   public static boolean corridorWalkable(float var0, float var1, float var2, float var3, int var4) {
      BaseVehicle var5 = VehicleAccess.findVehicleEgress(var0, var1, var2, var3, var4, null);
      if (!lineWalkable(var0, var1, var2, var3, var4)) {
         return interactionExitWalkable(var0, var1, var2, var3, var4);
      } else if (VehicleAccess.corridorIntersectsVehicle(var0, var1, var2, var3, var4, var5, 0.18F)) {
         return false;
      } else {
         float var6 = var2 - var0;
         float var7 = var3 - var1;
         float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
         if (var8 < 0.001F) {
            return true;
         } else {
            float var9 = -var7 / var8 * 0.18F;
            float var10 = var6 / var8 * 0.18F;
            boolean var11 = Math.abs(var2 - ((float)Math.floor(var0) + 0.5F)) < 0.001F && Math.abs(var3 - ((float)Math.floor(var1) + 0.5F)) < 0.001F;

            for (byte var12 = -1; var12 <= 1; var12 += 2) {
               float var13 = var0 + var9 * var12;
               float var14 = var1 + var10 * var12;
               float var15 = var2 + var9 * var12;
               float var16 = var3 + var10 * var12;
               if (NavGrid.lineBlocked(var13, var14, var15, var16, var4, var5) && (!var11 || NavGrid.lineBlocked(var0, var1, var15, var16, var4, var5))) {
                  return interactionExitWalkable(var0, var1, var2, var3, var4);
               }
            }

            return true;
         }
      }
   }

   private static boolean interactionExitWalkable(float var0, float var1, float var2, float var3, int var4) {
      int var5 = (int)Math.floor(var0);
      int var6 = (int)Math.floor(var1);
      if ((int)Math.floor(var2) == var5 && (int)Math.floor(var3) == var6 && !(Math.abs(var2 - var5 - 0.5F) > 0.18F) && !(Math.abs(var3 - var6 - 0.5F) > 0.18F)) {
         IsoGridSquare var7 = NavGrid.getSquare(var5, var6, var4);
         if (NavGrid.isNavigationFloor(var7) && !VehicleAccess.corridorIntersectsVehicle(var0, var1, var2, var3, var4, null, 0.18F)) {
            for (int var8 = 0; var8 < 4; var8++) {
               int var9 = var8 == 0 ? -1 : (var8 == 1 ? 1 : 0);
               int var10 = var8 == 2 ? -1 : (var8 == 3 ? 1 : 0);
               float var11 = var9 != 0 ? (var0 - var5 - 0.5F) * var9 : (var1 - var6 - 0.5F) * var10;
               float var12 = var9 != 0 ? Math.abs(var1 - var6 - 0.5F) : Math.abs(var0 - var5 - 0.5F);
               if (!(var11 < 0.2F) && !(var12 > 0.28F)) {
                  IsoGridSquare var13 = NavGrid.getSquare(var5 + var9, var6 + var10, var4);
                  if (var13 != null
                     && var13.getDoorTo(var7) != null
                     && NavGrid.doorEdgeCost(var13, var7) == 0
                     && NavGrid.canStep(var13, var7)
                     && corridorWalkable(var5 + 0.5F + var9 * 0.15F, var6 + 0.5F + var10 * 0.15F, var2, var3, var4)) {
                     return true;
                  }
               }
            }

            return false;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean lineEndsAtClimbableFence(float var0, float var1, float var2, float var3, int var4) {
      int var5 = (int)Math.floor(var0);
      int var6 = (int)Math.floor(var1);
      int var7 = (int)Math.floor(var2);
      int var8 = (int)Math.floor(var3);
      if (var5 == var7 && var6 == var8) {
         return false;
      } else {
         float var9 = var2 - var0;
         float var10 = var3 - var1;
         int var11 = var9 > 0.0F ? 1 : (var9 < 0.0F ? -1 : 0);
         int var12 = var10 > 0.0F ? 1 : (var10 < 0.0F ? -1 : 0);
         float var13 = var11 != 0 ? Math.abs(1.0F / var9) : Float.POSITIVE_INFINITY;
         float var14 = var12 != 0 ? Math.abs(1.0F / var10) : Float.POSITIVE_INFINITY;
         float var15 = var11 > 0 ? ((float)Math.floor(var0) + 1.0F - var0) / var9 : (var0 - (float)Math.floor(var0)) / -var9;
         float var16 = var12 > 0 ? ((float)Math.floor(var1) + 1.0F - var1) / var10 : (var1 - (float)Math.floor(var1)) / -var10;
         if (var11 == 0) {
            var15 = Float.POSITIVE_INFINITY;
         }

         if (var12 == 0) {
            var16 = Float.POSITIVE_INFINITY;
         }

         int var17 = var5;
         int var18 = var6;
         int var19 = Math.abs(var7 - var5) + Math.abs(var8 - var6) + 4;

         while (var19-- > 0) {
            int var20;
            int var21;
            if (var15 < var16) {
               var20 = var17 + var11;
               var21 = var18;
               var15 += var13;
            } else if (var16 < var15) {
               var20 = var17;
               var21 = var18 + var12;
               var16 += var14;
            } else {
               var20 = var17 + var11;
               var21 = var18 + var12;
               var15 += var13;
               var16 += var14;
            }

            IsoGridSquare var22 = NavGrid.getSquare(var17, var18, var4);
            IsoGridSquare var23 = NavGrid.getSquare(var20, var21, var4);
            if (var22 != null && var23 != null) {
               if (!var22.HasStairs() && !var23.HasStairs()) {
                  if (!NavGrid.canStep(var22, var23)) {
                     NavGrid.FenceKind var24 = NavGrid.fenceEdgeKind(var22, var23);
                     if (var24 == NavGrid.FenceKind.NONE) {
                        return false;
                     }

                     if (var24 == NavGrid.FenceKind.LOW && NavGrid.isUnsafeLowFenceEdge(var22, var23)) {
                        return false;
                     }

                     if (var24 == NavGrid.FenceKind.TALL && NavGrid.isUnsafeTallFenceEdge(var22, var23)) {
                        return false;
                     }

                     return true;
                  }

                  var17 = var20;
                  var18 = var21;
                  if (var20 == var7 && var21 == var8) {
                     return false;
                  }
                  continue;
               }

               return false;
            }

            return false;
         }

         return false;
      }
   }

   public static boolean lineWalkable(float var0, float var1, float var2, float var3, int var4) {
      return lineWalkable(var0, var1, var2, var3, var4, true);
   }

   public static boolean lineWalkable(float var0, float var1, float var2, float var3, int var4, boolean var5) {
      if (NavGrid.lineBlocked(var0, var1, var2, var3, var4) && NavGrid.lineBlockedIgnoringDoors(var0, var1, var2, var3, var4)) {
         return false;
      } else if (VehicleAccess.lineIntersectsVehicle(var0, var1, var2, var3, var4, null)) {
         return false;
      } else {
         int var6 = (int)Math.floor(var0);
         int var7 = (int)Math.floor(var1);
         int var8 = (int)Math.floor(var2);
         int var9 = (int)Math.floor(var3);
         if (var6 == var8 && var7 == var9) {
            return true;
         } else {
            float var10 = var2 - var0;
            float var11 = var3 - var1;
            int var12 = var10 > 0.0F ? 1 : (var10 < 0.0F ? -1 : 0);
            int var13 = var11 > 0.0F ? 1 : (var11 < 0.0F ? -1 : 0);
            float var14 = var12 != 0 ? Math.abs(1.0F / var10) : Float.POSITIVE_INFINITY;
            float var15 = var13 != 0 ? Math.abs(1.0F / var11) : Float.POSITIVE_INFINITY;
            float var16 = var12 > 0 ? ((float)Math.floor(var0) + 1.0F - var0) / var10 : (var0 - (float)Math.floor(var0)) / -var10;
            float var17 = var13 > 0 ? ((float)Math.floor(var1) + 1.0F - var1) / var11 : (var1 - (float)Math.floor(var1)) / -var11;
            if (var12 == 0) {
               var16 = Float.POSITIVE_INFINITY;
            }

            if (var13 == 0) {
               var17 = Float.POSITIVE_INFINITY;
            }

            int var18 = var6;
            int var19 = var7;
            int var20 = Math.abs(var8 - var6) + Math.abs(var9 - var7) + 4;

            while (var20-- > 0) {
               int var21;
               int var22;
               if (var16 < var17) {
                  var21 = var18 + var12;
                  var22 = var19;
                  var16 += var14;
               } else if (var17 < var16) {
                  var21 = var18;
                  var22 = var19 + var13;
                  var17 += var15;
               } else {
                  var21 = var18 + var12;
                  var22 = var19 + var13;
                  var16 += var14;
                  var17 += var15;
               }

               IsoGridSquare var23 = NavGrid.getSquare(var18, var19, var4);
               IsoGridSquare var24 = NavGrid.getSquare(var21, var22, var4);
               if (!NavGrid.canStep(var23, var24)) {
                  return false;
               }

               if (NavGrid.requiresInteraction(var23, var24)) {
                  if (!var5) {
                     return false;
                  }

                  boolean var25 = var23.getDoorTo(var24) != null && NavGrid.doorEdgeCost(var23, var24) == 0;
                  boolean var26 = NavGrid.garageDoorTo(var23, var24) != null && NavGrid.garageDoorEdgeCost(null, var23, var24) == 0;
                  if (!var25 && !var26) {
                     return false;
                  }
               }

               var18 = var21;
               var19 = var22;
               if (var21 == var8 && var22 == var9) {
                  return true;
               }
            }

            return false;
         }
      }
   }

   private static enum OvershootDecision {
      NONE,
      ADVANCE,
      REPATH;
   }

   public static final class Waypoint {
      public final float x;
      public final float y;
      public final int z;
      public final boolean mandatory;

      public Waypoint(float var1, float var2, int var3) {
         this(var1, var2, var3, false);
      }

      public Waypoint(float var1, float var2, int var3, boolean var4) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.mandatory = var4;
      }
   }
}
