package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import npcfw.core.IsoNPC;
import npcfw.core.NPCTranslation;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.tasks.NPCMoveTargets;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.entity.components.crafting.recipe.CraftRecipeManager;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Food;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.InputScript;
import zombie.scripting.objects.EvolvedRecipe;
import zombie.scripting.objects.Item;
import zombie.scripting.objects.ItemRecipe;

public final class RecipePlanner {
   private static final int MAX_BATCHES = 20;
   private static final String EVOLVED_STAGE_PREFIX = "@evolved:";
   private final CookingGoalRegistry goals;
   private final WaterRequirementResolver waterResolver;

   public RecipePlanner(CookingGoalRegistry var1, WaterRequirementResolver var2) {
      this.goals = var1 != null ? var1 : CookingGoalRegistry.getInstance();
      this.waterResolver = var2 != null ? var2 : new WaterRequirementResolver();
   }

   public List<RecipeInspection> inspectAll(CookingContextSnapshot var1, RecipeIndex var2) {
      return this.inspectAll(var1, var2, new RecipePlanner.Allocation());
   }

   List<RecipeInspection> inspectAll(CookingContextSnapshot var1, RecipeIndex var2, RecipePlanner.Allocation var3) {
      if (var1 != null && var2 != null) {
         LinkedHashMap var4 = new LinkedHashMap();

         for (CraftRecipe var6 : var2.all()) {
            if (isRequestCandidate(var6)) {
               GoalDefinition var7 = this.goals.forRecipe(var6);
               if (var7 != null || RecipeIntrospection.isMealProductionRecipe(var6)) {
                  RecipeInspection var8 = this.inspect(var1, var2, var6, var7, var3, false);
                  if (var8 != null) {
                     String var9 = var7 != null ? "goal:" + lower(var7.id) : "recipe:" + lower(var6.getName());
                     RecipeInspection var10 = (RecipeInspection)var4.get(var9);
                     if (var10 == null || prefer(var8, var10)) {
                        var4.put(var9, var8);
                     }
                  }
               }
            }
         }

         return new ArrayList<>(var4.values());
      } else {
         return Collections.emptyList();
      }
   }

   public RecipeInspection inspect(CookingContextSnapshot var1, RecipeIndex var2, String var3) {
      return this.inspect(var1, var2, var3, new RecipePlanner.Allocation());
   }

   RecipeInspection inspect(CookingContextSnapshot var1, RecipeIndex var2, String var3, RecipePlanner.Allocation var4) {
      if (var1 != null && var2 != null && var3 != null) {
         CraftRecipe var5 = var2.byId(var3);
         if (var5 == null) {
            return null;
         } else {
            GoalDefinition var6 = this.goals.forRecipe(var5);
            return var6 == null && !RecipeIntrospection.isMealProductionRecipe(var5) ? null : this.inspect(var1, var2, var5, var6, var4, true);
         }
      } else {
         return null;
      }
   }

   public RecipePlan plan(CookingContextSnapshot var1, RecipeIndex var2, String var3) {
      RecipeInspection var4 = this.inspect(var1, var2, var3);
      return var4 != null && var4.enabled ? var4.plan : null;
   }

   public RecipePlan planBest(CookingContextSnapshot var1, RecipeIndex var2) {
      RecipeInspection var3 = null;

      for (RecipeInspection var5 : this.inspectAll(var1, var2)) {
         if (var5 != null
            && var5.enabled
            && var5.plan != null
            && (var3 == null || var5.time < var3.time || var5.time == var3.time && var5.name.compareToIgnoreCase(var3.name) < 0)) {
            var3 = var5;
         }
      }

      return var3 != null ? var3.plan : null;
   }

   RecipePlanner.Allocation newAllocation() {
      return new RecipePlanner.Allocation();
   }

   boolean commitRecipe(CookingContextSnapshot var1, RecipeIndex var2, String var3, RecipePlanner.Allocation var4) {
      if (var1 != null && var2 != null && var4 != null && var3 != null && !var3.trim().isEmpty()) {
         CraftRecipe var5 = var2.byId(var3);
         if (var5 != null && !var5.requiresSpecificWorkstation() && RecipeIntrospection.hasRequiredSkills(var5, var1.npc)) {
            GoalDefinition var6 = this.goals.forRecipe(var5);
            if (var6 == null && !RecipeIntrospection.isMealProductionRecipe(var5)) {
               return false;
            } else {
               RecipePlanner.PipelineBuild var7 = this.buildPipeline(var1, var2, var5, var6);
               if (var7.error == null && (!var7.requiresStation || var1.hasUsableStation())) {
                  String var8 = var6 != null ? var6.outputFullType : RecipeIntrospection.firstOutputType(var5);
                  int var9 = var6 != null ? var6.outputCount : RecipeIntrospection.firstOutputCount(var5);
                  if (outputStorageBatchCapacity(var1, var8, var9, var4.outputWeight) <= 0) {
                     return false;
                  } else {
                     RecipePlanner.Allocation var10 = var4.copy();
                     RecipePlanner.AllocationResult var11 = this.allocatePipeline(var1, var2, var7, var10, false);
                     if (!var11.available) {
                        return false;
                     } else {
                        var10.outputWeight = var10.outputWeight + outputBatchWeight(var8, var9);
                        var4.replaceWith(var10);
                        return true;
                     }
                  }
               } else {
                  return false;
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   void commitActiveJob(CookingContextSnapshot var1, RecipeJob var2, RecipePlanner.Allocation var3) {
      if (var1 != null && var2 != null && var3 != null && var2.plan != null) {
         IdentityHashMap<Object, Float> var4 = new IdentityHashMap();

         for (int var5 = Math.max(0, var2.stageIndex); var5 < var2.plan.stages.size(); var5++) {
            RecipePlan.PlannedStage var6 = var2.plan.stages.get(var5);
            if (var6 != null) {
               for (RecipePlan.PlannedItem var8 : var6.inputs) {
                  if (var8 != null && var8.item != null && !var8.reusable && var1.item(var8.item) != null && var8.item.getContainer() != null) {
                     float var9 = var3.itemAmounts.getOrDefault(var8.item, 0.0F);
                     var3.itemAmounts.put(var8.item, var9 + Math.max(0.01F, var8.amount));
                  }
               }

               for (WaterRequirementResolver.LiveRequirement var20 : var6.waterRequirements) {
                  if (var20 != null && var20.resolution != null) {
                     boolean var21 = var5 == var2.stageIndex;
                     if (!var21) {
                        var3.waterSourceAmount = var3.waterSourceAmount + var20.resolution.sourceAmountUsed();
                     } else if (var2.phase == RecipeExecutor.Phase.FETCH_INPUTS || var2.phase == RecipeExecutor.Phase.FILL_WATER) {
                        float var10 = 0.0F;

                        for (InventoryItem var12 : var20.carriers) {
                           if (var12 != null) {
                              float var13 = Math.max(0.0F, WaterRequirementResolver.waterAmount(var20.fluidInput, var12));
                              float var14 = var4.getOrDefault(var12, 0.0F);
                              float var15 = Math.max(0.0F, var13 - var14);
                              if (!(var15 <= 0.0F)) {
                                 float var16 = Math.min(var15, Math.max(0.0F, var20.requiredAmount - var10));
                                 var10 += var16;
                                 var4.put(var12, var14 + var16);
                                 if (var10 + 0.001F >= var20.requiredAmount) {
                                    break;
                                 }
                              }
                           }
                        }

                        var3.waterSourceAmount = var3.waterSourceAmount + Math.max(0.0F, var20.requiredAmount - var10);
                     }

                     for (WaterRequirementResolver.CarrierUse var23 : var20.resolution.carriers) {
                        if (var23 != null && var23.carrier != null) {
                           for (InventoryItem var25 : var20.carriers) {
                              if (var25 != null && Integer.toString(System.identityHashCode(var25)).equals(var23.carrier.id)) {
                                 float var26 = var3.waterAmounts.getOrDefault(var25, 0.0F);
                                 var3.waterAmounts.put(var25, var26 + var23.amount);
                                 break;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         String var17 = var2.plan.goal != null ? var2.plan.goal.outputFullType : "";
         if (var17.isEmpty() && !var2.plan.stages.isEmpty()) {
            RecipePlan.PlannedStage var18 = var2.plan.stages.get(var2.plan.stages.size() - 1);
            if (var18 != null && var18.stage.outputTypes.length > 0) {
               var17 = var18.stage.outputTypes[0];
            }
         }

         var3.outputWeight = var3.outputWeight + outputBatchWeight(var17, var2.plan.expectedOutputCount);
      }
   }

   private RecipeInspection inspect(
      CookingContextSnapshot var1, RecipeIndex var2, CraftRecipe var3, GoalDefinition var4, RecipePlanner.Allocation var5, boolean var6
   ) {
      RecipeInspection.Builder var7 = RecipeInspection.builder(var3.getName());
      var7.name = var4 != null ? goalText(var4, "Name", var4.name) : clean(var3.getTranslationName(), var3.getName());
      var7.category = clean(var3.getCategory(), NPCTranslation.text("IGUI_NPCFW_Common_Cooking", "Cooking"));
      var7.outputName = var4 != null ? goalText(var4, "Output", var4.outputName) : RecipeIntrospection.firstOutputName(var3);
      var7.outputFullType = var4 != null ? var4.outputFullType : RecipeIntrospection.firstOutputType(var3);
      var7.iconFullType = var4 != null ? var4.iconFullType : var7.outputFullType;
      var7.outputCount = var4 != null ? var4.outputCount : RecipeIntrospection.firstOutputCount(var3);
      var7.time = safeRecipeTime(var3, var1.npc);
      var7.multiStep = var4 != null;
      var7.requestKind = var4 != null ? "MULTI_STEP_GOAL" : "DIRECT";
      var7.planSummary = var4 != null
         ? goalText(var4, "Summary", var4.planSummary)
         : NPCTranslation.text("IGUI_NPCFW_Cooking_DefaultPlan", "Prepare recipe -> Store finished food");
      if (var4 != null) {
         for (int var8 = 0; var8 < var4.planSteps.size(); var8++) {
            var7.planSteps.add(goalText(var4, "Step" + (var8 + 1), var4.planSteps.get(var8)));
         }
      } else {
         var7.planSteps.add(NPCTranslation.text("IGUI_NPCFW_Cooking_PrepareRecipe", "Prepare recipe"));
         if (RecipeIntrospection.outputRequiresHeat(var3)) {
            var7.planSteps.add(NPCTranslation.text("IGUI_NPCFW_Cooking_CookAtStation", "Cook at station"));
         }

         var7.planSteps.add(NPCTranslation.text("IGUI_NPCFW_Cooking_StoreFinishedFood", "Store finished food"));
      }

      if (!var1.cookAvailable()) {
         var7.status = RecipeInspection.Status.UNAVAILABLE;
         var7.statusLabel = NPCTranslation.text("IGUI_NPCFW_Common_Unavailable", "Unavailable");
         var7.blockedReason = var1.cookBlockedReason;
         return var7.build();
      } else if (!RecipeIntrospection.hasRequiredSkills(var3, var1.npc)) {
         var7.status = RecipeInspection.Status.LOCKED_SKILL;
         var7.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_SkillLocked", "Skill Locked");
         var7.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingRecipeSkill", "Cook lacks a required recipe skill.");
         return var7.build();
      } else if (var3.requiresSpecificWorkstation()) {
         var7.status = RecipeInspection.Status.MISSING_STATION;
         var7.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_NeedsWorkstation", "Needs Workstation");
         var7.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_UnsupportedWorkstation", "Recipe requires a specific unsupported workstation.");
         return var7.build();
      } else {
         RecipePlanner.PipelineBuild var19 = this.buildPipeline(var1, var2, var3, var4);
         if (var19.error != null) {
            var7.status = RecipeInspection.Status.PIPELINE_ERROR;
            var7.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_PipelineError", "Pipeline Error");
            var7.blockedReason = var19.error;
            var7.planSummary = var19.error;
            return var7.build();
         } else {
            var7.requiresStation = var19.requiresStation;

            for (RecipeStage var10 : var19.stages) {
               if (var10.type == RecipeStage.Type.CRAFT || var10.type == RecipeStage.Type.FOLLOWUP_RECIPE || var10.type == RecipeStage.Type.DEPENDENCY) {
                  CraftRecipe var11 = var2.byId(var10.recipeId);
                  var7.time = var7.time + (var11 != var3 ? safeRecipeTime(var11, var1.npc) : 0);
               }
            }

            RecipePlanner.Allocation var20 = var5 != null ? var5 : new RecipePlanner.Allocation();
            RecipePlanner.Allocation var21 = var20.copy();
            RecipePlanner.AllocationResult var22 = this.allocatePipeline(var1, var2, var19, var21, true);
            var7.requirements.addAll(mergeRequirements(var22.requirements));
            if (var19.requiresStation) {
               boolean var12 = var1.hasUsableStation();
               var7.requirements
                  .add(
                     new RecipeRequirement(
                        RecipeRequirement.Kind.STATION,
                        NPCTranslation.text("IGUI_NPCFW_Cooking_CookingStation", "Cooking Station"),
                        "Base.Oven",
                        1.0F,
                        var12 ? 1.0F : 0.0F,
                        var12,
                        true,
                        Collections.emptyList()
                     )
                  );
               if (!var12 && var22.blockedReason.isEmpty()) {
                  var22.blockedReason = var1.stationBlockedReason();
               }

               var22.available &= var12;
            }

            int var23 = outputStorageBatchCapacity(var1, var7.outputFullType, var7.outputCount, var20.outputWeight);
            boolean var13 = var23 > 0;
            var7.requirements
               .add(
                  new RecipeRequirement(
                     RecipeRequirement.Kind.STORAGE,
                     NPCTranslation.text("IGUI_NPCFW_Cooking_FoodStorage", "Food Storage"),
                     "",
                     1.0F,
                     var13 ? 1.0F : 0.0F,
                     var13,
                     true,
                     Collections.emptyList()
                  )
               );
            if (!var13 && var22.blockedReason.isEmpty()) {
               var22.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_NoStorageCapacity", "No accessible food storage has free capacity.");
            }

            var22.available &= var13;
            int var14 = 0;
            if (var22.available) {
               if (var6) {
                  RecipePlanner.Allocation var15 = var20.copy();

                  for (int var16 = 0; var16 < 20; var16++) {
                     RecipePlanner.Allocation var17 = var15.copy();
                     RecipePlanner.AllocationResult var18 = this.allocatePipeline(var1, var2, var19, var15, false);
                     if (!var18.available) {
                        break;
                     }

                     var14++;
                  }

                  var14 = Math.min(var14, var23);
               } else {
                  var14 = 1;
               }
            }

            var7.capacity = var14;
            if (var22.available && var14 > 0) {
               FactionBase.StorageAssignment var24 = chooseAnchorStorage(var1, var22.plannedItems);
               NPCMoveTargets.Point var25 = var24 != null ? SafehouseStorageAccess.storagePoint(var1.npc, var24) : null;
               if (var24 != null && var25 != null) {
                  var7.plan = new RecipePlan(
                     var3.getName(), var4, var22.stages, uniquePlannedItems(var22.plannedItems), var1.base, var24, var25, var7.outputCount, var14
                  );
                  var7.enabled = true;
                  var7.status = RecipeInspection.Status.CAN_COOK;
                  var7.statusLabel = var4 != null
                     ? NPCTranslation.text("IGUI_NPCFW_Cooking_ReadyPlan", "Ready Plan")
                     : NPCTranslation.text("IGUI_NPCFW_Common_Available", "Available");
                  var7.blockedReason = "";
                  return var7.build();
               } else {
                  var7.status = RecipeInspection.Status.MISSING_STORAGE;
                  var7.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_NeedsFoodStorage", "Needs Food Storage");
                  var7.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_NoReachableStorage", "No reachable storage anchor for the cooking job.");
                  return var7.build();
               }
            } else {
               var7.enabled = false;
               var7.blockedReason = !var22.blockedReason.isEmpty()
                  ? var22.blockedReason
                  : NPCTranslation.text("IGUI_NPCFW_Cooking_NoValidPlan", "No valid recipe plan.");
               applyMissingStatus(var7);
               return var7.build();
            }
         }
      }
   }

   private RecipePlanner.PipelineBuild buildPipeline(CookingContextSnapshot var1, RecipeIndex var2, CraftRecipe var3, GoalDefinition var4) {
      RecipePlanner.PipelineBuild var5 = new RecipePlanner.PipelineBuild();
      LinkedHashSet var6 = new LinkedHashSet();
      EvolvedRecipe var7 = null;
      if (var4 != null && !var4.evolvedRecipeId.isEmpty()) {
         var7 = findEvolvedRecipe(var4.evolvedRecipeId);
         if (var7 == null) {
            var5.error = NPCTranslation.text("IGUI_NPCFW_Cooking_EvolvedRecipeNotLoaded", "Required evolved recipe not loaded: %1", var4.evolvedRecipeId);
            return var5;
         }
      }

      if (var4 != null && !var4.dependencyOutputTypes.isEmpty()) {
         CraftRecipe var8 = this.selectDependencyRecipe(var1, var2, var4.dependencyOutputTypes);
         if (var8 == null) {
            var5.error = NPCTranslation.text("IGUI_NPCFW_Cooking_DependencyUnavailable", "Dependency unavailable: cooked rice cannot be planned.");
            return var5;
         }

         if (!this.addCraftStage(
            var5,
            var6,
            RecipeStage.Type.DEPENDENCY,
            var8,
            NPCTranslation.text("IGUI_NPCFW_Cooking_PrepareDependency", "Prepare dependency"),
            Collections.emptyList()
         )) {
            return var5;
         }

         if (var4.dependencyRequiresHeat) {
            ArrayList var9 = RecipeIntrospection.outputTypes(var8);
            if (!this.addStage(var5, RecipeStage.heat(NPCTranslation.text("IGUI_NPCFW_Cooking_CookDependency", "Cook dependency"), array(var9), array(var9)))) {
               return var5;
            }

            var5.requiresStation = true;
         }
      }

      if (!this.addCraftStage(
         var5,
         var6,
         RecipeStage.Type.CRAFT,
         var3,
         NPCTranslation.text("IGUI_NPCFW_Cooking_PrepareItem", "Prepare %1", clean(var3.getTranslationName(), var3.getName())),
         currentOutputs(var5)
      )) {
         return var5;
      } else if (!this.addEvolvedStageIfReady(var5, var6, var7, var4)) {
         return var5;
      } else {
         if (var4 != null) {
            for (String var15 : var4.followupRecipeIds) {
               if (!isWholeBreadSlice(var4, var15)) {
                  if (intersects(currentOutputs(var5), var4.heatOutputTypes)) {
                     ArrayList var10 = currentOutputs(var5);
                     if (!this.addStage(
                        var5,
                        RecipeStage.heat(
                           NPCTranslation.text("IGUI_NPCFW_Cooking_CookAtStation", "Cook at station"), array(var10), array(union(var10, var4.finalOutputTypes))
                        )
                     )) {
                        return var5;
                     }

                     var5.requiresStation = true;
                  }

                  CraftRecipe var16 = var2.byId(var15);
                  if (var16 == null) {
                     var5.error = NPCTranslation.text("IGUI_NPCFW_Cooking_FollowupRecipeNotLoaded", "Required follow-up recipe not loaded: %1", var15);
                     return var5;
                  }

                  if (!RecipeIntrospection.hasRequiredSkills(var16, var1.npc)) {
                     var5.error = NPCTranslation.text("IGUI_NPCFW_Cooking_FollowupSkillMissing", "Cook lacks a skill required by follow-up recipe: %1", var15);
                     return var5;
                  }

                  if (var16.requiresSpecificWorkstation()) {
                     var5.error = NPCTranslation.text(
                        "IGUI_NPCFW_Cooking_FollowupUnsupportedWorkstation", "Follow-up recipe requires an unsupported workstation: %1", var15
                     );
                     return var5;
                  }

                  if (!this.addCraftStage(
                     var5,
                     var6,
                     RecipeStage.Type.FOLLOWUP_RECIPE,
                     var16,
                     NPCTranslation.text("IGUI_NPCFW_Cooking_FollowUpWith", "Follow up with %1", clean(var16.getTranslationName(), var16.getName())),
                     currentOutputs(var5)
                  )) {
                     return var5;
                  }

                  if (!this.addEvolvedStageIfReady(var5, var6, var7, var4)) {
                     return var5;
                  }
               }
            }

            if (intersects(currentOutputs(var5), var4.heatOutputTypes)) {
               ArrayList var12 = currentOutputs(var5);
               if (!this.addStage(
                  var5,
                  RecipeStage.heat(
                     NPCTranslation.text("IGUI_NPCFW_Cooking_CookAtStation", "Cook at station"), array(var12), array(union(var12, var4.finalOutputTypes))
                  )
               )) {
                  return var5;
               }

               var5.requiresStation = true;
            }
         } else if (RecipeIntrospection.outputRequiresHeat(var3)) {
            ArrayList var13 = currentOutputs(var5);
            if (!this.addStage(var5, RecipeStage.heat(NPCTranslation.text("IGUI_NPCFW_Cooking_CookAtStation", "Cook at station"), array(var13), array(var13)))) {
               return var5;
            }

            var5.requiresStation = true;
         }

         if (var7 != null && !var5.evolvedAdded) {
            var5.error = NPCTranslation.text(
               "IGUI_NPCFW_Cooking_EvolvedBaseNotProduced", "Evolved recipe base is not produced by the pipeline: %1", var7.getBaseItem()
            );
            return var5;
         } else {
            Object var14 = var4 != null ? var4.finalOutputTypes : currentOutputs(var5);
            return !this.addStage(
                  var5, RecipeStage.store(NPCTranslation.text("IGUI_NPCFW_Cooking_StoreFinishedFood", "Store finished food"), array((List<String>)var14))
               )
               ? var5
               : var5;
         }
      }
   }

   private static boolean isWholeBreadSlice(GoalDefinition var0, String var1) {
      return var0 != null && "bread".equalsIgnoreCase(var0.id) && "slicebread".equalsIgnoreCase(clean(var1, ""));
   }

   private boolean addEvolvedStageIfReady(RecipePlanner.PipelineBuild var1, Set<String> var2, EvolvedRecipe var3, GoalDefinition var4) {
      if (var1 != null && var3 != null && !var1.evolvedAdded) {
         ArrayList var5 = currentOutputs(var1);
         String var6 = var3.getBaseItem();
         if (!containsIgnoreCase(var5, var6)) {
            return true;
         } else {
            String var7 = var3.getFullResultItem();
            if (var7 != null && !var7.trim().isEmpty()) {
               String var8 = "@evolved:" + var4.evolvedRecipeId;
               String var9 = lower(var8) + "|" + lower(var7);
               if (!var2.add(var9)) {
                  var1.error = NPCTranslation.text("IGUI_NPCFW_Cooking_PipelineCycle", "Recipe pipeline cycle detected at %1.", var4.evolvedRecipeId);
                  return false;
               } else {
                  RecipeStage var10 = RecipeStage.craft(
                     RecipeStage.Type.FOLLOWUP_RECIPE,
                     var8,
                     NPCTranslation.text(
                        "IGUI_NPCFW_Cooking_AddItem", "Add %1", clean(var3.getName(), NPCTranslation.text("IGUI_NPCFW_Cooking_Filling", "filling"))
                     ),
                     array(var5),
                     new String[]{var7}
                  );
                  if (!this.addStage(var1, var10)) {
                     return false;
                  } else {
                     var1.evolvedAdded = true;
                     return true;
                  }
               }
            } else {
               var1.error = NPCTranslation.text("IGUI_NPCFW_Cooking_EvolvedRecipeNoResult", "Evolved recipe has no result item: %1", var4.evolvedRecipeId);
               return false;
            }
         }
      } else {
         return true;
      }
   }

   private boolean addCraftStage(RecipePlanner.PipelineBuild var1, Set<String> var2, RecipeStage.Type var3, CraftRecipe var4, String var5, List<String> var6) {
      ArrayList var7 = RecipeIntrospection.outputTypes(var4);
      String var8 = lower(var4.getName()) + "|" + (var7.isEmpty() ? "" : lower((String)var7.get(0)));
      if (!var2.add(var8)) {
         var1.error = NPCTranslation.text("IGUI_NPCFW_Cooking_PipelineCycle", "Recipe pipeline cycle detected at %1.", var4.getName());
         return false;
      } else {
         return this.addStage(var1, RecipeStage.craft(var3, var4.getName(), var5, array(var6), array(var7)));
      }
   }

   private boolean addStage(RecipePlanner.PipelineBuild var1, RecipeStage var2) {
      RecipePipelineGuard.Result var3 = RecipePipelineGuard.validateAppend(var1.stages, var2);
      if (!var3.valid) {
         var1.error = var3.reason;
         return false;
      } else {
         var1.stages.add(var2);
         return true;
      }
   }

   private CraftRecipe selectDependencyRecipe(CookingContextSnapshot var1, RecipeIndex var2, List<String> var3) {
      ArrayList<CraftRecipe> var4 = new ArrayList<>(var2.producingAny(var3));
      var4.removeIf(
         var2x -> var2x == null
            || var2x.requiresSpecificWorkstation()
            || !RecipeIntrospection.outputRequiresHeat(var2x)
            || !RecipeIntrospection.hasRequiredSkills(var2x, var1.npc)
            || !CookingGoalRegistry.outputsAreUnambiguousFor(var2x, var3)
      );
      var4.sort(Comparator.comparing(var0 -> lower(var0.getName())));
      CraftRecipe var5 = null;
      int var6 = Integer.MAX_VALUE;

      for (CraftRecipe var8 : var4) {
         RecipePlanner.PipelineBuild var9 = new RecipePlanner.PipelineBuild();
         var9.stages
            .add(
               RecipeStage.craft(
                  RecipeStage.Type.DEPENDENCY,
                  var8.getName(),
                  NPCTranslation.text("IGUI_NPCFW_Cooking_Dependency", "Dependency"),
                  new String[0],
                  array(RecipeIntrospection.outputTypes(var8))
               )
            );
         RecipePlanner.AllocationResult var10 = this.allocatePipeline(var1, var2, var9, new RecipePlanner.Allocation(), false);
         int var11 = var10.missingCount;
         if (var11 < var6) {
            var5 = var8;
            var6 = var11;
            if (var11 == 0) {
               break;
            }
         }
      }

      return var5;
   }

   private RecipePlanner.AllocationResult allocatePipeline(
      CookingContextSnapshot var1, RecipeIndex var2, RecipePlanner.PipelineBuild var3, RecipePlanner.Allocation var4, boolean var5
   ) {
      RecipePlanner.AllocationResult var6 = new RecipePlanner.AllocationResult();
      ArrayList var7 = new ArrayList();

      for (RecipeStage var9 : var3.stages) {
         if (var9.type == RecipeStage.Type.HEAT) {
            var7.clear();
            Collections.addAll(var7, var9.outputTypes);
            if (var5) {
               var6.stages.add(new RecipePlan.PlannedStage(var9, null, Collections.emptyList(), Collections.emptyList(), null));
            }
         } else if (var9.type == RecipeStage.Type.STORE) {
            if (var5) {
               var6.stages.add(new RecipePlan.PlannedStage(var9, null, Collections.emptyList(), Collections.emptyList(), null));
            }
         } else if (isEvolvedStage(var9)) {
            EvolvedRecipe var10 = findEvolvedRecipe(evolvedId(var9));
            if (var10 == null) {
               var6.fail("Evolved recipe stage disappeared: " + evolvedId(var9), false);
               return var6;
            }

            RecipePlanner.StageAllocation var11 = this.allocateEvolvedStage(var1, var10, var4, var5);
            var6.available = var6.available & var11.available;
            var6.missingCount = var6.missingCount + var11.missingCount;
            if (var6.blockedReason.isEmpty() && !var11.blockedReason.isEmpty()) {
               var6.blockedReason = var11.blockedReason;
            }

            if (var5) {
               var6.requirements.addAll(var11.requirements);
               var6.plannedItems.addAll(var11.items);
               var6.stages.add(new RecipePlan.PlannedStage(var9, null, var11.items, var11.water, var11.focus, var10));
            }

            var7.clear();
            Collections.addAll(var7, var9.outputTypes);
         } else {
            CraftRecipe var12 = var2.byId(var9.recipeId);
            if (var12 == null) {
               var6.fail("Recipe stage disappeared: " + var9.recipeId, false);
               return var6;
            }

            RecipePlanner.StageAllocation var13 = this.allocateStage(var1, var12, var7, var4, var5);
            var6.available = var6.available & var13.available;
            var6.missingCount = var6.missingCount + var13.missingCount;
            if (var6.blockedReason.isEmpty() && !var13.blockedReason.isEmpty()) {
               var6.blockedReason = var13.blockedReason;
            }

            if (var5) {
               var6.requirements.addAll(var13.requirements);
               var6.plannedItems.addAll(var13.items);
               var6.stages.add(new RecipePlan.PlannedStage(var9, var12, var13.items, var13.water, var13.focus));
            }

            var7.clear();
            Collections.addAll(var7, var9.outputTypes);
         }
      }

      return var6;
   }

   private RecipePlanner.StageAllocation allocateEvolvedStage(CookingContextSnapshot var1, EvolvedRecipe var2, RecipePlanner.Allocation var3, boolean var4) {
      RecipePlanner.StageAllocation var5 = new RecipePlanner.StageAllocation();
      ArrayList<InventoryItem> var6 = new ArrayList();
      float var7 = 0.0F;

      for (CookingContextSnapshot.ItemRef var9 : sortedItems(var1)) {
         if (usable(var9) && evolvedIngredientUsable(var2, var9.item, var1.npc)) {
            float var10 = evolvedIngredientUses(var2, var9.item);
            float var11 = var3.itemAmounts.getOrDefault(var9.item, 0.0F);
            float var12 = Math.max(0.0F, var10 - var11);
            var7 += var12;
            if (var6.isEmpty() && !(var12 < 0.999F)) {
               var6.add(var9.item);
               var3.itemAmounts.put(var9.item, var11 + 1.0F);
            }
         }
      }

      boolean var13 = !var6.isEmpty();
      var5.available = var13;
      if (!var13) {
         var5.missingCount = 1;
         var5.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingItem", "Missing %1.", evolvedFillingLabel(var2));
      }

      if (var4) {
         String var14 = evolvedIngredientLabel(var2, var6);
         String var15 = var6.isEmpty() ? "" : ((InventoryItem)var6.get(0)).getFullType();
         var5.requirements.add(new RecipeRequirement(RecipeRequirement.Kind.INGREDIENT, var14, var15, 1.0F, var7, var13, false, var6));

         for (InventoryItem var17 : var6) {
            addPlannedItem(var1, var5.items, var17, false, 1.0F);
         }
      }

      var5.focus = var6.isEmpty() ? null : (InventoryItem)var6.get(0);
      return var5;
   }

   private static String evolvedIngredientLabel(EvolvedRecipe var0, List<InventoryItem> var1) {
      return var1 != null && !var1.isEmpty() && var1.get(0) != null
         ? clean(((InventoryItem)var1.get(0)).getDisplayName(), ((InventoryItem)var1.get(0)).getType())
         : evolvedFillingLabel(var0);
   }

   private static String evolvedFillingLabel(EvolvedRecipe var0) {
      String var1 = clean(var0 != null ? var0.getName() : "", "Recipe");
      String var2 = lower(var1);
      if (var2.startsWith("prepare ")) {
         var1 = var1.substring(8).trim();
      }

      var2 = lower(var1);
      if (var2.endsWith(" ingredient")) {
         var1 = var1.substring(0, var1.length() - " ingredient".length()).trim();
      } else if (var2.endsWith(" filling")) {
         var1 = var1.substring(0, var1.length() - " filling".length()).trim();
      }

      return clean(var1, "Recipe") + " Filling";
   }

   private static boolean evolvedIngredientUsable(EvolvedRecipe var0, InventoryItem var1, IsoNPC var2) {
      if (var0 != null && var1 != null) {
         ItemRecipe var3;
         try {
            var3 = var0.getItemRecipe(var1);
         } catch (Throwable var10) {
            return false;
         }

         if (var3 != null && var3.getUse() != null && var3.getUse() != -1) {
            if (var1 instanceof Food) {
               Food var4 = (Food)var1;

               try {
                  if (var4.isBurnt()) {
                     return false;
                  }
               } catch (Throwable var9) {
               }

               try {
                  if (var4.isFrozen() && !var0.isAllowFrozenItem()) {
                     return false;
                  }
               } catch (Throwable var8) {
               }

               try {
                  int var5 = var2 != null ? var2.getPerkLevel(Perks.Cooking) : 0;
                  if (var4.isRotten() && var5 < 7) {
                     return false;
                  }
               } catch (Throwable var7) {
               }

               try {
                  if (!var0.needToBeCooked(var1)) {
                     return false;
                  }
               } catch (Throwable var6) {
               }
            }

            return evolvedIngredientUses(var0, var1) >= 0.999F;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static float evolvedIngredientUses(EvolvedRecipe var0, InventoryItem var1) {
      if (var0 != null && var1 != null) {
         ItemRecipe var2;
         try {
            var2 = var0.getItemRecipe(var1);
         } catch (Throwable var6) {
            return 0.0F;
         }

         if (var2 == null || var2.getUse() == null || var2.getUse() <= 0) {
            return 0.0F;
         } else if (var1 instanceof Food) {
            try {
               float var3 = Math.abs(((Food)var1).getHungerChange()) * 100.0F;
               return Math.max(0.0F, (float)Math.floor((var3 + 0.001F) / var2.getUse().intValue()));
            } catch (Throwable var4) {
               return 0.0F;
            }
         } else {
            try {
               return Math.max(1.0F, (float)var1.getCurrentUses());
            } catch (Throwable var5) {
               return 1.0F;
            }
         }
      } else {
         return 0.0F;
      }
   }

   private static EvolvedRecipe findEvolvedRecipe(String var0) {
      if (var0 != null && !var0.trim().isEmpty() && ScriptManager.instance != null) {
         EvolvedRecipe var1 = ScriptManager.instance.getEvolvedRecipe(var0.trim());
         if (var1 == null && !var0.contains(".")) {
            var1 = ScriptManager.instance.getEvolvedRecipe("Base." + var0.trim());
         }

         return var1;
      } else {
         return null;
      }
   }

   private static boolean isEvolvedStage(RecipeStage var0) {
      return var0 != null && lower(var0.recipeId).startsWith("@evolved:");
   }

   private static String evolvedId(RecipeStage var0) {
      return var0 != null && var0.recipeId != null ? var0.recipeId.substring(Math.min(var0.recipeId.length(), "@evolved:".length())) : "";
   }

   private RecipePlanner.StageAllocation allocateStage(
      CookingContextSnapshot var1, CraftRecipe var2, List<String> var3, RecipePlanner.Allocation var4, boolean var5
   ) {
      RecipePlanner.StageAllocation var6 = new RecipePlanner.StageAllocation();
      if (var2 != null && var2.getInputs() != null) {
         ArrayList var7 = var2.getInputs();
         Set var8 = Collections.newSetFromMap(new IdentityHashMap());

         for (int var9 = 0; var9 < var7.size(); var9++) {
            InputScript var10 = (InputScript)var7.get(var9);
            if (var10 != null && RecipeIntrospection.isFluidInput(var10)) {
               InputScript var11 = directFluidCarrier(var7, var9, var1);
               if (var11 != null) {
                  var8.add(var11);
               }
            }
         }

         for (int var19 = 0; var19 < var7.size(); var19++) {
            InputScript var20 = (InputScript)var7.get(var19);
            if (var20 != null && !var20.isAutomationOnly() && !var8.contains(var20)) {
               InputScript var21 = RecipeIntrospection.waterInputFor(var7, var19);
               if (var21 != null) {
                  InputScript var22 = RecipeIntrospection.waterConsumeInput(var20) != null ? var20 : directFluidCarrier(var7, var19, var1);
                  boolean var23 = RecipeIntrospection.waterConsumeInput(var20) != null;
                  WaterRequirementResolver.LiveRequirement var14 = this.waterResolver
                     .resolve(var1, var2, var21, var22, var23, var4.waterAmounts, var4.itemAmounts, var4.waterSourceAmount);
                  var4.waterSourceAmount = var4.waterSourceAmount + var14.resolution.sourceAmountUsed();
                  var6.water.add(var14);
                  var6.available = var6.available & var14.resolution.isAvailable();
                  if (!var14.resolution.isAvailable()) {
                     var6.missingCount++;
                     if (var6.blockedReason.isEmpty()) {
                        var6.blockedReason = var14.resolution.blockedReason;
                     }
                  }

                  boolean var15 = var22 == null || RecipeIntrospection.isReusable(var22);
                  if (!var15) {
                     for (InventoryItem var17 : var14.carriers) {
                        float var18 = var4.itemAmounts.getOrDefault(var17, 0.0F);
                        var4.itemAmounts.put(var17, commitIdentity(var18, var15, 1.0F));
                     }
                  }

                  if (var5) {
                     if (var14.resolution.sourceRequired) {
                        boolean var24 = var1.hasUsableWaterSource();
                        var6.requirements
                           .add(
                              new RecipeRequirement(
                                 RecipeRequirement.Kind.WATER_SOURCE,
                                 NPCTranslation.text("IGUI_NPCFW_Cooking_WaterSource", "Water Source"),
                                 "Base.WaterDrop",
                                 var14.requiredAmount,
                                 var24 ? var14.requiredAmount : 0.0F,
                                 var24,
                                 false,
                                 Collections.emptyList()
                              )
                           );
                     }

                     var6.requirements
                        .add(
                           new RecipeRequirement(
                              RecipeRequirement.Kind.WATER_CONTAINER,
                              NPCTranslation.text("IGUI_NPCFW_Cooking_WaterContainer", "Water Container"),
                              carrierIcon(var14.carriers),
                              var14.requiredAmount,
                              Math.min(var14.requiredAmount, var14.resolution.containerCapacity),
                              var14.resolution.containerAvailable,
                              true,
                              var14.carriers
                           )
                        );

                     for (InventoryItem var26 : var14.carriers) {
                        addPlannedItem(var1, var6.items, var26, var15, 1.0F);
                     }
                  }
               } else if (RecipeIntrospection.isFluidInput(var20)
                  || var20.hasConsumeFromItem()
                     && var20.getConsumeFromItemScript() != null
                     && RecipeIntrospection.isFluidInput(var20.getConsumeFromItemScript())) {
                  InputScript var12 = RecipeIntrospection.isFluidInput(var20) ? var20 : var20.getConsumeFromItemScript();
                  InputScript var13 = RecipeIntrospection.isFluidInput(var20) ? directFluidCarrier(var7, var19, var1) : var20;
                  this.allocateNonWaterFluid(var1, var12, var13, var4, var6, var5);
               } else if (!RecipeIntrospection.inputMatchesTypes(var20, var3)) {
                  this.allocateItemInput(var1, var20, var4, var6, var5);
               }
            }
         }

         var6.focus = chooseFocus(var2, var6.items, var1.npc);
         return var6;
      } else {
         return var6;
      }
   }

   private void allocateItemInput(
      CookingContextSnapshot var1, InputScript var2, RecipePlanner.Allocation var3, RecipePlanner.StageAllocation var4, boolean var5
   ) {
      boolean var6 = RecipeIntrospection.isReusable(var2);
      boolean var7 = RecipeIntrospection.isTool(var2);
      float var8 = 0.0F;
      float var9 = 0.0F;
      float var10 = 0.0F;
      ArrayList<InventoryItem> var11 = new ArrayList();
      IdentityHashMap<Object, Float> var12 = new IdentityHashMap();

      for (CookingContextSnapshot.ItemRef var14 : sortedItems(var1)) {
         if (usable(var14) && RecipeIntrospection.itemMatchesInput(var2, var14.item, var1.npc)) {
            if (var8 <= 0.0F) {
               var8 = RecipeIntrospection.inputAmount(var2, var14.item);
            }

            float var15 = var6 ? 1.0F : RecipeIntrospection.availableUses(var2, var14.item);
            float var16 = var3.itemAmounts.getOrDefault(var14.item, 0.0F);
            if (!var6 || identityAvailable(var15, var16)) {
               float var17 = var6 ? 0.0F : var3.itemAmounts.getOrDefault(var14.item, 0.0F);
               float var18 = Math.max(0.0F, var15 - var17);
               var9 += var18;
               if (var6) {
                  var11.add(var14.item);
                  var12.put(var14.item, 1.0F);
                  var10 = 1.0F;
                  break;
               }

               float var19 = Math.max(0.0F, var8 - var10);
               if (var19 <= 0.001F) {
                  break;
               }

               float var20 = Math.min(var19, var18);
               if (!(var20 <= 0.001F)) {
                  var11.add(var14.item);
                  var12.put(var14.item, var20);
                  var3.itemAmounts.put(var14.item, var17 + var20);
                  var10 += var20;
               }
            }
         }
      }

      if (var8 <= 0.0F) {
         try {
            var8 = Math.max(0.01F, var2.getAmount());
         } catch (Throwable var21) {
            var8 = 1.0F;
         }
      }

      boolean var22 = var6 ? !var11.isEmpty() : var10 + 0.001F >= var8;
      var4.available &= var22;
      if (!var22) {
         var4.missingCount++;
         if (var4.blockedReason.isEmpty()) {
            var4.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingItem", "Missing %1.", RecipeIntrospection.inputLabel(var2));
         }
      }

      if (var5) {
         RecipeRequirement.Kind var23 = var7 ? RecipeRequirement.Kind.TOOL : RecipeRequirement.Kind.INGREDIENT;
         var4.requirements
            .add(
               new RecipeRequirement(
                  var23,
                  RecipeIntrospection.inputLabel(var2),
                  RecipeIntrospection.inputFullType(var2),
                  var6 ? 1.0F : var8,
                  var6 ? (var11.isEmpty() ? 0.0F : 1.0F) : var9,
                  var22,
                  var6,
                  var11
               )
            );

         for (InventoryItem var25 : var11) {
            addPlannedItem(var1, var4.items, var25, var6, var12.getOrDefault(var25, var6 ? 1.0F : var8));
         }
      }
   }

   private void allocateNonWaterFluid(
      CookingContextSnapshot var1, InputScript var2, InputScript var3, RecipePlanner.Allocation var4, RecipePlanner.StageAllocation var5, boolean var6
   ) {
      float var7 = WaterRequirementResolver.requiredAmount(var2);
      float var8 = var7;
      float var9 = 0.0F;
      ArrayList<InventoryItem> var10 = new ArrayList();
      IdentityHashMap<Object, Float> var11 = new IdentityHashMap();

      for (CookingContextSnapshot.ItemRef var13 : sortedItems(var1)) {
         InventoryItem var14 = var13.item;
         if (usable(var13)
            && var14.getFluidContainer() != null
            && !(var4.itemAmounts.getOrDefault(var14, 0.0F) >= 0.999F)
            && (var3 == null || RecipeIntrospection.itemMatchesInput(var3, var14, var1.npc))) {
            float var15 = 0.0F;

            try {
               if (var2.isFluidMatch(var14.getFluidContainer())) {
                  var15 = var14.getFluidContainer().getAmount();
               }
            } catch (Throwable var18) {
            }

            float var16 = var4.fluidAmounts.getOrDefault(var14, 0.0F);
            var15 = Math.max(0.0F, var15 - var16);
            var9 += var15;
            float var17 = Math.min(var8, var15);
            if (!(var17 <= 0.001F)) {
               var10.add(var14);
               var11.put(var14, var17);
               var4.fluidAmounts.put(var14, var16 + var17);
               var8 -= var17;
               if (var8 <= 0.001F) {
                  break;
               }
            }
         }
      }

      boolean var19 = var8 <= 0.001F;
      var5.available &= var19;
      if (!var19) {
         var5.missingCount++;
         if (var5.blockedReason.isEmpty()) {
            var5.blockedReason = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingRequiredFluid", "Missing required recipe fluid.");
         }
      }

      if (var6) {
         var5.requirements
            .add(
               new RecipeRequirement(
                  RecipeRequirement.Kind.INGREDIENT,
                  RecipeIntrospection.inputLabel(var2),
                  RecipeIntrospection.fluidIconFullType(var2),
                  var7,
                  var9,
                  var19,
                  false,
                  var10
               )
            );

         for (InventoryItem var21 : var10) {
            addPlannedItem(var1, var5.items, var21, true, var11.getOrDefault(var21, var7));
         }
      }
   }

   private static void addPlannedItem(CookingContextSnapshot var0, List<RecipePlan.PlannedItem> var1, InventoryItem var2, boolean var3, float var4) {
      if (var0 != null && var2 != null) {
         for (int var5 = 0; var5 < var1.size(); var5++) {
            RecipePlan.PlannedItem var6 = (RecipePlan.PlannedItem)var1.get(var5);
            if (var6.item == var2) {
               boolean var7 = var6.reusable && var3;
               float var8 = var7 ? Math.max(var6.amount, var4) : var6.amount + Math.max(0.0F, var4);
               var1.set(var5, new RecipePlan.PlannedItem(var2, var6.originalContainer, var6.storage, var6.reservationKey, var7, var8));
               return;
            }
         }

         CookingContextSnapshot.ItemRef var9 = var0.item(var2);
         if (var9 != null) {
            var1.add(
               new RecipePlan.PlannedItem(var2, var2.getContainer(), var9.container != null ? var9.container.storage : null, var9.reservationKey, var3, var4)
            );
         }
      }
   }

   private static InventoryItem chooseFocus(CraftRecipe var0, List<RecipePlan.PlannedItem> var1, IsoNPC var2) {
      if (var0 == null) {
         return null;
      } else {
         for (RecipePlan.PlannedItem var4 : var1) {
            if (var4 != null && var4.item != null) {
               try {
                  if (CraftRecipeManager.getValidInputScriptForItem(var0, var4.item, var2) != null && var0.OnTestItem(var4.item, var2)) {
                     return var4.item;
                  }
               } catch (Throwable var6) {
               }
            }
         }

         return !var1.isEmpty() ? ((RecipePlan.PlannedItem)var1.get(0)).item : null;
      }
   }

   private static InputScript directFluidCarrier(List<InputScript> var0, int var1, CookingContextSnapshot var2) {
      if (var0 != null && var1 > 0) {
         for (int var3 = var1 - 1; var3 >= 0; var3--) {
            InputScript var4 = (InputScript)var0.get(var3);
            if (var4 != null && !var4.isAutomationOnly()) {
               if (RecipeIntrospection.isFluidCarrierPlaceholder(var4)) {
                  return var4;
               }

               if (var2 != null) {
                  for (CookingContextSnapshot.ItemRef var6 : var2.items) {
                     if (var6 != null
                        && var6.item != null
                        && var6.item.getFluidContainer() != null
                        && RecipeIntrospection.itemMatchesInput(var4, var6.item, var2.npc)) {
                        return var4;
                     }
                  }
               }

               return null;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static List<CookingContextSnapshot.ItemRef> sortedItems(CookingContextSnapshot var0) {
      ArrayList<CookingContextSnapshot.ItemRef> var1 = new ArrayList<>(var0.items);
      var1.sort((var0x, var1x) -> {
         int var2 = itemRank(var0x);
         int var3 = itemRank(var1x);
         return var2 != var3 ? Integer.compare(var2, var3) : Integer.compare(System.identityHashCode(var0x.item), System.identityHashCode(var1x.item));
      });
      return var1;
   }

   private static int itemRank(CookingContextSnapshot.ItemRef var0) {
      if (var0 == null || var0.container == null) {
         return 9;
      } else if (var0.container.kind == CookingContextSnapshot.ContainerKind.INVENTORY) {
         return 0;
      } else {
         return var0.container.kind == CookingContextSnapshot.ContainerKind.FOOD_STORAGE ? 1 : 2;
      }
   }

   private static boolean usable(CookingContextSnapshot.ItemRef var0) {
      return var0 != null && var0.item != null && !var0.reservedByOther && var0.item.getContainer() != null
         ? var0.container != null && (var0.container.isInventory() || var0.container.interactionPoint != null)
         : false;
   }

   private static FactionBase.StorageAssignment chooseAnchorStorage(CookingContextSnapshot var0, List<RecipePlan.PlannedItem> var1) {
      for (RecipePlan.PlannedItem var3 : var1) {
         if (var3 != null && var3.storage != null && SafehouseStorageAccess.hasAnyFoodRole(var3.storage)) {
            return var3.storage;
         }
      }

      FactionBase.StorageAssignment var7 = null;
      float var8 = Float.MAX_VALUE;

      for (CookingContextSnapshot.ContainerRef var5 : var0.containers) {
         if (var5 != null && var5.storage != null && var5.interactionPoint != null && SafehouseStorageAccess.hasAnyFoodRole(var5.storage)) {
            float var6 = NPCMoveTargets.distanceSq(var0.npc.getX(), var0.npc.getY(), var5.interactionPoint.x, var5.interactionPoint.y);
            if (var6 < var8) {
               var7 = var5.storage;
               var8 = var6;
            }
         }
      }

      return var7;
   }

   private static boolean hasOutputStorage(CookingContextSnapshot var0) {
      if (var0 != null && var0.npc != null) {
         for (CookingContextSnapshot.ContainerRef var2 : var0.containers) {
            if (var2 != null && var2.storage != null && var2.interactionPoint != null && SafehouseStorageAccess.hasAnyFoodRole(var2.storage)) {
               try {
                  if (var2.container.getFreeCapacity(var0.npc) > 0.05F) {
                     return true;
                  }
               } catch (Throwable var4) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static int outputStorageBatchCapacity(CookingContextSnapshot var0, String var1, int var2, float var3) {
      if (var0 == null) {
         return 0;
      } else {
         float var4 = 0.0F;

         try {
            Item var5 = ScriptManager.instance != null ? ScriptManager.instance.FindItem(var1) : null;
            if (var5 != null) {
               var4 = Math.max(0.01F, var5.getActualWeight());
            }
         } catch (Throwable var10) {
         }

         if (var4 <= 0.0F) {
            return hasOutputStorage(var0) ? 1 : 0;
         } else {
            float var11 = 0.0F;

            for (CookingContextSnapshot.ContainerRef var7 : var0.containers) {
               if (var7 != null
                  && var7.container != null
                  && var7.storage != null
                  && var7.interactionPoint != null
                  && SafehouseStorageAccess.hasAnyFoodRole(var7.storage)
                  && SafehouseStorageAccess.resolveStorage(var7.storage) == var7.container) {
                  try {
                     var11 += Math.max(0.0F, var7.container.getEffectiveCapacity(var0.npc) - var7.container.getCapacityWeight());
                  } catch (Throwable var9) {
                  }
               }
            }

            var11 = Math.max(0.0F, var11 - Math.max(0.0F, var3));
            float var13 = var4 * Math.max(1, var2);
            return Math.min(20, Math.max(0, (int)Math.floor((var11 + 0.001F) / var13)));
         }
      }
   }

   private static float outputBatchWeight(String var0, int var1) {
      if (var0 != null && !var0.trim().isEmpty()) {
         try {
            Item var2 = ScriptManager.instance.getItem(var0.trim());
            if (var2 != null) {
               return Math.max(0.01F, var2.getActualWeight()) * Math.max(1, var1);
            }
         } catch (Throwable var3) {
         }

         return 0.0F;
      } else {
         return 0.0F;
      }
   }

   private static List<RecipeRequirement> mergeRequirements(List<RecipeRequirement> var0) {
      LinkedHashMap var1 = new LinkedHashMap();

      for (RecipeRequirement var3 : var0) {
         if (var3 != null) {
            String var4 = var3.kind + "|" + lower(var3.label) + "|" + lower(var3.fullType);
            RecipeRequirement var5 = (RecipeRequirement)var1.get(var4);
            if (var5 == null) {
               var1.put(var4, var3);
            } else {
               ArrayList var6 = new ArrayList<>(var5.selectedItems);

               for (InventoryItem var8 : var3.selectedItems) {
                  if (!containsIdentity(var6, var8)) {
                     var6.add(var8);
                  }
               }

               float var9 = var3.reusable ? Math.max(var5.requiredAmount, var3.requiredAmount) : var5.requiredAmount + var3.requiredAmount;
               float var10 = Math.max(var5.availableAmount, var3.availableAmount);
               var1.put(
                  var4,
                  new RecipeRequirement(
                     var3.kind,
                     var3.label,
                     clean(var3.fullType, var5.fullType),
                     var9,
                     var10,
                     var5.available && var3.available,
                     var5.reusable && var3.reusable,
                     var6
                  )
               );
            }
         }
      }

      return new ArrayList<>(var1.values());
   }

   private static List<RecipePlan.PlannedItem> uniquePlannedItems(List<RecipePlan.PlannedItem> var0) {
      ArrayList<RecipePlan.PlannedItem> var1 = new ArrayList();

      for (RecipePlan.PlannedItem var3 : var0) {
         if (var3 != null) {
            boolean var4 = false;

            for (RecipePlan.PlannedItem var6 : var1) {
               if (var6.item == var3.item) {
                  var4 = true;
                  break;
               }
            }

            if (!var4) {
               var1.add(var3);
            }
         }
      }

      return var1;
   }

   private static boolean containsIdentity(List<InventoryItem> var0, InventoryItem var1) {
      for (InventoryItem var3 : var0) {
         if (var3 == var1) {
            return true;
         }
      }

      return false;
   }

   static boolean identityAvailable(float var0, float var1) {
      return Math.max(0.0F, var1) + 0.001F < Math.max(0.0F, var0);
   }

   static float commitIdentity(float var0, boolean var1, float var2) {
      return var1 ? Math.max(0.0F, var0) : Math.max(0.0F, var0) + Math.max(0.0F, var2);
   }

   private static void applyMissingStatus(RecipeInspection.Builder var0) {
      boolean var1 = false;
      boolean var2 = false;
      boolean var3 = false;
      boolean var4 = false;

      for (RecipeRequirement var6 : var0.requirements) {
         if (var6 != null && !var6.available) {
            if (var6.kind == RecipeRequirement.Kind.STATION) {
               var3 = true;
            } else if (var6.kind == RecipeRequirement.Kind.STORAGE) {
               var4 = true;
            } else if (var6.isTool()) {
               var1 = true;
            } else {
               var2 = true;
            }
         }
      }

      if (var3) {
         var0.status = RecipeInspection.Status.MISSING_STATION;
         var0.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_NeedsCookingStation", "Needs Cooking Station");
      } else if (var4) {
         var0.status = RecipeInspection.Status.MISSING_STORAGE;
         var0.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_NeedsFoodStorage", "Needs Food Storage");
      } else if (var1 && var2) {
         var0.status = RecipeInspection.Status.MISSING_TOOLS_AND_INGREDIENTS;
         var0.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingToolsAndIngredients", "Missing Tools + Ingredients");
      } else if (var1) {
         var0.status = RecipeInspection.Status.MISSING_TOOLS;
         var0.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingTools", "Missing Tools");
      } else if (var2) {
         var0.status = RecipeInspection.Status.MISSING_INGREDIENTS;
         var0.statusLabel = NPCTranslation.text("IGUI_NPCFW_Cooking_MissingIngredients", "Missing Ingredients");
      } else {
         var0.status = RecipeInspection.Status.UNAVAILABLE;
         var0.statusLabel = NPCTranslation.text("IGUI_NPCFW_Common_Unavailable", "Unavailable");
      }
   }

   private static boolean isRequestCandidate(CraftRecipe var0) {
      if (var0 != null && var0.getOutputs() != null && !var0.getOutputs().isEmpty()) {
         String var1 = lower(var0.getName());
         int var2 = var1.lastIndexOf(46);
         if (var2 >= 0) {
            var1 = var1.substring(var2 + 1);
         }

         var1 = var1.replaceAll("[^a-z0-9]", "");
         return !var1.equals("dividefood")
            && !var1.equals("dividefoods")
            && !var1.matches("make[0-9]+bowls")
            && !var1.equals("slicebread")
            && !var1.equals("slicepizza")
            && !var1.equals("slicecakeorpie")
            && !var1.equals("get6cookies")
            && !var1.equals("get6muffins")
            && !var1.equals("get6biscuits")
            && !var1.equals("placecakeinbakingpan")
            && !var1.equals("placepieinbakingpan");
      } else {
         return false;
      }
   }

   private static boolean prefer(RecipeInspection var0, RecipeInspection var1) {
      if (var0.enabled != var1.enabled) {
         return var0.enabled;
      } else {
         int var2 = var0.missingTools().size() + var0.missingIngredients().size();
         int var3 = var1.missingTools().size() + var1.missingIngredients().size();
         if (var2 != var3) {
            return var2 < var3;
         } else {
            return var0.capacity != var1.capacity ? var0.capacity > var1.capacity : lower(var0.id).compareTo(lower(var1.id)) < 0;
         }
      }
   }

   private static ArrayList<String> currentOutputs(RecipePlanner.PipelineBuild var0) {
      if (var0 != null && !var0.stages.isEmpty()) {
         RecipeStage var1 = var0.stages.get(var0.stages.size() - 1);
         ArrayList var2 = new ArrayList();
         Collections.addAll(var2, var1.outputTypes);
         return var2;
      } else {
         return new ArrayList<>();
      }
   }

   private static boolean intersects(List<String> var0, List<String> var1) {
      if (var0 != null && var1 != null) {
         for (String var3 : var0) {
            for (String var5 : var1) {
               if (lower(var3).equals(lower(var5))) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static ArrayList<String> union(List<String> var0, List<String> var1) {
      ArrayList var2 = new ArrayList();
      if (var0 != null) {
         for (String var4 : var0) {
            if (!containsIgnoreCase(var2, var4)) {
               var2.add(var4);
            }
         }
      }

      if (var1 != null) {
         for (String var6 : var1) {
            if (!containsIgnoreCase(var2, var6)) {
               var2.add(var6);
            }
         }
      }

      return var2;
   }

   private static boolean containsIgnoreCase(List<String> var0, String var1) {
      for (String var3 : var0) {
         if (var3.equalsIgnoreCase(var1)) {
            return true;
         }
      }

      return false;
   }

   private static String carrierIcon(List<InventoryItem> var0) {
      for (InventoryItem var2 : var0) {
         try {
            if (var2 != null && var2.getFullType() != null) {
               return var2.getFullType();
            }
         } catch (Throwable var4) {
         }
      }

      return "Base.WaterBottle";
   }

   private static int safeRecipeTime(CraftRecipe var0, IsoNPC var1) {
      try {
         return var0 != null ? Math.max(0, var0.getTime(var1)) : 0;
      } catch (Throwable var3) {
         return 0;
      }
   }

   private static String[] array(List<String> var0) {
      return var0 != null ? var0.toArray(new String[0]) : new String[0];
   }

   private static String lower(String var0) {
      return var0 != null ? var0.trim().toLowerCase(Locale.ROOT) : "";
   }

   private static String goalText(GoalDefinition var0, String var1, String var2) {
      return NPCTranslation.text("IGUI_NPCFW_CookingGoal_" + var0.id + "_" + var1, var2);
   }

   private static String clean(String var0, String var1) {
      return var0 != null && !var0.trim().isEmpty() ? var0.trim() : var1;
   }

   static final class Allocation {
      final IdentityHashMap<InventoryItem, Float> itemAmounts = new IdentityHashMap<>();
      final IdentityHashMap<InventoryItem, Float> waterAmounts = new IdentityHashMap<>();
      final IdentityHashMap<InventoryItem, Float> fluidAmounts = new IdentityHashMap<>();
      float waterSourceAmount;
      float outputWeight;

      RecipePlanner.Allocation copy() {
         RecipePlanner.Allocation var1 = new RecipePlanner.Allocation();
         var1.itemAmounts.putAll(this.itemAmounts);
         var1.waterAmounts.putAll(this.waterAmounts);
         var1.fluidAmounts.putAll(this.fluidAmounts);
         var1.waterSourceAmount = this.waterSourceAmount;
         var1.outputWeight = this.outputWeight;
         return var1;
      }

      void replaceWith(RecipePlanner.Allocation var1) {
         this.itemAmounts.clear();
         this.waterAmounts.clear();
         this.fluidAmounts.clear();
         if (var1 != null) {
            this.itemAmounts.putAll(var1.itemAmounts);
            this.waterAmounts.putAll(var1.waterAmounts);
            this.fluidAmounts.putAll(var1.fluidAmounts);
            this.waterSourceAmount = var1.waterSourceAmount;
            this.outputWeight = var1.outputWeight;
         } else {
            this.waterSourceAmount = 0.0F;
            this.outputWeight = 0.0F;
         }
      }
   }

   private static final class AllocationResult {
      boolean available = true;
      int missingCount;
      String blockedReason = "";
      final ArrayList<RecipeRequirement> requirements = new ArrayList<>();
      final ArrayList<RecipePlan.PlannedItem> plannedItems = new ArrayList<>();
      final ArrayList<RecipePlan.PlannedStage> stages = new ArrayList<>();

      void fail(String var1, boolean var2) {
         this.available = false;
         if (var2) {
            this.missingCount++;
         }

         if (this.blockedReason.isEmpty()) {
            this.blockedReason = var1;
         }
      }
   }

   private static final class PipelineBuild {
      final ArrayList<RecipeStage> stages = new ArrayList<>();
      boolean requiresStation;
      boolean evolvedAdded;
      String error;
   }

   private static final class StageAllocation {
      boolean available = true;
      int missingCount;
      String blockedReason = "";
      final ArrayList<RecipeRequirement> requirements = new ArrayList<>();
      final ArrayList<RecipePlan.PlannedItem> items = new ArrayList<>();
      final ArrayList<WaterRequirementResolver.LiveRequirement> water = new ArrayList<>();
      InventoryItem focus;
   }
}
