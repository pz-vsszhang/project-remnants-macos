package npcfw.vehicle;

final class VehicleDrivingLine {
   private static final float DEFAULT_HALF_WIDTH = 0.9F;
   private static final float DEFAULT_REAR_AXLE_OFFSET = -0.55F;

   private VehicleDrivingLine() {
   }

   static float guideX(float var0, float var1, float var2, VehicleAccess.VehicleGeometry var3) {
      return var0 + var1 * rearAxleOffset(var3) + var2 * halfWidth(var3);
   }

   static float guideY(float var0, float var1, float var2, VehicleAccess.VehicleGeometry var3) {
      return var0 + var2 * rearAxleOffset(var3) - var1 * halfWidth(var3);
   }

   static float bodyCenterX(float var0, float var1, float var2, VehicleAccess.VehicleGeometry var3) {
      return var0 - var1 * rearAxleOffset(var3) - var2 * halfWidth(var3);
   }

   static float bodyCenterY(float var0, float var1, float var2, VehicleAccess.VehicleGeometry var3) {
      return var0 - var2 * rearAxleOffset(var3) + var1 * halfWidth(var3);
   }

   static VehicleDrivingLine.Pose bodyPose(VehicleRoadPath.Waypoint var0, VehicleRoadPath.Waypoint var1, float var2, VehicleAccess.VehicleGeometry var3) {
      if (var2 <= 0.0F && Float.isFinite(var0.bodyHeading)) {
         return new VehicleDrivingLine.Pose(var0.bodyX, var0.bodyY, (float)Math.cos(var0.bodyHeading), (float)Math.sin(var0.bodyHeading));
      } else if (var2 >= 1.0F && Float.isFinite(var1.bodyHeading)) {
         return new VehicleDrivingLine.Pose(var1.bodyX, var1.bodyY, (float)Math.cos(var1.bodyHeading), (float)Math.sin(var1.bodyHeading));
      } else if (Float.isFinite(var0.bodyHeading) && Float.isFinite(var1.bodyHeading)) {
         float var11 = (float)Math.atan2(Math.sin(var1.bodyHeading - var0.bodyHeading), Math.cos(var1.bodyHeading - var0.bodyHeading));
         float var12 = var0.bodyHeading + var11 * var2;
         return new VehicleDrivingLine.Pose(
            var0.bodyX + (var1.bodyX - var0.bodyX) * var2, var0.bodyY + (var1.bodyY - var0.bodyY) * var2, (float)Math.cos(var12), (float)Math.sin(var12)
         );
      } else {
         float var4 = var1.x - var0.x;
         float var5 = var1.y - var0.y;
         float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         float var7 = var6 > 0.001F ? var4 / var6 : 1.0F;
         float var8 = var6 > 0.001F ? var5 / var6 : 0.0F;
         float var9 = var0.x + var4 * var2;
         float var10 = var0.y + var5 * var2;
         return new VehicleDrivingLine.Pose(bodyCenterX(var9, var7, var8, var3), bodyCenterY(var10, var7, var8, var3), var7, var8);
      }
   }

   private static float halfWidth(VehicleAccess.VehicleGeometry var0) {
      return var0 != null ? var0.halfWidth : 0.9F;
   }

   private static float rearAxleOffset(VehicleAccess.VehicleGeometry var0) {
      return var0 != null ? var0.rearAxleOffset : -0.55F;
   }

   static final class Pose {
      final float x;
      final float y;
      final float forwardX;
      final float forwardY;

      Pose(float var1, float var2, float var3, float var4) {
         this.x = var1;
         this.y = var2;
         this.forwardX = var3;
         this.forwardY = var4;
      }
   }
}
