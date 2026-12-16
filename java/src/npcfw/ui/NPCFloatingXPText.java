package npcfw.ui;

import java.util.ArrayList;
import java.util.Iterator;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.Core;
import zombie.iso.IsoCamera;
import zombie.iso.IsoUtils;
import zombie.ui.TextManager;
import zombie.ui.UIFont;

public final class NPCFloatingXPText {
   private static final float MAX_DISTANCE_SQ = 2025.0F;
   private static final long LIFETIME_MS = 2400L;
   private static final long FADE_START_MS = 1500L;
   private static final ArrayList<NPCFloatingXPText.Entry> ENTRIES = new ArrayList<>();

   private NPCFloatingXPText() {
   }

   public static void add(IsoGameCharacter var0, String var1) {
      if (var0 != null && var1 != null && !var1.trim().isEmpty()) {
         synchronized (ENTRIES) {
            int var3 = 0;
            long var4 = System.currentTimeMillis();

            for (NPCFloatingXPText.Entry var7 : ENTRIES) {
               if (var7 != null && var7.character == var0 && var4 - var7.createdAt < 450L) {
                  var3++;
               }
            }

            ENTRIES.add(new NPCFloatingXPText.Entry(var0, var1, var4, Math.min(3, var3)));
         }
      }
   }

   public static void update(int var0) {
      long var1 = System.currentTimeMillis();
      synchronized (ENTRIES) {
         Iterator var4 = ENTRIES.iterator();

         while (var4.hasNext()) {
            NPCFloatingXPText.Entry var5 = (NPCFloatingXPText.Entry)var4.next();
            if (var5 == null || var5.character == null || var1 - var5.createdAt >= 2400L) {
               var4.remove();
            }
         }
      }
   }

   public static void render(int var0) {
      IsoPlayer var1 = viewer(var0);
      if (var1 != null && isValidPlayerIndex(var0)) {
         long var2 = System.currentTimeMillis();
         synchronized (ENTRIES) {
            Iterator var5 = ENTRIES.iterator();

            while (var5.hasNext()) {
               NPCFloatingXPText.Entry var6 = (NPCFloatingXPText.Entry)var5.next();
               if (var6 != null && var6.character != null) {
                  long var7 = var2 - var6.createdAt;
                  if (var7 >= 2400L) {
                     var5.remove();
                  } else if (canShowFor(var1, var6.character)) {
                     float var9 = alpha(var7);
                     float[] var10 = screenPosition(var6.character, var0);
                     float var11 = Math.min(28.0F, (float)var7 * 0.014F) + var6.lane * 13.0F;
                     double var12 = var10[0];
                     double var14 = var10[1] - var11;
                     TextManager.instance.DrawStringCentre(UIFont.Small, var12 + 1.0, var14 + 1.0, var6.text, 0.0, 0.0, 0.0, (double)(var9 * 0.75F));
                     TextManager.instance.DrawStringCentre(UIFont.Small, var12, var14, var6.text, 0.54, 0.91, 0.58, (double)var9);
                  }
               } else {
                  var5.remove();
               }
            }
         }
      }
   }

   private static float alpha(long var0) {
      if (var0 <= 1500L) {
         return 1.0F;
      } else {
         float var2 = (float)(2400L - var0) / 900.0F;
         return Math.max(0.0F, Math.min(1.0F, var2));
      }
   }

   private static boolean canShowFor(IsoPlayer var0, IsoGameCharacter var1) {
      if (var0 != null && var1 != null) {
         try {
            if (var1.isDead()) {
               return false;
            } else if (Math.abs(var0.getZ() - var1.getZ()) > 0.5F) {
               return false;
            } else {
               float var2 = var0.getX() - var1.getX();
               float var3 = var0.getY() - var1.getY();
               return var2 * var2 + var3 * var3 <= 2025.0F;
            }
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static float[] screenPosition(IsoGameCharacter var0, int var1) {
      float var2 = IsoUtils.XToScreen(var0.getX(), var0.getY(), var0.getZ(), 0);
      float var3 = IsoUtils.YToScreen(var0.getX(), var0.getY(), var0.getZ(), 0);
      var2 = var2 - IsoCamera.getOffX() - var0.offsetX;
      var3 = var3 - IsoCamera.getOffY() - var0.offsetY;
      float var4 = Math.max(1.0F, 2.0F);
      var3 -= 128.0F / Math.max(1.0F, 2.0F / var4);
      float var5 = Core.getInstance().getZoom(var1);
      if (var5 <= 0.0F) {
         var5 = 1.0F;
      }

      var2 /= var5;
      var3 /= var5;

      try {
         int var6 = var0.getUserNameHeight();
         if (var6 > 0) {
            var3 -= var6 + 18.0F;
         }
      } catch (Throwable var7) {
         var3 -= 18.0F;
      }

      return new float[]{var2, var3};
   }

   private static IsoPlayer viewer(int var0) {
      try {
         if (IsoPlayer.players != null && var0 >= 0 && var0 < IsoPlayer.players.length && IsoPlayer.players[var0] != null) {
            return IsoPlayer.players[var0];
         }
      } catch (Throwable var3) {
      }

      try {
         return IsoPlayer.getInstance();
      } catch (Throwable var2) {
         return null;
      }
   }

   private static boolean isValidPlayerIndex(int var0) {
      return var0 >= 0 && var0 < 4;
   }

   private static final class Entry {
      final IsoGameCharacter character;
      final String text;
      final long createdAt;
      final int lane;

      Entry(IsoGameCharacter var1, String var2, long var3, int var5) {
         this.character = var1;
         this.text = var2;
         this.createdAt = var3;
         this.lane = var5;
      }
   }
}
