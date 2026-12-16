package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.PriorityQueue;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoThumpable;
import zombie.pathfind.PolygonalMap2;
import zombie.pathfind.VehiclePoly;
import zombie.vehicles.BaseVehicle;

final class VehicleLocalAccessPlanner {
   private static final int DEPARTURE_RADIUS = 58;
   private static final int ENDPOINT_MARGIN = 12;
   private static final int MAX_RADIUS = 82;
   private static final int MAX_SEARCH_STATES = 24000;
   private static final float ARRIVAL_STOP_RADIUS = 3.2F;
   private static final float DUPLICATE_DISTANCE_SQ = 0.0144F;
   private static final float SAMPLE_SPACING = 0.35F;
   private static final float MOTION_STEP = 1.15F;
   private static final float MOTION_SAMPLE = 0.28F;
   private static final int HEADING_BINS = 16;
   private static final int MAX_REVERSE_STEPS = 6;
   static final float LINE_LANE_SPACING = 0.8F;
   static final float POINT_LANE_SPACING = 0.45F;
   private static final float STEERING_RESPONSE_SECONDS = 0.35F;
   private static final float STEERING_YAW_GAIN = 1.2F;

   private VehicleLocalAccessPlanner() {
   }

   static int lateralLanes(float var0, float var1) {
      return Math.max(1, (int)Math.ceil(var0 / var1));
   }

   static float planningHalfWidth(VehicleAccess.VehicleGeometry var0) {
      return var0 != null ? var0.halfWidth + 0.03F : 0.8F;
   }

   static float detourPlanningHalfWidth(VehicleAccess.VehicleGeometry var0) {
      return var0 != null ? Math.max(var0.halfWidth + 0.5F, var0.sweptHalfWidth + 0.12F) : 1.3F;
   }

   static VehicleLocalAccessPlanner.Path findDeparture(
      Object var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6
   ) {
      VehicleLocalAccessPlanner.RuntimeGrid var7 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var3), var6);
      if (var7 == null) {
         return null;
      } else {
         float var8 = planningHalfWidth(var6);
         float var9 = var6 != null ? var6.minimumTurnRadius : 3.2F;
         return findToPortal(
            var7, var1, var2, var3, var4, var5, 58, var8, var9, var6 != null ? var6.halfLength : 1.45F, var6 != null ? var6.rearAxleOffset : 0.0F
         );
      }
   }

   static VehicleLocalAccessPlanner.Path connectLoaded(
      Object var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, VehicleAccess.VehicleGeometry var8
   ) {
      VehicleLocalAccessPlanner.RuntimeGrid var9 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var5), var8);
      if (var9 != null && var9.loadedNear(var3, var4)) {
         float var10 = planningHalfWidth(var8);
         float var11 = var8 != null ? var8.minimumTurnRadius : 3.2F;
         float var12 = distance(var1, var2, var3, var4);
         int var13 = clamp((int)Math.ceil(var12) + 12, 12, 82);
         return findToPoint(
            var9,
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var7,
            var13,
            var10,
            var11,
            3.2F,
            var8 != null ? var8.halfLength : 1.45F,
            var8 != null ? var8.rearAxleOffset : 0.0F
         );
      } else {
         return null;
      }
   }

   static VehicleLocalAccessPlanner.Path connectLoadedExact(
      Object var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, VehicleAccess.VehicleGeometry var8
   ) {
      return connectLoadedExact(var0, var1, var2, var3, var4, var5, var6, var7, var8, Float.NaN, Float.NaN);
   }

   static VehicleLocalAccessPlanner.Path connectLoadedExact(
      Object var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      VehicleAccess.VehicleGeometry var8,
      float var9,
      float var10
   ) {
      VehicleLocalAccessPlanner.RuntimeGrid var11 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var5), var8);
      if (var11 != null && var11.loadedNear(var3, var4)) {
         float var12 = planningHalfWidth(var8);
         float var13 = var8 != null ? var8.minimumTurnRadius : 3.2F;
         float var14 = distance(var1, var2, var3, var4);
         int var15 = clamp((int)Math.ceil(var14) + 12, 12, 82);
         VehicleLocalAccessPlanner.Path var16 = findToPoint(
            var11,
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var7,
            var15,
            var12,
            var13,
            0.25F,
            var8 != null ? var8.halfLength : 1.45F,
            var8 != null ? var8.rearAxleOffset : 0.0F,
            var9,
            var10
         );
         VehicleRoadPath.Waypoint var17 = var16 != null ? var16.last() : null;
         return var17 != null && distance(var17.x, var17.y, var3, var4) <= 0.2F ? var16 : null;
      } else {
         return null;
      }
   }

   static boolean destinationLoaded(float var0, float var1, float var2) {
      VehicleLocalAccessPlanner.RuntimeGrid var3 = VehicleLocalAccessPlanner.RuntimeGrid.create(null, (int)Math.floor(var2), null);
      return var3 != null && var3.loadedNear(var0, var1);
   }

   static boolean loadedPoseClear(Object var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6) {
      VehicleLocalAccessPlanner.RuntimeGrid var7 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var3), var6);
      return var7 != null && var7.poseClear(var1, var2, (float)Math.atan2(var5, var4), var6 != null ? var6.halfLength : 1.45F, planningHalfWidth(var6));
   }

   static boolean loadedRoadPrefixClear(Object var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2) {
      return loadedRoadPrefixClear(var0, var1, var2, 10.0F);
   }

   static boolean loadedRoadPrefixClear(Object var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3) {
      if (var1 != null && var1.size() >= 2) {
         VehicleLocalAccessPlanner.RuntimeGrid var4 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var1.get(0).z), var2);
         return roadPrefixClear(var4, var1, var2, var3);
      } else {
         return false;
      }
   }

   static boolean roadPrefixClear(VehicleLocalAccessPlanner.Grid var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3) {
      return roadSegmentClear(var0, var1, var2, 0.0F, var3);
   }

   private static boolean roadSegmentClear(
      VehicleLocalAccessPlanner.Grid var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3, float var4
   ) {
      return roadSegmentClear(var0, var1, var2, var3, var4, planningHalfWidth(var2));
   }

   private static boolean roadSegmentClear(
      VehicleLocalAccessPlanner.Grid var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3, float var4, float var5
   ) {
      if (var0 != null && var1 != null && var1.size() >= 2) {
         float var6 = Math.min(var1.totalLength, Math.max(0.0F, var4));
         float var7 = Math.min(var6, Math.max(0.0F, var3));
         int var8 = 0;
         float var9 = var7;

         while (true) {
            while (var8 < var1.size() - 2 && var1.cumulativeDistances[var8 + 1] < var9) {
               var8++;
            }

            VehicleRoadPath.Waypoint var10 = var1.get(var8);
            VehicleRoadPath.Waypoint var11 = var1.get(var8 + 1);
            float var12 = var1.cumulativeDistances[var8 + 1] - var1.cumulativeDistances[var8];
            if (var12 < 0.001F || Math.abs(var10.z - var11.z) > 0.5F) {
               return false;
            }

            float var13 = Math.max(0.0F, Math.min(1.0F, (var9 - var1.cumulativeDistances[var8]) / var12));
            VehicleDrivingLine.Pose var14 = VehicleDrivingLine.bodyPose(var10, var11, var13, var2);
            if (!var0.poseClear(var14.x, var14.y, (float)Math.atan2(var14.forwardY, var14.forwardX), var2 != null ? var2.halfLength : 1.45F, var5)) {
               return false;
            }

            if (var9 >= var6) {
               return true;
            }

            var9 = Math.min(var6, var9 + 0.35F);
         }
      } else {
         return false;
      }
   }

   static VehicleLocalAccessPlanner.Path findToPortal(
      VehicleLocalAccessPlanner.Grid var0, float var1, float var2, float var3, float var4, float var5, int var6, float var7, float var8
   ) {
      return findToPortal(var0, var1, var2, var3, var4, var5, var6, var7, var8, 1.45F, 0.0F);
   }

   private static VehicleLocalAccessPlanner.Path findToPortal(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      int var6,
      float var7,
      float var8,
      float var9,
      float var10
   ) {
      if (var0 == null) {
         return null;
      } else {
         int var11 = (int)Math.floor(var1);
         int var12 = (int)Math.floor(var2);
         if (!var0.driveable(var11, var12)) {
            return null;
         } else if (var0.portal(var11, var12)) {
            ArrayList var18 = new ArrayList();
            var18.add(new VehicleRoadPath.Waypoint(var1, var2, var3));
            return new VehicleLocalAccessPlanner.Path(var18, true);
         } else {
            VehicleLocalAccessPlanner.Bounds var13 = new VehicleLocalAccessPlanner.Bounds(var11 - var6, var12 - var6, var11 + var6, var12 + var6);
            final ArrayList<VehicleLocalAccessPlanner.Portal> var14 = new ArrayList();

            for (int var15 = var13.minY; var15 <= var13.maxY; var15++) {
               for (int var16 = var13.minX; var16 <= var13.maxX; var16++) {
                  if (var0.portal(var16, var15)) {
                     float var17 = distance(var1, var2, var16 + 0.5F, var15 + 0.5F);
                     if (var17 <= var6 + 0.75F) {
                        var14.add(new VehicleLocalAccessPlanner.Portal(var16, var15, var17));
                     }
                  }
               }
            }

            if (var14.isEmpty()) {
               return null;
            } else {
               var14.sort(Comparator.comparingDouble(var0x -> var0x.distance));
               if (var14.size() > 96) {
                  var14.subList(96, var14.size()).clear();
               }

               VehicleLocalAccessPlanner.Goal var19 = new VehicleLocalAccessPlanner.Goal() {
                  @Override
                  public boolean reached(float var1, float var2x) {
                     for (VehicleLocalAccessPlanner.Portal var4x : var14) {
                        if (var4x.x == (int)Math.floor(var1) && var4x.y == (int)Math.floor(var2x)) {
                           return true;
                        }
                     }

                     return false;
                  }

                  @Override
                  public float heuristic(float var1, float var2x) {
                     float var3x = Float.MAX_VALUE;

                     for (VehicleLocalAccessPlanner.Portal var5x : var14) {
                        var3x = Math.min(var3x, VehicleLocalAccessPlanner.distance(var1, var2x, var5x.x + 0.5F, var5x.y + 0.5F));
                     }

                     return var3x;
                  }
               };
               return search(var0, var1, var2, var3, var4, var5, var13, var19, var7, var8, var9, var10, null);
            }
         }
      }
   }

   static VehicleLocalAccessPlanner.Path findToPoint(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      int var8,
      float var9,
      float var10,
      float var11
   ) {
      return findToPoint(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, 1.45F, 0.0F);
   }

   private static VehicleLocalAccessPlanner.Path findToPoint(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      int var8,
      float var9,
      float var10,
      float var11,
      float var12,
      float var13
   ) {
      return findToPoint(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, var12, var13, Float.NaN, Float.NaN);
   }

   private static VehicleLocalAccessPlanner.Path findToPoint(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      final float var3,
      final float var4,
      float var5,
      float var6,
      float var7,
      int var8,
      float var9,
      float var10,
      float var11,
      float var12,
      float var13,
      float var14,
      float var15
   ) {
      if (var0 == null) {
         return null;
      } else {
         int var16 = (int)Math.floor(var1);
         int var17 = (int)Math.floor(var2);
         if (!var0.driveable(var16, var17)) {
            return null;
         } else {
            int var18 = (int)Math.floor(var3);
            int var19 = (int)Math.floor(var4);
            int var20 = Math.max(4, Math.min(12, var8));
            VehicleLocalAccessPlanner.Bounds var21 = new VehicleLocalAccessPlanner.Bounds(
               Math.min(var16, var18) - var20, Math.min(var17, var19) - var20, Math.max(var16, var18) + var20, Math.max(var17, var19) + var20
            );
            if (var21.width() <= var8 * 2 + 1 && var21.height() <= var8 * 2 + 1) {
               final float var22 = Math.max(0.25F, var11);
               VehicleLocalAccessPlanner.Goal var23 = new VehicleLocalAccessPlanner.Goal() {
                  @Override
                  public boolean reached(float var1, float var2x) {
                     return VehicleLocalAccessPlanner.distance(var1, var2x, var3, var4) <= var22;
                  }

                  @Override
                  public float heuristic(float var1, float var2x) {
                     return VehicleLocalAccessPlanner.distance(var1, var2x, var3, var4);
                  }
               };
               return search(
                  var0, var1, var2, var5, var6, var7, var21, var23, var9, var10, var12, var13, new VehicleLocalAccessPlanner.Target(var3, var4, var14, var15)
               );
            } else {
               return null;
            }
         }
      }
   }

   private static VehicleLocalAccessPlanner.Path search(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleLocalAccessPlanner.Bounds var6,
      VehicleLocalAccessPlanner.Goal var7,
      float var8,
      float var9,
      float var10,
      float var11,
      VehicleLocalAccessPlanner.Target var12
   ) {
      VehicleLocalAccessPlanner.Search var13 = new VehicleLocalAccessPlanner.Search(
         var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, var12
      );
      var13.advance(24000, Long.MAX_VALUE);
      return var13.result;
   }

   static VehicleLocalAccessPlanner.Search beginLoadedPointSearch(
      Object var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      VehicleAccess.VehicleGeometry var8,
      float var9,
      float var10,
      float var11
   ) {
      VehicleLocalAccessPlanner.RuntimeGrid var12 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var5), var8);
      if (var12 != null && var12.loadedNear(var3, var4)) {
         float var13 = distance(var1, var2, var3, var4);
         if (var13 > 70.0F) {
            return null;
         } else {
            byte var14 = 12;
            VehicleLocalAccessPlanner.Bounds var15 = new VehicleLocalAccessPlanner.Bounds(
               (int)Math.floor(Math.min(var1, var3)) - var14,
               (int)Math.floor(Math.min(var2, var4)) - var14,
               (int)Math.floor(Math.max(var1, var3)) + var14,
               (int)Math.floor(Math.max(var2, var4)) + var14
            );
            VehicleLocalAccessPlanner.Goal var16 = pointGoal(var3, var4, Math.max(0.25F, var9));
            return new VehicleLocalAccessPlanner.Search(
               var12,
               var1,
               var2,
               var5,
               var6,
               var7,
               var15,
               var16,
               planningHalfWidth(var8),
               var8 != null ? var8.minimumTurnRadius : 3.2F,
               var8 != null ? var8.halfLength : 1.45F,
               var8 != null ? var8.rearAxleOffset : 0.0F,
               new VehicleLocalAccessPlanner.Target(var3, var4, var10, var11)
            );
         }
      } else {
         return null;
      }
   }

   static VehicleLocalAccessPlanner.Search beginLoadedRouteJoinSearch(
      Object var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6, VehicleRoadPath.Route var7, float var8
   ) {
      return beginLoadedRouteJoinSearch(var0, var1, var2, var3, var4, var5, var6, var7, var8, planningHalfWidth(var6));
   }

   static VehicleLocalAccessPlanner.Search beginLoadedRouteJoinSearch(
      Object var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleAccess.VehicleGeometry var6,
      VehicleRoadPath.Route var7,
      float var8,
      float var9
   ) {
      VehicleLocalAccessPlanner.RuntimeGrid var10 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var3), var6);
      return beginRouteJoinSearch(var10, var1, var2, var3, var4, var5, var6, var7, var8, var9);
   }

   static VehicleLocalAccessPlanner.Search beginLoadedForwardCorridorSearch(
      Object var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6, VehicleRoadPath.Route var7, float var8
   ) {
      return beginLoadedForwardCorridorSearch(var0, var1, var2, var3, var4, var5, var6, var7, var8, planningHalfWidth(var6));
   }

   static VehicleLocalAccessPlanner.Search beginLoadedForwardCorridorSearch(
      Object var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleAccess.VehicleGeometry var6,
      VehicleRoadPath.Route var7,
      float var8,
      float var9
   ) {
      VehicleLocalAccessPlanner.RuntimeGrid var10 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var3), var6);
      return beginForwardCorridorSearch(var10, var1, var2, var3, var4, var5, var6, var7, var8, var9);
   }

   static VehicleLocalAccessPlanner.Search beginForwardCorridorSearch(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleAccess.VehicleGeometry var6,
      VehicleRoadPath.Route var7,
      float var8
   ) {
      return beginForwardCorridorSearch(var0, var1, var2, var3, var4, var5, var6, var7, var8, planningHalfWidth(var6));
   }

   static VehicleLocalAccessPlanner.Search beginForwardCorridorSearch(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleAccess.VehicleGeometry var6,
      VehicleRoadPath.Route var7,
      float var8,
      float var9
   ) {
      if (var0 != null && var7 != null && var7.size() >= 2) {
         float var10 = var6 != null ? var6.halfLength : 1.45F;
         final ArrayList<VehicleLocalAccessPlanner.Target> var11 = new ArrayList();

         for (float var15 : new float[]{20.0F, 12.0F, 8.0F}) {
            float var16 = var8 + var15;
            if (!(var16 + 8.0F > var7.totalLength)) {
               int var17 = 0;

               while (var17 < var7.size() - 2 && var7.cumulativeDistances[var17 + 1] <= var16) {
                  var17++;
               }

               VehicleRoadPath.Waypoint var18 = var7.get(var17);
               VehicleRoadPath.Waypoint var19 = var7.get(var17 + 1);
               float var20 = var7.cumulativeDistances[var17 + 1] - var7.cumulativeDistances[var17];
               if (!(var20 < 0.001F) && !(Math.abs(var18.z - var3) > 0.5F) && !(Math.abs(var19.z - var3) > 0.5F)) {
                  float var21 = (var16 - var7.cumulativeDistances[var17]) / var20;
                  float var22 = (var19.x - var18.x) / var20;
                  float var23 = (var19.y - var18.y) / var20;
                  float var24 = VehicleDrivingLine.bodyCenterX(var18.x + (var19.x - var18.x) * var21, var22, var23, var6);
                  float var25 = VehicleDrivingLine.bodyCenterY(var18.y + (var19.y - var18.y) * var21, var22, var23, var6);
                  float var26 = (float)Math.atan2(var23, var22);

                  for (float var27 = 2.0F; var27 <= 15.0F; var27++) {
                     for (int var31 : new int[]{-1, 1}) {
                        float var32 = var24 - var23 * var27 * var31;
                        float var33 = var25 + var22 * var27 * var31;
                        if (!(distance(var1, var2, var32, var33) > 70.0F)
                           && var0.poseClear(var32, var33, var26, var10, var9)
                           && var0.poseClear(var32 + var22 * 4.0F, var33 + var23 * 4.0F, var26, var10, var9)
                           && var0.poseClear(var32 + var22 * 8.0F, var33 + var23 * 8.0F, var26, var10, var9)) {
                           var11.add(new VehicleLocalAccessPlanner.Target(var32, var33, var22, var23));
                        }
                     }
                  }

                  if (!var11.isEmpty()) {
                     break;
                  }
               }
            }
         }

         if (var11.isEmpty()) {
            return null;
         } else {
            int var34 = (int)Math.floor(var1);
            int var35 = (int)Math.floor(var2);
            int var36 = var34;
            int var37 = var35;

            for (VehicleLocalAccessPlanner.Target var40 : var11) {
               var34 = Math.min(var34, (int)Math.floor(var40.x));
               var35 = Math.min(var35, (int)Math.floor(var40.y));
               var36 = Math.max(var36, (int)Math.floor(var40.x));
               var37 = Math.max(var37, (int)Math.floor(var40.y));
            }

            VehicleLocalAccessPlanner.Goal var39 = new VehicleLocalAccessPlanner.Goal() {
               @Override
               public boolean reached(float var1, float var2x) {
                  return false;
               }

               @Override
               public float heuristic(float var1, float var2x) {
                  float var3x = Float.MAX_VALUE;

                  for (VehicleLocalAccessPlanner.Target var5x : var11) {
                     var3x = Math.min(var3x, VehicleLocalAccessPlanner.distance(var1, var2x, var5x.x, var5x.y));
                  }

                  return 2.0F * Math.max(0.0F, var3x - 1.5F);
               }
            };
            return new VehicleLocalAccessPlanner.Search(
               var0,
               var1,
               var2,
               var3,
               var4,
               var5,
               new VehicleLocalAccessPlanner.Bounds(var34 - 12, var35 - 12, var36 + 12, var37 + 12),
               var39,
               var9,
               var6 != null ? var6.minimumTurnRadius : 3.2F,
               var10,
               var6 != null ? var6.rearAxleOffset : 0.0F,
               var11.toArray(new VehicleLocalAccessPlanner.Target[0])
            );
         }
      } else {
         return null;
      }
   }

   static VehicleLocalAccessPlanner.Search beginRouteJoinSearch(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleAccess.VehicleGeometry var6,
      VehicleRoadPath.Route var7,
      float var8
   ) {
      return beginRouteJoinSearch(var0, var1, var2, var3, var4, var5, var6, var7, var8, planningHalfWidth(var6));
   }

   static VehicleLocalAccessPlanner.Search beginRouteJoinSearch(
      VehicleLocalAccessPlanner.Grid var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      VehicleAccess.VehicleGeometry var6,
      VehicleRoadPath.Route var7,
      float var8,
      float var9
   ) {
      if (var0 != null && var7 != null && var7.size() >= 2) {
         float var10 = var6 != null ? var6.halfLength : 1.45F;
         float var11 = var6 != null ? var6.minimumTurnRadius : 3.2F;
         final ArrayList<VehicleLocalAccessPlanner.Target> var12 = new ArrayList();
         float var13 = Math.min(var7.totalLength, var8 + 56.0F);
         int var14 = (int)Math.floor(var1);
         int var15 = (int)Math.floor(var2);
         int var16 = var14;
         int var17 = var15;
         int var18 = 0;

         for (float var19 = Math.max(0.0F, var8);
            var19 <= var13 + 0.01F && var12.size() < 10;
            var19 = var19 >= var13 ? var13 + 1.0F : Math.min(var13, var19 + 6.0F)
         ) {
            while (var18 < var7.size() - 2 && var7.cumulativeDistances[var18 + 1] <= var19 + 0.001F) {
               var18++;
            }

            VehicleRoadPath.Waypoint var20 = var7.get(var18);
            VehicleRoadPath.Waypoint var21 = var7.get(var18 + 1);
            float var22 = var7.cumulativeDistances[var18 + 1] - var7.cumulativeDistances[var18];
            if (!(var22 < 0.001F) && !(Math.abs(var20.z - var3) > 0.5F) && !(Math.abs(var21.z - var3) > 0.5F)) {
               float var23 = Math.min(1.0F, Math.max(0.0F, (var19 - var7.cumulativeDistances[var18]) / var22));
               float var24 = var20.x + (var21.x - var20.x) * var23;
               float var25 = var20.y + (var21.y - var20.y) * var23;
               float var26 = var21.x - var20.x;
               float var27 = var21.y - var20.y;
               float var28 = (float)Math.sqrt(var26 * var26 + var27 * var27);
               if (!(var28 < 0.001F)) {
                  float var29 = var26 / var28;
                  float var30 = var27 / var28;
                  float var31 = VehicleDrivingLine.bodyCenterX(var24, var29, var30, var6);
                  float var32 = VehicleDrivingLine.bodyCenterY(var25, var29, var30, var6);
                  if (!(distance(var1, var2, var31, var32) > 70.0F)
                     && var0.poseClear(var31, var32, (float)Math.atan2(var30, var29), var10, var9)
                     && (!(var8 > 0.1F) || roadSegmentClear(var0, var7, var6, var19 - 7.0F, var19 + 10.0F, var9))) {
                     var12.add(new VehicleLocalAccessPlanner.Target(var31, var32, var29, var30, var18 + 1, var19));
                     var14 = Math.min(var14, (int)Math.floor(var31));
                     var15 = Math.min(var15, (int)Math.floor(var32));
                     var16 = Math.max(var16, (int)Math.floor(var31));
                     var17 = Math.max(var17, (int)Math.floor(var32));
                  }
               }
            }
         }

         if (var12.isEmpty()) {
            return null;
         } else {
            VehicleLocalAccessPlanner.Bounds var33 = new VehicleLocalAccessPlanner.Bounds(var14 - 12, var15 - 12, var16 + 12, var17 + 12);
            VehicleLocalAccessPlanner.Goal var34 = new VehicleLocalAccessPlanner.Goal() {
               @Override
               public boolean reached(float var1, float var2x) {
                  return false;
               }

               @Override
               public float heuristic(float var1, float var2x) {
                  float var3x = Float.MAX_VALUE;

                  for (VehicleLocalAccessPlanner.Target var5x : var12) {
                     var3x = Math.min(var3x, VehicleLocalAccessPlanner.distance(var1, var2x, var5x.x, var5x.y));
                  }

                  return 2.0F * Math.max(0.0F, var3x - 1.5F);
               }
            };
            return new VehicleLocalAccessPlanner.Search(
               var0,
               var1,
               var2,
               var3,
               var4,
               var5,
               var33,
               var34,
               var9,
               var11,
               var10,
               var6 != null ? var6.rearAxleOffset : 0.0F,
               var12.toArray(new VehicleLocalAccessPlanner.Target[0])
            );
         }
      } else {
         return null;
      }
   }

   private static VehicleLocalAccessPlanner.Goal pointGoal(final float var0, final float var1, final float var2) {
      return new VehicleLocalAccessPlanner.Goal() {
         @Override
         public boolean reached(float var1x, float var2x) {
            return VehicleLocalAccessPlanner.distance(var1x, var2x, var0, var1) <= var2;
         }

         @Override
         public float heuristic(float var1x, float var2x) {
            return Math.max(0.0F, VehicleLocalAccessPlanner.distance(var1x, var2x, var0, var1) - var2);
         }
      };
   }

   static VehicleRoadPath.Route prepend(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1) {
      return prepend(var0, var1, null);
   }

   static VehicleRoadPath.Route prepend(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1, VehicleAccess.VehicleGeometry var2) {
      if (var0 != null && var1 != null && !var1.points.isEmpty()) {
         ArrayList var3 = new ArrayList();
         VehicleRoadPath.Waypoint var4 = var0.get(0);
         VehicleRoadPath.Waypoint var5 = var0.get(Math.min(1, var0.size() - 1));

         for (VehicleRoadPath.Waypoint var7 : guidePoints(var1, var2, var5.x - var4.x, var5.y - var4.y)) {
            addPoint(var3, var7);
         }

         float var11 = pathLength(var3);

         for (int var12 = 0; var12 < var0.size(); var12++) {
            addPoint(var3, var0.get(var12));
         }

         if (var3.size() < 2) {
            return var0;
         } else {
            float var13 = Math.max(0.0F, pathLength(var3) - var0.totalLength);
            ArrayList var8 = new ArrayList();

            for (VehicleRoadPath.TurnEvent var10 : var0.turnEvents) {
               var8.add(new VehicleRoadPath.TurnEvent(var10.x, var10.y, var10.z, var10.distance + var13, var10.angleRad, var10.width, var10.kind));
            }

            float var14 = var0.guidedPrefixLength > 0.0F ? Math.max(var11, var0.guidedPrefixLength + var13) : 0.0F;
            return new VehicleRoadPath.Route(var3, var8, var0.snappedToRoad, var0.reachesDestination, "local-access", var14);
         }
      } else {
         return var0;
      }
   }

   static VehicleRoadPath.Route append(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1, boolean var2) {
      return append(var0, var1, var2, null);
   }

   static VehicleRoadPath.Route append(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1, boolean var2, VehicleAccess.VehicleGeometry var3) {
      if (var0 != null && var1 != null && !var1.points.isEmpty()) {
         ArrayList var4 = new ArrayList<>(var0.waypoints);

         for (VehicleRoadPath.Waypoint var6 : guidePoints(var1, var3, Float.NaN, Float.NaN)) {
            addPoint(var4, var6);
         }

         return new VehicleRoadPath.Route(var4, new ArrayList<>(var0.turnEvents), var0.snappedToRoad, var2, "local-access", var0.guidedPrefixLength);
      } else {
         return var0;
      }
   }

   static VehicleRoadPath.Route localRoute(VehicleLocalAccessPlanner.Path var0) {
      return localRoute(var0, null);
   }

   static VehicleRoadPath.Route localRoute(VehicleLocalAccessPlanner.Path var0, VehicleAccess.VehicleGeometry var1) {
      if (var0 != null && var0.points.size() >= 2) {
         ArrayList var2 = guidePoints(var0, var1, Float.NaN, Float.NaN);
         return new VehicleRoadPath.Route(var2, new ArrayList<>(), false, true, "local-destination", pathLength(var2));
      } else {
         return null;
      }
   }

   static VehicleRoadPath.Route forwardCorridorRoute(VehicleLocalAccessPlanner.Path var0, VehicleAccess.VehicleGeometry var1) {
      if (var0 != null && var0.points.size() >= 2) {
         ArrayList var2 = guidePoints(var0, var1, Float.NaN, Float.NaN);
         return new VehicleRoadPath.Route(var2, new ArrayList<>(), false, false, "local-detour", pathLength(var2));
      } else {
         return null;
      }
   }

   static VehicleRoadPath.Route splice(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1, int var2) {
      return splice(var0, var1, var2, null);
   }

   static VehicleRoadPath.Route splice(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1, int var2, VehicleAccess.VehicleGeometry var3) {
      return var0 != null && var2 >= 1 && var2 < var0.size() ? splice(var0, var1, var0.cumulativeDistances[var2], var3) : null;
   }

   static VehicleRoadPath.Route splice(VehicleRoadPath.Route var0, VehicleLocalAccessPlanner.Path var1, float var2, VehicleAccess.VehicleGeometry var3) {
      if (var0 != null && var1 != null && var1.points.size() >= 2 && !(var2 <= 0.0F) && !(var2 > var0.totalLength)) {
         int var4 = 1;

         while (var4 < var0.size() - 1 && var0.cumulativeDistances[var4] < var2) {
            var4++;
         }

         VehicleRoadPath.Waypoint var5 = var0.get(var4 - 1);
         VehicleRoadPath.Waypoint var6 = var0.get(var4);
         float var7 = var0.cumulativeDistances[var4] - var0.cumulativeDistances[var4 - 1];
         if (var7 < 0.001F) {
            return null;
         } else {
            float var8 = Math.min(1.0F, Math.max(0.0F, (var2 - var0.cumulativeDistances[var4 - 1]) / var7));
            VehicleRoadPath.Waypoint var9 = new VehicleRoadPath.Waypoint(
               var5.x + (var6.x - var5.x) * var8, var5.y + (var6.y - var5.y) * var8, var5.z + (var6.z - var5.z) * var8
            );
            VehicleRoadPath.Waypoint var10 = var8 >= 0.999F && var4 < var0.size() - 1 ? var0.get(var4 + 1) : var6;
            float var11 = var10.x - var9.x;
            float var12 = var10.y - var9.y;
            if (var11 * var11 + var12 * var12 < 0.001F) {
               var11 = var9.x - var5.x;
               var12 = var9.y - var5.y;
            }

            ArrayList var13 = guidePoints(var1, var3, var11, var12);
            if (distance(((VehicleRoadPath.Waypoint)var13.get(var13.size() - 1)).x, ((VehicleRoadPath.Waypoint)var13.get(var13.size() - 1)).y, var9.x, var9.y)
               > 0.25F) {
               return null;
            } else {
               float var14 = pathLength(var13);
               addPoint(var13, var9);

               for (int var15 = var4; var15 < var0.size(); var15++) {
                  addPoint(var13, var0.get(var15));
               }

               float var19 = var14 - var2;
               ArrayList var16 = new ArrayList();

               for (VehicleRoadPath.TurnEvent var18 : var0.turnEvents) {
                  if (!(var18.distance < var2)) {
                     var16.add(new VehicleRoadPath.TurnEvent(var18.x, var18.y, var18.z, var18.distance + var19, var18.angleRad, var18.width, var18.kind));
                  }
               }

               return new VehicleRoadPath.Route(
                  var13, var16, var0.snappedToRoad, var0.reachesDestination, "local-access".equals(var0.source) ? "local-access" : "local-detour", var14
               );
            }
         }
      } else {
         return null;
      }
   }

   static VehicleRoadPath.Route dropPrefix(VehicleRoadPath.Route var0, float var1) {
      if (var0 != null && var0.size() >= 2) {
         int var2 = 0;

         while (var2 < var0.size() - 1 && var0.cumulativeDistances[var2] < var1 - 0.1F) {
            var2++;
         }

         if (var2 >= var0.size() - 1) {
            return null;
         } else {
            ArrayList var3 = new ArrayList();

            for (int var4 = var2; var4 < var0.size(); var4++) {
               var3.add(var0.get(var4));
            }

            float var8 = var0.cumulativeDistances[var2];
            ArrayList var5 = new ArrayList();

            for (VehicleRoadPath.TurnEvent var7 : var0.turnEvents) {
               if (!(var7.distance < var8)) {
                  var5.add(new VehicleRoadPath.TurnEvent(var7.x, var7.y, var7.z, var7.distance - var8, var7.angleRad, var7.width, var7.kind));
               }
            }

            return new VehicleRoadPath.Route(
               var3, var5, var0.snappedToRoad, var0.reachesDestination, var0.source, Math.max(0.0F, var0.guidedPrefixLength - var8)
            );
         }
      } else {
         return null;
      }
   }

   static boolean validateLoaded(Object var0, VehicleLocalAccessPlanner.Path var1, VehicleAccess.VehicleGeometry var2) {
      if (var1 != null && var1.points.size() >= 2) {
         VehicleRoadPath.Waypoint var3 = var1.first();
         VehicleLocalAccessPlanner.RuntimeGrid var4 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var3.z), var2);
         if (var4 == null) {
            return false;
         } else {
            float var5 = var2 != null ? var2.halfLength : 1.45F;
            float var6 = planningHalfWidth(var2);

            for (int var7 = 0; var7 < var1.points.size(); var7++) {
               VehicleRoadPath.Waypoint var8 = var1.points.get(var7);
               VehicleRoadPath.Waypoint var9 = var1.points.get(Math.min(var7 + 1, var1.points.size() - 1));
               VehicleRoadPath.Waypoint var10 = var1.points.get(Math.max(0, var7 - 1));
               float var11 = var9.x - var8.x;
               float var12 = var9.y - var8.y;
               if (var11 * var11 + var12 * var12 < 0.01F) {
                  var11 = var8.x - var10.x;
                  var12 = var8.y - var10.y;
               }

               float var13 = var1.headings != null && var1.headings.size() == var1.points.size() ? var1.headings.get(var7) : (float)Math.atan2(var12, var11);
               if (!var4.poseClear(var8.x, var8.y, var13, var5, var6)) {
                  return false;
               }
            }

            return true;
         }
      } else {
         return false;
      }
   }

   static boolean followedPrefixClear(Object var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3, float var4, float var5) {
      VehicleLocalAccessPlanner.RuntimeGrid var6 = var1 != null && !var1.isEmpty()
         ? VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var1.get(0).z), var2)
         : null;
      return followedPrefixClear((VehicleLocalAccessPlanner.Grid)var6, var1, var2, var3, var4, var5);
   }

   static boolean followedLoaded(
      Object var0, VehicleRoadPath.Route var1, VehicleLocalAccessPlanner.Path var2, VehicleAccess.VehicleGeometry var3, float var4, float var5, float var6
   ) {
      if (var1 != null && var2 != null) {
         boolean var7 = var2.reversePrefixLength > 0.0F;
         VehicleRoadPath.Route var8 = var7 ? dropPrefix(var1, var2.reversePrefixLength) : var1;
         if (var8 != null && !var8.isEmpty()) {
            VehicleRoadPath.Waypoint var9 = var8.get(0);
            return followedPrefixClear(var0, var8, var3, var7 ? var9.bodyX : var4, var7 ? var9.bodyY : var5, var7 ? var9.bodyHeading : var6);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   static boolean followedPrefixClear(
      VehicleLocalAccessPlanner.Grid var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3, float var4, float var5
   ) {
      if (var0 != null && var1 != null && var1.size() >= 2 && var2 != null && Float.isFinite(var5)) {
         VehiclePathFollower var6 = new VehiclePathFollower(var1, var2);
         float var7 = Math.min(var1.totalLength - 0.8F, var1.guidedPrefixLength > 0.0F ? var1.guidedPrefixLength + 8.0F : var1.totalLength);
         if (var7 <= 0.0F) {
            return false;
         } else {
            float var8 = 12.0F;
            float var9 = var8 / 3.6F;
            float var10 = 0.18F;
            float var11 = var10 / var9;
            float var12 = 0.0F;
            float var13 = 0.0F;
            float var14 = -1.0F;
            int var15 = 0;
            long var16 = 0L;

            for (int var18 = 0; var18 < 1000; var18++) {
               if (!var0.poseClear(var3, var4, var5, var2.halfLength, var2.halfWidth + 0.03F)) {
                  return false;
               }

               float var19 = (float)Math.cos(var5);
               float var20 = (float)Math.sin(var5);
               float var21 = VehicleDrivingLine.guideX(var3, var19, var20, var2);
               float var22 = VehicleDrivingLine.guideY(var4, var19, var20, var2);
               VehicleDrivePath.Projection var23 = var6.project(var21, var22);
               if (var23 == null) {
                  return false;
               }

               if (var23.routeDistance >= var7) {
                  return true;
               }

               if (var23.routeDistance <= var14 + 0.01F) {
                  if (++var15 > 65) {
                     return false;
                  }
               } else {
                  var15 = 0;
               }

               var14 = var23.routeDistance;
               VehicleDrivePath.Sample var24 = var6.lookahead(var23, var8, 3.72F);
               if (var24 == null) {
                  return false;
               }

               float var25 = var24.x - var21;
               float var26 = var24.y - var22;
               float var27 = (float)Math.hypot(var25, var26);
               if (var27 < 0.1F) {
                  return false;
               }

               float var28 = (var19 * var26 - var20 * var25) / var27;
               float var29 = (float)Math.acos(clamp((var19 * var25 + var20 * var26) / var27, -1.0F, 1.0F));
               float var30 = var6.steering(var28, var29, var27, var8, var12, var16);
               var13 += (var30 - var13) * Math.min(1.0F, var11 / 0.35F);
               var12 = 1.2F * var9 / var2.wheelbase * (float)Math.tan(var13 * var2.maxSteeringAngle);
               float var31 = var5;
               var5 += var12 * var11;
               var3 += (float)Math.cos(var5) * var10 + ((float)Math.cos(var31) - (float)Math.cos(var5)) * var2.rearAxleOffset;
               var4 += (float)Math.sin(var5) * var10 + ((float)Math.sin(var31) - (float)Math.sin(var5)) * var2.rearAxleOffset;
               var16 += 54L;
            }

            return false;
         }
      } else {
         return false;
      }
   }

   static float extendVerifiedDistance(Object var0, VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, float var3) {
      if (var1 != null && var1.size() >= 2) {
         VehicleLocalAccessPlanner.RuntimeGrid var4 = VehicleLocalAccessPlanner.RuntimeGrid.create(var0, (int)Math.floor(var1.get(0).z), var2);
         if (var4 == null) {
            return var3;
         } else {
            float var5 = clamp(var3, 0.0F, var1.totalLength);
            float var6 = Math.min(var1.totalLength, var5 + 12.0F);
            if (var5 >= var6) {
               return var5;
            } else {
               float var7 = var2 != null ? var2.halfLength : 1.45F;
               float var8 = var2 != null ? var2.sweptHalfWidth : 1.05F;
               int var9 = 0;

               while (var9 < var1.size() - 2 && var1.cumulativeDistances[var9 + 1] < var5) {
                  var9++;
               }

               for (float var10 = Math.min(var6, var5 + 0.4F); var10 <= var6 + 0.001F; var10 = Math.min(var6, var10 + 0.4F)) {
                  while (var9 < var1.size() - 2 && var1.cumulativeDistances[var9 + 1] < var10) {
                     var9++;
                  }

                  VehicleRoadPath.Waypoint var11 = var1.get(var9);
                  VehicleRoadPath.Waypoint var12 = var1.get(var9 + 1);
                  float var13 = var1.cumulativeDistances[var9 + 1] - var1.cumulativeDistances[var9];
                  if (var13 < 0.001F || Math.abs(var11.z - var12.z) > 0.5F) {
                     break;
                  }

                  float var14 = clamp((var10 - var1.cumulativeDistances[var9]) / var13, 0.0F, 1.0F);
                  VehicleDrivingLine.Pose var15 = VehicleDrivingLine.bodyPose(var11, var12, var14, var2);
                  if (!var4.poseClear(var15.x, var15.y, (float)Math.atan2(var15.forwardY, var15.forwardX), var7, var8)
                     || !VehicleRoadPath.isTrustedRoadPoint(var15.x, var15.y, var11.z) && var4.mutableNear(var15.x, var15.y)) {
                     break;
                  }

                  var5 = var10;
                  if (var10 >= var6) {
                     break;
                  }
               }

               return var5;
            }
         }
      } else {
         return var3;
      }
   }

   private static void addPoint(ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRoadPath.Waypoint var1) {
      if (var1 != null) {
         if (!var0.isEmpty()) {
            VehicleRoadPath.Waypoint var2 = (VehicleRoadPath.Waypoint)var0.get(var0.size() - 1);
            float var3 = var1.x - var2.x;
            float var4 = var1.y - var2.y;
            if (var3 * var3 + var4 * var4 <= 0.0144F) {
               return;
            }
         }

         var0.add(var1);
      }
   }

   private static void addPosePoint(ArrayList<VehicleRoadPath.Waypoint> var0, ArrayList<Float> var1, VehicleRoadPath.Waypoint var2, float var3) {
      int var4 = var0.size();
      addPoint(var0, var2);
      if (var0.size() > var4) {
         var1.add(var3);
      } else if (!var1.isEmpty()) {
         var1.set(var1.size() - 1, var3);
      }
   }

   static float pathLength(ArrayList<VehicleRoadPath.Waypoint> var0) {
      float var1 = 0.0F;

      for (int var2 = 1; var2 < var0.size(); var2++) {
         var1 += distance(
            ((VehicleRoadPath.Waypoint)var0.get(var2 - 1)).x,
            ((VehicleRoadPath.Waypoint)var0.get(var2 - 1)).y,
            ((VehicleRoadPath.Waypoint)var0.get(var2)).x,
            ((VehicleRoadPath.Waypoint)var0.get(var2)).y
         );
      }

      return var1;
   }

   private static ArrayList<VehicleRoadPath.Waypoint> guidePoints(
      VehicleLocalAccessPlanner.Path var0, VehicleAccess.VehicleGeometry var1, float var2, float var3
   ) {
      ArrayList var4 = new ArrayList();
      if (var0 == null) {
         return var4;
      } else if (var1 == null) {
         var4.addAll(var0.points);
         return var4;
      } else {
         int var5 = var0.points.size() - 1;

         for (int var6 = 0; var6 <= var5; var6++) {
            VehicleRoadPath.Waypoint var7 = var0.points.get(var6);
            VehicleRoadPath.Waypoint var8 = var0.points.get(var6 < var5 ? var6 + 1 : Math.max(0, var6 - 1));
            float var9 = var6 < var5 ? var8.x - var7.x : var7.x - var8.x;
            float var10 = var6 < var5 ? var8.y - var7.y : var7.y - var8.y;
            if (var0.headings != null && var0.headings.size() == var0.points.size()) {
               var9 = (float)Math.cos(var0.headings.get(var6).floatValue());
               var10 = (float)Math.sin(var0.headings.get(var6).floatValue());
            }

            if (var6 == var5 && Float.isFinite(var2) && Float.isFinite(var3)) {
               var9 = var2;
               var10 = var3;
            }

            float var11 = (float)Math.sqrt(var9 * var9 + var10 * var10);
            float var12 = var11 > 0.001F ? var9 / var11 : 1.0F;
            float var13 = var11 > 0.001F ? var10 / var11 : 0.0F;
            addPoint(
               var4,
               new VehicleRoadPath.Waypoint(
                  VehicleDrivingLine.guideX(var7.x, var12, var13, var1),
                  VehicleDrivingLine.guideY(var7.y, var12, var13, var1),
                  var7.z,
                  var7.x,
                  var7.y,
                  var0.headings != null && var0.headings.size() == var0.points.size() ? var0.headings.get(var6) : (float)Math.atan2(var13, var12)
               )
            );
         }

         return var4;
      }
   }

   static boolean poseOverlapsVehicle(float var0, float var1, float var2, float var3, float var4, VehiclePoly var5) {
      if (var5 == null) {
         return true;
      } else {
         float var6 = (float)Math.cos(var2);
         float var7 = (float)Math.sin(var2);
         float var8 = -var7 * var4;
         float var9 = var6 * var4;
         float var10 = var6 * var3;
         float var11 = var7 * var3;
         float[] var12 = new float[]{var0 + var10 + var8, var0 + var10 - var8, var0 - var10 - var8, var0 - var10 + var8};
         float[] var13 = new float[]{var1 + var11 + var9, var1 + var11 - var9, var1 - var11 - var9, var1 - var11 + var9};
         float[] var14 = new float[]{var5.x1, var5.x2, var5.x3, var5.x4};
         float[] var15 = new float[]{var5.y1, var5.y2, var5.y3, var5.y4};
         return VehicleObstacleScanner.turnaroundPolygonsOverlap(var12, var13, var14, var15, 0.03F);
      }
   }

   private static float distance(float var0, float var1, float var2, float var3) {
      float var4 = var2 - var0;
      float var5 = var3 - var1;
      return (float)Math.sqrt(var4 * var4 + var5 * var5);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static int clamp(int var0, int var1, int var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Bounds {
      final int minX;
      final int minY;
      final int maxX;
      final int maxY;

      Bounds(int var1, int var2, int var3, int var4) {
         this.minX = var1;
         this.minY = var2;
         this.maxX = var3;
         this.maxY = var4;
      }

      boolean contains(int var1, int var2) {
         return var1 >= this.minX && var1 <= this.maxX && var2 >= this.minY && var2 <= this.maxY;
      }

      int width() {
         return this.maxX - this.minX + 1;
      }

      int height() {
         return this.maxY - this.minY + 1;
      }
   }

   private interface Goal {
      boolean reached(float var1, float var2);

      float heuristic(float var1, float var2);
   }

   interface Grid {
      boolean driveable(int var1, int var2);

      boolean portal(int var1, int var2);

      boolean segmentClear(float var1, float var2, float var3, float var4, float var5);

      default boolean poseClear(float var1, float var2, float var3, float var4, float var5) {
         float var6 = (float)Math.cos(var3) * (var4 + 0.12F);
         float var7 = (float)Math.sin(var3) * (var4 + 0.12F);
         return this.segmentClear(var1 - var6, var2 - var7, var1 + var6, var2 + var7, var5 + 0.12F);
      }
   }

   private static final class Node {
      final float x;
      final float y;
      final float heading;
      final int turn;
      final int reverseCount;
      final VehicleLocalAccessPlanner.Node parent;
      final float g;
      final float f;

      Node(float var1, float var2, float var3, int var4, int var5, VehicleLocalAccessPlanner.Node var6, float var7, float var8) {
         this.x = var1;
         this.y = var2;
         this.heading = var3;
         this.turn = var4;
         this.reverseCount = var5;
         this.parent = var6;
         this.g = var7;
         this.f = var8;
      }
   }

   static final class Path {
      final ArrayList<VehicleRoadPath.Waypoint> points;
      final ArrayList<Float> headings;
      final boolean alreadyOnRoad;
      final float reversePrefixLength;

      Path(ArrayList<VehicleRoadPath.Waypoint> var1, boolean var2) {
         this(var1, var2, 0.0F);
      }

      Path(ArrayList<VehicleRoadPath.Waypoint> var1, boolean var2, float var3) {
         this(var1, var2, var3, null);
      }

      Path(ArrayList<VehicleRoadPath.Waypoint> var1, boolean var2, float var3, ArrayList<Float> var4) {
         this.points = var1 != null ? var1 : new ArrayList<>();
         this.headings = var4;
         this.alreadyOnRoad = var2;
         this.reversePrefixLength = var3;
      }

      VehicleRoadPath.Waypoint first() {
         return this.points.isEmpty() ? null : this.points.get(0);
      }

      VehicleRoadPath.Waypoint last() {
         return this.points.isEmpty() ? null : this.points.get(this.points.size() - 1);
      }
   }

   private static final class Portal {
      final int x;
      final int y;
      final float distance;

      Portal(int var1, int var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.distance = var3;
      }
   }

   private static final class RuntimeGrid implements VehicleLocalAccessPlanner.Grid {
      final Object currentVehicle;
      final IsoCell cell;
      final int z;
      final ArrayList<BaseVehicle> vehicles = new ArrayList<>();

      private RuntimeGrid(Object var1, IsoCell var2, int var3, VehicleAccess.VehicleGeometry var4) {
         this.currentVehicle = var1;
         this.cell = var2;
         this.z = var3;

         for (BaseVehicle var6 : var2.getVehicles()) {
            if (var6 != null && var6 != var1 && (int)Math.floor(var6.getZ()) == var3) {
               this.vehicles.add(var6);
            }
         }
      }

      static VehicleLocalAccessPlanner.RuntimeGrid create(Object var0, int var1, VehicleAccess.VehicleGeometry var2) {
         try {
            IsoWorld var3 = IsoWorld.instance;
            IsoCell var4 = var3 != null ? var3.getCell() : null;
            return var4 != null && var4.getVehicles() != null ? new VehicleLocalAccessPlanner.RuntimeGrid(var0, var4, var1, var2) : null;
         } catch (Throwable var5) {
            return null;
         }
      }

      boolean loadedNear(float var1, float var2) {
         return this.square((int)Math.floor(var1), (int)Math.floor(var2)) != null;
      }

      @Override
      public boolean driveable(int var1, int var2) {
         IsoGridSquare var3 = this.square(var1, var2);

         try {
            return var3 != null && !VehicleObstacleScanner.squareBlocksVehicle(var3);
         } catch (Throwable var5) {
            return false;
         }
      }

      @Override
      public boolean portal(int var1, int var2) {
         return this.driveable(var1, var2) && VehicleRoadPath.isNetworkRoadPoint(var1 + 0.5F, var2 + 0.5F, this.z);
      }

      @Override
      public boolean poseClear(float var1, float var2, float var3, float var4, float var5) {
         if (!VehicleLocalAccessPlanner.Grid.super.poseClear(var1, var2, var3, var4, var5)) {
            return false;
         } else {
            try {
               for (BaseVehicle var7 : this.vehicles) {
                  float var8 = var4 + 5.0F;
                  if (!(Math.abs(var7.getX() - var1) > var8)
                     && !(Math.abs(var7.getY() - var2) > var8)
                     && VehicleLocalAccessPlanner.poseOverlapsVehicle(var1, var2, var3, var4, var5, var7.getPolyPlusRadius())) {
                     return false;
                  }
               }

               return true;
            } catch (Throwable var9) {
               return false;
            }
         }
      }

      @Override
      public boolean segmentClear(float var1, float var2, float var3, float var4, float var5) {
         float var6 = var3 - var1;
         float var7 = var4 - var2;
         float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
         if (var8 < 0.001F) {
            return false;
         } else {
            float var9 = -var7 / var8;
            float var10 = var6 / var8;
            float var11 = Math.max(0.15F, var5);
            int var12 = VehicleLocalAccessPlanner.lateralLanes(var11, 0.45F);
            int var13 = Math.max(2, (int)Math.ceil(var8 / 0.35F));

            for (int var14 = 0; var14 <= var13; var14++) {
               float var15 = (float)var14 / var13;
               float var16 = var1 + var6 * var15;
               float var17 = var2 + var7 * var15;

               for (int var18 = -var12; var18 <= var12; var18++) {
                  float var19 = var11 * var18 / var12;
                  if (!this.driveablePoint(var16 + var9 * var19, var17 + var10 * var19)) {
                     return false;
                  }
               }
            }

            int var20 = VehicleLocalAccessPlanner.lateralLanes(var11, 0.8F);

            for (int var21 = -var20; var21 <= var20; var21++) {
               float var22 = var11 * var21 / var20;
               if (this.lineBlocked(var1 + var9 * var22, var2 + var10 * var22, var3 + var9 * var22, var4 + var10 * var22)) {
                  return false;
               }
            }

            return true;
         }
      }

      private boolean driveablePoint(float var1, float var2) {
         return !VehicleObstacleScanner.squareBlocksVehicleAt(this.square((int)Math.floor(var1), (int)Math.floor(var2)), var1, var2);
      }

      private boolean mutableNear(float var1, float var2) {
         int var3 = (int)Math.floor(var1);
         int var4 = (int)Math.floor(var2);

         try {
            for (int var5 = -1; var5 <= 1; var5++) {
               for (int var6 = -1; var6 <= 1; var6++) {
                  IsoGridSquare var7 = this.square(var3 + var6, var4 + var5);
                  if (var7 == null || var7.getObjects() == null) {
                     return true;
                  }

                  for (IsoObject var9 : var7.getObjects()) {
                     if (var9 instanceof IsoDoor || var9 instanceof IsoThumpable && ((IsoThumpable)var9).isDoor()) {
                        return true;
                     }
                  }
               }
            }

            return false;
         } catch (Throwable var10) {
            return true;
         }
      }

      private boolean lineBlocked(float var1, float var2, float var3, float var4) {
         try {
            BaseVehicle var5 = this.currentVehicle instanceof BaseVehicle ? (BaseVehicle)this.currentVehicle : null;
            return PolygonalMap2.instance.lineClearCollide(var1, var2, var3, var4, this.z, var5, false, true);
         } catch (Throwable var6) {
            return true;
         }
      }

      private IsoGridSquare square(int var1, int var2) {
         try {
            return this.cell.getGridSquare(var1, var2, this.z);
         } catch (Throwable var4) {
            return null;
         }
      }
   }

   static final class Search {
      final VehicleLocalAccessPlanner.Grid grid;
      final float z;
      final VehicleLocalAccessPlanner.Bounds bounds;
      final VehicleLocalAccessPlanner.Goal goal;
      final float clearance;
      final float radius;
      final float halfLength;
      final float rearOffset;
      final VehicleLocalAccessPlanner.Target[] exactTargets;
      final PriorityQueue<VehicleLocalAccessPlanner.Node> open = new PriorityQueue<>(Comparator.comparingDouble(var0 -> var0.f));
      final HashMap<VehicleLocalAccessPlanner.StateKey, VehicleLocalAccessPlanner.Node> best = new HashMap<>();
      final HashSet<VehicleLocalAccessPlanner.StateKey> closed = new HashSet<>();
      int maxStates = 24000;
      int searched;
      boolean done;
      VehicleLocalAccessPlanner.Path result;
      int joinedRouteIndex = -1;
      float joinedRouteDistance = Float.NaN;

      Search(
         VehicleLocalAccessPlanner.Grid var1,
         float var2,
         float var3,
         float var4,
         float var5,
         float var6,
         VehicleLocalAccessPlanner.Bounds var7,
         VehicleLocalAccessPlanner.Goal var8,
         float var9,
         float var10,
         float var11,
         float var12,
         VehicleLocalAccessPlanner.Target var13
      ) {
         this(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, var12, var13 != null ? new VehicleLocalAccessPlanner.Target[]{var13} : null);
      }

      Search(
         VehicleLocalAccessPlanner.Grid var1,
         float var2,
         float var3,
         float var4,
         float var5,
         float var6,
         VehicleLocalAccessPlanner.Bounds var7,
         VehicleLocalAccessPlanner.Goal var8,
         float var9,
         float var10,
         float var11,
         float var12,
         VehicleLocalAccessPlanner.Target[] var13
      ) {
         this.grid = var1;
         this.z = var4;
         this.bounds = var7;
         this.goal = var8;
         this.clearance = var9;
         this.radius = Math.max(2.6F, var10);
         this.halfLength = var11;
         this.rearOffset = var12;
         this.exactTargets = var13;
         float var14 = (float)Math.atan2(var6, var5);
         if (Float.isFinite(var14) && var1.poseClear(var2, var3, var14, var11, var9)) {
            VehicleLocalAccessPlanner.Node var15 = new VehicleLocalAccessPlanner.Node(var2, var3, var14, 0, 0, null, 0.0F, var8.heuristic(var2, var3));
            this.open.add(var15);
            this.best.put(new VehicleLocalAccessPlanner.StateKey(var15), var15);
         } else {
            this.done = true;
         }
      }

      boolean advance(int var1) {
         return this.advance(var1, System.nanoTime() + 3000000L);
      }

      private boolean advance(int var1, long var2) {
         for (int var4 = 0; !this.done && var4 < var1 && (var4 <= 0 || System.nanoTime() < var2); var4++) {
            if (this.open.isEmpty() || this.searched++ >= this.maxStates) {
               this.done = true;
               break;
            }

            VehicleLocalAccessPlanner.Node var5 = this.open.poll();
            VehicleLocalAccessPlanner.StateKey var6 = new VehicleLocalAccessPlanner.StateKey(var5);
            if (this.best.get(var6) == var5 && this.closed.add(var6)) {
               VehicleLocalAccessPlanner.Target var7 = null;
               if (this.exactTargets != null) {
                  float var8 = (float)Math.cos(var5.heading);
                  float var9 = (float)Math.sin(var5.heading);

                  for (VehicleLocalAccessPlanner.Target var13 : this.exactTargets) {
                     float var14 = var13.x - var5.x;
                     float var15 = var13.y - var5.y;
                     if (!(var14 * var14 + var15 * var15 > 2.25F)
                        && (!var13.hasHeading() || var8 * var13.forwardX + var9 * var13.forwardY >= 0.95F)
                        && this.canFinish(var5, var13)) {
                        var7 = var13;
                        break;
                     }
                  }
               }

               if (var7 != null || this.exactTargets == null && this.goal.reached(var5.x, var5.y)) {
                  this.result = this.rebuild(var5);
                  if (var7 != null) {
                     VehicleRoadPath.Waypoint var16 = this.result.last();
                     if (VehicleLocalAccessPlanner.distance(var16.x, var16.y, var7.x, var7.y) <= 1.5F) {
                        VehicleLocalAccessPlanner.addPosePoint(
                           this.result.points, this.result.headings, new VehicleRoadPath.Waypoint(var7.x, var7.y, this.z), var5.heading
                        );
                     }

                     this.joinedRouteIndex = var7.routeIndex;
                     this.joinedRouteDistance = var7.routeDistance;
                  }

                  this.done = true;
                  break;
               }

               for (int var17 = -1; var17 <= 2; var17++) {
                  VehicleLocalAccessPlanner.Node var18 = this.move(var5, var17);
                  if (var18 != null) {
                     VehicleLocalAccessPlanner.StateKey var19 = new VehicleLocalAccessPlanner.StateKey(var18);
                     VehicleLocalAccessPlanner.Node var20 = this.best.get(var19);
                     if (var20 == null || !(var18.g >= var20.g - 0.001F)) {
                        this.best.put(var19, var18);
                        this.open.add(var18);
                     }
                  }
               }
            }
         }

         return this.done;
      }

      private boolean canFinish(VehicleLocalAccessPlanner.Node var1, VehicleLocalAccessPlanner.Target var2) {
         float var3 = var2.x - var1.x;
         float var4 = var2.y - var1.y;
         float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         if (var5 > 1.5F) {
            return false;
         } else if (var5 < 0.15F) {
            return this.grid.poseClear(var2.x, var2.y, var1.heading, this.halfLength, this.clearance);
         } else if ((var3 * (float)Math.cos(var1.heading) + var4 * (float)Math.sin(var1.heading)) / var5 < 0.99F) {
            return false;
         } else {
            int var6 = Math.max(1, (int)Math.ceil(var5 / 0.28F));

            for (int var7 = 1; var7 <= var6; var7++) {
               float var8 = (float)var7 / var6;
               if (!this.grid.poseClear(var1.x + var3 * var8, var1.y + var4 * var8, var1.heading, this.halfLength, this.clearance)) {
                  return false;
               }
            }

            return true;
         }
      }

      private VehicleLocalAccessPlanner.Node move(VehicleLocalAccessPlanner.Node var1, int var2) {
         if (var2 != 2 || var1.reverseCount >= 0 && var1.reverseCount < 6) {
            float var3 = var1.x;
            float var4 = var1.y;
            float var5 = var1.heading;
            int var6 = Math.max(2, (int)Math.ceil(4.107143F));
            float var7 = 1.15F / var6;
            float var8 = var2 == 2 ? 0.0F : var2 * var7 / this.radius;

            for (int var9 = 0; var9 < var6; var9++) {
               float var10 = var5 + var8 * 0.5F;
               float var11 = var2 == 2 ? -var7 : var7;
               var3 += (float)Math.cos(var10) * var11 + this.rearShiftX(var5, var8);
               var4 += (float)Math.sin(var10) * var11 + this.rearShiftY(var5, var8);
               var5 += var8;
               if (!this.bounds.contains((int)Math.floor(var3), (int)Math.floor(var4))
                  || !this.grid.poseClear(var3, var4, var5, this.halfLength, this.clearance)) {
                  return null;
               }
            }

            float var12 = var1.g + 1.15F + (var2 == 2 ? 0.65F : (var2 == 0 ? 0.0F : 0.13F));
            return new VehicleLocalAccessPlanner.Node(
               var3, var4, var5, var2, var2 == 2 ? var1.reverseCount + 1 : -1, var1, var12, var12 + this.goal.heuristic(var3, var4)
            );
         } else {
            return null;
         }
      }

      private float rearShiftX(float var1, float var2) {
         return ((float)Math.cos(var1) - (float)Math.cos(var1 + var2)) * this.rearOffset;
      }

      private float rearShiftY(float var1, float var2) {
         return ((float)Math.sin(var1) - (float)Math.sin(var1 + var2)) * this.rearOffset;
      }

      private VehicleLocalAccessPlanner.Path rebuild(VehicleLocalAccessPlanner.Node var1) {
         ArrayList var2 = new ArrayList();

         for (VehicleLocalAccessPlanner.Node var3 = var1; var3 != null; var3 = var3.parent) {
            var2.add(var3);
         }

         Collections.reverse(var2);
         ArrayList var18 = new ArrayList();
         ArrayList var4 = new ArrayList();
         float var5 = 0.0F;
         VehicleLocalAccessPlanner.addPosePoint(
            var18,
            var4,
            new VehicleRoadPath.Waypoint(((VehicleLocalAccessPlanner.Node)var2.get(0)).x, ((VehicleLocalAccessPlanner.Node)var2.get(0)).y, this.z),
            ((VehicleLocalAccessPlanner.Node)var2.get(0)).heading
         );

         for (int var6 = 1; var6 < var2.size(); var6++) {
            VehicleLocalAccessPlanner.Node var7 = (VehicleLocalAccessPlanner.Node)var2.get(var6 - 1);
            VehicleLocalAccessPlanner.Node var8 = (VehicleLocalAccessPlanner.Node)var2.get(var6);
            if (var8.turn == 2) {
               var5++;
            }

            int var9 = Math.max(2, (int)Math.ceil(4.107143F));
            float var10 = 1.15F / var9;
            float var11 = var8.turn == 2 ? 0.0F : var8.turn * var10 / this.radius;
            float var12 = var7.x;
            float var13 = var7.y;
            float var14 = var7.heading;

            for (int var15 = 0; var15 < var9; var15++) {
               float var16 = var14 + var11 * 0.5F;
               float var17 = var8.turn == 2 ? -var10 : var10;
               var12 += (float)Math.cos(var16) * var17 + this.rearShiftX(var14, var11);
               var13 += (float)Math.sin(var16) * var17 + this.rearShiftY(var14, var11);
               var14 += var11;
               VehicleLocalAccessPlanner.addPosePoint(var18, var4, new VehicleRoadPath.Waypoint(var12, var13, this.z), var14);
            }
         }

         return new VehicleLocalAccessPlanner.Path(var18, false, var5, var4);
      }
   }

   private static final class StateKey {
      final int x;
      final int y;
      final int direction;
      final int reverseCount;

      StateKey(VehicleLocalAccessPlanner.Node var1) {
         this.x = Math.round(var1.x * 2.0F);
         this.y = Math.round(var1.y * 2.0F);
         this.direction = Math.floorMod(Math.round(var1.heading * 16.0F / (float) (Math.PI * 2)), 16);
         this.reverseCount = var1.reverseCount;
      }

      @Override
      public boolean equals(Object var1) {
         if (!(var1 instanceof VehicleLocalAccessPlanner.StateKey)) {
            return false;
         } else {
            VehicleLocalAccessPlanner.StateKey var2 = (VehicleLocalAccessPlanner.StateKey)var1;
            return this.x == var2.x && this.y == var2.y && this.direction == var2.direction && this.reverseCount == var2.reverseCount;
         }
      }

      @Override
      public int hashCode() {
         int var1 = 31 * this.x + this.y;
         return 31 * (31 * var1 + this.direction) + this.reverseCount;
      }
   }

   private static final class Target {
      final float x;
      final float y;
      final float forwardX;
      final float forwardY;
      final int routeIndex;
      final float routeDistance;

      Target(float var1, float var2) {
         this(var1, var2, Float.NaN, Float.NaN);
      }

      Target(float var1, float var2, float var3, float var4) {
         this(var1, var2, var3, var4, -1, Float.NaN);
      }

      Target(float var1, float var2, float var3, float var4, int var5, float var6) {
         this.x = var1;
         this.y = var2;
         this.forwardX = var3;
         this.forwardY = var4;
         this.routeIndex = var5;
         this.routeDistance = var6;
      }

      boolean hasHeading() {
         return Float.isFinite(this.forwardX) && Float.isFinite(this.forwardY);
      }
   }
}
