package npcfw.nav;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatTactics;
import npcfw.utils.NPCMovementUtil;
import zombie.GameTime;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;

public final class NavSpeedPolicy {
   private static final float RUNWAY_DISTANCE = 2.75F;
   private static final float STAIR_LOOKAHEAD_DISTANCE = 4.75F;
   private static final float STAIR_SAMPLE_STEP = 0.2F;
   private static final float SHARP_TURN_DOT = 0.82F;
   private static final float STAIR_RUN_CENTER_TOLERANCE = 0.18F;
   private static final float STAIR_RUN_AXIS_DOT = 0.94F;
   private static final float DESCENT_DIRECTION_DOT = 0.55F;
   private static final long TURN_WALK_HOLD_MS = 650L;
   private static final long DESCENT_WALK_HOLD_MS = 900L;
   private static final long PRECISION_CACHE_MS = 40L;
   private static final float FAST_FORWARD_MULTIPLIER = 1.25F;
   private static final float FOLLOW_SPEED_MATCH_DISTANCE_SQ = 25.0F;
   private static final float CQB_SPEED_MATCH_DISTANCE_SQ = 25.0F;
   private static final Map<IsoPlayer, NavSpeedPolicy.State> STATES = Collections.synchronizedMap(new WeakHashMap<>());

   private NavSpeedPolicy() {
   }

   public static void combatDestination(IsoPlayer var0, float var1, float var2) {
      if (var0 != null) {
         NavSpeedPolicy.State var3 = stateFor(var0);
         var3.combatX = var1;
         var3.combatY = var2;
         var3.combatUntilMs = System.currentTimeMillis() + 150L;
         var3.hasPrecisionSample = false;
      }
   }

   public static void clearCombatTravel(IsoPlayer var0) {
      if (var0 != null) {
         NavSpeedPolicy.State var1 = STATES.get(var0);
         if (var1 != null) {
            var1.combatUntilMs = 0L;
            var1.hasPrecisionSample = false;
         }
      }
   }

   public static float combatProbeDistance(float var0) {
      return Math.max(0.65F, Math.min(1.25F, var0));
   }

   public static boolean allowRunning(IsoPlayer var0, Vector2 var1, boolean var2) {
      Vector2 var3 = normalized(var1);
      if (var0 != null && var3 != null) {
         long var4 = System.currentTimeMillis();
         NavSpeedPolicy.State var6 = stateFor(var0);
         boolean var7 = var4 < var6.combatUntilMs;
         boolean var8 = var6.hasDirection && isSharpTurn(var6.lastDirectionX, var6.lastDirectionY, var3.x, var3.y);
         if (shouldHoldTurn(var8, requiresPrecision(var0, var3))) {
            var6.walkUntilMs = Math.max(var6.walkUntilMs, var4 + (var7 ? 150L : 650L));
         }

         var6.lastDirectionX = var3.x;
         var6.lastDirectionY = var3.y;
         var6.hasDirection = true;
         var6.reason = "not_requested";
         if (!var2) {
            return false;
         } else if (isTimeAccelerated()) {
            var6.reason = "time_accelerated";
            return false;
         } else if (var7 && var0.getStats() != null && var0.getStats().get(CharacterStat.ENDURANCE) <= 0.15F) {
            var6.reason = "low_endurance";
            return false;
         } else {
            boolean var9 = PlayerAvoidanceSteering.isPrecisionSteering(var0);
            if (var9) {
               var6.walkUntilMs = Math.max(var6.walkUntilMs, var4 + (var7 ? 150L : 650L));
            }

            if (var7 && isStairSafetyZone(var0, var3)) {
               var6.reason = "stair_aim_walk";
               return false;
            } else if (!var9 && canRunOnCenteredStair(var0, var3)) {
               return true;
            } else if (var4 < var6.walkUntilMs) {
               var6.reason = var9 ? "player_avoidance" : "precision_turn";
               return false;
            } else {
               boolean var10 = requiresPrecision(var0, var3);
               if (var10 && !var7) {
                  var6.walkUntilMs = Math.max(var6.walkUntilMs, var4 + 150L);
               }

               var6.reason = var10 ? var6.precisionReason : "running";
               return !var10;
            }
         }
      } else {
         return false;
      }
   }

   public static boolean apply(IsoPlayer var0, Vector2 var1, boolean var2) {
      if (var0 == null) {
         return false;
      } else {
         boolean var3 = allowRunning(var0, var1, var2);
         AIBrainPlayerControlVars var4 = NPCMovementUtil.getVars(var0);
         if (var4 != null) {
            var4.running = var3;
         }

         if (!var3) {
            forceWalk(var0, var4);
         }

         return var3;
      }
   }

   public static boolean isStairSafetyZone(IsoPlayer var0, Vector2 var1) {
      Vector2 var2 = normalized(var1);
      return var0 != null && var2 != null && hasStairAhead(var0, var2);
   }

   public static void forceWalk(IsoPlayer var0) {
      if (var0 != null) {
         forceWalk(var0, NPCMovementUtil.getVars(var0));
      }
   }

   public static void holdWalk(IsoPlayer var0, long var1) {
      NavSpeedPolicy.State var3 = stateFor(var0);
      var3.walkUntilMs = Math.max(var3.walkUntilMs, System.currentTimeMillis() + var1);
      forceWalk(var0);
   }

   public static boolean matchFollowerSpeed(IsoPlayer var0, IsoMovingObject var1) {
      if (var0 != null && var1 instanceof IsoPlayer) {
         IsoPlayer var2 = (IsoPlayer)var1;
         Blackboard var3 = CombatTactics.blackboard(var0);
         boolean var4 = CQBMode.isEnabled(var0);
         if (!var4 && var3 != null && var3.getBool("inCombat", false)) {
            return false;
         } else {
            boolean var5 = CQBMode.usesTacticalSneak(var0, var2);
            boolean var6 = var4 ? var0.isJustMoved() && var2.isJustMoved() : hasMovementIntent(var0) && hasMovementIntent(var2);
            if (var6
               && NavGrid.levelOf(var0) == NavGrid.levelOf(var2)
               && var0.isRunning() == var2.isRunning()
               && var0.isSprinting() == var2.isSprinting()
               && (var0.isAiming() == var2.isAiming() || var5)
               && (var0.isSneaking() == var2.isSneaking() || var5)) {
               float var7 = var0.getX() - var2.getX();
               float var8 = var0.getY() - var2.getY();
               float var9 = var4 ? 25.0F : 25.0F;
               boolean var10 = !var4 && var3 != null && var3.getBool("follow.slotActive", false);
               float var11 = var10 ? var3.getFloat("follow.slotX", var0.getX()) - var0.getX() : 0.0F;
               float var12 = var10 ? var3.getFloat("follow.slotY", var0.getY()) - var0.getY() : 0.0F;
               if (var10 ? !(var11 * var11 + var12 * var12 > 16.0F) : !(var7 * var7 + var8 * var8 > var9)) {
                  float var13 = var2.getVariableFloat("WalkSpeed", Float.NaN);
                  if (Float.isFinite(var13) && !(var13 <= 0.0F)) {
                     float var14 = var5
                        ? CQBMode.formationPaceScale(var0, var2)
                        : (var10 ? normalFollowerPace(var11 * var3.getFloat("follow.forwardX", 0.0F) + var12 * var3.getFloat("follow.forwardY", 0.0F)) : 1.0F);
                     float var15 = var13 * var14;
                     var0.setVariable("WalkSpeed", var15);
                     if (var0.isAiming()) {
                        float var16 = var2.isAiming()
                           ? var2.getVariableFloat("StrafeSpeed", Float.NaN)
                           : vanillaStrafeSpeed(var15, var0.getPerkLevel(Perks.Nimble));
                        if (Float.isFinite(var16) && var16 > 0.0F) {
                           var0.setVariable("StrafeSpeed", var16);
                        }
                     }

                     float var17 = var2.getVariableFloat("RunSpeed", var13);
                     if (Float.isFinite(var17) && var17 > 0.0F) {
                        var0.setVariable("RunSpeed", var17 * (var10 ? var14 : 1.0F));
                     }

                     return true;
                  } else {
                     return false;
                  }
               } else {
                  return false;
               }
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static float normalFollowerPace(float var0) {
      return !Float.isFinite(var0) ? 1.0F : Math.max(0.45F, Math.min(1.15F, 1.0F + var0 * (var0 < 0.0F ? 0.6F : 0.15F)));
   }

   private static boolean hasMovementIntent(IsoPlayer var0) {
      if (var0 != null && var0.playerMoveDir != null) {
         float var1 = var0.playerMoveDir.x;
         float var2 = var0.playerMoveDir.y;
         return Float.isFinite(var1) && Float.isFinite(var2) && var1 * var1 + var2 * var2 > 1.0E-6F;
      } else {
         return false;
      }
   }

   public static float vanillaStrafeSpeed(float var0, int var1) {
      if (Float.isFinite(var0) && !(var0 <= 0.0F)) {
         float var2 = Math.min(0.9F + var1 / 10.0F, 1.5F) * Math.min(var0 * 2.5F, 1.0F);
         return Math.max(var2, 0.48F) * 0.8F;
      } else {
         return Float.NaN;
      }
   }

   public static void enforce(IsoPlayer var0) {
      if (var0 != null && var0.playerMoveDir != null) {
         Vector2 var1 = normalized(var0.playerMoveDir);
         if (var1 != null) {
            NavSpeedPolicy.State var2 = stateFor(var0);
            long var3 = System.currentTimeMillis();
            if (shouldBrakeForDescent(var0, var1, var2)) {
               var2.walkUntilMs = Math.max(var2.walkUntilMs, var3 + 900L);
               forceWalk(var0);
            } else {
               AIBrainPlayerControlVars var5 = NPCMovementUtil.getVars(var0);
               apply(var0, var1, var5 != null && var5.running);
            }
         }
      }
   }

   public static boolean requiresPrecision(IsoPlayer var0, Vector2 var1) {
      Vector2 var2 = normalized(var1);
      if (var0 != null && var2 != null) {
         NavSpeedPolicy.State var3 = stateFor(var0);
         long var4 = System.currentTimeMillis();
         if (PlayerAvoidanceSteering.isPrecisionSteering(var0)) {
            var3.precisionReason = "player_avoidance";
            rememberPrecision(var3, var2, var4, true);
            return true;
         } else if (var3.hasPrecisionSample
            && var4 - var3.precisionSampleMs <= 40L
            && var3.precisionDirectionX * var2.x + var3.precisionDirectionY * var2.y > 0.995F) {
            return var3.precisionResult;
         } else if (isStairSafetyZone(var0, var2)) {
            var3.precisionReason = "stairs";
            rememberPrecision(var3, var2, var4, true);
            return true;
         } else {
            int var6 = NavGrid.levelOf(var0);
            boolean var7 = var4 < var3.combatUntilMs;
            float var8 = var7 ? (float)Math.hypot(var3.combatX - var0.getX(), var3.combatY - var0.getY()) : 2.75F;
            float var9 = var7 ? combatProbeDistance(var8) : 2.75F;
            float var10 = var0.getX() + var2.x * var9;
            float var11 = var0.getY() + var2.y * var9;
            boolean var12 = var7
               ? var8 <= 0.65F || !NavPath.corridorWalkable(var0.getX(), var0.getY(), var10, var11, var6)
               : !NavPath.lineWalkable(var0.getX(), var0.getY(), var10, var11, var6);
            var3.precisionReason = var7 && var8 <= 0.65F ? "arrival" : "geometry";
            rememberPrecision(var3, var2, var4, var12);
            return var12;
         }
      } else {
         return true;
      }
   }

   public static boolean canSteer(IsoPlayer var0, Vector2 var1, float var2) {
      Vector2 var3 = normalized(var1);
      if (var0 != null && var3 != null && !(var2 <= 0.0F)) {
         int var4 = NavGrid.levelOf(var0);
         float var5 = var0.getX() + var3.x * var2;
         float var6 = var0.getY() + var3.y * var2;
         return NavPath.lineWalkable(var0.getX(), var0.getY(), var5, var6, var4)
            ? true
            : NavPath.lineEndsAtClimbableFence(var0.getX(), var0.getY(), var5, var6, var4);
      } else {
         return false;
      }
   }

   public static boolean isSharpTurn(float var0, float var1, float var2, float var3) {
      Vector2 var4 = normalized(new Vector2(var0, var1));
      Vector2 var5 = normalized(new Vector2(var2, var3));
      return var4 != null && var5 != null ? var4.x * var5.x + var4.y * var5.y < 0.82F : false;
   }

   public static boolean shouldHoldTurn(boolean var0, boolean var1) {
      return var0 && var1;
   }

   private static boolean hasStairAhead(IsoPlayer var0, Vector2 var1) {
      int var2 = NavGrid.levelOf(var0);
      int var3 = Integer.MIN_VALUE;
      int var4 = Integer.MIN_VALUE;

      for (float var5 = 0.0F; var5 <= 4.75F; var5 += 0.2F) {
         int var6 = floorTile(var0.getX() + var1.x * var5);
         int var7 = floorTile(var0.getY() + var1.y * var5);
         if (var6 != var3 || var7 != var4) {
            var3 = var6;
            var4 = var7;
            if (isStairSafetySquare(var6, var7, var2)) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean isStairSafetySquare(int var0, int var1, int var2) {
      for (int var3 = -1; var3 <= 1; var3++) {
         for (int var4 = -1; var4 <= 1; var4++) {
            IsoGridSquare var5 = NavGrid.getSquare(var0 + var4, var1 + var3, var2);
            if (var5 != null && NavGrid.staircaseTopForSurface(var5) != null) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean shouldBrakeForDescent(IsoPlayer var0, Vector2 var1, NavSpeedPolicy.State var2) {
      IsoGridSquare var3 = var0.getCurrentSquare();
      IsoGridSquare var4 = NavGrid.stairDown(var3);
      if (var4 == null) {
         var2.brakedLandingKey = Long.MIN_VALUE;
         return false;
      } else {
         float var5 = var4.getX() + 0.5F - var0.getX();
         float var6 = var4.getY() + 0.5F - var0.getY();
         Vector2 var7 = normalized(new Vector2(var5, var6));
         if (var7 != null && !(var1.x * var7.x + var1.y * var7.y < 0.55F)) {
            long var8 = landingKey(var3);
            if (var2.brakedLandingKey == var8) {
               return false;
            } else {
               var2.brakedLandingKey = var8;
               return true;
            }
         } else {
            return false;
         }
      }
   }

   private static boolean canRunOnCenteredStair(IsoPlayer var0, Vector2 var1) {
      IsoGridSquare var2 = var0.getCurrentSquare();
      if (var2 != null && var2.HasStairs()) {
         IsoGridSquare var3 = NavGrid.staircaseTopForSurface(var2);
         if (var3 == null) {
            return false;
         } else if (var3.HasStairsNorth()) {
            return Math.abs(var0.getX() - (var3.getX() + 0.5F)) <= 0.18F && Math.abs(var1.y) >= 0.94F;
         } else {
            return !var3.HasStairsWest() ? false : Math.abs(var0.getY() - (var3.getY() + 0.5F)) <= 0.18F && Math.abs(var1.x) >= 0.94F;
         }
      } else {
         return false;
      }
   }

   private static void forceWalk(IsoPlayer var0, AIBrainPlayerControlVars var1) {
      if (var1 != null) {
         var1.running = false;
      }

      clearRunFlags(var0);
   }

   private static void clearRunFlags(IsoPlayer var0) {
      try {
         var0.setRunning(false);
      } catch (Throwable var6) {
      }

      try {
         var0.setSprinting(false);
      } catch (Throwable var5) {
      }

      try {
         var0.setPathfindRunning(false);
      } catch (Throwable var4) {
      }

      try {
         var0.setForceRun(false);
      } catch (Throwable var3) {
      }

      try {
         var0.setForceSprint(false);
      } catch (Throwable var2) {
      }
   }

   private static NavSpeedPolicy.State stateFor(IsoPlayer var0) {
      synchronized (STATES) {
         NavSpeedPolicy.State var2 = STATES.get(var0);
         if (var2 == null) {
            var2 = new NavSpeedPolicy.State();
            STATES.put(var0, var2);
         }

         return var2;
      }
   }

   private static void rememberPrecision(NavSpeedPolicy.State var0, Vector2 var1, long var2, boolean var4) {
      var0.precisionDirectionX = var1.x;
      var0.precisionDirectionY = var1.y;
      var0.precisionSampleMs = var2;
      var0.precisionResult = var4;
      var0.hasPrecisionSample = true;
   }

   private static Vector2 normalized(Vector2 var0) {
      if (var0 != null && Float.isFinite(var0.x) && Float.isFinite(var0.y)) {
         float var1 = var0.x * var0.x + var0.y * var0.y;
         if (var1 <= 1.0E-6F) {
            return null;
         } else {
            float var2 = 1.0F / (float)Math.sqrt(var1);
            return new Vector2(var0.x * var2, var0.y * var2);
         }
      } else {
         return null;
      }
   }

   private static long landingKey(IsoGridSquare var0) {
      if (var0 == null) {
         return Long.MIN_VALUE;
      } else {
         long var1 = 17L;
         var1 = var1 * 31L + var0.getX();
         var1 = var1 * 31L + var0.getY();
         return var1 * 31L + var0.getZ();
      }
   }

   private static int floorTile(float var0) {
      return (int)Math.floor(var0);
   }

   private static boolean isTimeAccelerated() {
      try {
         return GameTime.getInstance().getTrueMultiplier() > 1.25F;
      } catch (Throwable var1) {
         return false;
      }
   }

   public static String runReason(IsoPlayer var0) {
      return stateFor(var0).reason;
   }

   private static final class State {
      String reason = "idle";
      String precisionReason = "geometry";
      float combatX;
      float combatY;
      long combatUntilMs;
      float lastDirectionX;
      float lastDirectionY;
      boolean hasDirection;
      long walkUntilMs;
      long brakedLandingKey = Long.MIN_VALUE;
      float precisionDirectionX;
      float precisionDirectionY;
      long precisionSampleMs;
      boolean precisionResult;
      boolean hasPrecisionSample;
   }
}
