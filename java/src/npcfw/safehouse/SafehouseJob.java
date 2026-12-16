package npcfw.safehouse;

import java.util.Locale;
import zombie.core.Translator;

public enum SafehouseJob {
   NONE("Idle"),
   HAULER("Hauler"),
   COOK("Cook"),
   LUMBERJACK("Lumberjack"),
   FARMER("Farmer"),
   GUARD("Guard");

   private final String label;

   private SafehouseJob(String nullxx) {
      this.label = nullxx;
   }

   public String label() {
      try {
         String var1 = Translator.getTextOrNull("IGUI_NPCFW_Job_" + this.name());
         if (var1 != null) {
            return var1;
         }
      } catch (Throwable var2) {
      }

      return this.label;
   }

   public static SafehouseJob fromString(String var0) {
      if (var0 != null) {
         String var1 = var0.trim().toUpperCase(Locale.ROOT);
         if ("IDLE".equals(var1)) {
            var1 = "NONE";
         }

         try {
            return valueOf(var1);
         } catch (Exception var3) {
         }
      }

      return NONE;
   }

   public static String normalizeId(String var0) {
      return fromString(var0).name();
   }

   public static String labelFor(String var0) {
      return fromString(var0).label();
   }
}
