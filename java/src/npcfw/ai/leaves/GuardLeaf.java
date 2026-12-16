package npcfw.ai.leaves;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoMovingObject;

public class GuardLeaf extends BehaviorNode {
   private static final float GUARD_ARRIVAL_DIST = 1.5F;
   private static final String NAV_PREFIX = "guardOrder";

   public GuardLeaf() {
      super("Guard");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      float var3 = var2.getGuardX();
      float var4 = var2.getGuardY();
      float var5 = var2.getGuardZ();
      float var6 = var1.getX() - var3;
      float var7 = var1.getY() - var4;
      float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
      boolean var9 = NavGrid.levelOf(var1) == NavGrid.levelOf(var5);
      if (var9 && !(var8 > 1.5F)) {
         NavMover.clear(var2, "guardOrder");
         NPCMovementUtil.stopMovement(var1, true);
         Object var10 = var2.get("nearestEnemy");
         if (var10 instanceof IsoMovingObject) {
            var1.faceThisObject((IsoMovingObject)var10);
         }

         return BehaviorNode.State.RUNNING;
      } else {
         NavMover.moveToward(var1, var2, "guardOrder", var3, var4, NavGrid.levelOf(var5), false);
         return BehaviorNode.State.RUNNING;
      }
   }
}
