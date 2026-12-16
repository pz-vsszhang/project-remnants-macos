package npcfw.ai.leaves;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.core.NPCController;
import npcfw.nav.NavGrid;
import npcfw.tasks.NPCTask;
import zombie.characters.IsoPlayer;

public class WanderLeaf extends BehaviorNode {
   private static final float WANDER_RADIUS = 8.0F;

   public WanderLeaf() {
      super("Wander");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      if (!NPCController.get(var1).getTaskRunner().getTaskQueue().isEmpty()) {
         return BehaviorNode.State.RUNNING;
      } else {
         float var3 = (float)(Math.random() * 8.0 * 2.0 - 8.0);
         float var4 = (float)(Math.random() * 8.0 * 2.0 - 8.0);
         NPCTask var5 = new NPCTask("MoveToSmart", var1.getX() + var3, var1.getY() + var4, NavGrid.levelOf(var1));
         var5.setExtra("source", "WanderLeaf");
         NPCController.get(var1).getTaskRunner().addTask(var1, var5);
         return BehaviorNode.State.RUNNING;
      }
   }
}
