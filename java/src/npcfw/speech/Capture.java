package npcfw.speech;

public final class Capture {
   public static final int SAMPLE_RATE = 16000;
   public final byte[] pcm;
   public final double peak;
   public final double rms;
   public final long millis;

   public Capture(byte[] var1) {
      this.pcm = var1;
      int var2 = var1.length / 2;
      double var3 = 0.0;
      double var5 = 0.0;

      for (int var7 = 0; var7 < var2; var7++) {
         double var8 = (short)(var1[2 * var7] & 255 | var1[2 * var7 + 1] << 8) / 32768.0;
         double var10 = Math.abs(var8);
         if (var10 > var3) {
            var3 = var10;
         }

         var5 += var8 * var8;
      }

      this.peak = var3;
      this.rms = var2 == 0 ? 0.0 : Math.sqrt(var5 / var2);
      this.millis = var2 * 1000L / 16000L;
   }

   public static byte[] resampleTo16k(byte[] var0, int var1) {
      if (var1 == 16000) {
         return var0;
      } else {
         int var2 = var0.length / 2;
         int var3 = (int)(var2 * 16000L / var1);
         byte[] var4 = new byte[var3 * 2];
         double var5 = var1 / 16000.0;

         for (int var7 = 0; var7 < var3; var7++) {
            double var8 = var7 * var5;
            int var10 = (int)var8;
            double var11 = var8 - var10;
            int var13 = sample(var0, var10, var2);
            int var14 = sample(var0, var10 + 1, var2);
            int var15 = (int)Math.round(var13 + (var14 - var13) * var11);
            var4[2 * var7] = (byte)(var15 & 0xFF);
            var4[2 * var7 + 1] = (byte)(var15 >> 8 & 0xFF);
         }

         return var4;
      }
   }

   private static int sample(byte[] var0, int var1, int var2) {
      int var3 = Math.min(var1, var2 - 1);
      return (short)(var0[2 * var3] & 0xFF | var0[2 * var3 + 1] << 8);
   }
}
