package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.PriorityQueue;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMetaGrid;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.zones.Zone;

final class VehicleRoadPath {
   private static final int START_SNAP_RADIUS = 24;
   private static final int DESTINATION_SNAP_RADIUS = 96;
   private static final int MAX_PATH_NODES = 75000;
   private static final int WAYPOINT_SPACING = 8;
   private static final int ROAD_CLEARANCE_RADIUS = 4;
   private static final int CURVE_SAMPLE_COUNT = 10;
   private static final float SEGMENT_SAMPLE_SPACING = 0.65F;
   private static final float CORRIDOR_SIDE_OFFSET = 0.55F;
   private static final float CURVE_CORRIDOR_SIDE_OFFSET = 0.65F;
   private static final float MAX_SIMPLIFY_DEVIATION = 1.35F;
   private static final float DIAGONAL_COST = 1.4142135F;
   private static final float TURN_EVENT_MIN_ANGLE_RAD = (float)Math.toRadians(32.0);
   private static final float JUNCTION_TURN_EVENT_MIN_ANGLE_RAD = (float)Math.toRadians(20.0);
   private static final int JUNCTION_EVENT_SEARCH_RADIUS = 4;
   private static final int UNLOADED_NAV_PROOF_RADIUS = 4;
   private static final int ROUTE_VISIBLE_ASPHALT = 0;
   private static final int ROUTE_ALLOW_VISIBLE_DIRT = 1;
   private static final int ROUTE_ALLOW_UNLOADED_NAV = 2;
   private static final int[] ROUTE_PREFERENCES = new int[]{0, 1, 2};
   static final int ROAD_SOURCE_NONE = 0;
   static final int ROAD_SOURCE_VISUAL = 1;
   static final int ROAD_SOURCE_NAV_ONLY = 2;
   static final int ROAD_SOURCE_NAV_VISUAL = 3;
   static final int ROAD_SOURCE_NAV_UNLOADED = 4;
   static final int ROAD_SOURCE_VISUAL_DIRT = 5;
   static final int ROAD_SOURCE_NAV_VISUAL_DIRT = 6;
   private static final int ROAD_SURFACE_NONE = 0;
   private static final int ROAD_SURFACE_ASPHALT = 1;
   private static final int ROAD_SURFACE_DIRT = 2;
   private static final int ROAD_SURFACE_GENERIC = 3;
   private static final int[][] DIRECTIONS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

   private VehicleRoadPath() {
   }

   static boolean isRoadPoint(float var0, float var1, float var2) {
      return isRoadLike(new VehicleRoadPath.Tile((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2)));
   }

   static boolean isTrustedRoadPoint(float var0, float var1, float var2) {
      int var3 = roadDebugSourceAt((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2));
      return isTrustedRoadSource(var3);
   }

   static boolean isNetworkRoadPoint(float var0, float var1, float var2) {
      int var3 = roadDebugSourceAt((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2));
      return var3 == 3 || var3 == 4 || var3 == 6;
   }

   static int roadClearanceAt(float var0, float var1, float var2) {
      VehicleRoadPath.RoadLookup var3 = new VehicleRoadPath.RoadLookup();
      return var3.roadClearance(new VehicleRoadPath.Tile((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2)));
   }

   static int roadDebugSourceAt(int var0, int var1, int var2) {
      boolean var3 = hasMetaRoadAt(var0, var1, var2);
      IsoGridSquare var4 = getSquare(var0, var1, var2);
      if (var4 == null) {
         return var3 && shouldTrustUnloadedNavAt(var0, var1, var2) ? 4 : 0;
      } else if (!isLoadedSquareDriveable(var4)) {
         return 0;
      } else {
         boolean var5 = var3 || isNavZone(var4);
         int var6 = visualRoadSurface(var4);
         if (var5) {
            if (var6 == 2) {
               return 6;
            } else if (var6 != 0) {
               return 3;
            } else {
               return hasLoadedWoodsCue(var4) ? 0 : 2;
            }
         } else if (var6 == 2) {
            return 5;
         } else {
            return var6 != 0 ? 1 : 0;
         }
      }
   }

   static boolean isRoadJunctionTile(int var0, int var1, int var2) {
      VehicleRoadPath.Tile var3 = new VehicleRoadPath.Tile(var0, var1, var2);
      return !isRoadLike(var3) ? false : roadJunctionArmCountAt(var0, var1, var2) >= 3;
   }

   static int roadJunctionArmCountAt(int var0, int var1, int var2) {
      int var3 = 0;

      for (int var4 = 0; var4 < DIRECTIONS.length; var4++) {
         int[] var5 = DIRECTIONS[var4];
         if (roadArmLengthAt(var0, var1, var2, var5[0], var5[1], 7) >= 5) {
            var3++;
         }
      }

      return var3;
   }

   static boolean hasRoadJunctionNear(float var0, float var1, float var2, int var3) {
      return nearestRoadJunction(var0, var1, var2, var3) != null;
   }

   static int roadArmLengthAt(int var0, int var1, int var2, int var3, int var4, int var5) {
      if (var3 == 0 && var4 == 0) {
         return 0;
      } else {
         VehicleRoadPath.Tile var6 = new VehicleRoadPath.Tile(var0, var1, var2);

         for (int var7 = 1; var7 <= var5; var7++) {
            VehicleRoadPath.Tile var8 = new VehicleRoadPath.Tile(var6.x + var3 * var7, var6.y + var4 * var7, var6.z);
            if (!isRoadLike(var8)) {
               return var7 - 1;
            }
         }

         return var5;
      }
   }

   static VehicleRoadPath.Route plan(float var0, float var1, float var2, float var3, float var4, float var5) {
      return plan(var0, var1, var2, var3, var4, var5, null);
   }

   static VehicleRoadPath.Route plan(float var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6) {
      return plan(var0, var1, var2, var3, var4, var5, var6, null);
   }

   static VehicleRoadPath.Route plan(
      float var0, float var1, float var2, float var3, float var4, float var5, VehicleAccess.VehicleGeometry var6, VehicleRouteBlockage var7
   ) {
      int var8 = (int)Math.floor(var2);
      VehicleRoadPath.RoadLookup var9 = new VehicleRoadPath.RoadLookup();
      VehicleRoadPath.SearchResult var10 = null;
      int var11 = 1;
      VehicleRoadPath.Tile var12 = null;

      for (int var13 = 0; var13 < ROUTE_PREFERENCES.length; var13++) {
         int var14 = ROUTE_PREFERENCES[var13];
         VehicleRoadPath.Tile var15 = snapToRoad((int)Math.floor(var0), (int)Math.floor(var1), var8, 24, var9, var14);
         VehicleRoadPath.Tile var16 = snapToRoad((int)Math.floor(var3), (int)Math.floor(var4), var8, 96, var9, var14);
         if (var16 != null && var12 == null) {
            var12 = var16;
         }

         if (var16 != null && var15 != null) {
            VehicleRoadPath.SearchResult var17 = findPath(var15, var16, var9, var14, var7);
            if (!var17.tiles.isEmpty()) {
               if (var17.reachesDestination) {
                  return buildRoute(var17, var9, var14, var6, var7);
               }

               if (var10 == null) {
                  var10 = var17;
                  var11 = var14;
               }
            }
         }
      }

      if (var10 != null) {
         return buildRoute(var10, var9, var11, var6, var7);
      } else {
         return var12 == null
            ? VehicleRoadPath.Route.direct(var3, var4, var5, false)
            : VehicleRoadPath.Route.direct(var12.centerX(), var12.centerY(), var12.z, true);
      }
   }

   private static VehicleRoadPath.Route buildRoute(
      VehicleRoadPath.SearchResult var0, VehicleRoadPath.RoadLookup var1, int var2, VehicleAccess.VehicleGeometry var3, VehicleRouteBlockage var4
   ) {
      float var5 = var3 != null ? clamp(var3.halfWidth + 0.12F, 0.55F, 1.45F) : 0.55F;
      ArrayList var6 = simplifyLineOfSight(compress(var0.tiles), var1, var2, var5, var4);
      ArrayList var7 = smoothCorners(var6, var1, var2, var3);
      if (routeIntersectsBlockage(var7, var4)) {
         var7 = var6;
      }

      ArrayList var8 = buildTurnEvents(var6, var7, var1);
      return new VehicleRoadPath.Route(var7, var8, true, var0.reachesDestination, "npcfw");
   }

   private static VehicleRoadPath.Tile snapToRoad(int var0, int var1, int var2, int var3, VehicleRoadPath.RoadLookup var4, int var5) {
      VehicleRoadPath.SnapResult var6 = null;

      for (int var7 = 0; var7 <= var3; var7++) {
         for (int var8 = -var7; var8 <= var7; var8++) {
            int var9 = var7 - Math.abs(var8);
            if (var9 == 0) {
               var6 = considerSnapCandidate(var0, var1, var2, var8, 0, var6, var4, var5);
            } else {
               var6 = considerSnapCandidate(var0, var1, var2, var8, var9, var6, var4, var5);
               var6 = considerSnapCandidate(var0, var1, var2, var8, -var9, var6, var4, var5);
            }
         }
      }

      return var6 != null ? var6.tile : null;
   }

   private static VehicleRoadPath.SnapResult considerSnapCandidate(
      int var0, int var1, int var2, int var3, int var4, VehicleRoadPath.SnapResult var5, VehicleRoadPath.RoadLookup var6, int var7
   ) {
      int var8 = var0 + var3;
      int var9 = var1 + var4;
      VehicleRoadPath.Tile var10 = new VehicleRoadPath.Tile(var8, var9, var2);
      int var11 = var6.roadSource(var10);
      if (!isRouteRoadSource(var11, var7)) {
         return var5;
      } else {
         int var12 = distanceSq(var0, var1, var8, var9);
         float var13 = var12 + snapEdgePenalty(var6.roadClearance(var10)) + snapSourcePenalty(var11);
         return var5 != null && !(var13 < var5.score) ? var5 : new VehicleRoadPath.SnapResult(var10, var13);
      }
   }

   private static VehicleRoadPath.SearchResult findPath(
      VehicleRoadPath.Tile var0, VehicleRoadPath.Tile var1, VehicleRoadPath.RoadLookup var2, int var3, VehicleRouteBlockage var4
   ) {
      PriorityQueue<Node> var5 = new PriorityQueue<>(Comparator.comparingDouble(var0x -> var0x.f));
      HashMap var6 = new HashMap();
      HashSet var7 = new HashSet();
      float var8 = heuristic(var0, var1);
      VehicleRoadPath.Node var9 = new VehicleRoadPath.Node(var0, null, 0.0F, var8, var8);
      var6.put(new VehicleRoadPath.SearchKey(var0, 0, 0), var9);
      var5.add(var9);
      VehicleRoadPath.Node var10 = var9;
      int var11 = 0;

      while (!var5.isEmpty() && var11++ < 75000) {
         VehicleRoadPath.Node var12 = (VehicleRoadPath.Node)var5.poll();
         VehicleRoadPath.SearchKey var13 = VehicleRoadPath.SearchKey.forNode(var12);
         if (var12 == var6.get(var13) && !var7.contains(var13)) {
            if (isBetterProgress(var12, var10)) {
               var10 = var12;
            }

            if (var12.tile.equals(var1)) {
               return new VehicleRoadPath.SearchResult(rebuild(var12), true);
            }

            var7.add(var13);

            for (int[] var17 : DIRECTIONS) {
               VehicleRoadPath.Tile var18 = new VehicleRoadPath.Tile(var12.tile.x + var17[0], var12.tile.y + var17[1], var12.tile.z);
               VehicleRoadPath.SearchKey var19 = new VehicleRoadPath.SearchKey(var18, var17[0], var17[1]);
               if (!var7.contains(var19)
                  && canMoveTo(var12.tile, var18, var2, var3)
                  && (var4 == null || !var4.blocksSegment(var12.tile.centerX(), var12.tile.centerY(), var18.centerX(), var18.centerY(), var12.tile.z))) {
                  boolean var20 = var17[0] != 0 && var17[1] != 0;
                  float var21 = (var20 ? 1.4142135F : 1.0F)
                     + turnPenalty(var12, var17[0], var17[1])
                     + roadEdgePenalty(var2.roadClearance(var18))
                     + routeSourcePenalty(var2.roadSource(var18))
                     + diagonalCornerPenalty(var12.tile, var17[0], var17[1], var2)
                     + insideCornerPenalty(var12, var17[0], var17[1], var2);
                  float var22 = var12.g + var21;
                  VehicleRoadPath.Node var23 = (VehicleRoadPath.Node)var6.get(var19);
                  if (var23 == null || !(var22 >= var23.g)) {
                     float var24 = heuristic(var18, var1);
                     VehicleRoadPath.Node var25 = new VehicleRoadPath.Node(var18, var12, var22, var24, var22 + var24);
                     var6.put(var19, var25);
                     var5.add(var25);
                  }
               }
            }
         }
      }

      return var10 != null && var10.parent != null
         ? new VehicleRoadPath.SearchResult(rebuild(var10), false)
         : new VehicleRoadPath.SearchResult(new ArrayList<>(), false);
   }

   private static boolean isBetterProgress(VehicleRoadPath.Node var0, VehicleRoadPath.Node var1) {
      if (var0 == null) {
         return false;
      } else if (var1 == null) {
         return true;
      } else {
         return var0.h < var1.h - 0.001F ? true : Math.abs(var0.h - var1.h) <= 0.001F && var0.g > var1.g;
      }
   }

   private static boolean canMoveTo(VehicleRoadPath.Tile var0, VehicleRoadPath.Tile var1, VehicleRoadPath.RoadLookup var2, int var3) {
      if (!var2.isRouteRoadLike(var1, var3)) {
         return false;
      } else {
         int var4 = var1.x - var0.x;
         int var5 = var1.y - var0.y;
         if (var4 != 0 && var5 != 0) {
            VehicleRoadPath.Tile var6 = new VehicleRoadPath.Tile(var0.x + var4, var0.y, var0.z);
            VehicleRoadPath.Tile var7 = new VehicleRoadPath.Tile(var0.x, var0.y + var5, var0.z);
            return var2.isRouteRoadLike(var6, var3) || var2.isRouteRoadLike(var7, var3);
         } else {
            return true;
         }
      }
   }

   private static float diagonalCornerPenalty(VehicleRoadPath.Tile var0, int var1, int var2, VehicleRoadPath.RoadLookup var3) {
      if (var1 != 0 && var2 != 0) {
         VehicleRoadPath.Tile var4 = new VehicleRoadPath.Tile(var0.x + var1, var0.y, var0.z);
         VehicleRoadPath.Tile var5 = new VehicleRoadPath.Tile(var0.x, var0.y + var2, var0.z);
         return var3.isTrustedRoadLike(var4) && var3.isTrustedRoadLike(var5) ? 0.0F : 0.75F;
      } else {
         return 0.0F;
      }
   }

   private static float turnPenalty(VehicleRoadPath.Node var0, int var1, int var2) {
      if (var0.parent == null) {
         return 0.0F;
      } else {
         int var3 = var0.tile.x - var0.parent.tile.x;
         int var4 = var0.tile.y - var0.parent.tile.y;
         return var3 == var1 && var4 == var2 ? 0.0F : 0.42F;
      }
   }

   private static float insideCornerPenalty(VehicleRoadPath.Node var0, int var1, int var2, VehicleRoadPath.RoadLookup var3) {
      if (var0.parent == null) {
         return 0.0F;
      } else {
         int var4 = var0.tile.x - var0.parent.tile.x;
         int var5 = var0.tile.y - var0.parent.tile.y;
         if (var4 == var1 && var5 == var2) {
            return 0.0F;
         } else {
            VehicleRoadPath.Tile var6 = new VehicleRoadPath.Tile(var0.tile.x + var4 + var1, var0.tile.y + var5 + var2, var0.tile.z);
            return var3.isTrustedRoadLike(var6) ? 0.0F : 1.35F;
         }
      }
   }

   private static float roadEdgePenalty(int var0) {
      if (var0 <= 0) {
         return 1.35F;
      } else if (var0 == 1) {
         return 0.55F;
      } else {
         return var0 == 2 ? 0.18F : 0.0F;
      }
   }

   private static float routeSourcePenalty(int var0) {
      if (var0 == 1) {
         return 2.15F;
      } else if (var0 == 5) {
         return 4.2F;
      } else if (var0 == 6) {
         return 1.65F;
      } else if (var0 == 2) {
         return 34.0F;
      } else if (var0 == 4) {
         return 0.65F;
      } else {
         return var0 == 0 ? 10000.0F : 0.0F;
      }
   }

   private static float snapSourcePenalty(int var0) {
      if (var0 == 1) {
         return 3.5F;
      } else if (var0 == 5) {
         return 11.0F;
      } else if (var0 == 6) {
         return 5.0F;
      } else if (var0 == 2) {
         return 96.0F;
      } else if (var0 == 4) {
         return 2.0F;
      } else {
         return var0 == 0 ? 10000.0F : 0.0F;
      }
   }

   private static boolean isRouteRoadSource(int var0, int var1) {
      if (var0 == 0 || var0 == 2) {
         return false;
      } else if (var0 == 1 || var0 == 3) {
         return true;
      } else if (var0 == 4) {
         return var1 >= 2;
      } else {
         return var0 != 5 && var0 != 6 ? false : var1 >= 1;
      }
   }

   private static float snapEdgePenalty(int var0) {
      if (var0 <= 0) {
         return 5.0F;
      } else {
         return var0 == 1 ? 2.0F : 0.0F;
      }
   }

   private static ArrayList<VehicleRoadPath.Tile> rebuild(VehicleRoadPath.Node var0) {
      ArrayList var1 = new ArrayList();

      for (VehicleRoadPath.Node var2 = var0; var2 != null; var2 = var2.parent) {
         var1.add(var2.tile);
      }

      Collections.reverse(var1);
      return var1;
   }

   private static ArrayList<VehicleRoadPath.Waypoint> compress(ArrayList<VehicleRoadPath.Tile> var0) {
      ArrayList var1 = new ArrayList();
      if (var0.isEmpty()) {
         return var1;
      } else {
         var1.add(((VehicleRoadPath.Tile)var0.get(0)).toWaypoint());
         if (var0.size() == 1) {
            return var1;
         } else {
            int var2 = 0;

            for (int var3 = 1; var3 < var0.size(); var3++) {
               VehicleRoadPath.Tile var4 = (VehicleRoadPath.Tile)var0.get(var3 - 1);
               VehicleRoadPath.Tile var5 = (VehicleRoadPath.Tile)var0.get(var3);
               boolean var6 = var3 == var0.size() - 1;
               boolean var7 = var3 - var2 >= 8;
               boolean var8 = false;
               if (!var6) {
                  VehicleRoadPath.Tile var9 = (VehicleRoadPath.Tile)var0.get(var3 + 1);
                  int var10 = var5.x - var4.x;
                  int var11 = var5.y - var4.y;
                  int var12 = var9.x - var5.x;
                  int var13 = var9.y - var5.y;
                  var8 = var10 != var12 || var11 != var13;
               }

               if (var6 || var7 || var8) {
                  var1.add(var5.toWaypoint());
                  var2 = var3;
               }
            }

            return var1;
         }
      }
   }

   private static ArrayList<VehicleRoadPath.Waypoint> simplifyLineOfSight(
      ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRoadPath.RoadLookup var1, int var2, float var3, VehicleRouteBlockage var4
   ) {
      if (var0.size() < 3) {
         return var0;
      } else {
         ArrayList var5 = new ArrayList();
         int var6 = 0;
         addWaypoint(var5, (VehicleRoadPath.Waypoint)var0.get(0));

         while (var6 < var0.size() - 1) {
            int var7 = var6 + 1;

            for (int var8 = var0.size() - 1; var8 > var6 + 1; var8--) {
               if (rawPathStaysNearLine(var0, var6, var8)
                  && segmentIsRoadCorridor((VehicleRoadPath.Waypoint)var0.get(var6), (VehicleRoadPath.Waypoint)var0.get(var8), var1, var2, var3, var4)) {
                  var7 = var8;
                  break;
               }
            }

            addWaypoint(var5, (VehicleRoadPath.Waypoint)var0.get(var7));
            var6 = var7;
         }

         return var5;
      }
   }

   private static boolean rawPathStaysNearLine(ArrayList<VehicleRoadPath.Waypoint> var0, int var1, int var2) {
      VehicleRoadPath.Waypoint var3 = (VehicleRoadPath.Waypoint)var0.get(var1);
      VehicleRoadPath.Waypoint var4 = (VehicleRoadPath.Waypoint)var0.get(var2);
      float var5 = var4.x - var3.x;
      float var6 = var4.y - var3.y;
      float var7 = var5 * var5 + var6 * var6;
      if (var7 < 0.001F) {
         return false;
      } else {
         float var8 = 1.8225001F;

         for (int var9 = var1 + 1; var9 < var2; var9++) {
            VehicleRoadPath.Waypoint var10 = (VehicleRoadPath.Waypoint)var0.get(var9);
            float var11 = ((var10.x - var3.x) * var5 + (var10.y - var3.y) * var6) / var7;
            var11 = clamp(var11, 0.0F, 1.0F);
            float var12 = var3.x + var5 * var11;
            float var13 = var3.y + var6 * var11;
            float var14 = var10.x - var12;
            float var15 = var10.y - var13;
            if (var14 * var14 + var15 * var15 > var8) {
               return false;
            }
         }

         return true;
      }
   }

   private static boolean segmentIsRoadCorridor(
      VehicleRoadPath.Waypoint var0, VehicleRoadPath.Waypoint var1, VehicleRoadPath.RoadLookup var2, int var3, float var4, VehicleRouteBlockage var5
   ) {
      float var6 = var1.x - var0.x;
      float var7 = var1.y - var0.y;
      float var8 = length(var6, var7);
      if (var8 < 0.75F) {
         return true;
      } else if (var5 != null && var5.blocksSegment(var0.x, var0.y, var1.x, var1.y, (int)Math.floor(var0.z))) {
         return false;
      } else {
         float var9 = var6 / var8;
         float var10 = var7 / var8;
         float var11 = Math.max(0.55F, var4);
         float var12 = -var10 * var11;
         float var13 = var9 * var11;
         int var14 = Math.max(2, (int)Math.ceil(var8 / 0.65F));

         for (int var15 = 0; var15 <= var14; var15++) {
            float var16 = (float)var15 / var14;
            float var17 = var0.x + var6 * var16;
            float var18 = var0.y + var7 * var16;
            if (!var2.isRouteRoadPoint(var17, var18, var0.z, var3)) {
               return false;
            }

            if (!var2.isRouteRoadPoint(var17 + var12, var18 + var13, var0.z, var3)) {
               return false;
            }

            if (!var2.isRouteRoadPoint(var17 - var12, var18 - var13, var0.z, var3)) {
               return false;
            }
         }

         return true;
      }
   }

   private static boolean routeIntersectsBlockage(ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRouteBlockage var1) {
      if (var1 != null && var0 != null && var0.size() >= 2) {
         for (int var2 = 1; var2 < var0.size(); var2++) {
            VehicleRoadPath.Waypoint var3 = (VehicleRoadPath.Waypoint)var0.get(var2 - 1);
            VehicleRoadPath.Waypoint var4 = (VehicleRoadPath.Waypoint)var0.get(var2);
            if (var1.blocksSegment(var3.x, var3.y, var4.x, var4.y, (int)Math.floor(var3.z))) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static ArrayList<VehicleRoadPath.Waypoint> smoothCorners(
      ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRoadPath.RoadLookup var1, int var2, VehicleAccess.VehicleGeometry var3
   ) {
      if (var0.size() < 3) {
         return var0;
      } else {
         ArrayList var4 = new ArrayList();
         addWaypoint(var4, (VehicleRoadPath.Waypoint)var0.get(0));

         for (int var5 = 1; var5 < var0.size() - 1; var5++) {
            VehicleRoadPath.Waypoint var6 = (VehicleRoadPath.Waypoint)var0.get(var5 - 1);
            VehicleRoadPath.Waypoint var7 = (VehicleRoadPath.Waypoint)var0.get(var5);
            VehicleRoadPath.Waypoint var8 = (VehicleRoadPath.Waypoint)var0.get(var5 + 1);
            VehicleRoadPath.CornerCurve var9 = buildCornerCurve(var6, var7, var8, var1, var2, var3);
            if (var9 == null) {
               addWaypoint(var4, var7);
            } else {
               addWaypoint(var4, var9.approach);

               for (int var10 = 1; var10 < 10; var10++) {
                  float var11 = var10 / 10.0F;
                  addWaypoint(var4, bezier(var9.approach, var9.control, var9.exit, var11));
               }

               addWaypoint(var4, var9.exit);
            }
         }

         addWaypoint(var4, (VehicleRoadPath.Waypoint)var0.get(var0.size() - 1));
         return var4;
      }
   }

   private static ArrayList<VehicleRoadPath.TurnEvent> buildTurnEvents(
      ArrayList<VehicleRoadPath.Waypoint> var0, ArrayList<VehicleRoadPath.Waypoint> var1, VehicleRoadPath.RoadLookup var2
   ) {
      ArrayList<TurnEvent> var3 = new ArrayList();
      if (var0 != null && var0.size() >= 3 && var1 != null && var1.size() >= 2) {
         for (int var4 = 1; var4 < var0.size() - 1; var4++) {
            VehicleRoadPath.Waypoint var5 = (VehicleRoadPath.Waypoint)var0.get(var4 - 1);
            VehicleRoadPath.Waypoint var6 = (VehicleRoadPath.Waypoint)var0.get(var4);
            VehicleRoadPath.Waypoint var7 = (VehicleRoadPath.Waypoint)var0.get(var4 + 1);
            float var8 = var6.x - var5.x;
            float var9 = var6.y - var5.y;
            float var10 = var7.x - var6.x;
            float var11 = var7.y - var6.y;
            float var12 = length(var8, var9);
            float var13 = length(var10, var11);
            if (!(var12 < 1.0F) && !(var13 < 1.0F)) {
               var8 /= var12;
               var9 /= var12;
               var10 /= var13;
               var11 /= var13;
               float var14 = angleBetween(var8, var9, var10, var11);
               VehicleRoadPath.JunctionSpot var15 = nearestRoadJunction(var6.x, var6.y, var6.z, 4);
               boolean var16 = var15 != null;
               float var17 = var16 ? JUNCTION_TURN_EVENT_MIN_ANGLE_RAD : TURN_EVENT_MIN_ANGLE_RAD;
               if (!(var14 < var17)) {
                  float var18 = var16 ? var15.x : var6.x;
                  float var19 = var16 ? var15.y : var6.y;
                  float var20 = var16 ? var15.z : var6.z;
                  float var21 = distanceAlongRoute(var1, var18, var19);
                  float var22 = var8 * var11 - var9 * var10;
                  String var23 = var16 ? "junction" : classifyTurn(var22, var8 * var10 + var9 * var11);
                  float var24 = var16 ? var15.width : Math.max(0.0F, var2.roadClearanceAt(var6.x, var6.y, var6.z) * 2.0F + 1.0F);
                  addTurnEvent(var3, new VehicleRoadPath.TurnEvent(var18, var19, var20, var21, var14, var24, var23));
               }
            }
         }

         var3.sort(Comparator.comparingDouble(var0x -> var0x.distance));
         return var3;
      } else {
         return var3;
      }
   }

   private static void addTurnEvent(ArrayList<VehicleRoadPath.TurnEvent> var0, VehicleRoadPath.TurnEvent var1) {
      for (int var2 = 0; var2 < var0.size(); var2++) {
         VehicleRoadPath.TurnEvent var3 = (VehicleRoadPath.TurnEvent)var0.get(var2);
         float var4 = var3.x - var1.x;
         float var5 = var3.y - var1.y;
         boolean var6 = var4 * var4 + var5 * var5 < 9.0F || Math.abs(var3.distance - var1.distance) < 4.0F;
         if (var6) {
            boolean var7 = "junction".equals(var1.kind);
            boolean var8 = "junction".equals(var3.kind);
            if (var7 && !var8 || var1.angleRad > var3.angleRad || var1.width > var3.width) {
               var0.set(
                  var2,
                  new VehicleRoadPath.TurnEvent(
                     var7 ? var1.x : var3.x,
                     var7 ? var1.y : var3.y,
                     var7 ? var1.z : var3.z,
                     Math.min(var3.distance, var1.distance),
                     Math.max(var3.angleRad, var1.angleRad),
                     Math.max(var3.width, var1.width),
                     !var7 && !var8 ? var1.kind : "junction"
                  )
               );
            }

            return;
         }
      }

      var0.add(var1);
   }

   private static String classifyTurn(float var0, float var1) {
      if (var1 <= -0.55F) {
         return "uturn";
      } else if (!(Math.abs(var0) <= 0.18F) && !(var1 >= 0.92F)) {
         return var0 < 0.0F ? "left" : "right";
      } else {
         return "turn";
      }
   }

   private static float distanceAlongRoute(ArrayList<VehicleRoadPath.Waypoint> var0, float var1, float var2) {
      float var3 = 0.0F;
      float var4 = 0.0F;
      float var5 = Float.MAX_VALUE;

      for (int var6 = 0; var6 < var0.size() - 1; var6++) {
         VehicleRoadPath.Waypoint var7 = (VehicleRoadPath.Waypoint)var0.get(var6);
         VehicleRoadPath.Waypoint var8 = (VehicleRoadPath.Waypoint)var0.get(var6 + 1);
         float var9 = var8.x - var7.x;
         float var10 = var8.y - var7.y;
         float var11 = var9 * var9 + var10 * var10;
         float var12 = var11 > 0.001F ? ((var1 - var7.x) * var9 + (var2 - var7.y) * var10) / var11 : 0.0F;
         var12 = clamp(var12, 0.0F, 1.0F);
         float var13 = var7.x + var9 * var12;
         float var14 = var7.y + var10 * var12;
         float var15 = var1 - var13;
         float var16 = var2 - var14;
         float var17 = var15 * var15 + var16 * var16;
         float var18 = length(var9, var10);
         if (var17 < var5) {
            var5 = var17;
            var4 = var3 + var18 * var12;
         }

         var3 += var18;
      }

      return var4;
   }

   private static VehicleRoadPath.JunctionSpot nearestRoadJunction(float var0, float var1, float var2, int var3) {
      int var4 = (int)Math.floor(var0);
      int var5 = (int)Math.floor(var1);
      int var6 = (int)Math.floor(var2);
      VehicleRoadPath.JunctionSpot var7 = null;
      float var8 = Float.MAX_VALUE;

      for (int var9 = -var3; var9 <= var3; var9++) {
         for (int var10 = -var3; var10 <= var3; var10++) {
            int var11 = var4 + var10;
            int var12 = var5 + var9;
            if (isRoadJunctionTile(var11, var12, var6)) {
               float var13 = var11 + 0.5F;
               float var14 = var12 + 0.5F;
               float var15 = var13 - var0;
               float var16 = var14 - var1;
               float var17 = var15 * var15 + var16 * var16;
               if (!(var17 >= var8)) {
                  int var18 = roadJunctionArmCountAt(var11, var12, var6);
                  float var19 = Math.max(5.0F, Math.min(12.0F, var18 * 1.4F + 1.8F));
                  var7 = new VehicleRoadPath.JunctionSpot(var13, var14, var6, var19);
                  var8 = var17;
               }
            }
         }
      }

      return var7;
   }

   private static VehicleRoadPath.CornerCurve buildCornerCurve(
      VehicleRoadPath.Waypoint var0,
      VehicleRoadPath.Waypoint var1,
      VehicleRoadPath.Waypoint var2,
      VehicleRoadPath.RoadLookup var3,
      int var4,
      VehicleAccess.VehicleGeometry var5
   ) {
      float var6 = var1.x - var0.x;
      float var7 = var1.y - var0.y;
      float var8 = var2.x - var1.x;
      float var9 = var2.y - var1.y;
      float var10 = length(var6, var7);
      float var11 = length(var8, var9);
      if (!(var10 < 2.0F) && !(var11 < 2.0F)) {
         var6 /= var10;
         var7 /= var10;
         var8 /= var11;
         var9 /= var11;
         float var12 = angleBetween(var6, var7, var8, var9);
         if (var12 < Math.toRadians(18.0)) {
            return null;
         } else {
            boolean var13 = nearestRoadJunction(var1.x, var1.y, var1.z, 4) != null;
            float var14 = Math.min(var10, var11);
            float var15 = var13 && var12 > Math.toRadians(70.0) ? 0.68F : 0.5F;
            float var16 = Math.min(var14 * var15, var13 ? 8.5F : 5.8F);
            if (var16 < 1.25F) {
               return null;
            } else {
               float var17 = var14 * (var13 ? 0.52F : 0.42F);
               float var18 = 0.0F;
               if (var5 != null) {
                  float var19 = var12 * 0.5F;
                  float var20 = Math.abs((float)Math.sin(var19));
                  float var21 = Math.max(0.24F, Math.abs((float)Math.cos(var19)));
                  var18 = var5.minimumTurnRadius * var20 / (var21 * var21);
               }

               float var39 = clamp(Math.max(var17, var18), 1.25F, var16);
               float[] var40 = var12 > Math.toRadians(70.0) ? new float[]{1.0F, 0.9F, 0.78F, 0.68F} : new float[]{1.0F, 0.88F, 0.76F};
               VehicleRoadPath.CornerCurve var41 = null;
               float var22 = Float.NEGATIVE_INFINITY;

               for (int var23 = 0; var23 < var40.length; var23++) {
                  float var24 = clamp(var39 * var40[var23], 1.25F, var39);
                  VehicleRoadPath.Waypoint var25 = new VehicleRoadPath.Waypoint(var1.x - var6 * var24, var1.y - var7 * var24, var1.z);
                  VehicleRoadPath.Waypoint var26 = new VehicleRoadPath.Waypoint(var1.x + var8 * var24, var1.y + var9 * var24, var1.z);
                  var25 = laneCenteredWaypoint(var25, var6, var7, var3, var4);
                  var26 = laneCenteredWaypoint(var26, var8, var9, var3, var4);
                  float var27 = var6 + var8;
                  float var28 = var7 + var9;
                  float var29 = length(var27, var28);
                  VehicleRoadPath.Waypoint var30 = !var13 && var29 > 0.001F ? laneCenteredWaypoint(var1, var27 / var29, var28 / var29, var3, var4) : var1;
                  VehicleRoadPath.CornerCurve var31 = new VehicleRoadPath.CornerCurve(var25, var30, var26);
                  float var32 = curveScore(var31, var3, var4, var1, var6, var7, var8, var9, var12, var24, var13, var5);
                  if (var32 > var22) {
                     var22 = var32;
                     var41 = var31;
                  }

                  if (!var13) {
                     VehicleRoadPath.CornerCurve var33 = new VehicleRoadPath.CornerCurve(var25, cornerControlPoint(var25, var30, var26, var12), var26);
                     float var34 = curveScore(var33, var3, var4, var1, var6, var7, var8, var9, var12, var24, false, var5);
                     if (var34 > var22) {
                        var22 = var34;
                        var41 = var33;
                     }
                  }
               }

               return var41 == null && var5 != null ? buildCornerCurve(var0, var1, var2, var3, var4, null) : var41;
            }
         }
      } else {
         return null;
      }
   }

   private static VehicleRoadPath.Waypoint laneCenteredWaypoint(
      VehicleRoadPath.Waypoint var0, float var1, float var2, VehicleRoadPath.RoadLookup var3, int var4
   ) {
      VehicleRoadModel.LaneSample var5 = VehicleRoadModel.sample(var0.x, var0.y, var0.z, var1, var2);
      return var5.valid && var3.isRouteRoadPoint(var5.centerX, var5.centerY, var5.z, var4)
         ? new VehicleRoadPath.Waypoint(var5.centerX, var5.centerY, var5.z)
         : var0;
   }

   private static float curveScore(
      VehicleRoadPath.CornerCurve var0,
      VehicleRoadPath.RoadLookup var1,
      int var2,
      VehicleRoadPath.Waypoint var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      boolean var10,
      VehicleAccess.VehicleGeometry var11
   ) {
      float var12 = 4.0F;
      float var13 = 0.0F;
      float var14 = var8 > Math.toRadians(70.0) ? 0.82F : 0.65F;
      float var15 = var11 != null ? Math.max(var14, var11.sweptHalfWidth) : var14;

      for (int var16 = 0; var16 <= 10; var16++) {
         float var17 = var16 / 10.0F;
         VehicleRoadPath.Waypoint var18 = bezier(var0.approach, var0.control, var0.exit, var17);
         int var19 = var1.roadSourceAt(var18.x, var18.y, var18.z);
         if (!isRouteRoadSource(var19, var2)) {
            return Float.NEGATIVE_INFINITY;
         }

         var13 += routeSourcePenalty(var19);
         int var20 = var1.roadClearanceAt(var18.x, var18.y, var18.z);
         if (var20 <= 0) {
            return Float.NEGATIVE_INFINITY;
         }

         var12 = Math.min(var12, (float)var20);
         float var21 = (1.0F - var17) * (var0.control.x - var0.approach.x) + var17 * (var0.exit.x - var0.control.x);
         float var22 = (1.0F - var17) * (var0.control.y - var0.approach.y) + var17 * (var0.exit.y - var0.control.y);
         float var23 = length(var21, var22);
         if (!(var23 < 0.001F)) {
            float var24 = -var22 / var23 * var15;
            float var25 = var21 / var23 * var15;
            int var26 = var1.roadSourceAt(var18.x + var24, var18.y + var25, var18.z);
            int var27 = var1.roadSourceAt(var18.x - var24, var18.y - var25, var18.z);
            if (!isRouteRoadSource(var26, var2) || !isRouteRoadSource(var27, var2)) {
               return Float.NEGATIVE_INFINITY;
            }

            var13 += (routeSourcePenalty(var26) + routeSourcePenalty(var27)) * 0.5F;
         }
      }

      VehicleRoadPath.Waypoint var28 = bezier(var0.approach, var0.control, var0.exit, 0.5F);
      float var29 = length(var28.x - var3.x, var28.y - var3.y);
      float var30 = directionError(var0.control.x - var0.approach.x, var0.control.y - var0.approach.y, var4, var5);
      float var31 = directionError(var0.exit.x - var0.control.x, var0.exit.y - var0.control.y, var6, var7);
      float var32 = var8 > Math.toRadians(70.0) ? 0.45F : 0.2F;
      return var12 * 12.0F - (var30 + var31) * 6.0F - var29 * var32 - var13 * 2.0F + var9 * (var10 ? 0.75F : 0.25F);
   }

   private static float directionError(float var0, float var1, float var2, float var3) {
      float var4 = length(var0, var1);
      return var4 < 0.001F ? (float) Math.PI : angleBetween(var0 / var4, var1 / var4, var2, var3);
   }

   private static VehicleRoadPath.Waypoint cornerControlPoint(
      VehicleRoadPath.Waypoint var0, VehicleRoadPath.Waypoint var1, VehicleRoadPath.Waypoint var2, float var3
   ) {
      float var4 = var1.x * 2.0F - (var0.x + var2.x) * 0.5F;
      float var5 = var1.y * 2.0F - (var0.y + var2.y) * 0.5F;
      float var6 = var3 > Math.toRadians(70.0) ? 0.78F : 0.55F;
      float var7 = var1.x + (var4 - var1.x) * var6;
      float var8 = var1.y + (var5 - var1.y) * var6;
      return new VehicleRoadPath.Waypoint(var7, var8, var1.z);
   }

   private static boolean curveIsRoadSafe(VehicleRoadPath.CornerCurve var0, VehicleRoadPath.RoadLookup var1) {
      for (int var2 = 0; var2 <= 10; var2++) {
         float var3 = var2 / 10.0F;
         VehicleRoadPath.Waypoint var4 = bezier(var0.approach, var0.control, var0.exit, var3);
         if (!var1.isRoadPoint(var4.x, var4.y, var4.z)) {
            return false;
         }

         if (var1.roadClearanceAt(var4.x, var4.y, var4.z) <= 0) {
            return false;
         }

         float var5 = (1.0F - var3) * (var0.control.x - var0.approach.x) + var3 * (var0.exit.x - var0.control.x);
         float var6 = (1.0F - var3) * (var0.control.y - var0.approach.y) + var3 * (var0.exit.y - var0.control.y);
         float var7 = length(var5, var6);
         if (!(var7 < 0.001F)) {
            float var8 = -var6 / var7 * 0.65F;
            float var9 = var5 / var7 * 0.65F;
            if (!var1.isRoadPoint(var4.x + var8, var4.y + var9, var4.z)) {
               return false;
            }

            if (!var1.isRoadPoint(var4.x - var8, var4.y - var9, var4.z)) {
               return false;
            }
         }
      }

      return true;
   }

   private static VehicleRoadPath.Waypoint bezier(VehicleRoadPath.Waypoint var0, VehicleRoadPath.Waypoint var1, VehicleRoadPath.Waypoint var2, float var3) {
      float var4 = 1.0F - var3;
      float var5 = var4 * var4 * var0.x + 2.0F * var4 * var3 * var1.x + var3 * var3 * var2.x;
      float var6 = var4 * var4 * var0.y + 2.0F * var4 * var3 * var1.y + var3 * var3 * var2.y;
      return new VehicleRoadPath.Waypoint(var5, var6, var0.z);
   }

   private static void addWaypoint(ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRoadPath.Waypoint var1) {
      if (var1 != null) {
         if (!var0.isEmpty()) {
            VehicleRoadPath.Waypoint var2 = (VehicleRoadPath.Waypoint)var0.get(var0.size() - 1);
            float var3 = var1.x - var2.x;
            float var4 = var1.y - var2.y;
            if (var3 * var3 + var4 * var4 < 0.20249999F) {
               return;
            }
         }

         var0.add(var1);
      }
   }

   private static float angleBetween(float var0, float var1, float var2, float var3) {
      return (float)Math.acos(clamp(var0 * var2 + var1 * var3, -1.0F, 1.0F));
   }

   private static float length(float var0, float var1) {
      return (float)Math.sqrt(var0 * var0 + var1 * var1);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static boolean isRoadLike(VehicleRoadPath.Tile var0) {
      return roadDebugSourceAt(var0.x, var0.y, var0.z) != 0;
   }

   private static boolean isTrustedRoadSource(int var0) {
      return var0 == 1 || var0 == 3 || var0 == 5 || var0 == 6 || var0 == 4;
   }

   private static boolean isLoadedSquareDriveable(IsoGridSquare var0) {
      try {
         return var0 != null && !var0.isSolid() && !var0.isSolidTrans() && var0.TreatAsSolidFloor() && var0.getRoom() == null;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isRoadLike(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return isLoadedSquareDriveable(var0)
               && (isNavZone(var0) || visualRoadSurface(var0) != 0)
               && roadDebugSourceAt(var0.getX(), var0.getY(), var0.getZ()) != 0;
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static boolean isNavZone(IsoGridSquare var0) {
      try {
         return var0 != null && "Nav".equals(var0.getZoneType());
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean hasVisualRoadCue(IsoGridSquare var0) {
      return visualRoadSurface(var0) != 0;
   }

   private static int visualRoadSurface(IsoGridSquare var0) {
      if (var0 == null) {
         return 0;
      } else {
         try {
            IsoObject var1 = var0.getFloor();
            int var2 = roadSurfaceForSprite(var1, true);
            if (var2 != 0) {
               return var2;
            }

            for (int var3 = 0; var3 < var0.getObjects().size(); var3++) {
               int var4 = roadSurfaceForSprite(var0.getObjects().get(var3), false);
               if (var4 != 0) {
                  return var4;
               }
            }
         } catch (Throwable var5) {
         }

         return 0;
      }
   }

   private static boolean hasMetaRoadAt(int var0, int var1, int var2) {
      try {
         IsoWorld var3 = IsoWorld.instance;
         IsoMetaGrid var4 = var3 != null ? var3.getMetaGrid() : null;
         if (var4 == null || !var4.isValidSquare(var0, var1)) {
            return false;
         }

         ArrayList var5 = var4.getZonesAt(var0, var1, var2);

         for (int var6 = 0; var6 < var5.size(); var6++) {
            Zone var7 = (Zone)var5.get(var6);
            if (var7 != null && "Nav".equals(var7.getType())) {
               return true;
            }
         }
      } catch (Throwable var8) {
      }

      return false;
   }

   private static boolean hasRoadSprite(IsoObject var0, boolean var1) {
      return roadSurfaceForSprite(var0, var1) != 0;
   }

   private static int roadSurfaceForSprite(IsoObject var0, boolean var1) {
      if (var0 == null) {
         return 0;
      } else {
         String var2 = null;

         try {
            var2 = var0.getSpriteName();
         } catch (Throwable var4) {
         }

         if (var2 == null) {
            return 0;
         } else {
            String var3 = var2.toLowerCase(Locale.ROOT);
            if (var3.contains("street_trafficlines") || var3.contains("parkingstall")) {
               return 1;
            } else if (var3.contains("blends_street") || var3.contains("floors_exterior_street")) {
               return 1;
            } else if (var3.contains("asphalt") || var3.contains("tarmac")) {
               return 1;
            } else if (var3.contains("gravel") || var3.contains("dirt") || var3.contains("mud") || var3.contains("trail") || var3.contains("footpath")) {
               return 2;
            } else if (!var1) {
               return 0;
            } else {
               return !var3.contains("road") && !var3.contains("street") && !var3.contains("parking") && !var3.contains("driveway") ? 0 : 3;
            }
         }
      }
   }

   private static boolean hasLoadedWoodsCue(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            IsoObject var1 = var0.getFloor();

            for (int var2 = 0; var2 < var0.getObjects().size(); var2++) {
               IsoObject var3 = var0.getObjects().get(var2);
               if (var3 != var1 && hasVegetationSprite(var3)) {
                  return true;
               }
            }
         } catch (Throwable var4) {
         }

         return false;
      }
   }

   private static boolean hasVegetationSprite(IsoObject var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = null;

         try {
            var1 = var0.getSpriteName();
         } catch (Throwable var3) {
         }

         if (var1 == null) {
            return false;
         } else {
            String var2 = var1.toLowerCase(Locale.ROOT);
            return var2.contains("vegetation")
               || var2.contains("tree")
               || var2.contains("bush")
               || var2.contains("forest")
               || var2.contains("foliage")
               || var2.contains("sapling");
         }
      }
   }

   private static boolean shouldTrustUnloadedNavAt(int var0, int var1, int var2) {
      boolean var3 = false;

      for (int var4 = -4; var4 <= 4; var4++) {
         for (int var5 = -4; var5 <= 4; var5++) {
            IsoGridSquare var6 = getSquare(var0 + var5, var1 + var4, var2);
            if (var6 != null) {
               var3 = true;
               if (isLoadedSquareDriveable(var6) && visualRoadSurface(var6) != 0) {
                  return true;
               }
            }
         }
      }

      return !var3;
   }

   private static IsoGridSquare getSquare(int var0, int var1, int var2) {
      try {
         IsoWorld var3 = IsoWorld.instance;
         IsoCell var4 = var3 != null ? var3.getCell() : null;
         return var4 != null ? var4.getGridSquare(var0, var1, var2) : null;
      } catch (Throwable var5) {
         return null;
      }
   }

   private static float heuristic(VehicleRoadPath.Tile var0, VehicleRoadPath.Tile var1) {
      int var2 = Math.abs(var0.x - var1.x);
      int var3 = Math.abs(var0.y - var1.y);
      int var4 = Math.min(var2, var3);
      int var5 = Math.max(var2, var3) - var4;
      return var5 + var4 * 1.4142135F;
   }

   private static int distanceSq(int var0, int var1, int var2, int var3) {
      int var4 = var0 - var2;
      int var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }

   private static final class CornerCurve {
      final VehicleRoadPath.Waypoint approach;
      final VehicleRoadPath.Waypoint control;
      final VehicleRoadPath.Waypoint exit;

      CornerCurve(VehicleRoadPath.Waypoint var1, VehicleRoadPath.Waypoint var2, VehicleRoadPath.Waypoint var3) {
         this.approach = var1;
         this.control = var2;
         this.exit = var3;
      }
   }

   private static final class JunctionSpot {
      final float x;
      final float y;
      final float z;
      final float width;

      JunctionSpot(float var1, float var2, float var3, float var4) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.width = var4;
      }
   }

   private static final class Node {
      final VehicleRoadPath.Tile tile;
      final VehicleRoadPath.Node parent;
      final float g;
      final float h;
      final float f;

      Node(VehicleRoadPath.Tile var1, VehicleRoadPath.Node var2, float var3, float var4, float var5) {
         this.tile = var1;
         this.parent = var2;
         this.g = var3;
         this.h = var4;
         this.f = var5;
      }
   }

   private static final class RoadLookup {
      private final HashMap<VehicleRoadPath.Tile, Boolean> roadCache = new HashMap<>();
      private final HashMap<VehicleRoadPath.Tile, Integer> sourceCache = new HashMap<>();
      private final HashMap<VehicleRoadPath.Tile, Integer> clearanceCache = new HashMap<>();

      boolean isRoadLike(VehicleRoadPath.Tile var1) {
         Boolean var2 = this.roadCache.get(var1);
         if (var2 != null) {
            return var2;
         } else {
            boolean var3 = this.roadSource(var1) != 0;
            this.roadCache.put(var1, var3);
            return var3;
         }
      }

      boolean isTrustedRoadLike(VehicleRoadPath.Tile var1) {
         return VehicleRoadPath.isTrustedRoadSource(this.roadSource(var1));
      }

      boolean isRoadPoint(float var1, float var2, float var3) {
         return this.isRoadLike(new VehicleRoadPath.Tile((int)Math.floor(var1), (int)Math.floor(var2), (int)Math.floor(var3)));
      }

      boolean isTrustedRoadPoint(float var1, float var2, float var3) {
         return this.isTrustedRoadLike(new VehicleRoadPath.Tile((int)Math.floor(var1), (int)Math.floor(var2), (int)Math.floor(var3)));
      }

      boolean isRouteRoadLike(VehicleRoadPath.Tile var1, int var2) {
         return VehicleRoadPath.isRouteRoadSource(this.roadSource(var1), var2);
      }

      boolean isRouteRoadPoint(float var1, float var2, float var3, int var4) {
         return this.isRouteRoadLike(new VehicleRoadPath.Tile((int)Math.floor(var1), (int)Math.floor(var2), (int)Math.floor(var3)), var4);
      }

      boolean isLoadedNavOnlyPoint(float var1, float var2, float var3) {
         return this.roadSourceAt(var1, var2, var3) == 2;
      }

      int roadSourceAt(float var1, float var2, float var3) {
         return this.roadSource(new VehicleRoadPath.Tile((int)Math.floor(var1), (int)Math.floor(var2), (int)Math.floor(var3)));
      }

      int roadSource(VehicleRoadPath.Tile var1) {
         Integer var2 = this.sourceCache.get(var1);
         if (var2 != null) {
            return var2;
         } else {
            int var3 = VehicleRoadPath.roadDebugSourceAt(var1.x, var1.y, var1.z);
            this.sourceCache.put(var1, var3);
            this.roadCache.put(var1, var3 != 0);
            return var3;
         }
      }

      int roadClearanceAt(float var1, float var2, float var3) {
         return this.roadClearance(new VehicleRoadPath.Tile((int)Math.floor(var1), (int)Math.floor(var2), (int)Math.floor(var3)));
      }

      int roadClearance(VehicleRoadPath.Tile var1) {
         Integer var2 = this.clearanceCache.get(var1);
         if (var2 != null) {
            return var2;
         } else if (!this.isRoadLike(var1)) {
            this.clearanceCache.put(var1, 0);
            return 0;
         } else {
            int var3 = 4;

            for (int var4 = 1; var4 <= 4; var4++) {
               if (!this.isRoadClearAtRadius(var1, var4)) {
                  var3 = var4 - 1;
                  break;
               }
            }

            this.clearanceCache.put(var1, var3);
            return var3;
         }
      }

      private boolean isRoadClearAtRadius(VehicleRoadPath.Tile var1, int var2) {
         for (int var3 = -var2; var3 <= var2; var3++) {
            int var4 = var2 - Math.abs(var3);
            if (!this.isRoadLike(new VehicleRoadPath.Tile(var1.x + var3, var1.y + var4, var1.z))) {
               return false;
            }

            if (var4 != 0 && !this.isRoadLike(new VehicleRoadPath.Tile(var1.x + var3, var1.y - var4, var1.z))) {
               return false;
            }
         }

         return true;
      }
   }

   static final class Route {
      final ArrayList<VehicleRoadPath.Waypoint> waypoints;
      final ArrayList<VehicleRoadPath.TurnEvent> turnEvents;
      final float[] cumulativeDistances;
      final float totalLength;
      final boolean snappedToRoad;
      final boolean reachesDestination;
      final String source;
      final float guidedPrefixLength;

      Route(ArrayList<VehicleRoadPath.Waypoint> var1, boolean var2, boolean var3) {
         this(var1, null, var2, var3, "npcfw");
      }

      Route(ArrayList<VehicleRoadPath.Waypoint> var1, ArrayList<VehicleRoadPath.TurnEvent> var2, boolean var3, boolean var4, String var5) {
         this(var1, var2, var3, var4, var5, 0.0F);
      }

      Route(ArrayList<VehicleRoadPath.Waypoint> var1, ArrayList<VehicleRoadPath.TurnEvent> var2, boolean var3, boolean var4, String var5, float var6) {
         this.waypoints = var1;
         this.turnEvents = var2 != null ? var2 : new ArrayList<>();
         this.cumulativeDistances = buildCumulativeDistances(var1);
         this.totalLength = this.cumulativeDistances.length > 0 ? this.cumulativeDistances[this.cumulativeDistances.length - 1] : 0.0F;
         this.snappedToRoad = var3;
         this.reachesDestination = var4;
         this.source = var5 != null ? var5 : "npcfw";
         this.guidedPrefixLength = Math.max(0.0F, Math.min(this.totalLength, var6));
      }

      static VehicleRoadPath.Route direct(float var0, float var1, float var2, boolean var3) {
         return direct(var0, var1, var2, var3, true);
      }

      static VehicleRoadPath.Route direct(float var0, float var1, float var2, boolean var3, boolean var4) {
         ArrayList var5 = new ArrayList();
         var5.add(new VehicleRoadPath.Waypoint(var0, var1, var2));
         return new VehicleRoadPath.Route(var5, var3, var4);
      }

      private static float[] buildCumulativeDistances(ArrayList<VehicleRoadPath.Waypoint> var0) {
         int var1 = var0 != null ? var0.size() : 0;
         float[] var2 = new float[Math.max(0, var1)];
         float var3 = 0.0F;

         for (int var4 = 1; var4 < var1; var4++) {
            VehicleRoadPath.Waypoint var5 = (VehicleRoadPath.Waypoint)var0.get(var4 - 1);
            VehicleRoadPath.Waypoint var6 = (VehicleRoadPath.Waypoint)var0.get(var4);
            float var7 = var6.x - var5.x;
            float var8 = var6.y - var5.y;
            var3 += (float)Math.sqrt(var7 * var7 + var8 * var8);
            var2[var4] = var3;
         }

         return var2;
      }

      boolean isEmpty() {
         return this.waypoints.isEmpty();
      }

      VehicleRoadPath.Waypoint get(int var1) {
         return this.waypoints.get(var1);
      }

      int size() {
         return this.waypoints.size();
      }

      float distanceAtSegment(int var1, float var2) {
         if (this.cumulativeDistances.length == 0) {
            return 0.0F;
         } else {
            int var3 = Math.max(0, Math.min(var1, this.cumulativeDistances.length - 1));
            float var4 = this.cumulativeDistances[var3];
            if (var3 >= this.cumulativeDistances.length - 1) {
               return var4;
            } else {
               float var5 = this.cumulativeDistances[var3 + 1];
               return var4 + (var5 - var4) * Math.max(0.0F, Math.min(1.0F, var2));
            }
         }
      }
   }

   private static final class SearchKey {
      final VehicleRoadPath.Tile tile;
      final int dx;
      final int dy;

      SearchKey(VehicleRoadPath.Tile var1, int var2, int var3) {
         this.tile = var1;
         this.dx = var2;
         this.dy = var3;
      }

      static VehicleRoadPath.SearchKey forNode(VehicleRoadPath.Node var0) {
         return var0 != null && var0.parent != null
            ? new VehicleRoadPath.SearchKey(var0.tile, var0.tile.x - var0.parent.tile.x, var0.tile.y - var0.parent.tile.y)
            : new VehicleRoadPath.SearchKey(var0 != null ? var0.tile : null, 0, 0);
      }

      @Override
      public boolean equals(Object var1) {
         if (this == var1) {
            return true;
         } else if (!(var1 instanceof VehicleRoadPath.SearchKey)) {
            return false;
         } else {
            VehicleRoadPath.SearchKey var2 = (VehicleRoadPath.SearchKey)var1;
            if (this.dx == var2.dx && this.dy == var2.dy) {
               return this.tile == null ? var2.tile == null : this.tile.equals(var2.tile);
            } else {
               return false;
            }
         }
      }

      @Override
      public int hashCode() {
         int var1 = this.tile != null ? this.tile.hashCode() : 0;
         var1 = 31 * var1 + this.dx;
         return 31 * var1 + this.dy;
      }
   }

   private static final class SearchResult {
      final ArrayList<VehicleRoadPath.Tile> tiles;
      final boolean reachesDestination;

      SearchResult(ArrayList<VehicleRoadPath.Tile> var1, boolean var2) {
         this.tiles = var1;
         this.reachesDestination = var2;
      }
   }

   private static final class SnapResult {
      final VehicleRoadPath.Tile tile;
      final float score;

      SnapResult(VehicleRoadPath.Tile var1, float var2) {
         this.tile = var1;
         this.score = var2;
      }
   }

   private static final class Tile {
      final int x;
      final int y;
      final int z;

      Tile(int var1, int var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }

      float centerX() {
         return this.x + 0.5F;
      }

      float centerY() {
         return this.y + 0.5F;
      }

      VehicleRoadPath.Waypoint toWaypoint() {
         return new VehicleRoadPath.Waypoint(this.centerX(), this.centerY(), this.z);
      }

      @Override
      public boolean equals(Object var1) {
         if (this == var1) {
            return true;
         } else if (!(var1 instanceof VehicleRoadPath.Tile)) {
            return false;
         } else {
            VehicleRoadPath.Tile var2 = (VehicleRoadPath.Tile)var1;
            return this.x == var2.x && this.y == var2.y && this.z == var2.z;
         }
      }

      @Override
      public int hashCode() {
         int var1 = this.x;
         var1 = 31 * var1 + this.y;
         return 31 * var1 + this.z;
      }
   }

   static final class TurnEvent {
      final float x;
      final float y;
      final float z;
      final float distance;
      final float angleRad;
      final float width;
      final String kind;

      TurnEvent(float var1, float var2, float var3, float var4, float var5, float var6, String var7) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.distance = var4;
         this.angleRad = var5;
         this.width = var6;
         this.kind = var7 != null ? var7 : "turn";
      }
   }

   static final class Waypoint {
      final float x;
      final float y;
      final float z;
      final float bodyX;
      final float bodyY;
      final float bodyHeading;

      Waypoint(float var1, float var2, float var3) {
         this(var1, var2, var3, Float.NaN, Float.NaN, Float.NaN);
      }

      Waypoint(float var1, float var2, float var3, float var4, float var5, float var6) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.bodyX = var4;
         this.bodyY = var5;
         this.bodyHeading = var6;
      }
   }
}
