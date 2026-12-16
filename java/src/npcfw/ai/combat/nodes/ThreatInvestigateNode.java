package npcfw.ai.combat.nodes;

import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.CombatTargetState;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.core.NPCBootstrap;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;

public final class ThreatInvestigateNode extends BehaviorNode {
   private static final String NAV_PREFIX = "threatInvestigate";
   private static final float ARRIVE_DIST_SQ = 1.3225F;
   private static final float LOW_CONFIDENCE_LOOK_DIST_SQ = 9.0F;
   private static final long HOLD_AFTER_ARRIVAL_MS = 1050L;
   private static final String BB_HOLD_UNTIL = "threatInvestigate.holdUntil";
   private static final String BB_HOLD_TARGET = "threatInvestigate.holdTarget";
   private static final String BB_HOLD_REVISION = "threatInvestigate.holdRevision";

   public ThreatInvestigateNode() {
      super("ThreatInvestigate");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      if (RangedPositioning.hasAction(var2)) {
         BehaviorNode.State var3 = RangedCombatNode.tickUnobserved(var1, var2);
         if (var3 != BehaviorNode.State.FAILURE) {
            return var3;
         }
      }

      if (CombatTactics.hasSearch(var2) || CombatTactics.hasAlert(var2)) {
         return CombatTactics.tickSearch(var1, var2);
      } else if (var2.getMovingObject("bestTarget") != null) {
         clearNavigation(var2);
         return BehaviorNode.State.FAILURE;
      } else {
         ThreatAwareness.MemoryPoint var10 = ThreatAwareness.bestActiveMemory(var2);
         if (var10 != null && var10.isFinite() && validMemoryTarget(var1, var10)) {
            NPCVirtualAim.clear(var1, var2);
            NPCBootstrap.clearRangedReticleData(var1);
            NPCMovementUtil.clearGroundAttackState(var1);
            NPCMovementUtil.exitCombatStance(var1);
            var1.setDoShove(false);
            float var4 = var10.x - var1.getX();
            float var5 = var10.y - var1.getY();
            float var6 = var4 * var4 + var5 * var5;
            int var7 = NavGrid.levelOf(var10.z);
            boolean var8 = NavGrid.levelOf(var1) == var7;
            facePoint(var1, var10.x, var10.y);
            boolean var9 = var8 && (var6 <= 1.3225F || var10.confidence < 0.35F && var6 <= 9.0F);
            if (var9) {
               NavMover.clear(var2, "threatInvestigate");
               NPCMovementUtil.stopMovement(var1);
               return holdAndFinishSearch(var1, var2, var10);
            } else {
               var2.remove("threatInvestigate.holdUntil");
               var2.remove("threatInvestigate.holdTarget");
               var2.remove("threatInvestigate.holdRevision");
               NavMover.moveToward(var1, var2, "threatInvestigate", var10.x, var10.y, var7, false);
               return BehaviorNode.State.RUNNING;
            }
         } else {
            clearSelectedMemory(var2, var10);
            clearNavigation(var2);
            return BehaviorNode.State.FAILURE;
         }
      }
   }

   private static BehaviorNode.State holdAndFinishSearch(IsoPlayer var0, Blackboard var1, ThreatAwareness.MemoryPoint var2) {
      long var3 = System.currentTimeMillis();
      Object var5 = var1.get("threatInvestigate.holdTarget");
      long var6 = var1.getLong("threatInvestigate.holdRevision", Long.MIN_VALUE);
      long var8 = var1.getLong("threatInvestigate.holdUntil", 0L);
      if (var5 != var2.target || var6 != var2.revision || var8 == 0L) {
         var1.set("threatInvestigate.holdTarget", var2.target);
         var1.set("threatInvestigate.holdRevision", var2.revision);
         var1.set("threatInvestigate.holdUntil", var3 + 1050L);
         return BehaviorNode.State.RUNNING;
      } else if (var3 <= var8) {
         return BehaviorNode.State.RUNNING;
      } else {
         clearSelectedMemory(var1, var2);
         clearNavigation(var1);
         NPCMovementUtil.stopMovement(var0);
         return BehaviorNode.State.SUCCESS;
      }
   }

   private static boolean validMemoryTarget(IsoPlayer var0, ThreatAwareness.MemoryPoint var1) {
      if (var1 == null || var1.target == null) {
         return false;
      } else if (!CombatTargetState.isCombatAttackable(var1.target)) {
         return false;
      } else {
         return var1.zombie
            ? var1.target instanceof IsoZombie
            : var1.target instanceof IsoPlayer && NPCFactionRelations.isHostile(var0, (IsoPlayer)var1.target);
      }
   }

   private static void clearSelectedMemory(Blackboard var0, ThreatAwareness.MemoryPoint var1) {
      ThreatAwareness.clearMemory(var0, var1);
   }

   private static void clearNavigation(Blackboard var0) {
      NavMover.clear(var0, "threatInvestigate");
      var0.remove("threatInvestigate.holdUntil");
      var0.remove("threatInvestigate.holdTarget");
      var0.remove("threatInvestigate.holdRevision");
   }

   private static void facePoint(IsoPlayer var0, float var1, float var2) {
      float var3 = var1 - var0.getX();
      float var4 = var2 - var0.getY();
      float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
      if (!(var5 <= 0.001F)) {
         float var6 = var3 / var5;
         float var7 = var4 / var5;

         try {
            var0.getForwardDirection().set(var6, var7);
            var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(var7, var6)));
         } catch (Throwable var11) {
            try {
               var0.setForwardDirection(var6, var7);
            } catch (Throwable var10) {
            }
         }
      }
   }
}
