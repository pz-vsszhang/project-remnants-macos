package npcfw.vehicle;

final class VehicleRecoveryGate {
   private static final float MOVING_SPEED_KMH = 1.1F;
   private static final long FORWARD_ATTEMPT_MS = 2200L;
   private static final long THROTTLE_GAP_GRACE_MS = 300L;
   private static final float REVERSE_UNLOCK_PROGRESS = 4.0F;
   private long forwardAttemptStartedMs;
   private long lastThrottleMs;
   private boolean replanAttempted;
   private boolean reverseLocked;
   private float reverseProgress;

   void observe(boolean var1, float var2, float var3, long var4) {
      if (this.reverseLocked && var3 >= this.reverseProgress + 4.0F) {
         this.reverseLocked = false;
         this.replanAttempted = false;
      }

      if (Math.abs(var2) > 1.1F) {
         this.resetForwardAttempt();
      } else {
         if (var1) {
            if (this.forwardAttemptStartedMs == 0L) {
               this.forwardAttemptStartedMs = var4;
            }

            this.lastThrottleMs = var4;
         } else if (this.lastThrottleMs == 0L || var4 - this.lastThrottleMs > 300L) {
            this.resetForwardAttempt();
         }
      }
   }

   boolean hasFailedForwardAttempt(long var1) {
      return this.forwardAttemptStartedMs > 0L
         && this.lastThrottleMs > 0L
         && var1 - this.lastThrottleMs <= 300L
         && var1 - this.forwardAttemptStartedMs >= 2200L;
   }

   boolean shouldReplanFirst() {
      return !this.replanAttempted;
   }

   boolean canReverse() {
      return this.replanAttempted && !this.reverseLocked;
   }

   void markReplanAttempted() {
      this.replanAttempted = true;
      this.resetForwardAttempt();
   }

   void markReverseStarted(float var1) {
      this.reverseLocked = true;
      this.reverseProgress = var1;
      this.resetForwardAttempt();
   }

   void onRouteChanged() {
      this.replanAttempted = false;
      this.reverseLocked = false;
      this.reverseProgress = 0.0F;
      this.resetForwardAttempt();
   }

   String state() {
      if (this.reverseLocked) {
         return "reverse_locked";
      } else if (this.replanAttempted) {
         return "replan_tried";
      } else {
         return this.forwardAttemptStartedMs > 0L ? "forward_trial" : "ready";
      }
   }

   private void resetForwardAttempt() {
      this.forwardAttemptStartedMs = 0L;
      this.lastThrottleMs = 0L;
   }
}
