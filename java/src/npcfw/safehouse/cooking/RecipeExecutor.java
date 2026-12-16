package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCTranslation;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NavGrid;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.tasks.NPCCraftRecipeExecutor;
import npcfw.tasks.NPCEvolvedRecipeExecutor;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.tasks.NPCWaterFillExecutor;
import zombie.entity.components.crafting.recipe.CraftRecipeManager;
import zombie.entity.components.crafting.recipe.HandcraftLogic;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.scripting.entity.components.crafting.CraftRecipe;

public final class RecipeExecutor {
   private static final float INTERACTION_DISTANCE_SQ = 0.42249995F;
   private static final long RETRY_DELAY_MS = 1000L;
   private static final int MAX_RETRIES = 8;
   private static final int MAX_SURFACE_SCAN_TILES = 1800;
   private static final long MAX_STATION_STALL_MS = 45000L;
   private static final long MAX_BLOCKED_MS = 120000L;
   private static final String TASK_SOURCE = "SafehouseRecipe";
   private final IdentityHashMap<IsoNPC, RecipeJob> jobs = new IdentityHashMap<>();
   private final CookingDiagnostics diagnostics;

   public RecipeExecutor(CookingDiagnostics var1) {
      this.diagnostics = var1 != null ? var1 : new CookingDiagnostics();
   }

   public boolean start(IsoNPC var1, RecipePlan var2) {
      return this.start(var1, var2, false);
   }

   public boolean start(IsoNPC var1, RecipePlan var2, boolean var3) {
      if (var1 != null && var2 != null && !var2.stages.isEmpty() && !this.jobs.containsKey(var1)) {
         RecipeJob var4 = new RecipeJob(this.diagnostics.nextJobId(), var2, var3);
         var4.phase = phaseFor(var4.stage());
         this.jobs.put(var1, var4);
         if (var1.getTaskRunner() != null) {
            var1.getTaskRunner().reset(var1);
         }

         setTask(var1, taskName(var4));
         this.diagnostics.transition(var1, var4, null, var4.phase, "started");
         return true;
      } else {
         return false;
      }
   }

   public RecipeExecutor.Event tick(IsoNPC var1) {
      RecipeJob var2 = this.jobs.get(var1);
      if (var2 == null) {
         return new RecipeExecutor.Event(
            RecipeExecutor.Outcome.CANCELED, null, NPCTranslation.text("IGUI_NPCFW_Cooking_NoActiveRecipeJob", "No active recipe job.")
         );
      } else {
         if (var2.paused) {
            var2.paused = false;
            this.diagnostics.resumed(var1, var2);
         }

         if (var2.phase != RecipeExecutor.Phase.WAIT_STATION && !this.turnOffStationIfOwned(var2)) {
            return this.fail(var1, var2, "Cooking station could not be turned off.");
         } else {
            long var3 = System.currentTimeMillis();
            if (var2.retryUntilMs > var3) {
               setTask(var1, taskName(var2));
               return RecipeExecutor.Event.running(var2);
            } else {
               var2.retryUntilMs = 0L;
               if (var2.task != null && var2.action != RecipeJob.Action.CRAFT) {
                  if (!var2.task.isDone()) {
                     setTask(var1, taskName(var2));
                     return RecipeExecutor.Event.running(var2);
                  }

                  NPCTask.Status var5 = var2.task.status;
                  RecipeJob.Action var6 = var2.action;
                  var2.clearAction();
                  if (var5 != NPCTask.Status.COMPLETED) {
                     return this.retryOrFail(var1, var2, var6 + " task ended " + var5);
                  }
               }

               RecipeExecutor.Event var7;
               switch (var2.phase) {
                  case FETCH_INPUTS:
                     var7 = this.tickFetchInputs(var1, var2);
                     break;
                  case FILL_WATER:
                     var7 = this.tickFillWater(var1, var2);
                     break;
                  case MOVE_TO_SURFACE:
                     var7 = this.tickMoveToSurface(var1, var2);
                     break;
                  case CRAFT:
                     var7 = this.tickCraft(var1, var2);
                     break;
                  case LOAD_STATION:
                     var7 = this.tickLoadStation(var1, var2);
                     break;
                  case WAIT_STATION:
                     var7 = this.tickWaitStation(var1, var2);
                     break;
                  case UNLOAD_STATION:
                     var7 = this.tickUnloadStation(var1, var2);
                     break;
                  case STORE_OUTPUT:
                     var7 = this.tickStoreOutput(var1, var2);
                     break;
                  default:
                     var7 = this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_UnknownPhase", "Unknown cooking phase."));
               }

               setTask(var1, taskName(var2));
               return var7;
            }
         }
      }
   }

   public void interrupt(IsoNPC var1, String var2) {
      RecipeJob var3 = this.jobs.get(var1);
      if (var3 != null) {
         boolean var4 = var3.action == RecipeJob.Action.CRAFT && var3.task != null && var3.task.isDone();
         if (var1 != null && var1.getTaskRunner() != null) {
            var1.getTaskRunner().reset(var1);
         }

         if (!var4) {
            var3.clearAction();
         }

         var3.paused = true;
         var3.retryUntilMs = 0L;
         var3.clearBlockedWatchdog();
         var3.stationLastProgressMs = 0L;
         var3.stationLastCheckMs = 0L;
         this.turnOffStationIfOwned(var3);
         this.diagnostics.paused(var1, var3, var2);
      }
   }

   public RecipeExecutor.Event cancel(IsoNPC var1, String var2) {
      RecipeJob var3 = this.jobs.remove(var1);
      if (var3 == null) {
         return new RecipeExecutor.Event(RecipeExecutor.Outcome.CANCELED, null, var2);
      } else {
         if (var1 != null && var1.getTaskRunner() != null) {
            var1.getTaskRunner().reset(var1);
         }

         var3.clearAction();
         this.turnOffStationIfOwned(var3);
         CookingStationSafety.release(var1);
         this.diagnostics.terminal(var1, var3, "canceled", var2);
         return new RecipeExecutor.Event(RecipeExecutor.Outcome.CANCELED, var3, var2);
      }
   }

   public boolean hasActiveJob(IsoNPC var1) {
      return var1 != null && this.jobs.containsKey(var1);
   }

   public String activeRequestId(IsoNPC var1) {
      RecipeJob var2 = this.jobs.get(var1);
      return var2 != null ? var2.plan.requestedRecipeId : "";
   }

   public String activeState(IsoNPC var1) {
      RecipeJob var2 = this.jobs.get(var1);
      if (var2 == null) {
         return NPCTranslation.text("IGUI_NPCFW_Common_Idle", "Idle");
      } else if (var2.paused) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_InterruptedWaiting", "Interrupted; waiting to resume");
      } else if (!var2.lastBlockedReason.isEmpty()) {
         return var2.lastBlockedReason;
      } else {
         switch (var2.phase) {
            case FETCH_INPUTS:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_FetchingIngredients", "Fetching ingredients");
            case FILL_WATER:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_FetchingWater", "Fetching water");
            case MOVE_TO_SURFACE:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_MovingToSurface", "Moving to a work surface");
            case CRAFT:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_PreparingRecipe", "Preparing recipe");
            case LOAD_STATION:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_LoadingStation", "Loading cooking station");
            case WAIT_STATION:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_CookingAtStation", "Cooking at station");
            case UNLOAD_STATION:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_CollectingCookedFood", "Collecting cooked food");
            case STORE_OUTPUT:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_StoringFinishedFood", "Storing finished food");
            default:
               return NPCTranslation.text("IGUI_NPCFW_Common_Cooking", "Cooking");
         }
      }
   }

   RecipeJob job(IsoNPC var1) {
      return this.jobs.get(var1);
   }

   IdentityHashMap<InventoryItem, Boolean> ownedStationItems(IsoNPC var1) {
      IdentityHashMap var2 = new IdentityHashMap();
      RecipeJob var3 = this.jobs.get(var1);
      ItemContainer var4 = resolveStation(var3);
      if (var3 != null && var4 != null) {
         refreshReplacements(var3, var4);

         for (RecipeJob.OutputRef var6 : var3.outputs) {
            if (var6 != null && var6.item != null && !var6.consumed && var6.item.getContainer() == var4) {
               var2.put(var6.item, Boolean.TRUE);
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   private RecipeExecutor.Event tickFetchInputs(IsoNPC var1, RecipeJob var2) {
      RecipePlan.PlannedStage var3 = var2.stage();
      if (var3 != null && var3.isCraft() && (var3.recipe != null || var3.evolvedRecipe != null)) {
         for (RecipePlan.PlannedItem var5 : var3.inputs) {
            InventoryItem var6 = var5 != null ? var5.item : null;
            if (var6 == null) {
               return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_InputGone", "Planned input no longer exists."));
            }

            ItemContainer var7 = var6.getContainer();
            if (var7 != var1.getInventory()) {
               if (var7 == null) {
                  return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_InputRemoved", "Planned input was removed: %1", itemName(var6)));
               }

               boolean var8 = false;

               try {
                  var8 = var7.isInCharacterInventory(var1);
               } catch (Throwable var11) {
               }

               NPCMoveTargets.Point var9 = var8
                  ? new NPCMoveTargets.Point(var1.getX(), var1.getY(), NavGrid.levelOf(var1))
                  : NPCContainerAccess.bestReachableContainerInteractionPoint(var1, var7);
               if (var9 == null) {
                  return this.retryOrFail(
                     var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_InputStorageInaccessible", "Input storage is inaccessible: %1", itemName(var6))
                  );
               }

               if (!var8 && !NPCContainerAccess.canReachContainer(var1, var7)) {
                  return this.move(var1, var2, var9, var6);
               }

               if (!var1.getInventory().hasRoomFor(var1, var6)) {
                  return this.blocked(
                     var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_InventoryFullFetching", "Cook inventory is full while fetching %1.", itemName(var6))
                  );
               }

               if (hasRunnableTask(var1)) {
                  return RecipeExecutor.Event.running(var2);
               }

               NPCTask var10 = NPCItemTransferExecutor.takeFromContainer(var6, var7);
               var1.getTaskRunner().addTask(var1, tagTask(var10));
               var2.setAction(RecipeJob.Action.TAKE_INPUT, var10, var6, var9);
               this.diagnostics.clearBlocked(var2);
               return RecipeExecutor.Event.running(var2);
            }
         }

         this.transition(var1, var2, var3.waterRequirements.isEmpty() ? RecipeExecutor.Phase.MOVE_TO_SURFACE : RecipeExecutor.Phase.FILL_WATER, "inputs ready");
         return RecipeExecutor.Event.running(var2);
      } else {
         return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_FetchPhaseNoRecipe", "Fetch phase has no craft recipe."));
      }
   }

   private RecipeExecutor.Event tickFillWater(IsoNPC var1, RecipeJob var2) {
      RecipePlan.PlannedStage var3 = var2.stage();
      if (var3 != null && var3.isCraft()) {
         for (WaterRequirementResolver.LiveRequirement var5 : var3.waterRequirements) {
            float var6 = 0.0F;

            for (InventoryItem var8 : var5.carriers) {
               if (var8 != null) {
                  if (var8.getContainer() != var1.getInventory()) {
                     this.transition(var1, var2, RecipeExecutor.Phase.FETCH_INPUTS, "water carrier moved");
                     return RecipeExecutor.Event.running(var2);
                  }

                  var6 += WaterRequirementResolver.waterAmount(var5.fluidInput, var8);
               }
            }

            if (!(var6 + 0.001F >= var5.requiredAmount)) {
               float var13 = var5.requiredAmount - var6;
               InventoryItem var14 = null;
               SafehouseWaterSourceAccess.SourceCandidate var9 = null;

               for (InventoryItem var11 : var5.carriers) {
                  if (var11 != null && !(WaterRequirementResolver.waterFreeCapacity(var11) <= 0.001F)) {
                     SafehouseWaterSourceAccess.SourceCandidate var12 = SafehouseWaterSourceAccess.nearestUsableSource(
                        var2.plan.base, var1, var11, var2.plan.anchorPoint, SafehouseWaterSourceAccess.Usage.COOKING
                     );
                     if (var12 != null) {
                        var14 = var11;
                        var9 = var12;
                        break;
                     }
                  }
               }

               if (var14 != null && var9 != null && var9.object != null && var9.point != null) {
                  if (!SafehouseWaterSourceAccess.canReachSource(var1, var9.object)) {
                     return this.move(var1, var2, var9.point, var14);
                  }

                  if (hasRunnableTask(var1)) {
                     return RecipeExecutor.Event.running(var2);
                  }

                  float var15 = Math.min(var13, WaterRequirementResolver.waterFreeCapacity(var14));
                  NPCTask var16 = NPCWaterFillExecutor.fill(var14, var9.object, var15);
                  var1.getTaskRunner().addTask(var1, tagTask(var16));
                  var2.setAction(RecipeJob.Action.FILL_WATER, var16, var14, var9.point);
                  this.diagnostics.clearBlocked(var2);
                  return RecipeExecutor.Event.running(var2);
               }

               return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_WaterSourceUnavailable", "Assigned water source is unavailable."));
            }
         }

         this.transition(var1, var2, RecipeExecutor.Phase.MOVE_TO_SURFACE, "water ready");
         return RecipeExecutor.Event.running(var2);
      } else {
         return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_WaterPhaseNoStage", "Water phase has no recipe stage."));
      }
   }

   private RecipeExecutor.Event tickMoveToSurface(IsoNPC var1, RecipeJob var2) {
      RecipePlan.PlannedStage var3 = var2.stage();
      if (var3 != null && var3.evolvedRecipe != null) {
         this.transition(var1, var2, RecipeExecutor.Phase.CRAFT, "evolved recipe ready");
         return RecipeExecutor.Event.running(var2);
      } else {
         CraftRecipe var4 = var3 != null ? var3.recipe : null;
         if (var4 == null) {
            return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_SurfacePhaseNoRecipe", "Surface phase has no recipe."));
         } else if (requiresSurface(var4) && !hasNearbySurface(var1)) {
            NPCMoveTargets.Point var5 = findCraftSurfacePoint(var1, var2.plan.base, var2.plan.anchorPoint);
            if (var5 == null) {
               return this.retryOrFail(
                  var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_NoCraftingSurface", "No reachable crafting surface in the safehouse.")
               );
            } else if (!atPoint(var1, var5)) {
               return this.move(var1, var2, var5, null);
            } else {
               this.transition(var1, var2, RecipeExecutor.Phase.CRAFT, "arrived at surface");
               return RecipeExecutor.Event.running(var2);
            }
         } else {
            this.transition(var1, var2, RecipeExecutor.Phase.CRAFT, "surface ready");
            return RecipeExecutor.Event.running(var2);
         }
      }
   }

   private RecipeExecutor.Event tickCraft(IsoNPC var1, RecipeJob var2) {
      RecipePlan.PlannedStage var3 = var2.stage();
      if (var3 != null && (var3.recipe != null || var3.evolvedRecipe != null)) {
         if (var2.task == null || var2.action != RecipeJob.Action.CRAFT) {
            for (RecipePlan.PlannedItem var10 : var3.inputs) {
               if (var10 == null || var10.item == null || var10.item.getContainer() != var1.getInventory()) {
                  this.transition(var1, var2, RecipeExecutor.Phase.FETCH_INPUTS, "input moved");
                  return RecipeExecutor.Event.running(var2);
               }
            }

            if (hasRunnableTask(var1)) {
               return RecipeExecutor.Event.running(var2);
            } else if (var3.evolvedRecipe != null) {
               InventoryItem var9 = evolvedBaseItem(var2, var3, var1);
               InventoryItem var12 = var3.focusItem;
               if (var9 == null) {
                  return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_EvolvedBaseLost", "Evolved recipe lost its prepared base item."));
               } else if (var12 != null && var12.getContainer() == var1.getInventory()) {
                  NPCTask var14 = NPCEvolvedRecipeExecutor.addIngredient(var3.evolvedRecipe, var9, var12);
                  var1.getTaskRunner().addTask(var1, tagTask(var14));
                  var2.setAction(RecipeJob.Action.CRAFT, var14, var9, null);
                  this.diagnostics.clearBlocked(var2);
                  return RecipeExecutor.Event.running(var2);
               } else {
                  this.transition(var1, var2, RecipeExecutor.Phase.FETCH_INPUTS, "evolved ingredient moved");
                  return RecipeExecutor.Event.running(var2);
               }
            } else {
               InventoryItem var8 = chooseRuntimeFocus(var3, var1);
               ArrayList var11 = new ArrayList();
               var11.add(var1.getInventory());
               var2.captureCraftInventory(var1.getInventory());
               NPCTask var13 = NPCCraftRecipeExecutor.handcraft(var3.recipe, var8, var11);
               if (var13 == null) {
                  var2.craftInventoryBefore.clear();
                  return this.retryOrFail(
                     var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_CraftTaskCreationFailed", "Vanilla craft task could not be created.")
                  );
               } else {
                  var1.getTaskRunner().addTask(var1, tagTask(var13));
                  var2.setAction(RecipeJob.Action.CRAFT, var13, var8, null);
                  this.diagnostics.clearBlocked(var2);
                  return RecipeExecutor.Event.running(var2);
               }
            }
         } else if (!var2.task.isDone()) {
            return RecipeExecutor.Event.running(var2);
         } else {
            NPCTask var4 = var2.task;
            NPCTask.Status var5 = var4.status;
            var2.clearAction();
            if (var5 != NPCTask.Status.COMPLETED) {
               return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_CraftTaskEnded", "Vanilla craft task ended %1.", var5));
            } else {
               if (var3.evolvedRecipe != null) {
                  InventoryItem var6 = NPCEvolvedRecipeExecutor.resultItem(var4);
                  if (var6 != null) {
                     trackOrAdvanceOutput(var2, var6, var2.stageIndex);
                  }
               } else {
                  this.collectOutputs(var1, var2, var4, var3);
               }

               refreshConsumedOutputs(var2);
               if (!hasStageOutput(var2, var3)) {
                  return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_NoTrackableOutput", "Vanilla recipe produced no trackable output."));
               } else {
                  var2.resetRetry();
                  return this.advanceStage(var1, var2, "craft complete");
               }
            }
         }
      } else {
         return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_CraftPhaseNoRecipe", "Craft phase has no recipe."));
      }
   }

   private static InventoryItem evolvedBaseItem(RecipeJob var0, RecipePlan.PlannedStage var1, IsoNPC var2) {
      if (var0 != null && var1 != null && var1.evolvedRecipe != null && var2 != null) {
         String var3 = var1.evolvedRecipe.getBaseItem();
         ArrayList var4 = new ArrayList();
         var4.add(var3);

         for (RecipeJob.OutputRef var6 : var0.outputsFromPreviousCraft()) {
            if (var6 != null
               && var6.item != null
               && var6.item.getContainer() == var2.getInventory()
               && RecipeIntrospection.typeMatches(var6.item.getFullType(), var4)) {
               return var6.item;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private RecipeExecutor.Event tickLoadStation(IsoNPC var1, RecipeJob var2) {
      RecipePlan.PlannedStage var3 = var2.stage();
      List<RecipeJob.OutputRef> var4 = heatTargets(var2, var3);
      if (var4.isEmpty()) {
         return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_HeatOutputLost", "Heat stage lost its prepared output."));
      } else {
         refreshReplacements(var2, resolveStation(var2));
         RecipeJob.OutputRef var5 = null;

         for (RecipeJob.OutputRef var7 : var4) {
            if (var7.unsafe()) {
               return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_OutputUnsafeLoading", "Recipe output became unsafe while loading station."));
            }

            if (!var7.readyAfterHeat()) {
               if (var7.container() == resolveStation(var2)) {
                  var7.loadedStation = true;
               } else {
                  if (var7.container() != var1.getInventory()) {
                     if (var7.container() == null && var7.expectsReplacement()) {
                        continue;
                     }

                     return this.retryOrFail(
                        var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_PreparedOutputMoved", "Prepared output moved out of the cooking job.")
                     );
                  }

                  var5 = var7;
                  break;
               }
            }
         }

         if (var5 == null) {
            this.transition(var1, var2, RecipeExecutor.Phase.WAIT_STATION, "station loaded");
            return RecipeExecutor.Event.running(var2);
         } else {
            RecipeExecutor.StationChoice var8 = this.chooseStation(var1, var2, var5.item);
            if (var8 == null) {
               if (!this.ownedStationItems(var1).isEmpty()) {
                  this.transition(var1, var2, RecipeExecutor.Phase.WAIT_STATION, "cook loaded portion before loading more");
                  return RecipeExecutor.Event.running(var2);
               } else {
                  return this.blocked(var1, var2, this.stationBlockedReason(var1, var2, var5.item));
               }
            } else if (!CookingStationSafety.claim(var8.container, var1)) {
               return this.blocked(var1, var2, this.stationBlockedReason(var1, var2, var5.item));
            } else {
               if (resolveStation(var2) != var8.container) {
                  CookingStationSafety.release(resolveStation(var2), var1);
               }

               var2.stationStorage = var8.storage;
               var2.stationPoint = var8.point;
               if (CookingContextSnapshot.isPlayerOpened(var8.container)) {
                  return this.blocked(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_StationOpenByPlayer", "Cooking station is open by a player."));
               } else if (!NPCContainerAccess.canReachContainer(var1, var8.container)) {
                  return this.move(var1, var2, var8.point, var5.item);
               } else if (!canLoadStation(var8.container, var5.item, var1)) {
                  var2.stationStorage = null;
                  var2.stationPoint = null;
                  return this.blocked(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_StationFullOrBusy", "Cooking station is full or busy."));
               } else if (hasRunnableTask(var1)) {
                  return RecipeExecutor.Event.running(var2);
               } else {
                  NPCTask var9 = NPCItemTransferExecutor.storeInCookingStation(var5.item, var8.container);
                  var1.getTaskRunner().addTask(var1, tagTask(var9));
                  var2.setAction(RecipeJob.Action.LOAD_STATION, var9, var5.item, var8.point);
                  var5.loadedStation = true;
                  this.diagnostics.clearBlocked(var2);
                  return RecipeExecutor.Event.running(var2);
               }
            }
         }
      }
   }

   private RecipeExecutor.Event tickWaitStation(IsoNPC var1, RecipeJob var2) {
      long var3 = System.currentTimeMillis();
      if (var3 - var2.stationLastCheckMs > 2000L) {
         var2.stationLastProgressMs = 0L;
      }

      var2.stationLastCheckMs = var3;
      ItemContainer var5 = resolveStation(var2);
      if (var5 == null) {
         return !this.turnOffStationIfOwned(var2)
            ? this.fail(var1, var2, "Cooking station could not be turned off.")
            : this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_StationDisappeared", "Cooking station disappeared during heat stage."));
      } else {
         try {
            var5.addItemsToProcessItems();
         } catch (Throwable var11) {
         }

         refreshReplacements(var2, var5);
         List<RecipeJob.OutputRef> var6 = heatTargets(var2, var2.stage());
         boolean var7 = false;
         boolean var8 = false;

         for (RecipeJob.OutputRef var10 : var6) {
            if (var10.unsafe()) {
               return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_OutputBurntOrSpoiled", "Recipe output burnt or spoiled at the station."));
            }

            if (var10.container() == var5) {
               var7 = true;
               if (var10.readyAfterHeat()) {
                  var8 = true;
               }
            }
         }

         if (var8) {
            if (!this.turnOffStationIfOwned(var2)) {
               return this.fail(var1, var2, "Cooking station could not be turned off.");
            } else {
               this.transition(var1, var2, RecipeExecutor.Phase.UNLOAD_STATION, "cooked output ready");
               return RecipeExecutor.Event.running(var2);
            }
         } else if (!var7) {
            return allHeatTargetsReadyInInventory(var1, var6)
               ? this.finishHeatStage(var1, var2)
               : this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_StationLostOutput", "Cooking station lost the prepared output."));
         } else if (CookingStationSafety.claim(var5, var1) && this.ensureStationActive(var2, var5)) {
            float var12 = stationProgress(var6, var5);
            if (var2.stationLastProgressMs != 0L && !(var12 > var2.stationProgress + 0.001F)) {
               if (var3 - var2.stationLastProgressMs >= 45000L) {
                  return this.fail(
                     var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_StationNotHeating", "Cooking station is not heating; check power or fuel.")
                  );
               }
            } else {
               var2.stationProgress = var12;
               var2.stationLastProgressMs = var3;
            }

            return RecipeExecutor.Event.running(var2);
         } else {
            return this.fail(var1, var2, "Cooking station was stopped or could not start.");
         }
      }
   }

   private RecipeExecutor.Event tickUnloadStation(IsoNPC var1, RecipeJob var2) {
      ItemContainer var3 = resolveStation(var2);
      if (var3 != null && var2.stationPoint != null) {
         refreshReplacements(var2, var3);
         List<RecipeJob.OutputRef> var4 = heatTargets(var2, var2.stage());
         RecipeJob.OutputRef var5 = null;
         boolean var6 = false;

         for (RecipeJob.OutputRef var8 : var4) {
            if (var8.unsafe()) {
               return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_OutputBurntBeforeUnload", "Recipe output burnt before unloading."));
            }

            if (var8.container() == var3) {
               if (var8.readyAfterHeat()) {
                  var5 = var8;
                  break;
               }

               var6 = true;
            }
         }

         if (var5 == null) {
            if (var6) {
               this.transition(var1, var2, RecipeExecutor.Phase.WAIT_STATION, "waiting for remaining output");
               return RecipeExecutor.Event.running(var2);
            } else if (allHeatTargetsReadyInInventory(var1, var4)) {
               return this.finishHeatStage(var1, var2);
            } else {
               for (RecipeJob.OutputRef var12 : var4) {
                  if (var12.container() == var1.getInventory() && !var12.readyAfterHeat()) {
                     this.transition(var1, var2, RecipeExecutor.Phase.LOAD_STATION, "load remaining portion");
                     return RecipeExecutor.Event.running(var2);
                  }
               }

               return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_NoCookedOutput", "No cooked output remains at the station."));
            }
         } else if (CookingContextSnapshot.isPlayerOpened(var3)) {
            return this.blocked(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_StationOpenByPlayer", "Cooking station is open by a player."));
         } else if (!NPCContainerAccess.canReachContainer(var1, var3)) {
            NPCMoveTargets.Point var10 = NPCContainerAccess.bestReachableContainerInteractionPoint(var1, var3);
            if (var10 == null) {
               return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_CannotReachCookedOutput", "Cannot reach cooked output."));
            } else {
               var2.stationPoint = var10;
               return this.move(var1, var2, var10, var5.item);
            }
         } else if (!var1.getInventory().hasRoomFor(var1, var5.item)) {
            return this.blocked(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_InventoryFullUnloading", "Cook inventory is full while unloading food."));
         } else if (hasRunnableTask(var1)) {
            return RecipeExecutor.Event.running(var2);
         } else {
            NPCTask var9 = NPCItemTransferExecutor.takeFromContainer(var5.item, var3);
            var1.getTaskRunner().addTask(var1, tagTask(var9));
            var2.setAction(RecipeJob.Action.UNLOAD_STATION, var9, var5.item, var2.stationPoint);
            this.diagnostics.clearBlocked(var2);
            return RecipeExecutor.Event.running(var2);
         }
      } else {
         return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_CookedOutputStationUnavailable", "Cooked output station is unavailable."));
      }
   }

   private RecipeExecutor.Event tickStoreOutput(IsoNPC var1, RecipeJob var2) {
      refreshConsumedOutputs(var2);
      List var3 = finalTypes(var2);
      boolean var4 = !var3.isEmpty();
      if (var2.holdFinalOutput) {
         for (RecipeJob.OutputRef var6 : var2.outputs) {
            if (var6 != null
               && !var6.consumed
               && !var6.stored
               && !var6.heldForDelivery
               && var6.item != null
               && !var6.unsafe()
               && (!var4 || var6.matches(var3))
               && (
                  var2.plan.goal == null
                     || !var2.plan.goal.finalRequiresCooked
                     || !(var6.item instanceof Food)
                     || !((Food)var6.item).isCookable()
                     || ((Food)var6.item).isCooked()
               )
               && var6.item.getContainer() == var1.getInventory()) {
               var6.heldForDelivery = true;
               break;
            }
         }
      }

      RecipeJob.OutputRef var8 = null;

      for (RecipeJob.OutputRef var7 : var2.outputs) {
         if (var7 != null && !var7.consumed && !var7.stored && !var7.heldForDelivery && var7.item != null && (!var4 || var7.matches(var3))) {
            if (var7.unsafe()) {
               return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_FinishedOutputUnsafe", "Finished output is unsafe."));
            }

            if (var7.item.getContainer() == var1.getInventory()) {
               var8 = var7;
               break;
            }

            if (var7.item.getContainer() != null && var7.item.getContainer() != resolveStation(var2) && isAssignedFoodStorage(var2, var7.item.getContainer())) {
               var7.stored = true;
            }
         }
      }

      if (var8 == null) {
         return !hasStoredFinalOutput(var2)
            ? this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_FinalOutputNotStored", "Final recipe output was not stored."))
            : this.complete(var1, var2);
      } else {
         RecipeExecutor.Destination var10 = this.chooseDestination(var1, var2, var8.item);
         if (var10 == null) {
            return this.blocked(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_NoOutputStorageRoom", "No assigned storage has room for finished output."));
         } else if (!NPCContainerAccess.canReachContainer(var1, var10.container)) {
            return this.move(var1, var2, var10.point, var8.item);
         } else if (!SafehouseStorageAccess.storageCanAccept(var10.container, var8.item, var1)) {
            return this.blocked(
               var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedStorageFull", "Assigned storage is full for %1.", itemName(var8.item))
            );
         } else if (hasRunnableTask(var1)) {
            return RecipeExecutor.Event.running(var2);
         } else {
            NPCTask var11 = NPCItemTransferExecutor.storeInContainer(var8.item, var10.container);
            NPCItemTransferExecutor.requireAssignedStorage(var11);
            var1.getTaskRunner().addTask(var1, tagTask(var11));
            var2.setAction(RecipeJob.Action.STORE_OUTPUT, var11, var8.item, var10.point);
            this.diagnostics.clearBlocked(var2);
            return RecipeExecutor.Event.running(var2);
         }
      }
   }

   private RecipeExecutor.Event advanceStage(IsoNPC var1, RecipeJob var2, String var3) {
      var2.stageIndex++;
      if (var2.stageIndex >= var2.plan.stages.size()) {
         return this.complete(var1, var2);
      } else {
         RecipeExecutor.Phase var4 = phaseFor(var2.stage());
         this.transition(var1, var2, var4, var3);
         var2.resetRetry();
         return RecipeExecutor.Event.running(var2);
      }
   }

   private RecipeExecutor.Event finishHeatStage(IsoNPC var1, RecipeJob var2) {
      if (!this.turnOffStationIfOwned(var2)) {
         return this.fail(var1, var2, "Cooking station could not be turned off.");
      } else {
         CookingStationSafety.release(resolveStation(var2), var1);
         var2.stationStorage = null;
         var2.stationPoint = null;
         var2.stationStateChecked = false;
         var2.stationWasActive = false;
         var2.activatedStation = false;
         var2.stationLastProgressMs = 0L;
         var2.stationProgress = Float.NEGATIVE_INFINITY;
         return this.advanceStage(var1, var2, "heat stage complete");
      }
   }

   private void transition(IsoNPC var1, RecipeJob var2, RecipeExecutor.Phase var3, String var4) {
      RecipeExecutor.Phase var5 = var2.phase;
      var2.phase = var3;
      var2.clearAction();
      var2.lastBlockedReason = "";
      var2.clearBlockedWatchdog();
      this.diagnostics.transition(var1, var2, var5, var3, var4);
      if (var3 == RecipeExecutor.Phase.STORE_OUTPUT && var5 != var3) {
         GibberishBridge.emit(var1, "cook.returning_output");
      }
   }

   private RecipeExecutor.Event move(IsoNPC var1, RecipeJob var2, NPCMoveTargets.Point var3, InventoryItem var4) {
      if (var3 == null) {
         return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_MovementTargetUnavailable", "Movement target is unavailable."));
      } else if (hasRunnableTask(var1)) {
         return RecipeExecutor.Event.running(var2);
      } else {
         NPCTask var5 = NPCMoveTargets.moveToInteractionPoint(var3, "SafehouseFood");
         if (var5 == null) {
            return this.retryOrFail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_MovementTaskCreationFailed", "Movement task could not be created."));
         } else {
            NPCMoveTargets.markWalkOnly(var5);
            var1.getTaskRunner().addTask(var1, tagTask(var5));
            var2.setAction(RecipeJob.Action.MOVE, var5, var4, var3);
            this.diagnostics.clearBlocked(var2);
            return RecipeExecutor.Event.running(var2);
         }
      }
   }

   private RecipeExecutor.Event blocked(IsoNPC var1, RecipeJob var2, String var3) {
      if (var1 != null && var1.getTaskRunner() != null && !hasRunnableTask(var1)) {
         var1.getTaskRunner().reset(var1);
      }

      long var4 = System.currentTimeMillis();
      String var6 = var2.phase + "|" + var3;
      if (!var6.equals(var2.blockedKey)) {
         var2.blockedKey = var6;
         var2.blockedSinceMs = var4;
      } else if (var4 - var2.blockedSinceMs >= 120000L) {
         return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_BlockedTooLong", "Cooking stayed blocked too long: %1", var3));
      }

      var2.retryUntilMs = var4 + 1000L;
      this.diagnostics.blocked(var1, var2, var3);
      return RecipeExecutor.Event.running(var2);
   }

   private RecipeExecutor.Event retryOrFail(IsoNPC var1, RecipeJob var2, String var3) {
      String var4 = var2.phase + "|" + (var2.activeItem != null ? System.identityHashCode(var2.activeItem) : 0) + "|" + var3;
      if (var4.equals(var2.retryKey)) {
         var2.retryAttempts++;
      } else {
         var2.retryKey = var4;
         var2.retryAttempts = 1;
      }

      if (var1 != null && var1.getTaskRunner() != null) {
         var1.getTaskRunner().reset(var1);
      }

      var2.clearAction();
      if (var2.retryAttempts > 8) {
         return this.fail(var1, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_RetryLimitReached", "Retry limit reached: %1", var3));
      } else {
         var2.retryUntilMs = System.currentTimeMillis() + 1000L;
         this.diagnostics.retry(var1, var2, var3, var2.retryAttempts, 8);
         return RecipeExecutor.Event.running(var2);
      }
   }

   private RecipeExecutor.Event complete(IsoNPC var1, RecipeJob var2) {
      this.jobs.remove(var1);
      this.turnOffStationIfOwned(var2);
      CookingStationSafety.release(var1);
      if (var1 != null && var1.getTaskRunner() != null) {
         var1.getTaskRunner().reset(var1);
      }

      this.diagnostics.terminal(var1, var2, "completed", var2.holdFinalOutput ? "final serving ready for delivery" : "final output stored");
      return new RecipeExecutor.Event(RecipeExecutor.Outcome.COMPLETED, var2, "");
   }

   private RecipeExecutor.Event fail(IsoNPC var1, RecipeJob var2, String var3) {
      this.jobs.remove(var1);
      this.turnOffStationIfOwned(var2);
      CookingStationSafety.release(var1);
      if (var1 != null && var1.getTaskRunner() != null) {
         var1.getTaskRunner().reset(var1);
      }

      var2.terminalReason = var3 != null ? var3 : NPCTranslation.text("IGUI_NPCFW_Cooking_RecipeJobFailed", "Recipe job failed.");
      this.diagnostics.terminal(var1, var2, "failed", var2.terminalReason);
      return new RecipeExecutor.Event(RecipeExecutor.Outcome.FAILED, var2, var2.terminalReason);
   }

   private void collectOutputs(IsoNPC var1, RecipeJob var2, NPCTask var3, RecipePlan.PlannedStage var4) {
      ArrayList<InventoryItem> var5 = NPCCraftRecipeExecutor.createdItems(var3);
      if (var5 != null) {
         for (InventoryItem var7 : var5) {
            trackOrAdvanceOutput(var2, var7, var2.stageIndex);
         }
      }

      if (var1 != null && var1.getInventory() != null && var1.getInventory().getItems() != null) {
         ArrayList var11 = new ArrayList();
         Collections.addAll(var11, var4.stage.outputTypes);

         for (InventoryItem var8 : new ArrayList<>(var1.getInventory().getItems())) {
            if (var8 != null && var8.getContainer() == var1.getInventory() && RecipeIntrospection.typeMatches(var8.getFullType(), var11)) {
               String var9 = var2.craftInventoryBefore.get(var8);
               boolean var10 = var9 != null && RecipeIntrospection.typeMatches(var9, var11);
               if (!var10) {
                  trackOrAdvanceOutput(var2, var8, var2.stageIndex);
               }
            }
         }

         var2.craftInventoryBefore.clear();
      }
   }

   private static void trackOrAdvanceOutput(RecipeJob var0, InventoryItem var1, int var2) {
      if (var0 != null && var1 != null) {
         for (RecipeJob.OutputRef var4 : var0.outputs) {
            if (var4 != null && var4.item == var1) {
               var4.createdStage = var2;
               var4.consumed = false;
               return;
            }
         }

         var0.outputs.add(new RecipeJob.OutputRef(var1, var2));
      }
   }

   private static boolean isTracked(RecipeJob var0, InventoryItem var1) {
      for (RecipeJob.OutputRef var3 : var0.outputs) {
         if (var3 != null && var3.item == var1) {
            return true;
         }
      }

      return false;
   }

   private static void refreshConsumedOutputs(RecipeJob var0) {
      if (var0 != null) {
         for (RecipeJob.OutputRef var2 : var0.outputs) {
            if (var2 != null && !var2.consumed && !var2.stored && var2.item != null && var2.item.getContainer() == null && !var2.expectsReplacement()) {
               var2.consumed = true;
            }
         }
      }
   }

   private static boolean hasStageOutput(RecipeJob var0, RecipePlan.PlannedStage var1) {
      for (RecipeJob.OutputRef var3 : var0.outputs) {
         if (var3 != null && var3.createdStage == var0.stageIndex && !var3.consumed) {
            return true;
         }
      }

      return false;
   }

   private static InventoryItem chooseRuntimeFocus(RecipePlan.PlannedStage var0, IsoNPC var1) {
      if (var0.focusItem != null && var0.focusItem.getContainer() == var1.getInventory()) {
         return var0.focusItem;
      } else if (var1.getInventory() != null && var1.getInventory().getItems() != null) {
         for (InventoryItem var3 : new ArrayList<>(var1.getInventory().getItems())) {
            if (var3 != null && var3.getContainer() == var1.getInventory()) {
               try {
                  if (CraftRecipeManager.getValidInputScriptForItem(var0.recipe, var3, var1) != null && var0.recipe.OnTestItem(var3, var1)) {
                     return var3;
                  }
               } catch (Throwable var5) {
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static List<RecipeJob.OutputRef> heatTargets(RecipeJob var0, RecipePlan.PlannedStage var1) {
      if (var0 != null && var1 != null) {
         ArrayList var2 = new ArrayList();
         Collections.addAll(var2, var1.stage.inputTypes);
         ArrayList var3 = new ArrayList();

         for (RecipeJob.OutputRef var5 : var0.outputsFromPreviousCraft()) {
            if (var5 != null && var5.matches(var2)) {
               var3.add(var5);
            }
         }

         return var3;
      } else {
         return Collections.emptyList();
      }
   }

   private static boolean allHeatTargetsReadyInInventory(IsoNPC var0, List<RecipeJob.OutputRef> var1) {
      if (var1.isEmpty()) {
         return false;
      } else {
         for (RecipeJob.OutputRef var3 : var1) {
            if (var3 == null || var3.item == null || var3.item.getContainer() != var0.getInventory() || !var3.readyAfterHeat()) {
               return false;
            }
         }

         return true;
      }
   }

   private static float stationProgress(List<RecipeJob.OutputRef> var0, ItemContainer var1) {
      float var2 = 0.0F;

      for (RecipeJob.OutputRef var4 : var0) {
         if (var4 != null && var4.item != null && var4.container() == var1 && var4.item instanceof Food) {
            Food var5 = (Food)var4.item;

            try {
               var2 += Math.max(0.0F, var5.getHeat());
            } catch (Throwable var8) {
            }

            try {
               var2 += Math.max(0.0F, var5.getCookingTime());
            } catch (Throwable var7) {
            }
         }
      }

      return var2;
   }

   private static void refreshReplacements(RecipeJob var0, ItemContainer var1) {
      if (var0 != null && var1 != null && var1.getItems() != null) {
         for (RecipeJob.OutputRef var3 : var0.outputs) {
            if (var3 != null && var3.item != null && var3.loadedStation && var3.item.getContainer() == null && var3.expectsReplacement()) {
               for (InventoryItem var5 : new ArrayList<>(var1.getItems())) {
                  if (var5 != null && var5.getContainer() == var1 && !isTracked(var0, var5) && var3.replacementMatches(var5)) {
                     var3.replaceWith(var5);
                     break;
                  }
               }
            }
         }
      }
   }

   private RecipeExecutor.StationChoice chooseStation(IsoNPC var1, RecipeJob var2, InventoryItem var3) {
      ItemContainer var4 = resolveStation(var2);
      NPCMoveTargets.Point var5 = var4 != null ? NPCContainerAccess.bestReachableContainerInteractionPoint(var1, var4) : null;
      if (var4 != null
         && var2.stationStorage != null
         && var5 != null
         && CookingStationSafety.availableTo(var4, var1)
         && !CookingContextSnapshot.isPlayerOpened(var4)
         && !this.hasForeignWork(var2, var4)
         && canLoadStation(var4, var3, var1)) {
         return new RecipeExecutor.StationChoice(var2.stationStorage, var4, var5);
      } else if (!this.ownedStationItems(var1).isEmpty()) {
         return null;
      } else {
         CookingContextSnapshot var6 = CookingContextSnapshot.capture(var1, var2.plan.base, null, System.currentTimeMillis(), this.ownedStationItems(var1));
         RecipeExecutor.StationChoice var7 = null;
         float var8 = Float.MAX_VALUE;

         for (CookingContextSnapshot.StationRef var10 : var6.stations) {
            if (var10 != null
               && var10.state == CookingContextSnapshot.StationState.AVAILABLE
               && var10.container != null
               && var10.point != null
               && canLoadStation(var10.container, var3, var1)) {
               NPCMoveTargets.Point var11 = NPCContainerAccess.bestReachableContainerInteractionPoint(var1, var10.container);
               if (var11 != null) {
                  float var12 = NPCMoveTargets.distanceSq(var1.getX(), var1.getY(), var11.x, var11.y);
                  if (var12 < var8) {
                     var8 = var12;
                     var7 = new RecipeExecutor.StationChoice(var10.storage, var10.container, var11);
                  }
               }
            }
         }

         return var7;
      }
   }

   private String stationBlockedReason(IsoNPC var1, RecipeJob var2, InventoryItem var3) {
      CookingContextSnapshot var4 = CookingContextSnapshot.capture(var1, var2.plan.base, null, System.currentTimeMillis(), this.ownedStationItems(var1));
      if (var4.stations.isEmpty()) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_NoAssignedStation", "No assigned cooking station.");
      } else {
         boolean var5 = false;

         for (CookingContextSnapshot.StationRef var7 : var4.stations) {
            if (var7 != null) {
               var5 |= var7.state == CookingContextSnapshot.StationState.FULL || var7.container != null && !canLoadStation(var7.container, var3, var1);
            }
         }

         return var5 ? NPCTranslation.text("IGUI_NPCFW_Cooking_AllStationsFull", "All cooking stations are full.") : var4.stationBlockedReason();
      }
   }

   private static boolean canLoadStation(ItemContainer var0, InventoryItem var1, IsoNPC var2) {
      if (var0 != null && var1 != null && CookingStationSafety.canStart(var0)) {
         try {
            if (!var0.isItemAllowed(var1)) {
               return false;
            }
         } catch (Throwable var5) {
         }

         try {
            return var0.hasRoomFor(var2, var1);
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean hasForeignWork(RecipeJob var1, ItemContainer var2) {
      if (var2 != null && var2.getItems() != null) {
         for (InventoryItem var4 : new ArrayList<>(var2.getItems())) {
            if (var4 instanceof Food && !isTracked(var1, var4)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static ItemContainer resolveStation(RecipeJob var0) {
      return var0 != null ? SafehouseStorageAccess.resolveStorage(var0.stationStorage) : null;
   }

   private boolean ensureStationActive(RecipeJob var1, ItemContainer var2) {
      if (var1 == null || var2 == null) {
         return false;
      } else if (this.hasForeignWork(var1, var2)) {
         return false;
      } else {
         if (!var1.stationStateChecked) {
            var1.stationWasActive = CookingStationSafety.isActive(var2);
            var1.stationStateChecked = true;
            if (var1.stationWasActive) {
               return false;
            }
         }

         if (var1.activatedStation) {
            if (var1.heatedStation != var2) {
               return false;
            } else if (CookingStationSafety.isActive(var2)) {
               return true;
            } else {
               CookingStationSafety.markManuallyStopped(var2);
               return false;
            }
         } else if (!CookingStationSafety.turnOn(var2)) {
            return false;
         } else {
            var1.activatedStation = true;
            var1.heatedStation = var2;
            var1.stationLastProgressMs = 0L;
            var1.stationProgress = Float.NEGATIVE_INFINITY;

            try {
               var2.addItemsToProcessItems();
            } catch (Throwable var4) {
            }

            return true;
         }
      }
   }

   private boolean turnOffStationIfOwned(RecipeJob var1) {
      if (var1 != null && var1.activatedStation && !var1.stationWasActive) {
         ItemContainer var2 = var1.heatedStation != null ? var1.heatedStation : resolveStation(var1);
         if (!CookingStationSafety.turnOff(var2)) {
            return false;
         } else {
            var1.activatedStation = false;
            var1.heatedStation = null;
            return true;
         }
      } else {
         return true;
      }
   }

   private RecipeExecutor.Destination chooseDestination(IsoNPC var1, RecipeJob var2, InventoryItem var3) {
      FactionBase var4 = var2.plan.base;
      if (var4 != null && var3 != null) {
         RecipeExecutor.Destination var5 = null;
         float var6 = Float.MAX_VALUE;
         String var7 = SafehouseHaulerJob.classifyRole(var3);

         for (FactionBase.StorageAssignment var9 : var4.storageAssignments) {
            if (acceptsOutputStorage(var9, var3)) {
               ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var9);
               NPCMoveTargets.Point var11 = SafehouseStorageAccess.reachableStoragePoint(var1, var9);
               if (var10 != null && var11 != null && SafehouseStorageAccess.storageCanAccept(var10, var3, var1)) {
                  float var12 = NPCMoveTargets.distanceSq(var1.getX(), var1.getY(), var11.x, var11.y);
                  if (SafehouseStorageAccess.betterDestination(var9, var7, var12, var5 != null ? var5.storage : null, var6)) {
                     var6 = var12;
                     var5 = new RecipeExecutor.Destination(var9, var10, var11);
                  }
               }
            }
         }

         if (var5 == null && var2.plan.anchorStorage != null) {
            ItemContainer var13 = SafehouseStorageAccess.resolveStorage(var2.plan.anchorStorage);
            NPCMoveTargets.Point var14 = SafehouseStorageAccess.reachableStoragePoint(var1, var2.plan.anchorStorage);
            if (acceptsOutputStorage(var2.plan.anchorStorage, var3)
               && var13 != null
               && var14 != null
               && SafehouseStorageAccess.storageCanAccept(var13, var3, var1)) {
               var5 = new RecipeExecutor.Destination(var2.plan.anchorStorage, var13, var14);
            }
         }

         return var5;
      } else {
         return null;
      }
   }

   private static boolean acceptsOutputStorage(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return var0 != null && var1 != null ? SafehouseStorageAccess.acceptsItem(var0, var1) : false;
   }

   private static boolean hasStoredFinalOutput(RecipeJob var0) {
      List var1 = finalTypes(var0);
      int var2 = 0;

      for (RecipeJob.OutputRef var4 : var0.outputs) {
         if (var4 != null && var4.item != null && !var4.consumed && !var4.unsafe() && var4.matches(var1)) {
            if (var0.plan.goal != null && var0.plan.goal.finalRequiresCooked && var4.item instanceof Food) {
               Food var5 = (Food)var4.item;
               if (var5.isCookable() && !var5.isCooked()) {
                  continue;
               }
            }

            if (var4.heldForDelivery || var4.stored && isAssignedFoodStorage(var0, var4.item.getContainer())) {
               var2++;
            }
         }
      }

      return var2 >= var0.plan.expectedOutputCount;
   }

   private static ArrayList<InventoryItem> finalOutputItems(RecipeJob var0) {
      ArrayList var1 = new ArrayList();
      if (var0 == null) {
         return var1;
      } else {
         List var2 = finalTypes(var0);

         for (RecipeJob.OutputRef var4 : var0.outputs) {
            if (var4 != null
               && var4.item != null
               && !var4.consumed
               && !var4.unsafe()
               && var4.matches(var2)
               && (var4.heldForDelivery || var4.stored && isAssignedFoodStorage(var0, var4.item.getContainer()))) {
               var1.add(var4.item);
            }
         }

         return var1;
      }
   }

   private static boolean isAssignedFoodStorage(RecipeJob var0, ItemContainer var1) {
      FactionBase var2 = var0 != null && var0.plan != null ? var0.plan.base : null;
      if (var2 != null && var1 != null && var2.storageAssignments != null) {
         for (FactionBase.StorageAssignment var4 : var2.storageAssignments) {
            if (var4 != null && SafehouseStorageAccess.hasAnyFoodRole(var4) && SafehouseStorageAccess.resolveStorage(var4) == var1) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static List<String> finalTypes(RecipeJob var0) {
      if (var0.plan.goal != null) {
         return var0.plan.goal.finalOutputTypes;
      } else {
         for (int var1 = var0.plan.stages.size() - 1; var1 >= 0; var1--) {
            RecipePlan.PlannedStage var2 = var0.plan.stages.get(var1);
            if (var2 != null && var2.stage.type == RecipeStage.Type.STORE) {
               ArrayList var3 = new ArrayList();
               Collections.addAll(var3, var2.stage.outputTypes);
               return var3;
            }
         }

         return Collections.emptyList();
      }
   }

   private static boolean requiresSurface(CraftRecipe var0) {
      try {
         return var0 != null && var0.isAnySurfaceCraft();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean hasNearbySurface(IsoNPC var0) {
      try {
         HandcraftLogic var1 = new HandcraftLogic(var0, null, null);
         return var1.findCraftSurface(var0, 2) != null;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static NPCMoveTargets.Point findCraftSurfacePoint(IsoNPC var0, FactionBase var1, NPCMoveTargets.Point var2) {
      if (var0 != null && var1 != null && var1.areas != null) {
         NPCMoveTargets.Point var3 = var2 != null ? var2 : new NPCMoveTargets.Point(var0.getX(), var0.getY(), NavGrid.levelOf(var0));
         NPCMoveTargets.Point var4 = null;
         float var5 = Float.MAX_VALUE;
         int var6 = 0;

         for (FactionBase.Area var8 : var1.areas) {
            if (var8 != null) {
               for (int var9 = var8.minY; var9 <= var8.maxY; var9++) {
                  for (int var10 = var8.minX; var10 <= var8.maxX; var10++) {
                     if (++var6 > 1800) {
                        return var4;
                     }

                     IsoGridSquare var11 = gridSquare(var10, var9, var3.z);
                     if (var11 != null && var11.getObjects() != null) {
                        for (IsoObject var13 : var11.getObjects()) {
                           if (var13 != null) {
                              boolean var14 = false;

                              try {
                                 var14 = var0.canUseAsGenericCraftingSurface(var13);
                              } catch (Throwable var17) {
                              }

                              if (var14) {
                                 NPCMoveTargets.Point var15 = NPCContainerAccess.bestObjectInteractionPoint(var0, var13);
                                 if (var15 != null) {
                                    float var16 = NPCMoveTargets.distanceSq(var3.x, var3.y, var15.x, var15.y);
                                    if (var16 < var5) {
                                       var4 = var15;
                                       var5 = var16;
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return var4;
      } else {
         return null;
      }
   }

   private static IsoGridSquare gridSquare(int var0, int var1, int var2) {
      return IsoWorld.instance != null && IsoWorld.instance.currentCell != null ? IsoWorld.instance.currentCell.getGridSquare(var0, var1, var2) : null;
   }

   private static RecipeExecutor.Phase phaseFor(RecipePlan.PlannedStage var0) {
      if (var0 == null || var0.stage == null) {
         return RecipeExecutor.Phase.STORE_OUTPUT;
      } else if (var0.isCraft()) {
         return RecipeExecutor.Phase.FETCH_INPUTS;
      } else {
         return var0.stage.type == RecipeStage.Type.HEAT ? RecipeExecutor.Phase.LOAD_STATION : RecipeExecutor.Phase.STORE_OUTPUT;
      }
   }

   private static boolean atPoint(IsoNPC var0, NPCMoveTargets.Point var1) {
      return var1 != null && NPCMoveTargets.isAtPoint(var0, var1, 0.42249995F);
   }

   private static boolean hasRunnableTask(IsoNPC var0) {
      return var0 != null && var0.getTaskRunner() != null ? var0.getTaskRunner().hasRunnableTaskFromSource("SafehouseRecipe") : false;
   }

   private static NPCTask tagTask(NPCTask var0) {
      return var0 != null ? var0.setExtra("source", "SafehouseRecipe") : null;
   }

   private static String taskName(RecipeJob var0) {
      if (var0 == null) {
         return "COOK_RECIPE";
      } else if (var0.paused) {
         return "COOK_RECIPE_INTERRUPTED";
      } else {
         switch (var0.phase) {
            case FETCH_INPUTS:
               return "COOK_RECIPE_FETCH";
            case FILL_WATER:
               return "COOK_RECIPE_FILL_WATER";
            case MOVE_TO_SURFACE:
               return "COOK_RECIPE_SURFACE";
            case CRAFT:
               return "COOK_RECIPE";
            case LOAD_STATION:
               return "COOK_RECIPE_LOAD";
            case WAIT_STATION:
               return "COOK_RECIPE_WAIT";
            case UNLOAD_STATION:
               return "COOK_RECIPE_UNLOAD";
            case STORE_OUTPUT:
               return "COOK_RECIPE_STORE";
            default:
               return "COOK_RECIPE";
         }
      }
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1;
      }
   }

   private static String itemName(InventoryItem var0) {
      if (var0 == null) {
         return "item";
      } else {
         try {
            String var1 = var0.getDisplayName();
            if (var1 != null && !var1.trim().isEmpty()) {
               return var1.trim();
            }
         } catch (Throwable var2) {
         }

         return var0.getFullType() != null ? var0.getFullType() : "item";
      }
   }

   private static final class Destination {
      final FactionBase.StorageAssignment storage;
      final ItemContainer container;
      final NPCMoveTargets.Point point;

      Destination(FactionBase.StorageAssignment var1, ItemContainer var2, NPCMoveTargets.Point var3) {
         this.storage = var1;
         this.container = var2;
         this.point = var3;
      }
   }

   public static final class Event {
      public final RecipeExecutor.Outcome outcome;
      public final String jobId;
      public final String requestId;
      public final String reason;
      public final List<InventoryItem> outputs;
      final RecipeJob job;

      private Event(RecipeExecutor.Outcome var1, RecipeJob var2, String var3) {
         this.outcome = var1;
         this.job = var2;
         this.jobId = var2 != null ? var2.jobId : "";
         this.requestId = var2 != null ? var2.plan.requestedRecipeId : "";
         this.reason = var3 != null ? var3 : "";
         this.outputs = var1 == RecipeExecutor.Outcome.COMPLETED
            ? Collections.unmodifiableList(RecipeExecutor.finalOutputItems(var2))
            : Collections.emptyList();
      }

      static RecipeExecutor.Event running(RecipeJob var0) {
         return new RecipeExecutor.Event(RecipeExecutor.Outcome.RUNNING, var0, "");
      }
   }

   public static enum Outcome {
      RUNNING,
      COMPLETED,
      FAILED,
      CANCELED;
   }

   public static enum Phase {
      FETCH_INPUTS,
      FILL_WATER,
      MOVE_TO_SURFACE,
      CRAFT,
      LOAD_STATION,
      WAIT_STATION,
      UNLOAD_STATION,
      STORE_OUTPUT;
   }

   private static final class StationChoice {
      final FactionBase.StorageAssignment storage;
      final ItemContainer container;
      final NPCMoveTargets.Point point;

      StationChoice(FactionBase.StorageAssignment var1, ItemContainer var2, NPCMoveTargets.Point var3) {
         this.storage = var1;
         this.container = var2;
         this.point = var3;
      }
   }
}
