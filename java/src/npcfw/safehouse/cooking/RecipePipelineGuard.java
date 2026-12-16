package npcfw.safehouse.cooking;

import java.util.List;
import java.util.Locale;
import npcfw.core.NPCTranslation;

public final class RecipePipelineGuard {
   public static final int MAX_STAGES = 8;

   private RecipePipelineGuard() {
   }

   public static RecipePipelineGuard.Result validateAppend(List<RecipeStage> var0, RecipeStage var1) {
      int var2 = var0 != null ? var0.size() : 0;
      if (var1 == null) {
         return RecipePipelineGuard.Result.invalid(NPCTranslation.text("IGUI_NPCFW_Cooking_EmptyPipelineStage", "Recipe pipeline contains an empty stage."));
      } else if (var2 >= 8) {
         return RecipePipelineGuard.Result.invalid(
            NPCTranslation.text("IGUI_NPCFW_Cooking_PipelineTooLong", "Recipe pipeline exceeds the eight-stage safety limit.")
         );
      } else {
         String var3 = cycleKey(var1);
         if (!var3.isEmpty() && var0 != null) {
            for (RecipeStage var5 : var0) {
               if (var3.equals(cycleKey(var5))) {
                  return RecipePipelineGuard.Result.invalid(
                     NPCTranslation.text("IGUI_NPCFW_Cooking_PipelineCycle", "Recipe pipeline cycle detected at %1.", var1.recipeId)
                  );
               }
            }
         }

         return RecipePipelineGuard.Result.valid();
      }
   }

   private static String cycleKey(RecipeStage var0) {
      if (var0 != null && (var0.type == RecipeStage.Type.CRAFT || var0.type == RecipeStage.Type.FOLLOWUP_RECIPE || var0.type == RecipeStage.Type.DEPENDENCY)) {
         String var1 = var0.outputTypes.length > 0 ? var0.outputTypes[0] : "";
         return lower(var0.recipeId) + "|" + lower(var1);
      } else {
         return "";
      }
   }

   private static String lower(String var0) {
      return var0 != null ? var0.trim().toLowerCase(Locale.ROOT) : "";
   }

   public static final class Result {
      public final boolean valid;
      public final String reason;

      private Result(boolean var1, String var2) {
         this.valid = var1;
         this.reason = var2 != null ? var2 : "";
      }

      static RecipePipelineGuard.Result valid() {
         return new RecipePipelineGuard.Result(true, "");
      }

      static RecipePipelineGuard.Result invalid(String var0) {
         return new RecipePipelineGuard.Result(false, var0);
      }
   }
}
