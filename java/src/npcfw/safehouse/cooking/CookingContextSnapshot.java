package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCTranslation;
import npcfw.inventory.NPCContainerAccess;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.tasks.NPCMoveTargets;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoObject;

public final class CookingContextSnapshot {
   public final IsoNPC npc;
   public final FactionBase base;
   public final long capturedAtMs;
   public final List<CookingContextSnapshot.ContainerRef> containers;
   public final List<CookingContextSnapshot.ItemRef> items;
   public final List<CookingContextSnapshot.StationRef> stations;
   public final List<CookingContextSnapshot.WaterSourceRef> waterSources;
   public final int foodStorageCount;
   public final int toolStorageCount;
   public final float waterAvailableAmount;
   public final String cookBlockedReason;
   private final IdentityHashMap<ItemContainer, CookingContextSnapshot.ContainerRef> containersByIdentity;
   private final IdentityHashMap<InventoryItem, CookingContextSnapshot.ItemRef> itemsByIdentity;

   private CookingContextSnapshot(
      IsoNPC var1,
      FactionBase var2,
      long var3,
      ArrayList<CookingContextSnapshot.ContainerRef> var5,
      ArrayList<CookingContextSnapshot.ItemRef> var6,
      ArrayList<CookingContextSnapshot.StationRef> var7,
      ArrayList<CookingContextSnapshot.WaterSourceRef> var8,
      int var9,
      int var10,
      String var11
   ) {
      this.npc = var1;
      this.base = var2;
      this.capturedAtMs = var3;
      this.containers = Collections.unmodifiableList(new ArrayList<>(var5));
      this.items = Collections.unmodifiableList(new ArrayList<>(var6));
      this.stations = Collections.unmodifiableList(new ArrayList<>(var7));
      this.waterSources = Collections.unmodifiableList(new ArrayList<>(var8));
      this.foodStorageCount = Math.max(0, var9);
      this.toolStorageCount = Math.max(0, var10);
      float var12 = 0.0F;

      for (CookingContextSnapshot.WaterSourceRef var14 : var8) {
         if (var14 != null && var14.point != null) {
            var12 += var14.availableAmount;
         }
      }

      this.waterAvailableAmount = Math.max(0.0F, var12);
      this.cookBlockedReason = var11 != null ? var11 : "";
      this.containersByIdentity = new IdentityHashMap<>();

      for (CookingContextSnapshot.ContainerRef var17 : var5) {
         this.containersByIdentity.put(var17.container, var17);
      }

      this.itemsByIdentity = new IdentityHashMap<>();

      for (CookingContextSnapshot.ItemRef var18 : var6) {
         this.itemsByIdentity.put(var18.item, var18);
      }
   }

   public static CookingContextSnapshot capture(IsoNPC var0, FactionBase var1, CookingContextSnapshot.ReservationView var2, long var3) {
      return capture(var0, var1, var2, var3, null);
   }

   static CookingContextSnapshot capture(
      IsoNPC var0, FactionBase var1, CookingContextSnapshot.ReservationView var2, long var3, IdentityHashMap<InventoryItem, Boolean> var5
   ) {
      ArrayList var6 = new ArrayList();
      ArrayList var7 = new ArrayList();
      ArrayList var8 = new ArrayList();
      ArrayList var9 = new ArrayList();
      IdentityHashMap var10 = new IdentityHashMap();
      IdentityHashMap var11 = new IdentityHashMap();
      int var12 = 0;
      int var13 = 0;
      if (var0 != null && var0.getInventory() != null) {
         addContainerTree(var0, var0.getInventory(), null, CookingContextSnapshot.ContainerKind.INVENTORY, var2, var3, var6, var7, var10, var11, 0);
      }

      if (var1 != null && var1.storageAssignments != null) {
         for (FactionBase.StorageAssignment var15 : var1.storageAssignments) {
            if (var15 != null) {
               ItemContainer var16 = SafehouseStorageAccess.resolveStorage(var15);
               boolean var17 = SafehouseStorageAccess.hasAnyFoodRole(var15);
               boolean var18 = SafehouseStorageAccess.acceptsRole(var15, "TOOLS_COOKING");
               boolean var19 = SafehouseStorageAccess.hasRole(var15, "COOKING");
               if (var19) {
                  var8.add(stationRef(var0, var15, var16, var5));
               }

               if (var16 != null && SafehouseStorageAccess.allowsTaking(var15)) {
                  if (var17) {
                     var12++;
                     addContainerTree(var0, var16, var15, CookingContextSnapshot.ContainerKind.FOOD_STORAGE, var2, var3, var6, var7, var10, var11, 0);
                  }

                  if (var18) {
                     var13++;
                     addContainerTree(var0, var16, var15, CookingContextSnapshot.ContainerKind.TOOL_STORAGE, var2, var3, var6, var7, var10, var11, 0);
                  }
               }
            }
         }
      }

      if (var1 != null && var1.waterSources != null) {
         for (FactionBase.WaterSourceAssignment var22 : var1.waterSources) {
            if (SafehouseWaterSourceAccess.allows(var22, SafehouseWaterSourceAccess.Usage.COOKING)) {
               IsoObject var23 = SafehouseWaterSourceAccess.resolveSource(var22);
               if (var23 != null) {
                  NPCMoveTargets.Point var24 = var0 != null ? NPCContainerAccess.bestObjectInteractionPoint(var0, var23) : null;
                  float var25 = 0.0F;

                  try {
                     var25 = Math.max(0.0F, var23.getFluidAmount());
                  } catch (Throwable var20) {
                  }

                  var9.add(new CookingContextSnapshot.WaterSourceRef(var22, var23, var24, var25));
               }
            }
         }
      }

      return new CookingContextSnapshot(var0, var1, var3, var6, var7, var8, var9, var12, var13, cookBlockedReason(var0, var1));
   }

   public boolean cookAvailable() {
      return this.cookBlockedReason.isEmpty();
   }

   private static String cookBlockedReason(IsoNPC var0, FactionBase var1) {
      if (var0 == null || var0.getNPCData() == null) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_CookNpcUnavailable", "Cook NPC unavailable.");
      } else if (!NPCManager.isBaseResident(var0.getNPCData())) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_CookNotAssignedToSafehouse", "Cook is not assigned to the safehouse.");
      } else if (SafehouseJob.fromString(var0.getNPCData().safehouseJob) != SafehouseJob.COOK) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_NpcNotAssignedAsCook", "NPC is not assigned as cook.");
      } else if (var0.isDead() || var0.isAsleep() || var0.getVehicle() != null) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_CookUnavailable", "Cook is unavailable.");
      } else {
         return var1 == null ? NPCTranslation.text("IGUI_NPCFW_Cooking_ClaimSafehouseFirst", "Claim a safehouse first.") : "";
      }
   }

   public CookingContextSnapshot.ContainerRef container(InventoryItem var1) {
      return var1 != null ? this.containersByIdentity.get(var1.getContainer()) : null;
   }

   public CookingContextSnapshot.ItemRef item(InventoryItem var1) {
      return var1 != null ? this.itemsByIdentity.get(var1) : null;
   }

   public List<ItemContainer> itemContainers() {
      ArrayList var1 = new ArrayList();

      for (CookingContextSnapshot.ContainerRef var3 : this.containers) {
         if (var3.container != null) {
            var1.add(var3.container);
         }
      }

      return var1;
   }

   public boolean hasUsableWaterSource() {
      for (CookingContextSnapshot.WaterSourceRef var2 : this.waterSources) {
         if (var2 != null && var2.object != null && var2.point != null && var2.availableAmount > 0.001F) {
            return true;
         }
      }

      return false;
   }

   public boolean hasUsableStation() {
      for (CookingContextSnapshot.StationRef var2 : this.stations) {
         if (var2 != null && usableForPlanning(var2.state)) {
            return true;
         }
      }

      return false;
   }

   static boolean usableForPlanning(CookingContextSnapshot.StationState var0) {
      return var0 == CookingContextSnapshot.StationState.AVAILABLE || var0 == CookingContextSnapshot.StationState.BUSY;
   }

   public String stationBlockedReason() {
      ArrayList var1 = new ArrayList();

      for (CookingContextSnapshot.StationRef var3 : this.stations) {
         if (var3 != null) {
            var1.add(var3.state);
         }
      }

      return stationBlockedReasonFor(var1);
   }

   public static String stationBlockedReasonFor(List<CookingContextSnapshot.StationState> var0) {
      if (var0 != null && !var0.isEmpty()) {
         boolean var1 = false;
         boolean var2 = false;
         boolean var3 = false;
         boolean var4 = false;
         boolean var5 = false;

         for (CookingContextSnapshot.StationState var7 : var0) {
            if (var7 != null) {
               var1 |= var7 == CookingContextSnapshot.StationState.PLAYER_OPENED;
               var2 |= var7 == CookingContextSnapshot.StationState.BUSY;
               var3 |= var7 == CookingContextSnapshot.StationState.FULL;
               var4 |= var7 == CookingContextSnapshot.StationState.INACCESSIBLE;
               var5 |= var7 == CookingContextSnapshot.StationState.INVALID;
            }
         }

         if (var1) {
            return NPCTranslation.text("IGUI_NPCFW_Cooking_StationOpenByPlayer", "Cooking station is open by a player.");
         } else if (var2) {
            return NPCTranslation.text("IGUI_NPCFW_Cooking_StationBusy", "Cooking station is busy.");
         } else if (var3) {
            return NPCTranslation.text("IGUI_NPCFW_Cooking_StationFull", "Cooking station is full.");
         } else if (var4) {
            return NPCTranslation.text("IGUI_NPCFW_Cooking_StationInaccessible", "Cooking station is inaccessible.");
         } else {
            return var5
               ? NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedStationInvalid", "Assigned cooking station is invalid.")
               : NPCTranslation.text("IGUI_NPCFW_Cooking_StationUnavailable", "Cooking station unavailable.");
         }
      } else {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_NoAssignedStation", "No assigned cooking station.");
      }
   }

   public static String reservationKey(FactionBase.StorageAssignment var0, ItemContainer var1, InventoryItem var2) {
      return var2 != null && var0 != null
         ? "recipe:" + SafehouseStorageAccess.storageKey(var0) + ":" + safe(var2.getFullType()).toLowerCase() + ":" + System.identityHashCode(var2)
         : null;
   }

   private static void addContainerTree(
      IsoNPC var0,
      ItemContainer var1,
      FactionBase.StorageAssignment var2,
      CookingContextSnapshot.ContainerKind var3,
      CookingContextSnapshot.ReservationView var4,
      long var5,
      ArrayList<CookingContextSnapshot.ContainerRef> var7,
      ArrayList<CookingContextSnapshot.ItemRef> var8,
      IdentityHashMap<ItemContainer, CookingContextSnapshot.ContainerRef> var9,
      IdentityHashMap<InventoryItem, Boolean> var10,
      int var11
   ) {
      if (var1 != null && var11 <= 6) {
         CookingContextSnapshot.ContainerRef var12 = (CookingContextSnapshot.ContainerRef)var9.get(var1);
         CookingContextSnapshot.ContainerRef var13 = var12;
         if (var12 == null) {
            NPCMoveTargets.Point var14 = var3 == CookingContextSnapshot.ContainerKind.INVENTORY
               ? null
               : NPCContainerAccess.bestContainerInteractionPoint(var0, var1);
            var13 = new CookingContextSnapshot.ContainerRef(var1, var2, var3, var14);
            var9.put(var1, var13);
            var7.add(var13);
         }

         if (var1.getItems() != null) {
            for (InventoryItem var15 : new ArrayList<>(var1.getItems())) {
               if (var15 != null && var15.getContainer() == var1) {
                  if (!var10.containsKey(var15)) {
                     String var16 = reservationKey(var2, var1, var15);
                     boolean var17 = var16 != null && var4 != null && var4.isReservedByOther(var0, var16, var5);
                     var8.add(new CookingContextSnapshot.ItemRef(var15, var13, var16, var17));
                     var10.put(var15, Boolean.TRUE);
                  }

                  if (var15 instanceof InventoryContainer) {
                     ItemContainer var19 = ((InventoryContainer)var15).getInventory();
                     addContainerTree(var0, var19, var2, var3, var4, var5, var7, var8, var9, var10, var11 + 1);
                  }
               }
            }
         }
      }
   }

   private static CookingContextSnapshot.StationRef stationRef(
      IsoNPC var0, FactionBase.StorageAssignment var1, ItemContainer var2, IdentityHashMap<InventoryItem, Boolean> var3
   ) {
      if (!isCookingStation(var2)) {
         return new CookingContextSnapshot.StationRef(var1, var2, null, CookingContextSnapshot.StationState.INVALID);
      } else {
         NPCMoveTargets.Point var4 = NPCContainerAccess.bestContainerInteractionPoint(var0, var2);
         if (var4 == null) {
            return new CookingContextSnapshot.StationRef(var1, var2, null, CookingContextSnapshot.StationState.INACCESSIBLE);
         } else if (isPlayerOpened(var2)) {
            return new CookingContextSnapshot.StationRef(var1, var2, var4, CookingContextSnapshot.StationState.PLAYER_OPENED);
         } else if (CookingStationSafety.availableTo(var2, var0) && CookingStationSafety.canStart(var2)) {
            boolean var5 = containsOwnedStationItem(var2, var3);
            if (hasForeignCookingWork(var2, var3)) {
               return new CookingContextSnapshot.StationRef(var1, var2, var4, CookingContextSnapshot.StationState.BUSY);
            } else {
               try {
                  float var6 = var2.getCapacityWeight() - ownedStationWeight(var2, var3);
                  if (var5 && var6 + 0.001F >= var2.getEffectiveCapacity(var0) || !var5 && var2.isFull(var0)) {
                     return new CookingContextSnapshot.StationRef(var1, var2, var4, CookingContextSnapshot.StationState.FULL);
                  }
               } catch (Throwable var7) {
               }

               return new CookingContextSnapshot.StationRef(var1, var2, var4, CookingContextSnapshot.StationState.AVAILABLE);
            }
         } else {
            return new CookingContextSnapshot.StationRef(var1, var2, var4, CookingContextSnapshot.StationState.BUSY);
         }
      }
   }

   public static boolean isCookingStation(ItemContainer var0) {
      return CookingStationSafety.isCookingStation(var0);
   }

   private static boolean hasForeignCookingWork(ItemContainer var0, IdentityHashMap<InventoryItem, Boolean> var1) {
      if (var0 != null && var0.getItems() != null) {
         for (InventoryItem var3 : new ArrayList<>(var0.getItems())) {
            if (var3 instanceof Food && var3.getContainer() == var0 && (var1 == null || !var1.containsKey(var3))) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean containsOwnedStationItem(ItemContainer var0, IdentityHashMap<InventoryItem, Boolean> var1) {
      if (var0 != null && var0.getItems() != null && var1 != null && !var1.isEmpty()) {
         for (InventoryItem var3 : new ArrayList<>(var0.getItems())) {
            if (var3 != null && var3.getContainer() == var0 && var1.containsKey(var3)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static float ownedStationWeight(ItemContainer var0, IdentityHashMap<InventoryItem, Boolean> var1) {
      if (var0 != null && var0.getItems() != null && var1 != null && !var1.isEmpty()) {
         float var2 = 0.0F;

         for (InventoryItem var4 : new ArrayList<>(var0.getItems())) {
            if (var4 != null && var4.getContainer() == var0 && var1.containsKey(var4)) {
               try {
                  var2 += Math.max(0.0F, var4.getActualWeight());
               } catch (Throwable var6) {
               }
            }
         }

         return var2;
      } else {
         return 0.0F;
      }
   }

   public static boolean isPlayerOpened(ItemContainer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (LuaManager.env == null || LuaManager.thread == null || LuaManager.caller == null) {
               return false;
            }

            Object var1 = LuaManager.env.rawget("getPlayerLoot");
            if (var1 == null) {
               return false;
            }

            for (int var2 = 0; var2 < 4; var2++) {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var1, (double)var2);
               if (var3 != null && var3.isSuccess() && var3.size() > 0) {
                  Object var4 = var3.get(0);
                  if (var4 instanceof KahluaTable) {
                     KahluaTable var5 = (KahluaTable)var4;
                     if (luaVisible(var5)) {
                        Object var6 = var5.rawget("inventoryPane");
                        if (var6 instanceof KahluaTable && ((KahluaTable)var6).rawget("inventory") == var0) {
                           return true;
                        }
                     }
                  }
               }
            }
         } catch (Throwable var7) {
         }

         return false;
      }
   }

   private static boolean luaVisible(KahluaTable var0) {
      Object var1 = var0.rawget("visible");
      if (var1 instanceof Boolean && !(Boolean)var1) {
         return false;
      } else {
         Object var2 = var0.rawget("isReallyVisible");
         if (var2 == null) {
            return !(var1 instanceof Boolean) || (Boolean)var1;
         } else {
            try {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var0);
               return var3 != null && var3.isSuccess() && var3.size() > 0 && Boolean.TRUE.equals(var3.get(0));
            } catch (Throwable var4) {
               return false;
            }
         }
      }
   }

   private static String safe(String var0) {
      return var0 != null ? var0 : "";
   }

   public static enum ContainerKind {
      INVENTORY,
      FOOD_STORAGE,
      TOOL_STORAGE;
   }

   public static final class ContainerRef {
      public final ItemContainer container;
      public final FactionBase.StorageAssignment storage;
      public final CookingContextSnapshot.ContainerKind kind;
      public final NPCMoveTargets.Point interactionPoint;

      ContainerRef(ItemContainer var1, FactionBase.StorageAssignment var2, CookingContextSnapshot.ContainerKind var3, NPCMoveTargets.Point var4) {
         this.container = var1;
         this.storage = var2;
         this.kind = var3;
         this.interactionPoint = var4;
      }

      public boolean isInventory() {
         return this.kind == CookingContextSnapshot.ContainerKind.INVENTORY;
      }
   }

   public static final class ItemRef {
      public final InventoryItem item;
      public final CookingContextSnapshot.ContainerRef container;
      public final String reservationKey;
      public final boolean reservedByOther;

      ItemRef(InventoryItem var1, CookingContextSnapshot.ContainerRef var2, String var3, boolean var4) {
         this.item = var1;
         this.container = var2;
         this.reservationKey = var3;
         this.reservedByOther = var4;
      }
   }

   public interface ReservationView {
      boolean isReservedByOther(IsoNPC var1, String var2, long var3);
   }

   public static final class StationRef {
      public final FactionBase.StorageAssignment storage;
      public final ItemContainer container;
      public final NPCMoveTargets.Point point;
      public final CookingContextSnapshot.StationState state;

      StationRef(FactionBase.StorageAssignment var1, ItemContainer var2, NPCMoveTargets.Point var3, CookingContextSnapshot.StationState var4) {
         this.storage = var1;
         this.container = var2;
         this.point = var3;
         this.state = var4;
      }
   }

   public static enum StationState {
      AVAILABLE,
      BUSY,
      FULL,
      INACCESSIBLE,
      PLAYER_OPENED,
      INVALID;
   }

   public static final class WaterSourceRef {
      public final FactionBase.WaterSourceAssignment assignment;
      public final IsoObject object;
      public final NPCMoveTargets.Point point;
      public final float availableAmount;

      WaterSourceRef(FactionBase.WaterSourceAssignment var1, IsoObject var2, NPCMoveTargets.Point var3, float var4) {
         this.assignment = var1;
         this.object = var2;
         this.point = var3;
         this.availableAmount = Math.max(0.0F, var4);
      }
   }
}
