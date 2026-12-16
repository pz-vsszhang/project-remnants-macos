package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import npcfw.safehouse.FactionBase;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;

final class RecipeJob {
   final String jobId;
   final RecipePlan plan;
   final boolean holdFinalOutput;
   final ArrayList<RecipeJob.OutputRef> outputs = new ArrayList<>();
   final IdentityHashMap<InventoryItem, String> craftInventoryBefore = new IdentityHashMap<>();
   int stageIndex;
   RecipeExecutor.Phase phase = RecipeExecutor.Phase.FETCH_INPUTS;
   RecipeJob.Action action = RecipeJob.Action.NONE;
   NPCTask task;
   InventoryItem activeItem;
   NPCMoveTargets.Point targetPoint;
   FactionBase.StorageAssignment stationStorage;
   NPCMoveTargets.Point stationPoint;
   ItemContainer heatedStation;
   boolean stationStateChecked;
   boolean stationWasActive;
   boolean activatedStation;
   boolean paused;
   boolean pauseLogged;
   long retryUntilMs;
   long stationLastProgressMs;
   long stationLastCheckMs;
   long blockedSinceMs;
   float stationProgress = Float.NEGATIVE_INFINITY;
   int retryAttempts;
   String retryKey = "";
   String blockedKey = "";
   String lastBlockedReason = "";
   String terminalReason = "";

   RecipeJob(String var1, RecipePlan var2) {
      this(var1, var2, false);
   }

   RecipeJob(String var1, RecipePlan var2, boolean var3) {
      this.jobId = var1;
      this.plan = var2;
      this.holdFinalOutput = var3;
   }

   RecipePlan.PlannedStage stage() {
      return this.stageIndex >= 0 && this.stageIndex < this.plan.stages.size() ? this.plan.stages.get(this.stageIndex) : null;
   }

   void setAction(RecipeJob.Action var1, NPCTask var2, InventoryItem var3, NPCMoveTargets.Point var4) {
      this.action = var1 != null ? var1 : RecipeJob.Action.NONE;
      this.task = var2;
      this.activeItem = var3;
      this.targetPoint = var4;
   }

   void clearAction() {
      this.action = RecipeJob.Action.NONE;
      this.task = null;
      this.activeItem = null;
      this.targetPoint = null;
   }

   void resetRetry() {
      this.retryAttempts = 0;
      this.retryKey = "";
      this.retryUntilMs = 0L;
      this.clearBlockedWatchdog();
   }

   void clearBlockedWatchdog() {
      this.blockedKey = "";
      this.blockedSinceMs = 0L;
   }

   void captureCraftInventory(ItemContainer var1) {
      this.craftInventoryBefore.clear();
      if (var1 != null && var1.getItems() != null) {
         for (InventoryItem var3 : new ArrayList<>(var1.getItems())) {
            if (var3 != null && var3.getContainer() == var1) {
               this.craftInventoryBefore.put(var3, var3.getFullType() != null ? var3.getFullType() : "");
            }
         }
      }
   }

   List<RecipeJob.OutputRef> outputsFromPreviousCraft() {
      int var1 = -1;

      for (int var2 = this.stageIndex - 1; var2 >= 0; var2--) {
         RecipePlan.PlannedStage var3 = this.plan.stages.get(var2);
         if (var3 != null && var3.isCraft()) {
            var1 = var2;
            break;
         }
      }

      if (var1 < 0) {
         return Collections.emptyList();
      } else {
         ArrayList var5 = new ArrayList();

         for (RecipeJob.OutputRef var4 : this.outputs) {
            if (var4 != null && var4.createdStage == var1 && !var4.consumed) {
               var5.add(var4);
            }
         }

         return var5;
      }
   }

   static enum Action {
      NONE,
      MOVE,
      TAKE_INPUT,
      FILL_WATER,
      CRAFT,
      LOAD_STATION,
      UNLOAD_STATION,
      STORE_OUTPUT;
   }

   static final class OutputRef {
      InventoryItem item;
      int createdStage;
      final String originalFullType;
      final ArrayList<String> replacementTypes = new ArrayList<>();
      final boolean originallyCookable;
      boolean loadedStation;
      boolean consumed;
      boolean stored;
      boolean heldForDelivery;
      boolean replaced;

      OutputRef(InventoryItem var1, int var2) {
         this.item = var1;
         this.createdStage = var2;
         this.originalFullType = var1 != null && var1.getFullType() != null ? var1.getFullType() : "";
         boolean var3 = false;
         if (var1 instanceof Food) {
            Food var4 = (Food)var1;

            try {
               var3 = var4.isCookable();
            } catch (Throwable var8) {
            }

            try {
               List<String> var5 = var4.getReplaceOnCooked();
               if (var5 != null) {
                  for (String var7 : var5) {
                     if (var7 != null && !var7.trim().isEmpty()) {
                        this.replacementTypes.add(var7.trim());
                     }
                  }
               }
            } catch (Throwable var9) {
            }
         }

         this.originallyCookable = var3;
      }

      boolean matches(List<String> var1) {
         return this.item != null && var1 != null
            ? RecipeIntrospection.typeMatches(this.item.getFullType(), var1) || RecipeIntrospection.typeMatches(this.originalFullType, var1)
            : false;
      }

      boolean expectsReplacement() {
         return !this.replacementTypes.isEmpty();
      }

      boolean replacementMatches(InventoryItem var1) {
         return var1 != null && RecipeIntrospection.typeMatches(var1.getFullType(), this.replacementTypes);
      }

      void replaceWith(InventoryItem var1) {
         this.item = var1;
         this.replaced = true;
         this.loadedStation = true;
      }

      boolean unsafe() {
         if (!(this.item instanceof Food)) {
            return false;
         } else {
            Food var1 = (Food)this.item;
            return var1.isBurnt() || var1.isRotten() || var1.isTainted() || var1.isPoison() || var1.getPoisonPower() > 0;
         }
      }

      boolean readyAfterHeat() {
         if (this.item instanceof Food && !this.unsafe()) {
            Food var1 = (Food)this.item;
            if (this.replaced) {
               return true;
            } else {
               try {
                  return var1.isCooked() ? true : !this.originallyCookable && var1.getHeat() >= 1.3F;
               } catch (Throwable var3) {
                  return false;
               }
            }
         } else {
            return false;
         }
      }

      ItemContainer container() {
         return this.item != null ? this.item.getContainer() : null;
      }
   }
}
