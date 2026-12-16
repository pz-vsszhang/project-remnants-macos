package npcfw.vehicle;

final class VehicleBypassState {
   private static final long MAX_MANEUVER_MS = 20000L;
   private static final long EARLY_TRAJECTORY_CORRECTION_MS = 900L;
   private static final float EARLY_TRAJECTORY_CORRECTION_DISTANCE = 3.0F;
   private static final float MIN_REJOIN_DISTANCE = 10.0F;
   private static final float EARLY_RETURN_OVERLAP_MARGIN = 0.45F;
   private VehicleBypassState.Phase phase = VehicleBypassState.Phase.NONE;
   private VehicleObstacleScanner.Kind kind = VehicleObstacleScanner.Kind.NONE;
   private int side;
   private float offset;
   private float blockerX;
   private float blockerY;
   private float blockerRadius;
   private float speedCap;
   private boolean frontCleared;
   private float approachStartedProgress;
   private float approachDistance;
   private float rejoinStartedProgress;
   private float rejoinDistance;
   private float rejoinStartedOffset;
   private long startedAtMs;
   private long lastSeenMs;
   private VehicleBypassTrajectory trajectory;
   private float offRoadRatio = Float.NaN;
   private boolean earlyTrajectoryCorrected;
   private float trajectoryProgress;
   private int trajectorySegmentHint;
   private boolean hasTrajectoryProgress;
   private float lastGuideX;
   private float lastGuideY;
   private boolean hasLastGuidePosition;

   void observe(VehicleObstacleScanner.Kind var1, int var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, long var10) {
      this.observe(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, null);
   }

   void observe(
      VehicleObstacleScanner.Kind var1,
      int var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      long var10,
      VehicleBypassTrajectory var12
   ) {
      this.observe(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var12, Float.NaN);
   }

   void observe(
      VehicleObstacleScanner.Kind var1,
      int var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      long var10,
      VehicleBypassTrajectory var12,
      float var13
   ) {
      int var14 = var2 < 0 ? -1 : (var2 > 0 ? 1 : 0);
      if (var14 != 0 && !(var3 <= 0.05F)) {
         if (!this.active()) {
            this.begin(var1, var14, var3, var4, var5, var6, var7, var8, var9, var10, var12, var13);
         } else if (!this.sameBlocker(var1, var4, var5, var6)) {
            if (this.phase == VehicleBypassState.Phase.REJOIN) {
               this.begin(var1, var14, var3, var4, var5, var6, var7, var8, var9, var10, var12, var13);
            }
         } else if (this.shouldCorrectEarlyTrajectory(var14, var12, var13, var10)) {
            this.correctEarlyTrajectory(var14, var3, var6, var7, var8, var9, var10, var12, var13);
         } else {
            if (var14 == this.side) {
               this.offset = Math.max(this.offset, var3);
            }

            this.blockerRadius = Math.max(this.blockerRadius, var6);
            this.speedCap = mergeSpeedCap(this.speedCap, var7);
            this.lastSeenMs = var10;
         }
      }
   }

   void update(float var1, float var2, float var3, float var4, float var5, float var6, long var7) {
      this.update(var1, var2, var1, var2, var3, var4, var5, var6, var7);
   }

   void update(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, long var9) {
      if (this.active()) {
         if (var9 < this.startedAtMs || var9 - this.startedAtMs > 20000L) {
            this.clear();
         } else if (this.trajectory != null) {
            float var17 = 0.0F;
            if (this.hasLastGuidePosition) {
               float var18 = var3 - this.lastGuideX;
               float var20 = var4 - this.lastGuideY;
               float var14 = (float)Math.sqrt(var5 * var5 + var6 * var6);
               if (var14 > 0.001F) {
                  var17 = Math.max(0.0F, var18 * var5 / var14 + var20 * var6 / var14);
               }
            }

            VehicleDrivePath.Projection var19 = this.trajectory
               .project(var3, var4, this.trajectoryProgress, this.hasTrajectoryProgress, var17, this.trajectorySegmentHint);
            this.lastGuideX = var3;
            this.lastGuideY = var4;
            this.hasLastGuidePosition = true;
            if (var19 != null) {
               this.trajectoryProgress = var19.routeDistance;
               this.trajectorySegmentHint = var19.segmentIndex;
               this.hasTrajectoryProgress = true;
               this.phase = this.trajectory.phaseAt(this.trajectoryProgress);
            }

            if (this.trajectoryProgress >= this.trajectory.totalLength() - 0.65F || this.trajectory.passedEnd(var3, var4, this.trajectoryProgress)) {
               this.clear();
            }
         } else {
            float var11 = (float)Math.sqrt(var5 * var5 + var6 * var6);
            if (!(var11 < 0.001F)) {
               var5 /= var11;
               var6 /= var11;
               float var12 = (this.blockerX - var1) * var5 + (this.blockerY - var2) * var6;
               float var13 = Math.max(2.5F, Math.max(0.5F, var8) + Math.max(0.5F, this.blockerRadius) + 1.0F);
               if (var12 <= Math.max(0.45F, var8 * 0.22F)) {
                  this.frontCleared = true;
               }

               if (this.phase == VehicleBypassState.Phase.APPROACH && var12 <= var13) {
                  this.phase = VehicleBypassState.Phase.PASS;
               }

               if ((this.phase == VehicleBypassState.Phase.APPROACH || this.phase == VehicleBypassState.Phase.PASS) && var12 < -var13) {
                  this.rejoinStartedOffset = this.approachOffset(var7);
                  this.phase = VehicleBypassState.Phase.REJOIN;
                  this.rejoinStartedProgress = var7;
                  this.rejoinDistance = Math.max(10.0F, this.rejoinStartedOffset * 4.5F);
               }

               if (this.phase == VehicleBypassState.Phase.REJOIN && var7 >= this.rejoinStartedProgress + this.rejoinDistance) {
                  this.clear();
               }
            }
         }
      }
   }

   boolean active() {
      return this.phase != VehicleBypassState.Phase.NONE;
   }

   boolean hasCommittedTrajectory() {
      return this.active() && this.trajectory != null;
   }

   boolean shouldReturnToLane(float var1, float var2, float var3, float var4, float var5) {
      if (!this.hasCommittedTrajectory()) {
         return false;
      } else {
         float var6 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         if (var6 < 0.001F) {
            return false;
         } else {
            var3 /= var6;
            var4 /= var6;
            float var7 = (this.blockerX - var1) * var3 + (this.blockerY - var2) * var4;
            float var8 = Math.max(0.75F, Math.max(0.5F, var5) + Math.max(0.5F, this.blockerRadius) - 0.45F);
            return var7 <= -var8;
         }
      }
   }

   VehicleBypassState.Phase phase() {
      return this.phase;
   }

   int side() {
      return this.side;
   }

   float offset(float var1) {
      if (!this.active()) {
         return 0.0F;
      } else if (this.phase != VehicleBypassState.Phase.REJOIN) {
         return this.approachOffset(var1);
      } else if (this.rejoinDistance <= 0.01F) {
         return 0.0F;
      } else {
         float var2 = clamp((var1 - this.rejoinStartedProgress) / this.rejoinDistance, 0.0F, 1.0F);
         float var3 = var2 * var2 * (3.0F - 2.0F * var2);
         return this.rejoinStartedOffset * (1.0F - var3);
      }
   }

   float speedCap(float var1) {
      if (this.trajectory != null) {
         return this.trajectory.speedCap(this.trajectoryProgress);
      } else {
         return this.active() && !this.frontCleared && !(this.speedCap <= 0.0F) ? this.speedCap : 0.0F;
      }
   }

   VehicleDrivePath.Sample trajectoryTarget(float var1, float var2, float var3) {
      return this.active() && this.trajectory != null ? this.trajectory.target(this.trajectoryProgress, var1, this.trajectorySegmentHint, var2, var3) : null;
   }

   VehicleBypassTrajectory trajectory() {
      return this.trajectory;
   }

   float trajectoryProgress() {
      return this.trajectoryProgress;
   }

   float offRoadRatio() {
      return this.offRoadRatio;
   }

   VehicleObstacleScanner.Kind kind() {
      return this.kind;
   }

   float blockerX() {
      return this.blockerX;
   }

   float blockerY() {
      return this.blockerY;
   }

   float blockerRadius() {
      return this.blockerRadius;
   }

   boolean matches(VehicleObstacleScanner.Kind var1, float var2, float var3, float var4) {
      return this.active() && this.sameBlocker(var1, var2, var3, var4);
   }

   long lastSeenMs() {
      return this.lastSeenMs;
   }

   void clear() {
      this.phase = VehicleBypassState.Phase.NONE;
      this.kind = VehicleObstacleScanner.Kind.NONE;
      this.side = 0;
      this.offset = 0.0F;
      this.blockerX = 0.0F;
      this.blockerY = 0.0F;
      this.blockerRadius = 0.0F;
      this.speedCap = 0.0F;
      this.frontCleared = false;
      this.approachStartedProgress = 0.0F;
      this.approachDistance = 0.0F;
      this.rejoinStartedProgress = 0.0F;
      this.rejoinDistance = 0.0F;
      this.rejoinStartedOffset = 0.0F;
      this.startedAtMs = 0L;
      this.lastSeenMs = 0L;
      this.trajectory = null;
      this.offRoadRatio = Float.NaN;
      this.earlyTrajectoryCorrected = false;
      this.trajectoryProgress = 0.0F;
      this.trajectorySegmentHint = 0;
      this.hasTrajectoryProgress = false;
      this.lastGuideX = 0.0F;
      this.lastGuideY = 0.0F;
      this.hasLastGuidePosition = false;
   }

   private void begin(
      VehicleObstacleScanner.Kind var1,
      int var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      long var10,
      VehicleBypassTrajectory var12,
      float var13
   ) {
      this.phase = VehicleBypassState.Phase.APPROACH;
      this.kind = var1 != null ? var1 : VehicleObstacleScanner.Kind.NONE;
      this.side = var2;
      this.offset = var3;
      this.blockerX = var4;
      this.blockerY = var5;
      this.blockerRadius = Math.max(0.5F, var6);
      this.speedCap = Math.max(0.0F, var7);
      this.frontCleared = false;
      this.approachStartedProgress = var9;
      this.approachDistance = Math.max(3.0F, var8);
      this.rejoinStartedProgress = var9;
      this.rejoinDistance = Math.max(10.0F, this.offset * 4.5F);
      this.rejoinStartedOffset = this.offset;
      this.startedAtMs = var10;
      this.lastSeenMs = var10;
      this.trajectory = var12;
      this.offRoadRatio = var13;
      this.earlyTrajectoryCorrected = false;
      this.trajectoryProgress = 0.0F;
      this.trajectorySegmentHint = 0;
      this.hasTrajectoryProgress = false;
      this.hasLastGuidePosition = false;
   }

   private boolean shouldCorrectEarlyTrajectory(int var1, VehicleBypassTrajectory var2, float var3, long var4) {
      return this.phase == VehicleBypassState.Phase.APPROACH
            && this.trajectory != null
            && var2 != null
            && !this.earlyTrajectoryCorrected
            && var1 != this.side
            && var4 >= this.startedAtMs
            && var4 - this.startedAtMs <= 900L
            && !(this.trajectoryProgress > 3.0F)
            && Float.isFinite(this.offRoadRatio)
            && Float.isFinite(var3)
         ? VehicleObstacleScanner.compareRoadUse(var3, this.offRoadRatio) < 0
         : false;
   }

   private void correctEarlyTrajectory(
      int var1, float var2, float var3, float var4, float var5, float var6, long var7, VehicleBypassTrajectory var9, float var10
   ) {
      this.side = var1;
      this.offset = var2;
      this.blockerRadius = Math.max(this.blockerRadius, var3);
      this.speedCap = Math.max(0.0F, var4);
      this.frontCleared = false;
      this.approachStartedProgress = var6;
      this.approachDistance = Math.max(3.0F, var5);
      this.rejoinStartedProgress = var6;
      this.rejoinDistance = Math.max(10.0F, this.offset * 4.5F);
      this.rejoinStartedOffset = this.offset;
      this.lastSeenMs = var7;
      this.trajectory = var9;
      this.offRoadRatio = var10;
      this.earlyTrajectoryCorrected = true;
      this.trajectoryProgress = 0.0F;
      this.trajectorySegmentHint = 0;
      this.hasTrajectoryProgress = false;
      this.hasLastGuidePosition = false;
   }

   private boolean sameBlocker(VehicleObstacleScanner.Kind var1, float var2, float var3, float var4) {
      if (var1 != this.kind) {
         return false;
      } else {
         float var5 = var2 - this.blockerX;
         float var6 = var3 - this.blockerY;
         float var7 = Math.max(3.0F, Math.max(this.blockerRadius, Math.max(0.5F, var4)) + 1.5F);
         return var5 * var5 + var6 * var6 <= var7 * var7;
      }
   }

   private static float mergeSpeedCap(float var0, float var1) {
      if (var1 <= 0.0F) {
         return var0;
      } else {
         return var0 > 0.0F ? Math.min(var0, var1) : var1;
      }
   }

   private float approachOffset(float var1) {
      if (this.approachDistance <= 0.01F) {
         return this.offset;
      } else {
         float var2 = clamp((var1 - this.approachStartedProgress) / this.approachDistance, 0.0F, 1.0F);
         float var3 = var2 * var2 * (3.0F - 2.0F * var2);
         return this.offset * var3;
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static enum Phase {
      NONE,
      APPROACH,
      PASS,
      REJOIN;
   }
}
