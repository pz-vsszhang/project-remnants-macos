package npcfw.safehouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.inventory.NPCContainerAccess;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.tasks.NPCWaterFillExecutor;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.debug.DebugLog;
import zombie.entity.components.fluids.Fluid;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;

public final class SafehouseFarmerJob {
   private static final String BB_SESSION = "safehouse.farmer.session";
   private static final String BB_IDLE_RETRY_AT = "safehouse.farmer.idleRetryAt";
   private static final String BB_RECOVERY_RETRY_AT = "safehouse.farmer.recoveryRetryAt";
   private static final String CARRIER_ORIGIN_MARKER = "npcfwFarmerCarrierOrigin";
   private static final String TASK_SOURCE = "SafehouseFarmer";
   private static final float LITRES_PER_WATER_USE = 0.2F;
   private static final int MAX_WATER_USES = 10;
   private static final int MAX_ATTEMPTS = 3;
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long FAILED_TARGET_COOLDOWN_MS = 15000L;
   private static final long IDLE_POLL_MS = 4000L;
   private static final long RETRY_MS = 1000L;
   private static final long RETURN_RETRY_MS = 3000L;
   private static final HashMap<String, SafehouseFarmerJob.Reservation> RESERVATIONS = new HashMap<>();
   private static final HashMap<String, Long> FAILED_TARGETS = new HashMap<>();
   private static long lastHousekeepingMs;

   private SafehouseFarmerJob() {
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      return var0 != null && session(var0) != null;
   }

   public static boolean hasCleanupRuntimeWork(IsoNPC var0) {
      SafehouseFarmerJob.FarmerSession var1 = session(var0);
      return var1 != null && var1.cleanupOnly;
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         long var3 = System.currentTimeMillis();
         housekeep(var3);
         SafehouseFarmerJob.FarmerSession var5 = session(var0);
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
               FactionBase var7 = SafehouseManager.getInstance().getBaseForNPC(var0);
               String var8 = invalidActiveAreaTask(var7, var5);
               if (var8 != null) {
                  requestCleanup(var0, var5, var8);
                  var5 = session(var0);
               }
            }

            if (!var2 && var0.getVehicle() == null && !var0.isAsleep()) {
               if (var5 != null) {
                  renew(var0, var5, var3);
                  return tickSession(var0, var5);
               } else if (var6
                  && !SafehouseFarmCareJob.hasActiveRuntimeWork(var0)
                  && !SafehouseFarmProductionJob.hasActiveRuntimeWork(var0)
                  && !idleRetryPending(var0, var3)) {
                  FactionBase var12 = SafehouseManager.getInstance().getBaseForNPC(var0);
                  if (var12 == null || var12.farmingAreas.isEmpty()) {
                     deferIdle(var0, "FARM_AREA_NOT_SET", var3);
                     return false;
                  } else if (!var12.hasEnabledFarmingArea()) {
                     deferIdle(var0, "FARM_AREA_DISABLED", var3);
                     return false;
                  } else {
                     FarmingAreaScanner.ScanResult var13 = FarmingAreaScanner.getInstance().scan(var12);
                     if (!var13.available) {
                        deferIdle(var0, "FARM_AREA_NOT_LOADED", var3);
                        return false;
                     } else if (var13.needsWater <= 0) {
                        deferIdle(var0, "FARM_NO_CROPS_NEED_WATER", var3);
                        return false;
                     } else {
                        SafehouseFarmerJob.CarrierSearch var9 = findCarrier(var0, var12, var3);
                        if (var9.source == null) {
                           deferIdle(var0, var9.foundFillableContainer ? "FARM_NEEDS_WATER_SOURCE" : "FARM_NEEDS_WATER_CONTAINER", var3);
                           return false;
                        } else {
                           SafehouseFarmerJob.CropTarget var10 = chooseTarget(var0, var12, var13, var3);
                           if (var10 == null) {
                              deferIdle(var0, "FARM_NO_CROPS_NEED_WATER", var3);
                              return false;
                           } else {
                              SafehouseFarmerJob.FarmerSession var11 = new SafehouseFarmerJob.FarmerSession(
                                 var9.source, var10, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()
                              );
                              if (!reserve(var0, var11, var3)) {
                                 deferIdle(var0, "FARM_RESOURCE_RESERVED", var3);
                                 return false;
                              } else {
                                 var0.getBlackboard().set("safehouse.farmer.session", var11);
                                 var0.getBlackboard().remove("safehouse.farmer.idleRetryAt");
                                 var0.getTaskRunner().reset(var0);
                                 if (var11.borrowedCarrier && !isCarried(var0, var11.carrier)) {
                                    var11.phase = SafehouseFarmerJob.Phase.FETCH_CARRIER_MOVE;
                                    setTask(var0, "FARM_FETCHING_WATER_CONTAINER");
                                 } else {
                                    if (var11.borrowedCarrier) {
                                       markBorrowedCarrier(var11);
                                    }

                                    prepareCarrierOrTarget(var0, var11);
                                 }

                                 DebugLog.log("[NPCFW] Farmer watering session started at " + var11.target.key + " for " + ownerKey(var0));
                                 return true;
                              }
                           }
                        }
                     }
                  }
               } else {
                  return false;
               }
            } else {
               if (var5 != null) {
                  renew(var0, var5, var3);
                  pause(var0, var5);
                  setTask(var0, var2 ? "FARM_WATERING_PAUSED_THREAT" : "FARM_WATERING_PAUSED");
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static void ensureBorrowedCarrierRecovery(IsoNPC var0) {
      if (var0 != null && !var0.isDead() && session(var0) == null) {
         long var1 = System.currentTimeMillis();
         Object var3 = var0.getBlackboard().get("safehouse.farmer.recoveryRetryAt");
         if (!(var3 instanceof Number) || ((Number)var3).longValue() <= var1) {
            var0.getBlackboard().set("safehouse.farmer.recoveryRetryAt", var1 + 1000L);
            InventoryItem var4 = findMarkedBorrowedCarrier(var0);
            if (var4 != null) {
               FactionBase var5 = SafehouseManager.getInstance().getBaseForNPC(var0);
               FactionBase.StorageAssignment var6 = findStorageByKey(var5, borrowedCarrierOrigin(var4));
               if (var6 == null) {
                  var6 = findReturnStorage(var0, var5, var4, null);
               }

               if (var6 == null) {
                  setTask(var0, "FARM_WATER_CONTAINER_RETURN_PENDING");
               } else {
                  SafehouseFarmerJob.CarrierSource var7 = SafehouseFarmerJob.CarrierSource.borrowed(var4, var6, carrierKey(var6, var4));
                  SafehouseFarmerJob.FarmerSession var8 = new SafehouseFarmerJob.FarmerSession(
                     var7, null, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()
                  );
                  var8.cleanupOnly = true;
                  var8.finalTask = "FARM_BORROWED_CONTAINER_RECOVERED";
                  var8.phase = SafehouseFarmerJob.Phase.RETURN_CARRIER_MOVE;
                  if (reserve(var0, var8, var1)) {
                     var0.getBlackboard().set("safehouse.farmer.session", var8);
                     var0.getBlackboard().remove("safehouse.farmer.recoveryRetryAt");
                     var0.getTaskRunner().reset(var0);
                     setTask(var0, "FARM_RETURNING_WATER_CONTAINER");
                  }
               }
            }
         }
      }
   }

   public static boolean requestJobChangeCleanup(IsoNPC var0) {
      SafehouseFarmerJob.FarmerSession var1 = session(var0);
      if (var1 == null) {
         return false;
      } else {
         requestCleanup(var0, var1, "FARM_JOB_CHANGED");
         return hasActiveRuntimeWork(var0);
      }
   }

   public static void pauseForExternalAction(IsoNPC var0, String var1) {
      SafehouseFarmerJob.FarmerSession var2 = session(var0);
      if (var0 != null && var2 != null) {
         renew(var0, var2, System.currentTimeMillis());
         pause(var0, var2);
         setTask(var0, var1 != null ? var1 : "FARM_WATERING_PAUSED");
      }
   }

   public static void cancel(IsoNPC var0) {
      SafehouseFarmerJob.FarmerSession var1 = session(var0);
      if (var0 != null && var1 != null) {
         cancelLua(var0);
         restoreHands(var0, var1);
         release(var0, var1);
         var0.getBlackboard().remove("safehouse.farmer.session");
         var0.getTaskRunner().reset(var0);
      }
   }

   public static void cancelAndRecover(IsoNPC var0) {
      SafehouseFarmerJob.FarmerSession var1 = session(var0);
      if (var0 != null) {
         cancelLua(var0);
         if (var1 != null) {
            restoreHands(var0, var1);
            returnCarrierDirect(var0, var1);
            release(var0, var1);
            var0.getBlackboard().remove("safehouse.farmer.session");
         } else {
            InventoryItem var2 = findMarkedBorrowedCarrier(var0);
            if (var2 != null) {
               returnMarkedCarrierDirect(var0, var2);
            }
         }

         var0.getTaskRunner().reset(var0);
      }
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      FAILED_TARGETS.clear();
      lastHousekeepingMs = 0L;
      FarmingAreaScanner.getInstance().invalidate();
      FarmingCatalog.getInstance().invalidate();
   }

   static synchronized boolean isTargetReservedByOther(IsoNPC var0, String var1, long var2) {
      return isReservedByOther(var0, var1, var2);
   }

   private static boolean tickSession(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1.retryAfterMs > System.currentTimeMillis()) {
         return true;
      } else {
         switch (var1.phase) {
            case FETCH_CARRIER_MOVE:
               return tickFetchCarrierMove(var0, var1);
            case FETCH_CARRIER_TRANSFER:
               return tickFetchCarrierTransfer(var0, var1);
            case FILL_CARRIER_MOVE:
               return tickFillCarrierMove(var0, var1);
            case FILL_CARRIER_ACTION:
               return tickFillCarrierAction(var0, var1);
            case MOVE_TO_CROP:
               return tickMoveToCrop(var0, var1);
            case QUEUE_WATER:
               return tickQueueWater(var0, var1);
            case WATER_ACTION:
               return tickWaterAction(var0, var1);
            case SELECT_NEXT_CROP:
               return tickSelectNextCrop(var0, var1);
            case RETURN_CARRIER_MOVE:
               return tickReturnCarrierMove(var0, var1);
            case RETURN_CARRIER_TRANSFER:
               return tickReturnCarrierTransfer(var0, var1);
            default:
               finish(var0, var1);
               return false;
         }
      }
   }

   private static boolean tickFetchCarrierMove(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (isCarried(var0, var1.carrier)) {
         markBorrowedCarrier(var1);
         clearPending(var1);
         prepareCarrierOrTarget(var0, var1);
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.carrierStorage);
         if (var2 == null || !var2.contains(var1.carrier)) {
            return terminalFailure(var0, var1, "FARM_NEEDS_WATER_CONTAINER", "reserved water container disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.phase = SafehouseFarmerJob.Phase.FETCH_CARRIER_TRANSFER;
            clearPending(var1);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.carrierStorage), "FARM_FETCHING_WATER_CONTAINER");
         }
      }
   }

   private static boolean tickFetchCarrierTransfer(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (isCarried(var0, var1.carrier)) {
         markBorrowedCarrier(var1);
         clearPending(var1);
         prepareCarrierOrTarget(var0, var1);
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         return terminalFailure(var0, var1, "FARM_NEEDS_WATER_CONTAINER", "water-container transfer failed");
      } else {
         var1.pendingFailed = false;
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.carrierStorage);
         if (var2 != null && var2.contains(var1.carrier) && NPCContainerAccess.canReachContainer(var0, var2)) {
            NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.carrier, var2);
            queuePending(var0, var1, var3);
            setTask(var0, "FARM_TAKING_WATER_CONTAINER");
            return true;
         } else {
            var1.phase = SafehouseFarmerJob.Phase.FETCH_CARRIER_MOVE;
            return true;
         }
      }
   }

   private static boolean tickFillCarrierMove(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (!isCarried(var0, var1.carrier)) {
         return terminalFailure(var0, var1, "FARM_NEEDS_WATER_CONTAINER", "water container is no longer carried");
      } else if (waterUses(var1.carrier) > 0) {
         var1.phase = SafehouseFarmerJob.Phase.MOVE_TO_CROP;
         clearPending(var1);
         return true;
      } else {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         SafehouseWaterSourceAccess.SourceCandidate var3 = SafehouseWaterSourceAccess.nearestUsableSource(var2, var0, var1.carrier, null);
         if (var3 == null) {
            var1.finalTask = "FARM_NEEDS_WATER_SOURCE";
            beginFinish(var0, var1);
            return true;
         } else {
            var1.waterSource = var3.object;
            var1.waterPoint = var3.point;
            if (SafehouseWaterSourceAccess.canReachSource(var0, var3.object)) {
               var1.phase = SafehouseFarmerJob.Phase.FILL_CARRIER_ACTION;
               clearPending(var1);
               return true;
            } else {
               return ensureMove(var0, var1, var3.point, "FARM_MOVING_TO_WATER_SOURCE");
            }
         }
      }
   }

   private static boolean tickFillCarrierAction(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (waterUses(var1.carrier) > 0) {
         clearPending(var1);
         var1.attempts = 0;
         var1.phase = SafehouseFarmerJob.Phase.MOVE_TO_CROP;
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         var1.finalTask = "FARM_NEEDS_WATER_SOURCE";
         beginFinish(var0, var1);
         return true;
      } else {
         var1.pendingFailed = false;
         if (var1.waterSource != null && SafehouseWaterSourceAccess.canReachSource(var0, var1.waterSource)) {
            FluidContainer var2 = var1.carrier.getFluidContainer();
            if (var2 != null && !(var2.getFreeCapacity() <= 0.001F)) {
               NPCTask var3 = NPCWaterFillExecutor.fill(var1.carrier, var1.waterSource, var2.getFreeCapacity());
               queuePending(var0, var1, var3);
               setTask(var0, "FARM_FILLING_WATER_CONTAINER");
               return true;
            } else {
               var1.finalTask = "FARM_NEEDS_WATER_CONTAINER";
               beginFinish(var0, var1);
               return true;
            }
         } else {
            var1.phase = SafehouseFarmerJob.Phase.FILL_CARRIER_MOVE;
            return true;
         }
      }
   }

   private static boolean tickMoveToCrop(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1.target == null) {
         var1.phase = SafehouseFarmerJob.Phase.SELECT_NEXT_CROP;
         return true;
      } else if (!isCarried(var0, var1.carrier)) {
         return terminalFailure(var0, var1, "FARM_NEEDS_WATER_CONTAINER", "water container was lost before watering");
      } else if (waterUses(var1.carrier) <= 0) {
         var1.phase = SafehouseFarmerJob.Phase.FILL_CARRIER_MOVE;
         return true;
      } else {
         IsoGridSquare var2 = cropSquare(var1.target);
         if (var2 == null) {
            return skipTarget(var0, var1, "crop square unloaded");
         } else {
            if (var1.cropPoint == null) {
               var1.cropPoint = NPCMoveTargets.resolveInteractionPoint(var0, var1.target.x, var1.target.y, var1.target.z, false);
            }

            if (var1.cropPoint != null && NPCMoveTargets.isAtPoint(var0, var1.cropPoint, 2.25F)) {
               clearPending(var1);
               var1.phase = SafehouseFarmerJob.Phase.QUEUE_WATER;
               return true;
            } else {
               return ensureMove(var0, var1, var1.cropPoint, "FARM_MOVING_TO_CROP");
            }
         }
      }
   }

   private static boolean tickQueueWater(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1.target == null) {
         var1.phase = SafehouseFarmerJob.Phase.SELECT_NEXT_CROP;
         return true;
      } else {
         IsoGridSquare var2 = cropSquare(var1.target);
         if (var2 == null) {
            return skipTarget(var0, var1, "crop square unloaded");
         } else {
            int var3 = Math.min(10, Math.min(waterUses(var1.carrier), Math.max(1, (int)Math.ceil((100 - var1.target.waterLevel) / 10.0))));
            if (var3 <= 0) {
               var1.phase = SafehouseFarmerJob.Phase.FILL_CARRIER_MOVE;
               return true;
            } else {
               equipCarrier(var0, var1);
               Boolean var4 = callLuaBoolean("NPCFW_queueFarmerWater", var0, var1.carrier, (double)var3, var2);
               if (!Boolean.TRUE.equals(var4)) {
                  restoreHands(var0, var1);
                  if (++var1.attempts >= 3) {
                     return skipTarget(var0, var1, "vanilla watering action unavailable");
                  } else {
                     var1.retryAfterMs = System.currentTimeMillis() + 1000L;
                     var1.phase = SafehouseFarmerJob.Phase.MOVE_TO_CROP;
                     return true;
                  }
               } else {
                  var1.luaQueued = true;
                  var1.luaGraceTicks = 0;
                  var1.attempts = 0;
                  var1.phase = SafehouseFarmerJob.Phase.WATER_ACTION;
                  setTask(var0, "FARM_WATERING_CROP");
                  return true;
               }
            }
         }
      }
   }

   private static boolean tickWaterAction(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      setTask(var0, "FARM_WATERING_CROP");
      String var2 = callLuaString("NPCFW_farmerActionStatus", var0);
      if ("complete".equals(var2)) {
         var1.luaQueued = false;
         restoreHands(var0, var1);
         var1.wateredCrops++;
         releaseTarget(var0, var1);
         FarmingAreaScanner.getInstance().invalidate();
         var1.phase = SafehouseFarmerJob.Phase.SELECT_NEXT_CROP;
         var1.attempts = 0;
         return true;
      } else {
         if ("failed".equals(var2) || "cancelled".equals(var2) || farmerActionVanished(var0, var1, var2)) {
            var1.luaQueued = false;
            restoreHands(var0, var1);
            if (++var1.attempts >= 3) {
               return skipTarget(var0, var1, "vanilla watering action failed");
            }

            var1.retryAfterMs = System.currentTimeMillis() + 1000L;
            var1.phase = SafehouseFarmerJob.Phase.MOVE_TO_CROP;
         }

         return true;
      }
   }

   private static boolean tickSelectNextCrop(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      releaseTarget(var0, var1);
      if (var1.cleanupOnly) {
         beginFinish(var0, var1);
         return true;
      } else {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var2 != null && !var2.farmingAreas.isEmpty() && var2.hasEnabledFarmingArea()) {
            FarmingAreaScanner.getInstance().invalidate();
            FarmingAreaScanner.ScanResult var3 = FarmingAreaScanner.getInstance().scan(var2);
            SafehouseFarmerJob.CropTarget var4 = chooseTarget(var0, var2, var3, System.currentTimeMillis());
            if (var4 == null) {
               var1.finalTask = var1.wateredCrops > 0 ? "FARM_WATERING_COMPLETE" : "FARM_NO_CROPS_NEED_WATER";
               beginFinish(var0, var1);
               return true;
            } else if (!reserveTarget(var0, var1, var4, System.currentTimeMillis())) {
               var1.retryAfterMs = System.currentTimeMillis() + 1000L;
               setTask(var0, "FARM_RESOURCE_RESERVED");
               return true;
            } else {
               var1.target = var4;
               var1.cropPoint = var4.point;
               var1.attempts = 0;
               prepareCarrierOrTarget(var0, var1);
               setTask(var0, waterUses(var1.carrier) > 0 ? "FARM_SELECTING_NEXT_CROP" : "FARM_MOVING_TO_WATER_SOURCE");
               return true;
            }
         } else {
            var1.finalTask = var2 != null && !var2.farmingAreas.isEmpty() ? "FARM_AREA_DISABLED" : "FARM_AREA_NOT_SET";
            beginFinish(var0, var1);
            return true;
         }
      }
   }

   private static boolean tickReturnCarrierMove(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (!var1.borrowedCarrier) {
         finish(var0, var1);
         return false;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.carrierStorage);
         if (var2 != null && var2.contains(var1.carrier)) {
            clearBorrowedCarrierMarker(var1.carrier);
            finish(var0, var1);
            return false;
         } else if (!isCarried(var0, var1.carrier)) {
            var1.finalTask = "FARM_WATER_CONTAINER_RETURN_FAILED";
            finish(var0, var1);
            return false;
         } else {
            restoreHands(var0, var1);
            if (var2 == null || !SafehouseStorageAccess.storageCanAccept(var2, var1.carrier, var0)) {
               FactionBase.StorageAssignment var3 = findReturnStorage(
                  var0, SafehouseManager.getInstance().getBaseForNPC(var0), var1.carrier, SafehouseStorageAccess.storageKey(var1.carrierStorage)
               );
               if (var3 == null) {
                  var1.retryAfterMs = System.currentTimeMillis() + 3000L;
                  setTask(var0, "FARM_WATER_CONTAINER_RETURN_PENDING");
                  return true;
               }

               var1.carrierStorage = var3;
               markBorrowedCarrier(var1);
               var2 = SafehouseStorageAccess.resolveStorage(var3);
            }

            if (NPCContainerAccess.canReachContainer(var0, var2)) {
               clearPending(var1);
               var1.phase = SafehouseFarmerJob.Phase.RETURN_CARRIER_TRANSFER;
               return true;
            } else {
               return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.carrierStorage), "FARM_RETURNING_WATER_CONTAINER");
            }
         }
      }
   }

   private static boolean tickReturnCarrierTransfer(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.carrierStorage);
      if (var2 != null && var2.contains(var1.carrier)) {
         clearBorrowedCarrierMarker(var1.carrier);
         finish(var0, var1);
         return false;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         var1.attempts = 0;
         var1.retryAfterMs = System.currentTimeMillis() + 3000L;
         var1.phase = SafehouseFarmerJob.Phase.RETURN_CARRIER_MOVE;
         setTask(var0, "FARM_WATER_CONTAINER_RETURN_PENDING");
         return true;
      } else {
         var1.pendingFailed = false;
         if (var2 != null
            && isCarried(var0, var1.carrier)
            && NPCContainerAccess.canReachContainer(var0, var2)
            && SafehouseStorageAccess.storageCanAccept(var2, var1.carrier, var0)) {
            restoreHands(var0, var1);
            NPCTask var3 = NPCItemTransferExecutor.storeInContainer(var1.carrier, var2);
            queuePending(var0, var1, var3);
            setTask(var0, "FARM_RETURNING_WATER_CONTAINER");
            return true;
         } else {
            var1.phase = SafehouseFarmerJob.Phase.RETURN_CARRIER_MOVE;
            return true;
         }
      }
   }

   private static void prepareCarrierOrTarget(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      clearPending(var1);
      var1.waterSource = null;
      var1.waterPoint = null;
      var1.phase = waterUses(var1.carrier) > 0 ? SafehouseFarmerJob.Phase.MOVE_TO_CROP : SafehouseFarmerJob.Phase.FILL_CARRIER_MOVE;
   }

   private static void beginFinish(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      cancelLua(var0);
      restoreHands(var0, var1);
      releaseTarget(var0, var1);
      clearPending(var1);
      if (var1.borrowedCarrier && isCarried(var0, var1.carrier)) {
         var1.cleanupOnly = true;
         var1.phase = SafehouseFarmerJob.Phase.RETURN_CARRIER_MOVE;
         var1.attempts = 0;
         var1.retryAfterMs = 0L;
         setTask(var0, "FARM_RETURNING_WATER_CONTAINER");
      } else {
         finish(var0, var1);
      }
   }

   private static void requestCleanup(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, String var2) {
      if (var0 != null && var1 != null) {
         var1.cleanupOnly = true;
         var1.finalTask = var2;
         beginFinish(var0, var1);
      }
   }

   private static void pause(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1 != null) {
         cancelLua(var0);
         restoreHands(var0, var1);
         if (var1.phase == SafehouseFarmerJob.Phase.WATER_ACTION || var1.phase == SafehouseFarmerJob.Phase.QUEUE_WATER) {
            var1.phase = SafehouseFarmerJob.Phase.MOVE_TO_CROP;
         }

         var1.luaQueued = false;
         clearPending(var1);
         if (var0.getTaskRunner() != null) {
            var0.getTaskRunner().reset(var0);
         }
      }
   }

   private static boolean ensureMove(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, NPCMoveTargets.Point var2, String var3) {
      if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.attempts >= 3) {
               if (var1.phase == SafehouseFarmerJob.Phase.MOVE_TO_CROP) {
                  return skipTarget(var0, var1, "crop path failed");
               }

               if (var1.phase == SafehouseFarmerJob.Phase.RETURN_CARRIER_MOVE) {
                  var1.retryAfterMs = System.currentTimeMillis() + 3000L;
                  setTask(var0, "FARM_WATER_CONTAINER_RETURN_PENDING");
                  return true;
               }

               return terminalFailure(var0, var1, var3 + "_BLOCKED", "movement failed during " + var1.phase);
            }
         }

         if (var2 == null) {
            if (var1.phase == SafehouseFarmerJob.Phase.MOVE_TO_CROP) {
               return skipTarget(var0, var1, "no crop interaction point");
            } else if (var1.phase == SafehouseFarmerJob.Phase.RETURN_CARRIER_MOVE) {
               var1.retryAfterMs = System.currentTimeMillis() + 3000L;
               setTask(var0, "FARM_WATER_CONTAINER_RETURN_PENDING");
               return true;
            } else {
               return terminalFailure(var0, var1, var3 + "_BLOCKED", "no interaction point during " + var1.phase);
            }
         } else {
            NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseFarmer");
            NPCMoveTargets.markWalkOnly(var4);
            queuePending(var0, var1, var4);
            setTask(var0, var3);
            return true;
         }
      }
   }

   private static boolean skipTarget(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, String var2) {
      if (var1.target != null) {
         FAILED_TARGETS.put(var1.target.key, System.currentTimeMillis() + 15000L);
         DebugLog.log("[NPCFW] Farmer deferred crop " + var1.target.key + " (" + var2 + ")");
      }

      cancelLua(var0);
      restoreHands(var0, var1);
      releaseTarget(var0, var1);
      clearPending(var1);
      var1.attempts = 0;
      var1.phase = SafehouseFarmerJob.Phase.SELECT_NEXT_CROP;
      return true;
   }

   private static boolean terminalFailure(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, String var2, String var3) {
      DebugLog.log("[NPCFW] Farmer cycle failed (" + var3 + ") for " + ownerKey(var0));
      var1.finalTask = var2;
      beginFinish(var0, var1);
      return hasActiveRuntimeWork(var0);
   }

   private static void finish(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      cancelLua(var0);
      restoreHands(var0, var1);
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.farmer.session");
      var0.getTaskRunner().reset(var0);
      FarmingAreaScanner.getInstance().invalidate();
      setTask(var0, var1.finalTask);
      DebugLog.log("[NPCFW] Farmer watering session finished; crops=" + var1.wateredCrops + "; result=" + var1.finalTask + " for " + ownerKey(var0));
   }

   private static SafehouseFarmerJob.CarrierSearch findCarrier(IsoNPC var0, FactionBase var1, long var2) {
      SafehouseFarmerJob.CarrierSearch var4 = new SafehouseFarmerJob.CarrierSearch();
      if (var0 != null && var0.getInventory() != null) {
         Iterator var5 = new ArrayList<>(var0.getInventory().getItems()).iterator();

         while (true) {
            if (!var5.hasNext()) {
               SafehouseFarmerJob.CarrierSource var17 = null;
               float var18 = Float.MAX_VALUE;
               if (var1 != null && var1.storageAssignments != null) {
                  for (FactionBase.StorageAssignment var20 : var1.storageAssignments) {
                     ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var20);
                     if (var9 != null && var9.getItems() != null) {
                        for (InventoryItem var11 : new ArrayList<>(var9.getItems())) {
                           if (isFillableWaterCarrier(var11)) {
                              var4.foundFillableContainer = true;
                              String var12 = carrierKey(var20, var11);
                              if (!isReservedByOther(var0, var12, var2) && var0.getInventory().hasRoomFor(var0, var11)) {
                                 int var13 = waterUses(var11);
                                 if (var13 > 0 || SafehouseWaterSourceAccess.nearestUsableSource(var1, var0, var11, null) != null) {
                                    float var14 = var0.getX() - (var20.x + 0.5F);
                                    float var15 = var0.getY() - (var20.y + 0.5F);
                                    float var16 = var14 * var14
                                       + var15 * var15
                                       + (var13 > 0 ? 0.0F : 2000.0F)
                                       + carrierPreference(var11)
                                       + SafehouseStorageAccess.roleMatchPenalty(var20, "TOOLS_FARMING");
                                    if (var16 < var18) {
                                       var18 = var16;
                                       var17 = SafehouseFarmerJob.CarrierSource.borrowed(var11, var20, var12);
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }

                  var4.source = var17;
                  return var4;
               }

               return var4;
            }

            InventoryItem var6 = (InventoryItem)var5.next();
            if (isFillableWaterCarrier(var6)) {
               var4.foundFillableContainer = true;
               if (waterUses(var6) > 0 || SafehouseWaterSourceAccess.nearestUsableSource(var1, var0, var6, null) != null) {
                  String var7 = borrowedCarrierOrigin(var6);
                  if (!var7.isEmpty()) {
                     FactionBase.StorageAssignment var8 = findStorageByKey(var1, var7);
                     if (var8 == null) {
                        var8 = findReturnStorage(var0, var1, var6, null);
                     }

                     if (var8 == null) {
                        continue;
                     }

                     var4.source = SafehouseFarmerJob.CarrierSource.borrowed(var6, var8, carrierKey(var8, var6));
                     break;
                  }

                  var4.source = SafehouseFarmerJob.CarrierSource.carried(var6);
                  break;
               }
            }
         }

         return var4;
      } else {
         return var4;
      }
   }

   private static SafehouseFarmerJob.CropTarget chooseTarget(IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, long var3) {
      if (var0 != null && var1 != null && var2 != null && var2.available) {
         SafehouseFarmerJob.CropTarget var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FarmingAreaScanner.PlantRef var8 : var2.plants) {
            if (var8 != null && var8.needsWater) {
               String var9 = cropKey(var1, var8);
               Long var10 = FAILED_TARGETS.get(var9);
               if ((var10 == null || var10 <= var3)
                  && !isReservedByOther(var0, var9, var3)
                  && !SafehouseFarmCareJob.isTargetReservedByOther(var0, var9, var3)
                  && !SafehouseFarmProductionJob.isTargetReservedByOther(var0, var9, var3)
                  && cropSquare(var8) != null) {
                  NPCMoveTargets.Point var11 = NPCMoveTargets.resolveInteractionPoint(var0, var8.x, var8.y, var8.z, false);
                  if (var11 != null) {
                     float var12 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var11.x, var11.y);
                     float var13 = var12 + var8.waterLevel * 10.0F - (var8.criticalWater ? 100000.0F : 0.0F);
                     if (var13 < var6) {
                        var6 = var13;
                        var5 = new SafehouseFarmerJob.CropTarget(var8, var9, var11);
                     }
                  }
               }
            }
         }

         return var5;
      } else {
         return null;
      }
   }

   private static String invalidActiveAreaTask(FactionBase var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var0 == null || var0.farmingAreas.isEmpty()) {
         return "FARM_AREA_NOT_SET";
      } else if (!var0.hasEnabledFarmingArea()) {
         return "FARM_AREA_DISABLED";
      } else if (var1 != null && var1.target != null && var1.target.plant != null) {
         FactionBase.FarmingArea var2 = findFarmingArea(var0, var1.target.plant.areaId);
         return var2 != null
               && var2.enabled
               && var1.target.z == var2.z
               && var1.target.x >= var2.minX
               && var1.target.x <= var2.maxX
               && var1.target.y >= var2.minY
               && var1.target.y <= var2.maxY
            ? null
            : "FARM_AREA_CHANGED";
      } else {
         return null;
      }
   }

   private static FactionBase.FarmingArea findFarmingArea(FactionBase var0, String var1) {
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

   private static boolean isFillableWaterCarrier(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         FluidContainer var1;
         try {
            var1 = var0.getFluidContainer();
         } catch (Throwable var3) {
            return false;
         }

         if (var1 == null || var1.getCapacity() + 0.001F < 0.2F) {
            return false;
         } else if (var1.isEmpty()) {
            return true;
         } else {
            try {
               return var1.isPrimaryFluid(Fluid.Water)
                  || var1.isPrimaryFluid(Fluid.TaintedWater)
                  || var1.isPrimaryFluidType("Water")
                  || var1.isPrimaryFluidType("TaintedWater");
            } catch (Throwable var4) {
               return false;
            }
         }
      }
   }

   private static int waterUses(InventoryItem var0) {
      if (!isFillableWaterCarrier(var0)) {
         return 0;
      } else {
         FluidContainer var1 = var0.getFluidContainer();
         return var1 != null && !var1.isEmpty() ? Math.max(0, (int)Math.floor((var1.getAmount() + 1.0E-4F) / 0.2F)) : 0;
      }
   }

   private static float carrierPreference(InventoryItem var0) {
      String var1 = var0 != null && var0.getFullType() != null ? var0.getFullType().toLowerCase(Locale.ROOT) : "";
      if (var1.contains("wateringcan")) {
         return -1000.0F;
      } else if (var1.contains("bucket")) {
         return -500.0F;
      } else {
         return var1.contains("bottle") ? -100.0F : 0.0F;
      }
   }

   private static FactionBase.StorageAssignment findReturnStorage(IsoNPC var0, FactionBase var1, InventoryItem var2, String var3) {
      if (var0 != null && var1 != null && var2 != null && var1.storageAssignments != null) {
         FactionBase.StorageAssignment var4 = null;

         for (FactionBase.StorageAssignment var6 : var1.storageAssignments) {
            String var7 = SafehouseStorageAccess.storageKey(var6);
            if (var3 == null || !var3.equals(var7)) {
               ItemContainer var8 = SafehouseStorageAccess.resolveStorage(var6);
               if (var8 != null && SafehouseStorageAccess.storageCanAccept(var8, var2, var0)) {
                  if (SafehouseStorageAccess.acceptsRole(var6, "TOOLS_FARMING")) {
                     return var6;
                  }

                  if (var4 == null) {
                     var4 = var6;
                  }
               }
            }
         }

         return var4;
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

   private static IsoGridSquare cropSquare(SafehouseFarmerJob.CropTarget var0) {
      return var0 != null ? cropSquare(var0.plant) : null;
   }

   private static IsoGridSquare cropSquare(FarmingAreaScanner.PlantRef var0) {
      return var0 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null
         ? IsoWorld.instance.currentCell.getGridSquare(var0.x, var0.y, var0.z)
         : null;
   }

   private static void queuePending(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, NPCTask var2) {
      if (var0 != null && var1 != null && var2 != null) {
         var0.getTaskRunner().addTask(var0, var2);
         var1.pendingTask = var2;
      }
   }

   private static boolean settlePending(SafehouseFarmerJob.FarmerSession var0) {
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

   private static void clearPending(SafehouseFarmerJob.FarmerSession var0) {
      if (var0 != null) {
         var0.pendingTask = null;
         var0.pendingFailed = false;
      }
   }

   private static boolean farmerActionVanished(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, String var2) {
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
         DebugLog.log("[NPCFW] Farmer Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   private static void equipCarrier(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var0 != null && var1 != null && isCarried(var0, var1.carrier)) {
         var0.setPrimaryHandItem(var1.carrier);
         if (var0.getSecondaryHandItem() == var1.carrier) {
            var0.setSecondaryHandItem(null);
         }
      }
   }

   private static void restoreHands(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var0 != null && var1 != null) {
         if (var0.getPrimaryHandItem() == var1.carrier) {
            var0.setPrimaryHandItem(isCarried(var0, var1.previousPrimary) ? var1.previousPrimary : null);
         }

         if (var0.getSecondaryHandItem() == var1.carrier) {
            var0.setSecondaryHandItem(isCarried(var0, var1.previousSecondary) ? var1.previousSecondary : null);
         }
      }
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && var0.getInventory() != null && var1.getContainer() == var0.getInventory();
   }

   private static void markBorrowedCarrier(SafehouseFarmerJob.FarmerSession var0) {
      if (var0 != null && var0.borrowedCarrier && var0.carrier != null && var0.carrierStorage != null) {
         try {
            KahluaTable var1 = var0.carrier.getModData();
            if (var1 != null) {
               var1.rawset("npcfwFarmerCarrierOrigin", SafehouseStorageAccess.storageKey(var0.carrierStorage));
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static String borrowedCarrierOrigin(InventoryItem var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            KahluaTable var1 = var0.getModData();
            Object var2 = var1 != null ? var1.rawget("npcfwFarmerCarrierOrigin") : null;
            return var2 != null ? String.valueOf(var2) : "";
         } catch (Throwable var3) {
            return "";
         }
      }
   }

   private static void clearBorrowedCarrierMarker(InventoryItem var0) {
      if (var0 != null) {
         try {
            KahluaTable var1 = var0.getModData();
            if (var1 != null) {
               var1.rawset("npcfwFarmerCarrierOrigin", null);
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static InventoryItem findMarkedBorrowedCarrier(IsoNPC var0) {
      if (var0 != null && var0.getInventory() != null) {
         for (InventoryItem var2 : new ArrayList<>(var0.getInventory().getItems())) {
            if (!borrowedCarrierOrigin(var2).isEmpty()) {
               return var2;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static boolean returnCarrierDirect(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1 != null && var1.borrowedCarrier && isCarried(var0, var1.carrier)) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         FactionBase.StorageAssignment var3 = var1.carrierStorage;
         ItemContainer var4 = SafehouseStorageAccess.resolveStorage(var3);
         if (var4 == null || !SafehouseStorageAccess.storageCanAccept(var4, var1.carrier, var0)) {
            var3 = findReturnStorage(var0, var2, var1.carrier, null);
            var4 = SafehouseStorageAccess.resolveStorage(var3);
         }

         if (var4 != null && SafehouseStorageAccess.storageCanAccept(var4, var1.carrier, var0)) {
            try {
               var4.AddItem(var1.carrier);
               var4.setDrawDirty(true);
               var0.getInventory().setDrawDirty(true);
               if (var1.carrier.getContainer() == var4) {
                  clearBorrowedCarrierMarker(var1.carrier);
                  return true;
               }
            } catch (Throwable var6) {
            }

            return false;
         } else {
            return false;
         }
      } else {
         return true;
      }
   }

   private static boolean returnMarkedCarrierDirect(IsoNPC var0, InventoryItem var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      FactionBase.StorageAssignment var3 = findStorageByKey(var2, borrowedCarrierOrigin(var1));
      SafehouseFarmerJob.FarmerSession var4 = new SafehouseFarmerJob.FarmerSession(
         SafehouseFarmerJob.CarrierSource.borrowed(var1, var3, carrierKey(var3, var1)), null, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()
      );
      return returnCarrierDirect(var0, var4);
   }

   private static SafehouseFarmerJob.FarmerSession session(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.farmer.session") : null;
      return var1 instanceof SafehouseFarmerJob.FarmerSession ? (SafehouseFarmerJob.FarmerSession)var1 : null;
   }

   private static synchronized boolean reserve(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, long var2) {
      for (String var5 : var1.reservationKeys()) {
         if (isReservedByOther(var0, var5, var2)) {
            return false;
         }
      }

      String var7 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         RESERVATIONS.put(var6, new SafehouseFarmerJob.Reservation(var7, var2 + 30000L));
      }

      return true;
   }

   private static synchronized boolean reserveTarget(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, SafehouseFarmerJob.CropTarget var2, long var3) {
      if (var2 != null && !isReservedByOther(var0, var2.key, var3)) {
         RESERVATIONS.put(var2.key, new SafehouseFarmerJob.Reservation(ownerKey(var0), var3 + 30000L));
         return true;
      } else {
         return false;
      }
   }

   private static synchronized void renew(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1, long var2) {
      String var4 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         SafehouseFarmerJob.Reservation var7 = RESERVATIONS.get(var6);
         if (var7 == null || var4.equals(var7.owner)) {
            RESERVATIONS.put(var6, new SafehouseFarmerJob.Reservation(var4, var2 + 30000L));
         }
      }
   }

   private static synchronized void release(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1 != null) {
         String var2 = ownerKey(var0);

         for (String var4 : var1.reservationKeys()) {
            SafehouseFarmerJob.Reservation var5 = RESERVATIONS.get(var4);
            if (var5 == null || var2.equals(var5.owner)) {
               RESERVATIONS.remove(var4);
            }
         }
      }
   }

   private static synchronized void releaseTarget(IsoNPC var0, SafehouseFarmerJob.FarmerSession var1) {
      if (var1 != null && var1.target != null) {
         SafehouseFarmerJob.Reservation var2 = RESERVATIONS.get(var1.target.key);
         if (var2 == null || ownerKey(var0).equals(var2.owner)) {
            RESERVATIONS.remove(var1.target.key);
         }

         var1.target = null;
         var1.cropPoint = null;
      }
   }

   private static synchronized boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      if (var1 != null && !var1.isEmpty()) {
         SafehouseFarmerJob.Reservation var4 = RESERVATIONS.get(var1);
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
            if (((SafehouseFarmerJob.Reservation)((Entry)var2.next()).getValue()).expiresAtMs <= var0) {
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
      Object var3 = var0.getBlackboard().get("safehouse.farmer.idleRetryAt");
      if (!(var3 instanceof Number)) {
         return false;
      } else if (((Number)var3).longValue() <= var1) {
         var0.getBlackboard().remove("safehouse.farmer.idleRetryAt");
         return false;
      } else {
         return true;
      }
   }

   private static void deferIdle(IsoNPC var0, String var1, long var2) {
      setTask(var0, var1);
      var0.getBlackboard().set("safehouse.farmer.idleRetryAt", var2 + 4000L);
   }

   private static String cropKey(FactionBase var0, FarmingAreaScanner.PlantRef var1) {
      return "farm:" + (var0 != null && var0.baseId != null ? var0.baseId : "base") + ":" + var1.x + ":" + var1.y + ":" + var1.z;
   }

   private static String carrierKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      String var2 = var0 != null ? SafehouseStorageAccess.storageKey(var0) : "inventory";

      int var3;
      try {
         var3 = var1 != null ? var1.getID() : 0;
      } catch (Throwable var5) {
         var3 = System.identityHashCode(var1);
      }

      return "farm-carrier:" + var2 + ":" + var3;
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null ? var0.getNPCData().npcId : "npc@" + System.identityHashCode(var0);
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null ? var1 : "IDLE";
      }
   }

   private static final class CarrierSearch {
      SafehouseFarmerJob.CarrierSource source;
      boolean foundFillableContainer;
   }

   private static final class CarrierSource {
      final InventoryItem item;
      final FactionBase.StorageAssignment storage;
      final String reservationKey;
      final boolean borrowed;

      private CarrierSource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3, boolean var4) {
         this.item = var1;
         this.storage = var2;
         this.reservationKey = var3;
         this.borrowed = var4;
      }

      static SafehouseFarmerJob.CarrierSource carried(InventoryItem var0) {
         return new SafehouseFarmerJob.CarrierSource(var0, null, SafehouseFarmerJob.carrierKey(null, var0), false);
      }

      static SafehouseFarmerJob.CarrierSource borrowed(InventoryItem var0, FactionBase.StorageAssignment var1, String var2) {
         return new SafehouseFarmerJob.CarrierSource(var0, var1, var2, true);
      }
   }

   private static final class CropTarget {
      final FarmingAreaScanner.PlantRef plant;
      final String key;
      final NPCMoveTargets.Point point;
      final int x;
      final int y;
      final int z;
      final int waterLevel;

      CropTarget(FarmingAreaScanner.PlantRef var1, String var2, NPCMoveTargets.Point var3) {
         this.plant = var1;
         this.key = var2;
         this.point = var3;
         this.x = var1.x;
         this.y = var1.y;
         this.z = var1.z;
         this.waterLevel = var1.waterLevel;
      }
   }

   private static final class FarmerSession {
      final InventoryItem carrier;
      final boolean borrowedCarrier;
      final String carrierReservationKey;
      final InventoryItem previousPrimary;
      final InventoryItem previousSecondary;
      FactionBase.StorageAssignment carrierStorage;
      SafehouseFarmerJob.CropTarget target;
      NPCMoveTargets.Point cropPoint;
      IsoObject waterSource;
      NPCMoveTargets.Point waterPoint;
      SafehouseFarmerJob.Phase phase;
      NPCTask pendingTask;
      boolean pendingFailed;
      boolean luaQueued;
      int luaGraceTicks;
      int attempts;
      int wateredCrops;
      long retryAfterMs;
      boolean cleanupOnly;
      String finalTask = "FARM_WATERING_COMPLETE";

      FarmerSession(SafehouseFarmerJob.CarrierSource var1, SafehouseFarmerJob.CropTarget var2, InventoryItem var3, InventoryItem var4) {
         this.carrier = var1.item;
         this.borrowedCarrier = var1.borrowed;
         this.carrierStorage = var1.storage;
         this.carrierReservationKey = var1.reservationKey;
         this.target = var2;
         this.cropPoint = var2 != null ? var2.point : null;
         this.previousPrimary = var3;
         this.previousSecondary = var4;
         this.phase = var1.borrowed ? SafehouseFarmerJob.Phase.FETCH_CARRIER_MOVE : SafehouseFarmerJob.Phase.MOVE_TO_CROP;
      }

      ArrayList<String> reservationKeys() {
         ArrayList var1 = new ArrayList();
         if (this.carrierReservationKey != null) {
            var1.add(this.carrierReservationKey);
         }

         if (this.target != null && this.target.key != null) {
            var1.add(this.target.key);
         }

         return var1;
      }
   }

   private static enum Phase {
      FETCH_CARRIER_MOVE,
      FETCH_CARRIER_TRANSFER,
      FILL_CARRIER_MOVE,
      FILL_CARRIER_ACTION,
      MOVE_TO_CROP,
      QUEUE_WATER,
      WATER_ACTION,
      SELECT_NEXT_CROP,
      RETURN_CARRIER_MOVE,
      RETURN_CARRIER_TRANSFER,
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
}
