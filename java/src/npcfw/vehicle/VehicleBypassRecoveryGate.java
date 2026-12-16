package npcfw.vehicle;

final class VehicleBypassRecoveryGate {
   private static final float MOVING_SPEED_KMH = 1.4F;
   private static final float USEFUL_PROGRESS = 0.1F;
   private static final float RECOVERY_UNLOCK_PROGRESS = 4.0F;
   private static final long STALL_CONFIRM_MS = 1450L;
   private static final long THROTTLE_GRACE_MS = 280L;
   private static final long LOCAL_REPLAN_WAIT_MS = 900L;
   private static final long POST_REVERSE_WAIT_MS = 1200L;
   private static final long FAILED_SIDE_MEMORY_MS = 10000L;
   private VehicleBypassTrajectory observedTrajectory;
   private float previousProgress;
   private float successfulProgress;
   private long stallStartedMs;
   private long lastThrottleMs;
   private int recoveryStage;
   private int failedSide;
   private long failedSideUntilMs;
   private long noPathSinceMs;

   VehicleBypassRecoveryGate.Action observe(VehicleBypassTrajectory var1, boolean var2, boolean var3, boolean var4, float var5, float var6, int var7, long var8) {
      if (var2 && var1 != null) {
         this.noPathSinceMs = 0L;
         if (var1 != this.observedTrajectory) {
            this.observedTrajectory = var1;
            this.previousProgress = Math.max(0.0F, var6);
            this.resetStallTrial();
         }

         float var12 = Math.max(0.0F, var6 - this.previousProgress);
         this.previousProgress = Math.max(this.previousProgress, var6);
         if (var12 >= 0.1F || Math.abs(var5) > 1.4F) {
            this.successfulProgress += var12;
            this.resetStallTrial();
            if (this.successfulProgress >= 4.0F) {
               this.resetEpoch();
               this.observedTrajectory = var1;
               this.previousProgress = Math.max(0.0F, var6);
            }

            return VehicleBypassRecoveryGate.Action.NONE;
         } else if (var4) {
            if (this.stallStartedMs == 0L) {
               this.stallStartedMs = var8;
            }

            this.lastThrottleMs = var8;
            if (var8 - this.stallStartedMs < 1450L) {
               return VehicleBypassRecoveryGate.Action.NONE;
            } else {
               this.failedSide = var7 < 0 ? -1 : (var7 > 0 ? 1 : this.failedSide);
               this.failedSideUntilMs = var8 + 10000L;
               this.resetStallTrial();
               this.observedTrajectory = null;
               this.successfulProgress = 0.0F;
               this.noPathSinceMs = 0L;
               if (this.recoveryStage == 0) {
                  this.recoveryStage = 1;
                  return VehicleBypassRecoveryGate.Action.REPLAN_LOCAL;
               } else if (this.recoveryStage == 1) {
                  this.recoveryStage = 2;
                  return VehicleBypassRecoveryGate.Action.REVERSE_CLEARANCE;
               } else {
                  this.recoveryStage = 3;
                  return VehicleBypassRecoveryGate.Action.REPLAN_GLOBAL;
               }
            }
         } else {
            if (this.lastThrottleMs == 0L || var8 - this.lastThrottleMs > 280L) {
               this.resetStallTrial();
            }

            return VehicleBypassRecoveryGate.Action.NONE;
         }
      } else {
         this.observedTrajectory = null;
         this.resetStallTrial();
         if (var3 && (this.recoveryStage == 1 || this.recoveryStage == 2)) {
            if (this.noPathSinceMs == 0L) {
               this.noPathSinceMs = var8;
            }

            long var10 = this.recoveryStage == 1 ? 900L : 1200L;
            if (var8 - this.noPathSinceMs >= var10) {
               this.noPathSinceMs = 0L;
               if (this.recoveryStage == 1) {
                  this.recoveryStage = 2;
                  return VehicleBypassRecoveryGate.Action.REVERSE_CLEARANCE;
               }

               this.recoveryStage = 3;
               return VehicleBypassRecoveryGate.Action.REPLAN_GLOBAL;
            }
         } else {
            this.noPathSinceMs = 0L;
         }

         return VehicleBypassRecoveryGate.Action.NONE;
      }
   }

   int sideToAvoid(long var1) {
      return this.failedSide != 0 && var1 <= this.failedSideUntilMs ? this.failedSide : 0;
   }

   void onReverseComplete() {
      this.observedTrajectory = null;
      this.successfulProgress = 0.0F;
      this.noPathSinceMs = 0L;
      this.resetStallTrial();
   }

   void onRouteChanged() {
      this.resetEpoch();
      this.observedTrajectory = null;
   }

   String state() {
      if (this.stallStartedMs > 0L) {
         return "bypass_stall_trial";
      } else if (this.recoveryStage == 1) {
         return "bypass_local_replan";
      } else if (this.recoveryStage == 2) {
         return "bypass_reverse_used";
      } else {
         return this.recoveryStage >= 3 ? "bypass_global_replan" : "ready";
      }
   }

   private void resetEpoch() {
      this.recoveryStage = 0;
      this.failedSide = 0;
      this.failedSideUntilMs = 0L;
      this.successfulProgress = 0.0F;
      this.previousProgress = 0.0F;
      this.noPathSinceMs = 0L;
      this.resetStallTrial();
   }

   private void resetStallTrial() {
      this.stallStartedMs = 0L;
      this.lastThrottleMs = 0L;
   }

   static enum Action {
      NONE,
      REPLAN_LOCAL,
      REVERSE_CLEARANCE,
      REPLAN_GLOBAL;
   }
}
