package npcfw.ui;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Stack;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.data.NPCData;
import zombie.characters.IsoPlayer;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.core.Core;
import zombie.iso.IsoCamera;
import zombie.iso.IsoUtils;
import zombie.ui.ActionProgressBar;
import zombie.ui.UIManager;

public final class NPCActionProgressBars {
   private static final float MAX_DISTANCE_SQ = 2025.0F;
   private static final Map<String, ActionProgressBar> BARS = new HashMap<>();
   private static final MethodHandle PLAYER_PROGRESS_BAR = findPlayerProgressBar();
   private static final boolean PLAYER_PROGRESS_BAR_USES_DOUBLE = PLAYER_PROGRESS_BAR != null && PLAYER_PROGRESS_BAR.type().parameterType(0) == double.class;
   private static long nextPruneAt;
   private static final Set<String> ACTIVE_THIS_FRAME = new HashSet<>();

   private NPCActionProgressBars() {
   }

   public static void update(int var0) {
      NPCFloatingXPText.update(var0);
      NPCManager var1 = NPCManager.getInstance();
      long var2 = System.currentTimeMillis();
      if (var2 >= nextPruneAt) {
         BARS.keySet().removeIf(var1x -> var1.getNPC(var1x) == null);
         nextPruneAt = var2 + 5000L;
      }

      IsoPlayer var4 = viewer(var0);
      if (var4 != null && isValidPlayerIndex(var0)) {
         restorePlayerProgress(var4, var0);
         ACTIVE_THIS_FRAME.clear();

         try {
            for (NPCData var6 : var1.getAllNPCData()) {
               if (var6 != null && !var6.isDead && var6.npcId != null) {
                  IsoNPC var7 = var1.getNPC(var6.npcId);
                  BaseAction var8 = currentVisibleAction(var7);
                  if (var8 != null && canShowFor(var4, var7)) {
                     ActionProgressBar var9 = barFor(var6.npcId);
                     float var10 = valueFor(var8);
                     if (shouldShowValue(var10)) {
                        var9.setValue(var10);
                        var9.setVisible(true);
                        position(var9, var7, var0);
                        ACTIVE_THIS_FRAME.add(var6.npcId);
                     }
                  }
               }
            }

            for (Entry var13 : BARS.entrySet()) {
               if (!ACTIVE_THIS_FRAME.contains(var13.getKey())) {
                  ((ActionProgressBar)var13.getValue()).setValue(0.0F);
                  ((ActionProgressBar)var13.getValue()).setVisible(false);
               }
            }
         } catch (Throwable var11) {
            hideAll();
         }
      } else {
         hideAll();
      }
   }

   public static void render(int var0) {
      if (isValidPlayerIndex(var0)) {
         try {
            NPCFloatingXPText.render(var0);

            for (ActionProgressBar var2 : BARS.values()) {
               if (var2 != null && var2.isVisible()) {
                  var2.render();
               }
            }
         } catch (Throwable var3) {
         }
      }
   }

   private static BaseAction currentVisibleAction(IsoNPC var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            if (!var0.isDead() && !NPCPossession.isCursorControlledCharacter(var0)) {
               Stack var1 = var0.getCharacterActions();
               if (var1 != null && !var1.isEmpty()) {
                  BaseAction var2 = (BaseAction)var1.get(0);
                  if (var2 == null || !var2.useProgressBar) {
                     return null;
                  } else {
                     return !Core.getInstance().isOptionProgressBar() && !var2.forceProgressBar ? null : var2;
                  }
               } else {
                  return null;
               }
            } else {
               return null;
            }
         } catch (Throwable var3) {
            return null;
         }
      }
   }

   private static float valueFor(BaseAction var0) {
      try {
         return var0.maxTime == -1 ? Float.POSITIVE_INFINITY : clamp(var0.getJobDelta(), 0.0F, 1.0F);
      } catch (Throwable var2) {
         return 0.0F;
      }
   }

   private static void restorePlayerProgress(IsoPlayer var0, int var1) {
      try {
         ActionProgressBar var2 = PLAYER_PROGRESS_BAR == null
            ? null
            : (
               PLAYER_PROGRESS_BAR_USES_DOUBLE
                  ? (ActionProgressBar)PLAYER_PROGRESS_BAR.invokeExact((double)var1)
                  : (ActionProgressBar)PLAYER_PROGRESS_BAR.invokeExact((int)var1)
            );
         Stack var3 = var0.getCharacterActions();
         BaseAction var4 = var3 != null && !var3.isEmpty() ? (BaseAction)var3.get(0) : null;
         boolean var5 = var4 != null && var4.useProgressBar && (Core.getInstance().isOptionProgressBar() || var4.forceProgressBar);
         if (var2 != null) {
            var2.setValue(var5 ? valueFor(var4) : 0.0F);
         }
      } catch (Throwable var6) {
      }
   }

   private static MethodHandle findPlayerProgressBar() {
      Lookup var0 = MethodHandles.publicLookup();

      try {
         return var0.findStatic(UIManager.class, "getProgressBar", MethodType.methodType(ActionProgressBar.class, int.class));
      } catch (IllegalAccessException | NoSuchMethodException var3) {
         try {
            return var0.findStatic(UIManager.class, "getProgressBar", MethodType.methodType(ActionProgressBar.class, double.class));
         } catch (IllegalAccessException | NoSuchMethodException var2) {
            return null;
         }
      }
   }

   private static boolean shouldShowValue(float var0) {
      return var0 == Float.POSITIVE_INFINITY || var0 > 0.0F && var0 < 1.0F;
   }

   private static boolean canShowFor(IsoPlayer var0, IsoNPC var1) {
      if (var0 != null && var1 != null) {
         try {
            if (Math.abs(var0.getZ() - var1.getZ()) > 0.5F) {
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

   private static void position(ActionProgressBar var0, IsoNPC var1, int var2) {
      float var3 = Math.max(1.0F, (float)Core.getInstance().getOptionActionProgressBarSize());
      float var4 = IsoUtils.XToScreen(var1.getX(), var1.getY(), var1.getZ(), 0);
      float var5 = IsoUtils.YToScreen(var1.getX(), var1.getY(), var1.getZ(), 0);
      var4 = var4 - IsoCamera.getOffX() - var1.offsetX;
      var5 = var5 - IsoCamera.getOffY() - var1.offsetY;
      int var6 = 2 / Math.max(1, 2);
      if (var6 <= 0) {
         var6 = 1;
      }

      var5 -= 128.0F / var6;
      float var7 = Core.getInstance().getZoom(var2);
      if (var7 <= 0.0F) {
         var7 = 1.0F;
      }

      var4 /= var7;
      var5 /= var7;
      float var8 = var0.getWidth().floatValue() * var3;
      float var9 = var0.getHeight().floatValue() * var3;
      var4 -= var8 * 0.5F;
      var5 -= var9;

      try {
         int var10 = var1.getUserNameHeight();
         if (var10 > 0) {
            var5 -= var10 + 2.0F;
         }
      } catch (Throwable var11) {
      }

      var0.setX(var4);
      var0.setY(var5);
   }

   private static ActionProgressBar barFor(String var0) {
      ActionProgressBar var1 = BARS.get(var0);
      if (var1 == null) {
         var1 = new ActionProgressBar(0, 0);
         var1.setVisible(false);
         BARS.put(var0, var1);
      }

      return var1;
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

   private static void hideAll() {
      for (ActionProgressBar var1 : BARS.values()) {
         if (var1 != null) {
            try {
               var1.setValue(0.0F);
               var1.setVisible(false);
            } catch (Throwable var3) {
            }
         }
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
