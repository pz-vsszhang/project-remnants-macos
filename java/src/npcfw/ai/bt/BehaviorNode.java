package npcfw.ai.bt;

import zombie.characters.IsoPlayer;

public abstract class BehaviorNode {
   protected final String name;

   public BehaviorNode(String var1) {
      this.name = var1;
   }

   public abstract BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2);

   public void reset(IsoPlayer var1, Blackboard var2) {
   }

   public String getName() {
      return this.name;
   }

   @Override
   public String toString() {
      return "BT[" + this.name + "]";
   }

   public static enum State {
      SUCCESS,
      FAILURE,
      RUNNING;
   }
}
