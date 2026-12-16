package npcfw.tasks;

import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;

public class WaitExecutor implements NPCTaskExecutor {
   private static final String TASK_TYPE = "Wait";

   @Override
   public String getTaskType() {
      return "Wait";
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (shouldLog(var2)) {
         DebugLog.log("[NPCFW] Wait started for " + var2.duration + "s on NPC " + var1.getUsername());
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      if (var2.getElapsedTime() >= var2.duration) {
         var2.complete();
         if (shouldLog(var2)) {
            DebugLog.log("[NPCFW] Wait completed on NPC " + var1.getUsername());
         }
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
   }

   private static boolean shouldLog(NPCTask var0) {
      return var0 == null || !"IdleLeaf".equals(var0.getExtraString("source", ""));
   }
}
