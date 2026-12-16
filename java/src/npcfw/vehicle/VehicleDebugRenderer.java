package npcfw.vehicle;

import zombie.debug.LineDrawer;

final class VehicleDebugRenderer {
   private static final float ROAD_SAMPLE_SIDE_OFFSET = 0.72F;
   private static final int ROAD_TILE_DEBUG_RADIUS = 30;
   private static final int JUNCTION_ARM_MIN_LENGTH = 5;
   private static final int JUNCTION_ARM_SCAN_LENGTH = 7;
   private static final int[][] ROAD_DEBUG_DIRECTIONS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
   private static boolean navigationEnabled = false;
   private static boolean roadTilesEnabled = false;

   private VehicleDebugRenderer() {
   }

   static void drawBypassTrajectory(VehicleBypassTrajectory var0) {
      if (navigationEnabled && var0 != null && var0.size() >= 2) {
         try {
            for (int var1 = 1; var1 < var0.size(); var1++) {
               line(var0.pointX(var1 - 1), var0.pointY(var1 - 1), var0.pointZ(), var0.pointX(var1), var0.pointY(var1), var0.pointZ(), 0.1F, 0.95F, 1.0F, 0.78F);
            }
         } catch (Throwable var2) {
         }
      }
   }

   static boolean isEnabled() {
      return navigationEnabled;
   }

   static boolean setEnabled(boolean var0) {
      navigationEnabled = var0;
      return navigationEnabled;
   }

   static boolean toggle() {
      navigationEnabled = !navigationEnabled;
      return navigationEnabled;
   }

   static boolean isRoadTilesEnabled() {
      return roadTilesEnabled;
   }

   static boolean setRoadTilesEnabled(boolean var0) {
      if (var0 && !roadTilesEnabled) {
         LaneGraphCache.clear();
      }

      roadTilesEnabled = var0;
      return roadTilesEnabled;
   }

   static boolean toggleRoadTiles() {
      roadTilesEnabled = !roadTilesEnabled;
      if (roadTilesEnabled) {
         LaneGraphCache.clear();
      }

      return roadTilesEnabled;
   }

   static void draw(
      VehicleRoadPath.Route var0,
      VehicleRoadPath.Route var1,
      int var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10,
      float var11,
      float var12,
      boolean var13,
      float var14,
      float var15,
      float var16,
      boolean var17,
      VehicleObstacleScanner.Result var18,
      float var19,
      float var20,
      boolean var21,
      boolean var22,
      boolean var23,
      boolean var24,
      boolean var25
   ) {
      if (navigationEnabled || roadTilesEnabled) {
         try {
            float var26 = (float)Math.floor(var5);
            float var27 = -var9;
            float var29 = (float)Math.sqrt(var11 * var11 + var12 * var12);
            if (var29 < 0.001F) {
               var11 = var8;
               var12 = var9;
               var29 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            }

            if (var29 >= 0.001F) {
               var11 /= var29;
               var12 /= var29;
            }

            if (roadTilesEnabled) {
               drawRoadTiles(var3, var4, var26);
               LaneDebugRenderer.draw(LaneGraphCache.graphAround(var3, var4, var26), var3, var4, 30.0F);
            }

            if (navigationEnabled) {
               drawShadowRoute(var1, var3, var4);
               drawRoute(var0, var2);
               drawScanCorridor(var3, var4, var26, var11, var12, -var12, var11, var10);
               drawVehicleState(var3, var4, var26, var8, var9, var27, var8, var10, var19, var20, var21, var22, var23, var24, var25);
               drawDrivingReference(var3, var4, var6, var7, var26);
               if (var13) {
                  drawTarget(var6, var7, var26, var14, var15, var16, var17);
               }

               drawObstacle(var3, var4, var26, var18);
            }
         } catch (Throwable var30) {
         }
      }
   }

   private static void drawRoadTiles(float var0, float var1, float var2) {
      int var3 = (int)Math.floor(var0);
      int var4 = (int)Math.floor(var1);
      int var5 = (int)Math.floor(var2);

      for (int var6 = var4 - 30; var6 <= var4 + 30; var6++) {
         for (int var7 = var3 - 30; var7 <= var3 + 30; var7++) {
            float var8 = var7 + 0.5F;
            float var9 = var6 + 0.5F;
            int var10 = VehicleRoadPath.roadDebugSourceAt(var7, var6, var5);
            if (var10 != 0) {
               drawRoadSourceTile(var7, var6, var5, var10);
               if (VehicleRoadPath.isRoadJunctionTile(var7, var6, var5)) {
                  circle(var8, var9, var5, 0.34F, 1.0F, 0.48F, 0.05F, 0.72F);
                  cross(var8, var9, var5, 0.22F, 1.0F, 0.8F, 0.05F, 0.85F);
                  drawJunctionArms(var7, var6, var5);
               }
            }
         }
      }
   }

   private static void drawRoadSourceTile(int var0, int var1, int var2, int var3) {
      if (var3 == 2) {
         tileOutline(var0, var1, var2, 0.25F, 0.45F, 1.0F, 0.3F);
      } else if (var3 == 4) {
         tileOutline(var0, var1, var2, 0.48F, 0.55F, 0.95F, 0.22F);
      } else if (var3 == 3) {
         tileOutline(var0, var1, var2, 0.1F, 0.95F, 0.82F, 0.34F);
      } else if (var3 == 5) {
         tileOutline(var0, var1, var2, 0.78F, 0.58F, 0.18F, 0.34F);
      } else if (var3 == 6) {
         tileOutline(var0, var1, var2, 0.82F, 0.68F, 0.22F, 0.4F);
      } else {
         tileOutline(var0, var1, var2, 0.1F, 0.95F, 0.28F, 0.24F);
      }
   }

   private static void drawJunctionArms(int var0, int var1, int var2) {
      float var3 = var0 + 0.5F;
      float var4 = var1 + 0.5F;

      for (int var5 = 0; var5 < ROAD_DEBUG_DIRECTIONS.length; var5++) {
         int[] var6 = ROAD_DEBUG_DIRECTIONS[var5];
         int var7 = VehicleRoadPath.roadArmLengthAt(var0, var1, var2, var6[0], var6[1], 7);
         if (var7 >= 5) {
            float var8 = var3 + var6[0] * Math.min(var7, 5);
            float var9 = var4 + var6[1] * Math.min(var7, 5);
            line(var3, var4, var2, var8, var9, var2, 1.0F, 0.62F, 0.05F, 0.72F);
         }
      }
   }

   private static void drawRoute(VehicleRoadPath.Route var0, int var1) {
      if (var0 != null && !var0.isEmpty()) {
         boolean var2 = "npcfw-semantic".equals(var0.source);
         int var3 = Math.max(0, Math.min(var1, var0.size() - 1));
         int var4 = Math.min(var0.size() - 1, var3 + 80);

         for (int var5 = var3; var5 < var4; var5++) {
            VehicleRoadPath.Waypoint var6 = var0.get(var5);
            VehicleRoadPath.Waypoint var7 = var0.get(var5 + 1);
            boolean var8 = var2 && (var0.guidedPrefixLength <= 0.0F || var0.cumulativeDistances[var5] < var0.guidedPrefixLength);
            line(var6.x, var6.y, var6.z, var7.x, var7.y, var7.z, var8 ? 0.1F : 1.0F, var8 ? 1.0F : 0.64F, var8 ? 0.24F : 0.08F, var5 == var3 ? 0.98F : 0.88F);
            if (var5 - var3 < 18) {
               dot(var7.x, var7.y, var7.z, 0.1F, var8 ? 0.1F : 1.0F, var8 ? 1.0F : 0.64F, var8 ? 0.24F : 0.08F, 0.86F);
            }
         }

         VehicleRoadPath.Waypoint var9 = var0.get(var0.size() - 1);
         if (var0.reachesDestination) {
            circle(var9.x, var9.y, var9.z, 0.55F, 1.0F, 0.1F, 0.1F, 0.92F);
         } else {
            circle(var9.x, var9.y, var9.z, 0.55F, 0.2F, 0.45F, 1.0F, 0.92F);
         }
      }
   }

   private static void drawShadowRoute(VehicleRoadPath.Route var0, float var1, float var2) {
      if (var0 != null && var0.size() >= 2) {
         int var3 = 0;
         float var4 = Float.MAX_VALUE;

         for (int var5 = 0; var5 < var0.size(); var5++) {
            VehicleRoadPath.Waypoint var6 = var0.get(var5);
            float var7 = var6.x - var1;
            float var8 = var6.y - var2;
            float var9 = var7 * var7 + var8 * var8;
            if (var9 < var4) {
               var4 = var9;
               var3 = var5;
            }
         }

         int var10 = Math.max(0, var3 - 1);
         int var11 = Math.min(var0.size() - 1, var10 + 80);

         for (int var12 = var10; var12 < var11; var12++) {
            VehicleRoadPath.Waypoint var13 = var0.get(var12);
            VehicleRoadPath.Waypoint var14 = var0.get(var12 + 1);
            line(var13.x, var13.y, var13.z, var14.x, var14.y, var14.z, 0.72F, 1.0F, 0.08F, 0.74F);
            if (var12 - var10 < 18) {
               dot(var14.x, var14.y, var14.z, 0.08F, 0.72F, 1.0F, 0.08F, 0.82F);
            }
         }
      }
   }

   private static void drawScanCorridor(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      float var8 = clamp(8.0F + var7 * 0.42F, 8.0F, 28.0F);
      float var9 = 1.25F;
      float var10 = var0 + var5 * var9;
      float var11 = var1 + var6 * var9;
      float var12 = var0 - var5 * var9;
      float var13 = var1 - var6 * var9;
      float var14 = var0 + var3 * var8;
      float var15 = var1 + var4 * var8;
      float var16 = var14 + var5 * var9;
      float var17 = var15 + var6 * var9;
      float var18 = var14 - var5 * var9;
      float var19 = var15 - var6 * var9;
      line(var10, var11, var2, var16, var17, var2, 0.55F, 0.55F, 0.55F, 0.45F);
      line(var12, var13, var2, var18, var19, var2, 0.55F, 0.55F, 0.55F, 0.45F);
      line(var16, var17, var2, var18, var19, var2, 0.55F, 0.55F, 0.55F, 0.45F);

      for (float var20 = 2.0F; var20 <= var8; var20 += 2.0F) {
         float var21 = var0 + var3 * var20;
         float var22 = var1 + var4 * var20;
         drawRoadSample(var21, var22, var2);
         drawRoadSample(var21 + var5 * 0.72F, var22 + var6 * 0.72F, var2);
         drawRoadSample(var21 - var5 * 0.72F, var22 - var6 * 0.72F, var2);
      }
   }

   private static void drawRoadSample(float var0, float var1, float var2) {
      if (VehicleRoadPath.isRoadPoint(var0, var1, var2)) {
         dot(var0, var1, var2, 0.08F, 0.15F, 1.0F, 0.25F, 0.62F);
      } else {
         dot(var0, var1, var2, 0.11F, 1.0F, 0.55F, 0.05F, 0.8F);
      }
   }

   private static void drawVehicleState(
      float var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      boolean var10,
      boolean var11,
      boolean var12,
      boolean var13,
      boolean var14
   ) {
      dot(var0, var1, var2, 0.18F, 1.0F, 1.0F, 1.0F, 1.0F);
      float var15 = 3.0F + Math.min(var7, 50.0F) * 0.06F;
      line(var0, var1, var2, var0 + var3 * var15, var1 + var4 * var15, var2, 1.0F, 1.0F, 1.0F, 0.82F);
      float var16 = clamp(var9, -1.0F, 1.0F);
      float var17 = var0 + var3 * 2.2F + var5 * var16 * 1.6F;
      float var18 = var1 + var4 * 2.2F + var6 * var16 * 1.6F;
      line(var0, var1, var2, var17, var18, var2, 0.75F, 0.35F, 1.0F, 0.75F);
      if (var10) {
         line(
            var0 + var5 * 0.45F, var1 + var6 * 0.45F, var2, var0 + var3 * 1.6F + var5 * 0.45F, var1 + var4 * 1.6F + var6 * 0.45F, var2, 0.1F, 1.0F, 0.2F, 0.92F
         );
      }

      if (var11) {
         line(
            var0 - var5 * 0.45F,
            var1 - var6 * 0.45F,
            var2,
            var0 - var3 * 1.4F - var5 * 0.45F,
            var1 - var4 * 1.4F - var6 * 0.45F,
            var2,
            1.0F,
            0.55F,
            0.05F,
            0.92F
         );
      }

      if (var12) {
         cross(var0, var1, var2, 0.65F, 1.0F, 0.05F, 0.05F, 0.95F);
      }

      if (var13) {
         circle(var0, var1, var2, 0.95F, 1.0F, 0.25F, 0.0F, 0.8F);
      } else if (var14) {
         circle(var0, var1, var2, 0.78F, 1.0F, 0.85F, 0.05F, 0.7F);
      }

      float var19 = var8 > 0.1F ? clamp(var7 / var8, 0.0F, 1.8F) : 0.0F;
      float var20 = var0 - var5 * 1.0F - var3 * 0.9F;
      float var21 = var1 - var6 * 1.0F - var4 * 0.9F;
      line(
         var20,
         var21,
         var2,
         var20 + var3 * clamp(var19, 0.0F, 1.0F),
         var21 + var4 * clamp(var19, 0.0F, 1.0F),
         var2,
         var19 > 1.05F ? 1.0F : 0.2F,
         var19 > 1.05F ? 0.2F : 0.85F,
         0.2F,
         0.88F
      );
   }

   private static void drawTarget(float var0, float var1, float var2, float var3, float var4, float var5, boolean var6) {
      if (var6) {
         line(var0, var1, var2, var3, var4, var5, 0.1F, 1.0F, 1.0F, 0.95F);
         circle(var3, var4, var5, 0.45F, 0.1F, 1.0F, 1.0F, 0.95F);
         dot(var3, var4, var5, 0.16F, 0.1F, 1.0F, 1.0F, 0.95F);
      } else {
         line(var0, var1, var2, var3, var4, var5, 1.0F, 0.2F, 1.0F, 0.9F);
         circle(var3, var4, var5, 0.35F, 1.0F, 0.2F, 1.0F, 0.9F);
         dot(var3, var4, var5, 0.13F, 1.0F, 0.2F, 1.0F, 0.9F);
      }
   }

   private static void drawDrivingReference(float var0, float var1, float var2, float var3, float var4) {
      line(var0, var1, var4, var2, var3, var4, 0.1F, 1.0F, 1.0F, 0.72F);
      circle(var2, var3, var4, 0.22F, 0.1F, 1.0F, 1.0F, 0.92F);
      dot(var2, var3, var4, 0.12F, 0.1F, 1.0F, 1.0F, 1.0F);
   }

   private static void drawObstacle(float var0, float var1, float var2, VehicleObstacleScanner.Result var3) {
      if (var3 != null) {
         if (var3.observedHazards != null) {
            for (VehicleObstacleScanner.DebugHazard var7 : var3.observedHazards) {
               if (var7 != null) {
                  float var8 = var7.kind == VehicleObstacleScanner.Kind.ZOMBIE ? 0.95F : 0.8F;
                  float var9 = var7.kind == VehicleObstacleScanner.Kind.ZOMBIE ? 0.85F : 0.35F;
                  float var10 = var7.kind == VehicleObstacleScanner.Kind.VEHICLE ? 1.0F : 0.15F;
                  dot(var7.x, var7.y, var7.z, 0.1F, var8, var9, var10, 0.62F);
                  circle(var7.x, var7.y, var7.z, Math.min(Math.max(0.18F, var7.radius), 5.0F), var8, var9, var10, 0.16F);
               }
            }
         }

         if (var3.blocked) {
            float var11 = 1.0F;
            float var12 = 0.12F;
            float var13 = 0.1F;
            if (var3.dynamic) {
               var11 = 0.85F;
               var12 = 0.15F;
               var13 = 1.0F;
            }

            if (var3.kind == VehicleObstacleScanner.Kind.ZOMBIE) {
               var11 = 0.95F;
               var12 = 0.85F;
               var13 = 0.1F;
            } else if (var3.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
               var11 = 1.0F;
               var12 = 0.58F;
               var13 = 0.05F;
            } else if (var3.kind == VehicleObstacleScanner.Kind.INVALID_CHUNK) {
               var11 = 0.25F;
               var12 = 0.45F;
               var13 = 1.0F;
            }

            line(var0, var1, var2, var3.blockerX, var3.blockerY, var3.blockerZ, var11, var12, var13, 0.82F);
            if (var3.blockerRadius > 0.05F) {
               circle(var3.blockerX, var3.blockerY, var3.blockerZ, Math.min(var3.blockerRadius, 5.0F), var11, var12, var13, 0.34F);
            }

            circle(var3.blockerX, var3.blockerY, var3.blockerZ, var3.stopNow ? 0.75F : 0.5F, var11, var12, var13, 0.95F);
            dot(var3.blockerX, var3.blockerY, var3.blockerZ, 0.18F, var11, var12, var13, 0.95F);
            if (var3.stopNow) {
               cross(var3.blockerX, var3.blockerY, var3.blockerZ, 0.55F, 1.0F, 0.0F, 0.0F, 0.95F);
            }

            if (var3.hasAvoidance) {
               float var14 = var3.controlledContact ? 1.0F : 0.0F;
               float var15 = var3.controlledContact ? 0.42F : 1.0F;
               float var16 = var3.controlledContact ? 0.05F : 1.0F;
               line(var0, var1, var2, var3.avoidX, var3.avoidY, var3.avoidZ, var14, var15, var16, 0.95F);
               float var17 = var3.controlledContact ? 0.5F + Math.min(0.45F, var3.zombieImpactCount * 0.1F) : 0.5F;
               circle(var3.avoidX, var3.avoidY, var3.avoidZ, var17, var14, var15, var16, 0.95F);
            }
         }
      }
   }

   private static void dot(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      line(var0 - var3, var1, var2, var0 + var3, var1, var2, var4, var5, var6, var7);
      line(var0, var1 - var3, var2, var0, var1 + var3, var2, var4, var5, var6, var7);
   }

   private static void cross(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      line(var0 - var3, var1 - var3, var2, var0 + var3, var1 + var3, var2, var4, var5, var6, var7);
      line(var0 - var3, var1 + var3, var2, var0 + var3, var1 - var3, var2, var4, var5, var6, var7);
   }

   private static void tileOutline(int var0, int var1, int var2, float var3, float var4, float var5, float var6) {
      line(var0, var1, var2, var0 + 1.0F, var1, var2, var3, var4, var5, var6);
      line(var0 + 1.0F, var1, var2, var0 + 1.0F, var1 + 1.0F, var2, var3, var4, var5, var6);
      line(var0 + 1.0F, var1 + 1.0F, var2, var0, var1 + 1.0F, var2, var3, var4, var5, var6);
      line(var0, var1 + 1.0F, var2, var0, var1, var2, var3, var4, var5, var6);
   }

   private static void circle(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      LineDrawer.DrawIsoCircle(var0, var1, var2, var3, 20, var4, var5, var6, var7);
   }

   private static void line(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9) {
      LineDrawer.addLine(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
