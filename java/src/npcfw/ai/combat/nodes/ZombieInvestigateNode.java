package npcfw.ai.combat.nodes;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.ZombieThreatAwareness;
import npcfw.core.NPCBootstrap;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;

public class ZombieInvestigateNode extends BehaviorNode {
   private static final String NAV_PREFIX = "zombieInvestigate";
   private static final float ARRIVE_DIST_SQ = 1.3225F;
   private static final float HOLD_LOOK_DIST_SQ = 9.0F;
   private static final long HOLD_AFTER_ARRIVAL_MS = 900L;
   private static final String BB_HOLD_UNTIL = "zombieInvestigate.holdUntil";

   public ZombieInvestigateNode() {
      super("ZombieInvestigate");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      if (var2.getMovingObject("bestTarget") != null) {
         NavMover.clear(var2, "zombieInvestigate");
         return BehaviorNode.State.FAILURE;
      } else if (!ZombieThreatAwareness.hasActiveMemory(var2)) {
         NavMover.clear(var2, "zombieInvestigate");
         return BehaviorNode.State.FAILURE;
      } else {
         Object var3 = var2.get("zombieAwareness.target");
         if (!(var3 instanceof IsoZombie)) {
            ZombieThreatAwareness.clear(var2);
            NavMover.clear(var2, "zombieInvestigate");
            return BehaviorNode.State.FAILURE;
         } else {
            IsoZombie var4 = (IsoZombie)var3;

            try {
               if (!var4.isAlive()) {
                  ZombieThreatAwareness.clear(var2);
                  NavMover.clear(var2, "zombieInvestigate");
                  return BehaviorNode.State.FAILURE;
               }
            } catch (Throwable var17) {
               ZombieThreatAwareness.clear(var2);
               NavMover.clear(var2, "zombieInvestigate");
               return BehaviorNode.State.FAILURE;
            }

            NPCVirtualAim.clear(var1, var2);
            NPCBootstrap.clearRangedReticleData(var1);
            NPCMovementUtil.clearGroundAttackState(var1);
            NPCMovementUtil.exitCombatStance(var1);
            var1.setDoShove(false);
            float var5 = var2.getFloat("zombieAwareness.x", var4.getX());
            float var6 = var2.getFloat("zombieAwareness.y", var4.getY());
            float var7 = var2.getFloat("zombieAwareness.z", var4.getZ());
            float var8 = var5 - var1.getX();
            float var9 = var6 - var1.getY();
            float var10 = var8 * var8 + var9 * var9;
            int var11 = NavGrid.levelOf(var7);
            boolean var12 = NavGrid.levelOf(var1) == var11;
            facePoint(var1, var5, var6);
            long var13 = System.currentTimeMillis();
            if (var12 && var10 <= 1.3225F) {
               NavMover.clear(var2, "zombieInvestigate");
               NPCMovementUtil.stopMovement(var1);
               long var18 = var2.getLong("zombieInvestigate.holdUntil", 0L);
               if (var18 == 0L) {
                  var2.set("zombieInvestigate.holdUntil", var13 + 900L);
                  return BehaviorNode.State.RUNNING;
               } else if (var13 <= var18) {
                  return BehaviorNode.State.RUNNING;
               } else {
                  var2.remove("zombieInvestigate.holdUntil");
                  return BehaviorNode.State.SUCCESS;
               }
            } else {
               var2.remove("zombieInvestigate.holdUntil");
               float var15 = var2.getFloat("zombieAwareness.confidence", 0.0F);
               if (var12 && var15 < 0.35F && var10 <= 9.0F) {
                  NPCMovementUtil.stopMovement(var1);
                  return BehaviorNode.State.RUNNING;
               } else {
                  NavMover.moveToward(var1, var2, "zombieInvestigate", var5, var6, var11, false);
                  return BehaviorNode.State.RUNNING;
               }
            }
         }
      }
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
