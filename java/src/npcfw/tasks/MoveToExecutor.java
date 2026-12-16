package npcfw.tasks;

import npcfw.nav.NavGrid;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoMovingObject;

public class MoveToExecutor implements NPCTaskExecutor {
   private static final String TASK_TYPE = "MoveTo";
   private final MoveToSmartExecutor smart = new MoveToSmartExecutor();

   @Override
   public String getTaskType() {
      return "MoveTo";
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (var2.targetObject != null && !this.resolveLegacyObjectTarget(var1, var2)) {
         var2.fail();
         this.smart.onCancel(var1, var2);
      } else {
         this.smart.onStart(var1, var2);
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      this.smart.onTick(var1, var2, var3);
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      this.smart.onCancel(var1, var2);
   }

   private boolean resolveLegacyObjectTarget(IsoPlayer var1, NPCTask var2) {
      IsoMovingObject var3 = var2.targetObject;
      NPCMoveTargets.Point var4 = NPCMoveTargets.resolveInteractionPoint(var1, var3.getX(), var3.getY(), (float)NavGrid.levelOf(var3), false);
      if (var4 == null) {
         return false;
      } else {
         var2.targetX = var4.x;
         var2.targetY = var4.y;
         var2.targetZ = var4.z;
         NPCMoveTargets.markInteractionTarget(var2, true);
         return true;
      }
   }
}
