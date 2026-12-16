package npcfw.ai.leaves;

import java.util.ArrayList;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatMath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;

public class FleeLeaf extends BehaviorNode {
   private static final float SAFE_DISTANCE = 12.0F;

   public FleeLeaf() {
      super("Flee");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      IsoMovingObject var3 = var2.getMovingObject("bestTarget");
      if (var3 == null) {
         var3 = var2.getMovingObject("nearestEnemy");
      }

      if (var3 == null) {
         return BehaviorNode.State.FAILURE;
      } else {
         float var4 = CombatMath.distance(var1, var3);
         if (var4 > 12.0F) {
            NPCMovementUtil.stopMovement(var1);
            var2.set("inCombat", false);
            return BehaviorNode.State.SUCCESS;
         } else {
            ArrayList var5 = (ArrayList)var2.get("zombieThreats");
            if (var5 == null || var5.isEmpty()) {
               var5 = (ArrayList)var2.get("dangerousTargets");
               if (var5 == null || var5.isEmpty()) {
                  return BehaviorNode.State.FAILURE;
               }
            }

            Vector2 var6 = CombatMath.getEscapeVector(var1, var5);
            double var7 = CombatMath.checkForSurround(var1, var5, var3);
            var6 = CombatMath.adjustForWalls(var1, var6, var7);
            var1.DirectionFromVector(var6);
            var1.setForwardDirection(var6);
            NPCMovementUtil.manualMovementUrgent(var1, var6);
            NavSpeedPolicy.apply(var1, var1.playerMoveDir, true);
            var2.set("inCombat", true);
            return BehaviorNode.State.RUNNING;
         }
      }
   }
}
