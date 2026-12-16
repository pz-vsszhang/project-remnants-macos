package npcfw.safehouse.social;

public final class SafehouseSocialSchedule {
   private SafehouseSocialSchedule() {
   }

   public static boolean isSocialHour(float var0) {
      if (!Float.isFinite(var0)) {
         var0 = 12.0F;
      }

      var0 %= 24.0F;
      if (var0 < 0.0F) {
         var0 += 24.0F;
      }

      return var0 >= 6.5F && var0 < 23.0F;
   }

   public static float interest(float var0, float var1, float var2) {
      var0 = clamp01(var0);
      var1 = clamp01(var1);
      var2 = clamp01(var2);
      return Math.min(0.76F, 0.4F + var0 * 0.38F + var1 * 0.2F + var2 * 0.08F);
   }

   public static boolean shouldStart(float var0, float var1, float var2, float var3, float var4) {
      return isSocialHour(var0) && clampRoll(var4) < interest(var1, var2, var3);
   }

   public static double retryDelayHours(float var0) {
      return (15.0 + clampRoll(var0) * 25.0) / 60.0;
   }

   public static double completionCooldownHours(float var0) {
      return 2.0 + clampRoll(var0) * 1.5;
   }

   public static double sessionDurationHours(float var0) {
      float var1 = clampRoll(var0);
      return var1 < 0.75F ? (7.0 + var1 / 0.75F * 8.0) / 60.0 : (20.0 + (var1 - 0.75F) / 0.25F * 15.0) / 60.0;
   }

   private static float clamp01(float var0) {
      return !Float.isFinite(var0) ? 0.0F : Math.max(0.0F, Math.min(1.0F, var0));
   }

   private static float clampRoll(float var0) {
      return Float.isFinite(var0) && !(var0 <= 0.0F) ? Math.min(0.999999F, var0) : 0.0F;
   }
}
