package npcfw.vehicle;

import java.util.List;
import zombie.debug.LineDrawer;

final class LaneDebugRenderer {
   private static final float DRAW_Z_OFFSET = 0.035F;

   private LaneDebugRenderer() {
   }

   static void draw(LaneGraph var0, float var1, float var2, float var3) {
      if (var0 != null) {
         float var4 = var3 * var3;
         drawSkeleton(var0, var1, var2, var4);

         for (LaneGraph.RoadSegment var6 : var0.segments) {
            drawPathNear(var6.centerline, var1, var2, var4, 0.88F, 0.88F, 0.88F, 0.34F);
         }

         for (LaneGraph.Lane var13 : var0.lanes) {
            float var7 = var13.forward ? 0.12F : 0.12F;
            float var8 = var13.forward ? 1.0F : 0.52F;
            float var9 = var13.forward ? 0.25F : 1.0F;
            drawPathNear(var13.points, var1, var2, var4, var7, var8, var9, 0.84F);
            drawDirectionArrow(var13.points, var1, var2, var4, var7, var8, var9);
         }

         for (LaneGraph.Connector var14 : var0.connectors) {
            if (var14.valid) {
               drawPathNear(var14.points, var1, var2, var4, 1.0F, 0.82F, 0.06F, 0.88F);
            } else {
               drawPathNear(var14.points, var1, var2, var4, 1.0F, 0.08F, 0.05F, 0.92F);
            }
         }

         for (LaneGraph.Node var15 : var0.nodes) {
            if (near(var15.x, var15.y, var1, var2, var4)) {
               if (var15.junction) {
                  circle(var15.x, var15.y, var15.z, 0.48F, 1.0F, 0.52F, 0.05F, 0.88F);
                  cross(var15.x, var15.y, var15.z, 0.28F, 1.0F, 0.82F, 0.05F, 0.95F);
               } else {
                  circle(var15.x, var15.y, var15.z, 0.23F, var15.boundary ? 0.75F : 1.0F, var15.boundary ? 0.45F : 1.0F, 1.0F, 0.8F);
               }
            }
         }
      }
   }

   private static void drawSkeleton(LaneGraph var0, float var1, float var2, float var3) {
      RoadSkeleton.Result var4 = var0.skeleton;
      if (var4 != null) {
         for (int var5 = 0; var5 < var4.height; var5++) {
            for (int var6 = 0; var6 < var4.width; var6++) {
               if (var4.isSkeleton(var6, var5)) {
                  float var7 = var0.originX + var6 + 0.5F;
                  float var8 = var0.originY + var5 + 0.5F;
                  if (near(var7, var8, var1, var2, var3)) {
                     dot(var7, var8, var0.z, 0.055F, 0.95F, 0.95F, 0.95F, 0.48F);
                  }
               }
            }
         }
      }
   }

   private static void drawPathNear(List<LaneGraph.Point> var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      if (var0 != null) {
         for (int var8 = 1; var8 < var0.size(); var8++) {
            LaneGraph.Point var9 = (LaneGraph.Point)var0.get(var8 - 1);
            LaneGraph.Point var10 = (LaneGraph.Point)var0.get(var8);
            if (near(var9.x, var9.y, var1, var2, var3) || near(var10.x, var10.y, var1, var2, var3)) {
               line(var9.x, var9.y, var9.z, var10.x, var10.y, var10.z, var4, var5, var6, var7);
            }
         }
      }
   }

   private static void drawDirectionArrow(List<LaneGraph.Point> var0, float var1, float var2, float var3, float var4, float var5, float var6) {
      if (var0 != null && var0.size() >= 2) {
         int var7 = Math.max(1, var0.size() / 2);
         LaneGraph.Point var8 = (LaneGraph.Point)var0.get(var7 - 1);
         LaneGraph.Point var9 = (LaneGraph.Point)var0.get(var7);
         if (near(var9.x, var9.y, var1, var2, var3)) {
            float var10 = var9.x - var8.x;
            float var11 = var9.y - var8.y;
            float var12 = (float)Math.sqrt(var10 * var10 + var11 * var11);
            if (!(var12 < 0.001F)) {
               var10 /= var12;
               var11 /= var12;
               float var13 = -var11;
               float var15 = var9.x - var10 * 0.4F;
               float var16 = var9.y - var11 * 0.4F;
               line(var9.x, var9.y, var9.z, var15 + var13 * 0.22F, var16 + var10 * 0.22F, var9.z, var4, var5, var6, 0.95F);
               line(var9.x, var9.y, var9.z, var15 - var13 * 0.22F, var16 - var10 * 0.22F, var9.z, var4, var5, var6, 0.95F);
            }
         }
      }
   }

   private static boolean near(float var0, float var1, float var2, float var3, float var4) {
      float var5 = var0 - var2;
      float var6 = var1 - var3;
      return var5 * var5 + var6 * var6 <= var4;
   }

   private static void dot(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      line(var0 - var3, var1, var2, var0 + var3, var1, var2, var4, var5, var6, var7);
      line(var0, var1 - var3, var2, var0, var1 + var3, var2, var4, var5, var6, var7);
   }

   private static void cross(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      line(var0 - var3, var1 - var3, var2, var0 + var3, var1 + var3, var2, var4, var5, var6, var7);
      line(var0 - var3, var1 + var3, var2, var0 + var3, var1 - var3, var2, var4, var5, var6, var7);
   }

   private static void circle(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      LineDrawer.DrawIsoCircle(var0, var1, var2 + 0.035F, var3, 18, var4, var5, var6, var7);
   }

   private static void line(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9) {
      LineDrawer.addLine(var0, var1, var2 + 0.035F, var3, var4, var5 + 0.035F, var6, var7, var8, var9);
   }
}
