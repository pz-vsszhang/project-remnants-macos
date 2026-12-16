package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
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
import zombie.entity.components.crafting.recipe.CraftRecipeManager;
import zombie.entity.components.crafting.recipe.OutputMapper;
import zombie.entity.components.crafting.recipe.OutputMapper.OutputEntree;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.Item;
import zombie.scripting.objects.ItemTag;

public final class SafehouseFarmProductionJob {
   private static final String BB_SESSION = "safehouse.farmProduction.session";
   private static final String BB_IDLE_RETRY_AT = "safehouse.farmProduction.idleRetryAt";
   private static final String BB_DEFERRED_STATUS = "safehouse.farmProduction.deferredStatus";
   private static final String SEED_ORIGIN_MARKER = "npcfwFarmerSeedOrigin";
   private static final String DIG_TOOL_ORIGIN_MARKER = "npcfwFarmerDigToolOrigin";
   private static final String HARVEST_OUTPUT_MARKER = "npcfwFarmerHarvestOutput";
   private static final String TASK_SOURCE = "SafehouseFarmProduction";
   private static final int MAX_ATTEMPTS = 3;
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long FAILED_TARGET_COOLDOWN_MS = 15000L;
   private static final long IDLE_POLL_MS = 4000L;
   private static final long RETRY_MS = 1000L;
   private static final int MAX_SOW_BATCH = 24;
   private static final int MAX_DIG_BATCH = 8;
   private static final int MAX_RECLAIM_BATCH = 8;
   private static final int MAX_DIG_TARGET_CANDIDATES = 24;
   private static final HashMap<String, SafehouseFarmProductionJob.Reservation> RESERVATIONS = new HashMap<>();
   private static final HashMap<String, Long> FAILED_TARGETS = new HashMap<>();
   private static long lastHousekeepingMs;

   private SafehouseFarmProductionJob() {
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      return var0 != null && session(var0) != null;
   }

   public static boolean hasCleanupRuntimeWork(IsoNPC var0) {
      SafehouseFarmProductionJob.ProductionSession var1 = session(var0);
      return var1 != null && var1.cleanupOnly;
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         long var3 = System.currentTimeMillis();
         housekeep(var3);
         SafehouseFarmProductionJob.ProductionSession var5 = session(var0);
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
               } else {
                  FactionBase var16 = SafehouseManager.getInstance().getBaseForNPC(var0);
                  if (idleRetryPending(var0, var3)) {
                     return false;
                  } else {
                     SafehouseFarmProductionJob.ProductionSession var17 = recoverySession(var0, var16);
                     if (var17 != null) {
                        if (var17.kind == SafehouseFarmProductionJob.WorkKind.STORE_RECOVERY) {
                           InventoryItem var18 = nextCarriedOutput(var0, var17);
                           if (var18 == null) {
                              return false;
                           }

                           if (!prepareOutputDestination(var0, var16, var17, var18)) {
                              defer(var0, "FARM_OUTPUT_STORAGE_UNAVAILABLE", var3);
                              return false;
                           }
                        }

                        return start(var0, var17, var3);
                     } else if (!var6 || SafehouseFarmCareJob.hasActiveRuntimeWork(var0) || SafehouseFarmerJob.hasActiveRuntimeWork(var0)) {
                        return false;
                     } else if (var16 != null && !var16.farmingAreas.isEmpty() && var16.hasEnabledFarmingArea()) {
                        FarmingAreaScanner.ScanResult var9 = FarmingAreaScanner.getInstance().scan(var16);
                        if (!var9.available) {
                           var0.getBlackboard().set("safehouse.farmProduction.idleRetryAt", var3 + 4000L);
                           return false;
                        } else {
                           SafehouseFarmProductionJob.CropTarget var10 = chooseTarget(var0, var16, var9, true, var3);
                           if (var10 != null) {
                              clearDeferredStatus(var0);
                              return start(var0, SafehouseFarmProductionJob.ProductionSession.harvest(var10), var3);
                           } else {
                              SafehouseFarmProductionJob.SowPlan var11 = chooseSowPlan(var0, var16, var9, var3);
                              if (var11 != null) {
                                 clearDeferredStatus(var0);
                                 SafehouseFarmProductionJob.ProductionSession var19 = SafehouseFarmProductionJob.ProductionSession.sow(
                                    var11.target, var11.choice
                                 );
                                 prepareSowSeedBatch(var0, var16, var9, var19, var3);
                                 return start(var0, var19, var3);
                              } else {
                                 SafehouseFarmProductionJob.ReclaimPlan var12 = chooseReclaimPlan(var0, var16, var9, var3, null);
                                 if (var12 != null) {
                                    SafehouseFarmProductionJob.DigToolSource var20 = findDigTool(var0, var16, var3);
                                    if (var20 == null) {
                                       defer(var0, "FARM_NEEDS_RECLAIM_TOOL", var3);
                                       return false;
                                    } else {
                                       clearDeferredStatus(var0);
                                       return start(
                                          var0,
                                          SafehouseFarmProductionJob.ProductionSession.reclaim(
                                             var12.target, var20, var12.batchCount, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()
                                          ),
                                          var3
                                       );
                                    }
                                 } else {
                                    SafehouseFarmProductionJob.DigPlan var13 = chooseDigPlan(var0, var16, var3);
                                    if (var13 == null) {
                                       boolean var21 = hasPlantableEmptyFurrow(var16, var9);
                                       String var15;
                                       if (var21) {
                                          var15 = hasSeedForPlantableFurrow(var0, var16, var9, var3)
                                             ? "FARM_EMPTY_FURROWS_BLOCKED"
                                             : (hasMissingSelectedCropSeeds(var0, var16, var3) ? "FARM_SELECTED_CROP_SEEDS_UNAVAILABLE" : "FARM_NEEDS_SEEDS");
                                       } else {
                                          var15 = hasConfiguredSeeds(var0, var16, var3)
                                             ? "FARM_NO_DIGGABLE_TILES"
                                             : (hasMissingSelectedCropSeeds(var0, var16, var3) ? "FARM_SELECTED_CROP_SEEDS_UNAVAILABLE" : "FARM_NEEDS_SEEDS");
                                       }

                                       defer(var0, var15, var3);
                                       return false;
                                    } else {
                                       SafehouseFarmProductionJob.DigToolSource var14 = findDigTool(var0, var16, var3);
                                       if (var14 == null) {
                                          defer(var0, "FARM_NEEDS_DIG_TOOL", var3);
                                          return false;
                                       } else {
                                          clearDeferredStatus(var0);
                                          return start(
                                             var0,
                                             SafehouseFarmProductionJob.ProductionSession.dig(var13.target, var14, Math.min(8, var13.availableSeeds)),
                                             var3
                                          );
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     } else {
                        return false;
                     }
                  }
               }
            } else {
               if (var5 != null) {
                  renew(var0, var5, var3);
                  pause(var0, var5);
                  setTask(var0, var2 ? "FARM_PRODUCTION_PAUSED_THREAT" : "FARM_PRODUCTION_PAUSED");
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static void applyDeferredStatus(IsoNPC var0) {
      if (var0 != null && !hasActiveRuntimeWork(var0) && !SafehouseFarmCareJob.hasActiveRuntimeWork(var0) && !SafehouseFarmerJob.hasActiveRuntimeWork(var0)) {
         Object var1 = var0.getBlackboard().get("safehouse.farmProduction.deferredStatus");
         if (var1 instanceof String && !((String)var1).isEmpty()) {
            setTask(var0, (String)var1);
         }
      }
   }

   public static boolean requestJobChangeCleanup(IsoNPC var0) {
      SafehouseFarmProductionJob.ProductionSession var1 = session(var0);
      if (var1 == null) {
         return false;
      } else {
         requestCleanup(var0, var1, "FARM_JOB_CHANGED");
         return hasActiveRuntimeWork(var0);
      }
   }

   public static void pauseForExternalAction(IsoNPC var0, String var1) {
      SafehouseFarmProductionJob.ProductionSession var2 = session(var0);
      if (var0 != null && var2 != null) {
         renew(var0, var2, System.currentTimeMillis());
         pause(var0, var2);
         setTask(var0, var1 != null ? var1 : "FARM_PRODUCTION_PAUSED");
      }
   }

   public static void cancel(IsoNPC var0) {
      SafehouseFarmProductionJob.ProductionSession var1 = session(var0);
      if (var0 != null && var1 != null) {
         cancelLua(var0);
         restoreHands(var0, var1);
         release(var0, var1);
         var0.getBlackboard().remove("safehouse.farmProduction.session");
         var0.getTaskRunner().reset(var0);
      }
   }

   public static void cancelAndRecover(IsoNPC var0) {
      if (var0 != null) {
         SafehouseFarmProductionJob.ProductionSession var1 = session(var0);
         if (var1 != null && var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST) {
            collectHarvestOutputs(var0, var1);
         }

         cancelLua(var0);
         if (var1 != null) {
            restoreHands(var0, var1);
         }

         directRecoverMarkedItems(var0, SafehouseManager.getInstance().getBaseForNPC(var0));
         if (var1 != null) {
            release(var0, var1);
            var0.getBlackboard().remove("safehouse.farmProduction.session");
         }

         var0.getTaskRunner().reset(var0);
      }
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      FAILED_TARGETS.clear();
      lastHousekeepingMs = 0L;
   }

   static synchronized boolean isTargetReservedByOther(IsoNPC var0, String var1, long var2) {
      return isReservedByOther(var0, var1, var2);
   }

   private static boolean start(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, long var2) {
      if (var1 != null && reserve(var0, var1, var2)) {
         if (usesDigTool(var1.kind) && !var1.handsCaptured) {
            var1.previousPrimary = var0.getPrimaryHandItem();
            var1.previousSecondary = var0.getSecondaryHandItem();
            var1.handsCaptured = true;
            var1.handsRestored = true;
         }

         var0.getBlackboard().set("safehouse.farmProduction.session", var1);
         var0.getBlackboard().remove("safehouse.farmProduction.idleRetryAt");
         var0.getTaskRunner().reset(var0);
         if (var1.kind == SafehouseFarmProductionJob.WorkKind.STORE_RECOVERY) {
            var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
            setTask(var0, "FARM_STORING_HARVEST");
         } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.RETURN_SEED) {
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_MOVE;
            setTask(var0, "FARM_RETURNING_UNUSED_SEED");
         } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.RETURN_DIG_TOOL) {
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
            setTask(var0, "FARM_RETURNING_DIG_TOOL");
         } else if (usesDigTool(var1.kind) && var1.borrowedDigTool && !isCarried(var0, var1.digTool)) {
            var1.phase = SafehouseFarmProductionJob.Phase.FETCH_DIG_TOOL_MOVE;
            setTask(var0, fetchDigToolTask(var1.kind));
         } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.SOW && var1.borrowedSeed && !isSeedBatchCarried(var0, var1)) {
            var1.phase = SafehouseFarmProductionJob.Phase.FETCH_SEED_MOVE;
            setTask(var0, "FARM_FETCHING_SEEDS");
         } else {
            if (var1.borrowedSeed) {
               markSeedBatchOrigins(var1);
            }

            if (var1.borrowedDigTool) {
               markDigToolOrigin(var1.digTool, var1.digToolStorage);
            }

            var1.phase = var1.kind == SafehouseFarmProductionJob.WorkKind.SOW && var1.seedPacketRecipe != null
               ? SafehouseFarmProductionJob.Phase.OPEN_SEED_PACKET
               : SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
            setTask(var0, var1.phase == SafehouseFarmProductionJob.Phase.OPEN_SEED_PACKET ? "FARM_OPENING_SEED_PACKET" : moveToTargetTask(var1.kind));
         }

         DebugLog.log("[NPCFW] Farmer " + var1.kind.name().toLowerCase(Locale.ROOT) + " session started for " + ownerKey(var0));
         return true;
      } else {
         return false;
      }
   }

   private static boolean tickSession(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1.retryAfterMs > System.currentTimeMillis()) {
         return true;
      } else {
         switch (var1.phase) {
            case FETCH_DIG_TOOL_MOVE:
               return tickFetchDigToolMove(var0, var1);
            case FETCH_DIG_TOOL_TRANSFER:
               return tickFetchDigToolTransfer(var0, var1);
            case FETCH_SEED_MOVE:
               return tickFetchSeedMove(var0, var1);
            case FETCH_SEED_TRANSFER:
               return tickFetchSeedTransfer(var0, var1);
            case OPEN_SEED_PACKET:
               return tickOpenSeedPacket(var0, var1);
            case MOVE_TO_TARGET:
               return tickMoveToTarget(var0, var1);
            case QUEUE_ACTION:
               return tickQueueAction(var0, var1);
            case VANILLA_ACTION:
               return tickVanillaAction(var0, var1);
            case PREPARE_OUTPUT:
               return tickPrepareOutput(var0, var1);
            case MOVE_OUTPUT:
               return tickMoveOutput(var0, var1);
            case STORE_OUTPUT:
               return tickStoreOutput(var0, var1);
            case RETURN_SEED_MOVE:
               return tickReturnSeedMove(var0, var1);
            case RETURN_SEED_TRANSFER:
               return tickReturnSeedTransfer(var0, var1);
            case RETURN_DIG_TOOL_MOVE:
               return tickReturnDigToolMove(var0, var1);
            case RETURN_DIG_TOOL_TRANSFER:
               return tickReturnDigToolTransfer(var0, var1);
            default:
               finish(var0, var1);
               return false;
         }
      }
   }

   private static boolean tickFetchDigToolMove(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (isUsableDigTool(var0, var1.digTool)) {
         markDigToolOrigin(var1.digTool, var1.digToolStorage);
         clearPending(var1);
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.digToolStorage);
         if (var2 == null || !var2.contains(var1.digTool)) {
            return fail(var0, var1, missingDigToolTask(var1.kind), "reserved digging tool disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.phase = SafehouseFarmProductionJob.Phase.FETCH_DIG_TOOL_TRANSFER;
            clearPending(var1);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.digToolStorage), fetchDigToolTask(var1.kind));
         }
      }
   }

   private static boolean tickFetchDigToolTransfer(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (isUsableDigTool(var0, var1.digTool)) {
         markDigToolOrigin(var1.digTool, var1.digToolStorage);
         clearPending(var1);
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         return fail(var0, var1, transferDigToolFailedTask(var1.kind), "digging tool transfer failed");
      } else {
         var1.pendingFailed = false;
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.digToolStorage);
         if (var2 != null && var2.contains(var1.digTool) && NPCContainerAccess.canReachContainer(var0, var2)) {
            queuePending(var0, var1, NPCItemTransferExecutor.takeFromContainer(var1.digTool, var2));
            setTask(var0, takeDigToolTask(var1.kind));
            return true;
         } else {
            var1.phase = SafehouseFarmProductionJob.Phase.FETCH_DIG_TOOL_MOVE;
            return true;
         }
      }
   }

   private static boolean tickFetchSeedMove(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (isSeedBatchCarried(var0, var1)) {
         markSeedBatchOrigins(var1);
         clearPending(var1);
         var1.phase = var1.seedPacketRecipe != null ? SafehouseFarmProductionJob.Phase.OPEN_SEED_PACKET : SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.seedStorage);
         if (var2 == null || seedBatchMissingFromSource(var0, var1, var2)) {
            return fail(var0, var1, "FARM_NEEDS_SEEDS", "reserved seed disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.phase = SafehouseFarmProductionJob.Phase.FETCH_SEED_TRANSFER;
            clearPending(var1);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.seedStorage), "FARM_FETCHING_SEEDS");
         }
      }
   }

   private static boolean tickFetchSeedTransfer(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (isSeedBatchCarried(var0, var1)) {
         markSeedBatchOrigins(var1);
         clearPending(var1);
         var1.phase = var1.seedPacketRecipe != null ? SafehouseFarmProductionJob.Phase.OPEN_SEED_PACKET : SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         return fail(var0, var1, "FARM_SEED_TRANSFER_FAILED", "seed transfer failed");
      } else {
         var1.pendingFailed = false;
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.seedStorage);
         ArrayList var3 = seedsAwaitingFetch(var0, var1, var2);
         if (var2 != null && !var3.isEmpty() && NPCContainerAccess.canReachContainer(var0, var2)) {
            queuePending(var0, var1, NPCItemTransferExecutor.takeFromContainer(var3, var2));
            setTask(var0, "FARM_TAKING_SEEDS");
            return true;
         } else {
            var1.phase = SafehouseFarmProductionJob.Phase.FETCH_SEED_MOVE;
            return true;
         }
      }
   }

   private static boolean isSeedBatchCarried(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1 != null && !var1.seedBatch.isEmpty()) {
         for (InventoryItem var3 : var1.seedBatch) {
            if (!isCarried(var0, var3)) {
               return false;
            }
         }

         return true;
      } else {
         return var1 != null && isCarried(var0, var1.seed);
      }
   }

   private static boolean seedBatchMissingFromSource(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, ItemContainer var2) {
      if (var1 != null && var2 != null) {
         for (InventoryItem var4 : var1.seedBatch) {
            if (!isCarried(var0, var4) && !var2.contains(var4)) {
               return true;
            }
         }

         return false;
      } else {
         return true;
      }
   }

   private static ArrayList<InventoryItem> seedsAwaitingFetch(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, ItemContainer var2) {
      ArrayList var3 = new ArrayList();
      if (var1 != null && var2 != null) {
         for (InventoryItem var5 : var1.seedBatch) {
            if (!isCarried(var0, var5) && var2.contains(var5)) {
               var3.add(var5);
            }
         }

         return var3;
      } else {
         return var3;
      }
   }

   private static void markSeedBatchOrigins(SafehouseFarmProductionJob.ProductionSession var0) {
      if (var0 != null) {
         for (InventoryItem var2 : var0.seedBatch) {
            markSeedOrigin(var2, var0.seedStorage);
         }
      }
   }

   private static boolean tickOpenSeedPacket(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1.seedPacketRecipe == null) {
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         return true;
      } else if (var1.pendingTask == null) {
         if (!isCarried(var0, var1.seed)) {
            return fail(var0, var1, "FARM_NEEDS_SEEDS", "seed packet disappeared before opening");
         } else {
            ArrayList var8 = new ArrayList();
            var8.add(var0.getInventory());
            NPCTask var9 = NPCCraftRecipeExecutor.handcraft(var1.seedPacketRecipe, var1.seed, var8, "FARM_OPENING_SEED_PACKET");
            var0.getTaskRunner().addTask(var0, var9);
            var1.pendingTask = var9;
            setTask(var0, "FARM_OPENING_SEED_PACKET");
            return true;
         }
      } else if (var1.pendingTask.isActive()) {
         setTask(var0, "FARM_OPENING_SEED_PACKET");
         return true;
      } else {
         NPCTask var2 = var1.pendingTask;
         var1.pendingTask = null;
         if (var2.status != NPCTask.Status.COMPLETED) {
            if (++var1.attempts >= 3) {
               return fail(var0, var1, "FARM_SEED_PACKET_FAILED", "vanilla seed packet recipe failed");
            } else {
               var1.retryAfterMs = System.currentTimeMillis() + 1000L;
               return true;
            }
         } else {
            InventoryItem var3 = null;
            ArrayList var4 = new ArrayList();

            for (InventoryItem var6 : NPCCraftRecipeExecutor.createdItems(var2)) {
               if (var6 != null && isCarried(var0, var6)) {
                  markSeedOrigin(var6, var1.seedStorage);
                  if (matchesSeed(var6, var1.crop)) {
                     if (var3 == null) {
                        var3 = var6;
                     }

                     var4.add(var6);
                  }
               }
            }

            if (var3 == null) {
               for (InventoryItem var12 : rootItems(var0)) {
                  if (matchesSeed(var12, var1.crop)) {
                     var3 = var12;
                     markSeedOrigin(var12, var1.seedStorage);
                     if (!var4.contains(var12)) {
                        var4.add(var12);
                     }
                  }
               }
            }

            if (var3 == null) {
               return fail(var0, var1, "FARM_SEED_PACKET_FAILED", "opening the seed packet produced no compatible loose seed");
            } else {
               var1.seedBatch.clear();
               var1.seedBatch.addAll(var4);
               if (var1.seedBatch.isEmpty()) {
                  var1.seedBatch.add(var3);
               }

               for (InventoryItem var13 : var1.seedBatch) {
                  String var7 = seedKey(var1.seedStorage, var13);
                  if (!var1.seedReservationKeys.contains(var7)) {
                     var1.seedReservationKeys.add(var7);
                  }
               }

               var1.seed = var3;
               var1.seedPacketRecipe = null;
               var1.attempts = 0;
               var1.retryAfterMs = 0L;
               var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
               setTask(var0, moveToTargetTask(var1.kind));
               return true;
            }
         }
      }
   }

   private static boolean tickMoveToTarget(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1.target == null) {
         return fail(var0, var1, "FARM_TARGET_UNAVAILABLE", "missing crop target");
      } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.SOW && !isCarried(var0, var1.seed)) {
         return fail(var0, var1, "FARM_NEEDS_SEEDS", "seed no longer carried");
      } else if (usesDigTool(var1.kind) && !isUsableDigTool(var0, var1.digTool)) {
         return fail(var0, var1, missingDigToolTask(var1.kind), "digging tool no longer carried");
      } else {
         IsoGridSquare var2 = targetSquare(var1.target);
         if (var2 == null) {
            return skipTarget(var0, var1, "farming square unloaded");
         } else if (var1.target.point != null && NPCMoveTargets.isAtPoint(var0, var1.target.point, 2.25F)) {
            clearPending(var1);
            var1.phase = SafehouseFarmProductionJob.Phase.QUEUE_ACTION;
            return true;
         } else {
            return ensureMove(var0, var1, var1.target.point, moveToTargetTask(var1.kind));
         }
      }
   }

   private static boolean tickQueueAction(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      IsoGridSquare var2 = var1.target != null ? targetSquare(var1.target) : null;
      if (var2 == null) {
         return skipTarget(var0, var1, "farming square unloaded");
      } else {
         Boolean var3;
         if (var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST) {
            var1.inventoryBefore.clear();

            for (InventoryItem var5 : rootItems(var0)) {
               var1.inventoryBefore.add(itemId(var5));
            }

            var1.harvestInventoryCaptured = true;
            var3 = callLuaBoolean("NPCFW_queueFarmerHarvest", var0, var2);
         } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM) {
            var1.handsRestored = false;
            var3 = callLuaBoolean("NPCFW_queueFarmerReclaim", var0, var1.digTool, var2);
         } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.DIG) {
            var3 = callLuaBoolean("NPCFW_queueFarmerDig", var0, var1.digTool, var2);
         } else {
            var3 = callLuaBoolean("NPCFW_queueFarmerSeed", var0, var1.seed, var1.crop != null ? var1.crop.id : null, var2);
         }

         if (!Boolean.TRUE.equals(var3)) {
            if (var1.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM) {
               restoreHands(var0, var1);
            }

            if (++var1.attempts >= 3) {
               return skipTarget(var0, var1, "vanilla farming action unavailable");
            } else {
               var1.retryAfterMs = System.currentTimeMillis() + 1000L;
               var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
               return true;
            }
         } else {
            var1.luaQueued = true;
            var1.luaGraceTicks = 0;
            var1.attempts = 0;
            var1.phase = SafehouseFarmProductionJob.Phase.VANILLA_ACTION;
            setTask(var0, vanillaActionTask(var1.kind));
            return true;
         }
      }
   }

   private static boolean tickVanillaAction(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      setTask(var0, vanillaActionTask(var1.kind));
      String var2 = callLuaString("NPCFW_farmerActionStatus", var0);
      boolean var3 = "complete".equals(var2);
      if (!var3 && !actionMutationApplied(var1)) {
         if ("failed".equals(var2) || "cancelled".equals(var2) || actionVanished(var0, var1, var2)) {
            var1.luaQueued = false;
            if (var1.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM) {
               restoreHands(var0, var1);
            }

            if (++var1.attempts >= 3) {
               return skipTarget(var0, var1, "vanilla farming action failed");
            }

            var1.retryAfterMs = System.currentTimeMillis() + 1000L;
            var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         }

         return true;
      } else {
         if (!var3) {
            cancelLua(var0);
         }

         return completeVanillaAction(var0, var1);
      }
   }

   private static boolean completeVanillaAction(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      var1.luaQueued = false;
      FarmingAreaScanner.getInstance().invalidate();
      if (var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST) {
         collectHarvestOutputs(var0, var1);
         releaseTarget(var0, var1);
         var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
         var1.finalTask = "FARM_HARVEST_COMPLETE";
      } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM) {
         restoreHands(var0, var1);
         SafehouseFarmProductionJob.CropTarget var2 = var1.target;
         releaseTarget(var0, var1);
         if (prepareReclaimedTileForDig(var0, var1, var2)) {
            return true;
         }

         if (assignNextReclaimTarget(var0, var1)) {
            var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
            setTask(var0, "FARM_MOVING_TO_RECLAIM");
            return true;
         }

         completeReclaimSession(var0, var1);
      } else if (var1.kind == SafehouseFarmProductionJob.WorkKind.DIG) {
         releaseTarget(var0, var1);
         if (var1.renewalSession) {
            if (assignNextReclaimTarget(var0, var1)) {
               var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
               setTask(var0, "FARM_MOVING_TO_RECLAIM");
               return true;
            }

            completeReclaimSession(var0, var1);
            return true;
         }

         var1.remainingDigCount = Math.max(0, var1.remainingDigCount - 1);
         if (var1.remainingDigCount > 0 && isUsableDigTool(var0, var1.digTool) && assignNextDigTarget(var0, var1)) {
            var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
            setTask(var0, "FARM_MOVING_TO_DIG");
            return true;
         }

         var1.finalTask = "FARM_DIGGING_COMPLETE";
         if (continueDigToolWork(var0, var1)) {
            return true;
         }

         if (var1.borrowedDigTool && isCarried(var0, var1.digTool)) {
            var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_DIG_TOOL;
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
            setTask(var0, "FARM_RETURNING_DIG_TOOL");
         } else {
            finish(var0, var1);
         }
      } else {
         clearItemMarker(var1.seed, "npcfwFarmerSeedOrigin");
         var1.seedBatch.remove(var1.seed);
         var1.seed = null;
         releaseTarget(var0, var1);
         if (continueSowingBatch(var0, var1)) {
            return true;
         }

         var1.finalTask = "FARM_SOWING_COMPLETE";
         returnUnusedSeedsOrFinish(var0, var1);
      }

      return true;
   }

   private static boolean continueSowingBatch(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      InventoryItem var2 = nextCarriedSowSeed(var0, var1);
      if (var2 != null && assignNextSowTarget(var0, var1)) {
         var1.seed = var2;
         var1.attempts = 0;
         var1.retryAfterMs = 0L;
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         setTask(var0, "FARM_MOVING_TO_FURROW");
         return true;
      } else {
         return false;
      }
   }

   private static InventoryItem nextCarriedSowSeed(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1 == null) {
         return null;
      } else {
         for (InventoryItem var3 : var1.seedBatch) {
            if (isCarried(var0, var3) && matchesSeed(var3, var1.crop)) {
               return var3;
            }
         }

         return null;
      }
   }

   private static boolean assignNextSowTarget(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      FactionBase.FarmingArea var3 = findFarmingArea(var2, var1.areaId);
      if (var3 != null && var3.enabled) {
         FarmingAreaScanner.getInstance().invalidate();
         FarmingAreaScanner.ScanResult var4 = FarmingAreaScanner.getInstance().scan(var2);
         SafehouseFarmProductionJob.CropTarget var5 = null;
         float var6 = Float.MAX_VALUE;
         long var7 = System.currentTimeMillis();

         for (FarmingAreaScanner.PlantRef var10 : var4.plants) {
            if (var10 != null && var10.emptyFurrow && var1.areaId.equals(var10.areaId) && FarmingPlotLayout.isManagedPlotTile(var3, var10.x, var10.y, var10.z)) {
               SafehouseFarmProductionJob.CropTarget var11 = targetForPlant(var0, var2, var10, var7);
               if (var11 != null && var11.point != null) {
                  float var12 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var11.point.x, var11.point.y);
                  if (var12 < var6) {
                     var6 = var12;
                     var5 = var11;
                  }
               }
            }
         }

         if (var5 != null && reserveTarget(var0, var5, var7)) {
            var1.target = var5;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void returnUnusedSeedsOrFinish(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      ArrayList var2 = carriedBorrowedSeeds(var0, var1);
      if (!var2.isEmpty()) {
         var1.seedBatch.clear();
         var1.seedBatch.addAll(var2);
         var1.seed = (InventoryItem)var2.get(0);
         var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_SEED;
         var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_MOVE;
         setTask(var0, "FARM_RETURNING_UNUSED_SEED");
      } else {
         finish(var0, var1);
      }
   }

   private static ArrayList<InventoryItem> carriedBorrowedSeeds(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      ArrayList var2 = new ArrayList();
      if (var1 != null && var1.borrowedSeed) {
         for (InventoryItem var4 : var1.seedBatch) {
            if (isCarried(var0, var4) && !marker(var4, "npcfwFarmerSeedOrigin").isEmpty() && !var2.contains(var4)) {
               var2.add(var4);
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   private static boolean actionMutationApplied(SafehouseFarmProductionJob.ProductionSession var0) {
      if (var0 != null && var0.target != null) {
         IsoGridSquare var1 = targetSquare(var0.target);
         if (var1 == null) {
            return false;
         } else {
            String var2 = var0.kind == SafehouseFarmProductionJob.WorkKind.HARVEST
               ? "harvest"
               : (
                  var0.kind == SafehouseFarmProductionJob.WorkKind.DIG
                     ? "dig"
                     : (var0.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM ? "reclaim" : "seed")
               );
            return Boolean.TRUE.equals(callLuaBoolean("NPCFW_farmerActionApplied", var2, var1, var0.crop != null ? var0.crop.id : null));
         }
      } else {
         return false;
      }
   }

   private static boolean tickPrepareOutput(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      InventoryItem var2 = nextCarriedOutput(var0, var1);
      if (var2 == null) {
         finish(var0, var1);
         return false;
      } else {
         FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (!prepareOutputDestination(var0, var3, var1, var2)) {
            var1.finalTask = "FARM_OUTPUT_STORAGE_UNAVAILABLE";
            defer(var0, var1.finalTask, System.currentTimeMillis());
            finish(var0, var1);
            return false;
         } else {
            var1.phase = SafehouseFarmProductionJob.Phase.MOVE_OUTPUT;
            return true;
         }
      }
   }

   private static boolean prepareOutputDestination(IsoNPC var0, FactionBase var1, SafehouseFarmProductionJob.ProductionSession var2, InventoryItem var3) {
      var2.outputStorage = chooseOutputStorage(var0, var1, var3, true);
      var2.floorFallback = false;
      if (var2.outputStorage == null) {
         var2.outputStorage = chooseOutputStorage(var0, var1, var3, false);
         var2.floorFallback = var2.outputStorage != null;
      }

      if (var2.outputStorage == null) {
         return false;
      } else {
         var2.outputPoint = SafehouseStorageAccess.reachableStoragePoint(var0, var2.outputStorage);
         return var2.outputPoint != null;
      }
   }

   private static boolean tickMoveOutput(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      InventoryItem var2 = currentOutput(var1);
      if (!isCarried(var0, var2)) {
         advanceOutput(var1);
         return true;
      } else {
         ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.outputStorage);
         if (!var1.floorFallback && var3 == null) {
            if (!settlePending(var1)) {
               return true;
            } else {
               clearPending(var1);
               var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
               return true;
            }
         } else if (var1.floorFallback
            ? var1.outputPoint == null || !NPCMoveTargets.isAtPoint(var0, var1.outputPoint, 2.25F)
            : !NPCContainerAccess.canReachContainer(var0, var3)) {
            return ensureMove(var0, var1, var1.outputPoint, var1.floorFallback ? "FARM_MOVING_HARVEST_TO_OVERFLOW" : "FARM_MOVING_HARVEST_TO_STORAGE");
         } else {
            clearPending(var1);
            var1.phase = SafehouseFarmProductionJob.Phase.STORE_OUTPUT;
            return true;
         }
      }
   }

   private static boolean tickStoreOutput(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      InventoryItem var2 = currentOutput(var1);
      if (!isCarried(var0, var2)) {
         clearItemMarker(var2, "npcfwFarmerHarvestOutput");
         advanceOutput(var1);
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed) {
         var1.pendingFailed = false;
         if (++var1.attempts >= 3) {
            var1.finalTask = "FARM_OUTPUT_STORAGE_BLOCKED";
            advanceOutput(var1);
            return true;
         } else {
            var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
            return true;
         }
      } else {
         if (var1.floorFallback) {
            FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
            if (!prepareOutputDestination(var0, var3, var1, var2)) {
               var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
               return true;
            }

            if (!var1.floorFallback || !NPCMoveTargets.isAtPoint(var0, var1.outputPoint, 2.25F)) {
               var1.phase = SafehouseFarmProductionJob.Phase.MOVE_OUTPUT;
               return true;
            }
         }

         ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var1.outputStorage);
         if (var1.floorFallback) {
            IsoGridSquare var4 = var0.getCurrentSquare();
            if (var4 == null) {
               var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
               return true;
            } else {
               float var5 = 0.28F + var1.outputIndex % 3 * 0.18F;
               NPCTask var6 = NPCItemTransferExecutor.placeOnFloor(var2, var4, var5, 0.52F, 0.0F, 0.0F);
               var6.setExtra("source", "SafehouseFarmProduction");
               queuePending(var0, var1, var6);
               setTask(var0, "FARM_PLACING_HARVEST_OVERFLOW");
               return true;
            }
         } else if (var7 == null || !SafehouseStorageAccess.storageCanAccept(var7, var2, var0)) {
            var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
            return true;
         } else if (!NPCContainerAccess.canReachContainer(var0, var7)) {
            var1.outputPoint = SafehouseStorageAccess.reachableStoragePoint(var0, var1.outputStorage);
            var1.phase = SafehouseFarmProductionJob.Phase.MOVE_OUTPUT;
            return true;
         } else {
            queuePending(var0, var1, NPCItemTransferExecutor.storeInContainer(var2, var7));
            setTask(var0, "FARM_STORING_HARVEST");
            return true;
         }
      }
   }

   private static boolean tickReturnSeedMove(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      ArrayList var2 = carriedBorrowedSeeds(var0, var1);
      if (var2.isEmpty()) {
         clearSeedBatchMarkers(var1);
         finish(var0, var1);
         return false;
      } else {
         var1.seed = (InventoryItem)var2.get(0);
         FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
         ItemContainer var4 = SafehouseStorageAccess.resolveStorage(var1.seedStorage);
         if (var4 == null || !SafehouseStorageAccess.storageCanAccept(var4, var1.seed, var0)) {
            var1.seedStorage = chooseSeedReturnStorage(var0, var3, var1.seed);
            var4 = SafehouseStorageAccess.resolveStorage(var1.seedStorage);
         }

         if (var1.seedStorage == null || var4 == null) {
            var1.finalTask = "FARM_SEED_RETURN_PENDING";
            defer(var0, var1.finalTask, System.currentTimeMillis());
            finish(var0, var1);
            return false;
         } else if (NPCContainerAccess.canReachContainer(var0, var4)) {
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_TRANSFER;
            clearPending(var1);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.seedStorage), "FARM_RETURNING_UNUSED_SEED");
         }
      }
   }

   private static boolean tickReturnSeedTransfer(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      ArrayList var2 = carriedBorrowedSeeds(var0, var1);
      if (var2.isEmpty()) {
         clearSeedBatchMarkers(var1);
         finish(var0, var1);
         return false;
      } else {
         var1.seed = (InventoryItem)var2.get(0);
         if (!settlePending(var1)) {
            return true;
         } else if (var1.pendingFailed && ++var1.attempts >= 3) {
            var1.finalTask = "FARM_SEED_RETURN_PENDING";
            defer(var0, var1.finalTask, System.currentTimeMillis());
            finish(var0, var1);
            return false;
         } else {
            var1.pendingFailed = false;
            ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.seedStorage);
            if (var3 != null && NPCContainerAccess.canReachContainer(var0, var3) && SafehouseStorageAccess.storageCanAccept(var3, var1.seed, var0)) {
               queuePending(var0, var1, NPCItemTransferExecutor.storeInContainer(var2, var3));
               setTask(var0, "FARM_RETURNING_UNUSED_SEED");
               return true;
            } else {
               var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_MOVE;
               return true;
            }
         }
      }
   }

   private static void clearSeedBatchMarkers(SafehouseFarmProductionJob.ProductionSession var0) {
      if (var0 != null) {
         for (InventoryItem var2 : var0.seedBatch) {
            clearItemMarker(var2, "npcfwFarmerSeedOrigin");
         }
      }
   }

   private static boolean tickReturnDigToolMove(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (!isCarried(var0, var1.digTool)) {
         clearItemMarker(var1.digTool, "npcfwFarmerDigToolOrigin");
         finish(var0, var1);
         return false;
      } else {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.digToolStorage);
         if (var3 == null || !SafehouseStorageAccess.storageCanAccept(var3, var1.digTool, var0)) {
            var1.digToolStorage = chooseDigToolReturnStorage(var0, var2, var1.digTool);
            var3 = SafehouseStorageAccess.resolveStorage(var1.digToolStorage);
         }

         if (var1.digToolStorage == null || var3 == null) {
            var1.finalTask = "FARM_DIG_TOOL_RETURN_PENDING";
            defer(var0, var1.finalTask, System.currentTimeMillis());
            finish(var0, var1);
            return false;
         } else if (NPCContainerAccess.canReachContainer(var0, var3)) {
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_TRANSFER;
            clearPending(var1);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.digToolStorage), "FARM_RETURNING_DIG_TOOL");
         }
      }
   }

   private static boolean tickReturnDigToolTransfer(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (!isCarried(var0, var1.digTool)) {
         clearItemMarker(var1.digTool, "npcfwFarmerDigToolOrigin");
         finish(var0, var1);
         return false;
      } else if (!settlePending(var1)) {
         return true;
      } else if (var1.pendingFailed && ++var1.attempts >= 3) {
         var1.finalTask = "FARM_DIG_TOOL_RETURN_PENDING";
         defer(var0, var1.finalTask, System.currentTimeMillis());
         finish(var0, var1);
         return false;
      } else {
         var1.pendingFailed = false;
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.digToolStorage);
         if (var2 != null && NPCContainerAccess.canReachContainer(var0, var2) && SafehouseStorageAccess.storageCanAccept(var2, var1.digTool, var0)) {
            queuePending(var0, var1, NPCItemTransferExecutor.storeInContainer(var1.digTool, var2));
            setTask(var0, "FARM_RETURNING_DIG_TOOL");
            return true;
         } else {
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
            return true;
         }
      }
   }

   private static void collectHarvestOutputs(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var0 != null && var1 != null && var1.harvestInventoryCaptured) {
         var1.harvestInventoryCaptured = false;
         HashSet var2 = new HashSet();

         for (InventoryItem var4 : var1.outputs) {
            var2.add(itemId(var4));
         }

         boolean var7 = false;

         for (InventoryItem var5 : rootItems(var0)) {
            int var6 = itemId(var5);
            if (!NPCItemTransferExecutor.isProtectedEquippedItem(var0, var5) && !var1.inventoryBefore.contains(var6) && var2.add(var6)) {
               markItem(var5, "npcfwFarmerHarvestOutput", var1.target != null ? var1.target.key : "harvest");
               var1.outputs.add(var5);
               var7 = true;
            }
         }

         var1.inventoryBefore.clear();
         if (var7 && var1.outputIndex == 0) {
            var1.outputs.sort(Comparator.comparing(var0x -> safe(var0x != null ? var0x.getFullType() : null)));
         }
      }
   }

   private static SafehouseFarmProductionJob.ProductionSession recoverySession(IsoNPC var0, FactionBase var1) {
      ArrayList var2 = new ArrayList();
      ArrayList<InventoryItem> var3 = new ArrayList();
      InventoryItem var4 = null;

      for (InventoryItem var6 : rootItems(var0)) {
         if (!marker(var6, "npcfwFarmerHarvestOutput").isEmpty()) {
            var2.add(var6);
         }

         if (!marker(var6, "npcfwFarmerSeedOrigin").isEmpty()) {
            var3.add(var6);
         }

         if (var4 == null && !marker(var6, "npcfwFarmerDigToolOrigin").isEmpty()) {
            var4 = var6;
         }
      }

      if (!var2.isEmpty()) {
         return SafehouseFarmProductionJob.ProductionSession.recoverOutputs(var2);
      } else {
         if (!var3.isEmpty()) {
            InventoryItem var11 = (InventoryItem)var3.get(0);
            String var13 = marker(var11, "npcfwFarmerSeedOrigin");
            FactionBase.StorageAssignment var7 = findStorageByKey(var1, var13);
            if (var7 == null) {
               var7 = chooseSeedReturnStorage(var0, var1, var11);
            }

            if (var7 != null) {
               ArrayList var8 = new ArrayList();

               for (InventoryItem var10 : var3) {
                  if (var13.equals(marker(var10, "npcfwFarmerSeedOrigin"))) {
                     var8.add(var10);
                  }
               }

               if (var8.isEmpty()) {
                  var8.add(var11);
               }

               return SafehouseFarmProductionJob.ProductionSession.returnSeeds(var8, var7);
            }
         }

         if (var4 != null) {
            FactionBase.StorageAssignment var12 = findStorageByKey(var1, marker(var4, "npcfwFarmerDigToolOrigin"));
            if (var12 == null) {
               var12 = chooseDigToolReturnStorage(var0, var1, var4);
            }

            if (var12 != null) {
               return SafehouseFarmProductionJob.ProductionSession.returnDigTool(var4, var12);
            }
         }

         return null;
      }
   }

   private static void directRecoverMarkedItems(IsoNPC var0, FactionBase var1) {
      for (InventoryItem var3 : new ArrayList<>(rootItems(var0))) {
         String var4 = marker(var3, "npcfwFarmerHarvestOutput");
         String var5 = marker(var3, "npcfwFarmerSeedOrigin");
         String var6 = marker(var3, "npcfwFarmerDigToolOrigin");
         if (!var4.isEmpty() && NPCItemTransferExecutor.isProtectedEquippedItem(var0, var3)) {
            clearItemMarker(var3, "npcfwFarmerHarvestOutput");
         } else if (!var4.isEmpty() || !var5.isEmpty() || !var6.isEmpty()) {
            FactionBase.StorageAssignment var7 = !var6.isEmpty()
               ? findStorageByKey(var1, var6)
               : (!var5.isEmpty() ? findStorageByKey(var1, var5) : chooseOutputStorage(var0, var1, var3, true));
            if (var7 == null && !var5.isEmpty()) {
               var7 = chooseSeedReturnStorage(var0, var1, var3);
            }

            if (var7 == null && !var6.isEmpty()) {
               var7 = chooseDigToolReturnStorage(var0, var1, var3);
            }

            ItemContainer var8 = SafehouseStorageAccess.resolveStorage(var7);
            if (var8 != null && SafehouseStorageAccess.storageCanAccept(var8, var3, var0)) {
               try {
                  var8.AddItem(var3);
                  var8.setDrawDirty(true);
                  var0.getInventory().setDrawDirty(true);
                  if (var3.getContainer() == var8) {
                     clearItemMarker(var3, "npcfwFarmerHarvestOutput");
                     clearItemMarker(var3, "npcfwFarmerSeedOrigin");
                     clearItemMarker(var3, "npcfwFarmerDigToolOrigin");
                  }
               } catch (Throwable var10) {
               }
            }
         }
      }
   }

   private static SafehouseFarmProductionJob.SowChoice chooseSeedAndCrop(
      IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, FactionBase.FarmingArea var3, long var4
   ) {
      if (var3 != null && var3.enabled) {
         FarmingCatalog.Snapshot var6 = FarmingCatalog.getInstance().snapshot();
         if (var6.available && !var6.crops.isEmpty()) {
            String var7 = var3.cropPolicy != null ? var3.cropPolicy.trim() : "AUTO";
            if (!var7.isEmpty() && !"AUTO".equalsIgnoreCase(var7)) {
               FarmingCatalog.CropDefinition var18 = var6.byId(var7);
               if (var18 == null) {
                  return null;
               } else {
                  SafehouseFarmProductionJob.SeedSource var20 = findSeed(var0, var1, var18, var4);
                  return var20 != null ? new SafehouseFarmProductionJob.SowChoice(var18, var20, var20.score) : null;
               }
            } else {
               HashMap<Object, Integer> var8 = new HashMap();

               for (FarmingAreaScanner.PlantRef var10 : var2.plants) {
                  if (var10.active && var10.cropId != null && var3.areaId != null && var3.areaId.equals(var10.areaId)) {
                     String var11 = var10.cropId.toLowerCase(Locale.ROOT);
                     var8.put(var11, var8.getOrDefault(var11, 0) + 1);
                  }
               }

               SafehouseFarmProductionJob.SowChoice var19 = null;
               double var21 = Double.MAX_VALUE;

               for (FarmingCatalog.CropDefinition var13 : var6.crops) {
                  SafehouseFarmProductionJob.SeedSource var14 = findSeed(var0, var1, var13, var4);
                  if (var14 != null) {
                     int var15 = var8.getOrDefault(var13.id.toLowerCase(Locale.ROOT), 0);
                     double var16 = var15 * 1000000.0 + var14.score;
                     if (var16 < var21) {
                        var21 = var16;
                        var19 = new SafehouseFarmProductionJob.SowChoice(var13, var14, var16);
                     }
                  }
               }

               return var19;
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static SafehouseFarmProductionJob.SowPlan chooseSowPlan(IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, long var3) {
      if (var0 != null && var1 != null && var2 != null && var2.available) {
         HashMap var5 = new HashMap();
         HashSet var6 = new HashSet();
         SafehouseFarmProductionJob.SowPlan var7 = null;
         double var8 = Double.MAX_VALUE;

         for (FarmingAreaScanner.PlantRef var11 : var2.plants) {
            if (var11 != null && var11.emptyFurrow) {
               FactionBase.FarmingArea var12 = findFarmingArea(var1, var11.areaId);
               if (var12 != null && var12.enabled && FarmingPlotLayout.isManagedPlotTile(var12, var11.x, var11.y, var11.z)) {
                  SafehouseFarmProductionJob.SowChoice var13;
                  if (var6.add(var12.areaId)) {
                     var13 = chooseSeedAndCrop(var0, var1, var2, var12, var3);
                     if (var13 != null) {
                        var5.put(var12.areaId, var13);
                     }
                  } else {
                     var13 = (SafehouseFarmProductionJob.SowChoice)var5.get(var12.areaId);
                  }

                  if (var13 != null) {
                     SafehouseFarmProductionJob.CropTarget var14 = targetForPlant(var0, var1, var11, var3);
                     if (var14 != null) {
                        double var15 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var14.point.x, var14.point.y);
                        double var17 = var13.score + var15;
                        if (var17 < var8) {
                           var8 = var17;
                           var7 = new SafehouseFarmProductionJob.SowPlan(var14, var13);
                        }
                     }
                  }
               }
            }
         }

         return var7;
      } else {
         return null;
      }
   }

   private static void prepareSowSeedBatch(
      IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, SafehouseFarmProductionJob.ProductionSession var3, long var4
   ) {
      if (var0 != null && var3 != null && var3.crop != null && var3.seed != null) {
         int var6 = countSowTargets(var1, var2, var3.areaId);
         var3.sowTargetCount = Math.max(1, Math.min(24, var6));
         if (var3.seedPacketRecipe == null && var3.seedBatch.size() < var6) {
            if (var3.seedStorage != null) {
               ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var3.seedStorage);
               if (var10 != null && var10.getItems() != null) {
                  for (InventoryItem var12 : new ArrayList<>(var10.getItems())) {
                     if (var3.seedBatch.size() >= var3.sowTargetCount) {
                        break;
                     }

                     addSowSeed(var3, var0, var12, var3.seedStorage, var4);
                  }
               }
            } else {
               String var7 = marker(var3.seed, "npcfwFarmerSeedOrigin");

               for (InventoryItem var9 : rootItems(var0)) {
                  if (var3.seedBatch.size() >= var3.sowTargetCount) {
                     break;
                  }

                  if (var7.equals(marker(var9, "npcfwFarmerSeedOrigin"))) {
                     addSowSeed(var3, var0, var9, null, var4);
                  }
               }
            }
         }
      }
   }

   private static void addSowSeed(
      SafehouseFarmProductionJob.ProductionSession var0, IsoNPC var1, InventoryItem var2, FactionBase.StorageAssignment var3, long var4
   ) {
      if (var2 != null && !var0.seedBatch.contains(var2) && matchesSeed(var2, var0.crop) && marker(var2, "npcfwFarmerHarvestOutput").isEmpty()) {
         String var6 = seedKey(var3, var2);
         if (!isReservedByOther(var1, var6, var4) && (isCarried(var1, var2) || var1.getInventory().hasRoomFor(var1, var2))) {
            var0.seedBatch.add(var2);
            var0.seedReservationKeys.add(var6);
         }
      }
   }

   private static int countSowTargets(FactionBase var0, FarmingAreaScanner.ScanResult var1, String var2) {
      if (var0 != null && var1 != null && var2 != null) {
         FactionBase.FarmingArea var3 = findFarmingArea(var0, var2);
         if (var3 != null && var3.enabled) {
            int var4 = 0;

            for (FarmingAreaScanner.PlantRef var6 : var1.plants) {
               if (var6 != null && var6.emptyFurrow && var2.equals(var6.areaId) && FarmingPlotLayout.isManagedPlotTile(var3, var6.x, var6.y, var6.z)) {
                  var4++;
               }
            }

            return Math.max(1, var4);
         } else {
            return 1;
         }
      } else {
         return 1;
      }
   }

   private static boolean hasPlantableEmptyFurrow(FactionBase var0, FarmingAreaScanner.ScanResult var1) {
      if (var0 != null && var1 != null) {
         for (FarmingAreaScanner.PlantRef var3 : var1.plants) {
            if (var3 != null && var3.emptyFurrow) {
               FactionBase.FarmingArea var4 = findFarmingArea(var0, var3.areaId);
               if (var4 != null && var4.enabled && FarmingPlotLayout.isManagedPlotTile(var4, var3.x, var3.y, var3.z)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean hasSeedForPlantableFurrow(IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, long var3) {
      HashSet var5 = new HashSet();

      for (FarmingAreaScanner.PlantRef var7 : var2.plants) {
         if (var7 != null && var7.emptyFurrow) {
            FactionBase.FarmingArea var8 = findFarmingArea(var1, var7.areaId);
            if (var8 != null
               && var8.enabled
               && FarmingPlotLayout.isManagedPlotTile(var8, var7.x, var7.y, var7.z)
               && var5.add(var8.areaId)
               && chooseSeedAndCrop(var0, var1, var2, var8, var3) != null) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean hasConfiguredSeeds(IsoNPC var0, FactionBase var1, long var2) {
      if (var1 == null) {
         return false;
      } else {
         for (FactionBase.FarmingArea var5 : var1.farmingAreas) {
            if (var5 != null && var5.enabled && countAvailableSeeds(var0, var1, var5, var2) > 0) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean hasMissingSelectedCropSeeds(IsoNPC var0, FactionBase var1, long var2) {
      if (var1 == null) {
         return false;
      } else {
         for (FactionBase.FarmingArea var5 : var1.farmingAreas) {
            if (var5 != null && var5.enabled) {
               String var6 = var5.cropPolicy != null ? var5.cropPolicy.trim() : "AUTO";
               if (!var6.isEmpty() && !"AUTO".equalsIgnoreCase(var6) && countAvailableSeeds(var0, var1, var5, var2) <= 0) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   private static int countAvailableSeeds(IsoNPC var0, FactionBase var1, FactionBase.FarmingArea var2, long var3) {
      FarmingCatalog.Snapshot var5 = FarmingCatalog.getInstance().snapshot();
      if (var5.available && var2 != null && var2.enabled) {
         FarmingCatalog.CropDefinition var6 = null;
         String var7 = var2.cropPolicy != null ? var2.cropPolicy.trim() : "AUTO";
         if (!var7.isEmpty() && !"AUTO".equalsIgnoreCase(var7)) {
            var6 = var5.byId(var7);
            if (var6 == null) {
               return 0;
            }
         }

         int var8 = 0;

         for (InventoryItem var10 : rootItems(var0)) {
            boolean var11 = var10 != null
               && (
                  var6 != null
                     ? matchesSeed(var10, var6) || seedPacketRecipe(var0, var10, var6) != null
                     : var5.forSeedType(var10.getFullType()) != null || packetCrop(var0, var10, var5) != null
               );
            if (var11 && marker(var10, "npcfwFarmerHarvestOutput").isEmpty()) {
               var8++;
            }
         }

         if (var1 != null && var1.storageAssignments != null) {
            for (FactionBase.StorageAssignment var16 : var1.storageAssignments) {
               if (SafehouseStorageAccess.acceptsRole(var16, "FARMING_SEEDS")) {
                  ItemContainer var17 = SafehouseStorageAccess.resolveStorage(var16);
                  if (var17 != null && var17.getItems() != null && SafehouseStorageAccess.reachableStoragePoint(var0, var16) != null) {
                     for (InventoryItem var13 : new ArrayList<>(var17.getItems())) {
                        boolean var14 = var13 != null
                           && (
                              var6 != null
                                 ? matchesSeed(var13, var6) || seedPacketRecipe(var0, var13, var6) != null
                                 : var5.forSeedType(var13.getFullType()) != null || packetCrop(var0, var13, var5) != null
                           );
                        if (var14 && !isReservedByOther(var0, seedKey(var16, var13), var3) && var0.getInventory().hasRoomFor(var0, var13)) {
                           var8++;
                        }
                     }
                  }
               }
            }

            return var8;
         } else {
            return var8;
         }
      } else {
         return 0;
      }
   }

   private static SafehouseFarmProductionJob.DigToolSource findDigTool(IsoNPC var0, FactionBase var1, long var2) {
      for (InventoryItem var5 : rootItems(var0)) {
         if (isUsableDigToolItem(var5)) {
            FactionBase.StorageAssignment var6 = findStorageByKey(var1, marker(var5, "npcfwFarmerDigToolOrigin"));
            return new SafehouseFarmProductionJob.DigToolSource(var5, var6, digToolKey(var6, var5), var6 != null, -10000.0);
         }
      }

      if (var1 != null && var1.storageAssignments != null) {
         SafehouseFarmProductionJob.DigToolSource var16 = null;
         double var17 = Double.MAX_VALUE;

         for (FactionBase.StorageAssignment var8 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var8, "TOOLS_FARMING")) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               NPCMoveTargets.Point var10 = SafehouseStorageAccess.reachableStoragePoint(var0, var8);
               if (var9 != null && var10 != null && var9.getItems() != null) {
                  for (InventoryItem var12 : new ArrayList<>(var9.getItems())) {
                     if (isUsableDigToolItem(var12)) {
                        String var13 = digToolKey(var8, var12);
                        if (!isReservedByOther(var0, var13, var2) && var0.getInventory().hasRoomFor(var0, var12)) {
                           double var14 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.x, var10.y)
                              + SafehouseStorageAccess.roleMatchPenalty(var8, "TOOLS_FARMING");
                           if (var14 < var17) {
                              var17 = var14;
                              var16 = new SafehouseFarmProductionJob.DigToolSource(var12, var8, var13, true, var14);
                           }
                        }
                     }
                  }
               }
            }
         }

         return var16;
      } else {
         return null;
      }
   }

   private static SafehouseFarmProductionJob.SeedSource findSeed(IsoNPC var0, FactionBase var1, FarmingCatalog.CropDefinition var2, long var3) {
      for (InventoryItem var6 : rootItems(var0)) {
         if (matchesSeed(var6, var2) && marker(var6, "npcfwFarmerHarvestOutput").isEmpty()) {
            String var7 = marker(var6, "npcfwFarmerSeedOrigin");
            FactionBase.StorageAssignment var8 = findStorageByKey(var1, var7);
            return new SafehouseFarmProductionJob.SeedSource(var6, var8, seedKey(var8, var6), var8 != null, -10000.0);
         }
      }

      for (InventoryItem var21 : rootItems(var0)) {
         CraftRecipe var23 = seedPacketRecipe(var0, var21, var2);
         if (var23 != null) {
            String var24 = marker(var21, "npcfwFarmerSeedOrigin");
            FactionBase.StorageAssignment var9 = findStorageByKey(var1, var24);
            return new SafehouseFarmProductionJob.SeedSource(var21, var9, seedKey(var9, var21), var9 != null, -9000.0, var23);
         }
      }

      if (var1 != null && var1.storageAssignments != null) {
         SafehouseFarmProductionJob.SeedSource var20 = null;
         double var22 = Double.MAX_VALUE;

         for (FactionBase.StorageAssignment var26 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var26, "FARMING_SEEDS")) {
               ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var26);
               NPCMoveTargets.Point var11 = SafehouseStorageAccess.reachableStoragePoint(var0, var26);
               if (var10 != null && var11 != null && var10.getItems() != null) {
                  for (InventoryItem var13 : new ArrayList<>(var10.getItems())) {
                     boolean var14 = matchesSeed(var13, var2);
                     CraftRecipe var15 = var14 ? null : seedPacketRecipe(var0, var13, var2);
                     if (var14 || var15 != null) {
                        String var16 = seedKey(var26, var13);
                        if (!isReservedByOther(var0, var16, var3) && var0.getInventory().hasRoomFor(var0, var13)) {
                           double var17 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var11.x, var11.y)
                                 + SafehouseStorageAccess.roleMatchPenalty(var26, "FARMING_SEEDS")
                              + (var15 != null ? 100.0 : 0.0);
                           if (var17 < var22) {
                              var22 = var17;
                              var20 = new SafehouseFarmProductionJob.SeedSource(var13, var26, var16, true, var17, var15);
                           }
                        }
                     }
                  }
               }
            }
         }

         return var20;
      } else {
         return null;
      }
   }

   private static SafehouseFarmProductionJob.CropTarget chooseTarget(IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, boolean var3, long var4) {
      SafehouseFarmProductionJob.CropTarget var6 = null;
      float var7 = Float.MAX_VALUE;

      for (FarmingAreaScanner.PlantRef var9 : var2.plants) {
         if (var9 != null && (var3 ? var9.ready : var9.emptyFurrow)) {
            FactionBase.FarmingArea var10 = findFarmingArea(var1, var9.areaId);
            if (!var3 || var10 == null || !var10.waitUntilSeedBearing || var9.seedBearing) {
               SafehouseFarmProductionJob.CropTarget var11 = targetForPlant(var0, var1, var9, var4);
               if (var11 != null) {
                  float var12 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var11.point.x, var11.point.y);
                  if (var12 < var7) {
                     var7 = var12;
                     var6 = var11;
                  }
               }
            }
         }
      }

      return var6;
   }

   private static SafehouseFarmProductionJob.ReclaimPlan chooseReclaimPlan(
      IsoNPC var0, FactionBase var1, FarmingAreaScanner.ScanResult var2, long var3, String var5
   ) {
      if (var0 != null && var1 != null && var2 != null && var2.available) {
         SafehouseFarmProductionJob.CropTarget var6 = null;
         float var7 = Float.MAX_VALUE;

         for (FarmingAreaScanner.PlantRef var9 : var2.plants) {
            if (var9 != null && var9.spent && (var5 == null || var5.equals(var9.areaId))) {
               SafehouseFarmProductionJob.CropTarget var10 = targetForPlant(var0, var1, var9, var3);
               if (var10 != null && var10.point != null) {
                  float var11 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.point.x, var10.point.y);
                  if (var11 < var7) {
                     var7 = var11;
                     var6 = var10;
                  }
               }
            }
         }

         if (var6 == null) {
            return null;
         } else {
            int var12 = 0;

            for (FarmingAreaScanner.PlantRef var14 : var2.plants) {
               if (var14 != null && var14.spent && var6.areaId.equals(var14.areaId)) {
                  var12++;
               }
            }

            return new SafehouseFarmProductionJob.ReclaimPlan(var6, Math.min(8, Math.max(1, var12)));
         }
      } else {
         return null;
      }
   }

   private static boolean assignNextReclaimTarget(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var0 != null && var1 != null && var1.remainingReclaimCount > 0) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         FarmingAreaScanner.getInstance().invalidate();
         SafehouseFarmProductionJob.ReclaimPlan var3 = chooseReclaimPlan(
            var0, var2, FarmingAreaScanner.getInstance().scan(var2), System.currentTimeMillis(), var1.areaId
         );
         if (var3 != null && reserveTarget(var0, var3.target, System.currentTimeMillis())) {
            var1.kind = SafehouseFarmProductionJob.WorkKind.RECLAIM;
            var1.target = var3.target;
            var1.remainingReclaimCount--;
            var1.attempts = 0;
            var1.retryAfterMs = 0L;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean prepareReclaimedTileForDig(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, SafehouseFarmProductionJob.CropTarget var2) {
      if (var0 != null && var1 != null && var2 != null && isUsableDigTool(var0, var1.digTool)) {
         FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
         FactionBase.FarmingArea var4 = findFarmingArea(var3, var2.areaId);
         if (var4 != null
            && var4.enabled
            && FarmingPlotLayout.isManagedPlotTile(var4, var2.x, var2.y, var2.z)
            && countAvailableSeeds(var0, var3, var4, System.currentTimeMillis()) > 0) {
            NPCMoveTargets.Point var5 = NPCMoveTargets.resolveInteractionPoint(var0, var2.x, var2.y, var2.z, false);
            SafehouseFarmProductionJob.CropTarget var6 = var5 != null
               ? SafehouseFarmProductionJob.CropTarget.square(var2.areaId, var2.x, var2.y, var2.z, var2.key, var5)
               : null;
            if (var6 != null && reserveTarget(var0, var6, System.currentTimeMillis())) {
               var1.kind = SafehouseFarmProductionJob.WorkKind.DIG;
               var1.target = var6;
               var1.remainingDigCount = 1;
               var1.attempts = 0;
               var1.retryAfterMs = 0L;
               var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
               setTask(var0, "FARM_MOVING_TO_REPLOW");
               return true;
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

   private static void completeReclaimSession(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      var1.finalTask = "FARM_PLOT_RENEWAL_COMPLETE";
      if (!continueDigToolWork(var0, var1)) {
         if (var1.borrowedDigTool && isCarried(var0, var1.digTool)) {
            var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_DIG_TOOL;
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
            setTask(var0, "FARM_RETURNING_DIG_TOOL");
         } else {
            finish(var0, var1);
         }
      }
   }

   private static boolean continueDigToolWork(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var0 != null && var1 != null && isUsableDigTool(var0, var1.digTool)) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var2 != null && var2.hasEnabledFarmingArea()) {
            FarmingAreaScanner.getInstance().invalidate();
            FarmingAreaScanner.ScanResult var3 = FarmingAreaScanner.getInstance().scan(var2);
            long var4 = System.currentTimeMillis();
            SafehouseFarmProductionJob.ReclaimPlan var6 = chooseReclaimPlan(var0, var2, var3, var4, null);
            if (var6 != null && reserveTarget(var0, var6.target, var4)) {
               var1.kind = SafehouseFarmProductionJob.WorkKind.RECLAIM;
               var1.target = var6.target;
               var1.areaId = var6.target.areaId;
               var1.renewalSession = true;
               var1.remainingReclaimCount = Math.max(0, var6.batchCount - 1);
               var1.remainingDigCount = 0;
               var1.attempts = 0;
               var1.retryAfterMs = 0L;
               var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
               setTask(var0, "FARM_MOVING_TO_RECLAIM");
               return true;
            } else {
               SafehouseFarmProductionJob.DigPlan var7 = chooseDigPlan(var0, var2, var4);
               if (var7 != null && reserveTarget(var0, var7.target, var4)) {
                  var1.kind = SafehouseFarmProductionJob.WorkKind.DIG;
                  var1.target = var7.target;
                  var1.areaId = var7.target.areaId;
                  var1.renewalSession = false;
                  var1.remainingReclaimCount = 0;
                  var1.remainingDigCount = Math.min(8, var7.availableSeeds);
                  var1.attempts = 0;
                  var1.retryAfterMs = 0L;
                  var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
                  setTask(var0, "FARM_MOVING_TO_DIG");
                  return true;
               } else {
                  return false;
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static SafehouseFarmProductionJob.CropTarget targetForPlant(IsoNPC var0, FactionBase var1, FarmingAreaScanner.PlantRef var2, long var3) {
      if (var2 == null) {
         return null;
      } else {
         FactionBase.FarmingArea var5 = findFarmingArea(var1, var2.areaId);
         if (var5 != null && var5.enabled) {
            String var6 = cropKey(var1, var2);
            Long var7 = FAILED_TARGETS.get(var6);
            if (var7 != null && var7 > var3) {
               return null;
            } else if (!isReservedByOther(var0, var6, var3)
               && !SafehouseFarmCareJob.isTargetReservedByOther(var0, var6, var3)
               && !SafehouseFarmerJob.isTargetReservedByOther(var0, var6, var3)
               && worldSquare(var2.x, var2.y, var2.z) != null) {
               NPCMoveTargets.Point var8 = NPCMoveTargets.resolveInteractionPoint(var0, var2.x, var2.y, var2.z, false);
               return var8 != null ? SafehouseFarmProductionJob.CropTarget.plant(var2, var6, var8) : null;
            } else {
               return null;
            }
         } else {
            return null;
         }
      }
   }

   private static SafehouseFarmProductionJob.DigPlan chooseDigPlan(IsoNPC var0, FactionBase var1, long var2) {
      if (var1 != null && !var1.farmingAreas.isEmpty()) {
         FarmingAreaScanner.ScanResult var4 = FarmingAreaScanner.getInstance().scan(var1);
         SafehouseFarmProductionJob.DigPlan var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FactionBase.FarmingArea var8 : var1.farmingAreas) {
            if (var8 != null && var8.enabled && FarmingPlotLayout.allowsNewFurrows(var8)) {
               SafehouseFarmProductionJob.CropTarget var9 = chooseDigTargetInArea(var0, var1, var8, var2);
               if (var9 != null && var9.point != null) {
                  int var10 = countAvailableSeeds(var0, var1, var8, var2) - countEmptyFurrows(var4, var8);
                  if (var10 > 0) {
                     float var11 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var9.point.x, var9.point.y);
                     if (var11 < var6) {
                        var6 = var11;
                        var5 = new SafehouseFarmProductionJob.DigPlan(var9, var10);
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

   private static int countEmptyFurrows(FarmingAreaScanner.ScanResult var0, FactionBase.FarmingArea var1) {
      if (var0 != null && var1 != null && var1.areaId != null) {
         int var2 = 0;

         for (FarmingAreaScanner.PlantRef var4 : var0.plants) {
            if (var4 != null && var4.emptyFurrow && var1.areaId.equals(var4.areaId) && FarmingPlotLayout.isManagedPlotTile(var1, var4.x, var4.y, var4.z)) {
               var2++;
            }
         }

         return var2;
      } else {
         return 0;
      }
   }

   private static SafehouseFarmProductionJob.CropTarget chooseDigTargetInArea(IsoNPC var0, FactionBase var1, FactionBase.FarmingArea var2, long var3) {
      KahluaTable var5 = LuaManager.platform.newTable();

      for (int var6 = 0; var6 < 24; var6++) {
         Object var7 = callLuaFirst(
            "NPCFW_findFarmerDigSquare",
            var0,
            var2.minX,
            var2.minY,
            var2.maxX,
            var2.maxY,
            var2.z,
            var5,
            FarmingPlotLayout.orientation(var2),
            0,
            FarmingPlotLayout.normalizeMode(var2.layoutMode)
         );
         if (!(var7 instanceof IsoGridSquare)) {
            return null;
         }

         IsoGridSquare var8 = (IsoGridSquare)var7;
         String var9 = coordinateKey(var8.getX(), var8.getY(), var8.getZ());
         String var10 = cropKey(var1, var8.getX(), var8.getY(), var8.getZ());
         Long var11 = FAILED_TARGETS.get(var10);
         if ((var11 == null || var11 <= var3)
            && !isReservedByOther(var0, var10, var3)
            && !SafehouseFarmCareJob.isTargetReservedByOther(var0, var10, var3)
            && !SafehouseFarmerJob.isTargetReservedByOther(var0, var10, var3)) {
            NPCMoveTargets.Point var12 = NPCMoveTargets.resolveInteractionPoint(var0, var8.getX(), var8.getY(), var8.getZ(), false);
            if (var12 != null) {
               return SafehouseFarmProductionJob.CropTarget.square(var2.areaId, var8.getX(), var8.getY(), var8.getZ(), var10, var12);
            }

            var5.rawset(var9, true);
         } else {
            var5.rawset(var9, true);
         }
      }

      return null;
   }

   private static boolean assignNextDigTarget(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      FactionBase.FarmingArea var3 = findFarmingArea(var2, var1.areaId);
      SafehouseFarmProductionJob.CropTarget var4 = var3 != null && var3.enabled ? chooseDigTargetInArea(var0, var2, var3, System.currentTimeMillis()) : null;
      if (var4 != null && reserveTarget(var0, var4, System.currentTimeMillis())) {
         var1.target = var4;
         var1.attempts = 0;
         var1.retryAfterMs = 0L;
         return true;
      } else {
         return false;
      }
   }

   private static FactionBase.StorageAssignment chooseOutputStorage(IsoNPC var0, FactionBase var1, InventoryItem var2, boolean var3) {
      if (var0 != null && var1 != null && var2 != null && var1.storageAssignments != null) {
         String var4 = outputRole(var2);
         FactionBase.StorageAssignment var5 = null;
         float var6 = Float.MAX_VALUE;
         boolean var7 = false;

         for (FactionBase.StorageAssignment var9 : var1.storageAssignments) {
            if (outputRoleAccepted(var9, var4)) {
               ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var9);
               if (var10 == null) {
                  if (!var3) {
                     var7 = true;
                  }
               } else if (SafehouseStorageAccess.storageAllows(var10, var2)) {
                  boolean var11 = SafehouseStorageAccess.storageCanAccept(var10, var2, var0);
                  if (!var3 || var11) {
                     if (!var3 && var11) {
                        var7 = true;
                     } else {
                        NPCMoveTargets.Point var12 = SafehouseStorageAccess.reachableStoragePoint(var0, var9);
                        if (var12 == null) {
                           if (!var3) {
                              var7 = true;
                           }
                        } else {
                           float var13 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var12.x, var12.y)
                              + SafehouseStorageAccess.roleMatchPenalty(var9, var4);
                           if (var13 < var6) {
                              var6 = var13;
                              var5 = var9;
                           }
                        }
                     }
                  }
               }
            }
         }

         return !var3 && var7 ? null : var5;
      } else {
         return null;
      }
   }

   private static FactionBase.StorageAssignment chooseSeedReturnStorage(IsoNPC var0, FactionBase var1, InventoryItem var2) {
      if (var1 != null && var1.storageAssignments != null) {
         FactionBase.StorageAssignment var3 = null;
         float var4 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var6 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var6, "FARMING_SEEDS")) {
               ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var6);
               NPCMoveTargets.Point var8 = SafehouseStorageAccess.reachableStoragePoint(var0, var6);
               if (var7 != null && var8 != null && SafehouseStorageAccess.storageCanAccept(var7, var2, var0)) {
                  float var9 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var8.x, var8.y)
                     + SafehouseStorageAccess.roleMatchPenalty(var6, "FARMING_SEEDS");
                  if (var9 < var4) {
                     var4 = var9;
                     var3 = var6;
                  }
               }
            }
         }

         return var3;
      } else {
         return null;
      }
   }

   private static FactionBase.StorageAssignment chooseDigToolReturnStorage(IsoNPC var0, FactionBase var1, InventoryItem var2) {
      if (var1 != null && var1.storageAssignments != null && var2 != null) {
         FactionBase.StorageAssignment var3 = null;
         float var4 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var6 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var6, "TOOLS_FARMING")) {
               ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var6);
               NPCMoveTargets.Point var8 = SafehouseStorageAccess.reachableStoragePoint(var0, var6);
               if (var7 != null && var8 != null && SafehouseStorageAccess.storageCanAccept(var7, var2, var0)) {
                  float var9 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var8.x, var8.y)
                     + SafehouseStorageAccess.roleMatchPenalty(var6, "TOOLS_FARMING");
                  if (var9 < var4) {
                     var4 = var9;
                     var3 = var6;
                  }
               }
            }
         }

         return var3;
      } else {
         return null;
      }
   }

   private static String outputRole(InventoryItem var0) {
      return SafehouseHaulerJob.classifyRole(var0);
   }

   private static boolean outputRoleAccepted(FactionBase.StorageAssignment var0, String var1) {
      if (var0 == null || "GENERAL".equals(var1) || SafehouseStorageAccess.hasRole(var0, "GENERAL") || SafehouseStorageAccess.hasOnlyRole(var0, "COOKING")) {
         return false;
      } else if ("FARMING_SEEDS".equals(var1)) {
         return SafehouseStorageAccess.acceptsRole(var0, "FARMING_SEEDS");
      } else {
         return !SafehouseFoodRole.isFoodStorageRole(var1)
            ? SafehouseStorageAccess.acceptsRole(var0, var1)
            : SafehouseStorageAccess.hasAnyFoodRole(var0) && SafehouseStorageAccess.acceptsRole(var0, var1);
      }
   }

   private static boolean matchesSeed(InventoryItem var0, FarmingCatalog.CropDefinition var1) {
      if (var0 != null && var1 != null && var0.getFullType() != null) {
         for (String var3 : var1.seedTypes) {
            if (var0.getFullType().equalsIgnoreCase(var3)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static FarmingCatalog.CropDefinition packetCrop(IsoNPC var0, InventoryItem var1, FarmingCatalog.Snapshot var2) {
      if (var2 != null && SafehouseFarmingRole.isSeedPacket(var1)) {
         for (FarmingCatalog.CropDefinition var4 : var2.crops) {
            if (seedPacketRecipe(var0, var1, var4) != null) {
               return var4;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static CraftRecipe seedPacketRecipe(IsoNPC var0, InventoryItem var1, FarmingCatalog.CropDefinition var2) {
      if (var0 != null && var2 != null && SafehouseFarmingRole.isSeedPacket(var1) && ScriptManager.instance != null) {
         try {
            CraftRecipe var3 = ScriptManager.instance.getCraftRecipe("OpenPacketOfSeeds");
            return var3 != null
                  && CraftRecipeManager.getValidInputScriptForItem(var3, var1, var0) != null
                  && var3.OnTestItem(var1, var0)
                  && packetProducesCrop(var3, var1, var2)
               ? var3
               : null;
         } catch (Throwable var4) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static boolean packetProducesCrop(CraftRecipe var0, InventoryItem var1, FarmingCatalog.CropDefinition var2) {
      if (var0 != null && var1 != null && var1.getScriptItem() != null && var2 != null) {
         try {
            for (OutputScript var4 : var0.getOutputs()) {
               OutputMapper var5 = var4 != null ? var4.getOutputMapper() : null;
               if (var5 != null && var5.getEntrees() != null) {
                  for (OutputEntree var7 : var5.getEntrees()) {
                     if (var7 != null && scriptMatchesSeed(var7.result, var2) && var7.pattern != null) {
                        for (Item var9 : var7.pattern) {
                           if (sameScriptItem(var9, var1.getScriptItem())) {
                              return true;
                           }
                        }
                     }
                  }
               }
            }
         } catch (Throwable var10) {
         }

         String var11 = seedTypeStem(var1.getFullType());
         if (var11.isEmpty()) {
            return false;
         } else {
            for (String var13 : var2.seedTypes) {
               String var14 = seedTypeStem(var13);
               if (!var14.isEmpty() && (var11.equals(var14) || var11.equals(var14 + "s") || var14.equals(var11 + "s"))) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean scriptMatchesSeed(Item var0, FarmingCatalog.CropDefinition var1) {
      if (var0 != null && var1 != null) {
         String var2 = var0.getFullName();

         for (String var4 : var1.seedTypes) {
            if (var4 != null && var4.equalsIgnoreCase(var2)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean sameScriptItem(Item var0, Item var1) {
      return var0 != null && var1 != null && var0.getFullName() != null && var0.getFullName().equalsIgnoreCase(var1.getFullName());
   }

   private static String seedTypeStem(String var0) {
      if (var0 == null) {
         return "";
      } else {
         int var1 = var0.lastIndexOf(46);
         String var2 = var1 >= 0 ? var0.substring(var1 + 1) : var0;
         return var2.toLowerCase(Locale.ROOT)
            .replace("bagseed2", "")
            .replace("bagseed", "")
            .replace("seeds", "")
            .replace("seed", "")
            .replaceAll("[^a-z0-9]", "");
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

   private static String invalidActiveAreaTask(FactionBase var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var0 == null || var0.farmingAreas.isEmpty()) {
         return "FARM_AREA_NOT_SET";
      } else if (!var0.hasEnabledFarmingArea()) {
         return "FARM_AREA_DISABLED";
      } else if (var1 != null
         && var1.target != null
         && (
            var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST
               || var1.kind == SafehouseFarmProductionJob.WorkKind.SOW
               || var1.kind == SafehouseFarmProductionJob.WorkKind.DIG
               || var1.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM
         )) {
         FactionBase.FarmingArea var2 = findFarmingArea(var0, var1.target.areaId);
         if (var2 != null
            && var2.enabled
            && var1.target.z == var2.z
            && var1.target.x >= var2.minX
            && var1.target.x <= var2.maxX
            && var1.target.y >= var2.minY
            && var1.target.y <= var2.maxY
            && (var1.kind != SafehouseFarmProductionJob.WorkKind.SOW || FarmingPlotLayout.isManagedPlotTile(var2, var1.target.x, var1.target.y, var1.target.z))
            && (var1.kind != SafehouseFarmProductionJob.WorkKind.DIG || FarmingPlotLayout.isPlantingTile(var2, var1.target.x, var1.target.y, var1.target.z))) {
            if (var1.kind == SafehouseFarmProductionJob.WorkKind.SOW && var1.crop != null) {
               String var3 = var2.cropPolicy != null ? var2.cropPolicy.trim() : "AUTO";
               if (!var3.isEmpty() && !"AUTO".equalsIgnoreCase(var3) && !var3.equalsIgnoreCase(var1.crop.id)) {
                  return "FARM_CROP_POLICY_CHANGED";
               }
            }

            return var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST
                  && var2.waitUntilSeedBearing
                  && var1.target.plant != null
                  && !var1.target.plant.seedBearing
               ? "FARM_HARVEST_POLICY_CHANGED"
               : null;
         } else {
            return "FARM_AREA_CHANGED";
         }
      } else {
         return null;
      }
   }

   private static boolean isUsableDigToolItem(InventoryItem var0) {
      return var0 != null && !var0.isBroken() && var0.hasTag(ItemTag.DIG_PLOW);
   }

   private static boolean isUsableDigTool(IsoNPC var0, InventoryItem var1) {
      return isUsableDigToolItem(var1) && isCarried(var0, var1);
   }

   private static boolean usesDigTool(SafehouseFarmProductionJob.WorkKind var0) {
      return var0 == SafehouseFarmProductionJob.WorkKind.DIG || var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM;
   }

   private static void restoreHands(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var0 != null && var1 != null && var1.renewalSession && !var1.handsRestored) {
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

   private static void requestCleanup(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, String var2) {
      if (var0 != null && var1 != null) {
         var1.cleanupOnly = true;
         var1.finalTask = var2;
         if (var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST) {
            collectHarvestOutputs(var0, var1);
         }

         cancelLua(var0);
         restoreHands(var0, var1);
         clearPending(var1);
         var0.getTaskRunner().reset(var0);
         releaseTarget(var0, var1);
         if (var1.borrowedDigTool && isCarried(var0, var1.digTool)) {
            var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_DIG_TOOL;
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
         } else if (!carriedBorrowedSeeds(var0, var1).isEmpty()) {
            ArrayList var3 = carriedBorrowedSeeds(var0, var1);
            var1.seedBatch.clear();
            var1.seedBatch.addAll(var3);
            var1.seed = (InventoryItem)var3.get(0);
            var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_SEED;
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_MOVE;
         } else if (nextCarriedOutput(var0, var1) != null) {
            var1.kind = SafehouseFarmProductionJob.WorkKind.STORE_RECOVERY;
            var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
         } else {
            finish(var0, var1);
         }
      }
   }

   private static void pause(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST) {
         collectHarvestOutputs(var0, var1);
      }

      cancelLua(var0);
      restoreHands(var0, var1);
      var1.luaQueued = false;
      clearPending(var1);
      if (var1.kind == SafehouseFarmProductionJob.WorkKind.HARVEST && !var1.outputs.isEmpty()) {
         releaseTarget(var0, var1);
         var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
         var1.finalTask = "FARM_HARVEST_COMPLETE";
      } else if (var1.phase == SafehouseFarmProductionJob.Phase.VANILLA_ACTION || var1.phase == SafehouseFarmProductionJob.Phase.QUEUE_ACTION) {
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
      } else if (var1.phase == SafehouseFarmProductionJob.Phase.STORE_OUTPUT) {
         var1.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
      } else if (var1.phase == SafehouseFarmProductionJob.Phase.FETCH_SEED_TRANSFER) {
         var1.phase = isSeedBatchCarried(var0, var1) ? SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET : SafehouseFarmProductionJob.Phase.FETCH_SEED_MOVE;
      } else if (var1.phase == SafehouseFarmProductionJob.Phase.FETCH_DIG_TOOL_TRANSFER) {
         var1.phase = isCarried(var0, var1.digTool) ? SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET : SafehouseFarmProductionJob.Phase.FETCH_DIG_TOOL_MOVE;
      } else if (var1.phase == SafehouseFarmProductionJob.Phase.RETURN_SEED_TRANSFER) {
         var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_MOVE;
      } else if (var1.phase == SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_TRANSFER) {
         var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
      }

      var0.getTaskRunner().reset(var0);
   }

   private static boolean skipTarget(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, String var2) {
      if (var1.target != null) {
         FAILED_TARGETS.put(var1.target.key, System.currentTimeMillis() + 15000L);
         DebugLog.log("[NPCFW] Farmer deferred target " + var1.target.key + " (" + var2 + ")");
      }

      cancelLua(var0);
      restoreHands(var0, var1);
      releaseTarget(var0, var1);
      clearPending(var1);
      if (var1.renewalSession
         && (var1.kind == SafehouseFarmProductionJob.WorkKind.RECLAIM || var1.kind == SafehouseFarmProductionJob.WorkKind.DIG)
         && assignNextReclaimTarget(var0, var1)) {
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         setTask(var0, "FARM_MOVING_TO_RECLAIM");
         return true;
      } else if (!var1.renewalSession
         && var1.kind == SafehouseFarmProductionJob.WorkKind.DIG
         && var1.remainingDigCount > 0
         && isUsableDigTool(var0, var1.digTool)
         && assignNextDigTarget(var0, var1)) {
         var1.attempts = 0;
         var1.phase = SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET;
         setTask(var0, "FARM_MOVING_TO_DIG");
         return true;
      } else if (var1.borrowedDigTool && isCarried(var0, var1.digTool)) {
         var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_DIG_TOOL;
         var1.phase = SafehouseFarmProductionJob.Phase.RETURN_DIG_TOOL_MOVE;
         var1.finalTask = "FARM_TARGET_UNAVAILABLE";
         return true;
      } else {
         ArrayList var3 = carriedBorrowedSeeds(var0, var1);
         if (!var3.isEmpty()) {
            var1.seedBatch.clear();
            var1.seedBatch.addAll(var3);
            var1.seed = (InventoryItem)var3.get(0);
            var1.kind = SafehouseFarmProductionJob.WorkKind.RETURN_SEED;
            var1.phase = SafehouseFarmProductionJob.Phase.RETURN_SEED_MOVE;
            var1.finalTask = "FARM_TARGET_UNAVAILABLE";
            return true;
         } else {
            var1.finalTask = "FARM_TARGET_UNAVAILABLE";
            finish(var0, var1);
            return false;
         }
      }
   }

   private static boolean fail(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, String var2, String var3) {
      DebugLog.log("[NPCFW] Farmer production failed (" + var3 + ") for " + ownerKey(var0));
      var1.finalTask = var2;
      requestCleanup(var0, var1, var2);
      return hasActiveRuntimeWork(var0);
   }

   private static void finish(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      cancelLua(var0);
      restoreHands(var0, var1);
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.farmProduction.session");
      var0.getTaskRunner().reset(var0);
      FarmingAreaScanner.getInstance().invalidate();
      setTask(var0, var1.finalTask);
      DebugLog.log("[NPCFW] Farmer production session finished; result=" + var1.finalTask + " for " + ownerKey(var0));
   }

   private static boolean ensureMove(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, NPCMoveTargets.Point var2, String var3) {
      if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.attempts >= 3) {
               if (var1.phase == SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET) {
                  return skipTarget(var0, var1, "path failed");
               }

               return fail(var0, var1, var3 + "_BLOCKED", "movement failed during " + var1.phase);
            }
         }

         if (var2 == null) {
            return var1.phase == SafehouseFarmProductionJob.Phase.MOVE_TO_TARGET
               ? skipTarget(var0, var1, "no interaction point")
               : fail(var0, var1, var3 + "_BLOCKED", "no interaction point during " + var1.phase);
         } else {
            NPCTask var4 = var1.phase == SafehouseFarmProductionJob.Phase.MOVE_OUTPUT && !var1.floorFallback
               ? NPCMoveTargets.moveToPreciseInteractionPoint(var2, "SafehouseFarmProduction")
               : NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseFarmProduction");
            NPCMoveTargets.markWalkOnly(var4);
            queuePending(var0, var1, var4);
            setTask(var0, var3);
            return true;
         }
      }
   }

   private static InventoryItem nextCarriedOutput(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      while (var1.outputIndex < var1.outputs.size()) {
         InventoryItem var2 = var1.outputs.get(var1.outputIndex);
         if (isCarried(var0, var2) && !NPCItemTransferExecutor.isProtectedEquippedItem(var0, var2)) {
            return var2;
         }

         clearItemMarker(var2, "npcfwFarmerHarvestOutput");
         var1.outputIndex++;
      }

      return null;
   }

   private static InventoryItem currentOutput(SafehouseFarmProductionJob.ProductionSession var0) {
      return var0.outputIndex >= 0 && var0.outputIndex < var0.outputs.size() ? var0.outputs.get(var0.outputIndex) : null;
   }

   private static void advanceOutput(SafehouseFarmProductionJob.ProductionSession var0) {
      InventoryItem var1 = currentOutput(var0);
      if (var1 != null && var1.getContainer() == null) {
         clearItemMarker(var1, "npcfwFarmerHarvestOutput");
      }

      var0.outputIndex++;
      var0.outputStorage = null;
      var0.outputPoint = null;
      var0.floorFallback = false;
      var0.attempts = 0;
      var0.phase = SafehouseFarmProductionJob.Phase.PREPARE_OUTPUT;
   }

   private static List<InventoryItem> rootItems(IsoNPC var0) {
      return var0 != null && var0.getInventory() != null && var0.getInventory().getItems() != null
         ? new ArrayList<>(var0.getInventory().getItems())
         : new ArrayList<>();
   }

   private static IsoGridSquare targetSquare(SafehouseFarmProductionJob.CropTarget var0) {
      return var0 != null ? worldSquare(var0.x, var0.y, var0.z) : null;
   }

   private static IsoGridSquare worldSquare(int var0, int var1, int var2) {
      return IsoWorld.instance != null && IsoWorld.instance.currentCell != null ? IsoWorld.instance.currentCell.getGridSquare(var0, var1, var2) : null;
   }

   private static void queuePending(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, NPCTask var2) {
      if (var0 != null && var1 != null && var2 != null) {
         var0.getTaskRunner().addTask(var0, var2);
         var1.pendingTask = var2;
      }
   }

   private static boolean settlePending(SafehouseFarmProductionJob.ProductionSession var0) {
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

   private static void clearPending(SafehouseFarmProductionJob.ProductionSession var0) {
      var0.pendingTask = null;
      var0.pendingFailed = false;
   }

   private static boolean actionVanished(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, String var2) {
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
         DebugLog.log("[NPCFW] Farmer production Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && var0.getInventory() != null && var1.getContainer() == var0.getInventory();
   }

   private static void markSeedOrigin(InventoryItem var0, FactionBase.StorageAssignment var1) {
      if (var0 != null && var1 != null) {
         markItem(var0, "npcfwFarmerSeedOrigin", SafehouseStorageAccess.storageKey(var1));
      }
   }

   private static void markDigToolOrigin(InventoryItem var0, FactionBase.StorageAssignment var1) {
      if (var0 != null && var1 != null) {
         markItem(var0, "npcfwFarmerDigToolOrigin", SafehouseStorageAccess.storageKey(var1));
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

   private static SafehouseFarmProductionJob.ProductionSession session(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.farmProduction.session") : null;
      return var1 instanceof SafehouseFarmProductionJob.ProductionSession ? (SafehouseFarmProductionJob.ProductionSession)var1 : null;
   }

   private static synchronized boolean reserve(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, long var2) {
      for (String var5 : var1.reservationKeys()) {
         if (isReservedByOther(var0, var5, var2)) {
            return false;
         }
      }

      String var7 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         RESERVATIONS.put(var6, new SafehouseFarmProductionJob.Reservation(var7, var2 + 30000L));
      }

      return true;
   }

   private static synchronized void renew(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1, long var2) {
      String var4 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         SafehouseFarmProductionJob.Reservation var7 = RESERVATIONS.get(var6);
         if (var7 == null || var4.equals(var7.owner)) {
            RESERVATIONS.put(var6, new SafehouseFarmProductionJob.Reservation(var4, var2 + 30000L));
         }
      }
   }

   private static synchronized void release(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1 != null) {
         String var2 = ownerKey(var0);

         for (String var4 : var1.reservationKeys()) {
            SafehouseFarmProductionJob.Reservation var5 = RESERVATIONS.get(var4);
            if (var5 == null || var2.equals(var5.owner)) {
               RESERVATIONS.remove(var4);
            }
         }
      }
   }

   private static synchronized void releaseTarget(IsoNPC var0, SafehouseFarmProductionJob.ProductionSession var1) {
      if (var1 != null && var1.target != null) {
         SafehouseFarmProductionJob.Reservation var2 = RESERVATIONS.get(var1.target.key);
         if (var2 == null || ownerKey(var0).equals(var2.owner)) {
            RESERVATIONS.remove(var1.target.key);
         }

         var1.target = null;
      }
   }

   private static synchronized boolean reserveTarget(IsoNPC var0, SafehouseFarmProductionJob.CropTarget var1, long var2) {
      if (var1 != null && var1.key != null && !isReservedByOther(var0, var1.key, var2)) {
         RESERVATIONS.put(var1.key, new SafehouseFarmProductionJob.Reservation(ownerKey(var0), var2 + 30000L));
         return true;
      } else {
         return false;
      }
   }

   private static synchronized boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      if (var1 != null && !var1.isEmpty()) {
         SafehouseFarmProductionJob.Reservation var4 = RESERVATIONS.get(var1);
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
            if (((SafehouseFarmProductionJob.Reservation)((Entry)var2.next()).getValue()).expiresAtMs <= var0) {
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
      Object var3 = var0.getBlackboard().get("safehouse.farmProduction.idleRetryAt");
      if (!(var3 instanceof Number)) {
         return false;
      } else if (((Number)var3).longValue() <= var1) {
         var0.getBlackboard().remove("safehouse.farmProduction.idleRetryAt");
         return false;
      } else {
         return true;
      }
   }

   private static void defer(IsoNPC var0, String var1, long var2) {
      var0.getBlackboard().set("safehouse.farmProduction.deferredStatus", var1);
      var0.getBlackboard().set("safehouse.farmProduction.idleRetryAt", var2 + 4000L);
   }

   private static void clearDeferredStatus(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.farmProduction.deferredStatus");
      }
   }

   private static String cropKey(FactionBase var0, FarmingAreaScanner.PlantRef var1) {
      return cropKey(var0, var1.x, var1.y, var1.z);
   }

   private static String cropKey(FactionBase var0, int var1, int var2, int var3) {
      return "farm:" + (var0 != null && var0.baseId != null ? var0.baseId : "base") + ":" + var1 + ":" + var2 + ":" + var3;
   }

   private static String coordinateKey(int var0, int var1, int var2) {
      return var0 + ":" + var1 + ":" + var2;
   }

   private static String seedKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      String var2 = var0 != null ? SafehouseStorageAccess.storageKey(var0) : "inventory";
      return "farm-seed:" + var2 + ":" + itemId(var1);
   }

   private static String digToolKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      String var2 = var0 != null ? SafehouseStorageAccess.storageKey(var0) : "inventory";
      return "farm-dig-tool:" + var2 + ":" + itemId(var1);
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

   private static String safe(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null ? var1 : "IDLE";
      }
   }

   private static String moveToTargetTask(SafehouseFarmProductionJob.WorkKind var0) {
      if (var0 == SafehouseFarmProductionJob.WorkKind.HARVEST) {
         return "FARM_MOVING_TO_HARVEST";
      } else if (var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM) {
         return "FARM_MOVING_TO_RECLAIM";
      } else {
         return var0 == SafehouseFarmProductionJob.WorkKind.DIG ? "FARM_MOVING_TO_DIG" : "FARM_MOVING_TO_FURROW";
      }
   }

   private static String vanillaActionTask(SafehouseFarmProductionJob.WorkKind var0) {
      if (var0 == SafehouseFarmProductionJob.WorkKind.HARVEST) {
         return "FARM_HARVESTING_CROP";
      } else if (var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM) {
         return "FARM_RECLAIMING_SPENT_CROP";
      } else {
         return var0 == SafehouseFarmProductionJob.WorkKind.DIG ? "FARM_DIGGING_FURROW" : "FARM_SOWING_CROP";
      }
   }

   private static String fetchDigToolTask(SafehouseFarmProductionJob.WorkKind var0) {
      return var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM ? "FARM_FETCHING_RECLAIM_TOOL" : "FARM_FETCHING_DIG_TOOL";
   }

   private static String takeDigToolTask(SafehouseFarmProductionJob.WorkKind var0) {
      return var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM ? "FARM_TAKING_RECLAIM_TOOL" : "FARM_TAKING_DIG_TOOL";
   }

   private static String missingDigToolTask(SafehouseFarmProductionJob.WorkKind var0) {
      return var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM ? "FARM_NEEDS_RECLAIM_TOOL" : "FARM_NEEDS_DIG_TOOL";
   }

   private static String transferDigToolFailedTask(SafehouseFarmProductionJob.WorkKind var0) {
      return var0 == SafehouseFarmProductionJob.WorkKind.RECLAIM ? "FARM_RECLAIM_TOOL_TRANSFER_FAILED" : "FARM_DIG_TOOL_TRANSFER_FAILED";
   }

   private static final class CropTarget {
      final FarmingAreaScanner.PlantRef plant;
      final String areaId;
      final int x;
      final int y;
      final int z;
      final String key;
      final NPCMoveTargets.Point point;

      private CropTarget(FarmingAreaScanner.PlantRef var1, String var2, int var3, int var4, int var5, String var6, NPCMoveTargets.Point var7) {
         this.plant = var1;
         this.areaId = var2;
         this.x = var3;
         this.y = var4;
         this.z = var5;
         this.key = var6;
         this.point = var7;
      }

      static SafehouseFarmProductionJob.CropTarget plant(FarmingAreaScanner.PlantRef var0, String var1, NPCMoveTargets.Point var2) {
         return new SafehouseFarmProductionJob.CropTarget(var0, var0.areaId, var0.x, var0.y, var0.z, var1, var2);
      }

      static SafehouseFarmProductionJob.CropTarget square(String var0, int var1, int var2, int var3, String var4, NPCMoveTargets.Point var5) {
         return new SafehouseFarmProductionJob.CropTarget(null, var0, var1, var2, var3, var4, var5);
      }
   }

   private static final class DigPlan {
      final SafehouseFarmProductionJob.CropTarget target;
      final int availableSeeds;

      DigPlan(SafehouseFarmProductionJob.CropTarget var1, int var2) {
         this.target = var1;
         this.availableSeeds = Math.max(1, var2);
      }
   }

   private static final class DigToolSource {
      final InventoryItem item;
      final FactionBase.StorageAssignment storage;
      final String reservationKey;
      final boolean borrowed;
      final double score;

      DigToolSource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3, boolean var4, double var5) {
         this.item = var1;
         this.storage = var2;
         this.reservationKey = var3;
         this.borrowed = var4;
         this.score = var5;
      }
   }

   private static enum Phase {
      FETCH_DIG_TOOL_MOVE,
      FETCH_DIG_TOOL_TRANSFER,
      FETCH_SEED_MOVE,
      FETCH_SEED_TRANSFER,
      OPEN_SEED_PACKET,
      MOVE_TO_TARGET,
      QUEUE_ACTION,
      VANILLA_ACTION,
      PREPARE_OUTPUT,
      MOVE_OUTPUT,
      STORE_OUTPUT,
      RETURN_SEED_MOVE,
      RETURN_SEED_TRANSFER,
      RETURN_DIG_TOOL_MOVE,
      RETURN_DIG_TOOL_TRANSFER,
      DONE;
   }

   private static final class ProductionSession {
      SafehouseFarmProductionJob.WorkKind kind;
      SafehouseFarmProductionJob.CropTarget target;
      String areaId;
      FarmingCatalog.CropDefinition crop;
      InventoryItem seed;
      FactionBase.StorageAssignment seedStorage;
      String seedReservationKey;
      boolean borrowedSeed;
      CraftRecipe seedPacketRecipe;
      final ArrayList<InventoryItem> seedBatch = new ArrayList<>();
      final ArrayList<String> seedReservationKeys = new ArrayList<>();
      int sowTargetCount = 1;
      InventoryItem digTool;
      FactionBase.StorageAssignment digToolStorage;
      String digToolReservationKey;
      boolean borrowedDigTool;
      int remainingDigCount;
      boolean renewalSession;
      int remainingReclaimCount;
      InventoryItem previousPrimary;
      InventoryItem previousSecondary;
      boolean handsCaptured;
      boolean handsRestored;
      SafehouseFarmProductionJob.Phase phase;
      NPCTask pendingTask;
      boolean pendingFailed;
      boolean luaQueued;
      int luaGraceTicks;
      int attempts;
      long retryAfterMs;
      boolean cleanupOnly;
      String finalTask;
      final Set<Integer> inventoryBefore = new HashSet<>();
      boolean harvestInventoryCaptured;
      final ArrayList<InventoryItem> outputs = new ArrayList<>();
      int outputIndex;
      FactionBase.StorageAssignment outputStorage;
      NPCMoveTargets.Point outputPoint;
      boolean floorFallback;

      static SafehouseFarmProductionJob.ProductionSession harvest(SafehouseFarmProductionJob.CropTarget var0) {
         SafehouseFarmProductionJob.ProductionSession var1 = new SafehouseFarmProductionJob.ProductionSession();
         var1.kind = SafehouseFarmProductionJob.WorkKind.HARVEST;
         var1.target = var0;
         var1.areaId = var0 != null ? var0.areaId : null;
         var1.finalTask = "FARM_HARVEST_COMPLETE";
         return var1;
      }

      static SafehouseFarmProductionJob.ProductionSession sow(SafehouseFarmProductionJob.CropTarget var0, SafehouseFarmProductionJob.SowChoice var1) {
         SafehouseFarmProductionJob.ProductionSession var2 = new SafehouseFarmProductionJob.ProductionSession();
         var2.kind = SafehouseFarmProductionJob.WorkKind.SOW;
         var2.target = var0;
         var2.areaId = var0 != null ? var0.areaId : null;
         var2.crop = var1.crop;
         var2.seed = var1.seed.item;
         var2.seedStorage = var1.seed.storage;
         var2.seedReservationKey = var1.seed.reservationKey;
         var2.borrowedSeed = var1.seed.borrowed;
         var2.seedPacketRecipe = var1.seed.packetRecipe;
         var2.seedBatch.add(var1.seed.item);
         if (var1.seed.reservationKey != null) {
            var2.seedReservationKeys.add(var1.seed.reservationKey);
         }

         var2.finalTask = "FARM_SOWING_COMPLETE";
         return var2;
      }

      static SafehouseFarmProductionJob.ProductionSession dig(
         SafehouseFarmProductionJob.CropTarget var0, SafehouseFarmProductionJob.DigToolSource var1, int var2
      ) {
         SafehouseFarmProductionJob.ProductionSession var3 = new SafehouseFarmProductionJob.ProductionSession();
         var3.kind = SafehouseFarmProductionJob.WorkKind.DIG;
         var3.target = var0;
         var3.areaId = var0 != null ? var0.areaId : null;
         var3.digTool = var1.item;
         var3.digToolStorage = var1.storage;
         var3.digToolReservationKey = var1.reservationKey;
         var3.borrowedDigTool = var1.borrowed;
         var3.remainingDigCount = Math.max(1, var2);
         var3.finalTask = "FARM_DIGGING_COMPLETE";
         return var3;
      }

      static SafehouseFarmProductionJob.ProductionSession reclaim(
         SafehouseFarmProductionJob.CropTarget var0, SafehouseFarmProductionJob.DigToolSource var1, int var2, InventoryItem var3, InventoryItem var4
      ) {
         SafehouseFarmProductionJob.ProductionSession var5 = new SafehouseFarmProductionJob.ProductionSession();
         var5.kind = SafehouseFarmProductionJob.WorkKind.RECLAIM;
         var5.target = var0;
         var5.areaId = var0 != null ? var0.areaId : null;
         var5.digTool = var1.item;
         var5.digToolStorage = var1.storage;
         var5.digToolReservationKey = var1.reservationKey;
         var5.borrowedDigTool = var1.borrowed;
         var5.renewalSession = true;
         var5.remainingReclaimCount = Math.max(0, var2 - 1);
         var5.previousPrimary = var3;
         var5.previousSecondary = var4;
         var5.handsCaptured = true;
         var5.handsRestored = true;
         var5.finalTask = "FARM_PLOT_RENEWAL_COMPLETE";
         return var5;
      }

      static SafehouseFarmProductionJob.ProductionSession recoverOutputs(List<InventoryItem> var0) {
         SafehouseFarmProductionJob.ProductionSession var1 = new SafehouseFarmProductionJob.ProductionSession();
         var1.kind = SafehouseFarmProductionJob.WorkKind.STORE_RECOVERY;
         var1.cleanupOnly = true;
         var1.outputs.addAll(var0);
         var1.finalTask = "FARM_HARVEST_OUTPUT_RECOVERED";
         return var1;
      }

      static SafehouseFarmProductionJob.ProductionSession returnSeed(InventoryItem var0, FactionBase.StorageAssignment var1) {
         SafehouseFarmProductionJob.ProductionSession var2 = new SafehouseFarmProductionJob.ProductionSession();
         var2.kind = SafehouseFarmProductionJob.WorkKind.RETURN_SEED;
         var2.cleanupOnly = true;
         var2.seed = var0;
         var2.seedStorage = var1;
         var2.seedReservationKey = SafehouseFarmProductionJob.seedKey(var1, var0);
         var2.borrowedSeed = true;
         var2.seedBatch.add(var0);
         var2.seedReservationKeys.add(var2.seedReservationKey);
         var2.finalTask = "FARM_BORROWED_SEED_RECOVERED";
         return var2;
      }

      static SafehouseFarmProductionJob.ProductionSession returnSeeds(List<InventoryItem> var0, FactionBase.StorageAssignment var1) {
         SafehouseFarmProductionJob.ProductionSession var2 = new SafehouseFarmProductionJob.ProductionSession();
         var2.kind = SafehouseFarmProductionJob.WorkKind.RETURN_SEED;
         var2.cleanupOnly = true;
         var2.seedStorage = var1;
         var2.borrowedSeed = true;
         if (var0 != null) {
            for (InventoryItem var4 : var0) {
               if (var4 != null && !var2.seedBatch.contains(var4)) {
                  var2.seedBatch.add(var4);
                  String var5 = SafehouseFarmProductionJob.seedKey(var1, var4);
                  var2.seedReservationKeys.add(var5);
               }
            }
         }

         var2.seed = var2.seedBatch.isEmpty() ? null : var2.seedBatch.get(0);
         var2.seedReservationKey = var2.seed != null ? SafehouseFarmProductionJob.seedKey(var1, var2.seed) : null;
         var2.finalTask = "FARM_BORROWED_SEED_RECOVERED";
         return var2;
      }

      static SafehouseFarmProductionJob.ProductionSession returnDigTool(InventoryItem var0, FactionBase.StorageAssignment var1) {
         SafehouseFarmProductionJob.ProductionSession var2 = new SafehouseFarmProductionJob.ProductionSession();
         var2.kind = SafehouseFarmProductionJob.WorkKind.RETURN_DIG_TOOL;
         var2.cleanupOnly = true;
         var2.digTool = var0;
         var2.digToolStorage = var1;
         var2.digToolReservationKey = SafehouseFarmProductionJob.digToolKey(var1, var0);
         var2.borrowedDigTool = true;
         var2.finalTask = "FARM_BORROWED_DIG_TOOL_RECOVERED";
         return var2;
      }

      ArrayList<String> reservationKeys() {
         ArrayList var1 = new ArrayList();
         if (this.target != null && this.target.key != null) {
            var1.add(this.target.key);
         }

         if (this.seedReservationKey != null && !var1.contains(this.seedReservationKey)) {
            var1.add(this.seedReservationKey);
         }

         for (String var3 : this.seedReservationKeys) {
            if (var3 != null && !var1.contains(var3)) {
               var1.add(var3);
            }
         }

         if (this.digToolReservationKey != null) {
            var1.add(this.digToolReservationKey);
         }

         return var1;
      }
   }

   private static final class ReclaimPlan {
      final SafehouseFarmProductionJob.CropTarget target;
      final int batchCount;

      ReclaimPlan(SafehouseFarmProductionJob.CropTarget var1, int var2) {
         this.target = var1;
         this.batchCount = Math.max(1, var2);
      }
   }

   private static final class Reservation {
      final String owner;
      final long expiresAtMs;

      Reservation(String var1, long var2) {
         this.owner = var1;
         this.expiresAtMs = var2;
      }
   }

   private static final class SeedSource {
      final InventoryItem item;
      final FactionBase.StorageAssignment storage;
      final String reservationKey;
      final boolean borrowed;
      final double score;
      final CraftRecipe packetRecipe;

      SeedSource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3, boolean var4, double var5) {
         this(var1, var2, var3, var4, var5, null);
      }

      SeedSource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3, boolean var4, double var5, CraftRecipe var7) {
         this.item = var1;
         this.storage = var2;
         this.reservationKey = var3;
         this.borrowed = var4;
         this.score = var5;
         this.packetRecipe = var7;
      }
   }

   private static final class SowChoice {
      final FarmingCatalog.CropDefinition crop;
      final SafehouseFarmProductionJob.SeedSource seed;
      final double score;

      SowChoice(FarmingCatalog.CropDefinition var1, SafehouseFarmProductionJob.SeedSource var2, double var3) {
         this.crop = var1;
         this.seed = var2;
         this.score = var3;
      }
   }

   private static final class SowPlan {
      final SafehouseFarmProductionJob.CropTarget target;
      final SafehouseFarmProductionJob.SowChoice choice;

      SowPlan(SafehouseFarmProductionJob.CropTarget var1, SafehouseFarmProductionJob.SowChoice var2) {
         this.target = var1;
         this.choice = var2;
      }
   }

   private static enum WorkKind {
      HARVEST,
      SOW,
      RECLAIM,
      DIG,
      STORE_RECOVERY,
      RETURN_SEED,
      RETURN_DIG_TOOL;
   }
}
