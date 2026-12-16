package npcfw.safehouse;

import java.util.Locale;
import zombie.entity.components.fluids.FluidCategory;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Food;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.scripting.objects.ItemTag;

public final class SafehouseFoodRole {
   public static final String FOOD = "FOOD";
   public static final String FOOD_GENERAL = "FOOD_GENERAL";
   public static final String FOOD_READY = "FOOD_READY";
   public static final String FOOD_COOKED = "FOOD_COOKED";
   public static final String FOOD_FRESH = "FOOD_FRESH";
   public static final String FOOD_PANTRY = "FOOD_PANTRY";
   public static final String FOOD_DRINKS = "FOOD_DRINKS";
   public static final String FOOD_ALCOHOL = "FOOD_ALCOHOL";
   public static final String TRASH = "TRASH";

   private SafehouseFoodRole() {
   }

   public static String storageRoleFor(InventoryItem var0) {
      if (var0 == null) {
         return null;
      } else {
         Food var1 = var0 instanceof Food ? (Food)var0 : null;
         if (var1 != null && isUnsafeFood(var1)) {
            return "TRASH";
         } else if (isAlcohol(var0)) {
            return "FOOD_ALCOHOL";
         } else if (isDrink(var0)) {
            return "FOOD_DRINKS";
         } else if (var1 == null) {
            return null;
         } else if (safeCooked(var1)) {
            return "FOOD_COOKED";
         } else if (isPantryIngredient(var1)) {
            return "FOOD_PANTRY";
         } else if (isFreshIngredient(var1)) {
            return "FOOD_FRESH";
         } else {
            return isReadyToEat(var1) ? "FOOD_READY" : "FOOD_GENERAL";
         }
      }
   }

   public static boolean isFoodStorageRole(String var0) {
      String var1 = normalize(var0);
      return "FOOD".equals(var1)
         || "FOOD_GENERAL".equals(var1)
         || "FOOD_READY".equals(var1)
         || "FOOD_COOKED".equals(var1)
         || "FOOD_FRESH".equals(var1)
         || "FOOD_PANTRY".equals(var1)
         || "FOOD_DRINKS".equals(var1)
         || "FOOD_ALCOHOL".equals(var1);
   }

   public static boolean isSpecificFoodRole(String var0) {
      String var1 = normalize(var0);
      return "FOOD_READY".equals(var1)
         || "FOOD_COOKED".equals(var1)
         || "FOOD_FRESH".equals(var1)
         || "FOOD_PANTRY".equals(var1)
         || "FOOD_DRINKS".equals(var1)
         || "FOOD_ALCOHOL".equals(var1);
   }

   public static boolean isGenericFoodRole(String var0) {
      String var1 = normalize(var0);
      return "FOOD".equals(var1) || "FOOD_GENERAL".equals(var1);
   }

   public static boolean isUnsafeFood(Food var0) {
      if (var0 == null) {
         return true;
      } else {
         try {
            return var0.isRotten() || var0.isTainted() || var0.isPoison() ? true : var0.getPoisonPower() > 0 || var0.isBurnt();
         } catch (Throwable var2) {
            return true;
         }
      }
   }

   private static boolean isAlcohol(InventoryItem var0) {
      try {
         FluidContainer var1 = fluidOf(var0);
         return var1 == null ? var0.isAlcoholic() : !var1.isEmpty() && !var1.isPoisonous() && !var1.isTainted() && var1.isCategory(FluidCategory.Alcoholic);
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isDrink(InventoryItem var0) {
      try {
         return isEdibleDrink(fluidOf(var0));
      } catch (Throwable var2) {
         return false;
      }
   }

   public static FluidContainer fluidOf(InventoryItem var0) {
      if (var0 == null) {
         return null;
      } else {
         IsoWorldInventoryObject var1 = var0.getWorldItem();
         return var1 != null && var1.getItem() == var0 && var1.getFluidContainer() != null ? var1.getFluidContainer() : var0.getFluidContainer();
      }
   }

   public static boolean isEdibleDrink(FluidContainer var0) {
      if (var0 == null
         || var0.isEmpty()
         || var0.isPoisonous()
         || var0.isTainted()
         || var0.isCategory(FluidCategory.Hazardous)
         || var0.isCategory(FluidCategory.Poisons)
         || var0.isCategory(FluidCategory.Fuel)
         || var0.isCategory(FluidCategory.Paint)
         || var0.isCategory(FluidCategory.Medical)
         || var0.isCategory(FluidCategory.Industrial)
         || var0.isCategory(FluidCategory.Colors)
         || var0.isCategory(FluidCategory.Dyes)
         || var0.isCategory(FluidCategory.HairDyes)) {
         return false;
      } else {
         return !var0.isCategory(FluidCategory.Beverage) && !var0.isCategory(FluidCategory.Water)
            ? var0.getProperties() != null
               && (var0.getProperties().getHungerChange() < 0.0F || var0.getProperties().getThirstChange() < 0.0F || var0.getProperties().getCalories() > 0.0F)
            : true;
      }
   }

   public static boolean isPantryIngredient(Food var0) {
      if (var0 == null || isUnsafeFood(var0)) {
         return false;
      } else if (!var0.isSpice() && !var0.hasTag(ItemTag.FLOUR) && !var0.hasTag(ItemTag.SALT) && !var0.hasTag(ItemTag.OIL)) {
         if (isExactType(
            var0,
            "Salt",
            "Pepper",
            "Cinnamon",
            "PowderedGarlic",
            "SeasoningSalt",
            "Seasoning_Basil",
            "Seasoning_Chives",
            "Seasoning_Cilantro",
            "Seasoning_Oregano",
            "Seasoning_Parsley",
            "Seasoning_Rosemary",
            "Seasoning_Sage",
            "Seasoning_Thyme",
            "BasilDried",
            "BlackSageDried",
            "CilantroDried",
            "MintHerbDried",
            "OreganoDried",
            "ParsleyDried",
            "RosemaryDried",
            "SageDried",
            "ThymeDried",
            "PepperHabaneroDried",
            "PepperJalapenoDried"
         )) {
            return true;
         } else {
            String var1 = foodText(var0);
            return containsAny(
               var1,
               "flour",
               "sugar",
               "yeast",
               "spice",
               "rice",
               "pasta",
               "oil",
               "vinegar",
               "baking",
               "cocoa",
               "cornflour",
               "oats",
               "oatmeal",
               "seasoning",
               "saucepantry",
               "marinade",
               "stockcube",
               "bouillon"
            );
         }
      } else {
         return true;
      }
   }

   public static boolean isFreshIngredient(Food var0) {
      if (var0 != null && !isUnsafeFood(var0)) {
         try {
            if (var0.isbDangerousUncooked() || var0.isCookable()) {
               return true;
            }
         } catch (Throwable var3) {
         }

         if (isPerishableOrCold(var0)) {
            return true;
         } else {
            try {
               if (var0.canBeFrozen() && !var0.isPackaged()) {
                  return true;
               }
            } catch (Throwable var2) {
            }

            return containsAny(
               foodText(var0),
               "meat",
               "steak",
               "chicken",
               "pork",
               "beef",
               "fish",
               "salmon",
               "egg",
               "milk",
               "cheese",
               "lettuce",
               "cabbage",
               "tomato",
               "potato",
               "carrot",
               "onion",
               "broccoli",
               "mushroom",
               "apple",
               "banana",
               "orange",
               "berries",
               "fruit",
               "vegetable"
            );
         }
      } else {
         return false;
      }
   }

   public static boolean isReadyToEat(Food var0) {
      if (var0 == null || isUnsafeFood(var0)) {
         return false;
      } else if (isPerishableOrCold(var0)) {
         return false;
      } else {
         try {
            if (var0.isPackaged() && !var0.isCookable() && !var0.isbDangerousUncooked()) {
               return true;
            }
         } catch (Throwable var2) {
         }

         return containsAny(
            foodText(var0), "canned", "tin", "tinned", "crisps", "chips", "chocolate", "cereal", "candy", "jerky", "peanutbutter", "snack", "cracker"
         );
      }
   }

   public static boolean prefersColdStorage(Food var0) {
      return var0 != null && !isUnsafeFood(var0) ? isPerishableOrCold(var0) || isFreshIngredient(var0) || safeCooked(var0) && canSpoil(var0) : false;
   }

   public static String normalize(String var0) {
      return var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "";
   }

   private static boolean safeCooked(Food var0) {
      try {
         return var0.isCooked();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean canSpoil(Food var0) {
      try {
         return var0.canBeFrozen() || var0.canAge() || var0.getOffAgeMax() > 0;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isPerishableOrCold(Food var0) {
      if (var0 != null && !isUnsafeFood(var0)) {
         try {
            if (var0.isFrozen() || var0.isFreezing() || var0.isThawing()) {
               return true;
            }
         } catch (Throwable var4) {
         }

         try {
            if (var0.getOffAgeMax() > 0 && var0.getOffAgeMax() <= 90) {
               return true;
            }
         } catch (Throwable var3) {
         }

         try {
            String var1 = var0.getReplaceOnRotten();
            if (var1 != null && !var1.trim().isEmpty()) {
               return true;
            }
         } catch (Throwable var2) {
         }

         return containsAny(foodText(var0), "icecream", "ice cream", "popsicle", "creamocle", "fudgeepop", "yoghurt", "yogurt");
      } else {
         return false;
      }
   }

   private static String foodText(Food var0) {
      StringBuilder var1 = new StringBuilder();
      append(var1, safeLower(var0.getFullType()));
      append(var1, safeLower(var0.getType()));
      append(var1, safeLower(var0.getFoodType()));
      return var1.toString();
   }

   private static void append(StringBuilder var0, String var1) {
      if (var1 != null && !var1.isEmpty()) {
         if (var0.length() > 0) {
            var0.append(' ');
         }

         var0.append(var1);
      }
   }

   private static boolean containsAny(String var0, String... var1) {
      if (var0 != null && !var0.isEmpty()) {
         for (String var5 : var1) {
            if (var5 != null && !var5.isEmpty() && var0.contains(var5)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean isExactType(Food var0, String... var1) {
      if (var0 != null && var1 != null) {
         String var2 = safeLower(var0.getType());
         String var3 = safeLower(var0.getFullType());

         for (String var7 : var1) {
            String var8 = safeLower(var7);
            if (!var8.isEmpty()) {
               if (var2.equals(var8)) {
                  return true;
               }

               if (var3.equals("base." + var8) || var3.endsWith("." + var8)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static String safeLower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }
}
