package npcfw.ai.combat;

import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.core.IsoNPC;
import npcfw.debug.CombatTracker;
import npcfw.utils.NPCCombatAudio;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;

public final class RangedFireControl {
   public static final long FALLBACK_MS = 180L;
   public static final long TIMEOUT_MS = 2000L;
   private static boolean diagnosticFailed;
   private static float hitChanceBonus = 15.0F;

   public static void setHitChanceBonus(double var0) {
      hitChanceBonus = Double.isFinite(var0) ? (float)Math.max(0.0, Math.min(100.0, var0)) : 15.0F;
   }

   public static float hitChance(float var0, IsoGameCharacter var1, HandWeapon var2) {
      return hitChanceBonus != 0.0F
            && Float.isFinite(var0)
            && var2 != null
            && var2.isRanged()
            && var1 instanceof IsoPlayer
            && CombatTactics.autonomous((IsoPlayer)var1)
         ? Math.min(100.0F, Math.max(0.0F, var0 + hitChanceBonus))
         : var0;
   }

   public static int suppressionBudget(int var0, boolean var1) {
      return Math.max(0, Math.min(var1 ? 3 : 1, Math.min(var0 / 4, var0 - 2)));
   }

   public static boolean prepareArea(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      CombatTactics.Context var5 = CombatTactics.get(var1);
      RangedFireControl.Area var6 = var5.area;
      if (var6.active(var3) && var6.weapon == var2) {
         return true;
      } else {
         var6.stop();
         if (var3 >= var6.nextAt && !var1.has("bestTarget")) {
            CombatTactics.Contact var7 = null;
            long var8 = 0L;

            for (CombatTactics.Contact var11 : var5.contacts) {
               long var12 = Math.max(var11.firedAt, var11.armed && "seen".equals(var11.source) ? var11.visualAt : 0L);
               if (CombatTargetState.isCombatAttackable(var11.target)
                  && !var11.visible
                  && var11.confirmed
                  && var12 > var6.consumedEvidence
                  && var3 - var12 <= 3000L
                  && var12 > var8) {
                  var7 = var11;
                  var8 = var12;
               }
            }

            if (var7 == null) {
               return false;
            } else {
               var6.evidence = var8;
               boolean var14 = var7.firedAt >= var7.visualAt;
               var6.point.x = var14 ? var7.fireX : var7.x;
               var6.point.y = var14 ? var7.fireY : var7.y;
               float var15 = var14 ? var7.fireZ : var7.z + var7.height;
               var6.point.z = (float)Math.floor(var15);
               var6.point.height = var15 - var6.point.z;
               var6.point.observedAt = var8;
               var6.point.expiresAt = var8 + 3000L;
               var6.source = var7.target;
               var6.weapon = var2;
               var6.until = var8 + 3000L;
               var6.remaining = suppressionBudget(var2.getCurrentAmmoCount() + (var2.isRoundChambered() ? 1 : 0), RangedWeaponProfile.of(var0, var2).automatic);
               var6.fired = 0;
               var6.aimAt = var3;
               return var6.active(var3);
            }
         } else {
            return false;
         }
      }
   }

   public static boolean matches(RangedFireControl.State var0, Blackboard var1) {
      if (var0.pending && var0.mode == RangedFireControl.TargetMode.REMEMBERED_POSITION) {
         RangedFireControl.Area var2 = CombatTactics.get(var1).area;
         IsoMovingObject var3 = var1.getMovingObject("bestTarget");
         if (var3 != null && var3 == var2.source && var0.weapon == var2.weapon && var0.evidence == var2.evidence && var2.active(System.currentTimeMillis())) {
            var0.mode = RangedFireControl.TargetMode.VISIBLE_TARGET;
            var0.target = var3;
            var0.evidence = 0L;
         }
      }

      return var0.mode == RangedFireControl.TargetMode.REMEMBERED_POSITION
         ? var0.evidence == CombatTactics.get(var1).area.evidence && !var1.has("bestTarget")
         : var0.target == var1.getMovingObject("bestTarget");
   }

   public static boolean movingSuppression(IsoPlayer var0, Blackboard var1, float var2, float var3, long var4) {
      CombatTactics.Context var6 = CombatTactics.get(var1);
      if (var6.area.active(var4)
         && !var6.pressure.urgent(var4)
         && !CombatSurvival.assess(var0, var1, var4).immediate
         && CombatTactics.weaponReady(var0)
         && !(var2 * var2 + var3 * var3 < 1.0E-5F)) {
         RangedPositioning.State var7 = var6.position;
         boolean var8 = var1.getInt("ranged.positionIntent", 0) < 0
            || var6.withdrawalThreat != null
            || var7.chosen != null
               && !var7.chosen.angleOnly
               && (var7.stage == RangedPositioning.Stage.MOVING || var7.stage == RangedPositioning.Stage.RETURNING);
         return var8 && var2 * (var6.area.point.x - var0.getX()) + var3 * (var6.area.point.y - var0.getY()) <= 0.01F;
      } else {
         return false;
      }
   }

   private RangedFireControl() {
   }

   public static boolean committed(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      RangedFireControl.State var5 = var4.fire;
      return var4.selected != null
         && var4.selected.visible
         && var5.target == var4.selected.target
         && var5.weapon == var0.getPrimaryHandItem()
         && var5.mode == RangedFireControl.TargetMode.VISIBLE_TARGET
         && (
            var5.pending
               || var5.confirmedSequence == var5.sequence && var5.confirmedAt > 0L && var2 - var5.confirmedAt < CombatProfile.discipline(var0).commitmentMs
         );
   }

   public static boolean claim(IsoPlayer var0, HandWeapon var1) {
      Blackboard var2 = CombatTactics.blackboard(var0);
      CombatTactics.Context var3 = CombatTactics.peek(var2);
      if (var3 != null && var3.fire.pending && !var3.fire.claimed) {
         if ((!(var0 instanceof IsoNPC) || !((IsoNPC)var0).isCombatAttackInterrupted()) && var3.fire.weapon == var1 && matches(var3.fire, var2)) {
            RangedShotSafety.Result var4 = RangedShotSafety.evaluate(var0, var2, var1);
            if (var4 == RangedShotSafety.Result.AIM || var4 == RangedShotSafety.Result.REACTION) {
               return false;
            } else if (var4 != RangedShotSafety.Result.READY) {
               RangedCombatNode.cancelFire(var0, var2, "native_shot_no_longer_viable");
               return false;
            } else {
               return !RangedCombatNode.nativeAimPermits(var0, var2, var1) ? false : var3.fire.claim(var1, System.currentTimeMillis());
            }
         } else {
            RangedCombatNode.cancelFire(var0, var2, "native_shot_no_longer_viable");
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean fallbackDue(IsoPlayer var0, HandWeapon var1) {
      CombatTactics.Context var2 = CombatTactics.peek(CombatTactics.blackboard(var0));
      return var2 != null && var2.fire.weapon == var1 && var2.fire.fallbackDue(System.currentTimeMillis());
   }

   public static boolean confirmed(IsoPlayer var0, HandWeapon var1) {
      CombatTactics.Context var2 = CombatTactics.peek(CombatTactics.blackboard(var0));
      return var2 != null && var2.fire.weapon == var1 && !var2.fire.pending && var2.fire.sequence > 0L && var2.fire.sequence == var2.fire.confirmedSequence;
   }

   public static void collisionFinished(IsoGameCharacter var0) {
      if (var0 instanceof IsoPlayer && CombatTactics.autonomous((IsoPlayer)var0)) {
         IsoPlayer var1 = (IsoPlayer)var0;
         Blackboard var2 = CombatTactics.blackboard(var1);
         CombatTactics.Context var3 = CombatTactics.peek(var2);
         if (var3 != null && var3.fire.pending && var3.fire.claimed) {
            RangedCombatNode.cancelFire(var1, var2, "native_attack_without_shot");
         }
      }
   }

   public static void nativeShot(HandWeapon var0, IsoGameCharacter var1) {
      if (var0 != null && var1 instanceof IsoPlayer && CombatTactics.autonomous((IsoPlayer)var1)) {
         IsoPlayer var2 = (IsoPlayer)var1;
         Blackboard var3 = CombatTactics.blackboard(var2);
         CombatTactics.Context var4 = CombatTactics.peek(var3);
         if (var4 != null && var4.fire.confirm(var0, System.currentTimeMillis())) {
            try {
               RangedCombatNode.onNativeShot(var2, var3, var4.fire);
               if (var2 instanceof IsoNPC
                  && !var2.isPlayingAttackLoopSound(var0.getSwingSound() + "FullAuto")
                  && (var2.getEmitter() == null || !var2.getEmitter().isPlaying(var0.getSwingSound()))) {
                  NPCCombatAudio.playFirearmAt(var2, var0.getSwingSound());
               }

               CombatTracker.get(var2)
                  .logEvent(
                     "RANGED SHOT intent=" + var4.fire.intent + " mode=" + var0.getFireMode() + " requestMs=" + (var4.fire.confirmedAt - var4.fire.requestedAt)
                  );
            } catch (Throwable var6) {
               if (!diagnosticFailed) {
                  diagnosticFailed = true;
                  System.err.println("[NPCFW] Native shot acknowledgement follow-up failed: " + var6);
               }
            }
         }
      }
   }

   public static final class Area {
      public final CombatTactics.Contact point = new CombatTactics.Contact(null);
      public IsoMovingObject source;
      public HandWeapon weapon;
      public long evidence;
      public long consumedEvidence;
      public long until;
      public long nextAt;
      public long aimAt;
      public int remaining;
      public int fired;

      public boolean active(long var1) {
         return this.evidence > 0L && this.remaining > 0 && var1 <= this.until && CombatTargetState.isCombatAttackable(this.source);
      }

      public void stop() {
         this.remaining = 0;
         this.source = null;
         this.weapon = null;
         this.aimAt = 0L;
      }

      public void reset() {
         this.stop();
         this.evidence = this.consumedEvidence = this.until = this.nextAt = 0L;
         this.fired = 0;
      }

      public void confirm(long var1) {
         if (this.remaining > 0) {
            this.remaining--;
            this.fired++;
            this.consumedEvidence = this.evidence;
            this.nextAt = var1 + 2000L;
         }
      }
   }

   public static final class State {
      public RangedFireControl.TargetMode mode = RangedFireControl.TargetMode.VISIBLE_TARGET;
      public long evidence;
      public HandWeapon weapon;
      public IsoMovingObject target;
      public RangedWeaponProfile.FireIntent intent = RangedWeaponProfile.FireIntent.SINGLE;
      public long requestedAt;
      public long confirmedAt;
      public long sequence;
      public long confirmedSequence;
      public long collisionAt;
      public int rounds;
      public boolean pending;
      public boolean claimed;
      public boolean continuation;

      public void begin(HandWeapon var1, IsoMovingObject var2, int var3, boolean var4, RangedWeaponProfile.FireIntent var5, long var6) {
         this.weapon = var1;
         this.target = var2;
         this.rounds = var3;
         this.mode = RangedFireControl.TargetMode.VISIBLE_TARGET;
         this.evidence = 0L;
         this.continuation = var4;
         this.intent = var5;
         this.requestedAt = var6;
         this.collisionAt = 0L;
         this.sequence++;
         this.pending = true;
         this.claimed = false;
      }

      public boolean claim(HandWeapon var1, long var2) {
         if (this.pending && !this.claimed && this.weapon == var1 && var2 - this.requestedAt < 2000L) {
            this.claimed = true;
            return true;
         } else {
            return false;
         }
      }

      public boolean confirm(HandWeapon var1, long var2) {
         if (this.pending && this.claimed && this.weapon == var1) {
            this.pending = false;
            this.confirmedAt = var2;
            this.confirmedSequence = this.sequence;
            return true;
         } else {
            return false;
         }
      }

      public boolean fallbackDue(long var1) {
         return this.pending && !this.claimed && (this.collisionAt > 0L || var1 - this.requestedAt >= 180L) && var1 - this.requestedAt < 2000L;
      }

      public void cancel() {
         this.pending = this.claimed = false;
         this.weapon = null;
         this.target = null;
         this.mode = RangedFireControl.TargetMode.VISIBLE_TARGET;
         this.evidence = 0L;
      }
   }

   public static enum TargetMode {
      VISIBLE_TARGET,
      REMEMBERED_POSITION;
   }
}
