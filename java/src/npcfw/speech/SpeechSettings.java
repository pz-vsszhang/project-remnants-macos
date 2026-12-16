package npcfw.speech;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

public final class SpeechSettings {
   static final List<String> MODEL_PREFERENCE = Arrays.asList(
      "ggml-base.en.bin", "ggml-small.en-q5_1.bin", "ggml-small.en.bin", "ggml-base.en-q5_1.bin", "ggml-tiny.en.bin"
   );
   static final int DEFAULT_AUDIO_CONTEXT = 640;
   static final long DEFAULT_IDLE_MINUTES = 10L;
   static final double DEFAULT_MIC_THRESHOLD = 0.01;
   static final int DEFAULT_PAUSE_MILLIS = 600;
   public final Path directory;
   public final Path server;
   public final Path model;
   public final int threads;
   public final int audioContext;
   public final String language;
   public final long idleMillis;
   public final double micThreshold;
   public final int pauseMillis;

   private SpeechSettings(Path var1, Path var2, int var3, int var4, String var5, long var6, double var8, int var10) {
      this.directory = var1;
      this.server = var1.resolve("bin").resolve("whisper-server.exe");
      this.model = var2;
      this.threads = var3;
      this.audioContext = var4;
      this.language = var5;
      this.idleMillis = var6;
      this.micThreshold = var8;
      this.pauseMillis = var10;
   }

   public static Path defaultDirectory() {
      String var0 = System.getProperty("npcfw.whisper.dir");
      if (var0 != null && !var0.trim().isEmpty()) {
         return Paths.get(var0.trim());
      } else {
         String var1 = System.getenv("LOCALAPPDATA");
         Path var2 = var1 != null && !var1.isEmpty() ? Paths.get(var1) : Paths.get(System.getProperty("user.home", "."), "AppData", "Local");
         return var2.resolve("ProjectRemnants").resolve("Whisper");
      }
   }

   public static SpeechSettings load() {
      return load(defaultDirectory());
   }

   public static SpeechSettings load(Path var0) {
      Properties var1 = new Properties();
      Path var2 = var0.resolve("speech.properties");
      if (Files.isRegularFile(var2)) {
         try (
            InputStream var3 = Files.newInputStream(var2);
            InputStreamReader var4 = new InputStreamReader(var3, StandardCharsets.UTF_8);
         ) {
            var1.load(var4);
         } catch (IllegalArgumentException | IOException var17) {
         }
      }

      Path var18 = chooseModel(var0.resolve("models"), var1.getProperty("model", "").trim());
      int var19 = Runtime.getRuntime().availableProcessors();
      int var5 = intSetting(var1, "threads", Math.max(2, Math.min(4, var19 / 2)), 1, 16);
      int var6 = intSetting(var1, "audioContext", 640, 0, 1500);
      long var7 = intSetting(var1, "idleMinutes", 10, 1, 240);
      String var9 = var1.getProperty("language", "en").trim();
      if (!var9.matches("[a-z]{2,8}")) {
         var9 = "en";
      }

      double var10 = doubleSetting(var1, "micThreshold", 0.01, 0.002, 0.2);
      int var12 = intSetting(var1, "pauseMillis", 600, 300, 3000);
      return new SpeechSettings(var0, var18, var5, var6, var9, var7 * 60000L, var10, var12);
   }

   public UtteranceDetector.Settings detector() {
      return new UtteranceDetector.Settings().withThreshold(this.micThreshold).withPause(this.pauseMillis);
   }

   private static double doubleSetting(Properties var0, String var1, double var2, double var4, double var6) {
      try {
         double var8 = Double.parseDouble(var0.getProperty(var1, "").trim());
         return !Double.isNaN(var8) && !Double.isInfinite(var8) ? Math.max(var4, Math.min(var6, var8)) : var2;
      } catch (NumberFormatException var10) {
         return var2;
      }
   }

   static Path chooseModel(Path var0, String var1) {
      if (!var1.isEmpty() && var1.equals(Paths.get(var1).getFileName().toString())) {
         Path var2 = var0.resolve(var1);
         if (Files.isRegularFile(var2)) {
            return var2;
         }
      }

      for (String var3 : MODEL_PREFERENCE) {
         Path var4 = var0.resolve(var3);
         if (Files.isRegularFile(var4)) {
            return var4;
         }
      }

      return null;
   }

   private static int intSetting(Properties var0, String var1, int var2, int var3, int var4) {
      try {
         int var5 = Integer.parseInt(var0.getProperty(var1, "").trim());
         return Math.max(var3, Math.min(var4, var5));
      } catch (NumberFormatException var6) {
         return var2;
      }
   }

   public boolean serverPresent() {
      return Files.isRegularFile(this.server);
   }

   public boolean modelPresent() {
      return this.model != null && Files.isRegularFile(this.model);
   }
}
