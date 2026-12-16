package npcfw.vehicle;

import java.util.ArrayList;

final class VehicleDrivePath {
   private static final float DUPLICATE_DISTANCE_SQ = 0.0025F;
   private static final float INITIAL_SEARCH_DISTANCE = 42.0F;
   private static final float SEARCH_BEHIND_DISTANCE = 5.0F;
   private static final float MIN_SEARCH_AHEAD_DISTANCE = 22.0F;
   private final float[] xs;
   private final float[] ys;
   private final float[] zs;
   private final int[] sourceWaypointIndices;
   private final float[] cumulativeDistances;
   private final float totalLength;
   private final VehicleBendProfile bendProfile;

   private VehicleDrivePath(float[] var1, float[] var2, float[] var3, int[] var4, float[] var5) {
      this.xs = var1;
      this.ys = var2;
      this.zs = var3;
      this.sourceWaypointIndices = var4;
      this.cumulativeDistances = var5;
      this.totalLength = var5.length > 0 ? var5[var5.length - 1] : 0.0F;
      this.bendProfile = VehicleBendProfile.build(this);
   }

   static VehicleDrivePath fromRoute(VehicleRoadPath.Route var0) {
      ArrayList var1 = new ArrayList();
      ArrayList var2 = new ArrayList();
      if (var0 != null) {
         for (int var3 = 0; var3 < var0.size(); var3++) {
            VehicleRoadPath.Waypoint var4 = var0.get(var3);
            if (var4 != null) {
               if (!var1.isEmpty()) {
                  VehicleRoadPath.Waypoint var5 = (VehicleRoadPath.Waypoint)var1.get(var1.size() - 1);
                  float var6 = var4.x - var5.x;
                  float var7 = var4.y - var5.y;
                  if (var6 * var6 + var7 * var7 <= 0.0025F) {
                     var2.set(var2.size() - 1, var3);
                     continue;
                  }
               }

               var1.add(var4);
               var2.add(var3);
            }
         }
      }

      int var14 = var1.size();
      float[] var15 = new float[var14];
      float[] var16 = new float[var14];
      float[] var17 = new float[var14];
      int[] var18 = new int[var14];
      float[] var8 = new float[var14];
      float var9 = 0.0F;

      for (int var10 = 0; var10 < var14; var10++) {
         VehicleRoadPath.Waypoint var11 = (VehicleRoadPath.Waypoint)var1.get(var10);
         var15[var10] = var11.x;
         var16[var10] = var11.y;
         var17[var10] = var11.z;
         var18[var10] = (Integer)var2.get(var10);
         if (var10 > 0) {
            float var12 = var15[var10] - var15[var10 - 1];
            float var13 = var16[var10] - var16[var10 - 1];
            var9 += (float)Math.sqrt(var12 * var12 + var13 * var13);
            var8[var10] = var9;
         }
      }

      return new VehicleDrivePath(var15, var16, var17, var18, var8);
   }

   int size() {
      return this.xs.length;
   }

   boolean isEmpty() {
      return this.xs.length == 0;
   }

   float totalLength() {
      return this.totalLength;
   }

   float curvatureAt(float var1) {
      return this.bendProfile != null ? this.bendProfile.curvatureAt(var1) : 0.0F;
   }

   float signedCurvatureAt(float var1) {
      return this.bendProfile != null ? this.bendProfile.signedCurvatureAt(var1) : 0.0F;
   }

   float bendLookaheadDistance(float var1, float var2) {
      return this.bendProfile != null ? this.bendProfile.lookaheadDistance(var1, var2) : lookaheadDistance(var2);
   }

   float[] curveSpeedEnvelope(float var1, float var2) {
      return this.bendProfile != null ? this.bendProfile.speedEnvelope(var1, var2) : new float[0];
   }

   float curveSpeedAt(float[] var1, float var2, float var3) {
      return this.bendProfile != null ? this.bendProfile.speedAt(var1, var2, var3) : var3;
   }

   static float lookaheadDistance(float var0) {
      return VehicleBendProfile.straightLookaheadDistance(var0);
   }

   VehicleDrivePath.Sample sample(float var1, int var2) {
      if (this.xs.length == 0) {
         return null;
      } else if (this.xs.length == 1) {
         return new VehicleDrivePath.Sample(
            this.xs[0], this.ys[0], this.zs[0], 1.0F, 0.0F, 0, this.sourceWaypointIndices[0], this.sourceWaypointIndices[0], 0.0F
         );
      } else {
         float var3 = clamp(var1, 0.0F, this.totalLength);
         int var4 = this.segmentAtDistance(var3, var2);
         float var5 = this.cumulativeDistances[var4];
         float var6 = this.cumulativeDistances[var4 + 1];
         float var7 = Math.max(1.0E-4F, var6 - var5);
         float var8 = clamp((var3 - var5) / var7, 0.0F, 1.0F);
         float var9 = this.xs[var4 + 1] - this.xs[var4];
         float var10 = this.ys[var4 + 1] - this.ys[var4];
         float var11 = (float)Math.sqrt(var9 * var9 + var10 * var10);
         float var12 = var11 > 1.0E-4F ? var9 / var11 : 1.0F;
         float var13 = var11 > 1.0E-4F ? var10 / var11 : 0.0F;
         return new VehicleDrivePath.Sample(
            this.xs[var4] + var9 * var8,
            this.ys[var4] + var10 * var8,
            this.zs[var4] + (this.zs[var4 + 1] - this.zs[var4]) * var8,
            var12,
            var13,
            var4,
            this.sourceWaypointIndices[var4],
            this.sourceWaypointIndices[var4 + 1],
            var3
         );
      }
   }

   VehicleDrivePath.Projection project(float var1, float var2, float var3, boolean var4, float var5, int var6) {
      return this.project(var1, var2, var3, var4, var5, var6, Float.POSITIVE_INFINITY);
   }

   VehicleDrivePath.Projection project(float var1, float var2, float var3, boolean var4, float var5, int var6, float var7) {
      if (this.xs.length == 0) {
         return null;
      } else if (this.xs.length == 1) {
         float var13 = var1 - this.xs[0];
         float var16 = var2 - this.ys[0];
         return new VehicleDrivePath.Projection(
            this.xs[0],
            this.ys[0],
            this.zs[0],
            1.0F,
            0.0F,
            0,
            this.sourceWaypointIndices[0],
            this.sourceWaypointIndices[0],
            0.0F,
            (float)Math.sqrt(var13 * var13 + var16 * var16)
         );
      } else {
         VehicleDrivePath.Candidate var8;
         if (var4) {
            float var9 = Math.max(0.0F, var3 - 5.0F);
            float var10 = Math.max(22.0F, var5 * 4.0F + 8.0F);
            float var11 = Math.max(var9, Math.min(Math.min(this.totalLength, var3 + var10), var7));
            var8 = this.nearestInRange(var1, var2, var9, var11, var3, var5, var6, true);
         } else {
            var8 = this.nearestInRange(var1, var2, 0.0F, Math.min(this.totalLength, 42.0F), 0.0F, 0.0F, var6, false);
            if (var8 == null || var8.distanceSquared > 144.0F) {
               VehicleDrivePath.Candidate var14 = this.nearestInRange(var1, var2, 0.0F, this.totalLength, 0.0F, 0.0F, var6, false);
               if (var14 != null && (var8 == null || var14.distanceSquared < var8.distanceSquared)) {
                  var8 = var14;
               }
            }
         }

         if (var8 == null) {
            return null;
         } else {
            float var15 = var4 ? Math.max(var3, var8.routeDistance) : var8.routeDistance;
            VehicleDrivePath.Sample var17 = this.sample(var15, var8.segmentIndex);
            if (var17 == null) {
               return null;
            } else {
               float var18 = var1 - var17.x;
               float var12 = var2 - var17.y;
               return new VehicleDrivePath.Projection(
                  var17.x,
                  var17.y,
                  var17.z,
                  var17.tangentX,
                  var17.tangentY,
                  var17.segmentIndex,
                  var17.sourceSegmentIndex,
                  var17.sourceSegmentEndIndex,
                  var17.routeDistance,
                  (float)Math.sqrt(var18 * var18 + var12 * var12)
               );
            }
         }
      }
   }

   private VehicleDrivePath.Candidate nearestInRange(float var1, float var2, float var3, float var4, float var5, float var6, int var7, boolean var8) {
      int var9 = this.segmentAtDistance(var3, var7);
      int var10 = this.segmentAtDistance(var4, var9);
      VehicleDrivePath.Candidate var11 = null;
      float var12 = Float.MAX_VALUE;
      float var13 = Math.max(1.25F, var6 * 2.5F + 0.75F);

      for (int var14 = var9; var14 <= var10; var14++) {
         float var15 = this.xs[var14 + 1] - this.xs[var14];
         float var16 = this.ys[var14 + 1] - this.ys[var14];
         float var17 = var15 * var15 + var16 * var16;
         if (!(var17 <= 1.0E-4F)) {
            float var18 = this.cumulativeDistances[var14];
            float var19 = this.cumulativeDistances[var14 + 1];
            float var20 = Math.max(1.0E-4F, var19 - var18);
            float var21 = clamp((var3 - var18) / var20, 0.0F, 1.0F);
            float var22 = clamp((var4 - var18) / var20, 0.0F, 1.0F);
            if (!(var21 > var22)) {
               float var23 = clamp(((var1 - this.xs[var14]) * var15 + (var2 - this.ys[var14]) * var16) / var17, var21, var22);
               float var24 = this.xs[var14] + var15 * var23;
               float var25 = this.ys[var14] + var16 * var23;
               float var26 = var1 - var24;
               float var27 = var2 - var25;
               float var28 = var26 * var26 + var27 * var27;
               float var29 = var18 + var20 * var23;
               float var30 = var28;
               if (var8) {
                  float var31 = Math.max(0.0F, var29 - var5 - var13);
                  var30 = var28 + var31 * var31 * 0.18F;
               }

               if (var30 < var12) {
                  var12 = var30;
                  var11 = new VehicleDrivePath.Candidate(var14, var29, var28);
               }
            }
         }
      }

      return var11;
   }

   private int segmentAtDistance(float var1, int var2) {
      if (this.xs.length < 2) {
         return 0;
      } else {
         float var3 = clamp(var1, 0.0F, this.totalLength);
         int var4 = clamp(var2, 0, this.xs.length - 2);
         if (var3 >= this.cumulativeDistances[var4] && var3 <= this.cumulativeDistances[var4 + 1]) {
            return var4;
         } else {
            int var5 = 0;
            int var6 = this.xs.length - 1;

            while (var5 <= var6) {
               int var7 = var5 + var6 >>> 1;
               if (this.cumulativeDistances[var7] <= var3) {
                  var5 = var7 + 1;
               } else {
                  var6 = var7 - 1;
               }
            }

            return clamp(var6, 0, this.xs.length - 2);
         }
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static int clamp(int var0, int var1, int var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Candidate {
      final int segmentIndex;
      final float routeDistance;
      final float distanceSquared;

      Candidate(int var1, float var2, float var3) {
         this.segmentIndex = var1;
         this.routeDistance = var2;
         this.distanceSquared = var3;
      }
   }

   static final class Projection extends VehicleDrivePath.Sample {
      final float lateralDistance;

      Projection(float var1, float var2, float var3, float var4, float var5, int var6, int var7, int var8, float var9, float var10) {
         super(var1, var2, var3, var4, var5, var6, var7, var8, var9);
         this.lateralDistance = var10;
      }
   }

   static class Sample {
      final float x;
      final float y;
      final float z;
      final float tangentX;
      final float tangentY;
      final int segmentIndex;
      final int sourceSegmentIndex;
      final int sourceSegmentEndIndex;
      final float routeDistance;

      Sample(float var1, float var2, float var3, float var4, float var5, int var6, int var7, int var8, float var9) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.tangentX = var4;
         this.tangentY = var5;
         this.segmentIndex = var6;
         this.sourceSegmentIndex = var7;
         this.sourceSegmentEndIndex = var8;
         this.routeDistance = var9;
      }
   }
}
