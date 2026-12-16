package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.safehouse.cooking.RecipeIndex;
import npcfw.tasks.NPCChopTreeExecutor;
import npcfw.tasks.NPCCraftRecipeExecutor;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import se.krka.kahlua.vm.KahluaTable;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoTree;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.objects.ItemBodyLocation;
import zombie.scripting.objects.ItemTag;

public final class SafehouseLumberjackJob {
   private static final String BB_PLAN = "safehouse.lumberjack.plan";
   private static final String BB_RECOVERY_RETRY = "safehouse.lumberjack.recoveryRetry";
   private static final String BB_IDLE_RETRY_AT = "safehouse.lumberjack.idleRetryAt";
   private static final String TASK_SOURCE = "SafehouseLumberjack";
   private static final String SESSION_COMPLETE_TASK = "LUMBERJACK_SESSION_COMPLETE";
   private static final String AXE_ORIGIN_MARKER = "npcfwLumberAxeOrigin";
   private static final String SAW_ORIGIN_MARKER = "npcfwLumberSawOrigin";
   private static final float ARRIVAL_DIST_SQ = 0.42249995F;
   private static final int MAX_MOVE_ATTEMPTS = 2;
   private static final int MAX_TRANSFER_ATTEMPTS = 2;
   private static final int MAX_CHOP_ATTEMPTS = 2;
   private static final int MAX_CRAFT_ATTEMPTS = 2;
   private static final int MAX_PATH_CHECKS = 8;
   private static final int PATH_NODE_BUDGET = 1600;
   private static final float MIN_LOG_STORAGE_CAPACITY = 9.0F;
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long FAILED_TREE_COOLDOWN_MS = 15000L;
   private static final long HOUSEKEEPING_INTERVAL_MS = 5000L;
   private static final long RETRY_POLL_MS = 1000L;
   private static final long IDLE_POLL_MS = 3000L;
   private static final long EMPTY_AREA_POLL_MS = 5000L;
   private static final int AXE_BACK_SLOT = 1;
   private static final String AXE_BACK_LOCATION = "Big Weapon On Back";
   private static final String AXE_BACK_WITH_BAG_LOCATION = "Big Weapon On Back with Bag";
   private static final int[] WORK_DX = new int[]{1, -1, 0, 0};
   private static final int[] WORK_DY = new int[]{0, 0, 1, -1};
   private static final HashMap<String, SafehouseLumberjackJob.Reservation> RESERVATIONS = new HashMap<>();
   private static final HashMap<String, Long> FAILED_TREES = new HashMap<>();
   private static long lastHousekeepingMs;
   private static CraftRecipe cachedSawLogsRecipe;

   private SafehouseLumberjackJob() {
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      FAILED_TREES.clear();
      lastHousekeepingMs = 0L;
      cachedSawLogsRecipe = null;
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      return var0 != null && plan(var0) != null;
   }

   public static boolean hasCleanupRuntimeWork(IsoNPC var0) {
      SafehouseLumberjackJob.LumberPlan var1 = plan(var0);
      return var1 != null && var1.cleanupOnly;
   }

   public static void ensureBorrowedAxeRecovery(IsoNPC var0) {
      if (var0 != null && !var0.isDead() && plan(var0) == null) {
         long var1 = System.currentTimeMillis();
         Object var3 = var0.getBlackboard().get("safehouse.lumberjack.recoveryRetry");
         if (!(var3 instanceof Number) || ((Number)var3).longValue() <= var1) {
            var0.getBlackboard().set("safehouse.lumberjack.recoveryRetry", var1 + 1000L);
            SafehouseLumberjackJob.LumberPlan var4 = recoverMarkedBorrowedAxe(var0, var1);
            if (var4 == null) {
               var4 = recoverMarkedBorrowedSaw(var0, var1);
            }

            if (var4 != null) {
               var0.getBlackboard().remove("safehouse.lumberjack.recoveryRetry");
            }
         }
      }
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         long var3 = System.currentTimeMillis();
         housekeep(var3);
         SafehouseLumberjackJob.LumberPlan var5 = plan(var0);
         boolean var6 = NPCManager.isBaseResident(var0.getNPCData()) && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.LUMBERJACK;
         if (var0.isDead()) {
            SafehouseWorkRestController.cancel(var0, false);
            cancel(var0);
            setTask(var0, "IDLE");
            return false;
         } else {
            if (var5 != null && !var6 && !var5.cleanupOnly) {
               requestJobChangeCleanup(var0);
               var5 = plan(var0);
            }

            if (!var2 && var0.getVehicle() == null && !var0.isAsleep()) {
               boolean var7 = SafehouseWorkRestController.shouldBegin(var0);
               if (var7 && var5 != null) {
                  pause(var0, var5);
               }

               if (var7 || SafehouseWorkRestController.isActive(var0)) {
                  if (var5 != null) {
                     renew(var0, var5, var3);
                  }

                  if (SafehouseWorkRestController.tick(var0, "LUMBERJACK_RESTING")) {
                     return true;
                  }
               }

               if (var5 != null) {
                  if (var6 && !var5.cleanupOnly) {
                     requestStopWhenAreaCloses(var5, SafehouseManager.getInstance().getBaseForNPC(var0));
                  }

                  renew(var0, var5, var3);
                  return tickPlan(var0, var5);
               } else if (!var6) {
                  return false;
               } else {
                  FactionBase var8 = SafehouseManager.getInstance().getBaseForNPC(var0);
                  if (var8 == null || var8.lumberArea == null) {
                     setTask(var0, "LUMBER_AREA_NOT_SET");
                     return false;
                  } else if (!var8.lumberArea.enabled) {
                     setTask(var0, "LUMBER_AREA_DISABLED");
                     return false;
                  } else if (idleRetryPending(var0, var3)) {
                     return false;
                  } else {
                     boolean var9 = var8.lumberArea.sawLogs;
                     LumberStockpile.TargetGate var10 = LumberStockpile.targetGate(var8, var9);
                     if (var10.reached) {
                        deferIdlePoll(var0, var9 ? "LUMBER_PLANK_TARGET_REACHED" : "LUMBER_LOG_TARGET_REACHED", var3, 3000L);
                        return false;
                     } else {
                        CraftRecipe var11 = null;
                        SafehouseLumberjackJob.SawSource var12 = null;
                        if (var9) {
                           var11 = findSawLogsRecipe();
                           if (var11 == null) {
                              deferIdlePoll(var0, "SAW_LOG_RECIPE_UNAVAILABLE", var3, 5000L);
                              return false;
                           }

                           var12 = findSawSource(var0, var8, var3);
                           if (var12 == null) {
                              deferIdlePoll(var0, "NEEDS_SAW_IN_TOOL_STORAGE", var3, 3000L);
                              return false;
                           }

                           SafehouseLumberjackJob.LumberPlan var13 = chooseStoredLogPlan(
                              var0, var8, var12, var11, var3, var0.getPrimaryHandItem(), var0.getSecondaryHandItem(), 0, 0, 0
                           );
                           if (var13 != null) {
                              if (!reserve(var0, var13, var3)) {
                                 deferIdlePoll(var0, "LUMBER_RESOURCE_RESERVED", var3, 1000L);
                                 return false;
                              }

                              clearIdlePoll(var0);
                              activatePlan(var0, var13);
                              DebugLog.log("[NPCFW] Lumberjack reserved stored log " + var13.storedLogReservationKey + " for " + ownerKey(var0));
                              return true;
                           }
                        }

                        SafehouseLumberjackJob.AxeSource var17 = findAxeSource(var0, var8, var3);
                        if (var17 == null) {
                           deferIdlePoll(var0, "NEEDS_AXE_IN_TOOL_STORAGE", var3, 3000L);
                           return false;
                        } else {
                           FactionBase.StorageAssignment var14 = findWoodStorage(var0, var8);
                           if (var14 == null) {
                              var14 = findWoodStorageAnchor(var0, var8, null);
                           }

                           if (var14 == null && !LumberStockpile.hasUsableConfiguredDropSite(var8)) {
                              deferIdlePoll(
                                 var0, LumberStockpile.hasConfiguredDropSite(var8) ? "LUMBER_DROPSITE_UNAVAILABLE" : "NEEDS_WOOD_DESTINATION", var3, 3000L
                              );
                              return false;
                           } else {
                              LumberAreaScanner.ScanResult var15 = LumberAreaScanner.getInstance().scan(var8);
                              if (var15.loadedTiles > 0 && (var15.complete || var15.totalTrees > 0)) {
                                 SafehouseLumberjackJob.LumberPlan var16 = choosePlan(var0, var15, var17, var12, var11, var9, var14, var3);
                                 if (var16 == null) {
                                    deferIdlePoll(var0, var15.totalTrees > 0 ? "NO_REACHABLE_TREE" : "NO_TREE_IN_LUMBER_AREA", var3, 5000L);
                                    return false;
                                 } else if (!reserve(var0, var16, var3)) {
                                    deferIdlePoll(var0, "LUMBER_RESOURCE_RESERVED", var3, 1000L);
                                    return false;
                                 } else {
                                    clearIdlePoll(var0);
                                    activatePlan(var0, var16);
                                    DebugLog.log(
                                       "[NPCFW] Lumberjack reserved tree "
                                          + var16.treeKey
                                          + (var16.borrowedAxe ? " and borrowed axe" : " with carried axe")
                                          + (var16.borrowedSaw ? " and borrowed saw" : "")
                                          + " for "
                                          + ownerKey(var0)
                                    );
                                    return true;
                                 }
                              } else {
                                 deferIdlePoll(var0, "LUMBER_AREA_NOT_LOADED", var3, 5000L);
                                 return false;
                              }
                           }
                        }
                     }
                  }
               }
            } else {
               SafehouseWorkRestController.cancel(var0, true);
               if (var5 != null) {
                  renew(var0, var5, var3);
                  pause(var0, var5);
                  setTask(var0, var2 ? "LUMBERJACK_PAUSED_THREAT" : "LUMBERJACK_PAUSED");
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static void cancel(IsoNPC var0) {
      if (var0 != null) {
         SafehouseWorkRestController.cancel(var0, true);
         SafehouseLumberjackJob.LumberPlan var1 = plan(var0);
         if (var1 != null) {
            release(var0, var1);
            restoreHands(var0, var1);
         }

         var0.getBlackboard().remove("safehouse.lumberjack.plan");
         if (var0.getTaskRunner() != null) {
            var0.getTaskRunner().reset(var0);
         }
      }
   }

   public static boolean requestJobChangeCleanup(IsoNPC var0) {
      SafehouseLumberjackJob.LumberPlan var1 = plan(var0);
      if (var0 != null && var1 != null) {
         pause(var0, var1);
         var1.cleanupOnly = true;
         var1.stopAfterTree = true;
         var1.stopTask = "LUMBERJACK_JOB_CHANGED";
         var1.finalTask = var1.stopTask;
         if (!var1.processingOnly && resolveTree(var1) == null) {
            discoverDroppedLogs(var1);
         }

         var1.sawingBlocked = true;
         if (nextCarriedMaterial(var0, var1) != null) {
            var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
            setTask(var0, "DELIVERING_LOGS_BEFORE_JOB_CHANGE");
         } else if (!var1.processingOnly && nextWorldLog(var1) != null) {
            var1.setPhase(SafehouseLumberjackJob.Phase.COLLECT_LOGS);
            setTask(var0, "COLLECTING_LOGS_BEFORE_JOB_CHANGE");
         } else {
            beginFinish(var0, var1);
         }

         return hasActiveRuntimeWork(var0);
      } else {
         return false;
      }
   }

   public static void pauseForExternalAction(IsoNPC var0, String var1) {
      SafehouseLumberjackJob.LumberPlan var2 = plan(var0);
      if (var0 != null && var2 != null) {
         renew(var0, var2, System.currentTimeMillis());
         if (var2.pendingTask != null) {
            pause(var0, var2);
         }

         setTask(var0, var1 != null ? var1 : "LUMBERJACK_PAUSED");
      }
   }

   private static boolean tickPlan(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      switch (var1.phase) {
         case FETCH_AXE_MOVE:
            return tickFetchAxeMove(var0, var1);
         case FETCH_AXE_TRANSFER:
            return tickFetchAxeTransfer(var0, var1);
         case FETCH_SAW_MOVE:
            return tickFetchSawMove(var0, var1);
         case FETCH_SAW_TRANSFER:
            return tickFetchSawTransfer(var0, var1);
         case FETCH_STORED_LOG_MOVE:
            return tickFetchStoredLogMove(var0, var1);
         case FETCH_STORED_LOG_TRANSFER:
            return tickFetchStoredLogTransfer(var0, var1);
         case MOVE_TREE:
            return tickMoveTree(var0, var1);
         case CHOP:
            return tickChop(var0, var1);
         case COLLECT_LOGS:
            return tickCollectLogs(var0, var1);
         case SAW_LOGS:
            return tickSawLogs(var0, var1);
         case MOVE_LOG_STORAGE:
            return tickMoveLogStorage(var0, var1);
         case STORE_LOGS:
            return tickStoreLogs(var0, var1);
         case SELECT_NEXT_TREE:
            return tickSelectNextTree(var0, var1);
         case RETURN_AXE_MOVE:
            return tickReturnAxeMove(var0, var1);
         case RETURN_AXE_TRANSFER:
            return tickReturnAxeTransfer(var0, var1);
         case RETURN_SAW_MOVE:
            return tickReturnSawMove(var0, var1);
         case RETURN_SAW_TRANSFER:
            return tickReturnSawTransfer(var0, var1);
         default:
            beginFinish(var0, var1);
            return false;
      }
   }

   private static boolean tickFetchAxeMove(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (isCarried(var0, var1.axe)) {
         markBorrowedAxe(var1);
         afterAxeReady(var0, var1);
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.axeStorage);
         if (var2 == null || !var2.contains(var1.axe)) {
            return fail(var0, var1, "NEEDS_AXE_IN_TOOL_STORAGE", "borrowed axe disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_AXE_TRANSFER);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.axeStorage), "FETCHING_AXE");
         }
      }
   }

   private static boolean tickFetchAxeTransfer(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (isCarried(var0, var1.axe)) {
         markBorrowedAxe(var1);
         afterAxeReady(var0, var1);
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.transferAttempts > 2) {
               return fail(var0, var1, "NEEDS_AXE_IN_TOOL_STORAGE", "axe transfer failed");
            }
         }

         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.axeStorage);
         if (var2 != null && var2.contains(var1.axe) && NPCContainerAccess.canReachContainer(var0, var2)) {
            NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.axe, var2);
            var0.getTaskRunner().addTask(var0, var3);
            var1.pendingTask = var3;
            var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
            setTask(var0, "TAKING_AXE");
            return true;
         } else {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_AXE_MOVE);
            return true;
         }
      }
   }

   private static boolean tickFetchSawMove(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (isCarried(var0, var1.saw)) {
         markBorrowedSaw(var1);
         afterSawReady(var0, var1);
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.sawStorage);
         if (var2 == null || !var2.contains(var1.saw)) {
            return fail(var0, var1, "NEEDS_SAW_IN_TOOL_STORAGE", "borrowed saw disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_SAW_TRANSFER);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.sawStorage), "FETCHING_SAW");
         }
      }
   }

   private static boolean tickFetchSawTransfer(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (isCarried(var0, var1.saw)) {
         markBorrowedSaw(var1);
         afterSawReady(var0, var1);
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.transferAttempts > 2) {
               return fail(var0, var1, "NEEDS_SAW_IN_TOOL_STORAGE", "saw transfer failed");
            }
         }

         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.sawStorage);
         if (var2 != null && var2.contains(var1.saw) && NPCContainerAccess.canReachContainer(var0, var2)) {
            NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.saw, var2);
            var0.getTaskRunner().addTask(var0, var3);
            var1.pendingTask = var3;
            var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
            setTask(var0, "TAKING_SAW");
            return true;
         } else {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_SAW_MOVE);
            return true;
         }
      }
   }

   private static boolean tickFetchStoredLogMove(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (isCarried(var0, var1.storedLog)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.SAW_LOGS);
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.logSourceStorage);
         if (var2 == null || !var2.contains(var1.storedLog)) {
            return fail(var0, var1, "STORED_LOG_UNAVAILABLE", "stored log disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_STORED_LOG_TRANSFER);
            return true;
         } else {
            return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.logSourceStorage), "FETCHING_STORED_LOG");
         }
      }
   }

   private static boolean tickFetchStoredLogTransfer(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (isCarried(var0, var1.storedLog)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.SAW_LOGS);
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.transferAttempts > 2) {
               return fail(var0, var1, "STORED_LOG_UNAVAILABLE", "stored log transfer failed");
            }
         }

         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.logSourceStorage);
         if (var2 != null && var2.contains(var1.storedLog) && NPCContainerAccess.canReachContainer(var0, var2)) {
            if (!var0.getInventory().hasRoomFor(var0, var1.storedLog)) {
               return fail(var0, var1, "LOG_TOO_HEAVY", "NPC cannot carry stored log");
            } else {
               NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.storedLog, var2);
               var0.getTaskRunner().addTask(var0, var3);
               var1.pendingTask = var3;
               var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
               setTask(var0, "TAKING_STORED_LOG");
               return true;
            }
         } else {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_STORED_LOG_MOVE);
            return true;
         }
      }
   }

   private static void afterAxeReady(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1.sawLogs && !isCarried(var0, var1.saw)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_SAW_MOVE);
         setTask(var0, "FETCHING_SAW");
      } else {
         if (var1.sawLogs) {
            markBorrowedSaw(var1);
         }

         var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_TREE);
         equipAxe(var0, var1);
         setTask(var0, "MOVING_TO_TREE");
      }
   }

   private static void afterSawReady(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1.processingOnly) {
         if (isCarried(var0, var1.storedLog)) {
            var1.setPhase(SafehouseLumberjackJob.Phase.SAW_LOGS);
            setTask(var0, "SAWING_LOGS");
         } else {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_STORED_LOG_MOVE);
            setTask(var0, "FETCHING_STORED_LOG");
         }
      } else {
         var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_TREE);
         equipAxe(var0, var1);
         setTask(var0, "MOVING_TO_TREE");
      }
   }

   private static boolean tickMoveTree(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      IsoTree var2 = resolveTree(var1);
      if (var2 == null) {
         return fail(var0, var1, "LUMBERJACK_RETRYING", "tree disappeared before chopping");
      } else if (!isUsableAxe(var0, var1.axe)) {
         return fail(var0, var1, "NEEDS_AXE_IN_TOOL_STORAGE", "axe missing or broken before chopping");
      } else if (NPCMoveTargets.isAtPoint(var0, var1.workPoint, 0.42249995F)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.CHOP);
         equipAxe(var0, var1);
         return true;
      } else {
         equipAxe(var0, var1);
         return ensureMove(var0, var1, var1.workPoint, "MOVING_TO_TREE");
      }
   }

   private static boolean tickChop(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      IsoTree var2 = resolveTree(var1);
      if (var2 == null) {
         discoverDroppedLogs(var1);
         stowAxeForHauling(var0, var1);
         var1.setPhase(SafehouseLumberjackJob.Phase.COLLECT_LOGS);
         LumberAreaScanner.getInstance().invalidate();
         return true;
      } else if (!isUsableAxe(var0, var1.axe)) {
         return fail(var0, var1, "NEEDS_USABLE_AXE", "axe broke while chopping");
      } else if (!NPCMoveTargets.isAtPoint(var0, var1.workPoint, 0.42249995F)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_TREE);
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.chopAttempts > 2) {
               return fail(var0, var1, "LUMBERJACK_RETRYING", "chopping action failed");
            }
         }

         equipAxe(var0, var1);
         NPCTask var3 = NPCChopTreeExecutor.chop(var2, var1.axe);
         var0.getTaskRunner().addTask(var0, var3);
         var1.pendingTask = var3;
         var1.pendingKind = SafehouseLumberjackJob.PendingKind.CHOP;
         setTask(var0, "CHOPPING_TREE 0%");
         return true;
      }
   }

   private static boolean tickCollectLogs(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      stowAxeForHauling(var0, var1);
      if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.transferAttempts > 2) {
               return deferCurrentLog(var0, var1, "pickup action failed");
            }
         }

         InventoryItem var2 = nextWorldLog(var1);
         int var3 = carriedLogCount(var0, var1);
         if (var2 == null) {
            if (var3 > 0) {
               var1.setPhase(var1.sawLogs && !var1.sawingBlocked ? SafehouseLumberjackJob.Phase.SAW_LOGS : SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
            } else {
               resumeDeferredLogsOrComplete(var0, var1);
            }

            return true;
         } else {
            boolean var4 = var0.getInventory().hasRoomFor(var0, var2);
            if (!var4 && var3 > 0) {
               var1.setPhase(var1.sawLogs && !var1.sawingBlocked ? SafehouseLumberjackJob.Phase.SAW_LOGS : SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
               return true;
            } else {
               IsoWorldInventoryObject var5 = worldObject(var2);
               if (var5 == null) {
                  return true;
               } else if (!NPCContainerAccess.canReachWorldItem(var0, var5)) {
                  NPCMoveTargets.Point var7 = NPCContainerAccess.bestWorldItemInteractionPoint(var0, var5);
                  return ensureMove(var0, var1, var7, "MOVING_TO_LOGS");
               } else {
                  NPCTask var6 = NPCItemTransferExecutor.pickupWorld(var5, var2, !var4);
                  var0.getTaskRunner().addTask(var0, var6);
                  var1.pendingTask = var6;
                  var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
                  setTask(var0, "COLLECTING_LOGS " + var3 + "/" + var1.logs.size());
                  return true;
               }
            }
         }
      }
   }

   private static boolean tickSawLogs(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      stowAxeForHauling(var0, var1);
      if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            var1.craftingLog = null;
            if (++var1.craftAttempts > 2) {
               return abandonSawingAndStoreLogs(var0, var1, "SAWING_LOGS_FAILED", "sawing action failed");
            }
         }

         if (!isUsableSaw(var0, var1.saw)) {
            return abandonSawingAndStoreLogs(var0, var1, "NEEDS_USABLE_SAW", "saw missing or broken");
         } else {
            InventoryItem var2 = nextCarriedLog(var0, var1);
            if (var2 != null) {
               if (var1.sawRecipe == null) {
                  return abandonSawingAndStoreLogs(var0, var1, "SAW_LOG_RECIPE_UNAVAILABLE", "SawLogs recipe unavailable");
               } else {
                  ArrayList var3 = new ArrayList();
                  var3.add(var0.getInventory());
                  NPCTask var4 = NPCCraftRecipeExecutor.handcraft(var1.sawRecipe, var2, var3, "SAWING_LOGS");
                  var0.getTaskRunner().addTask(var0, var4);
                  var1.pendingTask = var4;
                  var1.pendingKind = SafehouseLumberjackJob.PendingKind.CRAFT;
                  var1.craftingLog = var2;
                  setTask(var0, "SAWING_LOGS 0%");
                  return true;
               }
            } else {
               if (nextCarriedOutput(var0, var1) != null) {
                  var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
               } else if (!var1.processingOnly && nextWorldLog(var1) != null) {
                  var1.setPhase(SafehouseLumberjackJob.Phase.COLLECT_LOGS);
               } else {
                  completeWork(var0, var1);
               }

               return true;
            }
         }
      }
   }

   private static boolean abandonSawingAndStoreLogs(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, String var2, String var3) {
      DebugLog.log("[NPCFW] Lumberjack stopped sawing at " + var1.workKey() + " (" + var3 + ")");
      var1.sawingBlocked = true;
      var1.stopAfterTree = true;
      var1.stopTask = var2;
      var1.finalTask = var2;
      if (nextCarriedMaterial(var0, var1) != null) {
         var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
      } else {
         beginFinish(var0, var1);
      }

      setTask(var0, var2);
      return hasActiveRuntimeWork(var0);
   }

   private static boolean tickMoveLogStorage(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      stowAxeForHauling(var0, var1);
      if (waitingForRetry(var1)) {
         return true;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            var1.clearMaterialDestination();
         }

         InventoryItem var2 = nextCarriedMaterial(var0, var1);
         if (var2 != null) {
            if (!prepareMaterialDestination(var0, var1, var2)) {
               return waitForRetry(
                  var0,
                  var1,
                  LumberStockpile.hasConfiguredDropSite(SafehouseManager.getInstance().getBaseForNPC(var0))
                     ? "LUMBER_DROPSITE_FULL"
                     : "WOOD_STORAGE_OVERFLOW_FULL"
               );
            } else if (var1.floorPlacement != null) {
               if (LumberStockpile.canReachPlacement(var0, var1.floorPlacement)) {
                  var1.setPhase(SafehouseLumberjackJob.Phase.STORE_LOGS);
                  return true;
               } else {
                  return ensureMove(
                     var0, var1, var1.floorPlacement.interactionPoint, isPlank(var2) ? "DELIVERING_PLANKS_TO_DROPSITE" : "DELIVERING_LOGS_TO_DROPSITE"
                  );
               }
            } else {
               ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.woodStorage);
               if (NPCContainerAccess.canReachContainer(var0, var3)) {
                  var1.setPhase(SafehouseLumberjackJob.Phase.STORE_LOGS);
                  return true;
               } else {
                  return ensureMove(
                     var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.woodStorage), isPlank(var2) ? "DELIVERING_PLANKS" : "DELIVERING_LOGS"
                  );
               }
            }
         } else {
            var1.clearMaterialDestination();
            if (!var1.processingOnly && nextWorldLog(var1) != null) {
               var1.setPhase(SafehouseLumberjackJob.Phase.COLLECT_LOGS);
            } else {
               completeWork(var0, var1);
            }

            return true;
         }
      }
   }

   private static boolean tickStoreLogs(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      stowAxeForHauling(var0, var1);
      if (waitingForRetry(var1)) {
         return true;
      } else {
         reconcileCompletedDelivery(var0, var1);
         InventoryItem var2 = var1.destinationItem;
         boolean var3 = var1.pendingTask != null && var1.pendingKind == SafehouseLumberjackJob.PendingKind.TRANSFER;
         if (!settlePending(var1)) {
            return true;
         } else {
            if (var3 && !var1.pendingFailed && var2 != null && !isCarried(var0, var2)) {
               var1.deliveredMaterials.add(var2);
               LumberStockpile.invalidate();
               var1.clearMaterialDestination();
            }

            if (var1.pendingFailed) {
               var1.pendingFailed = false;
               var1.clearMaterialDestination();
               var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
               return waitForRetry(var0, var1, "LUMBER_OUTPUT_PLACEMENT_RETRYING");
            } else {
               InventoryItem var4 = nextCarriedMaterial(var0, var1);
               if (var4 != null) {
                  if (!prepareMaterialDestination(var0, var1, var4)) {
                     var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
                     return waitForRetry(
                        var0,
                        var1,
                        LumberStockpile.hasConfiguredDropSite(SafehouseManager.getInstance().getBaseForNPC(var0))
                           ? "LUMBER_DROPSITE_FULL"
                           : "WOOD_STORAGE_OVERFLOW_FULL"
                     );
                  } else if (var1.floorPlacement != null) {
                     if (!LumberStockpile.canReachPlacement(var0, var1.floorPlacement)) {
                        var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
                        return true;
                     } else if (!LumberStockpile.canStillPlace(var1.floorPlacement, var4)) {
                        var1.clearMaterialDestination();
                        var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
                        return true;
                     } else {
                        FactionBase var7 = SafehouseManager.getInstance().getBaseForNPC(var0);
                        LumberStockpile.markPlaced(var4, var7);
                        NPCTask var8 = NPCItemTransferExecutor.placeOnFloor(
                           var4,
                           var1.floorPlacement.square,
                           var1.floorPlacement.xOffset,
                           var1.floorPlacement.yOffset,
                           var1.floorPlacement.zOffset,
                           var1.floorPlacement.rotation
                        );
                        var8.setExtra("source", "SafehouseLumberjack");
                        var0.getTaskRunner().addTask(var0, var8);
                        var1.pendingTask = var8;
                        var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
                        setTask(var0, isPlank(var4) ? "PLACING_PLANKS_AT_DROPSITE" : "PLACING_LOGS_AT_DROPSITE");
                        return true;
                     }
                  } else {
                     ItemContainer var5 = SafehouseStorageAccess.resolveStorage(var1.woodStorage);
                     if (var5 == null || !NPCContainerAccess.canReachContainer(var0, var5)) {
                        var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
                        return true;
                     } else if (!SafehouseStorageAccess.storageCanAccept(var5, var4, var0)) {
                        var1.clearMaterialDestination();
                        var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE);
                        return true;
                     } else {
                        NPCTask var6 = NPCItemTransferExecutor.storeInContainer(var4, var5);
                        var0.getTaskRunner().addTask(var0, var6);
                        var1.pendingTask = var6;
                        var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
                        setTask(var0, isPlank(var4) ? "STORING_PLANKS" : "STORING_LOGS");
                        return true;
                     }
                  }
               } else {
                  var1.clearMaterialDestination();
                  if (!var1.processingOnly && nextWorldLog(var1) != null) {
                     var1.setPhase(SafehouseLumberjackJob.Phase.COLLECT_LOGS);
                  } else {
                     completeWork(var0, var1);
                  }

                  return true;
               }
            }
         }
      }
   }

   private static boolean prepareMaterialDestination(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, InventoryItem var2) {
      if (var0 != null && var1 != null && var2 != null) {
         FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var3 == null) {
            return false;
         } else {
            if (var1.destinationItem != var2) {
               var1.clearMaterialDestination();
               var1.destinationItem = var2;
            }

            if (LumberStockpile.hasConfiguredDropSite(var3)) {
               if (LumberStockpile.canStillPlace(var1.floorPlacement, var2)) {
                  return true;
               }

               LumberStockpile.Placement var4 = LumberStockpile.findDropSitePlacement(var0, var3, var2);
               if (var4 != null) {
                  var1.floorPlacement = var4;
                  return true;
               }
            }

            ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var1.woodStorage);
            if (var6 == null || !SafehouseStorageAccess.storageCanAccept(var6, var2, var0)) {
               FactionBase.StorageAssignment var5 = findWoodStorage(var0, var3, var2, null);
               if (var5 == null) {
                  var5 = findWoodStorageAnchor(var0, var3, null);
               }

               var1.woodStorage = var5;
               var6 = SafehouseStorageAccess.resolveStorage(var5);
            }

            if (var6 != null && SafehouseStorageAccess.storageCanAccept(var6, var2, var0)) {
               var1.floorPlacement = null;
               return true;
            } else if (LumberStockpile.canStillPlace(var1.floorPlacement, var2)) {
               return true;
            } else {
               var1.floorPlacement = null;
               if (var1.woodStorage != null) {
                  LumberStockpile.Placement var7 = LumberStockpile.findStorageOverflowPlacement(var0, var1.woodStorage, var2);
                  if (var7 != null) {
                     var1.floorPlacement = var7;
                     return true;
                  }
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tickSelectNextTree(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1.stopAfterTree) {
         var1.finalTask = var1.stopTask;
         beginFinish(var0, var1);
         return hasActiveRuntimeWork(var0);
      } else {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var2 == null || var2.lumberArea == null) {
            var1.finalTask = "LUMBER_AREA_NOT_SET";
            beginFinish(var0, var1);
            return hasActiveRuntimeWork(var0);
         } else if (!var2.lumberArea.enabled) {
            var1.finalTask = "LUMBER_AREA_DISABLED";
            beginFinish(var0, var1);
            return hasActiveRuntimeWork(var0);
         } else if (var2.lumberArea.sawLogs != var1.sawLogs) {
            var1.finalTask = "LUMBER_OUTPUT_CHANGED";
            beginFinish(var0, var1);
            return hasActiveRuntimeWork(var0);
         } else {
            LumberStockpile.TargetGate var3 = LumberStockpile.targetGate(var2, var1.sawLogs);
            if (var3.reached) {
               var1.finalTask = var1.sawLogs ? "LUMBER_PLANK_TARGET_REACHED" : "LUMBER_LOG_TARGET_REACHED";
               beginFinish(var0, var1);
               return hasActiveRuntimeWork(var0);
            } else if (var1.sawLogs && !isUsableSaw(var0, var1.saw)) {
               var1.finalTask = "NEEDS_USABLE_SAW";
               beginFinish(var0, var1);
               return hasActiveRuntimeWork(var0);
            } else {
               long var4 = System.currentTimeMillis();
               if (var1.processingOnly) {
                  SafehouseLumberjackJob.SawSource var11 = var1.borrowedSaw
                     ? SafehouseLumberjackJob.SawSource.borrowed(var1.saw, var1.sawStorage, var1.sawReservationKey)
                     : SafehouseLumberjackJob.SawSource.carried(var1.saw);
                  SafehouseLumberjackJob.LumberPlan var12 = chooseStoredLogPlan(
                     var0,
                     var2,
                     var11,
                     var1.sawRecipe,
                     var4,
                     var1.previousPrimary,
                     var1.previousSecondary,
                     var1.completedTrees,
                     var1.totalLogsStored,
                     var1.totalPlanksStored
                  );
                  if (var12 == null) {
                     var1.finalTask = "LUMBERJACK_SESSION_COMPLETE";
                     beginFinish(var0, var1);
                     return hasActiveRuntimeWork(var0);
                  } else if (!reserve(var0, var12, var4)) {
                     var1.finalTask = "LUMBER_RESOURCE_RESERVED";
                     beginFinish(var0, var1);
                     return hasActiveRuntimeWork(var0);
                  } else {
                     releaseWorkReservation(var0, var1);
                     activatePlan(var0, var12);
                     setTask(var0, "FETCHING_STORED_LOG");
                     return true;
                  }
               } else if (!isUsableAxe(var0, var1.axe)) {
                  var1.finalTask = "NEEDS_USABLE_AXE";
                  beginFinish(var0, var1);
                  return hasActiveRuntimeWork(var0);
               } else {
                  FactionBase.StorageAssignment var6 = findWoodStorage(var0, var2);
                  if (var6 == null) {
                     var6 = findWoodStorageAnchor(var0, var2, null);
                  }

                  if (var6 == null && !LumberStockpile.hasUsableConfiguredDropSite(var2)) {
                     var1.finalTask = LumberStockpile.hasConfiguredDropSite(var2) ? "LUMBER_DROPSITE_UNAVAILABLE" : "NEEDS_WOOD_DESTINATION";
                     beginFinish(var0, var1);
                     return hasActiveRuntimeWork(var0);
                  } else {
                     LumberAreaScanner.ScanResult var7 = LumberAreaScanner.getInstance().scan(var2);
                     if (var7.loadedTiles > 0 && (var7.complete || var7.totalTrees > 0)) {
                        SafehouseLumberjackJob.AxeSource var8 = var1.borrowedAxe
                           ? SafehouseLumberjackJob.AxeSource.borrowed(var1.axe, var1.axeStorage, var1.axeReservationKey)
                           : SafehouseLumberjackJob.AxeSource.carried(var1.axe);
                        SafehouseLumberjackJob.SawSource var9 = var1.sawLogs
                           ? (
                              var1.borrowedSaw
                                 ? SafehouseLumberjackJob.SawSource.borrowed(var1.saw, var1.sawStorage, var1.sawReservationKey)
                                 : SafehouseLumberjackJob.SawSource.carried(var1.saw)
                           )
                           : null;
                        SafehouseLumberjackJob.LumberPlan var10 = choosePlan(
                           var0,
                           var7,
                           var8,
                           var9,
                           var1.sawRecipe,
                           var1.sawLogs,
                           var6,
                           var4,
                           var1.previousPrimary,
                           var1.previousSecondary,
                           var1.completedTrees,
                           var1.totalLogsStored,
                           var1.totalPlanksStored
                        );
                        if (var10 == null) {
                           var1.finalTask = var7.totalTrees > 0 ? "NO_REACHABLE_TREE" : "NO_TREE_IN_LUMBER_AREA";
                           beginFinish(var0, var1);
                           return hasActiveRuntimeWork(var0);
                        } else if (!reserve(var0, var10, var4)) {
                           var1.finalTask = "LUMBER_RESOURCE_RESERVED";
                           beginFinish(var0, var1);
                           return hasActiveRuntimeWork(var0);
                        } else {
                           releaseWorkReservation(var0, var1);
                           activatePlan(var0, var10);
                           DebugLog.log("[NPCFW] Lumberjack continuing session with tree " + var10.treeKey + " for " + ownerKey(var0));
                           return true;
                        }
                     } else {
                        var1.finalTask = "LUMBER_AREA_NOT_LOADED";
                        beginFinish(var0, var1);
                        return hasActiveRuntimeWork(var0);
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean tickReturnAxeMove(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (waitingForRetry(var1)) {
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.axeStorage);
         if (var2 != null && var2.contains(var1.axe)) {
            clearBorrowedAxeMarker(var1.axe);
            finish(var0, var1);
            return false;
         } else if (!isCarried(var0, var1.axe)) {
            var1.finalTask = "AXE_RETURN_FAILED";
            finish(var0, var1);
            return false;
         } else {
            restoreHands(var0, var1);
            if (var2 == null || !SafehouseStorageAccess.storageCanAccept(var2, var1.axe, var0)) {
               FactionBase.StorageAssignment var3 = findAxeReturnStorage(
                  var0, SafehouseManager.getInstance().getBaseForNPC(var0), var1.axe, SafehouseStorageAccess.storageKey(var1.axeStorage)
               );
               if (var3 == null) {
                  return waitForRetry(var0, var1, "AXE_STORAGE_UNAVAILABLE");
               }

               var1.axeStorage = var3;
               markBorrowedAxe(var1);
               var2 = SafehouseStorageAccess.resolveStorage(var3);
            }

            if (NPCContainerAccess.canReachContainer(var0, var2)) {
               var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_AXE_TRANSFER);
               return true;
            } else {
               return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.axeStorage), "RETURNING_AXE");
            }
         }
      }
   }

   private static boolean tickReturnAxeTransfer(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (waitingForRetry(var1)) {
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.axeStorage);
         if (var2 != null && var2.contains(var1.axe)) {
            clearBorrowedAxeMarker(var1.axe);
            finish(var0, var1);
            return false;
         } else if (!settlePending(var1)) {
            return true;
         } else {
            if (var1.pendingFailed) {
               var1.pendingFailed = false;
               if (++var1.transferAttempts > 2) {
                  var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_AXE_MOVE);
                  return waitForRetry(var0, var1, "AXE_RETURN_RETRYING");
               }
            }

            if (var2 != null && NPCContainerAccess.canReachContainer(var0, var2) && SafehouseStorageAccess.storageCanAccept(var2, var1.axe, var0)) {
               restoreHands(var0, var1);
               NPCTask var3 = NPCItemTransferExecutor.storeInContainer(var1.axe, var2);
               var0.getTaskRunner().addTask(var0, var3);
               var1.pendingTask = var3;
               var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
               setTask(var0, "RETURNING_AXE");
               return true;
            } else {
               var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_AXE_MOVE);
               return true;
            }
         }
      }
   }

   private static boolean tickReturnSawMove(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (waitingForRetry(var1)) {
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.sawStorage);
         if (var2 != null && var2.contains(var1.saw)) {
            clearBorrowedSawMarker(var1.saw);
            continueFinishAfterSaw(var0, var1);
            return hasActiveRuntimeWork(var0);
         } else if (!isCarried(var0, var1.saw)) {
            var1.finalTask = "SAW_RETURN_FAILED";
            continueFinishAfterSaw(var0, var1);
            return hasActiveRuntimeWork(var0);
         } else {
            restoreHands(var0, var1);
            if (var2 == null || !SafehouseStorageAccess.storageCanAccept(var2, var1.saw, var0)) {
               FactionBase.StorageAssignment var3 = findSawReturnStorage(
                  var0, SafehouseManager.getInstance().getBaseForNPC(var0), var1.saw, SafehouseStorageAccess.storageKey(var1.sawStorage)
               );
               if (var3 == null) {
                  return waitForRetry(var0, var1, "SAW_STORAGE_UNAVAILABLE");
               }

               var1.sawStorage = var3;
               markBorrowedSaw(var1);
               var2 = SafehouseStorageAccess.resolveStorage(var3);
            }

            if (NPCContainerAccess.canReachContainer(var0, var2)) {
               var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_SAW_TRANSFER);
               return true;
            } else {
               return ensureMove(var0, var1, SafehouseStorageAccess.reachableStoragePoint(var0, var1.sawStorage), "RETURNING_SAW");
            }
         }
      }
   }

   private static boolean tickReturnSawTransfer(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (waitingForRetry(var1)) {
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.sawStorage);
         if (var2 != null && var2.contains(var1.saw)) {
            clearBorrowedSawMarker(var1.saw);
            continueFinishAfterSaw(var0, var1);
            return hasActiveRuntimeWork(var0);
         } else if (!settlePending(var1)) {
            return true;
         } else {
            if (var1.pendingFailed) {
               var1.pendingFailed = false;
               if (++var1.transferAttempts > 2) {
                  var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_SAW_MOVE);
                  return waitForRetry(var0, var1, "SAW_RETURN_RETRYING");
               }
            }

            if (var2 != null && NPCContainerAccess.canReachContainer(var0, var2) && SafehouseStorageAccess.storageCanAccept(var2, var1.saw, var0)) {
               restoreHands(var0, var1);
               NPCTask var3 = NPCItemTransferExecutor.storeInContainer(var1.saw, var2);
               var0.getTaskRunner().addTask(var0, var3);
               var1.pendingTask = var3;
               var1.pendingKind = SafehouseLumberjackJob.PendingKind.TRANSFER;
               setTask(var0, "RETURNING_SAW");
               return true;
            } else {
               var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_SAW_MOVE);
               return true;
            }
         }
      }
   }

   private static boolean waitingForRetry(SafehouseLumberjackJob.LumberPlan var0) {
      return var0 != null && var0.retryAfterMs > System.currentTimeMillis();
   }

   private static boolean waitForRetry(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, String var2) {
      var1.retryAfterMs = System.currentTimeMillis() + 1000L;
      setTask(var0, var2);
      return true;
   }

   private static void beginFinish(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      restoreHands(var0, var1);
      if (var1.borrowedSaw && isCarried(var0, var1.saw)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_SAW_MOVE);
         setTask(var0, "RETURNING_SAW");
      } else if (var1.borrowedAxe && isCarried(var0, var1.axe)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_AXE_MOVE);
         setTask(var0, "RETURNING_AXE");
      } else {
         finish(var0, var1);
      }
   }

   private static void continueFinishAfterSaw(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1.borrowedAxe && isCarried(var0, var1.axe)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.RETURN_AXE_MOVE);
         setTask(var0, "RETURNING_AXE");
      } else {
         finish(var0, var1);
      }
   }

   private static void completeWork(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (!var1.processingOnly && !var1.deferredLogs.isEmpty() && var1.deferredRetryPasses < 1) {
         var1.deferredRetryPasses++;
         var1.deferredLogs.clear();
         var1.moveAttempts = 0;
         var1.transferAttempts = 0;
         var1.setPhase(SafehouseLumberjackJob.Phase.COLLECT_LOGS);
         setTask(var0, "RETRYING_DEFERRED_LOGS");
      } else {
         restoreHands(var0, var1);
         LumberStockpile.invalidate();
         if (var1.processingOnly) {
            var1.totalPlanksStored = var1.totalPlanksStored + var1.outputs.size();
            DebugLog.log(
               "[NPCFW] Lumberjack processed stored log "
                  + var1.storedLogReservationKey
                  + "; planks stored="
                  + var1.outputs.size()
                  + "; session planks="
                  + var1.totalPlanksStored
                  + " for "
                  + ownerKey(var0)
            );
         } else {
            var1.completedTrees++;
            int var2 = remainingWorldLogCount(var1);
            int var3 = var1.sawLogs ? 0 : Math.max(0, var1.logs.size() - var2);
            var1.totalLogsStored += var3;
            var1.totalPlanksStored = var1.totalPlanksStored + var1.outputs.size();
            DebugLog.log(
               "[NPCFW] Lumberjack completed tree "
                  + var1.treeKey
                  + (var1.sawLogs ? "; logs sawn=" + var1.processedLogs + "; planks stored=" + var1.outputs.size() : "; tree logs stored=" + var3)
                  + (var2 > 0 ? "; unreachable logs left=" + var2 : "")
                  + "; session trees="
                  + var1.completedTrees
                  + " for "
                  + ownerKey(var0)
            );
         }

         var1.setPhase(SafehouseLumberjackJob.Phase.SELECT_NEXT_TREE);
         setTask(var0, var1.processingOnly ? "SELECTING_NEXT_LOG" : "SELECTING_NEXT_TREE");
      }
   }

   private static void resumeDeferredLogsOrComplete(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      completeWork(var0, var1);
   }

   private static void requestStopWhenAreaCloses(SafehouseLumberjackJob.LumberPlan var0, FactionBase var1) {
      if (var0 != null && !var0.stopAfterTree) {
         if (var1 == null || var1.lumberArea == null) {
            var0.requestStop("LUMBER_AREA_NOT_SET");
         } else if (!var1.lumberArea.enabled) {
            var0.requestStop("LUMBER_AREA_DISABLED");
         } else if (var1.lumberArea.sawLogs != var0.sawLogs) {
            var0.requestStop("LUMBER_OUTPUT_CHANGED");
         }
      }
   }

   private static boolean ensureMove(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, NPCMoveTargets.Point var2, String var3) {
      if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (var1.moveAttempts >= 2) {
               if (retryMaterialDelivery(var0, var1)) {
                  return true;
               }

               if (var1.phase == SafehouseLumberjackJob.Phase.COLLECT_LOGS) {
                  return deferCurrentLog(var0, var1, "movement failed");
               }

               return fail(var0, var1, var3 + "_BLOCKED", "movement failed during " + var1.phase);
            }
         }

         if (var1.moveAttempts >= 2) {
            if (retryMaterialDelivery(var0, var1)) {
               return true;
            } else {
               return var1.phase == SafehouseLumberjackJob.Phase.COLLECT_LOGS
                  ? deferCurrentLog(var0, var1, "movement ended off target")
                  : fail(var0, var1, var3 + "_BLOCKED", "movement ended off target during " + var1.phase);
            }
         } else if (var2 == null) {
            if (retryMaterialDelivery(var0, var1)) {
               return true;
            } else {
               return var1.phase == SafehouseLumberjackJob.Phase.COLLECT_LOGS
                  ? deferCurrentLog(var0, var1, "no reachable interaction point")
                  : fail(var0, var1, var3 + "_BLOCKED", "no interaction point during " + var1.phase);
            }
         } else {
            NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseLumberjack");
            NPCMoveTargets.markWalkOnly(var4);
            var0.getTaskRunner().addTask(var0, var4);
            var1.pendingTask = var4;
            var1.pendingKind = SafehouseLumberjackJob.PendingKind.MOVE;
            var1.moveAttempts++;
            setTask(var0, var3);
            return true;
         }
      }
   }

   private static boolean retryMaterialDelivery(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      InventoryItem var2 = nextCarriedMaterial(var0, var1);
      if (var1.phase == SafehouseLumberjackJob.Phase.MOVE_LOG_STORAGE && var2 != null) {
         var1.clearMaterialDestination();
         var1.moveAttempts = 0;
         return waitForRetry(var0, var1, isPlank(var2) ? "DELIVERING_PLANKS" : "DELIVERING_LOGS");
      } else {
         return false;
      }
   }

   private static boolean deferCurrentLog(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, String var2) {
      InventoryItem var3 = nextWorldLog(var1);
      if (var3 == null) {
         return true;
      } else {
         var1.deferredLogs.add(var3);
         var1.pendingTask = null;
         var1.pendingKind = null;
         var1.pendingFailed = false;
         var1.moveAttempts = 0;
         var1.transferAttempts = 0;
         setTask(var0, "DEFERRED_UNREACHABLE_LOG");
         DebugLog.log("[NPCFW] Lumberjack deferred one log at " + var1.treeKey + " (" + var2 + ")");
         return true;
      }
   }

   private static boolean settlePending(SafehouseLumberjackJob.LumberPlan var0) {
      if (var0.pendingTask == null) {
         return true;
      } else if (var0.pendingTask.isActive()) {
         return false;
      } else {
         var0.pendingFailed = var0.pendingTask.status != NPCTask.Status.COMPLETED;
         if (!var0.pendingFailed) {
            if (var0.pendingKind == SafehouseLumberjackJob.PendingKind.TRANSFER) {
               var0.moveAttempts = 0;
               var0.transferAttempts = 0;
            } else if (var0.pendingKind == SafehouseLumberjackJob.PendingKind.CHOP) {
               var0.moveAttempts = 0;
               var0.chopAttempts = 0;
            } else if (var0.pendingKind == SafehouseLumberjackJob.PendingKind.CRAFT) {
               for (InventoryItem var2 : NPCCraftRecipeExecutor.createdItems(var0.pendingTask)) {
                  if (var2 != null && !var0.outputs.contains(var2)) {
                     var0.outputs.add(var2);
                  }
               }

               var0.processedLogs++;
               var0.craftAttempts = 0;
               var0.craftingLog = null;
            }
         }

         var0.pendingTask = null;
         var0.pendingKind = null;
         return true;
      }
   }

   private static boolean reconcileCompletedDelivery(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var0 != null
         && var1 != null
         && var1.pendingTask != null
         && var1.pendingKind == SafehouseLumberjackJob.PendingKind.TRANSFER
         && var1.destinationItem != null
         && var1.pendingTask.status == NPCTask.Status.COMPLETED
         && !isCarried(var0, var1.destinationItem)) {
         var1.deliveredMaterials.add(var1.destinationItem);
         LumberStockpile.invalidate();
         var1.pendingTask = null;
         var1.pendingKind = null;
         var1.pendingFailed = false;
         var1.moveAttempts = 0;
         var1.transferAttempts = 0;
         var1.clearMaterialDestination();
         return true;
      } else {
         return false;
      }
   }

   private static void pause(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      reconcileCompletedDelivery(var0, var1);
      if (var0.getTaskRunner() != null) {
         var0.getTaskRunner().reset(var0);
      }

      var1.pendingTask = null;
      var1.pendingKind = null;
      var1.pendingFailed = false;
      var1.craftingLog = null;
      restoreHands(var0, var1);
   }

   private static SafehouseLumberjackJob.LumberPlan choosePlan(
      IsoNPC var0,
      LumberAreaScanner.ScanResult var1,
      SafehouseLumberjackJob.AxeSource var2,
      SafehouseLumberjackJob.SawSource var3,
      CraftRecipe var4,
      boolean var5,
      FactionBase.StorageAssignment var6,
      long var7
   ) {
      return choosePlan(var0, var1, var2, var3, var4, var5, var6, var7, var0.getPrimaryHandItem(), var0.getSecondaryHandItem(), 0, 0, 0);
   }

   private static SafehouseLumberjackJob.LumberPlan choosePlan(
      IsoNPC var0,
      LumberAreaScanner.ScanResult var1,
      SafehouseLumberjackJob.AxeSource var2,
      SafehouseLumberjackJob.SawSource var3,
      CraftRecipe var4,
      boolean var5,
      FactionBase.StorageAssignment var6,
      long var7,
      InventoryItem var9,
      InventoryItem var10,
      int var11,
      int var12,
      int var13
   ) {
      IsoCell var14 = worldCell(var0);
      if (var14 == null) {
         return null;
      } else {
         ArrayList<SafehouseLumberjackJob.WorkCandidate> var15 = new ArrayList();

         for (LumberAreaScanner.TreeRef var17 : var1.trees) {
            if (var17 != null) {
               String var18 = treeKey(var17.x, var17.y, var17.z);
               if (!isReservedByOther(var0, var18, var7) && !isFailureCooling(var18, var7)) {
                  IsoGridSquare var19 = var14.getGridSquare(var17.x, var17.y, var17.z);
                  if (var19 != null && var19.getTree() != null) {
                     for (int var20 = 0; var20 < WORK_DX.length; var20++) {
                        int var21 = var17.x + WORK_DX[var20];
                        int var22 = var17.y + WORK_DY[var20];
                        IsoGridSquare var23 = var14.getGridSquare(var21, var22, var17.z);
                        if (var23 != null && var23.isFree(true)) {
                           try {
                              if (!var0.canStandAt(var21 + 0.5F, var22 + 0.5F, var17.z)) {
                                 continue;
                              }
                           } catch (Throwable var27) {
                              if (!var23.hasFloor()) {
                                 continue;
                              }
                           }

                           float var24 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var21 + 0.5F, var22 + 0.5F);
                           var15.add(new SafehouseLumberjackJob.WorkCandidate(var17, new NPCMoveTargets.Point(var21 + 0.5F, var22 + 0.5F, var17.z), var24));
                        }
                     }
                  }
               }
            }
         }

         var15.sort(Comparator.comparingDouble(var0x -> var0x.distanceSq));
         int var28 = 0;

         for (SafehouseLumberjackJob.WorkCandidate var30 : var15) {
            if (var28++ >= 8) {
               break;
            }

            int var31 = (int)Math.floor(var0.getX());
            int var32 = (int)Math.floor(var0.getY());
            int var33 = NavGrid.levelOf(var0);
            int var34 = (int)Math.floor(var30.point.x);
            int var35 = (int)Math.floor(var30.point.y);
            boolean var36 = var31 == var34 && var32 == var35 && var33 == var30.point.z;
            if (var36 || NPCPathfinder.canPlanRoute(var0, var31, var32, var33, var34, var35, var30.point.z, 1600)) {
               IsoGridSquare var25 = var14.getGridSquare(var30.tree.x, var30.tree.y, var30.tree.z);
               IsoTree var26 = var25 != null ? var25.getTree() : null;
               if (var26 != null) {
                  return new SafehouseLumberjackJob.LumberPlan(
                     var30.tree.x,
                     var30.tree.y,
                     var30.tree.z,
                     var30.point,
                     var26,
                     var2,
                     var3,
                     var4,
                     var5,
                     var6,
                     var9,
                     var10,
                     snapshotWorldObjects(var25),
                     var11,
                     var12,
                     var13
                  );
               }
            }
         }

         return null;
      }
   }

   private static void activatePlan(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      var0.getBlackboard().set("safehouse.lumberjack.plan", var1);
      var0.getTaskRunner().reset(var0);
      if (var1.borrowedAxe && !isCarried(var0, var1.axe)) {
         var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_AXE_MOVE);
         setTask(var0, "FETCHING_AXE");
      } else {
         if (var1.borrowedAxe) {
            markBorrowedAxe(var1);
         }

         if (var1.borrowedSaw && !isCarried(var0, var1.saw)) {
            var1.setPhase(SafehouseLumberjackJob.Phase.FETCH_SAW_MOVE);
            setTask(var0, "FETCHING_SAW");
         } else {
            if (var1.borrowedSaw) {
               markBorrowedSaw(var1);
            }

            if (var1.processingOnly) {
               afterSawReady(var0, var1);
            } else {
               var1.setPhase(SafehouseLumberjackJob.Phase.MOVE_TREE);
               equipAxe(var0, var1);
               setTask(var0, "MOVING_TO_TREE");
            }
         }
      }
   }

   private static CraftRecipe findSawLogsRecipe() {
      CraftRecipe var0 = cachedSawLogsRecipe;
      if (var0 != null) {
         return var0;
      } else {
         RecipeIndex var1 = RecipeIndex.load();

         for (String var5 : new String[]{"SawLogs", "Base.SawLogs"}) {
            CraftRecipe var6 = var1.byId(var5);
            if (var6 != null) {
               cachedSawLogsRecipe = var6;
               return var6;
            }
         }

         for (CraftRecipe var8 : var1.all()) {
            String var9 = var8 != null ? var8.getName() : null;
            if (var9 != null && (var9.equalsIgnoreCase("SawLogs") || var9.toLowerCase().endsWith(".sawlogs"))) {
               cachedSawLogsRecipe = var8;
               return var8;
            }
         }

         return null;
      }
   }

   private static SafehouseLumberjackJob.LumberPlan chooseStoredLogPlan(
      IsoNPC var0,
      FactionBase var1,
      SafehouseLumberjackJob.SawSource var2,
      CraftRecipe var3,
      long var4,
      InventoryItem var6,
      InventoryItem var7,
      int var8,
      int var9,
      int var10
   ) {
      if (var0 != null && var1 != null && var2 != null && var3 != null) {
         ArrayList<InventoryItem> var11 = new ArrayList();
         collectItems(var0.getInventory(), var11, 0);

         for (InventoryItem var13 : var11) {
            if (isLog(var13)) {
               String var14 = storedLogKey(null, var13);
               if (!isReservedByOther(var0, var14, var4)) {
                  FactionBase.StorageAssignment var15 = findWoodStorage(var0, var1, var13, null);
                  if (var15 == null) {
                     var15 = findWoodStorageAnchor(var0, var1, null);
                  }

                  if (var15 != null || LumberStockpile.hasConfiguredDropSite(var1)) {
                     return SafehouseLumberjackJob.LumberPlan.storedLog(var2, var3, var13, null, var15, var14, var6, var7, var8, var9, var10);
                  }
               }
            }
         }

         InventoryItem var24 = null;
         FactionBase.StorageAssignment var25 = null;
         String var26 = null;
         float var27 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var17 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var17, "MATERIALS_WOOD")) {
               ItemContainer var18 = SafehouseStorageAccess.resolveStorage(var17);
               if (var18 != null && var18.getItems() != null) {
                  NPCMoveTargets.Point var19 = SafehouseStorageAccess.reachableStoragePoint(var0, var17);
                  if (var19 != null) {
                     for (InventoryItem var21 : new ArrayList<>(var18.getItems())) {
                        if (isLog(var21)) {
                           String var22 = storedLogKey(var17, var21);
                           if (!isReservedByOther(var0, var22, var4) && var0.getInventory().hasRoomFor(var0, var21)) {
                              float var23 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var19.x, var19.y)
                                 + SafehouseStorageAccess.roleMatchPenalty(var17, "MATERIALS_WOOD");
                              if (var23 < var27) {
                                 var27 = var23;
                                 var24 = var21;
                                 var25 = var17;
                                 var26 = var22;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return var24 != null && var25 != null
            ? SafehouseLumberjackJob.LumberPlan.storedLog(var2, var3, var24, var25, var25, var26, var6, var7, var8, var9, var10)
            : null;
      } else {
         return null;
      }
   }

   private static SafehouseLumberjackJob.SawSource findSawSource(IsoNPC var0, FactionBase var1, long var2) {
      InventoryItem var4 = findCarriedSaw(var0);
      if (var4 != null) {
         String var15 = borrowedSawOrigin(var4);
         if (!var15.isEmpty()) {
            FactionBase.StorageAssignment var16 = findStorageByKey(var1, var15);
            if (var16 == null) {
               var16 = findSawReturnStorage(var0, var1, var4, null);
            }

            return var16 == null ? null : SafehouseLumberjackJob.SawSource.borrowed(var4, var16, sawKey(var16, var4));
         } else {
            return SafehouseLumberjackJob.SawSource.carried(var4);
         }
      } else {
         SafehouseLumberjackJob.SawSource var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var8 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var8, "TOOLS_BUILDING")) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               if (var9 != null && var9.getItems() != null) {
                  NPCMoveTargets.Point var10 = SafehouseStorageAccess.reachableStoragePoint(var0, var8);
                  if (var10 != null) {
                     for (InventoryItem var12 : new ArrayList<>(var9.getItems())) {
                        String var13 = sawKey(var8, var12);
                        if (isUsableSawItem(var12) && !isReservedByOther(var0, var13, var2) && var0.getInventory().hasRoomFor(var0, var12)) {
                           float var14 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.x, var10.y)
                              + SafehouseStorageAccess.roleMatchPenalty(var8, "TOOLS_BUILDING");
                           if (var14 < var6) {
                              var6 = var14;
                              var5 = SafehouseLumberjackJob.SawSource.borrowed(var12, var8, var13);
                           }
                        }
                     }
                  }
               }
            }
         }

         return var5;
      }
   }

   private static SafehouseLumberjackJob.AxeSource findAxeSource(IsoNPC var0, FactionBase var1, long var2) {
      HandWeapon var4 = findCarriedAxe(var0);
      if (var4 != null) {
         String var16 = borrowedAxeOrigin(var4);
         if (!var16.isEmpty()) {
            FactionBase.StorageAssignment var17 = findStorageByKey(var1, var16);
            if (var17 == null) {
               var17 = findAxeReturnStorage(var0, var1, var4, null);
            }

            return var17 == null ? null : SafehouseLumberjackJob.AxeSource.borrowed(var4, var17, axeKey(var17, var4));
         } else {
            return SafehouseLumberjackJob.AxeSource.carried(var4);
         }
      } else {
         SafehouseLumberjackJob.AxeSource var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var8 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var8, "TOOLS_FARMING")) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               if (var9 != null && var9.getItems() != null) {
                  NPCMoveTargets.Point var10 = SafehouseStorageAccess.reachableStoragePoint(var0, var8);
                  if (var10 != null) {
                     for (InventoryItem var12 : new ArrayList<>(var9.getItems())) {
                        if (var12 instanceof HandWeapon) {
                           HandWeapon var13 = (HandWeapon)var12;
                           String var14 = axeKey(var8, var13);
                           if (!var13.isBroken()
                              && var13.hasTag(ItemTag.CHOP_TREE)
                              && !isReservedByOther(var0, var14, var2)
                              && var0.getInventory().hasRoomFor(var0, var13)) {
                              float var15 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.x, var10.y)
                                 + SafehouseStorageAccess.roleMatchPenalty(var8, "TOOLS_FARMING")
                                 - var13.getTreeDamage() * 0.01F;
                              if (var15 < var6) {
                                 var6 = var15;
                                 var5 = SafehouseLumberjackJob.AxeSource.borrowed(var13, var8, var14);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return var5;
      }
   }

   private static SafehouseLumberjackJob.LumberPlan recoverMarkedBorrowedAxe(IsoNPC var0, long var1) {
      HandWeapon var3 = findMarkedBorrowedAxe(var0);
      if (var3 == null) {
         return null;
      } else {
         FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var4 == null) {
            setTask(var0, "AXE_STORAGE_UNAVAILABLE");
            return null;
         } else {
            FactionBase.StorageAssignment var5 = findStorageByKey(var4, borrowedAxeOrigin(var3));
            if (var5 == null) {
               var5 = findAxeReturnStorage(var0, var4, var3, null);
            }

            if (var5 == null) {
               setTask(var0, "AXE_STORAGE_UNAVAILABLE");
               return null;
            } else {
               SafehouseLumberjackJob.AxeSource var6 = SafehouseLumberjackJob.AxeSource.borrowed(var3, var5, axeKey(var5, var3));
               SafehouseLumberjackJob.LumberPlan var7 = new SafehouseLumberjackJob.LumberPlan(var6, var0.getPrimaryHandItem(), var0.getSecondaryHandItem());
               var7.cleanupOnly = true;
               var7.finalTask = "BORROWED_AXE_RECOVERED";
               var7.setPhase(SafehouseLumberjackJob.Phase.RETURN_AXE_MOVE);
               if (!reserve(var0, var7, var1)) {
                  return null;
               } else {
                  var0.getBlackboard().set("safehouse.lumberjack.plan", var7);
                  var0.getTaskRunner().reset(var0);
                  markBorrowedAxe(var7);
                  setTask(var0, "RETURNING_RECOVERED_AXE");
                  DebugLog.log("[NPCFW] Lumberjack recovered a borrowed axe return for " + ownerKey(var0));
                  return var7;
               }
            }
         }
      }
   }

   private static SafehouseLumberjackJob.LumberPlan recoverMarkedBorrowedSaw(IsoNPC var0, long var1) {
      InventoryItem var3 = findMarkedBorrowedSaw(var0);
      if (var3 == null) {
         return null;
      } else {
         FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var4 == null) {
            setTask(var0, "SAW_STORAGE_UNAVAILABLE");
            return null;
         } else {
            FactionBase.StorageAssignment var5 = findStorageByKey(var4, borrowedSawOrigin(var3));
            if (var5 == null) {
               var5 = findSawReturnStorage(var0, var4, var3, null);
            }

            if (var5 == null) {
               setTask(var0, "SAW_STORAGE_UNAVAILABLE");
               return null;
            } else {
               SafehouseLumberjackJob.SawSource var6 = SafehouseLumberjackJob.SawSource.borrowed(var3, var5, sawKey(var5, var3));
               SafehouseLumberjackJob.LumberPlan var7 = SafehouseLumberjackJob.LumberPlan.sawCleanup(
                  var6, var0.getPrimaryHandItem(), var0.getSecondaryHandItem()
               );
               var7.cleanupOnly = true;
               var7.finalTask = "BORROWED_SAW_RECOVERED";
               var7.setPhase(SafehouseLumberjackJob.Phase.RETURN_SAW_MOVE);
               if (!reserve(var0, var7, var1)) {
                  return null;
               } else {
                  var0.getBlackboard().set("safehouse.lumberjack.plan", var7);
                  var0.getTaskRunner().reset(var0);
                  markBorrowedSaw(var7);
                  setTask(var0, "RETURNING_RECOVERED_SAW");
                  DebugLog.log("[NPCFW] Lumberjack recovered a borrowed saw return for " + ownerKey(var0));
                  return var7;
               }
            }
         }
      }
   }

   private static HandWeapon findMarkedBorrowedAxe(IsoNPC var0) {
      ArrayList<InventoryItem> var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);

      for (InventoryItem var3 : var1) {
         if (var3 instanceof HandWeapon && !borrowedAxeOrigin((HandWeapon)var3).isEmpty()) {
            return (HandWeapon)var3;
         }
      }

      return null;
   }

   private static InventoryItem findMarkedBorrowedSaw(IsoNPC var0) {
      ArrayList<InventoryItem> var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);

      for (InventoryItem var3 : var1) {
         if (!borrowedSawOrigin(var3).isEmpty()) {
            return var3;
         }
      }

      return null;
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

   private static void markBorrowedAxe(SafehouseLumberjackJob.LumberPlan var0) {
      if (var0 != null && var0.borrowedAxe && var0.axe != null && var0.axeStorage != null) {
         try {
            KahluaTable var1 = var0.axe.getModData();
            if (var1 != null) {
               var1.rawset("npcfwLumberAxeOrigin", SafehouseStorageAccess.storageKey(var0.axeStorage));
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static String borrowedAxeOrigin(HandWeapon var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            KahluaTable var1 = var0.getModData();
            Object var2 = var1 != null ? var1.rawget("npcfwLumberAxeOrigin") : null;
            return var2 != null ? String.valueOf(var2) : "";
         } catch (Throwable var3) {
            return "";
         }
      }
   }

   private static void clearBorrowedAxeMarker(HandWeapon var0) {
      if (var0 != null) {
         try {
            KahluaTable var1 = var0.getModData();
            if (var1 != null) {
               var1.rawset("npcfwLumberAxeOrigin", null);
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static void markBorrowedSaw(SafehouseLumberjackJob.LumberPlan var0) {
      if (var0 != null && var0.borrowedSaw && var0.saw != null && var0.sawStorage != null) {
         try {
            KahluaTable var1 = var0.saw.getModData();
            if (var1 != null) {
               var1.rawset("npcfwLumberSawOrigin", SafehouseStorageAccess.storageKey(var0.sawStorage));
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static String borrowedSawOrigin(InventoryItem var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            KahluaTable var1 = var0.getModData();
            Object var2 = var1 != null ? var1.rawget("npcfwLumberSawOrigin") : null;
            return var2 != null ? String.valueOf(var2) : "";
         } catch (Throwable var3) {
            return "";
         }
      }
   }

   private static void clearBorrowedSawMarker(InventoryItem var0) {
      if (var0 != null) {
         try {
            KahluaTable var1 = var0.getModData();
            if (var1 != null) {
               var1.rawset("npcfwLumberSawOrigin", null);
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static HandWeapon findCarriedAxe(IsoNPC var0) {
      ArrayList<InventoryItem> var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);
      HandWeapon var2 = null;

      for (InventoryItem var4 : var1) {
         if (var4 instanceof HandWeapon) {
            HandWeapon var5 = (HandWeapon)var4;
            if (!var5.isBroken() && var5.hasTag(ItemTag.CHOP_TREE) && (var2 == null || var5.getTreeDamage() > var2.getTreeDamage())) {
               var2 = var5;
            }
         }
      }

      return var2;
   }

   private static InventoryItem findCarriedSaw(IsoNPC var0) {
      ArrayList<InventoryItem> var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);

      for (InventoryItem var3 : var1) {
         if (isUsableSawItem(var3)) {
            return var3;
         }
      }

      return null;
   }

   private static FactionBase.StorageAssignment findWoodStorage(IsoNPC var0, FactionBase var1) {
      return findWoodStorage(var0, var1, null, null);
   }

   private static FactionBase.StorageAssignment findWoodStorage(IsoNPC var0, FactionBase var1, InventoryItem var2, String var3) {
      if (var0 != null && var1 != null && var1.storageAssignments != null) {
         FactionBase.StorageAssignment var4 = null;
         float var5 = Float.MAX_VALUE;
         Iterator var6 = var1.storageAssignments.iterator();

         while (true) {
            FactionBase.StorageAssignment var7;
            while (true) {
               if (!var6.hasNext()) {
                  return var4;
               }

               var7 = (FactionBase.StorageAssignment)var6.next();
               if ((var3 == null || !var3.equals(SafehouseStorageAccess.storageKey(var7))) && SafehouseStorageAccess.acceptsRole(var7, "MATERIALS_WOOD")) {
                  ItemContainer var8 = SafehouseStorageAccess.resolveStorage(var7);
                  if (var8 != null) {
                     if (var2 != null) {
                        if (!SafehouseStorageAccess.storageCanAccept(var8, var2, var0)) {
                           continue;
                        }
                     } else {
                        try {
                           if (var8.getFreeCapacity(var0) < 9.0F) {
                              continue;
                           }
                        } catch (Throwable var11) {
                        }
                     }
                     break;
                  }
               }
            }

            NPCMoveTargets.Point var9 = SafehouseStorageAccess.reachableStoragePoint(var0, var7);
            if (var9 != null) {
               float var10 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var9.x, var9.y)
                  + SafehouseStorageAccess.roleMatchPenalty(var7, "MATERIALS_WOOD");
               if (var10 < var5) {
                  var5 = var10;
                  var4 = var7;
               }
            }
         }
      } else {
         return null;
      }
   }

   private static FactionBase.StorageAssignment findWoodStorageAnchor(IsoNPC var0, FactionBase var1, String var2) {
      if (var0 != null && var1 != null && var1.storageAssignments != null) {
         FactionBase.StorageAssignment var3 = null;
         float var4 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var6 : var1.storageAssignments) {
            String var7 = SafehouseStorageAccess.storageKey(var6);
            if ((var2 == null || !var2.equals(var7))
               && SafehouseStorageAccess.acceptsRole(var6, "MATERIALS_WOOD")
               && SafehouseStorageAccess.resolveStorage(var6) != null) {
               NPCMoveTargets.Point var8 = SafehouseStorageAccess.reachableStoragePoint(var0, var6);
               if (var8 != null) {
                  float var9 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var8.x, var8.y)
                     + SafehouseStorageAccess.roleMatchPenalty(var6, "MATERIALS_WOOD");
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

   private static FactionBase.StorageAssignment findAxeReturnStorage(IsoNPC var0, FactionBase var1, InventoryItem var2, String var3) {
      if (var0 != null && var1 != null && var2 != null && var1.storageAssignments != null) {
         FactionBase.StorageAssignment var4 = null;
         float var5 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var7 : var1.storageAssignments) {
            String var8 = SafehouseStorageAccess.storageKey(var7);
            if ((var3 == null || !var3.equals(var8)) && SafehouseStorageAccess.acceptsRole(var7, "TOOLS_FARMING")) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var7);
               if (var9 != null && SafehouseStorageAccess.storageCanAccept(var9, var2, var0)) {
                  NPCMoveTargets.Point var10 = SafehouseStorageAccess.reachableStoragePoint(var0, var7);
                  if (var10 != null) {
                     float var11 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.x, var10.y)
                        + SafehouseStorageAccess.roleMatchPenalty(var7, "TOOLS_FARMING");
                     if (var11 < var5) {
                        var5 = var11;
                        var4 = var7;
                     }
                  }
               }
            }
         }

         return var4;
      } else {
         return null;
      }
   }

   private static FactionBase.StorageAssignment findSawReturnStorage(IsoNPC var0, FactionBase var1, InventoryItem var2, String var3) {
      if (var0 != null && var1 != null && var2 != null && var1.storageAssignments != null) {
         FactionBase.StorageAssignment var4 = null;
         float var5 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var7 : var1.storageAssignments) {
            String var8 = SafehouseStorageAccess.storageKey(var7);
            if ((var3 == null || !var3.equals(var8)) && SafehouseStorageAccess.acceptsRole(var7, "TOOLS_BUILDING")) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var7);
               if (var9 != null && SafehouseStorageAccess.storageCanAccept(var9, var2, var0)) {
                  NPCMoveTargets.Point var10 = SafehouseStorageAccess.reachableStoragePoint(var0, var7);
                  if (var10 != null) {
                     float var11 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var10.x, var10.y)
                        + SafehouseStorageAccess.roleMatchPenalty(var7, "TOOLS_BUILDING");
                     if (var11 < var5) {
                        var5 = var11;
                        var4 = var7;
                     }
                  }
               }
            }
         }

         return var4;
      } else {
         return null;
      }
   }

   private static void discoverDroppedLogs(SafehouseLumberjackJob.LumberPlan var0) {
      IsoCell var1 = worldCell(null);
      IsoGridSquare var2 = var1 != null ? var1.getGridSquare(var0.treeX, var0.treeY, var0.treeZ) : null;
      if (var2 != null && var2.getWorldObjects() != null) {
         for (IsoWorldInventoryObject var4 : new ArrayList<>(var2.getWorldObjects())) {
            if (var4 != null && !var0.preexistingWorldObjects.contains(var4)) {
               InventoryItem var5 = var4.getItem();
               if (isLog(var5) && !var0.logs.contains(var5)) {
                  var0.logs.add(var5);
               }
            }
         }
      }
   }

   private static HashSet<IsoWorldInventoryObject> snapshotWorldObjects(IsoGridSquare var0) {
      HashSet var1 = new HashSet();
      if (var0 != null && var0.getWorldObjects() != null) {
         var1.addAll(new ArrayList<>(var0.getWorldObjects()));
      }

      return var1;
   }

   private static boolean isLog(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = var0.getFullType();
         return "Base.Log".equalsIgnoreCase(var1) || "Log".equalsIgnoreCase(var0.getType());
      }
   }

   private static boolean isPlank(InventoryItem var0) {
      return var0 == null ? false : "Base.Plank".equalsIgnoreCase(var0.getFullType()) || "Plank".equalsIgnoreCase(var0.getType());
   }

   private static boolean isUsableSawItem(InventoryItem var0) {
      return var0 != null && !var0.isBroken() && var0.hasTag(ItemTag.SAW);
   }

   private static boolean isUsableSaw(IsoNPC var0, InventoryItem var1) {
      return isUsableSawItem(var1) && isCarried(var0, var1);
   }

   private static InventoryItem nextWorldLog(SafehouseLumberjackJob.LumberPlan var0) {
      for (InventoryItem var2 : var0.logs) {
         if (!var0.deliveredMaterials.contains(var2) && !var0.deferredLogs.contains(var2) && worldObject(var2) != null) {
            return var2;
         }
      }

      return null;
   }

   private static int remainingWorldLogCount(SafehouseLumberjackJob.LumberPlan var0) {
      int var1 = 0;

      for (InventoryItem var3 : var0.logs) {
         if (!var0.deliveredMaterials.contains(var3) && worldObject(var3) != null) {
            var1++;
         }
      }

      return var1;
   }

   private static InventoryItem nextCarriedLog(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      for (InventoryItem var3 : var1.logs) {
         if (var3 != null && !var1.deliveredMaterials.contains(var3) && var3.getContainer() == var0.getInventory()) {
            return var3;
         }
      }

      return null;
   }

   private static InventoryItem nextCarriedOutput(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      for (InventoryItem var3 : var1.outputs) {
         if (var3 != null && !var1.deliveredMaterials.contains(var3) && isCarried(var0, var3)) {
            return var3;
         }
      }

      return null;
   }

   private static InventoryItem nextCarriedMaterial(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      InventoryItem var2 = nextCarriedOutput(var0, var1);
      return var2 != null ? var2 : nextCarriedLog(var0, var1);
   }

   private static int carriedLogCount(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      int var2 = 0;

      for (InventoryItem var4 : var1.logs) {
         if (var4 != null && !var1.deliveredMaterials.contains(var4) && var4.getContainer() == var0.getInventory()) {
            var2++;
         }
      }

      return var2;
   }

   private static IsoWorldInventoryObject worldObject(InventoryItem var0) {
      IsoWorldInventoryObject var1 = var0 != null ? var0.getWorldItem() : null;
      return var1 instanceof IsoWorldInventoryObject ? var1 : null;
   }

   private static void collectItems(ItemContainer var0, ArrayList<InventoryItem> var1, int var2) {
      if (var0 != null && var1 != null && var2 <= 3) {
         for (InventoryItem var4 : new ArrayList<>(var0.getItems())) {
            if (var4 != null) {
               var1.add(var4);
               if (var4 instanceof InventoryContainer) {
                  collectItems(((InventoryContainer)var4).getInventory(), var1, var2 + 1);
               }
            }
         }
      }
   }

   private static void equipAxe(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var0 != null && var1 != null && var1.axe != null) {
         captureAxeAttachment(var0, var1);
         removeAxeAttachment(var0, var1);
         var0.setPrimaryHandItem(var1.axe);
         if (var1.axe.isTwoHandWeapon() || var1.axe.isRequiresEquippedBothHands()) {
            var0.setSecondaryHandItem(var1.axe);
         }
      }
   }

   private static void restoreHands(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var0 != null && var1 != null) {
         boolean var2 = var1.axePutAwayForHauling;
         if (var0.getPrimaryHandItem() == var1.axe) {
            var0.setPrimaryHandItem(isCarried(var0, var1.previousPrimary) ? var1.previousPrimary : null);
         }

         if (var0.getSecondaryHandItem() == var1.axe) {
            var0.setSecondaryHandItem(isCarried(var0, var1.previousSecondary) ? var1.previousSecondary : null);
         }

         if (var0.getPrimaryHandItem() == var1.saw) {
            var0.setPrimaryHandItem(isCarried(var0, var1.previousPrimary) ? var1.previousPrimary : null);
         }

         if (var0.getSecondaryHandItem() == var1.saw) {
            var0.setSecondaryHandItem(isCarried(var0, var1.previousSecondary) ? var1.previousSecondary : null);
         }

         if (var2 && var1.previousPrimary == var1.axe && isCarried(var0, var1.axe)) {
            var0.setPrimaryHandItem(var1.axe);
         }

         if (var2 && var1.previousSecondary == var1.axe && isCarried(var0, var1.axe)) {
            var0.setSecondaryHandItem(var1.axe);
         }

         restoreAxeAttachment(var0, var1);
      }
   }

   private static void stowAxeForHauling(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var0 != null && var1 != null && var1.axe != null && isCarried(var0, var1.axe)) {
         captureAxeAttachment(var0, var1);
         if (var0.getPrimaryHandItem() == var1.axe) {
            var0.setPrimaryHandItem(var1.previousPrimary != var1.axe && isCarried(var0, var1.previousPrimary) ? var1.previousPrimary : null);
         }

         if (var0.getSecondaryHandItem() == var1.axe) {
            var0.setSecondaryHandItem(var1.previousSecondary != var1.axe && isCarried(var0, var1.previousSecondary) ? var1.previousSecondary : null);
         }

         if (!var1.axePutAwayForHauling) {
            removeAxeAttachment(var0, var1);
            var1.axePutAwayForHauling = true;
            if (backSlotAvailable(var0, var1.axe)) {
               String var2 = var0.getWornItem(ItemBodyLocation.BACK) != null ? "Big Weapon On Back with Bag" : "Big Weapon On Back";
               String var3 = "Big Weapon On Back".equals(var2) ? "Big Weapon On Back with Bag" : "Big Weapon On Back";
               String var4 = var0.getAttachedItem(var2) == null ? var2 : (var0.getAttachedItem(var3) == null ? var3 : null);
               if (var4 != null) {
                  var0.setAttachedItem(var4, var1.axe);
                  var1.axe.setAttachedSlot(1);
                  var1.axe.setAttachedSlotType("Back");
                  var1.axe.setAttachedToModel(var4);
               }
            }
         }
      }
   }

   private static void captureAxeAttachment(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (!var1.axeAttachmentCaptured && var1.axe != null) {
         var1.axeAttachmentCaptured = true;
         var1.originalAxeAttachmentLocation = var0.getAttachedItems().getLocation(var1.axe);
         var1.originalAxeAttachedSlot = var1.axe.getAttachedSlot();
         var1.originalAxeAttachedSlotType = var1.axe.getAttachedSlotType();
         var1.originalAxeAttachedModel = var1.axe.getAttachedToModel();
      }
   }

   private static void removeAxeAttachment(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var0.isAttachedItem(var1.axe)) {
         var0.removeAttachedItem(var1.axe);
      }

      var1.axe.setAttachedSlot(-1);
      var1.axe.setAttachedSlotType(null);
      var1.axe.setAttachedToModel(null);
      var1.axePutAwayForHauling = false;
   }

   private static void restoreAxeAttachment(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1.axeAttachmentCaptured && var1.axe != null) {
         removeAxeAttachment(var0, var1);
         if (var1.originalAxeAttachmentLocation != null
            && var0.getPrimaryHandItem() != var1.axe
            && var0.getSecondaryHandItem() != var1.axe
            && var0.getAttachedItem(var1.originalAxeAttachmentLocation) == null) {
            var0.setAttachedItem(var1.originalAxeAttachmentLocation, var1.axe);
            var1.axe.setAttachedSlot(var1.originalAxeAttachedSlot);
            var1.axe.setAttachedSlotType(var1.originalAxeAttachedSlotType);
            var1.axe.setAttachedToModel(var1.originalAxeAttachedModel);
         }
      }
   }

   private static boolean backSlotAvailable(IsoNPC var0, InventoryItem var1) {
      for (int var2 = 0; var2 < var0.getAttachedItems().size(); var2++) {
         InventoryItem var3 = var0.getAttachedItems().getItemByIndex(var2);
         if (var3 != var1 && var3 != null && var3.getAttachedSlot() == 1) {
            return false;
         }
      }

      return true;
   }

   private static boolean isUsableAxe(IsoNPC var0, HandWeapon var1) {
      return var1 != null && !var1.isBroken() && var1.hasTag(ItemTag.CHOP_TREE) && isCarried(var0, var1);
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      if (var0 != null && var0.getInventory() != null && var1 != null && var1.getContainer() != null) {
         try {
            return var1.getContainer().getOutermostContainer() == var0.getInventory();
         } catch (Throwable var3) {
            return var1.getContainer() == var0.getInventory();
         }
      } else {
         return false;
      }
   }

   private static IsoTree resolveTree(SafehouseLumberjackJob.LumberPlan var0) {
      IsoCell var1 = worldCell(null);
      if (var0 != null && var0.tree != null && var1 != null) {
         IsoGridSquare var2 = var1.getGridSquare(var0.treeX, var0.treeY, var0.treeZ);
         IsoTree var3 = var2 != null ? var2.getTree() : null;
         return var3 == var0.tree && var3.getObjectIndex() >= 0 ? var3 : null;
      } else {
         return null;
      }
   }

   private static IsoCell worldCell(IsoNPC var0) {
      IsoCell var1 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      return var1 != null ? var1 : (var0 != null ? var0.getCell() : null);
   }

   private static void finish(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      release(var0, var1);
      restoreHands(var0, var1);
      var0.getBlackboard().remove("safehouse.lumberjack.plan");
      var0.getTaskRunner().reset(var0);
      setTask(var0, var1.finalTask);
      DebugLog.log(
         "[NPCFW] Lumberjack session finished; trees="
            + var1.completedTrees
            + "; stored logs="
            + var1.totalLogsStored
            + "; stored planks="
            + var1.totalPlanksStored
            + "; result="
            + var1.finalTask
            + " for "
            + ownerKey(var0)
      );
   }

   private static boolean fail(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, String var2, String var3) {
      if (var1.treeKey != null) {
         FAILED_TREES.put(var1.treeKey, System.currentTimeMillis() + 15000L);
      }

      DebugLog.log("[NPCFW] Lumberjack cycle failed at " + var1.treeKey + " (" + var3 + ")");
      var1.finalTask = var2;
      var1.pendingTask = null;
      var1.pendingKind = null;
      if (var0.getTaskRunner() != null) {
         var0.getTaskRunner().reset(var0);
      }

      if (var1.phase == SafehouseLumberjackJob.Phase.RETURN_AXE_MOVE || var1.phase == SafehouseLumberjackJob.Phase.RETURN_AXE_TRANSFER) {
         var1.finalTask = "AXE_RETURN_FAILED";
         finish(var0, var1);
         return false;
      } else if (var1.phase != SafehouseLumberjackJob.Phase.RETURN_SAW_MOVE && var1.phase != SafehouseLumberjackJob.Phase.RETURN_SAW_TRANSFER) {
         beginFinish(var0, var1);
         return hasActiveRuntimeWork(var0);
      } else {
         var1.finalTask = "SAW_RETURN_FAILED";
         continueFinishAfterSaw(var0, var1);
         return hasActiveRuntimeWork(var0);
      }
   }

   private static SafehouseLumberjackJob.LumberPlan plan(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.lumberjack.plan") : null;
      return var1 instanceof SafehouseLumberjackJob.LumberPlan ? (SafehouseLumberjackJob.LumberPlan)var1 : null;
   }

   private static boolean reserve(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, long var2) {
      String var4 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         SafehouseLumberjackJob.Reservation var7 = RESERVATIONS.get(var6);
         if (var7 != null && var7.expiresAtMs > var2 && !var4.equals(var7.ownerKey)) {
            return false;
         }
      }

      for (String var9 : var1.reservationKeys()) {
         RESERVATIONS.put(var9, new SafehouseLumberjackJob.Reservation(var4, var2 + 30000L));
      }

      return true;
   }

   private static void renew(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1, long var2) {
      String var4 = ownerKey(var0);

      for (String var6 : var1.reservationKeys()) {
         SafehouseLumberjackJob.Reservation var7 = RESERVATIONS.get(var6);
         if (var7 == null || var4.equals(var7.ownerKey)) {
            RESERVATIONS.put(var6, new SafehouseLumberjackJob.Reservation(var4, var2 + 30000L));
         }
      }
   }

   private static void release(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      String var2 = ownerKey(var0);

      for (String var4 : var1.reservationKeys()) {
         SafehouseLumberjackJob.Reservation var5 = RESERVATIONS.get(var4);
         if (var5 == null || var2.equals(var5.ownerKey)) {
            RESERVATIONS.remove(var4);
         }
      }
   }

   private static void releaseTreeReservation(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1 != null && var1.treeKey != null) {
         String var2 = ownerKey(var0);
         SafehouseLumberjackJob.Reservation var3 = RESERVATIONS.get(var1.treeKey);
         if (var3 == null || var2.equals(var3.ownerKey)) {
            RESERVATIONS.remove(var1.treeKey);
         }
      }
   }

   private static void releaseWorkReservation(IsoNPC var0, SafehouseLumberjackJob.LumberPlan var1) {
      if (var1 != null) {
         String var2 = ownerKey(var0);

         for (String var6 : new String[]{var1.treeKey, var1.storedLogReservationKey}) {
            if (var6 != null) {
               SafehouseLumberjackJob.Reservation var7 = RESERVATIONS.get(var6);
               if (var7 == null || var2.equals(var7.ownerKey)) {
                  RESERVATIONS.remove(var6);
               }
            }
         }
      }
   }

   private static boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      if (var1 == null) {
         return false;
      } else {
         SafehouseLumberjackJob.Reservation var4 = RESERVATIONS.get(var1);
         if (var4 == null) {
            return false;
         } else if (var4.expiresAtMs <= var2) {
            RESERVATIONS.remove(var1);
            return false;
         } else {
            return !ownerKey(var0).equals(var4.ownerKey);
         }
      }
   }

   private static boolean isFailureCooling(String var0, long var1) {
      Long var3 = FAILED_TREES.get(var0);
      if (var3 == null) {
         return false;
      } else if (var3 <= var1) {
         FAILED_TREES.remove(var0);
         return false;
      } else {
         return true;
      }
   }

   private static void housekeep(long var0) {
      if (var0 - lastHousekeepingMs >= 5000L) {
         lastHousekeepingMs = var0;
         Iterator var2 = RESERVATIONS.entrySet().iterator();

         while (var2.hasNext()) {
            SafehouseLumberjackJob.Reservation var3 = (SafehouseLumberjackJob.Reservation)((Entry)var2.next()).getValue();
            if (var3 == null || var3.expiresAtMs <= var0) {
               var2.remove();
            }
         }

         Iterator var5 = FAILED_TREES.entrySet().iterator();

         while (var5.hasNext()) {
            Long var4 = (Long)((Entry)var5.next()).getValue();
            if (var4 == null || var4 <= var0) {
               var5.remove();
            }
         }
      }
   }

   private static String treeKey(int var0, int var1, int var2) {
      return "tree:" + var0 + "," + var1 + "," + var2;
   }

   private static String axeKey(FactionBase.StorageAssignment var0, HandWeapon var1) {
      return "axe:" + SafehouseStorageAccess.storageKey(var0) + ":" + System.identityHashCode(var1);
   }

   private static String sawKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return "saw:" + SafehouseStorageAccess.storageKey(var0) + ":" + System.identityHashCode(var1);
   }

   private static String storedLogKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return "stored-log:" + SafehouseStorageAccess.storageKey(var0) + ":" + System.identityHashCode(var1);
   }

   private static String ownerKey(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null) {
         return var0.getNPCData().npcId;
      } else {
         return var0 != null ? "npc@" + System.identityHashCode(var0) : "unknown";
      }
   }

   private static boolean idleRetryPending(IsoNPC var0, long var1) {
      return var0 != null && var0.getBlackboard().getLong("safehouse.lumberjack.idleRetryAt", 0L) > var1;
   }

   private static void deferIdlePoll(IsoNPC var0, String var1, long var2, long var4) {
      if (var0 != null) {
         var0.getBlackboard().set("safehouse.lumberjack.idleRetryAt", var2 + Math.max(1000L, var4));
         setTask(var0, var1);
      }
   }

   private static void clearIdlePoll(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.lumberjack.idleRetryAt");
      }
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1;
      }
   }

   private static final class AxeSource {
      final HandWeapon axe;
      final FactionBase.StorageAssignment storage;
      final String reservationKey;

      static SafehouseLumberjackJob.AxeSource carried(HandWeapon var0) {
         return new SafehouseLumberjackJob.AxeSource(var0, null, null);
      }

      static SafehouseLumberjackJob.AxeSource borrowed(HandWeapon var0, FactionBase.StorageAssignment var1, String var2) {
         return new SafehouseLumberjackJob.AxeSource(var0, var1, var2);
      }

      AxeSource(HandWeapon var1, FactionBase.StorageAssignment var2, String var3) {
         this.axe = var1;
         this.storage = var2;
         this.reservationKey = var3;
      }
   }

   private static final class LumberPlan {
      final int treeX;
      final int treeY;
      final int treeZ;
      final String treeKey;
      final NPCMoveTargets.Point workPoint;
      final IsoTree tree;
      final HandWeapon axe;
      FactionBase.StorageAssignment axeStorage;
      final InventoryItem saw;
      FactionBase.StorageAssignment sawStorage;
      final CraftRecipe sawRecipe;
      final boolean sawLogs;
      final boolean processingOnly;
      final InventoryItem storedLog;
      final FactionBase.StorageAssignment logSourceStorage;
      final String storedLogReservationKey;
      FactionBase.StorageAssignment woodStorage;
      final String axeReservationKey;
      final String sawReservationKey;
      final boolean borrowedAxe;
      final boolean borrowedSaw;
      final InventoryItem previousPrimary;
      final InventoryItem previousSecondary;
      final HashSet<IsoWorldInventoryObject> preexistingWorldObjects;
      final ArrayList<InventoryItem> logs = new ArrayList<>();
      final ArrayList<InventoryItem> outputs = new ArrayList<>();
      final HashSet<InventoryItem> deferredLogs = new HashSet<>();
      final HashSet<InventoryItem> deliveredMaterials = new HashSet<>();
      InventoryItem destinationItem;
      LumberStockpile.Placement floorPlacement;
      SafehouseLumberjackJob.Phase phase;
      NPCTask pendingTask;
      SafehouseLumberjackJob.PendingKind pendingKind;
      InventoryItem craftingLog;
      boolean pendingFailed;
      int moveAttempts;
      int transferAttempts;
      int chopAttempts;
      int craftAttempts;
      int processedLogs;
      int completedTrees;
      int totalLogsStored;
      int totalPlanksStored;
      int deferredRetryPasses;
      boolean stopAfterTree;
      boolean cleanupOnly;
      boolean sawingBlocked;
      long retryAfterMs;
      String stopTask = "LUMBERJACK_SESSION_COMPLETE";
      String finalTask = "LUMBERJACK_SESSION_COMPLETE";
      boolean axeAttachmentCaptured;
      boolean axePutAwayForHauling;
      String originalAxeAttachmentLocation;
      int originalAxeAttachedSlot = -1;
      String originalAxeAttachedSlotType;
      String originalAxeAttachedModel;

      LumberPlan(
         int var1,
         int var2,
         int var3,
         NPCMoveTargets.Point var4,
         IsoTree var5,
         SafehouseLumberjackJob.AxeSource var6,
         SafehouseLumberjackJob.SawSource var7,
         CraftRecipe var8,
         boolean var9,
         FactionBase.StorageAssignment var10,
         InventoryItem var11,
         InventoryItem var12,
         HashSet<IsoWorldInventoryObject> var13,
         int var14,
         int var15,
         int var16
      ) {
         this.treeX = var1;
         this.treeY = var2;
         this.treeZ = var3;
         this.treeKey = SafehouseLumberjackJob.treeKey(var1, var2, var3);
         this.workPoint = var4;
         this.tree = var5;
         this.axe = var6.axe;
         this.axeStorage = var6.storage;
         this.saw = var7 != null ? var7.saw : null;
         this.sawStorage = var7 != null ? var7.storage : null;
         this.sawRecipe = var8;
         this.sawLogs = var9;
         this.processingOnly = false;
         this.storedLog = null;
         this.logSourceStorage = null;
         this.storedLogReservationKey = null;
         this.woodStorage = var10;
         this.axeReservationKey = var6.reservationKey;
         this.sawReservationKey = var7 != null ? var7.reservationKey : null;
         this.borrowedAxe = var6.storage != null;
         this.borrowedSaw = var7 != null && var7.storage != null;
         this.previousPrimary = var11;
         this.previousSecondary = var12;
         this.preexistingWorldObjects = var13;
         this.completedTrees = var14;
         this.totalLogsStored = var15;
         this.totalPlanksStored = var16;
      }

      LumberPlan(SafehouseLumberjackJob.AxeSource var1, InventoryItem var2, InventoryItem var3) {
         this.treeX = 0;
         this.treeY = 0;
         this.treeZ = 0;
         this.treeKey = null;
         this.workPoint = null;
         this.tree = null;
         this.axe = var1.axe;
         this.axeStorage = var1.storage;
         this.saw = null;
         this.sawStorage = null;
         this.sawRecipe = null;
         this.sawLogs = false;
         this.processingOnly = false;
         this.storedLog = null;
         this.logSourceStorage = null;
         this.storedLogReservationKey = null;
         this.woodStorage = null;
         this.axeReservationKey = var1.reservationKey;
         this.sawReservationKey = null;
         this.borrowedAxe = true;
         this.borrowedSaw = false;
         this.previousPrimary = var2;
         this.previousSecondary = var3;
         this.preexistingWorldObjects = new HashSet<>();
      }

      private LumberPlan(
         SafehouseLumberjackJob.SawSource var1,
         CraftRecipe var2,
         InventoryItem var3,
         FactionBase.StorageAssignment var4,
         FactionBase.StorageAssignment var5,
         String var6,
         InventoryItem var7,
         InventoryItem var8,
         int var9,
         int var10,
         int var11
      ) {
         this.treeX = 0;
         this.treeY = 0;
         this.treeZ = 0;
         this.treeKey = null;
         this.workPoint = null;
         this.tree = null;
         this.axe = null;
         this.axeStorage = null;
         this.saw = var1.saw;
         this.sawStorage = var1.storage;
         this.sawRecipe = var2;
         this.sawLogs = true;
         this.processingOnly = true;
         this.storedLog = var3;
         this.logSourceStorage = var4;
         this.storedLogReservationKey = var6;
         this.woodStorage = var5;
         this.axeReservationKey = null;
         this.sawReservationKey = var1.reservationKey;
         this.borrowedAxe = false;
         this.borrowedSaw = var1.storage != null;
         this.previousPrimary = var7;
         this.previousSecondary = var8;
         this.preexistingWorldObjects = new HashSet<>();
         this.completedTrees = var9;
         this.totalLogsStored = var10;
         this.totalPlanksStored = var11;
         if (var3 != null) {
            this.logs.add(var3);
         }
      }

      static SafehouseLumberjackJob.LumberPlan storedLog(
         SafehouseLumberjackJob.SawSource var0,
         CraftRecipe var1,
         InventoryItem var2,
         FactionBase.StorageAssignment var3,
         FactionBase.StorageAssignment var4,
         String var5,
         InventoryItem var6,
         InventoryItem var7,
         int var8,
         int var9,
         int var10
      ) {
         return new SafehouseLumberjackJob.LumberPlan(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10);
      }

      static SafehouseLumberjackJob.LumberPlan sawCleanup(SafehouseLumberjackJob.SawSource var0, InventoryItem var1, InventoryItem var2) {
         return new SafehouseLumberjackJob.LumberPlan(var0, null, null, null, null, null, var1, var2, 0, 0, 0);
      }

      void setPhase(SafehouseLumberjackJob.Phase var1) {
         if (this.phase != var1) {
            this.phase = var1;
            this.pendingTask = null;
            this.pendingKind = null;
            this.pendingFailed = false;
            this.craftingLog = null;
            this.moveAttempts = 0;
            this.transferAttempts = 0;
            this.retryAfterMs = 0L;
         }
      }

      void clearMaterialDestination() {
         this.destinationItem = null;
         this.floorPlacement = null;
      }

      void requestStop(String var1) {
         this.stopAfterTree = true;
         this.stopTask = var1 != null ? var1 : "LUMBERJACK_SESSION_COMPLETE";
      }

      ArrayList<String> reservationKeys() {
         ArrayList var1 = new ArrayList();
         if (this.treeKey != null) {
            var1.add(this.treeKey);
         }

         if (this.axeReservationKey != null) {
            var1.add(this.axeReservationKey);
         }

         if (this.sawReservationKey != null) {
            var1.add(this.sawReservationKey);
         }

         if (this.storedLogReservationKey != null) {
            var1.add(this.storedLogReservationKey);
         }

         return var1;
      }

      String workKey() {
         if (this.treeKey != null) {
            return this.treeKey;
         } else {
            return this.storedLogReservationKey != null ? this.storedLogReservationKey : "cleanup";
         }
      }
   }

   private static enum PendingKind {
      MOVE,
      TRANSFER,
      CHOP,
      CRAFT;
   }

   private static enum Phase {
      FETCH_AXE_MOVE,
      FETCH_AXE_TRANSFER,
      FETCH_SAW_MOVE,
      FETCH_SAW_TRANSFER,
      FETCH_STORED_LOG_MOVE,
      FETCH_STORED_LOG_TRANSFER,
      MOVE_TREE,
      CHOP,
      COLLECT_LOGS,
      SAW_LOGS,
      MOVE_LOG_STORAGE,
      STORE_LOGS,
      SELECT_NEXT_TREE,
      RETURN_AXE_MOVE,
      RETURN_AXE_TRANSFER,
      RETURN_SAW_MOVE,
      RETURN_SAW_TRANSFER,
      FINISH;
   }

   private static final class Reservation {
      final String ownerKey;
      final long expiresAtMs;

      Reservation(String var1, long var2) {
         this.ownerKey = var1;
         this.expiresAtMs = var2;
      }
   }

   private static final class SawSource {
      final InventoryItem saw;
      final FactionBase.StorageAssignment storage;
      final String reservationKey;

      static SafehouseLumberjackJob.SawSource carried(InventoryItem var0) {
         return new SafehouseLumberjackJob.SawSource(var0, null, null);
      }

      static SafehouseLumberjackJob.SawSource borrowed(InventoryItem var0, FactionBase.StorageAssignment var1, String var2) {
         return new SafehouseLumberjackJob.SawSource(var0, var1, var2);
      }

      SawSource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3) {
         this.saw = var1;
         this.storage = var2;
         this.reservationKey = var3;
      }
   }

   private static final class WorkCandidate {
      final LumberAreaScanner.TreeRef tree;
      final NPCMoveTargets.Point point;
      final float distanceSq;

      WorkCandidate(LumberAreaScanner.TreeRef var1, NPCMoveTargets.Point var2, float var3) {
         this.tree = var1;
         this.point = var2;
         this.distanceSq = var3;
      }
   }
}
