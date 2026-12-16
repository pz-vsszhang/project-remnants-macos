package npcfw.safehouse;

import java.util.IdentityHashMap;
import java.util.Map;
import npcfw.tasks.NPCMoveTargets;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoDirections;
import zombie.iso.IsoObject;

public final class SafehouseSleepAnimationController {
   public static final String ANIMATION_VARIABLE = "NPCFWSleepAnim";
   public static final String DIRECTION_VARIABLE = "NPCFWSleepDirection";
   public static final String ENTRY_X_VARIABLE = "NPCFWSleepEntryX";
   public static final String ENTRY_Y_VARIABLE = "NPCFWSleepEntryY";
   public static final String ENTRY_Z_VARIABLE = "NPCFWSleepEntryZ";
   public static final String OFFSET_X_VARIABLE = "NPCFWSleepOffsetX";
   public static final String OFFSET_Y_VARIABLE = "NPCFWSleepOffsetY";
   private static final long ENTER_DURATION_MS = 1200L;
   private static final long EXIT_DURATION_MS = 1167L;
   private static final long FLOOR_SEAT_SETTLE_MS = 250L;
   private static final long FLOOR_SEAT_TIMEOUT_MS = 5000L;
   private static final long AWAKE_POSE_SETTLE_MS = 100L;
   private static final long WAKE_SEAT_SETTLE_MS = 400L;
   private static final long WAKE_STAND_TIMEOUT_MS = 3000L;
   private static final long FLOOR_SEAT_RETRY_MS = 500L;
   private static final Map<IsoPlayer, SafehouseSleepAnimationController.RuntimeState> RUNTIMES = new IdentityHashMap<>();

   private SafehouseSleepAnimationController() {
   }

   public static synchronized boolean start(IsoPlayer var0, SafehouseSleepSystem.SleepSpot var1, long var2) {
      if (isLiving(var0) && var1 != null) {
         SafehouseSleepAnimationController.RuntimeState var4 = runtime(var0);
         if (var4 != null) {
            if (var4.spotKey.equals(var1.key)) {
               return true;
            }

            clear(var0);
         }

         SafehouseSleepAnimationController.Alignment var5 = alignmentFor(var0, var1);
         if (var5 != null && nearStart(var0, var1, var5)) {
            SafehouseSleepAnimationController.RuntimeState var6 = new SafehouseSleepAnimationController.RuntimeState(var0, var1, var5, var2);
            RUNTIMES.put(var0, var6);
            prepareCharacter(var0, var6);
            if (var6.floor) {
               beginFloorSeat(var0, var6, var2, true);
            } else {
               setPhaseVariable(var0, "AwakeToAsleep");
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean startPreview(IsoPlayer var0, IsoObject var1, long var2) {
      return start(var0, SafehouseSleepSystem.previewSpot(var0, var1), var2);
   }

   public static synchronized SafehouseSleepAnimationController.Phase tick(IsoPlayer var0, long var1) {
      SafehouseSleepAnimationController.RuntimeState var3 = runtime(var0);
      if (var0 == null || var3 == null) {
         return SafehouseSleepAnimationController.Phase.INACTIVE;
      } else if (!isLiving(var0)) {
         clear(var0);
         return SafehouseSleepAnimationController.Phase.INACTIVE;
      } else {
         if (var3.phase != SafehouseSleepAnimationController.Phase.STANDING) {
            maintainCharacter(var0, var3);
         } else {
            NPCMovementUtil.stopMovement(var0);
         }

         if (var3.phase == SafehouseSleepAnimationController.Phase.SEATING) {
            if (var0.isSitOnGround() && var0.getVariableBoolean("SitGroundStarted")) {
               if (var3.floorSeatSettledAt == 0L) {
                  var3.floorSeatSettledAt = var1;
                  var3.captureSeatedAnchor(var0);
               }

               if (var1 - var3.floorSeatSettledAt >= 250L) {
                  var3.phase = SafehouseSleepAnimationController.Phase.AWAKE;
                  var3.phaseStartedAt = var1;
                  setPhaseVariable(var0, "Awake");
               }
            } else {
               if (var1 - var3.createdAt >= 5000L) {
                  finish(var0, var3, true);
                  return SafehouseSleepAnimationController.Phase.FAILED;
               }

               if (!var0.isSitOnGround() && var1 - var3.lastFloorSeatRequestAt >= 500L) {
                  beginFloorSeat(var0, var3, var1, false);
               }
            }
         } else if (var3.phase == SafehouseSleepAnimationController.Phase.AWAKE) {
            setDirection(var0, var3.directionX, var3.directionY);
            setPhaseVariable(var0, "Awake");
            if (var1 - var3.phaseStartedAt >= 100L) {
               var3.phase = SafehouseSleepAnimationController.Phase.ENTERING;
               var3.phaseStartedAt = var1;
               setPhaseVariable(var0, "AwakeToAsleep");
            }
         } else if (var3.phase == SafehouseSleepAnimationController.Phase.ENTERING) {
            float var4 = progress(var1, var3.phaseStartedAt, 1200L);
            float var5 = smoothStep(var4);
            setDirection(var0, lerp(var3.entryDirectionX, var3.directionX, var5), lerp(var3.entryDirectionY, var3.directionY, var5));
            moveCharacter(var0, lerp(var3.transitionX, var3.surfaceX, var5), lerp(var3.transitionY, var3.surfaceY, var5), var3.surfaceZ);
            setPhaseVariable(var0, "AwakeToAsleep");
            if (var4 >= 1.0F) {
               var3.phase = SafehouseSleepAnimationController.Phase.LYING;
               var3.phaseStartedAt = var1;
               moveCharacter(var0, var3.surfaceX, var3.surfaceY, var3.surfaceZ);
               setPhaseVariable(var0, "Asleep");
            }
         } else if (var3.phase == SafehouseSleepAnimationController.Phase.LYING) {
            setDirection(var0, var3.directionX, var3.directionY);
            moveCharacter(var0, var3.surfaceX, var3.surfaceY, var3.surfaceZ);
            setPhaseVariable(var0, "Asleep");
         } else if (var3.phase == SafehouseSleepAnimationController.Phase.EXITING) {
            float var8 = progress(var1, var3.phaseStartedAt, 1167L);
            float var10 = smoothStep(var8);
            setDirection(var0, lerp(var3.exitDirectionX, var3.entryDirectionX, var10), lerp(var3.exitDirectionY, var3.entryDirectionY, var10));
            moveCharacter(
               var0, lerp(var3.exitX, var3.transitionX, var10), lerp(var3.exitY, var3.transitionY, var10), lerp(var3.surfaceZ, var3.transitionZ, var10)
            );
            setPhaseVariable(var0, "AsleepToAwake");
            if (var8 >= 1.0F) {
               if (var3.bed) {
                  finish(var0, var3, false);
                  return SafehouseSleepAnimationController.Phase.INACTIVE;
               }

               var3.phase = SafehouseSleepAnimationController.Phase.WAKING_SEATED;
               var3.phaseStartedAt = var1;
               restoreSeatedPose(var0, var3);
            }
         } else if (var3.phase == SafehouseSleepAnimationController.Phase.WAKING_SEATED) {
            restoreSeatedPose(var0, var3);
            if (var1 - var3.phaseStartedAt >= 400L) {
               clearAnimationVariables(var0);
               releaseMovementLocks(var0, var3);

               try {
                  var0.setVariable("forceGetUp", true);
               } catch (Throwable var7) {
               }

               var3.phase = SafehouseSleepAnimationController.Phase.STANDING;
               var3.phaseStartedAt = var1;
            }
         } else if (var3.phase == SafehouseSleepAnimationController.Phase.STANDING) {
            boolean var9 = var3.floor ? var0.isSitOnGround() : var0.isSittingOnFurniture();
            if (!var9 || var1 - var3.phaseStartedAt >= 3000L) {
               finish(var0, var3, false);
               return SafehouseSleepAnimationController.Phase.INACTIVE;
            }

            try {
               var0.setVariable("forceGetUp", true);
            } catch (Throwable var6) {
            }
         }

         return var3.phase;
      }
   }

   public static synchronized boolean beginWake(IsoPlayer var0, long var1) {
      SafehouseSleepAnimationController.RuntimeState var3 = runtime(var0);
      if (var0 == null || var3 == null) {
         return false;
      } else if (var3.phase == SafehouseSleepAnimationController.Phase.EXITING) {
         return true;
      } else if (var3.phase != SafehouseSleepAnimationController.Phase.SEATING && var3.phase != SafehouseSleepAnimationController.Phase.AWAKE) {
         var3.phase = SafehouseSleepAnimationController.Phase.EXITING;
         var3.phaseStartedAt = var1;
         var3.exitX = var0.getX();
         var3.exitY = var0.getY();
         var3.exitDirectionX = var0.getForwardDirectionX();
         var3.exitDirectionY = var0.getForwardDirectionY();
         setPhaseVariable(var0, "AsleepToAwake");
         return true;
      } else {
         finish(var0, var3, true);
         return true;
      }
   }

   public static synchronized boolean isActive(IsoPlayer var0) {
      return runtime(var0) != null;
   }

   public static synchronized boolean isLying(IsoPlayer var0) {
      SafehouseSleepAnimationController.RuntimeState var1 = runtime(var0);
      return var1 != null && var1.phase == SafehouseSleepAnimationController.Phase.LYING;
   }

   public static synchronized SafehouseSleepAnimationController.Phase phase(IsoPlayer var0) {
      SafehouseSleepAnimationController.RuntimeState var1 = runtime(var0);
      return var1 != null ? var1.phase : SafehouseSleepAnimationController.Phase.INACTIVE;
   }

   public static synchronized void clear(IsoPlayer var0) {
      if (var0 != null) {
         SafehouseSleepAnimationController.RuntimeState var1 = runtime(var0);
         if (var1 == null) {
            clearAnimationVariables(var0);
         } else {
            finish(var0, var1, isLiving(var0));
         }
      }
   }

   private static void prepareCharacter(IsoPlayer var0, SafehouseSleepAnimationController.RuntimeState var1) {
      NPCMovementUtil.stopMovement(var0);
      NPCMovementUtil.exitCombatStance(var0);

      try {
         var0.setIgnoreMovement(true);
      } catch (Throwable var5) {
      }

      try {
         var0.setHideWeaponModel(true);
      } catch (Throwable var4) {
      }

      setDirection(var0, var1.entryDirectionX, var1.entryDirectionY);
      var0.blockTurning = true;

      try {
         var0.setBed(var1.furniture);
         if (var1.bed) {
            if (var1.furniture != null) {
               var1.furniture.setSatChair(false);
            }

            var0.setSitOnFurnitureObject(null);
            var0.setSittingOnFurniture(true);
         } else {
            var0.setSitOnFurnitureObject(var1.furniture);
         }
      } catch (Throwable var3) {
      }
   }

   private static void beginFloorSeat(IsoPlayer var0, SafehouseSleepAnimationController.RuntimeState var1, long var2, boolean var4) {
      if (var0 != null && var1 != null) {
         if (var4) {
            try {
               var0.clearVariable("SitGroundStarted");
            } catch (Throwable var8) {
            }
         }

         try {
            var0.clearVariable("forceGetUp");
         } catch (Throwable var7) {
         }

         try {
            var0.reportEvent("EventSitOnGround");
         } catch (Throwable var6) {
         }

         var1.lastFloorSeatRequestAt = var2;
      }
   }

   private static void maintainCharacter(IsoPlayer var0, SafehouseSleepAnimationController.RuntimeState var1) {
      NPCMovementUtil.stopMovement(var0);
      NPCMovementUtil.exitCombatStance(var0);

      try {
         var0.setIgnoreMovement(true);
      } catch (Throwable var4) {
      }

      try {
         var0.setHideWeaponModel(true);
      } catch (Throwable var3) {
      }

      var0.blockTurning = true;
   }

   private static void restoreSeatedPose(IsoPlayer var0, SafehouseSleepAnimationController.RuntimeState var1) {
      moveCharacter(var0, var1.transitionX, var1.transitionY, var1.transitionZ);
      setDirection(var0, var1.entryDirectionX, var1.entryDirectionY);

      try {
         var0.clearVariable("forceGetUp");
      } catch (Throwable var4) {
      }

      try {
         if (var1.floor) {
            var0.setSitOnGround(true);
         } else {
            if (var1.furniture != null) {
               var1.furniture.setSatChair(true);
            }

            var0.setSitOnFurnitureObject(var1.furniture);
            var0.setSittingOnFurniture(true);
         }
      } catch (Throwable var3) {
      }

      setPhaseVariable(var0, "Awake");
   }

   private static void releaseMovementLocks(IsoPlayer var0, SafehouseSleepAnimationController.RuntimeState var1) {
      try {
         var0.setIgnoreMovement(var1.originalIgnoreMovement);
      } catch (Throwable var3) {
      }

      var0.blockTurning = var1.originalBlockTurning;
   }

   private static void finish(IsoPlayer var0, SafehouseSleepAnimationController.RuntimeState var1, boolean var2) {
      RUNTIMES.remove(var0);
      boolean var3 = var1.floor;
      if (var2) {
         moveCharacter(var0, var1.entryX, var1.entryY, var1.entryZ);
      }

      if (var1.bed && var1.furniture != null) {
         try {
            var1.furniture.setSatChair(false);
         } catch (Throwable var11) {
         }
      }

      try {
         var0.setBed(var1.originalBed);
      } catch (Throwable var10) {
      }

      try {
         var0.setSitOnFurnitureObject(null);
      } catch (Throwable var9) {
      }

      try {
         var0.setSittingOnFurniture(false);
      } catch (Throwable var8) {
      }

      try {
         var0.setIgnoreMovement(var1.originalIgnoreMovement);
      } catch (Throwable var7) {
      }

      try {
         var0.setHideWeaponModel(var1.originalHideWeaponModel);
      } catch (Throwable var6) {
      }

      var0.blockTurning = var1.originalBlockTurning;
      clearAnimationVariables(var0);
      if (var3) {
         try {
            var0.setVariable("forceGetUp", true);
         } catch (Throwable var5) {
         }
      }
   }

   private static void clearAnimationVariables(IsoPlayer var0) {
      try {
         var0.clearVariable("NPCFWSleepAnim");
      } catch (Throwable var8) {
      }

      try {
         var0.clearVariable("NPCFWSleepDirection");
      } catch (Throwable var7) {
      }

      try {
         var0.clearVariable("NPCFWSleepEntryX");
      } catch (Throwable var6) {
      }

      try {
         var0.clearVariable("NPCFWSleepEntryY");
      } catch (Throwable var5) {
      }

      try {
         var0.clearVariable("NPCFWSleepEntryZ");
      } catch (Throwable var4) {
      }

      try {
         var0.clearVariable("NPCFWSleepOffsetX");
      } catch (Throwable var3) {
      }

      try {
         var0.clearVariable("NPCFWSleepOffsetY");
      } catch (Throwable var2) {
      }
   }

   private static void setPhaseVariable(IsoPlayer var0, String var1) {
      try {
         var0.setVariable("NPCFWSleepAnim", var1);
      } catch (Throwable var3) {
      }
   }

   private static void moveCharacter(IsoPlayer var0, float var1, float var2, float var3) {
      try {
         var0.setX(var1);
         var0.setY(var2);
         var0.setZ(var3);
         var0.setCurrentSquareFromPosition();
         var0.setMovingSquareNow();
      } catch (Throwable var5) {
      }
   }

   private static void setDirection(IsoPlayer var0, float var1, float var2) {
      float var3 = (float)Math.sqrt(var1 * var1 + var2 * var2);
      if (!(var3 < 0.001F)) {
         try {
            var0.setTargetAndCurrentDirection(var1 / var3, var2 / var3);
         } catch (Throwable var5) {
         }
      }
   }

   private static SafehouseSleepAnimationController.RuntimeState runtime(IsoPlayer var0) {
      return var0 != null ? RUNTIMES.get(var0) : null;
   }

   private static boolean nearStart(IsoPlayer var0, SafehouseSleepSystem.SleepSpot var1, SafehouseSleepAnimationController.Alignment var2) {
      if (var1.kind == SafehouseSleepSystem.Kind.BED) {
         return Math.round(var0.getZ()) == var1.approachZ
            && NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.approachX, var1.approachY) <= 0.122499995F;
      } else if (var1.kind == SafehouseSleepSystem.Kind.FLOOR) {
         return NPCMoveTargets.isOnTargetTile(var0, var1.approachX, var1.approachY, var1.approachZ);
      } else {
         IsoObject var3 = var0.getSitOnFurnitureObject();
         return var0.isSittingOnFurniture() && var3 != null && var1.furnitureParts.contains(var3);
      }
   }

   private static SafehouseSleepAnimationController.Alignment alignmentFor(IsoPlayer var0, SafehouseSleepSystem.SleepSpot var1) {
      if (var1.kind == SafehouseSleepSystem.Kind.BED) {
         IsoObject var7 = var1.furniture;
         if (var7 != null && var7.getSquare() != null) {
            float[] var9 = directionFor(SafehouseSleepSystem.bedFootFacing(var7));
            return new SafehouseSleepAnimationController.Alignment(
               var7, var7.getSquare().getX() + 0.5F, var7.getSquare().getY() + 0.5F, var7.getSquare().getZ(), var9[0], var9[1]
            );
         } else {
            return null;
         }
      } else if (var1.kind == SafehouseSleepSystem.Kind.FLOOR) {
         float var6 = var0.getForwardDirectionX();
         float var8 = var0.getForwardDirectionY();
         if (var6 * var6 + var8 * var8 < 0.01F) {
            var6 = 0.0F;
            var8 = 1.0F;
         }

         return new SafehouseSleepAnimationController.Alignment(null, var1.x + 0.5F, var1.y + 0.5F, var1.z, var6, var8);
      } else {
         IsoObject var2 = var0.getSitOnFurnitureObject();
         if (var2 == null || !var1.furnitureParts.contains(var2)) {
            var2 = var1.furniture;
         }

         if (var2 != null && var2.getSquare() != null) {
            float[] var3 = directionFor(variableString(var0, "NPCFWSleepDirection", "S"));
            float var4 = var0.getX() + variableFloat(var0, "NPCFWSleepOffsetX");
            float var5 = var0.getY() + variableFloat(var0, "NPCFWSleepOffsetY");
            return new SafehouseSleepAnimationController.Alignment(var2, var4, var5, var0.getZ(), var3[0], var3[1]);
         } else {
            return null;
         }
      }
   }

   private static String variableString(IsoPlayer var0, String var1, String var2) {
      try {
         String var3 = var0.getVariableString(var1);
         if (var3 != null && !var3.isEmpty()) {
            return var3;
         }
      } catch (Throwable var4) {
      }

      return var2;
   }

   private static float variableFloat(IsoPlayer var0, String var1) {
      return variableFloat(var0, var1, 0.0F);
   }

   private static float variableFloat(IsoPlayer var0, String var1, float var2) {
      try {
         return Float.parseFloat(variableString(var0, var1, Float.toString(var2)));
      } catch (Throwable var4) {
         return var2;
      }
   }

   private static float[] seatedDirection(IsoPlayer var0) {
      try {
         IsoDirections var1 = var0.getSitOnFurnitureDirection();
         if (var1 != null) {
            return directionFor(var1.name());
         }
      } catch (Throwable var2) {
      }

      return new float[]{var0.getForwardDirectionX(), var0.getForwardDirectionY()};
   }

   private static float[] directionFor(String var0) {
      if ("N".equalsIgnoreCase(var0)) {
         return new float[]{0.0F, -1.0F};
      } else if ("E".equalsIgnoreCase(var0)) {
         return new float[]{1.0F, 0.0F};
      } else {
         return "W".equalsIgnoreCase(var0) ? new float[]{-1.0F, 0.0F} : new float[]{0.0F, 1.0F};
      }
   }

   private static float progress(long var0, long var2, long var4) {
      if (var0 <= var2) {
         return 0.0F;
      } else {
         return var4 <= 0L ? 1.0F : Math.min(1.0F, (float)(var0 - var2) / (float)var4);
      }
   }

   private static float smoothStep(float var0) {
      float var1 = Math.max(0.0F, Math.min(1.0F, var0));
      return var1 * var1 * (3.0F - 2.0F * var1);
   }

   private static float lerp(float var0, float var1, float var2) {
      return var0 + (var1 - var0) * var2;
   }

   private static boolean isLiving(IsoPlayer var0) {
      try {
         return var0 != null && var0.isAlive() && !var0.isDead();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static final class Alignment {
      final IsoObject furniture;
      final float x;
      final float y;
      final float z;
      final float directionX;
      final float directionY;

      Alignment(IsoObject var1, float var2, float var3, float var4, float var5, float var6) {
         this.furniture = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         float var7 = (float)Math.sqrt(var5 * var5 + var6 * var6);
         this.directionX = var7 > 0.001F ? var5 / var7 : 0.0F;
         this.directionY = var7 > 0.001F ? var6 / var7 : 1.0F;
      }
   }

   public static enum Phase {
      INACTIVE,
      SEATING,
      AWAKE,
      ENTERING,
      LYING,
      EXITING,
      WAKING_SEATED,
      STANDING,
      FAILED;
   }

   private static final class RuntimeState {
      final String spotKey;
      final IsoObject furniture;
      final float surfaceX;
      final float surfaceY;
      final float surfaceZ;
      final float directionX;
      final float directionY;
      float transitionX;
      float transitionY;
      float transitionZ;
      final float entryX;
      final float entryY;
      final float entryZ;
      float entryDirectionX;
      float entryDirectionY;
      final boolean originalIgnoreMovement;
      final boolean originalHideWeaponModel;
      final boolean originalBlockTurning;
      final IsoObject originalBed;
      final boolean floor;
      final boolean bed;
      final long createdAt;
      SafehouseSleepAnimationController.Phase phase;
      long phaseStartedAt;
      long floorSeatSettledAt;
      long lastFloorSeatRequestAt;
      float exitX;
      float exitY;
      float exitDirectionX;
      float exitDirectionY;

      RuntimeState(IsoPlayer var1, SafehouseSleepSystem.SleepSpot var2, SafehouseSleepAnimationController.Alignment var3, long var4) {
         this.spotKey = var2.key;
         this.floor = var2.kind == SafehouseSleepSystem.Kind.FLOOR;
         this.bed = var2.kind == SafehouseSleepSystem.Kind.BED;
         this.createdAt = var4;
         this.furniture = var3.furniture;
         this.surfaceX = var3.x;
         this.surfaceY = var3.y;
         this.surfaceZ = var3.z;
         this.directionX = var3.directionX;
         this.directionY = var3.directionY;
         this.transitionX = var1.getX();
         this.transitionY = var1.getY();
         this.transitionZ = var1.getZ();
         boolean var6 = var2.kind != SafehouseSleepSystem.Kind.FLOOR && !NPCMoveTargets.isOnTargetTile(var1, var2.approachX, var2.approachY, var2.approachZ);
         float var7 = var6 ? var2.approachX : var1.getX();
         float var8 = var6 ? var2.approachY : var1.getY();
         float var9 = var6 ? var2.approachZ : var1.getZ();
         this.entryX = SafehouseSleepAnimationController.variableFloat(var1, "NPCFWSleepEntryX", var7);
         this.entryY = SafehouseSleepAnimationController.variableFloat(var1, "NPCFWSleepEntryY", var8);
         this.entryZ = SafehouseSleepAnimationController.variableFloat(var1, "NPCFWSleepEntryZ", var9);
         float[] var10 = SafehouseSleepAnimationController.seatedDirection(var1);
         this.entryDirectionX = var10[0];
         this.entryDirectionY = var10[1];
         this.phaseStartedAt = var4;
         this.originalIgnoreMovement = var1.getIgnoreMovement();
         this.originalHideWeaponModel = var1.isHideWeaponModel();
         this.originalBlockTurning = var1.blockTurning;
         this.originalBed = var1.getBed();
         this.phase = this.floor ? SafehouseSleepAnimationController.Phase.SEATING : SafehouseSleepAnimationController.Phase.ENTERING;
      }

      void captureSeatedAnchor(IsoPlayer var1) {
         this.transitionX = var1.getX();
         this.transitionY = var1.getY();
         this.transitionZ = var1.getZ();
         this.entryDirectionX = var1.getForwardDirectionX();
         this.entryDirectionY = var1.getForwardDirectionY();
      }
   }
}
