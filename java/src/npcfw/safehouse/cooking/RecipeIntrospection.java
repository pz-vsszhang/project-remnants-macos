package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import npcfw.core.NPCRecipeKnowledge;
import npcfw.core.NPCTranslation;
import zombie.characters.IsoGameCharacter;
import zombie.entity.components.crafting.recipe.CraftRecipeManager;
import zombie.entity.components.fluids.Fluid;
import zombie.entity.components.resources.ResourceType;
import zombie.inventory.InventoryItem;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.InputScript;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.Item;
import zombie.scripting.objects.ItemType;

final class RecipeIntrospection {
   private RecipeIntrospection() {
   }

   static boolean isFluidInput(InputScript var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.getResourceType() == ResourceType.Fluid;
         } catch (Throwable var2) {
            return lower(var0.getOriginalLine()).startsWith("-fluid");
         }
      }
   }

   static boolean isWaterFluidInput(InputScript var0) {
      if (!isFluidInput(var0)) {
         return false;
      } else {
         try {
            if (var0.containsFluid(Fluid.Water) || var0.containsFluid(Fluid.TaintedWater) || var0.containsFluid(Fluid.CarbonatedWater)) {
               return true;
            }
         } catch (Throwable var2) {
         }

         return compact(var0.getOriginalLine()).contains("water");
      }
   }

   static InputScript waterConsumeInput(InputScript var0) {
      if (var0 != null && var0.hasConsumeFromItem()) {
         InputScript var1;
         try {
            var1 = var0.getConsumeFromItemScript();
         } catch (Throwable var3) {
            return null;
         }

         return isWaterFluidInput(var1) ? var1 : null;
      } else {
         return null;
      }
   }

   static InputScript waterInputFor(List<InputScript> var0, int var1) {
      if (var0 != null && var1 >= 0 && var1 < var0.size()) {
         InputScript var2 = (InputScript)var0.get(var1);
         InputScript var3 = waterConsumeInput(var2);
         if (var3 != null) {
            return var3;
         } else {
            return isWaterFluidInput(var2) ? var2 : null;
         }
      } else {
         return null;
      }
   }

   static InputScript waterCarrierInputFor(List<InputScript> var0, int var1) {
      if (var0 != null && var1 >= 0 && var1 < var0.size()) {
         InputScript var2 = (InputScript)var0.get(var1);
         if (waterConsumeInput(var2) != null) {
            return var2;
         } else if (!isWaterFluidInput(var2)) {
            return null;
         } else {
            for (int var3 = var1 - 1; var3 >= 0; var3--) {
               InputScript var4 = (InputScript)var0.get(var3);
               if (var4 != null && !var4.isAutomationOnly()) {
                  return isFluidCarrierPlaceholder(var4) ? var4 : null;
               }
            }

            return null;
         }
      } else {
         return null;
      }
   }

   static boolean inputAcceptsAnyItem(InputScript var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.isAcceptsAnyItem();
         } catch (Throwable var2) {
            return safe(var0.getOriginalLine()).contains("[*]");
         }
      }
   }

   static boolean isFluidCarrierPlaceholder(InputScript var0) {
      return var0 != null && inputAcceptsAnyItem(var0) && !isFluidInput(var0) && !var0.hasConsumeFromItem();
   }

   static boolean itemMatchesInput(InputScript var0, InventoryItem var1, IsoGameCharacter var2) {
      if (var0 != null && var1 != null) {
         try {
            if (CraftRecipeManager.isItemValidForInputScript(var0, var1, var2)) {
               return true;
            }
         } catch (Throwable var12) {
         }

         try {
            if (var0.canUseItem(var1, var2)) {
               return true;
            }
         } catch (Throwable var11) {
         }

         if (isFluidCarrierPlaceholder(var0)) {
            return var1.getFluidContainer() != null;
         } else {
            List<Item> var3 = var0.getPossibleInputItems();
            if (var3 == null) {
               return false;
            } else {
               String var4 = lower(var1.getFullType());
               String var5 = lower(var1.getType());

               for (Item var7 : var3) {
                  if (var7 != null) {
                     String var8 = lower(itemFullType(var7));
                     String var9 = lower(var7.getName());
                     if (var8.equals(var4) || var9.equals(var5)) {
                        return true;
                     }

                     int var10 = var8.lastIndexOf(46);
                     if (var10 >= 0 && var8.substring(var10 + 1).equals(var5)) {
                        return true;
                     }
                  }
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   static boolean inputMatchesTypes(InputScript var0, List<String> var1) {
      if (var0 != null && var1 != null && !var1.isEmpty()) {
         String var2 = compact(var0.getOriginalLine());

         for (String var4 : var1) {
            if (var2.contains(compact(var4))) {
               return true;
            }
         }

         List<Item> var12 = var0.getPossibleInputItems();
         if (var12 == null) {
            return false;
         } else {
            for (Item var5 : var12) {
               if (var5 != null) {
                  String var6 = normalizeType(itemFullType(var5));
                  String var7 = normalizeType(var5.getName());

                  for (String var9 : var1) {
                     String var10 = normalizeType(var9);
                     if (var10.equals(var6) || var10.equals(var7)) {
                        return true;
                     }

                     int var11 = lower(var9).lastIndexOf(46);
                     if (var11 >= 0 && normalizeType(var9.substring(var11 + 1)).equals(var7)) {
                        return true;
                     }
                  }
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   static boolean isReusable(InputScript var0) {
      return var0 != null
         && (
            var0.isTool()
               || var0.isToolLeft()
               || var0.isToolRight()
               || var0.isKeep()
               || var0.mayDegrade()
               || var0.mayDegradeLight()
               || var0.mayDegradeVeryLight()
               || var0.mayDegradeHeavy()
         );
   }

   static boolean isTool(InputScript var0) {
      if (var0 == null || isFluidInput(var0)) {
         return false;
      } else if (var0.hasConsumeFromItem() && inputAcceptsAnyItem(var0)) {
         return false;
      } else if (isReusable(var0)) {
         return true;
      } else {
         boolean var1 = false;
         List<Item> var2 = var0.getPossibleInputItems();
         if (var2 != null) {
            for (Item var4 : var2) {
               if (var4 != null) {
                  if (var4.getItemType() == ItemType.FOOD) {
                     var1 = true;
                  }

                  try {
                     if (var4.isToolLoot() || var4.isCookwareLoot()) {
                        return true;
                     }
                  } catch (Throwable var6) {
                  }

                  if (looksLikeCookingTool(itemText(var4))) {
                     return true;
                  }
               }
            }
         }

         return !var1 && looksLikeCookingTool(lower(var0.getOriginalLine()));
      }
   }

   static float inputAmount(InputScript var0, InventoryItem var1) {
      if (var0 == null) {
         return 0.0F;
      } else {
         try {
            if (var1 != null && var0.getResourceType() == ResourceType.Item) {
               float var2 = var0.getAmount(var1.getFullType());
               if (var2 > 0.0F) {
                  return var2;
               }
            }
         } catch (Throwable var4) {
         }

         try {
            return Math.max(0.01F, var0.getAmount());
         } catch (Throwable var3) {
            return 1.0F;
         }
      }
   }

   static float availableUses(InputScript var0, InventoryItem var1) {
      if (var1 == null) {
         return 0.0F;
      } else {
         try {
            if (var0 != null && (var0.isItemCount() || var0.isDestroy())) {
               return 1.0F;
            }
         } catch (Throwable var4) {
         }

         try {
            return Math.max(1.0F, (float)var1.getCurrentUses());
         } catch (Throwable var3) {
            return 1.0F;
         }
      }
   }

   static String inputLabel(InputScript var0) {
      if (var0 == null) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_RequiredInput", "Required Input");
      } else if (!isWaterFluidInput(var0) && !isWaterFluidInput(waterConsumeInput(var0))) {
         String var1 = safe(var0.getOriginalLine());
         ArrayList var2 = bracketValues(var1, "tags[");
         if (!var2.isEmpty()) {
            return friendlyTag((String)var2.get(0));
         } else {
            ArrayList var3 = bracketValues(var1, "[");
            if (!var3.isEmpty()) {
               return friendlyType((String)var3.get(0));
            } else {
               List<Item> var4 = var0.getPossibleInputItems();
               if (var4 != null) {
                  for (Item var6 : var4) {
                     if (var6 != null) {
                        return itemDisplayName(var6);
                     }
                  }
               }

               return NPCTranslation.text("IGUI_NPCFW_Cooking_RequiredInput", "Required Input");
            }
         }
      } else {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_WaterSource", "Water Source");
      }
   }

   static String inputFullType(InputScript var0) {
      if (var0 != null && var0.getPossibleInputItems() != null) {
         for (Item var2 : var0.getPossibleInputItems()) {
            String var3 = itemFullType(var2);
            if (!var3.isEmpty()) {
               return var3;
            }
         }

         return "";
      } else {
         return "";
      }
   }

   static String fluidIconFullType(InputScript var0) {
      return var0 != null && isFluidInput(var0) ? fluidIconFullTypeForLine(var0.getOriginalLine()) : "";
   }

   static String fluidIconFullTypeForLine(String var0) {
      String var1 = compact(var0);
      if (var1.contains("cowmilk") || var1.contains("sheepmilk") || var1.contains("animalmilk")) {
         return "Base.Milk";
      } else {
         return var1.contains("water") ? "Base.WaterDrop" : "";
      }
   }

   static String firstOutputName(CraftRecipe var0) {
      Iterator var1 = outputItems(var0).iterator();
      if (var1.hasNext()) {
         Item var2 = (Item)var1.next();
         return itemDisplayName(var2);
      } else {
         return "";
      }
   }

   static String firstOutputType(CraftRecipe var0) {
      Iterator var1 = outputItems(var0).iterator();
      if (var1.hasNext()) {
         Item var2 = (Item)var1.next();
         return itemFullType(var2);
      } else {
         return "";
      }
   }

   static int firstOutputCount(CraftRecipe var0) {
      if (var0 != null && var0.getOutputs() != null) {
         for (OutputScript var2 : var0.getOutputs()) {
            if (var2 != null) {
               try {
                  return Math.max(1, var2.getIntAmount());
               } catch (Throwable var4) {
                  return 1;
               }
            }
         }

         return 1;
      } else {
         return 1;
      }
   }

   static ArrayList<Item> outputItems(CraftRecipe var0) {
      ArrayList var1 = new ArrayList();
      if (var0 != null && var0.getOutputs() != null) {
         for (OutputScript var3 : var0.getOutputs()) {
            if (var3 != null && var3.getPossibleResultItems() != null) {
               for (Item var5 : var3.getPossibleResultItems()) {
                  if (var5 != null) {
                     var1.add(var5);
                  }
               }
            }
         }

         return var1;
      } else {
         return var1;
      }
   }

   static ArrayList<String> outputTypes(CraftRecipe var0) {
      ArrayList var1 = new ArrayList();

      for (Item var3 : outputItems(var0)) {
         String var4 = itemFullType(var3);
         if (!var4.isEmpty() && !containsIgnoreCase(var1, var4)) {
            var1.add(var4);
         }
      }

      return var1;
   }

   static boolean outputRequiresHeat(CraftRecipe var0) {
      for (Item var2 : outputItems(var0)) {
         try {
            if (var2.isIsCookable()) {
               return true;
            }
         } catch (Throwable var4) {
         }
      }

      return false;
   }

   static boolean isMealProductionRecipe(CraftRecipe var0) {
      return var0 != null && !isUtilityFoodAction(var0) && hasFinishedFoodOutput(var0) && hasProductionSignal(var0);
   }

   static boolean recipeAvailableToNpc(CraftRecipe var0, IsoGameCharacter var1) {
      if (var0 != null && var1 != null && !var0.requiresSpecificWorkstation()) {
         try {
            boolean var3;
            try (NPCRecipeKnowledge.Grant var2 = NPCRecipeKnowledge.grant(var1, var0)) {
               var3 = var0.characterHasRequiredSkills(var1);
            }

            return var3;
         } catch (Throwable var7) {
            return true;
         }
      } else {
         return false;
      }
   }

   static boolean hasRequiredSkills(CraftRecipe var0, IsoGameCharacter var1) {
      if (var0 != null && var1 != null) {
         try {
            boolean var3;
            try (NPCRecipeKnowledge.Grant var2 = NPCRecipeKnowledge.grant(var1, var0)) {
               var3 = var0.characterHasRequiredSkills(var1);
            }

            return var3;
         } catch (Throwable var7) {
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean hasFinishedFoodOutput(CraftRecipe var0) {
      for (Item var2 : outputItems(var0)) {
         try {
            if (var2.getItemType() == ItemType.FOOD && var2.getHungerChange() < -0.001F && !var2.isAlcoholic()) {
               return true;
            }
         } catch (Throwable var4) {
         }
      }

      return false;
   }

   private static boolean isUtilityFoodAction(CraftRecipe var0) {
      String var1 = compact(var0 != null ? var0.getName() : "");
      if (!var1.equals("smashpumpkin")
         && !var1.equals("smashwatermelon")
         && !var1.equals("scoopicecream")
         && !var1.equals("makemeatpatty")
         && !var1.equals("makegravy")
         && !var1.equals("maketortillachips")
         && !var1.equals("makesquidcalamari")
         && !var1.equals("get6cookies")
         && !var1.equals("get6muffins")
         && !var1.equals("get6biscuits")
         && !var1.equals("makehalloweenpumpkin")
         && !var1.equals("emptytray")
         && !var1.equals("openmacandcheese")
         && !var1.equals("slicebread")
         && !var1.equals("slicepizza")
         && !var1.equals("slicecakeorpie")) {
         String var2 = recipeText(var0);
         return containsToken(
            var2,
            "open",
            "unpack",
            "unwrap",
            "package",
            "split",
            "portion",
            "slice",
            "cut",
            "chop",
            "carve",
            "smash",
            "scoop",
            "drain",
            "pour",
            "fill",
            "empty",
            "place",
            "remove",
            "take",
            "serve",
            "butcher",
            "slaughter",
            "skin",
            "fillet",
            "filet",
            "debone",
            "pluck",
            "gut",
            "carcass",
            "corpse",
            "skull"
         );
      } else {
         return true;
      }
   }

   private static boolean hasProductionSignal(CraftRecipe var0) {
      return containsToken(
         recipeText(var0),
         "cook",
         "cooking",
         "bake",
         "baking",
         "boil",
         "fry",
         "grill",
         "roast",
         "make",
         "prepare",
         "mix",
         "knead",
         "stew",
         "soup",
         "sandwich",
         "salad",
         "pizza",
         "bread",
         "dough",
         "batter",
         "pie",
         "cake",
         "cookie",
         "pasta",
         "rice",
         "omelet",
         "omelette",
         "pancake",
         "waffle",
         "muffin",
         "burger",
         "taco",
         "burrito",
         "sushi"
      );
   }

   private static String recipeText(CraftRecipe var0) {
      if (var0 == null) {
         return "";
      } else {
         StringBuilder var1 = new StringBuilder();
         append(var1, normalizeWords(var0.getName()));
         append(var1, normalizeWords(var0.getTranslationName()));
         append(var1, normalizeWords(var0.getCategory()));

         try {
            if (var0.getTags() != null) {
               for (String var3 : var0.getTags()) {
                  append(var1, normalizeWords(var3));
               }
            }
         } catch (Throwable var4) {
         }

         return var1.toString();
      }
   }

   private static boolean containsToken(String var0, String... var1) {
      String var2 = " " + safe(var0) + " ";

      for (String var6 : var1) {
         if (var2.contains(" " + normalizeWords(var6) + " ")) {
            return true;
         }
      }

      return false;
   }

   private static ArrayList<String> bracketValues(String var0, String var1) {
      ArrayList var2 = new ArrayList();
      if (var0 != null && var1 != null) {
         int var3 = var0.indexOf(var1);
         if (var3 < 0) {
            return var2;
         } else {
            var3 += var1.length();
            int var4 = var0.indexOf(93, var3);
            if (var4 <= var3) {
               return var2;
            } else {
               for (String var8 : var0.substring(var3, var4).split(";")) {
                  var8 = safe(var8).trim();
                  if (!var8.isEmpty()) {
                     var2.add(var8);
                  }
               }

               return var2;
            }
         }
      } else {
         return var2;
      }
   }

   private static String friendlyTag(String var0) {
      String var1 = compact(var0).replace("base", "");
      if (var1.equals("sharpknife") || var1.equals("dullknife")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_Knife", "Knife");
      } else if (var1.equals("meatcleaver")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_MeatCleaver", "Meat Cleaver");
      } else if (var1.equals("mixingutensil")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_MixingUtensil", "Mixing Utensil");
      } else if (var1.equals("rollingpin")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_RollingPin", "Rolling Pin");
      } else if (var1.equals("bowl")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_Bowl", "Bowl");
      } else if (var1.equals("egg")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_Egg", "Egg");
      } else if (var1.equals("flour")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_Flour", "Flour");
      } else if (var1.equals("sugar")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_Sugar", "Sugar");
      } else if (var1.equals("bakingfat")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_ButterOil", "Butter / Oil");
      } else if (var1.equals("pasta")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_Pasta", "Pasta");
      } else if (var1.equals("ricerecipe")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_CookedRice", "Cooked Rice");
      } else if (var1.equals("fishmeat")) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_RawFish", "Raw Fish");
      } else {
         return var1.equals("pizzasauce") ? NPCTranslation.text("IGUI_NPCFW_Cooking_PizzaSauce", "Pizza Sauce") : humanize(var0.replace("base:", ""));
      }
   }

   private static String friendlyType(String var0) {
      int var1 = safe(var0).lastIndexOf(46);
      return humanize(var1 >= 0 ? var0.substring(var1 + 1) : var0);
   }

   private static String humanize(String var0) {
      String var1 = safe(var0).replace('_', ' ').replace('-', ' ').replaceAll("([a-z])([A-Z])", "$1 $2").replaceAll("[^A-Za-z0-9]+", " ").trim();
      StringBuilder var2 = new StringBuilder();

      for (String var6 : var1.split(" ")) {
         if (!var6.isEmpty()) {
            if (var2.length() > 0) {
               var2.append(' ');
            }

            var2.append(Character.toUpperCase(var6.charAt(0)));
            if (var6.length() > 1) {
               var2.append(var6.substring(1).toLowerCase(Locale.ROOT));
            }
         }
      }

      return var2.length() > 0 ? var2.toString() : NPCTranslation.text("IGUI_NPCFW_Cooking_RequiredInput", "Required Input");
   }

   private static String itemText(Item var0) {
      return lower(itemFullType(var0))
         + " "
         + lower(var0 != null ? var0.getName() : "")
         + " "
         + lower(var0 != null ? var0.getDisplayName() : "")
         + " "
         + lower(var0 != null ? var0.getDisplayCategory() : "");
   }

   private static boolean looksLikeCookingTool(String var0) {
      String var1 = lower(var0);
      return contains(
         var1,
         "bowl",
         "rollingpin",
         "rolling pin",
         "mixing",
         "fork",
         "spoon",
         "kitchenknife",
         "kitchen knife",
         "meatcleaver",
         "cleaver",
         "tinopener",
         "canopener",
         "can opener",
         "saucepan",
         "cookingpot",
         "cooking pot",
         "fryingpan",
         "frying pan",
         "griddlepan",
         "bakingpan",
         "baking pan",
         "bakingtray",
         "baking tray",
         "roastingpan",
         "roasting pan",
         "kettle",
         "spatula",
         "mug"
      );
   }

   private static boolean contains(String var0, String... var1) {
      for (String var5 : var1) {
         if (var0.contains(var5)) {
            return true;
         }
      }

      return false;
   }

   static String itemFullType(Item var0) {
      try {
         return var0 != null && var0.getFullName() != null ? var0.getFullName().trim() : "";
      } catch (Throwable var2) {
         return "";
      }
   }

   static String itemDisplayName(Item var0) {
      try {
         if (var0 != null && var0.getDisplayName() != null && !var0.getDisplayName().trim().isEmpty()) {
            return var0.getDisplayName().trim();
         }
      } catch (Throwable var2) {
      }

      return var0 != null ? safe(var0.getName()) : "Unknown";
   }

   static boolean typeMatches(String var0, List<String> var1) {
      String var2 = normalizeType(var0);

      for (String var4 : var1) {
         String var5 = normalizeType(var4);
         if (var2.equals(var5)) {
            return true;
         }

         int var6 = var5.lastIndexOf(46);
         if (var6 >= 0 && var2.equals(var5.substring(var6 + 1))) {
            return true;
         }

         var6 = var2.lastIndexOf(46);
         if (var6 >= 0 && var2.substring(var6 + 1).equals(var5)) {
            return true;
         }
      }

      return false;
   }

   private static boolean containsIgnoreCase(List<String> var0, String var1) {
      for (String var3 : var0) {
         if (var3.equalsIgnoreCase(var1)) {
            return true;
         }
      }

      return false;
   }

   private static String normalizeType(String var0) {
      return lower(var0).replaceAll("[^a-z0-9.]+", "");
   }

   private static String normalizeWords(String var0) {
      return safe(var0).replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
   }

   private static String compact(String var0) {
      return lower(var0).replaceAll("[^a-z0-9]+", "");
   }

   private static String lower(String var0) {
      return safe(var0).toLowerCase(Locale.ROOT);
   }

   private static String safe(String var0) {
      return var0 != null ? var0 : "";
   }

   private static void append(StringBuilder var0, String var1) {
      if (var1 != null && !var1.isEmpty()) {
         if (var0.length() > 0) {
            var0.append(' ');
         }

         var0.append(var1);
      }
   }
}
