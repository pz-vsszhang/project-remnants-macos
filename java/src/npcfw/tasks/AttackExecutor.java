package npcfw.tasks;

import zombie.ai.states.IdleState;
import zombie.ai.states.SwipeStatePlayer;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;

public class AttackExecutor implements NPCTaskExecutor {
   private static final String TASK_TYPE = "Attack";
   private float timeoutCounter;

   @Override
   public String getTaskType() {
      return "Attack";
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (var2.targetObject == null) {
         DebugLog.log("[NPCFW] Attack task failed: no target.");
         var2.fail();
      } else {
         try {
            var1.faceThisObject(var2.targetObject);
            var1.setVariable("bMelee", true);
            var1.setVariable("bAttacking", true);
            var1.changeState(SwipeStatePlayer.instance());
            this.timeoutCounter = 2.0F;
            DebugLog.log("[NPCFW] NPC " + var1.getUsername() + " attacking target at " + var2.targetObject.getX() + "," + var2.targetObject.getY());
         } catch (Exception var4) {
            DebugLog.log("[NPCFW] Attack error: " + var4.getMessage());
            var2.fail();
         }
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      this.timeoutCounter -= var3;
      if (var2.targetObject != null) {
         var1.faceThisObject(var2.targetObject);
      }

      if (!var1.isCurrentState(SwipeStatePlayer.instance()) || this.timeoutCounter <= 0.0F) {
         var1.setVariable("bMelee", false);
         var1.setVariable("bAttacking", false);
         var2.complete();
         DebugLog.log("[NPCFW] Attack task finished on NPC " + var1.getUsername());
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      var1.setVariable("bMelee", false);
      var1.setVariable("bAttacking", false);
      if (var1.isCurrentState(SwipeStatePlayer.instance())) {
         var1.changeState(IdleState.instance());
      }
   }
}
