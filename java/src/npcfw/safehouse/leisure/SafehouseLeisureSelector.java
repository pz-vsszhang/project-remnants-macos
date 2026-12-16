package npcfw.safehouse.leisure;

public final class SafehouseLeisureSelector {
   private SafehouseLeisureSelector() {
   }

   public static SafehouseLeisureSelector.Weights weights(
      float var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      boolean var8,
      boolean var9,
      boolean var10,
      boolean var11,
      boolean var12
   ) {
      var0 = clamp01(var0);
      var1 = clamp01(var1);
      var2 = clamp01(var2);
      var3 = clamp01(var3);
      var4 = clamp01(var4);
      var5 = clamp01(var5);
      var6 = clamp01(var6);
      var7 = clamp01(var7);
      float var13 = var8 ? 0.8F + var0 * 4.0F + var1 * 2.0F + var2 * 1.1F : 0.0F;
      if (var3 > 0.72F) {
         var13 *= 0.45F;
      }

      float var14 = var9 ? 0.7F + var0 * 5.0F + var1 * 3.5F + var2 * 1.7F : 0.0F;
      float var15 = var10 ? 0.75F + var0 * 5.4F + var1 * 3.8F + var2 * 1.8F : 0.0F;
      float var16 = var11 ? 0.45F + var3 * 7.0F + (1.0F - var4) * 5.0F + var5 * 2.0F : 0.0F;
      boolean var17 = var12 && var3 < 0.38F && var4 > 0.55F && var5 < 0.18F && var6 < 0.32F && var7 < 0.32F;
      float var18 = var17 ? 0.35F + var4 * 1.6F + (1.0F - var0) * 0.3F : 0.0F;
      return new SafehouseLeisureSelector.Weights(var13, var14, var15, var16, var18, 0.0F);
   }

   public static SafehouseLeisureSelector.Weights withStroll(SafehouseLeisureSelector.Weights var0, float var1) {
      return var0 == null
         ? null
         : new SafehouseLeisureSelector.Weights(
            var0.read,
            var0.television,
            var0.vhs,
            var0.rest,
            var0.exercise,
            var1,
            var0.radio,
            var0.music,
            var0.smoke,
            var0.window,
            var0.journal,
            var0.map,
            var0.weapon,
            var0.ammunition,
            var0.tool,
            var0.wetClothing,
            var0.device,
            var0.security,
            var0.bath
         );
   }

   public static SafehouseLeisureSelector.Weights withSmartActivities(
      SafehouseLeisureSelector.Weights var0, float var1, float var2, float var3, float var4, float var5, float var6
   ) {
      return var0 == null
         ? null
         : new SafehouseLeisureSelector.Weights(
            var0.read,
            var0.television,
            var0.vhs,
            var0.rest,
            var0.exercise,
            var0.stroll,
            var1,
            var2,
            var3,
            var4,
            var5,
            var6,
            var0.weapon,
            var0.ammunition,
            var0.tool,
            var0.wetClothing,
            var0.device,
            var0.security,
            var0.bath
         );
   }

   public static SafehouseLeisureSelector.Weights withEquipmentReadiness(SafehouseLeisureSelector.Weights var0, float var1, float var2, float var3) {
      return var0 == null
         ? null
         : new SafehouseLeisureSelector.Weights(
            var0.read,
            var0.television,
            var0.vhs,
            var0.rest,
            var0.exercise,
            var0.stroll,
            var0.radio,
            var0.music,
            var0.smoke,
            var0.window,
            var0.journal,
            var0.map,
            var1,
            var2,
            var3,
            var0.wetClothing,
            var0.device,
            var0.security,
            var0.bath
         );
   }

   public static SafehouseLeisureSelector.Weights withResidentUpkeep(SafehouseLeisureSelector.Weights var0, float var1, float var2, float var3) {
      return var0 == null
         ? null
         : new SafehouseLeisureSelector.Weights(
            var0.read,
            var0.television,
            var0.vhs,
            var0.rest,
            var0.exercise,
            var0.stroll,
            var0.radio,
            var0.music,
            var0.smoke,
            var0.window,
            var0.journal,
            var0.map,
            var0.weapon,
            var0.ammunition,
            var0.tool,
            var1,
            var2,
            var3,
            var0.bath
         );
   }

   public static SafehouseLeisureSelector.Weights withBathing(SafehouseLeisureSelector.Weights var0, float var1) {
      return var0 == null
         ? null
         : new SafehouseLeisureSelector.Weights(
            var0.read,
            var0.television,
            var0.vhs,
            var0.rest,
            var0.exercise,
            var0.stroll,
            var0.radio,
            var0.music,
            var0.smoke,
            var0.window,
            var0.journal,
            var0.map,
            var0.weapon,
            var0.ammunition,
            var0.tool,
            var0.wetClothing,
            var0.device,
            var0.security,
            var1
         );
   }

   public static SafehouseLeisureSelector.Weights forTimeOfDay(SafehouseLeisureSelector.Weights var0, float var1) {
      if (var0 == null) {
         return null;
      } else {
         if (!Float.isFinite(var1)) {
            var1 = 12.0F;
         }

         var1 %= 24.0F;
         if (var1 < 0.0F) {
            var1 += 24.0F;
         }

         boolean var2 = var1 >= 7.0F && var1 < 18.0F;
         boolean var3 = var1 >= 18.0F && var1 < 24.0F;
         boolean var4 = var1 >= 6.0F && var1 < 10.0F || var1 >= 15.0F && var1 < 19.0F;
         float var5 = var3 ? 1.35F : (var2 ? 0.62F : 0.85F);
         float var6 = var3 ? 1.05F : (var2 ? 0.78F : 1.18F);
         float var7 = var4 ? 1.35F : (var1 >= 0.0F && var1 < 6.0F ? 0.08F : 0.65F);
         float var8 = var2 ? 1.45F : (var3 ? 0.72F : 0.18F);
         float var9 = var3 ? 1.22F : (var2 ? 0.82F : 0.65F);
         float var10 = var3 ? 1.32F : (var2 ? 0.78F : 0.72F);
         float var11 = var2 ? 1.42F : (var3 ? 0.85F : 0.32F);
         float var12 = var3 ? 1.35F : (var2 ? 0.72F : 0.92F);
         float var13 = var2 ? 1.28F : (var3 ? 0.72F : 0.35F);
         return new SafehouseLeisureSelector.Weights(
            var0.read,
            var0.television * var5,
            var0.vhs * var5,
            var0.rest * var6,
            var0.exercise * var7,
            var0.stroll * var8,
            var0.radio * var9,
            var0.music * var10,
            var0.smoke,
            var0.window * var11,
            var0.journal * var12,
            var0.map * var13,
            var0.weapon,
            var0.ammunition,
            var0.tool,
            var0.wetClothing,
            var0.device,
            var0.security * (var2 ? 1.15F : (var3 ? 0.9F : 0.55F)),
            var0.bath
         );
      }
   }

   public static SafehouseLeisureSelector.Weights blocked(SafehouseLeisureSelector.Weights var0, SafehouseLeisureSelector.Activity var1) {
      return var0 != null && var1 != null
         ? new SafehouseLeisureSelector.Weights(
            var1 == SafehouseLeisureSelector.Activity.READ ? 0.0F : var0.read,
            var1 == SafehouseLeisureSelector.Activity.WATCH_TV ? 0.0F : var0.television,
            var1 == SafehouseLeisureSelector.Activity.WATCH_VHS ? 0.0F : var0.vhs,
            var1 == SafehouseLeisureSelector.Activity.REST ? 0.0F : var0.rest,
            var1 == SafehouseLeisureSelector.Activity.EXERCISE ? 0.0F : var0.exercise,
            var1 == SafehouseLeisureSelector.Activity.STROLL ? 0.0F : var0.stroll,
            var1 == SafehouseLeisureSelector.Activity.LISTEN_RADIO ? 0.0F : var0.radio,
            var1 == SafehouseLeisureSelector.Activity.LISTEN_MUSIC ? 0.0F : var0.music,
            var1 == SafehouseLeisureSelector.Activity.SMOKE ? 0.0F : var0.smoke,
            var1 == SafehouseLeisureSelector.Activity.OBSERVE_WINDOW ? 0.0F : var0.window,
            var1 == SafehouseLeisureSelector.Activity.WRITE_JOURNAL ? 0.0F : var0.journal,
            var1 == SafehouseLeisureSelector.Activity.PLAN_MAP ? 0.0F : var0.map,
            var1 == SafehouseLeisureSelector.Activity.CHECK_WEAPON ? 0.0F : var0.weapon,
            var1 == SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION ? 0.0F : var0.ammunition,
            var1 == SafehouseLeisureSelector.Activity.CHECK_TOOL ? 0.0F : var0.tool,
            var1 == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING ? 0.0F : var0.wetClothing,
            var1 == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE ? 0.0F : var0.device,
            var1 == SafehouseLeisureSelector.Activity.INSPECT_SECURITY ? 0.0F : var0.security,
            var1 == SafehouseLeisureSelector.Activity.BATHE ? 0.0F : var0.bath
         )
         : var0;
   }

   public static SafehouseLeisureSelector.Weights only(SafehouseLeisureSelector.Weights var0, SafehouseLeisureSelector.Activity var1) {
      return var0 != null && var1 != null
         ? new SafehouseLeisureSelector.Weights(
            var1 == SafehouseLeisureSelector.Activity.READ ? var0.read : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.WATCH_TV ? var0.television : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.WATCH_VHS ? var0.vhs : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.REST ? var0.rest : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.EXERCISE ? var0.exercise : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.STROLL ? var0.stroll : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.LISTEN_RADIO ? var0.radio : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.LISTEN_MUSIC ? var0.music : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.SMOKE ? var0.smoke : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.OBSERVE_WINDOW ? var0.window : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.WRITE_JOURNAL ? var0.journal : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.PLAN_MAP ? var0.map : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.CHECK_WEAPON ? var0.weapon : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION ? var0.ammunition : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.CHECK_TOOL ? var0.tool : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING ? var0.wetClothing : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE ? var0.device : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.INSPECT_SECURITY ? var0.security : 0.0F,
            var1 == SafehouseLeisureSelector.Activity.BATHE ? var0.bath : 0.0F
         )
         : var0;
   }

   public static SafehouseLeisureSelector.Activity choose(SafehouseLeisureSelector.Weights var0, float var1) {
      if (var0 != null && !(var0.total <= 0.0F)) {
         float var2 = clampRoll(var1) * var0.total;
         if ((var2 = var2 - var0.read) < 0.0F) {
            return SafehouseLeisureSelector.Activity.READ;
         } else if ((var2 = var2 - var0.television) < 0.0F) {
            return SafehouseLeisureSelector.Activity.WATCH_TV;
         } else if ((var2 = var2 - var0.vhs) < 0.0F) {
            return SafehouseLeisureSelector.Activity.WATCH_VHS;
         } else if ((var2 = var2 - var0.rest) < 0.0F) {
            return SafehouseLeisureSelector.Activity.REST;
         } else if ((var2 = var2 - var0.exercise) < 0.0F) {
            return SafehouseLeisureSelector.Activity.EXERCISE;
         } else if ((var2 = var2 - var0.stroll) < 0.0F) {
            return SafehouseLeisureSelector.Activity.STROLL;
         } else if ((var2 = var2 - var0.radio) < 0.0F) {
            return SafehouseLeisureSelector.Activity.LISTEN_RADIO;
         } else if ((var2 = var2 - var0.music) < 0.0F) {
            return SafehouseLeisureSelector.Activity.LISTEN_MUSIC;
         } else if ((var2 = var2 - var0.smoke) < 0.0F) {
            return SafehouseLeisureSelector.Activity.SMOKE;
         } else if ((var2 = var2 - var0.window) < 0.0F) {
            return SafehouseLeisureSelector.Activity.OBSERVE_WINDOW;
         } else if ((var2 = var2 - var0.journal) < 0.0F) {
            return SafehouseLeisureSelector.Activity.WRITE_JOURNAL;
         } else if ((var2 = var2 - var0.map) < 0.0F) {
            return SafehouseLeisureSelector.Activity.PLAN_MAP;
         } else if ((var2 = var2 - var0.weapon) < 0.0F) {
            return SafehouseLeisureSelector.Activity.CHECK_WEAPON;
         } else if ((var2 = var2 - var0.ammunition) < 0.0F) {
            return SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION;
         } else if ((var2 = var2 - var0.tool) < 0.0F) {
            return SafehouseLeisureSelector.Activity.CHECK_TOOL;
         } else if ((var2 = var2 - var0.wetClothing) < 0.0F) {
            return SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING;
         } else if ((var2 = var2 - var0.device) < 0.0F) {
            return SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE;
         } else {
            float var20;
            return (var20 = var2 - var0.security) < 0.0F ? SafehouseLeisureSelector.Activity.INSPECT_SECURITY : SafehouseLeisureSelector.Activity.BATHE;
         }
      } else {
         return null;
      }
   }

   public static SafehouseLeisureSelector.Weights without(SafehouseLeisureSelector.Weights var0, SafehouseLeisureSelector.Activity var1) {
      if (var0 != null && var1 != null) {
         SafehouseLeisureSelector.Weights var2 = new SafehouseLeisureSelector.Weights(
            var1 == SafehouseLeisureSelector.Activity.READ ? 0.0F : var0.read,
            var1 == SafehouseLeisureSelector.Activity.WATCH_TV ? 0.0F : var0.television,
            var1 == SafehouseLeisureSelector.Activity.WATCH_VHS ? 0.0F : var0.vhs,
            var1 == SafehouseLeisureSelector.Activity.REST ? 0.0F : var0.rest,
            var1 == SafehouseLeisureSelector.Activity.EXERCISE ? 0.0F : var0.exercise,
            var1 == SafehouseLeisureSelector.Activity.STROLL ? 0.0F : var0.stroll,
            var1 == SafehouseLeisureSelector.Activity.LISTEN_RADIO ? 0.0F : var0.radio,
            var1 == SafehouseLeisureSelector.Activity.LISTEN_MUSIC ? 0.0F : var0.music,
            var1 == SafehouseLeisureSelector.Activity.SMOKE ? 0.0F : var0.smoke,
            var1 == SafehouseLeisureSelector.Activity.OBSERVE_WINDOW ? 0.0F : var0.window,
            var1 == SafehouseLeisureSelector.Activity.WRITE_JOURNAL ? 0.0F : var0.journal,
            var1 == SafehouseLeisureSelector.Activity.PLAN_MAP ? 0.0F : var0.map,
            var1 == SafehouseLeisureSelector.Activity.CHECK_WEAPON ? 0.0F : var0.weapon,
            var1 == SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION ? 0.0F : var0.ammunition,
            var1 == SafehouseLeisureSelector.Activity.CHECK_TOOL ? 0.0F : var0.tool,
            var1 == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING ? 0.0F : var0.wetClothing,
            var1 == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE ? 0.0F : var0.device,
            var1 == SafehouseLeisureSelector.Activity.INSPECT_SECURITY ? 0.0F : var0.security,
            var1 == SafehouseLeisureSelector.Activity.BATHE ? 0.0F : var0.bath
         );
         return var2.total > 0.0F ? var2 : var0;
      } else {
         return var0;
      }
   }

   private static float clamp01(float var0) {
      return !Float.isFinite(var0) ? 0.0F : Math.max(0.0F, Math.min(1.0F, var0));
   }

   private static float clampRoll(float var0) {
      return Float.isFinite(var0) && !(var0 <= 0.0F) ? Math.min(0.999999F, var0) : 0.0F;
   }

   public static enum Activity {
      READ,
      WATCH_TV,
      WATCH_VHS,
      REST,
      EXERCISE,
      STROLL,
      LISTEN_RADIO,
      LISTEN_MUSIC,
      SMOKE,
      OBSERVE_WINDOW,
      WRITE_JOURNAL,
      PLAN_MAP,
      CHECK_WEAPON,
      PREPARE_AMMUNITION,
      CHECK_TOOL,
      MANAGE_WET_CLOTHING,
      MAINTAIN_DEVICE,
      INSPECT_SECURITY,
      BATHE;
   }

   public static final class Weights {
      public final float read;
      public final float television;
      public final float vhs;
      public final float rest;
      public final float exercise;
      public final float stroll;
      public final float radio;
      public final float music;
      public final float smoke;
      public final float window;
      public final float journal;
      public final float map;
      public final float weapon;
      public final float ammunition;
      public final float tool;
      public final float wetClothing;
      public final float device;
      public final float security;
      public final float bath;
      public final float total;

      Weights(float var1, float var2, float var3, float var4, float var5, float var6) {
         this(var1, var2, var3, var4, var5, var6, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
      }

      Weights(
         float var1,
         float var2,
         float var3,
         float var4,
         float var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         float var14,
         float var15,
         float var16,
         float var17,
         float var18,
         float var19
      ) {
         this.read = Math.max(0.0F, var1);
         this.television = Math.max(0.0F, var2);
         this.vhs = Math.max(0.0F, var3);
         this.rest = Math.max(0.0F, var4);
         this.exercise = Math.max(0.0F, var5);
         this.stroll = Math.max(0.0F, var6);
         this.radio = Math.max(0.0F, var7);
         this.music = Math.max(0.0F, var8);
         this.smoke = Math.max(0.0F, var9);
         this.window = Math.max(0.0F, var10);
         this.journal = Math.max(0.0F, var11);
         this.map = Math.max(0.0F, var12);
         this.weapon = Math.max(0.0F, var13);
         this.ammunition = Math.max(0.0F, var14);
         this.tool = Math.max(0.0F, var15);
         this.wetClothing = Math.max(0.0F, var16);
         this.device = Math.max(0.0F, var17);
         this.security = Math.max(0.0F, var18);
         this.bath = Math.max(0.0F, var19);
         this.total = this.read
            + this.television
            + this.vhs
            + this.rest
            + this.exercise
            + this.stroll
            + this.radio
            + this.music
            + this.smoke
            + this.window
            + this.journal
            + this.map
            + this.weapon
            + this.ammunition
            + this.tool
            + this.wetClothing
            + this.device
            + this.security
            + this.bath;
      }
   }
}
