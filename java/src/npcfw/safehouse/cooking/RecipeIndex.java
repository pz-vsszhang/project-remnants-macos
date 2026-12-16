package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import zombie.debug.DebugLog;
import zombie.entity.components.crafting.recipe.CraftRecipeManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.InputScript;
import zombie.scripting.objects.CraftRecipeTag;
import zombie.scripting.objects.Item;

public final class RecipeIndex {
   private final List<CraftRecipe> recipes;
   private final Map<String, CraftRecipe> byId;
   private final Map<String, List<CraftRecipe>> byInputType;
   private final Map<String, List<CraftRecipe>> byOutputType;
   private final Map<String, List<CraftRecipe>> byTag;

   private RecipeIndex(
      List<CraftRecipe> var1,
      Map<String, CraftRecipe> var2,
      Map<String, List<CraftRecipe>> var3,
      Map<String, List<CraftRecipe>> var4,
      Map<String, List<CraftRecipe>> var5
   ) {
      this.recipes = Collections.unmodifiableList(new ArrayList<>(var1));
      this.byId = Collections.unmodifiableMap(new LinkedHashMap<>(var2));
      this.byInputType = freeze(var3);
      this.byOutputType = freeze(var4);
      this.byTag = freeze(var5);
   }

   public static RecipeIndex load() {
      ArrayList var0 = new ArrayList();
      LinkedHashMap var1 = new LinkedHashMap();
      LinkedHashMap var2 = new LinkedHashMap();
      LinkedHashMap var3 = new LinkedHashMap();
      LinkedHashMap var4 = new LinkedHashMap();

      try {
         List<CraftRecipe> var5 = CraftRecipeManager.queryRecipes(CraftRecipeTag.IN_HAND_CRAFT, CraftRecipeTag.ANY_SURFACE_CRAFT);
         if (var5 != null) {
            for (CraftRecipe var7 : var5) {
               if (var7 != null) {
                  var0.add(var7);
                  var1.putIfAbsent(key(var7.getName()), var7);
                  indexOutputs(var3, var7);
                  indexInputs(var2, var7);

                  try {
                     if (var7.getTags() != null) {
                        for (String var9 : var7.getTags()) {
                           add(var4, key(var9), var7);
                        }
                     }
                  } catch (Throwable var10) {
                  }
               }
            }
         }
      } catch (Throwable var11) {
         DebugLog.log("[NPCFW] Cooking recipe index failed: " + var11.getMessage());
      }

      return new RecipeIndex(var0, var1, var2, var3, var4);
   }

   public List<CraftRecipe> all() {
      return this.recipes;
   }

   public CraftRecipe byId(String var1) {
      return this.byId.get(key(var1));
   }

   public List<CraftRecipe> byInputType(String var1) {
      return this.byInputType.getOrDefault(key(var1), Collections.emptyList());
   }

   public List<CraftRecipe> byOutputType(String var1) {
      return this.byOutputType.getOrDefault(key(var1), Collections.emptyList());
   }

   public List<CraftRecipe> byCookingTag(String var1) {
      return this.byTag.getOrDefault(key(var1), Collections.emptyList());
   }

   public List<CraftRecipe> producingAny(List<String> var1) {
      ArrayList var2 = new ArrayList();
      if (var1 == null) {
         return var2;
      } else {
         for (String var4 : var1) {
            for (CraftRecipe var6 : this.byOutputType(var4)) {
               if (!var2.contains(var6)) {
                  var2.add(var6);
               }
            }
         }

         return var2;
      }
   }

   private static void indexInputs(Map<String, List<CraftRecipe>> var0, CraftRecipe var1) {
      if (var1.getInputs() != null) {
         for (InputScript var3 : var1.getInputs()) {
            if (var3 != null && var3.getPossibleInputItems() != null) {
               for (Item var5 : var3.getPossibleInputItems()) {
                  if (var5 != null) {
                     add(var0, key(RecipeIntrospection.itemFullType(var5)), var1);
                  }
               }
            }
         }
      }
   }

   private static void indexOutputs(Map<String, List<CraftRecipe>> var0, CraftRecipe var1) {
      for (String var3 : RecipeIntrospection.outputTypes(var1)) {
         add(var0, key(var3), var1);
      }
   }

   private static void add(Map<String, List<CraftRecipe>> var0, String var1, CraftRecipe var2) {
      if (!var1.isEmpty() && var2 != null) {
         List var3 = var0.computeIfAbsent(var1, var0x -> new ArrayList());
         if (!var3.contains(var2)) {
            var3.add(var2);
         }
      }
   }

   private static Map<String, List<CraftRecipe>> freeze(Map<String, List<CraftRecipe>> var0) {
      LinkedHashMap var1 = new LinkedHashMap();

      for (Entry var3 : var0.entrySet()) {
         var1.put((String)var3.getKey(), Collections.unmodifiableList(new ArrayList((Collection)var3.getValue())));
      }

      return Collections.unmodifiableMap(var1);
   }

   private static String key(String var0) {
      return var0 != null ? var0.trim().toLowerCase(Locale.ROOT) : "";
   }
}
