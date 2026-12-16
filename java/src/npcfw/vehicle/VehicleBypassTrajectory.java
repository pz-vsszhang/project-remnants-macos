package npcfw.vehicle;

import java.util.ArrayList;

final class VehicleBypassTrajectory {
   private static final float PROFILE_CRUISE_KMH = 140.0F;
   private static final float BYPASS_LATERAL_ACCELERATION_MPS2 = 3.0F;
   private static final float MIN_TRACKING_SPEED_KMH = 12.0F;
   private static final float APPROACH_DECELERATION_MPS2 = 2.65F;
   private static final float EXIT_ACCELERATION_MPS2 = 2.8F;
   private static final float CURVATURE_SAMPLE_SPAN = 3.0F;
   private static final float PROGRESS_ADVANCE_FACTOR = 0.88F;
   private final VehicleDrivePath path;
   private final float[] speedEnvelope;
   private final float approachEndDistance;
   private final float passEndDistance;
   private final float[] xs;
   private final float[] ys;
   private final float z;

   private VehicleBypassTrajectory(VehicleDrivePath var1, float[] var2, float var3, float var4, float[] var5, float[] var6, float var7) {
      this.path = var1;
      this.speedEnvelope = var2;
      this.approachEndDistance = var3;
      this.passEndDistance = var4;
      this.xs = var5;
      this.ys = var6;
      this.z = var7;
   }

   static VehicleBypassTrajectory create(float[] var0, float[] var1, float var2, int var3, int var4, float var5) {
      return create(var0, var1, var2, var3, var4, var5, 3.0F);
   }

   static VehicleBypassTrajectory create(float[] var0, float[] var1, float var2, int var3, int var4, float var5, float var6) {
      if (var0 != null && var1 != null && var0.length == var1.length && var0.length >= 2) {
         ArrayList var7 = new ArrayList(var0.length);
         float[] var8 = new float[var0.length];
         float var9 = 0.0F;

         for (int var10 = 0; var10 < var0.length; var10++) {
            var7.add(new VehicleRoadPath.Waypoint(var0[var10], var1[var10], var2));
            if (var10 > 0) {
               float var11 = var0[var10] - var0[var10 - 1];
               float var12 = var1[var10] - var1[var10 - 1];
               var9 += (float)Math.sqrt(var11 * var11 + var12 * var12);
               var8[var10] = var9;
            }
         }

         VehicleDrivePath var18 = VehicleDrivePath.fromRoute(new VehicleRoadPath.Route(var7, true, true));
         if (var18 != null && var18.size() >= 2) {
            int var19 = clamp(var3, 0, var8.length - 1);
            int var20 = clamp(var4, var19, var8.length - 1);
            float var13 = var8[var19];
            float var14 = var8[var20];
            float[] var15 = trackingSpeedEnvelope(var18, var6);
            if (var5 > 0.0F && var15.length > 0) {
               for (int var16 = 0; var16 < var15.length; var16++) {
                  float var17 = Math.min(var18.totalLength(), var16 * 2.0F);
                  if (var17 <= var14 + 0.01F) {
                     var15[var16] = Math.min(var15[var16], var5);
                  }
               }
            }

            propagateBrakingEnvelope(var15);
            propagateExitAcceleration(var15);
            return new VehicleBypassTrajectory(var18, var15, var13, var14, (float[])var0.clone(), (float[])var1.clone(), var2);
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   VehicleDrivePath.Projection project(float var1, float var2, float var3, boolean var4, float var5, int var6) {
      VehicleDrivePath.Projection var7 = this.path.project(var1, var2, var3, var4, var5, var6);
      if (var7 != null && var4 && !(var5 <= 0.0F)) {
         float var8 = Math.min(this.path.totalLength(), var3 + var5 * 0.88F);
         if (var7.routeDistance + 0.01F >= var8) {
            return var7;
         } else {
            VehicleDrivePath.Sample var9 = this.path.sample(var8, var7.segmentIndex);
            return projectionAt(var9, var1, var2);
         }
      } else {
         return var7;
      }
   }

   VehicleDrivePath.Sample target(float var1, float var2, int var3) {
      return this.target(var1, var2, var3, Float.NaN, Float.NaN);
   }

   VehicleDrivePath.Sample target(float var1, float var2, int var3, float var4, float var5) {
      float var6 = this.path.bendLookaheadDistance(var1, var2);
      float var7 = Math.min(this.path.totalLength(), var1 + var6);
      VehicleDrivePath.Sample var8 = this.path.sample(var7, var3);
      if (var8 != null && Float.isFinite(var4) && Float.isFinite(var5)) {
         VehicleDrivePath.Sample var9 = this.path.sample(var1, var3);
         if (var9 == null) {
            return var8;
         } else {
            float var10 = clamp(1.8F + Math.max(0.0F, var2) * 0.025F, 2.0F, 4.2F);

            for (int var11 = 0; var11 < 3 && var7 < this.path.totalLength() - 0.01F; var11++) {
               float var12 = (var8.x - var4) * var9.tangentX + (var8.y - var5) * var9.tangentY;
               if (var12 >= var10) {
                  break;
               }

               var7 = Math.min(this.path.totalLength(), var7 + var10 - var12 + 0.5F);
               var8 = this.path.sample(var7, var8.segmentIndex);
               if (var8 == null) {
                  return null;
               }
            }

            return var8;
         }
      } else {
         return var8;
      }
   }

   float speedCap(float var1) {
      float var2 = this.path.curveSpeedAt(this.speedEnvelope, var1, 140.0F);
      return var2 >= 139.0F ? 0.0F : var2;
   }

   float curvatureAt(float var1) {
      return directCurvature(this.path, var1);
   }

   float minimumSpeedCap() {
      float var1 = 140.0F;

      for (float var5 : this.speedEnvelope) {
         var1 = Math.min(var1, var5);
      }

      return var1;
   }

   VehicleBypassState.Phase phaseAt(float var1) {
      if (var1 < this.approachEndDistance) {
         return VehicleBypassState.Phase.APPROACH;
      } else {
         return var1 < this.passEndDistance ? VehicleBypassState.Phase.PASS : VehicleBypassState.Phase.REJOIN;
      }
   }

   float totalLength() {
      return this.path.totalLength();
   }

   boolean passedEnd(float var1, float var2, float var3) {
      if (var3 < this.passEndDistance) {
         return false;
      } else {
         VehicleDrivePath.Sample var4 = this.path.sample(this.path.totalLength(), Math.max(0, this.path.size() - 2));
         if (var4 == null) {
            return false;
         } else {
            float var5 = (var1 - var4.x) * var4.tangentX + (var2 - var4.y) * var4.tangentY;
            return var5 >= -0.15F;
         }
      }
   }

   int size() {
      return this.xs.length;
   }

   float pointX(int var1) {
      return this.xs[clamp(var1, 0, this.xs.length - 1)];
   }

   float pointY(int var1) {
      return this.ys[clamp(var1, 0, this.ys.length - 1)];
   }

   float pointZ() {
      return this.z;
   }

   private static void propagateBrakingEnvelope(float[] var0) {
      if (var0 != null) {
         for (int var1 = var0.length - 2; var1 >= 0; var1--) {
            float var2 = var0[var1 + 1] / 3.6F;
            float var3 = (float)Math.sqrt(var2 * var2 + 10.6F) * 3.6F;
            var0[var1] = Math.min(var0[var1], var3);
         }
      }
   }

   private static void propagateExitAcceleration(float[] var0) {
      if (var0 != null) {
         for (int var1 = 1; var1 < var0.length; var1++) {
            float var2 = var0[var1 - 1] / 3.6F;
            float var3 = (float)Math.sqrt(var2 * var2 + 11.2F) * 3.6F;
            var0[var1] = Math.min(var0[var1], var3);
         }
      }
   }

   private static float[] trackingSpeedEnvelope(VehicleDrivePath var0, float var1) {
      if (var0 != null && var0.size() >= 2) {
         int var2 = Math.max(2, (int)Math.ceil(var0.totalLength() / 2.0F) + 1);
         float[] var3 = new float[var2];

         for (int var4 = 0; var4 < var2; var4++) {
            float var5 = var4 == var2 - 1 ? var0.totalLength() : Math.min(var0.totalLength(), var4 * 2.0F);
            float var6 = directCurvature(var0, var5);
            if (var6 <= 0.0015F) {
               var3[var4] = 140.0F;
            } else {
               float var7 = (float)Math.sqrt(Math.max(0.5F, var1) / var6) * 3.6F;
               var3[var4] = clamp(var7, 12.0F, 140.0F);
            }
         }

         return var3;
      } else {
         return new float[0];
      }
   }

   private static float directCurvature(VehicleDrivePath var0, float var1) {
      VehicleDrivePath.Sample var2 = var0.sample(var1 - 3.0F, 0);
      VehicleDrivePath.Sample var3 = var0.sample(var1, var2 != null ? var2.segmentIndex : 0);
      VehicleDrivePath.Sample var4 = var0.sample(var1 + 3.0F, var3 != null ? var3.segmentIndex : 0);
      if (var2 != null && var3 != null && var4 != null) {
         float var5 = var3.x - var2.x;
         float var6 = var3.y - var2.y;
         float var7 = var4.x - var2.x;
         float var8 = var4.y - var2.y;
         float var9 = var4.x - var3.x;
         float var10 = var4.y - var3.y;
         float var11 = length(var5, var6);
         float var12 = length(var7, var8);
         float var13 = length(var9, var10);
         float var14 = var11 * var12 * var13;
         return var14 < 0.025F ? 0.0F : Math.abs(2.0F * (var5 * var8 - var6 * var7) / var14);
      } else {
         return 0.0F;
      }
   }

   private static VehicleDrivePath.Projection projectionAt(VehicleDrivePath.Sample var0, float var1, float var2) {
      if (var0 == null) {
         return null;
      } else {
         float var3 = var1 - var0.x;
         float var4 = var2 - var0.y;
         return new VehicleDrivePath.Projection(
            var0.x,
            var0.y,
            var0.z,
            var0.tangentX,
            var0.tangentY,
            var0.segmentIndex,
            var0.sourceSegmentIndex,
            var0.sourceSegmentEndIndex,
            var0.routeDistance,
            (float)Math.sqrt(var3 * var3 + var4 * var4)
         );
      }
   }

   private static float length(float var0, float var1) {
      return (float)Math.sqrt(var0 * var0 + var1 * var1);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static int clamp(int var0, int var1, int var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
