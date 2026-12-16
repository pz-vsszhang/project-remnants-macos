package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

final class VehicleSemanticRoutePlanner {
   static final String SOURCE = "npcfw-semantic";
   private static final float MIN_GRAPH_CONFIDENCE = 0.34F;
   private static final float MAX_LANE_SNAP_DISTANCE = 7.5F;
   private static final float LOCAL_GRAPH_MARGIN = 7.0F;
   private static final float LOCAL_GOAL_SAMPLE_STEP = 2.0F;
   private static final float MIN_LOCAL_ADVANCE = 9.0F;
   private static final float MAX_REVERSE_HEADING_DOT = -0.12F;
   private static final float OUTPUT_POINT_SPACING = 1.35F;
   private static final int MAX_SNAP_CANDIDATES = 7;

   private VehicleSemanticRoutePlanner() {
   }

   static VehicleRoadPath.Route plan(float var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6) {
      VehicleSemanticRoutePlanner.Plan var7 = planWithIntent(var0, var1, var2, var3, var4, var5, var6);
      return var7 != null ? var7.activeRoute : null;
   }

   static VehicleSemanticRoutePlanner.Plan planWithIntent(
      float var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6
   ) {
      return planWithIntent(var0, var1, var2, var3, var4, var5, var6, null);
   }

   static VehicleSemanticRoutePlanner.Plan planWithIntent(
      float var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6, VehicleRouteBlockage var7
   ) {
      VehicleRoadPath.Route var8 = VehicleRoadGridRouteProvider.plan(var0, var1, var2, var3, var4, var5, var7);
      if (!completeRoadRoute(var8, var7)) {
         var8 = null;
      }

      boolean var9 = !NPCVehicleDriver.isOptimizedDriving() || VehicleDebugRenderer.isEnabled() || VehicleDebugRenderer.isRoadTilesEnabled();
      VehicleRoadPath.Route var10 = completeRoadRoute(var8) && !var9 ? null : VehicleRoadGraphShadow.compare(var8, var0, var1, var2, var3, var4, var7);
      if (!completeRoadRoute(var10, var7)) {
         var10 = null;
      }

      VehicleRoadPath.Route var11 = var9 ? var10 : null;
      VehicleRoadPath.Route var12 = selectCompleteRoute(var8, var10, var7);
      if (!completeRoadRoute(var12, var7)) {
         var12 = VehicleRoadPath.plan(var0, var1, var2, var3, var4, var5, var6, var7);
      }

      if (!completeRoadRoute(var12, var7)) {
         return new VehicleSemanticRoutePlanner.Plan(null, var12, var11);
      } else {
         try {
            LaneGraph var13 = LaneGraphCache.graphAround(var0, var1, var2);
            VehicleRoadPath.Route var14 = improveWithGraph(var13, var12, var0, var1, var6, var7);
            return new VehicleSemanticRoutePlanner.Plan(selectCompleteRoute(var14, var12, var7), var12, var11);
         } catch (Throwable var15) {
            return new VehicleSemanticRoutePlanner.Plan(var12, var12, var11);
         }
      }
   }

   static VehicleRoadPath.Route selectCompleteRoute(VehicleRoadPath.Route var0, VehicleRoadPath.Route var1) {
      return selectCompleteRoute(var0, var1, null);
   }

   static VehicleRoadPath.Route selectCompleteRoute(VehicleRoadPath.Route var0, VehicleRoadPath.Route var1, VehicleRouteBlockage var2) {
      if (completeRoadRoute(var0, var2)) {
         return var0;
      } else {
         return completeRoadRoute(var1, var2) ? var1 : null;
      }
   }

   private static boolean completeRoadRoute(VehicleRoadPath.Route var0) {
      return var0 != null && var0.size() >= 2 && var0.snappedToRoad && var0.reachesDestination;
   }

   private static boolean completeRoadRoute(VehicleRoadPath.Route var0, VehicleRouteBlockage var1) {
      return completeRoadRoute(var0) && (var1 == null || !var1.blocksRoute(var0));
   }

   static VehicleRoadPath.Route continueAlongIntent(VehicleRoadPath.Route var0, float var1, float var2, float var3, VehicleAccess.VehicleGeometry var4) {
      return continueAlongIntent(var0, var1, var2, var3, var4, null);
   }

   static VehicleRoadPath.Route continueAlongIntent(
      VehicleRoadPath.Route var0, float var1, float var2, float var3, VehicleAccess.VehicleGeometry var4, VehicleRouteBlockage var5
   ) {
      if (var0 != null && !var0.isEmpty() && var0.size() >= 2) {
         try {
            LaneGraph var6 = LaneGraphCache.graphAround(var1, var2, var3);
            VehicleRoadPath.Route var7 = improveWithGraph(var6, var0, var1, var2, var4, var5);
            return completeRoadRoute(var7, var5) ? var7 : null;
         } catch (Throwable var8) {
            return null;
         }
      } else {
         return null;
      }
   }

   static VehicleRoadPath.Route improveWithGraph(LaneGraph var0, VehicleRoadPath.Route var1, float var2, float var3, VehicleAccess.VehicleGeometry var4) {
      return improveWithGraph(var0, var1, var2, var3, var4, null);
   }

   static VehicleRoadPath.Route improveWithGraph(
      LaneGraph var0, VehicleRoadPath.Route var1, float var2, float var3, VehicleAccess.VehicleGeometry var4, VehicleRouteBlockage var5
   ) {
      if (usableGraph(var0) && var1 != null && var1.size() >= 2) {
         float var6 = closestRouteDistance(var1, var2, var3);
         VehicleSemanticRoutePlanner.LocalGoal var7 = chooseLocalGoal(var0, var1, var6);
         if (var7 != null && !(var7.routeDistance - var6 < 9.0F)) {
            VehicleSemanticRoutePlanner.Direction var8 = routeDirectionAt(var1, var6);
            VehicleSemanticRoutePlanner.Direction var9 = routeDirectionAt(var1, var7.routeDistance);
            float var10 = var4 != null ? var4.halfWidth * 2.0F + 0.15F : 1.8F;
            List<VehicleSemanticRoutePlanner.LaneProjection> var11 = laneCandidates(var0, var2, var3, var8, var10);
            List<VehicleSemanticRoutePlanner.LaneProjection> var12 = laneCandidates(var0, var7.x, var7.y, var9, var10);
            if (!var11.isEmpty() && !var12.isEmpty()) {
               VehicleSemanticRoutePlanner.PathChoice var13 = null;

               for (VehicleSemanticRoutePlanner.LaneProjection var15 : var11) {
                  for (VehicleSemanticRoutePlanner.LaneProjection var17 : var12) {
                     VehicleSemanticRoutePlanner.LanePath var18 = findLanePath(var0, var15, var17, var1, var5);
                     if (var18 != null) {
                        float var19 = var18.cost + var15.score * 1.8F + var17.score * 1.25F;
                        if (var13 == null || var19 < var13.score) {
                           var13 = new VehicleSemanticRoutePlanner.PathChoice(var18, var15, var17, var19);
                        }
                     }
                  }
               }

               if (var13 == null) {
                  return null;
               } else {
                  VehicleRoadPath.Route var20 = buildRoute(var0, var13, var7.reachesDestination, var4);
                  return var20 != null && !var7.reachesDestination && completeRoadRoute(var1)
                     ? appendGlobalContinuation(var20, var1, var7.routeDistance)
                     : var20;
               }
            } else {
               return null;
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static VehicleRoadPath.Route appendGlobalContinuation(VehicleRoadPath.Route var0, VehicleRoadPath.Route var1, float var2) {
      if (var0 != null && var0.size() >= 2 && completeRoadRoute(var1)) {
         float var3 = clamp(var2, 0.0F, var1.totalLength);
         float var4 = Math.min(var1.totalLength, var3 + 8.0F);
         VehicleSemanticRoutePlanner.RouteSample var5 = routeSampleAt(var1, var4);
         if (var5 == null) {
            return var0;
         } else {
            ArrayList var6 = new ArrayList<>(var0.waypoints);
            float var7 = waypointPathLength(var6);
            addWaypoint(var6, new VehicleRoadPath.Waypoint(var5.x, var5.y, var5.z));
            float var8 = waypointPathLength(var6);

            for (int var9 = 0; var9 < var1.size(); var9++) {
               if (!(var1.cumulativeDistances[var9] <= var4 + 0.05F)) {
                  addWaypoint(var6, var1.get(var9));
               }
            }

            if (var6.size() < 2) {
               return var0;
            } else {
               ArrayList<VehicleRoadPath.TurnEvent> var12 = new ArrayList<>(var0.turnEvents);

               for (VehicleRoadPath.TurnEvent var11 : var1.turnEvents) {
                  if (var11 != null && !(var11.distance <= var4 + 0.05F)) {
                     var12.add(new VehicleRoadPath.TurnEvent(var11.x, var11.y, var11.z, var8 + var11.distance - var4, var11.angleRad, var11.width, var11.kind));
                  }
               }

               var12.sort(Comparator.comparingDouble(var0x -> var0x.distance));
               return new VehicleRoadPath.Route(var6, var12, true, true, "npcfw-semantic", var7);
            }
         }
      } else {
         return var0;
      }
   }

   private static float waypointPathLength(List<VehicleRoadPath.Waypoint> var0) {
      float var1 = 0.0F;
      if (var0 == null) {
         return var1;
      } else {
         for (int var2 = 1; var2 < var0.size(); var2++) {
            VehicleRoadPath.Waypoint var3 = (VehicleRoadPath.Waypoint)var0.get(var2 - 1);
            VehicleRoadPath.Waypoint var4 = (VehicleRoadPath.Waypoint)var0.get(var2);
            float var5 = var4.x - var3.x;
            float var6 = var4.y - var3.y;
            var1 += (float)Math.sqrt(var5 * var5 + var6 * var6);
         }

         return var1;
      }
   }

   private static boolean usableGraph(LaneGraph var0) {
      return var0 != null && var0.raster != null && var0.confidence >= 0.34F && !var0.lanes.isEmpty() && !var0.segments.isEmpty();
   }

   private static VehicleSemanticRoutePlanner.LocalGoal chooseLocalGoal(LaneGraph var0, VehicleRoadPath.Route var1, float var2) {
      VehicleRoadPath.Waypoint var3 = var1.get(var1.size() - 1);
      if (insideGraphInterior(var0, var3.x, var3.y)) {
         return new VehicleSemanticRoutePlanner.LocalGoal(var3.x, var3.y, var3.z, var1.totalLength, var1.reachesDestination);
      } else {
         VehicleSemanticRoutePlanner.LocalGoal var4 = null;
         boolean var5 = false;

         for (float var6 = var2; var6 <= var1.totalLength + 0.01F; var6 += 2.0F) {
            VehicleSemanticRoutePlanner.RouteSample var7 = routeSampleAt(var1, var6);
            if (var7 == null) {
               break;
            }

            if (insideGraphInterior(var0, var7.x, var7.y)) {
               var5 = true;
               var4 = new VehicleSemanticRoutePlanner.LocalGoal(var7.x, var7.y, var7.z, var6, false);
            } else if (var5) {
               break;
            }
         }

         if (var4 == null && var1.totalLength > var2) {
            VehicleSemanticRoutePlanner.RouteSample var8 = routeSampleAt(var1, var1.totalLength);
            if (var8 != null && var0.raster.containsWorld(var8.x, var8.y)) {
               var4 = new VehicleSemanticRoutePlanner.LocalGoal(var8.x, var8.y, var8.z, var1.totalLength, var1.reachesDestination);
            }
         }

         return var4;
      }
   }

   private static boolean insideGraphInterior(LaneGraph var0, float var1, float var2) {
      return var1 >= var0.originX + 7.0F && var2 >= var0.originY + 7.0F && var1 < var0.originX + var0.width - 7.0F && var2 < var0.originY + var0.height - 7.0F;
   }

   private static List<VehicleSemanticRoutePlanner.LaneProjection> laneCandidates(
      LaneGraph var0, float var1, float var2, VehicleSemanticRoutePlanner.Direction var3, float var4
   ) {
      ArrayList<LaneProjection> var5 = new ArrayList();
      float var6 = 56.25F;

      for (LaneGraph.Lane var8 : var0.lanes) {
         if (var8 != null && var8.points.size() >= 2 && !(var8.width + 0.05F < var4)) {
            VehicleSemanticRoutePlanner.LaneProjection var9 = projectOnLane(var8, var1, var2);
            if (var9 != null && !(var9.distanceSquared > var6)) {
               float var10 = var3 != null && var3.valid() ? var9.tangentX * var3.x + var9.tangentY * var3.y : 1.0F;
               if (!(var10 < -0.12F)) {
                  float var11 = var9.distanceSquared * 2.8F + (1.0F - var10) * 7.5F + (var8.shared ? 0.35F : 0.0F);
                  var5.add(var9.withScore(var11));
               }
            }
         }
      }

      var5.sort(Comparator.comparingDouble(var0x -> var0x.score));
      return var5.size() > 7 ? new ArrayList<>(var5.subList(0, 7)) : var5;
   }

   private static VehicleSemanticRoutePlanner.LanePath findLanePath(
      LaneGraph var0,
      VehicleSemanticRoutePlanner.LaneProjection var1,
      VehicleSemanticRoutePlanner.LaneProjection var2,
      VehicleRoadPath.Route var3,
      VehicleRouteBlockage var4
   ) {
      int var5 = var0.lanes.size();
      if (var1.lane.id >= 0 && var1.lane.id < var5 && var2.lane.id >= 0 && var2.lane.id < var5) {
         float[] var6 = new float[var5];
         int[] var7 = new int[var5];
         int[] var8 = new int[var5];
         boolean[] var9 = new boolean[var5];
         Arrays.fill(var6, Float.POSITIVE_INFINITY);
         Arrays.fill(var7, -1);
         Arrays.fill(var8, -1);
         PriorityQueue<SearchState> var10 = new PriorityQueue<>(Comparator.comparingDouble(var0x -> var0x.cost));
         var6[var1.lane.id] = 0.0F;
         var10.add(new VehicleSemanticRoutePlanner.SearchState(var1.lane.id, 0.0F, var1.pathDistance));

         while (!var10.isEmpty()) {
            VehicleSemanticRoutePlanner.SearchState var11 = (VehicleSemanticRoutePlanner.SearchState)var10.poll();
            if (!(var11.cost > var6[var11.laneId] + 0.001F) && !var9[var11.laneId]) {
               var9[var11.laneId] = true;
               LaneGraph.Lane var12 = laneById(var0, var11.laneId);
               if (var12 != null) {
                  if (var11.laneId == var2.lane.id && var2.pathDistance + 0.25F >= var11.cursor) {
                     float var20 = var11.cost + semanticTravelCost(var0, var12, var11.cursor, var2.pathDistance, var3, var4);
                     if (Float.isFinite(var20)) {
                        return reconstructPath(var11.laneId, var1.lane.id, var20, var7, var8);
                     }
                  } else {
                     LaneGraph.Node var13 = nodeById(var0, var12.endNodeId);
                     if (var13 != null) {
                        if (var13.junction) {
                           for (LaneGraph.Connector var22 : var0.connectors) {
                              if (var22 != null && var22.valid && var22.inLaneId == var12.id) {
                                 LaneGraph.Lane var23 = laneById(var0, var22.outLaneId);
                                 if (var23 != null) {
                                    VehicleSemanticRoutePlanner.LaneProjection var24 = projectPointOnLane(var12, first(var22.points));
                                    VehicleSemanticRoutePlanner.LaneProjection var18 = projectPointOnLane(var23, last(var22.points));
                                    if (var24 != null && var18 != null && !(var24.pathDistance + 0.35F < var11.cursor) && !pathBlockedBy(var22.points, var4)) {
                                       float var19 = var11.cost
                                          + semanticTravelCost(var0, var12, var11.cursor, var24.pathDistance, var3, var4)
                                          + pathLength(var22.points);
                                       relax(var23.id, var19, var18.pathDistance, var12.id, var22.id, var6, var7, var8, var9, var10);
                                    }
                                 }
                              }
                           }
                        } else {
                           float var14 = pathLength(var12.points);

                           for (LaneGraph.Lane var16 : var0.lanes) {
                              if (var16 != null && var16.startNodeId == var12.endNodeId && var16.segmentId != var12.segmentId) {
                                 float var17 = var11.cost + semanticTravelCost(var0, var12, var11.cursor, var14, var3, var4);
                                 relax(var16.id, var17, 0.0F, var12.id, -1, var6, var7, var8, var9, var10);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static float semanticTravelCost(LaneGraph var0, LaneGraph.Lane var1, float var2, float var3, VehicleRoadPath.Route var4, VehicleRouteBlockage var5) {
      float var6 = Math.max(0.0F, var3 - var2);
      if (var6 <= 0.001F) {
         return 0.0F;
      } else if (laneSectionBlocked(var1, var2, var3, var5)) {
         return Float.POSITIVE_INFINITY;
      } else {
         LaneGraph.Point var7 = pointAtDistance(var1.points, var2 + var6 * 0.5F);
         float var8 = 0.0F;
         if (var7 != null && var0.raster != null) {
            int var9 = (int)Math.floor(var7.x) - var0.originX;
            int var10 = (int)Math.floor(var7.y) - var0.originY;
            int var11 = var0.raster.sourceLocal(var9, var10);
            if (var11 == 4) {
               var8 = 0.55F;
            } else if (var11 == 5) {
               var8 = 0.38F;
            } else if (var11 == 6) {
               var8 = 0.28F;
            }
         }

         float var12 = 0.0F;
         if (var7 != null && var4 != null) {
            float var13 = distanceSquaredToRoute(var4, var7.x, var7.y);
            float var14 = clamp(var6 / 8.0F, 0.25F, 1.0F);
            var12 = Math.min(24.0F, var13 * 0.28F) * var14;
         }

         return var6 * (1.0F + var8) + var12;
      }
   }

   private static boolean laneSectionBlocked(LaneGraph.Lane var0, float var1, float var2, VehicleRouteBlockage var3) {
      if (var0 != null && var3 != null) {
         float var4 = Math.max(0.0F, var1);
         float var5 = Math.max(var4, var2);
         LaneGraph.Point var6 = pointAtDistance(var0.points, var4);
         if (var6 == null) {
            return false;
         } else {
            for (float var7 = Math.min(var5, var4 + 2.0F); var7 < var5; var7 += 2.0F) {
               LaneGraph.Point var8 = pointAtDistance(var0.points, var7);
               if (var8 != null && var3.blocksSegment(var6.x, var6.y, var8.x, var8.y, (int)Math.floor(var6.z))) {
                  return true;
               }

               if (var8 != null) {
                  var6 = var8;
               }
            }

            LaneGraph.Point var9 = pointAtDistance(var0.points, var5);
            return var9 != null && var3.blocksSegment(var6.x, var6.y, var9.x, var9.y, (int)Math.floor(var6.z));
         }
      } else {
         return false;
      }
   }

   private static boolean pathBlockedBy(List<LaneGraph.Point> var0, VehicleRouteBlockage var1) {
      if (var1 != null && var0 != null && var0.size() >= 2) {
         for (int var2 = 1; var2 < var0.size(); var2++) {
            LaneGraph.Point var3 = (LaneGraph.Point)var0.get(var2 - 1);
            LaneGraph.Point var4 = (LaneGraph.Point)var0.get(var2);
            if (var1.blocksSegment(var3.x, var3.y, var4.x, var4.y, (int)Math.floor(var3.z))) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static void relax(
      int var0,
      float var1,
      float var2,
      int var3,
      int var4,
      float[] var5,
      int[] var6,
      int[] var7,
      boolean[] var8,
      PriorityQueue<VehicleSemanticRoutePlanner.SearchState> var9
   ) {
      if (var0 >= 0 && var0 < var5.length && !var8[var0] && Float.isFinite(var1)) {
         if (!(var1 + 0.001F >= var5[var0])) {
            var5[var0] = var1;
            var6[var0] = var3;
            var7[var0] = var4;
            var9.add(new VehicleSemanticRoutePlanner.SearchState(var0, var1, var2));
         }
      }
   }

   private static VehicleSemanticRoutePlanner.LanePath reconstructPath(int var0, int var1, float var2, int[] var3, int[] var4) {
      ArrayList var5 = new ArrayList();
      ArrayList var6 = new ArrayList();
      int var7 = var0;

      for (int var8 = var3.length + 1; var7 >= 0 && var8-- > 0; var7 = var3[var7]) {
         var5.add(var7);
         if (var7 == var1) {
            break;
         }

         var6.add(var4[var7]);
      }

      if (!var5.isEmpty() && (Integer)var5.get(var5.size() - 1) == var1) {
         Collections.reverse(var5);
         Collections.reverse(var6);
         return new VehicleSemanticRoutePlanner.LanePath(var5, var6, var2);
      } else {
         return null;
      }
   }

   private static VehicleRoadPath.Route buildRoute(
      LaneGraph var0, VehicleSemanticRoutePlanner.PathChoice var1, boolean var2, VehicleAccess.VehicleGeometry var3
   ) {
      ArrayList var4 = new ArrayList();
      ArrayList<VehicleSemanticRoutePlanner.EventSeed> var5 = new ArrayList();
      float var6 = var1.start.pathDistance;

      for (int var7 = 0; var7 < var1.path.laneIds.size(); var7++) {
         LaneGraph.Lane var8 = laneById(var0, var1.path.laneIds.get(var7));
         if (var8 == null) {
            return null;
         }

         boolean var9 = var7 == var1.path.laneIds.size() - 1;
         int var10 = !var9 ? var1.path.connectorIds.get(var7) : -1;
         LaneGraph.Connector var11 = var10 >= 0 ? connectorById(var0, var10) : null;
         float var12;
         if (var9) {
            var12 = var1.goal.pathDistance;
         } else if (var11 != null) {
            VehicleSemanticRoutePlanner.LaneProjection var13 = projectPointOnLane(var8, first(var11.points));
            if (var13 == null) {
               return null;
            }

            var12 = var13.pathDistance;
         } else {
            var12 = pathLength(var8.points);
         }

         if (var12 + 0.35F < var6) {
            return null;
         }

         appendLaneSection(var4, var8.points, var6, Math.max(var6, var12));
         if (!var9) {
            LaneGraph.Lane var25 = laneById(var0, var1.path.laneIds.get(var7 + 1));
            if (var25 == null) {
               return null;
            }

            if (var11 != null) {
               appendPoints(var4, var11.points);
               LaneGraph.Point var14 = var11.points.get(var11.points.size() / 2);
               float var15 = connectorAngle(var8, var25, var11);
               var5.add(new VehicleSemanticRoutePlanner.EventSeed(var14.x, var14.y, var14.z, var15, Math.max(var8.width, var25.width)));
               VehicleSemanticRoutePlanner.LaneProjection var16 = projectPointOnLane(var25, last(var11.points));
               if (var16 == null) {
                  return null;
               }

               var6 = var16.pathDistance;
            } else {
               var6 = 0.0F;
            }
         }
      }

      List<LaneGraph.Point> var17 = densify(var4, 1.35F);
      if (var17.size() < 2 || pathLength(var17) < 2.0F) {
         return null;
      } else if (!trajectoryFitsRoad(var0.raster, var17, var3)) {
         return null;
      } else {
         ArrayList var18 = new ArrayList();

         for (LaneGraph.Point var21 : var17) {
            addWaypoint(var18, new VehicleRoadPath.Waypoint(var21.x, var21.y, var21.z));
         }

         if (var18.size() < 2) {
            return null;
         } else {
            ArrayList<VehicleRoadPath.TurnEvent> var20 = new ArrayList();

            for (VehicleSemanticRoutePlanner.EventSeed var23 : var5) {
               float var24 = distanceAlongRoute(var18, var23.x, var23.y);
               var20.add(new VehicleRoadPath.TurnEvent(var23.x, var23.y, var23.z, var24, var23.angle, var23.width, "junction"));
            }

            var20.sort(Comparator.comparingDouble(var0x -> var0x.distance));
            return new VehicleRoadPath.Route(var18, var20, true, var2, "npcfw-semantic");
         }
      }
   }

   private static boolean trajectoryFitsRoad(RoadRaster var0, List<LaneGraph.Point> var1, VehicleAccess.VehicleGeometry var2) {
      if (var0 != null && var1 != null && var1.size() >= 2) {
         float var3 = var2 != null ? 0.2F : 0.15F;
         float var4 = var2 != null ? clamp(var2.halfWidth + var2.sweptHalfWidth, 1.2F, 3.2F) : 1.7F;
         float[] var5 = new float[]{-var3, 0.0F, var4 * 0.5F, var4 * 0.75F, var4};

         for (int var6 = 0; var6 < var1.size(); var6++) {
            LaneGraph.Point var7 = (LaneGraph.Point)var1.get(Math.max(0, var6 - 1));
            LaneGraph.Point var8 = (LaneGraph.Point)var1.get(Math.min(var1.size() - 1, var6 + 1));
            float var9 = var8.x - var7.x;
            float var10 = var8.y - var7.y;
            float var11 = (float)Math.sqrt(var9 * var9 + var10 * var10);
            if (!(var11 < 0.001F)) {
               float var12 = -var10 / var11;
               float var13 = var9 / var11;
               LaneGraph.Point var14 = (LaneGraph.Point)var1.get(var6);

               for (float var18 : var5) {
                  if (!var0.isRoadWorld(var14.x + var12 * var18, var14.y + var13 * var18)) {
                     return false;
                  }
               }
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static float connectorAngle(LaneGraph.Lane var0, LaneGraph.Lane var1, LaneGraph.Connector var2) {
      VehicleSemanticRoutePlanner.LaneProjection var3 = projectPointOnLane(var0, first(var2.points));
      VehicleSemanticRoutePlanner.LaneProjection var4 = projectPointOnLane(var1, last(var2.points));
      if (var3 != null && var4 != null) {
         float var5 = clamp(var3.tangentX * var4.tangentX + var3.tangentY * var4.tangentY, -1.0F, 1.0F);
         return (float)Math.acos(var5);
      } else {
         return 0.0F;
      }
   }

   private static void appendLaneSection(List<LaneGraph.Point> var0, List<LaneGraph.Point> var1, float var2, float var3) {
      if (var1 != null && var1.size() >= 2) {
         float var4 = pathLength(var1);
         float var5 = clamp(var2, 0.0F, var4);
         float var6 = clamp(var3, var5, var4);
         appendPoint(var0, pointAtDistance(var1, var5));
         float var7 = 0.0F;

         for (int var8 = 1; var8 < var1.size(); var8++) {
            var7 += distance((LaneGraph.Point)var1.get(var8 - 1), (LaneGraph.Point)var1.get(var8));
            if (var7 > var5 + 0.05F && var7 < var6 - 0.05F) {
               appendPoint(var0, (LaneGraph.Point)var1.get(var8));
            }
         }

         appendPoint(var0, pointAtDistance(var1, var6));
      }
   }

   private static void appendPoints(List<LaneGraph.Point> var0, List<LaneGraph.Point> var1) {
      if (var1 != null) {
         for (LaneGraph.Point var3 : var1) {
            appendPoint(var0, var3);
         }
      }
   }

   private static void appendPoint(List<LaneGraph.Point> var0, LaneGraph.Point var1) {
      if (var1 != null) {
         if (var0.isEmpty() || !(distance((LaneGraph.Point)var0.get(var0.size() - 1), var1) < 0.08F)) {
            var0.add(var1);
         }
      }
   }

   private static List<LaneGraph.Point> densify(List<LaneGraph.Point> var0, float var1) {
      if (var0 != null && var0.size() >= 2) {
         ArrayList var2 = new ArrayList();
         var2.add((LaneGraph.Point)var0.get(0));

         for (int var3 = 1; var3 < var0.size(); var3++) {
            LaneGraph.Point var4 = (LaneGraph.Point)var0.get(var3 - 1);
            LaneGraph.Point var5 = (LaneGraph.Point)var0.get(var3);
            float var6 = distance(var4, var5);
            int var7 = Math.max(1, (int)Math.ceil(var6 / var1));

            for (int var8 = 1; var8 <= var7; var8++) {
               float var9 = (float)var8 / var7;
               appendPoint(var2, new LaneGraph.Point(var4.x + (var5.x - var4.x) * var9, var4.y + (var5.y - var4.y) * var9, var4.z + (var5.z - var4.z) * var9));
            }
         }

         return var2;
      } else {
         return Collections.emptyList();
      }
   }

   private static VehicleSemanticRoutePlanner.LaneProjection projectOnLane(LaneGraph.Lane var0, float var1, float var2) {
      if (var0 != null && var0.points.size() >= 2) {
         VehicleSemanticRoutePlanner.LaneProjection var3 = null;
         float var4 = 0.0F;

         for (int var5 = 0; var5 < var0.points.size() - 1; var5++) {
            LaneGraph.Point var6 = var0.points.get(var5);
            LaneGraph.Point var7 = var0.points.get(var5 + 1);
            float var8 = var7.x - var6.x;
            float var9 = var7.y - var6.y;
            float var10 = var8 * var8 + var9 * var9;
            float var11 = (float)Math.sqrt(var10);
            if (!(var11 < 0.001F)) {
               float var12 = clamp(((var1 - var6.x) * var8 + (var2 - var6.y) * var9) / var10, 0.0F, 1.0F);
               float var13 = var6.x + var8 * var12;
               float var14 = var6.y + var9 * var12;
               float var15 = var1 - var13;
               float var16 = var2 - var14;
               float var17 = var15 * var15 + var16 * var16;
               if (var3 == null || var17 < var3.distanceSquared) {
                  var3 = new VehicleSemanticRoutePlanner.LaneProjection(
                     var0, var13, var14, var6.z + (var7.z - var6.z) * var12, var8 / var11, var9 / var11, var4 + var11 * var12, var17, 0.0F
                  );
               }

               var4 += var11;
            }
         }

         return var3;
      } else {
         return null;
      }
   }

   private static VehicleSemanticRoutePlanner.LaneProjection projectPointOnLane(LaneGraph.Lane var0, LaneGraph.Point var1) {
      return var1 != null ? projectOnLane(var0, var1.x, var1.y) : null;
   }

   private static LaneGraph.Point pointAtDistance(List<LaneGraph.Point> var0, float var1) {
      if (var0 != null && !var0.isEmpty()) {
         float var2 = pathLength(var0);
         float var3 = clamp(var1, 0.0F, var2);
         float var4 = 0.0F;

         for (int var5 = 1; var5 < var0.size(); var5++) {
            LaneGraph.Point var6 = (LaneGraph.Point)var0.get(var5 - 1);
            LaneGraph.Point var7 = (LaneGraph.Point)var0.get(var5);
            float var8 = distance(var6, var7);
            if (var4 + var8 >= var3 && var8 > 0.001F) {
               float var9 = (var3 - var4) / var8;
               return new LaneGraph.Point(var6.x + (var7.x - var6.x) * var9, var6.y + (var7.y - var6.y) * var9, var6.z + (var7.z - var6.z) * var9);
            }

            var4 += var8;
         }

         return (LaneGraph.Point)var0.get(var0.size() - 1);
      } else {
         return null;
      }
   }

   private static float closestRouteDistance(VehicleRoadPath.Route var0, float var1, float var2) {
      float var3 = 0.0F;
      float var4 = Float.MAX_VALUE;

      for (int var5 = 0; var5 < var0.size() - 1; var5++) {
         VehicleRoadPath.Waypoint var6 = var0.get(var5);
         VehicleRoadPath.Waypoint var7 = var0.get(var5 + 1);
         float var8 = var7.x - var6.x;
         float var9 = var7.y - var6.y;
         float var10 = var8 * var8 + var9 * var9;
         float var11 = var10 > 0.001F ? clamp(((var1 - var6.x) * var8 + (var2 - var6.y) * var9) / var10, 0.0F, 1.0F) : 0.0F;
         float var12 = var6.x + var8 * var11;
         float var13 = var6.y + var9 * var11;
         float var14 = var1 - var12;
         float var15 = var2 - var13;
         float var16 = var14 * var14 + var15 * var15;
         if (var16 < var4) {
            var4 = var16;
            var3 = var0.distanceAtSegment(var5, var11);
         }
      }

      return var3;
   }

   private static float distanceSquaredToRoute(VehicleRoadPath.Route var0, float var1, float var2) {
      if (var0 != null && !var0.isEmpty()) {
         if (var0.size() == 1) {
            VehicleRoadPath.Waypoint var15 = var0.get(0);
            float var16 = var1 - var15.x;
            float var17 = var2 - var15.y;
            return var16 * var16 + var17 * var17;
         } else {
            float var3 = Float.MAX_VALUE;

            for (int var4 = 0; var4 < var0.size() - 1; var4++) {
               VehicleRoadPath.Waypoint var5 = var0.get(var4);
               VehicleRoadPath.Waypoint var6 = var0.get(var4 + 1);
               float var7 = var6.x - var5.x;
               float var8 = var6.y - var5.y;
               float var9 = var7 * var7 + var8 * var8;
               float var10 = var9 > 0.001F ? clamp(((var1 - var5.x) * var7 + (var2 - var5.y) * var8) / var9, 0.0F, 1.0F) : 0.0F;
               float var11 = var5.x + var7 * var10;
               float var12 = var5.y + var8 * var10;
               float var13 = var1 - var11;
               float var14 = var2 - var12;
               var3 = Math.min(var3, var13 * var13 + var14 * var14);
            }

            return var3;
         }
      } else {
         return 0.0F;
      }
   }

   private static VehicleSemanticRoutePlanner.RouteSample routeSampleAt(VehicleRoadPath.Route var0, float var1) {
      if (var0 != null && !var0.isEmpty()) {
         if (var0.size() == 1) {
            VehicleRoadPath.Waypoint var9 = var0.get(0);
            return new VehicleSemanticRoutePlanner.RouteSample(var9.x, var9.y, var9.z);
         } else {
            float var2 = clamp(var1, 0.0F, var0.totalLength);
            int var3 = 0;

            while (var3 < var0.size() - 2 && var2 > var0.cumulativeDistances[var3 + 1]) {
               var3++;
            }

            VehicleRoadPath.Waypoint var4 = var0.get(var3);
            VehicleRoadPath.Waypoint var5 = var0.get(var3 + 1);
            float var6 = var0.cumulativeDistances[var3];
            float var7 = var0.cumulativeDistances[var3 + 1];
            float var8 = var7 - var6 > 0.001F ? (var2 - var6) / (var7 - var6) : 0.0F;
            return new VehicleSemanticRoutePlanner.RouteSample(
               var4.x + (var5.x - var4.x) * var8, var4.y + (var5.y - var4.y) * var8, var4.z + (var5.z - var4.z) * var8
            );
         }
      } else {
         return null;
      }
   }

   private static VehicleSemanticRoutePlanner.Direction routeDirectionAt(VehicleRoadPath.Route var0, float var1) {
      float var2 = 2.5F;
      VehicleSemanticRoutePlanner.RouteSample var3 = routeSampleAt(var0, var1 - var2);
      VehicleSemanticRoutePlanner.RouteSample var4 = routeSampleAt(var0, var1 + var2);
      if (var3 != null && var4 != null) {
         float var5 = var4.x - var3.x;
         float var6 = var4.y - var3.y;
         float var7 = (float)Math.sqrt(var5 * var5 + var6 * var6);
         return var7 > 0.001F ? new VehicleSemanticRoutePlanner.Direction(var5 / var7, var6 / var7) : new VehicleSemanticRoutePlanner.Direction(0.0F, 0.0F);
      } else {
         return new VehicleSemanticRoutePlanner.Direction(0.0F, 0.0F);
      }
   }

   private static float distanceAlongRoute(List<VehicleRoadPath.Waypoint> var0, float var1, float var2) {
      float var3 = 0.0F;
      float var4 = 0.0F;
      float var5 = Float.MAX_VALUE;

      for (int var6 = 1; var6 < var0.size(); var6++) {
         VehicleRoadPath.Waypoint var7 = (VehicleRoadPath.Waypoint)var0.get(var6 - 1);
         VehicleRoadPath.Waypoint var8 = (VehicleRoadPath.Waypoint)var0.get(var6);
         float var9 = var8.x - var7.x;
         float var10 = var8.y - var7.y;
         float var11 = var9 * var9 + var10 * var10;
         float var12 = (float)Math.sqrt(var11);
         float var13 = var11 > 0.001F ? clamp(((var1 - var7.x) * var9 + (var2 - var7.y) * var10) / var11, 0.0F, 1.0F) : 0.0F;
         float var14 = var7.x + var9 * var13;
         float var15 = var7.y + var10 * var13;
         float var16 = var1 - var14;
         float var17 = var2 - var15;
         float var18 = var16 * var16 + var17 * var17;
         if (var18 < var5) {
            var5 = var18;
            var4 = var3 + var12 * var13;
         }

         var3 += var12;
      }

      return var4;
   }

   private static void addWaypoint(ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRoadPath.Waypoint var1) {
      if (var1 != null) {
         if (!var0.isEmpty()) {
            VehicleRoadPath.Waypoint var2 = (VehicleRoadPath.Waypoint)var0.get(var0.size() - 1);
            float var3 = var1.x - var2.x;
            float var4 = var1.y - var2.y;
            if (var3 * var3 + var4 * var4 < 0.0064F) {
               return;
            }
         }

         var0.add(var1);
      }
   }

   private static LaneGraph.Lane laneById(LaneGraph var0, int var1) {
      if (var0 != null && var1 >= 0 && var1 < var0.lanes.size()) {
         LaneGraph.Lane var2 = var0.lanes.get(var1);
         return var2 != null && var2.id == var1 ? var2 : null;
      } else {
         return null;
      }
   }

   private static LaneGraph.Node nodeById(LaneGraph var0, int var1) {
      if (var0 != null && var1 >= 0 && var1 < var0.nodes.size()) {
         LaneGraph.Node var2 = var0.nodes.get(var1);
         return var2 != null && var2.id == var1 ? var2 : null;
      } else {
         return null;
      }
   }

   private static LaneGraph.Connector connectorById(LaneGraph var0, int var1) {
      if (var0 != null && var1 >= 0 && var1 < var0.connectors.size()) {
         LaneGraph.Connector var2 = var0.connectors.get(var1);
         return var2 != null && var2.id == var1 ? var2 : null;
      } else {
         return null;
      }
   }

   private static LaneGraph.Point first(List<LaneGraph.Point> var0) {
      return var0 != null && !var0.isEmpty() ? (LaneGraph.Point)var0.get(0) : null;
   }

   private static LaneGraph.Point last(List<LaneGraph.Point> var0) {
      return var0 != null && !var0.isEmpty() ? (LaneGraph.Point)var0.get(var0.size() - 1) : null;
   }

   private static float pathLength(List<LaneGraph.Point> var0) {
      float var1 = 0.0F;
      if (var0 == null) {
         return var1;
      } else {
         for (int var2 = 1; var2 < var0.size(); var2++) {
            var1 += distance((LaneGraph.Point)var0.get(var2 - 1), (LaneGraph.Point)var0.get(var2));
         }

         return var1;
      }
   }

   private static float distance(LaneGraph.Point var0, LaneGraph.Point var1) {
      if (var0 != null && var1 != null) {
         float var2 = var1.x - var0.x;
         float var3 = var1.y - var0.y;
         return (float)Math.sqrt(var2 * var2 + var3 * var3);
      } else {
         return 0.0F;
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Direction {
      final float x;
      final float y;

      Direction(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }

      boolean valid() {
         return this.x * this.x + this.y * this.y > 0.5F;
      }
   }

   private static final class EventSeed {
      final float x;
      final float y;
      final float z;
      final float angle;
      final float width;

      EventSeed(float var1, float var2, float var3, float var4, float var5) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.angle = var4;
         this.width = var5;
      }
   }

   private static final class LanePath {
      final List<Integer> laneIds;
      final List<Integer> connectorIds;
      final float cost;

      LanePath(List<Integer> var1, List<Integer> var2, float var3) {
         this.laneIds = var1;
         this.connectorIds = var2;
         this.cost = var3;
      }
   }

   private static final class LaneProjection {
      final LaneGraph.Lane lane;
      final float x;
      final float y;
      final float z;
      final float tangentX;
      final float tangentY;
      final float pathDistance;
      final float distanceSquared;
      final float score;

      LaneProjection(LaneGraph.Lane var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9) {
         this.lane = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.tangentX = var5;
         this.tangentY = var6;
         this.pathDistance = var7;
         this.distanceSquared = var8;
         this.score = var9;
      }

      VehicleSemanticRoutePlanner.LaneProjection withScore(float var1) {
         return new VehicleSemanticRoutePlanner.LaneProjection(
            this.lane, this.x, this.y, this.z, this.tangentX, this.tangentY, this.pathDistance, this.distanceSquared, var1
         );
      }
   }

   private static final class LocalGoal {
      final float x;
      final float y;
      final float z;
      final float routeDistance;
      final boolean reachesDestination;

      LocalGoal(float var1, float var2, float var3, float var4, boolean var5) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.routeDistance = var4;
         this.reachesDestination = var5;
      }
   }

   private static final class PathChoice {
      final VehicleSemanticRoutePlanner.LanePath path;
      final VehicleSemanticRoutePlanner.LaneProjection start;
      final VehicleSemanticRoutePlanner.LaneProjection goal;
      final float score;

      PathChoice(
         VehicleSemanticRoutePlanner.LanePath var1,
         VehicleSemanticRoutePlanner.LaneProjection var2,
         VehicleSemanticRoutePlanner.LaneProjection var3,
         float var4
      ) {
         this.path = var1;
         this.start = var2;
         this.goal = var3;
         this.score = var4;
      }
   }

   static final class Plan {
      final VehicleRoadPath.Route activeRoute;
      final VehicleRoadPath.Route globalIntent;
      final VehicleRoadPath.Route shadowRoute;

      Plan(VehicleRoadPath.Route var1, VehicleRoadPath.Route var2, VehicleRoadPath.Route var3) {
         this.activeRoute = var1;
         this.globalIntent = var2;
         this.shadowRoute = var3;
      }
   }

   private static final class RouteSample {
      final float x;
      final float y;
      final float z;

      RouteSample(float var1, float var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }
   }

   private static final class SearchState {
      final int laneId;
      final float cost;
      final float cursor;

      SearchState(int var1, float var2, float var3) {
         this.laneId = var1;
         this.cost = var2;
         this.cursor = var3;
      }
   }
}
