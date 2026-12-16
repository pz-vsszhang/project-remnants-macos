package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import npcfw.core.IsoNPC;
import npcfw.core.NPCRecipeKnowledge;
import npcfw.tasks.NPCMoveTargets;
import zombie.entity.components.crafting.recipe.HandcraftLogic;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.InventoryContainer;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.Item;

final class FarmerCureCrafting {
   private static final int MAX_CONTAINER_DEPTH = 6;
   private static final Map<String, List<String>> PREFERRED_RECIPES = preferredRecipes();
   private static final Map<String, List<CraftRecipe>> RECIPE_CACHE = new HashMap<>();
   private static int cachedRecipeCount = -1;

   private FarmerCureCrafting() {
   }

   static synchronized void reset() {
      RECIPE_CACHE.clear();
      cachedRecipeCount = -1;
   }

   static FarmerCureCrafting.Plan findPlan(IsoNPC var0, FactionBase var1, String var2) {
      if (var0 != null && var0.getInventory() != null && var1 != null && var2 != null && ScriptManager.instance != null) {
         FarmerCureCrafting.CandidateContainers var3 = candidateContainers(var0, var1);
         if (var3.containers.isEmpty()) {
            return null;
         } else {
            FarmerCureCrafting.Plan var4 = null;

            for (CraftRecipe var6 : recipesForOutput(var2)) {
               FarmerCureCrafting.Plan var7 = planRecipe(var0, var2, var6, var3);
               if (var7 != null && (var4 == null || var7.score < var4.score)) {
                  var4 = var7;
               }
            }

            return var4;
         }
      } else {
         return null;
      }
   }

   private static FarmerCureCrafting.Plan planRecipe(IsoNPC var0, String var1, CraftRecipe var2, FarmerCureCrafting.CandidateContainers var3) {
      if (var2 != null && !var2.requiresSpecificWorkstation() && var2.isInHandCraftCraft() && var2.characterHasRequiredSkills(var0)) {
         try {
            Object var6;
            try (NPCRecipeKnowledge.Grant var4 = NPCRecipeKnowledge.grant(var0, var2)) {
               HandcraftLogic var5 = new HandcraftLogic(var0, null, null);
               var5.setIsoObject(var5.findCraftSurface(var0, 2));
               var5.setContainers(var3.containers);
               var5.setRecipe(var2);
               var5.autoPopulateInputs();
               if (var5.getRecipeData() != null && var5.getRecipeData().areAllInputItemsSatisfied() && var5.getRecipeData().luaCallOnTest()) {
                  IdentityHashMap var21 = new IdentityHashMap();
                  ArrayList var7 = new ArrayList();
                  HashSet var8 = new HashSet();
                  double var9 = 0.0;
                  float var11 = var0.getInventory().getCapacityWeight();

                  for (InventoryItem var13 : var5.getRecipeData().getAllInputItems()) {
                     if (var13 != null && var21.put(var13, Boolean.TRUE) == null) {
                        ItemContainer var14 = var13.getContainer();
                        boolean var15 = isInCharacterInventory(var0, var14);
                        FactionBase.StorageAssignment var16 = var15 ? null : var3.storageByContainer.get(var14);
                        if (!var15 && var16 == null) {
                           return null;
                        }

                        if (!var15 && !var0.getInventory().hasRoomFor(var0, var13)) {
                           return null;
                        }

                        if (!var15) {
                           var11 += var13.getUnequippedWeight();
                        }

                        var7.add(new FarmerCureCrafting.Input(var13, var14, var16, !var15));
                        if (var16 != null) {
                           String var17 = SafehouseStorageAccess.storageKey(var16);
                           if (var8.add(var17)) {
                              var9 += NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var16.x + 0.5F, var16.y + 0.5F);
                           }
                        }
                     }
                  }

                  if (var7.isEmpty()) {
                     return null;
                  }

                  if (var11 > var0.getInventory().getEffectiveCapacity(var0) + 0.001F) {
                     return null;
                  }

                  var9 += var7.size() * 10.0;
                  return new FarmerCureCrafting.Plan(var2, var1, var7, var9);
               }

               var6 = null;
            }

            return (FarmerCureCrafting.Plan)var6;
         } catch (Throwable var20) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static FarmerCureCrafting.CandidateContainers candidateContainers(IsoNPC var0, FactionBase var1) {
      FarmerCureCrafting.CandidateContainers var2 = new FarmerCureCrafting.CandidateContainers();
      IdentityHashMap var3 = new IdentityHashMap();
      addContainerTree(var0.getInventory(), null, var2, var3, 0);
      if (var1.storageAssignments == null) {
         return var2;
      } else {
         for (FactionBase.StorageAssignment var5 : var1.storageAssignments) {
            if (var5 != null) {
               ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var5);
               if (var6 != null) {
                  addContainerTree(var6, var5, var2, var3, 0);
               }
            }
         }

         return var2;
      }
   }

   private static void addContainerTree(
      ItemContainer var0,
      FactionBase.StorageAssignment var1,
      FarmerCureCrafting.CandidateContainers var2,
      IdentityHashMap<ItemContainer, Boolean> var3,
      int var4
   ) {
      if (var0 != null && var4 <= 6 && var3.put(var0, Boolean.TRUE) == null) {
         if (var4 == 0) {
            var2.containers.add(var0);
         }

         if (var1 != null) {
            var2.storageByContainer.put(var0, var1);
         }

         if (var0.getItems() != null) {
            for (InventoryItem var6 : new ArrayList<>(var0.getItems())) {
               if (var6 instanceof InventoryContainer) {
                  addContainerTree(((InventoryContainer)var6).getInventory(), var1, var2, var3, var4 + 1);
               }
            }
         }
      }
   }

   private static synchronized List<CraftRecipe> recipesForOutput(String var0) {
      ArrayList<CraftRecipe> var1;
      try {
         var1 = ScriptManager.instance.getAllCraftRecipes();
      } catch (Throwable var8) {
         return Collections.emptyList();
      }

      int var2 = var1 != null ? var1.size() : 0;
      if (var2 != cachedRecipeCount) {
         RECIPE_CACHE.clear();
         cachedRecipeCount = var2;
      }

      String var3 = normalizeType(var0);
      List var4 = RECIPE_CACHE.get(var3);
      if (var4 != null) {
         return var4;
      } else {
         ArrayList var5 = new ArrayList();

         try {
            for (CraftRecipe var7 : var1) {
               if (var7 != null && produces(var7, var0)) {
                  var5.add(var7);
               }
            }
         } catch (Throwable var9) {
         }

         Collections.sort(var5, Comparator.<CraftRecipe>comparingInt(var1x -> recipePreference(var0, var1x)).thenComparing(var0x -> safe(var0x.getName())));
         List var10 = Collections.unmodifiableList(var5);
         RECIPE_CACHE.put(var3, var10);
         return var10;
      }
   }

   private static boolean produces(CraftRecipe var0, String var1) {
      if (var0 != null && var1 != null && var0.getOutputs() != null) {
         try {
            for (OutputScript var3 : var0.getOutputs()) {
               if (var3 != null && var3.getPossibleResultItems() != null) {
                  for (Item var5 : var3.getPossibleResultItems()) {
                     if (var5 != null && sameType(var5.getFullName(), var1)) {
                        return true;
                     }
                  }
               }
            }
         } catch (Throwable var6) {
         }

         return false;
      } else {
         return false;
      }
   }

   private static int recipePreference(String var0, CraftRecipe var1) {
      List var2 = PREFERRED_RECIPES.get(normalizeType(var0));
      String var3 = var1 != null ? safe(var1.getName()) : "";
      if (var2 != null) {
         for (int var4 = 0; var4 < var2.size(); var4++) {
            if (((String)var2.get(var4)).equalsIgnoreCase(var3)) {
               return var4;
            }
         }
      }

      return 100;
   }

   private static Map<String, List<String>> preferredRecipes() {
      HashMap var0 = new HashMap();
      var0.put(normalizeType("Base.GardeningSprayMilk"), Collections.singletonList("MakeMildewCure"));
      var0.put(normalizeType("Base.GardeningSprayAphids"), Collections.singletonList("MakeAphidsCure"));
      ArrayList var1 = new ArrayList();
      var1.add("MakeFliesCureFromCigarettes");
      var1.add("MakeFliesCureFromLooseTobacco");
      var1.add("MakeFliesCureFromChewingTobacco");
      var0.put(normalizeType("Base.GardeningSprayCigarettes"), var1);
      return var0;
   }

   private static boolean isInCharacterInventory(IsoNPC var0, ItemContainer var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else if (var1 == var0.getInventory()) {
         return true;
      } else {
         try {
            return var1.isInCharacterInventory(var0);
         } catch (Throwable var3) {
            return false;
         }
      }
   }

   private static boolean sameType(String var0, String var1) {
      return normalizeType(var0).equals(normalizeType(var1));
   }

   private static String normalizeType(String var0) {
      return safe(var0).toLowerCase(Locale.ROOT);
   }

   private static String safe(String var0) {
      return var0 != null ? var0 : "";
   }

   private static final class CandidateContainers {
      final ArrayList<ItemContainer> containers = new ArrayList<>();
      final IdentityHashMap<ItemContainer, FactionBase.StorageAssignment> storageByContainer = new IdentityHashMap<>();
   }

   static final class Input {
      final InventoryItem item;
      final ItemContainer source;
      final FactionBase.StorageAssignment storage;
      final boolean borrowed;

      Input(InventoryItem var1, ItemContainer var2, FactionBase.StorageAssignment var3, boolean var4) {
         this.item = var1;
         this.source = var2;
         this.storage = var3;
         this.borrowed = var4;
      }
   }

   static final class Plan {
      final CraftRecipe recipe;
      final String outputFullType;
      final ArrayList<FarmerCureCrafting.Input> inputs;
      final double score;

      Plan(CraftRecipe var1, String var2, ArrayList<FarmerCureCrafting.Input> var3, double var4) {
         this.recipe = var1;
         this.outputFullType = var2;
         this.inputs = var3;
         this.score = var4;
      }
   }
}
