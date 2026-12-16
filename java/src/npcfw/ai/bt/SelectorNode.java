package npcfw.ai.bt;

import java.util.ArrayList;
import java.util.List;
import zombie.characters.IsoPlayer;

public class SelectorNode extends BehaviorNode {
   private final List<BehaviorNode> children = new ArrayList<>();

   public SelectorNode(String var1) {
      super(var1);
   }

   public SelectorNode addChild(BehaviorNode var1) {
      this.children.add(var1);
      return this;
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      for (BehaviorNode var4 : this.children) {
         BehaviorNode.State var5 = var4.evaluate(var1, var2);
         if (var5 != BehaviorNode.State.FAILURE) {
            return var5;
         }
      }

      return BehaviorNode.State.FAILURE;
   }

   @Override
   public void reset(IsoPlayer var1, Blackboard var2) {
      for (BehaviorNode var4 : this.children) {
         var4.reset(var1, var2);
      }
   }

   public List<BehaviorNode> getChildren() {
      return this.children;
   }
}
