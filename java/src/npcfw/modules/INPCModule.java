package npcfw.modules;

import npcfw.core.IsoNPC;
import zombie.characters.IsoGameCharacter;

public interface INPCModule {
   void onAttach(IsoNPC var1);

   void onDetach(IsoNPC var1);

   void onTick(IsoNPC var1);

   default void onDamage(IsoNPC var1, float var2, IsoGameCharacter var3) {
   }

   default void onDeath(IsoNPC var1) {
   }

   String getModuleId();
}
