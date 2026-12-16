package npcfw.tasks;

import zombie.characters.IsoPlayer;

public interface NPCTaskExecutor {
   void onStart(IsoPlayer var1, NPCTask var2);

   void onTick(IsoPlayer var1, NPCTask var2, float var3);

   void onCancel(IsoPlayer var1, NPCTask var2);

   String getTaskType();
}
