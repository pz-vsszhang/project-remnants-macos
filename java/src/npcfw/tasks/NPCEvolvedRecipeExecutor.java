package npcfw.tasks;

import npcfw.core.IsoNPC;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.CharacterActionAnims;
import zombie.characters.IsoPlayer;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Food;
import zombie.scripting.objects.EvolvedRecipe;

public final class NPCEvolvedRecipeExecutor implements NPCTaskExecutor {
   public static final String TASK_TYPE = "EvolvedRecipe";
   private static final String KEY_RECIPE = "evolved.recipe";
   private static final String KEY_BASE_ITEM = "evolved.baseItem";
   private static final String KEY_INGREDIENT = "evolved.ingredient";
   private static final String KEY_RESULT = "evolved.result";
   private static final String KEY_ACTION = "evolved.action";
   private static final String KEY_SOUND = "evolved.sound";
   private static final float MIN_DURATION = 0.75F;
   private static final float ACTION_TICKS_PER_SECOND = 60.0F;

   @Override
   public String getTaskType() {
      return "EvolvedRecipe";
   }

   public static NPCTask addIngredient(EvolvedRecipe var0, InventoryItem var1, InventoryItem var2) {
      NPCTask var3 = new NPCTask("EvolvedRecipe");
      var3.setExtra("evolved.recipe", var0);
      var3.setExtra("evolved.baseItem", var1);
      var3.setExtra("evolved.ingredient", var2);
      var3.duration = 0.75F;
      return var3;
   }

   public static InventoryItem resultItem(NPCTask var0) {
      Object var1 = var0 != null ? var0.getExtra("evolved.result") : null;
      return var1 instanceof InventoryItem ? (InventoryItem)var1 : null;
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (!this.isValid(var1, var2)) {
         var2.fail();
      } else {
         var2.duration = durationSeconds(var1);
         this.startPresentation(var1, var2);
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      if (!var2.isDone()) {
         if (!this.isValid(var1, var2)) {
            var2.fail();
            this.cleanup(var1, var2, false);
         } else {
            NPCMovementUtil.stopMovement(var1, true);

            try {
               var1.setPerformingAnAction(true);
            } catch (Throwable var5) {
            }

            this.updateJobDelta(var1, var2);
            if (this.isActionComplete(var2)) {
               if (this.performAdd(var1, var2)) {
                  var2.complete();
                  this.cleanup(var1, var2, true);
               } else {
                  var2.fail();
                  this.cleanup(var1, var2, false);
               }
            }
         }
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      this.cleanup(var1, var2, false);
   }

   private boolean performAdd(IsoPlayer var1, NPCTask var2) {
      EvolvedRecipe var3 = recipe(var2);
      InventoryItem var4 = baseItem(var2);
      InventoryItem var5 = ingredient(var2);
      if (var3 != null && var4 != null && var5 != null) {
         try {
            var1.removeFromHands(var4);
            InventoryItem var6 = var3.addItem(var4, var5, var1);
            if (var6 == null) {
               return false;
            } else {
               averageTemperature(var6, var5);
               var2.setExtra("evolved.result", var6);
               var1.getInventory().setDrawDirty(true);
               return true;
            }
         } catch (Throwable var7) {
            DebugLog.log("[NPCFW] EvolvedRecipe perform failed: " + var7.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   private void startPresentation(IsoPlayer var1, NPCTask var2) {
      NPCMovementUtil.stopMovement(var1, true);
      BaseAction var3 = new BaseAction(var1);
      var3.maxTime = this.actionTicks(var2);
      var3.stopOnWalk = true;
      var3.stopOnRun = true;
      var3.stopOnAim = false;
      var3.forceProgressBar = true;
      var3.setUseProgressBar(true);
      var3.setBlockMovementEtc(true);
      var3.setLoopedAction(true);
      var1.StartAction(var3);
      var3.setActionAnim(CharacterActionAnims.Craft.toString());
      var2.setExtra("evolved.action", var3);
      String var4 = recipe(var2).getAddIngredientSound();
      if (var4 == null || var4.trim().isEmpty()) {
         var4 = "AddItemInRecipe";
      }

      try {
         long var5 = var1.getEmitter().playSound(var4);
         var2.setExtra("evolved.sound", var5);
      } catch (Throwable var8) {
      }

      try {
         var1.setPerformingAnAction(true);
      } catch (Throwable var7) {
      }
   }

   private void cleanup(IsoPlayer var1, NPCTask var2, boolean var3) {
      this.clearJobDelta(var2);
      Object var4 = var2 != null ? var2.getExtra("evolved.sound") : null;
      if (var4 instanceof Number) {
         try {
            var1.getEmitter().stopSound(((Number)var4).longValue());
         } catch (Throwable var12) {
         }
      }

      BaseAction var5 = action(var2);
      if (var5 != null) {
         try {
            if (var3) {
               var5.forceComplete();
            } else {
               var5.forceStop();
            }
         } catch (Throwable var11) {
         }

         try {
            var5.setLoopedAction(false);
         } catch (Throwable var10) {
         }

         try {
            var5.stopTimedActionAnim();
         } catch (Throwable var9) {
         }
      } else {
         try {
            var1.StopTimedActionAnim();
         } catch (Throwable var8) {
         }
      }

      try {
         var1.setPerformingAnAction(false);
      } catch (Throwable var7) {
      }

      NPCMovementUtil.stopMovement(var1, true);
   }

   private boolean isValid(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var2 != null && var1.getInventory() != null) {
         EvolvedRecipe var3 = recipe(var2);
         InventoryItem var4 = baseItem(var2);
         InventoryItem var5 = ingredient(var2);
         if (var3 != null && var4 != null && var5 != null && var4 != var5) {
            if (var4.getContainer() == var1.getInventory() && var5.getContainer() == var1.getInventory()) {
               try {
                  return var3.isItemUsableInRecipe(var1, var4, var5.getID());
               } catch (Throwable var7) {
                  return false;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean isActionComplete(NPCTask var1) {
      BaseAction var2 = action(var1);

      try {
         if (var2 != null && var2.finished()) {
            return true;
         }
      } catch (Throwable var4) {
      }

      return var1.getElapsedTime() >= Math.max(0.75F, var1.duration);
   }

   private void updateJobDelta(IsoPlayer var1, NPCTask var2) {
      float var3 = Math.max(0.75F, var2.duration);
      float var4 = Math.min(1.0F, var2.getElapsedTime() / var3);
      InventoryItem var5 = baseItem(var2);
      if (var5 != null) {
         var5.setJobDelta(var4);
         var5.setJobType(recipeName(recipe(var2)));
      }

      if (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null) {
         ((IsoNPC)var1).getNPCData().currentSafehouseTask = "COOK_RECIPE " + Math.round(var4 * 100.0F) + "%";
      }
   }

   private void clearJobDelta(NPCTask var1) {
      InventoryItem var2 = baseItem(var1);
      if (var2 != null) {
         var2.setJobDelta(0.0F);
      }

      InventoryItem var3 = resultItem(var1);
      if (var3 != null) {
         var3.setJobDelta(0.0F);
      }
   }

   private int actionTicks(NPCTask var1) {
      return Math.max(1, Math.round(Math.max(0.75F, var1.duration) * 60.0F));
   }

   private static float durationSeconds(IsoPlayer var0) {
      try {
         if (var0 != null && var0.isTimedActionInstant()) {
            return 0.75F;
         } else {
            int var1 = var0 != null ? var0.getPerkLevel(Perks.Cooking) : 0;
            float var2 = Math.max(1.0F, 100.0F - var1 * 2.5F);
            return Math.max(0.75F, var2 / 60.0F);
         }
      } catch (Throwable var3) {
         return 0.75F;
      }
   }

   private static void averageTemperature(InventoryItem var0, InventoryItem var1) {
      if (var0 instanceof Food && var1 instanceof Food) {
         Food var2 = (Food)var0;
         Food var3 = (Food)var1;
         var2.setHeat((var2.getHeat() + var3.getHeat()) / 2.0F);
      }
   }

   private static String recipeName(EvolvedRecipe var0) {
      if (var0 == null) {
         return "Prepare Food";
      } else {
         try {
            String var1 = var0.getName();
            if (var1 != null && !var1.trim().isEmpty()) {
               return var1;
            }
         } catch (Throwable var2) {
         }

         try {
            String var4 = var0.getUntranslatedName();
            return var4 != null && !var4.trim().isEmpty() ? var4 : "Prepare Food";
         } catch (Throwable var3) {
            return "Prepare Food";
         }
      }
   }

   private static EvolvedRecipe recipe(NPCTask var0) {
      Object var1 = var0 != null ? var0.getExtra("evolved.recipe") : null;
      return var1 instanceof EvolvedRecipe ? (EvolvedRecipe)var1 : null;
   }

   private static InventoryItem baseItem(NPCTask var0) {
      Object var1 = var0 != null ? var0.getExtra("evolved.baseItem") : null;
      return var1 instanceof InventoryItem ? (InventoryItem)var1 : null;
   }

   private static InventoryItem ingredient(NPCTask var0) {
      Object var1 = var0 != null ? var0.getExtra("evolved.ingredient") : null;
      return var1 instanceof InventoryItem ? (InventoryItem)var1 : null;
   }

   private static BaseAction action(NPCTask var0) {
      Object var1 = var0 != null ? var0.getExtra("evolved.action") : null;
      return var1 instanceof BaseAction ? (BaseAction)var1 : null;
   }
}
