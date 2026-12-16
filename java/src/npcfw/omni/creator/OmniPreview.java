package npcfw.omni.creator;

import java.lang.reflect.Field;
import zombie.characters.IsoGameCharacter;
import zombie.core.skinnedmodel.advancedanimation.AnimatedModel;
import zombie.inventory.InventoryItem;
import zombie.ui.UI3DModel;

public final class OmniPreview {
   private static Field animatedModel;

   public static void setCharacter(UI3DModel var0, IsoGameCharacter var1) throws ReflectiveOperationException {
      if (animatedModel == null) {
         animatedModel = UI3DModel.class.getDeclaredField("animatedModel");
         animatedModel.setAccessible(true);
      }

      AnimatedModel var2 = (AnimatedModel)animatedModel.get(var0);
      setEquipment(var2, var1);
      var0.setCharacter(var1);
   }

   static void setEquipment(AnimatedModel var0, IsoGameCharacter var1) {
      InventoryItem var2 = var1.getPrimaryHandItem();
      InventoryItem var3 = var1.getSecondaryHandItem();
      var0.setPrimaryHandModelName(var2 == null ? null : var2.getStaticModel());
      var0.setSecondaryHandModelName(var3 != null && var3 != var2 ? var3.getStaticModel() : null);
      var0.setVariable("Weapon", var1.getVariableString("Weapon"));
   }
}
