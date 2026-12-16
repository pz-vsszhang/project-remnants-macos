package npcfw.vehicle;

final class VehicleBendProfile {
   static final float SAMPLE_SPACING = 2.0F;
   private static final float CURVATURE_SPAN = 6.0F;
   private static final float MIN_USEFUL_CURVATURE = 0.006F;
   private static final float LOOKAHEAD_CURVATURE = 0.014F;
   private static final float LATERAL_ACCELERATION_MPS2 = 6.4F;
   private static final float APPROACH_DECELERATION_MPS2 = 3.1F;
   private final VehicleDrivePath path;
   private final float[] distances;
   private final float[] signedCurvatures;

   private VehicleBendProfile(VehicleDrivePath var1, float[] var2, float[] var3) {
      this.path = var1;
      this.distances = var2;
      this.signedCurvatures = var3;
   }

   static VehicleBendProfile build(VehicleDrivePath var0) {
      float var1 = var0 != null ? var0.totalLength() : 0.0F;
      int var2 = Math.max(2, (int)Math.ceil(var1 / 2.0F) + 1);
      float[] var3 = new float[var2];
      float[] var4 = new float[var2];

      for (int var5 = 0; var5 < var2; var5++) {
         float var6 = var5 == var2 - 1 ? var1 : Math.min(var1, var5 * 2.0F);
         var3[var5] = var6;
         var4[var5] = measuredCurvature(var0, var6);
      }

      float[] var13 = new float[var2];

      for (int var14 = 0; var14 < var2; var14++) {
         float var7 = 0.0F;
         float var8 = 0.0F;
         float var9 = 0.0F;

         for (int var10 = -2; var10 <= 2; var10++) {
            int var11 = clamp(var14 + var10, 0, var2 - 1);
            float var12 = 3.0F - Math.abs(var10);
            var7 += var4[var11] * var12;
            var8 += Math.abs(var4[var11]) * var12;
            var9 += var12;
         }

         if (!(var8 < 1.0E-4F)) {
            float var15 = Math.abs(var7) / var8;
            float var16 = clamp((var15 - 0.18F) / 0.62F, 0.0F, 1.0F);
            var13[var14] = var7 / var9 * var16;
         }
      }

      return new VehicleBendProfile(var0, var3, var13);
   }

   float curvatureAt(float var1) {
      return Math.abs(this.signedCurvatureAt(var1));
   }

   float signedCurvatureAt(float var1) {
      if (this.signedCurvatures.length == 0) {
         return 0.0F;
      } else {
         float var2 = clamp(var1, 0.0F, this.distances.length > 0 ? this.distances[this.distances.length - 1] : 0.0F);
         int var3 = Math.min(this.signedCurvatures.length - 1, Math.max(0, (int)Math.floor(var2 / 2.0F)));
         int var4 = Math.min(this.signedCurvatures.length - 1, var3 + 1);
         float var5 = this.distances[var4] - this.distances[var3];
         float var6 = var5 > 1.0E-4F ? (var2 - this.distances[var3]) / var5 : 0.0F;
         return this.signedCurvatures[var3] + (this.signedCurvatures[var4] - this.signedCurvatures[var3]) * var6;
      }
   }

   float lookaheadDistance(float var1, float var2) {
      float var3 = straightLookaheadDistance(var2);
      float var4 = this.maximumCurvature(Math.max(0.0F, var1 - 2.0F), var1 + 6.0F);
      float var5 = var3;
      if (var4 > 0.006F) {
         float var6 = 4.8F + 0.18F / var4;
         var5 = Math.min(var3, clamp(var6, 6.0F, var3));
      }

      float var8 = this.firstCurveDistance(var1, var1 + var3);
      if (var8 < Float.MAX_VALUE) {
         float var7 = var8 + 6.0F + 2.0F;
         var5 = Math.min(var5, clamp(var7, 6.0F, var3));
      }

      return clamp(var5, 6.0F, var3);
   }

   float[] speedEnvelope(float var1, float var2) {
      float var3 = Math.max(0.0F, var1);
      float var4 = clamp(var2, 0.65F, 1.15F);
      float[] var5 = new float[this.signedCurvatures.length];

      for (int var6 = 0; var6 < var5.length; var6++) {
         float var7 = Math.abs(this.signedCurvatures[var6]);
         var5[var6] = speedForCurvature(var7, var3, var4);
      }

      for (int var10 = var5.length - 2; var10 >= 0; var10--) {
         float var11 = Math.max(0.01F, this.distances[var10 + 1] - this.distances[var10]);
         float var8 = var5[var10 + 1] / 3.6F;
         float var9 = (float)Math.sqrt(var8 * var8 + 6.2F * var11);
         var5[var10] = Math.min(var5[var10], var9 * 3.6F);
      }

      return var5;
   }

   float speedAt(float[] var1, float var2, float var3) {
      if (var1 != null && var1.length != 0) {
         float var4 = clamp(var2, 0.0F, this.distances.length > 0 ? this.distances[this.distances.length - 1] : 0.0F);
         int var5 = Math.min(var1.length - 1, Math.max(0, (int)Math.floor(var4 / 2.0F)));
         int var6 = Math.min(var1.length - 1, var5 + 1);
         float var7 = this.distances[var6] - this.distances[var5];
         float var8 = var7 > 1.0E-4F ? (var4 - this.distances[var5]) / var7 : 0.0F;
         return var1[var5] + (var1[var6] - var1[var5]) * var8;
      } else {
         return var3;
      }
   }

   static float straightLookaheadDistance(float var0) {
      return clamp(4.0F + Math.max(0.0F, var0) * 0.18F, 5.0F, 11.0F);
   }

   private float firstCurveDistance(float var1, float var2) {
      if (this.signedCurvatures.length == 0) {
         return Float.MAX_VALUE;
      } else {
         int var3 = clamp((int)Math.floor(var1 / 2.0F), 0, this.signedCurvatures.length - 1);
         int var4 = clamp((int)Math.ceil(var2 / 2.0F), var3, this.signedCurvatures.length - 1);

         for (int var5 = var3; var5 <= var4; var5++) {
            if (Math.abs(this.signedCurvatures[var5]) >= 0.014F) {
               return Math.max(0.0F, this.distances[var5] - var1);
            }
         }

         return Float.MAX_VALUE;
      }
   }

   private float maximumCurvature(float var1, float var2) {
      if (this.signedCurvatures.length == 0) {
         return 0.0F;
      } else {
         int var3 = clamp((int)Math.floor(var1 / 2.0F), 0, this.signedCurvatures.length - 1);
         int var4 = clamp((int)Math.ceil(var2 / 2.0F), var3, this.signedCurvatures.length - 1);
         float var5 = 0.0F;

         for (int var6 = var3; var6 <= var4; var6++) {
            var5 = Math.max(var5, Math.abs(this.signedCurvatures[var6]));
         }

         return var5;
      }
   }

   static float speedForCurvature(float var0, float var1, float var2) {
      if (!(var0 <= 0.006F) && !(var1 <= 0.0F)) {
         float var3 = (float)Math.sqrt(6.4F / Math.max(var0, 1.0E-4F)) * 3.6F * var2;
         return clamp(var3, 18.0F * var2, var1);
      } else {
         return var1;
      }
   }

   private static float measuredCurvature(VehicleDrivePath var0, float var1) {
      if (var0 == null || var0.size() < 3) {
         return 0.0F;
      } else if (isNearLinearRaster(var0, var1)) {
         return 0.0F;
      } else {
         VehicleDrivePath.Sample var2 = var0.sample(var1 - 6.0F, 0);
         VehicleDrivePath.Sample var3 = var0.sample(var1, var2 != null ? var2.segmentIndex : 0);
         VehicleDrivePath.Sample var4 = var0.sample(var1 + 6.0F, var3 != null ? var3.segmentIndex : 0);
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
            return var14 < 0.05F ? 0.0F : 2.0F * (var5 * var8 - var6 * var7) / var14;
         } else {
            return 0.0F;
         }
      }
   }

   private static boolean isNearLinearRaster(VehicleDrivePath var0, float var1) {
      float var2 = Math.max(0.0F, var1 - 12.0F);
      float var3 = Math.min(var0.totalLength(), var1 + 12.0F);
      float var4 = var3 - var2;
      if (var4 < 8.0F) {
         return false;
      } else {
         VehicleDrivePath.Sample var5 = var0.sample(var2, 0);
         VehicleDrivePath.Sample var6 = var0.sample(var3, var5 != null ? var5.segmentIndex : 0);
         if (var5 != null && var6 != null) {
            float var7 = var6.x - var5.x;
            float var8 = var6.y - var5.y;
            float var9 = length(var7, var8);
            if (!(var9 < 7.5F) && !(var4 > var9 * 1.14F)) {
               float var10 = var7 / var9;
               float var11 = var8 / var9;
               float var12 = -Float.MAX_VALUE;
               int var13 = var5.segmentIndex;

               for (float var14 = var2; var14 <= var3 + 0.01F; var14 += 2.0F) {
                  VehicleDrivePath.Sample var15 = var0.sample(Math.min(var14, var3), var13);
                  if (var15 == null) {
                     return false;
                  }

                  var13 = var15.segmentIndex;
                  float var16 = var15.x - var5.x;
                  float var17 = var15.y - var5.y;
                  float var18 = var16 * var10 + var17 * var11;
                  if (var18 + 0.12F < var12) {
                     return false;
                  }

                  var12 = var18;
                  float var19 = Math.abs(var16 * var11 - var17 * var10);
                  if (var19 > 1.05F) {
                     return false;
                  }
               }

               return true;
            } else {
               return false;
            }
         } else {
            return false;
         }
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
