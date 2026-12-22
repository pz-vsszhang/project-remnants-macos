package npcfw.safehouse;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCTranslation;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoZombie;
import zombie.vehicles.BaseVehicle;
import npcfw.core.NPCManager;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NavGrid;
import npcfw.safehouse.cooking.CookingStationSafety;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import org.joml.Vector2f;
import se.krka.kahlua.integration.LuaReturn;
import zombie.Lua.LuaManager;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.Literature;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoDeadBody;
import zombie.iso.objects.IsoWorldInventoryObject;

public final class SafehouseHaulerJob {
   private static final String BB_PLAN = "safehouse.hauler.plan";
   private static final String BB_COOLDOWN = "safehouse.hauler.cooldown";
   private static final String BB_SORT_CURSOR = "safehouse.hauler.sortCursor";
   private static final String BB_SEARCH_PENDING = "safehouse.hauler.searchPending";
   private static final String BB_CORPSE_PLAN = "safehouse.hauler.corpsePlan";
   private static final String BB_CORPSE_RELEASE = "safehouse.hauler.corpseRelease";
   private static final String BB_CORPSE_RELEASE_STARTED = "safehouse.hauler.corpseReleaseStarted";
   private static final String BB_HAD_WORK = "safehouse.hauler.hadWork";
   private static final String BB_WORLD_SCAN_COMPLETE = "safehouse.hauler.worldScanComplete";
   private static final String BB_SOURCE_EMPTY_REPORTED = "safehouse.hauler.sourceEmptyReported";
   private static final String BB_DEST_FULL_REPORTED = "safehouse.hauler.destinationFullReported";
   private static final String BB_SOURCE_BLOCKED_REPORTED = "safehouse.hauler.sourceBlockedReported";
   private static final String TASK_SOURCE = "SafehouseHauler";
   private static final float SCAN_COOLDOWN_SEC = 4.0F;
   private static final long WORLD_SCAN_STAGGER_MS = 750L;
   private static final long CORPSE_SCAN_STAGGER_MS = 750L;
   private static final long STORAGE_SCAN_STAGGER_MS = 25L;
   private static final int MAX_SORT_SEEDS = 128;
   private static final long SORT_BUDGET_NS = 2000000L;
   private static final float STRICT_INTERACTION_DIST_SQ = 0.42249995F;
   private static final int SCAN_RADIUS = 22;
   private static final int MAX_SCAN_TILES = 1500;
   private static final int MAX_CORPSE_SCAN_TILES = 1500;
   private static final int MAX_BATCH_ITEMS = 6;
   private static final float MAX_BATCH_WEIGHT = 8.0F;
   private static final float WORLD_BATCH_RADIUS_SQ = 30.25F;
   private static final int MAX_MOVE_ATTEMPTS = 2;
   private static final int MAX_TRANSFER_ATTEMPTS = 2;
   private static final long RESERVATION_TTL_MS = 25000L;
   private static final long CORPSE_RESERVATION_TTL_MS = 90000L;
   private static final long CORPSE_ACTION_TIMEOUT_MS = 8000L;
   private static final long CORPSE_APPROACH_RANGE_TIMEOUT_MS = 1500L;
   private static final long CORPSE_RELEASE_FORCE_MS = 3000L;
   private static final long FAILURE_COOLDOWN_MS = 18000L;
   private static final long CORPSE_FAILURE_COOLDOWN_MS = 60000L;
   private static final long HOUSEKEEPING_INTERVAL_MS = 5000L;
   private static final HashMap<String, SafehouseHaulerJob.Reservation> RESERVATIONS = new HashMap<>();
   private static final IdentityHashMap<IsoDeadBody, SafehouseHaulerJob.Reservation> CORPSE_RESERVATIONS = new IdentityHashMap<>();
   private static final HashMap<String, Long> FAILURE_COOLDOWNS = new HashMap<>();
   private static final HashMap<String, SafehouseHaulerJob.DirectCorpseCleanup> DIRECT_CORPSE_CLEANUPS = new HashMap<>();
   private static final HashMap<String, String> DIRECT_CORPSE_RESULTS = new HashMap<>();
   private static final HashMap<String, ItemContainer> TICK_STORAGE_CACHE = new HashMap<>();
   private static IdentityHashMap<InventoryItem, String> planRoleCache;
   private static SafehouseStorageAccess.CapacityProbe planCapacityProbe;
   private static long lastHousekeepingMs;
   private static final WeakHashMap<FactionBase, SafehouseHaulerJob.ScanProgress> SCANS = new WeakHashMap<>();

   private static SafehouseHaulerJob.ScanProgress scans(FactionBase var0) {
      return SCANS.computeIfAbsent(var0, var0x -> new SafehouseHaulerJob.ScanProgress());
   }

   private SafehouseHaulerJob() {
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      return var0 != null
         && (
            currentPlan(var0) != null
               || currentCorpsePlan(var0) != null
               || var0.getBlackboard().has("safehouse.hauler.corpseRelease")
               || SafehouseWorkRestController.isActive(var0)
         );
   }

   public static boolean isHandlingCorpse(IsoNPC var0) {
      return var0 != null && (var0.isDraggingCorpse() || currentCorpsePlan(var0) != null || var0.getBlackboard().has("safehouse.hauler.corpseRelease"));
   }

   public static void pauseForExternalAction(IsoNPC var0, String var1) {
      if (var0 != null) {
         SafehouseHaulerJob.HaulPlan var2 = currentPlan(var0);
         if (var2 != null) {
            renewReservation(var0, var2, System.currentTimeMillis());
            if (hasRunnableTask(var0)) {
               pausePlan(var0, var2, var1 != null ? var1 : "HAUL_PAUSED");
            } else {
               var2.clearStep(var2.pendingStep);
               setTask(var0, var1 != null ? var1 : "HAUL_PAUSED");
            }
         }
      }
   }

   public static boolean tickCorpseReleaseRecovery(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         SafehouseHaulerJob.CorpsePlan var1 = currentCorpsePlan(var0);
         if (var1 != null && !var1.party
            && (
               var0.getNPCData() == null
                  || !NPCManager.isBaseResident(var0.getNPCData())
                  || SafehouseJob.fromString(var0.getNPCData().safehouseJob) != SafehouseJob.HAULER
            )) {
            cancelCorpsePlan(var0, true);
         }

         if (!var0.getBlackboard().has("safehouse.hauler.corpseRelease")) {
            return false;
         } else {
            NPCMovementUtil.stopMovement(var0, true);
            if (!var0.isDraggingCorpse()) {
               clearCorpseReleaseRecovery(var0);
               return false;
            } else {
               long var2 = System.currentTimeMillis();
               long var4 = var0.getBlackboard().getLong("safehouse.hauler.corpseReleaseStarted", var2);

               try {
                  var0.setDoGrappleLetGo();
               } catch (Throwable var8) {
               }

               if (var2 - var4 >= 3000L) {
                  try {
                     var0.getWrappedGrappleable().LetGoOfGrappled("NPCFW corpse release recovery");
                     var0.getWrappedGrappleable().resetGrappleStateToDefault("NPCFW corpse release recovery");
                  } catch (Throwable var7) {
                  }
               }

               setTask(var0, "RELEASING_CORPSE");
               return true;
            }
         }
      }
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         SafehouseHaulerJob.DirectCorpseCleanup var3 = DIRECT_CORPSE_CLEANUPS.get(ownerKey(var0));
         boolean var4 = NPCManager.isBaseResident(var0.getNPCData()) && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.HAULER;
         boolean var5 = NPCManager.isBaseResident(var0.getNPCData()) && isCookingCleanup(var0) && var3 == null;
         if (!var4 && !var5 && var3 == null) {
            if (hasActiveRuntimeWork(var0)) {
               cancel(var0, true);
            }

            return false;
         } else if (var5 && SafehouseFoodSystem.hasActiveRuntimeWork(var0)) {
            pauseForExternalAction(var0, null);
            return false;
         } else {
            long var6 = System.currentTimeMillis();
            beginTickCaches();
            housekeep(var6);
            if (var0.isDead()) {
               cancel(var0, true);
               setIdle(var0);
               return false;
            } else if (!var2 && var0.getVehicle() == null && !var0.isAsleep()) {
               SafehouseHaulerJob.CorpsePlan var15 = currentCorpsePlan(var0);
               if (var15 == null) {
                  SafehouseHaulerJob.HaulPlan var9 = currentPlan(var0);
                  if (var9 != null && !var9.isValid(var0)) {
                     clearPlan(var0);
                     var9 = null;
                  }

                  boolean var10 = var3 == null && !var5 && SafehouseWorkRestController.shouldBegin(var0);
                  if (var10 && var9 != null) {
                     pausePlan(var0, var9, "HAULER_RESTING");
                  }

                  if (var10 || SafehouseWorkRestController.isActive(var0)) {
                     if (var9 != null) {
                        renewReservation(var0, var9, var6);
                     }

                     if (SafehouseWorkRestController.tick(var0, "HAULER_RESTING")) {
                        return true;
                     }
                  }

                  if (var9 != null) {
                     renewReservation(var0, var9, var6);
                     return tickPlan(var0, var9);
                  } else {
                     float var11 = var0.getBlackboard().getFloat("safehouse.hauler.cooldown", 0.0F);
                     if (var11 > 0.0F) {
                        var0.getBlackboard().set("safehouse.hauler.cooldown", Math.max(0.0F, var11 - var1));
                        setIdle(var0);
                        return false;
                     } else {
                        FactionBase var12 = SafehouseManager.getInstance().getBaseForNPC(var0);
                        if (var12 == null) {
                           setIdle(var0);
                           return false;
                        } else {
                           var15 = var5 ? null : findCorpsePlan(var0, var12, var6, var3);
                           if (var15 != null && reserveCorpsePlan(var0, var15, var6)) {
                              var0.getBlackboard().set("safehouse.hauler.corpsePlan", var15);
                              var0.getTaskRunner().reset(var0);
                              setTask(var0, "HAULING_CORPSE_PICKUP");
                              return tickCorpsePlan(var0, var15, var6);
                           } else if (var3 != null) {
                              String result = var3.result();
                              if (result != null) {
                                 DIRECT_CORPSE_CLEANUPS.remove(ownerKey(var0));
                                 DIRECT_CORPSE_RESULTS.put(ownerKey(var0), result);
                                 setIdle(var0);
                                 return false;
                              } else {
                                 setTask(var0, "HAULING_CORPSE_SCAN");
                                 return true;
                              }
                           } else if (var12.storageAssignments.isEmpty()) {
                              setIdle(var0);
                              return false;
                           } else if (!claimStorageScanWindow(var0, var12, var6)) {
                              setIdle(var0);
                              return false;
                           } else {
                              var9 = findPlan(var0, var12, var6);
                              if (var9 != null && reservePlan(var0, var9, var6)) {
                                 var0.getBlackboard().remove("safehouse.hauler.sourceEmptyReported");
                                 var0.getBlackboard().remove("safehouse.hauler.destinationFullReported");
                                 var0.getBlackboard().remove("safehouse.hauler.sourceBlockedReported");
                                 var0.getBlackboard().set("safehouse.hauler.plan", var9);
                                 var0.getTaskRunner().reset(var0);
                                 boolean var14;
                                 if (var9.phase == SafehouseHaulerJob.Phase.FETCH) {
                                    setTask(var0, "HAUL_FETCH");
                                    var14 = queuePlanMove(var0, var9, var9.firstSourcePoint(), SafehouseHaulerJob.Step.MOVE_SOURCE);
                                 } else {
                                    setTask(var0, "HAUL_DELIVER");
                                    var14 = queuePlanMove(var0, var9, var9.destinationPoint, SafehouseHaulerJob.Step.MOVE_DESTINATION);
                                 }

                                 if (!var14) {
                                    abandonPlan(var0, var9, "move queue unavailable");
                                    return false;
                                 } else {
                                    return true;
                                 }
                              } else if (var9 == null && var0.getBlackboard().getBool("safehouse.hauler.searchPending", false)) {
                                 setIdle(var0);
                                 return false;
                              } else {
                                 if (!var5) {
                                    reportNoPlan(var0, var12);
                                 }

                                 var0.getBlackboard().set("safehouse.hauler.cooldown", 4.0F);
                                 setIdle(var0);
                                 return false;
                              }
                           }
                        }
                     }
                  }
               } else if (!var15.isValid(var0)) {
                  abandonCorpsePlan(var0, var15, "corpse state changed");
                  return true;
               } else {
                  renewCorpseReservation(var0, var15, var6);
                  return tickCorpsePlan(var0, var15, var6);
               }
            } else {
               cancelCorpsePlan(var0, true);
               SafehouseWorkRestController.cancel(var0, true);
               if (tickCorpseReleaseRecovery(var0)) {
                  return true;
               } else {
                  SafehouseHaulerJob.HaulPlan var8 = currentPlan(var0);
                  if (var8 != null) {
                     renewReservation(var0, var8, var6);
                     pausePlan(var0, var8, var2 ? "HAUL_PAUSED_THREAT" : "HAUL_PAUSED");
                  } else {
                     setIdle(var0);
                  }

                  return false;
               }
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tickPlan(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1) {
      claimTaskRunner(var0);
      if (var1.phase == SafehouseHaulerJob.Phase.FETCH) {
         SafehouseHaulerJob.BatchEntry var4 = var1.nextFetchEntry(var0);
         if (var4 == null) {
            var1.clearStep(SafehouseHaulerJob.Step.PICKUP);
            var1.clearStep(SafehouseHaulerJob.Step.MOVE_SOURCE);
            if (var1.nextStoreEntry(var0) == null) {
               finishPlan(var0, var1);
               return true;
            } else if (!beginDelivery(var0, var1)) {
               abandonPlan(var0, var1, "delivery move unavailable");
               return false;
            } else {
               return true;
            }
         } else {
            var1.activeEntry = var4;
            if (SafehouseLeisureSystem.isItemInUse(var4.item)) {
               var1.skipEntry(var4);
               return true;
            } else if (!var4.hasSourceItem()) {
               var1.skipEntry(var4);
               return true;
            } else if (var4.sourceType != SafehouseHaulerJob.SourceType.STORAGE
               || canTakeStored(var0, var4.sourceStorage, var4.item)
                  && (
                     !CookingStationSafety.isCookingStation(resolveStorage(var4.sourceStorage))
                        || storageCanAccept(resolveStorage(var1.destinationStorage), var4.item, var0)
                  )) {
               if (isAtPoint(var0, var4.sourcePoint)) {
                  cancelArrivedPlanMove(var0);
                  var1.clearStep(SafehouseHaulerJob.Step.MOVE_SOURCE);
                  if (!canReachSource(var0, var4)) {
                     if (recoverSourceAccess(var0, var1, var4)) {
                        setTask(var0, "HAUL_FETCH");
                        return true;
                     } else {
                        return skipFailedEntry(var0, var1, var4, SafehouseHaulerJob.Step.MOVE_SOURCE, "source access blocked");
                     }
                  } else if (!var0.getInventory().hasRoomFor(var0, var4.item)) {
                     GibberishBridge.emit(var0, "Hauler|Inventory is full during haul");
                     if (var1.nextStoreEntry(var0) == null) {
                        return skipFailedEntry(var0, var1, var4, SafehouseHaulerJob.Step.PICKUP, "inventory full");
                     } else if (beginDelivery(var0, var1)) {
                        return true;
                     } else {
                        abandonPlan(var0, var1, "inventory-full delivery unavailable");
                        return false;
                     }
                  } else if (var1.stepFailed(SafehouseHaulerJob.Step.PICKUP, 2, var0)) {
                     return skipFailedEntry(var0, var1, var4, SafehouseHaulerJob.Step.PICKUP, "pickup failed");
                  } else if (!ensurePickupTransfer(var0, var1, var4)) {
                     return skipFailedEntry(var0, var1, var4, SafehouseHaulerJob.Step.PICKUP, "pickup unavailable");
                  } else {
                     setTask(var0, "HAUL_PICKUP " + var1.completedPickupCount(var0) + "/" + var1.entries.size());
                     return true;
                  }
               } else if (var1.stepFailed(SafehouseHaulerJob.Step.MOVE_SOURCE, 2, var0)) {
                  return skipFailedEntry(var0, var1, var4, SafehouseHaulerJob.Step.MOVE_SOURCE, "move to source failed");
               } else if (!queuePlanMove(var0, var1, var4.sourcePoint, SafehouseHaulerJob.Step.MOVE_SOURCE)) {
                  return skipFailedEntry(var0, var1, var4, SafehouseHaulerJob.Step.MOVE_SOURCE, "move to source unavailable");
               } else {
                  setTask(var0, "HAUL_FETCH");
                  return true;
               }
            } else {
               var0.getTaskRunner().reset(var0);
               var1.skipEntry(var4);
               var1.clearStep(var1.pendingStep);
               return true;
            }
         }
      } else {
         SafehouseHaulerJob.BatchEntry var2 = var1.nextStoreEntry(var0);
         if (var2 == null) {
            var1.clearStep(SafehouseHaulerJob.Step.STORE);
            finishPlan(var0, var1);
            return true;
         } else {
            var1.activeEntry = var2;
            if (SafehouseLeisureSystem.isItemInUse(var2.item)) {
               var1.skipEntry(var2);
               return true;
            } else if (NPCItemTransferExecutor.isProtectedEquippedItem(var0, var2.item)) {
               var1.skipEntry(var2);
               return true;
            } else {
               ItemContainer var3 = resolveStorage(var1.destinationStorage);
               if (var3 == null) {
                  abandonPlan(var0, var1, "destination unavailable");
                  return false;
               } else if (!storageCanAccept(var3, var2.item, var0)) {
                  if (!var1.destinationFullReported) {
                     GibberishBridge.emit(var0, "Hauler|Assigned destination is full");
                     DebugLog.log(
                        "[NPCFW] Hauler storage rejected npc="
                           + ownerKey(var0)
                           + " storage="
                           + storageKey(var1.destinationStorage)
                           + " item="
                           + var2.item.getFullType()
                           + " weight="
                           + var2.item.getUnequippedWeight()
                           + " used="
                           + var3.getCapacityWeight()
                           + " capacity="
                           + var3.getCapacity()
                           + " effectiveCapacity="
                           + var3.getEffectiveCapacity(var0)
                           + " itemAllowed="
                           + SafehouseStorageAccess.storageAllows(var3, var2.item)
                     );
                     var1.destinationFullReported = true;
                  }

                  rememberFailure(var2, System.currentTimeMillis());
                  var1.skipEntry(var2);
                  return true;
               } else if (!isAtPoint(var0, var1.destinationPoint)) {
                  if (var1.stepFailed(SafehouseHaulerJob.Step.MOVE_DESTINATION, 2, var0)) {
                     abandonPlan(var0, var1, "move to destination failed");
                     return false;
                  } else if (!queuePlanMove(var0, var1, var1.destinationPoint, SafehouseHaulerJob.Step.MOVE_DESTINATION)) {
                     abandonPlan(var0, var1, "move to destination unavailable");
                     return false;
                  } else {
                     setTask(var0, "HAUL_DELIVER");
                     return true;
                  }
               } else {
                  cancelArrivedPlanMove(var0);
                  var1.clearStep(SafehouseHaulerJob.Step.MOVE_DESTINATION);
                  if (!NPCContainerAccess.canReachContainer(var0, var3)) {
                     if (recoverDestinationAccess(var0, var1)) {
                        setTask(var0, "HAUL_DELIVER");
                        return true;
                     } else {
                        abandonPlan(var0, var1, "destination access blocked");
                        return false;
                     }
                  } else if (var1.stepFailed(SafehouseHaulerJob.Step.STORE, 2, var0)) {
                     return skipFailedEntry(var0, var1, var2, SafehouseHaulerJob.Step.STORE, "store failed");
                  } else if (!ensureStoreTransfer(var0, var1, var2, var3)) {
                     return skipFailedEntry(var0, var1, var2, SafehouseHaulerJob.Step.STORE, "store unavailable");
                  } else {
                     setTask(var0, "HAUL_STORE " + var1.completedStoreCount() + "/" + var1.entries.size());
                     return true;
                  }
               }
            }
         }
      }
   }

   // Direct party orders use a temporary destination, never the base's cleanup zone.
   public static String haulBody(IsoNPC npc, IsoDeadBody body, IsoGridSquare dest, float delta) {
      CorpsePlan plan = currentCorpsePlan(npc);
      long now = System.currentTimeMillis();
      if (plan == null) {
         if (dest == null || !isHaulableCorpse(body)) return "blocked";
         plan = new CorpsePlan(body, new FactionBase.CorpseZone(dest.getX(),dest.getY(),dest.getZ()));
         if (!reserveCorpsePlan(npc,plan,now)) return "busy";
         plan.party = true;
         npc.getBlackboard().set(BB_CORPSE_PLAN,plan);
         npc.getTaskRunner().reset(npc);
      }
      if (!plan.party || plan.corpse != body) return "busy";
      renewCorpseReservation(npc,plan,now);
      tickCorpsePlan(npc,plan,now);
      if (currentCorpsePlan(npc) == null) return plan.delivered ? "done" : "blocked";
      if (!npc.isCurrentActionPathfinding()) npc.getTaskRunner().tick(npc,delta);
      return "running";
   }

   public static ItemContainer partyBodyInventory(IsoNPC npc) {
      CorpsePlan plan = currentCorpsePlan(npc);
      return plan != null && plan.party ? plan.inventory : null;
   }

   public static void stopPartyBody(IsoNPC npc) {
      CorpsePlan plan = currentCorpsePlan(npc);
      if (plan != null && plan.party) cancelCorpsePlan(npc,true);
   }

   private static boolean tickCorpsePlan(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1, long var2) {
      claimTaskRunner(var0);
      if (var1.phase == SafehouseHaulerJob.CorpsePhase.APPROACH) {
         boolean var7 = NavGrid.levelOf(var0) == NavGrid.levelOf(var1.corpse) && var1.corpse.canBeGrabbedFrom(var0.getX(), var0.getY());
         boolean var5 = var1.approachTask != null
            && var1.approachPoint != null
            && var1.approachTask.status == NPCTask.Status.COMPLETED
            && NPCMoveTargets.isOnTargetTile(var0, var1.approachPoint.x, var1.approachPoint.y, var1.approachPoint.z);
         if (var5 && var7) {
            return beginCorpseGrab(var0, var1, var2);
         } else {
            if (var1.approachTask != null && var1.approachTask.status == NPCTask.Status.COMPLETED) {
               var0.getTaskRunner().reset(var0);
               var1.approachTask = null;
               var1.grabRangeEnteredAtMs = 0L;
            }

            if (!var7 || var1.approachTask == null) {
               var1.grabRangeEnteredAtMs = 0L;
            } else if (var1.grabRangeEnteredAtMs == 0L) {
               var1.grabRangeEnteredAtMs = var2;
            } else if (var2 - var1.grabRangeEnteredAtMs >= 1500L) {
               return beginCorpseGrab(var0, var1, var2);
            }

            if (hasRunnableTask(var0) || var1.moveAttempts < 4 && queueCorpseApproach(var0, var1)) {
               setTask(var0, "HAULING_CORPSE_FETCH");
               return true;
            } else {
               abandonCorpsePlan(var0, var1, "move near corpse failed");
               return false;
            }
         }
      } else if (var1.phase == SafehouseHaulerJob.CorpsePhase.GRAB) {
         if (!var1.actionQueued) {
            if (!Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueCorpseGrab", var0, var1.corpse))) {
               if (retryCorpseApproach(var0, var1)) {
                  return true;
               }

               abandonCorpsePlan(var0, var1, "corpse pickup unavailable");
               return false;
            }

            var1.actionQueued = true;
            var1.actionStartedAtMs = var2;
         }

         // The timed action can finish before the grapple animation starts.
         if (var0.isDraggingCorpse() && draggingOwnBody(var0, var1) && !var0.getWrappedGrappleable().isPickingUpBody()) {
            var0.getTaskRunner().reset(var0);
            var1.phase = SafehouseHaulerJob.CorpsePhase.MOVE_ZONE;
            var1.actionQueued = false;
            var1.moveAttempts = 0;
            setTask(var0, "DRAGGING_CORPSE_TO_ZONE");
            if (!queueCorpseZoneMove(var0, var1)) {
               abandonCorpsePlan(var0, var1, "corpse zone move unavailable");
               return false;
            } else {
               return true;
            }
         } else if (var2 - var1.actionStartedAtMs <= CORPSE_ACTION_TIMEOUT_MS * 2 && !"failed".equals(callLuaString("NPCFW_corpseActionStatus", var0))) {
            setTask(var0, "HAULING_CORPSE_PICKUP");
            return true;
         } else if (!var0.isGrappling() && isHaulableCorpse(var1.corpse) && retryCorpseApproach(var0, var1)) {
            return true;
         } else {
            abandonCorpsePlan(var0, var1, "corpse pickup failed");
            return false;
         }
      } else if (var1.phase != SafehouseHaulerJob.CorpsePhase.MOVE_ZONE) {
         if (var1.phase == SafehouseHaulerJob.CorpsePhase.DROP) {
            if (!var1.actionQueued) {
               if (!var0.isDraggingCorpse()) {
                  abandonCorpsePlan(var0, var1, "corpse dropped before zone");
                  return false;
               }

               if (!Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueCorpseDrop", var0))) {
                  abandonCorpsePlan(var0, var1, "corpse drop unavailable");
                  return false;
               }

               var1.actionQueued = true;
               var1.actionStartedAtMs = var2;
            }

            String var4 = callLuaString("NPCFW_corpseActionStatus", var0);
            if ("complete".equals(var4) && !var0.isDraggingCorpse()) {
               if (var1.inventory != null && var1.inventory.getParent() instanceof IsoDeadBody
                     && atCorpseZone(((IsoDeadBody)var1.inventory.getParent()).getSquare(), var1.zone)) {
                  DebugLog.log("[NPCFW] Corpse delivered at " + var1.inventory.getParent().getX() + "," + var1.inventory.getParent().getY());
                  var1.delivered = true;
                  finishCorpsePlan(var0, var1);
               } else {
                  if (var2 - var1.actionStartedAtMs < CORPSE_ACTION_TIMEOUT_MS) return true;
                  abandonCorpsePlan(var0, var1, "corpse dropped outside zone");
               }

               return true;
            } else if (!"failed".equals(var4) && !"cancelled".equals(var4) && var2 - var1.actionStartedAtMs <= 8000L) {
               setTask(var0, "HAULING_CORPSE_DROP");
               return true;
            } else {
               abandonCorpsePlan(var0, var1, "corpse drop failed");
               return false;
            }
         } else {
            abandonCorpsePlan(var0, var1, "unknown corpse phase");
            return false;
         }
      } else if (!var0.isDraggingCorpse()) {
         abandonCorpsePlan(var0, var1, "corpse dropped before zone");
         return false;
      } else if (!var1.detouring && readyToDrop(var0, var1)
            && zoneOpen(var0, var1.zone)) {
         var0.getTaskRunner().reset(var0);
         var1.zoneTask = null;
         var1.phase = SafehouseHaulerJob.CorpsePhase.DROP;
         var1.actionQueued = false;
         setTask(var0, "HAULING_CORPSE_DROP");
         return tickCorpsePlan(var0, var1, var2);
      } else if (continueDrag(var0, var1, var2)) {
         setTask(var0, "DRAGGING_CORPSE_TO_ZONE");
         return true;
      } else {
         abandonCorpsePlan(var0, var1, "move corpse to zone failed");
         return false;
      }
   }

   private static boolean beginCorpseGrab(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1, long var2) {
      if (!zoneOpen(var0, var1.zone)) {
         cancelCorpsePlan(var0, false);
         return false;
      }
      var0.getTaskRunner().reset(var0);
      var1.approachTask = null;
      var1.approachPoint = null;
      var1.grabRangeEnteredAtMs = 0L;
      var1.phase = SafehouseHaulerJob.CorpsePhase.GRAB;
      var0.faceThisObject(var1.corpse);
      setTask(var0, "HAULING_CORPSE_PICKUP");
      return tickCorpsePlan(var0, var1, var2);
   }

   private static boolean queueCorpseApproach(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1) {
      if (var0 == null) {
         return false;
      } else {
         NPCMoveTargets.Point var2 = nativeCorpseGrabPoint(var0, var1);
         if (var2 == null) {
            return false;
         } else {
            NPCTask var3 = NPCMoveTargets.moveToPreciseInteractionPoint(var2, "SafehouseHauler");
            NPCMoveTargets.markWalkOnly(var3);
            var3.setExtra("corpseHaul", true);
            var0.getTaskRunner().addTask(var0, var3);
            var1.approachTask = var3;
            var1.approachPoint = var2;
            var1.grabRangeEnteredAtMs = 0L;
            var1.moveAttempts++;
            return true;
         }
      }
   }

   private static NPCMoveTargets.Point nativeCorpseGrabPoint(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1) {
      IsoDeadBody var2 = var1 != null ? var1.corpse : null;
      if (var0 != null && var2 != null && var2.getSquare() != null) {
         int z = NavGrid.levelOf(var2);
         // A bumper can overlap the tile without covering the body.
         BaseVehicle vehicle = var2.getSquare().getVehicleContainer();
         if (vehicle != null && (vehicle.getPoly() == null || vehicle.getPoly().containsPoint(var2.getX(), var2.getY()))) {
            blocked(var0, true);
            return null;
         }
         Vector2f head = var2.getGrabHeadPosition(new Vector2f());
         Vector2f legs = var2.getGrabLegsPosition(new Vector2f());
         NPCMoveTargets.Point best = null;
         int grip = 0;
         float cost = Float.MAX_VALUE;
         // Two native grips, then tile centres reachable by the vanilla grab action.
         for (int i = 0; i < 11; i++) {
            if (i == 2 && best != null) break;
            float x = i == 0 ? head.x : i == 1 ? legs.x : var2.getSquare().getX() + (i - 2) % 3 - 0.5F;
            float y = i == 0 ? head.y : i == 1 ? legs.y : var2.getSquare().getY() + (i - 2) / 3 - 0.5F;
            if ((var1.triedGrips & (1 << i)) != 0 || !var2.canBeGrabbedFrom(x, y) || !var0.canStandAt(x, y, z)) continue;
            float distance = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), x, y);
            if (distance < cost) {
               best = new NPCMoveTargets.Point(x, y, z);
               cost = distance;
               grip = i;
            }

         }
         if (best != null) {
            var1.triedGrips |= 1 << grip;
            if (vehicle != null) DebugLog.log("[NPCFW] Corpse beside vehicle at " + var2.getX() + "," + var2.getY() + " grip=" + best.x + "," + best.y);
         }
         return best;
      }
      return null;
   }

   private static boolean draggingOwnBody(IsoNPC npc, CorpsePlan plan) {
      return npc.getGrapplingTarget() instanceof IsoZombie
         && ((IsoZombie)npc.getGrapplingTarget()).getInventory() == plan.inventory;
   }

   private static void blocked(IsoNPC npc, boolean vehicle) {
      long now = System.currentTimeMillis();
      String key = "safehouse.hauler.blockedUntil";
      if (npc.getBlackboard().getLong(key, 0L) > now) return;
      npc.getBlackboard().set(key, now + 30000L);
      String message = vehicle
         ? NPCTranslation.text("IGUI_NPCFW_CorpseVehicle", "A vehicle is in the way. Can you move it?")
         : NPCTranslation.text("IGUI_NPCFW_CorpseBlocked", "I can't move the body. Can you clear the way?");
      DebugLog.log("[NPCFW] Corpse blocked: " + message);
      npc.Say(message);
   }

   private static boolean zoneOpen(IsoNPC npc, FactionBase.CorpseZone zone) {
      IsoGridSquare tile = IsoWorld.instance.currentCell.getGridSquare(zone.x, zone.y, zone.z);
      boolean car = tile != null && tile.getVehicleContainer() != null;
      if (!car && NavGrid.isWalkable(tile)) return true;
      blocked(npc, car);
      return false;
   }

   private static boolean readyToDrop(IsoNPC npc, CorpsePlan plan) {
      if (NavGrid.levelOf(npc) != plan.zone.z) return false;
      float x = plan.zone.x + 0.5F, y = plan.zone.y + 0.5F;
      if (plan.aligning) {
         return NPCMoveTargets.distanceSq(npc.getX(), npc.getY(), plan.zoneTask.targetX, plan.zoneTask.targetY) < 0.04F;
      }
      if (NPCMoveTargets.distanceSq(npc.getX(), npc.getY(), x, y) > 0.04F) return false;
      // BwdDrag trails the actor. Take one short step beyond the centre if clear.
      IsoZombie body = (IsoZombie)npc.getGrapplingTarget();
      float dx = npc.getX() - body.getX(), dy = npc.getY() - body.getY();
      float length = (float)Math.hypot(dx, dy);
      if (length < 0.3F) return true;
      float tx = x + dx / length * 0.75F, ty = y + dy / length * 0.75F;
      if (!npc.canStandAt(tx, ty, plan.zone.z) || NavGrid.lineBlocked(x, y, tx, ty, plan.zone.z)) return true;
      npc.getTaskRunner().reset(npc);
      plan.aligning = true;
      queueDrag(npc, plan, tx, ty);
      return false;
   }

   private static boolean continueDrag(IsoNPC npc, CorpsePlan plan, long now) {
      boolean reachedDetour = plan.detouring && NPCMoveTargets.distanceSq(npc.getX(), npc.getY(),
         plan.zoneTask.targetX, plan.zoneTask.targetY) < 0.16F;
      if (!reachedDetour && hasRunnableTask(npc)) {
         if (NPCMoveTargets.distanceSq(npc.getX(), npc.getY(), plan.lastX, plan.lastY) > 0.16F) {
            plan.lastProgress = now;
            plan.lastX = npc.getX();
            plan.lastY = npc.getY();
         }
         if (now - plan.lastProgress < 5000L) return true;
      }
      npc.getTaskRunner().reset(npc);
      if (reachedDetour) {
         plan.detouring = false;
         return queueCorpseZoneMove(npc, plan);
      }
      if (plan.aligning || !zoneOpen(npc, plan.zone)) return false;
      // ponytail: two lateral retries. Leave longer routes to MoveToSmart.
      float dx = plan.zone.x + 0.5F - npc.getX(), dy = plan.zone.y + 0.5F - npc.getY();
      float len = (float)Math.hypot(dx, dy);
      while (len > 0 && plan.detours < 2 && NavGrid.levelOf(npc) == plan.zone.z) {
         float offset = plan.detours++ == 0 ? 4F : -4F;
         float x = npc.getX() - dy / len * offset, y = npc.getY() + dx / len * offset;
         if (!npc.canStandAt(x, y, plan.zone.z) || NavGrid.lineBlocked(npc.getX(), npc.getY(), x, y, plan.zone.z)) continue;
         plan.detouring = true;
         return queueDrag(npc, plan, x, y);
      }
      return false;
   }

   private static boolean queueCorpseZoneMove(IsoNPC npc, CorpsePlan plan) {
      return zoneOpen(npc, plan.zone) && queueDrag(npc, plan, plan.zone.x + 0.5F, plan.zone.y + 0.5F);
   }

   private static boolean queueDrag(IsoNPC var0, CorpsePlan var1, float x, float y) {
      if (var0 != null && var1 != null && var1.zone != null) {
         var1.lastProgress = System.currentTimeMillis();
         var1.lastX = var0.getX();
         var1.lastY = var0.getY();
         DebugLog.log("[NPCFW] Corpse drag from " + var1.lastX + "," + var1.lastY + " to " + x + "," + y);
         NPCTask var2 = NPCMoveTargets.markPreciseArrival(new NPCTask("MoveToSmart", x, y, var1.zone.z));
         var2.setExtra("source", "SafehouseHauler");
         NPCMoveTargets.markWalkOnly(var2);
         var2.setExtra("corpseHaul", true);
         var0.getTaskRunner().addTask(var0, var2);
         var1.zoneTask = var2;
         var1.moveAttempts++;
         return true;
      } else {
         return false;
      }
   }

   private static boolean retryCorpseApproach(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1) {
      callLuaBoolean("NPCFW_cancelCorpseActions", var0, Boolean.FALSE);
      var0.clearTimedActionPathMovement();
      var0.getTaskRunner().reset(var0);
      var1.phase = SafehouseHaulerJob.CorpsePhase.APPROACH;
      var1.approachTask = null;
      var1.approachPoint = null;
      var1.grabRangeEnteredAtMs = 0L;
      var1.actionQueued = false;
      var1.actionStartedAtMs = 0L;
      if (var1.moveAttempts < 4 && queueCorpseApproach(var0, var1)) {
         setTask(var0, "HAULING_CORPSE_FETCH");
         return true;
      } else {
         return false;
      }
   }

   private static SafehouseHaulerJob.CorpsePlan findCorpsePlan(IsoNPC var0, FactionBase var1, long var2, DirectCorpseCleanup direct) {
      FactionBase.CorpseZone var4 = var1 != null ? var1.corpseZone : null;
      IsoCell var5 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      if (var0 != null && var4 != null && var5 != null && !SafehouseManager.getInstance().isClaimedTile(var1, var4.x, var4.y)) {
         ScanProgress progress = direct == null ? scans(var1) : direct.progress;
         if (var2 < progress.nextCorpseScanMs) return null;
         IsoGridSquare var6 = var5.getGridSquare(var4.x, var4.y, var4.z);
         if (direct != null ? direct.canScan(var6 != null && var6.getVehicleContainer() != null, NavGrid.isWalkable(var6))
                            : var6 != null && zoneOpen(var0, var4)) {
            SafehouseHaulerJob.CorpsePlan var7 = null;
            float var8 = Float.MAX_VALUE;
            int var9 = Math.min(var1.minZ, var1.maxZ);
            int var10 = Math.max(var1.minZ, var1.maxZ);
            int var11 = var10 - var9 + 1;
            long var12 = corpseScanVolume(var1, var11);
            long var14 = claimCorpseScanWindow(var1, var12, var2, progress);
            if (var14 < 0L) {
               return null;
            } else {
               long var16 = 0L;
               int var18 = 0;

               for (FactionBase.Area var20 : var1.areas) {
                  if (var20 != null) {
                     for (int var21 = var9; var21 <= var10; var21++) {
                        for (int var22 = var20.minY; var22 <= var20.maxY; var22++) {
                           for (int var23 = var20.minX; var23 <= var20.maxX; var23++) {
                              if (var16++ >= var14) {
                                 if (var18++ >= MAX_CORPSE_SCAN_TILES) {
                                    return var7;
                                 }

                                 IsoGridSquare var24 = var5.getGridSquare(var23, var22, var21);
                                 if (direct != null && var24 == null && var5.getChunkForGridSquare(var23, var22, var21) == null) {
                                    direct.reason = "safehouse area not loaded";
                                    return null;
                                 }
                                 if (var24 != null && var24.getDeadBodys() != null) {
                                    for (IsoDeadBody var26 : var24.getDeadBodys()) {
                                       if (!isHaulableCorpse(var26) || atCorpseZone(var26.getSquare(), var4)) continue;
                                       if (isFailureCooling(corpseFailureKey(var26.getContainer()), var2)
                                             || isCorpseReservedByOther(var0, var26, var2)) {
                                          if (direct != null) direct.deferred = true;
                                       } else {
                                          float var27 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var26.getX(), var26.getY());
                                          if (var21 != NavGrid.levelOf(var0)) {
                                             var27 += 64.0F * Math.abs(var21 - NavGrid.levelOf(var0));
                                          }

                                          if (var27 < var8) {
                                             var8 = var27;
                                             var7 = new SafehouseHaulerJob.CorpsePlan(var26, var4);
                                          }
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }

               if (direct != null && var7 == null) direct.endSweep();
               return var7;
            }
         } else {
            return null;
         }
      } else {
         if (direct != null) direct.reason = "corpse zone unavailable";
         return null;
      }
   }

   private static long corpseScanVolume(FactionBase var0, int var1) {
      long var2 = 0L;
      if (var0 != null && var1 > 0) {
         for (FactionBase.Area var5 : var0.areas) {
            if (var5 != null) {
               var2 += (long)(var5.maxX - var5.minX + 1) * (var5.maxY - var5.minY + 1) * var1;
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   private static synchronized long claimCorpseScanWindow(FactionBase var0, long var1, long var3, ScanProgress var5) {
      if (var1 > 0L && var3 >= var5.nextCorpseScanMs) {
         var5.nextCorpseScanMs = var3 + CORPSE_SCAN_STAGGER_MS;
         StringBuilder var6 = new StringBuilder().append(var0.baseId).append('|').append(var0.minZ).append(':').append(var0.maxZ);

         for (FactionBase.Area var8 : var0.areas) {
            if (var8 != null) {
               var6.append('|').append(var8.minX).append(':').append(var8.minY).append(':').append(var8.maxX).append(':').append(var8.maxY);
            }
         }

         String var10 = var6.toString();
         if (!var10.equals(var5.corpseScanSignature)) {
            var5.corpseScanSignature = var10;
            var5.corpseScanOffset = 0L;
         }

         long var11 = Math.min(var5.corpseScanOffset, var1 - 1L);
         var5.corpseScanOffset = var11 + MAX_CORPSE_SCAN_TILES;
         if (var5.corpseScanOffset >= var1) {
            var5.corpseScanOffset = 0L;
         }

         return var11;
      } else {
         return -1L;
      }
   }

   public static boolean isHaulableCorpse(IsoDeadBody var0) {
      try {
         return var0 != null && !var0.isAnimal() && var0.getSquare() != null && var0.getSquare().getStaticMovingObjects().contains(var0);
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isCorpseInsideSafehouse(FactionBase var0, IsoDeadBody var1) {
      IsoGridSquare var2 = var1 != null ? var1.getSquare() : null;
      return var2 != null && SafehouseManager.getInstance().isClaimedTile(var0, var2.getX(), var2.getY());
   }

   static boolean atCorpseZone(IsoGridSquare tile, FactionBase.CorpseZone zone) {
      return tile != null && zone != null && tile.getX() == zone.x && tile.getY() == zone.y && tile.getZ() == zone.z;
   }

   private static void finishCorpsePlan(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1) {
      SafehouseHaulerJob.DirectCorpseCleanup var2 = DIRECT_CORPSE_CLEANUPS.get(ownerKey(var0));
      if (var2 != null) {
         var2.moved++;
         var2.progress.corpseScanOffset = 0;
         var2.deferred = false;
      }

      clearCorpseReleaseRecovery(var0);
      releaseCorpseReservation(var0, var1);
      var0.getBlackboard().remove("safehouse.hauler.corpsePlan");
      stopCorpseMovement(var0);
      var0.getBlackboard().set("safehouse.hauler.cooldown", 0.35F);
      setTask(var0, "CORPSE_DELIVERED");
   }

   private static void abandonCorpsePlan(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1, String var2) {
      callLuaBoolean("NPCFW_cancelCorpseActions", var0, Boolean.TRUE);
      beginCorpseReleaseRecovery(var0);
      DirectCorpseCleanup direct = DIRECT_CORPSE_CLEANUPS.remove(ownerKey(var0));
      if (direct != null) DIRECT_CORPSE_RESULTS.put(ownerKey(var0), direct.blocked(var2));
      rememberCorpseFailure(var1, System.currentTimeMillis());
      releaseCorpseReservation(var0, var1);
      var0.getBlackboard().remove("safehouse.hauler.corpsePlan");
      stopCorpseMovement(var0);
      var0.getBlackboard().set("safehouse.hauler.cooldown", 4.0F);
      DebugLog.log("[NPCFW] Hauler corpse plan abandoned (" + var2 + ") phase=" + var1.phase + " at " + var0.getX() + "," + var0.getY());
      if (var2.contains("move") || var2.contains("pickup")) {
         float x = var1.zoneTask == null ? var1.corpse.getX() : var1.zone.x + 0.5F;
         float y = var1.zoneTask == null ? var1.corpse.getY() : var1.zone.y + 0.5F;
         blocked(var0, VehicleAccess.lineIntersectsVehicle(var0.getX(), var0.getY(), x, y, NavGrid.levelOf(var0), null));
      }
   }

   private static void cancelCorpsePlan(IsoNPC var0, boolean var1) {
      SafehouseHaulerJob.CorpsePlan var2 = currentCorpsePlan(var0);
      if (var2 != null) {
         callLuaBoolean("NPCFW_cancelCorpseActions", var0, var1);
         if (var1) {
            beginCorpseReleaseRecovery(var0);
         }

         releaseCorpseReservation(var0, var2);
         var0.getBlackboard().remove("safehouse.hauler.corpsePlan");
         stopCorpseMovement(var0);
      }
   }

   private static void stopCorpseMovement(IsoNPC var0) {
      var0.clearTimedActionPathMovement();
      var0.getTaskRunner().reset(var0);
      NPCMovementUtil.stopMovement(var0, true);
   }

   private static void beginCorpseReleaseRecovery(IsoNPC var0) {
      if (var0 != null && var0.isDraggingCorpse()) {
         if (!var0.getBlackboard().has("safehouse.hauler.corpseRelease")) {
            var0.getBlackboard().set("safehouse.hauler.corpseReleaseStarted", System.currentTimeMillis());
         }

         var0.getBlackboard().set("safehouse.hauler.corpseRelease", true);
         NPCMovementUtil.stopMovement(var0, true);

         try {
            var0.setDoGrappleLetGo();
         } catch (Throwable var2) {
         }
      }
   }

   private static void clearCorpseReleaseRecovery(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.hauler.corpseRelease");
         var0.getBlackboard().remove("safehouse.hauler.corpseReleaseStarted");
      }
   }

   public static void cancel(IsoNPC var0, boolean var1) {
      if (var0 != null) {
         clearPlan(var0);
         if (currentCorpsePlan(var0) != null) {
            cancelCorpsePlan(var0, var1);
         } else if (var1 && var0.isDraggingCorpse()) {
            callLuaBoolean("NPCFW_cancelCorpseActions", var0, Boolean.TRUE);
            beginCorpseReleaseRecovery(var0);
         }

         SafehouseWorkRestController.cancel(var0, var1 && !var0.isDead());
         var0.getBlackboard().remove("safehouse.hauler.hadWork");
         var0.getBlackboard().remove("safehouse.hauler.worldScanComplete");
         var0.getBlackboard().remove("safehouse.hauler.sourceEmptyReported");
         var0.getBlackboard().remove("safehouse.hauler.destinationFullReported");
         var0.getBlackboard().remove("safehouse.hauler.sourceBlockedReported");
         var0.getBlackboard().remove("safehouse.hauler.cooldown");
         var0.getBlackboard().remove("safehouse.hauler.sortCursor");
         var0.getBlackboard().remove("safehouse.hauler.searchPending");
         releaseStorageScanRequest(var0);
      }
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      CORPSE_RESERVATIONS.clear();
      FAILURE_COOLDOWNS.clear();
      DIRECT_CORPSE_CLEANUPS.clear();
      DIRECT_CORPSE_RESULTS.clear();
      TICK_STORAGE_CACHE.clear();
      planRoleCache = null;
      planCapacityProbe = null;
      lastHousekeepingMs = 0L;
      SCANS.clear();
   }

   public static synchronized String requestCorpseCleanup(IsoNPC var0) {
      return requestCorpseCleanup(var0, 0);
   }

   public static synchronized String requestCorpseCleanup(IsoNPC var0, int var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var0 != null && NPCManager.isBaseResident(var0) && var2 != null) {
         if (var2.corpseZone == null || SafehouseManager.getInstance().isClaimedTile(var2, var2.corpseZone.x, var2.corpseZone.y)) {
            return "assign an outside corpse zone first";
         } else if (currentPlan(var0) == null && currentCorpsePlan(var0) == null) {
            DIRECT_CORPSE_RESULTS.remove(ownerKey(var0));
            DIRECT_CORPSE_CLEANUPS.put(ownerKey(var0), new SafehouseHaulerJob.DirectCorpseCleanup(var1));
            var0.getBlackboard().set("safehouse.hauler.cooldown", 0.0F);
            return "";
         } else {
            return "hauling is already active";
         }
      } else {
         return "a safehouse resident and claim are required";
      }
   }

   public static synchronized int corpseCleanupMovedCount(IsoNPC var0) {
      SafehouseHaulerJob.DirectCorpseCleanup var1 = var0 != null ? DIRECT_CORPSE_CLEANUPS.get(ownerKey(var0)) : null;
      return var1 != null ? var1.moved : 0;
   }

   public static synchronized String corpseCleanupStatus(IsoNPC var0) {
      if (var0 != null && DIRECT_CORPSE_CLEANUPS.containsKey(ownerKey(var0))) {
         return "running";
      } else {
         return var0 != null ? DIRECT_CORPSE_RESULTS.getOrDefault(ownerKey(var0), "partial: cleanup unavailable") : "partial: resident unavailable";
      }
   }

   public static synchronized void cancelCorpseCleanup(IsoNPC var0) {
      if (var0 != null) {
         SafehouseHaulerJob.DirectCorpseCleanup var1 = DIRECT_CORPSE_CLEANUPS.remove(ownerKey(var0));
         if (var1 != null) {
            DIRECT_CORPSE_RESULTS.put(ownerKey(var0), "partial: moved " + var1.moved + " corpse(s) before interruption");
         }

         if (currentCorpsePlan(var0) != null) {
            cancelCorpsePlan(var0, true);
         }
      }
   }

   private static void finishPlan(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1) {
      if (var1 != null && var1.completedStoreCount() > 0) {
         var0.getBlackboard().set("safehouse.hauler.hadWork", true);
      }

      clearPlan(var0);
      var0.getBlackboard().set("safehouse.hauler.cooldown", 0.0F);
      setIdle(var0);
   }

   private static boolean beginDelivery(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1) {
      var1.phase = SafehouseHaulerJob.Phase.DELIVER;
      var0.getTaskRunner().reset(var0);
      setTask(var0, "HAUL_DELIVER");
      return queuePlanMove(var0, var1, var1.destinationPoint, SafehouseHaulerJob.Step.MOVE_DESTINATION);
   }

   private static boolean ensurePickupTransfer(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, SafehouseHaulerJob.BatchEntry var2) {
      if (hasRunnableTask(var0)) {
         return true;
      } else {
         NPCTask var3 = null;
         if (var2.sourceType == SafehouseHaulerJob.SourceType.WORLD) {
            var3 = NPCItemTransferExecutor.pickupWorld(var2.worldObject, var2.item);
         } else if (var2.sourceType == SafehouseHaulerJob.SourceType.STORAGE) {
            ItemContainer var4 = resolveStorage(var2.sourceStorage);
            if (var4 != null) {
               var3 = NPCItemTransferExecutor.takeFromContainer(pickupBatch(var0, var1, var4), var4);
               if (var3 != null) {
                  var3.setExtra("hauler.sourceStorage", var2.sourceStorage);
                  var3.setExtra("hauler.destinationStorage", var1.destinationStorage);
               }
            }
         }

         if (var3 == null) {
            return false;
         } else {
            var3.setExtra("source", "SafehouseHauler");
            var0.getTaskRunner().addTask(var0, var3);
            var1.markStep(SafehouseHaulerJob.Step.PICKUP);
            return true;
         }
      }
   }

   private static boolean ensureStoreTransfer(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, SafehouseHaulerJob.BatchEntry var2, ItemContainer var3) {
      if (hasRunnableTask(var0)) {
         return true;
      } else {
         ArrayList var4 = storeBatch(var0, var1, var3);
         if (var4.isEmpty()) {
            return false;
         } else {
            NPCTask var5 = NPCItemTransferExecutor.storeInContainer(var4, var3);
            NPCItemTransferExecutor.requireAssignedStorage(var5);
            var5.setExtra("source", "SafehouseHauler");
            var0.getTaskRunner().addTask(var0, var5);
            var1.markStep(SafehouseHaulerJob.Step.STORE);
            return true;
         }
      }
   }

   private static ArrayList<InventoryItem> pickupBatch(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, ItemContainer var2) {
      ArrayList var3 = new ArrayList();
      if (var0 != null && var1 != null && var2 != null) {
         for (SafehouseHaulerJob.BatchEntry var5 : var1.entries) {
            if (var5 != null
               && !var5.skipped
               && var5.sourceType == SafehouseHaulerJob.SourceType.STORAGE
               && resolveStorage(var5.sourceStorage) == var2
               && var5.hasSourceItem()
               && canTakeStored(var0, var5.sourceStorage, var5.item)
               && !SafehouseLeisureSystem.isItemInUse(var5.item)
               && var0.getInventory().hasRoomFor(var0, var5.item)) {
               var3.add(var5.item);
            }
         }

         return var3;
      } else {
         return var3;
      }
   }

   private static ArrayList<InventoryItem> storeBatch(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, ItemContainer var2) {
      ArrayList var3 = new ArrayList();
      if (var0 != null && var1 != null && var2 != null) {
         for (SafehouseHaulerJob.BatchEntry var5 : var1.entries) {
            if (var5 != null
               && !var5.skipped
               && var5.hasInventoryItem(var0)
               && !SafehouseLeisureSystem.isItemInUse(var5.item)
               && !NPCItemTransferExecutor.isProtectedEquippedItem(var0, var5.item)
               && storageCanAccept(var2, var5.item, var0)) {
               var3.add(var5.item);
            }
         }

         return var3;
      } else {
         return var3;
      }
   }

   private static boolean canReachSource(IsoNPC var0, SafehouseHaulerJob.BatchEntry var1) {
      if (var1.sourceType == SafehouseHaulerJob.SourceType.WORLD) {
         return NPCContainerAccess.canReachWorldItem(var0, var1.worldObject);
      } else if (var1.sourceType == SafehouseHaulerJob.SourceType.STORAGE) {
         ItemContainer var2 = resolveStorage(var1.sourceStorage);
         return var2 != null && NPCContainerAccess.canReachContainer(var0, var2);
      } else {
         return var1.sourceType == SafehouseHaulerJob.SourceType.INVENTORY && var1.hasInventoryItem(var0);
      }
   }

   private static boolean recoverSourceAccess(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, SafehouseHaulerJob.BatchEntry var2) {
      NPCMoveTargets.Point var3 = null;
      if (var2.sourceType == SafehouseHaulerJob.SourceType.WORLD) {
         var3 = worldItemPoint(var0, var2.worldObject);
      } else if (var2.sourceType == SafehouseHaulerJob.SourceType.STORAGE) {
         var3 = reachableStoragePoint(var0, var2.sourceStorage);
      }

      if (var3 == null) {
         return false;
      } else {
         var2.sourcePoint = var3;
         var0.getTaskRunner().reset(var0);
         return queuePlanMove(var0, var1, var3, SafehouseHaulerJob.Step.MOVE_SOURCE);
      }
   }

   private static boolean recoverDestinationAccess(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1) {
      NPCMoveTargets.Point var2 = reachableStoragePoint(var0, var1.destinationStorage);
      if (var2 == null) {
         return false;
      } else {
         var1.destinationPoint = var2;
         var0.getTaskRunner().reset(var0);
         return queuePlanMove(var0, var1, var2, SafehouseHaulerJob.Step.MOVE_DESTINATION);
      }
   }

   private static boolean skipFailedEntry(
      IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, SafehouseHaulerJob.BatchEntry var2, SafehouseHaulerJob.Step var3, String var4
   ) {
      rememberFailure(var2, System.currentTimeMillis());
      var1.skipEntry(var2);
      var1.clearStep(var3);
      var0.getTaskRunner().reset(var0);
      DebugLog.log("[NPCFW] Hauler item skipped (" + var4 + "): " + (var2 != null ? var2.failureKey : "unknown"));
      if (!"inventory full".equals(var4) && (var3 == SafehouseHaulerJob.Step.MOVE_SOURCE || var3 == SafehouseHaulerJob.Step.PICKUP)) {
         GibberishBridge.emit(var0, "Hauler|Item cannot be reached");
      }

      return true;
   }

   private static SafehouseHaulerJob.HaulPlan findPlan(IsoNPC var0, FactionBase var1, long var2) {
      planRoleCache = new IdentityHashMap<>();
      planCapacityProbe = new SafehouseStorageAccess.CapacityProbe(var0);

      SafehouseHaulerJob.HaulPlan var4;
      try {
         var4 = findPlanUncached(var0, var1, var2);
      } finally {
         planRoleCache = null;
         planCapacityProbe = null;
      }

      return var4;
   }

   private static SafehouseHaulerJob.HaulPlan findPlanUncached(IsoNPC var0, FactionBase var1, long var2) {
      var0.getBlackboard().remove("safehouse.hauler.searchPending");
      var0.getBlackboard().set("safehouse.hauler.worldScanComplete", false);
      if (isCookingCleanup(var0)) {
         return findStorageSortingPlan(var0, var1);
      } else {
         SafehouseHaulerJob.HaulPlan var4 = findInventoryPlan(var0, var1);
         if (var4 != null) {
            return var4;
         } else {
            SafehouseHaulerJob.HaulPlan var5 = findStorageSortingPlan(var0, var1);
            if (var5 != null) {
               return var5;
            } else if (var0.getBlackboard().getBool("safehouse.hauler.searchPending", false)) {
               return null;
            } else {
               boolean var6 = var0.getNPCData() != null && var0.getNPCData().haulerLootGround;
               if (!var6) {
                  var0.getBlackboard().set("safehouse.hauler.worldScanComplete", true);
                  return null;
               } else if (!claimWorldScanWindow(var1, var2)) {
                  return null;
               } else {
                  var0.getBlackboard().set("safehouse.hauler.worldScanComplete", true);
                  return findWorldItemPlan(var0, var1);
               }
            }
         }
      }
   }

   private static void reportNoPlan(IsoNPC var0, FactionBase var1) {
      boolean var2 = hasBlockedAssignedSource(var0, var1);
      boolean var3 = hasFullAssignedDestination(var0, var1);
      boolean var4 = assignedDumpIsEmpty(var1);
      if (!var2) {
         var0.getBlackboard().remove("safehouse.hauler.sourceBlockedReported");
      }

      if (!var3) {
         var0.getBlackboard().remove("safehouse.hauler.destinationFullReported");
      }

      if (!var4) {
         var0.getBlackboard().remove("safehouse.hauler.sourceEmptyReported");
      }

      if (var0.getBlackboard().getBool("safehouse.hauler.hadWork", false) && var0.getBlackboard().getBool("safehouse.hauler.worldScanComplete", false)) {
         GibberishBridge.emit(var0, "Hauler|Haul job completed");
         var0.getBlackboard().remove("safehouse.hauler.hadWork");
         var0.getBlackboard().set("safehouse.hauler.sourceEmptyReported", var4);
      } else {
         if (var2) {
            reportHaulerEdge(var0, "safehouse.hauler.sourceBlockedReported", true, "Hauler|Item cannot be reached");
         } else if (var3) {
            reportHaulerEdge(var0, "safehouse.hauler.destinationFullReported", true, "Hauler|Assigned destination is full");
         } else if (var4) {
            reportHaulerEdge(var0, "safehouse.hauler.sourceEmptyReported", true, "Hauler|Assigned source is empty");
         }
      }
   }

   private static void reportHaulerEdge(IsoNPC var0, String var1, boolean var2, String var3) {
      if (!var2) {
         var0.getBlackboard().remove(var1);
      } else if (!var0.getBlackboard().getBool(var1, false)) {
         GibberishBridge.emit(var0, var3);
         var0.getBlackboard().set(var1, true);
      }
   }

   private static boolean assignedDumpIsEmpty(FactionBase var0) {
      boolean var1 = false;

      for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
         if (isIntakeOnlyStorage(var3)) {
            ItemContainer var4 = resolveStorage(var3);
            if (var4 != null) {
               var1 = true;
               if (var4.getItems() != null && !var4.getItems().isEmpty()) {
                  return false;
               }
            }
         }
      }

      return var1;
   }

   private static boolean hasBlockedAssignedSource(IsoNPC var0, FactionBase var1) {
      for (FactionBase.StorageAssignment var3 : var1.storageAssignments) {
         if (isIntakeOnlyStorage(var3)) {
            ItemContainer var4 = resolveStorage(var3);
            if (var4 != null && var4.getItems() != null && !var4.getItems().isEmpty() && storagePoint(var0, var3) == null) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean hasFullAssignedDestination(IsoNPC var0, FactionBase var1) {
      for (FactionBase.StorageAssignment var3 : var1.storageAssignments) {
         if (isIntakeOnlyStorage(var3)) {
            ItemContainer var4 = resolveStorage(var3);
            if (var4 != null && var4.getItems() != null) {
               for (InventoryItem var6 : new ArrayList<>(var4.getItems())) {
                  String var7 = classifyRole(var6);
                  if (!"GENERAL".equals(var7)) {
                     boolean var8 = false;
                     boolean var9 = false;

                     for (FactionBase.StorageAssignment var11 : var1.storageAssignments) {
                        if (!isIntakeOnlyStorage(var11) && SafehouseStorageAccess.acceptsRole(var11, var7)) {
                           var8 = true;
                           if (storageCanAccept(resolveStorage(var11), var6, var0)) {
                              var9 = true;
                              break;
                           }
                        }
                     }

                     if (var8 && !var9) {
                        return true;
                     }
                  }
               }
            }
         }
      }

      return false;
   }

   private static synchronized boolean claimWorldScanWindow(FactionBase var0, long var1) {
      SafehouseHaulerJob.ScanProgress var3 = scans(var0);
      if (var1 < var3.nextWorldScanMs) {
         return false;
      } else {
         var3.nextWorldScanMs = var1 + 750L;
         return true;
      }
   }

   private static boolean claimStorageScanWindow(IsoNPC var0, FactionBase var1, long var2) {
      SafehouseHaulerJob.ScanProgress var4 = scans(var1);
      String var5 = ownerKey(var0);
      if (var4.storageRequests.put(var5, var2) == null) {
         var4.storageQueue.addLast(var5);
      }

      while (!var4.storageQueue.isEmpty()) {
         String var6 = var4.storageQueue.peekFirst();
         Long var7 = var4.storageRequests.get(var6);
         if (var7 != null && var2 - var7 <= 1000L) {
            break;
         }

         var4.storageQueue.removeFirst();
         var4.storageRequests.remove(var6);
      }

      if (var2 >= var4.nextStorageScanMs && var5.equals(var4.storageQueue.peekFirst())) {
         var4.storageQueue.removeFirst();
         var4.storageRequests.remove(var5);
         var4.nextStorageScanMs = var2 + 25L;
         return true;
      } else {
         return false;
      }
   }

   private static void releaseStorageScanRequest(IsoNPC var0) {
      String var1 = ownerKey(var0);

      for (SafehouseHaulerJob.ScanProgress var3 : SCANS.values()) {
         if (var3.storageRequests.remove(var1) != null) {
            var3.storageQueue.remove(var1);
         }
      }
   }

   private static SafehouseHaulerJob.HaulPlan findInventoryPlan(IsoNPC var0, FactionBase var1) {
      if (var0.getInventory() == null) {
         return null;
      } else {
         SafehouseHaulerJob.HaulPlan var2 = null;
         int var3 = 0;
         float var4 = Float.MAX_VALUE;

         for (InventoryItem var6 : new ArrayList<>(var0.getInventory().getItems())) {
            if (canHaulCarried(var0, var6)) {
               String var7 = classifyRole(var6);
               if (!"GENERAL".equals(var7)) {
                  String var8 = inventoryItemKey(var0, var6);
                  NPCMoveTargets.Point var9 = new NPCMoveTargets.Point(var0.getX(), var0.getY(), currentZ(var0));
                  FactionBase.StorageAssignment var10 = nearestUsableStorage(var1, var7, var6, var0, null, var9, var8);
                  if (var10 != null) {
                     NPCMoveTargets.Point var11 = storagePoint(var0, var10);
                     if (var11 != null) {
                        ArrayList var12 = new ArrayList();
                        var12.add(SafehouseHaulerJob.BatchEntry.fromInventory(var6, var8));
                        ItemContainer var13 = resolveStorage(var10);

                        for (InventoryItem var15 : var0.getInventory().getItems()) {
                           if (var12.size() >= 6) {
                              break;
                           }

                           if (var15 != var6
                              && canHaulCarried(var0, var15)
                              && var7.equals(classifyRole(var15))
                              && SafehouseStorageAccess.acceptsDeposit(var10, var7, var15)
                              && storageCanAccept(var13, var15, var0)) {
                              String var16 = inventoryItemKey(var0, var15);
                              if (FAILURE_COOLDOWNS.isEmpty() || !isFailureCooling(failureKey(var16, storageKey(var10)), System.currentTimeMillis())) {
                                 var12.add(SafehouseHaulerJob.BatchEntry.fromInventory(var15, var16));
                              }
                           }
                        }

                        float var17 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var11.x, var11.y);
                        if (var12.size() > var3 || var12.size() == var3 && var17 < var4) {
                           var3 = var12.size();
                           var4 = var17;
                           var2 = SafehouseHaulerJob.HaulPlan.fromBatch(var12, var10, var11, SafehouseHaulerJob.Phase.DELIVER);
                           if (var3 == 6 && var17 == 0.0F) {
                              return var2;
                           }
                        }
                     }
                  }
               }
            }
         }

         return var2;
      }
   }

   private static SafehouseHaulerJob.HaulPlan findStorageSortingPlan(IsoNPC var0, FactionBase var1) {
      SafehouseHaulerJob.HaulPlan var2 = null;
      int var3 = 0;
      float var4 = Float.MAX_VALUE;
      long var5 = System.nanoTime() + 2000000L;
      int var7 = 0;
      Object var8 = var0.getBlackboard().get("safehouse.hauler.sortCursor");
      SafehouseHaulerJob.SortCursor var9 = var8 instanceof SafehouseHaulerJob.SortCursor ? (SafehouseHaulerJob.SortCursor)var8 : null;
      int var10 = 0;
      if (var9 != null && Objects.equals(var9.baseId, var1.baseId)) {
         boolean var11 = false;

         for (int var12 = 0; var12 < var1.storageAssignments.size(); var12++) {
            if (Objects.equals(var9.storageKey, storageKey(var1.storageAssignments.get(var12)))) {
               var10 = var12;
               var11 = true;
               break;
            }
         }

         if (!var11) {
            var9 = null;
         }
      } else {
         var9 = null;
      }

      for (int var36 = var10; var36 < var1.storageAssignments.size(); var36++) {
         FactionBase.StorageAssignment var37 = var1.storageAssignments.get(var36);
         if (var37 != null) {
            ItemContainer var13 = resolveStorage(var37);
            if (var13 != null && var13.getItems() != null && !var13.getItems().isEmpty()) {
               boolean var14 = CookingStationSafety.isCookingStation(var13);
               if ((!isCookingCleanup(var0) || var14 && SafehouseStorageAccess.hasRole(var37, "COOKING"))
                  && (!var14 || CookingStationSafety.canClean(var13))
                  && (var14 || !SafehouseStorageAccess.hasOnlyRole(var37, "COOKING"))
                  && SafehouseStorageAccess.allowsTaking(var37)) {
                  NPCMoveTargets.Point var15 = storagePoint(var0, var37);
                  if (var15 != null) {
                     ArrayList<InventoryItem> var16 = new ArrayList<>(var13.getItems());
                     HashMap<Object, HashMap> var17 = new HashMap();
                     int var18 = var9 != null && var36 == var10 ? Math.min(var9.itemIndex, var16.size()) : 0;

                     for (int var19 = var18; var19 < var16.size(); var19++) {
                        if (var7 >= 128 || var7 > 0 && System.nanoTime() >= var5) {
                           if (var2 != null) {
                              var0.getBlackboard().remove("safehouse.hauler.sortCursor");
                              return var2;
                           } else {
                              SafehouseHaulerJob.SortCursor var38 = new SafehouseHaulerJob.SortCursor();
                              var38.baseId = var1.baseId;
                              var38.storageKey = storageKey(var37);
                              var38.itemIndex = var19;
                              var0.getBlackboard().set("safehouse.hauler.sortCursor", var38);
                              var0.getBlackboard().set("safehouse.hauler.searchPending", true);
                              return null;
                           }
                        }

                        var7++;
                        InventoryItem var20 = (InventoryItem)var16.get(var19);
                        if (canHaulStored(var13, var20) && !SafehouseFoodSystem.isItemReservedByOther(var0, var37, var20)) {
                           String var21 = classifyRole(var20);
                           HashMap var22 = var17.computeIfAbsent(var21, var0x -> new HashMap());
                           String var23 = var20.getFullType();
                           ArrayList var24 = (ArrayList)var22.get(var23);
                           if (var24 == null) {
                              var24 = new ArrayList();

                              for (FactionBase.StorageAssignment var26 : var1.storageAssignments) {
                                 if (var26 != null
                                    && !sameStorage(var37, var26)
                                    && !isIntakeOnlyStorage(var26)
                                    && !SafehouseStorageAccess.hasOnlyRole(var26, "COOKING")
                                    && SafehouseStorageAccess.isStrictRoleImprovement(var37, var26, var21, var20)) {
                                    var24.add(var26);
                                 }
                              }

                              var22.put(var23, var24);
                           }

                           if (!var24.isEmpty()) {
                              String var39 = storageItemKey(var37, var20);
                              if (!isReservedByOther(var0, var39, System.currentTimeMillis())) {
                                 FactionBase.StorageAssignment var40 = nearestUsableStorage(var24, var21, var20, var0, var37.key, var15, var39);
                                 if (var40 != null && SafehouseStorageAccess.isStrictRoleImprovement(var37, var40, var21, var20)) {
                                    NPCMoveTargets.Point var27 = storagePoint(var0, var40);
                                    if (var27 != null) {
                                       ItemContainer var28 = resolveStorage(var40);
                                       ArrayList var29 = new ArrayList();
                                       var29.add(SafehouseHaulerJob.BatchEntry.fromStorage(var20, var37, var15, var39));
                                       float var30 = itemWeight(var20);
                                       float var31 = var20.getUnequippedWeight();

                                       for (InventoryItem var33 : var16) {
                                          if (var29.size() >= 6) {
                                             break;
                                          }

                                          if (var33 != var20
                                             && canHaulStored(var13, var33)
                                             && !SafehouseFoodSystem.isItemReservedByOther(var0, var37, var33)
                                             && var21.equals(classifyRole(var33))
                                             && SafehouseStorageAccess.acceptsDeposit(var40, var21, var33)
                                             && SafehouseStorageAccess.isStrictRoleImprovement(var37, var40, var21, var33)) {
                                             String var34 = storageItemKey(var37, var33);
                                             if (!isReservedByOther(var0, var34, System.currentTimeMillis())
                                                && (
                                                   FAILURE_COOLDOWNS.isEmpty()
                                                      || !isFailureCooling(failureKey(var34, storageKey(var40)), System.currentTimeMillis())
                                                )) {
                                                float var35 = itemWeight(var33);
                                                if (!(var30 + var35 > 8.0F)
                                                   && var0.getInventory().hasRoomFor(var0, var33)
                                                   && storageCanAccept(var28, var33, var0)
                                                   && (
                                                      !var14
                                                         || var28.hasRoomFor(var0, var31 + var33.getUnequippedWeight())
                                                            && var0.getInventory().hasRoomFor(var0, var31 + var33.getUnequippedWeight())
                                                   )) {
                                                   var29.add(SafehouseHaulerJob.BatchEntry.fromStorage(var33, var37, var15, var34));
                                                   var30 += var35;
                                                   var31 += var33.getUnequippedWeight();
                                                }
                                             }
                                          }
                                       }

                                       float var41 = routeScore(var0, var15, var27);
                                       if (var29.size() > var3 || var29.size() == var3 && var41 < var4) {
                                          var3 = var29.size();
                                          var4 = var41;
                                          var2 = SafehouseHaulerJob.HaulPlan.fromBatch(var29, var40, var27, SafehouseHaulerJob.Phase.FETCH);
                                          if (var3 == 6 && var41 == 0.0F) {
                                             var0.getBlackboard().remove("safehouse.hauler.sortCursor");
                                             return var2;
                                          }
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      var0.getBlackboard().remove("safehouse.hauler.sortCursor");
      return var2;
   }

   private static SafehouseHaulerJob.HaulPlan findWorldItemPlan(IsoNPC var0, FactionBase var1) {
      IsoCell var2 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      if (var2 == null) {
         var2 = var0.getCell();
      }

      if (var2 == null) {
         return null;
      } else {
         int var3 = (int)var0.getX();
         int var4 = (int)var0.getY();
         int var5 = NavGrid.levelOf(var0);
         ArrayList var6 = new ArrayList();
         int var7 = 0;

         for (FactionBase.Area var9 : var1.areas) {
            if (var9 != null) {
               int var10 = Math.max(var9.minX, var3 - 22);
               int var11 = Math.min(var9.maxX, var3 + 22);
               int var12 = Math.max(var9.minY, var4 - 22);
               int var13 = Math.min(var9.maxY, var4 + 22);

               for (int var14 = var12; var14 <= var13; var14++) {
                  for (int var15 = var10; var15 <= var11; var15++) {
                     if (++var7 > 1500) {
                        return buildWorldBatchPlan(var0, var6);
                     }

                     IsoGridSquare var16 = var2.getGridSquare(var15, var14, var5);
                     if (var16 != null && var16.getWorldObjects() != null && !var16.getWorldObjects().isEmpty()) {
                        for (IsoWorldInventoryObject var18 : new ArrayList<>(var16.getWorldObjects())) {
                           InventoryItem var19 = var18 != null ? var18.getItem() : null;
                           boolean var20 = LumberStockpile.isManagedWorldItem(var19);
                           if ((!var20 && !LumberStockpile.hasConfiguredDropSite(var1) || !LumberStockpile.isProtectedWorldItem(var1, var16, var19))
                              && canHaulWorld(var19)) {
                              String var21 = worldItemKey(var18, var19);
                              if (!isReservedByOther(var0, var21, System.currentTimeMillis())) {
                                 NPCMoveTargets.Point var22 = worldItemPoint(var0, var18);
                                 if (var22 != null) {
                                    FactionBase.StorageAssignment var23 = chooseStorage(var1, var19, var0, var22, var21);
                                    if (var23 != null) {
                                       NPCMoveTargets.Point var24 = storagePoint(var0, var23);
                                       if (var24 != null) {
                                          float var25 = routeScore(var0, var22, var24);
                                          var6.add(new SafehouseHaulerJob.WorldCandidate(var18, var19, var22, var23, var24, var21, classifyRole(var19), var25));
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return buildWorldBatchPlan(var0, var6);
      }
   }

   private static SafehouseHaulerJob.HaulPlan buildWorldBatchPlan(IsoNPC var0, ArrayList<SafehouseHaulerJob.WorldCandidate> var1) {
      if (var1 != null && !var1.isEmpty()) {
         SafehouseHaulerJob.WorldCandidate var2 = null;

         for (SafehouseHaulerJob.WorldCandidate var4 : var1) {
            if (var4 != null && !var4.selected && (var2 == null || var4.score < var2.score)) {
               var2 = var4;
            }
         }

         if (var2 == null) {
            return null;
         } else {
            ArrayList var12 = new ArrayList();
            var12.add(SafehouseHaulerJob.BatchEntry.fromWorld(var2.worldObject, var2.item, var2.sourcePoint, var2.sourceKey));
            var2.selected = true;
            float var13 = itemWeight(var2.item);

            while (var12.size() < 6) {
               SafehouseHaulerJob.WorldCandidate var5 = null;
               float var6 = Float.MAX_VALUE;

               for (SafehouseHaulerJob.WorldCandidate var8 : var1) {
                  if (var8 != null
                     && !var8.selected
                     && sameStorage(var2.destination, var8.destination)
                     && var2.role.equals(var8.role)
                     && var8.sourcePoint != null
                     && var8.sourcePoint.z == var2.sourcePoint.z) {
                     float var9 = NPCMoveTargets.distanceSq(var2.sourcePoint.x, var2.sourcePoint.y, var8.sourcePoint.x, var8.sourcePoint.y);
                     if (!(var9 > 30.25F)) {
                        float var10 = itemWeight(var8.item);
                        if (!(var13 + var10 > 8.0F) && var0.getInventory().hasRoomFor(var0, var8.item)) {
                           float var11 = var9 + var8.score * 0.15F;
                           if (var11 < var6) {
                              var6 = var11;
                              var5 = var8;
                           }
                        }
                     }
                  }
               }

               if (var5 == null) {
                  break;
               }

               var5.selected = true;
               var12.add(SafehouseHaulerJob.BatchEntry.fromWorld(var5.worldObject, var5.item, var5.sourcePoint, var5.sourceKey));
               var13 += itemWeight(var5.item);
            }

            return SafehouseHaulerJob.HaulPlan.fromBatch(var12, var2.destination, var2.destinationPoint, SafehouseHaulerJob.Phase.FETCH);
         }
      } else {
         return null;
      }
   }

   private static boolean canHaulWorld(InventoryItem var0) {
      return var0 != null && var0.getWorldItem() != null && canHaulCommon(var0);
   }

   private static boolean canHaulStored(ItemContainer var0, InventoryItem var1) {
      return var0 != null && var1 != null && var1.getContainer() == var0 && canHaulCommon(var1);
   }

   public static boolean canTakeStored(IsoNPC var0, FactionBase.StorageAssignment var1, InventoryItem var2) {
      FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var3 != null && var3.storageAssignments.contains(var1) && SafehouseStorageAccess.allowsTaking(var1)) {
         ItemContainer var4 = resolveStorage(var1);
         return canHaulStored(var4, var2)
            && (!CookingStationSafety.isCookingStation(var4) || CookingStationSafety.canClean(var4))
            && !SafehouseFoodSystem.isItemReservedByOther(var0, var1, var2);
      } else {
         return false;
      }
   }

   private static boolean isCookingCleanup(IsoNPC var0) {
      return var0 != null && var0.getNPCData() != null && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.COOK;
   }

   private static boolean canHaulCarried(IsoNPC var0, InventoryItem var1) {
      if (var0 != null && var0.getInventory() != null && var1 != null) {
         if (var1.getContainer() != var0.getInventory()) {
            return false;
         } else {
            return NPCItemTransferExecutor.isProtectedEquippedItem(var0, var1) ? false : canHaulCommon(var1);
         }
      } else {
         return false;
      }
   }

   private static boolean canHaulCommon(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else if (SafehouseLeisureSystem.isItemInUse(var0)) {
         return false;
      } else {
         try {
            if (var0.isFavorite() || var0.isEquipped()) {
               return false;
            }
         } catch (Throwable var2) {
         }

         return true;
      }
   }

   private static float itemWeight(InventoryItem var0) {
      try {
         return var0 != null ? Math.max(0.1F, var0.getActualWeight()) : 0.0F;
      } catch (Throwable var2) {
         return 1.0F;
      }
   }

   private static boolean sameStorage(FactionBase.StorageAssignment var0, FactionBase.StorageAssignment var1) {
      String var2 = storageKey(var0);
      String var3 = storageKey(var1);
      return var2 != null && var2.equals(var3);
   }

   private static boolean storageCanAccept(ItemContainer var0, InventoryItem var1, IsoNPC var2) {
      return !CookingStationSafety.isCookingStation(var0)
         && (planCapacityProbe != null ? planCapacityProbe.canAccept(var0, var1) : SafehouseStorageAccess.storageCanAccept(var0, var1, var2));
   }

   private static FactionBase.StorageAssignment chooseStorage(FactionBase var0, InventoryItem var1, IsoNPC var2, NPCMoveTargets.Point var3, String var4) {
      String var5 = classifyRole(var1);
      FactionBase.StorageAssignment var6 = nearestItemFilterStorage(var0, var1, var2, var3, var4);
      if (var6 != null) {
         return var6;
      } else {
         return "GENERAL".equals(var5) ? null : nearestUsableStorage(var0, var5, var1, var2, null, var3, var4);
      }
   }

   private static FactionBase.StorageAssignment nearestItemFilterStorage(
      FactionBase var0, InventoryItem var1, IsoNPC var2, NPCMoveTargets.Point var3, String var4
   ) {
      if (var0 != null && var1 != null) {
         String var5 = classifyRole(var1);
         FactionBase.StorageAssignment var6 = null;
         float var7 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var9 : var0.storageAssignments) {
            if (var9 != null
               && SafehouseStorageAccess.itemFilterMatches(var9, var1)
               && !SafehouseStorageAccess.hasOnlyRole(var9, "COOKING")
               && (var4 == null || FAILURE_COOLDOWNS.isEmpty() || !isFailureCooling(failureKey(var4, storageKey(var9)), System.currentTimeMillis()))) {
               ItemContainer var10 = resolveStorage(var9);
               if (storageCanAccept(var10, var1, var2)) {
                  NPCMoveTargets.Point var11 = storagePoint(var2, var9);
                  if (var11 != null) {
                     float var12 = var3 != null ? var3.x : var2.getX();
                     float var13 = var3 != null ? var3.y : var2.getY();
                     float var14 = NPCMoveTargets.distanceSq(var12, var13, var11.x, var11.y);
                     if (SafehouseStorageAccess.betterDestination(var9, var5, var1, var14, var6, var7)) {
                        var7 = var14;
                        var6 = var9;
                     }
                  }
               }
            }
         }

         return var6;
      } else {
         return null;
      }
   }

   private static FactionBase.StorageAssignment nearestUsableStorage(
      FactionBase var0, String var1, InventoryItem var2, IsoNPC var3, String var4, NPCMoveTargets.Point var5, String var6
   ) {
      return nearestUsableStorage(var0.storageAssignments, var1, var2, var3, var4, var5, var6);
   }

   private static FactionBase.StorageAssignment nearestUsableStorage(
      List<FactionBase.StorageAssignment> var0, String var1, InventoryItem var2, IsoNPC var3, String var4, NPCMoveTargets.Point var5, String var6
   ) {
      FactionBase.StorageAssignment var7 = null;
      float var8 = Float.MAX_VALUE;

      for (FactionBase.StorageAssignment var10 : var0) {
         if (var10 != null
            && !isIntakeOnlyStorage(var10)
            && !SafehouseStorageAccess.hasOnlyRole(var10, "COOKING")
            && (var4 == null || !var4.equals(var10.key))
            && SafehouseStorageAccess.acceptsDeposit(var10, var1, var2)
            && (var6 == null || FAILURE_COOLDOWNS.isEmpty() || !isFailureCooling(failureKey(var6, storageKey(var10)), System.currentTimeMillis()))) {
            ItemContainer var11 = resolveStorage(var10);
            if (storageCanAccept(var11, var2, var3)) {
               NPCMoveTargets.Point var12 = storagePoint(var3, var10);
               if (var12 != null) {
                  float var13 = var5 != null ? var5.x : var3.getX();
                  float var14 = var5 != null ? var5.y : var3.getY();
                  float var15 = NPCMoveTargets.distanceSq(var13, var14, var12.x, var12.y);
                  if (SafehouseStorageAccess.betterDestination(var10, var1, var2, var15, var7, var8)) {
                     var8 = var15;
                     var7 = var10;
                  }
               }
            }
         }
      }

      return var7;
   }

   private static boolean isIntakeOnlyStorage(FactionBase.StorageAssignment var0) {
      return var0 != null && SafehouseStorageAccess.hasRole(var0, "GENERAL") && !SafehouseStorageAccess.hasItemFilter(var0);
   }

   private static void beginTickCaches() {
      TICK_STORAGE_CACHE.clear();
   }

   private static ItemContainer resolveStorage(FactionBase.StorageAssignment var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = SafehouseStorageAccess.storageKey(var0);
         if (var1 != null && !var1.isEmpty()) {
            ItemContainer var2 = TICK_STORAGE_CACHE.get(var1);
            if (var2 != null) {
               return var2;
            } else {
               ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var0);
               if (var3 != null) {
                  TICK_STORAGE_CACHE.put(var1, var3);
               }

               return var3;
            }
         } else {
            return SafehouseStorageAccess.resolveStorage(var0);
         }
      }
   }

   private static NPCMoveTargets.Point storagePoint(IsoNPC var0, FactionBase.StorageAssignment var1) {
      if (var1 == null) {
         return null;
      } else {
         ItemContainer var2 = resolveStorage(var1);
         return var2 == null ? null : NPCContainerAccess.bestContainerInteractionPoint(var0, var2);
      }
   }

   private static NPCMoveTargets.Point reachableStoragePoint(IsoNPC var0, FactionBase.StorageAssignment var1) {
      if (var1 == null) {
         return null;
      } else {
         ItemContainer var2 = resolveStorage(var1);
         return var2 != null ? NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var2) : null;
      }
   }

   private static NPCMoveTargets.Point worldItemPoint(IsoNPC var0, IsoWorldInventoryObject var1) {
      return NPCContainerAccess.bestWorldItemInteractionPoint(var0, var1);
   }

   private static boolean queuePlanMove(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, NPCMoveTargets.Point var2, SafehouseHaulerJob.Step var3) {
      if (hasRunnableTask(var0)) {
         return true;
      } else if (queueMove(var0, var2)) {
         var1.markStep(var3);
         return true;
      } else {
         return false;
      }
   }

   private static boolean queueMove(IsoNPC var0, NPCMoveTargets.Point var1) {
      if (var1 == null) {
         return false;
      } else {
         NPCTask var2 = NPCMoveTargets.moveToPreciseInteractionPoint(var1, "SafehouseHauler");
         if (var2 == null) {
            return false;
         } else {
            NPCMoveTargets.markWalkOnly(var2);
            var0.getTaskRunner().addTask(var0, var2);
            return true;
         }
      }
   }

   private static void cancelArrivedPlanMove(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         if (isHaulerMove(var1)) {
            var0.getTaskRunner().cancelActive(var0);
         }

         Iterator var2 = var0.getTaskRunner().getTaskQueue().iterator();

         while (var2.hasNext()) {
            NPCTask var3 = (NPCTask)var2.next();
            if (isHaulerMove(var3)) {
               if (var3.isActive()) {
                  var3.cancel();
               }

               var2.remove();
            }
         }
      }
   }

   private static boolean isHaulerMove(NPCTask var0) {
      return var0 != null && "MoveToSmart".equals(var0.type) && "SafehouseHauler".equals(var0.getExtraString("source", ""));
   }

   private static boolean isAtPoint(IsoNPC var0, NPCMoveTargets.Point var1) {
      return var0 != null && var1 != null && currentZ(var0) == var1.z && NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.x, var1.y) <= 0.42249995F;
   }

   private static boolean hasRunnableTask(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         if (isHaulerTask(var1)) {
            return true;
         } else {
            for (NPCTask var3 : var0.getTaskRunner().getTaskQueue()) {
               if (isHaulerTask(var3)) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static void claimTaskRunner(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         if (var1 != null && var1.isActive() && !isHaulerTask(var1)) {
            var0.getTaskRunner().reset(var0);
         } else {
            Iterator var2 = var0.getTaskRunner().getTaskQueue().iterator();

            while (var2.hasNext()) {
               NPCTask var3 = (NPCTask)var2.next();
               if (!isHaulerTask(var3)) {
                  if (var3.isActive()) {
                     var3.cancel();
                  }

                  var2.remove();
               }
            }
         }
      }
   }

   private static boolean isHaulerTask(NPCTask var0) {
      return var0 != null && var0.isActive() && "SafehouseHauler".equals(var0.getExtraString("source", ""));
   }

   private static SafehouseHaulerJob.HaulPlan currentPlan(IsoNPC var0) {
      Object var1 = var0.getBlackboard().get("safehouse.hauler.plan");
      return var1 instanceof SafehouseHaulerJob.HaulPlan ? (SafehouseHaulerJob.HaulPlan)var1 : null;
   }

   private static SafehouseHaulerJob.CorpsePlan currentCorpsePlan(IsoNPC var0) {
      if (var0 == null) {
         return null;
      } else {
         Object var1 = var0.getBlackboard().get("safehouse.hauler.corpsePlan");
         return var1 instanceof SafehouseHaulerJob.CorpsePlan ? (SafehouseHaulerJob.CorpsePlan)var1 : null;
      }
   }

   private static void clearPlan(IsoNPC var0) {
      if (var0 != null) {
         Object var1 = var0.getBlackboard().get("safehouse.hauler.plan");
         if (var1 instanceof SafehouseHaulerJob.HaulPlan) {
            releaseReservation(var0, (SafehouseHaulerJob.HaulPlan)var1);
         }

         var0.getBlackboard().remove("safehouse.hauler.plan");
         var0.getTaskRunner().reset(var0);
      }
   }

   private static void pausePlan(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, String var2) {
      var0.clearTimedActionPathMovement();
      var0.getTaskRunner().reset(var0);
      var1.clearStep(var1.pendingStep);
      NPCMovementUtil.stopMovement(var0, true);
      setTask(var0, var2);
   }

   private static void abandonPlan(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, String var2) {
      rememberFailure(var1, System.currentTimeMillis());
      DebugLog.log("[NPCFW] Hauler plan abandoned (" + var2 + "): " + var1.debugKey());
      clearPlan(var0);
   }

   private static void housekeep(long var0) {
      if (var0 - lastHousekeepingMs >= 5000L) {
         lastHousekeepingMs = var0;
         Iterator var2 = RESERVATIONS.entrySet().iterator();

         while (var2.hasNext()) {
            Entry var3 = (Entry)var2.next();
            SafehouseHaulerJob.Reservation var4 = (SafehouseHaulerJob.Reservation)var3.getValue();
            if (var4 == null || var4.expiresAtMs <= var0) {
               var2.remove();
            }
         }

         Iterator var7 = FAILURE_COOLDOWNS.entrySet().iterator();

         while (var7.hasNext()) {
            Entry var8 = (Entry)var7.next();
            Long var5 = (Long)var8.getValue();
            if (var5 == null || var5 <= var0) {
               var7.remove();
            }
         }

         Iterator var9 = CORPSE_RESERVATIONS.entrySet().iterator();

         while (var9.hasNext()) {
            Entry var10 = (Entry)var9.next();
            SafehouseHaulerJob.Reservation var6 = (SafehouseHaulerJob.Reservation)var10.getValue();
            if (!isHaulableCorpse((IsoDeadBody)var10.getKey()) || var6 == null || var6.expiresAtMs <= var0) {
               var9.remove();
            }
         }
      }
   }

   private static boolean reserveCorpsePlan(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1, long var2) {
      if (var0 != null && var1 != null && isHaulableCorpse(var1.corpse)) {
         SafehouseHaulerJob.Reservation var4 = CORPSE_RESERVATIONS.get(var1.corpse);
         String var5 = ownerKey(var0);
         if (var4 != null && var4.expiresAtMs > var2 && !var5.equals(var4.ownerKey)) {
            return false;
         } else {
            CORPSE_RESERVATIONS.put(var1.corpse, new SafehouseHaulerJob.Reservation(var5, var2 + 90000L));
            return true;
         }
      } else {
         return false;
      }
   }

   private static void renewCorpseReservation(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1, long var2) {
      if (var0 != null && var1 != null) {
         String var4 = ownerKey(var0);
         SafehouseHaulerJob.Reservation var5 = CORPSE_RESERVATIONS.get(var1.corpse);
         if (var5 == null || var4.equals(var5.ownerKey)) {
            CORPSE_RESERVATIONS.put(var1.corpse, new SafehouseHaulerJob.Reservation(var4, var2 + 90000L));
         }
      }
   }

   private static void releaseCorpseReservation(IsoNPC var0, SafehouseHaulerJob.CorpsePlan var1) {
      if (var0 != null && var1 != null) {
         SafehouseHaulerJob.Reservation var2 = CORPSE_RESERVATIONS.get(var1.corpse);
         if (var2 == null || ownerKey(var0).equals(var2.ownerKey)) {
            CORPSE_RESERVATIONS.remove(var1.corpse);
         }
      }
   }

   private static boolean isCorpseReservedByOther(IsoNPC var0, IsoDeadBody var1, long var2) {
      SafehouseHaulerJob.Reservation var4 = CORPSE_RESERVATIONS.get(var1);
      if (var4 == null) {
         return false;
      } else if (var4.expiresAtMs <= var2) {
         CORPSE_RESERVATIONS.remove(var1);
         return false;
      } else {
         return !ownerKey(var0).equals(var4.ownerKey);
      }
   }

   public static boolean isItemReservedByOther(IsoNPC var0, FactionBase.StorageAssignment var1, InventoryItem var2) {
      if (var2 == null) {
         return false;
      } else {
         String var3 = var2.getWorldItem() != null ? worldItemKey(var2.getWorldItem(), var2) : (var1 != null ? storageItemKey(var1, var2) : null);
         SafehouseHaulerJob.Reservation var4 = var3 == null ? null : RESERVATIONS.get(var3);
         return var4 != null && var4.expiresAtMs > System.currentTimeMillis() && !ownerKey(var0).equals(var4.ownerKey);
      }
   }

   private static boolean reservePlan(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, long var2) {
      if (var1 == null) {
         return true;
      } else {
         String var4 = ownerKey(var0);

         for (SafehouseHaulerJob.BatchEntry var6 : var1.entries) {
            if (var6 != null && var6.reservationKey != null) {
               SafehouseHaulerJob.Reservation var7 = RESERVATIONS.get(var6.reservationKey);
               if (var7 != null && var7.expiresAtMs > var2 && !var4.equals(var7.ownerKey)) {
                  return false;
               }
            }
         }

         for (SafehouseHaulerJob.BatchEntry var9 : var1.entries) {
            if (var9 != null && var9.reservationKey != null) {
               RESERVATIONS.put(var9.reservationKey, new SafehouseHaulerJob.Reservation(var4, var2 + 25000L));
            }
         }

         return true;
      }
   }

   private static void renewReservation(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1, long var2) {
      if (var1 != null) {
         String var4 = ownerKey(var0);

         for (SafehouseHaulerJob.BatchEntry var6 : var1.entries) {
            if (var6 != null && var6.reservationKey != null) {
               SafehouseHaulerJob.Reservation var7 = RESERVATIONS.get(var6.reservationKey);
               if (var7 == null || var4.equals(var7.ownerKey)) {
                  RESERVATIONS.put(var6.reservationKey, new SafehouseHaulerJob.Reservation(var4, var2 + 25000L));
               }
            }
         }
      }
   }

   private static void releaseReservation(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1) {
      if (var1 != null) {
         String var2 = ownerKey(var0);

         for (SafehouseHaulerJob.BatchEntry var4 : var1.entries) {
            if (var4 != null && var4.reservationKey != null) {
               SafehouseHaulerJob.Reservation var5 = RESERVATIONS.get(var4.reservationKey);
               if (var5 == null || var2.equals(var5.ownerKey)) {
                  RESERVATIONS.remove(var4.reservationKey);
               }
            }
         }
      }
   }

   private static boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      if (var1 == null) {
         return false;
      } else {
         SafehouseHaulerJob.Reservation var4 = RESERVATIONS.get(var1);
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

   private static void rememberFailure(SafehouseHaulerJob.HaulPlan var0, long var1) {
      if (var0 != null && var0.activeEntry != null) {
         rememberFailure(var0.activeEntry, var1);
      }
   }

   private static void rememberFailure(SafehouseHaulerJob.BatchEntry var0, long var1) {
      if (var0 != null && var0.failureKey != null) {
         FAILURE_COOLDOWNS.put(var0.failureKey, var1 + 18000L);
      }
   }

   private static void rememberCorpseFailure(SafehouseHaulerJob.CorpsePlan var0, long var1) {
      String var3 = var0 != null ? corpseFailureKey(var0.inventory) : null;
      if (var3 != null) {
         FAILURE_COOLDOWNS.put(var3, var1 + CORPSE_FAILURE_COOLDOWN_MS);
      }
   }

   private static boolean isFailureCooling(String var0, long var1) {
      if (var0 == null) {
         return false;
      } else {
         Long var3 = FAILURE_COOLDOWNS.get(var0);
         if (var3 == null) {
            return false;
         } else if (var3 <= var1) {
            FAILURE_COOLDOWNS.remove(var0);
            return false;
         } else {
            return true;
         }
      }
   }

   private static float routeScore(IsoNPC var0, NPCMoveTargets.Point var1, NPCMoveTargets.Point var2) {
      if (var1 != null && var2 != null) {
         float var3 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.x, var1.y) + NPCMoveTargets.distanceSq(var1.x, var1.y, var2.x, var2.y);
         if (var1.z != var2.z) {
            var3 += 64.0F * Math.abs(var1.z - var2.z);
         }

         return var3;
      } else {
         return Float.MAX_VALUE;
      }
   }

   private static String failureKey(String var0, String var1) {
      return var0 != null && var1 != null ? var0 + "->" + var1 : null;
   }

   private static String worldItemKey(IsoWorldInventoryObject var0, InventoryItem var1) {
      IsoGridSquare var2 = var0 != null ? var0.getSquare() : null;
      String var3 = var2 != null ? var2.getX() + "," + var2.getY() + "," + var2.getZ() : "unknown";
      return "world:" + var3 + ":" + itemIdentityKey(var1);
   }

   private static String storageItemKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return "storageItem:" + storageKey(var0) + ":" + itemIdentityKey(var1);
   }

   private static String inventoryItemKey(IsoNPC var0, InventoryItem var1) {
      return "inventory:" + ownerKey(var0) + ":" + itemIdentityKey(var1);
   }

   private static String storageKey(FactionBase.StorageAssignment var0) {
      if (var0 == null) {
         return null;
      } else {
         return var0.key != null && !var0.key.isEmpty() ? var0.key : var0.x + "," + var0.y + "," + var0.z + ":" + var0.objectIndex + ":" + var0.containerIndex;
      }
   }

   private static String itemIdentityKey(InventoryItem var0) {
      return var0 == null ? "null" : safeLower(var0.getFullType()) + ":" + System.identityHashCode(var0);
   }

   private static String corpseFailureKey(ItemContainer var0) {
      return var0 != null ? "corpse:" + System.identityHashCode(var0) : null;
   }

   private static String ownerKey(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null) {
         return var0.getNPCData().npcId;
      } else {
         return var0 != null ? "npc@" + System.identityHashCode(var0) : "unknown";
      }
   }

   private static int currentZ(IsoNPC var0) {
      return NavGrid.levelOf(var0);
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1;
      }
   }

   private static void setIdle(IsoNPC var0) {
      boolean var1 = var0.getNPCData() == null || !"IDLE".equals(var0.getNPCData().currentSafehouseTask);
      setTask(var0, "IDLE");
      if (var1 && var0.getTaskRunner().getActiveTask() == null && var0.getTaskRunner().getTaskQueue().isEmpty() && !var0.hasTimedActions()) {
         try {
            var0.stopMovement();
         } catch (Throwable var4) {
         }

         try {
            var0.exitCombatStance();
         } catch (Throwable var3) {
         }
      }
   }

   public static String classifyRole(InventoryItem var0) {
      if (var0 == null) {
         return "GENERAL";
      } else {
         IdentityHashMap var1 = planRoleCache;
         if (var1 != null) {
            String var2 = (String)var1.get(var0);
            if (var2 != null) {
               return var2;
            }
         }

         String var3 = classifyRoleUncached(var0);
         if (var1 != null) {
            var1.put(var0, var3);
         }

         return var3;
      }
   }

   private static String classifyRoleUncached(InventoryItem var0) {
      if (var0 == null) {
         return "GENERAL";
      } else if (SafehouseFarmingRole.isSeedItem(var0)) {
         return "FARMING_SEEDS";
      } else if (!SafehouseFarmingRole.isCareSupplyItem(var0) && !SafehouseFarmingRole.isCareRemainderItem(var0)) {
         String var1 = safeLower(var0.getFullType());
         String var2 = safeLower(var0.getCategory());
         String var3 = safeLower(safeDisplayCategory(var0));
         String var4 = SafehouseEquipmentRole.storageRoleFor(var0);
         if ("GEAR_BAGS".equals(var4) && SafehouseEquipmentRole.isWearableBag(var0)) {
            return var4;
         } else {
            String var5 = SafehouseSupplyRole.storageRoleFor(var0);
            if (var5 != null) {
               return var5;
            } else {
               String var6 = SafehouseFoodRole.storageRoleFor(var0);
               if (var6 != null) {
                  return var6;
               } else if (var4 != null) {
                  return var4;
               } else if (var3.equals("junk")) {
                  return "TRASH";
               } else if (var0 instanceof Literature || var3.equals("literature")) {
                  return "BOOKS";
               } else if (var3.startsWith("material")) {
                  String var10 = SafehouseMaterialRole.storageRoleFor(var0);
                  return var10 != null ? var10 : "MATERIALS_GENERAL";
               } else if (var3.contains("firstaid")) {
                  return "MEDICAL";
               } else if (var0 instanceof HandWeapon) {
                  String var9 = SafehouseToolRole.storageRoleFor(var0);
                  return var9 != null ? var9 : "WEAPONS_MELEE";
               } else if (var1.contains("ammo") || var1.contains("bullet") || var1.contains("556box") || var2.contains("ammo") || var3.contains("ammo")) {
                  return "AMMO";
               } else if (!var1.contains("bandage")
                  && !var1.contains("pills")
                  && !var1.contains("suture")
                  && !var1.contains("disinfect")
                  && !var1.contains("alcoholwipes")
                  && !var1.contains("firstaid")
                  && !var2.contains("firstaid")
                  && !var3.contains("medical")) {
                  String var7 = SafehouseToolRole.storageRoleFor(var0);
                  if (var7 != null) {
                     return var7;
                  } else {
                     String var8 = SafehouseMaterialRole.storageRoleFor(var0);
                     if (var8 != null) {
                        return var8;
                     } else if (var2.contains("weapon") || var3.contains("weapon")) {
                        return "WEAPONS";
                     } else {
                        return !var1.contains("garbage") && !var1.contains("trash") && !var3.contains("junk") ? "GENERAL" : "TRASH";
                     }
                  }
               } else {
                  return "MEDICAL";
               }
            }
         }
      } else {
         return "FARMING_SUPPLIES";
      }
   }

   private static String safeDisplayCategory(InventoryItem var0) {
      try {
         return var0.getDisplayCategory();
      } catch (Throwable var2) {
         return "";
      }
   }

   private static String safeLower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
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
         DebugLog.log("[NPCFW] Hauler Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   private static boolean destinationStillAssigned(IsoNPC var0, SafehouseHaulerJob.HaulPlan var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      String var3 = var1 != null ? storageKey(var1.destinationStorage) : null;
      if (var2 != null && var3 != null) {
         for (FactionBase.StorageAssignment var5 : var2.storageAssignments) {
            if (var3.equals(storageKey(var5))) {
               if (!isIntakeOnlyStorage(var5) && !SafehouseStorageAccess.hasOnlyRole(var5, "COOKING")) {
                  for (SafehouseHaulerJob.BatchEntry var7 : var1.entries) {
                     if (var7 != null && !var7.skipped && !SafehouseStorageAccess.acceptsDeposit(var5, classifyRole(var7.item), var7.item)) {
                        return false;
                     }
                  }

                  return true;
               }

               return false;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static final class BatchEntry {
      final SafehouseHaulerJob.SourceType sourceType;
      final IsoWorldInventoryObject worldObject;
      final InventoryItem item;
      final FactionBase.StorageAssignment sourceStorage;
      NPCMoveTargets.Point sourcePoint;
      final String reservationKey;
      String failureKey;
      boolean skipped;

      static SafehouseHaulerJob.BatchEntry fromWorld(IsoWorldInventoryObject var0, InventoryItem var1, NPCMoveTargets.Point var2, String var3) {
         return new SafehouseHaulerJob.BatchEntry(SafehouseHaulerJob.SourceType.WORLD, var0, var1, null, var2, var3, var3);
      }

      static SafehouseHaulerJob.BatchEntry fromStorage(InventoryItem var0, FactionBase.StorageAssignment var1, NPCMoveTargets.Point var2, String var3) {
         return new SafehouseHaulerJob.BatchEntry(SafehouseHaulerJob.SourceType.STORAGE, null, var0, var1, var2, var3, var3);
      }

      static SafehouseHaulerJob.BatchEntry fromInventory(InventoryItem var0, String var1) {
         return new SafehouseHaulerJob.BatchEntry(SafehouseHaulerJob.SourceType.INVENTORY, null, var0, null, null, null, var1);
      }

      private BatchEntry(
         SafehouseHaulerJob.SourceType var1,
         IsoWorldInventoryObject var2,
         InventoryItem var3,
         FactionBase.StorageAssignment var4,
         NPCMoveTargets.Point var5,
         String var6,
         String var7
      ) {
         this.sourceType = var1;
         this.worldObject = var2;
         this.item = var3;
         this.sourceStorage = var4;
         this.sourcePoint = var5;
         this.reservationKey = var6;
         this.failureKey = var7;
      }

      boolean hasSourceItem() {
         if (this.sourceType == SafehouseHaulerJob.SourceType.WORLD) {
            return this.worldObject != null
               && this.item != null
               && this.worldObject.getItem() == this.item
               && this.item.getWorldItem() == this.worldObject
               && this.worldObject.getSquare() != null;
         } else if (this.sourceType != SafehouseHaulerJob.SourceType.STORAGE) {
            return this.hasInventoryItem(null);
         } else {
            ItemContainer var1 = SafehouseHaulerJob.resolveStorage(this.sourceStorage);
            return var1 != null && this.item != null && this.item.getContainer() == var1;
         }
      }

      boolean hasInventoryItem(IsoNPC var1) {
         return this.item != null && var1 != null && var1.getInventory() != null && this.item.getContainer() == var1.getInventory();
      }

      boolean hasDestinationItem(FactionBase.StorageAssignment var1) {
         ItemContainer var2 = SafehouseHaulerJob.resolveStorage(var1);
         return var2 != null && this.item != null && this.item.getContainer() == var2;
      }
   }

   private static enum CorpsePhase {
      APPROACH,
      GRAB,
      MOVE_ZONE,
      DROP;
   }

   private static final class CorpsePlan {
      final IsoDeadBody corpse;
      // B42 moves this container from body to grapple proxy and back to a new body.
      final ItemContainer inventory;
      boolean detouring, aligning;
      int detours, triedGrips;
      long lastProgress;
      float lastX, lastY;
      final FactionBase.CorpseZone zone;
      SafehouseHaulerJob.CorpsePhase phase = SafehouseHaulerJob.CorpsePhase.APPROACH;
      NPCTask approachTask;
      NPCMoveTargets.Point approachPoint;
      NPCTask zoneTask;
      int moveAttempts;
      boolean actionQueued;
      long actionStartedAtMs;
      long grabRangeEnteredAtMs;

      boolean party, delivered;
      CorpsePlan(IsoDeadBody var1, FactionBase.CorpseZone var2) {
         this.corpse = var1;
         this.inventory = var1.getContainer();
         this.zone = new FactionBase.CorpseZone(var2.x, var2.y, var2.z);
      }

      boolean isValid(IsoNPC var1) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var1);
         if (var2 == null
            || var2.corpseZone == null
            || var2.corpseZone.x != this.zone.x
            || var2.corpseZone.y != this.zone.y
            || var2.corpseZone.z != this.zone.z) {
            return false;
         } else {
            if (phase == CorpsePhase.GRAB && actionQueued) return true;
            return this.phase != SafehouseHaulerJob.CorpsePhase.APPROACH && this.phase != SafehouseHaulerJob.CorpsePhase.GRAB
               ? this.phase == CorpsePhase.DROP || draggingOwnBody(var1, this)
               : SafehouseHaulerJob.isCorpseInsideSafehouse(var2, this.corpse) && SafehouseHaulerJob.isHaulableCorpse(this.corpse);
         }
      }
   }

   static final class DirectCorpseCleanup {
      // Other haulers can advance the shared cursor without this order inspecting those tiles.
      final ScanProgress progress = new ScanProgress();
      int moved;
      boolean deferred;
      int emptyScans;
      String reason;

      String result() {
         if (reason != null) return blocked(reason);
         return emptyScans > 0 ? "completed: moved " + moved + " corpse(s) outside" : null;
      }

      String blocked(String reason) {
         return "partial: moved " + moved + " corpse(s) outside; blocked: " + reason;
      }

      boolean canScan(boolean vehicle, boolean walkable) {
         if (!vehicle && walkable) return true;
         reason = vehicle ? "vehicle in corpse zone" : "corpse zone inaccessible";
         return false;
      }

      void endSweep() {
         if (!deferred) emptyScans++;
         deferred = false;
      }

      DirectCorpseCleanup(int var1) {
         this.moved = Math.max(0, var1);
      }
   }

   private static final class HaulPlan {
      final ArrayList<SafehouseHaulerJob.BatchEntry> entries;
      final FactionBase.StorageAssignment destinationStorage;
      NPCMoveTargets.Point destinationPoint;
      SafehouseHaulerJob.Phase phase;
      SafehouseHaulerJob.BatchEntry activeEntry;
      SafehouseHaulerJob.Step pendingStep = SafehouseHaulerJob.Step.NONE;
      SafehouseHaulerJob.BatchEntry pendingStepEntry;
      int stepAttempts;
      boolean destinationFullReported;

      static SafehouseHaulerJob.HaulPlan fromBatch(
         ArrayList<SafehouseHaulerJob.BatchEntry> var0, FactionBase.StorageAssignment var1, NPCMoveTargets.Point var2, SafehouseHaulerJob.Phase var3
      ) {
         return new SafehouseHaulerJob.HaulPlan(var0, var1, var2, var3);
      }

      private HaulPlan(
         ArrayList<SafehouseHaulerJob.BatchEntry> var1, FactionBase.StorageAssignment var2, NPCMoveTargets.Point var3, SafehouseHaulerJob.Phase var4
      ) {
         this.entries = var1 != null ? var1 : new ArrayList<>();
         this.destinationStorage = var2;
         this.destinationPoint = var3;
         this.phase = var4;

         for (SafehouseHaulerJob.BatchEntry var6 : this.entries) {
            if (var6 != null && var6.failureKey != null) {
               var6.failureKey = SafehouseHaulerJob.failureKey(var6.failureKey, SafehouseHaulerJob.storageKey(var2));
            }
         }
      }

      NPCMoveTargets.Point firstSourcePoint() {
         SafehouseHaulerJob.BatchEntry var1 = this.nextFetchEntry(null);
         return var1 != null ? var1.sourcePoint : null;
      }

      SafehouseHaulerJob.BatchEntry nextFetchEntry(IsoNPC var1) {
         for (SafehouseHaulerJob.BatchEntry var3 : this.entries) {
            if (var3 != null
               && !var3.skipped
               && (var1 == null || !var3.hasInventoryItem(var1))
               && !var3.hasDestinationItem(this.destinationStorage)
               && var3.sourceType != SafehouseHaulerJob.SourceType.INVENTORY) {
               return var3;
            }
         }

         return null;
      }

      SafehouseHaulerJob.BatchEntry nextStoreEntry(IsoNPC var1) {
         for (SafehouseHaulerJob.BatchEntry var3 : this.entries) {
            if (var3 != null && !var3.skipped && var3.hasInventoryItem(var1)) {
               return var3;
            }
         }

         return null;
      }

      void skipEntry(SafehouseHaulerJob.BatchEntry var1) {
         if (var1 != null) {
            var1.skipped = true;
            if (this.activeEntry == var1) {
               this.activeEntry = null;
            }
         }
      }

      int completedPickupCount(IsoNPC var1) {
         int var2 = 0;

         for (SafehouseHaulerJob.BatchEntry var4 : this.entries) {
            if (var4 != null && (var4.hasInventoryItem(var1) || var4.hasDestinationItem(this.destinationStorage))) {
               var2++;
            }
         }

         return var2;
      }

      int completedStoreCount() {
         int var1 = 0;

         for (SafehouseHaulerJob.BatchEntry var3 : this.entries) {
            if (var3 != null && var3.hasDestinationItem(this.destinationStorage)) {
               var1++;
            }
         }

         return var1;
      }

      void markStep(SafehouseHaulerJob.Step var1) {
         if (this.pendingStep == var1 && this.pendingStepEntry == this.activeEntry) {
            this.stepAttempts++;
         } else {
            this.pendingStep = var1;
            this.pendingStepEntry = this.activeEntry;
            this.stepAttempts = 1;
         }
      }

      void clearStep(SafehouseHaulerJob.Step var1) {
         if (this.pendingStep == var1) {
            this.pendingStep = SafehouseHaulerJob.Step.NONE;
            this.pendingStepEntry = null;
            this.stepAttempts = 0;
         }
      }

      boolean stepFailed(SafehouseHaulerJob.Step var1, int var2, IsoNPC var3) {
         return this.pendingStep == var1 && this.pendingStepEntry == this.activeEntry && this.stepAttempts >= var2 && !SafehouseHaulerJob.hasRunnableTask(var3);
      }

      boolean isValid(IsoNPC var1) {
         if (this.destinationStorage != null
            && this.destinationPoint != null
            && !this.entries.isEmpty()
            && SafehouseHaulerJob.destinationStillAssigned(var1, this)) {
            for (SafehouseHaulerJob.BatchEntry var3 : this.entries) {
               if (var3 != null && !var3.skipped) {
                  if (var3.hasDestinationItem(this.destinationStorage)) {
                     return true;
                  }

                  if (var3.hasInventoryItem(var1)) {
                     return true;
                  }

                  if (this.phase == SafehouseHaulerJob.Phase.FETCH && var3.hasSourceItem()) {
                     return true;
                  }
               }
            }

            return false;
         } else {
            return false;
         }
      }

      String debugKey() {
         return this.activeEntry != null && this.activeEntry.failureKey != null ? this.activeEntry.failureKey : "batch:" + this.entries.size();
      }
   }

   private static enum Phase {
      FETCH,
      DELIVER;
   }

   private static final class Reservation {
      final String ownerKey;
      final long expiresAtMs;

      Reservation(String var1, long var2) {
         this.ownerKey = var1;
         this.expiresAtMs = var2;
      }
   }

   private static final class ScanProgress {
      long nextWorldScanMs;
      long nextCorpseScanMs;
      long corpseScanOffset;
      String corpseScanSignature = "";
      long nextStorageScanMs;
      final ArrayDeque<String> storageQueue = new ArrayDeque<>();
      final HashMap<String, Long> storageRequests = new HashMap<>();
   }

   private static final class SortCursor {
      String baseId;
      String storageKey;
      int itemIndex;
   }

   private static enum SourceType {
      WORLD,
      STORAGE,
      INVENTORY;
   }

   private static enum Step {
      NONE,
      MOVE_SOURCE,
      PICKUP,
      MOVE_DESTINATION,
      STORE;
   }

   private static final class WorldCandidate {
      final IsoWorldInventoryObject worldObject;
      final InventoryItem item;
      final NPCMoveTargets.Point sourcePoint;
      final FactionBase.StorageAssignment destination;
      final NPCMoveTargets.Point destinationPoint;
      final String sourceKey;
      final String role;
      final float score;
      boolean selected;

      WorldCandidate(
         IsoWorldInventoryObject var1,
         InventoryItem var2,
         NPCMoveTargets.Point var3,
         FactionBase.StorageAssignment var4,
         NPCMoveTargets.Point var5,
         String var6,
         String var7,
         float var8
      ) {
         this.worldObject = var1;
         this.item = var2;
         this.sourcePoint = var3;
         this.destination = var4;
         this.destinationPoint = var5;
         this.sourceKey = var6;
         this.role = var7;
         this.score = var8;
      }
   }
}
