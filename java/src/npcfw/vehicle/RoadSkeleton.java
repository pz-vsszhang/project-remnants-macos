package npcfw.vehicle;

import java.util.ArrayList;
import java.util.List;

final class RoadSkeleton {
   private static final int MAX_THINNING_PASSES = 160;
   private static final int SPUR_PRUNE_LENGTH = 3;
   private static final int[][] NEIGHBORS = new int[][]{{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};

   private RoadSkeleton() {
   }

   static RoadSkeleton.Result extract(RoadRaster var0) {
      if (var0 != null && var0.width != 0 && var0.height != 0) {
         boolean[][] var1 = var0.copyRoadMask();
         thin(var1);
         pruneShortSpurs(var1);
         return new RoadSkeleton.Result(var1);
      } else {
         return new RoadSkeleton.Result(new boolean[0][0]);
      }
   }

   private static void thin(boolean[][] var0) {
      int var1 = var0.length;
      int var2 = var1 > 0 ? var0[0].length : 0;
      if (var2 >= 3 && var1 >= 3) {
         ArrayList var3 = new ArrayList();

         for (int var4 = 0; var4 < 160; var4++) {
            boolean var5 = false;
            var3.clear();

            for (int var6 = 1; var6 < var1 - 1; var6++) {
               for (int var7 = 1; var7 < var2 - 1; var7++) {
                  if (canRemove(var0, var7, var6, true)) {
                     var3.add(new RoadSkeleton.Cell(var7, var6));
                  }
               }
            }

            if (!var3.isEmpty()) {
               var5 = true;
               remove(var0, var3);
            }

            var3.clear();

            for (int var8 = 1; var8 < var1 - 1; var8++) {
               for (int var9 = 1; var9 < var2 - 1; var9++) {
                  if (canRemove(var0, var9, var8, false)) {
                     var3.add(new RoadSkeleton.Cell(var9, var8));
                  }
               }
            }

            if (!var3.isEmpty()) {
               var5 = true;
               remove(var0, var3);
            }

            if (!var5) {
               break;
            }
         }
      }
   }

   private static boolean canRemove(boolean[][] var0, int var1, int var2, boolean var3) {
      if (!var0[var2][var1]) {
         return false;
      } else {
         boolean[] var4 = new boolean[8];
         int var5 = 0;

         for (int var6 = 0; var6 < NEIGHBORS.length; var6++) {
            var4[var6] = var0[var2 + NEIGHBORS[var6][1]][var1 + NEIGHBORS[var6][0]];
            if (var4[var6]) {
               var5++;
            }
         }

         if (var5 >= 2 && var5 <= 6) {
            int var11 = 0;

            for (int var7 = 0; var7 < var4.length; var7++) {
               if (!var4[var7] && var4[(var7 + 1) % var4.length]) {
                  var11++;
               }
            }

            if (var11 != 1) {
               return false;
            } else {
               boolean var12 = var4[0];
               boolean var8 = var4[2];
               boolean var9 = var4[4];
               boolean var10 = var4[6];
               return var3 ? (!var12 || !var8 || !var9) && (!var8 || !var9 || !var10) : (!var12 || !var8 || !var10) && (!var12 || !var9 || !var10);
            }
         } else {
            return false;
         }
      }
   }

   private static void remove(boolean[][] var0, List<RoadSkeleton.Cell> var1) {
      for (RoadSkeleton.Cell var3 : var1) {
         var0[var3.y][var3.x] = false;
      }
   }

   private static void pruneShortSpurs(boolean[][] var0) {
      int var1 = var0.length;
      int var2 = var1 > 0 ? var0[0].length : 0;

      boolean var3;
      do {
         var3 = false;
         boolean[][] var4 = new boolean[var1][var2];

         for (int var5 = 0; var5 < var1; var5++) {
            for (int var6 = 0; var6 < var2; var6++) {
               if (var0[var5][var6] && degree(var0, var6, var5) == 1 && !nearBoundary(var6, var5, var2, var1)) {
                  List var7 = traceSpur(var0, var6, var5, 3);
                  if (!var7.isEmpty() && var7.size() <= 3) {
                     RoadSkeleton.Cell var8 = (RoadSkeleton.Cell)var7.get(var7.size() - 1);
                     if (degree(var0, var8.x, var8.y) >= 3) {
                        for (int var9 = 0; var9 < var7.size() - 1; var9++) {
                           RoadSkeleton.Cell var10 = (RoadSkeleton.Cell)var7.get(var9);
                           var4[var10.y][var10.x] = true;
                        }
                     }
                  }
               }
            }
         }

         for (int var11 = 0; var11 < var1; var11++) {
            for (int var12 = 0; var12 < var2; var12++) {
               if (var4[var11][var12]) {
                  var0[var11][var12] = false;
                  var3 = true;
               }
            }
         }
      } while (var3);
   }

   private static List<RoadSkeleton.Cell> traceSpur(boolean[][] var0, int var1, int var2, int var3) {
      ArrayList var4 = new ArrayList();
      int var5 = Integer.MIN_VALUE;
      int var6 = Integer.MIN_VALUE;
      int var7 = var1;
      int var8 = var2;

      for (int var9 = 0; var9 <= var3; var9++) {
         var4.add(new RoadSkeleton.Cell(var7, var8));
         int var10 = degree(var0, var7, var8);
         if (var9 > 0 && var10 != 2) {
            break;
         }

         RoadSkeleton.Cell var11 = null;

         for (int[] var15 : NEIGHBORS) {
            int var16 = var7 + var15[0];
            int var17 = var8 + var15[1];
            if ((var16 != var5 || var17 != var6) && isSet(var0, var16, var17)) {
               var11 = new RoadSkeleton.Cell(var16, var17);
               break;
            }
         }

         if (var11 == null) {
            break;
         }

         var5 = var7;
         var6 = var8;
         var7 = var11.x;
         var8 = var11.y;
      }

      return var4;
   }

   private static boolean nearBoundary(int var0, int var1, int var2, int var3) {
      return var0 <= 2 || var1 <= 2 || var0 >= var2 - 3 || var1 >= var3 - 3;
   }

   private static boolean isSet(boolean[][] var0, int var1, int var2) {
      return var2 >= 0 && var2 < var0.length && var1 >= 0 && var1 < var0[var2].length && var0[var2][var1];
   }

   private static int degree(boolean[][] var0, int var1, int var2) {
      int var3 = 0;

      for (int[] var7 : NEIGHBORS) {
         if (isSet(var0, var1 + var7[0], var2 + var7[1])) {
            var3++;
         }
      }

      return var3;
   }

   private static final class Cell {
      final int x;
      final int y;

      Cell(int var1, int var2) {
         this.x = var1;
         this.y = var2;
      }
   }

   static final class Result {
      final int width;
      final int height;
      private final boolean[][] pixels;
      private final int count;

      Result(boolean[][] var1) {
         this.height = var1 != null ? var1.length : 0;
         this.width = this.height > 0 && var1[0] != null ? var1[0].length : 0;
         this.pixels = new boolean[this.height][this.width];
         int var2 = 0;

         for (int var3 = 0; var3 < this.height; var3++) {
            if (var1[var3] != null) {
               for (int var4 = 0; var4 < this.width && var4 < var1[var3].length; var4++) {
                  this.pixels[var3][var4] = var1[var3][var4];
                  if (var1[var3][var4]) {
                     var2++;
                  }
               }
            }
         }

         this.count = var2;
      }

      boolean isSkeleton(int var1, int var2) {
         return var1 >= 0 && var2 >= 0 && var1 < this.width && var2 < this.height && this.pixels[var2][var1];
      }

      int degree(int var1, int var2) {
         return this.isSkeleton(var1, var2) ? RoadSkeleton.degree(this.pixels, var1, var2) : 0;
      }

      int count() {
         return this.count;
      }
   }
}
