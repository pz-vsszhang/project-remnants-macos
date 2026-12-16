package npcfw.vehicle;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

final class PackedRoadGraph {
   static final int MAGIC = 1313886791;
   static final int VERSION = 1;
   static final String SOURCE = "npcfw-road-graph-shadow";
   private static final int MAX_NODES = 500000;
   private static final int MAX_EDGES = 2000000;
   private static final float START_ENDPOINT_RADIUS = 58.0F;
   final float[] nodeX;
   final float[] nodeY;
   final float[] nodeWidth;
   final int[] firstEdge;
   final int[] edgeCount;
   final byte[] nodeRoadClass;
   final byte[] nodeFlags;
   final int[] edgeTarget;
   final float[] edgeLength;
   final float[] edgeWidth;
   final byte[] edgeRoadClass;
   final int spatialCellSize;
   final float minX;
   final float minY;
   final float maxX;
   final float maxY;
   final String fingerprint;
   private final Map<Long, int[]> spatial;
   private final ThreadLocal<PackedRoadGraph.SearchWorkspace> searchWorkspace;

   private PackedRoadGraph(
      float[] var1,
      float[] var2,
      float[] var3,
      int[] var4,
      int[] var5,
      byte[] var6,
      byte[] var7,
      int[] var8,
      float[] var9,
      float[] var10,
      byte[] var11,
      int var12,
      float var13,
      float var14,
      float var15,
      float var16,
      String var17
   ) {
      this.nodeX = var1;
      this.nodeY = var2;
      this.nodeWidth = var3;
      this.firstEdge = var4;
      this.edgeCount = var5;
      this.nodeRoadClass = var6;
      this.nodeFlags = var7;
      this.edgeTarget = var8;
      this.edgeLength = var9;
      this.edgeWidth = var10;
      this.edgeRoadClass = var11;
      this.spatialCellSize = var12;
      this.minX = var13;
      this.minY = var14;
      this.maxX = var15;
      this.maxY = var16;
      this.fingerprint = var17;
      this.spatial = this.buildSpatialIndex();
      this.searchWorkspace = ThreadLocal.withInitial(() -> new PackedRoadGraph.SearchWorkspace(var1.length));
   }

   static PackedRoadGraph load(InputStream var0) throws IOException {
      if (var0 == null) {
         throw new IOException("road graph stream is null");
      } else {
         PackedRoadGraph var29;
         try (DataInputStream var1 = new DataInputStream(new BufferedInputStream(var0))) {
            int var2 = var1.readInt();
            int var3 = var1.readInt();
            if (var2 != 1313886791) {
               throw new IOException("invalid road graph magic");
            }

            if (var3 != 1) {
               throw new IOException("unsupported road graph version " + var3);
            }

            int var4 = var1.readInt();
            int var5 = var1.readInt();
            int var6 = var1.readInt();
            float var7 = var1.readFloat();
            float var8 = var1.readFloat();
            float var9 = var1.readFloat();
            float var10 = var1.readFloat();
            int var11 = var1.readInt();
            if (var4 < 2 || var4 > 500000 || var5 < 2 || var5 > 2000000 || var6 < 16 || var6 > 1024 || var11 < 0 || var11 > 128) {
               throw new IOException("invalid road graph header counts");
            }

            byte[] var12 = new byte[var11];
            var1.readFully(var12);
            float[] var13 = new float[var4];
            float[] var14 = new float[var4];
            float[] var15 = new float[var4];
            int[] var16 = new int[var4];
            int[] var17 = new int[var4];
            byte[] var18 = new byte[var4];
            byte[] var19 = new byte[var4];
            int var20 = 0;

            for (int var21 = 0; var21 < var4; var21++) {
               var13[var21] = var1.readFloat();
               var14[var21] = var1.readFloat();
               var15[var21] = var1.readFloat();
               var16[var21] = var1.readInt();
               var17[var21] = var1.readInt();
               var18[var21] = var1.readByte();
               var19[var21] = var1.readByte();
               var1.readUnsignedShort();
               if (!finite(var13[var21])
                  || !finite(var14[var21])
                  || !finite(var15[var21])
                  || var16[var21] != var20
                  || var17[var21] < 0
                  || var16[var21] + var17[var21] > var5) {
                  throw new IOException("invalid road graph node " + var21);
               }

               var20 += var17[var21];
            }

            if (var20 != var5) {
               throw new IOException("road graph edge ranges do not cover edge table");
            }

            int[] var28 = new int[var5];
            float[] var22 = new float[var5];
            float[] var23 = new float[var5];
            byte[] var24 = new byte[var5];

            for (int var25 = 0; var25 < var5; var25++) {
               var28[var25] = var1.readInt();
               var22[var25] = var1.readFloat();
               var23[var25] = var1.readFloat();
               var24[var25] = var1.readByte();
               var1.readByte();
               var1.readUnsignedShort();
               if (var28[var25] < 0 || var28[var25] >= var4 || !finite(var22[var25]) || var22[var25] <= 0.0F || !finite(var23[var25]) || var23[var25] <= 0.0F) {
                  throw new IOException("invalid road graph edge " + var25);
               }
            }

            var29 = new PackedRoadGraph(var13, var14, var15, var16, var17, var18, var19, var28, var22, var23, var24, var6, var7, var8, var9, var10, hex(var12));
         }

         return var29;
      }
   }

   PackedRoadGraph.PlanResult plan(float var1, float var2, float var3, float var4, float var5) {
      return this.plan(var1, var2, var3, var4, var5, null);
   }

   PackedRoadGraph.PlanResult plan(float var1, float var2, float var3, float var4, float var5, VehicleRouteBlockage var6) {
      long var7 = System.nanoTime();
      PackedRoadGraph.Candidate[] var9 = this.nearest(var1, var2, 58.0F, 3);
      PackedRoadGraph.Candidate[] var10 = this.nearest(var4, var5, -1.0F, 12);
      if (var9.length != 0 && var10.length != 0) {
         PackedRoadGraph.SearchWorkspace var11 = this.searchWorkspace.get();
         int var12 = 0;

         for (PackedRoadGraph.Candidate var16 : var9) {
            for (PackedRoadGraph.Candidate var20 : var10) {
               PackedRoadGraph.SearchResult var21 = this.findPath(var16.node, var20.node, (int)Math.floor(var3), var6, var11);
               var12 += var21.expanded;
               if (var21.path != null && var21.path.length >= 2) {
                  ArrayList var22 = new ArrayList(var21.path.length);

                  for (int var26 : var21.path) {
                     var22.add(new VehicleRoadPath.Waypoint(this.nodeX[var26], this.nodeY[var26], var3));
                  }

                  VehicleRoadPath.Route var27 = new VehicleRoadPath.Route(var22, new ArrayList<>(), true, true, "npcfw-road-graph-shadow");
                  return new PackedRoadGraph.PlanResult(var27, elapsedMicros(var7), var12, var9.length, var10.length);
               }
            }
         }

         return new PackedRoadGraph.PlanResult(null, elapsedMicros(var7), var12, var9.length, var10.length);
      } else {
         return new PackedRoadGraph.PlanResult(null, elapsedMicros(var7), 0, var9.length, var10.length);
      }
   }

   int nodeCount() {
      return this.nodeX.length;
   }

   int directedEdgeCount() {
      return this.edgeTarget.length;
   }

   int junctionCount() {
      int var1 = 0;

      for (byte var5 : this.nodeFlags) {
         if ((var5 & 1) != 0) {
            var1++;
         }
      }

      return var1;
   }

   int connectedComponentCount() {
      boolean[] var1 = new boolean[this.nodeX.length];
      int[] var2 = new int[this.nodeX.length];
      int var3 = 0;

      for (int var4 = 0; var4 < this.nodeX.length; var4++) {
         if (!var1[var4]) {
            var3++;
            int var5 = 0;
            int var6 = 0;
            var2[var6++] = var4;
            var1[var4] = true;

            while (var5 < var6) {
               int var7 = var2[var5++];
               int var8 = this.firstEdge[var7] + this.edgeCount[var7];

               for (int var9 = this.firstEdge[var7]; var9 < var8; var9++) {
                  int var10 = this.edgeTarget[var9];
                  if (!var1[var10]) {
                     var1[var10] = true;
                     var2[var6++] = var10;
                  }
               }
            }
         }
      }

      return var3;
   }

   int largestConnectedComponentSize() {
      boolean[] var1 = new boolean[this.nodeX.length];
      int[] var2 = new int[this.nodeX.length];
      int var3 = 0;

      for (int var4 = 0; var4 < this.nodeX.length; var4++) {
         if (!var1[var4]) {
            int var5 = 0;
            int var6 = 0;
            var2[var6++] = var4;
            var1[var4] = true;

            while (var5 < var6) {
               int var7 = var2[var5++];
               int var8 = this.firstEdge[var7] + this.edgeCount[var7];

               for (int var9 = this.firstEdge[var7]; var9 < var8; var9++) {
                  int var10 = this.edgeTarget[var9];
                  if (!var1[var10]) {
                     var1[var10] = true;
                     var2[var6++] = var10;
                  }
               }
            }

            var3 = Math.max(var3, var6);
         }
      }

      return var3;
   }

   List<PackedRoadGraph.JunctionMatch> junctionsAlong(VehicleRoadPath.Route var1) {
      if (var1 != null && var1.size() >= 2) {
         HashMap var2 = new HashMap();
         float var3 = var1.guidedPrefixLength > 0.0F ? Math.min(var1.totalLength, var1.guidedPrefixLength + 45.0F) : var1.totalLength;

         for (int var4 = 0; var4 < var1.size() - 1 && !(var1.cumulativeDistances[var4] > var3); var4++) {
            VehicleRoadPath.Waypoint var5 = var1.get(var4);
            VehicleRoadPath.Waypoint var6 = var1.get(var4 + 1);
            float var7 = var6.x - var5.x;
            float var8 = var6.y - var5.y;
            float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
            float var10 = var1.cumulativeDistances[var4];
            float var11 = var9 > 0.001F ? clamp((var3 - var10) / var9, 0.0F, 1.0F) : 1.0F;
            int var12 = Math.max(1, (int)Math.ceil(var9 * var11 / 3.5F));

            for (int var13 = 0; var13 <= var12; var13++) {
               float var14 = var11 * var13 / var12;
               float var15 = var5.x + var7 * var14;
               float var16 = var5.y + var8 * var14;
               int var17 = (int)Math.floor((var15 - 10.0F) / this.spatialCellSize);
               int var18 = (int)Math.floor((var15 + 10.0F) / this.spatialCellSize);
               int var19 = (int)Math.floor((var16 - 10.0F) / this.spatialCellSize);
               int var20 = (int)Math.floor((var16 + 10.0F) / this.spatialCellSize);

               for (int var21 = var19; var21 <= var20; var21++) {
                  for (int var22 = var17; var22 <= var18; var22++) {
                     int[] var23 = this.spatial.get(key(var22, var21));
                     if (var23 != null) {
                        for (int var27 : var23) {
                           if ((this.nodeFlags[var27] & 1) != 0) {
                              float var28 = this.nodeX[var27] - var15;
                              float var29 = this.nodeY[var27] - var16;
                              float var30 = var28 * var28 + var29 * var29;
                              float var31 = clamp(this.nodeWidth[var27] * 0.7F + 1.5F, 4.0F, 10.0F);
                              if (!(var30 > var31 * var31)) {
                                 PackedRoadGraph.JunctionMatch var32 = new PackedRoadGraph.JunctionMatch(
                                    var27,
                                    this.nodeX[var27],
                                    this.nodeY[var27],
                                    this.nodeWidth[var27],
                                    this.nodeRoadClass[var27],
                                    this.edgeCount[var27],
                                    var1.distanceAtSegment(var4, var14),
                                    (float)Math.sqrt(var30)
                                 );
                                 PackedRoadGraph.JunctionMatch var33 = (PackedRoadGraph.JunctionMatch)var2.get(var27);
                                 if (var33 == null || var32.lateralDistance < var33.lateralDistance) {
                                    var2.put(var27, var32);
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         ArrayList<PackedRoadGraph.JunctionMatch> var34 = new ArrayList(var2.values());
         var34.sort(Comparator.comparingDouble(var0 -> var0.routeDistance));
         ArrayList var35 = new ArrayList();

         for (PackedRoadGraph.JunctionMatch var37 : var34) {
            if (var35.isEmpty()) {
               var35.add(var37);
            } else {
               PackedRoadGraph.JunctionMatch var38 = (PackedRoadGraph.JunctionMatch)var35.get(var35.size() - 1);
               float var39 = var37.x - var38.x;
               float var40 = var37.y - var38.y;
               boolean var41 = var37.routeDistance - var38.routeDistance <= 6.5F && var39 * var39 + var40 * var40 <= 64.0F;
               if (!var41) {
                  var35.add(var37);
               } else if (var37.arms > var38.arms || var37.arms == var38.arms && var37.lateralDistance < var38.lateralDistance) {
                  var35.set(var35.size() - 1, var37);
               }
            }
         }

         return var35;
      } else {
         return Collections.emptyList();
      }
   }

   private PackedRoadGraph.SearchResult findPath(int var1, int var2, int var3, VehicleRouteBlockage var4, PackedRoadGraph.SearchWorkspace var5) {
      var5.begin(this.nodeX.length);
      var5.set(var1, 0.0F, -1);
      var5.push(var1, this.heuristic(var1, var2), 0.0F);
      int var6 = 0;

      while (var5.pop()) {
         int var7 = var5.poppedNode;
         float var8 = var5.poppedCost;
         if (!var5.isClosed(var7) && !(var8 > var5.cost(var7) + 0.001F)) {
            var5.close(var7);
            var6++;
            if (var7 == var2) {
               return new PackedRoadGraph.SearchResult(this.rebuildPath(var1, var2, var5), var6);
            }

            int var9 = this.firstEdge[var7] + this.edgeCount[var7];

            for (int var10 = this.firstEdge[var7]; var10 < var9; var10++) {
               int var11 = this.edgeTarget[var10];
               if (!var5.isClosed(var11)
                  && (var4 == null || !var4.blocksSegment(this.nodeX[var7], this.nodeY[var7], this.nodeX[var11], this.nodeY[var11], var3))) {
                  float var12 = var5.cost(var7) + this.edgeLength[var10];
                  if (!var5.has(var11) || var12 + 0.001F < var5.cost(var11)) {
                     var5.set(var11, var12, var7);
                     var5.push(var11, var12 + this.heuristic(var11, var2), var12);
                  }
               }
            }
         }
      }

      return new PackedRoadGraph.SearchResult(null, var6);
   }

   private int[] rebuildPath(int var1, int var2, PackedRoadGraph.SearchWorkspace var3) {
      int var4 = 1;

      for (int var5 = var2; var5 != var1 && var4 <= this.nodeX.length; var4++) {
         var5 = var3.parent(var5);
         if (var5 < 0) {
            return null;
         }
      }

      if (var4 > this.nodeX.length) {
         return null;
      } else {
         int[] var6 = new int[var4];
         int var8 = var2;

         for (int var7 = var4 - 1; var7 >= 0; var7--) {
            var6[var7] = var8;
            var8 = var7 > 0 ? var3.parent(var8) : -1;
         }

         return var6;
      }
   }

   private float heuristic(int var1, int var2) {
      float var3 = this.nodeX[var2] - this.nodeX[var1];
      float var4 = this.nodeY[var2] - this.nodeY[var1];
      return (float)Math.sqrt(var3 * var3 + var4 * var4);
   }

   private PackedRoadGraph.Candidate[] nearest(float var1, float var2, float var3, int var4) {
      ArrayList<Candidate> var5 = new ArrayList();
      if (var3 < 0.0F) {
         for (int var21 = 0; var21 < this.nodeX.length; var21++) {
            float var22 = this.nodeX[var21] - var1;
            float var23 = this.nodeY[var21] - var2;
            var5.add(new PackedRoadGraph.Candidate(var21, var22 * var22 + var23 * var23));
         }

         var5.sort(Comparator.comparingDouble(var0 -> var0.distanceSquared));
         return var5.subList(0, Math.min(var4, var5.size())).toArray(new PackedRoadGraph.Candidate[0]);
      } else {
         float var6 = var3 * var3;
         int var7 = (int)Math.floor((var1 - var3) / this.spatialCellSize);
         int var8 = (int)Math.floor((var1 + var3) / this.spatialCellSize);
         int var9 = (int)Math.floor((var2 - var3) / this.spatialCellSize);
         int var10 = (int)Math.floor((var2 + var3) / this.spatialCellSize);

         for (int var11 = var9; var11 <= var10; var11++) {
            for (int var12 = var7; var12 <= var8; var12++) {
               int[] var13 = this.spatial.get(key(var12, var11));
               if (var13 != null) {
                  for (int var17 : var13) {
                     float var18 = this.nodeX[var17] - var1;
                     float var19 = this.nodeY[var17] - var2;
                     float var20 = var18 * var18 + var19 * var19;
                     if (var20 <= var6) {
                        var5.add(new PackedRoadGraph.Candidate(var17, var20));
                     }
                  }
               }
            }
         }

         var5.sort(Comparator.comparingDouble(var0 -> var0.distanceSquared));
         int var24 = Math.min(var4, var5.size());
         PackedRoadGraph.Candidate[] var25 = new PackedRoadGraph.Candidate[var24];

         for (int var26 = 0; var26 < var24; var26++) {
            var25[var26] = (PackedRoadGraph.Candidate)var5.get(var26);
         }

         return var25;
      }
   }

   private Map<Long, int[]> buildSpatialIndex() {
      HashMap<Object, IntList> var1 = new HashMap();

      for (int var2 = 0; var2 < this.nodeX.length; var2++) {
         long var3 = key((int)Math.floor(this.nodeX[var2] / this.spatialCellSize), (int)Math.floor(this.nodeY[var2] / this.spatialCellSize));
         var1.computeIfAbsent(var3, var0 -> new PackedRoadGraph.IntList()).add(var2);
      }

      HashMap var5 = new HashMap(var1.size() * 2);

      for (Entry var4 : var1.entrySet()) {
         var5.put((Long)var4.getKey(), ((PackedRoadGraph.IntList)var4.getValue()).toArray());
      }

      return var5;
   }

   private static long elapsedMicros(long var0) {
      return Math.max(0L, (System.nanoTime() - var0) / 1000L);
   }

   private static long key(int var0, int var1) {
      return (long)var0 << 32 ^ var1 & 4294967295L;
   }

   private static boolean finite(float var0) {
      return !Float.isNaN(var0) && !Float.isInfinite(var0);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static String hex(byte[] var0) {
      StringBuilder var1 = new StringBuilder(var0.length * 2);

      for (byte var5 : var0) {
         var1.append(String.format("%02x", var5 & 255));
      }

      return var1.toString();
   }

   private static final class Candidate {
      final int node;
      final float distanceSquared;

      Candidate(int var1, float var2) {
         this.node = var1;
         this.distanceSquared = var2;
      }
   }

   private static final class IntList {
      int[] values = new int[8];
      int size;

      void add(int var1) {
         if (this.size == this.values.length) {
            this.values = Arrays.copyOf(this.values, this.values.length * 2);
         }

         this.values[this.size++] = var1;
      }

      int[] toArray() {
         return Arrays.copyOf(this.values, this.size);
      }
   }

   static final class JunctionMatch {
      final int node;
      final float x;
      final float y;
      final float width;
      final int roadClass;
      final int arms;
      final float routeDistance;
      final float lateralDistance;

      JunctionMatch(int var1, float var2, float var3, float var4, int var5, int var6, float var7, float var8) {
         this.node = var1;
         this.x = var2;
         this.y = var3;
         this.width = var4;
         this.roadClass = var5;
         this.arms = var6;
         this.routeDistance = var7;
         this.lateralDistance = var8;
      }
   }

   static final class PlanResult {
      final VehicleRoadPath.Route route;
      final long planningMicros;
      final int expandedNodes;
      final int startCandidates;
      final int finishCandidates;

      PlanResult(VehicleRoadPath.Route var1, long var2, int var4, int var5, int var6) {
         this.route = var1;
         this.planningMicros = var2;
         this.expandedNodes = var4;
         this.startCandidates = var5;
         this.finishCandidates = var6;
      }
   }

   private static final class SearchResult {
      final int[] path;
      final int expanded;

      SearchResult(int[] var1, int var2) {
         this.path = var1;
         this.expanded = var2;
      }
   }

   private static final class SearchWorkspace {
      float[] cost;
      int[] parent;
      int[] visitedGeneration;
      int[] closedGeneration;
      int generation;
      int[] heapNode;
      float[] heapScore;
      float[] heapCost;
      int heapSize;
      int poppedNode;
      float poppedCost;

      SearchWorkspace(int var1) {
         this.resize(var1);
      }

      void begin(int var1) {
         if (this.cost.length < var1) {
            this.resize(var1);
         }

         this.generation++;
         if (this.generation == Integer.MAX_VALUE) {
            Arrays.fill(this.visitedGeneration, 0);
            Arrays.fill(this.closedGeneration, 0);
            this.generation = 1;
         }

         this.heapSize = 0;
      }

      void resize(int var1) {
         this.cost = new float[var1];
         this.parent = new int[var1];
         this.visitedGeneration = new int[var1];
         this.closedGeneration = new int[var1];
         this.heapNode = new int[Math.max(64, var1 / 4)];
         this.heapScore = new float[this.heapNode.length];
         this.heapCost = new float[this.heapNode.length];
         this.generation = 0;
      }

      boolean has(int var1) {
         return this.visitedGeneration[var1] == this.generation;
      }

      boolean isClosed(int var1) {
         return this.closedGeneration[var1] == this.generation;
      }

      float cost(int var1) {
         return this.cost[var1];
      }

      int parent(int var1) {
         return this.parent[var1];
      }

      void set(int var1, float var2, int var3) {
         this.visitedGeneration[var1] = this.generation;
         this.cost[var1] = var2;
         this.parent[var1] = var3;
      }

      void close(int var1) {
         this.closedGeneration[var1] = this.generation;
      }

      void push(int var1, float var2, float var3) {
         this.ensureHeapCapacity(this.heapSize + 1);
         int var4 = this.heapSize++;

         while (var4 > 0) {
            int var5 = var4 - 1 >>> 1;
            if (this.heapScore[var5] <= var2) {
               break;
            }

            this.heapNode[var4] = this.heapNode[var5];
            this.heapScore[var4] = this.heapScore[var5];
            this.heapCost[var4] = this.heapCost[var5];
            var4 = var5;
         }

         this.heapNode[var4] = var1;
         this.heapScore[var4] = var2;
         this.heapCost[var4] = var3;
      }

      boolean pop() {
         if (this.heapSize <= 0) {
            return false;
         } else {
            this.poppedNode = this.heapNode[0];
            this.poppedCost = this.heapCost[0];
            int var1 = --this.heapSize;
            if (var1 <= 0) {
               return true;
            } else {
               int var2 = this.heapNode[var1];
               float var3 = this.heapScore[var1];
               float var4 = this.heapCost[var1];
               int var5 = 0;

               while (true) {
                  int var6 = var5 * 2 + 1;
                  if (var6 >= this.heapSize) {
                     break;
                  }

                  int var7 = var6 + 1;
                  int var8 = var7 < this.heapSize && this.heapScore[var7] < this.heapScore[var6] ? var7 : var6;
                  if (this.heapScore[var8] >= var3) {
                     break;
                  }

                  this.heapNode[var5] = this.heapNode[var8];
                  this.heapScore[var5] = this.heapScore[var8];
                  this.heapCost[var5] = this.heapCost[var8];
                  var5 = var8;
               }

               this.heapNode[var5] = var2;
               this.heapScore[var5] = var3;
               this.heapCost[var5] = var4;
               return true;
            }
         }
      }

      private void ensureHeapCapacity(int var1) {
         if (var1 > this.heapNode.length) {
            int var2 = Math.max(var1, this.heapNode.length * 2);
            this.heapNode = Arrays.copyOf(this.heapNode, var2);
            this.heapScore = Arrays.copyOf(this.heapScore, var2);
            this.heapCost = Arrays.copyOf(this.heapCost, var2);
         }
      }
   }
}
