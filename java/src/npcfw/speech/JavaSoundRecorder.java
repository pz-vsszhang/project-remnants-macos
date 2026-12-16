package npcfw.speech;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import javax.sound.sampled.DataLine.Info;

public final class JavaSoundRecorder implements Recorder, MicStream {
   private static final int[] RATES = new int[]{16000, 44100, 48000};
   private final int maxSeconds;
   private final Object lock = new Object();
   private TargetDataLine line;
   private Thread pump;
   private ByteArrayOutputStream buffer;
   private volatile boolean running;
   private int rate;
   private TargetDataLine streamLine;
   private Thread streamPump;
   private volatile boolean streaming;
   private volatile String streamFailure;

   public JavaSoundRecorder(int var1) {
      this.maxSeconds = var1;
   }

   private static JavaSoundRecorder.OpenedLine openLine() throws SpeechException {
      boolean var0 = false;

      for (int var4 : RATES) {
         AudioFormat var5 = new AudioFormat(var4, 16, 1, true, false);
         Info var6 = new Info(TargetDataLine.class, var5);

         try {
            if (AudioSystem.isLineSupported(var6)) {
               var0 = true;
               TargetDataLine var7 = (TargetDataLine)AudioSystem.getLine(var6);
               var7.open(var5, var4 / 4 * 2);
               return new JavaSoundRecorder.OpenedLine(var7, var4);
            }
         } catch (IllegalArgumentException | SecurityException | LineUnavailableException var8) {
         }
      }

      throw new SpeechException(var0 ? SpeechText.microphoneBusy() : SpeechText.noMicrophone());
   }

   @Override
   public void start() throws SpeechException {
      synchronized (this.lock) {
         if (this.running) {
            this.cancel();
         }

         this.closeStream();
         JavaSoundRecorder.OpenedLine var2 = openLine();
         this.line = var2.line;
         this.rate = var2.rate;
         this.buffer = new ByteArrayOutputStream();
         this.running = true;
         this.line.start();
         TargetDataLine var3 = this.line;
         ByteArrayOutputStream var4 = this.buffer;
         int var5 = this.maxSeconds * this.rate * 2;
         this.pump = new Thread(() -> this.pump(var3, var4, var5), "NPCFW-Speech-Mic");
         this.pump.setDaemon(true);
         this.pump.start();
      }
   }

   private void pump(TargetDataLine var1, ByteArrayOutputStream var2, int var3) {
      byte[] var4 = new byte[Math.max(640, this.rate / 10 * 2)];

      while (this.running) {
         int var5 = var1.read(var4, 0, var4.length);
         if (var5 <= 0) {
            break;
         }

         synchronized (var2) {
            int var7 = var3 - var2.size();
            if (var7 <= 0) {
               break;
            }

            var2.write(var4, 0, Math.min(var5, var7));
         }
      }
   }

   @Override
   public Capture stop() throws SpeechException {
      byte[] var1;
      int var2;
      synchronized (this.lock) {
         if (!this.running) {
            throw new SpeechException(SpeechText.notListening());
         }

         this.running = false;
         this.closeLine();
         this.joinPump();
         var2 = this.rate;
         synchronized (this.buffer) {
            var1 = this.buffer.toByteArray();
         }

         this.buffer = null;
      }

      return new Capture(Capture.resampleTo16k(var1, var2));
   }

   @Override
   public void cancel() {
      synchronized (this.lock) {
         this.running = false;
         this.closeLine();
         this.joinPump();
         this.buffer = null;
      }
   }

   @Override
   public void open(MicStream.Sink var1) throws SpeechException {
      synchronized (this.lock) {
         if (this.running) {
            this.cancel();
         }

         this.closeStream();
         JavaSoundRecorder.OpenedLine var3 = openLine();
         this.streamLine = var3.line;
         this.streamFailure = null;
         this.streaming = true;
         var3.line.start();
         TargetDataLine var4 = var3.line;
         int var5 = var3.rate;
         this.streamPump = new Thread(() -> this.streamPump(var4, var5, var1), "NPCFW-Speech-HandsFree");
         this.streamPump.setDaemon(true);
         this.streamPump.start();
      }
   }

   @Override
   public void close() {
      synchronized (this.lock) {
         this.closeStream();
      }
   }

   @Override
   public String failure() {
      return this.streamFailure;
   }

   private void streamPump(TargetDataLine var1, int var2, MicStream.Sink var3) {
      byte[] var4 = new byte[Math.max(640, var2 / 10 * 2)];

      try {
         while (this.streaming) {
            int var5 = var1.read(var4, 0, var4.length);
            if (var5 <= 0) {
               if (this.streaming) {
                  this.streamFailure = SpeechText.microphoneLost();
               }
               break;
            }

            int var6 = var5 & -2;
            if (var6 > 0) {
               var3.accept(Capture.resampleTo16k(Arrays.copyOf(var4, var6), var2));
            }
         }
      } catch (RuntimeException var7) {
         if (this.streaming) {
            this.streamFailure = SpeechText.microphoneLost();
         }
      }
   }

   private void closeStream() {
      this.streaming = false;
      TargetDataLine var1 = this.streamLine;
      this.streamLine = null;
      if (var1 != null) {
         try {
            var1.stop();
            var1.flush();
            var1.close();
         } catch (RuntimeException var5) {
         }
      }

      Thread var2 = this.streamPump;
      this.streamPump = null;
      if (var2 != null && var2 != Thread.currentThread()) {
         try {
            var2.join(500L);
         } catch (InterruptedException var4) {
            Thread.currentThread().interrupt();
         }
      }
   }

   private void closeLine() {
      if (this.line != null) {
         try {
            this.line.stop();
            this.line.flush();
            this.line.close();
         } catch (RuntimeException var5) {
         } finally {
            this.line = null;
         }
      }
   }

   private void joinPump() {
      Thread var1 = this.pump;
      this.pump = null;
      if (var1 != null) {
         try {
            var1.join(500L);
         } catch (InterruptedException var3) {
            Thread.currentThread().interrupt();
         }
      }
   }

   private static final class OpenedLine {
      final TargetDataLine line;
      final int rate;

      OpenedLine(TargetDataLine var1, int var2) {
         this.line = var1;
         this.rate = var2;
      }
   }
}
