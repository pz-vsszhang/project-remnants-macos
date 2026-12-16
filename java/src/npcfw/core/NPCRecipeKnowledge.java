package npcfw.core;

import java.util.List;
import zombie.characters.IsoGameCharacter;
import zombie.scripting.entity.components.crafting.CraftRecipe;

public final class NPCRecipeKnowledge {
   private NPCRecipeKnowledge() {
   }

   public static NPCRecipeKnowledge.Grant grant(IsoGameCharacter var0, CraftRecipe var1) {
      if (var0 != null && var1 != null) {
         List var2 = var0.getKnownRecipes();
         String var3 = var1.getName();
         if (var2 == null || var3 == null || var3.trim().isEmpty()) {
            return NPCRecipeKnowledge.Grant.NOOP;
         } else if (var2.contains(var3)) {
            return NPCRecipeKnowledge.Grant.NOOP;
         } else {
            var2.add(var3);
            return new NPCRecipeKnowledge.Grant(var2, var3);
         }
      } else {
         return NPCRecipeKnowledge.Grant.NOOP;
      }
   }

   public static final class Grant implements AutoCloseable {
      private static final NPCRecipeKnowledge.Grant NOOP = new NPCRecipeKnowledge.Grant(null, null);
      private final List<String> knownRecipes;
      private final String recipeName;
      private boolean closed;

      private Grant(List<String> var1, String var2) {
         this.knownRecipes = var1;
         this.recipeName = var2;
      }

      @Override
      public void close() {
         if (!this.closed) {
            this.closed = true;
            if (this.knownRecipes != null && this.recipeName != null) {
               this.knownRecipes.remove(this.recipeName);
            }
         }
      }
   }
}
