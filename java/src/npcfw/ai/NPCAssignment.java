package npcfw.ai;

import java.util.Locale;

public enum NPCAssignment {
   WORLD,
   ACTIVE_PARTY,
   BASE_RESIDENT;

   public static NPCAssignment fromString(String var0, NPCClassification var1) {
      if (var0 != null) {
         try {
            return valueOf(var0.trim().toUpperCase(Locale.ROOT));
         } catch (Exception var3) {
         }
      }

      return var1 != NPCClassification.COMPANION && var1 != NPCClassification.FACTION ? WORLD : ACTIVE_PARTY;
   }
}
