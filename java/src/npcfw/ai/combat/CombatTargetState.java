package npcfw.ai.combat;

import zombie.ai.states.BumpedState;
import zombie.ai.states.PlayerHitReactionPVPState;
import zombie.ai.states.PlayerHitReactionState;
import zombie.ai.states.StaggerBackState;
import zombie.ai.states.ZombieFallDownState;
import zombie.ai.states.ZombieGetUpFromCrawlState;
import zombie.ai.states.ZombieGetUpState;
import zombie.ai.states.ZombieHitReactionState;
import zombie.ai.states.ZombieOnGroundState;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.IsoMovingObject;

public final class CombatTargetState {
   private CombatTargetState() {
   }

   public static boolean isCombatAttackable(IsoMovingObject var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0 instanceof IsoZombie) {
               IsoZombie var3 = (IsoZombie)var0;
               return var3.isAlive() && !var3.isDead() && !isCorpseGrappleProxy(var3);
            } else if (!(var0 instanceof IsoPlayer)) {
               return false;
            } else {
               IsoPlayer var1 = (IsoPlayer)var0;
               return var1.isAlive() && !var1.isDead();
            }
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   static boolean isCorpseGrappleProxy(IsoZombie var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0.isReanimatedForGrappleOnly()) {
               return true;
            } else {
               String var1 = var0.getName();
               return var1 != null && var1.startsWith("Reanimated for grapple:");
            }
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static boolean isGroundAttackable(IsoMovingObject var0) {
      try {
         if (var0 instanceof IsoZombie) {
            IsoZombie var3 = (IsoZombie)var0;
            if (!isCombatAttackable(var3)) {
               return false;
            } else if (isPostureTransition(var3)) {
               return false;
            } else if (var3.isStanding()) {
               return false;
            } else if (var3.isCurrentState(ZombieOnGroundState.instance())) {
               return true;
            } else {
               return !var3.isCrawling() && !var3.isBecomeCrawler() ? var3.isKnockedDown() || var3.isProne() || var3.isOnFloor() : true;
            }
         } else if (!(var0 instanceof IsoPlayer)) {
            return false;
         } else {
            IsoPlayer var1 = (IsoPlayer)var0;
            return isCombatAttackable(var1) && (var1.isKnockedDown() || var1.isProne() || var1.isOnFloor());
         }
      } catch (Throwable var2) {
         return false;
      }
   }

   public static boolean isStandingShoveTarget(IsoMovingObject var0) {
      try {
         if (var0 instanceof IsoZombie) {
            IsoZombie var3 = (IsoZombie)var0;
            if (!isCombatAttackable(var3)) {
               return false;
            } else if (isPostureTransition(var3)) {
               return false;
            } else if (var3.isStanding()) {
               return true;
            } else {
               return !var3.isKnockedDown() && !var3.isOnFloor() && !var3.isProne() ? false : false;
            }
         } else if (!(var0 instanceof IsoPlayer)) {
            return false;
         } else {
            IsoPlayer var1 = (IsoPlayer)var0;
            return isCombatAttackable(var1) && !var1.isKnockedDown() && !var1.isProne() && !var1.isOnFloor();
         }
      } catch (Throwable var2) {
         return false;
      }
   }

   public static boolean isTemporarilyVulnerable(IsoMovingObject var0) {
      if (var0 instanceof IsoGameCharacter && isCombatAttackable(var0)) {
         IsoGameCharacter var1 = (IsoGameCharacter)var0;

         try {
            return var0 instanceof IsoZombie && isPostureTransition((IsoZombie)var0)
               ? true
               : var1.isCurrentState(ZombieHitReactionState.instance())
                  || var1.isCurrentState(PlayerHitReactionState.instance())
                  || var1.isCurrentState(PlayerHitReactionPVPState.instance())
                  || var1.isCurrentState(StaggerBackState.instance())
                  || var1.isCurrentState(BumpedState.instance())
                  || var1.isStaggerBack()
                  || var1.isBumpStaggered();
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isActivelyAttacking(IsoMovingObject var0, IsoPlayer var1) {
      if (var0 instanceof IsoGameCharacter && isCombatAttackable(var0)) {
         try {
            if (var0 instanceof IsoZombie) {
               IsoZombie var4 = (IsoZombie)var0;
               return var1 != null && var4.isZombieAttacking(var1);
            } else {
               IsoPlayer var2 = (IsoPlayer)var0;
               return var2.isPerformingAttackAnimation() || var2.isPerformingShoveAnimation();
            }
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isTransientlyDown(IsoMovingObject var0) {
      if (!(var0 instanceof IsoZombie)) {
         return false;
      } else {
         IsoZombie var1 = (IsoZombie)var0;

         try {
            if (!isCombatAttackable(var1)) {
               return false;
            } else {
               return !var1.isCrawling() && !var1.isBecomeCrawler()
                  ? isPostureTransition(var1)
                     || var1.isCurrentState(ZombieOnGroundState.instance())
                     || var1.isKnockedDown()
                     || var1.isProne()
                     || var1.isOnFloor()
                     || !var1.isStanding()
                  : false;
            }
         } catch (Throwable var3) {
            return false;
         }
      }
   }

   public static boolean isPostureTransition(IsoZombie var0) {
      return var0.isCurrentState(ZombieFallDownState.instance())
         || var0.isCurrentState(ZombieGetUpState.instance())
         || var0.isCurrentState(ZombieGetUpFromCrawlState.instance())
         || var0.isGettingUp();
   }
}
