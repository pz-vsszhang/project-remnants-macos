package npcfw.speech;

import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class WhisperServer {
   private static final long START_TIMEOUT_MS = 40000L;
   private final SpeechSettings settings;
   private Process process;
   private int port;
   private volatile long lastUsed = System.currentTimeMillis();
   private boolean hookInstalled;

   public WhisperServer(SpeechSettings var1) {
      this.settings = var1;
   }

   public synchronized int ensureRunning() throws SpeechException {
      this.touch();
      if (this.process != null && this.process.isAlive()) {
         return this.port;
      } else {
         this.process = null;
         if (!this.settings.serverPresent()) {
            throw new SpeechException(SpeechText.engineMissing());
         } else if (!this.settings.modelPresent()) {
            throw new SpeechException(SpeechText.modelMissing());
         } else {
            this.terminateOrphan();

            int var1;
            try {
               var1 = freePort();
            } catch (IOException var6) {
               throw new SpeechException(SpeechText.engineFailed(), var6);
            }

            ArrayList var2 = new ArrayList();
            var2.add(this.settings.server.toString());
            var2.add("-m");
            var2.add(this.settings.model.toString());
            var2.add("--host");
            var2.add("127.0.0.1");
            var2.add("--port");
            var2.add(Integer.toString(var1));
            var2.add("-t");
            var2.add(Integer.toString(this.settings.threads));
            var2.add("-l");
            var2.add(this.settings.language);
            var2.add("-sns");
            if (this.settings.audioContext > 0) {
               var2.add("-ac");
               var2.add(Integer.toString(this.settings.audioContext));
            }

            Process var3;
            try {
               var3 = new ProcessBuilder(var2)
                  .directory(this.settings.server.getParent().toFile())
                  .redirectErrorStream(true)
                  .redirectOutput(Redirect.DISCARD)
                  .start();
            } catch (IOException var5) {
               throw new SpeechException(SpeechText.engineFailed(), var5);
            }

            this.process = var3;
            this.port = var1;
            this.installHook();
            this.writePid(var3.pid());
            if (!waitUntilListening(var3, var1)) {
               this.stopLocked();
               throw new SpeechException(SpeechText.engineFailed());
            } else {
               System.out
                  .println(
                     "[NPCFW][Speech] server ready on port " + var1 + " with " + this.settings.model.getFileName() + " (" + this.settings.threads + " threads)"
                  );
               return this.port;
            }
         }
      }
   }

   public synchronized boolean isRunning() {
      return this.process != null && this.process.isAlive();
   }

   public void touch() {
      this.lastUsed = System.currentTimeMillis();
   }

   public synchronized void stopIfIdle() {
      if (this.process != null && System.currentTimeMillis() - this.lastUsed >= this.settings.idleMillis) {
         System.out.println("[NPCFW][Speech] stopping idle server");
         this.stopLocked();
      }
   }

   public synchronized void stop() {
      this.stopLocked();
   }

   private void stopLocked() {
      Process var1 = this.process;
      this.process = null;
      if (var1 != null) {
         var1.destroy();

         try {
            if (!var1.waitFor(1500L, TimeUnit.MILLISECONDS)) {
               var1.destroyForcibly();
            }
         } catch (InterruptedException var4) {
            var1.destroyForcibly();
            Thread.currentThread().interrupt();
         }
      }

      try {
         Files.deleteIfExists(this.pidFile());
      } catch (IOException var3) {
      }
   }

   private void installHook() {
      if (!this.hookInstalled) {
         this.hookInstalled = true;

         try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
               Process var1 = this.process;
               if (var1 != null) {
                  var1.destroyForcibly();
               }
            }, "NPCFW-Speech-Exit"));
         } catch (SecurityException | IllegalStateException var2) {
         }
      }
   }

   private Path pidFile() {
      return this.settings.directory.resolve("server.pid");
   }

   private void writePid(long var1) {
      try {
         Files.write(this.pidFile(), Long.toString(var1).getBytes(StandardCharsets.US_ASCII));
      } catch (IOException var4) {
      }
   }

   private void terminateOrphan() {
      Path var1 = this.pidFile();

      try {
         if (Files.isRegularFile(var1)) {
            long var2 = Long.parseLong(new String(Files.readAllBytes(var1), StandardCharsets.US_ASCII).trim());
            ProcessHandle.of(var2).ifPresent(var0 -> {
               boolean var1x = var0.info().command().map(var0x -> var0x.toLowerCase(Locale.ROOT).endsWith("whisper-server.exe")).orElse(false);
               if (var1x) {
                  System.out.println("[NPCFW][Speech] stopping a leftover server from an earlier session");
                  var0.destroyForcibly();
               }
            });
            return;
         }
      } catch (NumberFormatException | IOException var13) {
         return;
      } finally {
         try {
            Files.deleteIfExists(var1);
         } catch (IOException var12) {
         }
      }
   }

   private static int freePort() throws IOException {
      int var1;
      try (ServerSocket var0 = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
         var1 = var0.getLocalPort();
      }

      return var1;
   }

   private static boolean waitUntilListening(Process var0, int var1) {
      long var2 = System.currentTimeMillis() + 40000L;

      while (System.currentTimeMillis() < var2) {
         if (!var0.isAlive()) {
            return false;
         }

         try {
            boolean var5;
            try (Socket var4 = new Socket()) {
               var4.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), var1), 300);
               var5 = true;
            }

            return var5;
         } catch (IOException var10) {
            try {
               Thread.sleep(100L);
            } catch (InterruptedException var7) {
               Thread.currentThread().interrupt();
               return false;
            }
         }
      }

      return false;
   }
}
