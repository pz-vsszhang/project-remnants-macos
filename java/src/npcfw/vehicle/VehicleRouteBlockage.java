package npcfw.vehicle;

final class VehicleRouteBlockage {
   final float x;
   final float y;
   final int z;
   final float radius;

   VehicleRouteBlockage(float var1, float var2, float var3, float var4) {
      this.x = var1;
      this.y = var2;
      this.z = (int)Math.floor(var3);
      this.radius = clamp(var4, 1.25F, 12.0F);
   }

   boolean blocksSegment(float var1, float var2, float var3, float var4, int var5) {
      if (var5 != this.z) {
         return false;
      } else {
         float var6 = this.radius * this.radius;
         float var7 = distanceSquared(var1, var2, this.x, this.y);
         float var8 = distanceSquared(var3, var4, this.x, this.y);
         return var7 <= var6 ? var8 <= var7 + 0.01F : distanceSquaredToSegment(var1, var2, var3, var4, this.x, this.y) <= var6;
      }
   }

   boolean blocksRoute(VehicleRoadPath.Route var1) {
      if (var1 != null && var1.size() >= 2) {
         for (int var2 = 1; var2 < var1.size(); var2++) {
            VehicleRoadPath.Waypoint var3 = var1.get(var2 - 1);
            VehicleRoadPath.Waypoint var4 = var1.get(var2);
            if (this.blocksSegment(var3.x, var3.y, var4.x, var4.y, (int)Math.floor(var3.z))) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static float distanceSquaredToSegment(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = var2 - var0;
      float var7 = var3 - var1;
      float var8 = var6 * var6 + var7 * var7;
      if (var8 < 1.0E-4F) {
         return distanceSquared(var0, var1, var4, var5);
      } else {
         float var9 = ((var4 - var0) * var6 + (var5 - var1) * var7) / var8;
         var9 = clamp(var9, 0.0F, 1.0F);
         return distanceSquared(var0 + var6 * var9, var1 + var7 * var9, var4, var5);
      }
   }

   private static float distanceSquared(float var0, float var1, float var2, float var3) {
      float var4 = var2 - var0;
      float var5 = var3 - var1;
      return var4 * var4 + var5 * var5;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
