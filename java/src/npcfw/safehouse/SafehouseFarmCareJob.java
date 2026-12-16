package npcfw.safehouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.inventory.NPCContainerAccess;
import npcfw.tasks.NPCCraftRecipeExecutor;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.scripting.objects.ItemTag;

public final class SafehouseFarmCareJob {
   private static final String BB_SESSION = "safehouse.farmCare.session";
   private static final String BB_IDLE_RETRY_AT = "safehouse.farmCare.idleRetryAt";
   private static final String BB_RECOVERY_RETRY_AT = "safehouse.farmCare.recoveryRetryAt";
   private static final String BB_DEFERRED_STATUS = "safehouse.farmCare.deferredStatus";
   private static final String SUPPLY_ORIGIN_MARKER = "npcfwFarmerCareOrigin";
   private static final String TASK_SOURCE = "SafehouseFarmCare";
   private static final int MAX_ATTEMPTS = 3;
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long FAILED_TARGET_COOLDOWN_MS = 15000L;
   private static final long IDLE_POLL_MS = 4000L;
   private static final long RETRY_MS = 1000L;
   private static final long RETURN_RETRY_MS = 3000L;
   private static final HashMap<String, SafehouseFarmCareJob.Reservation> RESERVATIONS = new HashMap<>();
   private static final HashMap<String, Long> FAILED_TARGETS = new HashMap<>();
   private static long lastHousekeepingMs;

   private SafehouseFarmCareJob() {
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      return var0 != null && session(var0) != null;
   }

   public static boolean hasCleanupRuntimeWork(IsoNPC var0) {
      SafehouseFarmCareJob.CareSession var1 = session(var0);
      return var1 != null && var1.cleanupOnly;
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         long var3 = System.currentTimeMillis();
         housekeep(var3);
         SafehouseFarmCareJob.CareSession var5 = session(var0);
         boolean var6 = NPCManager.isBaseResident(var0.getNPCData()) && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.FARMER;
         if (var0.isDead()) {
            cancel(var0);
            return false;
         } else {
            if (var5 != null && !var6 && !var5.cleanupOnly) {
               requestJobChangeCleanup(var0);
               var5 = session(var0);
            }

            if (var5 != null && var6 && !var5.cleanupOnly) {
               String var7 = invalidActiveAreaTask(SafehouseManager.getInstance().getBaseForNPC(var0), var5);
               if (var7 != null) {
                  requestCleanup(var0, var5, var7);
                  var5 = session(var0);
               }
            }

            if (!var2 && var0.getVehicle() == null && !var0.isAsleep()) {
               if (var5 != null) {
                  renew(var0, var5, var3);
                  return tickSession(var0, var5);
               } else if (var6
                  && !SafehouseFarmerJob.hasActiveRuntimeWork(var0)
                  && !SafehouseFarmProductionJob.hasActiveRuntimeWork(var0)
                  && !idleRetryPending(var0, var3)) {
                  FactionBase var10 = SafehouseManager.getInstance().getBaseForNPC(var0);
                  if (var10 != null && !var10.farmingAreas.isEmpty() && var10.hasEnabledFarmingArea()) {
                     FarmingAreaScanner.ScanResult var8 = FarmingAreaScanner.getInstance().scan(var10);
                     if (!var8.available) {
                        var0.getBlackboard().set("safehouse.farmCare.idleRetryAt", var3 + 4000L);
                        return false;
                     } else {
                        SafehouseFarmCareJob.Selection var9 = chooseCare(var0, var10, var8, var3, null);
                        if (var9.plan == null) {
                           if (var9.blockedTask != null) {
                              defer(var0, var9.blockedTask, var3);
                           } else {
                              clearDeferredStatus(var0);
                              var0.getBlackboard().set("safehouse.farmCare.idleRetryAt", var3 + 4000L);
                           }

                           return false;
                        } else {
                           clearDeferredStatus(var0);
                           return start(var0, SafehouseFarmCareJob.CareSession.work(var9.plan, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()), var3);
                        }
                     }
                  } else {
                     return false;
                  }
               } else {
                  return false;
               }
            } else {
               if (var5 != null) {
                  renew(var0, var5, var3);
                  pause(var0, var5);
                  setTask(var0, var2 ? "FARM_CARE_PAUSED_THREAT" : "FARM_CARE_PAUSED");
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static void applyDeferredStatus(IsoNPC var0) {
      if (var0 != null
         && !hasActiveRuntimeWork(var0)
         && !SafehouseFarmerJob.hasActiveRuntimeWork(var0)
         && !SafehouseFarmProductionJob.hasActiveRuntimeWork(var0)) {
         Object var1 = var0.getBlackboard().get("safehouse.farmCare.deferredStatus");
         if (var1 instanceof String && !((String)var1).isEmpty()) {
            setTask(var0, (String)var1);
         }
      }
   }

   public static void ensureBorrowedSupplyRecovery(IsoNPC var0) {
      if (var0 != null && !var0.isDead() && session(var0) == null) {
         long var1 = System.currentTimeMillis();
         Object var3 = var0.getBlackboard().get("safehouse.farmCare.recoveryRetryAt");
         if (!(var3 instanceof Number) || ((Number)var3).longValue() <= var1) {
            var0.getBlackboard().set("safehouse.farmCare.recoveryRetryAt", var1 + 1000L);
            InventoryItem var4 = findMarkedSupply(var0);
            if (var4 != null) {
               FactionBase var5 = SafehouseManager.getInstance().getBaseForNPC(var0);
               FactionBase.StorageAssignment var6 = findStorageByKey(var5, marker(var4, "npcfwFarmerCareOrigin"));
               SafehouseFarmCareJob.CareKind var7 = careKindForReturn(var4, var6);
               if (var6 == null) {
                  var6 = chooseReturnStorage(var0, var5, var4, var7);
               }

               if (var6 == null) {
                  setTask(var0, "FARM_CARE_SUPPLY_RETURN_PENDING");
               } else {
                  SafehouseFarmCareJob.CareSession var8 = SafehouseFarmCareJob.CareSession.returnSupply(
                     var4, var6, var7, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()
                  );
                  if (reserve(var0, var8, var1)) {
                     var0.getBlackboard().set("safehouse.farmCare.session", var8);
                     var0.getBlackboard().remove("safehouse.farmCare.recoveryRetryAt");
                     var0.getTaskRunner().reset(var0);
                     setTask(var0, "FARM_RETURNING_CARE_SUPPLY");
                  }
               }
            }
         }
      }
   }

   public static boolean requestJobChangeCleanup(IsoNPC var0) {
      SafehouseFarmCareJob.CareSession var1 = session(var0);
      if (var1 == null) {
         return false;
      } else {
         requestCleanup(var0, var1, "FARM_JOB_CHANGED");
         return hasActiveRuntimeWork(var0);
      }
   }

   public static void pauseForExternalAction(IsoNPC var0, String var1) {
      SafehouseFarmCareJob.CareSession var2 = session(var0);
      if (var0 != null && var2 != null) {
         renew(var0, var2, System.currentTimeMillis());
         pause(var0, var2);
         setTask(var0, var1 != null ? var1 : "FARM_CARE_PAUSED");
      }
   }

   public static void cancel(IsoNPC var0) {
      SafehouseFarmCareJob.CareSession var1 = session(var0);
      if (var0 != null && var1 != null) {
         cancelLua(var0);
         restoreHands(var0, var1);
         release(var0, var1);
         var0.getBlackboard().remove("safehouse.farmCare.session");
         var0.getTaskRunner().reset(var0);
      }
   }

   public static void cancelAndRecover(IsoNPC var0) {
      if (var0 != null) {
         SafehouseFarmCareJob.CareSession var1 = session(var0);
         cancelLua(var0);
         if (var1 != null) {
            restoreHands(var0, var1);
         }

         directRecoverMarkedItems(var0, SafehouseManager.getInstance().getBaseForNPC(var0));
         if (var1 != null) {
            release(var0, var1);
         }

         var0.getBlackboard().remove("safehouse.farmCare.session");
         var0.getTaskRunner().reset(var0);
      }
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      FAILED_TARGETS.clear();
      lastHousekeepingMs = 0L;
      FarmerCureCrafting.reset();
   }

   static synchronized boolean isTargetReservedByOther(IsoNPC var0, String var1, long var2) {
      return isReservedByOther(var0, var1, var2);
   }

   private static boolean start(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, long var2) {
      if (var1 != null && reserve(var0, var1, var2)) {
         var0.getBlackboard().set("safehouse.farmCare.session", var1);
         var0.getBlackboard().remove("safehouse.farmCare.idleRetryAt");
         var0.getTaskRunner().reset(var0);
         if (var1.kind == SafehouseFarmCareJob.CareKind.RETURN_SUPPLY) {
            var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
            setTask(var0, "FARM_RETURNING_CARE_SUPPLY");
         } else if (var1.cureCraft != null) {
            var1.phase = SafehouseFarmCareJob.Phase.CRAFT_FETCH_MOVE;
            setTask(var0, "FARM_FETCHING_CURE_INGREDIENTS");
         } else if (var1.borrowed && !isCarried(var0, var1.item)) {
            var1.phase = SafehouseFarmCareJob.Phase.FETCH_MOVE;
            setTask(var0, fetchTask(var1.kind));
         } else {
            if (var1.borrowed) {
               markOrigin(var1.item, var1.storage);
            }

            var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
            setTask(var0, moveTask(var1.kind));
         }

         DebugLog.log("[NPCFW] Farmer crop-care session started; kind=" + var1.kind + " for " + ownerKey(var0));
         return true;
      } else {
         return false;
      }
   }

   private static boolean tickSession(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (var1.retryAfterMs > System.currentTimeMillis()) {
         return true;
      } else {
         switch (var1.phase) {
            case CRAFT_FETCH_MOVE:
               return tickCraftFetchMove(var0, var1);
            case CRAFT_FETCH_TRANSFER:
               return tickCraftFetchTransfer(var0, var1);
            case CRAFT_CURE:
               return tickCraftCure(var0, var1);
            case FETCH_MOVE:
               return tickFetchMove(var0, var1);
            case FETCH_TRANSFER:
               return tickFetchTransfer(var0, var1);
            case MOVE_TO_TARGET:
               return tickMoveToTarget(var0, var1);
            case QUEUE_ACTION:
               return tickQueueAction(var0, var1);
            case VANILLA_ACTION:
               return tickVanillaAction(var0, var1);
            case RETURN_MOVE:
               return tickReturnMove(var0, var1);
            case RETURN_TRANSFER:
               return tickReturnTransfer(var0, var1);
            default:
               finish(var0, var1);
               return false;
         }
      }
   }

   private static boolean tickFetchMove(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (isUsableForKind(var0, var1.item, var1.kind)) {
         markOrigin(var1.item, var1.storage);
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 == null || !var2.contains(var1.item)) {
            return fail(var0, var1, missingSupplyTask(var1.kind), "reserved care supply disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            clearPending(var1);
            var1.phase = SafehouseFarmCareJob.Phase.FETCH_TRANSFER;
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.storage), fetchTask(var1.kind));
         }
      }
   }

   private static boolean tickFetchTransfer(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (isUsableForKind(var0, var1.item, var1.kind)) {
         markOrigin(var1.item, var1.storage);
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         return fail(var0, var1, "FARM_CARE_SUPPLY_TRANSFER_FAILED", "care supply transfer failed");
      } else {
         var1.pendingFailed = false;
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 != null && var2.contains(var1.item) && NPCContainerAccess.canReachContainer(var0, var2)) {
            queuePending(var0, var1, NPCItemTransferExecutor.takeFromContainer(var1.item, var2));
            setTask(var0, takeTask(var1.kind));
            return true;
         } else {
            var1.phase = SafehouseFarmCareJob.Phase.FETCH_MOVE;
            return true;
         }
      }
   }

   private static boolean tickCraftFetchMove(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      FarmerCureCrafting.Input var2 = nextCraftInput(var0, var1);
      if (var2 == null) {
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.CRAFT_CURE;
         setTask(var0, "FARM_MAKING_CROP_TREATMENT");
         return true;
      } else if (var2.source == null || !var2.source.contains(var2.item)) {
         return fail(var0, var1, "FARM_CURE_INGREDIENTS_MISSING", "a selected cure ingredient disappeared");
      } else if (NPCContainerAccess.canReachContainer(var0, var2.source)) {
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.CRAFT_FETCH_TRANSFER;
         return true;
      } else {
         return ensureMove(var0, var1, NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var2.source), "FARM_FETCHING_CURE_INGREDIENTS");
      }
   }

   private static boolean tickCraftFetchTransfer(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      FarmerCureCrafting.Input var2 = nextCraftInput(var0, var1);
      if (var2 == null) {
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.CRAFT_CURE;
         setTask(var0, "FARM_MAKING_CROP_TREATMENT");
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         return fail(var0, var1, "FARM_CURE_INGREDIENT_TRANSFER_FAILED", "cure ingredient transfer failed");
      } else {
         var1.pendingFailed = false;
         if (var2.source != null && var2.source.contains(var2.item) && NPCContainerAccess.canReachContainer(var0, var2.source)) {
            queuePending(var0, var1, NPCItemTransferExecutor.takeFromContainer(var2.item, var2.source));
            setTask(var0, "FARM_TAKING_CURE_INGREDIENTS");
            return true;
         } else {
            var1.phase = SafehouseFarmCareJob.Phase.CRAFT_FETCH_MOVE;
            return true;
         }
      }
   }

   private static boolean tickCraftCure(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      FarmerCureCrafting.Input var2 = nextCraftInput(var0, var1);
      if (var2 != null) {
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.CRAFT_FETCH_MOVE;
         setTask(var0, "FARM_FETCHING_CURE_INGREDIENTS");
         return true;
      } else if (var1.cureCraft == null || var1.cureCraft.recipe == null) {
         return fail(var0, var1, "FARM_CURE_RECIPE_UNAVAILABLE", "selected crop treatment has no vanilla recipe");
      } else if (var1.pendingTask == null) {
         var1.craftInventoryBefore.clear();

         for (InventoryItem var9 : rootItems(var0)) {
            var1.craftInventoryBefore.add(itemId(var9));
         }

         ArrayList var8 = new ArrayList();
         var8.add(var0.getInventory());
         NPCTask var10 = NPCCraftRecipeExecutor.handcraft(var1.cureCraft.recipe, null, var8, "FARM_MAKING_CROP_TREATMENT");
         queuePending(var0, var1, var10);
         setTask(var0, "FARM_MAKING_CROP_TREATMENT");
         return true;
      } else if (var1.pendingTask.isActive()) {
         setTask(var0, "FARM_MAKING_CROP_TREATMENT");
         return true;
      } else {
         NPCTask var3 = var1.pendingTask;
         var1.pendingTask = null;
         if (var3.status != NPCTask.Status.COMPLETED) {
            if (++var1.attempts >= 3) {
               return fail(var0, var1, "FARM_CURE_CRAFT_FAILED", "vanilla crop-treatment crafting failed");
            } else {
               var1.retryAfterMs = System.currentTimeMillis() + 1000L;
               return true;
            }
         } else {
            InventoryItem var4 = null;

            for (InventoryItem var6 : NPCCraftRecipeExecutor.createdItems(var3)) {
               if (isAvailableToCraft(var0, var6) && matchesKind(var6, var1.kind)) {
                  var4 = var6;
                  break;
               }
            }

            if (var4 == null) {
               for (InventoryItem var12 : rootItems(var0)) {
                  if (!var1.craftInventoryBefore.contains(itemId(var12)) && matchesKind(var12, var1.kind)) {
                     var4 = var12;
                     break;
                  }
               }
            }

            if (var4 == null) {
               return fail(var0, var1, "FARM_CURE_CRAFT_FAILED", "vanilla recipe produced no usable crop treatment");
            } else {
               var1.item = var4;
               var1.storage = chooseReturnStorage(var0, SafehouseManager.getInstance().getBaseForNPC(var0), var4, var1.kind);
               var1.borrowed = var1.storage != null;
               var1.itemReservationKey = null;
               if (var1.borrowed) {
                  markOrigin(var4, var1.storage);
               }

               var1.attempts = 0;
               var1.retryAfterMs = 0L;
               var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
               setTask(var0, moveTask(var1.kind));
               return true;
            }
         }
      }
   }

   private static FarmerCureCrafting.Input nextCraftInput(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (var1 != null && var1.cureCraft != null) {
         while (var1.craftInputIndex < var1.cureCraft.inputs.size()) {
            FarmerCureCrafting.Input var2 = var1.cureCraft.inputs.get(var1.craftInputIndex);
            if (var2 != null && var2.item != null) {
               if (!isAvailableToCraft(var0, var2.item)) {
                  return var2;
               }

               if (var2.borrowed) {
                  markOrigin(var2.item, var2.storage);
               }

               var1.craftInputIndex++;
               var1.attempts = 0;
            } else {
               var1.craftInputIndex++;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static boolean tickMoveToTarget(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (var1.target == null) {
         return fail(var0, var1, "FARM_CARE_TARGET_UNAVAILABLE", "missing care target");
      } else if (requiresItem(var1.kind) && !isUsableForKind(var0, var1.item, var1.kind)) {
         return fail(var0, var1, missingSupplyTask(var1.kind), "care supply is no longer usable");
      } else if (targetSquare(var1.target) == null) {
         return skipTarget(var0, var1, "care square unloaded");
      } else if (var1.target.point != null && NPCMoveTargets.isAtPoint(var0, var1.target.point, 2.25F)) {
         clearPending(var1);
         var1.phase = SafehouseFarmCareJob.Phase.QUEUE_ACTION;
         return true;
      } else {
         return ensureMove(var0, var1, var1.target.point, moveTask(var1.kind));
      }
   }

   private static boolean tickQueueAction(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      IsoGridSquare var2 = targetSquare(var1.target);
      if (var2 == null) {
         return skipTarget(var0, var1, "care square unloaded");
      } else {
         var1.handsRestored = false;
         var1.inventoryBefore.clear();

         for (InventoryItem var4 : rootItems(var0)) {
            var1.inventoryBefore.add(itemId(var4));
         }

         if (var1.kind == SafehouseFarmCareJob.CareKind.WEED_BUSH && var1.item != null) {
            var0.setPrimaryHandItem(var1.item);
         }

         Boolean var5 = callLuaBoolean("NPCFW_queueFarmerCare", var0, var1.item, var1.kind.name(), var2);
         if (!Boolean.TRUE.equals(var5)) {
            restoreHands(var0, var1);
            if (++var1.attempts >= 3) {
               return skipTarget(var0, var1, "vanilla crop-care action unavailable");
            } else {
               var1.retryAfterMs = System.currentTimeMillis() + 1000L;
               var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
               return true;
            }
         } else {
            var1.luaQueued = true;
            var1.luaGraceTicks = 0;
            var1.attempts = 0;
            var1.phase = SafehouseFarmCareJob.Phase.VANILLA_ACTION;
            setTask(var0, actionTask(var1.kind));
            return true;
         }
      }
   }

   private static boolean tickVanillaAction(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      setTask(var0, actionTask(var1.kind));
      String var2 = callLuaString("NPCFW_farmerActionStatus", var0);
      boolean var3 = "complete".equals(var2);
      if (!var3 && !actionMutationApplied(var1)) {
         if ("failed".equals(var2) || "cancelled".equals(var2) || actionVanished(var0, var1, var2)) {
            var1.luaQueued = false;
            restoreHands(var0, var1);
            if (++var1.attempts >= 3) {
               return skipTarget(var0, var1, "vanilla crop-care action failed");
            }

            var1.retryAfterMs = System.currentTimeMillis() + 1000L;
            var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
         }

         return true;
      } else {
         if (!var3) {
            cancelLua(var0);
         }

         return completeAction(var0, var1);
      }
   }

   private static boolean completeAction(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      var1.luaQueued = false;
      restoreHands(var0, var1);
      FarmingAreaScanner.getInstance().invalidate();
      releaseTarget(var0, var1);
      recoverConsumedSupplyReplacement(var0, var1);
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (!requiresItem(var1.kind) || isUsableForKind(var0, var1.item, var1.kind)) {
         SafehouseFarmCareJob.Selection var3 = chooseCare(var0, var2, FarmingAreaScanner.getInstance().scan(var2), System.currentTimeMillis(), var1.kind);
         if (var3.plan != null && reserveTarget(var0, var3.plan.target, System.currentTimeMillis())) {
            var1.target = var3.plan.target;
            var1.previousValue = var3.plan.previousValue;
            var1.attempts = 0;
            var1.retryAfterMs = 0L;
            var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
            setTask(var0, moveTask(var1.kind));
            return true;
         }
      }

      var1.finalTask = completionTask(var1.kind);
      if (var1.borrowed && isCarried(var0, var1.item)) {
         markOrigin(var1.item, var1.storage);
         var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
         setTask(var0, "FARM_RETURNING_CARE_SUPPLY");
         return true;
      } else {
         finish(var0, var1);
         return false;
      }
   }

   private static boolean actionMutationApplied(SafehouseFarmCareJob.CareSession var0) {
      if (var0 != null && var0.target != null) {
         IsoGridSquare var1 = targetSquare(var0.target);
         return var1 == null ? false : Boolean.TRUE.equals(callLuaBoolean("NPCFW_farmerCareApplied", var0.kind.name(), var1, (double)var0.previousValue));
      } else {
         return false;
      }
   }

   private static boolean tickReturnMove(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (!isCarried(var0, var1.item)) {
         clearItemMarker(var1.item, "npcfwFarmerCareOrigin");
         finish(var0, var1);
         return false;
      } else {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var3 == null || !SafehouseStorageAccess.storageCanAccept(var3, var1.item, var0)) {
            var1.storage = chooseReturnStorage(var0, var2, var1.item, var1.kind);
            var3 = SafehouseStorageAccess.resolveStorage(var1.storage);
         }

         if (var1.storage != null && var3 != null) {
            markOrigin(var1.item, var1.storage);
            var1.retryAfterMs = 0L;
            if (NPCContainerAccess.canReachContainer(var0, var3)) {
               clearPending(var1);
               var1.phase = SafehouseFarmCareJob.Phase.RETURN_TRANSFER;
               return true;
            } else {
               return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.storage), "FARM_RETURNING_CARE_SUPPLY");
            }
         } else {
            return waitForSupplyReturn(var0, var1);
         }
      }
   }

   private static boolean tickReturnTransfer(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (!isCarried(var0, var1.item)) {
         clearItemMarker(var1.item, "npcfwFarmerCareOrigin");
         finish(var0, var1);
         return false;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         return waitForSupplyReturn(var0, var1);
      } else {
         var1.pendingFailed = false;
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 != null && NPCContainerAccess.canReachContainer(var0, var2) && SafehouseStorageAccess.storageCanAccept(var2, var1.item, var0)) {
            queuePending(var0, var1, NPCItemTransferExecutor.storeInContainer(var1.item, var2));
            setTask(var0, "FARM_RETURNING_CARE_SUPPLY");
            return true;
         } else {
            var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
            return true;
         }
      }
   }

   private static boolean waitForSupplyReturn(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      clearPending(var1);
      var1.attempts = 0;
      var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
      var1.retryAfterMs = System.currentTimeMillis() + 3000L;
      setTask(var0, "FARM_CARE_SUPPLY_RETURN_PENDING");
      return true;
   }

   private static SafehouseFarmCareJob.Selection chooseCare(
      IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, long var3, SafehouseFarmCareJob.CareKind var5
   ) {
      if (var0 != null && var1 != null && var2 != null && var2.available) {
         HashMap var6 = new HashMap();
         HashMap var7 = new HashMap();
         SafehouseFarmCareJob.CarePlan var8 = null;
         double var9 = Double.MAX_VALUE;
         String var11 = null;
         boolean var12 = false;

         for (SafehouseFarmCareJob.CareKind var16 : SafehouseFarmCareJob.CareKind.DISEASES) {
            if ((var5 == null || var5 == var16) && careCount(var2, var16) > 0) {
               if (supplyFor(var0, var1, var16, var3, var6) == null && curePlanFor(var0, var1, var16, var3, var7) == null) {
                  var11 = missingSupplyTask(var16);
               } else {
                  var12 = true;
               }
            }
         }

         if (var2.weeds > 0 && (var5 == null || var5 == SafehouseFarmCareJob.CareKind.WEED_GRASS || var5 == SafehouseFarmCareJob.CareKind.WEED_BUSH)) {
            var12 = true;
         }

         if (var2.boostableCrops > 0) {
            if ((var5 == null || var5 == SafehouseFarmCareJob.CareKind.COMPOST)
               && supplyFor(var0, var1, SafehouseFarmCareJob.CareKind.COMPOST, var3, var6) != null) {
               var12 = true;
            } else if ((var5 == null || var5 == SafehouseFarmCareJob.CareKind.FERTILIZER)
               && supplyFor(var0, var1, SafehouseFarmCareJob.CareKind.FERTILIZER, var3, var6) != null) {
               var12 = true;
            }
         }

         if (!var12) {
            return SafehouseFarmCareJob.Selection.none(var11);
         } else {
            label209:
            for (FarmingAreaScanner.PlantRef var29 : var2.plants) {
               if (var29 != null && var29.active && !var29.ready) {
                  FactionBase.FarmingArea var30 = findArea(var1, var29.areaId);
                  if (var30 != null && var30.enabled) {
                     SafehouseFarmCareJob.CareTarget var31 = null;

                     for (SafehouseFarmCareJob.CareKind var20 : SafehouseFarmCareJob.CareKind.DISEASES) {
                        if (var5 == null || var5 == var20) {
                           int var21 = careValue(var29, var20);
                           if (var21 > 0) {
                              SafehouseFarmCareJob.SupplySource var22 = supplyFor(var0, var1, var20, var3, var6);
                              FarmerCureCrafting.Plan var23 = var22 == null ? curePlanFor(var0, var1, var20, var3, var7) : null;
                              if (var22 == null && var23 == null) {
                                 var11 = missingSupplyTask(var20);
                              } else {
                                 if (var31 == null) {
                                    var31 = targetForPlant(var0, var1, var29, var3);
                                    if (var31 == null) {
                                       continue label209;
                                    }
                                 }

                                 double var24 = var22 != null ? var22.score : var23.score;
                                 double var26 = -var21 * 1000.0 + var24 + distanceScore(var0, var31);
                                 if (var26 < var9) {
                                    var9 = var26;
                                    var8 = new SafehouseFarmCareJob.CarePlan(var20, var31, var22, var23, var21);
                                 }
                              }
                           }
                        }
                     }

                     if (var29.hasWeeds
                        && (var5 == null || var5 == SafehouseFarmCareJob.CareKind.WEED_GRASS || var5 == SafehouseFarmCareJob.CareKind.WEED_BUSH)) {
                        if (var31 == null) {
                           var31 = targetForPlant(var0, var1, var29, var3);
                           if (var31 == null) {
                              continue;
                           }
                        }

                        SafehouseFarmCareJob.CareKind var32 = weedKind(var31);
                        if (var32 != null && (var5 == null || var5 == var32)) {
                           SafehouseFarmCareJob.SupplySource var34 = var32 == SafehouseFarmCareJob.CareKind.WEED_BUSH
                              ? supplyFor(var0, var1, var32, var3, var6)
                              : SafehouseFarmCareJob.SupplySource.none();
                           if (var32 != SafehouseFarmCareJob.CareKind.WEED_BUSH || var34 != null) {
                              double var36 = 1000000.0 + var34.score + distanceScore(var0, var31);
                              if (var36 < var9) {
                                 var9 = var36;
                                 var8 = new SafehouseFarmCareJob.CarePlan(var32, var31, var34, null, 1);
                              }
                           } else if (var11 == null) {
                              var11 = "FARM_NEEDS_WEED_TOOL";
                           }
                        }
                     }

                     if (var29.canBoost()
                        && (var5 == null || var5 == SafehouseFarmCareJob.CareKind.COMPOST || var5 == SafehouseFarmCareJob.CareKind.FERTILIZER)) {
                        SafehouseFarmCareJob.CareKind var33 = var5;
                        SafehouseFarmCareJob.SupplySource var35 = null;
                        if (var5 == null || var5 == SafehouseFarmCareJob.CareKind.COMPOST) {
                           var33 = SafehouseFarmCareJob.CareKind.COMPOST;
                           var35 = supplyFor(var0, var1, var33, var3, var6);
                        }

                        if (var35 == null && (var5 == null || var5 == SafehouseFarmCareJob.CareKind.FERTILIZER)) {
                           var33 = SafehouseFarmCareJob.CareKind.FERTILIZER;
                           var35 = supplyFor(var0, var1, var33, var3, var6);
                        }

                        if (var35 != null) {
                           if (var31 == null) {
                              var31 = targetForPlant(var0, var1, var29, var3);
                              if (var31 == null) {
                                 continue;
                              }
                           }

                           double var37 = 2000000.0 + var35.score + distanceScore(var0, var31);
                           if (var37 < var9) {
                              var9 = var37;
                              var8 = new SafehouseFarmCareJob.CarePlan(var33, var31, var35, null, careValue(var29, var33));
                           }
                        }
                     }
                  }
               }
            }

            return var8 != null ? SafehouseFarmCareJob.Selection.of(var8) : SafehouseFarmCareJob.Selection.none(var11);
         }
      } else {
         return SafehouseFarmCareJob.Selection.none(null);
      }
   }

   private static int careCount(FarmingAreaScanner.ScanResult var0, SafehouseFarmCareJob.CareKind var1) {
      switch (var1) {
         case MILDEW:
            return var0.mildewCrops;
         case APHIDS:
            return var0.aphidCrops;
         case FLIES:
            return var0.fliesCrops;
         case SLUGS:
            return var0.slugsCrops;
         default:
            return 0;
      }
   }

   private static SafehouseFarmCareJob.SupplySource supplyFor(
      IsoNPC var0, FactionBase var1, SafehouseFarmCareJob.CareKind var2, long var3, Map<SafehouseFarmCareJob.CareKind, SafehouseFarmCareJob.SupplySource> var5
   ) {
      if (var5.containsKey(var2)) {
         return (SafehouseFarmCareJob.SupplySource)var5.get(var2);
      } else {
         SafehouseFarmCareJob.SupplySource var6 = findSupply(var0, var1, var2, var3);
         var5.put(var2, var6);
         return var6;
      }
   }

   private static FarmerCureCrafting.Plan curePlanFor(
      IsoNPC var0, FactionBase var1, SafehouseFarmCareJob.CareKind var2, long var3, Map<SafehouseFarmCareJob.CareKind, FarmerCureCrafting.Plan> var5
   ) {
      if (var5.containsKey(var2)) {
         return (FarmerCureCrafting.Plan)var5.get(var2);
      } else {
         String var6 = cureOutputType(var2);
         FarmerCureCrafting.Plan var7 = var6 != null ? FarmerCureCrafting.findPlan(var0, var1, var6) : null;
         if (var7 != null) {
            for (FarmerCureCrafting.Input var9 : var7.inputs) {
               if (var9 != null && var9.item != null) {
                  if (!var9.borrowed) {
                     continue;
                  }

                  String var10 = supplyKey(var9.storage, var9.item);
                  if (var9.source != null && var9.source.contains(var9.item) && !isReservedByOther(var0, var10, var3)) {
                     continue;
                  }

                  var7 = null;
                  break;
               }

               var7 = null;
               break;
            }
         }

         var5.put(var2, var7);
         return var7;
      }
   }

   private static String cureOutputType(SafehouseFarmCareJob.CareKind var0) {
      if (var0 == SafehouseFarmCareJob.CareKind.MILDEW) {
         return "Base.GardeningSprayMilk";
      } else if (var0 == SafehouseFarmCareJob.CareKind.APHIDS) {
         return "Base.GardeningSprayAphids";
      } else {
         return var0 == SafehouseFarmCareJob.CareKind.FLIES ? "Base.GardeningSprayCigarettes" : null;
      }
   }

   private static SafehouseFarmCareJob.SupplySource findSupply(IsoNPC var0, FactionBase var1, SafehouseFarmCareJob.CareKind var2, long var3) {
      for (InventoryItem var6 : rootItems(var0)) {
         if (matchesKind(var6, var2)) {
            FactionBase.StorageAssignment var7 = findStorageByKey(var1, marker(var6, "npcfwFarmerCareOrigin"));
            return new SafehouseFarmCareJob.SupplySource(var6, var7, supplyKey(var7, var6), var7 != null, -10000.0);
         }
      }

      if (var1 != null && var1.storageAssignments != null) {
         String var18 = var2 == SafehouseFarmCareJob.CareKind.WEED_BUSH ? "TOOLS_FARMING" : "FARMING_SUPPLIES";
         SafehouseFarmCareJob.SupplySource var19 = null;
         double var20 = Double.MAX_VALUE;

         for (FactionBase.StorageAssignment var10 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var10, var18)) {
               ItemContainer var11 = SafehouseStorageAccess.resolveStorage(var10);
               if (var11 != null && var11.getItems() != null) {
                  NPCMoveTargets.Point var12 = null;

                  for (InventoryItem var14 : new ArrayList<>(var11.getItems())) {
                     if (matchesKind(var14, var2)) {
                        String var15 = supplyKey(var10, var14);
                        if (!isReservedByOther(var0, var15, var3) && var0.getInventory().hasRoomFor(var0, var14)) {
                           if (var12 == null) {
                              var12 = SafehouseStorageAccess.reachableStoragePoint(var0, var10);
                              if (var12 == null) {
                                 break;
                              }
                           }

                           double var16 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var12.x, var12.y)
                              + SafehouseStorageAccess.roleMatchPenalty(var10, var18);
                           if (var16 < var20) {
                              var20 = var16;
                              var19 = new SafehouseFarmCareJob.SupplySource(var14, var10, var15, true, var16);
                           }
                        }
                     }
                  }
               }
            }
         }

         return var19;
      } else {
         return null;
      }
   }

   private static SafehouseFarmCareJob.CareTarget targetForPlant(IsoNPC var0, FactionBase var1, FarmingAreaScanner.PlantRef var2, long var3) {
      String var5 = cropKey(var1, var2.x, var2.y, var2.z);
      Long var6 = FAILED_TARGETS.get(var5);
      if ((var6 == null || var6 <= var3)
         && !isReservedByOther(var0, var5, var3)
         && !SafehouseFarmerJob.isTargetReservedByOther(var0, var5, var3)
         && !SafehouseFarmProductionJob.isTargetReservedByOther(var0, var5, var3)
         && worldSquare(var2.x, var2.y, var2.z) != null) {
         NPCMoveTargets.Point var7 = NPCMoveTargets.resolveInteractionPoint(var0, var2.x, var2.y, var2.z, false);
         return var7 != null ? new SafehouseFarmCareJob.CareTarget(var2, var5, var7) : null;
      } else {
         return null;
      }
   }

   private static SafehouseFarmCareJob.CareKind weedKind(SafehouseFarmCareJob.CareTarget var0) {
      Object var1 = callLuaFirst("NPCFW_farmerWeedActionKind", targetSquare(var0));
      if (!(var1 instanceof String)) {
         return null;
      } else {
         try {
            return SafehouseFarmCareJob.CareKind.valueOf(((String)var1).trim().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException var3) {
            return null;
         }
      }
   }

   private static int careValue(FarmingAreaScanner.PlantRef var0, SafehouseFarmCareJob.CareKind var1) {
      if (var0 != null && var1 != null) {
         switch (var1) {
            case MILDEW:
               return var0.mildewLevel;
            case APHIDS:
               return var0.aphidLevel;
            case FLIES:
               return var0.fliesLevel;
            case SLUGS:
               return var0.slugsLevel;
            case WEED_GRASS:
            case WEED_BUSH:
            default:
               return var0.hasWeeds ? 1 : 0;
            case COMPOST:
               return var0.composted ? 1 : 0;
            case FERTILIZER:
               return var0.fertilizerLevel;
         }
      } else {
         return 0;
      }
   }

   private static boolean matchesKind(InventoryItem var0, SafehouseFarmCareJob.CareKind var1) {
      if (var0 != null && var1 != null) {
         String var2 = var0.getType() != null ? var0.getType() : "";
         switch (var1) {
            case MILDEW:
               return "GardeningSprayMilk".equalsIgnoreCase(var2) && currentUses(var0) > 0.0F;
            case APHIDS:
               return "GardeningSprayAphids".equalsIgnoreCase(var2) && currentUses(var0) > 0.0F;
            case FLIES:
               return "GardeningSprayCigarettes".equalsIgnoreCase(var2) && currentUses(var0) > 0.0F;
            case SLUGS:
               return "SlugRepellent".equalsIgnoreCase(var2) && currentUses(var0) > 0.0F;
            case WEED_GRASS:
            default:
               return false;
            case WEED_BUSH:
               return !var0.isBroken() && hasTag(var0, ItemTag.CUT_PLANT);
            case COMPOST:
               return hasTag(var0, ItemTag.COMPOST) && currentUses(var0) > 0.0F;
            case FERTILIZER:
               return hasTag(var0, ItemTag.FERTILIZER) && currentUses(var0) > 0.0F;
         }
      } else {
         return false;
      }
   }

   private static boolean isUsableForKind(IsoNPC var0, InventoryItem var1, SafehouseFarmCareJob.CareKind var2) {
      return !requiresItem(var2) || isCarried(var0, var1) && matchesKind(var1, var2);
   }

   private static boolean requiresItem(SafehouseFarmCareJob.CareKind var0) {
      return var0 != SafehouseFarmCareJob.CareKind.WEED_GRASS && var0 != SafehouseFarmCareJob.CareKind.RETURN_SUPPLY;
   }

   private static float currentUses(InventoryItem var0) {
      try {
         return var0 != null ? var0.getCurrentUses() : 0.0F;
      } catch (Throwable var2) {
         return 0.0F;
      }
   }

   private static boolean hasTag(InventoryItem var0, ItemTag var1) {
      try {
         return var0 != null && var0.hasTag(var1);
      } catch (Throwable var3) {
         return false;
      }
   }

   private static double distanceScore(IsoNPC var0, SafehouseFarmCareJob.CareTarget var1) {
      return var1 != null && var1.point != null ? NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.point.x, var1.point.y) : 1000000.0;
   }

   private static void recoverConsumedSupplyReplacement(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (!isCarried(var0, var1.item)) {
         for (InventoryItem var3 : rootItems(var0)) {
            if (!var1.inventoryBefore.contains(itemId(var3)) && SafehouseFarmingRole.isCareRemainderItem(var3)) {
               var1.item = var3;
               if (var1.borrowed) {
                  markOrigin(var3, var1.storage);
               }

               return;
            }
         }

         var1.item = null;
      }
   }

   private static FactionBase.StorageAssignment chooseReturnStorage(IsoNPC var0, FactionBase var1, InventoryItem var2, SafehouseFarmCareJob.CareKind var3) {
      if (var1 != null && var1.storageAssignments != null && var2 != null) {
         String var4 = var3 == SafehouseFarmCareJob.CareKind.WEED_BUSH ? "TOOLS_FARMING" : "FARMING_SUPPLIES";
         FactionBase.StorageAssignment var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var8 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var8, var4)) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               NPCMoveTargets.Point var10 = SafehouseStorageAccess.reachableStoragePoint(var0, var8);
               if (var9 != null && var10 != null && SafehouseStorageAccess.storageCanAccept(var9, var2, var0)) {
                  float var11 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.x, var10.y) + SafehouseStorageAccess.roleMatchPenalty(var8, var4);
                  if (var11 < var6) {
                     var6 = var11;
                     var5 = var8;
                  }
               }
            }
         }

         return var5;
      } else {
         return null;
      }
   }

   private static SafehouseFarmCareJob.CareKind careKindForReturn(InventoryItem var0, FactionBase.StorageAssignment var1) {
      if (var1 != null && SafehouseStorageAccess.acceptsRole(var1, "TOOLS_FARMING") && !SafehouseStorageAccess.hasRole(var1, "FARMING_SUPPLIES")) {
         return SafehouseFarmCareJob.CareKind.WEED_BUSH;
      } else {
         return matchesKind(var0, SafehouseFarmCareJob.CareKind.WEED_BUSH) && !SafehouseFarmingRole.isCareSupplyItem(var0)
            ? SafehouseFarmCareJob.CareKind.WEED_BUSH
            : SafehouseFarmCareJob.CareKind.RETURN_SUPPLY;
      }
   }

   private static void requestCleanup(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, String var2) {
      if (var0 != null && var1 != null) {
         var1.cleanupOnly = true;
         var1.finalTask = var2;
         cancelLua(var0);
         restoreHands(var0, var1);
         clearPending(var1);
         var0.getTaskRunner().reset(var0);
         releaseTarget(var0, var1);
         recoverConsumedSupplyReplacement(var0, var1);
         if (var1.borrowed && isCarried(var0, var1.item)) {
            var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
         } else {
            finish(var0, var1);
         }
      }
   }

   private static void pause(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      cancelLua(var0);
      restoreHands(var0, var1);
      var1.luaQueued = false;
      clearPending(var1);
      if (var1.phase == SafehouseFarmCareJob.Phase.RETURN_MOVE || var1.phase == SafehouseFarmCareJob.Phase.RETURN_TRANSFER || var1.cleanupOnly) {
         var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
      } else if (var1.phase == SafehouseFarmCareJob.Phase.CRAFT_FETCH_MOVE
         || var1.phase == SafehouseFarmCareJob.Phase.CRAFT_FETCH_TRANSFER
         || var1.phase == SafehouseFarmCareJob.Phase.CRAFT_CURE) {
         var1.phase = nextCraftInput(var0, var1) == null ? SafehouseFarmCareJob.Phase.CRAFT_CURE : SafehouseFarmCareJob.Phase.CRAFT_FETCH_MOVE;
      } else if (var1.phase != SafehouseFarmCareJob.Phase.FETCH_MOVE && var1.phase != SafehouseFarmCareJob.Phase.FETCH_TRANSFER) {
         var1.phase = SafehouseFarmCareJob.Phase.MOVE_TO_TARGET;
      } else {
         var1.phase = isCarried(var0, var1.item) ? SafehouseFarmCareJob.Phase.MOVE_TO_TARGET : SafehouseFarmCareJob.Phase.FETCH_MOVE;
      }

      var0.getTaskRunner().reset(var0);
   }

   private static boolean skipTarget(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, String var2) {
      if (var1.target != null) {
         FAILED_TARGETS.put(var1.target.key, System.currentTimeMillis() + 15000L);
         DebugLog.log("[NPCFW] Farmer deferred crop-care target " + var1.target.key + " (" + var2 + ")");
      }

      cancelLua(var0);
      restoreHands(var0, var1);
      releaseTarget(var0, var1);
      clearPending(var1);
      var1.finalTask = "FARM_CARE_TARGET_UNAVAILABLE";
      if (var1.borrowed && isCarried(var0, var1.item)) {
         var1.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
         return true;
      } else {
         finish(var0, var1);
         return false;
      }
   }

   private static boolean fail(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, String var2, String var3) {
      DebugLog.log("[NPCFW] Farmer crop care failed (" + var3 + ") for " + ownerKey(var0));
      requestCleanup(var0, var1, var2);
      return hasActiveRuntimeWork(var0);
   }

   private static void finish(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      cancelLua(var0);
      restoreHands(var0, var1);
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.farmCare.session");
      var0.getTaskRunner().reset(var0);
      FarmingAreaScanner.getInstance().invalidate();
      setTask(var0, var1.finalTask);
      DebugLog.log("[NPCFW] Farmer crop-care session finished; result=" + var1.finalTask + " for " + ownerKey(var0));
   }

   private static boolean ensureMove(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, NPCMoveTargets.Point var2, String var3) {
      if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.attempts >= 3) {
               if (var1.phase == SafehouseFarmCareJob.Phase.MOVE_TO_TARGET) {
                  return skipTarget(var0, var1, "path failed");
               }

               if (var1.phase == SafehouseFarmCareJob.Phase.RETURN_MOVE) {
                  return waitForSupplyReturn(var0, var1);
               }

               return fail(var0, var1, var3 + "_BLOCKED", "movement failed during " + var1.phase);
            }
         }

         if (var2 == null) {
            if (var1.phase == SafehouseFarmCareJob.Phase.MOVE_TO_TARGET) {
               return skipTarget(var0, var1, "no interaction point");
            } else {
               return var1.phase == SafehouseFarmCareJob.Phase.RETURN_MOVE
                  ? waitForSupplyReturn(var0, var1)
                  : fail(var0, var1, var3 + "_BLOCKED", "no interaction point during " + var1.phase);
            }
         } else {
            NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseFarmCare");
            NPCMoveTargets.markWalkOnly(var4);
            queuePending(var0, var1, var4);
            setTask(var0, var3);
            return true;
         }
      }
   }

   private static void queuePending(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, NPCTask var2) {
      if (var0 != null && var1 != null && var2 != null) {
         var0.getTaskRunner().addTask(var0, var2);
         var1.pendingTask = var2;
      }
   }

   private static boolean settlePending(SafehouseFarmCareJob.CareSession var0) {
      if (var0.pendingTask == null) {
         return true;
      } else if (var0.pendingTask.isActive()) {
         return false;
      } else {
         var0.pendingFailed = var0.pendingTask.status != NPCTask.Status.COMPLETED;
         var0.pendingTask = null;
         if (!var0.pendingFailed) {
            var0.attempts = 0;
         }

         return true;
      }
   }

   private static void clearPending(SafehouseFarmCareJob.CareSession var0) {
      var0.pendingTask = null;
      var0.pendingFailed = false;
   }

   private static boolean actionVanished(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, String var2) {
      if ("running".equals(var2)) {
         Boolean var3 = callLuaBoolean("NPCFW_hasFarmerAction", var0);
         if (Boolean.TRUE.equals(var3)) {
            var1.luaGraceTicks = 0;
            return false;
         } else {
            return ++var1.luaGraceTicks > 3;
         }
      } else {
         return var2 == null || "none".equals(var2);
      }
   }

   private static void cancelLua(IsoNPC var0) {
      if (var0 != null) {
         callLuaBoolean("NPCFW_cancelFarmerActions", var0);
      }
   }

   private static Boolean callLuaBoolean(String var0, Object... var1) {
      Object var2 = callLuaFirst(var0, var1);
      return var2 instanceof Boolean ? (Boolean)var2 : null;
   }

   private static String callLuaString(String var0, Object... var1) {
      Object var2 = callLuaFirst(var0, var1);
      return var2 instanceof String ? (String)var2 : null;
   }

   private static Object callLuaFirst(String var0, Object... var1) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var2 = LuaManager.env.rawget(var0);
            if (var2 == null) {
               return null;
            } else {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var1);
               return var3 != null && var3.isSuccess() && var3.size() > 0 ? var3.get(0) : null;
            }
         } else {
            return null;
         }
      } catch (Throwable var4) {
         DebugLog.log("[NPCFW] Farmer crop-care Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   private static void restoreHands(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (var0 != null && var1 != null && !var1.handsRestored) {
         InventoryItem var2 = isCarried(var0, var1.previousPrimary) ? var1.previousPrimary : null;
         InventoryItem var3 = isCarried(var0, var1.previousSecondary) ? var1.previousSecondary : null;

         try {
            var0.setPrimaryHandItem(var2);
         } catch (Throwable var6) {
         }

         try {
            var0.setSecondaryHandItem(var3);
         } catch (Throwable var5) {
         }

         var1.handsRestored = true;
      }
   }

   private static void markOrigin(InventoryItem var0, FactionBase.StorageAssignment var1) {
      if (var0 != null && var1 != null) {
         markItem(var0, "npcfwFarmerCareOrigin", SafehouseStorageAccess.storageKey(var1));
      }
   }

   private static void markItem(InventoryItem var0, String var1, String var2) {
      if (var0 != null) {
         try {
            KahluaTable var3 = var0.getModData();
            if (var3 != null) {
               var3.rawset(var1, var2);
            }
         } catch (Throwable var4) {
         }
      }
   }

   private static String marker(InventoryItem var0, String var1) {
      if (var0 == null) {
         return "";
      } else {
         try {
            KahluaTable var2 = var0.getModData();
            Object var3 = var2 != null ? var2.rawget(var1) : null;
            return var3 != null ? String.valueOf(var3) : "";
         } catch (Throwable var4) {
            return "";
         }
      }
   }

   private static void clearItemMarker(InventoryItem var0, String var1) {
      if (var0 != null) {
         try {
            KahluaTable var2 = var0.getModData();
            if (var2 != null) {
               var2.rawset(var1, null);
            }
         } catch (Throwable var3) {
         }
      }
   }

   private static InventoryItem findMarkedSupply(IsoNPC var0) {
      for (InventoryItem var2 : rootItems(var0)) {
         if (!marker(var2, "npcfwFarmerCareOrigin").isEmpty()) {
            return var2;
         }
      }

      return null;
   }

   private static void directRecoverMarkedItems(IsoNPC var0, FactionBase var1) {
      for (InventoryItem var3 : new ArrayList<>(rootItems(var0))) {
         String var4 = marker(var3, "npcfwFarmerCareOrigin");
         if (!var4.isEmpty()) {
            FactionBase.StorageAssignment var5 = findStorageByKey(var1, var4);
            SafehouseFarmCareJob.CareKind var6 = careKindForReturn(var3, var5);
            if (var5 == null) {
               var5 = chooseReturnStorage(var0, var1, var3, var6);
            }

            ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var5);
            if (var7 != null && SafehouseStorageAccess.storageCanAccept(var7, var3, var0)) {
               try {
                  var7.AddItem(var3);
                  var7.setDrawDirty(true);
                  var0.getInventory().setDrawDirty(true);
                  if (var3.getContainer() == var7) {
                     clearItemMarker(var3, "npcfwFarmerCareOrigin");
                  }
               } catch (Throwable var9) {
               }
            }
         }
      }
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && var0.getInventory() != null && var1.getContainer() == var0.getInventory();
   }

   private static boolean isAvailableToCraft(IsoNPC var0, InventoryItem var1) {
      if (var0 == null || var1 == null || var1.getContainer() == null) {
         return false;
      } else if (isCarried(var0, var1)) {
         return true;
      } else {
         try {
            return var1.getContainer().isInCharacterInventory(var0);
         } catch (Throwable var3) {
            return false;
         }
      }
   }

   private static List<InventoryItem> rootItems(IsoNPC var0) {
      return var0 != null && var0.getInventory() != null && var0.getInventory().getItems() != null
         ? new ArrayList<>(var0.getInventory().getItems())
         : new ArrayList<>();
   }

   private static FactionBase.FarmingArea findArea(FactionBase var0, String var1) {
      if (var0 != null && var1 != null) {
         for (FactionBase.FarmingArea var3 : var0.farmingAreas) {
            if (var3 != null && var1.equals(var3.areaId)) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static String invalidActiveAreaTask(FactionBase var0, SafehouseFarmCareJob.CareSession var1) {
      if (var0 == null || var0.farmingAreas.isEmpty()) {
         return "FARM_AREA_NOT_SET";
      } else if (!var0.hasEnabledFarmingArea()) {
         return "FARM_AREA_DISABLED";
      } else if (var1 != null && var1.target != null) {
         FactionBase.FarmingArea var2 = findArea(var0, var1.target.plant.areaId);
         return var2 != null
               && var2.enabled
               && var1.target.plant.z == var2.z
               && var1.target.plant.x >= var2.minX
               && var1.target.plant.x <= var2.maxX
               && var1.target.plant.y >= var2.minY
               && var1.target.plant.y <= var2.maxY
            ? null
            : "FARM_AREA_CHANGED";
      } else {
         return null;
      }
   }

   private static FactionBase.StorageAssignment findStorageByKey(FactionBase var0, String var1) {
      if (var0 != null && var1 != null && !var1.isEmpty() && var0.storageAssignments != null) {
         for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
            if (var1.equals(SafehouseStorageAccess.storageKey(var3))) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static IsoGridSquare targetSquare(SafehouseFarmCareJob.CareTarget var0) {
      return var0 != null ? worldSquare(var0.plant.x, var0.plant.y, var0.plant.z) : null;
   }

   private static IsoGridSquare worldSquare(int var0, int var1, int var2) {
      return IsoWorld.instance != null && IsoWorld.instance.currentCell != null ? IsoWorld.instance.currentCell.getGridSquare(var0, var1, var2) : null;
   }

   private static SafehouseFarmCareJob.CareSession session(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.farmCare.session") : null;
      return var1 instanceof SafehouseFarmCareJob.CareSession ? (SafehouseFarmCareJob.CareSession)var1 : null;
   }

   private static synchronized boolean reserve(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, long var2) {
      for (String var5 : var1.reservationKeys()) {
         if (isReservedByOther(var0, var5, var2)) {
            return false;
         }
      }

      String var7 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         RESERVATIONS.put(var6, new SafehouseFarmCareJob.Reservation(var7, var2 + 30000L));
      }

      return true;
   }

   private static synchronized boolean reserveTarget(IsoNPC var0, SafehouseFarmCareJob.CareTarget var1, long var2) {
      if (var1 != null && var1.key != null && !isReservedByOther(var0, var1.key, var2)) {
         RESERVATIONS.put(var1.key, new SafehouseFarmCareJob.Reservation(ownerKey(var0), var2 + 30000L));
         return true;
      } else {
         return false;
      }
   }

   private static synchronized void renew(IsoNPC var0, SafehouseFarmCareJob.CareSession var1, long var2) {
      String var4 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         SafehouseFarmCareJob.Reservation var7 = RESERVATIONS.get(var6);
         if (var7 == null || var4.equals(var7.owner)) {
            RESERVATIONS.put(var6, new SafehouseFarmCareJob.Reservation(var4, var2 + 30000L));
         }
      }
   }

   private static synchronized void release(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (var1 != null) {
         String var2 = ownerKey(var0);

         for (String var4 : var1.reservationKeys()) {
            SafehouseFarmCareJob.Reservation var5 = RESERVATIONS.get(var4);
            if (var5 == null || var2.equals(var5.owner)) {
               RESERVATIONS.remove(var4);
            }
         }
      }
   }

   private static synchronized void releaseTarget(IsoNPC var0, SafehouseFarmCareJob.CareSession var1) {
      if (var1 != null && var1.target != null) {
         SafehouseFarmCareJob.Reservation var2 = RESERVATIONS.get(var1.target.key);
         if (var2 == null || ownerKey(var0).equals(var2.owner)) {
            RESERVATIONS.remove(var1.target.key);
         }

         var1.target = null;
      }
   }

   private static synchronized boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      if (var1 != null && !var1.isEmpty()) {
         SafehouseFarmCareJob.Reservation var4 = RESERVATIONS.get(var1);
         if (var4 != null && var4.expiresAtMs > var2) {
            return !ownerKey(var0).equals(var4.owner);
         } else {
            RESERVATIONS.remove(var1);
            return false;
         }
      } else {
         return false;
      }
   }

   private static synchronized void housekeep(long var0) {
      if (var0 - lastHousekeepingMs >= 5000L) {
         lastHousekeepingMs = var0;
         Iterator var2 = RESERVATIONS.entrySet().iterator();

         while (var2.hasNext()) {
            if (((SafehouseFarmCareJob.Reservation)((Entry)var2.next()).getValue()).expiresAtMs <= var0) {
               var2.remove();
            }
         }

         Iterator var3 = FAILED_TARGETS.entrySet().iterator();

         while (var3.hasNext()) {
            if ((Long)((Entry)var3.next()).getValue() <= var0) {
               var3.remove();
            }
         }
      }
   }

   private static boolean idleRetryPending(IsoNPC var0, long var1) {
      Object var3 = var0.getBlackboard().get("safehouse.farmCare.idleRetryAt");
      if (!(var3 instanceof Number)) {
         return false;
      } else if (((Number)var3).longValue() <= var1) {
         var0.getBlackboard().remove("safehouse.farmCare.idleRetryAt");
         return false;
      } else {
         return true;
      }
   }

   private static void defer(IsoNPC var0, String var1, long var2) {
      var0.getBlackboard().set("safehouse.farmCare.deferredStatus", var1);
      var0.getBlackboard().set("safehouse.farmCare.idleRetryAt", var2 + 4000L);
   }

   private static void clearDeferredStatus(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.farmCare.deferredStatus");
      }
   }

   private static String cropKey(FactionBase var0, int var1, int var2, int var3) {
      return "farm:" + (var0 != null && var0.baseId != null ? var0.baseId : "base") + ":" + var1 + ":" + var2 + ":" + var3;
   }

   private static String supplyKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      String var2 = var0 != null ? SafehouseStorageAccess.storageKey(var0) : "inventory";
      return "farm-care:" + var2 + ":" + itemId(var1);
   }

   private static int itemId(InventoryItem var0) {
      try {
         return var0 != null ? var0.getID() : 0;
      } catch (Throwable var2) {
         return System.identityHashCode(var0);
      }
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null ? var0.getNPCData().npcId : "npc@" + System.identityHashCode(var0);
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null ? var1 : "IDLE";
      }
   }

   private static String fetchTask(SafehouseFarmCareJob.CareKind var0) {
      return var0 == SafehouseFarmCareJob.CareKind.WEED_BUSH ? "FARM_FETCHING_WEED_TOOL" : "FARM_FETCHING_CARE_SUPPLY";
   }

   private static String takeTask(SafehouseFarmCareJob.CareKind var0) {
      return var0 == SafehouseFarmCareJob.CareKind.WEED_BUSH ? "FARM_TAKING_WEED_TOOL" : "FARM_TAKING_CARE_SUPPLY";
   }

   private static String moveTask(SafehouseFarmCareJob.CareKind var0) {
      if (var0 == SafehouseFarmCareJob.CareKind.WEED_GRASS || var0 == SafehouseFarmCareJob.CareKind.WEED_BUSH) {
         return "FARM_MOVING_TO_CLEAR_WEEDS";
      } else {
         return var0 != SafehouseFarmCareJob.CareKind.COMPOST && var0 != SafehouseFarmCareJob.CareKind.FERTILIZER
            ? "FARM_MOVING_TO_TREAT_CROP"
            : "FARM_MOVING_TO_FERTILIZE";
      }
   }

   private static String actionTask(SafehouseFarmCareJob.CareKind var0) {
      switch (var0) {
         case MILDEW:
            return "FARM_TREATING_MILDEW";
         case APHIDS:
            return "FARM_TREATING_APHIDS";
         case FLIES:
            return "FARM_TREATING_FLIES";
         case SLUGS:
            return "FARM_TREATING_SLUGS";
         case WEED_GRASS:
         case WEED_BUSH:
            return "FARM_CLEARING_WEEDS";
         case COMPOST:
            return "FARM_APPLYING_COMPOST";
         case FERTILIZER:
            return "FARM_APPLYING_FERTILIZER";
         default:
            return "FARM_CARING_FOR_CROP";
      }
   }

   private static String completionTask(SafehouseFarmCareJob.CareKind var0) {
      if (var0 == SafehouseFarmCareJob.CareKind.WEED_GRASS || var0 == SafehouseFarmCareJob.CareKind.WEED_BUSH) {
         return "FARM_WEED_CLEARING_COMPLETE";
      } else {
         return var0 != SafehouseFarmCareJob.CareKind.COMPOST && var0 != SafehouseFarmCareJob.CareKind.FERTILIZER
            ? "FARM_TREATMENT_COMPLETE"
            : "FARM_FERTILIZING_COMPLETE";
      }
   }

   private static String missingSupplyTask(SafehouseFarmCareJob.CareKind var0) {
      switch (var0) {
         case MILDEW:
            return "FARM_NEEDS_MILDEW_TREATMENT";
         case APHIDS:
            return "FARM_NEEDS_APHID_TREATMENT";
         case FLIES:
            return "FARM_NEEDS_FLIES_TREATMENT";
         case SLUGS:
            return "FARM_NEEDS_SLUG_TREATMENT";
         case WEED_GRASS:
         default:
            return "FARM_NEEDS_CARE_SUPPLIES";
         case WEED_BUSH:
            return "FARM_NEEDS_WEED_TOOL";
      }
   }

   private static enum CareKind {
      MILDEW,
      APHIDS,
      FLIES,
      SLUGS,
      WEED_GRASS,
      WEED_BUSH,
      COMPOST,
      FERTILIZER,
      RETURN_SUPPLY;

      static final SafehouseFarmCareJob.CareKind[] DISEASES = new SafehouseFarmCareJob.CareKind[]{MILDEW, APHIDS, FLIES, SLUGS};
   }

   private static final class CarePlan {
      final SafehouseFarmCareJob.CareKind kind;
      final SafehouseFarmCareJob.CareTarget target;
      final SafehouseFarmCareJob.SupplySource supply;
      final FarmerCureCrafting.Plan cureCraft;
      final int previousValue;

      CarePlan(
         SafehouseFarmCareJob.CareKind var1,
         SafehouseFarmCareJob.CareTarget var2,
         SafehouseFarmCareJob.SupplySource var3,
         FarmerCureCrafting.Plan var4,
         int var5
      ) {
         this.kind = var1;
         this.target = var2;
         this.supply = var3;
         this.cureCraft = var4;
         this.previousValue = var5;
      }
   }

   private static final class CareSession {
      SafehouseFarmCareJob.CareKind kind;
      SafehouseFarmCareJob.CareTarget target;
      InventoryItem item;
      FactionBase.StorageAssignment storage;
      String itemReservationKey;
      boolean borrowed;
      FarmerCureCrafting.Plan cureCraft;
      int craftInputIndex;
      int previousValue;
      InventoryItem previousPrimary;
      InventoryItem previousSecondary;
      boolean handsRestored;
      SafehouseFarmCareJob.Phase phase;
      NPCTask pendingTask;
      boolean pendingFailed;
      boolean luaQueued;
      int luaGraceTicks;
      int attempts;
      long retryAfterMs;
      boolean cleanupOnly;
      String finalTask;
      final Set<Integer> inventoryBefore = new HashSet<>();
      final Set<Integer> craftInventoryBefore = new HashSet<>();

      static SafehouseFarmCareJob.CareSession work(SafehouseFarmCareJob.CarePlan var0, InventoryItem var1, InventoryItem var2) {
         SafehouseFarmCareJob.CareSession var3 = new SafehouseFarmCareJob.CareSession();
         var3.kind = var0.kind;
         var3.target = var0.target;
         var3.cureCraft = var0.cureCraft;
         if (var0.supply != null) {
            var3.item = var0.supply.item;
            var3.storage = var0.supply.storage;
            var3.itemReservationKey = var0.supply.reservationKey;
            var3.borrowed = var0.supply.borrowed;
         }

         var3.previousValue = var0.previousValue;
         var3.previousPrimary = var1;
         var3.previousSecondary = var2;
         var3.finalTask = SafehouseFarmCareJob.completionTask(var0.kind);
         return var3;
      }

      static SafehouseFarmCareJob.CareSession returnSupply(
         InventoryItem var0, FactionBase.StorageAssignment var1, SafehouseFarmCareJob.CareKind var2, InventoryItem var3, InventoryItem var4
      ) {
         SafehouseFarmCareJob.CareSession var5 = new SafehouseFarmCareJob.CareSession();
         var5.kind = SafehouseFarmCareJob.CareKind.RETURN_SUPPLY;
         var5.item = var0;
         var5.storage = var1;
         var5.itemReservationKey = SafehouseFarmCareJob.supplyKey(var1, var0);
         var5.borrowed = true;
         var5.cleanupOnly = true;
         var5.previousPrimary = var3;
         var5.previousSecondary = var4;
         var5.phase = SafehouseFarmCareJob.Phase.RETURN_MOVE;
         var5.finalTask = "FARM_BORROWED_CARE_SUPPLY_RECOVERED";
         if (var2 == SafehouseFarmCareJob.CareKind.WEED_BUSH) {
            var5.kind = SafehouseFarmCareJob.CareKind.WEED_BUSH;
         }

         return var5;
      }

      ArrayList<String> reservationKeys() {
         ArrayList var1 = new ArrayList();
         if (this.target != null && this.target.key != null) {
            var1.add(this.target.key);
         }

         if (this.itemReservationKey != null) {
            var1.add(this.itemReservationKey);
         }

         if (this.cureCraft != null) {
            for (FarmerCureCrafting.Input var3 : this.cureCraft.inputs) {
               if (var3 != null && var3.borrowed && var3.item != null) {
                  String var4 = SafehouseFarmCareJob.supplyKey(var3.storage, var3.item);
                  if (var4 != null && !var1.contains(var4)) {
                     var1.add(var4);
                  }
               }
            }
         }

         return var1;
      }
   }

   private static final class CareTarget {
      final FarmingAreaScanner.PlantRef plant;
      final String key;
      final NPCMoveTargets.Point point;

      CareTarget(FarmingAreaScanner.PlantRef var1, String var2, NPCMoveTargets.Point var3) {
         this.plant = var1;
         this.key = var2;
         this.point = var3;
      }
   }

   private static enum Phase {
      CRAFT_FETCH_MOVE,
      CRAFT_FETCH_TRANSFER,
      CRAFT_CURE,
      FETCH_MOVE,
      FETCH_TRANSFER,
      MOVE_TO_TARGET,
      QUEUE_ACTION,
      VANILLA_ACTION,
      RETURN_MOVE,
      RETURN_TRANSFER,
      DONE;
   }

   private static final class Reservation {
      final String owner;
      final long expiresAtMs;

      Reservation(String var1, long var2) {
         this.owner = var1;
         this.expiresAtMs = var2;
      }
   }

   private static final class Selection {
      final SafehouseFarmCareJob.CarePlan plan;
      final String blockedTask;

      private Selection(SafehouseFarmCareJob.CarePlan var1, String var2) {
         this.plan = var1;
         this.blockedTask = var2;
      }

      static SafehouseFarmCareJob.Selection of(SafehouseFarmCareJob.CarePlan var0) {
         return new SafehouseFarmCareJob.Selection(var0, null);
      }

      static SafehouseFarmCareJob.Selection none(String var0) {
         return new SafehouseFarmCareJob.Selection(null, var0);
      }
   }

   private static final class SupplySource {
      final InventoryItem item;
      final FactionBase.StorageAssignment storage;
      final String reservationKey;
      final boolean borrowed;
      final double score;

      SupplySource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3, boolean var4, double var5) {
         this.item = var1;
         this.storage = var2;
         this.reservationKey = var3;
         this.borrowed = var4;
         this.score = var5;
      }

      static SafehouseFarmCareJob.SupplySource none() {
         return new SafehouseFarmCareJob.SupplySource(null, null, null, false, 0.0);
      }
   }
}
