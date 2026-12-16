package npcfw.safehouse.cooking;

public final class RecipeStage {
   public final RecipeStage.Type type;
   public final String recipeId;
   public final String label;
   public final String[] inputTypes;
   public final String[] outputTypes;

   public RecipeStage(RecipeStage.Type var1, String var2, String var3, String[] var4, String[] var5) {
      this.type = var1 != null ? var1 : RecipeStage.Type.CRAFT;
      this.recipeId = clean(var2);
      this.label = clean(var3);
      this.inputTypes = copy(var4);
      this.outputTypes = copy(var5);
   }

   public static RecipeStage craft(RecipeStage.Type var0, String var1, String var2, String[] var3, String[] var4) {
      if (var0 != RecipeStage.Type.CRAFT && var0 != RecipeStage.Type.FOLLOWUP_RECIPE && var0 != RecipeStage.Type.DEPENDENCY) {
         throw new IllegalArgumentException("Craft stage type required");
      } else {
         return new RecipeStage(var0, var1, var2, var3, var4);
      }
   }

   public static RecipeStage heat(String var0, String[] var1, String[] var2) {
      return new RecipeStage(RecipeStage.Type.HEAT, "", var0, var1, var2);
   }

   public static RecipeStage store(String var0, String[] var1) {
      return new RecipeStage(RecipeStage.Type.STORE, "", var0, var1, var1);
   }

   private static String clean(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   private static String[] copy(String[] var0) {
      if (var0 != null && var0.length != 0) {
         String[] var1 = new String[var0.length];

         for (int var2 = 0; var2 < var0.length; var2++) {
            var1[var2] = clean(var0[var2]);
         }

         return var1;
      } else {
         return new String[0];
      }
   }

   public static enum Type {
      CRAFT,
      HEAT,
      FOLLOWUP_RECIPE,
      DEPENDENCY,
      STORE;
   }
}
