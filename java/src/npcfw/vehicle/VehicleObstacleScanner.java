package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.joml.Vector3f;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.pathfind.VehiclePoly;
import zombie.vehicles.BaseVehicle;

final class VehicleObstacleScanner {
   private static final float NO_SPEED_CAP = 0.0F;
   private static final float CORRIDOR_HALF_WIDTH = 1.25F;
   private static final float STATIC_STOP_DISTANCE = 3.8F;
   private static final float DYNAMIC_MIN_STOP_DISTANCE = 3.0F;
   private static final float CHARACTER_RADIUS = 0.9F;
   private static final float AVOIDANCE_MIN_FORWARD = 5.0F;
   private static final float DYNAMIC_SCAN_HALF_WIDTH = 3.0F;
   private static final float DYNAMIC_SCAN_EXTRA_FORWARD = 5.0F;
   private static final float DYNAMIC_SCAN_STEP = 1.0F;
   private static final float SLOW_ZOMBIE_CONTACT_SPEED_KMH = 12.0F;
   private static final float SLOW_ZOMBIE_CONTACT_BUMPER_GAP = 0.85F;
   private static final float ZOMBIE_SHOULDER_SPEED_KMH = 28.0F;
   private static final float ZOMBIE_OFF_ROAD_SPEED_KMH = 18.0F;
   private static final float ZOMBIE_BYPASS_LATERAL_ACCELERATION_MPS2 = 4.5F;
   private static final float TURNAROUND_ARC_STEP = 0.3F;
   private static final float TURNAROUND_LENGTH_MARGIN = 0.18F;
   private static final float TURNAROUND_WIDTH_MARGIN = 0.12F;
   private static final float HARD_FIELD_STEP = 0.6F;
   private static final float HARD_FIELD_FORWARD_EXTRA = 26.0F;
   private static final float HARD_FIELD_LATERAL_LIMIT = 7.25F;
   private static final float AVOIDANCE_SWEEP_STEP = 0.28F;
   private static final float AVOIDANCE_LENGTH_MARGIN = 0.15F;
   private static final float AVOIDANCE_WIDTH_MARGIN = 0.15F;
   private static final float HARD_EDGE_HALF_THICKNESS = 0.04F;
   private static final float RECOVERY_REVERSE_STEP = 0.24F;
   private static final float RECOVERY_REVERSE_RESERVE = 0.55F;
   private static final float RECOVERY_MIN_TRAVEL = 1.15F;
   private static final int HARD_SHAPE_FULL = 1;
   private static final int HARD_SHAPE_NORTH = 2;
   private static final int HARD_SHAPE_WEST = 4;
   private static final int HARD_SHAPE_UNKNOWN = 8;
   private static final int MAX_DEBUG_HAZARDS = 24;
   private static final WeakHashMap<Object, VehicleObstacleScanner.MotionSample> MOTION = new WeakHashMap<>();
   private static final WeakHashMap<Object, VehicleObstacleScanner.CachedScan> SCAN_CACHE = new WeakHashMap<>();

   private VehicleObstacleScanner() {
   }

   static boolean avoidsCharacter(boolean var0, boolean var1) {
      return !var0 || !var1;
   }

   static VehicleObstacleScanner.Result scan(IsoPlayer var0, Object var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      return scan(var0, var1, var2, var3, var4, var5, var6, var7, var5, var6);
   }

   static VehicleObstacleScanner.Result scan(
      IsoPlayer var0, Object var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9
   ) {
      return scan(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, null, 0.0F);
   }

   static VehicleObstacleScanner.Result scan(
      IsoPlayer var0,
      Object var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      VehicleRoadPath.Route var10,
      float var11
   ) {
      return scan(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, 0);
   }

   static VehicleObstacleScanner.Result scan(
      IsoPlayer var0,
      Object var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      VehicleRoadPath.Route var10,
      float var11,
      int var12
   ) {
      return scan(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, var12, true);
   }

   static VehicleObstacleScanner.Result scan(
      IsoPlayer var0,
      Object var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      VehicleRoadPath.Route var10,
      float var11,
      int var12,
      boolean var13
   ) {
      return scan(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, var12, var13, null);
   }

   static VehicleObstacleScanner.Result scan(
      IsoPlayer var0,
      Object var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      VehicleRoadPath.Route var10,
      float var11,
      int var12,
      boolean var13,
      Object var14
   ) {
      if (var0 != null && var1 instanceof BaseVehicle) {
         IsoWorld var15 = IsoWorld.instance;
         IsoCell var16 = var15 != null ? var15.getCell() : null;
         if (var16 == null) {
            return VehicleObstacleScanner.Result.clear();
         } else {
            float var17 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            if (var17 < 0.001F) {
               var8 = var5;
               var9 = var6;
               var17 = (float)Math.sqrt(var5 * var5 + var6 * var6);
            }

            if (var17 < 0.001F) {
               return VehicleObstacleScanner.Result.clear();
            } else {
               var8 /= var17;
               var9 /= var17;
               long var18 = System.currentTimeMillis();
               VehicleObstacleScanner.CachedScan var20 = SCAN_CACHE.get(var1);
               if (var20 != null && var20.reusable(var2, var3, var4, var5, var6, var8, var9, var7, var10, var11, var13, var14, var18)) {
                  return var20.result;
               } else {
                  float var21 = lookaheadDistance(var7, var10);
                  boolean var22 = VehicleDebugRenderer.isEnabled() || VehicleDebugRenderer.isRoadTilesEnabled() || VehicleDrivingRecorder.isRecording();
                  long var23 = var22 ? System.nanoTime() : 0L;
                  VehicleObstacleScanner.ScanContext var25 = new VehicleObstacleScanner.ScanContext(
                     var0,
                     (BaseVehicle)var1,
                     var16,
                     var2,
                     var3,
                     var4,
                     var5,
                     var6,
                     var8,
                     var9,
                     -var9,
                     var8,
                     var21,
                     var7,
                     var10,
                     var11,
                     var12,
                     var13,
                     var14 instanceof BaseVehicle ? (BaseVehicle)var14 : null,
                     var22
                  );
                  collectCorridorObjects(var25);
                  collectNearbyVehicles(var25);
                  VehicleObstacleScanner.Result var26 = VehicleObstacleScanner.Result.clear();
                  var26 = closer(var26, scanSquares(var25));
                  var26 = closer(var26, scanCharacters(var25));
                  var26 = closer(var26, scanVehicles(var25));
                  if (var26.kind == VehicleObstacleScanner.Kind.SOLID) {
                     var25.hardObstacleField = scanHardObstacleField(var25, var26);
                     var26 = expandSolidObstacle(var25, var26, var25.hardObstacleField);
                  }

                  if (var26.canTryAvoidance() && canOverlayAvoidance(var10, var26.kind, var26.dynamic)) {
                     VehicleObstacleScanner.Avoidance var27 = findAvoidance(var25, var26);
                     if (var27 != null) {
                        var26 = var26.withAvoidance(var27);
                     } else if (var26.kind == VehicleObstacleScanner.Kind.SOLID
                        && var25.hardObstacleField != null
                        && localPassageProvenImpossible(var25.hardObstacleField.complete, var25.hardSweepIncomplete, var25.hardStaticPassageFound)) {
                        var26 = var26.withLocalPassageImpossible(true);
                     }
                  }

                  VehicleObstacleScanner.Result var36 = scanImmediateVehicleBody(var25);
                  if (var36.blocked) {
                     var26 = var36;
                  }

                  VehicleObstacleScanner.Result var28 = var26;
                  if (var22) {
                     long var29 = Math.max(0L, (System.nanoTime() - var23) / 1000L);
                     var28 = var26.withScanSnapshot(
                        var25.debugHazards.toArray(new VehicleObstacleScanner.DebugHazard[0]),
                        var25.inspectedSquares,
                        var25.movingObjects.size(),
                        var25.nearbyVehicles.size(),
                        var29
                     );
                  }

                  SCAN_CACHE.put(
                     var1, new VehicleObstacleScanner.CachedScan(var2, var3, var4, var5, var6, var8, var9, var7, var10, var11, var13, var14, var18, var28)
                  );
                  return var28;
               }
            }
         }
      } else {
         return VehicleObstacleScanner.Result.clear();
      }
   }

   static void invalidate(Object var0) {
      if (var0 != null) {
         SCAN_CACHE.remove(var0);
      }
   }

   static float lookaheadDistance(float var0, VehicleRoadPath.Route var1) {
      float var2 = clamp(12.0F + var0 * 0.55F, 12.0F, 44.0F);
      return var1 == null || !"local-detour".equals(var1.source) && !"local-access".equals(var1.source) && !"local-destination".equals(var1.source)
         ? var2
         : Math.max(18.0F, var2);
   }

   static boolean materializationPoseClear(
      IsoPlayer var0, BaseVehicle var1, float var2, float var3, float var4, float var5, float var6, VehicleAccess.VehicleGeometry var7
   ) {
      if (var0 != null && var1 != null && Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4) && Float.isFinite(var5) && Float.isFinite(var6)) {
         float var8 = (float)Math.sqrt(var5 * var5 + var6 * var6);
         if (var8 < 0.001F) {
            return false;
         } else {
            try {
               IsoWorld var9 = IsoWorld.instance;
               IsoCell var10 = var9 != null ? var9.getCell() : null;
               if (var10 == null) {
                  return false;
               } else {
                  VehicleObstacleScanner.TurnaroundContext var11 = new VehicleObstacleScanner.TurnaroundContext(var0, var1, var10, var4, var7);
                  return turnaroundPoseBlocker(var11, var2, var3, var5 / var8, var6 / var8) == null;
               }
            } catch (Throwable var12) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   static VehicleObstacleScanner.RecoveryPlan assessStuckRecovery(
      IsoPlayer var0, Object var1, float var2, float var3, float var4, float var5, float var6, float var7
   ) {
      if (!(var1 instanceof BaseVehicle)) {
         return VehicleObstacleScanner.RecoveryPlan.unavailable("no_vehicle");
      } else {
         IsoWorld var8 = IsoWorld.instance;
         IsoCell var9 = var8 != null ? var8.getCell() : null;
         if (var9 == null) {
            return VehicleObstacleScanner.RecoveryPlan.unavailable("no_cell");
         } else {
            float var10 = (float)Math.sqrt(var5 * var5 + var6 * var6);
            if (var10 < 0.001F) {
               return VehicleObstacleScanner.RecoveryPlan.unavailable("no_heading");
            } else {
               var5 /= var10;
               var6 /= var10;
               VehicleObstacleScanner.TurnaroundContext var11 = new VehicleObstacleScanner.TurnaroundContext(
                  var0, (BaseVehicle)var1, var9, var4, VehicleAccess.getVehicleGeometry(var1)
               );
               VehicleObstacleScanner.RecoveryObstacle var12 = findRecoveryObstacle(var11, var2, var3, var5, var6);
               float var13 = clamp(var11.geometry.halfLength + 0.85F, 2.2F, 4.6F);
               float var14 = clamp(var11.geometry.halfLength * 0.55F + 0.35F, 1.15F, 2.0F);
               float var15 = var13 + 0.55F + 0.75F;
               float[] var16 = recoverySteeringCandidates(var7);
               float[] var17 = new float[var16.length];

               for (int var18 = 0; var18 < var16.length; var18++) {
                  var17[var18] = recoveryReverseClearance(var11, var2, var3, var5, var6, var16[var18], var15);
               }

               VehicleObstacleScanner.RecoveryChoice var21 = chooseRecoveryReverse(var7, var13, var14, var16, var17);
               return new VehicleObstacleScanner.RecoveryPlan(
                  var21.safe, var21.steering, var21.clearance, var21.travel, var12.x, var12.y, var4, var12.radius, var12.observed, var12.source
               );
            }
         }
      }
   }

   static boolean stuckReverseStillClear(IsoPlayer var0, Object var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8) {
      if (!(var1 instanceof BaseVehicle)) {
         return false;
      } else {
         IsoWorld var9 = IsoWorld.instance;
         IsoCell var10 = var9 != null ? var9.getCell() : null;
         if (var10 == null) {
            return false;
         } else {
            VehicleObstacleScanner.TurnaroundContext var11 = new VehicleObstacleScanner.TurnaroundContext(
               var0, (BaseVehicle)var1, var10, var4, VehicleAccess.getVehicleGeometry(var1)
            );
            float var12 = Math.max(0.8F, VehicleTurnaroundPlanner.stoppingClearance(var8));
            float var13 = var12 + 0.65F;
            return recoveryReverseClearance(var11, var2, var3, var5, var6, var7, var13) >= var12;
         }
      }
   }

   static VehicleTurnaroundPlanner.Decision assessTurnaround(IsoPlayer var0, Object var1, float var2, float var3, float var4, float var5, float var6, int var7) {
      if (!(var1 instanceof BaseVehicle)) {
         return VehicleTurnaroundPlanner.Decision.unavailable("no_vehicle");
      } else {
         IsoWorld var8 = IsoWorld.instance;
         IsoCell var9 = var8 != null ? var8.getCell() : null;
         if (var9 == null) {
            return VehicleTurnaroundPlanner.Decision.unavailable("no_cell");
         } else {
            VehicleObstacleScanner.TurnaroundContext var10 = new VehicleObstacleScanner.TurnaroundContext(
               var0, (BaseVehicle)var1, var9, var4, VehicleAccess.getVehicleGeometry(var1)
            );
            VehicleObstacleScanner.TurnaroundArcMeasurement var11 = turnaroundArcMeasurement(var10, var2, var3, var5, var6, -1, 1, Float.POSITIVE_INFINITY);
            VehicleObstacleScanner.TurnaroundArcMeasurement var12 = turnaroundArcMeasurement(var10, var2, var3, var5, var6, 1, 1, Float.POSITIVE_INFINITY);
            VehicleObstacleScanner.TurnaroundArcMeasurement var13 = turnaroundArcMeasurement(var10, var2, var3, var5, var6, -1, -1, Float.POSITIVE_INFINITY);
            VehicleObstacleScanner.TurnaroundArcMeasurement var14 = turnaroundArcMeasurement(var10, var2, var3, var5, var6, 1, -1, Float.POSITIVE_INFINITY);
            float var15 = clamp(var10.geometry.halfLength + 1.15F, 3.0F, 5.0F);
            float var16 = clamp(var10.geometry.halfLength * 0.72F + 0.65F, 1.8F, 3.2F);
            return VehicleTurnaroundPlanner.choose(
               var11.clearance,
               var12.clearance,
               var13.clearance,
               var14.clearance,
               var15,
               var16,
               var7,
               var11.blocker,
               var12.blocker,
               var13.blocker,
               var14.blocker
            );
         }
      }
   }

   static boolean turnaroundReverseStillClear(IsoPlayer var0, Object var1, float var2, float var3, float var4, float var5, float var6, int var7, float var8) {
      if (!(var1 instanceof BaseVehicle)) {
         return false;
      } else {
         IsoWorld var9 = IsoWorld.instance;
         IsoCell var10 = var9 != null ? var9.getCell() : null;
         if (var10 == null) {
            return false;
         } else {
            VehicleObstacleScanner.TurnaroundContext var11 = new VehicleObstacleScanner.TurnaroundContext(
               var0, (BaseVehicle)var1, var10, var4, VehicleAccess.getVehicleGeometry(var1)
            );
            float var12 = turnaroundArcMeasurement(var11, var2, var3, var5, var6, var7 < 0 ? -1 : 1, -1, 1.6F).clearance;
            float var13 = Math.max(1.05F, VehicleTurnaroundPlanner.stoppingClearance(var8));
            return var12 >= var13;
         }
      }
   }

   private static float[] recoverySteeringCandidates(float var0) {
      ArrayList var1 = new ArrayList();
      addRecoverySteering(var1, 0.0F);
      float var2 = clamp(var0, -0.82F, 0.82F);
      if (Math.abs(var2) > 0.1F) {
         addRecoverySteering(var1, var2);
         addRecoverySteering(var1, -var2);
      }

      addRecoverySteering(var1, 0.45F);
      addRecoverySteering(var1, -0.45F);
      addRecoverySteering(var1, 0.78F);
      addRecoverySteering(var1, -0.78F);
      float[] var3 = new float[var1.size()];

      for (int var4 = 0; var4 < var3.length; var4++) {
         var3[var4] = (Float)var1.get(var4);
      }

      return var3;
   }

   private static void addRecoverySteering(List<Float> var0, float var1) {
      for (Float var3 : var0) {
         if (Math.abs(var3 - var1) < 0.04F) {
            return;
         }
      }

      var0.add(var1);
   }

   static VehicleObstacleScanner.RecoveryChoice chooseRecoveryReverse(float var0, float var1, float var2, float[] var3, float[] var4) {
      if (var3 != null && var4 != null && var3.length != 0 && var3.length == var4.length) {
         float var5 = Math.max(0.0F, var1);
         float var6 = Math.max(0.0F, var2);
         int var7 = -1;
         float var8 = -Float.MAX_VALUE;
         float var9 = 0.0F;

         for (int var10 = 0; var10 < var3.length; var10++) {
            float var11 = Math.max(0.0F, var4[var10]);
            float var12 = Math.min(var5, Math.max(0.0F, var11 - 0.55F));
            if (!(var12 + 0.001F < var6)) {
               boolean var13 = var12 + 0.001F >= var5;
               float var14 = clamp(var3[var10], -0.82F, 0.82F);
               float var15 = Math.abs(var0) > 0.1F && Math.signum(var14) == Math.signum(var0) ? 0.12F : 0.0F;
               float var16 = (var13 ? 1000.0F : 0.0F) + var12 * 10.0F - Math.abs(var14) * 0.9F + var15;
               if (!(var16 <= var8)) {
                  var7 = var10;
                  var8 = var16;
                  var9 = var12;
               }
            }
         }

         return var7 >= 0
            ? new VehicleObstacleScanner.RecoveryChoice(true, clamp(var3[var7], -0.82F, 0.82F), Math.max(0.0F, var4[var7]), var9)
            : VehicleObstacleScanner.RecoveryChoice.unsafe();
      } else {
         return VehicleObstacleScanner.RecoveryChoice.unsafe();
      }
   }

   private static float recoveryReverseClearance(
      VehicleObstacleScanner.TurnaroundContext var0, float var1, float var2, float var3, float var4, float var5, float var6
   ) {
      if (Math.abs(var5) < 0.08F) {
         return recoveryReverseClearanceAtRadius(var0, var1, var2, var3, var4, 0, var6, Float.POSITIVE_INFINITY);
      } else {
         float var7 = Math.abs(var5);
         float var8 = VehicleTurnaroundPlanner.turnRadius(var0.geometry, var7);
         float var9 = VehicleTurnaroundPlanner.tightTurnRadius(var0.geometry, var7);
         float var10 = (var8 + var9) * 0.5F;
         float var11 = recoveryReverseClearanceAtRadius(var0, var1, var2, var3, var4, var5 < 0.0F ? -1 : 1, var6, var9);
         float var12 = recoveryReverseClearanceAtRadius(var0, var1, var2, var3, var4, var5 < 0.0F ? -1 : 1, var6, var10);
         float var13 = recoveryReverseClearanceAtRadius(var0, var1, var2, var3, var4, var5 < 0.0F ? -1 : 1, var6, var8);
         return Math.min(var11, Math.min(var12, var13));
      }
   }

   private static float recoveryReverseClearanceAtRadius(
      VehicleObstacleScanner.TurnaroundContext var0, float var1, float var2, float var3, float var4, int var5, float var6, float var7
   ) {
      float var8 = (float)Math.sqrt(var3 * var3 + var4 * var4);
      if (var8 < 0.001F) {
         return 0.0F;
      } else {
         var3 /= var8;
         var4 /= var8;
         VehicleObstacleScanner.TurnaroundPose var9 = new VehicleObstacleScanner.TurnaroundPose(var1, var2, var3, var4);
         VehicleObstacleScanner.StaticSweepState var10 = new VehicleObstacleScanner.StaticSweepState(clamp(var0.geometry.halfLength + 0.8F, 1.6F, 3.3F));
         if (!recoveryPoseClear(var0, var9, var10, true, 0.0F)) {
            return 0.0F;
         } else {
            float var11 = 0.0F;
            float var12 = Math.max(0.0F, var6);

            while (var11 + 0.01F < var12) {
               float var13 = Math.min(0.24F, var12 - var11);
               if (var5 == 0) {
                  var9 = new VehicleObstacleScanner.TurnaroundPose(var9.x - var9.forwardX * var13, var9.y - var9.forwardY * var13, var9.forwardX, var9.forwardY);
               } else {
                  var9 = advanceTurnaroundPoseAtRadius(var9.x, var9.y, var9.forwardX, var9.forwardY, var0.geometry, var5, -1, var7, var13);
               }

               var11 += var13;
               if (!recoveryPoseClear(var0, var9, var10, false, var11)) {
                  return Math.max(0.0F, var11 - var13);
               }
            }

            return var12;
         }
      }
   }

   private static boolean recoveryPoseClear(
      VehicleObstacleScanner.TurnaroundContext var0,
      VehicleObstacleScanner.TurnaroundPose var1,
      VehicleObstacleScanner.StaticSweepState var2,
      boolean var3,
      float var4
   ) {
      float var5 = Math.max(1.0F, var0.geometry.halfLength) + 0.18F;
      float var6 = Math.max(0.65F, var0.geometry.sweptHalfWidth) + 0.12F;
      float var7 = -var1.forwardY;
      float var8 = var1.forwardX;
      float var9 = Math.abs(var1.forwardX) * var5 + Math.abs(var7) * var6;
      float var10 = Math.abs(var1.forwardY) * var5 + Math.abs(var8) * var6;
      int var11 = (int)Math.floor(var1.x - var9);
      int var12 = (int)Math.floor(var1.x + var9);
      int var13 = (int)Math.floor(var1.y - var10);
      int var14 = (int)Math.floor(var1.y + var10);
      int var15 = (int)Math.floor(var0.z);
      if (!var3) {
         var2.beginPose();
      }

      for (int var16 = var13; var16 <= var14; var16++) {
         for (int var17 = var11; var17 <= var12; var17++) {
            IsoGridSquare var18 = getSquare(var0.cell, var17, var16, var15);
            int var19 = hardSquareShape(var18);
            if ((var19 & 8) != 0) {
               return false;
            }

            if (!recoveryPrimitiveClear(
               var2,
               var3,
               new VehicleObstacleScanner.HardPrimitiveId(var17, var16, 1),
               var1,
               var5,
               var6,
               var17,
               var16,
               var17 + 1.0F,
               var16 + 1.0F,
               var4,
               (var19 & 1) != 0
            )) {
               return false;
            }

            if (!recoveryPrimitiveClear(
               var2,
               var3,
               new VehicleObstacleScanner.HardPrimitiveId(var17, var16, 2),
               var1,
               var5,
               var6,
               var17,
               var16 - 0.04F,
               var17 + 1.0F,
               var16 + 0.04F,
               var4,
               (var19 & 2) != 0
            )) {
               return false;
            }

            if (!recoveryPrimitiveClear(
               var2,
               var3,
               new VehicleObstacleScanner.HardPrimitiveId(var17, var16, 4),
               var1,
               var5,
               var6,
               var17 - 0.04F,
               var16,
               var17 + 0.04F,
               var16 + 1.0F,
               var4,
               (var19 & 4) != 0
            )) {
               return false;
            }

            if (turnaroundRectangleOverlapsTile(var1.x, var1.y, var1.forwardX, var1.forwardY, var5, var6, var17, var16)
               && turnaroundSquareHasCharacter(var0, var18)) {
               return false;
            }
         }
      }

      if (!var3) {
         var2.endPose();
      }

      float[] var20 = new float[]{
         var1.x + var1.forwardX * var5 + var7 * var6,
         var1.x + var1.forwardX * var5 - var7 * var6,
         var1.x - var1.forwardX * var5 - var7 * var6,
         var1.x - var1.forwardX * var5 + var7 * var6
      };
      float[] var21 = new float[]{
         var1.y + var1.forwardY * var5 + var8 * var6,
         var1.y + var1.forwardY * var5 - var8 * var6,
         var1.y - var1.forwardY * var5 - var8 * var6,
         var1.y - var1.forwardY * var5 + var8 * var6
      };

      for (VehicleObstacleScanner.VehicleFootprint var23 : var0.vehicleFootprints) {
         if (turnaroundPolygonsOverlap(var20, var21, var23.x, var23.y, 0.14F)) {
            return false;
         }
      }

      return true;
   }

   private static boolean recoveryPrimitiveClear(
      VehicleObstacleScanner.StaticSweepState var0,
      boolean var1,
      VehicleObstacleScanner.HardPrimitiveId var2,
      VehicleObstacleScanner.TurnaroundPose var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10,
      boolean var11
   ) {
      if (!var11) {
         return true;
      } else {
         float var12 = orientedRectanglePenetrationBounds(var3.x, var3.y, var3.forwardX, var3.forwardY, var4, var5, var6, var7, var8, var9);
         if (var12 < 0.0F) {
            return true;
         } else if (var1) {
            var0.capture(var2, var12);
            return true;
         } else {
            return var0.permits(var2, var12, var10);
         }
      }
   }

   private static VehicleObstacleScanner.RecoveryObstacle findRecoveryObstacle(
      VehicleObstacleScanner.TurnaroundContext var0, float var1, float var2, float var3, float var4
   ) {
      float var5 = Math.max(1.0F, var0.geometry.halfLength);
      float var6 = Math.max(0.55F, var0.geometry.sweptHalfWidth);
      VehicleObstacleScanner.RecoveryObstacle var7 = null;
      float var8 = Float.MAX_VALUE;
      if (var0.vehicle.jniIsCollide
         && Float.isFinite(var0.vehicle.collideX)
         && Float.isFinite(var0.vehicle.collideY)
         && var0.vehicle.collideX >= 0.0F
         && var0.vehicle.collideY >= 0.0F) {
         float var9 = var0.vehicle.collideX - var1;
         float var10 = var0.vehicle.collideY - var2;
         float var11 = var9 * var3 + var10 * var4;
         float var12 = var9 * -var4 + var10 * var3;
         if (var11 >= -0.2F && var11 <= var5 + 1.6F && Math.abs(var12) <= var6 + 1.1F) {
            var7 = new VehicleObstacleScanner.RecoveryObstacle(var0.vehicle.collideX, var0.vehicle.collideY, 0.55F, true, "physics_contact");
            var8 = recoveryObstacleScore(var11, var12, var5, var6);
         }
      }

      for (VehicleObstacleScanner.VehicleFootprint var28 : var0.vehicleFootprints) {
         float var30 = 0.0F;
         float var33 = 0.0F;

         for (int var13 = 0; var13 < var28.x.length; var13++) {
            var30 += var28.x[var13];
            var33 += var28.y[var13];
         }

         var30 /= var28.x.length;
         var33 /= var28.y.length;
         float var36 = var30 - var1;
         float var14 = var33 - var2;
         float var15 = var36 * var3 + var14 * var4;
         float var16 = var36 * -var4 + var14 * var3;
         if (!(var15 < -0.2F)
            && !(var15 > var5 + var28.radius + 1.5F)
            && !(Math.abs(var16) > var6 + var28.radius + 0.5F)
            && vehicleFootprintBlocksSweep(var28, var1, var2, var3, var4, var1 + var3, var2 + var4, var3, var4, var5, var6)) {
            float var17 = recoveryObstacleScore(var15, var16, var5, var6);
            if (var17 < var8) {
               var8 = var17;
               var7 = new VehicleObstacleScanner.RecoveryObstacle(var30, var33, var28.radius, true, "vehicle_contact");
            }
         }
      }

      float var27 = var1 + var3 * 0.45F;
      float var29 = var2 + var4 * 0.45F;
      float var32 = var5 + 0.75F;
      float var35 = var6 + 0.35F;
      float var37 = -var4;
      float var38 = Math.abs(var3) * var32 + Math.abs(var37) * var35;
      float var39 = Math.abs(var4) * var32 + Math.abs(var3) * var35;
      int var40 = (int)Math.floor(var27 - var38);
      int var18 = (int)Math.floor(var27 + var38);
      int var19 = (int)Math.floor(var29 - var39);
      int var20 = (int)Math.floor(var29 + var39);
      int var21 = (int)Math.floor(var0.z);

      for (int var22 = var19; var22 <= var20; var22++) {
         for (int var23 = var40; var23 <= var18; var23++) {
            int var24 = hardSquareShape(getSquare(var0.cell, var23, var22, var21));
            if ((var24 & 8) == 0) {
               if ((var24 & 1) != 0) {
                  float[] var25 = recoveryObstacleCandidate(
                     var27, var29, var3, var4, var32, var35, var1, var2, var5, var6, var23, var22, var23 + 1.0F, var22 + 1.0F, var23 + 0.5F, var22 + 0.5F
                  );
                  if (var25 != null && var25[0] < var8) {
                     var8 = var25[0];
                     var7 = new VehicleObstacleScanner.RecoveryObstacle(var25[1], var25[2], 0.75F, true, "hard_fixture");
                  }
               }

               if ((var24 & 2) != 0) {
                  float[] var41 = recoveryObstacleCandidate(
                     var27, var29, var3, var4, var32, var35, var1, var2, var5, var6, var23, var22 - 0.04F, var23 + 1.0F, var22 + 0.04F, var23 + 0.5F, var22
                  );
                  if (var41 != null && var41[0] < var8) {
                     var8 = var41[0];
                     var7 = new VehicleObstacleScanner.RecoveryObstacle(var41[1], var41[2], 0.55F, true, "hard_edge");
                  }
               }

               if ((var24 & 4) != 0) {
                  float[] var42 = recoveryObstacleCandidate(
                     var27, var29, var3, var4, var32, var35, var1, var2, var5, var6, var23 - 0.04F, var22, var23 + 0.04F, var22 + 1.0F, var23, var22 + 0.5F
                  );
                  if (var42 != null && var42[0] < var8) {
                     var8 = var42[0];
                     var7 = new VehicleObstacleScanner.RecoveryObstacle(var42[1], var42[2], 0.55F, true, "hard_edge");
                  }
               }
            }
         }
      }

      return var7 != null
         ? var7
         : new VehicleObstacleScanner.RecoveryObstacle(var1 + var3 * (var5 + 0.35F), var2 + var4 * (var5 + 0.35F), 0.5F, false, "nose_estimate");
   }

   private static float[] recoveryObstacleCandidate(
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
      float var12,
      float var13,
      float var14,
      float var15
   ) {
      if (!orientedRectangleOverlapsBounds(var0, var1, var2, var3, var4, var5, var10, var11, var12, var13)) {
         return null;
      } else {
         float var16 = var14 - var6;
         float var17 = var15 - var7;
         float var18 = var16 * var2 + var17 * var3;
         float var19 = var16 * -var3 + var17 * var2;
         return !(var18 < -0.2F) && !(var18 > var8 + 1.6F) && !(Math.abs(var19) > var9 + 1.1F)
            ? new float[]{recoveryObstacleScore(var18, var19, var8, var9), var14, var15}
            : null;
      }
   }

   private static float recoveryObstacleScore(float var0, float var1, float var2, float var3) {
      float var4 = Math.abs(var0 - var2);
      float var5 = Math.max(0.0F, Math.abs(var1) - var3);
      return var4 + var5 * 1.4F;
   }

   private static VehicleObstacleScanner.TurnaroundArcMeasurement turnaroundArcMeasurement(
      VehicleObstacleScanner.TurnaroundContext var0, float var1, float var2, float var3, float var4, int var5, int var6, float var7
   ) {
      float var8 = var6 < 0 ? 0.78F : 0.85F;
      float var9 = VehicleTurnaroundPlanner.turnRadius(var0.geometry, var8);
      float var10 = VehicleTurnaroundPlanner.tightTurnRadius(var0.geometry, var8);
      float var11 = Float.isFinite(var7) ? Math.max(0.0F, var7) : clamp(var9 * 1.05F + var0.geometry.halfLength, 5.5F, 11.0F);
      VehicleObstacleScanner.TurnaroundArcMeasurement var12 = turnaroundArcMeasurementAtRadius(var0, var1, var2, var3, var4, var5, var6, var10, var11);
      VehicleObstacleScanner.TurnaroundArcMeasurement var13 = turnaroundArcMeasurementAtRadius(
         var0, var1, var2, var3, var4, var5, var6, (var10 + var9) * 0.5F, var11
      );
      VehicleObstacleScanner.TurnaroundArcMeasurement var14 = turnaroundArcMeasurementAtRadius(var0, var1, var2, var3, var4, var5, var6, var9, var11);
      return conservativeTurnaroundMeasurement(var12, var13, var14);
   }

   private static VehicleObstacleScanner.TurnaroundArcMeasurement turnaroundArcMeasurementAtRadius(
      VehicleObstacleScanner.TurnaroundContext var0, float var1, float var2, float var3, float var4, int var5, int var6, float var7, float var8
   ) {
      VehicleObstacleScanner.TurnaroundPose var9 = new VehicleObstacleScanner.TurnaroundPose(var1, var2, var3, var4);
      float var10 = 0.0F;

      while (var10 + 0.01F < var8) {
         float var11 = Math.min(0.3F, var8 - var10);
         var9 = advanceTurnaroundPoseAtRadius(var9.x, var9.y, var9.forwardX, var9.forwardY, var0.geometry, var5, var6, var7, var11);
         var10 += var11;
         String var12 = turnaroundPoseBlocker(var0, var9.x, var9.y, var9.forwardX, var9.forwardY);
         if (var12 != null) {
            return new VehicleObstacleScanner.TurnaroundArcMeasurement(Math.max(0.0F, var10 - var11), var12);
         }
      }

      return new VehicleObstacleScanner.TurnaroundArcMeasurement(var8, "clear");
   }

   private static VehicleObstacleScanner.TurnaroundArcMeasurement conservativeTurnaroundMeasurement(VehicleObstacleScanner.TurnaroundArcMeasurement... var0) {
      VehicleObstacleScanner.TurnaroundArcMeasurement var1 = var0[0];

      for (int var2 = 1; var2 < var0.length; var2++) {
         VehicleObstacleScanner.TurnaroundArcMeasurement var3 = var0[var2];
         if (var3.clearance < var1.clearance || var3.clearance == var1.clearance && "clear".equals(var1.blocker) && !"clear".equals(var3.blocker)) {
            var1 = var3;
         }
      }

      return var1;
   }

   private static String turnaroundPoseBlocker(VehicleObstacleScanner.TurnaroundContext var0, float var1, float var2, float var3, float var4) {
      float var5 = Math.max(1.0F, var0.geometry.halfLength) + 0.18F;
      float var6 = Math.max(0.65F, var0.geometry.sweptHalfWidth) + 0.12F;
      float var7 = -var4;
      int var9 = (int)Math.floor(var0.z);
      float var10 = Math.abs(var3) * var5 + Math.abs(var7) * var6;
      float var11 = Math.abs(var4) * var5 + Math.abs(var3) * var6;
      int var12 = (int)Math.floor(var1 - var10);
      int var13 = (int)Math.floor(var1 + var10);
      int var14 = (int)Math.floor(var2 - var11);
      int var15 = (int)Math.floor(var2 + var11);

      for (int var16 = var14; var16 <= var15; var16++) {
         for (int var17 = var12; var17 <= var13; var17++) {
            if (turnaroundRectangleOverlapsTile(var1, var2, var3, var4, var5, var6, var17, var16)) {
               IsoGridSquare var18 = getSquare(var0.cell, var17, var16, var9);
               String var19 = turnaroundStaticBlocker(var0, var18, var17, var16);
               if (var19 != null) {
                  return var19;
               }

               if (turnaroundSquareHasCharacter(var0, var18)) {
                  return "character";
               }
            }
         }
      }

      float[] var20 = new float[]{
         var1 + var3 * var5 + var7 * var6, var1 + var3 * var5 - var7 * var6, var1 - var3 * var5 - var7 * var6, var1 - var3 * var5 + var7 * var6
      };
      float[] var21 = new float[]{
         var2 + var4 * var5 + var3 * var6, var2 + var4 * var5 - var3 * var6, var2 - var4 * var5 - var3 * var6, var2 - var4 * var5 + var3 * var6
      };

      for (VehicleObstacleScanner.VehicleFootprint var23 : var0.vehicleFootprints) {
         if (turnaroundPolygonsOverlap(var20, var21, var23.x, var23.y, 0.18F)) {
            return "vehicle";
         }
      }

      return null;
   }

   static VehicleObstacleScanner.TurnaroundPose advanceTurnaroundPose(
      float var0, float var1, float var2, float var3, VehicleAccess.VehicleGeometry var4, int var5, int var6, float var7, float var8
   ) {
      VehicleAccess.VehicleGeometry var9 = var4 != null ? var4 : VehicleAccess.getVehicleGeometry(null);
      return advanceTurnaroundPoseAtRadius(var0, var1, var2, var3, var9, var5, var6, VehicleTurnaroundPlanner.turnRadius(var9, var7), var8);
   }

   private static VehicleObstacleScanner.TurnaroundPose advanceTurnaroundPoseAtRadius(
      float var0, float var1, float var2, float var3, VehicleAccess.VehicleGeometry var4, int var5, int var6, float var7, float var8
   ) {
      VehicleAccess.VehicleGeometry var9 = var4 != null ? var4 : VehicleAccess.getVehicleGeometry(null);
      float var10 = (float)Math.sqrt(var2 * var2 + var3 * var3);
      float var11 = var10 > 0.001F ? var2 / var10 : 1.0F;
      float var12 = var10 > 0.001F ? var3 / var10 : 0.0F;
      float var13 = (float)Math.atan2(var12, var11);
      float var14 = var6 < 0 ? -1.0F : 1.0F;
      float var15 = var5 < 0 ? -1.0F : 1.0F;
      float var16 = Math.max(0.0F, var8);
      float var17 = Math.max(0.1F, var7);
      float var18 = var14 * var15 * var16 / var17;
      float var19 = var0 + var11 * var9.rearAxleOffset;
      float var20 = var1 + var12 * var9.rearAxleOffset;
      float var21 = var13 + var18 * 0.5F;
      var19 += (float)Math.cos(var21) * var16 * var14;
      var20 += (float)Math.sin(var21) * var16 * var14;
      float var22 = var13 + var18;
      float var23 = (float)Math.cos(var22);
      float var24 = (float)Math.sin(var22);
      return new VehicleObstacleScanner.TurnaroundPose(var19 - var23 * var9.rearAxleOffset, var20 - var24 * var9.rearAxleOffset, var23, var24);
   }

   static boolean turnaroundRectangleOverlapsTile(float var0, float var1, float var2, float var3, float var4, float var5, int var6, int var7) {
      return orientedRectangleOverlapsBounds(var0, var1, var2, var3, var4, var5, var6, var7, var6 + 1.0F, var7 + 1.0F);
   }

   static boolean orientedRectangleOverlapsBounds(
      float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9
   ) {
      return orientedRectanglePenetrationBounds(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9) >= 0.0F;
   }

   static float orientedRectanglePenetrationBounds(
      float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9
   ) {
      float var10 = -var3;
      float var12 = Math.max(0.0F, var4);
      float var13 = Math.max(0.0F, var5);
      float var14 = Math.min(var6, var8);
      float var15 = Math.max(var6, var8);
      float var16 = Math.min(var7, var9);
      float var17 = Math.max(var7, var9);
      float var18 = (var15 - var14) * 0.5F;
      float var19 = (var17 - var16) * 0.5F;
      float var20 = Math.abs(var2) * var12 + Math.abs(var10) * var13;
      float var21 = Math.abs(var3) * var12 + Math.abs(var2) * var13;
      float var22 = var20 + var18 - Math.abs((var14 + var15) * 0.5F - var0);
      float var23 = var21 + var19 - Math.abs((var16 + var17) * 0.5F - var1);
      if (!(var22 < 0.0F) && !(var23 < 0.0F)) {
         float var24 = (var14 + var15) * 0.5F - var0;
         float var25 = (var16 + var17) * 0.5F - var1;
         float var26 = var18 * Math.abs(var2) + var19 * Math.abs(var3);
         float var27 = var12 + var26 - Math.abs(var24 * var2 + var25 * var3);
         float var28 = var18 * Math.abs(var10) + var19 * Math.abs(var2);
         float var29 = var13 + var28 - Math.abs(var24 * var10 + var25 * var2);
         return Math.min(Math.min(var22, var23), Math.min(var27, var29));
      } else {
         return Math.min(var22, var23);
      }
   }

   private static String turnaroundStaticBlocker(VehicleObstacleScanner.TurnaroundContext var0, IsoGridSquare var1, int var2, int var3) {
      long var4 = (long)var2 << 32 ^ var3 & 4294967295L;
      if (var0.staticBlockers.containsKey(var4)) {
         return var0.staticBlockers.get(var4);
      } else {
         String var6 = null;
         if (var1 == null) {
            var6 = "unloaded_square";
         } else if (!isLoadedVehicleFloor(var1)) {
            try {
               if (var1.HasTree()) {
                  var6 = "tree";
               } else if (var1.getRoom() != null) {
                  var6 = "interior";
               } else if (var1.isSolid() || var1.isSolidTrans()) {
                  var6 = "solid_square";
               }
            } catch (Throwable var8) {
            }

            if (var6 == null) {
               var6 = "non_driveable_floor";
            }
         } else if (hasHardVehicleFixture(var1)) {
            var6 = "hard_fixture";
         }

         var0.staticBlockers.put(var4, var6);
         return var6;
      }
   }

   static boolean turnaroundPolygonsOverlap(float[] var0, float[] var1, float[] var2, float[] var3, float var4) {
      return validPolygon(var0, var1) && validPolygon(var2, var3)
         ? !hasSeparatingAxis(var0, var1, var0, var1, var2, var3, var4) && !hasSeparatingAxis(var2, var3, var0, var1, var2, var3, var4)
         : true;
   }

   private static boolean validPolygon(float[] var0, float[] var1) {
      return var0 != null && var1 != null && var0.length == var1.length && var0.length >= 3;
   }

   private static boolean hasSeparatingAxis(float[] var0, float[] var1, float[] var2, float[] var3, float[] var4, float[] var5, float var6) {
      float var7 = Math.max(0.0F, var6);

      for (int var8 = 0; var8 < var0.length; var8++) {
         int var9 = (var8 + 1) % var0.length;
         float var10 = var0[var9] - var0[var8];
         float var11 = var1[var9] - var1[var8];
         float var12 = (float)Math.sqrt(var10 * var10 + var11 * var11);
         if (!(var12 < 0.001F)) {
            float var13 = -var11 / var12;
            float var14 = var10 / var12;
            float var15 = Float.MAX_VALUE;
            float var16 = -Float.MAX_VALUE;

            for (int var17 = 0; var17 < var2.length; var17++) {
               float var18 = var2[var17] * var13 + var3[var17] * var14;
               var15 = Math.min(var15, var18);
               var16 = Math.max(var16, var18);
            }

            float var21 = Float.MAX_VALUE;
            float var22 = -Float.MAX_VALUE;

            for (int var19 = 0; var19 < var4.length; var19++) {
               float var20 = var4[var19] * var13 + var5[var19] * var14;
               var21 = Math.min(var21, var20);
               var22 = Math.max(var22, var20);
            }

            if (var16 + var7 < var21 || var22 + var7 < var15) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean turnaroundSquareHasCharacter(VehicleObstacleScanner.TurnaroundContext var0, IsoGridSquare var1) {
      if (var1 != null && var1.getMovingObjects() != null) {
         try {
            Iterator var2 = var1.getMovingObjects().iterator();

            while (true) {
               IsoGameCharacter var4;
               while (true) {
                  if (!var2.hasNext()) {
                     return false;
                  }

                  IsoMovingObject var3 = (IsoMovingObject)var2.next();
                  if (var3 instanceof IsoGameCharacter) {
                     var4 = (IsoGameCharacter)var3;
                     if (var4 != var0.driver && !var4.isDead()) {
                        try {
                           if (var4.getVehicle() != null) {
                              continue;
                           }
                        } catch (Throwable var6) {
                        }
                        break;
                     }
                  }
               }

               if (avoidsCharacter(VehicleAccess.isTracked(var0.vehicle), var4 instanceof IsoZombie)) {
                  return true;
               }
            }
         } catch (Throwable var7) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void collectCorridorObjects(VehicleObstacleScanner.ScanContext var0) {
      int var1 = (int)Math.floor(var0.vz);
      float var2 = var0.lookahead + 5.0F;

      for (float var3 = 0.0F; var3 <= var2; var3++) {
         VehicleObstacleScanner.RoutePose var4 = var0.followRoute ? bodyPoseAt(var0, var0.routeProgress + var3) : null;
         float var5 = var4 != null ? var4.x : var0.vx + var0.fx * var3;
         float var6 = var4 != null ? var4.y : var0.vy + var0.fy * var3;
         float var7 = var4 != null ? -var4.tangentY : var0.rx;
         float var8 = var4 != null ? var4.tangentX : var0.ry;

         for (float var9 = -3.0F; var9 <= 3.01F; var9++) {
            int var10 = (int)Math.floor(var5 + var7 * var9);
            int var11 = (int)Math.floor(var6 + var8 * var9);
            collectMovingObjectsAt(var0, var10, var11, var1);
         }
      }
   }

   private static void collectMovingObjectsAlongSegment(VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3, float var4) {
      float var5 = var3 - var1;
      float var6 = var4 - var2;
      float var7 = (float)Math.sqrt(var5 * var5 + var6 * var6);
      if (!(var7 < 0.01F)) {
         float var8 = -var6 / var7;
         float var9 = var5 / var7;
         int var10 = Math.max(1, (int)Math.ceil(var7 / 0.75F));
         int var11 = (int)Math.floor(var0.vz);

         for (int var12 = 0; var12 <= var10; var12++) {
            float var13 = (float)var12 / var10;
            float var14 = var1 + var5 * var13;
            float var15 = var2 + var6 * var13;

            for (float var16 = -1.5F; var16 <= 1.51F; var16++) {
               collectMovingObjectsAt(var0, (int)Math.floor(var14 + var8 * var16), (int)Math.floor(var15 + var9 * var16), var11);
            }
         }
      }
   }

   private static void collectMovingObjectsAlongPath(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1) {
      if (var1 != null && var1.points.size() >= 2) {
         for (int var2 = 1; var2 < var1.points.size(); var2++) {
            VehicleObstacleScanner.PathPoint var3 = var1.points.get(var2 - 1);
            VehicleObstacleScanner.PathPoint var4 = var1.points.get(var2);
            collectMovingObjectsAlongSegment(var0, var3.x, var3.y, var4.x, var4.y);
         }
      }
   }

   private static void collectMovingObjectsAt(VehicleObstacleScanner.ScanContext var0, int var1, int var2, int var3) {
      long var4 = squareKey(var1, var2);
      if (var0.movingSquareKeys.add(var4)) {
         var0.inspectedSquares++;
         IsoGridSquare var6 = getSquare(var0.cell, var1, var2, var3);
         if (var6 != null && var6.getMovingObjects() != null) {
            try {
               for (IsoMovingObject var8 : var6.getMovingObjects()) {
                  if (var8 != null) {
                     var0.movingObjects.add(var8);
                  }
               }
            } catch (Throwable var9) {
            }
         }
      }
   }

   private static void collectNearbyVehicles(VehicleObstacleScanner.ScanContext var0) {
      Set<BaseVehicle> var1;
      try {
         var1 = var0.cell.getVehicles();
      } catch (Throwable var7) {
         return;
      }

      if (var1 != null && !var1.isEmpty()) {
         for (BaseVehicle var3 : var1) {
            if (var3 != null && var3 != var0.vehicle && var3 != var0.ignoredVehicle) {
               float var4 = var3.getX() - var0.vx;
               float var5 = var3.getY() - var0.vy;
               float var6 = var0.lookahead + 3.0F + 40.0F;
               if (var4 * var4 + var5 * var5 <= var6 * var6) {
                  var0.nearbyVehicles.add(var3);
               }
            }
         }
      }
   }

   private static VehicleObstacleScanner.Result scanSquares(VehicleObstacleScanner.ScanContext var0) {
      VehicleObstacleScanner.Result var1 = VehicleObstacleScanner.Result.clear();
      int var2 = (int)Math.floor(var0.vz);
      float var3 = var0.geometry != null ? var0.geometry.halfWidth + 0.15F : 0.95F;
      float[] var4 = new float[]{0.0F, var3 * 0.55F, -var3 * 0.55F, var3, -var3};

      for (float var5 = 2.0F; var5 <= var0.lookahead; var5++) {
         VehicleObstacleScanner.RoutePose var6 = var0.followRoute ? bodyPoseAt(var0, var0.routeProgress + var5) : null;
         float var7 = var6 != null ? var6.x : var0.vx + var0.fx * var5;
         float var8 = var6 != null ? var6.y : var0.vy + var0.fy * var5;
         float var9 = var6 != null ? -var6.tangentY : var0.rx;
         float var10 = var6 != null ? var6.tangentX : var0.ry;

         for (float var14 : var4) {
            VehicleObstacleScanner.Result var15 = scanRoadSample(var0, var7 + var9 * var14, var8 + var10 * var14, var2, var5, var14 == 0.0F);
            var1 = closer(var1, var15);
            if (var1.stopNow && var1.distance <= 3.8F) {
               return var1;
            }
         }

         VehicleObstacleScanner.Result var16 = scanStaticFootprint(
            var0, var7, var8, var6 != null ? var6.tangentX : var0.fx, var6 != null ? var6.tangentY : var0.fy, var2, var5
         );
         var1 = closer(var1, var16);
         if (var1.stopNow && var1.distance <= 3.8F) {
            return var1;
         }
      }

      return var1;
   }

   private static VehicleObstacleScanner.Result scanStaticFootprint(
      VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3, float var4, int var5, float var6
   ) {
      float var7 = var0.geometry != null ? Math.max(1.0F, var0.geometry.halfLength) : 1.6F;
      float var8 = var0.geometry != null ? Math.max(0.45F, var0.geometry.halfWidth) : 0.65F;
      float var9 = -var4;
      float var11 = Math.abs(var3) * var7 + Math.abs(var9) * var8;
      float var12 = Math.abs(var4) * var7 + Math.abs(var3) * var8;
      int var13 = (int)Math.floor(var1 - var11);
      int var14 = (int)Math.floor(var1 + var11);
      int var15 = (int)Math.floor(var2 - var12);
      int var16 = (int)Math.floor(var2 + var12);

      for (int var17 = var15; var17 <= var16; var17++) {
         for (int var18 = var13; var18 <= var14; var18++) {
            IsoGridSquare var19 = getSquare(var0.cell, var18, var17, var5);
            int var20 = hardSquareShape(var19);
            if ((var20 & 8) == 0 && (var20 & 7) != 0) {
               boolean var21 = (var20 & 1) != 0 && turnaroundRectangleOverlapsTile(var1, var2, var3, var4, var7, var8, var18, var17);
               float var22 = var18 + 0.5F;
               float var23 = var17 + 0.5F;
               if (!var21 && (var20 & 2) != 0) {
                  var21 = orientedRectangleOverlapsBounds(var1, var2, var3, var4, var7, var8, var18, var17 - 0.04F, var18 + 1.0F, var17 + 0.04F);
                  var23 = var17;
               }

               if (!var21 && (var20 & 4) != 0) {
                  var21 = orientedRectangleOverlapsBounds(var1, var2, var3, var4, var7, var8, var18 - 0.04F, var17, var18 + 0.04F, var17 + 1.0F);
                  var22 = var18;
               }

               if (var21) {
                  return solidObstacleResult(var0, var22, var23, var6);
               }
            }
         }
      }

      return VehicleObstacleScanner.Result.clear();
   }

   private static VehicleObstacleScanner.Result scanRoadSample(
      VehicleObstacleScanner.ScanContext var0, float var1, float var2, int var3, float var4, boolean var5
   ) {
      IsoGridSquare var6 = getSquare(var0.cell, var1, var2, var3);
      if (var6 == null) {
         boolean var14 = var4 < 6.5F || VehicleAccess.isInvalidChunkAhead(var0.vehicle);
         return new VehicleObstacleScanner.Result(
            VehicleObstacleScanner.Kind.INVALID_CHUNK, true, var14, false, var4, var14 ? 4.0F : 10.0F, var1, var2, var0.vz, 0.75F, 0.0F, 0.0F, var0.vz, false
         );
      } else {
         boolean var7 = VehicleRoadPath.isTrustedRoadPoint(var1, var2, var0.vz);
         boolean var8 = allowsOffRoadRoute(var0.route, var0.routeProgress);
         if (!var0.fullObstacleInfluence && !var7 && !var8) {
            return roadEdgeResult(var0, var1, var2, var4, var5);
         } else {
            int var9 = hardSquareShape(var6);
            if ((var9 & 1) != 0) {
               return solidObstacleResult(var0, var1, var2, var4);
            } else {
               int var10 = (int)Math.floor(var1);
               int var11 = (int)Math.floor(var2);
               boolean var12 = (var9 & 2) != 0 && Math.abs(var2 - var11) <= 0.15F;
               boolean var13 = (var9 & 4) != 0 && Math.abs(var1 - var10) <= 0.15F;
               if (var12 || var13) {
                  return solidObstacleResult(var0, var1, var2, var4);
               } else {
                  return !var7 && !var8 ? roadEdgeResult(var0, var1, var2, var4, var5) : VehicleObstacleScanner.Result.clear();
               }
            }
         }
      }
   }

   static boolean allowsOffRoadRoute(VehicleRoadPath.Route var0, float var1) {
      return var0 != null
         && (
            "local-access".equals(var0.source)
               || "local-destination".equals(var0.source)
               || "local-detour".equals(var0.source) && var1 <= var0.guidedPrefixLength + 1.0F
         );
   }

   private static VehicleObstacleScanner.Result roadEdgeResult(VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3, boolean var4) {
      return !var4
         ? VehicleObstacleScanner.Result.clear()
         : new VehicleObstacleScanner.Result(
            VehicleObstacleScanner.Kind.ROAD_EDGE,
            true,
            false,
            false,
            var3,
            var3 <= 3.8F ? 8.0F : 12.0F,
            var1,
            var2,
            var0.vz,
            0.55F,
            0.0F,
            0.0F,
            var0.vz,
            false
         );
   }

   private static VehicleObstacleScanner.Result solidObstacleResult(VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3) {
      boolean var4 = var3 <= 3.8F;
      return new VehicleObstacleScanner.Result(
         VehicleObstacleScanner.Kind.SOLID, true, var4, false, var3, var4 ? 0.0F : 9.0F, var1, var2, var0.vz, 0.75F, 0.0F, 0.0F, var0.vz, false
      );
   }

   private static VehicleObstacleScanner.HardObstacleField scanHardObstacleField(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1) {
      float var2 = var0.geometry != null ? Math.max(1.0F, var0.geometry.halfLength) : 1.6F;
      float var3 = var0.geometry != null ? Math.max(0.45F, var0.geometry.halfWidth) : 0.65F;
      float var4 = -var2 - 0.5F;
      float var5 = Math.max(var0.lookahead + 4.0F, var1.distance + 26.0F);
      if (var0.followRoute) {
         var5 = Math.min(var5, var0.route.totalLength - var0.routeProgress);
      }

      var5 = Math.max(var4 + 6.0F, var5);
      float var6 = Math.max(7.25F, var3 * 2.0F + 5.8F);
      int var7 = (int)Math.floor(var0.vz);
      HashSet var8 = new HashSet();
      ArrayList<VehicleObstacleScanner.HardObstacleCell> var9 = new ArrayList();
      boolean var10 = true;

      for (float var11 = var4; var11 <= var5 + 0.01F; var11 += 0.6F) {
         VehicleObstacleScanner.RoutePose var12 = avoidanceBodyPoseAt(var0, var11);
         if (var12 == null) {
            var10 = false;
         } else {
            float var13 = -var12.tangentY;
            float var14 = var12.tangentX;

            for (float var15 = -var6; var15 <= var6 + 0.01F; var15 += 0.6F) {
               int var16 = (int)Math.floor(var12.x + var13 * var15);
               int var17 = (int)Math.floor(var12.y + var14 * var15);
               long var18 = squareKey(var16, var17);
               if (var8.add(var18)) {
                  var0.inspectedSquares++;
                  IsoGridSquare var20 = getSquare(var0.cell, var16, var17, var7);
                  if (var20 == null) {
                     var0.avoidanceTileShapes.put(var18, 8);
                     var10 = false;
                  } else {
                     int var21 = hardSquareShape(var20);
                     var0.avoidanceTileShapes.put(var18, var21);
                     if (var21 != 0) {
                        var9.addAll(hardObstacleCells(var0, var16, var17, var21, var5 + 2.0F));
                     }
                  }
               }
            }
         }
      }

      if (var9.isEmpty()) {
         return new VehicleObstacleScanner.HardObstacleField(var9, null, var10, var6, Float.MAX_VALUE, -Float.MAX_VALUE);
      } else {
         int var23 = nearestHardCell(var9, var1.blockerX, var1.blockerY);
         VehicleObstacleScanner.HardObstacleEnvelope[] var24 = new VehicleObstacleScanner.HardObstacleEnvelope[var9.size()];

         for (int var25 = 0; var25 < var9.size(); var25++) {
            var24[var25] = ((VehicleObstacleScanner.HardObstacleCell)var9.get(var25)).bounds;
         }

         VehicleObstacleScanner.HardObstacleEnvelope var26 = clusterHardObstacleBounds(var24, var23, var2, var3);
         VehicleObstacleScanner.HardObstacleEnvelope var27 = routeBlockingHardObstacleBounds(var24, var26, var23, var3);
         float var28 = var27 != null ? var27.minForward : Float.MAX_VALUE;
         float var29 = var27 != null ? var27.maxForward : -Float.MAX_VALUE;

         for (VehicleObstacleScanner.HardObstacleCell var31 : var9) {
            if (!(var31.bounds.maxForward < var28 - var2) && !(var31.bounds.minForward > var29 + var2)) {
               var0.observe(VehicleObstacleScanner.Kind.SOLID, (var31.minX + var31.maxX) * 0.5F, (var31.minY + var31.maxY) * 0.5F, var0.vz, 0.72F);
            }
         }

         return new VehicleObstacleScanner.HardObstacleField(var9, var26, var10, var6, var28, var29);
      }
   }

   private static VehicleObstacleScanner.Result expandSolidObstacle(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1, VehicleObstacleScanner.HardObstacleField var2
   ) {
      if (var2 != null && var2.primary != null) {
         VehicleObstacleScanner.HardObstacleEnvelope var3 = var2.primary;
         float var4 = Math.max(0.1F, var1.distance);
         boolean var5 = var1.stopNow || var4 <= 3.8F;
         float var6 = (var3.maxLateral - var3.minLateral) * 0.5F;
         float var7 = Math.max(var1.blockerRadius, Math.min(var6, 6.25F));
         return new VehicleObstacleScanner.Result(
               VehicleObstacleScanner.Kind.SOLID,
               true,
               var5,
               false,
               var4,
               var5 ? 0.0F : 9.0F,
               var1.blockerX,
               var1.blockerY,
               var1.blockerZ,
               var7,
               0.0F,
               0.0F,
               var0.vz,
               false
            )
            .withHardObstacleSnapshot(var3.memberCount, var2.cells.size(), var3.minForward, var3.maxForward, var3.minLateral, var3.maxLateral, var2.complete);
      } else {
         return var1;
      }
   }

   private static List<VehicleObstacleScanner.HardObstacleCell> hardObstacleCells(
      VehicleObstacleScanner.ScanContext var0, int var1, int var2, int var3, float var4
   ) {
      ArrayList var5 = new ArrayList(2);
      if ((var3 & 1) != 0) {
         VehicleObstacleScanner.HardObstacleCell var8 = hardObstacleCell(var0, var1, var2, var1 + 1.0F, var2 + 1.0F, var4);
         if (var8 != null) {
            var5.add(var8);
         }

         return var5;
      } else {
         if ((var3 & 2) != 0) {
            VehicleObstacleScanner.HardObstacleCell var6 = hardObstacleCell(var0, var1, var2 - 0.04F, var1 + 1.0F, var2 + 0.04F, var4);
            if (var6 != null) {
               var5.add(var6);
            }
         }

         if ((var3 & 4) != 0) {
            VehicleObstacleScanner.HardObstacleCell var7 = hardObstacleCell(var0, var1 - 0.04F, var2, var1 + 0.04F, var2 + 1.0F, var4);
            if (var7 != null) {
               var5.add(var7);
            }
         }

         return var5;
      }
   }

   private static VehicleObstacleScanner.HardObstacleCell hardObstacleCell(
      VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3, float var4, float var5
   ) {
      float var6 = Float.MAX_VALUE;
      float var7 = -Float.MAX_VALUE;
      float var8 = Float.MAX_VALUE;
      float var9 = -Float.MAX_VALUE;
      float[] var10 = new float[]{var1, var3, var3, var1};
      float[] var11 = new float[]{var2, var2, var4, var4};

      for (int var12 = 0; var12 < var10.length; var12++) {
         VehicleObstacleScanner.LocalPoint var13 = toAvoidanceLocal(var0, var10[var12], var11[var12], var5);
         if (var13 == null) {
            return null;
         }

         var6 = Math.min(var6, var13.forward);
         var7 = Math.max(var7, var13.forward);
         var8 = Math.min(var8, var13.lateral);
         var9 = Math.max(var9, var13.lateral);
      }

      return new VehicleObstacleScanner.HardObstacleCell(var1, var2, var3, var4, new VehicleObstacleScanner.HardObstacleEnvelope(var6, var7, var8, var9, 1));
   }

   static int hardSquareShape(IsoGridSquare var0) {
      if (var0 == null) {
         return 8;
      } else {
         try {
            if (var0.HasTree()) {
               return 1;
            } else {
               boolean var1 = var0.TreatAsSolidFloor() && var0.getRoom() == null;
               if (!var1) {
                  return 1;
               } else {
                  byte var2 = 0;
                  if (var0.has(IsoFlagType.collideN)) {
                     var2 |= 2;
                  }

                  if (var0.has(IsoFlagType.collideW)) {
                     var2 |= 4;
                  }

                  IsoObject var3 = var0.getFloor();
                  if (var0.getObjects() != null) {
                     for (int var4 = 0; var4 < var0.getObjects().size(); var4++) {
                        IsoObject var5 = var0.getObjects().get(var4);
                        if (var5 != null && var5 != var3 && !var5.isFloor() && !(var5 instanceof IsoWorldInventoryObject)) {
                           boolean var6 = var5.hasProperty(IsoFlagType.collideN)
                              || var5.hasProperty(IsoFlagType.WallN)
                              || var5.hasProperty(IsoFlagType.WallNW)
                              || var5.hasProperty(IsoFlagType.WallNTrans)
                              || var5.hasProperty(IsoFlagType.HoppableN)
                              || var5.hasProperty(IsoFlagType.TallHoppableN);
                           boolean var7 = var5.hasProperty(IsoFlagType.collideW)
                              || var5.hasProperty(IsoFlagType.WallW)
                              || var5.hasProperty(IsoFlagType.WallNW)
                              || var5.hasProperty(IsoFlagType.WallWTrans)
                              || var5.hasProperty(IsoFlagType.HoppableW)
                              || var5.hasProperty(IsoFlagType.TallHoppableW);
                           boolean var8 = hardBoundaryFixture(var5);
                           boolean var9 = var5.hasProperty("StopCar");
                           boolean var10 = var5.hasProperty(IsoFlagType.solid)
                              || var5.hasProperty(IsoFlagType.solidtrans)
                              || var9 && !var8
                              || var5.getSprite() != null && var5.getSprite().shouldHaveCollision() && (!var6 && !var7 || !var8);
                           if (var10) {
                              return 1;
                           }

                           if (var6) {
                              var2 |= 2;
                           }

                           if (var7) {
                              var2 |= 4;
                           }
                        }
                     }
                  }

                  if (var0.isSolid()) {
                     return 1;
                  } else if (var2 != 0) {
                     return var2;
                  } else {
                     return !var0.isSolidTrans() && !hasHardVehicleFixture(var0) ? 0 : 1;
                  }
               }
            }
         } catch (Throwable var11) {
            return 1;
         }
      }
   }

   static boolean squareBlocksVehicle(IsoGridSquare var0) {
      return (hardSquareShape(var0) & 9) != 0;
   }

   static boolean squareBlocksVehicleAt(IsoGridSquare var0, float var1, float var2) {
      int var3 = hardSquareShape(var0);
      return (var3 & 9) != 0
         || (var3 & 2) != 0 && Math.abs(var2 - (float)Math.floor(var2)) <= 0.15F
         || (var3 & 4) != 0 && Math.abs(var1 - (float)Math.floor(var1)) <= 0.15F;
   }

   private static int nearestHardCell(List<VehicleObstacleScanner.HardObstacleCell> var0, float var1, float var2) {
      int var3 = 0;
      float var4 = Float.MAX_VALUE;

      for (int var5 = 0; var5 < var0.size(); var5++) {
         VehicleObstacleScanner.HardObstacleCell var6 = (VehicleObstacleScanner.HardObstacleCell)var0.get(var5);
         float var7 = var1 < var6.minX ? var6.minX - var1 : (var1 > var6.maxX ? var1 - var6.maxX : 0.0F);
         float var8 = var2 < var6.minY ? var6.minY - var2 : (var2 > var6.maxY ? var2 - var6.maxY : 0.0F);
         float var9 = var7 * var7 + var8 * var8;
         if (!(var9 >= var4)) {
            var4 = var9;
            var3 = var5;
         }
      }

      return var3;
   }

   private static VehicleObstacleScanner.Result scanCharacters(VehicleObstacleScanner.ScanContext var0) {
      VehicleObstacleScanner.Result var1 = VehicleObstacleScanner.Result.clear();
      Set var2 = var0.movingObjects;
      if (var2 != null && !var2.isEmpty()) {
         try {
            Iterator var3 = var2.iterator();

            while (true) {
               IsoGameCharacter var5;
               while (true) {
                  if (!var3.hasNext()) {
                     return var1;
                  }

                  IsoMovingObject var4 = (IsoMovingObject)var3.next();
                  if (var4 instanceof IsoGameCharacter) {
                     var5 = (IsoGameCharacter)var4;
                     if (var5 != var0.driver && !var5.isDead()) {
                        try {
                           if (var5.getVehicle() != null) {
                              continue;
                           }
                        } catch (Throwable var17) {
                        }
                        break;
                     }
                  }
               }

               if (avoidsCharacter(VehicleAccess.isTracked(var0.vehicle), var5 instanceof IsoZombie)) {
                  VehicleObstacleScanner.PredictedPoint var6 = predict(var5, var5.getX(), var5.getY(), var0.speedKmh);
                  VehicleObstacleScanner.LocalPoint var7 = toVehicleLocal(var0, var6.x, var6.y);
                  VehicleObstacleScanner.LocalPoint var8 = toVehicleLocal(var0, var5.getX(), var5.getY());
                  float var9 = var0.geometry != null ? var0.geometry.halfLength : 1.45F;
                  float var10 = var0.geometry != null ? var0.geometry.halfWidth : 0.55F;
                  boolean var11 = var5 instanceof IsoZombie;
                  if ((!var11 || !zombieContactReleased((IsoZombie)var5, var0.speedKmh, var8, var9, var10))
                     && isForwardPointHazard(var7.forward, var7.lateral, var9, var10, 0.9F)) {
                     VehicleObstacleScanner.LocalPoint var12 = var0.followRoute ? toRouteLocal(var0, var6.x, var6.y) : toLocal(var0, var6.x, var6.y);
                     if (var12 != null && !(var12.forward < 0.6F) && !(var12.forward > var0.lookahead)) {
                        if (!routeRelevant(var0.fullObstacleInfluence, VehicleRoadPath.isTrustedRoadPoint(var6.x, var6.y, var5.getZ()))) {
                           if (Math.abs(var12.lateral) <= 3.9F) {
                              var0.observe(
                                 var11 ? VehicleObstacleScanner.Kind.ZOMBIE : VehicleObstacleScanner.Kind.CHARACTER, var6.x, var6.y, var5.getZ(), 0.9F
                              );
                           }
                        } else {
                           if (Math.abs(var12.lateral) <= 3.9F) {
                              var0.observe(
                                 var11 ? VehicleObstacleScanner.Kind.ZOMBIE : VehicleObstacleScanner.Kind.CHARACTER, var6.x, var6.y, var5.getZ(), 0.9F
                              );
                              if (var11) {
                                 var0.zombies.add(new VehicleZombieField.Sample(var12.forward, var12.lateral));
                              }
                           }

                           if (!(Math.abs(var12.lateral) > 2.15F)) {
                              float var13 = 3.0F + var0.speedKmh * 0.22F;
                              boolean var14 = var12.forward <= var13;
                              float var15 = var11 ? zombieSpeedCap(var12.forward, var13, var0.speedKmh) : (var14 ? 0.0F : 8.0F);
                              VehicleObstacleScanner.Result var16 = new VehicleObstacleScanner.Result(
                                 var11 ? VehicleObstacleScanner.Kind.ZOMBIE : VehicleObstacleScanner.Kind.CHARACTER,
                                 true,
                                 var14,
                                 true,
                                 var12.forward,
                                 var15,
                                 var6.x,
                                 var6.y,
                                 var5.getZ(),
                                 0.9F,
                                 0.0F,
                                 0.0F,
                                 var0.vz,
                                 false
                              );
                              var1 = closer(var1, var16);
                           }
                        }
                     }
                  }
               }
            }
         } catch (Throwable var18) {
            return var1;
         }
      } else {
         return var1;
      }
   }

   private static VehicleObstacleScanner.Result scanVehicles(VehicleObstacleScanner.ScanContext var0) {
      List<BaseVehicle> var1 = var0.nearbyVehicles;
      if (var1 != null && !var1.isEmpty()) {
         ArrayList<VehicleObstacleScanner.VehicleHazard> var2 = new ArrayList();

         try {
            for (BaseVehicle var4 : var1) {
               if (var4 != null && var4 != var0.vehicle) {
                  float var5 = Math.abs(var4.getZ() - var0.vz);
                  if (!(var5 > 0.5F)) {
                     float var6 = var0.geometry != null ? var0.geometry.halfLength : 1.45F;
                     VehicleObstacleScanner.VehicleFootprint var7 = VehicleObstacleScanner.VehicleFootprint.from(
                        var4, new VehicleObstacleScanner.PredictedPoint(var4.getX(), var4.getY())
                     );
                     VehicleObstacleScanner.ProjectedBounds var8 = projectFootprintVehicleLocal(var0, var7);
                     if (var8 != null && !vehicleIsWhollyBehind(var8.maxForward, var6)) {
                        float var9 = Math.abs(VehicleAccess.getSpeedKmh(var4));
                        boolean var10 = var9 > 2.0F;
                        VehicleObstacleScanner.PredictedPoint var11 = var10
                           ? predict(var4, var4.getX(), var4.getY(), var0.speedKmh)
                           : new VehicleObstacleScanner.PredictedPoint(var4.getX(), var4.getY());
                        VehicleObstacleScanner.VehicleFootprint var12 = VehicleObstacleScanner.VehicleFootprint.from(var4, var11);
                        VehicleObstacleScanner.ProjectedBounds var13 = projectFootprintVehicleLocal(var0, var12);
                        float var14 = var0.geometry != null ? var0.geometry.halfWidth : 0.55F;
                        if (!var10 || isForwardVehicleHazard(var13, var6, var14)) {
                           VehicleObstacleScanner.ProjectedBounds var15 = projectFootprint(var0, var12);
                           if (var15 != null && !(var15.maxForward < 0.5F) && !(var15.minForward > var0.lookahead)) {
                              float var16 = var12.radius;
                              if (var15.overlapsLateral(-3.0F, 3.0F)) {
                                 var0.observe(VehicleObstacleScanner.Kind.VEHICLE, var11.x, var11.y, var4.getZ(), var12.radius);
                              }

                              var14 = var0.geometry != null ? var0.geometry.sweptHalfWidth : 1.25F;
                              if (var15.overlapsLateral(-var14, var14)) {
                                 float var17 = Float.POSITIVE_INFINITY;
                                 if (!var10 && var0.followRoute) {
                                    var17 = vehicleFootprintFirstRouteCollision(
                                       var0.route,
                                       var0.geometry,
                                       Math.max(var0.routeProgress, var0.routeProgress + var15.minForward - var6 - 1.0F),
                                       Math.min(var0.route.totalLength, var0.routeProgress + Math.min(var0.lookahead, var15.maxForward + var6 + 1.0F)),
                                       var12.x,
                                       var12.y
                                    );
                                    if (!Float.isFinite(var17)) {
                                       continue;
                                    }
                                 }

                                 float var18 = !var10 && var0.followRoute
                                    ? Math.max(0.1F, var17 - var0.routeProgress)
                                    : Math.max(Math.max(0.1F, var15.minForward - var6), vehiclePhysicalGap(var0.vx, var0.vy, var6, var14, var12.x, var12.y));
                                 var2.add(new VehicleObstacleScanner.VehicleHazard(var4, var11, var15, var16, var18, var10));
                              }
                           }
                        }
                     }
                  }
               }
            }
         } catch (Throwable var19) {
         }

         VehicleObstacleScanner.Result var20 = VehicleObstacleScanner.Result.clear();

         for (VehicleObstacleScanner.VehicleHazard var22 : var2) {
            VehicleObstacleScanner.Result var23 = vehicleHazardResult(var0, var22);
            var20 = closer(var20, var23);
         }

         return var20;
      } else {
         return VehicleObstacleScanner.Result.clear();
      }
   }

   private static VehicleObstacleScanner.Result scanImmediateVehicleBody(VehicleObstacleScanner.ScanContext var0) {
      if (var0.route == null) {
         return VehicleObstacleScanner.Result.clear();
      } else {
         boolean var1 = "local-detour".equals(var0.route.source) || "local-access".equals(var0.route.source) || "local-destination".equals(var0.route.source);
         float var2 = var0.geometry != null ? var0.geometry.halfLength : 1.45F;
         float var3 = var0.geometry != null ? var0.geometry.halfWidth : 0.55F;
         float var4 = clamp(2.5F + var0.speedKmh / 3.6F * 0.55F, 2.5F, 8.0F);
         float var5 = nearBodyStoppingDistance(var0.speedKmh);
         boolean var6 = var1 && followsPlannedPose(var0.route, var0.geometry, var0.routeProgress, var0.vx, var0.vy, var0.vehicleFx, var0.vehicleFy);
         VehicleObstacleScanner.Result var7 = VehicleObstacleScanner.Result.clear();

         for (BaseVehicle var9 : var0.nearbyVehicles) {
            if (var9 != null && var9 != var0.vehicle && var9 != var0.ignoredVehicle && !(Math.abs(var9.getZ() - var0.vz) > 0.5F)) {
               float var10 = var4 + var2 + 5.0F;
               if (!(Math.abs(var9.getX() - var0.vx) > var10) && !(Math.abs(var9.getY() - var0.vy) > var10)) {
                  VehicleObstacleScanner.VehicleFootprint var11 = VehicleObstacleScanner.VehicleFootprint.from(
                     var9, new VehicleObstacleScanner.PredictedPoint(var9.getX(), var9.getY())
                  );
                  VehicleObstacleScanner.ProjectedBounds var12 = projectFootprintVehicleLocal(var0, var11);
                  if (var12 != null && !vehicleIsWhollyBehind(var12.maxForward, var2) && !(var12.minForward > var4 + var2)) {
                     float var13 = var6
                        ? vehicleFootprintFirstPlannedSweepCollision(
                           var11, var0.route, var0.geometry, var0.routeProgress, var0.vx, var0.vy, var0.vehicleFx, var0.vehicleFy, var4, var2, var3
                        )
                        : vehicleFootprintFirstHeadingCollision(var11, var0.vx, var0.vy, var0.vehicleFx, var0.vehicleFy, var4, var2, var3);
                     if (!(var13 > var5)) {
                        float var14 = Math.max(0.1F, var13);
                        VehicleObstacleScanner.Result var15 = new VehicleObstacleScanner.Result(
                           VehicleObstacleScanner.Kind.VEHICLE,
                           true,
                           true,
                           Math.abs(VehicleAccess.getSpeedKmh(var9)) > 2.0F,
                           var14,
                           0.0F,
                           var9.getX(),
                           var9.getY(),
                           var9.getZ(),
                           var11.radius,
                           0.0F,
                           0.0F,
                           var0.vz,
                           false,
                           true
                        );
                        var7 = closer(var7, var15);
                     }
                  }
               }
            }
         }

         return var7;
      }
   }

   static float nearBodyStoppingDistance(float var0) {
      float var1 = Math.max(0.0F, var0) / 3.6F;
      return 0.5F + var1 * 0.35F + var1 * var1 / 6.0F;
   }

   static boolean followsPlannedPose(VehicleRoadPath.Route var0, VehicleAccess.VehicleGeometry var1, float var2, float var3, float var4, float var5, float var6) {
      VehicleObstacleScanner.RoutePose var7 = bodyPoseAt(var0, var1, var2);
      return var7 != null
         && Math.abs((var3 - var7.x) * var7.tangentY - (var4 - var7.y) * var7.tangentX) <= 0.5F
         && var5 * var7.tangentX + var6 * var7.tangentY >= 0.96F;
   }

   static float vehicleFootprintFirstHeadingCollision(
      VehicleObstacleScanner.VehicleFootprint var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7
   ) {
      if (!vehicleFootprintBlocksSweep(var0, var1, var2, var3, var4, var1 + var3 * var5, var2 + var4 * var5, var3, var4, var6, var7)) {
         return Float.POSITIVE_INFINITY;
      } else {
         float var8 = 0.0F;
         float var9 = var5;

         for (int var10 = 0; var10 < 6; var10++) {
            float var11 = (var8 + var9) * 0.5F;
            if (vehicleFootprintBlocksSweep(var0, var1, var2, var3, var4, var1 + var3 * var11, var2 + var4 * var11, var3, var4, var6, var7)) {
               var9 = var11;
            } else {
               var8 = var11;
            }
         }

         return var9;
      }
   }

   static boolean vehicleFootprintBlocksPlannedSweep(
      VehicleObstacleScanner.VehicleFootprint var0,
      VehicleRoadPath.Route var1,
      VehicleAccess.VehicleGeometry var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10
   ) {
      return Float.isFinite(vehicleFootprintFirstPlannedSweepCollision(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10));
   }

   static float vehicleFootprintFirstPlannedSweepCollision(
      VehicleObstacleScanner.VehicleFootprint var0,
      VehicleRoadPath.Route var1,
      VehicleAccess.VehicleGeometry var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10
   ) {
      if (var1 != null && !var1.isEmpty()) {
         float var11 = clamp(var3, 0.0F, var1.totalLength);
         float var12 = Math.min(var1.totalLength, var11 + var8);
         float var13 = var4;
         float var14 = var5;
         float var15 = var6;
         float var16 = var7;

         do {
            var11 = Math.min(var12, var11 + 0.5F);
            VehicleObstacleScanner.RoutePose var17 = bodyPoseAt(var1, var2, var11);
            if (var17 == null) {
               return var11 - var3;
            }

            if (vehicleFootprintBlocksSweep(var0, var13, var14, var15, var16, var17.x, var17.y, var17.tangentX, var17.tangentY, var9, var10)) {
               return Math.max(0.0F, var11 - var3 - 0.5F);
            }

            var13 = var17.x;
            var14 = var17.y;
            var15 = var17.tangentX;
            var16 = var17.tangentY;
         } while (var11 < var12);

         return Float.POSITIVE_INFINITY;
      } else {
         return 0.0F;
      }
   }

   static boolean vehicleFootprintBlocksRoute(
      VehicleRoadPath.Route var0, VehicleAccess.VehicleGeometry var1, float var2, float var3, float[] var4, float[] var5
   ) {
      return Float.isFinite(vehicleFootprintFirstRouteCollision(var0, var1, var2, var3, var4, var5));
   }

   static float vehicleFootprintFirstRouteCollision(
      VehicleRoadPath.Route var0, VehicleAccess.VehicleGeometry var1, float var2, float var3, float[] var4, float[] var5
   ) {
      if (var0 != null && var0.size() >= 2 && validPolygon(var4, var5)) {
         float var6 = var1 != null ? var1.halfLength : 1.45F;
         float var7 = var1 != null ? var1.halfWidth : 0.55F;
         float var8 = clamp(var2, 0.0F, var0.totalLength);
         float var9 = clamp(var3, var8, var0.totalLength);
         float[] var10 = new float[4];
         float[] var11 = new float[4];
         float var12 = var8;

         while (true) {
            VehicleObstacleScanner.RoutePose var13 = bodyPoseAt(var0, var1, var12);
            if (var13 == null) {
               return var12;
            }

            float var14 = var13.x;
            float var15 = var13.y;
            float var16 = var13.tangentX * var6;
            float var17 = var13.tangentY * var6;
            float var18 = -var13.tangentY * var7;
            float var19 = var13.tangentX * var7;
            var10[0] = var14 + var16 + var18;
            var10[1] = var14 + var16 - var18;
            var10[2] = var14 - var16 - var18;
            var10[3] = var14 - var16 + var18;
            var11[0] = var15 + var17 + var19;
            var11[1] = var15 + var17 - var19;
            var11[2] = var15 - var17 - var19;
            var11[3] = var15 - var17 + var19;
            if (turnaroundPolygonsOverlap(var10, var11, var4, var5, 0.18F)) {
               return var12;
            }

            if (var12 >= var9) {
               return Float.POSITIVE_INFINITY;
            }

            var12 = Math.min(var9, var12 + 0.35F);
         }
      } else {
         return 0.0F;
      }
   }

   static float vehiclePhysicalGap(float var0, float var1, float var2, float var3, float[] var4, float[] var5) {
      if (!validPolygon(var4, var5)) {
         return 0.1F;
      } else {
         float var6 = Float.MAX_VALUE;
         float var7 = -Float.MAX_VALUE;
         float var8 = Float.MAX_VALUE;
         float var9 = -Float.MAX_VALUE;

         for (int var10 = 0; var10 < var4.length; var10++) {
            var6 = Math.min(var6, var4[var10]);
            var7 = Math.max(var7, var4[var10]);
            var8 = Math.min(var8, var5[var10]);
            var9 = Math.max(var9, var5[var10]);
         }

         float var13 = Math.max(0.0F, Math.max(var6 - var0, var0 - var7));
         float var11 = Math.max(0.0F, Math.max(var8 - var1, var1 - var9));
         float var12 = (float)Math.hypot(var2, var3);
         return Math.max(0.1F, (float)Math.hypot(var13, var11) - var12);
      }
   }

   private static VehicleObstacleScanner.Result vehicleHazardResult(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.VehicleHazard var1) {
      float var2 = (var1.dynamic ? 4.0F : 3.8F) + var0.speedKmh * 0.16F;
      boolean var3 = routeCollisionRequiresStop(var1.dynamic, var1.effectiveDistance, var2);
      float var4 = var3 ? 0.0F : vehicleSpeedCap(var1.effectiveDistance, var2, var1.dynamic);
      return new VehicleObstacleScanner.Result(
         VehicleObstacleScanner.Kind.VEHICLE,
         true,
         var3,
         var1.dynamic,
         var1.effectiveDistance,
         var4,
         var1.predicted.x,
         var1.predicted.y,
         var1.vehicle.getZ(),
         var1.blockerRadius,
         0.0F,
         0.0F,
         var0.vz,
         false
      );
   }

   static boolean routeCollisionRequiresStop(boolean var0, float var1, float var2) {
      return var0 && var1 <= var2;
   }

   static boolean vehicleBoundsBelongToCluster(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      float var8 = intervalGap(var0, var1, var4, var5);
      float var9 = intervalGap(var2, var3, var6, var7);
      return var8 <= 3.0F && var9 <= 1.6F;
   }

   static VehicleObstacleScanner.HardObstacleEnvelope clusterHardObstacleBounds(
      VehicleObstacleScanner.HardObstacleEnvelope[] var0, int var1, float var2, float var3
   ) {
      if (var0 != null && var0.length != 0 && var1 >= 0 && var1 < var0.length && var0[var1] != null) {
         boolean[] var4 = new boolean[var0.length];
         var4[var1] = true;

         boolean var5;
         do {
            var5 = false;

            for (int var6 = 0; var6 < var0.length; var6++) {
               if (!var4[var6] && var0[var6] != null) {
                  for (int var7 = 0; var7 < var0.length; var7++) {
                     if (var4[var7] && var0[var7] != null && hardObstacleBoundsBelongToCluster(var0[var6], var0[var7], var2, var3)) {
                        var4[var6] = true;
                        var5 = true;
                        break;
                     }
                  }
               }
            }
         } while (var5);

         float var13 = Float.MAX_VALUE;
         float var14 = -Float.MAX_VALUE;
         float var8 = Float.MAX_VALUE;
         float var9 = -Float.MAX_VALUE;
         int var10 = 0;

         for (int var11 = 0; var11 < var0.length; var11++) {
            if (var4[var11]) {
               VehicleObstacleScanner.HardObstacleEnvelope var12 = var0[var11];
               var13 = Math.min(var13, var12.minForward);
               var14 = Math.max(var14, var12.maxForward);
               var8 = Math.min(var8, var12.minLateral);
               var9 = Math.max(var9, var12.maxLateral);
               var10 += Math.max(1, var12.memberCount);
            }
         }

         return new VehicleObstacleScanner.HardObstacleEnvelope(var13, var14, var8, var9, var10);
      } else {
         return null;
      }
   }

   static VehicleObstacleScanner.HardObstacleEnvelope routeBlockingHardObstacleBounds(
      VehicleObstacleScanner.HardObstacleEnvelope[] var0, VehicleObstacleScanner.HardObstacleEnvelope var1, int var2, float var3
   ) {
      if (var0 != null && var0.length != 0 && var2 >= 0 && var2 < var0.length && var0[var2] != null) {
         float var4 = Float.MAX_VALUE;
         float var5 = -Float.MAX_VALUE;
         float var6 = Float.MAX_VALUE;
         float var7 = -Float.MAX_VALUE;
         int var8 = 0;

         for (VehicleObstacleScanner.HardObstacleEnvelope var12 : var0) {
            if (var12 != null
               && (
                  var1 == null
                     || !(var12.maxForward < var1.minForward)
                        && !(var12.minForward > var1.maxForward)
                        && !(var12.maxLateral < var1.minLateral)
                        && !(var12.minLateral > var1.maxLateral)
               )
               && guideOffsetBlockedBy(var12, 0.0F, var3, 0.15F)) {
               var4 = Math.min(var4, var12.minForward);
               var5 = Math.max(var5, var12.maxForward);
               var6 = Math.min(var6, var12.minLateral);
               var7 = Math.max(var7, var12.maxLateral);
               var8 += Math.max(1, var12.memberCount);
            }
         }

         return var8 == 0 ? var0[var2] : new VehicleObstacleScanner.HardObstacleEnvelope(var4, var5, var6, var7, var8);
      } else {
         return null;
      }
   }

   static boolean hardObstacleBoundsBelongToCluster(
      VehicleObstacleScanner.HardObstacleEnvelope var0, VehicleObstacleScanner.HardObstacleEnvelope var1, float var2, float var3
   ) {
      if (var0 != null && var1 != null) {
         float var4 = intervalGap(var0.minForward, var0.maxForward, var1.minForward, var1.maxForward);
         float var5 = intervalGap(var0.minLateral, var0.maxLateral, var1.minLateral, var1.maxLateral);
         return var4 <= 2.0F * (Math.max(0.5F, var2) + 0.15F) && var5 <= 2.0F * (Math.max(0.35F, var3) + 0.18F);
      } else {
         return false;
      }
   }

   static float[] hardObstacleAvoidanceOffsets(VehicleObstacleScanner.HardObstacleEnvelope var0, float var1, int var2) {
      if (var0 == null) {
         return new float[0];
      } else {
         float var3 = Math.max(0.35F, var1);
         float var4 = var0.minLateral - var3 - 0.15F;
         float var5 = var0.maxLateral + var3 + 0.15F;
         float var6 = var2 > 0 ? var5 : var4;
         float var7 = var2 > 0 ? var4 : var5;
         float var8 = var6 < 0.0F ? -1.0F : 1.0F;
         float var9 = var7 < 0.0F ? -1.0F : 1.0F;
         return new float[]{var6, var7, var6 + var8 * 0.45F, var7 + var9 * 0.45F, var6 + var8 * 0.9F, var7 + var9 * 0.9F};
      }
   }

   private static float intervalGap(float var0, float var1, float var2, float var3) {
      if (var1 < var2) {
         return var2 - var1;
      } else {
         return var3 < var0 ? var0 - var3 : 0.0F;
      }
   }

   private static VehicleObstacleScanner.ProjectedBounds projectFootprint(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.VehicleFootprint var1) {
      if (var0 != null && var1 != null) {
         float var2 = Float.MAX_VALUE;
         float var3 = -Float.MAX_VALUE;
         float var4 = Float.MAX_VALUE;
         float var5 = -Float.MAX_VALUE;

         for (int var6 = 0; var6 < var1.x.length; var6++) {
            VehicleObstacleScanner.LocalPoint var7 = var0.followRoute
               ? toRouteLocal(var0, var1.x[var6], var1.y[var6])
               : toLocal(var0, var1.x[var6], var1.y[var6]);
            if (var7 == null) {
               return null;
            }

            var2 = Math.min(var2, var7.forward);
            var3 = Math.max(var3, var7.forward);
            var4 = Math.min(var4, var7.lateral);
            var5 = Math.max(var5, var7.lateral);
         }

         return new VehicleObstacleScanner.ProjectedBounds(var2, var3, var4, var5);
      } else {
         return null;
      }
   }

   private static VehicleObstacleScanner.ProjectedBounds projectFootprintVehicleLocal(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.VehicleFootprint var1
   ) {
      if (var0 != null && var1 != null) {
         float var2 = Float.MAX_VALUE;
         float var3 = -Float.MAX_VALUE;
         float var4 = Float.MAX_VALUE;
         float var5 = -Float.MAX_VALUE;

         for (int var6 = 0; var6 < var1.x.length; var6++) {
            VehicleObstacleScanner.LocalPoint var7 = toVehicleLocal(var0, var1.x[var6], var1.y[var6]);
            var2 = Math.min(var2, var7.forward);
            var3 = Math.max(var3, var7.forward);
            var4 = Math.min(var4, var7.lateral);
            var5 = Math.max(var5, var7.lateral);
         }

         return new VehicleObstacleScanner.ProjectedBounds(var2, var3, var4, var5);
      } else {
         return null;
      }
   }

   static boolean isForwardPointHazard(float var0, float var1, float var2, float var3, float var4) {
      float var5 = Math.max(0.5F, var2);
      float var6 = Math.max(0.35F, var3);
      float var7 = Math.max(0.2F, var4);
      if (var0 <= -var5 - var7 * 0.35F) {
         return false;
      } else {
         float var8 = var6 + Math.max(0.25F, var7 * 0.55F);
         float var9 = Math.max(0.35F, var5 * 0.18F);
         return var0 > var9 || Math.abs(var1) <= var8;
      }
   }

   static boolean vehicleIsWhollyBehind(float var0, float var1) {
      return var0 <= -Math.max(0.5F, var1);
   }

   private static boolean isForwardVehicleHazard(VehicleObstacleScanner.ProjectedBounds var0, float var1, float var2) {
      if (var0 == null) {
         return false;
      } else if (var0.maxForward <= -Math.max(0.35F, var1 * 0.2F)) {
         return false;
      } else {
         float var3 = Math.max(0.45F, var2) + 0.3F;
         boolean var4 = var0.minLateral > var3 || var0.maxLateral < -var3;
         float var5 = Math.max(0.45F, var1 * 0.22F);
         return !var4 || var0.minForward > var5;
      }
   }

   private static float vehicleSpeedCap(float var0, float var1, boolean var2) {
      float var3 = var1 + (var2 ? 11.0F : 16.0F);
      if (var0 > var3) {
         return 0.0F;
      } else {
         float var4 = clamp((var0 - var1) / Math.max(var3 - var1, 0.1F), 0.0F, 1.0F);
         float var5 = var2 ? 10.0F : 13.0F;
         float var6 = var2 ? 26.0F : 34.0F;
         return var5 + (var6 - var5) * var4;
      }
   }

   private static float zombieSpeedCap(float var0, float var1, float var2) {
      float var3 = var1 + 10.0F + var2 * 0.05F;
      if (var0 > var3) {
         return 0.0F;
      } else {
         float var4 = clamp((var0 - var1) / Math.max(var3 - var1, 0.1F), 0.0F, 1.0F);
         return 10.0F + 12.0F * var4;
      }
   }

   private static VehicleObstacleScanner.Avoidance findAvoidance(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1) {
      float[] var2 = var1.kind == VehicleObstacleScanner.Kind.VEHICLE
         ? new float[]{1.0F, 1.35F, 1.7F, 2.1F, 2.6F, 3.2F, 3.9F, 4.7F, 5.6F, 6.6F}
         : (
            var1.kind == VehicleObstacleScanner.Kind.ZOMBIE
               ? new float[]{1.15F, 1.55F, 1.95F, 2.45F, 3.0F}
               : (
                  var1.kind == VehicleObstacleScanner.Kind.SOLID
                     ? new float[]{2.1F, 2.6F, 3.2F, 3.9F, 4.8F, 5.6F}
                     : new float[]{1.65F, 2.15F, 2.75F, 3.35F, 4.1F}
               )
         );
      int var3 = preferredSide(var0, var1);
      VehicleZombieField.Analysis var4 = var1.kind == VehicleObstacleScanner.Kind.ZOMBIE ? zombieField(var0, var1) : VehicleZombieField.Analysis.EMPTY;
      float[] var5;
      if (var1.kind == VehicleObstacleScanner.Kind.ZOMBIE && var4.gapOffsets.length > 0) {
         var5 = var4.gapOffsets;
      } else if (var1.kind == VehicleObstacleScanner.Kind.SOLID && var0.hardObstacleField != null) {
         var5 = hardObstacleFieldOffsets(var0.hardObstacleField, var0.geometry != null ? var0.geometry.halfWidth : 0.65F, var3);
      } else {
         var5 = signedOffsets(var2, var3);
      }

      VehicleObstacleScanner.Avoidance var6 = null;
      VehicleObstacleScanner.Avoidance var7 = null;
      float var8 = Float.MAX_VALUE;
      float var9 = Float.POSITIVE_INFINITY;
      float var10 = Float.MAX_VALUE;
      float var11 = Float.POSITIVE_INFINITY;
      boolean var12 = var1.kind == VehicleObstacleScanner.Kind.ZOMBIE && var0.followRoute && VehicleRoadPath.isTrustedRoadPoint(var0.vx, var0.vy, var0.vz);

      for (float var16 : var5) {
         int var17 = var16 < 0.0F ? -1 : 1;
         float var18 = Math.abs(var16);
         VehicleObstacleScanner.CandidatePath var19 = buildCandidatePath(var0, var1, var16);
         boolean var20 = var19 != null && validateStaticPath(var0, var19);
         if (var1.kind == VehicleObstacleScanner.Kind.SOLID && var20) {
            var0.hardStaticPassageFound = true;
         }

         boolean var21 = var20 && validateMovingPhysicalPath(var0, var19, var1);
         if (var21 && !pathBlockedByCharacters(var0, var19, var1)) {
            VehicleObstacleScanner.RoadUseAssessment var22 = assessRoadUse(var0, var19);
            boolean var23 = var12 && !var22.contained;
            if (!var23 || var4.denseBlockage && var22.rejoined) {
               float var24 = var22.offRoadRatio;
               float var25 = var23 ? zombieRoadDepartureSpeedCap(var22.centerStayedOnRoad) : 0.0F;
               VehicleBypassTrajectory var26 = var1.kind == VehicleObstacleScanner.Kind.ZOMBIE
                  ? var19.trajectory(var0.vz, var25, 4.5F)
                  : var19.trajectory(var0.vz, var25);
               if (var26 != null) {
                  float var27 = var26.speedCap(0.0F);
                  float var28 = Math.max(0.0F, var0.speedKmh - var26.minimumSpeedCap());
                  float var29 = Math.max(0.0F, var26.totalLength() - var19.totalForward);
                  float var30 = var18 * 0.48F
                     + var24 * 12.0F
                     + var28 * 0.055F
                     + var29 * 0.85F
                     + var19.totalForward * 0.015F
                     + (var17 == var0.avoidanceSideToAvoid ? 9.0F : 0.0F)
                     + (var17 == var3 ? 0.0F : 0.45F);
                  VehicleObstacleScanner.Avoidance var31 = new VehicleObstacleScanner.Avoidance(
                     var19.targetX, var19.targetY, var0.vz, var27, var17, var18, var19.totalForward, var26, var24
                  );
                  if (var23) {
                     int var32 = compareRoadUse(var24, var11);
                     if (var32 < 0 || var32 == 0 && var30 < var10) {
                        var11 = var24;
                        var10 = var30;
                        var7 = var31;
                     }
                  } else {
                     int var34 = compareRoadUse(var24, var9);
                     if (var34 <= 0 && (var34 != 0 || !(var30 >= var8))) {
                        var9 = var24;
                        var8 = var30;
                        var6 = var31;
                     }
                  }
               }
            }
         }
      }

      if (var6 != null || var1.kind != VehicleObstacleScanner.Kind.ZOMBIE) {
         return var6;
      } else if (var4.clusterSize <= 0) {
         return null;
      } else {
         VehicleObstacleScanner.Avoidance var33 = findControlledZombieContact(var0, var1, var4, var3, var12);
         return var33 != null ? var33 : var7;
      }
   }

   private static float[] hardObstacleFieldOffsets(VehicleObstacleScanner.HardObstacleField var0, float var1, int var2) {
      if (var0 != null && var0.primary != null) {
         float var3 = Math.max(0.35F, var1);
         float var4 = var0.routeBlockMinForward;
         float var5 = var0.routeBlockMaxForward;
         ArrayList<VehicleObstacleScanner.GuideInterval> var6 = new ArrayList();

         for (VehicleObstacleScanner.HardObstacleCell var8 : var0.cells) {
            if (!(var8.bounds.maxForward < var4 - 0.5F) && !(var8.bounds.minForward > var5 + 0.5F)) {
               var6.add(new VehicleObstacleScanner.GuideInterval(var8.bounds.minLateral - var3 - 0.15F, var8.bounds.maxLateral + var3 + 0.15F));
            }
         }

         if (var6.isEmpty()) {
            return hardObstacleAvoidanceOffsets(var0.primary, var3, var2);
         } else {
            var6.sort((var0x, var1x) -> Float.compare(var0x.min, var1x.min));
            ArrayList var16 = new ArrayList();

            for (VehicleObstacleScanner.GuideInterval var9 : var6) {
               if (var16.isEmpty()) {
                  var16.add(var9);
               } else {
                  VehicleObstacleScanner.GuideInterval var10 = (VehicleObstacleScanner.GuideInterval)var16.get(var16.size() - 1);
                  if (var9.min <= var10.max + 0.05F) {
                     var10.max = Math.max(var10.max, var9.max);
                  } else {
                     var16.add(var9);
                  }
               }
            }

            ArrayList<Float> var18 = new ArrayList();
            VehicleObstacleScanner.GuideInterval var19 = (VehicleObstacleScanner.GuideInterval)var16.get(0);
            VehicleObstacleScanner.GuideInterval var20 = (VehicleObstacleScanner.GuideInterval)var16.get(var16.size() - 1);
            addOffsetCandidate(var18, var19.min - 0.08F, var0.lateralLimit);
            addOffsetCandidate(var18, var20.max + 0.08F, var0.lateralLimit);

            for (int var11 = 1; var11 < var16.size(); var11++) {
               VehicleObstacleScanner.GuideInterval var12 = (VehicleObstacleScanner.GuideInterval)var16.get(var11 - 1);
               VehicleObstacleScanner.GuideInterval var13 = (VehicleObstacleScanner.GuideInterval)var16.get(var11);
               if (!(var13.min - var12.max < 0.18F)) {
                  float var14 = clamp(0.0F, var12.max + 0.08F, var13.min - 0.08F);
                  addOffsetCandidate(var18, var14, var0.lateralLimit);
                  addOffsetCandidate(var18, (var12.max + var13.min) * 0.5F, var0.lateralLimit);
               }
            }

            float[] var21 = hardObstacleAvoidanceOffsets(var0.primary, var3, var2);

            for (float var15 : var21) {
               addOffsetCandidate(var18, var15, var0.lateralLimit);
            }

            for (float var31 : new float[]{0.45F, 0.9F, 1.35F}) {
               addOffsetCandidate(var18, var19.min - var31, var0.lateralLimit);
               addOffsetCandidate(var18, var20.max + var31, var0.lateralLimit);
            }

            var18.sort((var1x, var2x) -> {
               int var3x = var1x < 0.0F ? -1 : 1;
               int var4x = var2x < 0.0F ? -1 : 1;
               if (var3x != var4x && var2 != 0) {
                  if (var3x == var2) {
                     return -1;
                  }

                  if (var4x == var2) {
                     return 1;
                  }
               }

               return Float.compare(Math.abs(var1x), Math.abs(var2x));
            });
            int var24 = Math.min(24, var18.size());
            float[] var27 = new float[var24];

            for (int var30 = 0; var30 < var24; var30++) {
               var27[var30] = (Float)var18.get(var30);
            }

            return var27;
         }
      } else {
         return new float[0];
      }
   }

   private static void addOffsetCandidate(List<Float> var0, float var1, float var2) {
      if (Float.isFinite(var1) && !(Math.abs(var1) > var2 + 0.01F)) {
         for (float var4 : var0) {
            if (Math.abs(var4 - var1) < 0.07F) {
               return;
            }
         }

         var0.add(var1);
      }
   }

   private static boolean guideOffsetBlockedBy(VehicleObstacleScanner.HardObstacleEnvelope var0, float var1, float var2, float var3) {
      if (var0 == null) {
         return false;
      } else {
         float var4 = Math.max(0.35F, var2);
         float var5 = var1 - var4;
         float var6 = var1 + var4;
         return var6 >= var0.minLateral - var3 && var5 <= var0.maxLateral + var3;
      }
   }

   private static float[] signedOffsets(float[] var0, int var1) {
      if (var0 != null && var0.length != 0) {
         int var2 = var1 == 0 ? -1 : var1;
         float[] var3 = new float[var0.length * 2];
         int var4 = 0;

         for (float var8 : var0) {
            var3[var4++] = Math.abs(var8) * var2;
            var3[var4++] = -Math.abs(var8) * var2;
         }

         return var3;
      } else {
         return new float[0];
      }
   }

   private static VehicleZombieField.Analysis zombieField(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1) {
      VehicleObstacleScanner.LocalPoint var2 = var0.followRoute
         ? toRouteLocal(var0, var1.blockerX, var1.blockerY)
         : toLocal(var0, var1.blockerX, var1.blockerY);
      if (var2 == null) {
         return VehicleZombieField.Analysis.EMPTY;
      } else {
         float var3 = var0.geometry != null ? var0.geometry.sweptHalfWidth : 1.05F;
         return VehicleZombieField.analyze(var0.zombies, var2.forward, var2.lateral, var3);
      }
   }

   private static VehicleObstacleScanner.Avoidance findControlledZombieContact(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1, VehicleZombieField.Analysis var2, int var3, boolean var4
   ) {
      VehicleObstacleScanner.Avoidance var5 = null;
      float var6 = Float.MAX_VALUE;
      float var7 = Float.POSITIVE_INFINITY;

      for (int var8 = -1; var8 < var2.gapOffsets.length; var8++) {
         float var9 = var8 < 0 ? 0.0F : var2.gapOffsets[var8];
         int var10 = var9 == 0.0F ? var3 : (var9 < 0.0F ? -1 : 1);
         float var11 = Math.abs(var9);
         VehicleObstacleScanner.CandidatePath var12 = buildCandidatePath(var0, var1, var9);
         if (var12 != null && validatePhysicalPath(var0, var12, var1)) {
            VehicleObstacleScanner.CharacterPathAssessment var13 = assessCharacters(var0, var12, var1);
            if (!var13.humanBlocked && var13.zombieImpacts > 0) {
               VehicleObstacleScanner.RoadUseAssessment var14 = assessRoadUse(var0, var12);
               if (!var4 || var14.contained) {
                  float var15 = var14.offRoadRatio;
                  float var16 = var13.zombieImpacts * 100.0F
                     + var11 * 0.65F
                     + var15 * 10.0F
                     + (var10 == var0.avoidanceSideToAvoid ? 9.0F : 0.0F)
                     + (var10 == var3 ? 0.0F : 0.45F);
                  int var17 = compareRoadUse(var15, var7);
                  if (var17 <= 0 && (var17 != 0 || !(var16 >= var6))) {
                     var7 = var15;
                     var6 = var16;
                     float var18 = VehicleZombieField.controlledContactSpeedCap(var2.clusterSize, var13.zombieImpacts);
                     VehicleBypassTrajectory var19 = var12.trajectory(var0.vz, var18, 4.5F);
                     if (var19 != null) {
                        var5 = new VehicleObstacleScanner.Avoidance(
                           var12.targetX,
                           var12.targetY,
                           var0.vz,
                           var18,
                           var10,
                           var11,
                           var12.totalForward,
                           var19,
                           var15,
                           true,
                           var2.clusterSize,
                           var13.zombieImpacts
                        );
                     }
                  }
               }
            }
         }
      }

      return var5;
   }

   static float plannedAvoidanceSpeedCap(VehicleObstacleScanner.Kind var0, float var1, float var2, float var3, float var4) {
      float var5 = Math.max(0.0F, var1);
      float var6 = Math.max(1.0F, var3);
      float var7 = Math.abs(var4);
      if (!(var5 < 4.0F) && !(var7 < 0.05F)) {
         float var8 = 4.0F * var7 / Math.max(var6 * var6, 1.0F);
         float var9 = var0 == VehicleObstacleScanner.Kind.VEHICLE ? 2.4F : (var0 == VehicleObstacleScanner.Kind.CHARACTER ? 2.0F : 3.6F);
         float var10 = var8 > 1.0E-4F ? (float)Math.sqrt(var9 / var8) * 3.6F : Float.MAX_VALUE;
         if (Float.isFinite(var10) && !(var10 >= var5 - 1.5F)) {
            float var12 = var0 == VehicleObstacleScanner.Kind.ZOMBIE ? 16.0F : (var0 == VehicleObstacleScanner.Kind.CHARACTER ? 10.0F : 12.0F);
            return clamp(var10, var12, var5);
         } else {
            return 0.0F;
         }
      } else {
         return 0.0F;
      }
   }

   private static int preferredSide(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1) {
      VehicleObstacleScanner.LocalPoint var2 = var0.followRoute
         ? toRouteLocal(var0, var1.blockerX, var1.blockerY)
         : toLocal(var0, var1.blockerX, var1.blockerY);
      if (var2 == null) {
         var2 = toLocal(var0, var1.blockerX, var1.blockerY);
      }

      if (Math.abs(var2.lateral) > 0.25F) {
         return var2.lateral > 0.0F ? -1 : 1;
      } else {
         boolean var3 = sideLooksRoadSafe(var0, 1);
         boolean var4 = sideLooksRoadSafe(var0, -1);
         if (var3 && !var4) {
            return 1;
         } else {
            return var4 && !var3 ? -1 : -1;
         }
      }
   }

   private static boolean sideLooksRoadSafe(VehicleObstacleScanner.ScanContext var0, int var1) {
      for (float var2 = 3.0F; var2 <= 9.0F; var2 += 2.0F) {
         VehicleObstacleScanner.RoutePose var3 = var0.followRoute ? routePoseAt(var0.route, var0.routeProgress + var2) : null;
         float var4 = var3 != null ? var3.x - var3.tangentY * 2.0F * var1 : var0.vx + var0.fx * var2 + var0.rx * 2.0F * var1;
         float var5 = var3 != null ? var3.y + var3.tangentX * 2.0F * var1 : var0.vy + var0.fy * var2 + var0.ry * 2.0F * var1;
         if (!VehicleRoadPath.isTrustedRoadPoint(var4, var5, var0.vz)) {
            return false;
         }
      }

      return true;
   }

   private static boolean validateAvoidancePath(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, VehicleObstacleScanner.Result var2
   ) {
      return validatePhysicalPath(var0, var1, var2) && !pathBlockedByCharacters(var0, var1, var2);
   }

   private static boolean validatePhysicalPath(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, VehicleObstacleScanner.Result var2
   ) {
      return validateStaticPath(var0, var1) && validateMovingPhysicalPath(var0, var1, var2);
   }

   private static boolean validateStaticPath(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1) {
      if (var1 != null && var1.points.size() >= 2) {
         float var2 = var0.geometry != null ? Math.max(0.45F, var0.geometry.halfWidth) : 0.65F;
         float var3 = var0.geometry != null ? Math.max(1.0F, var0.geometry.halfLength) : 1.6F;
         VehicleObstacleScanner.StaticSweepState var4 = captureInitialStaticOverlap(var0, var3 + 0.15F, var2 + 0.15F);
         float var5 = 0.0F;

         for (int var6 = 1; var6 < var1.points.size(); var6++) {
            VehicleObstacleScanner.PathPoint var7 = var1.points.get(var6 - 1);
            VehicleObstacleScanner.PathPoint var8 = var1.points.get(var6);
            VehicleObstacleScanner.RoutePose var9 = pathPoseAt(var0, var1, var6 - 1);
            VehicleObstacleScanner.RoutePose var10 = pathPoseAt(var0, var1, var6);
            if (!footprintSweepSafe(
               var0, var7.x, var7.y, var9.tangentX, var9.tangentY, var8.x, var8.y, var10.tangentX, var10.tangentY, var3 + 0.15F, var2 + 0.15F, var4, var5
            )) {
               return false;
            }

            var5 += distance(var7.x, var7.y, var8.x, var8.y);
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean validateMovingPhysicalPath(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, VehicleObstacleScanner.Result var2
   ) {
      collectMovingObjectsAlongPath(var0, var1);
      return !pathBlockedByVehicles(var0, var1, var2);
   }

   private static VehicleObstacleScanner.CandidatePath buildCandidatePath(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.Result var1, float var2
   ) {
      if (var0 != null && var1 != null) {
         float var3 = var0.geometry != null ? Math.max(1.0F, var0.geometry.halfLength) : 1.6F;
         float var4 = Math.max(0.5F, var1.blockerRadius);
         float var5 = var1.distance;
         if (var1.kind == VehicleObstacleScanner.Kind.VEHICLE) {
            var5 += var3 + var4;
         }

         float var6;
         float var7;
         if (var1.kind == VehicleObstacleScanner.Kind.SOLID && var0.hardObstacleField != null && var0.hardObstacleField.primary != null) {
            var6 = Math.max(3.0F, var0.hardObstacleField.routeBlockMinForward - var3 - 1.0F);
            var7 = Math.max(var6 + 3.0F, var0.hardObstacleField.routeBlockMaxForward + var3 + 1.0F);
         } else {
            var6 = Math.max(3.0F, var5 - var4 - var3 - 1.0F);
            var7 = Math.max(var6 + 3.0F, var5 + var4 + var3 + 1.0F);
         }

         VehicleObstacleScanner.RoutePose var8 = var0.followRoute ? routePoseAt(var0.route, var0.routeProgress) : null;
         float var9 = VehicleDrivingLine.guideX(var0.vx, var0.vehicleFx, var0.vehicleFy, var0.geometry);
         float var10 = VehicleDrivingLine.guideY(var0.vy, var0.vehicleFx, var0.vehicleFy, var0.geometry);
         float var11 = var8 != null ? var8.tangentX : var0.fx;
         float var12 = var8 != null ? var8.tangentY : var0.fy;
         float var13 = -var12;
         float var15 = var8 != null ? var9 - var8.x : 0.0F;
         float var16 = var8 != null ? var10 - var8.y : 0.0F;
         float var17 = var15 * var13 + var16 * var11;
         float var18 = var15 * var11 + var16 * var12;
         float var19 = var0.vehicleFx * var11 + var0.vehicleFy * var12;
         float var20 = var19 > 0.25F ? (var0.vehicleFx * var13 + var0.vehicleFy * var11) / var19 : 0.0F;
         var20 = clamp(var20, -0.42F, 0.42F);
         float var21 = var2;
         if (var17 * var2 > 0.0F && Math.abs(var17) > Math.abs(var2)) {
            var21 = var17;
         }

         float var22 = avoidanceRejoinDistance(var0.speedKmh, Math.abs(var21));
         float var23 = Math.max(5.0F, var7 + var22);
         int var24 = Math.max(8, (int)Math.ceil(var23 / 0.72F));
         ArrayList var25 = new ArrayList(var24 + 1);
         ArrayList var26 = new ArrayList(var24 + 1);
         var25.add(new VehicleObstacleScanner.PathPoint(var0.vx, var0.vy));
         var26.add(new VehicleObstacleScanner.PathPoint(var9, var10));
         float var27 = var9;
         float var28 = var10;
         int var29 = 1;
         int var30 = 2;

         for (int var31 = 1; var31 <= var24; var31++) {
            float var32 = var23 * var31 / var24;
            float var33 = clamp(var32 / Math.max(var6, 0.1F), 0.0F, 1.0F);
            float var34 = smootherStep(var33);
            float var35;
            if (var32 <= var6) {
               var35 = quinticLateral(var17, var20, var21, 0.0F, var33, var6);
            } else if (var32 <= var7) {
               var35 = var21;
            } else {
               float var36 = clamp((var32 - var7) / Math.max(var22, 0.1F), 0.0F, 1.0F);
               var35 = quinticLateral(var21, 0.0F, 0.0F, 0.0F, var36, var22);
            }

            VehicleObstacleScanner.RoutePose var51 = var0.followRoute ? routePoseAt(var0.route, var0.routeProgress + var32) : null;
            float var37 = var51 != null ? var51.x : var9 + var0.fx * var32;
            float var38 = var51 != null ? var51.y : var10 + var0.fy * var32;
            float var39 = var51 != null ? var51.tangentX : var0.fx;
            float var40 = var51 != null ? var51.tangentY : var0.fy;
            float var41 = var37 + var39 * var18 * (1.0F - var34) - var40 * var35;
            float var42 = var38 + var40 * var18 * (1.0F - var34) + var39 * var35;
            var26.add(new VehicleObstacleScanner.PathPoint(var41, var42));
            var27 = var41;
            var28 = var42;
            if (var32 <= var6 + 0.36F) {
               var29 = var31;
            }

            if (var32 <= var7 + 0.36F) {
               var30 = var31;
            }
         }

         for (int var44 = 1; var44 < var26.size(); var44++) {
            VehicleObstacleScanner.PathPoint var45 = (VehicleObstacleScanner.PathPoint)var26.get(Math.max(0, var44 - 1));
            VehicleObstacleScanner.PathPoint var46 = (VehicleObstacleScanner.PathPoint)var26.get(Math.min(var26.size() - 1, var44 + 1));
            float var47 = var46.x - var45.x;
            float var49 = var46.y - var45.y;
            float var52 = (float)Math.sqrt(var47 * var47 + var49 * var49);
            if (var52 < 0.001F) {
               var47 = var0.fx;
               var49 = var0.fy;
            } else {
               var47 /= var52;
               var49 /= var52;
            }

            VehicleObstacleScanner.PathPoint var53 = (VehicleObstacleScanner.PathPoint)var26.get(var44);
            var25.add(
               new VehicleObstacleScanner.PathPoint(
                  VehicleDrivingLine.bodyCenterX(var53.x, var47, var49, var0.geometry), VehicleDrivingLine.bodyCenterY(var53.y, var47, var49, var0.geometry)
               )
            );
         }

         return new VehicleObstacleScanner.CandidatePath(var25, var26, var27, var28, var23, var29, var30);
      } else {
         return null;
      }
   }

   static float avoidanceRejoinDistance(float var0, float var1) {
      float var2 = clamp(Math.max(0.0F, var0), 0.0F, 80.0F);
      float var3 = Math.max(0.0F, Math.abs(var1));
      return clamp(8.0F + var3 * 2.2F + var2 * 0.06F, 11.0F, 24.0F);
   }

   static float quinticLateral(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = clamp(var4, 0.0F, 1.0F);
      float var7 = Math.max(0.1F, var5);
      float var9 = var1 * var7;
      float var10 = var2 - var0 - var9;
      float var11 = var3 * var7;
      float var12 = 10.0F * var10 + 4.0F * var9 - 4.0F * var11;
      float var13 = -15.0F * var10 - 7.0F * var9 + 7.0F * var11;
      float var14 = 6.0F * var10 + 3.0F * var9 - 3.0F * var11;
      float var15 = var6 * var6;
      float var16 = var15 * var6;
      return var0 + var9 * var6 + var12 * var16 + var13 * var16 * var6 + var14 * var16 * var15;
   }

   private static VehicleObstacleScanner.RoutePose pathPoseAt(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, int var2) {
      if (var2 <= 0) {
         VehicleObstacleScanner.PathPoint var10 = var1.points.get(0);
         return new VehicleObstacleScanner.RoutePose(var10.x, var10.y, var0.vehicleFx, var0.vehicleFy);
      } else {
         int var3 = Math.max(0, var2 - 1);
         int var4 = Math.min(var1.points.size() - 1, var2 + 1);
         VehicleObstacleScanner.PathPoint var5 = var1.points.get(var3);
         VehicleObstacleScanner.PathPoint var6 = var1.points.get(var4);
         float var7 = var6.x - var5.x;
         float var8 = var6.y - var5.y;
         float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
         return var9 < 0.001F
            ? new VehicleObstacleScanner.RoutePose(var1.points.get(var2).x, var1.points.get(var2).y, var0.vehicleFx, var0.vehicleFy)
            : new VehicleObstacleScanner.RoutePose(var1.points.get(var2).x, var1.points.get(var2).y, var7 / var9, var8 / var9);
      }
   }

   private static boolean footprintSweepSafe(
      VehicleObstacleScanner.ScanContext var0,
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
      VehicleObstacleScanner.StaticSweepState var11,
      float var12
   ) {
      int var13 = bodySweepSteps(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10);
      float var14 = (float)Math.atan2(var4, var3);
      float var15 = shortestAngleDelta(var14, (float)Math.atan2(var8, var7));
      float var16 = distance(var1, var2, var5, var6);
      int var17 = (int)Math.floor(var0.vz);

      for (int var18 = 0; var18 <= var13; var18++) {
         float var19 = (float)var18 / var13;
         float var20 = var1 + (var5 - var1) * var19;
         float var21 = var2 + (var6 - var2) * var19;
         float var22 = var14 + var15 * var19;
         float var23 = (float)Math.cos(var22);
         float var24 = (float)Math.sin(var22);
         float var25 = var12 + var16 * var19;
         var11.beginPose();
         float var26 = -var24;
         float var28 = Math.abs(var23) * var9 + Math.abs(var26) * var10;
         float var29 = Math.abs(var24) * var9 + Math.abs(var23) * var10;
         int var30 = (int)Math.floor(var20 - var28 - 0.04F);
         int var31 = (int)Math.floor(var20 + var28 + 0.04F);
         int var32 = (int)Math.floor(var21 - var29 - 0.04F);
         int var33 = (int)Math.floor(var21 + var29 + 0.04F);

         for (int var34 = var32; var34 <= var33; var34++) {
            for (int var35 = var30; var35 <= var31; var35++) {
               if (orientedRectangleOverlapsBounds(
                     var20, var21, var23, var24, var9, var10, var35 - 0.04F, var34 - 0.04F, var35 + 1.0F + 0.04F, var34 + 1.0F + 0.04F
                  )
                  && !avoidancePoseClearOfTile(var0, var35, var34, var17, var20, var21, var23, var24, var9, var10, var11, var25)) {
                  return false;
               }
            }
         }

         var11.endPose();
      }

      return true;
   }

   private static VehicleObstacleScanner.StaticSweepState captureInitialStaticOverlap(VehicleObstacleScanner.ScanContext var0, float var1, float var2) {
      VehicleObstacleScanner.StaticSweepState var3 = new VehicleObstacleScanner.StaticSweepState(Math.max(1.2F, Math.min(3.0F, var1 + 0.35F)));
      float var4 = var0.vehicleFx;
      float var5 = var0.vehicleFy;
      float var6 = -var5;
      float var8 = Math.abs(var4) * var1 + Math.abs(var6) * var2;
      float var9 = Math.abs(var5) * var1 + Math.abs(var4) * var2;
      int var10 = (int)Math.floor(var0.vz);
      int var11 = (int)Math.floor(var0.vx - var8 - 0.04F);
      int var12 = (int)Math.floor(var0.vx + var8 + 0.04F);
      int var13 = (int)Math.floor(var0.vy - var9 - 0.04F);
      int var14 = (int)Math.floor(var0.vy + var9 + 0.04F);

      for (int var15 = var13; var15 <= var14; var15++) {
         for (int var16 = var11; var16 <= var12; var16++) {
            int var17 = avoidanceTileShape(var0, var16, var15, var10);
            captureInitialPrimitive(var3, var16, var15, 1, (var17 & 1) != 0, var0.vx, var0.vy, var4, var5, var1, var2, var16, var15, var16 + 1.0F, var15 + 1.0F);
            captureInitialPrimitive(
               var3, var16, var15, 2, (var17 & 2) != 0, var0.vx, var0.vy, var4, var5, var1, var2, var16, var15 - 0.04F, var16 + 1.0F, var15 + 0.04F
            );
            captureInitialPrimitive(
               var3, var16, var15, 4, (var17 & 4) != 0, var0.vx, var0.vy, var4, var5, var1, var2, var16 - 0.04F, var15, var16 + 0.04F, var15 + 1.0F
            );
         }
      }

      return var3;
   }

   private static void captureInitialPrimitive(
      VehicleObstacleScanner.StaticSweepState var0,
      int var1,
      int var2,
      int var3,
      boolean var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10,
      float var11,
      float var12,
      float var13,
      float var14
   ) {
      if (var4) {
         float var15 = orientedRectanglePenetrationBounds(var5, var6, var7, var8, var9, var10, var11, var12, var13, var14);
         if (!(var15 < 0.0F)) {
            var0.capture(new VehicleObstacleScanner.HardPrimitiveId(var1, var2, var3), var15);
         }
      }
   }

   static boolean sweptBodyOverlapsTile(
      float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, int var10, int var11
   ) {
      int var12 = bodySweepSteps(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9);
      float var13 = (float)Math.atan2(var3, var2);
      float var14 = shortestAngleDelta(var13, (float)Math.atan2(var7, var6));

      for (int var15 = 0; var15 <= var12; var15++) {
         float var16 = (float)var15 / var12;
         float var17 = var13 + var14 * var16;
         if (turnaroundRectangleOverlapsTile(
            var0 + (var4 - var0) * var16, var1 + (var5 - var1) * var16, (float)Math.cos(var17), (float)Math.sin(var17), var8, var9, var10, var11
         )) {
            return true;
         }
      }

      return false;
   }

   private static int bodySweepSteps(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9) {
      float var10 = distance(var0, var1, var4, var5);
      float var11 = (float)Math.atan2(var3, var2);
      float var12 = Math.abs(shortestAngleDelta(var11, (float)Math.atan2(var7, var6)));
      float var13 = (float)Math.sqrt(var8 * var8 + var9 * var9);
      return Math.max(1, (int)Math.ceil((var10 + var12 * var13) / 0.28F));
   }

   private static float shortestAngleDelta(float var0, float var1) {
      float var2 = var1 - var0;

      while (var2 > Math.PI) {
         var2 -= (float) (Math.PI * 2);
      }

      while (var2 < -Math.PI) {
         var2 += (float) (Math.PI * 2);
      }

      return var2;
   }

   private static boolean avoidancePoseClearOfTile(
      VehicleObstacleScanner.ScanContext var0,
      int var1,
      int var2,
      int var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      VehicleObstacleScanner.StaticSweepState var10,
      float var11
   ) {
      int var12 = avoidanceTileShape(var0, var1, var2, var3);
      if ((var12 & 8) != 0) {
         var0.hardSweepIncomplete = true;
         return false;
      } else if ((var12 & 1) != 0
         && !staticPrimitiveClear(
            var10, new VehicleObstacleScanner.HardPrimitiveId(var1, var2, 1), var4, var5, var6, var7, var8, var9, var1, var2, var1 + 1.0F, var2 + 1.0F, var11
         )) {
         return false;
      } else {
         return (var12 & 2) != 0
               && !staticPrimitiveClear(
                  var10,
                  new VehicleObstacleScanner.HardPrimitiveId(var1, var2, 2),
                  var4,
                  var5,
                  var6,
                  var7,
                  var8,
                  var9,
                  var1,
                  var2 - 0.04F,
                  var1 + 1.0F,
                  var2 + 0.04F,
                  var11
               )
            ? false
            : (var12 & 4) == 0
               || staticPrimitiveClear(
                  var10,
                  new VehicleObstacleScanner.HardPrimitiveId(var1, var2, 4),
                  var4,
                  var5,
                  var6,
                  var7,
                  var8,
                  var9,
                  var1 - 0.04F,
                  var2,
                  var1 + 0.04F,
                  var2 + 1.0F,
                  var11
               );
      }
   }

   private static int avoidanceTileShape(VehicleObstacleScanner.ScanContext var0, int var1, int var2, int var3) {
      long var4 = squareKey(var1, var2);
      Integer var6 = var0.avoidanceTileShapes.get(var4);
      if (var6 != null) {
         return var6;
      } else {
         int var7 = hardSquareShape(getSquare(var0.cell, var1, var2, var3));
         var0.avoidanceTileShapes.put(var4, var7);
         return var7;
      }
   }

   private static boolean staticPrimitiveClear(
      VehicleObstacleScanner.StaticSweepState var0,
      VehicleObstacleScanner.HardPrimitiveId var1,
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
      float var12
   ) {
      float var13 = orientedRectanglePenetrationBounds(var2, var3, var4, var5, var6, var7, var8, var9, var10, var11);
      return var13 < 0.0F || var0.permits(var1, var13, var12);
   }

   private static VehicleObstacleScanner.RoadUseAssessment assessRoadUse(VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1) {
      if (var1 != null && !var1.points.isEmpty()) {
         int var2 = 0;
         int var3 = 0;
         int var4 = 5;
         int var5 = 0;
         boolean var6 = true;
         float var7 = var0.geometry != null ? Math.max(0.65F, var0.geometry.sweptHalfWidth) : 1.05F;
         float[] var8 = new float[]{-var7, -var7 * 0.5F, 0.0F, var7 * 0.5F, var7};

         for (int var9 = 0; var9 < var1.points.size(); var9++) {
            VehicleObstacleScanner.PathPoint var10 = var1.points.get(Math.max(0, var9 - 1));
            VehicleObstacleScanner.PathPoint var11 = var1.points.get(Math.min(var1.points.size() - 1, var9 + 1));
            float var12 = var11.x - var10.x;
            float var13 = var11.y - var10.y;
            float var14 = (float)Math.sqrt(var12 * var12 + var13 * var13);
            if (var14 < 0.001F) {
               var12 = var0.vehicleFx;
               var13 = var0.vehicleFy;
            } else {
               var12 /= var14;
               var13 /= var14;
            }

            float var15 = -var13;
            float var16 = var12;
            VehicleObstacleScanner.PathPoint var17 = var1.points.get(var9);
            int var18 = 0;
            boolean var19 = false;

            for (float var23 : var8) {
               var3++;
               boolean var24 = VehicleRoadPath.isTrustedRoadPoint(var17.x + var15 * var23, var17.y + var16 * var23, var0.vz);
               if (var24) {
                  var18++;
               } else {
                  var2++;
               }

               if (var23 == 0.0F) {
                  var19 = var24;
                  if (!var24) {
                     var6 = false;
                  }
               }
            }

            var4 = Math.min(var4, var18);
            if (roadPathContained(var19, var18)) {
               var5++;
            } else {
               var5 = 0;
            }
         }

         float var25 = var3 > 0 ? (float)var2 / var3 : 1.0F;
         boolean var26 = roadPathContained(var6, var4);
         boolean var27 = var5 >= Math.min(3, var1.points.size());
         return new VehicleObstacleScanner.RoadUseAssessment(var25, var26, var6, var27);
      } else {
         return new VehicleObstacleScanner.RoadUseAssessment(1.0F, false, false, false);
      }
   }

   static boolean roadPathContained(boolean var0, int var1) {
      return var0 && var1 >= 3;
   }

   static float zombieRoadDepartureSpeedCap(boolean var0) {
      return var0 ? 28.0F : 18.0F;
   }

   static int roadPreferenceTier(float var0) {
      float var1 = clamp(var0, 0.0F, 1.0F);
      if (var1 <= 0.03F) {
         return 0;
      } else {
         return var1 <= 0.25F ? 1 : 2;
      }
   }

   static int compareRoadUse(float var0, float var1) {
      if (!Float.isFinite(var1)) {
         return -1;
      } else {
         int var2 = roadPreferenceTier(var0);
         int var3 = roadPreferenceTier(var1);
         if (var2 != var3) {
            return var2 < var3 ? -1 : 1;
         } else {
            int var4 = (int)Math.floor(clamp(var0, 0.0F, 1.0F) / 0.03F + 1.0E-4F);
            int var5 = (int)Math.floor(clamp(var1, 0.0F, 1.0F) / 0.03F + 1.0E-4F);
            return Integer.compare(var4, var5);
         }
      }
   }

   private static boolean pathBlockedByCharacters(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, VehicleObstacleScanner.Result var2
   ) {
      VehicleObstacleScanner.CharacterPathAssessment var3 = assessCharacters(var0, var1, var2);
      return var3.humanBlocked || var3.zombieImpacts > 0;
   }

   private static VehicleObstacleScanner.CharacterPathAssessment assessCharacters(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, VehicleObstacleScanner.Result var2
   ) {
      Set var3 = var0.movingObjects;
      float var4 = (var0.geometry != null ? var0.geometry.sweptHalfWidth : 1.05F) + 0.9F;
      int var5 = 0;
      boolean var6 = false;
      boolean var7 = false;
      boolean var8 = (var2.kind == VehicleObstacleScanner.Kind.ZOMBIE || var2.kind == VehicleObstacleScanner.Kind.CHARACTER)
         && pointNearPath(var1, var2.blockerX, var2.blockerY, var4);
      if (var3 != null && !var3.isEmpty()) {
         try {
            Iterator var9 = var3.iterator();

            label106:
            while (true) {
               IsoGameCharacter var11;
               while (true) {
                  if (!var9.hasNext()) {
                     break label106;
                  }

                  IsoMovingObject var10 = (IsoMovingObject)var9.next();
                  if (var10 instanceof IsoGameCharacter) {
                     var11 = (IsoGameCharacter)var10;
                     if (var11 != var0.driver && !var11.isDead()) {
                        try {
                           if (var11.getVehicle() != null) {
                              continue;
                           }
                        } catch (Throwable var15) {
                        }
                        break;
                     }
                  }
               }

               if (avoidsCharacter(VehicleAccess.isTracked(var0.vehicle), var11 instanceof IsoZombie)) {
                  if (var11 instanceof IsoZombie) {
                     VehicleObstacleScanner.LocalPoint var12 = toVehicleLocal(var0, var11.getX(), var11.getY());
                     float var13 = var0.geometry != null ? var0.geometry.halfLength : 1.45F;
                     float var14 = var0.geometry != null ? var0.geometry.halfWidth : 0.55F;
                     if (zombieContactReleased((IsoZombie)var11, var0.speedKmh, var12, var13, var14)) {
                        if (var2.kind == VehicleObstacleScanner.Kind.ZOMBIE && distanceSq(var11.getX(), var11.getY(), var2.blockerX, var2.blockerY) <= 5.0625F) {
                           var7 = true;
                        }
                        continue;
                     }
                  }

                  if (pointNearPath(var1, var11.getX(), var11.getY(), var4)) {
                     if (var11 instanceof IsoZombie) {
                        var5++;
                     } else {
                        var6 = true;
                     }
                  }
               }
            }
         } catch (Throwable var16) {
         }

         if (var8) {
            if (var2.kind == VehicleObstacleScanner.Kind.ZOMBIE && predictedZombieNeedsImpact(var5, var7)) {
               var5 = 1;
            } else if (var2.kind == VehicleObstacleScanner.Kind.CHARACTER && !var6) {
               var6 = true;
            }
         }

         return new VehicleObstacleScanner.CharacterPathAssessment(var5, var6);
      } else {
         if (var8) {
            if (var2.kind == VehicleObstacleScanner.Kind.ZOMBIE) {
               var5++;
            } else {
               var6 = true;
            }
         }

         return new VehicleObstacleScanner.CharacterPathAssessment(var5, var6);
      }
   }

   private static boolean pathBlockedByVehicles(
      VehicleObstacleScanner.ScanContext var0, VehicleObstacleScanner.CandidatePath var1, VehicleObstacleScanner.Result var2
   ) {
      List<BaseVehicle> var3 = var0.nearbyVehicles;
      if (var3 != null && !var3.isEmpty()) {
         try {
            float var4 = var0.geometry != null ? Math.max(0.45F, var0.geometry.halfWidth) : 0.65F;
            float var5 = var0.geometry != null ? Math.max(1.0F, var0.geometry.halfLength) : 1.6F;

            for (BaseVehicle var7 : var3) {
               if (var7 != null && var7 != var0.vehicle && var7 != var0.ignoredVehicle) {
                  VehicleObstacleScanner.VehicleFootprint var8 = VehicleObstacleScanner.VehicleFootprint.from(
                     var7, new VehicleObstacleScanner.PredictedPoint(var7.getX(), var7.getY())
                  );

                  for (int var9 = 1; var9 < var1.points.size(); var9++) {
                     VehicleObstacleScanner.PathPoint var10 = var1.points.get(var9 - 1);
                     VehicleObstacleScanner.PathPoint var11 = var1.points.get(var9);
                     VehicleObstacleScanner.RoutePose var12 = pathPoseAt(var0, var1, var9 - 1);
                     VehicleObstacleScanner.RoutePose var13 = pathPoseAt(var0, var1, var9);
                     if (vehicleFootprintBlocksSweep(
                        var8, var10.x, var10.y, var12.tangentX, var12.tangentY, var11.x, var11.y, var13.tangentX, var13.tangentY, var5, var4
                     )) {
                        return true;
                     }
                  }
               }
            }
         } catch (Throwable var14) {
         }

         return false;
      } else {
         return false;
      }
   }

   static boolean vehicleFootprintBlocksSweep(
      VehicleObstacleScanner.VehicleFootprint var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10
   ) {
      if (var0 == null) {
         return true;
      } else {
         int var11 = bodySweepSteps(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10);
         float var12 = (float)Math.atan2(var4, var3);
         float var13 = shortestAngleDelta(var12, (float)Math.atan2(var8, var7));

         for (int var14 = 0; var14 <= var11; var14++) {
            float var15 = (float)var14 / var11;
            float var16 = var1 + (var5 - var1) * var15;
            float var17 = var2 + (var6 - var2) * var15;
            float var18 = var12 + var13 * var15;
            float var19 = (float)Math.cos(var18);
            float var20 = (float)Math.sin(var18);
            float var21 = -var20;
            float[] var23 = new float[]{
               var16 + var19 * var9 + var21 * var10,
               var16 + var19 * var9 - var21 * var10,
               var16 - var19 * var9 - var21 * var10,
               var16 - var19 * var9 + var21 * var10
            };
            float[] var24 = new float[]{
               var17 + var20 * var9 + var19 * var10,
               var17 + var20 * var9 - var19 * var10,
               var17 - var20 * var9 - var19 * var10,
               var17 - var20 * var9 + var19 * var10
            };
            if (turnaroundPolygonsOverlap(var23, var24, var0.x, var0.y, 0.18F)) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean pointNearPath(VehicleObstacleScanner.CandidatePath var0, float var1, float var2, float var3) {
      if (var0 != null && var0.points.size() >= 2) {
         for (int var4 = 1; var4 < var0.points.size(); var4++) {
            VehicleObstacleScanner.PathPoint var5 = var0.points.get(var4 - 1);
            VehicleObstacleScanner.PathPoint var6 = var0.points.get(var4);
            if (distancePointToSegment(var5.x, var5.y, var6.x, var6.y, var1, var2) <= var3) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean vehicleBlocksSegment(BaseVehicle var0, float var1, float var2, float var3, float var4, float var5) {
      try {
         VehiclePoly var6 = var0.getPoly();
         if (var6 != null) {
            if (segmentIntersectsPoly(var1, var2, var3, var4, var6)) {
               return true;
            }

            return distanceSegmentToPoly(var1, var2, var3, var4, var6) <= var5;
         }
      } catch (Throwable var7) {
      }

      float var8 = estimateVehicleBlockerRadius(var0) + var5;
      return pointNearSegment(var1, var2, var3, var4, var0.getX(), var0.getY(), var8);
   }

   private static float estimateVehicleBlockerRadius(BaseVehicle var0) {
      float var1 = 1.25F;

      try {
         if (var0 != null && var0.getPoly() != null) {
            VehiclePoly var2 = var0.getPoly();
            float var3 = (var2.x1 + var2.x2 + var2.x3 + var2.x4) * 0.25F;
            float var4 = (var2.y1 + var2.y2 + var2.y3 + var2.y4) * 0.25F;
            var1 = Math.max(
                  Math.max(distance(var3, var4, var2.x1, var2.y1), distance(var3, var4, var2.x2, var2.y2)),
                  Math.max(distance(var3, var4, var2.x3, var2.y3), distance(var3, var4, var2.x4, var2.y4))
               )
               + 0.18F;
            var1 = clamp(var1, 0.7F, 4.85F);
         }

         if (var0 != null && var0.isBurnt()) {
            var1 = Math.min(var1 + 0.35F, 5.1F);
         }
      } catch (Throwable var5) {
      }

      return var1;
   }

   private static boolean segmentIntersectsPoly(float var0, float var1, float var2, float var3, VehiclePoly var4) {
      return !var4.containsPoint(var0, var1) && !var4.containsPoint(var2, var3)
         ? segmentsIntersect(var0, var1, var2, var3, var4.x1, var4.y1, var4.x2, var4.y2)
            || segmentsIntersect(var0, var1, var2, var3, var4.x2, var4.y2, var4.x3, var4.y3)
            || segmentsIntersect(var0, var1, var2, var3, var4.x3, var4.y3, var4.x4, var4.y4)
            || segmentsIntersect(var0, var1, var2, var3, var4.x4, var4.y4, var4.x1, var4.y1)
         : true;
   }

   private static float distanceSegmentToPoly(float var0, float var1, float var2, float var3, VehiclePoly var4) {
      if (segmentIntersectsPoly(var0, var1, var2, var3, var4)) {
         return 0.0F;
      } else {
         float var5 = Float.MAX_VALUE;
         var5 = Math.min(var5, distancePointToSegment(var0, var1, var2, var3, var4.x1, var4.y1));
         var5 = Math.min(var5, distancePointToSegment(var0, var1, var2, var3, var4.x2, var4.y2));
         var5 = Math.min(var5, distancePointToSegment(var0, var1, var2, var3, var4.x3, var4.y3));
         var5 = Math.min(var5, distancePointToSegment(var0, var1, var2, var3, var4.x4, var4.y4));
         var5 = Math.min(var5, distancePointToSegment(var4.x1, var4.y1, var4.x2, var4.y2, var0, var1));
         var5 = Math.min(var5, distancePointToSegment(var4.x1, var4.y1, var4.x2, var4.y2, var2, var3));
         var5 = Math.min(var5, distancePointToSegment(var4.x2, var4.y2, var4.x3, var4.y3, var0, var1));
         var5 = Math.min(var5, distancePointToSegment(var4.x2, var4.y2, var4.x3, var4.y3, var2, var3));
         var5 = Math.min(var5, distancePointToSegment(var4.x3, var4.y3, var4.x4, var4.y4, var0, var1));
         var5 = Math.min(var5, distancePointToSegment(var4.x3, var4.y3, var4.x4, var4.y4, var2, var3));
         var5 = Math.min(var5, distancePointToSegment(var4.x4, var4.y4, var4.x1, var4.y1, var0, var1));
         return Math.min(var5, distancePointToSegment(var4.x4, var4.y4, var4.x1, var4.y1, var2, var3));
      }
   }

   private static boolean segmentsIntersect(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      float var8 = orientation(var0, var1, var2, var3, var4, var5);
      float var9 = orientation(var0, var1, var2, var3, var6, var7);
      float var10 = orientation(var4, var5, var6, var7, var0, var1);
      float var11 = orientation(var4, var5, var6, var7, var2, var3);
      if (var8 * var9 < 0.0F && var10 * var11 < 0.0F) {
         return true;
      } else if (Math.abs(var8) < 1.0E-4F && onSegment(var0, var1, var2, var3, var4, var5)) {
         return true;
      } else if (Math.abs(var9) < 1.0E-4F && onSegment(var0, var1, var2, var3, var6, var7)) {
         return true;
      } else {
         return Math.abs(var10) < 1.0E-4F && onSegment(var4, var5, var6, var7, var0, var1)
            ? true
            : Math.abs(var11) < 1.0E-4F && onSegment(var4, var5, var6, var7, var2, var3);
      }
   }

   private static float orientation(float var0, float var1, float var2, float var3, float var4, float var5) {
      return (var2 - var0) * (var5 - var1) - (var3 - var1) * (var4 - var0);
   }

   private static boolean onSegment(float var0, float var1, float var2, float var3, float var4, float var5) {
      return var4 >= Math.min(var0, var2) - 1.0E-4F
         && var4 <= Math.max(var0, var2) + 1.0E-4F
         && var5 >= Math.min(var1, var3) - 1.0E-4F
         && var5 <= Math.max(var1, var3) + 1.0E-4F;
   }

   private static float distancePointToSegment(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = var2 - var0;
      float var7 = var3 - var1;
      float var8 = var6 * var6 + var7 * var7;
      if (var8 < 0.001F) {
         return (float)Math.sqrt(distanceSq(var0, var1, var4, var5));
      } else {
         float var9 = ((var4 - var0) * var6 + (var5 - var1) * var7) / var8;
         var9 = clamp(var9, 0.0F, 1.0F);
         float var10 = var0 + var6 * var9;
         float var11 = var1 + var7 * var9;
         return (float)Math.sqrt(distanceSq(var4, var5, var10, var11));
      }
   }

   private static boolean pointNearSegment(float var0, float var1, float var2, float var3, float var4, float var5, float var6) {
      float var7 = var2 - var0;
      float var8 = var3 - var1;
      float var9 = var7 * var7 + var8 * var8;
      if (var9 < 0.001F) {
         return false;
      } else {
         float var10 = ((var4 - var0) * var7 + (var5 - var1) * var8) / var9;
         if (!(var10 < 0.08F) && !(var10 > 1.0F)) {
            float var11 = var0 + var7 * var10;
            float var12 = var1 + var8 * var10;
            return distanceSq(var4, var5, var11, var12) <= var6 * var6;
         } else {
            return false;
         }
      }
   }

   private static VehicleObstacleScanner.Result closer(VehicleObstacleScanner.Result var0, VehicleObstacleScanner.Result var1) {
      if (var1 == null || !var1.blocked) {
         return var0 != null ? var0 : VehicleObstacleScanner.Result.clear();
      } else if (var0 == null || !var0.blocked) {
         return var1;
      } else if (var1.stopNow && !var0.stopNow) {
         return var1;
      } else if (!var1.stopNow && var0.stopNow) {
         return var0;
      } else {
         return var1.distance < var0.distance ? var1 : var0;
      }
   }

   private static VehicleObstacleScanner.LocalPoint toLocal(VehicleObstacleScanner.ScanContext var0, float var1, float var2) {
      float var3 = var1 - var0.vx;
      float var4 = var2 - var0.vy;
      return new VehicleObstacleScanner.LocalPoint(var3 * var0.fx + var4 * var0.fy, var3 * var0.rx + var4 * var0.ry);
   }

   private static VehicleObstacleScanner.LocalPoint toVehicleLocal(VehicleObstacleScanner.ScanContext var0, float var1, float var2) {
      float var3 = var1 - var0.vx;
      float var4 = var2 - var0.vy;
      float var5 = -var0.vehicleFy;
      float var6 = var0.vehicleFx;
      return new VehicleObstacleScanner.LocalPoint(var3 * var0.vehicleFx + var4 * var0.vehicleFy, var3 * var5 + var4 * var6);
   }

   private static VehicleObstacleScanner.RoutePose avoidanceBodyPoseAt(VehicleObstacleScanner.ScanContext var0, float var1) {
      if (var0 == null) {
         return null;
      } else {
         return var0.followRoute
            ? bodyPoseAt(var0, var0.routeProgress + var1)
            : new VehicleObstacleScanner.RoutePose(var0.vx + var0.fx * var1, var0.vy + var0.fy * var1, var0.fx, var0.fy);
      }
   }

   private static VehicleObstacleScanner.LocalPoint toAvoidanceLocal(VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3) {
      if (var0 == null) {
         return null;
      } else if (var0.followRoute) {
         return toRouteLocal(var0, var1, var2, var3);
      } else {
         VehicleObstacleScanner.RoutePose var4 = avoidanceBodyPoseAt(var0, 0.0F);
         if (var4 == null) {
            return null;
         } else {
            float var5 = var1 - var4.x;
            float var6 = var2 - var4.y;
            return new VehicleObstacleScanner.LocalPoint(var5 * var0.fx + var6 * var0.fy, var5 * var0.rx + var6 * var0.ry);
         }
      }
   }

   private static float distance(float var0, float var1, float var2, float var3) {
      return (float)Math.sqrt(distanceSq(var0, var1, var2, var3));
   }

   private static VehicleObstacleScanner.LocalPoint toRouteLocal(VehicleObstacleScanner.ScanContext var0, float var1, float var2) {
      return toRouteLocal(var0, var1, var2, var0 != null ? var0.lookahead : 0.0F);
   }

   private static VehicleObstacleScanner.LocalPoint toRouteLocal(VehicleObstacleScanner.ScanContext var0, float var1, float var2, float var3) {
      if (var0 != null && var0.followRoute && var0.route.size() >= 2) {
         float var4 = Math.max(0.0F, var0.routeProgress - 1.5F);
         float var5 = Math.min(var0.route.totalLength, var0.routeProgress + Math.max(var0.lookahead, var3));
         float var6 = Float.MAX_VALUE;
         float var7 = 0.0F;
         float var8 = 0.0F;

         for (int var9 = 0; var9 < var0.route.size() - 1; var9++) {
            float var10 = var0.route.cumulativeDistances[var9];
            float var11 = var0.route.cumulativeDistances[var9 + 1];
            if (!(var11 < var4) && !(var10 > var5)) {
               VehicleRoadPath.Waypoint var12 = var0.route.get(var9);
               VehicleRoadPath.Waypoint var13 = var0.route.get(var9 + 1);
               float var14 = var13.x - var12.x;
               float var15 = var13.y - var12.y;
               float var16 = (float)Math.sqrt(var14 * var14 + var15 * var15);
               if (!(var16 < 0.001F)) {
                  VehicleDrivingLine.Pose var17 = VehicleDrivingLine.bodyPose(var12, var13, 0.0F, var0.geometry);
                  VehicleDrivingLine.Pose var18 = VehicleDrivingLine.bodyPose(var12, var13, 1.0F, var0.geometry);
                  float var19 = var17.x;
                  float var20 = var17.y;
                  float var21 = var18.x;
                  float var22 = var18.y;
                  float var23 = var21 - var19;
                  float var24 = var22 - var20;
                  float var25 = var23 * var23 + var24 * var24;
                  float var26 = (float)Math.sqrt(var25);
                  if (!(var26 < 0.001F)) {
                     float var27 = clamp((var4 - var10) / var16, 0.0F, 1.0F);
                     float var28 = clamp((var5 - var10) / var16, 0.0F, 1.0F);
                     float var29 = clamp(((var1 - var19) * var23 + (var2 - var20) * var24) / var25, var27, var28);
                     float var30 = var19 + var23 * var29;
                     float var31 = var20 + var24 * var29;
                     float var32 = var1 - var30;
                     float var33 = var2 - var31;
                     float var34 = var32 * var32 + var33 * var33;
                     if (!(var34 >= var6)) {
                        var6 = var34;
                        var7 = var10 + var16 * var29;
                        var8 = var32 * -var24 / var26 + var33 * var23 / var26;
                     }
                  }
               }
            }
         }

         return var6 == Float.MAX_VALUE ? null : new VehicleObstacleScanner.LocalPoint(var7 - var0.routeProgress, var8);
      } else {
         return null;
      }
   }

   private static VehicleObstacleScanner.RoutePose routePoseAt(VehicleRoadPath.Route var0, float var1) {
      if (var0 != null && !var0.isEmpty()) {
         if (var0.size() == 1) {
            VehicleRoadPath.Waypoint var11 = var0.get(0);
            return new VehicleObstacleScanner.RoutePose(var11.x, var11.y, 1.0F, 0.0F);
         } else {
            float var2 = clamp(var1, 0.0F, var0.totalLength);
            int var3 = 0;
            int var4 = var0.size() - 2;

            while (var3 < var4) {
               int var5 = var3 + var4 + 1 >>> 1;
               if (var0.cumulativeDistances[var5] <= var2) {
                  var3 = var5;
               } else {
                  var4 = var5 - 1;
               }
            }

            VehicleRoadPath.Waypoint var12 = var0.get(var3);
            VehicleRoadPath.Waypoint var6 = var0.get(var3 + 1);
            float var7 = var6.x - var12.x;
            float var8 = var6.y - var12.y;
            float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
            if (var9 < 0.001F) {
               return new VehicleObstacleScanner.RoutePose(var12.x, var12.y, 1.0F, 0.0F);
            } else {
               float var10 = clamp((var2 - var0.cumulativeDistances[var3]) / var9, 0.0F, 1.0F);
               return new VehicleObstacleScanner.RoutePose(var12.x + var7 * var10, var12.y + var8 * var10, var7 / var9, var8 / var9);
            }
         }
      } else {
         return null;
      }
   }

   private static VehicleObstacleScanner.RoutePose bodyPoseAt(VehicleObstacleScanner.ScanContext var0, float var1) {
      return var0 == null ? null : bodyPoseAt(var0.route, var0.geometry, var1);
   }

   private static VehicleObstacleScanner.RoutePose bodyPoseAt(VehicleRoadPath.Route var0, VehicleAccess.VehicleGeometry var1, float var2) {
      if (var0 != null && !var0.isEmpty()) {
         if (var0.size() == 1) {
            VehicleRoadPath.Waypoint var9 = var0.get(0);
            return new VehicleObstacleScanner.RoutePose(var9.x, var9.y, 1.0F, 0.0F);
         } else {
            float var3 = clamp(var2, 0.0F, var0.totalLength);
            int var4 = 0;
            int var5 = var0.size() - 2;

            while (var4 < var5) {
               int var6 = var4 + var5 + 1 >>> 1;
               if (var0.cumulativeDistances[var6] <= var3) {
                  var4 = var6;
               } else {
                  var5 = var6 - 1;
               }
            }

            float var10 = var0.cumulativeDistances[var4 + 1] - var0.cumulativeDistances[var4];
            float var7 = var10 > 0.001F ? clamp((var3 - var0.cumulativeDistances[var4]) / var10, 0.0F, 1.0F) : 0.0F;
            VehicleDrivingLine.Pose var8 = VehicleDrivingLine.bodyPose(var0.get(var4), var0.get(var4 + 1), var7, var1);
            return new VehicleObstacleScanner.RoutePose(var8.x, var8.y, var8.forwardX, var8.forwardY);
         }
      } else {
         return null;
      }
   }

   private static IsoGridSquare getSquare(IsoCell var0, float var1, float var2, int var3) {
      try {
         return var0.getGridSquare((int)Math.floor(var1), (int)Math.floor(var2), var3);
      } catch (Throwable var5) {
         return null;
      }
   }

   private static boolean isLoadedDriveable(IsoGridSquare var0) {
      return isLoadedVehicleFloor(var0) && !hasHardVehicleFixture(var0);
   }

   private static boolean isLoadedVehicleFloor(IsoGridSquare var0) {
      try {
         return var0 != null && !var0.isSolid() && !var0.isSolidTrans() && !var0.HasTree() && var0.TreatAsSolidFloor() && var0.getRoom() == null;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static VehicleObstacleScanner.PredictedPoint predict(Object var0, float var1, float var2, float var3) {
      long var4 = System.currentTimeMillis();
      VehicleObstacleScanner.MotionSample var6 = MOTION.get(var0);
      MOTION.put(var0, new VehicleObstacleScanner.MotionSample(var1, var2, var4));
      if (var6 == null) {
         return new VehicleObstacleScanner.PredictedPoint(var1, var2);
      } else {
         float var7 = (float)(var4 - var6.timeMs) / 1000.0F;
         if (!(var7 < 0.05F) && !(var7 > 2.0F)) {
            float var8 = (var1 - var6.x) / var7;
            float var9 = (var2 - var6.y) / var7;
            float var10 = var8 * var8 + var9 * var9;
            if (var10 < 9.0E-4F) {
               return new VehicleObstacleScanner.PredictedPoint(var1, var2);
            } else {
               float var11 = clamp(0.45F + var3 * 0.015F, 0.45F, 1.15F);
               return new VehicleObstacleScanner.PredictedPoint(var1 + var8 * var11, var2 + var9 * var11);
            }
         } else {
            return new VehicleObstacleScanner.PredictedPoint(var1, var2);
         }
      }
   }

   private static float distanceSq(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }

   private static long squareKey(int var0, int var1) {
      return (long)var0 << 32 ^ var1 & 4294967295L;
   }

   static long scanIntervalMs(float var0, boolean var1, float var2) {
      if (var1 && var2 <= 8.0F) {
         return 45L;
      } else if (var1 && var2 <= 16.0F) {
         return 65L;
      } else if (var0 >= 65.0F) {
         return 70L;
      } else {
         return var0 >= 35.0F ? 90L : 120L;
      }
   }

   static boolean localPassageProvenImpossible(boolean var0, boolean var1, boolean var2) {
      return var0 && !var1 && !var2;
   }

   static boolean initialOverlapCanEscape(float var0, float var1, float var2, float var3) {
      return var2 <= var3 && var1 <= var0 + 0.04F;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static float smootherStep(float var0) {
      float var1 = clamp(var0, 0.0F, 1.0F);
      return var1 * var1 * var1 * (var1 * (var1 * 6.0F - 15.0F) + 10.0F);
   }

   private static boolean hasHardVehicleFixture(IsoGridSquare var0) {
      if (var0 != null && var0.getObjects() != null) {
         try {
            IsoObject var1 = var0.getFloor();

            for (int var2 = 0; var2 < var0.getObjects().size(); var2++) {
               IsoObject var3 = var0.getObjects().get(var2);
               if (var3 != null) {
                  boolean var4 = var3 == var1 || var3.isFloor();
                  boolean var5 = var3 instanceof IsoWorldInventoryObject;
                  boolean var6 = var3.getSprite() != null && var3.getSprite().shouldHaveCollision();
                  boolean var7 = var3.hasProperty(IsoFlagType.solid);
                  boolean var8 = var3.hasProperty(IsoFlagType.solidtrans);
                  boolean var9 = var3.hasProperty("StopCar");
                  if (hardFixtureDescriptor(var4, var5, var6, var7, var8, var9)) {
                     return true;
                  }
               }
            }
         } catch (Throwable var10) {
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean hardBoundaryFixture(IsoObject var0) {
      return var0 != null
         && (
            var0.hasProperty(IsoFlagType.WallN)
               || var0.hasProperty(IsoFlagType.WallW)
               || var0.hasProperty(IsoFlagType.WallNW)
               || var0.hasProperty(IsoFlagType.WallNTrans)
               || var0.hasProperty(IsoFlagType.WallWTrans)
               || var0.hasProperty(IsoFlagType.HoppableN)
               || var0.hasProperty(IsoFlagType.HoppableW)
               || var0.hasProperty(IsoFlagType.TallHoppableN)
               || var0.hasProperty(IsoFlagType.TallHoppableW)
         );
   }

   static boolean hardFixtureDescriptor(boolean var0, boolean var1, boolean var2, boolean var3, boolean var4) {
      return hardFixtureDescriptor(var0, var1, var2, var3, var4, false);
   }

   static boolean hardFixtureDescriptor(boolean var0, boolean var1, boolean var2, boolean var3, boolean var4, boolean var5) {
      return !var0 && !var1 && (var2 || var3 || var4 || var5);
   }

   private static boolean ignoreZombieHazard(IsoZombie var0, float var1, float var2, float var3) {
      if (var0 == null) {
         return false;
      } else {
         boolean var4 = false;

         try {
            var4 = var0.isKnockedDown() || var0.isProne() || var0.isOnFloor() || var0.isCrawling() || var0.isBecomeCrawler();
         } catch (Throwable var6) {
         }

         return ignoreZombieHazard(var4, var1, var2, var3);
      }
   }

   private static boolean zombieContactReleased(IsoZombie var0, float var1, VehicleObstacleScanner.LocalPoint var2, float var3, float var4) {
      return var0 != null && var2 != null
         ? zombieBesideVehicle(var2.forward, var2.lateral, var3, var4) || ignoreZombieHazard(var0, var1, var2.forward, var3)
         : false;
   }

   static boolean predictedZombieNeedsImpact(int var0, boolean var1) {
      return var0 <= 0 && !var1;
   }

   static boolean ignoreZombieHazard(boolean var0, float var1, float var2, float var3) {
      if (var0) {
         return true;
      } else {
         float var4 = Math.max(0.5F, var3) + 0.85F;
         return Math.max(0.0F, var1) <= 12.0F && var2 <= var4;
      }
   }

   static boolean zombieBesideVehicle(float var0, float var1, float var2, float var3) {
      float var4 = Math.max(0.5F, var2);
      float var5 = Math.max(0.35F, var3);
      float var6 = Math.max(0.4F, var4 * 0.35F);
      float var7 = -var4 - 0.315F;
      float var8 = Math.max(0.2F, var5 * 0.42F);
      float var9 = var5 + 0.80999994F;
      float var10 = Math.abs(var1);
      return var0 >= var7 && var0 <= var6 && var10 >= var8 && var10 <= var9;
   }

   static boolean routeRelevant(boolean var0, boolean var1) {
      return var0 || var1;
   }

   static boolean canFollowRoute(VehicleRoadPath.Route var0) {
      return var0 != null && var0.size() >= 2;
   }

   static boolean canOverlayAvoidance(VehicleRoadPath.Route var0, VehicleObstacleScanner.Kind var1, boolean var2) {
      return var0 != null && !var2 && (var1 == VehicleObstacleScanner.Kind.VEHICLE || var1 == VehicleObstacleScanner.Kind.SOLID)
         ? !"local-detour".equals(var0.source) && !"local-access".equals(var0.source) && !"local-destination".equals(var0.source)
         : true;
   }

   private static final class Avoidance {
      final float x;
      final float y;
      final float z;
      final float speedCap;
      final int side;
      final float offset;
      final float forward;
      final VehicleBypassTrajectory trajectory;
      final float offRoadRatio;
      final boolean controlledContact;
      final int zombieClusterSize;
      final int zombieImpactCount;

      Avoidance(float var1, float var2, float var3, float var4, int var5, float var6, float var7, VehicleBypassTrajectory var8, float var9) {
         this(var1, var2, var3, var4, var5, var6, var7, var8, var9, false, 0, 0);
      }

      Avoidance(
         float var1,
         float var2,
         float var3,
         float var4,
         int var5,
         float var6,
         float var7,
         VehicleBypassTrajectory var8,
         float var9,
         boolean var10,
         int var11,
         int var12
      ) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.speedCap = var4;
         this.side = var5;
         this.offset = var6;
         this.forward = var7;
         this.trajectory = var8;
         this.offRoadRatio = var9;
         this.controlledContact = var10;
         this.zombieClusterSize = var11;
         this.zombieImpactCount = var12;
      }
   }

   private static final class CachedScan {
      final float x;
      final float y;
      final float z;
      final float forwardX;
      final float forwardY;
      final float scanX;
      final float scanY;
      final float speedKmh;
      final VehicleRoadPath.Route route;
      final float routeProgress;
      final boolean fullObstacleInfluence;
      final Object ignoredVehicle;
      final long capturedAtMs;
      final VehicleObstacleScanner.Result result;

      CachedScan(
         float var1,
         float var2,
         float var3,
         float var4,
         float var5,
         float var6,
         float var7,
         float var8,
         VehicleRoadPath.Route var9,
         float var10,
         boolean var11,
         Object var12,
         long var13,
         VehicleObstacleScanner.Result var15
      ) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.forwardX = var4;
         this.forwardY = var5;
         this.scanX = var6;
         this.scanY = var7;
         this.speedKmh = var8;
         this.route = var9;
         this.routeProgress = var10;
         this.fullObstacleInfluence = var11;
         this.ignoredVehicle = var12;
         this.capturedAtMs = var13;
         this.result = var15;
      }

      boolean reusable(
         float var1,
         float var2,
         float var3,
         float var4,
         float var5,
         float var6,
         float var7,
         float var8,
         VehicleRoadPath.Route var9,
         float var10,
         boolean var11,
         Object var12,
         long var13
      ) {
         if (this.result != null && this.route == var9 && this.fullObstacleInfluence == var11 && this.ignoredVehicle == var12) {
            long var15 = VehicleObstacleScanner.scanIntervalMs(var8, this.result.blocked, this.result.distance);
            if (var13 < this.capturedAtMs || var13 - this.capturedAtMs >= var15) {
               return false;
            } else if (!(Math.abs(var3 - this.z) > 0.35F) && !(Math.abs(var8 - this.speedKmh) > 12.0F) && !(Math.abs(var10 - this.routeProgress) > 4.0F)) {
               float var17 = var1 - this.x;
               float var18 = var2 - this.y;
               return var17 * var17 + var18 * var18 > 12.25F
                  ? false
                  : var6 * this.scanX + var7 * this.scanY >= 0.965F && var4 * this.forwardX + var5 * this.forwardY >= 0.995F;
            } else {
               return false;
            }
         } else {
            return false;
         }
      }
   }

   private static final class CandidatePath {
      final List<VehicleObstacleScanner.PathPoint> points;
      final List<VehicleObstacleScanner.PathPoint> guidePoints;
      final float targetX;
      final float targetY;
      final float totalForward;
      final int approachEndIndex;
      final int passEndIndex;

      CandidatePath(
         List<VehicleObstacleScanner.PathPoint> var1, List<VehicleObstacleScanner.PathPoint> var2, float var3, float var4, float var5, int var6, int var7
      ) {
         this.points = var1;
         this.guidePoints = var2;
         this.targetX = var3;
         this.targetY = var4;
         this.totalForward = var5;
         this.approachEndIndex = var6;
         this.passEndIndex = var7;
      }

      VehicleBypassTrajectory trajectory(float var1, float var2) {
         return this.trajectory(var1, var2, 3.0F);
      }

      VehicleBypassTrajectory trajectory(float var1, float var2, float var3) {
         if (this.guidePoints != null && this.guidePoints.size() >= 2) {
            float[] var4 = new float[this.guidePoints.size()];
            float[] var5 = new float[this.guidePoints.size()];

            for (int var6 = 0; var6 < this.guidePoints.size(); var6++) {
               VehicleObstacleScanner.PathPoint var7 = this.guidePoints.get(var6);
               var4[var6] = var7.x;
               var5[var6] = var7.y;
            }

            return VehicleBypassTrajectory.create(var4, var5, var1, this.approachEndIndex, this.passEndIndex, var2, var3);
         } else {
            return null;
         }
      }
   }

   private static final class CharacterPathAssessment {
      final int zombieImpacts;
      final boolean humanBlocked;

      CharacterPathAssessment(int var1, boolean var2) {
         this.zombieImpacts = var1;
         this.humanBlocked = var2;
      }
   }

   static final class DebugHazard {
      final VehicleObstacleScanner.Kind kind;
      final float x;
      final float y;
      final float z;
      final float radius;

      DebugHazard(VehicleObstacleScanner.Kind var1, float var2, float var3, float var4, float var5) {
         this.kind = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.radius = var5;
      }
   }

   private static final class GuideInterval {
      final float min;
      float max;

      GuideInterval(float var1, float var2) {
         this.min = Math.min(var1, var2);
         this.max = Math.max(var1, var2);
      }
   }

   private static final class HardObstacleCell {
      final float minX;
      final float minY;
      final float maxX;
      final float maxY;
      final VehicleObstacleScanner.HardObstacleEnvelope bounds;

      HardObstacleCell(float var1, float var2, float var3, float var4, VehicleObstacleScanner.HardObstacleEnvelope var5) {
         this.minX = var1;
         this.minY = var2;
         this.maxX = var3;
         this.maxY = var4;
         this.bounds = var5;
      }
   }

   static final class HardObstacleEnvelope {
      final float minForward;
      final float maxForward;
      final float minLateral;
      final float maxLateral;
      final int memberCount;

      HardObstacleEnvelope(float var1, float var2, float var3, float var4, int var5) {
         this.minForward = Math.min(var1, var2);
         this.maxForward = Math.max(var1, var2);
         this.minLateral = Math.min(var3, var4);
         this.maxLateral = Math.max(var3, var4);
         this.memberCount = Math.max(0, var5);
      }
   }

   private static final class HardObstacleField {
      final List<VehicleObstacleScanner.HardObstacleCell> cells;
      final VehicleObstacleScanner.HardObstacleEnvelope primary;
      final boolean complete;
      final float lateralLimit;
      final float routeBlockMinForward;
      final float routeBlockMaxForward;

      HardObstacleField(
         List<VehicleObstacleScanner.HardObstacleCell> var1, VehicleObstacleScanner.HardObstacleEnvelope var2, boolean var3, float var4, float var5, float var6
      ) {
         this.cells = var1 != null ? var1 : Collections.emptyList();
         this.primary = var2;
         this.complete = var3;
         this.lateralLimit = Math.max(1.0F, var4);
         this.routeBlockMinForward = var5;
         this.routeBlockMaxForward = var6;
      }
   }

   private static final class HardObstacleSnapshot {
      static final VehicleObstacleScanner.HardObstacleSnapshot EMPTY = new VehicleObstacleScanner.HardObstacleSnapshot(
         0, 0, Float.NaN, Float.NaN, Float.NaN, Float.NaN, false
      );
      final int memberCount;
      final int cellCount;
      final float minForward;
      final float maxForward;
      final float minLateral;
      final float maxLateral;
      final boolean complete;

      HardObstacleSnapshot(int var1, int var2, float var3, float var4, float var5, float var6, boolean var7) {
         this.memberCount = Math.max(0, var1);
         this.cellCount = Math.max(0, var2);
         this.minForward = var3;
         this.maxForward = var4;
         this.minLateral = var5;
         this.maxLateral = var6;
         this.complete = var7;
      }
   }

   private static final class HardPrimitiveId {
      final int x;
      final int y;
      final int type;

      HardPrimitiveId(int var1, int var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.type = var3;
      }

      @Override
      public boolean equals(Object var1) {
         if (this == var1) {
            return true;
         } else if (!(var1 instanceof VehicleObstacleScanner.HardPrimitiveId)) {
            return false;
         } else {
            VehicleObstacleScanner.HardPrimitiveId var2 = (VehicleObstacleScanner.HardPrimitiveId)var1;
            return this.x == var2.x && this.y == var2.y && this.type == var2.type;
         }
      }

      @Override
      public int hashCode() {
         int var1 = 31 * this.x + this.y;
         return 31 * var1 + this.type;
      }
   }

   static enum Kind {
      NONE,
      ZOMBIE,
      CHARACTER,
      VEHICLE,
      SOLID,
      ROAD_EDGE,
      INVALID_CHUNK;
   }

   private static final class LocalPoint {
      final float forward;
      final float lateral;

      LocalPoint(float var1, float var2) {
         this.forward = var1;
         this.lateral = var2;
      }
   }

   private static final class MotionSample {
      final float x;
      final float y;
      final long timeMs;

      MotionSample(float var1, float var2, long var3) {
         this.x = var1;
         this.y = var2;
         this.timeMs = var3;
      }
   }

   private static final class PathPoint {
      final float x;
      final float y;

      PathPoint(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }
   }

   private static final class PredictedPoint {
      final float x;
      final float y;

      PredictedPoint(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }
   }

   private static final class ProjectedBounds {
      final float minForward;
      final float maxForward;
      final float minLateral;
      final float maxLateral;

      ProjectedBounds(float var1, float var2, float var3, float var4) {
         this.minForward = var1;
         this.maxForward = var2;
         this.minLateral = var3;
         this.maxLateral = var4;
      }

      boolean overlapsLateral(float var1, float var2) {
         return this.maxLateral >= var1 && this.minLateral <= var2;
      }

      float halfForward() {
         return Math.max(0.0F, (this.maxForward - this.minForward) * 0.5F);
      }
   }

   static final class RecoveryChoice {
      final boolean safe;
      final float steering;
      final float clearance;
      final float travel;

      RecoveryChoice(boolean var1, float var2, float var3, float var4) {
         this.safe = var1;
         this.steering = var2;
         this.clearance = var3;
         this.travel = var4;
      }

      static VehicleObstacleScanner.RecoveryChoice unsafe() {
         return new VehicleObstacleScanner.RecoveryChoice(false, 0.0F, 0.0F, 0.0F);
      }
   }

   private static final class RecoveryObstacle {
      final float x;
      final float y;
      final float radius;
      final boolean observed;
      final String source;

      RecoveryObstacle(float var1, float var2, float var3, boolean var4, String var5) {
         this.x = var1;
         this.y = var2;
         this.radius = var3;
         this.observed = var4;
         this.source = var5;
      }
   }

   static final class RecoveryPlan {
      final boolean reverseSafe;
      final float steering;
      final float reverseClearance;
      final float reverseTravel;
      final float blockerX;
      final float blockerY;
      final float blockerZ;
      final float blockerRadius;
      final boolean blockerObserved;
      final String source;

      RecoveryPlan(boolean var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, boolean var9, String var10) {
         this.reverseSafe = var1;
         this.steering = VehicleObstacleScanner.clamp(var2, -0.82F, 0.82F);
         this.reverseClearance = Math.max(0.0F, var3);
         this.reverseTravel = Math.max(0.0F, var4);
         this.blockerX = var5;
         this.blockerY = var6;
         this.blockerZ = var7;
         this.blockerRadius = Math.max(0.35F, var8);
         this.blockerObserved = var9;
         this.source = var10 != null ? var10 : "unknown";
      }

      static VehicleObstacleScanner.RecoveryPlan unavailable(String var0) {
         return new VehicleObstacleScanner.RecoveryPlan(false, 0.0F, 0.0F, 0.0F, Float.NaN, Float.NaN, Float.NaN, 0.5F, false, var0);
      }
   }

   static final class Result {
      final VehicleObstacleScanner.Kind kind;
      final boolean blocked;
      final boolean stopNow;
      final boolean dynamic;
      final float distance;
      final float speedCap;
      final float blockerX;
      final float blockerY;
      final float blockerZ;
      final float blockerRadius;
      final float avoidX;
      final float avoidY;
      final float avoidZ;
      final boolean hasAvoidance;
      final int avoidanceSide;
      final float avoidanceOffset;
      final float avoidanceForward;
      final float avoidanceOffRoadRatio;
      final boolean controlledContact;
      final int zombieClusterSize;
      final int zombieImpactCount;
      final VehicleObstacleScanner.DebugHazard[] observedHazards;
      final int inspectedSquares;
      final int inspectedMovingObjects;
      final int inspectedVehicles;
      final long scanMicros;
      final VehicleBypassTrajectory avoidanceTrajectory;
      final int hardObstacleMemberCount;
      final int hardObstacleCellCount;
      final float hardObstacleMinForward;
      final float hardObstacleMaxForward;
      final float hardObstacleMinLateral;
      final float hardObstacleMaxLateral;
      final boolean hardObstacleFieldComplete;
      final boolean localPassageImpossible;
      final boolean immediateVehicleThreat;

      private Result(
         VehicleObstacleScanner.Kind var1,
         boolean var2,
         boolean var3,
         boolean var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         boolean var14
      ) {
         this(
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var7,
            var8,
            var9,
            var10,
            var11,
            var12,
            var13,
            var14,
            0,
            0.0F,
            0.0F,
            false,
            0,
            0,
            new VehicleObstacleScanner.DebugHazard[0],
            0,
            0,
            0,
            0L,
            null
         );
      }

      private Result(
         VehicleObstacleScanner.Kind var1,
         boolean var2,
         boolean var3,
         boolean var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         boolean var14,
         boolean var15
      ) {
         this(
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var7,
            var8,
            var9,
            var10,
            var11,
            var12,
            var13,
            var14,
            0,
            0.0F,
            0.0F,
            false,
            0,
            0,
            new VehicleObstacleScanner.DebugHazard[0],
            0,
            0,
            0,
            0L,
            null,
            Float.NaN,
            VehicleObstacleScanner.HardObstacleSnapshot.EMPTY,
            false,
            var15
         );
      }

      private Result(
         VehicleObstacleScanner.Kind var1,
         boolean var2,
         boolean var3,
         boolean var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         boolean var14,
         int var15,
         float var16,
         float var17,
         boolean var18,
         int var19,
         int var20,
         VehicleObstacleScanner.DebugHazard[] var21,
         int var22,
         int var23,
         int var24,
         long var25,
         VehicleBypassTrajectory var27
      ) {
         this(
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var7,
            var8,
            var9,
            var10,
            var11,
            var12,
            var13,
            var14,
            var15,
            var16,
            var17,
            var18,
            var19,
            var20,
            var21,
            var22,
            var23,
            var24,
            var25,
            var27,
            Float.NaN
         );
      }

      private Result(
         VehicleObstacleScanner.Kind var1,
         boolean var2,
         boolean var3,
         boolean var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         boolean var14,
         int var15,
         float var16,
         float var17,
         boolean var18,
         int var19,
         int var20,
         VehicleObstacleScanner.DebugHazard[] var21,
         int var22,
         int var23,
         int var24,
         long var25,
         VehicleBypassTrajectory var27,
         float var28
      ) {
         this(
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var7,
            var8,
            var9,
            var10,
            var11,
            var12,
            var13,
            var14,
            var15,
            var16,
            var17,
            var18,
            var19,
            var20,
            var21,
            var22,
            var23,
            var24,
            var25,
            var27,
            var28,
            VehicleObstacleScanner.HardObstacleSnapshot.EMPTY,
            false,
            false
         );
      }

      private Result(
         VehicleObstacleScanner.Kind var1,
         boolean var2,
         boolean var3,
         boolean var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         boolean var14,
         int var15,
         float var16,
         float var17,
         boolean var18,
         int var19,
         int var20,
         VehicleObstacleScanner.DebugHazard[] var21,
         int var22,
         int var23,
         int var24,
         long var25,
         VehicleBypassTrajectory var27,
         float var28,
         VehicleObstacleScanner.HardObstacleSnapshot var29,
         boolean var30,
         boolean var31
      ) {
         this.kind = var1;
         this.blocked = var2;
         this.stopNow = var3;
         this.dynamic = var4;
         this.distance = var5;
         this.speedCap = var6;
         this.blockerX = var7;
         this.blockerY = var8;
         this.blockerZ = var9;
         this.blockerRadius = var10;
         this.avoidX = var11;
         this.avoidY = var12;
         this.avoidZ = var13;
         this.hasAvoidance = var14;
         this.avoidanceSide = var15;
         this.avoidanceOffset = var16;
         this.avoidanceForward = var17;
         this.avoidanceOffRoadRatio = var28;
         this.controlledContact = var18;
         this.zombieClusterSize = var19;
         this.zombieImpactCount = var20;
         this.observedHazards = var21 != null ? var21 : new VehicleObstacleScanner.DebugHazard[0];
         this.inspectedSquares = var22;
         this.inspectedMovingObjects = var23;
         this.inspectedVehicles = var24;
         this.scanMicros = var25;
         this.avoidanceTrajectory = var27;
         VehicleObstacleScanner.HardObstacleSnapshot var32 = var29 != null ? var29 : VehicleObstacleScanner.HardObstacleSnapshot.EMPTY;
         this.hardObstacleMemberCount = var32.memberCount;
         this.hardObstacleCellCount = var32.cellCount;
         this.hardObstacleMinForward = var32.minForward;
         this.hardObstacleMaxForward = var32.maxForward;
         this.hardObstacleMinLateral = var32.minLateral;
         this.hardObstacleMaxLateral = var32.maxLateral;
         this.hardObstacleFieldComplete = var32.complete;
         this.localPassageImpossible = var30;
         this.immediateVehicleThreat = var31;
      }

      static VehicleObstacleScanner.Result clear() {
         return new VehicleObstacleScanner.Result(
            VehicleObstacleScanner.Kind.NONE, false, false, false, Float.MAX_VALUE, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false
         );
      }

      boolean canTryAvoidance() {
         if (!this.blocked || this.kind == VehicleObstacleScanner.Kind.INVALID_CHUNK || this.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
            return false;
         } else if (this.kind == VehicleObstacleScanner.Kind.SOLID) {
            return this.distance <= 24.0F;
         } else if (this.kind == VehicleObstacleScanner.Kind.VEHICLE) {
            return this.distance <= 36.0F;
         } else {
            return this.kind != VehicleObstacleScanner.Kind.ZOMBIE && this.kind != VehicleObstacleScanner.Kind.CHARACTER
               ? !this.dynamic && this.distance <= 13.0F
               : this.distance <= (this.kind == VehicleObstacleScanner.Kind.ZOMBIE ? 30.0F : 24.0F);
         }
      }

      VehicleObstacleScanner.Result withAvoidance(VehicleObstacleScanner.Avoidance var1) {
         return new VehicleObstacleScanner.Result(
            this.kind,
            this.blocked,
            false,
            this.dynamic,
            this.distance,
            var1.speedCap,
            this.blockerX,
            this.blockerY,
            this.blockerZ,
            this.blockerRadius,
            var1.x,
            var1.y,
            var1.z,
            true,
            var1.side,
            var1.offset,
            var1.forward,
            var1.controlledContact,
            var1.zombieClusterSize,
            var1.zombieImpactCount,
            new VehicleObstacleScanner.DebugHazard[0],
            0,
            0,
            0,
            0L,
            var1.trajectory,
            var1.offRoadRatio,
            this.hardObstacleSnapshot(),
            false,
            this.immediateVehicleThreat
         );
      }

      VehicleObstacleScanner.Result withScanSnapshot(VehicleObstacleScanner.DebugHazard[] var1, int var2, int var3, int var4, long var5) {
         return new VehicleObstacleScanner.Result(
            this.kind,
            this.blocked,
            this.stopNow,
            this.dynamic,
            this.distance,
            this.speedCap,
            this.blockerX,
            this.blockerY,
            this.blockerZ,
            this.blockerRadius,
            this.avoidX,
            this.avoidY,
            this.avoidZ,
            this.hasAvoidance,
            this.avoidanceSide,
            this.avoidanceOffset,
            this.avoidanceForward,
            this.controlledContact,
            this.zombieClusterSize,
            this.zombieImpactCount,
            var1,
            var2,
            var3,
            var4,
            var5,
            this.avoidanceTrajectory,
            this.avoidanceOffRoadRatio,
            this.hardObstacleSnapshot(),
            this.localPassageImpossible,
            this.immediateVehicleThreat
         );
      }

      VehicleObstacleScanner.Result withHardObstacleSnapshot(int var1, int var2, float var3, float var4, float var5, float var6, boolean var7) {
         return this.copyWithHardObstacleState(
            new VehicleObstacleScanner.HardObstacleSnapshot(var1, var2, var3, var4, var5, var6, var7), this.localPassageImpossible
         );
      }

      VehicleObstacleScanner.Result withLocalPassageImpossible(boolean var1) {
         return this.copyWithHardObstacleState(this.hardObstacleSnapshot(), var1);
      }

      private VehicleObstacleScanner.Result copyWithHardObstacleState(VehicleObstacleScanner.HardObstacleSnapshot var1, boolean var2) {
         return new VehicleObstacleScanner.Result(
            this.kind,
            this.blocked,
            this.stopNow,
            this.dynamic,
            this.distance,
            this.speedCap,
            this.blockerX,
            this.blockerY,
            this.blockerZ,
            this.blockerRadius,
            this.avoidX,
            this.avoidY,
            this.avoidZ,
            this.hasAvoidance,
            this.avoidanceSide,
            this.avoidanceOffset,
            this.avoidanceForward,
            this.controlledContact,
            this.zombieClusterSize,
            this.zombieImpactCount,
            this.observedHazards,
            this.inspectedSquares,
            this.inspectedMovingObjects,
            this.inspectedVehicles,
            this.scanMicros,
            this.avoidanceTrajectory,
            this.avoidanceOffRoadRatio,
            var1,
            var2,
            this.immediateVehicleThreat
         );
      }

      private VehicleObstacleScanner.HardObstacleSnapshot hardObstacleSnapshot() {
         return new VehicleObstacleScanner.HardObstacleSnapshot(
            this.hardObstacleMemberCount,
            this.hardObstacleCellCount,
            this.hardObstacleMinForward,
            this.hardObstacleMaxForward,
            this.hardObstacleMinLateral,
            this.hardObstacleMaxLateral,
            this.hardObstacleFieldComplete
         );
      }
   }

   private static final class RoadUseAssessment {
      final float offRoadRatio;
      final boolean contained;
      final boolean centerStayedOnRoad;
      final boolean rejoined;

      RoadUseAssessment(float var1, boolean var2, boolean var3, boolean var4) {
         this.offRoadRatio = var1;
         this.contained = var2;
         this.centerStayedOnRoad = var3;
         this.rejoined = var4;
      }
   }

   private static final class RoutePose {
      final float x;
      final float y;
      final float tangentX;
      final float tangentY;

      RoutePose(float var1, float var2, float var3, float var4) {
         this.x = var1;
         this.y = var2;
         this.tangentX = var3;
         this.tangentY = var4;
      }
   }

   private static final class ScanContext {
      final IsoPlayer driver;
      final BaseVehicle vehicle;
      final BaseVehicle ignoredVehicle;
      final IsoCell cell;
      final float vx;
      final float vy;
      final float vz;
      final float vehicleFx;
      final float vehicleFy;
      final float fx;
      final float fy;
      final float rx;
      final float ry;
      final float lookahead;
      final float speedKmh;
      final VehicleRoadPath.Route route;
      final float routeProgress;
      final boolean followRoute;
      final VehicleAccess.VehicleGeometry geometry;
      final int avoidanceSideToAvoid;
      final boolean fullObstacleInfluence;
      final boolean diagnostics;
      final Set<IsoMovingObject> movingObjects = Collections.newSetFromMap(new IdentityHashMap<>());
      final Set<Long> movingSquareKeys = new HashSet<>();
      final List<BaseVehicle> nearbyVehicles = new ArrayList<>();
      final List<VehicleZombieField.Sample> zombies = new ArrayList<>();
      final List<VehicleObstacleScanner.DebugHazard> debugHazards = new ArrayList<>();
      final Map<Long, Integer> avoidanceTileShapes = new HashMap<>();
      VehicleObstacleScanner.HardObstacleField hardObstacleField;
      boolean hardStaticPassageFound;
      boolean hardSweepIncomplete;
      int inspectedSquares;

      ScanContext(
         IsoPlayer var1,
         BaseVehicle var2,
         IsoCell var3,
         float var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         float var14,
         VehicleRoadPath.Route var15,
         float var16,
         int var17,
         boolean var18,
         BaseVehicle var19,
         boolean var20
      ) {
         this.driver = var1;
         this.vehicle = var2;
         this.ignoredVehicle = var19 != var2 ? var19 : null;
         this.cell = var3;
         this.vx = var4;
         this.vy = var5;
         this.vz = var6;
         float var21 = (float)Math.sqrt(var7 * var7 + var8 * var8);
         if (var21 > 0.001F) {
            this.vehicleFx = var7 / var21;
            this.vehicleFy = var8 / var21;
         } else {
            this.vehicleFx = var9;
            this.vehicleFy = var10;
         }

         this.fx = var9;
         this.fy = var10;
         this.rx = var11;
         this.ry = var12;
         this.lookahead = var13;
         this.speedKmh = var14;
         this.route = var15;
         this.routeProgress = Math.max(0.0F, var16);
         this.followRoute = VehicleObstacleScanner.canFollowRoute(var15);
         this.geometry = VehicleAccess.getVehicleGeometry(var2);
         this.avoidanceSideToAvoid = var17 < 0 ? -1 : (var17 > 0 ? 1 : 0);
         this.fullObstacleInfluence = var18;
         this.diagnostics = var20;
      }

      void observe(VehicleObstacleScanner.Kind var1, float var2, float var3, float var4, float var5) {
         if (this.diagnostics) {
            if (this.debugHazards.size() < 24) {
               this.debugHazards.add(new VehicleObstacleScanner.DebugHazard(var1, var2, var3, var4, var5));
            }
         }
      }
   }

   private static final class StaticSweepState {
      final Map<VehicleObstacleScanner.HardPrimitiveId, Float> remaining = new HashMap<>();
      final Set<VehicleObstacleScanner.HardPrimitiveId> cleared = new HashSet<>();
      final Set<VehicleObstacleScanner.HardPrimitiveId> seen = new HashSet<>();
      final float escapeLimit;

      StaticSweepState(float var1) {
         this.escapeLimit = Math.max(0.5F, var1);
      }

      void capture(VehicleObstacleScanner.HardPrimitiveId var1, float var2) {
         if (var1 != null && var2 >= 0.0F) {
            this.remaining.put(var1, var2);
         }
      }

      void beginPose() {
         this.seen.clear();
      }

      boolean permits(VehicleObstacleScanner.HardPrimitiveId var1, float var2, float var3) {
         Float var4 = this.remaining.get(var1);
         if (var4 != null && !this.cleared.contains(var1) && VehicleObstacleScanner.initialOverlapCanEscape(var4, var2, var3, this.escapeLimit)) {
            this.seen.add(var1);
            this.remaining.put(var1, Math.min(var4, var2));
            return true;
         } else {
            return false;
         }
      }

      void endPose() {
         for (VehicleObstacleScanner.HardPrimitiveId var2 : this.remaining.keySet()) {
            if (!this.seen.contains(var2)) {
               this.cleared.add(var2);
            }
         }
      }
   }

   private static final class TurnaroundArcMeasurement {
      final float clearance;
      final String blocker;

      TurnaroundArcMeasurement(float var1, String var2) {
         this.clearance = Math.max(0.0F, var1);
         this.blocker = var2 != null && !var2.isEmpty() ? var2 : "unknown";
      }
   }

   private static final class TurnaroundContext {
      final IsoPlayer driver;
      final BaseVehicle vehicle;
      final IsoCell cell;
      final float z;
      final VehicleAccess.VehicleGeometry geometry;
      final List<VehicleObstacleScanner.VehicleFootprint> vehicleFootprints = new ArrayList<>();
      final Map<Long, String> staticBlockers = new HashMap<>();

      TurnaroundContext(IsoPlayer var1, BaseVehicle var2, IsoCell var3, float var4, VehicleAccess.VehicleGeometry var5) {
         this.driver = var1;
         this.vehicle = var2;
         this.cell = var3;
         this.z = var4;
         this.geometry = var5 != null ? var5 : VehicleAccess.getVehicleGeometry(var2);

         try {
            Set<BaseVehicle> var6 = var3.getVehicles();
            if (var6 != null) {
               for (BaseVehicle var8 : var6) {
                  if (var8 != null && var8 != var2 && !(Math.abs(var8.getZ() - var4) > 0.5F)) {
                     this.vehicleFootprints
                        .add(VehicleObstacleScanner.VehicleFootprint.from(var8, new VehicleObstacleScanner.PredictedPoint(var8.getX(), var8.getY())));
                  }
               }
            }
         } catch (Throwable var9) {
         }
      }
   }

   static final class TurnaroundPose {
      final float x;
      final float y;
      final float forwardX;
      final float forwardY;

      TurnaroundPose(float var1, float var2, float var3, float var4) {
         this.x = var1;
         this.y = var2;
         float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         this.forwardX = var5 > 0.001F ? var3 / var5 : 1.0F;
         this.forwardY = var5 > 0.001F ? var4 / var5 : 0.0F;
      }
   }

   static final class VehicleFootprint {
      final float[] x;
      final float[] y;
      final float radius;

      VehicleFootprint(float[] var1, float[] var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.radius = var3;
      }

      static VehicleObstacleScanner.VehicleFootprint from(BaseVehicle var0, VehicleObstacleScanner.PredictedPoint var1) {
         float var2 = var1 != null ? var1.x : var0.getX();
         float var3 = var1 != null ? var1.y : var0.getY();

         try {
            VehiclePoly var4 = var0.getPoly();
            if (var4 != null) {
               float var19 = var2 - var0.getX();
               float var20 = var3 - var0.getY();
               float[] var21 = new float[]{var4.x1 + var19, var4.x2 + var19, var4.x3 + var19, var4.x4 + var19};
               float[] var23 = new float[]{var4.y1 + var20, var4.y2 + var20, var4.y3 + var20, var4.y4 + var20};
               float var25 = (var21[0] + var21[1] + var21[2] + var21[3]) * 0.25F;
               float var26 = (var23[0] + var23[1] + var23[2] + var23[3]) * 0.25F;
               float var27 = 0.0F;

               for (int var28 = 0; var28 < var21.length; var28++) {
                  var27 = Math.max(var27, VehicleObstacleScanner.distance(var25, var26, var21[var28], var23[var28]));
               }

               return new VehicleObstacleScanner.VehicleFootprint(var21, var23, VehicleObstacleScanner.clamp(var27 + 0.18F, 0.7F, 4.85F));
            }
         } catch (Throwable var17) {
         }

         VehicleAccess.VehicleGeometry var18 = VehicleAccess.getVehicleGeometry(var0);
         float var5 = var18 != null ? var18.halfWidth : 0.55F;
         float var6 = var18 != null ? var18.halfLength : 1.45F;
         Vector3f var7 = VehicleAccess.getForwardVector(var0);
         float var8 = var7 != null ? var7.x : 0.0F;
         float var9 = var7 != null ? var7.z : 1.0F;
         float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
         if (var10 < 0.001F) {
            var8 = 0.0F;
            var9 = 1.0F;
         } else {
            var8 /= var10;
            var9 /= var10;
         }

         float var11 = var8 * var6;
         float var12 = var9 * var6;
         float var13 = -var9 * var5;
         float var14 = var8 * var5;
         float[] var15 = new float[]{var2 + var11 + var13, var2 + var11 - var13, var2 - var11 - var13, var2 - var11 + var13};
         float[] var16 = new float[]{var3 + var12 + var14, var3 + var12 - var14, var3 - var12 - var14, var3 - var12 + var14};
         return new VehicleObstacleScanner.VehicleFootprint(var15, var16, (float)Math.sqrt(var5 * var5 + var6 * var6));
      }
   }

   private static final class VehicleHazard {
      final BaseVehicle vehicle;
      final VehicleObstacleScanner.PredictedPoint predicted;
      final VehicleObstacleScanner.ProjectedBounds bounds;
      final float blockerRadius;
      final float effectiveDistance;
      final boolean dynamic;

      VehicleHazard(
         BaseVehicle var1, VehicleObstacleScanner.PredictedPoint var2, VehicleObstacleScanner.ProjectedBounds var3, float var4, float var5, boolean var6
      ) {
         this.vehicle = var1;
         this.predicted = var2;
         this.bounds = var3;
         this.blockerRadius = var4;
         this.effectiveDistance = var5;
         this.dynamic = var6;
      }
   }
}
