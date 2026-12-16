package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class GoalDefinition {
   public final String id;
   public final String name;
   public final String outputName;
   public final String outputFullType;
   public final String iconFullType;
   public final List<String> triggerRecipeIds;
   public final List<String> triggerOutputTypes;
   public final List<String> finalOutputTypes;
   public final List<String> heatOutputTypes;
   public final List<String> followupRecipeIds;
   public final String evolvedRecipeId;
   public final List<String> dependencyOutputTypes;
   public final boolean dependencyRequiresHeat;
   public final boolean finalRequiresCooked;
   public final int outputCount;
   public final String planSummary;
   public final List<String> planSteps;

   private GoalDefinition(GoalDefinition.Builder var1) {
      this.id = clean(var1.id);
      this.name = clean(var1.name);
      this.outputName = clean(var1.outputName);
      this.outputFullType = clean(var1.outputFullType);
      this.iconFullType = clean(var1.iconFullType).isEmpty() ? this.outputFullType : clean(var1.iconFullType);
      this.triggerRecipeIds = immutable(var1.triggerRecipeIds);
      this.triggerOutputTypes = immutable(var1.triggerOutputTypes);
      this.finalOutputTypes = immutableOrSingle(var1.finalOutputTypes, this.outputFullType);
      this.heatOutputTypes = immutable(var1.heatOutputTypes);
      this.followupRecipeIds = immutable(var1.followupRecipeIds);
      this.evolvedRecipeId = clean(var1.evolvedRecipeId);
      this.dependencyOutputTypes = immutable(var1.dependencyOutputTypes);
      this.dependencyRequiresHeat = var1.dependencyRequiresHeat;
      this.finalRequiresCooked = var1.finalRequiresCooked;
      this.outputCount = Math.max(1, var1.outputCount);
      this.planSummary = clean(var1.planSummary);
      this.planSteps = immutable(var1.planSteps);
      if (this.id.isEmpty()) {
         throw new IllegalArgumentException("Cooking goal id is required");
      } else if (this.name.isEmpty()) {
         throw new IllegalArgumentException("Cooking goal name is required");
      } else if (this.triggerRecipeIds.isEmpty() && this.triggerOutputTypes.isEmpty()) {
         throw new IllegalArgumentException("Cooking goal needs a recipe or output trigger");
      }
   }

   public static GoalDefinition.Builder builder(String var0, String var1) {
      return new GoalDefinition.Builder(var0, var1);
   }

   private static void addAll(ArrayList<String> var0, String[] var1) {
      if (var1 != null) {
         for (String var5 : var1) {
            String var6 = clean(var5);
            if (!var6.isEmpty() && !containsIgnoreCase(var0, var6)) {
               var0.add(var6);
            }
         }
      }
   }

   private static boolean containsIgnoreCase(List<String> var0, String var1) {
      for (String var3 : var0) {
         if (var3.equalsIgnoreCase(var1)) {
            return true;
         }
      }

      return false;
   }

   private static List<String> immutable(List<String> var0) {
      return Collections.unmodifiableList(new ArrayList<>(var0));
   }

   private static List<String> immutableOrSingle(List<String> var0, String var1) {
      if (!var0.isEmpty()) {
         return immutable(var0);
      } else {
         return clean(var1).isEmpty() ? Collections.emptyList() : Collections.singletonList(clean(var1));
      }
   }

   private static String clean(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   public static final class Builder {
      private final String id;
      private final String name;
      private String outputName = "";
      private String outputFullType = "";
      private String iconFullType = "";
      private final ArrayList<String> triggerRecipeIds = new ArrayList<>();
      private final ArrayList<String> triggerOutputTypes = new ArrayList<>();
      private final ArrayList<String> finalOutputTypes = new ArrayList<>();
      private final ArrayList<String> heatOutputTypes = new ArrayList<>();
      private final ArrayList<String> followupRecipeIds = new ArrayList<>();
      private String evolvedRecipeId = "";
      private final ArrayList<String> dependencyOutputTypes = new ArrayList<>();
      private boolean dependencyRequiresHeat;
      private boolean finalRequiresCooked;
      private int outputCount = 1;
      private String planSummary = "";
      private final ArrayList<String> planSteps = new ArrayList<>();

      private Builder(String var1, String var2) {
         this.id = var1;
         this.name = var2;
      }

      public GoalDefinition.Builder output(String var1, String var2) {
         this.outputName = var1;
         this.outputFullType = var2;
         return this;
      }

      public GoalDefinition.Builder icon(String var1) {
         this.iconFullType = var1;
         return this;
      }

      public GoalDefinition.Builder triggerRecipes(String... var1) {
         GoalDefinition.addAll(this.triggerRecipeIds, var1);
         return this;
      }

      public GoalDefinition.Builder triggerOutputs(String... var1) {
         GoalDefinition.addAll(this.triggerOutputTypes, var1);
         return this;
      }

      public GoalDefinition.Builder finalOutputs(String... var1) {
         GoalDefinition.addAll(this.finalOutputTypes, var1);
         return this;
      }

      public GoalDefinition.Builder heatOutputs(String... var1) {
         GoalDefinition.addAll(this.heatOutputTypes, var1);
         return this;
      }

      public GoalDefinition.Builder followups(String... var1) {
         GoalDefinition.addAll(this.followupRecipeIds, var1);
         return this;
      }

      public GoalDefinition.Builder evolved(String var1) {
         this.evolvedRecipeId = GoalDefinition.clean(var1);
         return this;
      }

      public GoalDefinition.Builder dependency(boolean var1, String... var2) {
         this.dependencyRequiresHeat = var1;
         GoalDefinition.addAll(this.dependencyOutputTypes, var2);
         return this;
      }

      public GoalDefinition.Builder finalRequiresCooked(boolean var1) {
         this.finalRequiresCooked = var1;
         return this;
      }

      public GoalDefinition.Builder outputCount(int var1) {
         this.outputCount = var1;
         return this;
      }

      public GoalDefinition.Builder summary(String var1) {
         this.planSummary = var1;
         return this;
      }

      public GoalDefinition.Builder steps(String... var1) {
         GoalDefinition.addAll(this.planSteps, var1);
         return this;
      }

      public GoalDefinition build() {
         return new GoalDefinition(this);
      }
   }
}
