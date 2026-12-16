package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class LaneGraph {
   final int originX;
   final int originY;
   final int z;
   final int width;
   final int height;
   final RoadRaster raster;
   final RoadSkeleton.Result skeleton;
   final List<LaneGraph.Node> nodes;
   final List<LaneGraph.RoadSegment> segments;
   final List<LaneGraph.Lane> lanes;
   final List<LaneGraph.Connector> connectors;
   final float confidence;

   LaneGraph(
      RoadRaster var1,
      RoadSkeleton.Result var2,
      List<LaneGraph.Node> var3,
      List<LaneGraph.RoadSegment> var4,
      List<LaneGraph.Lane> var5,
      List<LaneGraph.Connector> var6,
      float var7
   ) {
      this.raster = var1;
      this.skeleton = var2;
      this.originX = var1 != null ? var1.originX : 0;
      this.originY = var1 != null ? var1.originY : 0;
      this.z = var1 != null ? var1.z : 0;
      this.width = var1 != null ? var1.width : 0;
      this.height = var1 != null ? var1.height : 0;
      this.nodes = immutable(var3);
      this.segments = immutable(var4);
      this.lanes = immutable(var5);
      this.connectors = immutable(var6);
      this.confidence = clamp(var7, 0.0F, 1.0F);
   }

   static LaneGraph empty(RoadRaster var0, RoadSkeleton.Result var1) {
      return new LaneGraph(var0, var1, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), 0.0F);
   }

   private static <T> List<T> immutable(List<T> var0) {
      return var0 != null && !var0.isEmpty() ? Collections.unmodifiableList(new ArrayList<>(var0)) : Collections.emptyList();
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static final class Connector {
      final int id;
      final int junctionNodeId;
      final int inLaneId;
      final int outLaneId;
      final String kind;
      final List<LaneGraph.Point> points;
      final boolean valid;
      final float maxCurvature;

      Connector(int var1, int var2, int var3, int var4, String var5, List<LaneGraph.Point> var6, boolean var7, float var8) {
         this.id = var1;
         this.junctionNodeId = var2;
         this.inLaneId = var3;
         this.outLaneId = var4;
         this.kind = var5 != null ? var5 : "unknown";
         this.points = LaneGraph.immutable(var6);
         this.valid = var7;
         this.maxCurvature = var8;
      }
   }

   static final class Lane {
      final int id;
      final int segmentId;
      final int startNodeId;
      final int endNodeId;
      final List<LaneGraph.Point> points;
      final float width;
      final float recommendedSpeedKmh;
      final boolean shared;
      final boolean forward;

      Lane(int var1, int var2, int var3, int var4, List<LaneGraph.Point> var5, float var6, float var7, boolean var8, boolean var9) {
         this.id = var1;
         this.segmentId = var2;
         this.startNodeId = var3;
         this.endNodeId = var4;
         this.points = LaneGraph.immutable(var5);
         this.width = var6;
         this.recommendedSpeedKmh = var7;
         this.shared = var8;
         this.forward = var9;
      }
   }

   static final class Node {
      final int id;
      final float x;
      final float y;
      final float z;
      final boolean junction;
      final boolean boundary;
      final List<Integer> segmentIds;

      Node(int var1, float var2, float var3, float var4, boolean var5, boolean var6, List<Integer> var7) {
         this.id = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.junction = var5;
         this.boundary = var6;
         this.segmentIds = LaneGraph.immutable(var7);
      }
   }

   static final class Point {
      final float x;
      final float y;
      final float z;

      Point(float var1, float var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }
   }

   static final class RoadSegment {
      final int id;
      final int startNodeId;
      final int endNodeId;
      final List<LaneGraph.Point> centerline;
      final float width;
      final float maxCurvature;
      final float confidence;

      RoadSegment(int var1, int var2, int var3, List<LaneGraph.Point> var4, float var5, float var6, float var7) {
         this.id = var1;
         this.startNodeId = var2;
         this.endNodeId = var3;
         this.centerline = LaneGraph.immutable(var4);
         this.width = var5;
         this.maxCurvature = var6;
         this.confidence = var7;
      }
   }
}
