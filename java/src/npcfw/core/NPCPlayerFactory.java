package npcfw.core;

import zombie.characters.SurvivorDesc;
import zombie.characters.SurvivorFactory;
import zombie.characters.SurvivorFactory.SurvivorType;
import zombie.debug.DebugLog;
import zombie.iso.IsoWorld;

public class NPCPlayerFactory {
   public static IsoNPC createFromDesc(SurvivorDesc var0, float var1, float var2, float var3) {
      try {
         IsoNPC var4 = new IsoNPC(IsoWorld.instance.currentCell, var0, (int)var1, (int)var2, (int)var3);
         var4.setX(var1);
         var4.setY(var2);
         var4.setZ(var3);
         var4.setFemale(var0.isFemale());
         if (var0.getVoicePrefix() != null) {
            var4.getDescriptor().setVoicePrefix(var0.getVoicePrefix());
         }

         return var4;
      } catch (Exception var5) {
         DebugLog.log("[NPCFW] NPCPlayerFactory.createFromDesc failed: " + var5.getMessage());
         var5.printStackTrace();
         return null;
      }
   }

   public static IsoNPC create(boolean var0, float var1, float var2, float var3) {
      try {
         SurvivorDesc var4 = SurvivorFactory.CreateSurvivor(SurvivorType.Neutral, var0);
         IsoNPC var5 = new IsoNPC(IsoWorld.instance.currentCell, var4, (int)var1, (int)var2, (int)var3);
         var5.setX(var1);
         var5.setY(var2);
         var5.setZ(var3);
         var5.setFemale(var0);
         if (var5.getDescriptor() != null) {
            var5.getDescriptor().setVoicePrefix(var0 ? "VoiceFemale" : "VoiceMale");
         }

         IsoWorld.instance.currentCell.getObjectList().remove(var5);
         var5.removeFromWorld();
         var5.removeFromSquare();
         return var5;
      } catch (Exception var6) {
         DebugLog.log("[NPCFW] NPCPlayerFactory.create failed: " + var6.getMessage());
         var6.printStackTrace();
         return null;
      }
   }
}
