package npcfw.conversation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import npcfw.core.IsoNPC;
import npcfw.core.NPCRecipeKnowledge;
import npcfw.core.NPCTranslation;
import zombie.entity.components.crafting.ItemApplyMode;
import zombie.entity.components.crafting.recipe.CraftRecipeData;
import zombie.entity.components.crafting.recipe.HandcraftLogic;
import zombie.entity.components.crafting.recipe.OutputMapper;
import zombie.entity.components.resources.ResourceType;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.CraftRecipeTag;
import zombie.scripting.objects.Item;

final class NPCDirectCrafting {
   private static ScriptManager cachedManager;
   private static int cachedRecipeCount = -1;
   private static NPCDirectCrafting.Catalog cachedCatalog = new NPCDirectCrafting.Catalog(Collections.emptyList());

   private NPCDirectCrafting() {
   }

   static List<NPCDirectCrafting.Option> matching(String var0) {
      return current().matching(var0);
   }

   static NPCDirectCrafting.Option byId(String var0) {
      return current().byId(var0);
   }

   static synchronized void reset() {
      cachedManager = null;
      cachedRecipeCount = -1;
      cachedCatalog = new NPCDirectCrafting.Catalog(Collections.emptyList());
   }

   private static NPCDirectCrafting.Catalog current() {
      ScriptManager var0 = ScriptManager.instance;
      return catalog(var0, var0 == null ? null : var0.getAllCraftRecipes());
   }

   static synchronized NPCDirectCrafting.Catalog catalog(ScriptManager var0, List<CraftRecipe> var1) {
      int var2 = var1 == null ? 0 : var1.size();
      if (var0 != cachedManager || var2 != cachedRecipeCount) {
         cachedCatalog = new NPCDirectCrafting.Catalog(var1);
         cachedManager = var0;
         cachedRecipeCount = var2;
      }

      return cachedCatalog;
   }

   static List<InventoryItem> inputs(IsoNPC var0, NPCDirectCrafting.Option var1, ArrayList<ItemContainer> var2) {
      if (var1 == null) {
         throw new NPCDirectCrafting.Blocked(tr("RecipeGone", "Recipe is no longer available."));
      } else if (!var1.unsupportedReason.isEmpty()) {
         throw new NPCDirectCrafting.Blocked(var1.unsupportedReason);
      } else if (var0 != null && var0.getInventory() != null) {
         CraftRecipe var3 = var1.recipe;

         try {
            ArrayList var20;
            try (NPCRecipeKnowledge.Grant var4 = NPCRecipeKnowledge.grant(var0, var3)) {
               if (!var3.characterHasRequiredSkills(var0)) {
                  throw new NPCDirectCrafting.Blocked(tr("MissingSkills", "Missing required crafting skills."));
               }

               if (!var3.hasPlayerLearned(var0)) {
                  throw new NPCDirectCrafting.Blocked(tr("MissingKnowledge", "Required recipe knowledge is unavailable."));
               }

               ArrayList var5 = new ArrayList();
               Set var6 = Collections.newSetFromMap(new IdentityHashMap());
               var5.add(var0.getInventory());
               var6.add(var0.getInventory());
               if (var2 != null) {
                  for (ItemContainer var8 : var2) {
                     if (var8 != null && var6.add(var8)) {
                        var5.add(var8);
                     }
                  }
               }

               HandcraftLogic var18 = new HandcraftLogic(var0, null, null);
               var18.setIsoObject(var18.findCraftSurface(var0, 2));
               if (var3.isAnySurfaceCraft() && !var18.isCharacterInRangeOfWorkbench()) {
                  throw new NPCDirectCrafting.Blocked(tr("MissingSurface", "A reachable crafting surface is needed nearby."));
               }

               var18.setContainers(var5);
               var18.setRecipe(var3);
               var18.autoPopulateInputs();
               CraftRecipeData var19 = var18.getRecipeData();
               if (var19 == null || !var19.areAllInputItemsSatisfied()) {
                  throw new NPCDirectCrafting.Blocked(tr("MissingInputs", "Missing required ingredients or tools in the selected containers."));
               }

               if (!var19.luaCallOnTest()) {
                  throw new NPCDirectCrafting.Blocked(tr("Conditions", "Recipe conditions are not satisfied."));
               }

               if (!var18.canPerformCurrentRecipe()) {
                  throw new NPCDirectCrafting.Blocked(tr("CannotPerform", "Recipe cannot be crafted with the current inputs."));
               }

               ArrayList<InventoryItem> var9 = var19.getAllInputItems();
               ArrayList var10 = new ArrayList();
               Set var11 = Collections.newSetFromMap(new IdentityHashMap());

               for (InventoryItem var13 : var9) {
                  if (var13 != null && var11.add(var13)) {
                     if (var13.getContainer() == null || !var18.getAllItems().contains(var13)) {
                        throw new NPCDirectCrafting.Blocked(tr("InputGone", "A selected crafting ingredient is no longer available."));
                     }

                     var10.add(var13);
                  }
               }

               var20 = var10;
            }

            return var20;
         } catch (NPCDirectCrafting.Blocked var16) {
            throw var16;
         } catch (RuntimeException var17) {
            throw new NPCDirectCrafting.Blocked(tr("CheckFailed", "Unable to verify this recipe's crafting requirements."), var17);
         }
      } else {
         throw new NPCDirectCrafting.Blocked(tr("InventoryUnavailable", "NPC inventory is unavailable."));
      }
   }

   static int producedUnits(NPCDirectCrafting.Option var0, List<InventoryItem> var1) {
      if (var0 != null && var0.unsupportedReason.isEmpty() && var1 != null) {
         Set var2 = Collections.newSetFromMap(new IdentityHashMap());
         int var3 = 0;

         for (InventoryItem var5 : var1) {
            if (var5 != null && var0.outputType.equals(var5.getFullType()) && var2.add(var5)) {
               var3++;
            }
         }

         return var3;
      } else {
         return 0;
      }
   }

   static int requiredBatches(int var0, int var1) {
      return var0 > 0 && var1 > 0 && var0 % var1 == 0 ? var0 / var1 : -1;
   }

   private static String recipeRestriction(CraftRecipe var0) {
      if (!var0.getObsolete() && var0.isEnabled() && (var0.getModule() == null || !var0.getModule().disabled)) {
         if (var0.isBuildableRecipe()) {
            return tr("BuildUnsupported", "Build recipes require construction and are not supported by direct crafting.");
         } else if (var0.requiresSpecificWorkstation()) {
            return tr("WorkstationUnsupported", "Recipe requires a specific workstation; direct crafting is unavailable.");
         } else if (!var0.isInHandCraftCraft() && !var0.isAnySurfaceCraft()) {
            return tr("NotHandcraft", "Recipe is not available for handcrafting.");
         } else if (var0.hasTag(CraftRecipeTag.REMOVE_RESULT_ITEMS)) {
            return tr("NoOutput", "Recipe has no fixed physical item output.");
         } else {
            return var0.hasOnTickOutputs() ? tr("ContinuousOutput", "Recipes with continuous output are not supported.") : "";
         }
      } else {
         return tr("Disabled", "Recipe is disabled.");
      }
   }

   private static String outputRestriction(OutputScript var0) {
      if (var0 == null || var0.getResourceType() != ResourceType.Item) {
         return tr("FluidOutput", "Fluid or energy outputs are not supported.");
      } else if (var0.isVariableAmount()) {
         return tr("VariableOutput", "Variable recipe output quantities are not supported.");
      } else if (var0.getChance() != 1.0F) {
         return tr("RandomOutput", "Random recipe outputs are not supported.");
      } else if (!var0.isApplyOnTick() && !var0.hasCreateToItem() && !var0.isReplaceInput() && var0.getItemApplyMode() == ItemApplyMode.Normal) {
         double var1 = var0.getAmount();
         if (Double.isFinite(var1) && !(var1 <= 0.0) && !(var1 > 2.147483647E9) && var1 == Math.floor(var1)) {
            OutputMapper var3 = var0.getOutputMapper();
            if (var3 == null || var0.getPossibleResultItems().isEmpty()) {
               return tr("OutputUnavailable", "Recipe output item is unavailable.");
            } else if (var3.getEntrees().isEmpty() && var0.getPossibleResultItems().size() == 1) {
               Item var4 = var0.getPossibleResultItems().get(0);
               return var4 != null && !var4.getObsolete() ? "" : tr("OutputUnavailable", "Recipe output item is unavailable.");
            } else {
               return tr("MappedOutput", "Conditional or mapped recipe outputs are not supported.");
            }
         } else {
            return tr("InvalidYield", "Recipe must produce a positive fixed whole item count.");
         }
      } else {
         return tr("ComplexOutput", "Complex recipe outputs are not supported.");
      }
   }

   private static String safe(String var0) {
      return var0 == null ? "" : var0.trim();
   }

   private static String tr(String var0, String var1) {
      return NPCTranslation.text("IGUI_NPCFW_Order_Craft" + var0, var1);
   }

   private static String normalize(String var0) {
      return safe(var0).replaceAll("([\\p{Ll}\\p{N}])(\\p{Lu})", "$1 $2").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
   }

   private static boolean containsWords(String var0, String var1) {
      if (!var0.isEmpty() && !var1.isEmpty()) {
         LinkedHashSet var2 = new LinkedHashSet();

         for (String var6 : var0.split(" ")) {
            var2.add(singular(var6));
         }

         for (String var10 : var1.split(" ")) {
            if (!var2.contains(singular(var10))) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static String singular(String var0) {
      return var0.length() > 3 && var0.endsWith("s") && !var0.endsWith("ss") ? var0.substring(0, var0.length() - 1) : var0;
   }

   static final class Blocked extends IllegalArgumentException {
      Blocked(String var1) {
         super(var1);
      }

      Blocked(String var1, Throwable var2) {
         super(var1, var2);
      }
   }

   static final class Catalog {
      private final List<NPCDirectCrafting.Option> options;

      Catalog(List<CraftRecipe> var1) {
         ArrayList<Option> var2 = new ArrayList();
         if (var1 != null) {
            for (CraftRecipe var4 : var1) {
               if (var4 != null) {
                  var2.add(new NPCDirectCrafting.Option(var4));
               }
            }
         }

         var2.sort(Comparator.comparing(var0 -> var0.id));
         this.options = Collections.unmodifiableList(var2);
      }

      List<NPCDirectCrafting.Option> matching(String var1) {
         String var2 = NPCDirectCrafting.safe(var1);
         String var3 = NPCDirectCrafting.normalize(var2);
         if (var3.isEmpty()) {
            return Collections.emptyList();
         } else {
            int var4 = 0;
            ArrayList var5 = new ArrayList();

            for (NPCDirectCrafting.Option var7 : this.options) {
               int var8 = var7.score(var2, var3);
               if (var8 != 0 && var8 >= var4) {
                  if (var8 > var4) {
                     var5.clear();
                     var4 = var8;
                  }

                  var5.add(var7);
               }
            }

            return Collections.unmodifiableList(var5);
         }
      }

      NPCDirectCrafting.Option byId(String var1) {
         String var2 = NPCDirectCrafting.safe(var1);
         if (var2.isEmpty()) {
            return null;
         } else {
            NPCDirectCrafting.Option var3 = null;
            boolean var4 = false;

            for (NPCDirectCrafting.Option var6 : this.options) {
               if (var6.id.equalsIgnoreCase(var2)) {
                  return var6;
               }

               if (var6.recipeName.equalsIgnoreCase(var2)) {
                  var4 |= var3 != null;
                  var3 = var6;
               }
            }

            return var4 ? null : var3;
         }
      }
   }

   static final class Option {
      final CraftRecipe recipe;
      final String id;
      final String name;
      final String outputType;
      final int outputCount;
      final String unsupportedReason;
      private final String recipeName;
      private final Set<String> outputNames;
      private final Set<String> outputTypes;

      Option(CraftRecipe var1) {
         this.recipe = var1;
         this.id = var1.getScriptObjectFullType();
         this.recipeName = NPCDirectCrafting.safe(var1.getName());
         this.name = NPCDirectCrafting.safe(var1.getTranslationName()).isEmpty() ? this.recipeName : var1.getTranslationName();
         this.outputNames = new LinkedHashSet<>();
         this.outputTypes = new LinkedHashSet<>();
         ArrayList<OutputScript> var2 = var1.getOutputs();
         if (var2 != null) {
            for (OutputScript var4 : var2) {
               if (var4 != null && !var4.isAutomationOnly() && var4.getResourceType() == ResourceType.Item && var4.getOutputMapper() != null) {
                  for (Item var6 : var4.getPossibleResultItems()) {
                     if (var6 != null) {
                        this.outputTypes.add(var6.getFullName());
                        this.outputNames.add(NPCDirectCrafting.normalize(var6.getName()));
                        this.outputNames.add(NPCDirectCrafting.normalize(var6.getDisplayName()));
                     }
                  }
               }
            }
         }

         this.outputNames.remove("");
         this.outputType = this.outputTypes.size() == 1 ? this.outputTypes.iterator().next() : "";
         String var8 = NPCDirectCrafting.recipeRestriction(var1);
         long var9 = 0L;
         if (var8.isEmpty() && var2 != null) {
            for (OutputScript var7 : var2) {
               if (var7 == null || !var7.isAutomationOnly()) {
                  var8 = NPCDirectCrafting.outputRestriction(var7);
                  if (!var8.isEmpty()) {
                     break;
                  }

                  var9 += var7.getIntAmount();
                  if (var9 > 2147483647L) {
                     var8 = NPCDirectCrafting.tr("OutputTooLarge", "Recipe output count is too large.");
                     break;
                  }
               }
            }
         }

         if (var8.isEmpty() && (var9 <= 0L || this.outputType.isEmpty())) {
            var8 = this.outputTypes.size() > 1
               ? NPCDirectCrafting.tr("MixedOutput", "Recipes with multiple output item types are not supported.")
               : NPCDirectCrafting.tr("NoOutput", "Recipe has no fixed physical item output.");
         }

         this.unsupportedReason = var8;
         this.outputCount = var8.isEmpty() ? (int)var9 : 0;
      }

      private int score(String var1, String var2) {
         if (this.id.equalsIgnoreCase(var1)) {
            return 600;
         } else if (!this.recipeName.equalsIgnoreCase(var1) && !this.name.equalsIgnoreCase(var1)) {
            if (!NPCDirectCrafting.normalize(this.recipeName).equals(var2) && !NPCDirectCrafting.normalize(this.name).equals(var2)) {
               for (String var4 : this.outputTypes) {
                  if (var4.equalsIgnoreCase(var1)) {
                     return 400;
                  }
               }

               if (this.outputNames.contains(var2)) {
                  return 380;
               } else {
                  for (String var6 : this.outputNames) {
                     if (NPCDirectCrafting.containsWords(var6, var2)) {
                        return 200;
                     }
                  }

                  return !NPCDirectCrafting.containsWords(NPCDirectCrafting.normalize(this.name), var2)
                        && !NPCDirectCrafting.containsWords(NPCDirectCrafting.normalize(this.recipeName), var2)
                     ? 0
                     : 100;
               }
            } else {
               return 480;
            }
         } else {
            return 500;
         }
      }
   }
}
