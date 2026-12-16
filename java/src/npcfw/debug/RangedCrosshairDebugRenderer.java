package npcfw.debug;

import npcfw.ai.bt.Blackboard;
import zombie.characters.IsoPlayer;

public final class RangedCrosshairDebugRenderer {
   private static volatile boolean visible = false;

   private RangedCrosshairDebugRenderer() {
   }

   public static boolean isVisible() {
      return visible;
   }

   public static boolean setVisible(boolean var0) {
      visible = var0;
      return visible;
   }

   public static boolean toggleVisible() {
      visible = !visible;
      return visible;
   }

   public static boolean isEnabled() {
      return isVisible();
   }

   public static boolean setEnabled(boolean var0) {
      return setVisible(var0);
   }

   public static boolean toggle() {
      return toggleVisible();
   }

   public static void draw(IsoPlayer var0, Blackboard var1) {
   }
}
