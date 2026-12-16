package npcfw.vehicle;

final class VehicleSpeedController {
   private static final float ARRIVAL_DECELERATION_MPS2 = 2.45F;
   private static final float TARGET_RISE_RATE_KMH_PER_SECOND = 80.0F;
   private static final float GENTLE_CURVE_MIN_TARGET_FACTOR = 0.7F;
   private static final float GENTLE_CURVE_COAST_OVERSPEED_KMH = 15.0F;
   private static final float MIN_SERVICE_DECELERATION_SPEED_KMH = 2.25F;
   private static final float MIN_UPDATE_DT = 0.008333334F;
   private static final float MAX_UPDATE_DT = 0.15F;
   private static final long DECELERATION_RELEASE_COAST_MS = 320L;
   private final VehicleDrivePath path;
   private VehicleSpeedController.Control control = VehicleSpeedController.Control.COAST;
   private boolean hasTarget;
   private float plannedTargetSpeed;
   private long lastUpdateMs;
   private float[] curveEnvelope;
   private float configuredCruise = -1.0F;
   private float configuredTurnScale = -1.0F;
   private long lastDecelerationReleaseMs = Long.MIN_VALUE;

   VehicleSpeedController(VehicleDrivePath var1) {
      this.path = var1;
   }

   VehicleSpeedController.Decision update(float var1, float var2, float var3, float var4, boolean var5, float var6, boolean var7, boolean var8, long var9) {
      float var11 = Math.max(0.0F, var3);
      float var12 = this.curveSpeedLimit(var1, var11, var4);
      float var13 = this.arrivalSpeedLimit(var1, var5, var11);
      float var14 = var6 > 0.0F ? var6 : Float.POSITIVE_INFINITY;
      float var15 = var8 ? 0.0F : Math.min(var11, Math.min(var12, Math.min(var13, var14)));
      float var16 = this.updatePlannedTarget(var15, var8, var9);
      VehicleSpeedController.Control var17 = this.control;
      VehicleSpeedController.Control var18 = chooseControl(this.control, var2, var16, var7, var8);
      if (var18 == VehicleSpeedController.Control.DECELERATE && shouldCoastThroughGentleCurve(var2, var16, var11, var12, var13, var6, var7, var8, 15.0F)) {
         var18 = VehicleSpeedController.Control.COAST;
      }

      if ((var17 == VehicleSpeedController.Control.BRAKE || var17 == VehicleSpeedController.Control.DECELERATE)
         && var18 == VehicleSpeedController.Control.COAST) {
         this.lastDecelerationReleaseMs = var9;
      }

      if (var18 == VehicleSpeedController.Control.THROTTLE
         && this.lastDecelerationReleaseMs != Long.MIN_VALUE
         && var9 >= this.lastDecelerationReleaseMs
         && var9 - this.lastDecelerationReleaseMs < 320L) {
         var18 = VehicleSpeedController.Control.COAST;
      }

      this.control = var18;
      return new VehicleSpeedController.Decision(var16, var15, var12, var13, this.control);
   }

   static boolean shouldCoastThroughGentleCurve(float var0, float var1, float var2, float var3, float var4, float var5, boolean var6, boolean var7) {
      return shouldCoastThroughGentleCurve(var0, var1, var2, var3, var4, var5, var6, var7, 15.0F);
   }

   private static boolean shouldCoastThroughGentleCurve(
      float var0, float var1, float var2, float var3, float var4, float var5, boolean var6, boolean var7, float var8
   ) {
      if (var6 || var7 || var5 > 0.0F || var2 <= 0.0F) {
         return false;
      } else if (!(var3 >= var2 - 0.5F) && !(var3 < var2 * 0.7F)) {
         if (!(var4 + 0.25F < var3) && !(var1 + 0.25F < var3)) {
            float var9 = var0 - var1;
            return var9 > 0.0F && var9 <= var8;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private float curveSpeedLimit(float var1, float var2, float var3) {
      if (this.path != null && this.path.size() >= 3 && !(var2 <= 0.0F)) {
         if (this.curveEnvelope == null || Math.abs(this.configuredCruise - var2) > 0.05F || Math.abs(this.configuredTurnScale - var3) > 0.005F) {
            this.curveEnvelope = this.path.curveSpeedEnvelope(var2, var3);
            this.configuredCruise = var2;
            this.configuredTurnScale = var3;
         }

         return this.path.curveSpeedAt(this.curveEnvelope, var1, var2);
      } else {
         return var2;
      }
   }

   private float arrivalSpeedLimit(float var1, boolean var2, float var3) {
      if (this.path != null && !this.path.isEmpty()) {
         float var4 = Math.max(0.0F, this.path.totalLength() - var1);
         if (!var2) {
            return var3;
         } else {
            float var5 = Math.max(0.0F, var4 - 3.4F);
            float var6 = (float)Math.sqrt(4.9F * var5) * 3.6F;
            return Math.min(var3, var6);
         }
      } else {
         return 0.0F;
      }
   }

   private float updatePlannedTarget(float var1, boolean var2, long var3) {
      if (this.hasTarget && !var2) {
         float var5 = clamp((float)(var3 - this.lastUpdateMs) / 1000.0F, 0.008333334F, 0.15F);
         this.lastUpdateMs = var3;
         if (var1 <= this.plannedTargetSpeed) {
            this.plannedTargetSpeed = var1;
         } else {
            this.plannedTargetSpeed = Math.min(var1, this.plannedTargetSpeed + 80.0F * var5);
         }

         return this.plannedTargetSpeed;
      } else {
         this.hasTarget = true;
         this.plannedTargetSpeed = var1;
         this.lastUpdateMs = var3;
         return this.plannedTargetSpeed;
      }
   }

   static float speedForCurvature(float var0, float var1, float var2) {
      return VehicleBendProfile.speedForCurvature(var0, var1, var2);
   }

   static VehicleSpeedController.Control chooseControl(VehicleSpeedController.Control var0, float var1, float var2, boolean var3, boolean var4) {
      if (var4) {
         return VehicleSpeedController.Control.BRAKE;
      } else if (var2 <= 1.0F && var1 > 0.8F) {
         return var1 > 2.25F ? VehicleSpeedController.Control.DECELERATE : VehicleSpeedController.Control.BRAKE;
      } else if (var3) {
         return VehicleSpeedController.Control.COAST;
      } else {
         VehicleSpeedController.Control var5 = var0 != null ? var0 : VehicleSpeedController.Control.COAST;
         switch (var5) {
            case THROTTLE:
               if (var1 > var2 + 1.75F) {
                  return VehicleSpeedController.Control.COAST;
               }

               return VehicleSpeedController.Control.THROTTLE;
            case COAST:
            default:
               if (var1 < var2 - 0.75F) {
                  return VehicleSpeedController.Control.THROTTLE;
               } else {
                  if (var1 > var2 + 5.0F) {
                     return VehicleSpeedController.Control.DECELERATE;
                  }

                  return VehicleSpeedController.Control.COAST;
               }
            case DECELERATE:
               if (var1 <= var2 + 1.5F) {
                  return VehicleSpeedController.Control.COAST;
               }

               return VehicleSpeedController.Control.DECELERATE;
            case BRAKE:
               return var1 <= var2 + 1.5F ? VehicleSpeedController.Control.COAST : VehicleSpeedController.Control.DECELERATE;
         }
      }
   }

   void reset() {
      this.control = VehicleSpeedController.Control.COAST;
      this.hasTarget = false;
      this.plannedTargetSpeed = 0.0F;
      this.lastUpdateMs = 0L;
      this.curveEnvelope = null;
      this.configuredCruise = -1.0F;
      this.configuredTurnScale = -1.0F;
      this.lastDecelerationReleaseMs = Long.MIN_VALUE;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static enum Control {
      THROTTLE,
      COAST,
      DECELERATE,
      BRAKE;
   }

   static final class Decision {
      final float targetSpeedKmh;
      final float rawTargetSpeedKmh;
      final float curveLimitKmh;
      final float arrivalLimitKmh;
      final VehicleSpeedController.Control control;

      Decision(float var1, float var2, float var3, float var4, VehicleSpeedController.Control var5) {
         this.targetSpeedKmh = var1;
         this.rawTargetSpeedKmh = var2;
         this.curveLimitKmh = var3;
         this.arrivalLimitKmh = var4;
         this.control = var5;
      }

      boolean throttle() {
         return this.control == VehicleSpeedController.Control.THROTTLE;
      }

      boolean brake() {
         return this.control == VehicleSpeedController.Control.BRAKE;
      }

      boolean decelerate() {
         return this.control == VehicleSpeedController.Control.DECELERATE;
      }

      boolean coast() {
         return this.control == VehicleSpeedController.Control.COAST;
      }
   }
}
