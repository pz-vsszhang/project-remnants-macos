package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import npcfw.safehouse.FactionBase;
import npcfw.tasks.NPCMoveTargets;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.objects.EvolvedRecipe;

public final class RecipePlan {
   public final String requestedRecipeId;
   public final GoalDefinition goal;
   public final List<RecipePlan.PlannedStage> stages;
   public final List<RecipePlan.PlannedItem> reservedItems;
   public final List<String> reservationKeys;
   public final FactionBase base;
   public final FactionBase.StorageAssignment anchorStorage;
   public final NPCMoveTargets.Point anchorPoint;
   public final int expectedOutputCount;
   public final int maximumBatches;

   RecipePlan(
      String var1,
      GoalDefinition var2,
      List<RecipePlan.PlannedStage> var3,
      List<RecipePlan.PlannedItem> var4,
      FactionBase var5,
      FactionBase.StorageAssignment var6,
      NPCMoveTargets.Point var7,
      int var8,
      int var9
   ) {
      this.requestedRecipeId = var1 != null ? var1.trim() : "";
      this.goal = var2;
      this.stages = Collections.unmodifiableList(new ArrayList<>(var3));
      this.reservedItems = Collections.unmodifiableList(new ArrayList<>(var4));
      LinkedHashSet var10 = new LinkedHashSet();

      for (RecipePlan.PlannedItem var12 : var4) {
         if (var12 != null && var12.reservationKey != null && !var12.reservationKey.isEmpty()) {
            var10.add(var12.reservationKey);
         }
      }

      this.reservationKeys = Collections.unmodifiableList(new ArrayList<>(var10));
      this.base = var5;
      this.anchorStorage = var6;
      this.anchorPoint = var7;
      this.expectedOutputCount = Math.max(1, var8);
      this.maximumBatches = Math.max(1, var9);
   }

   public boolean requiresStation() {
      for (RecipePlan.PlannedStage var2 : this.stages) {
         if (var2 != null && var2.stage.type == RecipeStage.Type.HEAT) {
            return true;
         }
      }

      return false;
   }

   public static final class PlannedItem {
      public final InventoryItem item;
      public final ItemContainer originalContainer;
      public final FactionBase.StorageAssignment storage;
      public final String reservationKey;
      public final boolean reusable;
      public final float amount;

      PlannedItem(InventoryItem var1, ItemContainer var2, FactionBase.StorageAssignment var3, String var4, boolean var5, float var6) {
         this.item = var1;
         this.originalContainer = var2;
         this.storage = var3;
         this.reservationKey = var4;
         this.reusable = var5;
         this.amount = Math.max(0.0F, var6);
      }
   }

   public static final class PlannedStage {
      public final RecipeStage stage;
      public final CraftRecipe recipe;
      public final List<RecipePlan.PlannedItem> inputs;
      public final List<WaterRequirementResolver.LiveRequirement> waterRequirements;
      public final InventoryItem focusItem;
      public final EvolvedRecipe evolvedRecipe;

      PlannedStage(
         RecipeStage var1, CraftRecipe var2, List<RecipePlan.PlannedItem> var3, List<WaterRequirementResolver.LiveRequirement> var4, InventoryItem var5
      ) {
         this(var1, var2, var3, var4, var5, null);
      }

      PlannedStage(
         RecipeStage var1,
         CraftRecipe var2,
         List<RecipePlan.PlannedItem> var3,
         List<WaterRequirementResolver.LiveRequirement> var4,
         InventoryItem var5,
         EvolvedRecipe var6
      ) {
         this.stage = var1;
         this.recipe = var2;
         this.inputs = Collections.unmodifiableList(new ArrayList<>(var3));
         this.waterRequirements = Collections.unmodifiableList(new ArrayList<>(var4));
         this.focusItem = var5;
         this.evolvedRecipe = var6;
      }

      public boolean isCraft() {
         return this.stage.type == RecipeStage.Type.CRAFT
            || this.stage.type == RecipeStage.Type.FOLLOWUP_RECIPE
            || this.stage.type == RecipeStage.Type.DEPENDENCY;
      }
   }
}
