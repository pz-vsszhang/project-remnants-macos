package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import npcfw.core.NPCTranslation;

public final class RecipeInspection {
   public final String id;
   public final String name;
   public final String category;
   public final String outputName;
   public final String outputFullType;
   public final String iconFullType;
   public final int outputCount;
   public final int time;
   public final RecipeInspection.Status status;
   public final String statusLabel;
   public final boolean enabled;
   public final boolean requiresStation;
   public final boolean multiStep;
   public final String requestKind;
   public final String blockedReason;
   public final String planSummary;
   public final List<String> planSteps;
   public final List<RecipeRequirement> requirements;
   public final int capacity;
   public final RecipePlan plan;

   RecipeInspection(RecipeInspection.Builder var1) {
      this.id = clean(var1.id);
      this.name = clean(var1.name);
      this.category = clean(var1.category);
      this.outputName = clean(var1.outputName);
      this.outputFullType = clean(var1.outputFullType);
      this.iconFullType = clean(var1.iconFullType).isEmpty() ? this.outputFullType : clean(var1.iconFullType);
      this.outputCount = Math.max(1, var1.outputCount);
      this.time = Math.max(0, var1.time);
      this.status = var1.status != null ? var1.status : RecipeInspection.Status.UNAVAILABLE;
      this.statusLabel = clean(var1.statusLabel);
      this.enabled = var1.enabled;
      this.requiresStation = var1.requiresStation;
      this.multiStep = var1.multiStep;
      this.requestKind = clean(var1.requestKind).isEmpty() ? "DIRECT" : clean(var1.requestKind);
      this.blockedReason = clean(var1.blockedReason);
      this.planSummary = clean(var1.planSummary);
      this.planSteps = Collections.unmodifiableList(new ArrayList<>(var1.planSteps));
      this.requirements = Collections.unmodifiableList(new ArrayList<>(var1.requirements));
      this.capacity = Math.max(0, var1.capacity);
      this.plan = var1.plan;
   }

   public List<RecipeRequirement> tools() {
      ArrayList var1 = new ArrayList();

      for (RecipeRequirement var3 : this.requirements) {
         if (var3 != null && var3.isTool()) {
            var1.add(var3);
         }
      }

      return var1;
   }

   public List<RecipeRequirement> ingredients() {
      ArrayList var1 = new ArrayList();

      for (RecipeRequirement var3 : this.requirements) {
         if (var3 != null && !var3.isTool()) {
            var1.add(var3);
         }
      }

      return var1;
   }

   public List<String> missingTools() {
      return this.missing(true);
   }

   public List<String> missingIngredients() {
      return this.missing(false);
   }

   private List<String> missing(boolean var1) {
      ArrayList<String> var2 = new ArrayList();

      for (RecipeRequirement var4 : this.requirements) {
         if (var4 != null && !var4.available && var4.isTool() == var1) {
            boolean var5 = false;

            for (String var7 : var2) {
               if (var7.equalsIgnoreCase(var4.label)) {
                  var5 = true;
                  break;
               }
            }

            if (!var5) {
               var2.add(var4.label);
            }
         }
      }

      return var2;
   }

   static RecipeInspection.Builder builder(String var0) {
      return new RecipeInspection.Builder(var0);
   }

   private static String clean(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   static final class Builder {
      final String id;
      String name = "";
      String category = "";
      String outputName = "";
      String outputFullType = "";
      String iconFullType = "";
      int outputCount = 1;
      int time;
      RecipeInspection.Status status = RecipeInspection.Status.UNAVAILABLE;
      String statusLabel = NPCTranslation.text("IGUI_NPCFW_Common_Unavailable", "Unavailable");
      boolean enabled;
      boolean requiresStation;
      boolean multiStep;
      String requestKind = "DIRECT";
      String blockedReason = "";
      String planSummary = "";
      final ArrayList<String> planSteps = new ArrayList<>();
      final ArrayList<RecipeRequirement> requirements = new ArrayList<>();
      int capacity;
      RecipePlan plan;

      Builder(String var1) {
         this.id = var1;
      }

      RecipeInspection build() {
         return new RecipeInspection(this);
      }
   }

   public static enum Status {
      CAN_COOK,
      LOCKED_SKILL,
      MISSING_TOOLS,
      MISSING_INGREDIENTS,
      MISSING_TOOLS_AND_INGREDIENTS,
      MISSING_STATION,
      MISSING_STORAGE,
      PIPELINE_ERROR,
      UNAVAILABLE;
   }
}
