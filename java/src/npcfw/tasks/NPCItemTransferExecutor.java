package npcfw.tasks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.core.IsoNPC;
import npcfw.core.LootPacking;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NavGrid;
import npcfw.omni.WorldTransfers;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.cooking.CookingStationSafety;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.core.Translator;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.objects.IsoWorldInventoryObject;

public class NPCItemTransferExecutor implements NPCTaskExecutor {
   public static final String TASK_TYPE = "TransferItem";
   private static final String MODE_PICKUP_WORLD = "pickupWorld";
   private static final String MODE_TAKE_CONTAINER = "takeContainer";
   private static final String MODE_TAKE_CHARACTER = "takeCharacter";
   private static final String MODE_STORE_CONTAINER = "storeContainer";
   private static final String MODE_STORE_COOKING_STATION = "storeCookingStation";
   private static final String MODE_GIVE_CHARACTER = "giveCharacter";
   private static final String MODE_PLACE_FLOOR = "placeFloor";
   private static final String KEY_MODE = "transfer.mode";
   private static final String KEY_ITEM = "transfer.item";
   private static final String KEY_ITEMS = "transfer.items";
   private static final String KEY_WORLD_OBJECT = "transfer.worldObject";
   private static final String KEY_SOURCE_CONTAINER = "transfer.sourceContainer";
   private static final String KEY_DEST_CONTAINER = "transfer.destContainer";
   private static final String KEY_DONOR = "transfer.donor";
   private static final String KEY_RECIPIENT = "transfer.recipient";
   private static final String KEY_AMOUNT = "transfer.amount";
   private static final String KEY_STARTED = "transfer.started";
   private static final String KEY_LOOP_SOUND = "transfer.loopSound";
   private static final String KEY_ACTION = "transfer.action";
   private static final String KEY_HANDS_SAVED = "transfer.handsSaved";
   private static final String KEY_PRIMARY_ITEM = "transfer.primaryItem";
   private static final String KEY_SECONDARY_ITEM = "transfer.secondaryItem";
   private static final String KEY_FLOOR_SQUARE = "transfer.floorSquare";
   private static final String KEY_FLOOR_X_OFFSET = "transfer.floorXOffset";
   private static final String KEY_FLOOR_Y_OFFSET = "transfer.floorYOffset";
   private static final String KEY_FLOOR_Z_OFFSET = "transfer.floorZOffset";
   private static final String KEY_FLOOR_ROTATION = "transfer.floorRotation";
   private static final String KEY_ALLOW_OVER_CAPACITY = "transfer.allowOverCapacity";
   private static final String KEY_REQUIRE_ASSIGNED_STORAGE = "transfer.requireAssignedStorage";
   private static final String KEY_FAILURE = "transfer.failure";
   private static final float MIN_DURATION = 0.45F;
   private static final float MAX_DURATION = 2.25F;
   private static final float ACTION_TICKS_PER_SECOND = 60.0F;
   private static final float GIVE_DISTANCE_SQ = 3.0625F;
   private static final float FLOOR_CAPACITY = 50.0F;
   private static final float MIN_FLOOR_OFFSET = 0.05F;
   private static final float MAX_FLOOR_OFFSET = 0.95F;

   @Override
   public String getTaskType() {
      return "TransferItem";
   }

   public static NPCTask pickupWorld(IsoWorldInventoryObject var0, InventoryItem var1) {
      return pickupWorld(var0, var1, false);
   }

   public static NPCTask pickupWorld(IsoWorldInventoryObject var0, InventoryItem var1, boolean var2) {
      NPCTask var3 = new NPCTask("TransferItem");
      var3.setExtra("transfer.mode", "pickupWorld");
      var3.setExtra("transfer.worldObject", var0);
      var3.setExtra("transfer.item", var1);
      var3.setExtra("transfer.allowOverCapacity", var2);
      var3.duration = transferDuration(var1, true);
      return var3;
   }

   public static NPCTask takeFromContainer(InventoryItem var0, ItemContainer var1) {
      return takeFromContainer(var0, var1, 0);
   }

   public static NPCTask takeFromContainer(InventoryItem var0, ItemContainer var1, int var2) {
      NPCTask var3 = new NPCTask("TransferItem");
      var3.setExtra("transfer.mode", "takeContainer");
      var3.setExtra("transfer.item", var0);
      var3.setExtra("transfer.sourceContainer", var1);
      var3.setExtra("transfer.amount", var2);
      var3.duration = transferDuration(var0, false);
      return var3;
   }

   public static NPCTask takeFromContainer(List<InventoryItem> var0, ItemContainer var1) {
      ArrayList var2 = new ArrayList();
      if (var0 != null) {
         for (InventoryItem var4 : var0) {
            if (var4 != null && !var2.contains(var4)) {
               var2.add(var4);
            }
         }
      }

      NPCTask var5 = new NPCTask("TransferItem");
      var5.setExtra("transfer.mode", "takeContainer");
      var5.setExtra("transfer.items", var2);
      var5.setExtra("transfer.item", var2.isEmpty() ? null : var2.get(0));
      var5.setExtra("transfer.sourceContainer", var1);
      var5.duration = transferDuration(var2, false);
      return var5;
   }

   public static NPCTask storeInContainer(InventoryItem var0, ItemContainer var1) {
      NPCTask var2 = new NPCTask("TransferItem");
      var2.setExtra("transfer.mode", "storeContainer");
      var2.setExtra("transfer.item", var0);
      var2.setExtra("transfer.destContainer", var1);
      var2.duration = transferDuration(var0, false);
      return var2;
   }

   public static NPCTask storeInContainer(List<InventoryItem> var0, ItemContainer var1) {
      ArrayList var2 = new ArrayList();
      if (var0 != null) {
         for (InventoryItem var4 : var0) {
            if (var4 != null && !var2.contains(var4)) {
               var2.add(var4);
            }
         }
      }

      NPCTask var5 = new NPCTask("TransferItem");
      var5.setExtra("transfer.mode", "storeContainer");
      var5.setExtra("transfer.items", var2);
      var5.setExtra("transfer.item", var2.isEmpty() ? null : var2.get(0));
      var5.setExtra("transfer.destContainer", var1);
      var5.duration = transferDuration(var2, false);
      return var5;
   }

   public static NPCTask requireAssignedStorage(NPCTask var0) {
      var0.setExtra("transfer.requireAssignedStorage", true);
      return var0;
   }

   public static NPCTask storeInCookingStation(InventoryItem var0, ItemContainer var1) {
      NPCTask var2 = new NPCTask("TransferItem");
      var2.setExtra("transfer.mode", "storeCookingStation");
      var2.setExtra("transfer.item", var0);
      var2.setExtra("transfer.destContainer", var1);
      var2.duration = transferDuration(var0, false);
      return var2;
   }

   public static NPCTask giveToCharacter(InventoryItem var0, IsoGameCharacter var1) {
      NPCTask var2 = new NPCTask("TransferItem");
      var2.setExtra("transfer.mode", "giveCharacter");
      var2.setExtra("transfer.item", var0);
      var2.setExtra("transfer.recipient", var1);
      if (var1 != null) {
         var2.setTarget(var1);
      }

      var2.duration = transferDuration(var0, false);
      return var2;
   }

   public static NPCTask takeFromCharacter(InventoryItem var0, IsoGameCharacter var1, int var2) {
      NPCTask var3 = new NPCTask("TransferItem");
      var3.setExtra("transfer.mode", "takeCharacter");
      var3.setExtra("transfer.item", var0);
      var3.setExtra("transfer.donor", var1);
      var3.setExtra("transfer.amount", var2);
      if (var1 != null) {
         var3.setTarget(var1);
      }

      var3.duration = transferDuration(var0, false);
      return var3;
   }

   public static NPCTask placeOnFloor(InventoryItem var0, IsoGridSquare var1, float var2, float var3, float var4, float var5) {
      return placeOnFloor(var0, var1, var2, var3, var4, var5, 0);
   }

   public static NPCTask placeOnFloor(InventoryItem var0, IsoGridSquare var1, float var2, float var3, float var4, float var5, int var6) {
      NPCTask var7 = new NPCTask("TransferItem");
      var7.setExtra("transfer.mode", "placeFloor");
      var7.setExtra("transfer.item", var0);
      var7.setExtra("transfer.amount", var6);
      var7.setExtra("transfer.floorSquare", var1);
      var7.setExtra("transfer.floorXOffset", floorOffset(var2));
      var7.setExtra("transfer.floorYOffset", floorOffset(var3));
      var7.setExtra("transfer.floorZOffset", finite(var4, 0.0F));
      var7.setExtra("transfer.floorRotation", normalizedRotation(var5));
      var7.duration = transferDuration(var0, false);
      return var7;
   }

   public static boolean isTransferTask(NPCTask var0) {
      return var0 != null && "TransferItem".equals(var0.type);
   }

   public static String failureReason(NPCTask var0) {
      return var0 == null ? "" : var0.getExtraString("transfer.failure", "");
   }

   private boolean invalid(NPCTask var1, String var2, String var3) {
      String var4 = null;

      try {
         var4 = Translator.getTextOrNull("IGUI_NPCFW_Order_" + var2);
      } catch (Throwable var6) {
      }

      var1.setExtra("transfer.failure", var4 == null ? var3 : var4);
      DebugLog.log(
         "[NPCFW] TransferItem blocked: "
            + var2
            + " mode="
            + this.mode(var1)
            + " item="
            + (this.item(var1) == null ? "missing" : this.item(var1).getFullType())
      );
      return false;
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (!this.isValid(var1, var2)) {
         var2.fail();
      } else {
         this.saveHands(var1, var2);
         this.startTransferPresentation(var1, var2);
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      if (!var2.isDone()) {
         if (!this.isValid(var1, var2)) {
            var2.fail();
            this.cleanup(var1, var2, false);
         } else {
            NPCMovementUtil.stopMovement(var1, true);

            try {
               var1.setPerformingAnAction(true);
            } catch (Throwable var5) {
            }

            this.faceTarget(var1, var2);
            this.updateJobDelta(var1, var2);
            if (this.isActionComplete(var2)) {
               if (this.performTransfer(var1, var2)) {
                  var2.complete();
                  this.cleanup(var1, var2, true);
               } else {
                  var2.fail();
                  this.cleanup(var1, var2, false);
               }
            }
         }
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      this.cleanup(var1, var2, false);
   }

   private boolean isValid(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var1.getInventory() != null && var2 != null) {
         InventoryItem var3 = this.item(var2);
         if (var3 == null) {
            return false;
         } else {
            for (InventoryItem var5 : this.items(var2)) {
               if (NPCDirectOrderController.reservedByOther(var1, var5)) {
                  return this.invalid(var2, "ItemChanged", "An item in that order is no longer available.");
               }
            }

            String var11 = this.mode(var2);
            if ("pickupWorld".equals(var11)) {
               IsoWorldInventoryObject var18 = this.worldObject(var2);
               return var18 != null
                  && var18.getItem() == var3
                  && var3.getWorldItem() == var18
                  && var18.getSquare() != null
                  && (Boolean.TRUE.equals(var2.getExtra("transfer.allowOverCapacity")) || var1.getInventory().hasRoomFor(var1, var3))
                  && NPCContainerAccess.canReachWorldItem(var1, var18);
            } else if ("takeContainer".equals(var11)) {
               ItemContainer var17 = this.sourceContainer(var2);
               List<InventoryItem> var19 = this.items(var2);
               if (var17 != null && !var19.isEmpty()) {
                  if (!SafehouseStorageAccess.allowsTaking(SafehouseManager.getInstance().getBaseForNPC(var1), var17)) {
                     return this.invalid(var2, "Protected", "Taking items from that storage is disabled.");
                  } else if (!NPCContainerAccess.canReachContainer(var1, var17)) {
                     return this.invalid(var2, "TransferOutOfReach", "I cannot reach that item or container from here.");
                  } else {
                     for (InventoryItem var22 : var19) {
                        if (var22 != null && var17.contains(var22) && validAmount(var22, this.amount(var2))) {
                           if (!var17.isRemoveItemAllowed(var22)) {
                              return this.invalid(var2, "Protected", "Taking items from that storage is disabled.");
                           }

                           if (!hasRoomForAmount(var1, var22, this.amount(var2))) {
                              return this.invalid(var2, "Full", "I do not have room to carry that.");
                           }

                           Object var9 = var2.getExtra("hauler.sourceStorage");
                           if (!(var9 instanceof FactionBase.StorageAssignment) || !(var1 instanceof IsoNPC)) {
                              continue;
                           }

                           if (!SafehouseHaulerJob.canTakeStored((IsoNPC)var1, (FactionBase.StorageAssignment)var9, var22)) {
                              return false;
                           }

                           if (!CookingStationSafety.isCookingStation(var17)) {
                              continue;
                           }

                           Object var10 = var2.getExtra("hauler.destinationStorage");
                           if (var10 instanceof FactionBase.StorageAssignment
                              && SafehouseStorageAccess.storageCanAccept(
                                 SafehouseStorageAccess.resolveStorage((FactionBase.StorageAssignment)var10), var22, (IsoNPC)var1
                              )) {
                              continue;
                           }

                           return false;
                        }

                        return this.invalid(var2, "ItemChanged", "An item in that order is no longer available.");
                     }

                     if (var2.getExtra("hauler.destinationStorage") instanceof FactionBase.StorageAssignment && CookingStationSafety.isCookingStation(var17)) {
                        ItemContainer var21 = SafehouseStorageAccess.resolveStorage((FactionBase.StorageAssignment)var2.getExtra("hauler.destinationStorage"));
                        float var23 = 0.0F;

                        for (InventoryItem var25 : var19) {
                           var23 += var25.getUnequippedWeight();
                        }

                        if (var21 == null || !var21.hasRoomFor(var1, var23) || !var1.getInventory().hasRoomFor(var1, var23)) {
                           return false;
                        }
                     }

                     return true;
                  }
               } else {
                  return this.invalid(var2, "ItemChanged", "An item in that order is no longer available.");
               }
            } else if ("takeCharacter".equals(var11)) {
               IsoGameCharacter var16 = this.donor(var2);
               return var16 != null
                  && var16 != var1
                  && var16.isAlive()
                  && var16.getInventory() != null
                  && charactersAreAdjacent(var1, var16)
                  && var16.getInventory().getItemWithIDRecursiv(var3.getID()) == var3
                  && var3.getContainer() != null
                  && var3.getContainer().isRemoveItemAllowed(var3)
                  && validAmount(var3, this.amount(var2))
                  && hasRoomForAmount(var1, var3, this.amount(var2));
            } else if ("storeContainer".equals(var11)) {
               ItemContainer var15 = this.destContainer(var2);
               List<InventoryItem> var6 = this.items(var2);
               if (var15 != null && !var6.isEmpty()) {
                  if (!NPCContainerAccess.canReachContainer(var1, var15)) {
                     return this.invalid(var2, "TransferOutOfReach", "I cannot reach that item or container from here.");
                  } else {
                     for (InventoryItem var8 : var6) {
                        if (var8 != null && carried(var1, var2, var8)) {
                           if (isProtectedEquippedItem(var1, var8)) {
                              return this.invalid(var2, "Equipped", "I cannot transfer equipment I am wearing or using.");
                           }

                           if ((
                                 !Boolean.TRUE.equals(var2.getExtra("transfer.requireAssignedStorage"))
                                    || SafehouseStorageAccess.acceptsAssignedItem(SafehouseManager.getInstance().getBaseForNPC(var1), var15, var8)
                              )
                              && var15.isItemAllowed(var8)) {
                              if (!var15.hasRoomFor(var1, var8)) {
                                 return this.invalid(var2, "DeliveryCapacity", "The destination does not have room for that delivery.");
                              }
                              continue;
                           }

                           return this.invalid(var2, "NoDestination", "The destination no longer accepts that item or has no room.");
                        }

                        return this.invalid(var2, "CargoLost", "A carried order item is missing.");
                     }

                     return true;
                  }
               } else {
                  return this.invalid(var2, "StorageMissing", "That container is no longer available.");
               }
            } else if ("storeCookingStation".equals(var11)) {
               ItemContainer var14 = this.destContainer(var2);
               return var14 != null
                  && var3.getContainer() == var1.getInventory()
                  && isCookingStation(var14)
                  && var14.hasRoomFor(var1, var3)
                  && var14.isItemAllowed(var3)
                  && NPCContainerAccess.canReachContainer(var1, var14);
            } else if ("giveCharacter".equals(var11)) {
               IsoGameCharacter var13 = this.recipient(var2);
               return var13 != null
                  && var13 != var1
                  && var13.isAlive()
                  && var13.getInventory() != null
                  && var3.getContainer() == var1.getInventory()
                  && !isProtectedEquippedItem(var1, var3)
                  && var13.getInventory().hasRoomFor(var13, var3)
                  && charactersAreAdjacent(var1, var13);
            } else if (!"placeFloor".equals(var11)) {
               return false;
            } else {
               IsoGridSquare var12 = this.floorSquare(var2);
               return carried(var1, var2, var3)
                  && validAmount(var3, this.amount(var2))
                  && !isProtectedEquippedItem(var1, var3)
                  && canPlaceOnFloor(var1, var12, var3);
            }
         }
      } else {
         return false;
      }
   }

   private static boolean carried(IsoPlayer actor, NPCTask task, InventoryItem item) {
      if (item.getContainer() == actor.getInventory()) return actor.getInventory().contains(item);
      return task.getExtra("haul.cargo") == item && item.getContainer() != null
         && item.getContainer().isRemoveItemAllowed(item)
         && actor.getInventory().getItemWithIDRecursiv(item.getID()) == item;
   }

   private boolean performTransfer(IsoPlayer actor, NPCTask task) {
      // Native transfers expect main inventory. Stage only the exact job item at commit time.
      if (task.getExtra("haul.cargo") instanceof InventoryItem && task.getExtra("haul.cargo") == this.item(task)) {
         InventoryItem item = this.item(task);
         ItemContainer from = item.getContainer();
         if (from != actor.getInventory()) {
            if (!carried(actor, task, item)) return false;
            actor.getInventory().AddItem(item);
            try {
               return transfer(actor, task);
            } finally {
               if (item.getContainer() == actor.getInventory() && item.getWorldItem() == null) from.AddItem(item);
               from.setDrawDirty(true);
            }
         }
      }
      if (!Boolean.TRUE.equals(task.getExtra("loot.pack"))) return transfer(actor, task);
      List<InventoryItem> batch = this.items(task);
      LootPacking plan = LootPacking.plan(actor, batch, this.amount(task));
      if (plan == null) return this.invalid(task, "Full", "I cannot carry that load.");
      if (!transfer(actor, task)) return false;
      plan.stow(batch);
      return true;
   }

   private boolean transfer(IsoPlayer var1, NPCTask var2) {
      String var3 = this.mode(var2);
      InventoryItem var4 = this.item(var2);

      try {
         if ("pickupWorld".equals(var3)) {
            return this.pickupWorld(var1, this.worldObject(var2), var4);
         }

         if ("takeContainer".equals(var3)) {
            boolean var5 = this.items(var2).size() == 1
               ? this.moveContainerToInventory(var1, this.sourceContainer(var2), var4, this.amount(var2))
               : this.moveContainerToInventory(var1, this.sourceContainer(var2), this.items(var2));
            if (var5) {
               CookingStationSafety.clearIfEmpty(this.sourceContainer(var2));
            }

            return var5;
         }

         if ("takeCharacter".equals(var3)) {
            return this.moveCharacterToInventory(var1, var4, this.donor(var2), this.amount(var2));
         }

         if ("storeContainer".equals(var3)) {
            return this.moveInventoryToContainer(var1, this.items(var2), this.destContainer(var2));
         }

         if ("storeCookingStation".equals(var3)) {
            return this.moveInventoryToContainer(var1, var4, this.destContainer(var2));
         }

         if ("giveCharacter".equals(var3)) {
            return this.moveInventoryToCharacter(var1, var4, this.recipient(var2));
         }

         if ("placeFloor".equals(var3)) {
            return this.moveInventoryToFloor(var1, var4, var2);
         }
      } catch (Throwable var6) {
         DebugLog.log("[NPCFW] TransferItem failed: " + var6.getMessage());
      }

      return false;
   }

   private boolean pickupWorld(IsoPlayer var1, IsoWorldInventoryObject var2, InventoryItem var3) {
      if (var2 != null && var3 != null && var1.getInventory() != null) {
         IsoGridSquare var4 = var2.getSquare();
         if (var4 == null) {
            return false;
         } else {
            var4.transmitRemoveItemFromSquare(var2);
            var2.removeFromWorld();
            var2.removeFromSquare();
            var2.setSquare(null);
            var3.setWorldItem(null);
            var3.setJobDelta(0.0F);
            var1.getInventory().AddItem(var3);
            var1.getInventory().setDrawDirty(true);
            this.playCompleteSound(var1, null, var1.getInventory());
            return var3.getContainer() == var1.getInventory();
         }
      } else {
         return false;
      }
   }

   private boolean moveContainerToInventory(IsoPlayer var1, ItemContainer var2, InventoryItem var3) {
      return this.moveContainerToInventory(var1, var2, var3, 0);
   }

   private boolean moveContainerToInventory(IsoPlayer var1, ItemContainer var2, InventoryItem var3, int var4) {
      return var2 != null && var3 != null && var2.contains(var3) && this.splitStack(var2, var3, var4)
         ? this.moveContainerToInventory(var1, var2, Collections.singletonList(var3))
         : false;
   }

   private boolean moveContainerToInventory(IsoPlayer var1, ItemContainer var2, List<InventoryItem> var3) {
      if (var2 != null && var3 != null && !var3.isEmpty() && var1.getInventory() != null) {
         for (InventoryItem var5 : var3) {
            if (var5 == null || !var2.contains(var5)) {
               return false;
            }
         }

         Boolean var7 = WorldTransfers.live(var1, var2, var3, false);
         if (var7 != null) {
            if (!var7) {
               return false;
            }
         } else {
            for (InventoryItem var6 : var3) {
               var2.Remove(var6);
               var1.getInventory().AddItem(var6);
            }
         }

         var2.setDrawDirty(true);
         var2.setHasBeenLooted(true);
         var1.getInventory().setDrawDirty(true);
         this.playCompleteSound(var1, var2, var1.getInventory());

         for (InventoryItem var10 : var3) {
            if (var10.getContainer() != var1.getInventory()) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private boolean moveInventoryToContainer(IsoPlayer var1, InventoryItem var2, ItemContainer var3) {
      return this.moveInventoryToContainer(var1, var2 != null ? Collections.singletonList(var2) : Collections.emptyList(), var3, false);
   }

   private boolean moveInventoryToContainer(IsoPlayer var1, List<InventoryItem> var2, ItemContainer var3) {
      return this.moveInventoryToContainer(var1, var2, var3, true);
   }

   private boolean moveInventoryToContainer(IsoPlayer var1, List<InventoryItem> var2, ItemContainer var3, boolean var4) {
      if (var1 != null && var2 != null && !var2.isEmpty() && var3 != null && var1.getInventory() != null) {
         for (InventoryItem var6 : var2) {
            if (var6 == null
               || var6.getContainer() != var1.getInventory()
               || var4 && isProtectedEquippedItem(var1, var6)
               || !var3.hasRoomFor(var1, var6)
               || !var3.isItemAllowed(var6)) {
               return false;
            }
         }

         Boolean var8 = WorldTransfers.live(var1, var3, var2, true);
         if (var8 != null) {
            if (!var8) {
               return false;
            }
         } else {
            for (InventoryItem var7 : var2) {
               var3.AddItem(var7);
            }
         }

         var1.getInventory().setDrawDirty(true);
         var3.setDrawDirty(true);
         this.playCompleteSound(var1, var1.getInventory(), var3);

         for (InventoryItem var11 : var2) {
            if (var11.getContainer() != var3) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private boolean moveInventoryToCharacter(IsoPlayer var1, InventoryItem var2, IsoGameCharacter var3) {
      if (var1 != null && var2 != null && var3 != null && var1.getInventory() != null && var3.getInventory() != null) {
         if (var2.getContainer() == var1.getInventory() && charactersAreAdjacent(var1, var3)) {
            if (!var3.getInventory().hasRoomFor(var3, var2)) {
               return false;
            } else {
               var3.getInventory().AddItem(var2);
               var1.getInventory().setDrawDirty(true);
               var3.getInventory().setDrawDirty(true);
               this.playCompleteSound(var1, var1.getInventory(), var3.getInventory());
               return var2.getContainer() == var3.getInventory();
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean moveCharacterToInventory(IsoPlayer var1, InventoryItem var2, IsoGameCharacter var3, int var4) {
      if (var1 != null
         && var2 != null
         && var3 != null
         && var3 != var1
         && var1.getInventory() != null
         && var3.getInventory() != null
         && var3.getInventory().getItemWithIDRecursiv(var2.getID()) == var2
         && charactersAreAdjacent(var1, var3)) {
         ItemContainer var5 = var2.getContainer();
         if (var5 != null && this.splitStack(var5, var2, var4)) {
            try {
               if (var3.getPrimaryHandItem() == var2) {
                  var3.setPrimaryHandItem(null);
               }
            } catch (Throwable var10) {
            }

            try {
               if (var3.getSecondaryHandItem() == var2) {
                  var3.setSecondaryHandItem(null);
               }
            } catch (Throwable var9) {
            }

            try {
               var3.removeAttachedItem(var2);
            } catch (Throwable var8) {
            }

            try {
               var3.removeWornItem(var2);
            } catch (Throwable var7) {
            }

            var5.Remove(var2);
            var1.getInventory().AddItem(var2);
            var5.setDrawDirty(true);
            var3.getInventory().setDrawDirty(true);
            var1.getInventory().setDrawDirty(true);
            this.playCompleteSound(var1, var5, var1.getInventory());
            return var2.getContainer() == var1.getInventory();
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean splitStack(ItemContainer var1, InventoryItem var2, int var3) {
      if (!validAmount(var2, var3)) {
         return false;
      } else {
         int var4 = Math.max(1, var2.getCount());
         if (var3 > 0 && var3 != var4) {
            InventoryItem var5 = var2.createCloneItem();
            if (var5 == null) {
               return false;
            } else {
               var2.setCount(var3);
               var5.setCount(var4 - var3);
               var1.AddItem(var5);
               return true;
            }
         } else {
            return true;
         }
      }
   }

   private static boolean validAmount(InventoryItem var0, int var1) {
      return var0 != null && var1 >= 0 && (var1 == 0 || var1 <= Math.max(1, var0.getCount()));
   }

   private static boolean hasRoomForAmount(IsoPlayer var0, InventoryItem var1, int var2) {
      if (var0 != null && var1 != null && var0.getInventory() != null && validAmount(var1, var2)) {
         int var3 = Math.max(1, var1.getCount());
         if (var2 > 0 && var2 != var3) {
            float var4 = Math.max(0.0F, var1.getUnequippedWeight()) * var2 / var3;
            return var0.getInventory().getCapacityWeight() + var4 <= var0.getInventory().getEffectiveCapacity(var0);
         } else {
            return var0.getInventory().hasRoomFor(var0, var1);
         }
      } else {
         return false;
      }
   }

   private boolean moveInventoryToFloor(IsoPlayer var1, InventoryItem var2, NPCTask var3) {
      if (var1 != null && var2 != null && var3 != null && var1.getInventory() != null) {
         IsoGridSquare var4 = this.floorSquare(var3);
         if (var2.getContainer() == var1.getInventory()
            && var1.getInventory().contains(var2)
            && !isProtectedEquippedItem(var1, var2)
            && canPlaceOnFloor(var1, var4, var2)
            && this.splitStack(var1.getInventory(), var2, this.amount(var3))) {
            float var5 = this.floorXOffset(var3);
            float var6 = this.floorYOffset(var3);
            float var7 = this.floorZOffset(var3);
            float var8 = this.floorRotation(var3);
            var4.AddWorldInventoryItem(var2, var5, var6, var7, false);
            IsoWorldInventoryObject var9 = var2.getWorldItem();
            if (var9 != null && var9.getItem() == var2 && var9.getSquare() == var4) {
               var2.setWorldZRotation(var8);
               var9.setIgnoreRemoveSandbox(true);
               var9.setExtendedPlacement(false);
               var9.transmitCompleteItemToClients();
               var1.getInventory().Remove(var2);
               var1.getInventory().setDrawDirty(true);
               DebugLog.log(
                  "[NPCFW] Item placed on floor npc="
                     + (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null ? ((IsoNPC)var1).getNPCData().npcId : var1.getDisplayName())
                     + " source="
                     + var3.getExtra("source")
                     + " item="
                     + var2.getFullType()
                     + " square="
                     + var4.getX()
                     + ","
                     + var4.getY()
                     + ","
                     + var4.getZ()
               );
               return !var1.getInventory().contains(var2) && var2.getWorldItem() == var9;
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private void startTransferPresentation(IsoPlayer var1, NPCTask var2) {
      if (!Boolean.TRUE.equals(var2.getExtra("transfer.started"))) {
         var2.setExtra("transfer.started", true);
         NPCMovementUtil.stopMovement(var1, true);
         this.faceTarget(var1, var2);
         InventoryItem var3 = this.item(var2);
         if (var3 != null) {
            var3.setJobDelta(0.0F);
            var3.setJobType(this.jobType(var2));
         }

         this.startVanillaAction(var1, var2);
         this.playStartSound(var1, var2);
         if (!"placeFloor".equals(this.mode(var2))) {
            try {
               long var4 = var1.getEmitter().playSound("RummageInInventory");
               var2.setExtra("transfer.loopSound", var4);
            } catch (Throwable var6) {
            }
         }
      }
   }

   private void startVanillaAction(IsoPlayer var1, NPCTask var2) {
      try {
         BaseAction var3 = new BaseAction(var1);
         var3.maxTime = this.actionTicks(var2);
         var3.stopOnWalk = true;
         var3.stopOnRun = true;
         var3.stopOnAim = true;
         var3.forceProgressBar = true;
         var3.setUseProgressBar(true);
         var3.setBlockMovementEtc(true);
         var3.setLoopedAction(true);
         var1.StartAction(var3);
         String var4 = this.actionAnim(var1, var2);
         var3.setActionAnim(var4);
         if ("Loot".equals(var4)) {
            var3.setAnimVariable("LootPosition", this.lootPosition(var2));
            var3.setOverrideHandModels(var1.getPrimaryHandItem(), var1.getSecondaryHandItem());
            var1.reportEvent("EventLootItem");
         }

         try {
            var1.setPerformingAnAction(true);
         } catch (Throwable var6) {
         }

         var2.setExtra("transfer.action", var3);
      } catch (Throwable var7) {
         DebugLog.log("[NPCFW] TransferItem action start failed: " + var7.getMessage());
      }
   }

   private boolean isActionComplete(NPCTask var1) {
      BaseAction var2 = this.action(var1);

      try {
         if (var2 != null && var2.finished()) {
            return true;
         }
      } catch (Throwable var4) {
      }

      return var1.getElapsedTime() >= Math.max(0.45F, var1.duration);
   }

   private int actionTicks(NPCTask var1) {
      return Math.max(1, Math.round(Math.max(0.45F, var1.duration) * 60.0F));
   }

   private BaseAction action(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.action") : null;
      return var2 instanceof BaseAction ? (BaseAction)var2 : null;
   }

   private String actionAnim(IsoPlayer var1, NPCTask var2) {
      if (!"giveCharacter".equals(this.mode(var2)) && !"takeCharacter".equals(this.mode(var2))) {
         ItemContainer var3 = this.sourceContainer(var2);
         ItemContainer var4 = this.destContainer(var2);

         try {
            if (var3 != null && var4 != null && var3.isInCharacterInventory(var1) && var4.isInCharacterInventory(var1)) {
               return "TransferItemOnSelf";
            }
         } catch (Throwable var6) {
         }

         return "Loot";
      } else {
         return "TransferItemOnSelf";
      }
   }

   private void cleanup(IsoPlayer var1, NPCTask var2, boolean var3) {
      for (InventoryItem var5 : this.items(var2)) {
         if (var5 != null) {
            var5.setJobDelta(0.0F);
         }
      }

      if (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null) {
         ((IsoNPC)var1).getNPCData().currentSafehouseTask = "IDLE";
      }

      Object var14 = var2 != null ? var2.getExtra("transfer.loopSound") : null;
      if (var14 instanceof Number) {
         try {
            var1.getEmitter().stopSound(((Number)var14).longValue());
         } catch (Throwable var13) {
         }
      }

      BaseAction var15 = this.action(var2);
      if (var15 != null) {
         try {
            if (var3) {
               var15.forceComplete();
            } else {
               var15.forceStop();
            }
         } catch (Throwable var12) {
         }

         try {
            var15.setLoopedAction(false);
         } catch (Throwable var11) {
         }

         try {
            var15.stopTimedActionAnim();
         } catch (Throwable var10) {
         }
      } else {
         try {
            var1.StopTimedActionAnim();
         } catch (Throwable var9) {
         }

         try {
            var1.clearVariable("LootPosition");
         } catch (Throwable var8) {
         }
      }

      try {
         var1.setPerformingAnAction(false);
      } catch (Throwable var7) {
      }

      this.restoreHands(var1, var2);
      NPCMovementUtil.stopMovement(var1, true);
   }

   public static boolean isProtectedEquippedItem(IsoPlayer var0, InventoryItem var1) {
      if (var0 != null && var1 != null) {
         if (var0.getPrimaryHandItem() != var1 && var0.getSecondaryHandItem() != var1) {
            try {
               if (var0.isEquipped(var1)) {
                  return true;
               }
            } catch (Throwable var4) {
            }

            try {
               return var1.isEquipped();
            } catch (Throwable var3) {
               return false;
            }
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private void saveHands(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var2 != null && !Boolean.TRUE.equals(var2.getExtra("transfer.handsSaved"))) {
         var2.setExtra("transfer.handsSaved", true);
         var2.setExtra("transfer.primaryItem", var1.getPrimaryHandItem());
         var2.setExtra("transfer.secondaryItem", var1.getSecondaryHandItem());
      }
   }

   private void restoreHands(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var2 != null && Boolean.TRUE.equals(var2.getExtra("transfer.handsSaved"))) {
         InventoryItem var3 = this.carriedHandItem(var1, var2.getExtra("transfer.primaryItem"));
         InventoryItem var4 = this.carriedHandItem(var1, var2.getExtra("transfer.secondaryItem"));

         try {
            var1.setPrimaryHandItem(var3);
         } catch (Throwable var7) {
         }

         try {
            var1.setSecondaryHandItem(var4);
         } catch (Throwable var6) {
         }
      }
   }

   private InventoryItem carriedHandItem(IsoPlayer var1, Object var2) {
      InventoryItem var3 = var2 instanceof InventoryItem ? (InventoryItem)var2 : null;
      return var3 != null && var1.getInventory() != null && var3.getContainer() == var1.getInventory() ? var3 : null;
   }

   private void updateJobDelta(IsoPlayer var1, NPCTask var2) {
      InventoryItem var3 = this.item(var2);
      if (var3 != null) {
         float var4 = Math.max(0.45F, var2.duration);
         float var5 = Math.min(1.0F, var2.getElapsedTime() / var4);
         var3.setJobDelta(var5);
         var3.setJobType(this.jobType(var2) + ": " + var3.getName());
         if (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null) {
            ((IsoNPC)var1).getNPCData().currentSafehouseTask = this.jobType(var2).toUpperCase(Locale.ROOT) + " " + Math.round(var5 * 100.0F) + "%";
         }
      }
   }

   private void faceTarget(IsoPlayer var1, NPCTask var2) {
      float var3 = var1.getX();
      float var4 = var1.getY();
      String var5 = this.mode(var2);
      if ("pickupWorld".equals(var5)) {
         IsoWorldInventoryObject var6 = this.worldObject(var2);
         IsoGridSquare var7 = var6 != null ? var6.getSquare() : null;
         if (var7 != null) {
            var3 = finite(var6.getWorldPosX(), var7.getX() + 0.5F);
            var4 = finite(var6.getWorldPosY(), var7.getY() + 0.5F);
         }
      } else if ("placeFloor".equals(var5)) {
         IsoGridSquare var10 = this.floorSquare(var2);
         if (var10 != null) {
            var3 = var10.getX() + this.floorXOffset(var2);
            var4 = var10.getY() + this.floorYOffset(var2);
         }
      } else if (!"giveCharacter".equals(var5) && !"takeCharacter".equals(var5)) {
         ItemContainer var12 = "takeContainer".equals(var5) ? this.sourceContainer(var2) : this.destContainer(var2);
         IsoGridSquare var14 = NPCContainerAccess.containerSquare(var12);
         if (var14 != null) {
            var3 = var14.getX() + 0.5F;
            var4 = var14.getY() + 0.5F;
         }
      } else {
         IsoGameCharacter var11 = "takeCharacter".equals(var5) ? this.donor(var2) : this.recipient(var2);
         if (var11 != null) {
            var3 = var11.getX();
            var4 = var11.getY();
         }
      }

      float var13 = var3 - var1.getX();
      float var15 = var4 - var1.getY();
      if (!(var13 * var13 + var15 * var15 <= 0.001F)) {
         try {
            var1.setDirectionAngle((float)Math.toDegrees(Math.atan2(var15, var13)));
         } catch (Throwable var9) {
         }
      }
   }

   private void playStartSound(IsoPlayer var1, NPCTask var2) {
      String var3 = null;
      if ("takeContainer".equals(this.mode(var2))) {
         ItemContainer var4 = this.sourceContainer(var2);
         if (var4 != null) {
            var3 = var4.getTakeSound();
         }
      }

      if (var3 == null && "storeContainer".equals(this.mode(var2))) {
         ItemContainer var6 = this.destContainer(var2);
         if (var6 != null) {
            var3 = var6.getPutSound();
         }
      }

      if (var3 == null && "storeCookingStation".equals(this.mode(var2))) {
         ItemContainer var7 = this.destContainer(var2);
         if (var7 != null) {
            var3 = var7.getPutSound();
         }
      }

      if (var3 == null && "placeFloor".equals(this.mode(var2))) {
         InventoryItem var8 = this.item(var2);
         if (var8 != null) {
            var3 = var8.getPlaceOneSound();
         }

         if (var3 == null || var3.isEmpty()) {
            var3 = "PutItemInBag";
         }
      }

      if (var3 != null) {
         try {
            var1.getEmitter().playSound(var3);
         } catch (Throwable var5) {
         }
      }
   }

   private void playCompleteSound(IsoPlayer var1, ItemContainer var2, ItemContainer var3) {
      String var4 = null;
      if (var3 != null) {
         var4 = var3.getPutSound();
      }

      if (var4 == null && var3 == var1.getInventory()) {
         var4 = "StoreItemPlayerInventory";
      }

      if (var4 == null && var2 != null) {
         var4 = var2.getTakeSound();
      }

      if (var4 != null) {
         try {
            var1.getEmitter().playSound(var4);
         } catch (Throwable var6) {
         }
      }
   }

   private String lootPosition(NPCTask var1) {
      if (!"pickupWorld".equals(this.mode(var1)) && !"placeFloor".equals(this.mode(var1))) {
         ItemContainer var2 = "takeContainer".equals(this.mode(var1)) ? this.sourceContainer(var1) : this.destContainer(var1);
         if (var2 == null) {
            return "";
         } else {
            try {
               if (var2.getContainingItem() != null && var2.getContainingItem().getWorldItem() != null) {
                  return "Low";
               }
            } catch (Throwable var8) {
            }

            String var3 = null;

            try {
               var3 = var2.getFreezerPosition();
            } catch (Throwable var7) {
            }

            if (var3 != null && !var3.isEmpty()) {
               return var3;
            } else {
               String var4 = null;

               try {
                  var4 = var2.getContainerPosition();
               } catch (Throwable var6) {
               }

               return var4 != null ? var4 : "";
            }
         }
      } else {
         return "Low";
      }
   }

   private String jobType(NPCTask var1) {
      String var2 = this.mode(var1);
      if ("pickupWorld".equals(var2)) {
         return "Grab";
      } else if ("takeContainer".equals(var2)) {
         return "Taking from container";
      } else if ("takeCharacter".equals(var2)) {
         return "Taking item";
      } else if ("storeContainer".equals(var2)) {
         return "Putting in container";
      } else if ("storeCookingStation".equals(var2)) {
         return "Putting in cooking station";
      } else if ("giveCharacter".equals(var2)) {
         return "Giving food";
      } else {
         return "placeFloor".equals(var2) ? "Placing on floor" : "Transfer";
      }
   }

   private static boolean isCookingStation(ItemContainer var0) {
      return CookingStationSafety.canStart(var0);
   }

   private static float transferDuration(InventoryItem var0, boolean var1) {
      float var2 = 1.0F;

      try {
         if (var0 != null) {
            var2 = Math.max(0.2F, var0.getActualWeight());
         }
      } catch (Throwable var4) {
      }

      float var3 = var1 ? 0.55F : 0.7F;
      return clamp(var3 + Math.min(3.0F, var2) * 0.35F, 0.45F, 2.25F);
   }

   private static float transferDuration(List<InventoryItem> var0, boolean var1) {
      if (var0 != null && !var0.isEmpty()) {
         float var2 = transferDuration((InventoryItem)var0.get(0), var1);
         var2 += Math.min(1.25F, Math.max(0, var0.size() - 1) * 0.04F);
         return clamp(var2, 0.45F, 2.25F);
      } else {
         return transferDuration((InventoryItem)null, var1);
      }
   }

   private InventoryItem item(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.item") : null;
      return var2 instanceof InventoryItem ? (InventoryItem)var2 : null;
   }

   private List<InventoryItem> items(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.items") : null;
      if (var2 instanceof List) {
         return (List<InventoryItem>)var2;
      } else {
         InventoryItem var3 = this.item(var1);
         return var3 != null ? Collections.singletonList(var3) : Collections.emptyList();
      }
   }

   private IsoWorldInventoryObject worldObject(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.worldObject") : null;
      return var2 instanceof IsoWorldInventoryObject ? (IsoWorldInventoryObject)var2 : null;
   }

   private ItemContainer sourceContainer(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.sourceContainer") : null;
      return var2 instanceof ItemContainer ? (ItemContainer)var2 : null;
   }

   private ItemContainer destContainer(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.destContainer") : null;
      return var2 instanceof ItemContainer ? (ItemContainer)var2 : null;
   }

   private IsoGameCharacter recipient(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.recipient") : null;
      return var2 instanceof IsoGameCharacter ? (IsoGameCharacter)var2 : null;
   }

   private IsoGameCharacter donor(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.donor") : null;
      return var2 instanceof IsoGameCharacter ? (IsoGameCharacter)var2 : null;
   }

   private int amount(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.amount") : null;
      return var2 instanceof Number ? Math.max(0, ((Number)var2).intValue()) : 0;
   }

   private IsoGridSquare floorSquare(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.floorSquare") : null;
      return var2 instanceof IsoGridSquare ? (IsoGridSquare)var2 : null;
   }

   private float floorXOffset(NPCTask var1) {
      return floorOffset(this.number(var1, "transfer.floorXOffset", 0.5F));
   }

   private float floorYOffset(NPCTask var1) {
      return floorOffset(this.number(var1, "transfer.floorYOffset", 0.5F));
   }

   private float floorZOffset(NPCTask var1) {
      return finite(this.number(var1, "transfer.floorZOffset", 0.0F), 0.0F);
   }

   private float floorRotation(NPCTask var1) {
      return normalizedRotation(this.number(var1, "transfer.floorRotation", 0.0F));
   }

   private float number(NPCTask var1, String var2, float var3) {
      Object var4 = var1 != null ? var1.getExtra(var2) : null;
      return var4 instanceof Number ? ((Number)var4).floatValue() : var3;
   }

   private static boolean canPlaceOnFloor(IsoPlayer var0, IsoGridSquare var1, InventoryItem var2) {
      if (var0 != null && var1 != null && var2 != null) {
         IsoGridSquare var3 = var0.getCurrentSquare();
         if (var3 == null || var3.getZ() != var1.getZ()) {
            return false;
         } else if (var1.TreatAsSolidFloor() && !var1.isSolid() && !var1.isSolidTrans()) {
            if (var3 != var1) {
               if (!var1.isAdjacentTo(var3)) {
                  return false;
               }

               if (var3.isBlockedTo(var1) || var1.isBlockedTo(var3)) {
                  return false;
               }

               if (var3.isWindowTo(var1) || var1.isWindowTo(var3)) {
                  return false;
               }

               if (!var3.canReachTo(var1) || !var1.canReachTo(var3)) {
                  return false;
               }
            }

            float var4;
            float var5;
            try {
               var4 = var2.getUnequippedWeight();
               var5 = var1.getTotalWeightOfItemsOnFloor();
            } catch (Throwable var7) {
               return false;
            }

            return Float.isFinite(var4) && Float.isFinite(var5) && !(var4 < 0.0F) && !(var5 < 0.0F)
               ? ItemContainer.floatingPointCorrection(var5) + var4 <= 50.0F
               : false;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean charactersAreAdjacent(IsoGameCharacter var0, IsoGameCharacter var1) {
      if (var0 != null && var1 != null) {
         if (NavGrid.levelOf(var0) != NavGrid.levelOf(var1)) {
            return false;
         } else {
            float var2 = var0.getX() - var1.getX();
            float var3 = var0.getY() - var1.getY();
            return var2 * var2 + var3 * var3 <= 3.0625F;
         }
      } else {
         return false;
      }
   }

   private String mode(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("transfer.mode") : null;
      return var2 instanceof String ? (String)var2 : "";
   }

   private static float finite(float var0, float var1) {
      return Float.isFinite(var0) ? var0 : var1;
   }

   private static float floorOffset(float var0) {
      return clamp(finite(var0, 0.5F), 0.05F, 0.95F);
   }

   private static float normalizedRotation(float var0) {
      float var1 = finite(var0, 0.0F);
      float var2 = var1 % 360.0F;
      return var2 < 0.0F ? var2 + 360.0F : var2;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
