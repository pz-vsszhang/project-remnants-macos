package npcfw.vehicle;

final class VehicleTurnaroundManeuver {
   static final float EXIT_ANGLE_RADIANS = (float)Math.toRadians(104.0);
   private static final float FORWARD_RESERVE = 0.38F;
   private static final float ROAD_MEASUREMENT_TOLERANCE = 0.22F;
   private static final float MIN_SETUP_YAW = (float)Math.toRadians(28.0);
   private static final float MAX_SETUP_YAW = (float)Math.toRadians(52.0);
   private static final float MIN_REVERSE_YAW = (float)Math.toRadians(30.0);
   private static final float MAX_REVERSE_YAW = (float)Math.toRadians(48.0);
   private static final long MAX_FORWARD_SETUP_MS = 1900L;
   private static final long MIN_REVERSE_MS = 650L;
   private static final long MAX_REVERSE_MS = 2300L;
   private VehicleTurnaroundManeuver.Phase phase = VehicleTurnaroundManeuver.Phase.NONE;
   private int forwardSide;
   private int reverseSide;
   private float turnRadius;
   private float forwardRotation;
   private float reverseRotation;
   private float setupYawTarget;
   private float reverseYawTarget;
   private float lastHeading;
   private boolean hasHeading;
   private boolean reversePlanned;
   private long startedAtMs;
   private long phaseStartedAtMs;
   private float currentCommittedClearance;
   private String currentCommittedBlocker = "not_measured";

   boolean begin(VehicleTurnaroundPlanner.Decision var1, float var2, float var3, VehicleAccess.VehicleGeometry var4, long var5) {
      if (var1 != null && var1.measured) {
         this.clear();
         this.turnRadius = VehicleTurnaroundPlanner.turnRadius(var4);
         return this.commit(var1, var2, var3, var5);
      } else {
         return false;
      }
   }

   private boolean commit(VehicleTurnaroundPlanner.Decision var1, float var2, float var3, long var4) {
      this.forwardSide = normalizeSide(var1.forwardSide);
      float var6 = requiredYaw(var2);
      float var7 = this.requiredForwardDistance(var6);
      if (this.forwardSide != 0) {
         int var8 = -this.forwardSide;
         boolean var9 = forwardClearance(var1, this.forwardSide) + 0.22F >= var7;
         boolean var10 = forwardClearance(var1, var8) + 0.22F >= var7;
         if (!var9 && var10) {
            this.forwardSide = var8;
         }
      }

      if (this.forwardSide == 0) {
         this.reverseSide = normalizeSide(var1.reverseSide);
         if (this.reverseSide == 0) {
            this.phase = VehicleTurnaroundManeuver.Phase.BLOCKED;
            this.startedAtMs = var4;
            this.phaseStartedAtMs = var4;
            return true;
         }

         this.forwardSide = -this.reverseSide;
         this.reversePlanned = true;
         this.setupYawTarget = 0.0F;
         this.reverseYawTarget = reverseYawTarget(requiredYaw(var2));
         this.phase = VehicleTurnaroundManeuver.Phase.BRAKE_TO_REVERSE;
      } else {
         this.reverseSide = selectReverseSide(var1, this.forwardSide);
         float var11 = forwardClearance(var1, this.forwardSide);
         this.currentCommittedClearance = var11;
         this.currentCommittedBlocker = forwardBlocker(var1, this.forwardSide);
         this.reversePlanned = var11 + 0.22F < this.requiredForwardDistance(var6);
         this.setupYawTarget = clamp(var6 * 0.56F, MIN_SETUP_YAW, MAX_SETUP_YAW);
         this.reverseYawTarget = reverseYawTarget(var6);
         this.phase = VehicleTurnaroundManeuver.Phase.FORWARD_ARC;
      }

      this.startedAtMs = var4;
      this.phaseStartedAtMs = var4;
      this.lastHeading = var3;
      this.hasHeading = true;
      return true;
   }

   VehicleTurnaroundManeuver.Command updateForward(VehicleTurnaroundPlanner.Decision var1, float var2, boolean var3, float var4, float var5, long var6) {
      if (!this.active()) {
         return VehicleTurnaroundManeuver.Command.NONE;
      } else {
         this.updateHeading(var4, false);
         if (var3 && !(var2 <= EXIT_ANGLE_RADIANS)) {
            if (this.reverseSide == 0 && reverseUsable(var1, -this.forwardSide)) {
               this.reverseSide = -this.forwardSide;
            }

            if (this.phase == VehicleTurnaroundManeuver.Phase.BRAKE_TO_REVERSE) {
               return VehicleTurnaroundManeuver.Command.START_REVERSE;
            } else if (this.phase == VehicleTurnaroundManeuver.Phase.BLOCKED) {
               if (this.forwardSide != 0 || var1 == null || !var1.measured || var1.forwardSide == 0 && var1.reverseSide == 0) {
                  if (reverseUsable(var1, this.reverseSide)) {
                     this.phase = VehicleTurnaroundManeuver.Phase.BRAKE_TO_REVERSE;
                     this.phaseStartedAtMs = var6;
                     return VehicleTurnaroundManeuver.Command.START_REVERSE;
                  } else {
                     return VehicleTurnaroundManeuver.Command.BLOCKED;
                  }
               } else {
                  this.commit(var1, var2, var4, var6);
                  return this.phase == VehicleTurnaroundManeuver.Phase.BRAKE_TO_REVERSE
                     ? VehicleTurnaroundManeuver.Command.START_REVERSE
                     : VehicleTurnaroundManeuver.Command.FORWARD;
               }
            } else if (this.phase == VehicleTurnaroundManeuver.Phase.FORWARD_EXIT) {
               this.currentCommittedClearance = forwardClearance(var1, this.forwardSide);
               this.currentCommittedBlocker = forwardBlocker(var1, this.forwardSide);
               float var12 = Math.max(1.1F, var1 != null ? var1.minimumForwardClearance * 0.45F : 1.1F);
               float var13 = VehicleTurnaroundPlanner.stoppingClearance(var5);
               if (this.currentCommittedClearance < Math.max(var12, var13)) {
                  this.phase = VehicleTurnaroundManeuver.Phase.BLOCKED;
                  this.phaseStartedAtMs = var6;
                  return VehicleTurnaroundManeuver.Command.BLOCKED;
               } else {
                  return VehicleTurnaroundManeuver.Command.FORWARD;
               }
            } else if (this.phase != VehicleTurnaroundManeuver.Phase.FORWARD_ARC) {
               return VehicleTurnaroundManeuver.Command.NONE;
            } else {
               this.currentCommittedClearance = forwardClearance(var1, this.forwardSide);
               this.currentCommittedBlocker = forwardBlocker(var1, this.forwardSide);
               float var8 = requiredYaw(var2);
               float var9 = this.requiredForwardDistance(var8);
               if (this.currentCommittedClearance + 0.22F < var9) {
                  this.reversePlanned = true;
                  this.setupYawTarget = Math.max(this.forwardRotation, clamp(var8 * 0.56F, MIN_SETUP_YAW, MAX_SETUP_YAW));
                  this.reverseYawTarget = reverseYawTarget(var8);
               }

               float var10 = Math.max(1.05F, VehicleTurnaroundPlanner.stoppingClearance(var5));
               boolean var11 = this.forwardRotation >= this.setupYawTarget
                  || var6 - this.startedAtMs >= 1900L
                  || this.currentCommittedClearance <= Math.max(var10, var1.minimumForwardClearance + 0.3F);
               if (this.reversePlanned && var11) {
                  if (reverseUsable(var1, this.reverseSide)) {
                     this.phase = VehicleTurnaroundManeuver.Phase.BRAKE_TO_REVERSE;
                     this.phaseStartedAtMs = var6;
                     return VehicleTurnaroundManeuver.Command.START_REVERSE;
                  }

                  if (this.currentCommittedClearance <= var10) {
                     this.phase = VehicleTurnaroundManeuver.Phase.BLOCKED;
                     this.phaseStartedAtMs = var6;
                     return VehicleTurnaroundManeuver.Command.BLOCKED;
                  }
               }

               return VehicleTurnaroundManeuver.Command.FORWARD;
            }
         } else {
            this.clear();
            return VehicleTurnaroundManeuver.Command.COMPLETE;
         }
      }
   }

   void onReverseStarted(float var1, long var2) {
      if (this.active()) {
         this.phase = VehicleTurnaroundManeuver.Phase.REVERSE_ARC;
         this.phaseStartedAtMs = var2;
         this.reverseRotation = 0.0F;
         this.lastHeading = var1;
         this.hasHeading = true;
      }
   }

   void updateReverseHeading(float var1) {
      if (this.phase == VehicleTurnaroundManeuver.Phase.REVERSE_ARC) {
         this.updateHeading(var1, true);
      }
   }

   boolean shouldFinishReverse(boolean var1, float var2, float var3, float var4, long var5) {
      if (this.phase != VehicleTurnaroundManeuver.Phase.REVERSE_ARC) {
         return false;
      } else if (var5 >= 2300L) {
         return true;
      } else if (var5 >= 650L && !(var4 >= 7.0F)) {
         float var7 = Math.max(1.0F, var3);
         boolean var8 = var2 >= var7;
         boolean var9 = this.reverseRotation >= this.reverseYawTarget;
         return var8 && (var9 || !var1);
      } else {
         return false;
      }
   }

   void onReverseComplete(long var1) {
      if (this.active()) {
         this.phase = VehicleTurnaroundManeuver.Phase.FORWARD_EXIT;
         this.phaseStartedAtMs = var1;
         this.reversePlanned = false;
      }
   }

   boolean active() {
      return this.phase != VehicleTurnaroundManeuver.Phase.NONE;
   }

   VehicleTurnaroundManeuver.Phase phase() {
      return this.phase;
   }

   String phaseName() {
      return this.phase.name().toLowerCase();
   }

   int forwardSide() {
      return this.forwardSide;
   }

   int reverseSide() {
      return this.reverseSide;
   }

   float speedCap() {
      if (!this.active()) {
         return 0.0F;
      } else if (this.phase == VehicleTurnaroundManeuver.Phase.BRAKE_TO_REVERSE || this.phase == VehicleTurnaroundManeuver.Phase.BLOCKED) {
         return 0.0F;
      } else if (this.phase == VehicleTurnaroundManeuver.Phase.REVERSE_ARC) {
         return 7.0F;
      } else if (this.phase == VehicleTurnaroundManeuver.Phase.FORWARD_EXIT) {
         return 9.5F;
      } else if (this.reversePlanned) {
         return 7.5F;
      } else {
         return "clear".equals(this.currentCommittedBlocker) ? 10.5F : 8.5F;
      }
   }

   long phaseAgeMs(long var1) {
      return this.active() && this.phaseStartedAtMs > 0L ? Math.max(0L, var1 - this.phaseStartedAtMs) : 0L;
   }

   float forwardRotation() {
      return this.forwardRotation;
   }

   float reverseRotation() {
      return this.reverseRotation;
   }

   void clear() {
      this.phase = VehicleTurnaroundManeuver.Phase.NONE;
      this.forwardSide = 0;
      this.reverseSide = 0;
      this.turnRadius = 0.0F;
      this.forwardRotation = 0.0F;
      this.reverseRotation = 0.0F;
      this.setupYawTarget = 0.0F;
      this.reverseYawTarget = 0.0F;
      this.lastHeading = 0.0F;
      this.hasHeading = false;
      this.reversePlanned = false;
      this.startedAtMs = 0L;
      this.phaseStartedAtMs = 0L;
      this.currentCommittedClearance = 0.0F;
      this.currentCommittedBlocker = "not_measured";
   }

   private void updateHeading(float var1, boolean var2) {
      if (!this.hasHeading) {
         this.lastHeading = var1;
         this.hasHeading = true;
      } else {
         float var3 = wrapAngle(var1 - this.lastHeading);
         this.lastHeading = var1;
         float var4 = Math.max(0.0F, var3 * this.forwardSide);
         if (var2) {
            this.reverseRotation += var4;
         } else {
            this.forwardRotation += var4;
         }
      }
   }

   private float requiredForwardDistance(float var1) {
      return Math.max(0.0F, var1) * this.turnRadius + 0.38F;
   }

   private static float requiredYaw(float var0) {
      return Math.max(0.0F, var0 - EXIT_ANGLE_RADIANS);
   }

   private static float reverseYawTarget(float var0) {
      return clamp(var0 * 0.65F, MIN_REVERSE_YAW, MAX_REVERSE_YAW);
   }

   private static float forwardClearance(VehicleTurnaroundPlanner.Decision var0, int var1) {
      if (var0 == null) {
         return 0.0F;
      } else {
         return var1 < 0 ? var0.forwardLeftClearance : var0.forwardRightClearance;
      }
   }

   private static String forwardBlocker(VehicleTurnaroundPlanner.Decision var0, int var1) {
      if (var0 == null) {
         return "not_measured";
      } else {
         return var1 < 0 ? var0.forwardLeftBlocker : var0.forwardRightBlocker;
      }
   }

   private static float reverseClearance(VehicleTurnaroundPlanner.Decision var0, int var1) {
      if (var0 == null) {
         return 0.0F;
      } else {
         return var1 < 0 ? var0.reverseLeftClearance : var0.reverseRightClearance;
      }
   }

   private static boolean reverseUsable(VehicleTurnaroundPlanner.Decision var0, int var1) {
      return var0 != null && var1 != 0 && reverseClearance(var0, var1) >= Math.max(1.05F, var0.minimumReverseClearance * 0.92F);
   }

   private static int selectReverseSide(VehicleTurnaroundPlanner.Decision var0, int var1) {
      int var2 = -normalizeSide(var1);
      return reverseUsable(var0, var2) ? var2 : 0;
   }

   private static int normalizeSide(int var0) {
      return var0 < 0 ? -1 : (var0 > 0 ? 1 : 0);
   }

   private static float wrapAngle(float var0) {
      float var1 = var0;

      while (var1 > Math.PI) {
         var1 -= (float) (Math.PI * 2);
      }

      while (var1 <= -Math.PI) {
         var1 += (float) (Math.PI * 2);
      }

      return var1;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static enum Command {
      NONE,
      FORWARD,
      START_REVERSE,
      BLOCKED,
      COMPLETE;
   }

   static enum Phase {
      NONE,
      FORWARD_ARC,
      BRAKE_TO_REVERSE,
      REVERSE_ARC,
      FORWARD_EXIT,
      BLOCKED;
   }
}
