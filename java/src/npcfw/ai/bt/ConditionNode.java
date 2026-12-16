package npcfw.ai.bt;

import zombie.characters.IsoPlayer;

public class ConditionNode extends BehaviorNode {
   private final ConditionNode.Condition condition;

   public ConditionNode(String var1, ConditionNode.Condition var2) {
      super(var1);
      this.condition = var2;
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      return this.condition.test(var1, var2) ? BehaviorNode.State.SUCCESS : BehaviorNode.State.FAILURE;
   }

   @FunctionalInterface
   public interface Condition {
      boolean test(IsoPlayer var1, Blackboard var2);
   }
}
