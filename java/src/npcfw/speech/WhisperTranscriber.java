package npcfw.speech;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class WhisperTranscriber implements Transcriber {
   private static final int REQUEST_TIMEOUT_MS = 30000;
   private static final long SETTINGS_CACHE_MS = 2000L;
   private final Object lock = new Object();
   private SpeechSettings settings;
   private long settingsLoadedAt;
   private WhisperServer server;
   private SpeechSettings serverSettings;
   private ScheduledExecutorService janitor;

   @Override
   public String unavailableReason() {
      SpeechSettings var1 = this.current();
      if (!var1.serverPresent()) {
         return SpeechText.engineMissing();
      } else {
         return !var1.modelPresent() ? SpeechText.modelMissing() : null;
      }
   }

   @Override
   public void warmup() {
      if (this.unavailableReason() == null) {
         Thread var1 = new Thread(() -> {
            try {
               this.serverFor(this.current()).ensureRunning();
            } catch (SpeechException var2) {
               System.out.println("[NPCFW][Speech] warm-up failed: " + var2.getMessage());
            }
         }, "NPCFW-Speech-Warmup");
         var1.setDaemon(true);
         var1.start();
      }
   }

   @Override
   public String transcribe(byte[] var1, String var2) throws SpeechException {
      SpeechSettings var3 = this.current();
      WhisperServer var4 = this.serverFor(var3);
      int var5 = var4.ensureRunning();

      try {
         String var6 = WhisperClient.transcribe(var5, var1, var2, 30000);
         var4.touch();
         return var6;
      } catch (IOException var7) {
         System.out.println("[NPCFW][Speech] request failed: " + var7.getMessage());
         var4.stop();
         throw new SpeechException(SpeechText.recognitionFailed(), var7);
      }
   }

   @Override
   public void shutdown() {
      synchronized (this.lock) {
         if (this.server != null) {
            this.server.stop();
         }

         this.server = null;
         this.serverSettings = null;
         if (this.janitor != null) {
            this.janitor.shutdownNow();
         }

         this.janitor = null;
      }
   }

   private SpeechSettings current() {
      synchronized (this.lock) {
         long var2 = System.currentTimeMillis();
         if (this.settings == null || var2 - this.settingsLoadedAt > 2000L) {
            this.settings = SpeechSettings.load();
            this.settingsLoadedAt = var2;
         }

         return this.settings;
      }
   }

   private WhisperServer serverFor(SpeechSettings var1) {
      synchronized (this.lock) {
         if (this.server != null && !sameServer(this.serverSettings, var1)) {
            this.server.stop();
            this.server = null;
         }

         if (this.server == null) {
            this.server = new WhisperServer(var1);
            this.serverSettings = var1;
         }

         if (this.janitor == null) {
            this.janitor = Executors.newSingleThreadScheduledExecutor(var0 -> {
               Thread var1x = new Thread(var0, "NPCFW-Speech-Idle");
               var1x.setDaemon(true);
               return var1x;
            });
            this.janitor.scheduleWithFixedDelay(this::stopIdle, 1L, 1L, TimeUnit.MINUTES);
         }

         return this.server;
      }
   }

   private void stopIdle() {
      WhisperServer var1;
      synchronized (this.lock) {
         var1 = this.server;
      }

      if (var1 != null) {
         var1.stopIfIdle();
      }
   }

   private static boolean sameServer(SpeechSettings var0, SpeechSettings var1) {
      return var0 != null
         && var1 != null
         && var0.directory.equals(var1.directory)
         && Objects.equals(var0.model, var1.model)
         && var0.threads == var1.threads
         && var0.audioContext == var1.audioContext
         && var0.language.equals(var1.language);
   }
}
