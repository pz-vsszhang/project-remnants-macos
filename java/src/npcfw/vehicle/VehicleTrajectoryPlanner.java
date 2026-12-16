package npcfw.vehicle;

final class VehicleTrajectoryPlanner {
   private static final float[] LATERAL_OFFSETS = new float[]{0.0F, -0.8F, 0.8F, -1.5F, 1.5F, -2.3F, 2.3F, -3.0F, 3.0F, -4.0F, 4.0F, -5.2F, 5.2F};
   private static final float[] FORWARD_SCALES = new float[]{1.0F, 0.72F, 1.28F};

   private VehicleTrajectoryPlanner() {
   }

   static VehicleTrajectoryPlanner.Result choose(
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
      float var10,
      float var11,
      VehicleObstacleScanner.Result var12,
      boolean var13,
      boolean var14,
      VehicleAccess.VehicleGeometry var15
   ) {
      float var16 = var6 - var0;
      float var17 = var7 - var1;
      float var18 = (float)Math.sqrt(var16 * var16 + var17 * var17);
      if (var18 < 0.4F) {
         return new VehicleTrajectoryPlanner.Result(var6, var7, var8, false, false, 0.0F);
      } else {
         float var21 = (float)Math.sqrt(var9 * var9 + var10 * var10);
         float var19;
         float var20;
         if (var21 < 0.001F) {
            var19 = var16 / var18;
            var20 = var17 / var18;
         } else {
            var19 = var9 / var21;
            var20 = var10 / var21;
         }

         float var22 = -var20;
         float var23 = var19;
         float var24 = var15 != null ? var15.sweptHalfWidth : VehicleAccess.getVehicleGeometry(null).sweptHalfWidth;
         VehicleRoadModel.LaneSample var25 = VehicleRoadModel.sample(var6, var7, var8, var19, var20);
         VehicleTrajectoryPlanner.Candidate var26 = null;

         for (float var30 : FORWARD_SCALES) {
            float var31 = var0 + var16 * var30;
            float var32 = var1 + var17 * var30;
            float var33 = var8;
            VehicleRoadModel.LaneSample var34 = VehicleRoadModel.sample(var31, var32, var8, var19, var20);
            if (var34.valid && !var14) {
               var31 = var34.centerX;
               var32 = var34.centerY;
            }

            for (float var38 : LATERAL_OFFSETS) {
               if (!var13 || var12 != null && var12.blocked || !(Math.abs(var38) > 0.01F)) {
                  float var39 = var31 + var22 * var38;
                  float var40 = var32 + var23 * var38;
                  VehicleTrajectoryPlanner.Candidate var41 = scoreCandidate(
                     var0, var1, var2, var3, var4, var5, var39, var40, var33, var6, var7, var25, var11, var12, var13, var14, var24
                  );
                  if (var41 != null && (var26 == null || var41.score < var26.score)) {
                     var26 = var41;
                  }
               }
            }
         }

         return var26 == null
            ? new VehicleTrajectoryPlanner.Result(var6, var7, var8, false, false, 0.0F)
            : new VehicleTrajectoryPlanner.Result(var26.x, var26.y, var8, var26.avoiding, var26.blockedAhead, var26.speedCap);
      }
   }

   private static VehicleTrajectoryPlanner.Candidate scoreCandidate(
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
      float var10,
      VehicleRoadModel.LaneSample var11,
      float var12,
      VehicleObstacleScanner.Result var13,
      boolean var14,
      boolean var15,
      float var16
   ) {
      if (!VehicleRoadPath.isTrustedRoadPoint(var6, var7, var8)) {
         return null;
      } else if (!VehicleRoadModel.corridorSafe(var0, var1, var8, var6, var7, var16)) {
         return null;
      } else {
         float var17 = var6 - var0;
         float var18 = var7 - var1;
         float var19 = (float)Math.sqrt(var17 * var17 + var18 * var18);
         if (var19 < 0.4F) {
            return null;
         } else {
            float var20 = var17 / var19;
            float var21 = var18 / var19;
            float var22 = clamp(var3 * var20 + var4 * var21, -1.0F, 1.0F);
            float var23 = (float)Math.acos(var22);
            boolean var24 = var3 * var18 - var4 * var17 > 0.0F;
            float var25 = var23 / (float)Math.toRadians(52.0);
            if (var24) {
               var25 = -var25;
            }

            var25 = clamp(var25, -1.0F, 1.0F);
            float var26 = var6 - var9;
            float var27 = var7 - var10;
            float var28 = var11.valid ? var6 - var11.centerX : 0.0F;
            float var29 = var11.valid ? var7 - var11.centerY : 0.0F;
            float var30 = 0.0F;
            var30 += var26 * var26 + var27 * var27;
            if (!var15) {
               var30 += (var28 * var28 + var29 * var29) * (var14 ? 9.0F : 4.0F);
            }

            var30 += var23 * 5.0F;
            var30 += Math.abs(var25 - var12) * (2.0F + var5 * 0.035F);
            boolean var31 = false;
            boolean var32 = false;
            float var33 = 0.0F;
            if (var13 != null && var13.blocked) {
               VehicleTrajectoryPlanner.ObstacleScore var34 = scoreObstacle(
                  var0, var1, var6, var7, var13.kind, var13.blockerX, var13.blockerY, var13.blockerRadius, 1.0F
               );
               var30 += var34.scoreDelta;
               var32 = var34.blockedAhead;
               var31 = var34.avoiding;
               var33 = mergeSpeedCap(var33, var34.speedCap);
            }

            return new VehicleTrajectoryPlanner.Candidate(var6, var7, var30, var31, var32, var33);
         }
      }
   }

   private static VehicleTrajectoryPlanner.ObstacleScore scoreObstacle(
      float var0, float var1, float var2, float var3, VehicleObstacleScanner.Kind var4, float var5, float var6, float var7, float var8
   ) {
      float var9 = distancePointToSegment(var0, var1, var2, var3, var5, var6);
      float var10 = wantedClearance(var4, var7);
      if (var9 < var10) {
         boolean var11 = var9 <= hardStopClearance(var4, var7);
         float var12 = var11 ? 0.0F : softAvoidanceSpeedCap(var4, var9, var10);
         float var13 = clamp((var10 - var9) / Math.max(var10, 0.1F), 0.15F, 1.0F);
         return new VehicleTrajectoryPlanner.ObstacleScore(
            clearancePenalty(var4) * var13 * var8, var11 && var4 != VehicleObstacleScanner.Kind.ZOMBIE, !var11, var12
         );
      } else {
         return new VehicleTrajectoryPlanner.ObstacleScore(-clearanceReward(var4) * var8, false, false, 0.0F);
      }
   }

   private static float wantedClearance(VehicleObstacleScanner.Kind var0, float var1) {
      if (var0 == VehicleObstacleScanner.Kind.VEHICLE) {
         return Math.max(3.35F, var1 + 1.45F);
      } else if (var0 == VehicleObstacleScanner.Kind.ZOMBIE) {
         return 1.75F;
      } else {
         return var0 == VehicleObstacleScanner.Kind.CHARACTER ? 1.75F : 1.65F;
      }
   }

   private static float hardStopClearance(VehicleObstacleScanner.Kind var0, float var1) {
      if (var0 == VehicleObstacleScanner.Kind.VEHICLE) {
         return Math.max(1.2F, var1 + 0.35F);
      } else if (var0 == VehicleObstacleScanner.Kind.CHARACTER) {
         return 0.85F;
      } else if (var0 == VehicleObstacleScanner.Kind.ZOMBIE) {
         return 0.0F;
      } else if (var0 == VehicleObstacleScanner.Kind.ROAD_EDGE) {
         return 0.55F;
      } else {
         return var0 == VehicleObstacleScanner.Kind.INVALID_CHUNK ? 1.1F : 0.8F;
      }
   }

   private static float softAvoidanceSpeedCap(VehicleObstacleScanner.Kind var0, float var1, float var2) {
      float var3 = clamp(var1 / Math.max(var2, 0.1F), 0.0F, 1.0F);
      if (var0 == VehicleObstacleScanner.Kind.VEHICLE) {
         return 6.5F + var3 * 7.5F;
      } else if (var0 == VehicleObstacleScanner.Kind.CHARACTER) {
         return 5.5F + var3 * 5.0F;
      } else if (var0 == VehicleObstacleScanner.Kind.ZOMBIE) {
         return 9.0F + var3 * 8.0F;
      } else if (var0 == VehicleObstacleScanner.Kind.ROAD_EDGE) {
         return 7.0F + var3 * 6.0F;
      } else {
         return var0 == VehicleObstacleScanner.Kind.INVALID_CHUNK ? 0.0F : 6.0F + var3 * 6.0F;
      }
   }

   private static float clearancePenalty(VehicleObstacleScanner.Kind var0) {
      if (var0 == VehicleObstacleScanner.Kind.VEHICLE) {
         return 3600.0F;
      } else if (var0 == VehicleObstacleScanner.Kind.ZOMBIE) {
         return 420.0F;
      } else {
         return var0 == VehicleObstacleScanner.Kind.CHARACTER ? 800.0F : 1000.0F;
      }
   }

   private static float clearanceReward(VehicleObstacleScanner.Kind var0) {
      if (var0 == VehicleObstacleScanner.Kind.VEHICLE) {
         return 210.0F;
      } else if (var0 == VehicleObstacleScanner.Kind.ZOMBIE) {
         return 115.0F;
      } else {
         return var0 == VehicleObstacleScanner.Kind.CHARACTER ? 90.0F : 22.0F;
      }
   }

   private static float mergeSpeedCap(float var0, float var1) {
      if (var1 <= 0.0F) {
         return var0;
      } else {
         return var0 > 0.0F ? Math.min(var0, var1) : var1;
      }
   }

   private static float distancePointToSegment(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = var2 - var0;
      float var7 = var3 - var1;
      float var8 = var6 * var6 + var7 * var7;
      if (var8 < 0.001F) {
         float var15 = var4 - var0;
         float var16 = var5 - var1;
         return (float)Math.sqrt(var15 * var15 + var16 * var16);
      } else {
         float var9 = ((var4 - var0) * var6 + (var5 - var1) * var7) / var8;
         var9 = clamp(var9, 0.0F, 1.0F);
         float var10 = var0 + var6 * var9;
         float var11 = var1 + var7 * var9;
         float var12 = var4 - var10;
         float var13 = var5 - var11;
         return (float)Math.sqrt(var12 * var12 + var13 * var13);
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Candidate {
      final float x;
      final float y;
      final float score;
      final boolean avoiding;
      final boolean blockedAhead;
      final float speedCap;

      Candidate(float var1, float var2, float var3, boolean var4, boolean var5, float var6) {
         this.x = var1;
         this.y = var2;
         this.score = var3;
         this.avoiding = var4;
         this.blockedAhead = var5;
         this.speedCap = var6;
      }
   }

   private static final class ObstacleScore {
      final float scoreDelta;
      final boolean blockedAhead;
      final boolean avoiding;
      final float speedCap;

      ObstacleScore(float var1, boolean var2, boolean var3, float var4) {
         this.scoreDelta = var1;
         this.blockedAhead = var2;
         this.avoiding = var3;
         this.speedCap = var4;
      }
   }

   static final class Result {
      final float targetX;
      final float targetY;
      final float targetZ;
      final boolean avoiding;
      final boolean blockedAhead;
      final float speedCap;

      Result(float var1, float var2, float var3, boolean var4, boolean var5, float var6) {
         this.targetX = var1;
         this.targetY = var2;
         this.targetZ = var3;
         this.avoiding = var4;
         this.blockedAhead = var5;
         this.speedCap = var6;
      }
   }
}
