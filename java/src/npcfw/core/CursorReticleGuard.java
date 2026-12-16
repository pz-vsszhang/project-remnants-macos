package npcfw.core;

import zombie.characters.IsoPlayer;
import zombie.core.Core;
import zombie.input.Mouse;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.sprite.IsoReticle;
import zombie.iso.sprite.IsoReticleMode;
import zombie.ui.UIManager;

final class CursorReticleGuard {
   private CursorReticleGuard() {
   }

   static void tick() {
      try {
         IsoPlayer var0 = NPCPossession.getCursorControlledPlayer();
         boolean var1 = shouldUseReticle(var0);
         IsoReticle.trySetTargetReticleMode(0, var1 ? IsoReticleMode.RETICLE : IsoReticleMode.CURSOR);
         if (!shouldVanillaHideMouse(var0, var1) && !Mouse.isCursorVisible()) {
            Mouse.setCursorVisible(true);
         }
      } catch (Throwable var2) {
      }
   }

   private static boolean shouldUseReticle(IsoPlayer var0) {
      if (var0 == null || var0.isDead()) {
         return false;
      } else if (!NPCPossession.isCursorControlledCharacter(var0)) {
         return false;
      } else if (!var0.isAiming()) {
         return false;
      } else {
         InventoryItem var1 = var0.getPrimaryHandItem();
         return var1 instanceof HandWeapon && ((HandWeapon)var1).isRanged();
      }
   }

   private static boolean shouldVanillaHideMouse(IsoPlayer var0, boolean var1) {
      if (var1 && var0 != null && !var0.isDead()) {
         try {
            if (Core.getInstance().getOptionShowCursorWhileAiming()) {
               return false;
            } else {
               return Core.getInstance().getIsoCursorVisibility() == 0 ? false : !UIManager.isForceCursorVisible();
            }
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }
}
