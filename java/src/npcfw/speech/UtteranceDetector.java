package npcfw.speech;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class UtteranceDetector {
   public static final int FRAME_MILLIS = 20;
   public static final int FRAME_SAMPLES = 320;
   private static final int FRAME_BYTES = 640;
   private static final int TAIL_FRAMES = 10;
   private static final int MIN_BREAK_FRAMES = 6;
   private static final int FLOOR_WINDOW_FRAMES = 100;
   private static final int CALIBRATION_FRAMES = 25;
   private static final int STEADY_FRAMES = 75;
   private static final double STEADY_RATIO = 2.0;
   private static final double FLOOR_PERCENTILE = 0.2;
   private static final double MIN_FLOOR = 5.0E-4;
   private static final double MAX_FLOOR = 0.05;
   private final UtteranceDetector.Settings settings;
   private final ArrayDeque<byte[]> preRoll = new ArrayDeque<>();
   private final int preRollFrames;
   private final double[] floorWindow = new double[100];
   private final double[] floorScratch = new double[100];
   private final double[] steadyRing = new double[75];
   private byte[] pending = new byte[0];
   private ByteArrayOutputStream utterance;
   private double floor = 0.003;
   private double level;
   private boolean speaking;
   private int framesSeen;
   private int floorCount;
   private int floorNext;
   private int loudRun;
   private int silenceRun;
   private int longestSilence;
   private int voicedFrames;
   private int totalFrames;
   private int steadyCount;
   private double voicedEnergy;

   public UtteranceDetector(UtteranceDetector.Settings var1) {
      this.settings = var1;
      this.preRollFrames = Math.max(0, var1.preRollMillis / 20);
   }

   public synchronized List<Capture> feed(byte[] var1) {
      ArrayList var2 = new ArrayList();
      if (var1 != null && var1.length != 0) {
         byte[] var3 = new byte[this.pending.length + var1.length];
         System.arraycopy(this.pending, 0, var3, 0, this.pending.length);
         System.arraycopy(var1, 0, var3, this.pending.length, var1.length);
         short var4 = 0;

         while (var3.length - var4 >= 640) {
            byte[] var5 = Arrays.copyOfRange(var3, var4, var4 + 640);
            var4 += 640;
            Capture var6 = this.onFrame(var5, rms(var5));
            if (var6 != null) {
               var2.add(var6);
            }
         }

         this.pending = Arrays.copyOfRange(var3, var4, var3.length);
         return var2;
      } else {
         return var2;
      }
   }

   public synchronized boolean hearing() {
      return this.speaking;
   }

   public synchronized double level() {
      return this.level;
   }

   public synchronized double noiseFloor() {
      return this.floor;
   }

   public synchronized void reset() {
      this.pending = new byte[0];
      this.preRoll.clear();
      this.clearUtterance();
      this.framesSeen = 0;
      this.floorCount = 0;
      this.floorNext = 0;
      this.floor = 0.003;
      this.level = 0.0;
   }

   private Capture onFrame(byte[] var1, double var2) {
      this.level = var2;
      this.framesSeen++;
      if (this.speaking) {
         this.utterance.write(var1, 0, var1.length);
         this.totalFrames++;
         this.steadyRing[this.steadyCount % 75] = var2;
         this.steadyCount++;
         double var8 = Math.max(this.settings.minEndRms, this.floor * this.settings.endFactor);
         if (var2 >= var8) {
            this.voicedFrames++;
            this.voicedEnergy += var2 * var2;
            this.silenceRun = 0;
         } else {
            this.silenceRun++;
            if (this.silenceRun > this.longestSilence) {
               this.longestSilence = this.silenceRun;
            }
         }

         if (this.silenceRun * 20 >= this.settings.hangMillis) {
            return this.finish(false);
         } else if (this.isSteadyNoise(var8)) {
            this.adoptAmbient();
            return null;
         } else {
            return this.totalFrames * 20 >= this.settings.maxUtteranceMillis ? this.finish(true) : null;
         }
      } else {
         this.recordFloor(var2);
         this.preRoll.addLast(var1);

         while (this.preRoll.size() > this.preRollFrames + this.settings.startFrames) {
            this.preRoll.removeFirst();
         }

         if (this.framesSeen <= 25) {
            this.loudRun = 0;
            return null;
         } else {
            double var4 = Math.max(this.settings.minStartRms, this.floor * this.settings.startFactor);
            this.loudRun = var2 >= var4 ? this.loudRun + 1 : 0;
            if (this.loudRun >= this.settings.startFrames) {
               this.speaking = true;
               this.utterance = new ByteArrayOutputStream();

               for (byte[] var7 : this.preRoll) {
                  this.utterance.write(var7, 0, var7.length);
               }

               this.preRoll.clear();
               this.voicedFrames = this.loudRun;
               this.totalFrames = this.utterance.size() / 640;
               this.silenceRun = 0;
               this.longestSilence = 0;
               this.steadyCount = 0;
               this.voicedEnergy = var2 * var2 * this.loudRun;
            }

            return null;
         }
      }
   }

   private boolean isSteadyNoise(double var1) {
      if (this.steadyCount < 75) {
         return false;
      } else {
         double var3 = Double.MAX_VALUE;
         double var5 = 0.0;

         for (double var10 : this.steadyRing) {
            if (var10 < var3) {
               var3 = var10;
            }

            if (var10 > var5) {
               var5 = var10;
            }
         }

         return var3 >= var1 && var5 < var3 * 2.0;
      }
   }

   private void adoptAmbient() {
      double var1 = 0.0;

      for (double var6 : this.steadyRing) {
         var1 += var6;
      }

      double var8 = var1 / this.steadyRing.length;
      Arrays.fill(this.floorWindow, var8);
      this.floorCount = 100;
      this.floorNext = 0;
      this.floor = Math.max(5.0E-4, Math.min(0.05, var8));
      this.clearUtterance();
      this.preRoll.clear();
   }

   private void recordFloor(double var1) {
      this.floorWindow[this.floorNext] = var1;
      this.floorNext = (this.floorNext + 1) % 100;
      if (this.floorCount < 100) {
         this.floorCount++;
      }

      if (this.floorCount >= 5) {
         System.arraycopy(this.floorWindow, 0, this.floorScratch, 0, this.floorCount);
         Arrays.sort(this.floorScratch, 0, this.floorCount);
         double var3 = this.floorScratch[(int)(this.floorCount * 0.2)];
         this.floor = Math.max(5.0E-4, Math.min(0.05, var3));
      }
   }

   private Capture finish(boolean var1) {
      byte[] var2 = this.utterance.toByteArray();
      int var3 = Math.max(0, this.silenceRun - 10);
      int var4 = Math.max(0, var2.length - var3 * 640);
      int var5 = this.voicedFrames * 20;
      double var6 = this.voicedFrames == 0 ? 0.0 : Math.sqrt(this.voicedEnergy / this.voicedFrames);
      boolean var8 = var1 && this.longestSilence < 6;
      this.clearUtterance();
      if (var8) {
         return null;
      } else {
         return var5 >= this.settings.minVoicedMillis && !(var6 < this.settings.minUtteranceRms) ? new Capture(Arrays.copyOf(var2, var4)) : null;
      }
   }

   private void clearUtterance() {
      this.speaking = false;
      this.utterance = null;
      this.loudRun = 0;
      this.silenceRun = 0;
      this.longestSilence = 0;
      this.voicedFrames = 0;
      this.totalFrames = 0;
      this.steadyCount = 0;
      this.voicedEnergy = 0.0;
   }

   private static double rms(byte[] var0) {
      int var1 = var0.length / 2;
      double var2 = 0.0;

      for (int var4 = 0; var4 < var1; var4++) {
         double var5 = (short)(var0[2 * var4] & 255 | var0[2 * var4 + 1] << 8) / 32768.0;
         var2 += var5 * var5;
      }

      return var1 == 0 ? 0.0 : Math.sqrt(var2 / var1);
   }

   public static final class Settings {
      public double startFactor = 3.0;
      public double endFactor = 1.8;
      public double minStartRms = 0.01;
      public double minEndRms = 0.006;
      public double minUtteranceRms = 0.008;
      public int startFrames = 3;
      public int hangMillis = 600;
      public int preRollMillis = 300;
      public int minVoicedMillis = 300;
      public int maxUtteranceMillis = 12000;

      public UtteranceDetector.Settings withThreshold(double var1) {
         this.minStartRms = var1;
         this.minEndRms = var1 * 0.6;
         this.minUtteranceRms = var1 * 0.8;
         return this;
      }

      public UtteranceDetector.Settings withPause(int var1) {
         this.hangMillis = var1;
         return this;
      }
   }
}
