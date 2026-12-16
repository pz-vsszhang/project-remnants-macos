package npcfw.safehouse;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import npcfw.core.NPCTranslation;
import zombie.ZomboidFileSystem;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.Literature;
import zombie.scripting.ScriptManager;
import zombie.scripting.objects.Item;

public final class StorageAssignmentAudit {
   private static final String REPORT_NAME = "NPCFW_storage_assignment_audit.tsv";

   private StorageAssignmentAudit() {
   }

   public static String run() {
      try {
         if (ScriptManager.instance == null) {
            return NPCTranslation.text("IGUI_NPCFW_StorageAudit_ScriptsNotLoaded", "Storage audit failed: scripts are not loaded");
         } else {
            ArrayList<Item> var0 = ScriptManager.instance.getAllItems();
            if (var0 == null) {
               return NPCTranslation.text("IGUI_NPCFW_StorageAudit_NoItemScripts", "Storage audit failed: no item scripts found");
            } else {
               ArrayList var19 = new ArrayList();
               ArrayList var2 = new ArrayList();
               ArrayList var3 = new ArrayList();
               ArrayList var4 = new ArrayList();
               TreeMap<Object, Integer> var5 = new TreeMap();

               for (Item var7 : var0) {
                  if (var7 != null) {
                     String var8 = safe(var7.getFullName());

                     try {
                        InventoryItem var9 = InventoryItemFactory.CreateItem(var8);
                        if (var9 == null) {
                           var3.add(failedRow(var7, "factory returned null"));
                        } else {
                           String var10 = SafehouseHaulerJob.classifyRole(var9);
                           String var11 = SafehouseToolRole.storageRoleFor(var9);
                           String var12 = SafehouseEquipmentRole.storageRoleFor(var9);
                           String var13 = hardIssue(var9, var10, var11, var12);
                           String var14 = row(var7, var9, var10, var11, var12, var13);
                           var5.merge(var10, 1, Integer::sum);
                           if (!var13.isEmpty()) {
                              var19.add(var14);
                           } else if ("GENERAL".equals(var10)) {
                              var2.add(var14);
                           } else {
                              var4.add(var14);
                           }
                        }
                     } catch (Throwable var16) {
                        var3.add(failedRow(var7, var16.getClass().getSimpleName() + ": " + safe(var16.getMessage())));
                     }
                  }
               }

               Collections.sort(var19);
               Collections.sort(var2);
               Collections.sort(var3);
               Collections.sort(var4);
               Path var20 = reportPath();
               Files.createDirectories(var20.getParent());

               try (BufferedWriter var21 = Files.newBufferedWriter(var20, StandardCharsets.UTF_8)) {
                  var21.write("# Project Remnants storage assignment audit\n");
                  var21.write("# loaded=" + var0.size() + " suspicious=" + var19.size() + " review=" + var2.size() + " failed=" + var3.size() + "\n");
                  var21.write("# role-counts=" + var5 + "\n");
                  var21.write("# " + customFilterSummary() + "\n");
                  var21.write(
                     "status\tfullType\tdisplayName\truntimeClass\tcategory\tdisplayCategory\ttoolRole\tequipmentRole\tassignedRole\thidden\tobsolete\tissue\n"
                  );
                  writeRows(var21, "SUSPICIOUS", var19);
                  writeRows(var21, "REVIEW", var2);
                  writeRows(var21, "CREATE_FAILED", var3);
                  writeRows(var21, "OK", var4);
               }

               String var22 = NPCTranslation.text(
                  "IGUI_NPCFW_StorageAudit_Summary",
                  "Storage audit: %1 loaded, %2 suspicious, %3 review, %4 failed; %5",
                  var0.size(),
                  var19.size(),
                  var2.size(),
                  var3.size(),
                  var20
               );
               DebugLog.log("[NPCFW] " + var22);
               return var22;
            }
         }
      } catch (Throwable var18) {
         String var1 = NPCTranslation.text(
            "IGUI_NPCFW_StorageAudit_Failed", "Storage audit failed: %1: %2", var18.getClass().getSimpleName(), safe(var18.getMessage())
         );
         DebugLog.log("[NPCFW] " + var1);
         return var1;
      }
   }

   private static String customFilterSummary() {
      try {
         FactionBase var0 = SafehouseManager.getInstance().getPlayerBase();
         if (var0 != null && !var0.storageAssignments.isEmpty()) {
            StringBuilder var1 = new StringBuilder("custom-item-filters=");
            int var2 = 0;

            for (FactionBase.StorageAssignment var4 : var0.storageAssignments) {
               if (SafehouseStorageAccess.hasItemFilter(var4)) {
                  if (var2 > 0) {
                     var1.append(" | ");
                  }

                  var1.append(var4.key).append('=').append(var4.filterMode).append(':').append(var4.itemTypes);
                  var2++;
               }
            }

            return var2 == 0 ? "custom-item-filters=none" : var1.toString();
         } else {
            return "custom-item-filters=none";
         }
      } catch (Throwable var5) {
         return "custom-item-filters=unavailable";
      }
   }

   private static String hardIssue(InventoryItem var0, String var1, String var2, String var3) {
      if (var1.equals(SafehouseSupplyRole.storageRoleFor(var0))) {
         return "";
      } else {
         if (var0 instanceof HandWeapon) {
            HandWeapon var4 = (HandWeapon)var0;
            if (!var4.isRanged() && var2 != null && var1.startsWith("WEAPONS")) {
               return "melee-capable tool routed as weapon; expected " + var2;
            }

            if (var4.isRanged() && !"WEAPONS_FIREARMS".equals(var1)) {
               return "ranged weapon not routed to firearms";
            }

            if (!var4.isRanged() && var2 == null && !"WEAPONS_MELEE".equals(var1)) {
               return "non-tool melee weapon not routed to melee weapons";
            }
         }

         if (var3 != null
            && !var3.equals(var1)
            && (!(var0 instanceof InventoryContainer) || SafehouseEquipmentRole.isWearableBag(var0))
            && !(var0 instanceof Clothing)) {
            return "equipment role mismatch; expected " + var3;
         } else if (var0 instanceof Food && !SafehouseFoodRole.isFoodStorageRole(var1) && !"FARMING_SEEDS".equals(var1) && !"TRASH".equals(var1)) {
            return "food not routed to food storage";
         } else {
            return var0 instanceof Literature && !"BOOKS".equals(var1) && !"FARMING_SEEDS".equals(var1) && !"TRASH".equals(var1)
               ? "literature not routed to books"
               : "";
         }
      }
   }

   private static String row(Item var0, InventoryItem var1, String var2, String var3, String var4, String var5) {
      return join(
         var0.getFullName(),
         var0.getDisplayName(),
         var1.getClass().getSimpleName(),
         var1.getCategory(),
         var1.getDisplayCategory(),
         var3,
         var4,
         var2,
         var0.isHidden(),
         var0.getObsolete(),
         var5
      );
   }

   private static String failedRow(Item var0, String var1) {
      return join(var0.getFullName(), var0.getDisplayName(), "", "", var0.getDisplayCategory(), "", "", "", var0.isHidden(), var0.getObsolete(), var1);
   }

   private static void writeRows(BufferedWriter var0, String var1, List<String> var2) throws IOException {
      for (String var4 : var2) {
         var0.write(var1);
         var0.write(9);
         var0.write(var4);
         var0.write(10);
      }
   }

   private static String join(Object... var0) {
      StringBuilder var1 = new StringBuilder();

      for (Object var5 : var0) {
         if (var1.length() > 0) {
            var1.append('\t');
         }

         var1.append(safe(var5));
      }

      return var1.toString();
   }

   private static String safe(Object var0) {
      return var0 != null ? var0.toString().replace('\t', ' ').replace('\r', ' ').replace('\n', ' ') : "";
   }

   private static Path reportPath() {
      String var0 = ZomboidFileSystem.instance != null ? ZomboidFileSystem.instance.getCacheDir() : null;
      return Paths.get(var0 != null && !var0.isEmpty() ? var0 : ".", "NPCFW_storage_assignment_audit.tsv").toAbsolutePath().normalize();
   }
}
