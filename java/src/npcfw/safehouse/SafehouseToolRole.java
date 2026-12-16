package npcfw.safehouse;

import java.util.Locale;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.scripting.objects.ItemTag;

public final class SafehouseToolRole {
   public static final String TOOLS = "TOOLS";
   public static final String TOOLS_GENERAL = "TOOLS_GENERAL";
   public static final String TOOLS_BUILDING = "TOOLS_BUILDING";
   public static final String TOOLS_MECHANICS = "TOOLS_MECHANICS";
   public static final String TOOLS_METALWORK = "TOOLS_METALWORK";
   public static final String TOOLS_FARMING = "TOOLS_FARMING";
   public static final String TOOLS_COOKING = "TOOLS_COOKING";
   public static final String TOOLS_TAILORING = "TOOLS_TAILORING";

   private SafehouseToolRole() {
   }

   public static String storageRoleFor(InventoryItem var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = taggedToolRole(var0);
         if (var1 != null) {
            return var1;
         } else {
            String var2 = itemText(var0);
            if (hasDisplayCategory(var2, "gardening") || hasDisplayCategory(var2, "gardeningweapon")) {
               return "TOOLS_FARMING";
            } else if (hasDisplayCategory(var2, "vehiclemaintenanceweapon")) {
               return "TOOLS_MECHANICS";
            } else if (!hasDisplayCategory(var2, "cooking") && !hasDisplayCategory(var2, "cookingweapon")) {
               if (!(var0 instanceof HandWeapon) || !hasDisplayCategory(var2, "weaponcrafted") && !hasDisplayCategory(var2, "sportsweapon")) {
                  if (isCookingTool(var2)) {
                     return "TOOLS_COOKING";
                  } else if (isTailoringTool(var2)) {
                     return "TOOLS_TAILORING";
                  } else if (isMetalworkingTool(var2)) {
                     return "TOOLS_METALWORK";
                  } else if (isFarmingTool(var2)) {
                     return "TOOLS_FARMING";
                  } else if (isBuildingTool(var2)) {
                     return "TOOLS_BUILDING";
                  } else if (isMechanicsTool(var2)) {
                     return "TOOLS_MECHANICS";
                  } else {
                     return isGeneralTool(var2) ? "TOOLS_GENERAL" : null;
                  }
               } else {
                  return null;
               }
            } else {
               return "TOOLS_COOKING";
            }
         }
      }
   }

   public static boolean isToolStorageRole(String var0) {
      String var1 = normalize(var0);
      return "TOOLS".equals(var1)
         || "TOOLS_GENERAL".equals(var1)
         || "TOOLS_BUILDING".equals(var1)
         || "TOOLS_MECHANICS".equals(var1)
         || "TOOLS_METALWORK".equals(var1)
         || "TOOLS_FARMING".equals(var1)
         || "TOOLS_COOKING".equals(var1)
         || "TOOLS_TAILORING".equals(var1);
   }

   public static boolean isSpecificToolRole(String var0) {
      String var1 = normalize(var0);
      return "TOOLS_BUILDING".equals(var1)
         || "TOOLS_MECHANICS".equals(var1)
         || "TOOLS_METALWORK".equals(var1)
         || "TOOLS_FARMING".equals(var1)
         || "TOOLS_COOKING".equals(var1)
         || "TOOLS_TAILORING".equals(var1);
   }

   public static String normalize(String var0) {
      return var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "";
   }

   private static String taggedToolRole(InventoryItem var0) {
      if (hasAnyTag(
         var0,
         ItemTag.CHOP_TREE,
         ItemTag.DIG_GRAVE,
         ItemTag.DIG_PLOW,
         ItemTag.DIG_WORMS,
         ItemTag.CUT_PLANT,
         ItemTag.HAND_SCYTHE,
         ItemTag.SCYTHE,
         ItemTag.PICK_AXE,
         ItemTag.REMOVE_STUMP,
         ItemTag.FLESHING_TOOL,
         ItemTag.SHEAR
      )) {
         return "TOOLS_FARMING";
      } else if (hasAnyTag(
         var0,
         ItemTag.HAMMER,
         ItemTag.HAMMER_STONE,
         ItemTag.BALL_PEEN_HAMMER,
         ItemTag.SAW,
         ItemTag.SMALL_SAW,
         ItemTag.CRUDE_SAW,
         ItemTag.SCREWDRIVER,
         ItemTag.CARPENTRY_CHISEL,
         ItemTag.PLASTER_TROWEL,
         ItemTag.MASONS_TROWEL,
         ItemTag.MASONS_CHISEL,
         ItemTag.DRILL_WOOD,
         ItemTag.DRILL_WOOD_POOR,
         ItemTag.PAINTBRUSH
      )) {
         return "TOOLS_BUILDING";
      } else if (hasAnyTag(
         var0,
         ItemTag.WRENCH,
         ItemTag.PIPE_WRENCH,
         ItemTag.LUG_WRENCH,
         ItemTag.CROWBAR,
         ItemTag.PRY_BAR,
         ItemTag.BOLT_CUTTERS,
         ItemTag.VISE_GRIPS,
         ItemTag.SIPHON_GAS
      )) {
         return "TOOLS_MECHANICS";
      } else if (hasAnyTag(
         var0,
         ItemTag.BLOW_TORCH,
         ItemTag.SHEET_METAL_SNIPS,
         ItemTag.METALWORKING_PLIERS,
         ItemTag.METALWORKING_CHISEL,
         ItemTag.METALWORKING_PUNCH,
         ItemTag.SMITHING_HAMMER,
         ItemTag.TONGS,
         ItemTag.CRUDE_TONGS,
         ItemTag.FILE,
         ItemTag.SMALL_FILES,
         ItemTag.HEADING_TOOL,
         ItemTag.SMALL_PUNCH,
         ItemTag.LIGHT_METAL_SNIPS,
         ItemTag.CLUB_HAMMER,
         ItemTag.MALLET,
         ItemTag.WHETSTONE,
         ItemTag.DRILL_METAL
      )) {
         return "TOOLS_METALWORK";
      } else if (hasAnyTag(
         var0,
         ItemTag.CAN_OPENER,
         ItemTag.BOTTLE_OPENER,
         ItemTag.CORKSCREW,
         ItemTag.MEAT_CLEAVER,
         ItemTag.BUTCHER_ANIMAL,
         ItemTag.FORK,
         ItemTag.SPOON,
         ItemTag.ROLLING_PIN,
         ItemTag.PIZZA_CUTTER,
         ItemTag.GRATER,
         ItemTag.MIXING_UTENSIL
      )) {
         return "TOOLS_COOKING";
      } else if (hasAnyTag(var0, ItemTag.AWL, ItemTag.SEWING_NEEDLE, ItemTag.KNITTING_NEEDLES, ItemTag.THIMBLE, ItemTag.SCISSORS)) {
         return "TOOLS_TAILORING";
      } else {
         return hasAnyTag(var0, ItemTag.CLAY_TOOL, ItemTag.KNAPPING_TOOL, ItemTag.PLIERS) ? "TOOLS_GENERAL" : null;
      }
   }

   private static boolean hasAnyTag(InventoryItem var0, ItemTag... var1) {
      for (ItemTag var5 : var1) {
         if (var0.hasTag(var5)) {
            return true;
         }
      }

      return false;
   }

   private static boolean isBuildingTool(String var0) {
      return containsAny(
         var0,
         "base.hammer",
         "base.hammerforged",
         "base.hammerstone",
         "base.ballpeenhammer",
         "base.ballpeenhammerforged",
         "base.saw",
         "base.gardensaw",
         "base.crudesaw",
         "base.smallsaw",
         "base.saw_flint",
         "base.screwdriver",
         "base.screwdriver_old",
         "base.screwdriver_improvised",
         "carpentrychisel",
         "plastertrowel",
         "masonstrowel",
         "masonstrowel_wood",
         "paintbrush",
         "paintbrushcrafted",
         "measuringtape"
      );
   }

   private static boolean isMechanicsTool(String var0) {
      return containsAny(
         var0,
         "base.wrench",
         "base.pipewrench",
         "base.lugwrench",
         "base.jack",
         "base.tirepump",
         "base.ratchet",
         "base.crowbar",
         "base.crowbarforged",
         "base.boltcutters",
         "visegrips"
      );
   }

   private static boolean isMetalworkingTool(String var0) {
      return containsAny(
         var0,
         "blowtorch",
         "weldingmask",
         "sheetmetalsnips",
         "metalworkingpliers",
         "metalworkingchisel",
         "metalworkingpunch",
         "smithinghammer",
         "anvil",
         "benchvise",
         "tongs",
         "bellows",
         "handdrill",
         "olddrill",
         "stonedrill",
         "file",
         "smallfileset",
         "punchset",
         "headingtool",
         "whetstone",
         "clubhammer",
         "woodenmallet"
      );
   }

   private static boolean isFarmingTool(String var0) {
      return containsAny(
         var0,
         "base.axe",
         "base.axe_old",
         "base.woodaxe",
         "base.handaxe",
         "base.handaxe_old",
         "hatchet",
         "pickaxe",
         "sledgehammer",
         "shovel",
         "snowshovel",
         "gardenhoe",
         "gardenfork",
         "rake",
         "scythe",
         "fleshing_tool",
         "sheepshears"
      );
   }

   private static boolean isCookingTool(String var0) {
      return containsAny(
         var0,
         "cookingpot",
         "saucepan",
         "fryingpan",
         "griddlepan",
         "bakingpan",
         "bakingtray",
         "roastingpan",
         "kettle",
         "spatula",
         "tinopener",
         "canopener",
         "kitchenknife",
         "meatcleaver",
         "rollingpin",
         "fork",
         "spoon",
         "bowl",
         "mugl",
         "mugwhite",
         "mugred",
         "mugspiffo"
      );
   }

   private static boolean isTailoringTool(String var0) {
      return containsAny(
         var0, "needle", "needle_bone", "needle_brass", "needle_forged", "knittingneedles", "thimble", "awl", "awl_bone", "awl_stone", "calipers"
      );
   }

   private static boolean isGeneralTool(String var0) {
      return !hasDisplayCategory(var0, "tool") && !hasDisplayCategory(var0, "toolweapon") && !var0.contains("displaycategory=tool")
         ? containsAny(
            var0,
            "multitool",
            "funnel",
            "zipties",
            "bullhorn",
            "rubberhose",
            "loupe",
            "knappingtool",
            "claytool",
            "brush",
            "stonechisel",
            "compassgeometry",
            "fireplacepoker",
            "largehook"
         )
         : true;
   }

   private static boolean hasDisplayCategory(String var0, String var1) {
      if (var0 != null && var1 != null && !var1.isEmpty()) {
         String var2 = "displaycategory=" + var1.toLowerCase(Locale.ROOT);
         return var0.endsWith(var2) || var0.contains(var2 + " ");
      } else {
         return false;
      }
   }

   private static String itemText(InventoryItem var0) {
      StringBuilder var1 = new StringBuilder();
      append(var1, "fulltype=" + safeLower(var0.getFullType()));
      append(var1, "type=" + safeLower(var0.getType()));

      try {
         append(var1, "displaycategory=" + safeLower(var0.getDisplayCategory()));
      } catch (Throwable var3) {
      }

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
         boolean var2 = var0.startsWith("fulltype=");
         int var3 = var0.indexOf(" type=");

         for (String var7 : var1) {
            if (var7 != null && !var7.isEmpty()) {
               if (var2 && var0.startsWith(var7, 9)) {
                  return true;
               }

               for (int var8 = var3; var8 >= 0; var8 = var0.indexOf(" type=", var8 + 1)) {
                  if (var0.startsWith(var7, var8 + 6)) {
                     return true;
                  }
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
