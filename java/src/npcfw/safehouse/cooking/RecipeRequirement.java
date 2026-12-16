package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import zombie.inventory.InventoryItem;

public final class RecipeRequirement {
   public final RecipeRequirement.Kind kind;
   public final String label;
   public final String fullType;
   public final float requiredAmount;
   public final float availableAmount;
   public final boolean available;
   public final boolean reusable;
   public final List<InventoryItem> selectedItems;

   public RecipeRequirement(RecipeRequirement.Kind var1, String var2, String var3, float var4, float var5, boolean var6, boolean var7, List<InventoryItem> var8) {
      this.kind = var1 != null ? var1 : RecipeRequirement.Kind.INGREDIENT;
      this.label = clean(var2, "Required Input");
      this.fullType = clean(var3, "");
      this.requiredAmount = Math.max(0.0F, var4);
      this.availableAmount = Math.max(0.0F, var5);
      this.available = var6;
      this.reusable = var7;
      this.selectedItems = Collections.unmodifiableList(var8 != null ? new ArrayList<>(var8) : new ArrayList<>());
   }

   public boolean isTool() {
      return this.kind == RecipeRequirement.Kind.TOOL
         || this.kind == RecipeRequirement.Kind.WATER_CONTAINER
         || this.kind == RecipeRequirement.Kind.STATION
         || this.kind == RecipeRequirement.Kind.STORAGE;
   }

   public String amountLabel() {
      if (this.kind != RecipeRequirement.Kind.WATER_SOURCE && this.kind != RecipeRequirement.Kind.WATER_CONTAINER) {
         return this.requiredAmount <= 0.0F ? "" : "x" + format(this.requiredAmount);
      } else {
         return this.kind == RecipeRequirement.Kind.WATER_CONTAINER
            ? format(this.availableAmount) + "L / " + format(this.requiredAmount) + "L"
            : format(this.requiredAmount) + "L";
      }
   }

   public String luaKind() {
      if (this.kind == RecipeRequirement.Kind.WATER_SOURCE) {
         return "WATER_SOURCE";
      } else {
         return this.kind == RecipeRequirement.Kind.WATER_CONTAINER ? "WATER_CONTAINER" : "";
      }
   }

   static String format(float var0) {
      if (Math.abs(var0 - Math.round(var0)) < 0.001F) {
         return Integer.toString(Math.max(0, Math.round(var0)));
      } else {
         String var1 = String.format(Locale.ROOT, "%.2f", var0);

         while (var1.endsWith("0")) {
            var1 = var1.substring(0, var1.length() - 1);
         }

         if (var1.endsWith(".")) {
            var1 = var1.substring(0, var1.length() - 1);
         }

         return var1;
      }
   }

   private static String clean(String var0, String var1) {
      return var0 != null && !var0.trim().isEmpty() ? var0.trim() : var1;
   }

   public static enum Kind {
      INGREDIENT,
      TOOL,
      WATER_SOURCE,
      WATER_CONTAINER,
      STATION,
      STORAGE;
   }
}
