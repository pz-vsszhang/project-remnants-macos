package npcfw.tasks;

import java.util.ArrayList;
import java.util.List;
import npcfw.core.IsoNPC;
import npcfw.core.NPCRecipeKnowledge;
import npcfw.inventory.NPCContainerAccess;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.CharacterActionAnims;
import zombie.characters.IsoPlayer;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.debug.DebugLog;
import zombie.entity.components.crafting.recipe.HandcraftLogic;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.objects.TimedActionScript;

public class NPCCraftRecipeExecutor implements NPCTaskExecutor {
   public static final String TASK_TYPE = "CraftRecipe";
   private static final String KEY_RECIPE = "craft.recipe";
   private static final String KEY_CONTAINERS = "craft.containers";
   private static final String KEY_FOCUS_ITEM = "craft.focusItem";
   private static final String KEY_STARTED = "craft.started";
   private static final String KEY_LOGIC = "craft.logic";
   private static final String KEY_ACTION = "craft.action";
   private static final String KEY_ITEMS = "craft.items";
   private static final String KEY_SOUND = "craft.sound";
   private static final String KEY_CREATED = "craft.created";
   private static final String KEY_ACTIVITY = "craft.activity";
   private static final float MIN_DURATION = 0.75F;
   private static final float ACTION_TICKS_PER_SECOND = 60.0F;

   @Override
   public String getTaskType() {
      return "CraftRecipe";
   }

   public static NPCTask handcraft(CraftRecipe var0, InventoryItem var1, ArrayList<ItemContainer> var2) {
      return handcraft(var0, var1, var2, "COOK_RECIPE");
   }

   public static NPCTask handcraft(CraftRecipe var0, InventoryItem var1, ArrayList<ItemContainer> var2, String var3) {
      NPCTask var4 = new NPCTask("CraftRecipe");
      var4.setExtra("craft.recipe", var0);
      var4.setExtra("craft.focusItem", var1);
      var4.setExtra("craft.containers", var2 != null ? new ArrayList(var2) : new ArrayList());
      var4.setExtra("craft.activity", var3 != null && !var3.trim().isEmpty() ? var3.trim() : "CRAFT_RECIPE");
      var4.duration = 0.75F;
      return var4;
   }

   public static ArrayList<InventoryItem> createdItems(NPCTask var0) {
      Object var1 = var0 != null ? var0.getExtra("craft.created") : null;
      return var1 instanceof ArrayList ? (ArrayList)var1 : new ArrayList<>();
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (!this.isValid(var1, var2)) {
         var2.fail();
      } else {
         CraftRecipe var3 = this.recipe(var2);
         InventoryItem var4 = this.focusItem(var2);
         ArrayList var5 = this.containers(var2);

         try {
            try (NPCRecipeKnowledge.Grant var6 = NPCRecipeKnowledge.grant(var1, var3)) {
               HandcraftLogic var7 = new HandcraftLogic(var1, null, null);
               var7.setIsoObject(var7.findCraftSurface(var1, 2));
               var7.setContainers(var5);
               if (var4 != null) {
                  var7.setRecipeFromContextClick(var3, var4);
               } else {
                  var7.setRecipe(var3);
               }

               if (var7.canPerformCurrentRecipe()) {
                  var2.setExtra("craft.logic", var7);
                  if (var7.getRecipeData() != null) {
                     var2.setExtra("craft.items", var7.getRecipeData().getAllInputItems());
                  }

                  var2.duration = durationSeconds(var3, var1);
                  this.startCraftPresentation(var1, var2, var7);
                  return;
               }

               var2.fail();
            }
         } catch (Throwable var11) {
            DebugLog.log("[NPCFW] CraftRecipe start failed: " + var11.getMessage());
            var2.fail();
         }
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
               if (this.performCraft(var1, var2)) {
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

   private boolean performCraft(IsoPlayer var1, NPCTask var2) {
      HandcraftLogic var3 = this.logic(var2);
      if (var3 == null) {
         return false;
      } else {
         CraftRecipe var4 = this.recipe(var2);

         try {
            boolean var14;
            try (NPCRecipeKnowledge.Grant var5 = NPCRecipeKnowledge.grant(var1, var4)) {
               var3.refresh();
               if (!var3.canPerformCurrentRecipe()) {
                  return false;
               }

               if (!var3.performCurrentRecipe()) {
                  return false;
               }

               ArrayList<InventoryItem> var6 = new ArrayList();
               var3.getCreatedOutputItems(var6);

               for (InventoryItem var8 : var6) {
                  if (var8 != null && var8.getContainer() != var1.getInventory()) {
                     var1.getInventory().AddItem(var8);
                  }
               }

               var1.getInventory().setDrawDirty(true);
               if (var3.getRecipeData() != null) {
                  var3.getRecipeData().luaCallOnCreate(var1);
                  var3.getRecipeData().processDestroyAndUsedItems(var1);
               }

               var2.setExtra("craft.created", var6);
               var14 = true;
            }

            return var14;
         } catch (Throwable var11) {
            DebugLog.log("[NPCFW] CraftRecipe perform failed: " + var11.getMessage());
            return false;
         }
      }
   }

   private void startCraftPresentation(IsoPlayer var1, NPCTask var2, HandcraftLogic var3) {
      if (!Boolean.TRUE.equals(var2.getExtra("craft.started"))) {
         var2.setExtra("craft.started", true);
         NPCMovementUtil.stopMovement(var1, true);
         CraftRecipe var4 = this.recipe(var2);
         BaseAction var5 = new BaseAction(var1);
         var5.maxTime = this.actionTicks(var2);
         var5.stopOnWalk = var4 != null && !var4.isCanWalk();
         var5.stopOnRun = true;
         var5.stopOnAim = false;
         var5.forceProgressBar = true;
         var5.setUseProgressBar(true);
         var5.setBlockMovementEtc(true);
         var5.setLoopedAction(true);
         var1.StartAction(var5);
         TimedActionScript var6 = var4 != null ? var4.getTimedActionScript() : null;
         String var7 = var6 != null && var6.getActionAnim() != null ? var6.getActionAnim() : CharacterActionAnims.Craft.toString();
         var5.setActionAnim(var7);
         if (var6 != null && var6.getAnimVarKey() != null) {
            var5.setAnimVariable(var6.getAnimVarKey(), var6.getAnimVarVal());
         }

         try {
            var5.setOverrideHandModelsString(var3.getModelHandOne(), var3.getModelHandTwo());
         } catch (Throwable var10) {
         }

         this.playStartSound(var1, var2, var6);

         try {
            var1.setPerformingAnAction(true);
         } catch (Throwable var9) {
         }

         var2.setExtra("craft.action", var5);
      }
   }

   private void playStartSound(IsoPlayer var1, NPCTask var2, TimedActionScript var3) {
      if (var1 != null && var3 != null && var3.getSound() != null) {
         try {
            long var4 = var1.getEmitter().playSound(var3.getSound());
            var2.setExtra("craft.sound", var4);
         } catch (Throwable var6) {
         }
      }
   }

   private void cleanup(IsoPlayer var1, NPCTask var2, boolean var3) {
      this.clearJobDelta(var2, false);
      Object var4 = var2 != null ? var2.getExtra("craft.sound") : null;
      if (var4 instanceof Number) {
         try {
            var1.getEmitter().stopSound(((Number)var4).longValue());
         } catch (Throwable var12) {
         }
      }

      BaseAction var5 = this.action(var2);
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
         if (this.recipe(var2) == null) {
            return false;
         } else {
            InventoryItem var3 = this.focusItem(var2);
            if (var3 != null && var3.getContainer() == null) {
               return false;
            } else {
               for (ItemContainer var5 : this.containers(var2)) {
                  if (var5 == null) {
                     return false;
                  }

                  if (var5 != var1.getInventory() && !NPCContainerAccess.canReachContainer(var1, var5)) {
                     return false;
                  }
               }

               return true;
            }
         }
      } else {
         return false;
      }
   }

   private boolean isActionComplete(NPCTask var1) {
      BaseAction var2 = this.action(var1);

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
      String var5 = recipeName(this.recipe(var2));

      for (InventoryItem var7 : this.inputItems(var2)) {
         if (var7 != null) {
            var7.setJobDelta(var4);
            var7.setJobType(var5);
         }
      }

      if (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null) {
         Object var8 = var2.getExtra("craft.activity");
         String var9 = var8 instanceof String && !((String)var8).trim().isEmpty() ? ((String)var8).trim() : "CRAFT_RECIPE";
         ((IsoNPC)var1).getNPCData().currentSafehouseTask = var9 + " " + Math.round(var4 * 100.0F) + "%";
      }
   }

   private void clearJobDelta(NPCTask var1, boolean var2) {
      String var3 = recipeName(this.recipe(var1));

      for (InventoryItem var5 : this.inputItems(var1)) {
         if (var5 != null) {
            var5.setJobDelta(0.0F);
            if (var2) {
               var5.setJobType(var3);
            }
         }
      }
   }

   private int actionTicks(NPCTask var1) {
      return Math.max(1, Math.round(Math.max(0.75F, var1.duration) * 60.0F));
   }

   private static float durationSeconds(CraftRecipe var0, IsoPlayer var1) {
      if (var0 == null) {
         return 0.75F;
      } else {
         try {
            return var1 != null && var1.isTimedActionInstant() ? 0.75F : Math.max(0.75F, var0.getTime(var1) * 5.0F / 60.0F);
         } catch (Throwable var3) {
            return 0.75F;
         }
      }
   }

   private static String recipeName(CraftRecipe var0) {
      if (var0 == null) {
         return "Craft";
      } else {
         try {
            String var1 = var0.getTranslationName();
            return var1 != null ? var1 : var0.getName();
         } catch (Throwable var2) {
            return var0.getName() != null ? var0.getName() : "Craft";
         }
      }
   }

   private CraftRecipe recipe(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("craft.recipe") : null;
      return var2 instanceof CraftRecipe ? (CraftRecipe)var2 : null;
   }

   private InventoryItem focusItem(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("craft.focusItem") : null;
      return var2 instanceof InventoryItem ? (InventoryItem)var2 : null;
   }

   private ArrayList<ItemContainer> containers(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("craft.containers") : null;
      return var2 instanceof ArrayList ? (ArrayList)var2 : new ArrayList<>();
   }

   private List<InventoryItem> inputItems(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("craft.items") : null;
      return (List<InventoryItem>)(var2 instanceof List ? (List)var2 : new ArrayList<>());
   }

   private HandcraftLogic logic(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("craft.logic") : null;
      return var2 instanceof HandcraftLogic ? (HandcraftLogic)var2 : null;
   }

   private BaseAction action(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("craft.action") : null;
      return var2 instanceof BaseAction ? (BaseAction)var2 : null;
   }
}
