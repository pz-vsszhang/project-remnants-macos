package npcfw.conversation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import zombie.characters.IsoPlayer;
import zombie.characters.SurvivorDesc;

public final class SpeechHints {
   private SpeechHints() {
   }

   public static List<String> names(IsoPlayer var0, IsoNPC var1) {
      LinkedHashSet var2 = new LinkedHashSet();
      add(var2, var1);

      try {
         NPCManager var3 = NPCManager.getInstance();

         for (String var5 : var3.getPartyMemberIds()) {
            IsoNPC var6 = var3.getNPC(var5);
            if (var6 != null) {
               add(var2, var6);
            }
         }
      } catch (RuntimeException var7) {
      }

      add(var2, var0);
      return new ArrayList<>(var2);
   }

   private static void add(Set<String> var0, IsoPlayer var1) {
      if (var1 != null) {
         try {
            SurvivorDesc var2 = var1.getDescriptor();
            if (var2 == null) {
               return;
            }

            String var3 = var2.getForename() == null ? "" : var2.getForename().trim();
            String var4 = var2.getSurname() == null ? "" : var2.getSurname().trim();
            String var5 = (var3 + " " + var4).trim();
            if (var5.isEmpty()) {
               return;
            }

            var0.add(var5);
            if (!var3.isEmpty()) {
               var0.add(var3);
            }
         } catch (RuntimeException var6) {
         }
      }
   }
}
