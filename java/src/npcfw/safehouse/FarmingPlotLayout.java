package npcfw.safehouse;

import java.util.Locale;

public final class FarmingPlotLayout {
   public static final String EAST_WEST = "EAST_WEST";
   public static final String NORTH_SOUTH = "NORTH_SOUTH";
   public static final String CLASSIC_ROWS = "CLASSIC_ROWS";
   public static final String DISEASE_SPACING = "DISEASE_SPACING";
   public static final String TEND_EXISTING = "TEND_EXISTING";

   private FarmingPlotLayout() {
   }

   public static String orientation(FactionBase.FarmingArea var0) {
      return var0 == null ? "EAST_WEST" : orientation(var0.minX, var0.minY, var0.maxX, var0.maxY);
   }

   public static String orientation(int var0, int var1, int var2, int var3) {
      int var4 = Math.abs(var2 - var0) + 1;
      int var5 = Math.abs(var3 - var1) + 1;
      return var4 >= var5 ? "EAST_WEST" : "NORTH_SOUTH";
   }

   public static String normalizeMode(String var0) {
      String var1 = var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "";
      if ("DISEASE_SPACING".equals(var1)) {
         return "DISEASE_SPACING";
      } else {
         return "TEND_EXISTING".equals(var1) ? "TEND_EXISTING" : "CLASSIC_ROWS";
      }
   }

   public static boolean contains(FactionBase.FarmingArea var0, int var1, int var2, int var3) {
      return var0 != null && var3 == var0.z && var1 >= var0.minX && var1 <= var0.maxX && var2 >= var0.minY && var2 <= var0.maxY;
   }

   public static boolean allowsNewFurrows(FactionBase.FarmingArea var0) {
      return var0 != null && !"TEND_EXISTING".equals(normalizeMode(var0.layoutMode));
   }

   public static boolean isPlantingTile(FactionBase.FarmingArea var0, int var1, int var2, int var3) {
      if (!contains(var0, var1, var2, var3) || !allowsNewFurrows(var0)) {
         return false;
      } else if ("DISEASE_SPACING".equals(normalizeMode(var0.layoutMode))) {
         return Math.floorMod(var1 - var0.minX, 2) == 0 && Math.floorMod(var2 - var0.minY, 2) == 0;
      } else {
         return "EAST_WEST".equals(orientation(var0)) ? Math.floorMod(var2 - var0.minY, 2) == 0 : Math.floorMod(var1 - var0.minX, 2) == 0;
      }
   }

   public static boolean isManagedPlotTile(FactionBase.FarmingArea var0, int var1, int var2, int var3) {
      return !contains(var0, var1, var2, var3) ? false : "TEND_EXISTING".equals(normalizeMode(var0.layoutMode)) || isPlantingTile(var0, var1, var2, var3);
   }

   public static int plantingTileCount(FactionBase.FarmingArea var0) {
      if (var0 == null) {
         return 0;
      } else {
         int var1 = Math.max(0, var0.maxX - var0.minX + 1);
         int var2 = Math.max(0, var0.maxY - var0.minY + 1);
         String var3 = normalizeMode(var0.layoutMode);
         if ("TEND_EXISTING".equals(var3)) {
            return 0;
         } else if ("DISEASE_SPACING".equals(var3)) {
            return (var1 + 1) / 2 * ((var2 + 1) / 2);
         } else {
            return "EAST_WEST".equals(orientation(var0)) ? var1 * ((var2 + 1) / 2) : var2 * ((var1 + 1) / 2);
         }
      }
   }

   public static int accessTileCount(FactionBase.FarmingArea var0) {
      if (var0 == null) {
         return 0;
      } else {
         long var1 = var0.tileCount();
         return (int)Math.max(0L, Math.min(2147483647L, var1 - plantingTileCount(var0)));
      }
   }
}
