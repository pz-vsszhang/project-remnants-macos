package npcfw.ai.leaves;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.core.IsoNPC;
import npcfw.core.NPCController;
import npcfw.core.NPCManager;
import npcfw.tasks.NPCTask;
import npcfw.tasks.NPCTaskRunner;
import zombie.characters.IsoPlayer;

public class IdleLeaf extends BehaviorNode {
   public IdleLeaf() {
      super("Idle");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      if (var1 instanceof IsoNPC && NPCManager.isBaseResident((IsoNPC)var1)) {
         return BehaviorNode.State.RUNNING;
      } else {
         NPCTaskRunner var3 = NPCController.get(var1).getTaskRunner();
         if (var3.getActiveTask() == null && var3.getTaskQueue().isEmpty()) {
            float var4 = 3.0F + (float)(Math.random() * 4.0);
            var3.addTask(var1, new NPCTask("Wait").setDuration(var4).setExtra("source", "IdleLeaf"));
         }

         return BehaviorNode.State.RUNNING;
      }
   }
}
