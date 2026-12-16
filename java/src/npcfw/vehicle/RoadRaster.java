package npcfw.vehicle;

final class RoadRaster {
   final int originX;
   final int originY;
   final int z;
   final int width;
   final int height;
   private final boolean[][] road;
   private final int[][] source;
   private final float[][] edgeDistance;
   private final int roadCount;

   private RoadRaster(int var1, int var2, int var3, boolean[][] var4, int[][] var5) {
      this.originX = var1;
      this.originY = var2;
      this.z = var3;
      this.height = var4 != null ? var4.length : 0;
      this.width = this.height > 0 && var4[0] != null ? var4[0].length : 0;
      this.road = copy(var4, this.height, this.width);
      this.source = copy(var5, this.height, this.width);
      this.roadCount = countRoad(this.road);
      this.edgeDistance = buildEdgeDistance(this.road);
   }

   static RoadRaster scan(int var0, int var1, int var2, int var3, int var4) {
      int var5 = Math.max(8, var3);
      int var6 = Math.max(8, var4);
      boolean[][] var7 = new boolean[var6][var5];
      int[][] var8 = new int[var6][var5];

      for (int var9 = 0; var9 < var6; var9++) {
         int var10 = var1 + var9;

         for (int var11 = 0; var11 < var5; var11++) {
            int var12 = var0 + var11;

            try {
               int var13 = VehicleRoadPath.roadDebugSourceAt(var12, var10, var2);
               var8[var9][var11] = var13;
               var7[var9][var11] = isTrustedSource(var13);
            } catch (Throwable var14) {
               var8[var9][var11] = 0;
               var7[var9][var11] = false;
            }
         }
      }

      return new RoadRaster(var0, var1, var2, var7, var8);
   }

   static RoadRaster synthetic(int var0, int var1, int var2, boolean[][] var3) {
      int var4 = var3 != null ? var3.length : 0;
      int var5 = var4 > 0 && var3[0] != null ? var3[0].length : 0;
      int[][] var6 = new int[var4][var5];

      for (int var7 = 0; var7 < var4; var7++) {
         for (int var8 = 0; var8 < var5; var8++) {
            if (var3[var7][var8]) {
               var6[var7][var8] = 1;
            }
         }
      }

      return new RoadRaster(var0, var1, var2, var3, var6);
   }

   boolean isRoadLocal(int var1, int var2) {
      return var1 >= 0 && var2 >= 0 && var1 < this.width && var2 < this.height && this.road[var2][var1];
   }

   boolean isRoadWorld(float var1, float var2) {
      int var3 = (int)Math.floor(var1) - this.originX;
      int var4 = (int)Math.floor(var2) - this.originY;
      return this.isRoadLocal(var3, var4);
   }

   boolean containsWorld(float var1, float var2) {
      return var1 >= this.originX && var2 >= this.originY && var1 < this.originX + this.width && var2 < this.originY + this.height;
   }

   int sourceLocal(int var1, int var2) {
      return var1 >= 0 && var2 >= 0 && var1 < this.width && var2 < this.height ? this.source[var2][var1] : 0;
   }

   float edgeDistanceLocal(int var1, int var2) {
      return var1 >= 0 && var2 >= 0 && var1 < this.width && var2 < this.height ? this.edgeDistance[var2][var1] : 0.0F;
   }

   int roadCount() {
      return this.roadCount;
   }

   boolean[][] copyRoadMask() {
      return copy(this.road, this.height, this.width);
   }

   private static boolean isTrustedSource(int var0) {
      return var0 == 1 || var0 == 3 || var0 == 5 || var0 == 6 || var0 == 4;
   }

   private static float[][] buildEdgeDistance(boolean[][] var0) {
      int var1 = var0 != null ? var0.length : 0;
      int var2 = var1 > 0 ? var0[0].length : 0;
      float[][] var3 = new float[var1][var2];
      float var4 = var2 + var1 + 8.0F;

      for (int var5 = 0; var5 < var1; var5++) {
         for (int var6 = 0; var6 < var2; var6++) {
            if (!var0[var5][var6]) {
               var3[var5][var6] = 0.0F;
            } else {
               boolean var7 = var6 == 0 || var5 == 0 || var6 == var2 - 1 || var5 == var1 - 1;
               if (!var7) {
                  for (int var8 = -1; var8 <= 1 && !var7; var8++) {
                     for (int var9 = -1; var9 <= 1; var9++) {
                        if ((var9 != 0 || var8 != 0) && !var0[var5 + var8][var6 + var9]) {
                           var7 = true;
                           break;
                        }
                     }
                  }
               }

               var3[var5][var6] = var7 ? 0.5F : var4;
            }
         }
      }

      for (int var10 = 0; var10 < var1; var10++) {
         for (int var12 = 0; var12 < var2; var12++) {
            if (var0[var10][var12]) {
               float var14 = var3[var10][var12];
               if (var12 > 0) {
                  var14 = Math.min(var14, var3[var10][var12 - 1] + 1.0F);
               }

               if (var10 > 0) {
                  var14 = Math.min(var14, var3[var10 - 1][var12] + 1.0F);
               }

               if (var12 > 0 && var10 > 0) {
                  var14 = Math.min(var14, var3[var10 - 1][var12 - 1] + 1.4142135F);
               }

               if (var12 + 1 < var2 && var10 > 0) {
                  var14 = Math.min(var14, var3[var10 - 1][var12 + 1] + 1.4142135F);
               }

               var3[var10][var12] = var14;
            }
         }
      }

      for (int var11 = var1 - 1; var11 >= 0; var11--) {
         for (int var13 = var2 - 1; var13 >= 0; var13--) {
            if (var0[var11][var13]) {
               float var15 = var3[var11][var13];
               if (var13 + 1 < var2) {
                  var15 = Math.min(var15, var3[var11][var13 + 1] + 1.0F);
               }

               if (var11 + 1 < var1) {
                  var15 = Math.min(var15, var3[var11 + 1][var13] + 1.0F);
               }

               if (var13 + 1 < var2 && var11 + 1 < var1) {
                  var15 = Math.min(var15, var3[var11 + 1][var13 + 1] + 1.4142135F);
               }

               if (var13 > 0 && var11 + 1 < var1) {
                  var15 = Math.min(var15, var3[var11 + 1][var13 - 1] + 1.4142135F);
               }

               var3[var11][var13] = var15;
            }
         }
      }

      return var3;
   }

   private static int countRoad(boolean[][] var0) {
      int var1 = 0;
      if (var0 == null) {
         return var1;
      } else {
         for (int var2 = 0; var2 < var0.length; var2++) {
            if (var0[var2] != null) {
               for (int var3 = 0; var3 < var0[var2].length; var3++) {
                  if (var0[var2][var3]) {
                     var1++;
                  }
               }
            }
         }

         return var1;
      }
   }

   private static boolean[][] copy(boolean[][] var0, int var1, int var2) {
      boolean[][] var3 = new boolean[Math.max(0, var1)][Math.max(0, var2)];
      if (var0 == null) {
         return var3;
      } else {
         for (int var4 = 0; var4 < var3.length && var4 < var0.length; var4++) {
            if (var0[var4] != null) {
               System.arraycopy(var0[var4], 0, var3[var4], 0, Math.min(var3[var4].length, var0[var4].length));
            }
         }

         return var3;
      }
   }

   private static int[][] copy(int[][] var0, int var1, int var2) {
      int[][] var3 = new int[Math.max(0, var1)][Math.max(0, var2)];
      if (var0 == null) {
         return var3;
      } else {
         for (int var4 = 0; var4 < var3.length && var4 < var0.length; var4++) {
            if (var0[var4] != null) {
               System.arraycopy(var0[var4], 0, var3[var4], 0, Math.min(var3[var4].length, var0[var4].length));
            }
         }

         return var3;
      }
   }
}
