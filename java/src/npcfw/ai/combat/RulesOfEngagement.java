package npcfw.ai.combat;

import zombie.characters.IsoPlayer;

public final class RulesOfEngagement {
   public static final String MIXED = "mixed";
   public static final String MELEE = "melee";
   public static final String RANGED = "ranged";
   public static final String MOD_DATA_KEY = "npcfwROE";

   private RulesOfEngagement() {
   }

   public static String normalize(String var0) {
      if ("melee".equalsIgnoreCase(var0)) {
         return "melee";
      } else {
         return "ranged".equalsIgnoreCase(var0) ? "ranged" : "mixed";
      }
   }

   public static String migrate(String var0, int var1) {
      String var2 = normalize(var0);
      return var1 < 14 && "melee".equals(var2) ? "mixed" : var2;
   }

   public static String storedOn(IsoPlayer var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            Object var1 = var0.getModData().rawget("npcfwROE");
            return var1 instanceof String ? normalize((String)var1) : null;
         } catch (Throwable var2) {
            return null;
         }
      }
   }

   public static void storeOn(IsoPlayer var0, String var1) {
      if (var0 != null) {
         try {
            var0.getModData().rawset("npcfwROE", normalize(var1));
         } catch (Throwable var3) {
         }
      }
   }
}
