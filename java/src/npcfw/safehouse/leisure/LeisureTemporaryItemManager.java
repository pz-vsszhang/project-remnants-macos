package npcfw.safehouse.leisure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicLong;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import se.krka.kahlua.vm.KahluaTable;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoWorldInventoryObject;

public final class LeisureTemporaryItemManager {
   static final String TEMP_MARKER = "NPCFW_TEMP_LEISURE_ITEM";
   static final String TOKEN_MARKER = "NPCFW_TEMP_LEISURE_TOKEN";
   static final String OWNER_MARKER = "NPCFW_TEMP_LEISURE_OWNER";
   static final String ACTIVITY_MARKER = "NPCFW_TEMP_LEISURE_ACTIVITY";
   static final String PURPOSE_MARKER = "NPCFW_TEMP_LEISURE_PURPOSE";
   private static final AtomicLong NEXT_TOKEN = new AtomicLong();
   private static final IdentityHashMap<InventoryItem, LeisureTemporaryItemManager.TrackedItem> TRACKED = new IdentityHashMap<>();

   private LeisureTemporaryItemManager() {
   }

   public static String begin(IsoNPC var0, SafehouseLeisureSelector.Activity var1) {
      String var2 = ownerKey(var0);
      if (var0 != null && !var2.isEmpty() && var1 != null) {
         long var3 = NEXT_TOKEN.incrementAndGet();
         return var2 + ":" + var1.name() + ":" + Long.toUnsignedString(System.nanoTime()) + ":" + var3;
      } else {
         return null;
      }
   }

   public static synchronized InventoryItem spawn(IsoNPC var0, String var1, SafehouseLeisureSelector.Activity var2, String var3, String var4) {
      if (var0 != null && var0.getInventory() != null && var1 != null && !var1.trim().isEmpty() && var2 != null && var4 != null && !var4.trim().isEmpty()) {
         String var5 = ownerKey(var0);
         if (var5.isEmpty()) {
            return null;
         } else {
            InventoryItem var6 = null;

            try {
               var6 = InventoryItemFactory.CreateItem(var4.trim());
               if (var6 == null) {
                  return null;
               } else {
                  tag(var6, var1, var5, var2.name(), var3);
                  InventoryItem var7 = var0.getInventory().AddItem(var6);
                  if (var7 != null) {
                     var6 = var7;
                  }

                  tag(var6, var1, var5, var2.name(), var3);
                  TRACKED.put(var6, new LeisureTemporaryItemManager.TrackedItem(var1, var5, var2.name(), clean(var3)));
                  var0.getInventory().setDrawDirty(true);
                  return var6;
               }
            } catch (Throwable var8) {
               if (var6 != null) {
                  deleteItem(var6);
               }

               DebugLog.log("[NPCFW] Temporary leisure item spawn failed type=" + var4 + " reason=" + var8.getMessage());
               return null;
            }
         }
      } else {
         return null;
      }
   }

   public static synchronized boolean register(IsoNPC var0, InventoryItem var1, String var2, SafehouseLeisureSelector.Activity var3, String var4) {
      if (var0 != null && var1 != null && var2 != null && !var2.trim().isEmpty() && var3 != null) {
         String var5 = ownerKey(var0);
         if (var5.isEmpty()) {
            return false;
         } else {
            tag(var1, var2, var5, var3.name(), var4);
            TRACKED.put(var1, new LeisureTemporaryItemManager.TrackedItem(var2, var5, var3.name(), clean(var4)));
            return true;
         }
      } else {
         return false;
      }
   }

   public static synchronized int cleanupToken(String var0, String var1) {
      String var2 = clean(var0);
      return var2.isEmpty() ? 0 : cleanupMatching(null, var2, var1);
   }

   public static synchronized int cleanupOwner(IsoNPC var0, String var1) {
      return cleanupOwner(ownerKey(var0), var1);
   }

   public static synchronized int cleanupOwner(String var0, String var1) {
      String var2 = clean(var0);
      return var2.isEmpty() ? 0 : cleanupMatching(var2, null, var1);
   }

   public static synchronized int cleanupAll(String var0) {
      int var1 = 0;

      for (InventoryItem var3 : new ArrayList<>(TRACKED.keySet())) {
         deleteItem(var3);
         TRACKED.remove(var3);
         var1++;
      }

      logCleanup(var1, var0);
      return var1;
   }

   public static synchronized int sweepLoadedState() {
      cleanupAll("pre-load registry reset");
      Set var0 = Collections.newSetFromMap(new IdentityHashMap());
      int var1 = 0;

      try {
         for (IsoPlayer var3 : IsoPlayer.getPlayers()) {
            if (var3 != null) {
               var1 += sweepContainer(var3.getInventory(), var0);
            }
         }
      } catch (Throwable var9) {
      }

      try {
         for (IsoNPC var12 : NPCManager.getInstance().getPhasedInNPCs()) {
            if (var12 != null) {
               var1 += sweepContainer(var12.getInventory(), var0);
            }
         }
      } catch (Throwable var8) {
      }

      FactionBase var11 = null;

      try {
         var11 = SafehouseManager.getInstance().getPlayerBase();
      } catch (Throwable var7) {
      }

      if (var11 != null) {
         for (FactionBase.StorageAssignment var4 : var11.storageAssignments) {
            try {
               var1 += sweepContainer(SafehouseStorageAccess.resolveStorage(var4), var0);
            } catch (Throwable var6) {
            }
         }

         var1 += sweepLoadedSafehouse(var11, var0);
      }

      logCleanup(var1, "load sweep");
      return var1;
   }

   public static boolean isTemporary(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            Object var1 = var0.getModData().rawget("NPCFW_TEMP_LEISURE_ITEM");
            return Boolean.TRUE.equals(var1) || "true".equalsIgnoreCase(String.valueOf(var1));
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static synchronized int trackedCount() {
      return TRACKED.size();
   }

   public static synchronized boolean hasTrackedItems(IsoNPC var0) {
      String var1 = ownerKey(var0);
      if (var1.isEmpty()) {
         return false;
      } else {
         for (LeisureTemporaryItemManager.TrackedItem var3 : TRACKED.values()) {
            if (var3 != null && var1.equals(var3.owner)) {
               return true;
            }
         }

         return false;
      }
   }

   private static int cleanupMatching(String var0, String var1, String var2) {
      int var3 = 0;

      for (Entry var5 : new ArrayList<>(TRACKED.entrySet())) {
         LeisureTemporaryItemManager.TrackedItem var6 = (LeisureTemporaryItemManager.TrackedItem)var5.getValue();
         if (var6 != null && (var0 == null || var0.equals(var6.owner)) && (var1 == null || var1.equals(var6.token))) {
            deleteItem((InventoryItem)var5.getKey());
            TRACKED.remove(var5.getKey());
            var3++;
         }
      }

      logCleanup(var3, var2);
      return var3;
   }

   private static int sweepLoadedSafehouse(FactionBase var0, Set<ItemContainer> var1) {
      IsoCell var2;
      try {
         var2 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      } catch (Throwable var17) {
         return 0;
      }

      if (var2 != null && var0.areas != null) {
         int var3 = 0;
         HashSet var4 = new HashSet();
         int var5 = Math.min(var0.minZ, var0.maxZ);
         int var6 = Math.max(var0.minZ, var0.maxZ);

         for (FactionBase.Area var8 : var0.areas) {
            if (var8 != null) {
               for (int var9 = var5; var9 <= var6; var9++) {
                  for (int var10 = var8.minY; var10 <= var8.maxY; var10++) {
                     for (int var11 = var8.minX; var11 <= var8.maxX; var11++) {
                        String var12 = var11 + ":" + var10 + ":" + var9;
                        if (var4.add(var12)) {
                           IsoGridSquare var13 = var2.getGridSquare(var11, var10, var9);
                           if (var13 != null) {
                              try {
                                 for (IsoObject var15 : var13.getObjects()) {
                                    if (var15 != null) {
                                       for (int var16 = 0; var16 < var15.getContainerCount(); var16++) {
                                          var3 += sweepContainer(var15.getContainerByIndex(var16), var1);
                                       }
                                    }
                                 }
                              } catch (Throwable var19) {
                              }

                              try {
                                 for (IsoWorldInventoryObject var21 : new ArrayList<>(var13.getWorldObjects())) {
                                    InventoryItem var22 = var21 != null ? var21.getItem() : null;
                                    if (isTemporary(var22)) {
                                       deleteItem(var22);
                                       TRACKED.remove(var22);
                                       var3++;
                                    }
                                 }
                              } catch (Throwable var18) {
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return var3;
      } else {
         return 0;
      }
   }

   private static int sweepContainer(ItemContainer var0, Set<ItemContainer> var1) {
      if (var0 != null && var1.add(var0) && var0.getItems() != null) {
         int var2 = 0;

         for (InventoryItem var4 : new ArrayList<>(var0.getItems())) {
            if (var4 != null) {
               if (isTemporary(var4)) {
                  deleteItem(var4);
                  TRACKED.remove(var4);
                  var2++;
               } else if (var4 instanceof InventoryContainer) {
                  var2 += sweepContainer(((InventoryContainer)var4).getItemContainer(), var1);
               }
            }
         }

         return var2;
      } else {
         return 0;
      }
   }

   private static void deleteItem(InventoryItem var0) {
      if (var0 != null) {
         detachEquipment(var0);

         try {
            ItemContainer var1 = var0.getContainer();
            if (var1 != null) {
               var1.Remove(var0);
               var1.setDrawDirty(true);
            }
         } catch (Throwable var4) {
         }

         try {
            IsoWorldInventoryObject var5 = var0.getWorldItem();
            if (var5 != null) {
               var5.removeFromWorld();
               var5.removeFromSquare();
               var0.setWorldItem(null);
            }
         } catch (Throwable var3) {
         }

         try {
            var0.setContainer(null);
         } catch (Throwable var2) {
         }
      }
   }

   private static void detachEquipment(InventoryItem var0) {
      try {
         IsoGameCharacter var1 = var0.getEquipParent();
         if (var1 != null) {
            detachEquipment(var1, var0);
         }
      } catch (Throwable var3) {
      }

      try {
         for (IsoPlayer var2 : IsoPlayer.getPlayers()) {
            if (var2 != null && var2.isEquipped(var0)) {
               detachEquipment(var2, var0);
            }
         }
      } catch (Throwable var4) {
      }
   }

   private static void detachEquipment(IsoGameCharacter var0, InventoryItem var1) {
      try {
         var0.removeFromHands(var1);
      } catch (Throwable var6) {
      }

      try {
         var0.removeWornItem(var1);
      } catch (Throwable var5) {
      }

      try {
         var0.removeAttachedItem(var1);
      } catch (Throwable var4) {
      }

      try {
         var0.onWornItemsChanged();
      } catch (Throwable var3) {
      }
   }

   private static void tag(InventoryItem var0, String var1, String var2, String var3, String var4) {
      KahluaTable var5 = var0.getModData();
      var5.rawset("NPCFW_TEMP_LEISURE_ITEM", Boolean.TRUE);
      var5.rawset("NPCFW_TEMP_LEISURE_TOKEN", clean(var1));
      var5.rawset("NPCFW_TEMP_LEISURE_OWNER", clean(var2));
      var5.rawset("NPCFW_TEMP_LEISURE_ACTIVITY", clean(var3));
      var5.rawset("NPCFW_TEMP_LEISURE_PURPOSE", clean(var4));
   }

   private static String ownerKey(IsoNPC var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            if (var0.getNPCData() != null && var0.getNPCData().npcId != null) {
               return var0.getNPCData().npcId.trim();
            } else {
               String var1 = var0.getNPCId();
               return var1 != null ? var1.trim() : "";
            }
         } catch (Throwable var2) {
            return "";
         }
      }
   }

   private static String clean(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   private static void logCleanup(int var0, String var1) {
      if (var0 > 0) {
         DebugLog.log("[NPCFW] Removed " + var0 + " temporary leisure item(s) reason=" + clean(var1));
      }
   }

   private static final class TrackedItem {
      final String token;
      final String owner;
      final String activity;
      final String purpose;

      TrackedItem(String var1, String var2, String var3, String var4) {
         this.token = var1;
         this.owner = var2;
         this.activity = var3;
         this.purpose = var4;
      }
   }
}
