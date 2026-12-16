package npcfw.ai.combat;

import java.util.Map;
import java.util.WeakHashMap;
import npcfw.ai.bt.Blackboard;
import npcfw.core.NPCBootstrap;
import zombie.CombatManager;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.Core;
import zombie.input.AimingReticle;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoCamera;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoUtils;
import zombie.iso.Vector2;
import zombie.iso.Vector3;

public final class NPCVirtualAim {
   private static final long STALE_MS = 1500L;
   private static final long AIM_SAMPLE_INTERVAL_MS = 100L;
   private static final long BALLISTICS_FAST_REFRESH_INTERVAL_MS = 50L;
   private static final long BALLISTICS_STABLE_REFRESH_INTERVAL_MS = 125L;
   private static final int DEFAULT_PLAYER_INDEX = 0;
   private static final float HEAD_NUB_BIAS = 0.35F;
   private static final float DESIRED_AIM_HORIZONTAL_DEADBAND_SQ = 0.0016F;
   private static final float DESIRED_AIM_Z_DEADBAND = 0.03F;
   private static final float HEAD_SMOOTH_RESPONSE_SECONDS = 0.1F;
   private static final float TARGET_LEAD_SECONDS = 0.12F;
   private static final float MAX_TARGET_LEAD_DISTANCE = 0.35F;
   private static final float TARGET_VELOCITY_BLEND = 0.35F;
   private static final float MAX_TARGET_SPEED = 6.0F;
   private static final float BALLISTICS_STABLE_SCREEN_ERROR = 12.0F;
   private static final float BALLISTICS_STABLE_DEGREES = 3.0F;
   private static final float ISO_VERTICAL_AIM_SCALE = 2.44949F;
   private static final float LOW_TARGET_AIM_HEIGHT = 0.22F;
   private static final float MAX_HEAD_BONE_OFFSET_SQ = 2.25F;
   private static final float MAX_HEAD_HORIZONTAL_OFFSET = 0.45F;
   private static final float TRANSIENT_DOWN_FLOOR_AIM_RANGE = 2.25F;
   private static final Map<IsoPlayer, NPCVirtualAim.State> STATES = new WeakHashMap<>();
   private static final Map<IsoGameCharacter, Long> BALLISTICS_MODELS = new WeakHashMap<>();

   private NPCVirtualAim() {
   }

   public static NPCVirtualAim.Snapshot update(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, HandWeapon var3, float var4, float var5) {
      if (var0 != null && var2 != null && var3 != null) {
         long var6 = System.currentTimeMillis();

         try {
            var0.setVariable("NPCFWAutomaticBurst", CombatTactics.autonomous(var0));
         } catch (Throwable var11) {
         }

         retainBallisticsModel(var0, var6);
         if (var2 instanceof IsoGameCharacter) {
            retainBallisticsModel((IsoGameCharacter)var2, var6);
         }

         NPCVirtualAim.State var8 = getOrCreate(var0);
         boolean var9 = var8.target != var2;
         boolean var10 = !var8.active || var6 - var8.updatedAt > 1500L;
         var8.active = true;
         var8.target = var2;
         var8.updatedAt = var6;
         if (var8.debugState == null || var8.debugState.isEmpty()) {
            var8.debugState = "aiming";
         }

         if (var10 || var9) {
            resetTargetTracking(var8);
         }

         updateDesiredAim(var0, var2, var8, var6, var9 || var10);
         moveAimPoint(var8);
         updateReticleCache(var0, var8);
         applyAngleFromAim(var0, var8);
         refreshBallistics(var0, var8, var6, var9 || var10);
         updateAimError(var0, var8);
         writeBlackboard(var1, var2, var8);
         return var8.snapshot(var0);
      } else {
         clear(var0, var1);
         return null;
      }
   }

   public static boolean hasVirtualAim(IsoGameCharacter var0) {
      if (!(var0 instanceof IsoPlayer)) {
         return false;
      } else {
         NPCVirtualAim.State var1 = get((IsoPlayer)var0);
         return isUsable(var1);
      }
   }

   public static boolean hasBallisticsAim(boolean var0, IsoGameCharacter var1) {
      return var0 || hasVirtualAim(var1);
   }

   public static Vector3 ballisticsAimPoint(Vector3 var0, IsoGameCharacter var1) {
      NPCVirtualAim.State var2 = var1 instanceof IsoPlayer ? get((IsoPlayer)var1) : null;
      return isUsable(var2) ? var0.set(var2.worldX, var2.worldY, var2.worldZ) : var0;
   }

   public static NPCVirtualAim.Snapshot updatePoint(IsoPlayer var0, Blackboard var1, HandWeapon var2, float var3, float var4, float var5, long var6) {
      if (var0 != null && var2 != null && Float.isFinite(var3) && Float.isFinite(var4) && Float.isFinite(var5)) {
         long var8 = System.currentTimeMillis();

         try {
            var0.setVariable("NPCFWAutomaticBurst", CombatTactics.autonomous(var0));
         } catch (Throwable var13) {
         }

         retainBallisticsModel(var0, var8);
         NPCVirtualAim.State var10 = getOrCreate(var0);
         boolean var11 = !var10.active || var8 - var10.updatedAt > 1500L;
         boolean var12 = var10.target != null || var10.pointEvidence != var6;
         if (var11 || var12) {
            resetTargetTracking(var10);
         }

         var10.active = true;
         var10.target = null;
         var10.pointEvidence = var6;
         var10.updatedAt = var8;
         var10.debugState = "suppression";
         var10.desiredWorldX = var3;
         var10.desiredWorldY = var4;
         var10.desiredWorldZ = var5;
         moveAimPoint(var10);
         updateReticleCache(var0, var10);
         applyAngleFromAim(var0, var10);
         refreshBallistics(var0, var10, var8, var11 || var12);
         updateAimError(var0, var10);
         writeBlackboard(var1, null, var10);
         return var10.snapshot(var0);
      } else {
         return null;
      }
   }

   public static boolean watch(IsoPlayer var0, Blackboard var1, CombatTactics.Contact var2) {
      if (var2 != null
         && (var2.target == null || CombatTargetState.isCombatAttackable(var2.target))
         && var0.isAiming()
         && !RangedPositioning.isFastTransit(var1)
         && !CombatTactics.incapacitated(var0)
         && var0.getPrimaryHandItem() instanceof HandWeapon) {
         long var3 = System.currentTimeMillis();
         HandWeapon var5 = (HandWeapon)var0.getPrimaryHandItem();
         if (var5.isRanged() && var3 <= Math.max(var2.expiresAt, var2.alertUntil)) {
            NPCVirtualAim.Snapshot var6 = var2.visible && var2.target != null
               ? update(var0, var1, var2.target, var5, 0.0F, (float)Math.hypot(var2.x - var0.getX(), var2.y - var0.getY()))
               : updatePoint(var0, var1, var5, var2.x, var2.y, var2.z + var2.height, var2.observedAt);
            if (var6 == null) {
               return false;
            } else {
               NPCBootstrap.refreshRangedReticleData(var0, var5);
               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   static void retainBallisticsModel(IsoGameCharacter var0, long var1) {
      BALLISTICS_MODELS.put(var0, var1 + 1500L);
      if (var0.isSceneCulled() || !var0.hasActiveModel()) {
         var0.setSceneCulled(false);
      }
   }

   public static boolean allowModelCulling(boolean var0, IsoGameCharacter var1) {
      if (!var0) {
         return false;
      } else {
         Long var2 = BALLISTICS_MODELS.get(var1);
         if (var2 == null) {
            return true;
         } else if (var2 >= System.currentTimeMillis()) {
            return false;
         } else {
            BALLISTICS_MODELS.remove(var1);
            return true;
         }
      }
   }

   public static boolean applyAngleFromAim(IsoPlayer var0) {
      NPCVirtualAim.State var1 = get(var0);
      return !isUsable(var1) ? false : applyAngleFromAim(var0, var1);
   }

   public static Vector2 getAimVector(IsoPlayer var0, Vector2 var1) {
      if (var1 == null) {
         var1 = new Vector2();
      }

      NPCVirtualAim.State var2 = get(var0);
      if (!isUsable(var2)) {
         return var1.set(0.0F, 0.0F);
      } else {
         int var3 = playerIndexFor(var0);
         float var4 = 1.0F;

         try {
            if (var0.def != null) {
               var4 = var0.def.getScaleY();
            }
         } catch (Throwable var7) {
         }

         updateReticleCache(var0, var2);
         int var5 = Math.round(var2.reticleX);
         int var6 = Math.round(var2.reticleY);
         var1.x = IsoUtils.XToIso(var3, var5, var6 + 55.0F * var4, var0.getZ()) - var0.getX();
         var1.y = IsoUtils.YToIso(var3, var5, var6 + 55.0F * var4, var0.getZ()) - var0.getY();
         if (var1.getLengthSquared() > 0.0F) {
            var1.normalize();
         }

         return var1;
      }
   }

   public static int getReticleX(int var0, IsoGameCharacter var1) {
      NPCVirtualAim.State var2 = var1 instanceof IsoPlayer ? get((IsoPlayer)var1) : null;
      if (isUsable(var2)) {
         updateReticleCache((IsoPlayer)var1, var2);
         return Math.round(var2.reticleX);
      } else {
         return AimingReticle.getX(safePlayerIndex(var0));
      }
   }

   public static int getReticleY(int var0, IsoGameCharacter var1) {
      NPCVirtualAim.State var2 = var1 instanceof IsoPlayer ? get((IsoPlayer)var1) : null;
      if (isUsable(var2)) {
         updateReticleCache((IsoPlayer)var1, var2);
         return Math.round(var2.reticleY);
      } else {
         return AimingReticle.getY(safePlayerIndex(var0));
      }
   }

   public static NPCVirtualAim.Snapshot snapshot(IsoPlayer var0) {
      NPCVirtualAim.State var1 = get(var0);
      return var1 == null ? null : var1.snapshot(var0);
   }

   public static NPCVirtualAim.Snapshot peekSnapshot(IsoPlayer var0) {
      NPCVirtualAim.State var1 = get(var0);
      return var1 == null ? null : var1.snapshot(null);
   }

   public static void refineBlockedShot(IsoPlayer var0) {
      NPCVirtualAim.State var1 = get(var0);
      if (var1 != null && var1.active) {
         var1.desiredWorldX = var1.desiredWorldY = var1.desiredWorldZ = Float.NaN;
         var1.lastSampleAt = 0L;
      }
   }

   public static void setDebugState(IsoPlayer var0, String var1) {
      NPCVirtualAim.State var2 = get(var0);
      if (var2 != null) {
         var2.debugState = normalizeDebugState(var1);
         var2.updatedAt = System.currentTimeMillis();
      }
   }

   public static void onShot(IsoPlayer var0, HandWeapon var1) {
      NPCVirtualAim.State var2 = get(var0);
      if (var2 != null) {
         var2.debugState = "firing";
         var2.updatedAt = System.currentTimeMillis();
      }
   }

   public static void clear(IsoPlayer var0) {
      clear(var0, null);
   }

   public static void clear(IsoPlayer var0, Blackboard var1) {
      NPCVirtualAim.State var2 = get(var0);
      if (var2 != null) {
         var2.active = false;
         var2.target = null;
         var2.debugState = "inactive";
         var2.updatedAt = System.currentTimeMillis();
      }

      if (var0 != null) {
         try {
            var0.clearVariable("NPCFWAutomaticBurst");
         } catch (Throwable var6) {
         }

         try {
            var0.setTargetVerticalAimAngle(0.0F);
         } catch (Throwable var5) {
         }

         try {
            var0.setCurrentVerticalAimAngle(0.0F);
         } catch (Throwable var4) {
         }
      }

      clearBlackboard(var1);
   }

   private static boolean applyAngleFromAim(IsoPlayer var0, NPCVirtualAim.State var1) {
      if (var0 != null && var1 != null) {
         try {
            updateReticleCache(var0, var1);
            if (Float.isFinite(var1.reticleX) && Float.isFinite(var1.reticleY)) {
               Vector2 var2 = var1.desiredBodyForward2f;
               float var3 = var0.getX();
               float var4 = var0.getY();
               var2.set(var1.worldX - var3, var1.worldY - var4);
               if (var2.getLengthSquared() <= 0.0F) {
                  return false;
               } else {
                  var2.normalize();
                  var0.setTargetVerticalAimAngle(visualAimPitchDegrees(var0, var1));
                  var0.setForwardDirection(var2);
                  if (var0.lastAngle.x != var2.x || var0.lastAngle.y != var2.y) {
                     var0.lastAngle.x = var2.x;
                     var0.lastAngle.y = var2.y;
                     var0.dirtyRecalcGridStackTime = 10.0F;
                  }

                  return true;
               }
            } else {
               return false;
            }
         } catch (Throwable var5) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static float visualAimPitchDegrees(IsoPlayer var0, NPCVirtualAim.State var1) {
      float var2 = var1.worldX - var0.getAimOriginPosX();
      float var3 = var1.worldY - var0.getAimOriginPosY();
      float var4 = (float)Math.sqrt(var2 * var2 + var3 * var3);
      if (var4 < 0.01F) {
         return 0.0F;
      } else {
         float var5 = var1.worldZ - var0.getAimOriginPosZ();
         return (float)Math.toDegrees(Math.atan2(var5, var4) * 2.44949F);
      }
   }

   private static void refreshBallistics(IsoPlayer var0, NPCVirtualAim.State var1, long var2) {
      refreshBallistics(var0, var1, var2, false);
   }

   private static void refreshBallistics(IsoPlayer var0, NPCVirtualAim.State var1, long var2, boolean var4) {
      long var5 = isAimBallisticsStable(var1) ? 125L : 50L;
      if (var4 || var2 - var1.lastBallisticsAt >= var5) {
         var1.lastBallisticsAt = var2;

         try {
            var0.updateBallistics();
         } catch (Throwable var8) {
         }
      }
   }

   private static boolean isAimBallisticsStable(NPCVirtualAim.State var0) {
      return var0 != null && var0.screenErrorPixels <= 12.0F && var0.errorDegrees <= 3.0F;
   }

   private static void updateDesiredAim(IsoPlayer var0, IsoMovingObject var1, NPCVirtualAim.State var2, long var3, boolean var5) {
      if (!var5 && var2.lastTargetPosAt > 0L) {
         float var6 = var1.getX() - var2.lastTargetX;
         float var7 = var1.getY() - var2.lastTargetY;
         if (Float.isFinite(var6) && Float.isFinite(var7)) {
            var2.sampledAimX += var6;
            var2.sampledAimY += var7;
            var2.smoothedAimX += var6;
            var2.smoothedAimY += var7;
         }

         float var8 = var1.getZ() - var2.lastTargetZ;
         if (Float.isFinite(var8)) {
            var2.sampledAimZ += var8;
            var2.smoothedAimZ += var8;
         }
      }

      updateTargetVelocity(var1, var2, var3, var5);
      var2.lastTargetZ = var1.getZ();
      boolean var12 = shouldHoldTransientDownTarget(var0, var1);
      boolean var13 = var2.holdingTransientDownTarget != var12;
      var2.holdingTransientDownTarget = var12;
      boolean var14 = var5
         || var13
         || var3 - var2.lastSampleAt >= 100L
         || !Float.isFinite(var2.sampledAimX)
         || !Float.isFinite(var2.sampledAimY)
         || !Float.isFinite(var2.sampledAimZ);
      if (var14) {
         Vector3 var9 = var2.desiredAimPoint;
         if (var12) {
            var9.set(var1.getX(), var1.getY(), var1.getZ() + aimHeightFor(var0, var1));
         } else if (!resolveTrackedAimPoint(var0, var1, var2, var9)) {
            var9.set(var1.getX(), var1.getY(), var1.getZ() + aimHeightFor(var0, var1));
         }

         Vector3 var10 = RangedCoverGeometry.muzzle(var0);
         if (!var12
            && !RangedCoverGeometry.clear(var0.getCell(), var10.x, var10.y, var10.z, var9.x, var9.y, var9.z, false, var0.getVehicle())
            && RangedCoverGeometry.aimPoint(var0, var1, var2.desiredAimPointNub)) {
            Vector3 var11 = var2.desiredAimPointNub;
            var9.set(var11.x, var11.y, var11.z);
         }

         sampleRawAimPoint(var2, var9.x, var9.y, var9.z, var3, var5);
         var2.lastSampleAt = var3;
      }

      advanceSmoothedAim(var0, var2, var3);
   }

   private static boolean shouldHoldTransientDownTarget(IsoPlayer var0, IsoMovingObject var1) {
      if (var0 != null && CombatTargetState.isTransientlyDown(var1)) {
         float var2 = var1.getX() - var0.getX();
         float var3 = var1.getY() - var0.getY();
         return var2 * var2 + var3 * var3 > 5.0625F;
      } else {
         return false;
      }
   }

   private static void updateTargetVelocity(IsoMovingObject var0, NPCVirtualAim.State var1, long var2, boolean var4) {
      if (var0 != null && var1 != null) {
         float var5 = var0.getX();
         float var6 = var0.getY();
         if (!var4 && var1.lastTargetPosAt > 0L && Float.isFinite(var1.lastTargetX) && Float.isFinite(var1.lastTargetY)) {
            float var7 = (float)(var2 - var1.lastTargetPosAt) / 1000.0F;
            if (!(var7 <= 0.008F) && !(var7 > 0.35F)) {
               float var8 = clamp((var5 - var1.lastTargetX) / var7, -6.0F, 6.0F);
               float var9 = clamp((var6 - var1.lastTargetY) / var7, -6.0F, 6.0F);
               var1.targetVelX = var1.targetVelX + (var8 - var1.targetVelX) * 0.35F;
               var1.targetVelY = var1.targetVelY + (var9 - var1.targetVelY) * 0.35F;
               var1.lastTargetX = var5;
               var1.lastTargetY = var6;
               var1.lastTargetPosAt = var2;
            } else {
               var1.lastTargetX = var5;
               var1.lastTargetY = var6;
               var1.lastTargetPosAt = var2;
            }
         } else {
            var1.lastTargetX = var5;
            var1.lastTargetY = var6;
            var1.targetVelX = 0.0F;
            var1.targetVelY = 0.0F;
            var1.lastTargetPosAt = var2;
         }
      }
   }

   private static void sampleRawAimPoint(NPCVirtualAim.State var0, float var1, float var2, float var3, long var4, boolean var6) {
      if (var0 != null && Float.isFinite(var1) && Float.isFinite(var2) && Float.isFinite(var3)) {
         var0.sampledAimX = var1;
         var0.sampledAimY = var2;
         var0.sampledAimZ = var3;
         if (var6 || !Float.isFinite(var0.smoothedAimX) || !Float.isFinite(var0.smoothedAimY) || !Float.isFinite(var0.smoothedAimZ)) {
            var0.smoothedAimX = var1;
            var0.smoothedAimY = var2;
            var0.smoothedAimZ = var3;
            var0.lastSmoothAt = var4;
         }
      }
   }

   private static void advanceSmoothedAim(IsoPlayer var0, NPCVirtualAim.State var1, long var2) {
      if (var0 != null && var1 != null && Float.isFinite(var1.sampledAimX) && Float.isFinite(var1.sampledAimY) && Float.isFinite(var1.sampledAimZ)) {
         float var4 = var1.lastSmoothAt > 0L ? (float)(var2 - var1.lastSmoothAt) / 1000.0F : 0.016F;
         var1.lastSmoothAt = var2;
         var4 = clamp(var4, 0.008F, 0.06F);
         float var5 = var1.targetVelX * 0.12F;
         float var6 = var1.targetVelY * 0.12F;
         float var7 = (float)Math.sqrt(var5 * var5 + var6 * var6);
         if (var7 > 0.35F) {
            float var8 = 0.35F / var7;
            var5 *= var8;
            var6 *= var8;
         }

         float var13 = var1.sampledAimX + var5;
         float var9 = var1.sampledAimY + var6;
         float var10 = var1.sampledAimZ;
         if (Float.isFinite(var1.smoothedAimX) && Float.isFinite(var1.smoothedAimY) && Float.isFinite(var1.smoothedAimZ)) {
            float var11 = smoothingAlpha(var4, 0.1F);
            var1.smoothedAimX = var1.smoothedAimX + (var13 - var1.smoothedAimX) * var11;
            var1.smoothedAimY = var1.smoothedAimY + (var9 - var1.smoothedAimY) * var11;
            var1.smoothedAimZ = var1.smoothedAimZ + (var10 - var1.smoothedAimZ) * var11;
         } else {
            var1.smoothedAimX = var13;
            var1.smoothedAimY = var9;
            var1.smoothedAimZ = var10;
         }

         setDesiredAimPoint(var0, var1, var1.smoothedAimX, var1.smoothedAimY, var1.smoothedAimZ);
      }
   }

   private static void setDesiredAimPoint(IsoPlayer var0, NPCVirtualAim.State var1, float var2, float var3, float var4) {
      if (Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4)) {
         if (isWithinDesiredAimDeadband(var1, var2, var3, var4)) {
            updateDesiredReticleCache(var0, var1);
         } else {
            var1.desiredWorldX = var2;
            var1.desiredWorldY = var3;
            var1.desiredWorldZ = var4;
            updateDesiredReticleCache(var0, var1);
         }
      }
   }

   private static boolean isWithinDesiredAimDeadband(NPCVirtualAim.State var0, float var1, float var2, float var3) {
      if (var0 != null && Float.isFinite(var0.desiredWorldX) && Float.isFinite(var0.desiredWorldY) && Float.isFinite(var0.desiredWorldZ)) {
         float var4 = var1 - var0.desiredWorldX;
         float var5 = var2 - var0.desiredWorldY;
         float var6 = var3 - var0.desiredWorldZ;
         return var4 * var4 + var5 * var5 <= 0.0016F && Math.abs(var6) <= 0.03F;
      } else {
         return false;
      }
   }

   private static boolean resolveTrackedAimPoint(IsoPlayer var0, IsoMovingObject var1, NPCVirtualAim.State var2, Vector3 var3) {
      if (var1 instanceof IsoGameCharacter && var2 != null && var3 != null) {
         try {
            CombatManager.getBoneWorldPos(var1, "Bip01_Head", var3);
            if (!isUsefulBonePoint(var1, var3)) {
               return false;
            } else {
               Vector3 var4 = var2.desiredAimPointNub;
               CombatManager.getBoneWorldPos(var1, "Bip01_HeadNub", var4);
               float var5 = var3.x;
               float var6 = var3.y;
               if (isUsefulBonePoint(var1, var4)) {
                  float var7 = 0.65F;
                  var5 = var3.x * var7 + var4.x * 0.35F;
                  var6 = var3.y * var7 + var4.y * 0.35F;
               }

               float var14 = var1.getX();
               float var8 = var1.getY();
               float var9 = var5 - var14;
               float var10 = var6 - var8;
               float var11 = (float)Math.sqrt(var9 * var9 + var10 * var10);
               if (var11 > 0.45F) {
                  float var12 = 0.45F / var11;
                  var5 = var14 + var9 * var12;
                  var6 = var8 + var10 * var12;
               }

               var3.set(var5, var6, var1.getZ() + aimHeightFor(var0, var1));
               return Float.isFinite(var3.x) && Float.isFinite(var3.y) && Float.isFinite(var3.z);
            }
         } catch (Throwable var13) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isUsefulBonePoint(IsoMovingObject var0, Vector3 var1) {
      if (var0 != null && var1 != null && Float.isFinite(var1.x) && Float.isFinite(var1.y) && Float.isFinite(var1.z)) {
         float var2 = var1.x - var0.getX();
         float var3 = var1.y - var0.getY();
         float var4 = var1.z - var0.getZ();
         float var5 = var2 * var2 + var3 * var3 + var4 * var4;
         return var5 > 1.0E-4F && var5 <= 2.25F;
      } else {
         return false;
      }
   }

   private static float aimHeightFor(IsoPlayer var0, IsoMovingObject var1) {
      if (CombatTargetState.isGroundAttackable(var1)) {
         return 0.22F;
      } else {
         if (var1 instanceof IsoGameCharacter) {
            try {
               return RangedCoverGeometry.aimHeight(var0, var1);
            } catch (Throwable var3) {
            }
         }

         return 0.495F;
      }
   }

   private static void moveAimPoint(NPCVirtualAim.State var0) {
      if (Float.isFinite(var0.desiredWorldX) && Float.isFinite(var0.desiredWorldY) && Float.isFinite(var0.desiredWorldZ)) {
         var0.worldX = var0.desiredWorldX;
         var0.worldY = var0.desiredWorldY;
         var0.worldZ = var0.desiredWorldZ;
      }
   }

   private static void updateAimError(IsoPlayer var0, NPCVirtualAim.State var1) {
      updateReticleCache(var0, var1);
      updateDesiredReticleCache(var0, var1);
      if (Float.isFinite(var1.reticleX) && Float.isFinite(var1.reticleY) && Float.isFinite(var1.desiredReticleX) && Float.isFinite(var1.desiredReticleY)) {
         float var2 = var1.desiredReticleX - var1.reticleX;
         float var3 = var1.desiredReticleY - var1.reticleY;
         float var4 = zoomFor(var0);
         var1.screenErrorPixels = (float)Math.sqrt(var2 * var2 + var3 * var3) / Math.max(0.1F, var4);
      } else {
         var1.screenErrorPixels = 999.0F;
      }

      if (Float.isFinite(var1.worldX) && Float.isFinite(var1.worldY) && Float.isFinite(var1.desiredWorldX) && Float.isFinite(var1.desiredWorldY)) {
         float var9 = var1.worldX - var0.getX();
         float var10 = var1.worldY - var0.getY();
         float var11 = var1.desiredWorldX - var0.getX();
         float var5 = var1.desiredWorldY - var0.getY();
         float var6 = (float)Math.sqrt(var9 * var9 + var10 * var10);
         float var7 = (float)Math.sqrt(var11 * var11 + var5 * var5);
         if (!(var6 < 0.01F) && !(var7 < 0.01F)) {
            float var8 = var9 / var6 * (var11 / var7) + var10 / var6 * (var5 / var7);
            var8 = clamp(var8, -1.0F, 1.0F);
            var1.errorDegrees = (float)Math.toDegrees(Math.acos(var8));
         } else {
            var1.errorDegrees = 90.0F;
         }
      } else {
         var1.errorDegrees = 90.0F;
      }
   }

   private static void updateDesiredScreen(IsoPlayer var0, NPCVirtualAim.State var1) {
      float var2 = zoomFor(var0);
      int var3 = playerIndexFor(var0);
      var1.desiredScreenX = var1.desiredReticleX / var2 + IsoCamera.getScreenLeft(var3);
      var1.desiredScreenY = var1.desiredReticleY / var2 + IsoCamera.getScreenTop(var3);
   }

   private static void updateCurrentScreen(IsoPlayer var0, NPCVirtualAim.State var1) {
      float var2 = zoomFor(var0);
      int var3 = playerIndexFor(var0);
      var1.screenX = var1.reticleX / var2 + IsoCamera.getScreenLeft(var3);
      var1.screenY = var1.reticleY / var2 + IsoCamera.getScreenTop(var3);
   }

   private static void updateReticleCache(IsoPlayer var0, NPCVirtualAim.State var1) {
      if (var0 != null && var1 != null && Float.isFinite(var1.worldX) && Float.isFinite(var1.worldY) && Float.isFinite(var1.worldZ)) {
         var1.reticleX = worldToReticleX(var0, var1.worldX, var1.worldY, var1.worldZ);
         var1.reticleY = worldToReticleY(var0, var1.worldX, var1.worldY, var1.worldZ);
         updateCurrentScreen(var0, var1);
      } else {
         if (var1 != null) {
            var1.reticleX = Float.NaN;
            var1.reticleY = Float.NaN;
            var1.screenX = Float.NaN;
            var1.screenY = Float.NaN;
         }
      }
   }

   private static void updateDesiredReticleCache(IsoPlayer var0, NPCVirtualAim.State var1) {
      if (var0 != null && var1 != null && Float.isFinite(var1.desiredWorldX) && Float.isFinite(var1.desiredWorldY) && Float.isFinite(var1.desiredWorldZ)) {
         var1.desiredReticleX = worldToReticleX(var0, var1.desiredWorldX, var1.desiredWorldY, var1.desiredWorldZ);
         var1.desiredReticleY = worldToReticleY(var0, var1.desiredWorldX, var1.desiredWorldY, var1.desiredWorldZ);
         updateDesiredScreen(var0, var1);
      } else {
         if (var1 != null) {
            var1.desiredReticleX = Float.NaN;
            var1.desiredReticleY = Float.NaN;
            var1.desiredScreenX = Float.NaN;
            var1.desiredScreenY = Float.NaN;
         }
      }
   }

   private static float worldToReticleX(IsoPlayer var0, float var1, float var2, float var3) {
      int var4 = playerIndexFor(var0);
      return IsoUtils.XToScreen(var1, var2, var3, 0) - IsoCamera.getOffX(var4);
   }

   private static float worldToReticleY(IsoPlayer var0, float var1, float var2, float var3) {
      int var4 = playerIndexFor(var0);
      return IsoUtils.YToScreen(var1, var2, var3, 0) - IsoCamera.getOffY(var4);
   }

   private static void writeBlackboard(Blackboard var0, IsoMovingObject var1, NPCVirtualAim.State var2) {
      if (var0 != null && var2 != null) {
         var0.set("ranged.crosshairActive", var2.active);
         var0.set("ranged.crosshairTarget", var1);
         var0.set("ranged.crosshairX", var2.worldX);
         var0.set("ranged.crosshairY", var2.worldY);
         var0.set("ranged.crosshairZ", var2.worldZ);
         var0.set("ranged.crosshairDesiredX", var2.desiredWorldX);
         var0.set("ranged.crosshairDesiredY", var2.desiredWorldY);
         var0.set("ranged.crosshairDesiredZ", var2.desiredWorldZ);
         var0.set("ranged.crosshairScreenError", var2.screenErrorPixels);
         var0.set("ranged.crosshairErrorDegrees", var2.errorDegrees);
         var0.set("ranged.crosshairUpdatedAt", var2.updatedAt);
         var0.set("ranged.crosshairState", var2.debugState != null ? var2.debugState : "aiming");
      }
   }

   private static void clearBlackboard(Blackboard var0) {
      if (var0 != null) {
         var0.set("ranged.crosshairActive", false);
         var0.remove("ranged.crosshairTarget");
         var0.remove("ranged.crosshairX");
         var0.remove("ranged.crosshairY");
         var0.remove("ranged.crosshairZ");
         var0.remove("ranged.crosshairDesiredX");
         var0.remove("ranged.crosshairDesiredY");
         var0.remove("ranged.crosshairDesiredZ");
         var0.remove("ranged.crosshairScreenError");
         var0.remove("ranged.crosshairErrorDegrees");
         var0.remove("ranged.crosshairState");
      }
   }

   private static void resetTargetTracking(NPCVirtualAim.State var0) {
      if (var0 != null) {
         var0.lastSampleAt = 0L;
         var0.lastSmoothAt = 0L;
         var0.lastTargetPosAt = 0L;
         var0.sampledAimX = Float.NaN;
         var0.sampledAimY = Float.NaN;
         var0.sampledAimZ = Float.NaN;
         var0.smoothedAimX = Float.NaN;
         var0.smoothedAimY = Float.NaN;
         var0.smoothedAimZ = Float.NaN;
         var0.lastTargetX = Float.NaN;
         var0.lastTargetY = Float.NaN;
         var0.lastTargetZ = Float.NaN;
         var0.targetVelX = 0.0F;
         var0.targetVelY = 0.0F;
         var0.holdingTransientDownTarget = false;
      }
   }

   private static NPCVirtualAim.State getOrCreate(IsoPlayer var0) {
      synchronized (STATES) {
         NPCVirtualAim.State var2 = STATES.get(var0);
         if (var2 == null) {
            var2 = new NPCVirtualAim.State();
            STATES.put(var0, var2);
         }

         return var2;
      }
   }

   private static NPCVirtualAim.State get(IsoPlayer var0) {
      if (var0 == null) {
         return null;
      } else {
         synchronized (STATES) {
            return STATES.get(var0);
         }
      }
   }

   private static boolean isUsable(NPCVirtualAim.State var0) {
      if (var0 != null && var0.active) {
         long var1 = System.currentTimeMillis();
         return var0.updatedAt > 0L
            && var1 - var0.updatedAt <= 1500L
            && Float.isFinite(var0.worldX)
            && Float.isFinite(var0.worldY)
            && Float.isFinite(var0.worldZ);
      } else {
         return false;
      }
   }

   private static int playerIndexFor(IsoPlayer var0) {
      try {
         return safePlayerIndex(IsoPlayer.getPlayerIndex(var0));
      } catch (Throwable var2) {
         return 0;
      }
   }

   private static int safePlayerIndex(int var0) {
      return var0 >= 0 && var0 < 4 ? var0 : 0;
   }

   private static float zoomFor(IsoPlayer var0) {
      try {
         float var1 = Core.getInstance().getZoom(playerIndexFor(var0));
         if (Float.isFinite(var1) && var1 > 0.0F) {
            return var1;
         }
      } catch (Throwable var2) {
      }

      return 1.0F;
   }

   private static String normalizeDebugState(String var0) {
      return var0 != null && !var0.isEmpty() ? var0 : "aiming";
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static float smoothingAlpha(float var0, float var1) {
      if (Float.isFinite(var0) && !(var0 <= 0.0F)) {
         float var2 = Math.max(0.001F, var1);
         return clamp(1.0F - (float)Math.exp(-var0 / var2), 0.0F, 1.0F);
      } else {
         return 0.0F;
      }
   }

   public static final class Snapshot {
      public final boolean active;
      public final boolean holdingTransientDownTarget;
      public final String state;
      public final long updatedAt;
      public final float worldX;
      public final float worldY;
      public final float worldZ;
      public final float desiredWorldX;
      public final float desiredWorldY;
      public final float desiredWorldZ;
      public final float screenX;
      public final float screenY;
      public final float desiredScreenX;
      public final float desiredScreenY;
      public final float screenErrorPixels;
      public final float errorDegrees;

      private Snapshot(
         boolean var1,
         boolean var2,
         String var3,
         long var4,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         float var14,
         float var15,
         float var16,
         float var17
      ) {
         this.active = var1;
         this.holdingTransientDownTarget = var2;
         this.state = var3 != null ? var3 : "aiming";
         this.updatedAt = var4;
         this.worldX = var6;
         this.worldY = var7;
         this.worldZ = var8;
         this.desiredWorldX = var9;
         this.desiredWorldY = var10;
         this.desiredWorldZ = var11;
         this.screenX = var12;
         this.screenY = var13;
         this.desiredScreenX = var14;
         this.desiredScreenY = var15;
         this.screenErrorPixels = var16;
         this.errorDegrees = var17;
      }
   }

   private static final class State {
      long pointEvidence;
      boolean active;
      boolean holdingTransientDownTarget;
      IsoMovingObject target;
      String debugState = "aiming";
      long updatedAt;
      long lastSampleAt;
      long lastSmoothAt;
      long lastBallisticsAt;
      long lastTargetPosAt;
      float reticleX = Float.NaN;
      float reticleY = Float.NaN;
      float desiredReticleX = Float.NaN;
      float desiredReticleY = Float.NaN;
      float worldX = Float.NaN;
      float worldY = Float.NaN;
      float worldZ = Float.NaN;
      float desiredWorldX = Float.NaN;
      float desiredWorldY = Float.NaN;
      float desiredWorldZ = Float.NaN;
      float screenX = Float.NaN;
      float screenY = Float.NaN;
      float desiredScreenX = Float.NaN;
      float desiredScreenY = Float.NaN;
      float screenErrorPixels = 999.0F;
      float errorDegrees = 90.0F;
      float sampledAimX = Float.NaN;
      float sampledAimY = Float.NaN;
      float sampledAimZ = Float.NaN;
      float smoothedAimX = Float.NaN;
      float smoothedAimY = Float.NaN;
      float smoothedAimZ = Float.NaN;
      float lastTargetX = Float.NaN;
      float lastTargetY = Float.NaN;
      float lastTargetZ = Float.NaN;
      float targetVelX;
      float targetVelY;
      final Vector2 desiredBodyForward2f = new Vector2();
      final Vector3 desiredAimPoint = new Vector3();
      final Vector3 desiredAimPointNub = new Vector3();

      NPCVirtualAim.Snapshot snapshot(IsoPlayer var1) {
         if (var1 != null) {
            NPCVirtualAim.updateAimError(var1, this);
         }

         return new NPCVirtualAim.Snapshot(
            this.active,
            this.holdingTransientDownTarget,
            this.debugState,
            this.updatedAt,
            this.worldX,
            this.worldY,
            this.worldZ,
            this.desiredWorldX,
            this.desiredWorldY,
            this.desiredWorldZ,
            this.screenX,
            this.screenY,
            this.desiredScreenX,
            this.desiredScreenY,
            this.screenErrorPixels,
            this.errorDegrees
         );
      }
   }
}
