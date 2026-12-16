package npcfw.speech;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

public final class SpeechPrompt {
   static final int MAX_NAMES = 12;
   static final String BASE = "Survivor orders and talk in Project Zomboid. Words: safehouse, armory, storage, crowbar, bandage, bandages, shotgun, rifle, magazine, ammo, pantry, passenger seat, loot, reload, Muldraugh.";

   private SpeechPrompt() {
   }

   public static String build(List<String> var0) {
      LinkedHashSet var1 = new LinkedHashSet();
      if (var0 != null) {
         for (String var3 : var0) {
            String var4 = sanitize(var3);
            if (var4.length() >= 2) {
               var1.add(var4);
            }

            if (var1.size() >= 12) {
               break;
            }
         }
      }

      return var1.isEmpty()
         ? "Survivor orders and talk in Project Zomboid. Words: safehouse, armory, storage, crowbar, bandage, bandages, shotgun, rifle, magazine, ammo, pantry, passenger seat, loot, reload, Muldraugh."
         : "Survivor orders and talk in Project Zomboid. Words: safehouse, armory, storage, crowbar, bandage, bandages, shotgun, rifle, magazine, ammo, pantry, passenger seat, loot, reload, Muldraugh. Names: "
            + String.join(", ", new ArrayList<>(var1))
            + ".";
   }

   static String sanitize(String var0) {
      if (var0 == null) {
         return "";
      } else {
         String var1 = var0.replaceAll("[^\\p{L}\\p{N} '\\-]", " ").replaceAll("\\s+", " ").trim();
         if (var1.length() > 24) {
            var1 = var1.substring(0, 24).trim();
         }

         return var1.toLowerCase(Locale.ROOT).equals("survivor") ? "" : var1;
      }
   }
}
