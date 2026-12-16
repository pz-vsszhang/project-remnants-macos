package npcfw.vehicle;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class LaneGraphBuilder {
   private static final int[][] NEIGHBORS = new int[][]{{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};
   private static final float PATH_SIMPLIFY_TOLERANCE = 0.32F;
   private static final float GRID_OSCILLATION_MAX_DEVIATION = 1.05F;
   private static final float GRID_OSCILLATION_MIN_SPAN = 2.5F;
   private static final float GRID_OSCILLATION_MAX_STRETCH = 1.5F;
   private static final float GRID_OSCILLATION_MIN_HEADING_DOT = 0.84F;
   private static final float SWEEP_SAMPLE_SPACING = 0.25F;
   private static final float CENTER_SEARCH_RADIUS = 1.0F;
   private static final float CENTER_SEARCH_STEP = 0.125F;
   private static final float CENTER_PLATEAU_EPSILON = 0.04F;
   private static final float CENTER_MAX_SHIFT = 0.65F;
   private static final float CENTER_FILTER_RADIUS = 2.5F;
   private static final float CENTER_MAX_SHIFT_SLOPE = 0.12F;
   private static final float CENTER_VALIDATION_MARGIN = 0.18F;
   private static final float CENTER_BAND_LIMIT = 8.0F;
   private static final float CENTER_BAND_LONGITUDINAL_RADIUS = 1.25F;
   private static final float MIN_SEGMENT_LENGTH = 1.35F;
   private static final float NARROW_TWO_WAY_WIDTH = 3.4F;
   private static final float CONNECTOR_ANCHOR_DISTANCE = 5.8F;

   private LaneGraphBuilder() {
   }

   static LaneGraph build(RoadRaster var0) {
      RoadSkeleton.Result var1 = RoadSkeleton.extract(var0);
      if (var0 != null && var1.count() != 0) {
         int[][] var2 = new int[var1.height][var1.width];

         for (int[] var6 : var2) {
            Arrays.fill(var6, -1);
         }

         List var10 = clusterTopologyNodes(var0, var1, var2);
         addLoopBreakNodes(var0, var1, var2, var10);
         List var11 = traceSegments(var0, var1, var2, var10);
         if (var11.isEmpty()) {
            return LaneGraph.empty(var0, var1);
         } else {
            List var12 = freezeNodes(var10, var11);
            List var13 = freezeSegments(var11);
            List var7 = buildDirectionalLanes(var13);
            List var8 = buildJunctionConnectors(var0, var12, var7);
            float var9 = graphConfidence(var0, var1, var13, var8);
            return new LaneGraph(var0, var1, var12, var13, var7, var8, var9);
         }
      } else {
         return LaneGraph.empty(var0, var1);
      }
   }

   private static List<LaneGraphBuilder.MutableNode> clusterTopologyNodes(RoadRaster var0, RoadSkeleton.Result var1, int[][] var2) {
      ArrayList var3 = new ArrayList();
      boolean[][] var4 = new boolean[var1.height][var1.width];

      for (int var5 = 0; var5 < var1.height; var5++) {
         for (int var6 = 0; var6 < var1.width; var6++) {
            if (!var4[var5][var6] && isTopologyCell(var1, var6, var5)) {
               int var7 = var3.size();
               LaneGraphBuilder.MutableNode var8 = new LaneGraphBuilder.MutableNode(var7);
               ArrayDeque var9 = new ArrayDeque();
               var9.add(new LaneGraphBuilder.Cell(var6, var5));
               var4[var5][var6] = true;

               while (!var9.isEmpty()) {
                  LaneGraphBuilder.Cell var10 = (LaneGraphBuilder.Cell)var9.removeFirst();
                  var8.cells.add(var10);
                  var2[var10.y][var10.x] = var7;
                  var8.hasBranchCell = var8.hasBranchCell | var1.degree(var10.x, var10.y) >= 3;
                  var8.boundary = var8.boundary | nearBoundary(var10.x, var10.y, var1.width, var1.height);

                  for (int[] var14 : NEIGHBORS) {
                     int var15 = var10.x + var14[0];
                     int var16 = var10.y + var14[1];
                     if (inBounds(var15, var16, var1.width, var1.height) && !var4[var16][var15] && isTopologyCell(var1, var15, var16)) {
                        var4[var16][var15] = true;
                        var9.addLast(new LaneGraphBuilder.Cell(var15, var16));
                     }
                  }
               }

               positionNode(var0, var8);
               var3.add(var8);
            }
         }
      }

      return var3;
   }

   private static boolean isTopologyCell(RoadSkeleton.Result var0, int var1, int var2) {
      return var0.isSkeleton(var1, var2) && var0.degree(var1, var2) != 2;
   }

   private static void addLoopBreakNodes(RoadRaster var0, RoadSkeleton.Result var1, int[][] var2, List<LaneGraphBuilder.MutableNode> var3) {
      boolean[][] var4 = new boolean[var1.height][var1.width];

      for (int var5 = 0; var5 < var1.height; var5++) {
         for (int var6 = 0; var6 < var1.width; var6++) {
            if (!var4[var5][var6] && var1.isSkeleton(var6, var5) && var2[var5][var6] < 0) {
               ArrayList<LaneGraphBuilder.Cell> var7 = new ArrayList();
               ArrayDeque var8 = new ArrayDeque();
               var8.add(new LaneGraphBuilder.Cell(var6, var5));
               var4[var5][var6] = true;
               boolean var9 = false;

               while (!var8.isEmpty()) {
                  LaneGraphBuilder.Cell var10 = (LaneGraphBuilder.Cell)var8.removeFirst();
                  var7.add(var10);

                  for (int[] var14 : NEIGHBORS) {
                     int var15 = var10.x + var14[0];
                     int var16 = var10.y + var14[1];
                     if (inBounds(var15, var16, var1.width, var1.height) && var1.isSkeleton(var15, var16)) {
                        if (var2[var16][var15] >= 0) {
                           var9 = true;
                        }

                        if (!var4[var16][var15] && var2[var16][var15] < 0) {
                           var4[var16][var15] = true;
                           var8.addLast(new LaneGraphBuilder.Cell(var15, var16));
                        }
                     }
                  }
               }

               if (!var9 && var7.size() >= 6) {
                  LaneGraphBuilder.Cell var18 = (LaneGraphBuilder.Cell)var7.get(0);
                  LaneGraphBuilder.Cell var19 = var18;
                  float var20 = -1.0F;

                  for (LaneGraphBuilder.Cell var22 : var7) {
                     float var23 = var22.x - var18.x;
                     float var24 = var22.y - var18.y;
                     float var17 = var23 * var23 + var24 * var24;
                     if (var17 > var20) {
                        var20 = var17;
                        var19 = var22;
                     }
                  }

                  createArtificialNode(var0, var18, var2, var3);
                  createArtificialNode(var0, var19, var2, var3);
               }
            }
         }
      }
   }

   private static void createArtificialNode(RoadRaster var0, LaneGraphBuilder.Cell var1, int[][] var2, List<LaneGraphBuilder.MutableNode> var3) {
      LaneGraphBuilder.MutableNode var4 = new LaneGraphBuilder.MutableNode(var3.size());
      var4.cells.add(var1);
      var4.boundary = nearBoundary(var1.x, var1.y, var0.width, var0.height);
      positionNode(var0, var4);
      var2[var1.y][var1.x] = var4.id;
      var3.add(var4);
   }

   private static void positionNode(RoadRaster var0, LaneGraphBuilder.MutableNode var1) {
      var1.z = var0.z;
      float var2 = 0.0F;
      float var3 = 0.0F;
      float var4 = 0.0F;

      for (LaneGraphBuilder.Cell var6 : var1.cells) {
         float var7 = Math.max(0.5F, var0.edgeDistanceLocal(var6.x, var6.y));
         var3 += (var0.originX + var6.x + 0.5F) * var7;
         var4 += (var0.originY + var6.y + 0.5F) * var7;
         var2 += var7;
      }

      if (var2 > 0.0F) {
         var1.x = var3 / var2;
         var1.y = var4 / var2;
      }
   }

   private static List<LaneGraphBuilder.MutableSegment> traceSegments(
      RoadRaster var0, RoadSkeleton.Result var1, int[][] var2, List<LaneGraphBuilder.MutableNode> var3
   ) {
      ArrayList var4 = new ArrayList();
      HashSet var5 = new HashSet();

      for (LaneGraphBuilder.MutableNode var7 : var3) {
         for (LaneGraphBuilder.Cell var9 : var7.cells) {
            for (int[] var13 : NEIGHBORS) {
               int var14 = var9.x + var13[0];
               int var15 = var9.y + var13[1];
               if (var1.isSkeleton(var14, var15) && var2[var15][var14] != var7.id && !var5.contains(edgeKey(var9.x, var9.y, var14, var15, var1.width))) {
                  LaneGraphBuilder.MutableSegment var16 = traceOneSegment(var0, var1, var2, var7, var9, new LaneGraphBuilder.Cell(var14, var15), var5, var3);
                  if (var16 != null && var16.length >= 1.35F) {
                     var16.id = var4.size();
                     var4.add(var16);
                  }
               }
            }
         }
      }

      return var4;
   }

   private static LaneGraphBuilder.MutableSegment traceOneSegment(
      RoadRaster var0,
      RoadSkeleton.Result var1,
      int[][] var2,
      LaneGraphBuilder.MutableNode var3,
      LaneGraphBuilder.Cell var4,
      LaneGraphBuilder.Cell var5,
      Set<Long> var6,
      List<LaneGraphBuilder.MutableNode> var7
   ) {
      ArrayList<LaneGraphBuilder.Cell> var8 = new ArrayList();
      LaneGraphBuilder.Cell var9 = var4;
      LaneGraphBuilder.Cell var10 = var5;
      var8.add(var5);
      markEdge(var6, var4, var5, var1.width);
      int var11 = Math.max(16, var1.width * var1.height);
      int var12 = var2[var5.y][var5.x];

      while (var12 < 0 && var11-- > 0) {
         LaneGraphBuilder.Cell var13 = chooseNextCell(var1, var10, var9);
         if (var13 == null) {
            break;
         }

         markEdge(var6, var10, var13, var1.width);
         var9 = var10;
         var10 = var13;
         var8.add(var13);
         var12 = var2[var13.y][var13.x];
      }

      if (var12 >= 0 && var12 != var3.id && var12 < var7.size()) {
         LaneGraphBuilder.MutableNode var17 = (LaneGraphBuilder.MutableNode)var7.get(var12);
         ArrayList var14 = new ArrayList();
         var14.add(new LaneGraph.Point(var3.x, var3.y, var0.z));

         for (LaneGraphBuilder.Cell var16 : var8) {
            if (var2[var16.y][var16.x] < 0) {
               var14.add(worldPoint(var0, var16));
            }
         }

         var14.add(new LaneGraph.Point(var17.x, var17.y, var0.z));
         List var18 = recenterCenterline(var0, var14, var3.hasBranchCell, var17.hasBranchCell);
         List var19 = smoothCenterline(var0, var18);
         List var21 = simplify(var19, 0.32F);
         List var20 = roadContainsPath(var0, var21, 0.18F) ? var21 : var19;
         if (var20.size() < 2) {
            return null;
         } else {
            LaneGraphBuilder.MutableSegment var22 = new LaneGraphBuilder.MutableSegment();
            var22.startNodeId = var3.id;
            var22.endNodeId = var12;
            var22.centerline = var20;
            var22.length = pathLength(var20);
            var22.width = measureSegmentWidth(var0, var20);
            var22.maxCurvature = maxCurvature(var20);
            var22.confidence = segmentConfidence(var22);
            return var22;
         }
      } else {
         return null;
      }
   }

   private static LaneGraphBuilder.Cell chooseNextCell(RoadSkeleton.Result var0, LaneGraphBuilder.Cell var1, LaneGraphBuilder.Cell var2) {
      LaneGraphBuilder.Cell var3 = null;
      float var4 = -Float.MAX_VALUE;
      float var5 = var1.x - var2.x;
      float var6 = var1.y - var2.y;

      for (int[] var10 : NEIGHBORS) {
         int var11 = var1.x + var10[0];
         int var12 = var1.y + var10[1];
         if ((var11 != var2.x || var12 != var2.y) && var0.isSkeleton(var11, var12)) {
            float var13 = (float)Math.sqrt(var10[0] * var10[0] + var10[1] * var10[1]);
            float var14 = (var5 * var10[0] + var6 * var10[1]) / Math.max(0.001F, var13);
            if (var14 > var4) {
               var4 = var14;
               var3 = new LaneGraphBuilder.Cell(var11, var12);
            }
         }
      }

      return var3;
   }

   private static List<LaneGraph.Node> freezeNodes(List<LaneGraphBuilder.MutableNode> var0, List<LaneGraphBuilder.MutableSegment> var1) {
      ArrayList var2 = new ArrayList();

      for (int var3 = 0; var3 < var0.size(); var3++) {
         var2.add(new ArrayList());
      }

      for (LaneGraphBuilder.MutableSegment var4 : var1) {
         ((List)var2.get(var4.startNodeId)).add(var4.id);
         ((List)var2.get(var4.endNodeId)).add(var4.id);
      }

      ArrayList var9 = new ArrayList();

      for (LaneGraphBuilder.MutableNode var5 : var0) {
         List var6 = (List)var2.get(var5.id);
         boolean var7 = var5.hasBranchCell || var6.size() >= 3;
         var9.add(new LaneGraph.Node(var5.id, var5.x, var5.y, var5.z, var7, var5.boundary, var6));
      }

      return var9;
   }

   private static List<LaneGraph.RoadSegment> freezeSegments(List<LaneGraphBuilder.MutableSegment> var0) {
      ArrayList var1 = new ArrayList();

      for (LaneGraphBuilder.MutableSegment var3 : var0) {
         var1.add(new LaneGraph.RoadSegment(var3.id, var3.startNodeId, var3.endNodeId, var3.centerline, var3.width, var3.maxCurvature, var3.confidence));
      }

      return var1;
   }

   private static List<LaneGraph.Lane> buildDirectionalLanes(List<LaneGraph.RoadSegment> var0) {
      ArrayList var1 = new ArrayList();

      for (LaneGraph.RoadSegment var3 : var0) {
         boolean var4 = var3.width < 3.4F;
         float var5 = var4 ? var3.width : Math.max(1.5F, var3.width * 0.46F);
         float var6 = recommendedSpeed(var3.width, var3.maxCurvature);
         ArrayList var7 = new ArrayList<>(var3.centerline);
         var1.add(new LaneGraph.Lane(var1.size(), var3.id, var3.startNodeId, var3.endNodeId, var7, var5, var6, var4, true));
         ArrayList var8 = new ArrayList<>(var3.centerline);
         Collections.reverse(var8);
         var1.add(new LaneGraph.Lane(var1.size(), var3.id, var3.endNodeId, var3.startNodeId, var8, var5, var6, var4, false));
      }

      return var1;
   }

   private static List<LaneGraph.Connector> buildJunctionConnectors(RoadRaster var0, List<LaneGraph.Node> var1, List<LaneGraph.Lane> var2) {
      ArrayList var3 = new ArrayList();

      for (LaneGraph.Node var5 : var1) {
         if (var5.junction) {
            ArrayList<LaneGraph.Lane> var6 = new ArrayList();
            ArrayList<LaneGraph.Lane> var7 = new ArrayList();

            for (LaneGraph.Lane var9 : var2) {
               if (var9.endNodeId == var5.id) {
                  var6.add(var9);
               }

               if (var9.startNodeId == var5.id) {
                  var7.add(var9);
               }
            }

            for (LaneGraph.Lane var14 : var6) {
               for (LaneGraph.Lane var11 : var7) {
                  if (var14.segmentId != var11.segmentId) {
                     LaneGraph.Connector var12 = createConnector(var3.size(), var0, var5, var14, var11);
                     if (var12 != null) {
                        var3.add(var12);
                     }
                  }
               }
            }
         }
      }

      return var3;
   }

   private static LaneGraph.Connector createConnector(int var0, RoadRaster var1, LaneGraph.Node var2, LaneGraph.Lane var3, LaneGraph.Lane var4) {
      if (var3.points.size() >= 2 && var4.points.size() >= 2) {
         LaneGraph.Point var5 = pointFromEnd(var3.points, 5.8F);
         LaneGraph.Point var6 = pointFromEnd(var3.points, 6.8F);
         LaneGraph.Point var7 = pointFromStart(var4.points, 5.8F);
         LaneGraph.Point var8 = pointFromStart(var4.points, 6.8F);
         float[] var9 = normalized(var5.x - var6.x, var5.y - var6.y);
         float[] var10 = normalized(var8.x - var7.x, var8.y - var7.y);
         if (!(lengthSquared(var9[0], var9[1]) < 0.5F) && !(lengthSquared(var10[0], var10[1]) < 0.5F)) {
            float var11 = clamp(var9[0] * var10[0] + var9[1] * var10[1], -1.0F, 1.0F);
            float var12 = (float)Math.acos(var11);
            float var13 = distance(var5, var7);
            float var14 = connectorControlLength(var13, var12);
            LaneGraph.Point var15 = new LaneGraph.Point(var5.x + var9[0] * var14, var5.y + var9[1] * var14, var5.z);
            LaneGraph.Point var16 = new LaneGraph.Point(var7.x - var10[0] * var14, var7.y - var10[1] * var14, var7.z);
            List var17 = cubicBezier(var5, var15, var16, var7, 14);
            boolean var18 = validateConnector(var1, var17);
            float var19 = var9[0] * var10[1] - var9[1] * var10[0];
            String var20 = var11 > 0.72F ? "straight" : (var19 > 0.0F ? "right" : "left");
            return new LaneGraph.Connector(var0, var2.id, var3.id, var4.id, var20, var17, var18, maxCurvature(var17));
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   static float connectorControlLength(float var0, float var1) {
      float var2 = Math.max(0.0F, var0);
      if (var2 < 0.001F) {
         return 0.0F;
      } else {
         float var3 = clamp(Math.abs(var1), 0.0F, (float) Math.PI);
         float var4 = (float)Math.cos(var3 * 0.25F);
         float var5 = Math.max(0.2F, 3.0F * var4 * var4);
         float var6 = var2 / var5;
         return clamp(var6, var2 * 0.3F, var2 * 0.68F);
      }
   }

   private static List<LaneGraph.Point> cubicBezier(LaneGraph.Point var0, LaneGraph.Point var1, LaneGraph.Point var2, LaneGraph.Point var3, int var4) {
      ArrayList var5 = new ArrayList();

      for (int var6 = 0; var6 <= var4; var6++) {
         float var7 = (float)var6 / var4;
         float var8 = 1.0F - var7;
         float var9 = var8 * var8 * var8;
         float var10 = 3.0F * var8 * var8 * var7;
         float var11 = 3.0F * var8 * var7 * var7;
         float var12 = var7 * var7 * var7;
         var5.add(
            new LaneGraph.Point(
               var9 * var0.x + var10 * var1.x + var11 * var2.x + var12 * var3.x, var9 * var0.y + var10 * var1.y + var11 * var2.y + var12 * var3.y, var0.z
            )
         );
      }

      return var5;
   }

   private static boolean validateConnector(RoadRaster var0, List<LaneGraph.Point> var1) {
      for (int var2 = 0; var2 < var1.size(); var2++) {
         LaneGraph.Point var3 = (LaneGraph.Point)var1.get(var2);
         if (!var0.isRoadWorld(var3.x, var3.y)) {
            return false;
         }

         if (var2 != 0 && var2 != var1.size() - 1) {
            LaneGraph.Point var4 = (LaneGraph.Point)var1.get(var2 - 1);
            LaneGraph.Point var5 = (LaneGraph.Point)var1.get(var2 + 1);
            float[] var6 = normalized(var5.x - var4.x, var5.y - var4.y);
            float var7 = -var6[1] * 0.55F;
            float var8 = var6[0] * 0.55F;
            if (!var0.isRoadWorld(var3.x + var7, var3.y + var8) || !var0.isRoadWorld(var3.x - var7, var3.y - var8)) {
               return false;
            }
         }
      }

      return true;
   }

   private static float measureSegmentWidth(RoadRaster var0, List<LaneGraph.Point> var1) {
      if (var1.size() < 2) {
         return 0.0F;
      } else {
         ArrayList var2 = new ArrayList();
         float var3 = pathLength(var1);
         float var4 = Math.min(5.0F, var3 * 0.28F);
         float var5 = Math.max(0.0F, var3 - var4 * 2.0F);
         int var6 = var5 > 1.0F ? 9 : 1;

         for (int var7 = 0; var7 < var6; var7++) {
            float var8 = var6 == 1 ? var3 * 0.5F : var4 + var5 * var7 / (var6 - 1.0F);
            LaneGraph.Point var9 = pointAlong(var1, var8);
            LaneGraph.Point var10 = pointAlong(var1, var8 - 0.85F);
            LaneGraph.Point var11 = pointAlong(var1, var8 + 0.85F);
            float[] var12 = normalized(var11.x - var10.x, var11.y - var10.y);
            if (!(lengthSquared(var12[0], var12[1]) < 0.5F)) {
               float var13 = -var12[1];
               float var14 = var12[0];
               float var15 = rayToRoadEdge(var0, var9, var13, var14);
               float var16 = rayToRoadEdge(var0, var9, -var13, -var14);
               var2.add(var15 + var16 + 0.5F);
            }
         }

         if (var2.isEmpty()) {
            return 0.0F;
         } else {
            Collections.sort(var2);
            return (Float)var2.get(Math.min(var2.size() - 1, var2.size() / 3));
         }
      }
   }

   private static float rayToRoadEdge(RoadRaster var0, LaneGraph.Point var1, float var2, float var3) {
      float var4 = 0.0F;

      for (float var5 = 0.25F; var5 <= 8.0F && var0.isRoadWorld(var1.x + var2 * var5, var1.y + var3 * var5); var5 += 0.25F) {
         var4 = var5;
      }

      return var4;
   }

   private static float recommendedSpeed(float var0, float var1) {
      float var2 = var1 > 0.002F ? (float)Math.sqrt(8.0F / var1) * 3.6F : 72.0F;
      float var3 = var0 < 3.4F ? 28.0F : (var0 < 5.0F ? 45.0F : 68.0F);
      return clamp(Math.min(var2, var3), 15.0F, 72.0F);
   }

   private static float segmentConfidence(LaneGraphBuilder.MutableSegment var0) {
      float var1 = clamp(var0.length / 8.0F, 0.25F, 1.0F);
      float var2 = clamp(var0.width / 4.0F, 0.25F, 1.0F);
      float var3 = clamp(1.0F - var0.maxCurvature * 1.5F, 0.25F, 1.0F);
      return 0.35F * var1 + 0.45F * var2 + 0.2F * var3;
   }

   private static float graphConfidence(RoadRaster var0, RoadSkeleton.Result var1, List<LaneGraph.RoadSegment> var2, List<LaneGraph.Connector> var3) {
      if (var2.isEmpty()) {
         return 0.0F;
      } else {
         float var4 = 0.0F;

         for (LaneGraph.RoadSegment var6 : var2) {
            var4 += var6.confidence;
         }

         float var9 = var4 / var2.size();
         int var10 = 0;

         for (LaneGraph.Connector var8 : var3) {
            if (var8.valid) {
               var10++;
            }
         }

         float var11 = var3.isEmpty() ? 1.0F : (float)var10 / var3.size();
         float var12 = var0.roadCount() > 0 ? clamp(var1.count() * 4.0F / var0.roadCount(), 0.25F, 1.0F) : 0.0F;
         return 0.58F * var9 + 0.27F * var11 + 0.15F * var12;
      }
   }

   static List<LaneGraph.Point> smoothCenterline(RoadRaster var0, List<LaneGraph.Point> var1) {
      if (var0 != null && var1 != null && var1.size() > 2) {
         ArrayList var2 = new ArrayList();
         int var3 = 0;
         var2.add((LaneGraph.Point)var1.get(var3));

         while (var3 < var1.size() - 1) {
            int var4 = var3 + 1;

            for (int var5 = var1.size() - 1; var5 >= var3 + 2; var5--) {
               if (canReplaceGridOscillation(var0, var1, var3, var5)) {
                  var4 = var5;
                  break;
               }
            }

            var2.add((LaneGraph.Point)var1.get(var4));
            var3 = var4;
         }

         return var2;
      } else {
         return (List<LaneGraph.Point>)(var1 == null ? Collections.emptyList() : new ArrayList<>(var1));
      }
   }

   static List<LaneGraph.Point> recenterCenterline(RoadRaster var0, List<LaneGraph.Point> var1) {
      return recenterCenterline(var0, var1, false, false);
   }

   private static List<LaneGraph.Point> recenterCenterline(RoadRaster var0, List<LaneGraph.Point> var1, boolean var2, boolean var3) {
      if (var0 != null && var1 != null && var1.size() >= 2) {
         int var4 = var1.size();
         float[] var5 = cumulativeDistances(var1);
         LaneGraphBuilder.CrossSection[] var6 = new LaneGraphBuilder.CrossSection[var4];
         ArrayList var7 = new ArrayList();

         for (int var8 = 0; var8 < var4; var8++) {
            var6[var8] = crossSection(var0, var1, var5, var8);
            if (var6[var8].sourceTrusted && var6[var8].width > 0.0F) {
               var7.add(var6[var8].width);
            }
         }

         if (var7.isEmpty()) {
            return new ArrayList<>(var1);
         } else {
            Collections.sort(var7);
            float var18 = (Float)var7.get(Math.min(var7.size() - 1, var7.size() / 3));
            float var9 = var18 + Math.max(1.0F, var18 * 0.22F);
            float var10 = var18 * 0.7F;
            boolean[] var11 = new boolean[var4];
            float[] var12 = new float[var4];
            int var13 = 0;

            for (int var14 = 0; var14 < var4; var14++) {
               LaneGraphBuilder.CrossSection var15 = var6[var14];
               boolean var16 = var2 && var5[var14] <= 2.5F || var3 && var5[var4 - 1] - var5[var14] <= 2.5F;
               var11[var14] = var15.sourceTrusted && Float.isFinite(var15.shift) && var15.width >= var10 && var15.width <= var9 && !var16;
               if (var11[var14]) {
                  var12[var14] = var15.shift;
                  var13++;
               }
            }

            if (var13 == 0) {
               return new ArrayList<>(var1);
            } else {
               fillRejectedShifts(var12, var11, var5);
               var12 = medianFiltered(var12, var5, 2.5F);
               var12 = smoothShifts(var12, var5, 2.5F);
               alignJunctionAnchors(var1, var6, var12, var5, var2, var3);
               limitShiftSlope(var12, var5, 0.12F);
               ArrayList var21 = new ArrayList(var4);

               for (int var22 = 0; var22 < var4; var22++) {
                  LaneGraph.Point var24 = (LaneGraph.Point)var1.get(var22);
                  LaneGraphBuilder.CrossSection var17 = var6[var22];
                  var21.add(new LaneGraph.Point(var24.x + var17.normalX * var12[var22], var24.y + var17.normalY * var12[var22], var24.z));
               }

               if (roadContainsPath(var0, var21, 0.18F)) {
                  return var21;
               } else {
                  List var23 = shiftedPath(var1, var6, var12, 0.5F);
                  return (List<LaneGraph.Point>)(roadContainsPath(var0, var23, 0.18F) ? var23 : new ArrayList<>(var1));
               }
            }
         }
      } else {
         return (List<LaneGraph.Point>)(var1 == null ? Collections.emptyList() : new ArrayList<>(var1));
      }
   }

   private static void alignJunctionAnchors(
      List<LaneGraph.Point> var0, LaneGraphBuilder.CrossSection[] var1, float[] var2, float[] var3, boolean var4, boolean var5
   ) {
      if (var4) {
         int var6 = 0;

         while (var6 + 1 < var0.size() && var3[var6] < 2.5F) {
            var6++;
         }

         alignJunctionAnchor(var0, var1, var2, 0, var6, var6);
      }

      if (var5) {
         int var8 = var0.size() - 1;
         float var7 = var3[var3.length - 1];

         while (var8 > 0 && var7 - var3[var8] < 2.5F) {
            var8--;
         }

         alignJunctionAnchor(var0, var1, var2, var8 + 1, var0.size() - 1, var8);
      }
   }

   private static void alignJunctionAnchor(List<LaneGraph.Point> var0, LaneGraphBuilder.CrossSection[] var1, float[] var2, int var3, int var4, int var5) {
      if (var5 >= 0 && var5 < var0.size() && var3 <= var4) {
         LaneGraph.Point var6 = (LaneGraph.Point)var0.get(var5);
         LaneGraphBuilder.CrossSection var7 = var1[var5];
         float var8 = var6.x + var7.normalX * var2[var5];
         float var9 = var6.y + var7.normalY * var2[var5];

         for (int var10 = Math.max(0, var3); var10 <= var4 && var10 < var0.size(); var10++) {
            LaneGraphBuilder.CrossSection var11 = var1[var10];
            float var12 = var11.normalX * var7.normalX + var11.normalY * var7.normalY;
            if (!(Math.abs(var12) < 0.35F)) {
               LaneGraph.Point var13 = (LaneGraph.Point)var0.get(var10);
               float var14 = (var13.x - var8) * var7.normalX + (var13.y - var9) * var7.normalY;
               var2[var10] = clamp(-var14 / var12, -0.65F, 0.65F);
            }
         }
      }
   }

   private static LaneGraphBuilder.CrossSection crossSection(RoadRaster var0, List<LaneGraph.Point> var1, float[] var2, int var3) {
      float var4 = var2[var3];
      LaneGraph.Point var5 = pointAlong(var1, var2, var4 - 1.5F);
      LaneGraph.Point var6 = pointAlong(var1, var2, var4 + 1.5F);
      float[] var7 = normalized(var6.x - var5.x, var6.y - var5.y);
      if (lengthSquared(var7[0], var7[1]) < 0.5F) {
         return LaneGraphBuilder.CrossSection.invalid();
      } else {
         float var8 = -var7[1];
         float var9 = var7[0];
         LaneGraph.Point var10 = (LaneGraph.Point)var1.get(var3);
         LaneGraphBuilder.RoadBand var11 = roadBand(var0, var10, var8, var9);
         float var12 = var11.valid ? var11.shift : ridgeShift(var0, var10, var8, var9);
         float var13 = var11.valid ? var11.width : rayToRoadBoundary(var0, var10, var8, var9) + rayToRoadBoundary(var0, var10, -var8, -var9);
         int var14 = (int)Math.floor(var10.x) - var0.originX;
         int var15 = (int)Math.floor(var10.y) - var0.originY;
         return new LaneGraphBuilder.CrossSection(var8, var9, var12, var13, visualBackedSource(var0.sourceLocal(var14, var15)));
      }
   }

   private static LaneGraphBuilder.RoadBand roadBand(RoadRaster var0, LaneGraph.Point var1, float var2, float var3) {
      int var4 = (int)Math.ceil(8.0) + 2;
      int var5 = (int)Math.floor(var1.x) - var0.originX;
      int var6 = (int)Math.floor(var1.y) - var0.originY;
      ArrayList<float[]> var7 = new ArrayList();
      ArrayList<float[]> var8 = new ArrayList();

      for (int var9 = var6 - var4; var9 <= var6 + var4; var9++) {
         for (int var10 = var5 - var4; var10 <= var5 + var4; var10++) {
            if (var0.isRoadLocal(var10, var9)) {
               float var11 = var0.originX + var10 + 0.5F - var1.x;
               float var12 = var0.originY + var9 + 0.5F - var1.y;
               float var13 = var11 * var2 + var12 * var3;
               float var14 = var11 * var3 - var12 * var2;
               if (Math.abs(var14) <= 1.25F) {
                  var8.add(new float[]{var13, var14});
               }

               float[] var15 = lineTileInterval(var1.x, var1.y, var2, var3, var0.originX + var10, var0.originY + var9, 8.0F);
               if (var15 != null) {
                  var7.add(var15);
               }
            }
         }
      }

      if (var7.isEmpty()) {
         return LaneGraphBuilder.RoadBand.invalid();
      } else {
         var7.sort((var0x, var1x) -> Float.compare(var0x[0], var1x[0]));
         float var19 = ((float[])var7.get(0))[0];
         float var20 = ((float[])var7.get(0))[1];

         for (int var21 = 1; var21 <= var7.size(); var21++) {
            if (var21 < var7.size() && ((float[])var7.get(var21))[0] <= var20 + 0.001F) {
               var20 = Math.max(var20, ((float[])var7.get(var21))[1]);
            } else {
               if (var19 <= 0.001F && var20 >= -0.001F) {
                  float var22 = var19 - 0.02F;
                  float var23 = var20 + 0.02F;
                  if (!(var19 <= -7.99F)
                     && !(var20 >= 7.99F)
                     && var0.containsWorld(var1.x + var2 * var22, var1.y + var3 * var22)
                     && var0.containsWorld(var1.x + var2 * var23, var1.y + var3 * var23)) {
                     float var24 = 0.5F * (Math.abs(var2) + Math.abs(var3));
                     float var25 = Float.POSITIVE_INFINITY;
                     float var16 = Float.NEGATIVE_INFINITY;

                     for (float[] var18 : var8) {
                        if (!(var18[0] < var19 - var24 - 0.01F) && !(var18[0] > var20 + var24 + 0.01F)) {
                           var25 = Math.min(var25, var18[0]);
                           var16 = Math.max(var16, var18[0]);
                        }
                     }

                     if (Float.isFinite(var25) && Float.isFinite(var16)) {
                        return new LaneGraphBuilder.RoadBand(clamp((var25 + var16) * 0.5F, -0.65F, 0.65F), var16 - var25 + var24 * 2.0F, true);
                     }

                     return new LaneGraphBuilder.RoadBand(clamp((var19 + var20) * 0.5F, -0.65F, 0.65F), var20 - var19, true);
                  }

                  return LaneGraphBuilder.RoadBand.invalid();
               }

               if (var21 >= var7.size()) {
                  break;
               }

               var19 = ((float[])var7.get(var21))[0];
               var20 = ((float[])var7.get(var21))[1];
            }
         }

         return LaneGraphBuilder.RoadBand.invalid();
      }
   }

   private static float[] lineTileInterval(float var0, float var1, float var2, float var3, int var4, int var5, float var6) {
      float var7 = -var6;
      float var8 = var6;
      if (Math.abs(var2) < 1.0E-4F) {
         if (var0 < var4 || var0 > var4 + 1.0F) {
            return null;
         }
      } else {
         float var9 = (var4 - var0) / var2;
         float var10 = (var4 + 1.0F - var0) / var2;
         var7 = Math.max(var7, Math.min(var9, var10));
         var8 = Math.min(var6, Math.max(var9, var10));
      }

      if (Math.abs(var3) < 1.0E-4F) {
         if (var1 < var5 || var1 > var5 + 1.0F) {
            return null;
         }
      } else {
         float var11 = (var5 - var1) / var3;
         float var12 = (var5 + 1.0F - var1) / var3;
         var7 = Math.max(var7, Math.min(var11, var12));
         var8 = Math.min(var8, Math.max(var11, var12));
      }

      return var8 + 1.0E-4F >= var7 ? new float[]{var7, var8} : null;
   }

   private static float ridgeShift(RoadRaster var0, LaneGraph.Point var1, float var2, float var3) {
      int var4 = Math.round(16.0F) + 1;
      float[] var5 = new float[var4];
      float var6 = -Float.MAX_VALUE;

      for (int var7 = 0; var7 < var4; var7++) {
         float var8 = -1.0F + var7 * 0.125F;
         var5[var7] = sampleEdgeDistance(var0, var1.x + var2 * var8, var1.y + var3 * var8);
         if (Float.isFinite(var5[var7])) {
            var6 = Math.max(var6, var5[var7]);
         }
      }

      if (Float.isFinite(var6) && !(var6 <= 0.0F)) {
         int var13 = -1;
         int var14 = -1;
         float var9 = Float.MAX_VALUE;
         int var10 = 0;

         while (var10 < var4) {
            if (Float.isFinite(var5[var10]) && !(var5[var10] + 0.04F < var6)) {
               int var11 = var10;

               while (var11 + 1 < var4 && Float.isFinite(var5[var11 + 1]) && var5[var11 + 1] + 0.04F >= var6) {
                  var11++;
               }

               float var12 = (-1.0F + var10 * 0.125F - 1.0F + var11 * 0.125F) * 0.5F;
               if (Math.abs(var12) < var9) {
                  var9 = Math.abs(var12);
                  var13 = var10;
                  var14 = var11;
               }

               var10 = var11 + 1;
            } else {
               var10++;
            }
         }

         if (var13 < 0) {
            return Float.NaN;
         } else {
            float var15 = (-1.0F + var13 * 0.125F - 1.0F + var14 * 0.125F) * 0.5F;
            return clamp(var15, -0.65F, 0.65F);
         }
      } else {
         return Float.NaN;
      }
   }

   private static float sampleEdgeDistance(RoadRaster var0, float var1, float var2) {
      float var3 = var1 - var0.originX - 0.5F;
      float var4 = var2 - var0.originY - 0.5F;
      int var5 = (int)Math.floor(var3);
      int var6 = (int)Math.floor(var4);
      int var7 = var5 + 1;
      int var8 = var6 + 1;
      if (inBounds(var5, var6, var0.width, var0.height)
         && inBounds(var7, var8, var0.width, var0.height)
         && var0.isRoadLocal(var5, var6)
         && var0.isRoadLocal(var7, var6)
         && var0.isRoadLocal(var5, var8)
         && var0.isRoadLocal(var7, var8)) {
         float var9 = var3 - var5;
         float var10 = var4 - var6;
         float var11 = lerp(var0.edgeDistanceLocal(var5, var6), var0.edgeDistanceLocal(var7, var6), var9);
         float var12 = lerp(var0.edgeDistanceLocal(var5, var8), var0.edgeDistanceLocal(var7, var8), var9);
         return lerp(var11, var12, var10);
      } else {
         return Float.NaN;
      }
   }

   private static float rayToRoadBoundary(RoadRaster var0, LaneGraph.Point var1, float var2, float var3) {
      if (!var0.isRoadWorld(var1.x, var1.y)) {
         return 0.0F;
      } else {
         float var4 = 0.0F;
         float var5 = 8.0F;

         for (float var6 = 0.125F; var6 <= 8.0F; var6 += 0.125F) {
            if (!var0.isRoadWorld(var1.x + var2 * var6, var1.y + var3 * var6)) {
               var5 = var6;
               break;
            }

            var4 = var6;
         }

         for (int var8 = 0; var8 < 5 && var5 > var4; var8++) {
            float var7 = (var4 + var5) * 0.5F;
            if (var0.isRoadWorld(var1.x + var2 * var7, var1.y + var3 * var7)) {
               var4 = var7;
            } else {
               var5 = var7;
            }
         }

         return (var4 + var5) * 0.5F;
      }
   }

   private static void fillRejectedShifts(float[] var0, boolean[] var1, float[] var2) {
      int var3 = -1;
      int var4 = 0;

      for (int var5 = 0; var5 < var0.length; var5++) {
         if (var1[var5]) {
            var3 = var5;
         } else {
            if (var4 <= var5) {
               var4 = var5 + 1;

               while (var4 < var0.length && !var1[var4]) {
                  var4++;
               }
            }

            if (var3 < 0 && var4 >= var0.length) {
               var0[var5] = 0.0F;
            } else if (var3 < 0) {
               var0[var5] = var0[var4];
            } else if (var4 >= var0.length) {
               var0[var5] = var0[var3];
            } else {
               float var6 = var2[var4] - var2[var3];
               float var7 = var6 > 0.001F ? (var2[var5] - var2[var3]) / var6 : 0.5F;
               var0[var5] = lerp(var0[var3], var0[var4], var7);
            }
         }
      }
   }

   private static float[] medianFiltered(float[] var0, float[] var1, float var2) {
      float[] var3 = new float[var0.length];

      for (int var4 = 0; var4 < var0.length; var4++) {
         ArrayList var5 = new ArrayList();
         int var6 = var4;
         int var7 = var4;

         while (var6 > 0 && var1[var4] - var1[var6 - 1] <= var2) {
            var6--;
         }

         while (var7 + 1 < var0.length && var1[var7 + 1] - var1[var4] <= var2) {
            var7++;
         }

         for (int var8 = var6; var8 <= var7; var8++) {
            var5.add(var0[var8]);
         }

         Collections.sort(var5);
         var3[var4] = (Float)var5.get(var5.size() / 2);
      }

      return var3;
   }

   private static float[] smoothShifts(float[] var0, float[] var1, float var2) {
      float[] var3 = new float[var0.length];

      for (int var4 = 0; var4 < var0.length; var4++) {
         float var5 = 0.0F;
         float var6 = 0.0F;
         int var7 = var4;
         int var8 = var4;

         while (var7 > 0 && var1[var4] - var1[var7 - 1] <= var2) {
            var7--;
         }

         while (var8 + 1 < var0.length && var1[var8 + 1] - var1[var4] <= var2) {
            var8++;
         }

         for (int var9 = var7; var9 <= var8; var9++) {
            float var10 = Math.abs(var1[var9] - var1[var4]);
            float var11 = 1.0F - var10 / Math.max(0.001F, var2);
            var5 += var0[var9] * var11;
            var6 += var11;
         }

         var3[var4] = var6 > 0.0F ? var5 / var6 : var0[var4];
      }

      return var3;
   }

   private static void limitShiftSlope(float[] var0, float[] var1, float var2) {
      for (int var3 = 1; var3 < var0.length; var3++) {
         float var4 = Math.max(0.0F, var1[var3] - var1[var3 - 1]) * var2;
         var0[var3] = clamp(var0[var3], var0[var3 - 1] - var4, var0[var3 - 1] + var4);
      }

      for (int var5 = var0.length - 2; var5 >= 0; var5--) {
         float var6 = Math.max(0.0F, var1[var5 + 1] - var1[var5]) * var2;
         var0[var5] = clamp(var0[var5], var0[var5 + 1] - var6, var0[var5 + 1] + var6);
      }
   }

   private static List<LaneGraph.Point> shiftedPath(List<LaneGraph.Point> var0, LaneGraphBuilder.CrossSection[] var1, float[] var2, float var3) {
      ArrayList var4 = new ArrayList(var0.size());

      for (int var5 = 0; var5 < var0.size(); var5++) {
         LaneGraph.Point var6 = (LaneGraph.Point)var0.get(var5);
         var4.add(new LaneGraph.Point(var6.x + var1[var5].normalX * var2[var5] * var3, var6.y + var1[var5].normalY * var2[var5] * var3, var6.z));
      }

      return var4;
   }

   private static boolean roadContainsPath(RoadRaster var0, List<LaneGraph.Point> var1, float var2) {
      if (var0 != null && var1 != null && var1.size() >= 2) {
         for (int var3 = 1; var3 < var1.size(); var3++) {
            if (!roadContainsSweptSegment(var0, (LaneGraph.Point)var1.get(var3 - 1), (LaneGraph.Point)var1.get(var3), var2)) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static float[] cumulativeDistances(List<LaneGraph.Point> var0) {
      float[] var1 = new float[var0.size()];

      for (int var2 = 1; var2 < var0.size(); var2++) {
         var1[var2] = var1[var2 - 1] + distance((LaneGraph.Point)var0.get(var2 - 1), (LaneGraph.Point)var0.get(var2));
      }

      return var1;
   }

   private static LaneGraph.Point pointAlong(List<LaneGraph.Point> var0, float[] var1, float var2) {
      float var3 = clamp(var2, 0.0F, var1[var1.length - 1]);
      int var4 = 0;
      int var5 = var1.length - 1;

      while (var4 + 1 < var5) {
         int var6 = var4 + var5 >>> 1;
         if (var1[var6] <= var3) {
            var4 = var6;
         } else {
            var5 = var6;
         }
      }

      int var11 = Math.min(var4, var0.size() - 2);
      LaneGraph.Point var7 = (LaneGraph.Point)var0.get(var11);
      LaneGraph.Point var8 = (LaneGraph.Point)var0.get(var11 + 1);
      float var9 = var1[var11 + 1] - var1[var11];
      float var10 = var9 > 0.001F ? (var3 - var1[var11]) / var9 : 0.0F;
      return new LaneGraph.Point(lerp(var7.x, var8.x, var10), lerp(var7.y, var8.y, var10), lerp(var7.z, var8.z, var10));
   }

   private static boolean visualBackedSource(int var0) {
      return var0 == 1 || var0 == 3 || var0 == 5 || var0 == 6;
   }

   private static float lerp(float var0, float var1, float var2) {
      return var0 + (var1 - var0) * clamp(var2, 0.0F, 1.0F);
   }

   private static boolean canReplaceGridOscillation(RoadRaster var0, List<LaneGraph.Point> var1, int var2, int var3) {
      LaneGraph.Point var4 = (LaneGraph.Point)var1.get(var2);
      LaneGraph.Point var5 = (LaneGraph.Point)var1.get(var3);
      float var6 = distance(var4, var5);
      if (var6 < 2.5F) {
         return false;
      } else {
         float var7 = 0.0F;
         float var8 = -Float.MAX_VALUE;
         float var9 = (var5.x - var4.x) / var6;
         float var10 = (var5.y - var4.y) / var6;
         float var11 = 1.1024998F;

         for (int var12 = var2; var12 <= var3; var12++) {
            LaneGraph.Point var13 = (LaneGraph.Point)var1.get(var12);
            if (var12 > var2) {
               var7 += distance((LaneGraph.Point)var1.get(var12 - 1), var13);
            }

            if (pointSegmentDistanceSquared(var13, var4, var5) > var11) {
               return false;
            }

            float var14 = (var13.x - var4.x) * var9 + (var13.y - var4.y) * var10;
            if (var14 + 0.12F < var8) {
               return false;
            }

            var8 = var14;
         }

         if (var7 > var6 * 1.5F) {
            return false;
         } else if (!hasConsistentEntryAndExitHeading(var1, var2, var3, var6)) {
            return false;
         } else {
            float var15 = smoothingSweepHalfWidth(var0, var1, var2, var3);
            return roadContainsSweptSegment(var0, var4, var5, var15);
         }
      }
   }

   private static boolean hasConsistentEntryAndExitHeading(List<LaneGraph.Point> var0, int var1, int var2, float var3) {
      float var4 = clamp(var3 * 0.3F, 2.0F, 4.0F);
      float[] var5 = endpointHeading(var0, var1, var2, var4, true);
      float[] var6 = endpointHeading(var0, var1, var2, var4, false);
      return !(lengthSquared(var5[0], var5[1]) < 0.5F) && !(lengthSquared(var6[0], var6[1]) < 0.5F) ? var5[0] * var6[0] + var5[1] * var6[1] >= 0.84F : false;
   }

   private static float[] endpointHeading(List<LaneGraph.Point> var0, int var1, int var2, float var3, boolean var4) {
      if (var4) {
         LaneGraph.Point var9 = (LaneGraph.Point)var0.get(var1);
         LaneGraph.Point var10 = (LaneGraph.Point)var0.get(Math.min(var2, var1 + 1));
         float var11 = 0.0F;

         for (int var12 = var1 + 1; var12 <= var2; var12++) {
            var11 += distance((LaneGraph.Point)var0.get(var12 - 1), (LaneGraph.Point)var0.get(var12));
            var10 = (LaneGraph.Point)var0.get(var12);
            if (var11 >= var3) {
               break;
            }
         }

         return normalized(var10.x - var9.x, var10.y - var9.y);
      } else {
         LaneGraph.Point var5 = (LaneGraph.Point)var0.get(var2);
         LaneGraph.Point var6 = (LaneGraph.Point)var0.get(Math.max(var1, var2 - 1));
         float var7 = 0.0F;

         for (int var8 = var2 - 1; var8 >= var1; var8--) {
            var7 += distance((LaneGraph.Point)var0.get(var8 + 1), (LaneGraph.Point)var0.get(var8));
            var6 = (LaneGraph.Point)var0.get(var8);
            if (var7 >= var3) {
               break;
            }
         }

         return normalized(var5.x - var6.x, var5.y - var6.y);
      }
   }

   private static float smoothingSweepHalfWidth(RoadRaster var0, List<LaneGraph.Point> var1, int var2, int var3) {
      ArrayList var4 = new ArrayList();

      for (int var5 = var2; var5 <= var3; var5++) {
         LaneGraph.Point var6 = (LaneGraph.Point)var1.get(var5);
         int var7 = (int)Math.floor(var6.x) - var0.originX;
         int var8 = (int)Math.floor(var6.y) - var0.originY;
         float var9 = var0.edgeDistanceLocal(var7, var8);
         if (var9 > 0.0F) {
            var4.add(var9);
         }
      }

      if (var4.isEmpty()) {
         return 0.65F;
      } else {
         Collections.sort(var4);
         float var10 = (Float)var4.get(var4.size() / 4);
         return var10 < 1.6F ? 0.65F : clamp(var10 * 0.62F, 0.8F, 1.65F);
      }
   }

   private static boolean roadContainsSweptSegment(RoadRaster var0, LaneGraph.Point var1, LaneGraph.Point var2, float var3) {
      float var4 = var2.x - var1.x;
      float var5 = var2.y - var1.y;
      float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
      if (var6 < 0.001F) {
         return var0.isRoadWorld(var1.x, var1.y);
      } else {
         float var7 = var4 / var6;
         float var8 = var5 / var6;
         float var9 = -var8;
         float var10 = var7;
         int var11 = Math.max(1, (int)Math.ceil(var6 / 0.25F));
         float[] var12 = new float[]{-var3, -var3 * 0.5F, 0.0F, var3 * 0.5F, var3};

         for (int var13 = 0; var13 <= var11; var13++) {
            float var14 = var6 * var13 / var11;
            float var15 = var1.x + var7 * var14;
            float var16 = var1.y + var8 * var14;

            for (float var20 : var12) {
               if (!var0.isRoadWorld(var15 + var9 * var20, var16 + var10 * var20)) {
                  return false;
               }
            }
         }

         return true;
      }
   }

   private static List<LaneGraph.Point> simplify(List<LaneGraph.Point> var0, float var1) {
      if (var0.size() <= 2) {
         return new ArrayList<>(var0);
      } else {
         boolean[] var2 = new boolean[var0.size()];
         var2[0] = true;
         var2[var0.size() - 1] = true;
         simplifyRange(var0, 0, var0.size() - 1, var1 * var1, var2);
         ArrayList var3 = new ArrayList();

         for (int var4 = 0; var4 < var0.size(); var4++) {
            if (var2[var4]) {
               var3.add((LaneGraph.Point)var0.get(var4));
            }
         }

         return var3;
      }
   }

   private static void simplifyRange(List<LaneGraph.Point> var0, int var1, int var2, float var3, boolean[] var4) {
      if (var2 > var1 + 1) {
         LaneGraph.Point var5 = (LaneGraph.Point)var0.get(var1);
         LaneGraph.Point var6 = (LaneGraph.Point)var0.get(var2);
         float var7 = -1.0F;
         int var8 = -1;

         for (int var9 = var1 + 1; var9 < var2; var9++) {
            float var10 = pointSegmentDistanceSquared((LaneGraph.Point)var0.get(var9), var5, var6);
            if (var10 > var7) {
               var7 = var10;
               var8 = var9;
            }
         }

         if (var7 > var3 && var8 > var1) {
            var4[var8] = true;
            simplifyRange(var0, var1, var8, var3, var4);
            simplifyRange(var0, var8, var2, var3, var4);
         }
      }
   }

   private static float pointSegmentDistanceSquared(LaneGraph.Point var0, LaneGraph.Point var1, LaneGraph.Point var2) {
      float var3 = var2.x - var1.x;
      float var4 = var2.y - var1.y;
      float var5 = var3 * var3 + var4 * var4;
      if (var5 < 1.0E-4F) {
         return lengthSquared(var0.x - var1.x, var0.y - var1.y);
      } else {
         float var6 = clamp(((var0.x - var1.x) * var3 + (var0.y - var1.y) * var4) / var5, 0.0F, 1.0F);
         return lengthSquared(var0.x - (var1.x + var3 * var6), var0.y - (var1.y + var4 * var6));
      }
   }

   private static float maxCurvature(List<LaneGraph.Point> var0) {
      float var1 = 0.0F;

      for (int var2 = 1; var2 < var0.size() - 1; var2++) {
         LaneGraph.Point var3 = (LaneGraph.Point)var0.get(var2 - 1);
         LaneGraph.Point var4 = (LaneGraph.Point)var0.get(var2);
         LaneGraph.Point var5 = (LaneGraph.Point)var0.get(var2 + 1);
         float var6 = distance(var3, var4);
         float var7 = distance(var4, var5);
         float var8 = distance(var3, var5);
         float var9 = Math.abs((var4.x - var3.x) * (var5.y - var3.y) - (var4.y - var3.y) * (var5.x - var3.x));
         float var10 = var6 * var7 * var8;
         if (var10 > 0.001F) {
            var1 = Math.max(var1, 2.0F * var9 / var10);
         }
      }

      return var1;
   }

   private static LaneGraph.Point pointFromEnd(List<LaneGraph.Point> var0, float var1) {
      return pointAlong(var0, pathLength(var0) - var1);
   }

   private static LaneGraph.Point pointFromStart(List<LaneGraph.Point> var0, float var1) {
      return pointAlong(var0, var1);
   }

   private static LaneGraph.Point pointAlong(List<LaneGraph.Point> var0, float var1) {
      if (var0.isEmpty()) {
         return new LaneGraph.Point(0.0F, 0.0F, 0.0F);
      } else {
         float var2 = clamp(var1, 0.0F, pathLength(var0));
         float var3 = 0.0F;

         for (int var4 = 0; var4 < var0.size() - 1; var4++) {
            LaneGraph.Point var5 = (LaneGraph.Point)var0.get(var4);
            LaneGraph.Point var6 = (LaneGraph.Point)var0.get(var4 + 1);
            float var7 = distance(var5, var6);
            if (var3 + var7 >= var2 && var7 > 0.001F) {
               float var8 = (var2 - var3) / var7;
               return new LaneGraph.Point(var5.x + (var6.x - var5.x) * var8, var5.y + (var6.y - var5.y) * var8, var5.z + (var6.z - var5.z) * var8);
            }

            var3 += var7;
         }

         return (LaneGraph.Point)var0.get(var0.size() - 1);
      }
   }

   private static float pathLength(List<LaneGraph.Point> var0) {
      float var1 = 0.0F;

      for (int var2 = 1; var2 < var0.size(); var2++) {
         var1 += distance((LaneGraph.Point)var0.get(var2 - 1), (LaneGraph.Point)var0.get(var2));
      }

      return var1;
   }

   private static LaneGraph.Point worldPoint(RoadRaster var0, LaneGraphBuilder.Cell var1) {
      return new LaneGraph.Point(var0.originX + var1.x + 0.5F, var0.originY + var1.y + 0.5F, var0.z);
   }

   private static long edgeKey(int var0, int var1, int var2, int var3, int var4) {
      int var5 = var1 * var4 + var0;
      int var6 = var3 * var4 + var2;
      int var7 = Math.min(var5, var6);
      int var8 = Math.max(var5, var6);
      return (long)var7 << 32 ^ var8 & 4294967295L;
   }

   private static void markEdge(Set<Long> var0, LaneGraphBuilder.Cell var1, LaneGraphBuilder.Cell var2, int var3) {
      var0.add(edgeKey(var1.x, var1.y, var2.x, var2.y, var3));
   }

   private static float[] normalized(float var0, float var1) {
      float var2 = (float)Math.sqrt(var0 * var0 + var1 * var1);
      return var2 > 0.001F ? new float[]{var0 / var2, var1 / var2} : new float[]{0.0F, 0.0F};
   }

   private static float distance(LaneGraph.Point var0, LaneGraph.Point var1) {
      return (float)Math.sqrt(lengthSquared(var1.x - var0.x, var1.y - var0.y));
   }

   private static float lengthSquared(float var0, float var1) {
      return var0 * var0 + var1 * var1;
   }

   private static boolean inBounds(int var0, int var1, int var2, int var3) {
      return var0 >= 0 && var1 >= 0 && var0 < var2 && var1 < var3;
   }

   private static boolean nearBoundary(int var0, int var1, int var2, int var3) {
      return var0 <= 1 || var1 <= 1 || var0 >= var2 - 2 || var1 >= var3 - 2;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Cell {
      final int x;
      final int y;

      Cell(int var1, int var2) {
         this.x = var1;
         this.y = var2;
      }
   }

   private static final class CrossSection {
      final float normalX;
      final float normalY;
      final float shift;
      final float width;
      final boolean sourceTrusted;

      CrossSection(float var1, float var2, float var3, float var4, boolean var5) {
         this.normalX = var1;
         this.normalY = var2;
         this.shift = var3;
         this.width = var4;
         this.sourceTrusted = var5;
      }

      static LaneGraphBuilder.CrossSection invalid() {
         return new LaneGraphBuilder.CrossSection(0.0F, 0.0F, Float.NaN, 0.0F, false);
      }
   }

   private static final class MutableNode {
      final int id;
      final List<LaneGraphBuilder.Cell> cells = new ArrayList<>();
      float x;
      float y;
      float z;
      boolean hasBranchCell;
      boolean boundary;

      MutableNode(int var1) {
         this.id = var1;
      }
   }

   private static final class MutableSegment {
      int id;
      int startNodeId;
      int endNodeId;
      List<LaneGraph.Point> centerline;
      float length;
      float width;
      float maxCurvature;
      float confidence;
   }

   private static final class RoadBand {
      final float shift;
      final float width;
      final boolean valid;

      RoadBand(float var1, float var2, boolean var3) {
         this.shift = var1;
         this.width = var2;
         this.valid = var3;
      }

      static LaneGraphBuilder.RoadBand invalid() {
         return new LaneGraphBuilder.RoadBand(Float.NaN, 0.0F, false);
      }
   }
}
