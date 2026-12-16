package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.Item;

public final class CookingGoalRegistry {
   private static final String[] RICE_TYPES = new String[]{
      "Base.RicePot",
      "Base.RicePotForged",
      "Base.RicePan",
      "Base.RicePanCopper",
      "Base.WaterPotRice",
      "Base.WaterPotForgedRice",
      "Base.WaterSaucepanRice",
      "Base.WaterSaucepanRiceCopper",
      "Base.RiceBowl",
      "Base.RiceBowlClay"
   };
   private static final String[] PASTA_TYPES = new String[]{
      "Base.PastaPot",
      "Base.PastaPotForged",
      "Base.PastaPan",
      "Base.PastaPanCopper",
      "Base.WaterPotPasta",
      "Base.WaterPotForgedPasta",
      "Base.WaterSaucepanPasta",
      "Base.WaterSaucepanPastaCopper",
      "Base.PastaBowl",
      "Base.PastaBowlClay"
   };
   private static final CookingGoalRegistry INSTANCE = new CookingGoalRegistry();
   private final LinkedHashMap<String, GoalDefinition> goals = new LinkedHashMap<>();

   private CookingGoalRegistry() {
      this.registerDefaults();
   }

   public static CookingGoalRegistry getInstance() {
      return INSTANCE;
   }

   public synchronized void register(GoalDefinition var1) {
      if (var1 == null) {
         throw new IllegalArgumentException("Cooking goal is required");
      } else {
         this.goals.put(normalize(var1.id), var1);
      }
   }

   public synchronized GoalDefinition get(String var1) {
      return this.goals.get(normalize(var1));
   }

   public synchronized List<GoalDefinition> all() {
      return Collections.unmodifiableList(new ArrayList<>(this.goals.values()));
   }

   public synchronized GoalDefinition forRecipe(CraftRecipe var1) {
      if (var1 == null) {
         return null;
      } else {
         String var2 = normalize(var1.getName());
         ArrayList var3 = outputTypes(var1);

         for (GoalDefinition var5 : this.goals.values()) {
            if (containsNormalized(var5.triggerRecipeIds, var2)) {
               return var5;
            }

            if (intersects(var5.triggerOutputTypes, var3) && outputsAreUnambiguousFor(var3, var5.triggerOutputTypes)) {
               return var5;
            }
         }

         return null;
      }
   }

   static boolean outputsAreUnambiguousFor(CraftRecipe var0, List<String> var1) {
      return outputsAreUnambiguousFor(outputTypes(var0), var1);
   }

   private static boolean outputsAreUnambiguousFor(List<String> var0, List<String> var1) {
      if (var0 != null && !var0.isEmpty() && var1 != null && !var1.isEmpty()) {
         for (String var3 : var0) {
            boolean var4 = false;

            for (String var6 : var1) {
               if (normalize(var3).equals(normalize(var6))) {
                  var4 = true;
                  break;
               }
            }

            if (!var4) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public synchronized GoalDefinition forRequestedRecipe(String var1, RecipeIndex var2) {
      return var2 == null ? null : this.forRecipe(var2.byId(var1));
   }

   public static String[] riceTypes() {
      return (String[])RICE_TYPES.clone();
   }

   public static String[] pastaTypes() {
      return (String[])PASTA_TYPES.clone();
   }

   private void registerDefaults() {
      this.register(
         GoalDefinition.builder("bread", "Bread")
            .output("Bread", "Base.BreadDough")
            .triggerRecipes("MakeBreadDough")
            .triggerOutputs("Base.BreadDough")
            .finalOutputs("Base.BreadDough")
            .heatOutputs("Base.BreadDough")
            .finalRequiresCooked(true)
            .summary("Make bread dough -> Bake whole bread -> Store bread")
            .steps("Make dough", "Bake whole bread", "Store bread")
            .build()
      );
      this.register(
         GoalDefinition.builder("baguette", "Baguette")
            .output("Baguette", "Base.Baguette")
            .triggerRecipes("MakeBaguetteDough")
            .triggerOutputs("Base.BaguetteDough")
            .finalOutputs("Base.Baguette")
            .heatOutputs("Base.BaguetteDough")
            .finalRequiresCooked(false)
            .summary("Make baguette dough -> Bake baguette -> Store baguette")
            .steps("Make dough", "Bake baguette", "Store baguette")
            .build()
      );
      this.register(
         GoalDefinition.builder("pizza", "Pizza")
            .output("Pizza Slices", "Base.Pizza")
            .triggerRecipes("MakePizza")
            .triggerOutputs("Base.PizzaRecipe")
            .finalOutputs("Base.Pizza")
            .heatOutputs("Base.PizzaRecipe", "Base.PizzaWhole")
            .followups("SlicePizza")
            .outputCount(6)
            .summary("Prepare pizza -> Bake pizza -> Slice pizza -> Store slices")
            .steps("Prepare pizza", "Bake pizza", "Slice pizza", "Store pizza slices")
            .build()
      );
      this.register(
         GoalDefinition.builder("cake", "Cake")
            .output("Cake Slice", "Base.CakeSlice")
            .triggerRecipes("MakeCakeBatter")
            .triggerOutputs("Base.CakeBatter")
            .finalOutputs("Base.CakeSlice")
            .heatOutputs("Base.CakeRaw")
            .evolved("Cake")
            .followups("PlaceCakeInBakingPan", "SliceCakeOrPie")
            .outputCount(5)
            .summary("Make cake batter -> Pan cake -> Bake cake -> Slice cake")
            .steps("Make batter", "Pan cake", "Bake cake", "Slice cake", "Store slices")
            .build()
      );
      this.register(
         GoalDefinition.builder("pie", "Pie")
            .output("Pie", "Base.Pie")
            .triggerRecipes("MakePieDough")
            .triggerOutputs("Base.PieDough")
            .finalOutputs("Base.Pie")
            .heatOutputs("Base.PieWholeRaw", "Base.PieWholeRawSweet")
            .evolved("Pie")
            .followups("PlacePieInBakingPan", "SliceCakeOrPie")
            .outputCount(5)
            .summary("Make pie dough -> Pan pie -> Bake pie -> Slice pie")
            .steps("Make dough", "Pan pie", "Bake pie", "Slice pie", "Store pie")
            .build()
      );
      this.register(this.trayGoal("biscuits", "Biscuits", "MakeBiscuits", "Base.Muffintray_Biscuit", "Get6Biscuits", "Base.Biscuit", 6));
      this.register(this.trayGoal("muffins", "Muffins", "PrepareMuffins", "Base.BakingTray_Muffin", "Get6Muffins", "Base.MuffinGeneric", 6));
      this.register(
         this.cookieGoal("chocolate_cookies", "Chocolate Cookies", "MakeChocolateCookieDough", "Base.CookiesChocolateDough", "Base.CookiesChocolate")
      );
      this.register(
         this.cookieGoal(
            "chocolate_chip_cookies", "Chocolate Chip Cookies", "MakeChocolateChipCookieDough", "Base.CookieChocolateChipDough", "Base.CookieChocolateChip"
         )
      );
      this.register(this.cookieGoal("oatmeal_cookies", "Oatmeal Cookies", "MakeOatmealCookieDough", "Base.CookiesOatmealDough", "Base.CookiesOatmeal"));
      this.register(this.cookieGoal("sugar_cookies", "Sugar Cookies", "MakeSugarCookieDough", "Base.CookiesSugarDough", "Base.CookiesSugar"));
      this.register(
         this.cookieGoal("shortbread_cookies", "Shortbread Cookies", "MakeShortbreadCookieDough", "Base.CookiesShortbreadDough", "Base.CookiesShortbread")
      );
      this.register(
         this.heatGoal("pancakes", "Pancakes", "MakePancake", "Base.PancakesCraft", "Base.Pancakes", 1, "Prepare pancakes -> Cook pancakes -> Store pancakes")
      );
      this.register(
         this.heatGoal(
            "omelette",
            "Omelette",
            "PrepareOmelette",
            "Base.OmeletteRecipe",
            "Base.OmeletteRecipe",
            1,
            "Prepare omelette -> Cook omelette -> Store omelette",
            "Base.OmeletteRecipeForged"
         )
      );
      this.register(
         this.heatGoal(
            "rice", "Cook Rice", null, "Base.WaterPotRice", "Base.RiceBowl", 1, "Put rice and water in cookware -> Cook rice -> Store cooked rice", RICE_TYPES
         )
      );
      this.register(
         this.heatGoal(
            "pasta",
            "Cook Pasta",
            null,
            "Base.WaterPotPasta",
            "Base.PastaBowl",
            1,
            "Put pasta and water in cookware -> Cook pasta -> Store cooked pasta",
            PASTA_TYPES
         )
      );
      this.register(
         this.heatGoal(
            "fried_shrimp",
            "Fried Shrimp",
            "MakeFriedShrimp",
            "Base.ShrimpFriedCraft",
            "Base.ShrimpFried",
            1,
            "Prepare shrimp -> Fry shrimp -> Store fried shrimp"
         )
      );
      this.register(
         this.heatGoal(
            "onion_rings",
            "Fried Onion Rings",
            "MakeFriedOnionRings",
            "Base.FriedOnionRingsCraft",
            "Base.FriedOnionRings",
            2,
            "Prepare onion rings -> Fry onion rings -> Store onion rings"
         )
      );
      this.register(
         this.heatGoal("oatmeal", "Oatmeal", "MakeBowlOfOatmeal", "Base.Oatmeal", "Base.Oatmeal", 1, "Prepare oatmeal -> Heat oatmeal -> Store oatmeal")
      );
      this.register(
         this.heatGoal("beans", "Bowl of Beans", "MakeBowlOfBeans", "Base.BeanBowl", "Base.BeanBowl", 1, "Prepare beans -> Heat beans -> Store beans")
      );
      this.register(this.sushiGoal("sushi", "Sushi", "MakeSushi", "Base.SushiFish"));
      this.register(this.sushiGoal("maki", "Maki", "MakeMaki", "Base.Maki"));
      this.register(this.sushiGoal("onigiri", "Onigiri", "MakeOnigiri", "Base.Onigiri"));
   }

   private GoalDefinition trayGoal(String var1, String var2, String var3, String var4, String var5, String var6, int var7) {
      return GoalDefinition.builder(var1, var2)
         .output(var2, var6)
         .triggerRecipes(var3)
         .triggerOutputs(var4)
         .finalOutputs(var6)
         .heatOutputs(var4)
         .followups(var5)
         .outputCount(var7)
         .summary("Prepare tray -> Bake -> Remove finished food -> Store")
         .steps("Prepare tray", "Bake", "Collect finished food", "Store")
         .build();
   }

   private GoalDefinition cookieGoal(String var1, String var2, String var3, String var4, String var5) {
      return GoalDefinition.builder(var1, var2)
         .output(var2, var5)
         .triggerRecipes(var3)
         .triggerOutputs(var4)
         .finalOutputs(var5)
         .heatOutputs(var4)
         .followups("Get6Cookies")
         .outputCount(6)
         .summary("Make cookie dough -> Bake cookies -> Remove from tray -> Store")
         .steps("Make dough", "Bake cookies", "Collect cookies", "Store cookies")
         .build();
   }

   private GoalDefinition heatGoal(String var1, String var2, String var3, String var4, String var5, int var6, String var7, String... var8) {
      ArrayList<String> var9 = new ArrayList();
      if (var4 != null) {
         var9.add(var4);
      }

      if (var8 != null) {
         Collections.addAll(var9, var8);
      }

      if (var5 != null && !containsIgnoreCase(var9, var5)) {
         var9.add(var5);
      }

      GoalDefinition.Builder var10 = GoalDefinition.builder(var1, var2)
         .output(var2, var5)
         .triggerOutputs(var9.toArray(new String[0]))
         .finalOutputs(var9.toArray(new String[0]))
         .heatOutputs(var9.toArray(new String[0]))
         .finalRequiresCooked(true)
         .outputCount(var6)
         .summary(var7)
         .steps("Prepare", "Cook at station", "Store finished food");
      if (var3 != null) {
         var10.triggerRecipes(var3);
      }

      return var10.build();
   }

   private static boolean containsIgnoreCase(List<String> var0, String var1) {
      for (String var3 : var0) {
         if (var3 != null && var3.equalsIgnoreCase(var1)) {
            return true;
         }
      }

      return false;
   }

   private GoalDefinition sushiGoal(String var1, String var2, String var3, String var4) {
      return GoalDefinition.builder(var1, var2)
         .output(var2, var4)
         .triggerRecipes(var3)
         .finalOutputs(var4)
         .dependency(true, RICE_TYPES)
         .summary("Cook rice -> Prepare " + var2.toLowerCase(Locale.ROOT) + " -> Store")
         .steps("Cook rice", "Prepare " + var2.toLowerCase(Locale.ROOT), "Store")
         .build();
   }

   private static ArrayList<String> outputTypes(CraftRecipe var0) {
      ArrayList var1 = new ArrayList();
      if (var0 != null && var0.getOutputs() != null) {
         for (OutputScript var3 : var0.getOutputs()) {
            if (var3 != null && var3.getPossibleResultItems() != null) {
               for (Item var5 : var3.getPossibleResultItems()) {
                  if (var5 != null) {
                     String var6 = normalize(var5.getFullName());
                     if (!var6.isEmpty() && !var1.contains(var6)) {
                        var1.add(var6);
                     }
                  }
               }
            }
         }

         return var1;
      } else {
         return var1;
      }
   }

   private static boolean containsNormalized(List<String> var0, String var1) {
      for (String var3 : var0) {
         if (normalize(var3).equals(var1)) {
            return true;
         }
      }

      return false;
   }

   private static boolean intersects(List<String> var0, List<String> var1) {
      for (String var3 : var0) {
         String var4 = normalize(var3);

         for (String var6 : var1) {
            if (var4.equals(normalize(var6))) {
               return true;
            }
         }
      }

      return false;
   }

   static String normalize(String var0) {
      return var0 != null ? var0.trim().toLowerCase(Locale.ROOT) : "";
   }
}
