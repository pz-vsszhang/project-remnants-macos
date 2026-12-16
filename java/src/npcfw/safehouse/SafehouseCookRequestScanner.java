package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import npcfw.core.IsoNPC;
import npcfw.core.NPCTranslation;
import npcfw.safehouse.cooking.CookingContextSnapshot;
import npcfw.safehouse.cooking.RecipeCookingService;
import npcfw.safehouse.cooking.RecipeInspection;
import npcfw.safehouse.cooking.RecipeRequirement;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Food;

public final class SafehouseCookRequestScanner {
   private static final int MAX_RECIPE_ROWS = 140;
   static final String DIRECT_COOK_PREFIX = "COOK_ITEM:";

   private SafehouseCookRequestScanner() {
   }

   public static KahluaTable queueStatus(IsoNPC var0) {
      KahluaTable var1 = LuaManager.platform.newTable();
      KahluaTable var2 = LuaManager.platform.newTable();
      var1.rawset("queue", var2);
      var1.rawset("active", false);
      var1.rawset("activeRequestId", "");
      var1.rawset("activeState", NPCTranslation.text("IGUI_NPCFW_Common_Idle", "Idle"));
      var1.rawset("queuedUnits", 0.0);
      var1.rawset("capacity", 0.0);
      if (var0 == null) {
         return var1;
      } else {
         SafehouseFoodSystem.CookQueueView var3 = SafehouseFoodSystem.cookQueueView(var0);
         var1.rawset("active", var3.active);
         var1.rawset("activeRequestId", safe(var3.activeRequestId, ""));
         var1.rawset("activeState", safe(var3.activeState, NPCTranslation.text("IGUI_NPCFW_Common_Idle", "Idle")));
         var1.rawset("queuedUnits", (double)var3.queuedUnits);
         var1.rawset("capacity", 24.0);
         int var4 = 1;

         for (SafehouseFoodSystem.CookQueueEntryView var6 : var3.entries) {
            if (var6 != null) {
               KahluaTable var7 = LuaManager.platform.newTable();
               var7.rawset("queueIndex", (double)var4);
               var7.rawset("recipeId", safe(var6.recipeId, ""));
               var7.rawset("quantity", (double)Math.max(1, var6.quantity));
               var7.rawset("blockedReason", safe(var6.blockedReason, ""));
               var2.rawset((double)(var4++), var7);
            }
         }

         return var1;
      }
   }

   public static KahluaTable scan(IsoNPC var0) {
      KahluaTable var1 = emptyResult();
      if (var0 == null) {
         var1.rawset("status", "NO_COOK");
         var1.rawset("message", NPCTranslation.text("IGUI_NPCFW_Cooking_CookNpcUnavailable", "Cook NPC unavailable."));
         return var1;
      } else {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var2 == null) {
            var1.rawset("status", "NO_SAFEHOUSE");
            var1.rawset("message", NPCTranslation.text("IGUI_NPCFW_Cooking_ClaimSafehouseFirst", "Claim a safehouse first."));
            return var1;
         } else {
            long var3 = System.currentTimeMillis();
            RecipeCookingService var5 = SafehouseFoodSystem.recipeCookingService();
            CookingContextSnapshot var6 = var5.snapshot(var0, var2, var3);
            var1.rawset("foodStorageCount", (double)var6.foodStorageCount);
            var1.rawset("toolStorageCount", (double)var6.toolStorageCount);
            var1.rawset("stationCount", (double)var6.stations.size());
            var1.rawset("waterSourceCount", (double)var6.waterSources.size());
            var1.rawset("status", "OK");
            var1.rawset("message", "");
            ArrayList<SafehouseCookRequestScanner.Row> var7 = new ArrayList();

            try {
               for (RecipeInspection var9 : SafehouseFoodSystem.inspectRecipeOptions(var6)) {
                  if (var9 != null) {
                     var7.add(SafehouseCookRequestScanner.Row.from(var9, var6));
                  }
               }
            } catch (Throwable var12) {
               DebugLog.log("[NPCFW] Cook request recipe scan failed: " + var12.getMessage());
               var1.rawset("status", "SCAN_ERROR");
               var1.rawset("message", NPCTranslation.text("IGUI_NPCFW_Cooking_RecipeScanFailed", "Recipe scan failed."));
            }

            addDirectCookRows(var7, var6);
            Collections.sort(
               var7,
               Comparator.<SafehouseCookRequestScanner.Row>comparingInt(var0x -> var0x.statusRank)
                  .thenComparing(var0x -> lower(var0x.name))
                  .thenComparing(var0x -> lower(var0x.id))
            );
            KahluaTable var13 = (KahluaTable)var1.rawget("recipes");
            int var14 = 1;

            for (SafehouseCookRequestScanner.Row var11 : var7) {
               if (var14 > 140) {
                  break;
               }

               var13.rawset((double)(var14++), toLua(var11));
            }

            var1.rawset("recipeCount", (double)(var14 - 1));
            return var1;
         }
      }
   }

   private static KahluaTable emptyResult() {
      KahluaTable var0 = LuaManager.platform.newTable();
      var0.rawset("recipes", LuaManager.platform.newTable());
      var0.rawset("recipeCount", 0.0);
      var0.rawset("foodStorageCount", 0.0);
      var0.rawset("toolStorageCount", 0.0);
      var0.rawset("stationCount", 0.0);
      var0.rawset("waterSourceCount", 0.0);
      return var0;
   }

   private static void addDirectCookRows(ArrayList<SafehouseCookRequestScanner.Row> var0, CookingContextSnapshot var1) {
      ArrayList var2 = new ArrayList();

      for (CookingContextSnapshot.ItemRef var4 : var1.items) {
         if (var4 != null
            && !var4.reservedByOther
            && var4.container != null
            && var4.container.kind == CookingContextSnapshot.ContainerKind.FOOD_STORAGE
            && var4.container.interactionPoint != null
            && var4.item instanceof Food
            && var4.item.getContainer() == var4.container.container) {
            Food var5 = (Food)var4.item;
            if (isDirectCookRequestFood(var5)) {
               String var6 = safe(var5.getFullType(), "");
               if (!var6.isEmpty() && !containsIgnoreCase(var2, var6)) {
                  var2.add(var6);
                  var0.add(SafehouseCookRequestScanner.Row.direct(var5, var1));
               }
            }
         }
      }
   }

   static boolean isDirectCookRequestFood(Food var0) {
      return var0 != null
         && var0.isCookable()
         && !var0.isCooked()
         && !var0.isBurnt()
         && !var0.isRotten()
         && !var0.isTainted()
         && !var0.isPoison()
         && var0.getPoisonPower() <= 0
         && !var0.isAlcoholic();
   }

   private static KahluaTable toLua(SafehouseCookRequestScanner.Row var0) {
      KahluaTable var1 = LuaManager.platform.newTable();
      var1.rawset("id", var0.id);
      var1.rawset("name", var0.name);
      var1.rawset("category", var0.category);
      var1.rawset("outputName", var0.outputName);
      var1.rawset("outputFullType", var0.outputFullType);
      var1.rawset("iconFullType", safe(var0.iconFullType, var0.outputFullType));
      var1.rawset("outputCount", (double)var0.outputCount);
      var1.rawset("time", (double)var0.time);
      var1.rawset("status", var0.status);
      var1.rawset("statusLabel", var0.statusLabel);
      var1.rawset("enabled", var0.enabled);
      var1.rawset("requiresStation", var0.requiresStation);
      var1.rawset("requestKind", var0.requestKind);
      var1.rawset("backendRecipeId", safe(var0.backendRecipeId, var0.id));
      var1.rawset("backendMessage", safe(var0.backendMessage, ""));
      var1.rawset("multiStep", var0.multiStep);
      var1.rawset("planSummary", var0.planSummary);
      var1.rawset("planSteps", stringsToLua(var0.planSteps));
      var1.rawset("missingTools", join(var0.missingTools));
      var1.rawset("missingIngredients", join(var0.missingIngredients));
      var1.rawset("missingToolsCount", (double)var0.missingTools.size());
      var1.rawset("missingIngredientsCount", (double)var0.missingIngredients.size());
      var1.rawset("ingredients", requirementsToLua(var0.ingredients));
      var1.rawset("tools", requirementsToLua(var0.tools));
      return var1;
   }

   private static KahluaTable stringsToLua(List<String> var0) {
      KahluaTable var1 = LuaManager.platform.newTable();
      int var2 = 1;
      if (var0 != null) {
         for (String var4 : var0) {
            if (var4 != null && !var4.trim().isEmpty()) {
               var1.rawset((double)(var2++), var4);
            }
         }
      }

      return var1;
   }

   private static KahluaTable requirementsToLua(List<SafehouseCookRequestScanner.Requirement> var0) {
      KahluaTable var1 = LuaManager.platform.newTable();
      int var2 = 1;
      if (var0 != null) {
         for (SafehouseCookRequestScanner.Requirement var4 : var0) {
            if (var4 != null) {
               KahluaTable var5 = LuaManager.platform.newTable();
               var5.rawset("label", safe(var4.label, NPCTranslation.text("IGUI_NPCFW_Cooking_RequiredInput", "Required Input")));
               var5.rawset("fullType", safe(var4.fullType, ""));
               var5.rawset("amountLabel", safe(var4.amountLabel, ""));
               var5.rawset("available", var4.available);
               var5.rawset("missing", !var4.available);
               var5.rawset("inSafehouseStorage", var4.inSafehouseStorage);
               var5.rawset("tool", var4.tool);
               var5.rawset("kind", safe(var4.kind, ""));
               var1.rawset((double)(var2++), var5);
            }
         }
      }

      return var1;
   }

   private static int rank(RecipeInspection.Status var0) {
      if (var0 == RecipeInspection.Status.CAN_COOK) {
         return 0;
      } else if (var0 == RecipeInspection.Status.LOCKED_SKILL) {
         return 2;
      } else if (var0 == RecipeInspection.Status.MISSING_TOOLS
         || var0 == RecipeInspection.Status.MISSING_INGREDIENTS
         || var0 == RecipeInspection.Status.MISSING_TOOLS_AND_INGREDIENTS) {
         return 3;
      } else {
         return var0 != RecipeInspection.Status.MISSING_STATION && var0 != RecipeInspection.Status.MISSING_STORAGE ? 5 : 4;
      }
   }

   private static boolean containsIgnoreCase(List<String> var0, String var1) {
      for (String var3 : var0) {
         if (var3.equalsIgnoreCase(var1)) {
            return true;
         }
      }

      return false;
   }

   private static String join(List<String> var0) {
      StringBuilder var1 = new StringBuilder();

      for (String var3 : var0) {
         if (var3 != null && !var3.trim().isEmpty()) {
            if (var1.length() > 0) {
               var1.append(", ");
            }

            var1.append(var3.trim());
         }
      }

      return var1.toString();
   }

   private static String safe(String var0, String var1) {
      return var0 != null && !var0.trim().isEmpty() ? var0.trim() : var1;
   }

   private static String lower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }

   private static final class Requirement {
      String label;
      String fullType;
      String amountLabel;
      String kind;
      boolean available;
      boolean inSafehouseStorage;
      boolean tool;

      static SafehouseCookRequestScanner.Requirement from(RecipeRequirement var0, CookingContextSnapshot var1) {
         SafehouseCookRequestScanner.Requirement var2 = new SafehouseCookRequestScanner.Requirement();
         var2.label = var0.label;
         var2.fullType = var0.fullType;
         var2.amountLabel = var0.amountLabel();
         var2.kind = var0.luaKind();
         var2.available = var0.available;
         if (var1 != null) {
            for (InventoryItem var4 : var0.selectedItems) {
               CookingContextSnapshot.ItemRef var5 = var1.item(var4);
               if (var5 != null && var5.container != null && var5.container.kind != CookingContextSnapshot.ContainerKind.INVENTORY) {
                  var2.inSafehouseStorage = true;
                  break;
               }
            }
         }

         var2.tool = var0.isTool();
         return var2;
      }
   }

   private static final class Row {
      String id = "";
      String name = "";
      String category = "";
      String outputName = "";
      String outputFullType = "";
      String iconFullType = "";
      String backendRecipeId = "";
      String backendMessage = "";
      String requestKind = "DIRECT";
      String planSummary = "";
      int outputCount = 1;
      int time;
      String status = "UNAVAILABLE";
      String statusLabel = NPCTranslation.text("IGUI_NPCFW_Common_Unavailable", "Unavailable");
      int statusRank = 5;
      boolean enabled;
      boolean requiresStation;
      boolean multiStep;
      final ArrayList<String> planSteps = new ArrayList<>();
      final ArrayList<String> missingTools = new ArrayList<>();
      final ArrayList<String> missingIngredients = new ArrayList<>();
      final ArrayList<SafehouseCookRequestScanner.Requirement> ingredients = new ArrayList<>();
      final ArrayList<SafehouseCookRequestScanner.Requirement> tools = new ArrayList<>();

      static SafehouseCookRequestScanner.Row from(RecipeInspection var0, CookingContextSnapshot var1) {
         SafehouseCookRequestScanner.Row var2 = new SafehouseCookRequestScanner.Row();
         var2.id = var0.id;
         var2.backendRecipeId = var0.id;
         var2.name = var0.name;
         var2.category = var0.category;
         var2.outputName = var0.outputName;
         var2.outputFullType = var0.outputFullType;
         var2.iconFullType = var0.iconFullType;
         var2.outputCount = var0.outputCount;
         var2.time = var0.time;
         var2.status = var0.status.name();
         var2.statusLabel = var0.statusLabel;
         var2.statusRank = SafehouseCookRequestScanner.rank(var0.status);
         var2.enabled = var0.enabled;
         var2.requiresStation = var0.requiresStation;
         var2.requestKind = var0.requestKind;
         var2.backendMessage = var0.blockedReason;
         var2.multiStep = var0.multiStep;
         var2.planSummary = var0.planSummary;
         var2.planSteps.addAll(var0.planSteps);
         var2.missingTools.addAll(var0.missingTools());
         var2.missingIngredients.addAll(var0.missingIngredients());

         for (RecipeRequirement var4 : var0.requirements) {
            if (var4 != null && var4.kind != RecipeRequirement.Kind.STATION && var4.kind != RecipeRequirement.Kind.STORAGE) {
               SafehouseCookRequestScanner.Requirement var5 = SafehouseCookRequestScanner.Requirement.from(var4, var1);
               (var5.tool ? var2.tools : var2.ingredients).add(var5);
            }
         }

         return var2;
      }

      static SafehouseCookRequestScanner.Row direct(Food var0, CookingContextSnapshot var1) {
         SafehouseCookRequestScanner.Row var2 = new SafehouseCookRequestScanner.Row();
         var2.outputFullType = SafehouseCookRequestScanner.safe(var0.getFullType(), "");
         var2.id = "COOK_ITEM:" + var2.outputFullType;
         var2.backendRecipeId = var2.id;
         var2.requestKind = "DIRECT_COOK_ITEM";
         var2.outputName = SafehouseCookRequestScanner.safe(var0.getDisplayName(), var0.getType());
         var2.name = NPCTranslation.text("IGUI_NPCFW_Cooking_CookItem", "Cook %1", var2.outputName);
         var2.category = NPCTranslation.text("IGUI_NPCFW_Common_Cooking", "Cooking");
         var2.iconFullType = var2.outputFullType;
         var2.requiresStation = true;

         try {
            var2.time = Math.max(0, Math.round(var0.getMinutesToCook()));
         } catch (Throwable var4) {
         }

         var2.planSummary = NPCTranslation.text(
            "IGUI_NPCFW_Cooking_DirectPlan", "Move raw food to a cooking station, cook it, pull it before burning, then store it."
         );
         Collections.addAll(
            var2.planSteps,
            NPCTranslation.text("IGUI_NPCFW_Cooking_FetchRawFood", "Fetch raw food"),
            NPCTranslation.text("IGUI_NPCFW_Cooking_CookAtStation", "Cook at station"),
            NPCTranslation.text("IGUI_NPCFW_Cooking_PullBeforeBurning", "Pull before burning"),
            NPCTranslation.text("IGUI_NPCFW_Cooking_StoreCookedFood", "Store cooked food")
         );
         SafehouseCookRequestScanner.Requirement var3 = new SafehouseCookRequestScanner.Requirement();
         var3.label = var2.outputName;
         var3.fullType = var2.outputFullType;
         var3.amountLabel = "x1";
         var3.available = true;
         var3.inSafehouseStorage = true;
         var2.ingredients.add(var3);
         var2.enabled = var1.cookAvailable() && var1.hasUsableStation();
         var2.status = var2.enabled ? "CAN_COOK" : "MISSING_STATION";
         var2.statusLabel = var2.enabled
            ? NPCTranslation.text("IGUI_NPCFW_Common_Available", "Available")
            : NPCTranslation.text("IGUI_NPCFW_Cooking_NeedsCookingStation", "Needs Cooking Station");
         var2.backendMessage = var2.enabled ? "" : var1.stationBlockedReason();
         if (!var1.cookAvailable()) {
            var2.status = "UNAVAILABLE";
            var2.statusLabel = NPCTranslation.text("IGUI_NPCFW_Common_Unavailable", "Unavailable");
            var2.backendMessage = var1.cookBlockedReason;
         }

         var2.statusRank = var2.enabled ? 0 : 4;
         return var2;
      }
   }
}
