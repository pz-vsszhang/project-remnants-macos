package npcfw.speech;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class TranscriptCleaner {
   private static final Set<String> SILENCE_HALLUCINATIONS = new HashSet<>(
      Arrays.asList("thank you", "thanks for watching", "thank you for watching", "you", "bye", "bye bye", "the end", "subtitles by the amaraorg community")
   );
   static final double QUIET_RMS = 0.004;
   static final double SILENT_PEAK = 8.0E-4;

   private TranscriptCleaner() {
   }

   public static boolean isSilent(Capture var0) {
      return var0.peak < 8.0E-4;
   }

   public static String clean(String var0, Capture var1) {
      if (var0 == null) {
         return "";
      } else {
         String var2 = var0.replaceAll("\\[[^\\]]*\\]", " ")
            .replaceAll("\\([^)]*\\)", " ")
            .replaceAll("\\*[^*]*\\*", " ")
            .replaceAll("[\\u266A\\u266B\\u266C]+", " ")
            .replaceAll("\\s+", " ")
            .trim();
         var2 = stripQuotes(var2);
         if (var2.isEmpty()) {
            return "";
         } else {
            String var3 = var2.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\s+", " ").trim();
            if (var3.isEmpty()) {
               return "";
            } else {
               return var1 != null && var1.rms < 0.004 && SILENCE_HALLUCINATIONS.contains(var3) ? "" : var2;
            }
         }
      }
   }

   private static String stripQuotes(String var0) {
      String var1 = var0;

      while (var1.length() >= 2 && (var1.startsWith("\"") && var1.endsWith("\"") || var1.startsWith("“") && var1.endsWith("”"))) {
         var1 = var1.substring(1, var1.length() - 1).trim();
      }

      return var1;
   }
}
