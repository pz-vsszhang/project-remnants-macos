package npcfw.vehicle;

final class VehicleRoadModel {
   private static final float SAMPLE_STEP = 0.5F;
   private static final float MAX_EXTENT = 7.0F;
   private static final float MIN_ROAD_WIDTH = 1.7F;
   private static final float MAX_CENTER_SHIFT = 3.2F;

   private VehicleRoadModel() {
   }

   static VehicleRoadModel.LaneSample sample(float var0, float var1, float var2, float var3, float var4) {
      VehicleRoadModel.Direction var5 = normalize(var3, var4);
      float var6 = -var5.y;
      float var7 = var5.x;
      float var8 = roadExtent(var0, var1, var2, var6, var7);
      float var9 = roadExtent(var0, var1, var2, -var6, -var7);
      float var10 = var8 + var9;
      if (var10 < 1.7F) {
         return new VehicleRoadModel.LaneSample(var0, var1, var2, var5.x, var5.y, var6, var7, var8, var9, 0.0F, false);
      } else {
         float var11 = clamp((var8 - var9) * 0.5F, -3.2F, 3.2F);
         float var12 = var0 + var6 * var11;
         float var13 = var1 + var7 * var11;
         if (!VehicleRoadPath.isTrustedRoadPoint(var12, var13, var2)) {
            var12 = var0;
            var13 = var1;
            var11 = 0.0F;
         }

         return new VehicleRoadModel.LaneSample(var12, var13, var2, var5.x, var5.y, var6, var7, var8, var9, var11, true);
      }
   }

   static boolean corridorSafe(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = var3 - var0;
      float var7 = var4 - var1;
      float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
      if (var8 < 0.3F) {
         return VehicleRoadPath.isTrustedRoadPoint(var3, var4, var2);
      } else {
         float var9 = var6 / var8;
         float var10 = var7 / var8;
         float var11 = -var10;
         float var12 = var9;
         int var13 = Math.max(3, (int)Math.ceil(var8 / 0.85F));

         for (int var14 = 1; var14 <= var13; var14++) {
            float var15 = (float)var14 / var13;
            float var16 = var0 + var6 * var15;
            float var17 = var1 + var7 * var15;
            if (!VehicleRoadPath.isTrustedRoadPoint(var16, var17, var2)) {
               return false;
            }

            if (!VehicleRoadPath.isTrustedRoadPoint(var16 + var11 * var5, var17 + var12 * var5, var2)) {
               return false;
            }

            if (!VehicleRoadPath.isTrustedRoadPoint(var16 - var11 * var5, var17 - var12 * var5, var2)) {
               return false;
            }
         }

         return true;
      }
   }

   private static float roadExtent(float var0, float var1, float var2, float var3, float var4) {
      float var5 = 0.0F;

      for (float var6 = 0.5F; var6 <= 7.0F; var6 += 0.5F) {
         float var7 = var0 + var3 * var6;
         float var8 = var1 + var4 * var6;
         if (!VehicleRoadPath.isTrustedRoadPoint(var7, var8, var2)) {
            break;
         }

         var5 = var6;
      }

      return var5;
   }

   private static VehicleRoadModel.Direction normalize(float var0, float var1) {
      float var2 = (float)Math.sqrt(var0 * var0 + var1 * var1);
      return var2 < 0.001F ? new VehicleRoadModel.Direction(1.0F, 0.0F) : new VehicleRoadModel.Direction(var0 / var2, var1 / var2);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Direction {
      final float x;
      final float y;

      Direction(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }
   }

   static final class LaneSample {
      final float centerX;
      final float centerY;
      final float z;
      final float tangentX;
      final float tangentY;
      final float sideX;
      final float sideY;
      final float leftExtent;
      final float rightExtent;
      final float centerShift;
      final boolean valid;

      LaneSample(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, float var10, boolean var11) {
         this.centerX = var1;
         this.centerY = var2;
         this.z = var3;
         this.tangentX = var4;
         this.tangentY = var5;
         this.sideX = var6;
         this.sideY = var7;
         this.leftExtent = var8;
         this.rightExtent = var9;
         this.centerShift = var10;
         this.valid = var11;
      }

      float width() {
         return this.leftExtent + this.rightExtent;
      }
   }
}
