package npcfw.core;

import zombie.core.Translator;

public final class NPCTranslation {
   private NPCTranslation() {
   }

   public static String text(String var0, String var1, Object... var2) {
      String var3 = null;

      try {
         var3 = Translator.getTextOrNull(var0, var2);
      } catch (Throwable var6) {
      }

      if (var3 != null) {
         return var3;
      } else {
         String var4 = var1 != null ? var1 : "";

         for (int var5 = var2.length - 1; var5 >= 0; var5--) {
            var4 = var4.replace("%" + (var5 + 1), String.valueOf(var2[var5]));
         }

         return var4;
      }
   }
}
