package npcfw.ai.combat;

import npcfw.ai.bt.Blackboard;
import npcfw.core.SelfCareCoordinator;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import org.json.JSONObject;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.types.HandWeapon;

public final class CombatSurvival {
   private CombatSurvival() {
   }

   public static CombatSurvival.State assess(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      CombatSurvival.State var5 = var4.survival;
      if (var5.assessedAt == var2) {
         return var5;
      } else {
         var5.assessedAt = var2;
         var5.health = CombatTactics.healthFraction(var0);
         var5.endurance = var0.getStats() == null ? 1.0F : var0.getStats().get(CharacterStat.ENDURANCE);
         var5.fatigue = var0.getStats() == null ? 0.0F : var0.getStats().get(CharacterStat.FATIGUE);
         if (var2 >= var5.woundScanAt || var5.health < var5.previousHealth) {
            var5.bleeding = SelfCareCoordinator.hasUntreatedBleeding(var0);
            var5.woundScanAt = var2 + 250L;
         }

         var5.previousHealth = var5.health;
         var5.ready = CombatTactics.weaponReady(var0);
         var5.pressure = var4.pressure.value(var2);
         var5.immediate = false;
         var5.closestZombie = Float.POSITIVE_INFINITY;
         var5.armedThreats = 0;
         var5.danger = null;
         long var6 = var4.pressure.active(var2) ? var4.pressure.lastAt : 0L;
         var6 = var6 * 31L + (var5.bleeding ? 1 : 0);

         for (CombatTactics.Contact var9 : var4.contacts) {
            if (known(var9, var2)) {
               if (var9.target instanceof IsoZombie) {
                  float var10 = (float)Math.hypot(var9.x - var0.getX(), var9.y - var0.getY());
                  if (var10 < var5.closestZombie && reachableContact(var0, var9, var0.getX(), var0.getY())) {
                     var5.closestZombie = var10;
                     if (var10 <= 2.0F) {
                        var5.immediate = true;
                        var5.danger = var9;
                     }
                  }
               } else if (var9.armed) {
                  var5.armedThreats++;
                  var6 = var6 * 31L + System.identityHashCode(var9) + (int)(var9.x * 2.0F) * 17 + (int)(var9.y * 2.0F);
                  var6 = var6 * 31L + Float.floatToIntBits(var9.z + var9.muzzleHeight);
                  if (var5.danger == null || !var5.immediate && var9 == var4.selected) {
                     var5.danger = var9;
                  }
               } else if (var9.visible
                  && var9.target instanceof IsoPlayer
                  && reachableContact(var0, var9, var0.getX(), var0.getY())
                  && Math.hypot(var9.x - var0.getX(), var9.y - var0.getY()) <= 1.3F) {
                  var5.immediate = true;
                  var5.danger = var9;
               }
            }
         }

         if (var5.danger == null && var4.pressure.active(var2)) {
            var5.danger = var4.pressure.direction;
         }

         boolean var13 = var6 != var5.geometrySignature
            || var5.geometryCrouch != var0.isSneaking()
            || var5.geometryZ != var0.getZ()
            || CombatTactics.distanceSq(var0.getX(), var0.getY(), var5.geometryX, var5.geometryY) > 0.0625F;
         if (var2 >= var5.geometryAt || var13) {
            var5.protection = protection(var0, var1, var0.getX(), var0.getY(), var0.isSneaking(), var2);
            var5.geometryAt = var2 + 200L;
            var5.geometrySignature = var6;
            var5.geometryX = var0.getX();
            var5.geometryY = var0.getY();
            var5.geometryCrouch = var0.isSneaking();
            var5.geometryZ = var0.getZ();
         }

         var5.protectedHere = var5.protection >= 0.3F;
         var5.exposed = !var5.protectedHere && (var5.armedThreats > 0 || var4.pressure.active(var2));
         var5.seekSafety = needsSafety(
            CombatProfile.courage(var0),
            var5.health,
            var5.endurance,
            var5.bleeding,
            var5.exposed,
            var5.immediate,
            var4.pressure.urgent(var2),
            var5.armedThreats,
            var5.ready
         );
         boolean var14 = var5.protectedHere && !var5.immediate && var5.closestZombie > 5.0F && var5.pressure < 0.2F;
         if (var14) {
            if (var5.safeSince == 0L) {
               var5.safeSince = var2;
            }
         } else {
            var5.safeSince = 0L;
         }

         if (var4.withdrawalThreat != null
            && var5.ready
            && !var5.immediate
            && (
               var14 && var2 - var5.safeSince >= 1500L
                  || var5.protectedHere && !var4.pressure.urgent(var2) && var2 >= var4.pressure.holdUntil && var2 - var4.withdrawalAt >= 1500L
                  || !known(var4.withdrawalThreat, var2)
            )) {
            var4.withdrawalThreat = null;
            var4.withdrawalStopped = false;
            var5.releaseReason = "withdrawal_reassessed";
         }

         var5.mode = var5.seekSafety
            ? CombatSurvival.Mode.SEEK_SAFETY
            : (var5.bleeding ? CombatSurvival.Mode.RECOVER : (!var5.ready ? CombatSurvival.Mode.RECOVER : CombatSurvival.Mode.ENGAGE));
         var5.reason = var5.immediate
            ? "close_attack"
            : (
               var5.seekSafety
                  ? (
                     var5.health <= 0.25F
                        ? "critical_health"
                        : (
                           var5.bleeding
                              ? "bleeding_exposed"
                              : (
                                 var5.endurance < 0.2F
                                    ? "exhausted_exposed"
                                    : (var5.health < CombatProfile.courage(var0).exposedHealth ? "injured_exposed" : "outgunned_under_fire")
                              )
                        )
                  )
                  : (var5.bleeding ? "bleeding_sheltered" : (!var5.ready ? "weapon_unready" : "useful_defense"))
            );
         return var5;
      }
   }

   public static boolean needsSafety(
      CombatProfile.Courage var0, float var1, float var2, boolean var3, boolean var4, boolean var5, boolean var6, int var7, boolean var8
   ) {
      return var5 || var4 && (var1 <= 0.25F || var1 < var0.exposedHealth || var2 < 0.2F || var3 || var6 && (var7 >= 2 || !var8));
   }

   private static boolean known(CombatTactics.Contact var0, long var1) {
      return var0 != null
         && var0.confirmed
         && var1 <= Math.max(var0.expiresAt, var0.alertUntil)
         && (!(var0.target instanceof IsoGameCharacter) || !((IsoGameCharacter)var0.target).isDead());
   }

   public static float protection(IsoPlayer var0, Blackboard var1, float var2, float var3, boolean var4, long var5) {
      CombatTactics.Context var7 = CombatTactics.get(var1);
      float var8 = 1.0F;

      for (CombatTactics.Contact var10 : var7.contacts) {
         if (known(var10, var5) && var10.armed) {
            var8 = Math.min(var8, protectionFrom(var0, var10, var2, var3, var4, var7.survival.bleeding));
            if (var8 == 0.0F) {
               return 0.0F;
            }
         }
      }

      if (var7.pressure.active(var5)) {
         var8 = Math.min(var8, protectionFrom(var0, var7.pressure.direction, var2, var3, var4, var7.survival.bleeding));
      }

      return var8;
   }

   private static float protectionFrom(IsoPlayer var0, CombatTactics.Contact var1, float var2, float var3, boolean var4, boolean var5) {
      if (!var5) {
         return RangedPositioning.protection(var0, var1, var2, var3, var4);
      } else {
         float var6 = (float)Math.hypot(var2 - var1.x, var3 - var1.y);
         float var7 = var6 > 0.01F ? -(var3 - var1.y) / var6 : 1.0F;
         float var8 = var6 > 0.01F ? (var2 - var1.x) / var6 : 0.0F;
         float var9 = CombatTactics.distanceSq(var0.getX(), var0.getY(), var2, var3) < 1.0E-6F
            ? var0.getZ()
            : NavGrid.surfaceHeight(var2, var3, NavGrid.levelOf(var0));
         float var10 = 1.0F;

         for (int var11 = 0; var11 < 7; var11++) {
            boolean var12 = var11 == 2 || var11 == 4 || var11 == 6;
            float var13 = var11 < 3 ? 0.0F : (var11 < 5 ? -1.0F : 1.0F) * (var12 ? 0.09F : 0.18F);
            float var14 = var11 == 0 ? (var4 ? 0.25F : 0.3F) : (var12 ? (var4 ? 0.46F : 0.73F) : (var4 ? 0.34F : 0.55F));
            RangedCoverGeometry.Hit var15 = RangedCoverGeometry.trace(
               var0.getCell(), var1.x, var1.y, var1.z + var1.muzzleHeight, var2 + var7 * var13, var3 + var8 * var13, var9 + var14, false, null
            );
            if (var15.unknown || !var15.blocked) {
               return 0.0F;
            }

            var10 = Math.min(var10, var15.protection);
         }

         return var10;
      }
   }

   public static boolean canAdvance(IsoPlayer var0, Blackboard var1, long var2) {
      CombatSurvival.State var4 = assess(var0, var1, var2);
      return !var4.seekSafety
         && !var4.bleeding
         && var4.health > Math.max(0.25F, CombatProfile.courage(var0).exposedHealth)
         && var4.endurance >= 0.3F
         && var4.fatigue < 0.75F
         && var4.ready
         && var4.closestZombie > 3.0F;
   }

   public static boolean canBandage(CombatSurvival.State var0, long var1) {
      return var0.bleeding
         && var0.safeSince > 0L
         && var1 - var0.safeSince >= 1000L
         && var0.protection >= 0.3F
         && !var0.immediate
         && var0.closestZombie > 5.0F
         && var0.pressure < 0.2F;
   }

   public static boolean care(IsoPlayer var0, Blackboard var1, long var2) {
      CombatSurvival.State var4 = assess(var0, var1, var2);
      CombatTactics.Context var5 = CombatTactics.get(var1);
      boolean var6 = canBandage(var4, var2)
         && CombatTactics.autonomous(var0)
         && !CombatTactics.incapacitated(var0)
         && !var5.fire.pending
         && var5.recovery.token == 0L
         && !var0.isPerformingAttackAnimation();
      boolean var7 = SelfCareCoordinator.tickCombatBandage(var0, var6);
      var4.treatment = SelfCareCoordinator.combatBandageStatus(var0);
      if (var7) {
         var4.mode = CombatSurvival.Mode.BANDAGE;
         CombatTactics.Context var8 = CombatTactics.get(var1);
         var8.choose(CombatTactics.Action.RECOVER, "combat_bandage_" + var4.treatment, var2);
         var8.movementOwner = "combat_bandage";
      }

      return var7;
   }

   public static float zombiePenalty(IsoPlayer var0, Blackboard var1, float var2, float var3, long var4) {
      float var6 = 0.0F;

      for (CombatTactics.Contact var8 : CombatTactics.get(var1).contacts) {
         if (var8.target instanceof IsoZombie && known(var8, var4)) {
            float var9 = (float)Math.hypot(var2 - var8.x, var3 - var8.y);
            if (var9 < 4.0F && reachableContact(var0, var8, var2, var3)) {
               var6 += Math.max(0.0F, 4.0F - var9) * 25.0F;
            }
         }
      }

      return var6;
   }

   public static JSONObject details(IsoPlayer var0, Blackboard var1, long var2) {
      CombatSurvival.State var4 = CombatTactics.get(var1).survival;
      return new JSONObject()
         .put("courage", CombatProfile.courage(var0).name())
         .put("discipline", CombatProfile.discipline(var0).name())
         .put("mode", var4.mode.name())
         .put("reason", var4.reason)
         .put("releaseReason", var4.releaseReason)
         .put("health", var4.health)
         .put("endurance", var4.endurance)
         .put("fatigue", var4.fatigue)
         .put("bleeding", var4.bleeding)
         .put("protection", var4.protection)
         .put("armedThreats", var4.armedThreats)
         .put("immediate", var4.immediate)
         .put("ready", var4.ready)
         .put("supply", CombatTactics.get(var1).recovery.supply)
         .put("safeMs", var4.safeSince == 0L ? 0L : Math.max(0L, var2 - var4.safeSince))
         .put("treatment", var4.treatment);
   }

   public static boolean safeSegment(IsoPlayer var0, Blackboard var1, float var2, float var3, float var4, float var5, long var6) {
      for (CombatTactics.Contact var9 : CombatTactics.get(var1).contacts) {
         boolean var10 = var9.target instanceof IsoPlayer
            && !var9.armed
            && var9.visible
            && var6 >= var9.visualAt
            && var6 - var9.visualAt <= 250L
            && var0.getPrimaryHandItem() instanceof HandWeapon
            && ((HandWeapon)var0.getPrimaryHandItem()).isRanged();
         if ((var9.target instanceof IsoZombie || var10) && known(var9, var6)) {
            float var11 = var10 ? CombatMath.observedMeleeRange(var9.target) + 0.3F : 2.0F;
            float var12 = (float)Math.hypot(var2 - var9.x, var3 - var9.y);

            for (int var13 = 1; var13 <= 4; var13++) {
               float var14 = var2 + (var4 - var2) * var13 / 4.0F;
               float var15 = var3 + (var5 - var3) * var13 / 4.0F;
               float var16 = (float)Math.hypot(var14 - var9.x, var15 - var9.y);
               if (var16 < var11 && var16 < var12 - 0.1F && reachableContact(var0, var9, var14, var15)) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   private static boolean reachableContact(IsoPlayer var0, CombatTactics.Contact var1, float var2, float var3) {
      int var4 = NavGrid.levelOf(var0);
      int var5 = NavGrid.levelOf(var1.z);
      return NavGrid.sameStairFlight(
            NavGrid.getSquare((int)Math.floor(var2), (int)Math.floor(var3), var4), NavGrid.getSquare((int)Math.floor(var1.x), (int)Math.floor(var1.y), var5)
         )
         ? true
         : var4 == var5 && NavPath.corridorWalkable(var2, var3, var1.x, var1.y, var4);
   }

   public static enum Mode {
      ENGAGE,
      SEEK_SAFETY,
      RECOVER,
      BANDAGE;
   }

   public static final class State {
      public CombatSurvival.Mode mode = CombatSurvival.Mode.ENGAGE;
      public String reason = "ready";
      public String releaseReason = "none";
      public String treatment = "idle";
      public float health = 1.0F;
      public float endurance = 1.0F;
      public float fatigue;
      public float protection = 1.0F;
      public float pressure;
      public float closestZombie = Float.POSITIVE_INFINITY;
      public int armedThreats;
      public boolean bleeding;
      public boolean immediate;
      public boolean protectedHere;
      public boolean exposed;
      public boolean ready;
      public boolean seekSafety;
      public long safeSince;
      public long woundScanAt;
      public long assessedAt = Long.MIN_VALUE;
      public long geometryAt;
      public float geometryX;
      public float geometryY;
      public float geometryZ;
      public float previousHealth = -1.0F;
      public boolean geometryCrouch;
      public long geometrySignature;
      public CombatTactics.Contact danger;

      public void reset() {
         this.mode = CombatSurvival.Mode.ENGAGE;
         this.reason = "ready";
         this.releaseReason = "none";
         this.treatment = "idle";
         this.safeSince = this.woundScanAt = this.geometryAt = 0L;
         this.assessedAt = Long.MIN_VALUE;
         this.previousHealth = -1.0F;
         this.danger = null;
         this.bleeding = this.immediate = this.protectedHere = this.exposed = this.ready = this.seekSafety = false;
         this.armedThreats = 0;
         this.health = this.endurance = this.protection = 1.0F;
         this.fatigue = this.pressure = 0.0F;
         this.closestZombie = Float.POSITIVE_INFINITY;
      }
   }
}
