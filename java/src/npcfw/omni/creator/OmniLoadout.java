package npcfw.omni.creator;

import java.util.ArrayList;
import java.util.Locale;
import npcfw.core.IsoNPC;
import npcfw.data.NPCData;
import npcfw.omni.WorldInventory;
import npcfw.safehouse.SafehouseEquipmentRole;
import org.json.JSONObject;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.scripting.objects.ItemBodyLocation;

final class OmniLoadout {
   static ItemBodyLocation wearLocation(InventoryItem var0) {
      return var0.canBeEquipped() != null ? var0.canBeEquipped() : var0.getBodyLocation();
   }

   static void fillAmmo(InventoryItem var0) {
      if (var0 instanceof HandWeapon && ((HandWeapon)var0).isRanged()) {
         HandWeapon var1 = (HandWeapon)var0;
         if (var1.getAmmoType() == null) {
            return;
         }

         int var2 = var1.getMaxAmmo();
         if (var1.usesExternalMagazine()) {
            InventoryItem var3 = InventoryItemFactory.CreateItem(var1.getMagazineType());
            if (var3 == null) {
               throw new IllegalArgumentException("MISSING_ITEM: " + var1.getMagazineType());
            }

            var2 = var3.getMaxAmmo();
            var1.setContainsClip(true);
         }

         var1.setCurrentAmmoCount(Math.max(0, var2));
         var1.setRoundChambered(var2 > 0 && var1.haveChamber());
         var1.setSpentRoundChambered(false);
         var1.setJammed(false);
      } else if ("AMMO_MAGAZINES".equals(SafehouseEquipmentRole.storageRoleFor(var0))) {
         var0.setCurrentAmmoCount(Math.max(0, var0.getMaxAmmo()));
      }
   }

   static void copy(NPCData var0, NPCData var1) {
      var1.inventoryData = var0.inventoryData;
      var1.characterWorldVersion = var0.characterWorldVersion;
      var1.wornLocations = var0.wornLocations;
      var1.wornItemIndexes = var0.wornItemIndexes;
      var1.primaryItemIndex = var0.primaryItemIndex;
      var1.secondaryItemIndex = var0.secondaryItemIndex;
   }

   static boolean appearanceItem(InventoryItem var0) {
      ItemBodyLocation var1 = var0.getBodyLocation();
      return var1 != null && var1.toString().toLowerCase(Locale.ROOT).startsWith("spncc:");
   }

   static void keepAppearance(IsoNPC var0, IsoNPC var1) {
      for (InventoryItem var3 : new ArrayList<>(WorldInventory.items(var1.getInventory()))) {
         if (appearanceItem(var3)) {
            unequip(var1, var3);
            var3.getContainer().Remove(var3);
         }
      }

      for (InventoryItem var5 : new ArrayList<>(WorldInventory.items(var0.getInventory()))) {
         if (appearanceItem(var5)) {
            var5.getContainer().Remove(var5);
            var1.getInventory().AddItem(var5);
         }
      }

      var0.getWornItems().forEach(var1x -> {
         if (appearanceItem(var1x.getItem())) {
            var1.getWornItems().setItem(var1x.getLocation(), var1x.getItem());
         }
      });
      var1.onWornItemsChanged();
      var1.getInventory().setDrawDirty(true);
      var1.resetModelNextFrame();
   }

   static InventoryItem find(ItemContainer var0, int var1) {
      InventoryItem var2 = var0.getItemWithIDRecursiv(var1);
      if (var2 == null) {
         throw new IllegalArgumentException("ITEM_NOT_IN_DRAFT");
      } else {
         return var2;
      }
   }

   static void unequip(IsoNPC var0, InventoryItem var1) {
      var0.getWornItems().remove(var1);
      if (var0.getPrimaryHandItem() == var1) {
         var0.setPrimaryHandItem(null);
      }

      if (var0.getSecondaryHandItem() == var1) {
         var0.setSecondaryHandItem(null);
      }

      var0.getAttachedItems().remove(var1);
   }

   static void checkMove(InventoryItem var0, ItemContainer var1) {
      ItemContainer var2 = var1;

      while (var2 != null) {
         InventoryItem var3 = var2.getContainingItem();
         if (var3 == var0) {
            throw new IllegalArgumentException("BAG_CANNOT_CONTAIN_ITSELF");
         }

         var2 = var3 == null ? null : var3.getContainer();
      }
   }

   static void edit(IsoNPC var0, JSONObject var1) {
      ItemContainer var2 = var0.getInventory();
      ItemContainer var3 = var2;
      int var4 = var1.optInt("bag", -1);
      if (var4 != -1) {
         InventoryItem var5 = find(var2, var4);
         if (!(var5 instanceof InventoryContainer)) {
            throw new IllegalArgumentException("CONTAINER_REQUIRED");
         }

         var3 = ((InventoryContainer)var5).getInventory();
      }

      String var11 = var1.getString("action");
      if (var11.equals("ADD")) {
         int var6 = var1.optInt("count", 1);
         if (var6 < 1 || var6 > 1000 || WorldInventory.items(var2).size() + var6 > 4096) {
            throw new IllegalArgumentException("INVALID_QUANTITY");
         }

         for (int var7 = 0; var7 < var6; var7++) {
            InventoryItem var8 = InventoryItemFactory.CreateItem(var1.getString("type"));
            if (var8 == null) {
               throw new IllegalArgumentException("MISSING_ITEM");
            }

            fillAmmo(var8);
            var3.AddItem(var8);
         }
      } else {
         ArrayList<InventoryItem> var12 = new ArrayList();

         for (Object var15 : var1.getJSONArray("ids")) {
            var12.add(find(var2, ((Number)var15).intValue()));
         }

         for (InventoryItem var16 : var12) {
            switch (var11) {
               case "MOVE":
                  if (var16.getContainer() != var3) {
                     checkMove(var16, var3);
                     unequip(var0, var16);
                     var16.getContainer().Remove(var16);
                     var3.AddItem(var16);
                  }
                  break;
               case "REMOVE":
                  if (var16 instanceof InventoryContainer && !((InventoryContainer)var16).getInventory().isEmpty()) {
                     throw new IllegalArgumentException("EMPTY_BAG_BEFORE_REMOVING");
                  }

                  unequip(var0, var16);
                  var16.getContainer().Remove(var16);
                  break;
               case "UNEQUIP":
                  unequip(var0, var16);
                  break;
               case "WEAR":
               case "PRIMARY":
               case "SECONDARY":
               case "BOTH":
                  if (var11.equals("WEAR") && wearLocation(var16) == null) {
                     throw new IllegalArgumentException("ITEM_CANNOT_BE_WORN");
                  }

                  if (var16.getContainer() != var2) {
                     var16.getContainer().Remove(var16);
                     var2.AddItem(var16);
                  }

                  if (var11.equals("WEAR")) {
                     unequip(var0, var16);
                     var0.setWornItem(wearLocation(var16), var16);
                  } else {
                     unequip(var0, var16);
                     if (!var11.equals("SECONDARY")) {
                        var0.setPrimaryHandItem(var16);
                     }

                     if (!var11.equals("PRIMARY")) {
                        var0.setSecondaryHandItem(var16);
                     }
                  }
                  break;
               default:
                  throw new IllegalArgumentException("INVALID_INVENTORY_ACTION");
            }
         }
      }

      WorldInventory.items(var2);
      var0.onWornItemsChanged();
      var2.setDrawDirty(true);
      var0.resetModelNextFrame();
   }
}
