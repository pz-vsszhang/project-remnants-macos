package npcfw.vehicle;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import org.joml.Vector3f;
import zombie.characters.IsoPlayer;
import zombie.input.GameKeyboard;
import zombie.iso.IsoCell;
import zombie.iso.IsoWorld;
import zombie.vehicles.BaseVehicle;

public final class VehicleDrivingRecorder {
   private static final long SAMPLE_INTERVAL_MS = 50L;
   private static final int JUNCTION_SCAN_RADIUS = 20;
   private static boolean recording = false;
   private static BufferedWriter writer = null;
   private static File activeFile = null;
   private static long startedMs = 0L;
   private static long lastSampleMs = 0L;
   private static int sampleIndex = 0;
   private static float lastSpeedKmh = Float.NaN;
   private static float lastAngleDeg = Float.NaN;
   private static float lastX = Float.NaN;
   private static float lastY = Float.NaN;
   private static float cumulativeDistance = 0.0F;
   private static final int HARD_SQUARE_RADIUS = 32;
   private static float lastSquaresX = Float.NaN;
   private static float lastSquaresY = Float.NaN;
   private static WeakReference<IsoPlayer> recordedPlayer = new WeakReference<>(null);
   private static WeakReference<Object> recordedEventVehicle = new WeakReference<>(null);
   private static int lastObstacleSnapshotId = -1;
   private static int lastBypassTrajectoryId = -1;
   private static VehicleRoadPath.Route lastRecordedRoute;
   private static String lastSavedPath = "";
   private static String lastError = "";

   private VehicleDrivingRecorder() {
   }

   public static synchronized boolean toggle(IsoPlayer var0) {
      if (recording) {
         stop();
         return false;
      } else {
         return start(var0);
      }
   }

   public static synchronized boolean start(IsoPlayer var0) {
      if (recording) {
         return true;
      } else {
         lastError = "";
         lastSavedPath = "";
         if (var0 == null) {
            lastError = "No active player";
            return false;
         } else {
            Object var1 = VehicleAccess.getCurrentVehicle(var0);
            if (var1 == null) {
               lastError = "Enter a vehicle before recording";
               return false;
            } else {
               try {
                  File var2 = new File("NPCFW_drive_records");
                  if (!var2.exists() && !var2.mkdirs()) {
                     lastError = "Could not create NPCFW_drive_records";
                     return false;
                  } else {
                     String var3 = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                     activeFile = new File(var2, "npcfw_drive_" + var3 + ".csv");
                     writer = new BufferedWriter(new FileWriter(activeFile));
                     writer.write(header());
                     writer.newLine();
                     startedMs = System.currentTimeMillis();
                     lastSampleMs = 0L;
                     sampleIndex = 0;
                     lastSpeedKmh = Float.NaN;
                     resetMotionHistory();
                     recordedEventVehicle = new WeakReference<>(var1);
                     lastObstacleSnapshotId = -1;
                     lastBypassTrajectoryId = -1;
                     lastRecordedRoute = null;
                     recordedPlayer = new WeakReference<>(var0);
                     recording = true;
                     return true;
                  }
               } catch (IOException var4) {
                  closeWriterQuietly();
                  lastError = var4.getMessage() != null ? var4.getMessage() : var4.getClass().getSimpleName();
                  return false;
               }
            }
         }
      }
   }

   public static synchronized String stop() {
      if (!recording && activeFile != null) {
         return activeFile.getAbsolutePath();
      } else {
         recording = false;
         closeWriterQuietly();
         if (activeFile != null) {
            lastSavedPath = activeFile.getAbsolutePath();
         }

         recordedPlayer = new WeakReference<>(null);
         recordedEventVehicle = new WeakReference<>(null);
         lastObstacleSnapshotId = -1;
         lastBypassTrajectoryId = -1;
         lastRecordedRoute = null;
         return lastSavedPath;
      }
   }

   public static synchronized boolean isRecording() {
      return recording;
   }

   public static synchronized String getLastSavedPath() {
      return lastSavedPath != null ? lastSavedPath : "";
   }

   public static synchronized String getLastError() {
      return lastError != null ? lastError : "";
   }

   public static synchronized void tick(IsoPlayer var0) {
      if (recording && writer != null) {
         long var1 = System.currentTimeMillis();
         if (lastSampleMs == 0L || var1 - lastSampleMs >= 50L) {
            IsoPlayer var3 = recordedPlayer.get();
            if (var3 == null) {
               var3 = var0;
            }

            if (var3 != null) {
               try {
                  writeSample(var3, var1);
                  lastSampleMs = var1;
                  if (sampleIndex % 80 == 0) {
                     writer.flush();
                  }
               } catch (Throwable var5) {
                  lastError = var5.getMessage() != null ? var5.getMessage() : var5.getClass().getSimpleName();
               }
            }
         }
      }
   }

   private static void writeSample(IsoPlayer var0, long var1) throws IOException {
      Object var3 = VehicleAccess.getCurrentVehicle(var0);
      boolean var4 = var3 != null;
      float var5 = var4 ? VehicleAccess.getVehicleX(var3) : var0.getX();
      float var6 = var4 ? VehicleAccess.getVehicleY(var3) : var0.getY();
      float var7 = var4 ? VehicleAccess.getVehicleZ(var3) : var0.getZ();
      float var8 = var4 ? VehicleAccess.getSpeedKmh(var3) : 0.0F;
      if (recordedEventVehicle.get() != var3) {
         recordedEventVehicle = new WeakReference<>(var3);
         lastObstacleSnapshotId = -1;
         lastBypassTrajectoryId = -1;
         lastRecordedRoute = null;
         resetMotionHistory();
      }

      Vector3f var9 = var4 ? VehicleAccess.getForwardVector(var3) : null;
      float var10 = 1.0F;
      float var11 = 0.0F;
      if (var9 != null) {
         var10 = var9.x;
         var11 = var9.z;
         float var12 = length(var10, var11);
         if (var12 > 0.001F) {
            var10 /= var12;
            var11 /= var12;
         }
      }

      float var59 = (float)Math.toDegrees(Math.atan2(var11, var10));
      long var13 = lastSampleMs != 0L ? Math.max(0L, var1 - lastSampleMs) : 0L;
      float var15 = var13 > 0L ? Math.max(0.001F, (float)var13 / 1000.0F) : 0.0F;
      float var16 = !Float.isNaN(lastSpeedKmh) && var15 > 0.0F ? (var8 - lastSpeedKmh) / var15 : 0.0F;
      float var17 = !Float.isNaN(lastX) ? var5 - lastX : 0.0F;
      float var18 = !Float.isNaN(lastY) ? var6 - lastY : 0.0F;
      float var19 = (float)Math.sqrt(var17 * var17 + var18 * var18);
      float var20 = -var11;
      float var22 = var17 * var10 + var18 * var11;
      float var23 = var17 * var20 + var18 * var10;
      float var24 = !Float.isNaN(lastAngleDeg) ? shortestAngleDeltaDegrees(var59, lastAngleDeg) : 0.0F;
      float var25 = var15 > 0.0F ? var24 / var15 : 0.0F;
      float var26 = (float)Math.toRadians(var24);
      boolean var27 = var19 > 0.004F && Math.abs(var26) > 0.0015F;
      float var28 = var27 ? var19 / Math.abs(var26) : 0.0F;
      cumulativeDistance += var19;
      String var29 = movementDirection(var22, var19);
      lastSpeedKmh = var8;
      lastAngleDeg = var59;
      lastX = var5;
      lastY = var6;
      boolean var30 = isKeyDown("Forward");
      boolean var31 = isKeyDown("Backward");
      boolean var32 = isKeyDown("Left");
      boolean var33 = isKeyDown("Right");
      boolean var34 = isKeyDown("Brake");
      int var35 = (var33 ? 1 : 0) - (var32 ? 1 : 0);
      int var36 = roadSourceAt(var5, var6, var7);
      boolean var37 = VehicleRoadPath.isTrustedRoadPoint(var5, var6, var7);
      int var38 = roadSourceAt(var5 + var10 * 1.4F, var6 + var11 * 1.4F, var7);
      int var39 = roadSourceAt(var5 - var10 * 1.4F, var6 - var11 * 1.4F, var7);
      int var40 = roadSourceAt(var5 + var20 * 1.0F, var6 + var10 * 1.0F, var7);
      int var41 = roadSourceAt(var5 - var20 * 1.0F, var6 - var10 * 1.0F, var7);
      VehicleRoadModel.LaneSample var42 = VehicleRoadModel.sample(var5, var6, var7, var10, var11);
      float var43 = var42.valid ? var42.width() : 0.0F;
      float var44 = var42.valid ? (var5 - var42.centerX) * var42.sideX + (var6 - var42.centerY) * var42.sideY : 0.0F;
      float var45 = var42.valid ? (float)Math.toDegrees(angleBetween(var10, var11, var42.tangentX, var42.tangentY)) : 0.0F;
      VehicleDrivingRecorder.JunctionInfo var46 = nearestJunction(var5, var6, var7);
      boolean var47 = var4 && VehicleAccess.isInvalidChunkAhead(var3);
      NPCVehicleDriver.Telemetry var48 = var4 ? NPCVehicleDriver.telemetryForVehicle(var3) : null;
      String var49 = var48 != null ? "npc" : "manual";
      VehicleAccess.VehicleGeometry var50 = var4 ? VehicleAccess.getVehicleGeometry(var3) : null;
      boolean var51 = var48 != null && var48.obstacleSnapshotId > 0 && var48.obstacleSnapshotId != lastObstacleSnapshotId;
      if (var51) {
         lastObstacleSnapshotId = var48.obstacleSnapshotId;
      }

      boolean var52 = var48 != null && var48.bypassTrajectoryId > 0 && var48.bypassTrajectoryId != lastBypassTrajectoryId;
      if (var52) {
         lastBypassTrajectoryId = var48.bypassTrajectoryId;
      }

      VehicleObstacleScanner.Result var53 = var48 != null ? var48.obstacle : null;
      VehicleRoadPath.Route var54 = var48 != null ? var48.route : null;
      boolean var55 = var54 != null && var54 != lastRecordedRoute;
      lastRecordedRoute = var54;
      boolean var56 = sampleIndex % 10 == 0 || var55;
      StringBuilder var57 = new StringBuilder(512);
      append(var57, sampleIndex++);
      append(var57, var1);
      append(var57, var1 - startedMs);
      append(var57, var13);
      append(var57, var4 ? 1 : 0);
      append(var57, var49);
      append(var57, fmt(var5));
      append(var57, fmt(var6));
      append(var57, fmt(var7));
      append(var57, fmt(var59));
      append(var57, fmt(var10));
      append(var57, fmt(var11));
      append(var57, fmt(var8));
      append(var57, fmt(Math.abs(var8)));
      append(var57, fmt(var16));
      append(var57, fmt(var17));
      append(var57, fmt(var18));
      append(var57, fmt(var19));
      append(var57, fmt(var22));
      append(var57, fmt(var23));
      append(var57, fmt(cumulativeDistance));
      append(var57, var29);
      append(var57, fmt(var24));
      append(var57, fmt(var25));
      append(var57, var27 ? fmt(var28) : "");
      append(var57, var27 ? 1 : 0);
      append(var57, var50 != null ? fmt(var50.halfWidth) : "");
      append(var57, var50 != null ? fmt(var50.halfLength) : "");
      append(var57, var50 != null ? fmt(var50.wheelbase) : "");
      append(var57, var50 != null ? fmt(var50.minimumTurnRadius) : "");
      append(var57, var50 != null ? fmt(var50.sweptHalfWidth) : "");
      append(var57, var30 ? 1 : 0);
      append(var57, var31 ? 1 : 0);
      append(var57, var32 ? 1 : 0);
      append(var57, var33 ? 1 : 0);
      append(var57, var34 ? 1 : 0);
      append(var57, var35);
      append(var57, sourceName(var36));
      append(var57, var37 ? 1 : 0);
      append(var57, sourceName(var38));
      append(var57, sourceName(var40));
      append(var57, sourceName(var41));
      append(var57, sourceName(var39));
      append(var57, var42.valid ? 1 : 0);
      append(var57, fmt(var42.centerX));
      append(var57, fmt(var42.centerY));
      append(var57, fmt(var43));
      append(var57, fmt(var42.leftExtent));
      append(var57, fmt(var42.rightExtent));
      append(var57, fmt(var42.centerShift));
      append(var57, fmt(var44));
      append(var57, fmt(var45));
      append(var57, var46.found ? var46.x : "");
      append(var57, var46.found ? var46.y : "");
      append(var57, var46.found ? fmt(var46.distance) : "");
      append(var57, var46.found ? var46.arms : "");
      append(var57, var46.found ? junctionPhase(var46.distance) : "none");
      append(var57, var47 ? 1 : 0);
      append(var57, var48 != null ? 1 : 0);
      append(var57, var48 != null ? var48.mode : "");
      append(var57, var48 != null ? var48.routeSource : "");
      append(var57, var48 != null ? fmt(var48.routeProgress) : "");
      append(var57, var48 != null ? fmt(var48.routeRemaining) : "");
      append(var57, var48 != null ? fmt(var48.targetSpeed) : "");
      append(var57, var48 != null ? fmt(var48.rawTargetSpeed) : "");
      append(var57, var48 != null ? fmt(var48.bendLookahead) : "");
      append(var57, var48 != null ? fmt(var48.bendCurvature) : "");
      append(var57, var48 != null ? var48.junctionPhase : "");
      append(var57, var48 != null ? fmt((float)Math.toDegrees(var48.junctionAngle)) : "");
      append(var57, var48 != null ? var48.junctionCount : "");
      append(var57, var48 != null ? fmt(var48.curveLimit) : "");
      append(var57, var48 != null ? fmt(var48.arrivalLimit) : "");
      append(var57, var48 != null ? fmt(var48.externalCap) : "");
      append(var57, var48 != null ? var48.control : "");
      append(var57, var48 != null && var48.wrongWay ? 1 : 0);
      append(var57, var48 != null && var48.hardStop ? 1 : 0);
      append(var57, var48 != null && var48.forceCoast ? 1 : 0);
      append(var57, var48 != null ? var48.recoveryState : "");
      append(var57, var48 != null && var48.turnaroundCandidate ? 1 : 0);
      append(var57, var48 != null ? var48.turnaroundEligibility : "");
      append(var57, var48 != null ? var48.turnaroundAttemptId : "");
      append(var57, var48 != null ? var48.turnaroundPhase : "");
      append(var57, var48 != null ? var48.turnaroundPhaseAgeMs : "");
      append(var57, var48 != null ? var48.turnaroundPreferredSide : "");
      append(var57, var48 != null ? fmt(var48.turnaroundForwardLeftClearance) : "");
      append(var57, var48 != null ? fmt(var48.turnaroundForwardRightClearance) : "");
      append(var57, var48 != null ? fmt(var48.turnaroundReverseLeftClearance) : "");
      append(var57, var48 != null ? fmt(var48.turnaroundReverseRightClearance) : "");
      append(var57, var48 != null ? var48.turnaroundForwardLeftBlocker : "");
      append(var57, var48 != null ? var48.turnaroundForwardRightBlocker : "");
      append(var57, var48 != null ? var48.turnaroundReverseLeftBlocker : "");
      append(var57, var48 != null ? var48.turnaroundReverseRightBlocker : "");
      append(var57, var48 != null ? fmt(var48.turnaroundMinimumForwardClearance) : "");
      append(var57, var48 != null ? fmt(var48.turnaroundMinimumReverseClearance) : "");
      append(var57, var48 != null ? var48.turnaroundForwardSide : "");
      append(var57, var48 != null ? var48.turnaroundReverseSide : "");
      append(var57, var48 != null ? var48.turnaroundDecisionReason : "");
      append(var57, var48 != null ? var48.turnaroundAction : "");
      append(var57, var48 != null ? var48.turnaroundDecisionAgeMs : "");
      append(var57, var48 != null && var48.turnaroundReverseClear ? 1 : 0);
      append(var57, var48 != null ? fmt(var48.turnaroundReverseDistance) : "");
      append(var57, var48 != null ? fmt(var48.turnaroundReverseRequiredDistance) : "");
      append(var57, var48 != null ? var48.turnaroundCommittedForwardSide : "");
      append(var57, var48 != null ? var48.turnaroundCommittedReverseSide : "");
      append(var57, var48 != null ? fmt((float)Math.toDegrees(var48.turnaroundForwardYaw)) : "");
      append(var57, var48 != null ? fmt((float)Math.toDegrees(var48.turnaroundReverseYaw)) : "");
      append(var57, var48 != null ? fmt(var48.turnaroundManeuverSpeedCap) : "");
      append(var57, var48 != null ? fmt(var48.appliedSteering) : "");
      append(var57, var48 != null && var48.appliedForward ? 1 : 0);
      append(var57, var48 != null && var48.appliedBackward ? 1 : 0);
      append(var57, var48 != null && var48.appliedBrake ? 1 : 0);
      append(var57, var48 != null && var48.appliedControlMs > 0L ? Math.max(0L, var1 - var48.appliedControlMs) : "");
      append(var57, var48 != null && var48.hasControlTarget ? 1 : 0);
      append(var57, var48 != null && var48.hasControlTarget ? fmt(var48.controlTargetX) : "");
      append(var57, var48 != null && var48.hasControlTarget ? fmt(var48.controlTargetY) : "");
      append(var57, var48 != null && var48.hasControlTarget ? fmt(var48.controlTargetZ) : "");
      append(var57, var48 != null && var48.avoidingObstacle ? 1 : 0);
      append(var57, var48 != null && var48.localPlanAvoiding ? 1 : 0);
      append(var57, var48 != null && var48.localPlanBlockedAhead ? 1 : 0);
      append(var57, var48 != null ? fmt(var48.localPlanSpeedCap) : "");
      append(var57, var48 != null ? var48.obstacleSnapshotId : "");
      append(var57, var51 ? 1 : 0);
      append(var57, var53 != null ? var53.kind.name().toLowerCase(Locale.ROOT) : "none");
      append(var57, var53 != null && var53.blocked ? 1 : 0);
      append(var57, var53 != null && var53.stopNow ? 1 : 0);
      append(var57, var53 != null && var53.dynamic ? 1 : 0);
      append(var57, var53 != null && var53.blocked ? fmt(var53.distance) : "");
      append(var57, var53 != null ? fmt(var53.speedCap) : "");
      append(var57, var53 != null && var53.blocked ? fmt(var53.blockerX) : "");
      append(var57, var53 != null && var53.blocked ? fmt(var53.blockerY) : "");
      append(var57, var53 != null && var53.blocked ? fmt(var53.blockerZ) : "");
      append(var57, var53 != null && var53.blocked ? fmt(var53.blockerRadius) : "");
      append(var57, var53 != null ? var53.hardObstacleMemberCount : "");
      append(var57, var53 != null ? var53.hardObstacleCellCount : "");
      boolean var58 = var53 != null
         && var53.hardObstacleMemberCount > 0
         && Float.isFinite(var53.hardObstacleMinForward)
         && Float.isFinite(var53.hardObstacleMaxForward)
         && Float.isFinite(var53.hardObstacleMinLateral)
         && Float.isFinite(var53.hardObstacleMaxLateral);
      append(var57, var58 ? fmt(var53.hardObstacleMinForward) : "");
      append(var57, var58 ? fmt(var53.hardObstacleMaxForward) : "");
      append(var57, var58 ? fmt(var53.hardObstacleMinLateral) : "");
      append(var57, var58 ? fmt(var53.hardObstacleMaxLateral) : "");
      append(var57, var53 != null && var53.hardObstacleFieldComplete ? 1 : 0);
      append(var57, var53 != null && var53.localPassageImpossible ? 1 : 0);
      append(var57, var53 != null && var53.hasAvoidance ? 1 : 0);
      append(var57, var53 != null ? var53.avoidanceSide : "");
      append(var57, var53 != null ? fmt(var53.avoidanceOffset) : "");
      append(var57, var53 != null ? fmt(var53.avoidanceForward) : "");
      append(var57, var53 != null && var53.hasAvoidance ? fmt(var53.avoidanceOffRoadRatio) : "");
      append(var57, var53 != null && var53.hasAvoidance ? fmt(var53.avoidX) : "");
      append(var57, var53 != null && var53.hasAvoidance ? fmt(var53.avoidY) : "");
      append(var57, var53 != null && var53.hasAvoidance ? fmt(var53.avoidZ) : "");
      append(var57, var53 != null && var53.controlledContact ? 1 : 0);
      append(var57, var53 != null ? var53.zombieClusterSize : "");
      append(var57, var53 != null ? var53.zombieImpactCount : "");
      append(var57, var53 != null ? var53.inspectedSquares : "");
      append(var57, var53 != null ? var53.inspectedMovingObjects : "");
      append(var57, var53 != null ? var53.inspectedVehicles : "");
      append(var57, var53 != null ? var53.scanMicros : "");
      append(var57, var51 && var53 != null ? serializeHazards(var53.observedHazards) : "");
      append(var57, var48 != null && var48.bypassActive ? 1 : 0);
      append(var57, var48 != null ? var48.bypassKind : "none");
      append(var57, var48 != null ? var48.bypassPhase : "none");
      append(var57, var48 != null ? var48.bypassSide : "");
      append(var57, var48 != null && var48.bypassActive && Float.isFinite(var48.bypassOffRoadRatio) ? fmt(var48.bypassOffRoadRatio) : "");
      append(var57, var48 != null ? fmt(var48.bypassProgress) : "");
      append(var57, var48 != null ? fmt(var48.bypassLength) : "");
      append(var57, var48 != null ? fmt(var48.bypassSpeedCap) : "");
      append(var57, var48 != null ? fmt(var48.bypassCurvature) : "");
      append(var57, var48 != null && var48.bypassActive ? fmt(var48.bypassBlockerX) : "");
      append(var57, var48 != null && var48.bypassActive ? fmt(var48.bypassBlockerY) : "");
      append(var57, var48 != null && var48.bypassActive ? fmt(var48.bypassBlockerRadius) : "");
      append(var57, var48 != null ? var48.bypassTrajectoryId : "");
      append(var57, var52 ? 1 : 0);
      append(var57, var52 && var48 != null ? serializeTrajectory(var48.bypassTrajectory) : "");
      append(var57, var55 ? 1 : 0);
      append(var57, var55 ? serializeRoute(var54) : "");
      append(var57, var56 ? serializeNearbyVehicles(var3, var5, var6, var7) : "");
      appendLast(var57, var56 ? serializeHardSquares(var5, var6, var7) : "");
      writer.write(var57.toString());
      writer.newLine();
   }

   static String header() {
      return "sample,timeMs,elapsedMs,sampleDeltaMs,vehiclePresent,driverSource,x,y,z,angleDeg,forwardX,forwardY,speedKmh,speedAbsKmh,accelKmhPerSec,deltaX,deltaY,distanceDelta,longitudinalDelta,lateralDelta,cumulativeDistance,movementDirection,yawDeltaDeg,yawRateDegPerSec,turnRadiusTiles,turnRadiusValid,vehicleHalfWidth,vehicleHalfLength,vehicleWheelbase,vehicleMinimumTurnRadius,vehicleSweptHalfWidth,inputForward,inputBackward,inputLeft,inputRight,inputBrake,steerInput,roadSource,trustedRoad,frontSource,leftSource,rightSource,rearSource,laneValid,laneCenterX,laneCenterY,laneWidth,leftExtent,rightExtent,centerShift,lateralOffset,headingErrorDeg,nearestJunctionX,nearestJunctionY,junctionDist,junctionArms,junctionPhase,invalidChunkAhead,npcDriveActive,npcDriveMode,npcRouteSource,npcRouteProgress,npcRouteRemaining,npcTargetSpeed,npcRawTargetSpeed,npcBendLookahead,npcBendCurvature,npcJunctionPhase,npcJunctionAngleDeg,npcJunctionCount,npcCurveLimit,npcArrivalLimit,npcExternalCap,npcControl,npcWrongWay,npcHardStop,npcForceCoast,npcRecoveryState,npcTurnaroundCandidate,npcTurnaroundEligibility,npcTurnaroundAttemptId,npcTurnaroundPhase,npcTurnaroundPhaseAgeMs,npcTurnaroundPreferredSide,npcTurnaroundForwardLeftClearance,npcTurnaroundForwardRightClearance,npcTurnaroundReverseLeftClearance,npcTurnaroundReverseRightClearance,npcTurnaroundForwardLeftBlocker,npcTurnaroundForwardRightBlocker,npcTurnaroundReverseLeftBlocker,npcTurnaroundReverseRightBlocker,npcTurnaroundMinimumForwardClearance,npcTurnaroundMinimumReverseClearance,npcTurnaroundForwardSide,npcTurnaroundReverseSide,npcTurnaroundDecisionReason,npcTurnaroundAction,npcTurnaroundDecisionAgeMs,npcTurnaroundReverseClear,npcTurnaroundReverseDistance,npcTurnaroundReverseRequiredDistance,npcTurnaroundCommittedForwardSide,npcTurnaroundCommittedReverseSide,npcTurnaroundForwardYawDeg,npcTurnaroundReverseYawDeg,npcTurnaroundManeuverSpeedCap,npcAppliedSteering,npcAppliedForward,npcAppliedBackward,npcAppliedBrake,npcAppliedControlAgeMs,npcHasControlTarget,npcControlTargetX,npcControlTargetY,npcControlTargetZ,npcAvoidingObstacle,npcLocalPlanAvoiding,npcLocalPlanBlockedAhead,npcLocalPlanSpeedCap,npcObstacleSnapshotId,npcObstacleSnapshotNew,npcObstacleKind,npcObstacleBlocked,npcObstacleStopNow,npcObstacleDynamic,npcObstacleDistance,npcObstacleSpeedCap,npcBlockerX,npcBlockerY,npcBlockerZ,npcBlockerRadius,npcHardObstacleMemberCount,npcHardObstacleCellCount,npcHardObstacleMinForward,npcHardObstacleMaxForward,npcHardObstacleMinLateral,npcHardObstacleMaxLateral,npcHardObstacleFieldComplete,npcLocalPassageImpossible,npcHasAvoidance,npcAvoidanceSide,npcAvoidanceOffset,npcAvoidanceForward,npcAvoidanceOffRoadRatio,npcAvoidTargetX,npcAvoidTargetY,npcAvoidTargetZ,npcControlledContact,npcZombieClusterSize,npcZombieImpactCount,npcScanSquares,npcScanMovingObjects,npcScanVehicles,npcScanMicros,npcObservedHazards,npcBypassActive,npcBypassKind,npcBypassPhase,npcBypassSide,npcBypassOffRoadRatio,npcBypassProgress,npcBypassLength,npcBypassSpeedCap,npcBypassCurvature,npcBypassBlockerX,npcBypassBlockerY,npcBypassBlockerRadius,npcBypassTrajectoryId,npcBypassTrajectoryNew,npcBypassTrajectoryPoints,npcRouteSnapshotNew,npcRoutePoints,npcNearbyVehiclePolygons,npcHardSquares";
   }

   private static VehicleDrivingRecorder.JunctionInfo nearestJunction(float var0, float var1, float var2) {
      int var3 = (int)Math.floor(var0);
      int var4 = (int)Math.floor(var1);
      int var5 = (int)Math.floor(var2);
      VehicleDrivingRecorder.JunctionInfo var6 = new VehicleDrivingRecorder.JunctionInfo();
      float var7 = Float.MAX_VALUE;

      for (int var8 = -20; var8 <= 20; var8++) {
         for (int var9 = -20; var9 <= 20; var9++) {
            int var10 = var3 + var8;
            int var11 = var4 + var9;
            if (VehicleRoadPath.isRoadJunctionTile(var10, var11, var5)) {
               float var12 = var10 + 0.5F;
               float var13 = var11 + 0.5F;
               float var14 = (var12 - var0) * (var12 - var0) + (var13 - var1) * (var13 - var1);
               if (var14 < var7) {
                  var7 = var14;
                  var6.found = true;
                  var6.x = var10;
                  var6.y = var11;
                  var6.distance = (float)Math.sqrt(var14);
                  var6.arms = junctionArms(var10, var11, var5);
               }
            }
         }
      }

      return var6;
   }

   private static String junctionArms(int var0, int var1, int var2) {
      StringBuilder var3 = new StringBuilder(16);
      appendArm(var3, "E", var0, var1, var2, 1, 0);
      appendArm(var3, "W", var0, var1, var2, -1, 0);
      appendArm(var3, "S", var0, var1, var2, 0, 1);
      appendArm(var3, "N", var0, var1, var2, 0, -1);
      appendArm(var3, "SE", var0, var1, var2, 1, 1);
      appendArm(var3, "NE", var0, var1, var2, 1, -1);
      appendArm(var3, "SW", var0, var1, var2, -1, 1);
      appendArm(var3, "NW", var0, var1, var2, -1, -1);
      return var3.length() > 0 ? var3.toString() : "none";
   }

   private static void appendArm(StringBuilder var0, String var1, int var2, int var3, int var4, int var5, int var6) {
      if (VehicleRoadPath.roadArmLengthAt(var2, var3, var4, var5, var6, 7) >= 5) {
         if (var0.length() > 0) {
            var0.append('|');
         }

         var0.append(var1);
      }
   }

   private static String junctionPhase(float var0) {
      if (var0 <= 3.0F) {
         return "inside";
      } else {
         return var0 <= 8.0F ? "near" : "approach";
      }
   }

   private static int roadSourceAt(float var0, float var1, float var2) {
      return VehicleRoadPath.roadDebugSourceAt((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2));
   }

   private static String sourceName(int var0) {
      switch (var0) {
         case 1:
            return "visual";
         case 2:
            return "nav_only";
         case 3:
            return "nav_visual";
         case 4:
            return "nav_unloaded";
         case 5:
            return "visual_dirt";
         case 6:
            return "nav_visual_dirt";
         default:
            return "none";
      }
   }

   private static boolean isKeyDown(String var0) {
      try {
         return GameKeyboard.isKeyDown(var0);
      } catch (Throwable var2) {
         return false;
      }
   }

   private static float angleBetween(float var0, float var1, float var2, float var3) {
      float var4 = length(var0, var1);
      float var5 = length(var2, var3);
      if (!(var4 < 0.001F) && !(var5 < 0.001F)) {
         float var6 = var0 / var4 * (var2 / var5) + var1 / var4 * (var3 / var5);
         return (float)Math.acos(clamp(var6, -1.0F, 1.0F));
      } else {
         return 0.0F;
      }
   }

   private static float length(float var0, float var1) {
      return (float)Math.sqrt(var0 * var0 + var1 * var1);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static String serializeTrajectory(VehicleBypassTrajectory var0) {
      if (var0 != null && var0.size() > 0) {
         StringBuilder var1 = new StringBuilder(Math.max(64, var0.size() * 24));

         for (int var2 = 0; var2 < var0.size(); var2++) {
            if (var2 > 0) {
               var1.append('|');
            }

            var1.append(fmt(var0.pointX(var2))).append(':').append(fmt(var0.pointY(var2))).append(':').append(fmt(var0.pointZ()));
         }

         return var1.toString();
      } else {
         return "";
      }
   }

   static String serializeRoute(VehicleRoadPath.Route var0) {
      if (var0 != null && !var0.isEmpty()) {
         StringBuilder var1 = new StringBuilder(var0.size() * 45);

         for (int var2 = 0; var2 < var0.size(); var2++) {
            VehicleRoadPath.Waypoint var3 = var0.get(var2);
            if (var2 > 0) {
               var1.append('|');
            }

            var1.append(fmt(var3.x))
               .append(':')
               .append(fmt(var3.y))
               .append(':')
               .append(fmt(var3.z))
               .append(':')
               .append(Float.isFinite(var3.bodyHeading) ? fmt(var3.bodyX) : "na")
               .append(':')
               .append(Float.isFinite(var3.bodyHeading) ? fmt(var3.bodyY) : "na")
               .append(':')
               .append(Float.isFinite(var3.bodyHeading) ? fmt(var3.bodyHeading) : "na");
         }

         return var1.toString();
      } else {
         return "";
      }
   }

   private static String serializeNearbyVehicles(Object var0, float var1, float var2, float var3) {
      IsoCell var4 = IsoWorld.instance != null ? IsoWorld.instance.getCell() : null;
      if (var4 == null) {
         return "";
      } else {
         Set<BaseVehicle> var5 = var4.getVehicles();
         if (var5 != null && !var5.isEmpty()) {
            StringBuilder var6 = new StringBuilder(1024);

            for (BaseVehicle var8 : var5) {
               if (var8 != null
                  && var8 != var0
                  && !(Math.abs(var8.getZ() - var3) > 0.5F)
                  && !(Math.abs(var8.getX() - var1) > 96.0F)
                  && !(Math.abs(var8.getY() - var2) > 96.0F)) {
                  VehicleObstacleScanner.VehicleFootprint var9 = VehicleObstacleScanner.VehicleFootprint.from(var8, null);
                  if (var6.length() > 0) {
                     var6.append('|');
                  }

                  var6.append(fmt(var8.getX())).append(':').append(fmt(var8.getY())).append(':').append(fmt(var8.getZ()));

                  for (int var10 = 0; var10 < var9.x.length; var10++) {
                     var6.append(':').append(fmt(var9.x[var10])).append(':').append(fmt(var9.y[var10]));
                  }
               }
            }

            return var6.toString();
         } else {
            return "";
         }
      }
   }

   static String serializeHazards(VehicleObstacleScanner.DebugHazard[] var0) {
      if (var0 != null && var0.length != 0) {
         StringBuilder var1 = new StringBuilder(Math.max(64, var0.length * 32));

         for (VehicleObstacleScanner.DebugHazard var5 : var0) {
            if (var5 != null) {
               if (var1.length() > 0) {
                  var1.append('|');
               }

               var1.append(var5.kind != null ? var5.kind.name().toLowerCase(Locale.ROOT) : "none")
                  .append(':')
                  .append(fmt(var5.x))
                  .append(':')
                  .append(fmt(var5.y))
                  .append(':')
                  .append(fmt(var5.z))
                  .append(':')
                  .append(fmt(var5.radius));
            }
         }

         return var1.toString();
      } else {
         return "";
      }
   }

   static float shortestAngleDeltaDegrees(float var0, float var1) {
      float var2 = var0 - var1;

      while (var2 > 180.0F) {
         var2 -= 360.0F;
      }

      while (var2 <= -180.0F) {
         var2 += 360.0F;
      }

      return var2;
   }

   static String movementDirection(float var0, float var1) {
      float var2 = Math.max(0.0F, var1);
      if (var2 < 0.002F) {
         return "stationary";
      } else if (Math.abs(var0) < var2 * 0.25F) {
         return "lateral";
      } else {
         return var0 >= 0.0F ? "forward" : "reverse";
      }
   }

   private static void resetMotionHistory() {
      lastSpeedKmh = Float.NaN;
      lastAngleDeg = Float.NaN;
      lastX = Float.NaN;
      lastY = Float.NaN;
      lastSquaresX = Float.NaN;
      lastSquaresY = Float.NaN;
      cumulativeDistance = 0.0F;
   }

   private static String serializeHardSquares(float var0, float var1, float var2) {
      if (Float.isFinite(lastSquaresX) && Math.hypot(var0 - lastSquaresX, var1 - lastSquaresY) < 16.0) {
         return "";
      } else {
         IsoCell var3 = IsoWorld.instance != null ? IsoWorld.instance.getCell() : null;
         if (var3 == null) {
            return "";
         } else {
            lastSquaresX = var0;
            lastSquaresY = var1;
            int var4 = (int)Math.floor(var0) - 32;
            int var5 = (int)Math.floor(var1) - 32;
            byte var6 = 65;
            int var7 = (int)Math.floor(var2);
            StringBuilder var8 = new StringBuilder(var6 * var6 + 24);
            var8.append(var4).append(':').append(var5).append(':').append((int)var6).append(':');

            for (int var9 = 0; var9 < var6; var9++) {
               for (int var10 = 0; var10 < var6; var10++) {
                  var8.append(Character.forDigit(VehicleObstacleScanner.hardSquareShape(var3.getGridSquare(var4 + var10, var5 + var9, var7)) & 15, 16));
               }
            }

            return var8.toString();
         }
      }
   }

   private static String fmt(float var0) {
      return !Float.isNaN(var0) && !Float.isInfinite(var0) ? String.format(Locale.US, "%.3f", var0) : "0";
   }

   private static void append(StringBuilder var0, Object var1) {
      var0.append(var1);
      var0.append(',');
   }

   private static void appendLast(StringBuilder var0, Object var1) {
      var0.append(var1);
   }

   private static void closeWriterQuietly() {
      if (writer != null) {
         try {
            writer.flush();
         } catch (IOException var2) {
         }

         try {
            writer.close();
         } catch (IOException var1) {
         }

         writer = null;
      }
   }

   private static final class JunctionInfo {
      boolean found = false;
      int x = 0;
      int y = 0;
      float distance = 0.0F;
      String arms = "";
   }
}
