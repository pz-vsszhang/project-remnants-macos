package npcfw.ai.combat;

import zombie.GameTime;
import zombie.characters.IsoPlayer;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.scripting.objects.CharacterTrait;

public final class AIAimingReadiness {
   private AIAimingReadiness() {
   }

   public static void tick(IsoPlayer var0) {
      if (var0 != null) {
         try {
            InventoryItem var1 = var0.getPrimaryHandItem();
            if (!(var1 instanceof HandWeapon)) {
               if (!var0.isAiming()) {
                  var0.resetAimingDelay();
               }

               return;
            }

            HandWeapon var2 = (HandWeapon)var1;
            float var3 = var0.getPerkLevel(Perks.Aiming);
            float var4 = var2.getRecoilDelay(var0) * (var3 / 30.0F);
            if (var0.isAiming() && var0.getRecoilDelay() <= var4 && !var0.getVariableBoolean("isracking")) {
               float var5 = GameTime.getInstance().getMultiplier();
               float var6 = var0.hasTrait(CharacterTrait.MARKSMAN) ? 0.1F : 0.0F;
               float var7 = 0.625F * var5 * (1.0F + 0.05F * var3 + var6);
               var0.setAimingDelay(Math.max(var0.getAimingDelay() - var7, 0.0F));
            } else if (!var0.isAiming()) {
               var0.resetAimingDelay();
            }
         } catch (Throwable var8) {
         }
      }
   }
}
