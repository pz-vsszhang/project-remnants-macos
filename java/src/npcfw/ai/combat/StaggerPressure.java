package npcfw.ai.combat;

import java.util.ArrayList;
import npcfw.ai.bt.Blackboard;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;

public final class StaggerPressure {
   private static final String BB_TARGET = "melee.staggerPressureTarget";
   private static final String BB_UNTIL = "melee.staggerPressureUntil";
   private static final String BB_OPENING = "melee.staggerPressureOpening";
   private static final String BB_SWINGING = "melee.observedSwing";
   private static final String BB_SEEN = "melee.swingSeenAt";
   private static final long WINDOW_MS = 1800L;
   private static final float CLOSE_MULT = 0.9F;
   private static final long FAST_AIM_MS = 50L;
   private static final long SWING_COMMIT_MS = 550L;
   private static final long DANGER_MARGIN_MS = 250L;
   private static final float CHARGE_SPEED = 1.75F;
   private static final float CHARGE_SLACK = 0.35F;
   private static final int CHARGE_MAX_THREATS = 2;
   private static final float NORMAL_ZOMBIE_SPEED = 0.75F;
   private static final float SPRINTER_SPEED = 1.8F;
   private static final float HOSTILE_SURVIVOR_SPEED = 1.4F;
   private static final float CONTACT_RANGE = 1.0F;

   private StaggerPressure() {
   }

   public static boolean update(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, ArrayList<IsoZombie> var3, long var4) {
      if (var0 != null && var1 != null && CombatTargetState.isCombatAttackable(var2) && TargetSelector.canObserve(var0, var1, var2)) {
         boolean var6 = var2 instanceof IsoPlayer;
         boolean var7 = var1.get("melee.staggerPressureTarget") == var2;
         boolean var8 = CombatTargetState.isActivelyAttacking(var2, var0);
         boolean var9 = var6 && ((IsoPlayer)var2).getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)((IsoPlayer)var2).getPrimaryHandItem()).isRanged();
         boolean var10 = var6
            && var7
            && !var9
            && !var8
            && var1.getBool("melee.observedSwing", false)
            && var4 >= var1.getLong("melee.swingSeenAt", 0L)
            && var4 - var1.getLong("melee.swingSeenAt", 0L) <= 250L;
         boolean var11 = CombatTargetState.isTemporarilyVulnerable(var2) || var10;
         if (var6) {
            IsoPlayer var12 = (IsoPlayer)var2;
            var11 |= CombatTargetState.isGroundAttackable(var2)
               || var12.getVariableBoolean("isLoading")
               || var12.getVariableBoolean("isRacking")
               || "Bandage".equalsIgnoreCase(var12.getVariableString("PerformingAction"));
         }

         boolean var18 = var7 && var1.getBool("melee.staggerPressureOpening", false);
         long var13 = var7 ? var1.getLong("melee.staggerPressureUntil", 0L) : 0L;
         if (!var7) {
            var1.remove("melee.staggerPressureUntil");
         }

         var1.set("melee.staggerPressureTarget", var2);
         var1.set("melee.swingSeenAt", var4);
         var1.set("melee.observedSwing", var8 && !var9);
         if (!var8 && (!var9 || var11 || !((IsoPlayer)var2).isAiming() || !(((IsoPlayer)var2).getDotWithForwardDirection(var0.getX(), var0.getY()) >= 0.8F))) {
            if (var11 && (!var7 || !var18)) {
               var13 = var4 + (var6 ? 1200L : 1800L);
               var1.set("melee.staggerPressureUntil", var13);
            }

            var1.set("melee.staggerPressureOpening", var11);
            if (!CombatTactics.incapacitated(var0)
               && !(CombatTactics.healthFraction(var0) < 0.35F)
               && (var0.getStats() == null || !(var0.getStats().get(CharacterStat.ENDURANCE) < 0.25F))) {
               long var15 = actionBudgetMs(var0, var2);
               float var17 = earliestSecondaryArrivalSeconds(var0, var1, var2, var3);
               return canSafelyCommit(var13 - var4, var15, var17);
            } else {
               return false;
            }
         } else {
            var1.remove("melee.staggerPressureUntil");
            var1.set("melee.staggerPressureOpening", false);
            return false;
         }
      } else {
         clear(var1);
         return false;
      }
   }

   public static void clear(Blackboard var0) {
      if (var0 != null) {
         var0.remove("melee.staggerPressureTarget");
         var0.remove("melee.staggerPressureUntil");
         var0.remove("melee.staggerPressureOpening");
         var0.remove("melee.observedSwing");
         var0.remove("melee.swingSeenAt");
      }
   }

   public static boolean shouldCharge(boolean var0, int var1) {
      return var0 && var1 <= 2;
   }

   public static boolean windowActive(boolean var0, boolean var1, boolean var2, boolean var3, long var4, long var6) {
      return !var3 && !var2 ? var0 || var1 && var4 <= var6 : false;
   }

   public static float closeBoundary(float var0) {
      return var0 * 0.9F;
   }

   public static float strikeRange(float var0) {
      return CombatMath.reliableMeleeRange(var0);
   }

   public static long requiredAimMillis(long var0, boolean var2) {
      return var2 ? Math.min(var0, 50L) : var0;
   }

   public static boolean canSafelyCommit(long var0, long var2, float var4) {
      return var0 < var2 ? false : !Float.isFinite(var4) || var4 * 1000.0F > (float)(var2 + 250L);
   }

   public static float arrivalSeconds(float var0, float var1) {
      return Float.isFinite(var0) && Float.isFinite(var1) && !(var1 <= 0.0F) ? Math.max(0.0F, var0 - 1.0F) / var1 : Float.POSITIVE_INFINITY;
   }

   private static long actionBudgetMs(IsoPlayer var0, IsoMovingObject var1) {
      float var2 = 1.1F;
      InventoryItem var3 = var0.getPrimaryHandItem();
      if (var3 instanceof HandWeapon && !((HandWeapon)var3).isRanged()) {
         var2 = CombatMath.effectiveMeleeRange(var0, (HandWeapon)var3);
      }

      float var4 = (float)Math.sqrt(distanceSq(var0, var1));
      long var5 = (long)(Math.max(0.0F, var4 - strikeRange(var2)) / 1.75F * 1000.0F);
      return (long)((float)var5 * 0.65F) + 50L + 550L;
   }

   private static float earliestSecondaryArrivalSeconds(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, ArrayList<IsoZombie> var3) {
      float var4 = Float.POSITIVE_INFINITY;
      if (var3 != null) {
         for (IsoZombie var6 : var3) {
            if (var6 != null && var6 != var2 && CombatTargetState.isCombatAttackable(var6) && !CombatTargetState.isGroundAttackable(var6)) {
               float var7 = (float)Math.sqrt(distanceSq(var0, var6));
               float var8 = var6.speedType == 1 ? 1.8F : 0.75F;
               var4 = Math.min(var4, arrivalSeconds(var7, var8));
            }
         }
      }

      Object var9 = var1.get("hostileSurvivors");
      if (var9 instanceof Iterable) {
         for (Object var11 : (Iterable)var9) {
            if (var11 instanceof IsoMovingObject && var11 != var2 && CombatTargetState.isCombatAttackable((IsoMovingObject)var11)) {
               float var12 = (float)Math.sqrt(distanceSq(var0, (IsoMovingObject)var11));
               var4 = Math.min(var4, arrivalSeconds(var12, 1.4F));
            }
         }
      }

      return var4;
   }

   private static float distanceSq(IsoPlayer var0, IsoMovingObject var1) {
      float var2 = var0.getX() - var1.getX();
      float var3 = var0.getY() - var1.getY();
      return var2 * var2 + var3 * var3;
   }
}
