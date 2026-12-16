package npcfw.core;

import npcfw.ui.NPCFloatingXPText;
import zombie.Lua.LuaManager.GlobalObject;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoGameCharacter.XP;
import zombie.characters.skills.PerkFactory.Perk;
import zombie.core.Translator;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.CraftRecipe.XpAward;

public final class NPCProgression {
   private NPCProgression() {
   }

   public static boolean shouldBypassLocalGate(IsoGameCharacter var0) {
      if (!(var0 instanceof IsoPlayer)) {
         return false;
      } else {
         IsoPlayer var1 = (IsoPlayer)var0;
         return var1.isLocalPlayer() ? false : var1 instanceof IsoNPC || NPCPossession.isAIControlledOriginal(var1);
      }
   }

   public static boolean awardShortXPIfPartyAI(IsoGameCharacter var0, XP var1, Perk var2, float var3, boolean var4, boolean var5) {
      try {
         if (var0 == null || var1 == null || var2 == null) {
            return false;
         } else if (!shouldBypassLocalGate(var0)) {
            return false;
         } else {
            awardXPInternal(var0, var2, var3, var4, var5);
            return true;
         }
      } catch (Throwable var7) {
         return false;
      }
   }

   public static boolean awardRecipeXPIfPartyAI(CraftRecipe var0, IsoGameCharacter var1, boolean var2) {
      try {
         if (var0 != null && var1 != null && var1.getXp() != null) {
            if (!shouldBypassLocalGate(var1)) {
               return false;
            } else if (var0.getXPAwardCount() <= 0) {
               return true;
            } else {
               boolean var3 = var2 && isCraftingXPVisible();

               for (int var4 = 0; var4 < var0.getXPAwardCount(); var4++) {
                  XpAward var5 = var0.getXPAward(var4);
                  if (var5 != null && var5.getPerk() != null) {
                     awardXPInternal(var1, var5.getPerk(), var5.getAmount(), true, var3);
                  }
               }

               return true;
            }
         } else {
            return false;
         }
      } catch (Throwable var6) {
         return false;
      }
   }

   public static boolean awardXP(Object var0, Object var1, Double var2, Boolean var3, Boolean var4) {
      try {
         if (!(var0 instanceof IsoGameCharacter)) {
            return false;
         } else if (!(var1 instanceof Perk)) {
            return false;
         } else if (var2 == null) {
            return false;
         } else {
            IsoGameCharacter var5 = (IsoGameCharacter)var0;
            if (var5.getXp() == null) {
               return false;
            } else {
               boolean var6 = var3 == null || var3;
               boolean var7 = var4 != null && var4;
               Perk var8 = (Perk)var1;
               if (shouldBypassLocalGate(var5)) {
                  awardXPInternal(var5, var8, var2.floatValue(), var6, var7);
               } else {
                  var5.getXp().AddXP(var8, var2.floatValue(), true, var6, false, var7);
               }

               return true;
            }
         }
      } catch (Throwable var9) {
         return false;
      }
   }

   public static boolean isPartyAICharacter(Object var0) {
      return var0 instanceof IsoGameCharacter && shouldBypassLocalGate((IsoGameCharacter)var0);
   }

   private static void awardXPInternal(IsoGameCharacter var0, Perk var1, float var2, boolean var3, boolean var4) {
      if (var0 != null && var0.getXp() != null && var1 != null) {
         float var5 = var0.getXp().getXP(var1);
         var0.getXp().AddXP(var1, var2, true, var3, false, false);
         if (var4 && shouldBypassLocalGate(var0)) {
            float var6 = var0.getXp().getXP(var1);
            float var7 = Math.round((var6 - var5) * 10.0F) / 10.0F;
            if (!(var7 <= 0.0F)) {
               NPCFloatingXPText.add(var0, xpText(var1, var7));
            }
         }
      }
   }

   private static String xpText(Perk var0, float var1) {
      String var2;
      try {
         var2 = Translator.getText(var0.getName());
      } catch (Throwable var4) {
         var2 = var0.getName();
      }

      return var2 + " XP: " + var1;
   }

   private static boolean isCraftingXPVisible() {
      try {
         return GlobalObject.getCore().getOptionShowCraftingXP();
      } catch (Throwable var1) {
         return true;
      }
   }
}
