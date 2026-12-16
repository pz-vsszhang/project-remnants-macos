package npcfw.vehicle;

import java.util.Collections;
import java.util.List;

final class VehiclePathFollower {
   private static final float STEERING_GAIN = 1.8F;
   private final VehicleDrivePath path;
   private final float wheelbase;
   private final float maximumSteeringAngle;
   private final float guidedPrefixLength;
   private final VehicleJunctionProfile junctionProfile;
   private boolean hasProgress;
   private float progress;
   private int segmentHint;
   private boolean hasPosition;
   private float lastX;
   private float lastY;
   private boolean hasSteering;
   private float lastSteering;
   private float lastLookaheadDistance = 6.0F;
   private float lastSignedCurvature;

   VehiclePathFollower(VehicleRoadPath.Route var1) {
      this(var1, null, Collections.emptyList());
   }

   VehiclePathFollower(VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2) {
      this(var1, var2, Collections.emptyList());
   }

   VehiclePathFollower(VehicleRoadPath.Route var1, VehicleAccess.VehicleGeometry var2, List<PackedRoadGraph.JunctionMatch> var3) {
      this.path = VehicleDrivePath.fromRoute(var1);
      this.wheelbase = var2 != null ? var2.wheelbase : 1.35F;
      this.maximumSteeringAngle = var2 != null ? var2.maxSteeringAngle : 0.3F;
      this.guidedPrefixLength = var1 != null ? var1.guidedPrefixLength : 0.0F;
      this.junctionProfile = VehicleJunctionProfile.build(this.path, var1, var3);
   }

   boolean isEmpty() {
      return this.path.isEmpty();
   }

   float progress() {
      return this.progress;
   }

   boolean hasProgress() {
      return this.hasProgress;
   }

   VehicleDrivePath drivePath() {
      return this.path;
   }

   float activeLookaheadDistance() {
      return this.lastLookaheadDistance;
   }

   float activeSignedCurvature() {
      return this.lastSignedCurvature;
   }

   float localCorridorSpeedCap(float var1) {
      float var2 = var1;
      float var3 = Math.min(this.path.totalLength(), this.progress + 14.0F);

      for (float var4 = this.progress; var4 <= var3; var4++) {
         float var5 = this.path.curvatureAt(var4);
         if (!(var5 < 0.015F)) {
            float var6 = (float)Math.sqrt(1.4F / var5);
            float var7 = (float)Math.sqrt(var6 * var6 + 2.8F * (var4 - this.progress));
            var2 = Math.min(var2, var7 * 3.6F);
         }
      }

      return Math.max(8.0F, var2);
   }

   float junctionSpeedCap(float var1, float var2) {
      return this.junctionProfile.speedCap(this.progress, var1, var2);
   }

   boolean junctionTurnCommitted() {
      return this.junctionProfile.turnCommitted(this.progress);
   }

   String junctionPhase() {
      return this.junctionProfile.phase(this.progress);
   }

   float junctionAngle() {
      return this.junctionProfile.activeAngle(this.progress);
   }

   int junctionCount() {
      return this.junctionProfile.size();
   }

   VehicleDrivePath.Projection project(float var1, float var2) {
      float var3 = this.hasPosition ? distance(var1, var2, this.lastX, this.lastY) : 0.0F;
      VehicleDrivePath.Projection var4 = this.path
         .project(
            var1,
            var2,
            this.progress,
            this.hasProgress,
            var3,
            this.segmentHint,
            this.hasProgress ? this.junctionProfile.projectionCeiling(this.progress, var3, this.path.totalLength()) : this.path.totalLength()
         );
      this.lastX = var1;
      this.lastY = var2;
      this.hasPosition = true;
      if (var4 == null) {
         return null;
      } else {
         this.progress = this.hasProgress ? Math.max(this.progress, var4.routeDistance) : var4.routeDistance;
         this.hasProgress = true;
         this.segmentHint = var4.segmentIndex;
         return var4;
      }
   }

   VehicleDrivePath.Sample lookahead(VehicleDrivePath.Projection var1, float var2) {
      return this.lookahead(var1, var2, Float.POSITIVE_INFINITY);
   }

   VehicleDrivePath.Sample lookahead(VehicleDrivePath.Projection var1, float var2, float var3) {
      if (var1 == null) {
         return null;
      } else {
         this.lastLookaheadDistance = this.junctionProfile.limitLookahead(var1.routeDistance, var2, this.path.bendLookaheadDistance(var1.routeDistance, var2));
         this.lastLookaheadDistance = Math.min(this.lastLookaheadDistance, var3);
         float var4 = var1.routeDistance + this.lastLookaheadDistance;
         this.lastSignedCurvature = this.path.signedCurvatureAt(var1.routeDistance + this.lastLookaheadDistance * 0.55F);
         return this.path.sample(var4, var1.segmentIndex);
      }
   }

   VehicleDrivePath.Sample sample(float var1, int var2) {
      return this.path.sample(var1, var2);
   }

   float steering(float var1, float var2, long var3) {
      return this.steering(var1, var2, 0.0F, 0.0F, var3);
   }

   float steering(float var1, float var2, float var3, float var4, long var5) {
      return this.steering(var1, var2, this.lastLookaheadDistance, var3, var4, var5);
   }

   float steering(float var1, float var2, float var3, float var4, float var5, long var6) {
      float var8 = desiredPathSteering(var1, var2, this.lastLookaheadDistance, this.wheelbase, this.maximumSteeringAngle, this.lastSignedCurvature);
      if (this.guidedPrefixLength > 0.0F && this.progress <= this.guidedPrefixLength + 1.0F) {
         var8 = localPathSteering(var1, var3, this.wheelbase, this.maximumSteeringAngle);
      }

      var8 = yawDampedSteering(var8, var5, var4, this.wheelbase, this.maximumSteeringAngle);
      this.hasSteering = true;
      this.lastSteering = var8;
      return this.lastSteering;
   }

   void recordExternalSteering(float var1, long var2) {
      this.hasSteering = true;
      this.lastSteering = clamp(var1, -1.0F, 1.0F);
   }

   static float desiredSteering(float var0, float var1) {
      if (!(var1 < 0.002F) && !(Math.abs(var0) < 1.0E-4F)) {
         float var2 = clamp(var1 * 1.8F, 0.0F, 1.0F);
         return var0 < 0.0F ? -var2 : var2;
      } else {
         return 0.0F;
      }
   }

   static float desiredPathSteering(float var0, float var1, float var2, float var3, float var4, float var5) {
      return desiredSteering(var0, var1);
   }

   static float localPathSteering(float var0, float var1, float var2, float var3) {
      float var4 = Math.max(1.5F, var1);
      float var5 = 2.0F * var0 / var4;
      float var6 = (float)Math.atan(var2 * var5);
      return clamp(var6 / Math.max(0.18F, var3), -1.0F, 1.0F);
   }

   static float yawDampedSteering(float var0, float var1, float var2, float var3, float var4) {
      float var5 = clamp(var0, -1.0F, 1.0F);
      float var6 = Math.abs(var2) / 3.6F;
      if (!(var6 < 2.0F) && Float.isFinite(var1)) {
         float var7 = clamp(var3, 0.85F, 3.8F);
         float var8 = clamp(var4, 0.18F, 0.58F);
         float var9 = var6 / var7 * (float)Math.tan(var5 * var8);
         float var10 = var9 + (var9 - var1) * 0.35F;
         float var11 = (float)Math.atan(var10 * var7 / var6) / var8;
         return clamp(var11, Math.max(-1.0F, var5 - 0.38F), Math.min(1.0F, var5 + 0.38F));
      } else {
         return var5;
      }
   }

   private static float distance(float var0, float var1, float var2, float var3) {
      float var4 = var2 - var0;
      float var5 = var3 - var1;
      return (float)Math.sqrt(var4 * var4 + var5 * var5);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
