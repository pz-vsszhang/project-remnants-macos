package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class VehicleZombieField {
   private static final float CLUSTER_FORWARD = 3.4F;
   private static final float CLUSTER_LATERAL = 2.8F;
   private static final float MAX_CLUSTER_DISTANCE_SQ = 15.210001F;
   private static final float ZOMBIE_RADIUS = 0.9F;
   private static final float GAP_MARGIN = 0.22F;
   private static final float MAX_OFFSET = 6.6F;
   private static final int MAX_CLUSTER_SAMPLES = 64;

   private VehicleZombieField() {
   }

   static VehicleZombieField.Analysis analyze(List<VehicleZombieField.Sample> var0, float var1, float var2, float var3) {
      if (var0 != null && !var0.isEmpty()) {
         int var4 = nearest(var0, var1, var2);
         if (var4 < 0) {
            return VehicleZombieField.Analysis.EMPTY;
         } else {
            int var5 = Math.min(var0.size(), 64);
            boolean[] var6 = new boolean[var5];
            int[] var7 = new int[var5];
            int var8 = 0;
            int var9 = 0;
            var6[var4] = true;
            var7[var9++] = var4;

            while (var8 < var9) {
               VehicleZombieField.Sample var10 = (VehicleZombieField.Sample)var0.get(var7[var8++]);

               for (int var11 = 0; var11 < var5; var11++) {
                  if (!var6[var11]) {
                     VehicleZombieField.Sample var12 = (VehicleZombieField.Sample)var0.get(var11);
                     float var13 = var12.forward - var10.forward;
                     float var14 = var12.lateral - var10.lateral;
                     if (!(Math.abs(var13) > 3.4F) && !(Math.abs(var14) > 2.8F) && !(var13 * var13 + var14 * var14 > 15.210001F)) {
                        var6[var11] = true;
                        var7[var9++] = var11;
                     }
                  }
               }
            }

            float var23 = Math.max(0.72F, var3) + 0.9F + 0.22F;
            ArrayList<Interval> var24 = new ArrayList();
            int var25 = 0;
            float var26 = Float.MAX_VALUE;
            float var27 = -Float.MAX_VALUE;

            for (int var15 = 0; var15 < var5; var15++) {
               if (var6[var15]) {
                  VehicleZombieField.Sample var16 = (VehicleZombieField.Sample)var0.get(var15);
                  var26 = Math.min(var26, var16.lateral);
                  var27 = Math.max(var27, var16.lateral);
                  if (Math.abs(var16.lateral) <= Math.max(0.72F, var3) + 0.9F) {
                     var25++;
                  }

                  var24.add(new VehicleZombieField.Interval(var16.lateral - var23, var16.lateral + var23));
               }
            }

            var24.sort(Comparator.comparingDouble(var0x -> var0x.minimum));
            ArrayList<VehicleZombieField.Interval> var28 = merge(var24);
            ArrayList<Float> var29 = new ArrayList();

            for (VehicleZombieField.Interval var18 : var28) {
               add(var29, var18.minimum - 0.22F);
               add(var29, var18.maximum + 0.22F);
            }

            for (int var30 = 1; var30 < var28.size(); var30++) {
               VehicleZombieField.Interval var32 = (VehicleZombieField.Interval)var28.get(var30 - 1);
               VehicleZombieField.Interval var19 = (VehicleZombieField.Interval)var28.get(var30);
               if (var19.minimum - var32.maximum >= var23 * 2.0F) {
                  add(var29, (var32.maximum + var19.minimum) * 0.5F);
               }
            }

            float[] var31 = new float[]{
               -0.35F, 0.35F, -1.15F, 1.15F, -1.55F, 1.55F, -1.95F, 1.95F, -2.45F, 2.45F, -3.0F, 3.0F, -3.8F, 3.8F, -4.8F, 4.8F, -5.8F, 5.8F
            };

            for (float var21 : var31) {
               add(var29, var21);
            }

            var29.sort(Comparator.comparingDouble(Math::abs));
            float var34 = var9 > 0 ? var27 - var26 + 1.8F : 0.0F;
            boolean var36 = var9 >= 4 && (var25 >= 2 || var34 >= Math.max(2.2F, var3 * 2.0F)) || var25 >= 5;
            float[] var37 = new float[var29.size()];

            for (int var38 = 0; var38 < var29.size(); var38++) {
               var37[var38] = (Float)var29.get(var38);
            }

            return new VehicleZombieField.Analysis(var9, var25, var34, var36, var37);
         }
      } else {
         return VehicleZombieField.Analysis.EMPTY;
      }
   }

   static float controlledContactSpeedCap(int var0, int var1) {
      int var2 = Math.max(1, var1);
      if (var0 <= 2 && var2 == 1) {
         return 28.0F;
      } else {
         float var3 = var2 == 1 ? 12.0F : (var2 == 2 ? 9.0F : 7.0F);
         if (var0 >= 8) {
            var3 = Math.min(var3, 7.0F);
         }

         return var3;
      }
   }

   private static int nearest(List<VehicleZombieField.Sample> var0, float var1, float var2) {
      int var3 = -1;
      float var4 = Float.MAX_VALUE;
      int var5 = Math.min(var0.size(), 64);

      for (int var6 = 0; var6 < var5; var6++) {
         VehicleZombieField.Sample var7 = (VehicleZombieField.Sample)var0.get(var6);
         float var8 = var7.forward - var1;
         float var9 = var7.lateral - var2;
         float var10 = var8 * var8 + var9 * var9;
         if (var10 < var4) {
            var4 = var10;
            var3 = var6;
         }
      }

      return var3;
   }

   private static ArrayList<VehicleZombieField.Interval> merge(List<VehicleZombieField.Interval> var0) {
      ArrayList var1 = new ArrayList();

      for (VehicleZombieField.Interval var3 : var0) {
         if (var1.isEmpty()) {
            var1.add(var3);
         } else {
            VehicleZombieField.Interval var4 = (VehicleZombieField.Interval)var1.get(var1.size() - 1);
            if (var3.minimum <= var4.maximum + 0.05F) {
               var4.maximum = Math.max(var4.maximum, var3.maximum);
            } else {
               var1.add(var3);
            }
         }
      }

      return var1;
   }

   private static void add(List<Float> var0, float var1) {
      if (Float.isFinite(var1) && !(Math.abs(var1) < 0.3F) && !(Math.abs(var1) > 6.6F)) {
         for (Float var3 : var0) {
            if (Math.abs(var3 - var1) < 0.12F) {
               return;
            }
         }

         var0.add(var1);
      }
   }

   static final class Analysis {
      static final VehicleZombieField.Analysis EMPTY = new VehicleZombieField.Analysis(0, 0, 0.0F, false, new float[0]);
      final int clusterSize;
      final int corridorCount;
      final float lateralSpan;
      final boolean denseBlockage;
      final float[] gapOffsets;

      Analysis(int var1, int var2, float var3, boolean var4, float[] var5) {
         this.clusterSize = var1;
         this.corridorCount = var2;
         this.lateralSpan = var3;
         this.denseBlockage = var4;
         this.gapOffsets = var5;
      }
   }

   private static final class Interval {
      final float minimum;
      float maximum;

      Interval(float var1, float var2) {
         this.minimum = var1;
         this.maximum = var2;
      }
   }

   static final class Sample {
      final float forward;
      final float lateral;

      Sample(float var1, float var2) {
         this.forward = var1;
         this.lateral = var2;
      }
   }
}
