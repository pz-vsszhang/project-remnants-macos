package npcfw.ai.leaves;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoMovingObject;

public class StayLeaf extends BehaviorNode {
   public StayLeaf() {
      super("Stay");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      Object var3 = var2.get("nearestEnemy");
      if (var3 instanceof IsoMovingObject) {
         var1.faceThisObject((IsoMovingObject)var3);
      }

      return BehaviorNode.State.RUNNING;
   }
}
