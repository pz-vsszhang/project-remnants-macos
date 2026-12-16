package npcfw.safehouse;

import java.util.Locale;
import zombie.inventory.InventoryItem;
import zombie.scripting.objects.ItemTag;

public final class SafehouseMaterialRole {
   public static final String MATERIALS = "MATERIALS";
   public static final String MATERIALS_GENERAL = "MATERIALS_GENERAL";
   public static final String MATERIALS_WOOD = "MATERIALS_WOOD";
   public static final String MATERIALS_FASTENERS = "MATERIALS_FASTENERS";
   public static final String MATERIALS_METAL = "MATERIALS_METAL";
   public static final String MATERIALS_ELECTRICAL = "MATERIALS_ELECTRICAL";
   public static final String MATERIALS_TEXTILE = "MATERIALS_TEXTILE";
   public static final String MATERIALS_ADHESIVE = "MATERIALS_ADHESIVE";
   public static final String MATERIALS_MASONRY = "MATERIALS_MASONRY";
   public static final String MATERIALS_PAINT = "MATERIALS_PAINT";
   public static final String MATERIALS_FUEL = "MATERIALS_FUEL";

   private SafehouseMaterialRole() {
   }

   public static String storageRoleFor(InventoryItem var0) {
      if (var0 == null) {
         return null;
      } else if (var0.hasTag(ItemTag.GLUE) || var0.hasTag(ItemTag.EPOXY) || var0.hasTag(ItemTag.TAPE) || var0.hasTag(ItemTag.FIBERGLASS_TAPE)) {
         return "MATERIALS_ADHESIVE";
      } else if (var0.hasTag(ItemTag.THREAD) || var0.hasTag(ItemTag.HEAVY_THREAD) || var0.hasTag(ItemTag.BINDING) || var0.hasTag(ItemTag.INFERIOR_BINDING)) {
         return "MATERIALS_TEXTILE";
      } else if (!var0.hasTag(ItemTag.INGOT)
         && !var0.hasTag(ItemTag.IRON_MATERIAL)
         && !var0.hasTag(ItemTag.STEEL_MATERIAL)
         && !var0.hasTag(ItemTag.METAL_PIECE)
         && !var0.hasTag(ItemTag.TOOL_HEAD)) {
         String var1 = itemText(var0);
         if (isFuel(var1)) {
            return "MATERIALS_FUEL";
         } else if (isPaint(var1)) {
            return "MATERIALS_PAINT";
         } else if (isAdhesive(var1)) {
            return "MATERIALS_ADHESIVE";
         } else if (isElectrical(var1)) {
            return "MATERIALS_ELECTRICAL";
         } else if (isTextile(var1)) {
            return "MATERIALS_TEXTILE";
         } else if (isFastener(var1)) {
            return "MATERIALS_FASTENERS";
         } else if (isMetal(var1)) {
            return "MATERIALS_METAL";
         } else if (isMasonry(var1)) {
            return "MATERIALS_MASONRY";
         } else if (isWood(var1)) {
            return "MATERIALS_WOOD";
         } else {
            return !isMaterialCandidate(var1) && !safeLower(var0.getDisplayCategory()).startsWith("material") ? null : "MATERIALS_GENERAL";
         }
      } else {
         return "MATERIALS_METAL";
      }
   }

   public static boolean isMaterialStorageRole(String var0) {
      String var1 = normalize(var0);
      return "MATERIALS".equals(var1)
         || "MATERIALS_GENERAL".equals(var1)
         || "MATERIALS_WOOD".equals(var1)
         || "MATERIALS_FASTENERS".equals(var1)
         || "MATERIALS_METAL".equals(var1)
         || "MATERIALS_ELECTRICAL".equals(var1)
         || "MATERIALS_TEXTILE".equals(var1)
         || "MATERIALS_ADHESIVE".equals(var1)
         || "MATERIALS_MASONRY".equals(var1)
         || "MATERIALS_PAINT".equals(var1)
         || "MATERIALS_FUEL".equals(var1);
   }

   public static boolean isSpecificMaterialRole(String var0) {
      String var1 = normalize(var0);
      return "MATERIALS_WOOD".equals(var1)
         || "MATERIALS_FASTENERS".equals(var1)
         || "MATERIALS_METAL".equals(var1)
         || "MATERIALS_ELECTRICAL".equals(var1)
         || "MATERIALS_TEXTILE".equals(var1)
         || "MATERIALS_ADHESIVE".equals(var1)
         || "MATERIALS_MASONRY".equals(var1)
         || "MATERIALS_PAINT".equals(var1)
         || "MATERIALS_FUEL".equals(var1);
   }

   public static String normalize(String var0) {
      return var0 != null ? var0.trim().toUpperCase(Locale.ROOT) : "";
   }

   private static boolean isMaterialCandidate(String var0) {
      return containsAny(
         var0,
         "material",
         "plank",
         "log",
         "nails",
         "screws",
         "scrap",
         "sheetmetal",
         "metal",
         "wire",
         "thread",
         "twine",
         "rope",
         "ducttape",
         "glue",
         "concrete",
         "plaster",
         "clay",
         "paint"
      );
   }

   private static boolean isWood(String var0) {
      return containsAny(
         var0,
         "base.log",
         "base.logstacks",
         "base.plank",
         "base.largeplank",
         "firewood",
         "treebranch",
         "woodenstick",
         "wooden_stick",
         "smallhandle",
         "longhandle",
         "woodhandle",
         "handle",
         "twigs",
         "twig",
         "branch",
         "lumber"
      );
   }

   private static boolean isFastener(String var0) {
      return containsAny(var0, "nails", "nailsbox", "nailscarton", "screws", "screwsbox", "screwscarton", "hinge", "doorknob", "barbedwire", "wirestack");
   }

   private static boolean isMetal(String var0) {
      return containsAny(
         var0,
         "scrapmetal",
         "sheetmetal",
         "smallsheetmetal",
         "metalbar",
         "metalpipe",
         "iron",
         "steel",
         "copper",
         "brass",
         "aluminum",
         "goldscrap",
         "silverscrap",
         "ironore",
         "copperore",
         "orechunk",
         "ingot",
         "bloom",
         "metalpiece",
         "metal sheet",
         "metal tube",
         "toolhead",
         "hammerhead",
         "axehead",
         "blade",
         "sawblade",
         "weldingrods",
         "railroadspike",
         "drawplate",
         "hacksawblade"
      );
   }

   private static boolean isElectrical(String var0) {
      return containsAny(var0, "electronicscrap", "electricwire", "lightbulb", "motionsensor", "trigger", "receiver", "radioreceiver", "amplifier", "timer");
   }

   private static boolean isTextile(String var0) {
      return containsAny(
         var0,
         "thread",
         "twine",
         "rope",
         "sheetrope",
         "denim",
         "leatherstrip",
         "rippedsheets",
         "cloth",
         "fabricroll",
         "fabric",
         "yarn",
         "burlap",
         "leather_crude",
         "cowleather",
         "sheepleather",
         "rabbitleather",
         "deerleather",
         "pigleather",
         "calfleather",
         "lamb leather",
         "leatherhide"
      );
   }

   private static boolean isAdhesive(String var0) {
      return containsAny(var0, "ducttape", "scotchtape", "fiberglasstape", "glue", "woodglue", "epoxy", "adhesive");
   }

   private static boolean isMasonry(String var0) {
      return containsAny(
         var0,
         "concrete",
         "plaster",
         "sandbag",
         "gravelbag",
         "gravel",
         "sand",
         "clay",
         "ceramic",
         "crucible",
         "stone",
         "flatstone",
         "glasspanel",
         "lanternglass",
         "glass pane",
         "bucketplaster",
         "bucketconcrete",
         "bucketclaycement"
      );
   }

   private static boolean isPaint(String var0) {
      return containsAny(var0, "paint", "spraypaint");
   }

   private static boolean isFuel(String var0) {
      return containsAny(var0, "charcoal", "coke", "propanetank", "propane_refill", "petrolcan", "gascan", "lighterfluid", "firewood", "twigs");
   }

   private static String itemText(InventoryItem var0) {
      StringBuilder var1 = new StringBuilder();
      append(var1, "fulltype=" + safeLower(var0.getFullType()));
      append(var1, "type=" + safeLower(var0.getType()));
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
