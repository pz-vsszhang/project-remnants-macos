package npcfw.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NavGrid;
import npcfw.nav.NavSpeedPolicy;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.tasks.NPCTaskRunner;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.core.Translator;
import zombie.debug.DebugLog;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.ItemPickerJava;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.areas.IsoBuilding;
import zombie.iso.areas.IsoRoom;
import zombie.iso.areas.IsoRoomExit;
import zombie.iso.areas.IsoRoomExit.ExitType;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.network.GameClient;

public final class PartyBuildingLootController {
   private static final String TASK_SOURCE = "party-building-loot";
   private static final float CAPACITY_LIMIT = 0.9F;
   private static final int MAX_MOVE_ATTEMPTS = 2;
   private static final int MAX_BLOCKED_ATTEMPTS = 3;
   private static final long BLOCKED_RETRY_MS = 2000L;
   private static final float SEARCH_BASE_SECONDS = 0.5F;
   private static final float SEARCH_SECONDS_PER_CAPACITY = 0.02F;
   private static final float SEARCH_MAX_SECONDS = 1.4F;
   private static final float DECOY_SEARCH_SECONDS = 0.35F;
   private static final float LOOTED_SEARCH_SECONDS = 0.2F;
   private static final float NEAR_WALK_DIST = 5.0F;
   private static final long PHASE_TIMEOUT_MS = 30000L;
   private static final long ORDER_TIMEOUT_MS = 600000L;
   private static final float ROOM_ENTRY_LOOK_SECONDS = 0.9F;
   private static final float STARTLE_SECONDS = 1.1F;
   private static final long STARTLE_COOLDOWN_MS = 25000L;
   private static final int MAX_DECOY_SEARCHES_PER_ROOM = 2;
   private static final int SMALL_HAUL_ITEMS = 4;
   private static final int SPOKEN_FIND_NAMES = 2;
   private static final int SPEECH_VARIANTS = 5;
   private static final int MAX_SPECIFIC_RESULTS = 64;
   private static final int MAX_SPECIFIC_TRANSFER_UNITS = 10000;
   private static final Map<IsoPlayer, PartyBuildingLootController.State> ACTIVE = new IdentityHashMap<>();
   private static final Map<Object, IsoPlayer> RESERVATIONS = new IdentityHashMap<>();
   private static final Map<IsoPlayer, PartyBuildingLootController.SpecificResult> SPECIFIC_RESULTS = new IdentityHashMap<>();
   private static final ArrayDeque<IsoPlayer> SPECIFIC_RESULT_ORDER = new ArrayDeque<>();

   private PartyBuildingLootController() {
   }

   public static synchronized String begin(IsoPlayer var0, IsoPlayer var1, String var2) {
      if (isSupportedLooter(var0) && isLiving(var0) && isLiving(var1) && validFilter(var2)) {
         IsoGridSquare var3 = var1.getCurrentSquare();
         IsoBuilding var4 = var3 != null ? var3.getBuilding() : null;
         if (var4 == null) {
            return "no_building";
         } else if (isOwnSafehouse(var4)) {
            return "own_safehouse";
         } else if (atCapacityLimit(var0)) {
            emit(var0, var1, "loot.full");
            return "inventory_full";
         } else {
            ArrayList var6 = collectSources(var1, var4, var2);
            if (var6.isEmpty()) {
               emit(var0, var1, hasBlockedRoom(var1, var4) ? "loot.blocked" : "loot.empty");
               return "no_loot";
            } else {
               cancel(var0);
               NPCTaskRunner var7 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getTaskRunner() : new NPCTaskRunner();
               var7.reset(var0);
               VehicleAccess.cancelPath(var0);
               ACTIVE.put(var0, new PartyBuildingLootController.State(var1, var4, var2, var6, var7));
               return "accepted";
            }
         }
      } else {
         return "invalid";
      }
   }

   public static synchronized String beginSpecific(IsoPlayer var0, IsoPlayer var1, IsoBuilding var2, String var3, int var4, boolean var5) {
      if (isSupportedLooter(var0) && isLiving(var0) && isLiving(var1) && var3 != null && !var3.trim().isEmpty() && (var5 || var4 > 0)) {
         if (var2 == null) {
            return "no_building";
         } else if (isOwnSafehouse(var2)) {
            return "own_safehouse";
         } else if (ACTIVE.containsKey(var0) || SPECIFIC_RESULTS.containsKey(var0)) {
            return "busy";
         } else if (atCapacityLimit(var0)) {
            return "inventory_full";
         } else {
            ArrayList var6 = collectSources(var1, var2, "", true);
            if (var6.isEmpty()) {
               return "no_loot";
            } else {
               NPCTaskRunner var7 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getTaskRunner() : new NPCTaskRunner();
               var7.reset(var0);
               VehicleAccess.cancelPath(var0);
               PartyBuildingLootController.State var8 = new PartyBuildingLootController.State(var1, var2, "", var6, var7, var3.trim(), var4, var5);
               collectInventoryIdentities(var0.getInventory(), var8.priorInventory, identitySet());
               ACTIVE.put(var0, var8);
               return "accepted";
            }
         }
      } else {
         return "invalid";
      }
   }

   public static synchronized PartyBuildingLootController.SpecificResult snapshotSpecificResult(IsoPlayer var0) {
      PartyBuildingLootController.State var1 = ACTIVE.get(var0);
      if (var1 != null && var1.isSpecific()) {
         recordSpecificAcquisitions(var0, var1);
         String var2 = var1.pausedForThreat ? "paused for threat" : "searching";
         if (var1.specificSnapshot == null || !var2.equals(var1.specificSnapshot.reason)) {
            var1.specificSnapshot = new PartyBuildingLootController.SpecificResult(var1, false, false, var2);
         }

         return var1.specificSnapshot;
      } else {
         return SPECIFIC_RESULTS.get(var0);
      }
   }

   public static synchronized PartyBuildingLootController.SpecificResult drainSpecificResult(IsoPlayer var0) {
      PartyBuildingLootController.SpecificResult var1 = SPECIFIC_RESULTS.remove(var0);
      if (var1 != null) {
         SPECIFIC_RESULT_ORDER.removeIf(var1x -> var1x == var0);
      }

      return var1;
   }

   public static synchronized boolean tick(IsoPlayer var0, float var1, boolean var2) {
      if (var0 == null) {
         return false;
      } else {
         IsoPlayer var3 = var0;
         PartyBuildingLootController.State var4 = ACTIVE.get(var0);
         if (var4 == null) {
            return false;
         } else {
            recordSpecificAcquisitions(var0, var4);
            if (var4.quotaReached()) {
               finish(var0, "requested quantity acquired");
               return false;
            } else {
               if (Float.isFinite(var1) && var1 > 0.0F) {
                  var4.elapsedSeconds = var4.elapsedSeconds + Math.min(var1, 0.25F);
               }

               if (isLiving(var0) && isLiving(var4.issuer) && var0.getVehicle() == null && var4.issuer.getVehicle() == null) {
                  if (var2) {
                     if (!var4.pausedForThreat) {
                        clearRuntimeTask(var0, var4);
                        releaseCurrent(var0, var4);
                        var4.pausedForThreat = true;
                        emit(var0, var4.issuer, "loot.interrupted");
                     }

                     return false;
                  } else {
                     if (var4.pausedForThreat) {
                        var4.runner.reset(var0);
                        VehicleAccess.cancelPath(var0);
                        var4.pausedForThreat = false;
                     }

                     if (atCapacityLimit(var0)) {
                        finish(var0, "inventory capacity reached");
                        return false;
                     } else {
                        long var5 = System.currentTimeMillis();
                        if (var5 - var4.startedAtMs >= 600000L) {
                           finish(var0, "loot order timed out");
                           return false;
                        } else if (var4.task != null && var5 - var4.phaseStartedAtMs >= 30000L) {
                           clearRuntimeTask(var0, var4);
                           skipCurrent(var0, var4);
                           var4.phaseStartedAtMs = var5;
                           return true;
                        } else if (var4.task != null) {
                           if (var4.phase == PartyBuildingLootController.Phase.SEARCH && shouldStartle(var0, var4, var5)) {
                              var4.lastStartleMs = var5;
                              var4.runner.reset(var0);
                              startStartle(var0, var4);
                              return true;
                           } else {
                              tickTask(var0, var4, var1);
                              return ACTIVE.containsKey(var0);
                           }
                        } else {
                           int var7 = var4.sources.size();

                           while (var7-- > 0) {
                              PartyBuildingLootController.Source var8 = bestAvailableSource(var3, var4);
                              if (var8 == null) {
                                 if (hasReservedSource(var3, var4)) {
                                    return true;
                                 }

                                 finish(var3, "building sweep complete");
                                 return false;
                              }

                              if (reserve(var3, var8)) {
                                 if (startSource(var3, var4, var8)) {
                                    return true;
                                 }

                                 deferCurrent(var3, var4, var8);
                              }
                           }

                           if (hasReservedSource(var3, var4)) {
                              return true;
                           } else {
                              finish(var3, "no reachable matching loot remains");
                              return false;
                           }
                        }
                     }
                  }
               } else {
                  finish(var0, "invalid actor or vehicle transition");
                  return false;
               }
            }
         }
      }
   }

   private static void deferCurrent(IsoPlayer var0, PartyBuildingLootController.State var1, PartyBuildingLootController.Source var2) {
      if (var2 != null) {
         var2.blockedAttempts++;
         if (var2.blockedAttempts >= 3) {
            var2.skipped = true;
            if (var1.isSpecific()) {
               var1.searchFailed = true;
            }
         } else {
            var2.retryAfterMs = System.currentTimeMillis() + 2000L;
         }
      }

      var1.current = null;
      var1.phase = null;
      release(var0, var2);
   }

   public static synchronized boolean cancel(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         PartyBuildingLootController.State var2 = ACTIVE.remove(var0);
         if (var2 == null) {
            return false;
         } else {
            clearRuntimeTask(var0, var2);
            releaseAll(var0);
            if (var2.isSpecific()) {
               retainSpecificResult(var0, var2, "cancelled");
            }

            return true;
         }
      }
   }

   public static synchronized boolean isActive(IsoPlayer var0) {
      return var0 != null && ACTIVE.containsKey(var0);
   }

   public static synchronized void reset() {
      for (IsoPlayer var1 : new ArrayList<>(ACTIVE.keySet())) {
         cancel(var1);
      }

      ACTIVE.clear();
      RESERVATIONS.clear();
      SPECIFIC_RESULTS.clear();
      SPECIFIC_RESULT_ORDER.clear();
   }

   public static boolean filterMatchesRole(String var0, String var1, boolean var2) {
      String var3 = normalize(var0);
      String var4 = var1 != null ? var1.toUpperCase() : "GENERAL";
      if ("food".equals(var3)) {
         return var4.startsWith("FOOD_");
      } else if ("medical".equals(var3)) {
         return "MEDICAL".equals(var4);
      } else if ("combat".equals(var3)) {
         return var4.startsWith("WEAPONS") || var4.startsWith("AMMO");
      } else if ("crafting".equals(var3)) {
         return var4.startsWith("TOOLS_") || var4.startsWith("MATERIALS_") || var4.startsWith("FARMING_") || "COOKING".equals(var4);
      } else {
         return "clothing".equals(var3) ? var4.startsWith("CLOTHING") || "GEAR_BAGS".equals(var4) || var2 : "books".equals(var3) && "BOOKS".equals(var4);
      }
   }

   private static void tickTask(IsoPlayer var0, PartyBuildingLootController.State var1, float var2) {
      NPCTask var3 = var1.task;
      float var4 = Float.isFinite(var2) && var2 > 0.0F ? Math.min(var2, 0.25F) : 0.016666668F;
      var1.runner.tick(var0, var4);
      NavSpeedPolicy.enforce(var0);
      if (!var3.isActive()) {
         boolean var5 = var3.status == NPCTask.Status.COMPLETED;
         PartyBuildingLootController.Phase var6 = var1.phase;
         recordSpecificAcquisitions(var0, var1);
         var1.runner.reset(var0);
         var1.task = null;
         var1.phaseStartedAtMs = System.currentTimeMillis();
         if (var6 != PartyBuildingLootController.Phase.ROOM_LOOK && var6 != PartyBuildingLootController.Phase.STARTLE) {
            if (var6 == PartyBuildingLootController.Phase.MOVE) {
               if (var5 && canReach(var0, var1.current)) {
                  IsoRoom var12 = var1.current != null ? var1.current.room() : null;
                  if (var12 != null && !var1.roomEntered) {
                     var1.roomEntered = true;
                     announceRoomEntry(var0, var1, var12);
                     if (startRoomLook(var0, var1)) {
                        return;
                     }
                  }

                  if (queueSearchOrTransfer(var0, var1)) {
                     return;
                  }
               } else if (var1.current != null && var1.current.moveAttempts < 2 && startMove(var0, var1, var1.current)) {
                  return;
               }

               skipCurrent(var0, var1);
            } else if (var6 == PartyBuildingLootController.Phase.SEARCH) {
               PartyBuildingLootController.Source var11 = var1.current;
               if (!var1.isSpecific() || var5 && var11 != null && var11.isValid(var1.building) && canReach(var0, var11)) {
                  if (var11 != null) {
                     if (var1.isSpecific()) {
                        exploreContainer(var11.container, var1.issuer);
                        if (var11.container != null && !var11.container.isExplored()) {
                           var1.searchFailed = true;
                           skipCurrent(var0, var1);
                           return;
                        }
                     }

                     var11.searched = true;
                     if (!var11.hasLoot && var11.room() != null) {
                        IsoRoom var13 = var11.room();
                        var1.decoysByRoom.merge(var13, 1, Integer::sum);
                     }
                  }

                  if (!var5 || !canReach(var0, var1.current) || !queueTransfer(var0, var1)) {
                     skipCurrent(var0, var1);
                  }
               } else {
                  skipCurrent(var0, var1);
               }
            } else if (var6 == PartyBuildingLootController.Phase.TAKE && var1.isSpecific()) {
               if (var1.quotaReached()) {
                  finish(var0, "requested quantity acquired");
               } else {
                  var1.batch.clear();
                  if (!var5 || !queueTransfer(var0, var1)) {
                     if (!var5) {
                        var1.searchFailed = true;
                     }

                     skipCurrent(var0, var1);
                  }
               }
            } else {
               if (var6 == PartyBuildingLootController.Phase.TAKE && var5) {
                  int var7 = var1.lootedCount;
                  int var8 = 99;

                  for (InventoryItem var10 : var1.batch) {
                     if (var10 != null && var10.getContainer() == var0.getInventory()) {
                        var1.lootedCount++;
                        var1.manifest.merge(var10.getDisplayName() + " @ " + sourceLabel(var1.current), 1, Integer::sum);
                        var8 = Math.min(var8, rolePriority(SafehouseHaulerJob.classifyRole(var10)));
                        stowLootItem(var0, var10);
                     }
                  }

                  boolean var14 = var1.lootedCount > var7;
                  if (!var1.foundDialogueEmitted && var14 && var1.elapsedSeconds >= 10.0F) {
                     emit(var0, var1.issuer, "loot.found");
                     var1.foundDialogueEmitted = true;
                  } else if (var14 && !var1.roomFindAnnounced && var8 <= 2 && hasOtherLooter(var0)) {
                     var1.roomFindAnnounced = true;
                     emit(var0, var1.issuer, "loot.callout");
                  }
               }

               skipCurrent(var0, var1);
            }
         } else if (var1.current == null || !canReach(var0, var1.current) || !queueSearchOrTransfer(var0, var1)) {
            releaseCurrent(var0, var1);
         }
      }
   }

   private static void stowLootItem(IsoPlayer var0, InventoryItem var1) {
      if (var0 != null && var1 != null && var1.getContainer() == var0.getInventory()) {
         for (InventoryItem var3 : new ArrayList<>(var0.getInventory().getItems())) {
            if (var3 instanceof InventoryContainer && var3 != var1 && var0.isEquipped(var3)) {
               ItemContainer var4 = ((InventoryContainer)var3).getInventory();
               if (var4 != null && var4.isItemAllowed(var1) && var4.hasRoomFor(var0, var1)) {
                  var4.AddItem(var1);
                  var0.getInventory().setDrawDirty(true);
                  var4.setDrawDirty(true);
                  return;
               }
            }
         }
      }
   }

   private static boolean startSource(IsoPlayer var0, PartyBuildingLootController.State var1, PartyBuildingLootController.Source var2) {
      var1.current = var2;
      IsoRoom var3 = var2.room();
      if (var3 != null && var3 != var1.sweepingRoom) {
         var1.sweepingRoom = var3;
         var1.roomEntered = false;
         var1.roomFindAnnounced = false;
      }

      if (canReach(var0, var2)) {
         if (var3 != null && !var1.roomEntered) {
            var1.roomEntered = true;
            announceRoomEntry(var0, var1, var3);
            return startRoomLook(var0, var1);
         } else {
            return queueSearchOrTransfer(var0, var1);
         }
      } else {
         return startMove(var0, var1, var2);
      }
   }

   private static boolean shouldStartle(IsoPlayer var0, PartyBuildingLootController.State var1, long var2) {
      if (!(var0 instanceof IsoNPC)) {
         return false;
      } else if (var2 - var1.lastStartleMs < 25000L) {
         return false;
      } else if (var2 - var1.startedAtMs < 4000L) {
         return false;
      } else {
         try {
            ThreatAwareness.MemoryPoint var4 = ThreatAwareness.bestActiveMemory(((IsoNPC)var0).getBlackboard());
            if (var4 != null && var4.revision != var1.lastStartleRevision) {
               var1.lastStartleRevision = var4.revision;
               return true;
            } else {
               return false;
            }
         } catch (Throwable var5) {
            return false;
         }
      }
   }

   private static boolean startStartle(IsoPlayer var0, PartyBuildingLootController.State var1) {
      NPCTask var2 = new NPCTask("Wait").setDuration(1.1F).setInterruptible(true).setExtra("source", "party-building-loot");
      var1.phase = PartyBuildingLootController.Phase.STARTLE;
      var1.task = var2;
      var1.batch.clear();
      var1.runner.addTask(var0, var2);
      return true;
   }

   private static boolean hasOtherLooter(IsoPlayer var0) {
      for (IsoPlayer var2 : ACTIVE.keySet()) {
         if (var2 != var0) {
            return true;
         }
      }

      return false;
   }

   private static boolean startRoomLook(IsoPlayer var0, PartyBuildingLootController.State var1) {
      NPCTask var2 = new NPCTask("Wait").setDuration(0.9F).setInterruptible(true).setExtra("source", "party-building-loot");
      var1.phase = PartyBuildingLootController.Phase.ROOM_LOOK;
      var1.task = var2;
      var1.batch.clear();
      var1.runner.addTask(var0, var2);
      return true;
   }

   private static void announceRoomEntry(IsoPlayer var0, PartyBuildingLootController.State var1, IsoRoom var2) {
      if (!var1.announcedRooms.contains(var2)) {
         var1.announcedRooms.add(var2);
         if (var1.announcedRooms.size() > 1) {
            emit(var0, var1.issuer, roomHoldsLoot(var1, var2) ? "loot.room.searching" : "loot.room.empty");
         }
      }
   }

   private static boolean queueSearchOrTransfer(IsoPlayer var0, PartyBuildingLootController.State var1) {
      PartyBuildingLootController.Source var2 = var1.current;
      if (var2 == null) {
         return false;
      } else if (!var1.isSpecific() || var2.isValid(var1.building) && canReach(var0, var2)) {
         return var2.container != null && !var2.searched ? startSearch(var0, var1, var2) : queueTransfer(var0, var1);
      } else {
         return false;
      }
   }

   private static boolean startSearch(IsoPlayer var0, PartyBuildingLootController.State var1, PartyBuildingLootController.Source var2) {
      NPCTask var3 = new NPCTask("Wait").setDuration(searchDuration(var1, var2)).setInterruptible(true).setExtra("source", "party-building-loot");
      var1.phase = PartyBuildingLootController.Phase.SEARCH;
      var1.task = var3;
      var1.batch.clear();
      var1.runner.addTask(var0, var3);
      return true;
   }

   private static float searchDuration(PartyBuildingLootController.State var0, PartyBuildingLootController.Source var1) {
      if (var1.previouslyLooted) {
         return 0.2F;
      } else if (!var0.isSpecific() && !var1.hasLoot) {
         return jitter(var0, var1, 0.35F);
      } else {
         float var2 = 0.0F;

         try {
            if (var1.container != null) {
               var2 = var1.container.getCapacity();
            }
         } catch (Throwable var4) {
         }

         float var3 = 0.5F + var2 * 0.02F;
         return jitter(var0, var1, Math.max(0.5F, Math.min(1.4F, var3)));
      }
   }

   private static float jitter(PartyBuildingLootController.State var0, PartyBuildingLootController.Source var1, float var2) {
      Object var3 = var1 != null ? var1.key() : null;
      int var4 = (var3 != null ? System.identityHashCode(var3) : 0) + var0.timingSalt;
      float var5 = 0.75F + Math.abs(var4) % 101 / 200.0F;
      return var2 * var5;
   }

   private static boolean startMove(IsoPlayer var0, PartyBuildingLootController.State var1, PartyBuildingLootController.Source var2) {
      NPCMoveTargets.Point var3 = interactionPoint(var0, var2);
      if (var3 == null) {
         return false;
      } else {
         NPCTask var4 = NPCMoveTargets.moveToPreciseInteractionPoint(var3, "party-building-loot");
         if (var4 == null) {
            return false;
         } else {
            if (nearCurrentPosition(var0, var3)) {
               NPCMoveTargets.markWalkOnly(var4);
            }

            var2.moveAttempts++;
            var1.phase = PartyBuildingLootController.Phase.MOVE;
            var1.task = var4;
            var1.batch.clear();
            var1.runner.addTask(var0, var4);
            return true;
         }
      }
   }

   private static boolean queueTransfer(IsoPlayer var0, PartyBuildingLootController.State var1) {
      PartyBuildingLootController.Source var2 = var1.current;
      if (var2 == null) {
         return false;
      } else if (var1.isSpecific()) {
         return queueSpecificTransfer(var0, var1, var2);
      } else {
         ArrayList var3 = takeBatch(var0, var1, var2);
         if (var3.isEmpty()) {
            return false;
         } else {
            NPCTask var4 = var2.container != null
               ? NPCItemTransferExecutor.takeFromContainer(var3, var2.container)
               : NPCItemTransferExecutor.pickupWorld(var2.worldObject, (InventoryItem)var3.get(0));
            var1.phase = PartyBuildingLootController.Phase.TAKE;
            var1.task = var4;
            var1.batch.clear();
            var1.batch.addAll(var3);
            var1.runner.addTask(var0, var4);
            return true;
         }
      }
   }

   private static boolean queueSpecificTransfer(IsoPlayer var0, PartyBuildingLootController.State var1, PartyBuildingLootController.Source var2) {
      if (!var1.quotaReached() && var2.isValid(var1.building) && canReach(var0, var2)) {
         if (var2.container != null && !var2.searched) {
            return false;
         } else {
            ArrayList<InventoryItem> var3 = new ArrayList();
            if (var2.container != null) {
               var3.addAll(var2.container.getItems());
            } else {
               var3.add(var2.worldObject.getItem());
            }

            int var4 = 0;
            int var5 = 0;
            InventoryItem var6 = null;
            boolean var7 = false;
            float var8 = Math.max(
               0.0F, Math.min(capacityRemaining(var0), var0.getInventory().getEffectiveCapacity(var0) - var0.getInventory().getCapacityWeight())
            );

            for (InventoryItem var10 : var3) {
               if (var10 != null && !var1.priorInventory.contains(var10) && !var1.acquiredIdentities.contains(var10)) {
                  int var11 = NPCDirectOrderController.itemMatchScore(
                     var1.itemQuery, var10.getFullType(), var10.getDisplayName(), var10.getName(), var10.getType()
                  );
                  if (var11 > 0) {
                     var7 = true;
                     if ((var2.container == null || var2.container.isRemoveItemAllowed(var10)) && !NPCDirectOrderController.reservedByOther(var0, var10)) {
                        int var12 = Math.max(1, var10.getCount());
                        int var13 = var1.all ? var12 : Math.min(var12, var1.quantity - var1.lootedCount);
                        var13 = Math.min(var13, 10000);
                        float var14 = Math.max(0.0F, var10.getUnequippedWeight()) / var12;
                        if (var14 > 0.0F) {
                           var13 = Math.min(var13, (int)Math.min(2.147483647E9, Math.floor((var8 + 0.001F) / var14)));
                        }

                        if (var13 <= 0 || !var0.getInventory().isItemAllowed(var10)) {
                           var1.capacitySkipped++;
                           var2.capacitySkipped = true;
                        } else if (var11 > var4) {
                           var6 = var10;
                           var4 = var11;
                           var5 = var13;
                        }
                     } else {
                        var1.searchFailed = true;
                     }
                  }
               }
            }

            var2.exhausted = !var7;
            if (var6 == null) {
               return false;
            } else if (var2.worldObject != null && !splitSpecificWorldStack(var1, var2, var6, var5)) {
               var1.searchFailed = true;
               return false;
            } else {
               NPCTask var15 = var2.container != null
                  ? NPCItemTransferExecutor.takeFromContainer(var6, var2.container, var5)
                  : NPCItemTransferExecutor.pickupWorld(var2.worldObject, var6);
               var1.phase = PartyBuildingLootController.Phase.TAKE;
               var1.task = var15;
               var1.phaseStartedAtMs = System.currentTimeMillis();
               var1.batch.clear();
               var1.batch.add(var6);
               var1.runner.addTask(var0, var15);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean splitSpecificWorldStack(PartyBuildingLootController.State var0, PartyBuildingLootController.Source var1, InventoryItem var2, int var3) {
      int var4 = Math.max(1, var2.getCount());
      if (var3 == var4) {
         return true;
      } else {
         IsoGridSquare var5 = var1.square();
         if (var3 > 0 && var3 <= var4 && var5 != null) {
            InventoryItem var6 = var2.createCloneItem();
            if (var6 == null) {
               return false;
            } else {
               var6.setCount(var4 - var3);
               IsoWorldInventoryObject var7 = var1.worldObject;
               var5.AddWorldInventoryItem(var6, var7.xoff, var7.yoff, var7.zoff, false);
               IsoWorldInventoryObject var8 = var6.getWorldItem();
               if (var8 != null && var8.getItem() == var6 && var8.getSquare() == var5) {
                  var2.setCount(var3);
                  var8.setIgnoreRemoveSandbox(var7.isIgnoreRemoveSandbox());
                  var8.setExtendedPlacement(var7.isExtendedPlacement());
                  var0.sources.add(new PartyBuildingLootController.Source(var8));
                  var8.transmitCompleteItemToClients();
                  var7.transmitCompleteItemToClients();
                  return true;
               } else {
                  return false;
               }
            }
         } else {
            return false;
         }
      }
   }

   private static void collectInventoryIdentities(ItemContainer var0, Set<InventoryItem> var1, Set<ItemContainer> var2) {
      if (var0 != null && var2.add(var0)) {
         for (InventoryItem var4 : var0.getItems()) {
            if (var4 != null && var1.add(var4) && var4 instanceof InventoryContainer) {
               collectInventoryIdentities(((InventoryContainer)var4).getInventory(), var1, var2);
            }
         }
      }
   }

   private static void recordSpecificAcquisitions(IsoPlayer var0, PartyBuildingLootController.State var1) {
      if (var1.isSpecific() && var1.phase == PartyBuildingLootController.Phase.TAKE && var0.getInventory() != null) {
         for (InventoryItem var3 : var1.batch) {
            if (var3 != null
               && !var1.priorInventory.contains(var3)
               && !var1.acquiredIdentities.contains(var3)
               && var0.getInventory().getItemWithIDRecursiv(var3.getID()) == var3) {
               var1.acquiredIdentities.add(var3);
               PartyBuildingLootController.SpecificItem var4 = new PartyBuildingLootController.SpecificItem(var3, var1.current);
               var1.acquired.add(var4);
               var1.specificSnapshot = null;
               var1.lootedCount = (int)Math.min(2147483647L, (long)var1.lootedCount + var4.count);
               if (var1.current != null && var1.current.worldObject != null) {
                  var1.current.exhausted = true;
               }
            }
         }
      }
   }

   private static void retainSpecificResult(IsoPlayer var0, PartyBuildingLootController.State var1, String var2) {
      boolean var3 = "building sweep complete".equals(var2) || "no reachable matching loot remains".equals(var2);
      boolean var4 = !var1.searchFailed && var1.capacitySkipped == 0;

      for (PartyBuildingLootController.Source var6 : var1.sources) {
         var4 &= var6.exhausted;
      }

      boolean var7 = !"cancelled".equals(var2) && (var1.quotaReached() || var1.all && var3 && var4);
      SPECIFIC_RESULTS.put(var0, new PartyBuildingLootController.SpecificResult(var1, true, var7, var2));
      SPECIFIC_RESULT_ORDER.removeIf(var1x -> var1x == var0);
      SPECIFIC_RESULT_ORDER.addLast(var0);

      while (SPECIFIC_RESULT_ORDER.size() > 64) {
         SPECIFIC_RESULTS.remove(SPECIFIC_RESULT_ORDER.removeFirst());
      }
   }

   private static ArrayList<InventoryItem> takeBatch(IsoPlayer var0, PartyBuildingLootController.State var1, PartyBuildingLootController.Source var2) {
      ArrayList<InventoryItem> var3 = eligibleItems(var2, var1.filterId);
      Collections.sort(var3, Comparator.comparingInt(var0x -> rolePriority(SafehouseHaulerJob.classifyRole(var0x))));
      ArrayList var4 = new ArrayList();
      float var5 = capacityRemaining(var0);

      for (InventoryItem var7 : var3) {
         float var8 = Math.max(0.0F, var7.getUnequippedWeight());
         if (!(var8 > var5 + 0.001F) && var0.getInventory().hasRoomFor(var0, var7)) {
            var4.add(var7);
            var5 -= var8;
            if (var2.worldObject != null) {
               break;
            }
         } else {
            var1.capacitySkipped++;
            var2.capacitySkipped = true;
         }
      }

      return var4;
   }

   private static PartyBuildingLootController.Source bestAvailableSource(IsoPlayer var0, PartyBuildingLootController.State var1) {
      long var2 = System.currentTimeMillis();
      PartyBuildingLootController.Source var4 = bestSourceInRoom(var0, var1, var1.sweepingRoom, var2);
      if (var4 != null) {
         return var4;
      } else {
         if (var1.sweepingRoom != null) {
            var1.sweepingRoom = null;
            var1.roomEntered = false;
         }

         PartyBuildingLootController.Source var5 = bestSourceInRoom(var0, var1, null, var2, true);
         return var5 != null ? var5 : bestSourceInRoom(var0, var1, null, var2, false);
      }
   }

   private static PartyBuildingLootController.Source bestSourceInRoom(IsoPlayer var0, PartyBuildingLootController.State var1, IsoRoom var2, long var3) {
      return bestSourceInRoom(var0, var1, var2, var3, false);
   }

   private static PartyBuildingLootController.Source bestSourceInRoom(
      IsoPlayer var0, PartyBuildingLootController.State var1, IsoRoom var2, long var3, boolean var5
   ) {
      PartyBuildingLootController.Source var6 = null;
      double var7 = Double.MAX_VALUE;

      for (PartyBuildingLootController.Source var10 : var1.sources) {
         if (!var10.skipped
            && (!var10.searched || var1.isSpecific())
            && var10.isValid(var1.building)
            && !reservedByOther(var0, var10)
            && var10.retryAfterMs <= var3) {
            IsoRoom var11 = var10.room();
            if ((var2 == null || var11 == var2)
               && (var1.isSpecific() || var10.worldObject == null || !eligibleItems(var10, var1.filterId).isEmpty())
               && isWorthVisiting(var1, var10)
               && (!var5 || var2 != null || !roomClaimedByOther(var0, var11))) {
               IsoGridSquare var12 = var10.square();
               if (var12 != null) {
                  double var13 = var0.getX() - (var12.getX() + 0.5);
                  double var15 = var0.getY() - (var12.getY() + 0.5);
                  double var17 = Math.abs(var0.getZ() - var12.getZ());
                  double var19 = searchOrderHint(var1, var10) * 1000000.0 + var17 * 10000.0 + var13 * var13 + var15 * var15;
                  if (var19 < var7) {
                     var6 = var10;
                     var7 = var19;
                  }
               }
            }
         }
      }

      return var6;
   }

   private static boolean isWorthVisiting(PartyBuildingLootController.State var0, PartyBuildingLootController.Source var1) {
      if (var0.isSpecific()) {
         return true;
      } else if (!var1.hasLoot && var1.worldObject == null) {
         IsoRoom var2 = var1.room();
         if (var2 == null) {
            return false;
         } else {
            return var2 != var0.sweepingRoom && !roomHoldsLoot(var0, var2) ? false : decoysSearched(var0, var2) < 2;
         }
      } else {
         return true;
      }
   }

   private static boolean roomHoldsLoot(PartyBuildingLootController.State var0, IsoRoom var1) {
      if (var1 == null) {
         return false;
      } else {
         for (PartyBuildingLootController.Source var3 : var0.sources) {
            if (var0.isSpecific()) {
               if (!var3.skipped && var3.room() == var1) {
                  return true;
               }
            } else if (var3.hasLoot && !var3.searched && !var3.skipped && var3.room() == var1) {
               return true;
            }
         }

         return false;
      }
   }

   private static int decoysSearched(PartyBuildingLootController.State var0, IsoRoom var1) {
      if (var1 == null) {
         return 0;
      } else {
         Integer var2 = var0.decoysByRoom.get(var1);
         return var2 != null ? var2 : 0;
      }
   }

   private static int searchOrderHint(PartyBuildingLootController.State var0, PartyBuildingLootController.Source var1) {
      if (var0.isSpecific()) {
         return 0;
      } else if (var1.worldObject != null) {
         return sourcePriority(var1, var0.filterId);
      } else if (var1.room() != null && var1.room() == var0.sweepingRoom) {
         return var1.hasLoot ? 45 : 40;
      } else {
         int var2 = roomAffinity(var1.room(), var0.filterId) ? 0 : 4;
         return (var1.hasLoot ? 50 : 60) + var2;
      }
   }

   private static boolean roomAffinity(IsoRoom var0, String var1) {
      String var2 = roomName(var0);
      if (var2.isEmpty()) {
         return false;
      } else {
         String var3 = normalize(var1);
         if ("food".equals(var3)) {
            return var2.contains("kitchen")
               || var2.contains("pantry")
               || var2.contains("diner")
               || var2.contains("bar")
               || var2.contains("grocer")
               || var2.contains("kitchenbar");
         } else if ("medical".equals(var3)) {
            return var2.contains("bathroom")
               || var2.contains("medical")
               || var2.contains("clinic")
               || var2.contains("hospital")
               || var2.contains("pharmacy")
               || var2.contains("firstaid");
         } else if ("combat".equals(var3)) {
            return var2.contains("garage")
               || var2.contains("shed")
               || var2.contains("police")
               || var2.contains("gun")
               || var2.contains("army")
               || var2.contains("storage");
         } else if ("crafting".equals(var3)) {
            return var2.contains("garage")
               || var2.contains("shed")
               || var2.contains("tool")
               || var2.contains("workshop")
               || var2.contains("warehouse")
               || var2.contains("storage");
         } else if ("clothing".equals(var3)) {
            return var2.contains("bedroom") || var2.contains("closet") || var2.contains("clothes") || var2.contains("laundry") || var2.contains("wardrobe");
         } else {
            return !"books".equals(var3)
               ? false
               : var2.contains("library")
                  || var2.contains("office")
                  || var2.contains("bookstore")
                  || var2.contains("study")
                  || var2.contains("classroom")
                  || var2.contains("living");
         }
      }
   }

   private static String roomName(IsoRoom var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            String var1 = var0.getName();
            return var1 != null ? var1.toLowerCase() : "";
         } catch (Throwable var2) {
            return "";
         }
      }
   }

   private static int sourcePriority(PartyBuildingLootController.Source var0, String var1) {
      int var2 = 99;

      for (InventoryItem var4 : eligibleItems(var0, var1)) {
         var2 = Math.min(var2, rolePriority(SafehouseHaulerJob.classifyRole(var4)));
      }

      return var2;
   }

   private static int rolePriority(String var0) {
      if ("MEDICAL".equals(var0)) {
         return 0;
      } else if (var0 != null && var0.startsWith("WEAPONS")) {
         return 1;
      } else if (var0 != null && var0.startsWith("AMMO")) {
         return 2;
      } else if (var0 != null && var0.startsWith("FOOD_")) {
         return 3;
      } else if (var0 == null || !var0.startsWith("TOOLS_") && !var0.startsWith("FARMING_")) {
         if (var0 != null && var0.startsWith("MATERIALS_")) {
            return 5;
         } else if (var0 == null || !var0.startsWith("CLOTHING") && !"GEAR_BAGS".equals(var0)) {
            if ("BOOKS".equals(var0)) {
               return 7;
            } else {
               return "TRASH".equals(var0) ? 9 : 8;
            }
         } else {
            return 6;
         }
      } else {
         return 4;
      }
   }

   private static void exploreContainer(ItemContainer var0, IsoPlayer var1) {
      if (var0 != null) {
         try {
            if (var0.isExplored()) {
               return;
            }

            if (GameClient.client) {
               return;
            }

            IsoPlayer var2 = var1 instanceof IsoNPC ? null : var1;
            ItemPickerJava.fillContainer(var0, var2);
            var0.setExplored(true);
         } catch (Throwable var3) {
            DebugLog.log("[NPCFW] Container loot roll failed: " + var3.getMessage());
         }
      }
   }

   private static ArrayList<PartyBuildingLootController.Source> collectSources(IsoPlayer var0, IsoBuilding var1, String var2) {
      return collectSources(var0, var1, var2, false);
   }

   private static ArrayList<PartyBuildingLootController.Source> collectSources(IsoPlayer var0, IsoBuilding var1, String var2, boolean var3) {
      ArrayList var4 = new ArrayList();
      Set var5 = identitySet();
      Set var6 = identitySet();
      Set<IsoGridSquare> var7 = identitySet();

      for (IsoRoom var9 : reachableRooms(var0, var1)) {
         if (var9 != null) {
            addSquares(var7, var9.getSquares());
            addSquares(var7, var9.getTileList());
         }
      }

      for (IsoGridSquare var18 : var7) {
         if (var18 != null && var18.getBuilding() == var1) {
            for (int var10 = 0; var10 < var18.getObjects().size(); var10++) {
               IsoObject var11 = var18.getObjects().get(var10);
               if (var11 != null && !(var11 instanceof IsoWorldInventoryObject)) {
                  for (int var12 = 0; var12 < var11.getContainerCount(); var12++) {
                     ItemContainer var13 = var11.getContainerByIndex(var12);
                     if (var13 != null
                        && !var13.isCorpse()
                        && var13.getCharacter() == null
                        && var13.getVehicle() == null
                        && var13.getWorldItem() == null
                        && var5.add(var13)) {
                        PartyBuildingLootController.Source var14 = new PartyBuildingLootController.Source(var13);
                        if (var3) {
                           var4.add(var14);
                        } else {
                           exploreContainer(var13, var0);
                           var14.hasLoot = !eligibleItems(var14, var2).isEmpty();

                           try {
                              var14.previouslyLooted = var13.isHasBeenLooted() && !var14.hasLoot;
                           } catch (Throwable var16) {
                           }

                           var4.add(var14);
                        }
                     }
                  }
               }
            }

            for (IsoWorldInventoryObject var20 : var18.getWorldObjects()) {
               if (var20 != null && var6.add(var20)) {
                  PartyBuildingLootController.Source var21 = new PartyBuildingLootController.Source(var20);
                  if (var3 || !eligibleItems(var21, var2).isEmpty()) {
                     var4.add(var21);
                  }
               }
            }
         }
      }

      return var4;
   }

   private static ArrayList<IsoRoom> reachableRooms(IsoPlayer var0, IsoBuilding var1) {
      ArrayList var2 = new ArrayList();
      if (var0 != null && var1 != null && IsoWorld.instance != null) {
         Set<IsoRoom> var3 = exitConnectedRooms(var0, var1);
         Set var4 = identitySet();

         for (IsoRoom var6 : var3) {
            if (var6 != null && var6.getBuilding() == var1 && var4.add(var6)) {
               var2.add(var6);
            }
         }

         for (IsoRoom var8 : var1.rooms) {
            if (var8 != null && var8.getBuilding() == var1 && var4.add(var8)) {
               var2.add(var8);
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   private static Set<IsoRoom> exitConnectedRooms(IsoPlayer var0, IsoBuilding var1) {
      Set var2 = identitySet();
      if (var0 != null && var1 != null && IsoWorld.instance != null) {
         IsoGridSquare var3 = var0.getCurrentSquare();
         IsoRoom var4 = var3 != null ? var3.getRoom() : null;
         if (var4 == null && var3 != null) {
            for (IsoRoom var6 : var1.rooms) {
               if (var6 != null && var6.isInside(var3.getX(), var3.getY(), var3.getZ())) {
                  var4 = var6;
                  break;
               }
            }
         }

         if (var4 != null && var4.getBuilding() == var1) {
            IsoCell var14 = IsoWorld.instance.currentCell;
            ArrayDeque var15 = new ArrayDeque();
            var2.add(var4);
            var15.add(var4);

            while (!var15.isEmpty()) {
               IsoRoom var7 = (IsoRoom)var15.removeFirst();

               for (IsoRoomExit var9 : var7.exits) {
                  if (var9 != null && var9.type != ExitType.Window && var9.to != null && var9.to.from != null) {
                     IsoRoom var10 = var9.to.from;
                     if (var10.getBuilding() == var1 && !var2.contains(var10)) {
                        IsoObject var11;
                        try {
                           var11 = var9.getDoor(var14);
                        } catch (Throwable var13) {
                           continue;
                        }

                        if (!isStrictlyLockedDoor(var11)) {
                           var2.add(var10);
                           var15.add(var10);
                        }
                     }
                  }
               }

               Set<IsoGridSquare> var16 = identitySet();
               addSquares(var16, var7.getSquares());
               addSquares(var16, var7.getTileList());

               for (IsoGridSquare var18 : var16) {
                  enqueueRoom(var1, var2, var15, NavGrid.stairBottomApproach(var18));
                  enqueueRoom(var1, var2, var15, NavGrid.stairUpperLanding(var18));
                  enqueueRoom(var1, var2, var15, NavGrid.stairLandingAbove(var18));
                  enqueueRoom(var1, var2, var15, NavGrid.stairApproachBelow(var18));
               }
            }

            return var2;
         } else {
            return var2;
         }
      } else {
         return var2;
      }
   }

   private static boolean hasBlockedRoom(IsoPlayer var0, IsoBuilding var1) {
      if (IsoWorld.instance == null) {
         return false;
      } else {
         IsoCell var2 = IsoWorld.instance.currentCell;
         Set<IsoRoom> var3 = exitConnectedRooms(var0, var1);

         for (IsoRoom var5 : var3) {
            for (IsoRoomExit var7 : var5.exits) {
               if (var7 != null && var7.to != null && var7.to.from != null) {
                  IsoRoom var8 = var7.to.from;
                  if (var8.getBuilding() == var1 && !var3.contains(var8)) {
                     if (var7.type == ExitType.Window) {
                        return true;
                     }

                     try {
                        if (isStrictlyLockedDoor(var7.getDoor(var2))) {
                           return true;
                        }
                     } catch (Throwable var10) {
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static void enqueueRoom(IsoBuilding var0, Set<IsoRoom> var1, ArrayDeque<IsoRoom> var2, IsoGridSquare var3) {
      IsoRoom var4 = var3 != null ? var3.getRoom() : null;
      if (var4 != null && var4.getBuilding() == var0 && var1.add(var4)) {
         var2.add(var4);
      }
   }

   private static boolean isStrictlyLockedDoor(IsoObject var0) {
      if (var0 == null) {
         return false;
      } else if (var0 instanceof IsoDoor) {
         IsoDoor var2 = (IsoDoor)var0;
         return var2.IsOpen() ? false : var2.isLocked() || var2.isLockedByKey() || var2.isBarricaded() || var2.isObstructed();
      } else if (!(var0 instanceof IsoThumpable)) {
         return false;
      } else {
         IsoThumpable var1 = (IsoThumpable)var0;
         return var1.isDoor() && !var1.IsOpen()
            ? var1.isLocked() || var1.isLockedByKey() || var1.isLockedByPadlock() || var1.getLockedByCode() > 0 || var1.isBarricaded() || var1.isObstructed()
            : false;
      }
   }

   private static boolean isOwnSafehouse(IsoBuilding var0) {
      FactionBase var1 = SafehouseManager.getInstance().getPlayerBase();
      if (var0 != null && var1 != null) {
         IsoCell var2 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
         if (var2 != null) {
            IsoGridSquare var3 = var2.getGridSquare(var1.claimX, var1.claimY, var1.claimZ);
            if (var3 != null && var3.getBuilding() == var0) {
               return true;
            }
         }

         for (IsoRoom var4 : var0.rooms) {
            if (var4 != null) {
               for (IsoGridSquare var6 : var4.getSquares()) {
                  if (var6 != null && insideSafehouseArea(var1, var6.getX(), var6.getY())) {
                     return true;
                  }
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean insideSafehouseArea(FactionBase var0, int var1, int var2) {
      for (FactionBase.Area var4 : var0.areas) {
         if (var4 != null && var1 >= var4.minX && var1 <= var4.maxX && var2 >= var4.minY && var2 <= var4.maxY) {
            return true;
         }
      }

      return false;
   }

   private static ArrayList<InventoryItem> eligibleItems(PartyBuildingLootController.Source var0, String var1) {
      ArrayList var2 = new ArrayList();
      if (var0 == null) {
         return var2;
      } else {
         if (var0.container != null) {
            for (InventoryItem var4 : new ArrayList<>(var0.container.getItems())) {
               if (matches(var1, var4) && var0.container.isRemoveItemAllowed(var4)) {
                  var2.add(var4);
               }
            }
         } else if (var0.worldObject != null) {
            InventoryItem var5 = var0.worldObject.getItem();
            if (matches(var1, var5)) {
               var2.add(var5);
            }
         }

         return var2;
      }
   }

   private static boolean matches(String var0, InventoryItem var1) {
      if (var1 == null) {
         return false;
      } else {
         if ("food".equals(normalize(var0))) {
            try {
               FluidContainer var2 = var1.getFluidContainer();
               if (var2 != null && !var2.isEmpty() && !var2.isTainted() && var2.isWaterSource()) {
                  return true;
               }
            } catch (Throwable var3) {
            }
         }

         return filterMatchesRole(var0, SafehouseHaulerJob.classifyRole(var1), var1 instanceof InventoryContainer);
      }
   }

   private static boolean validFilter(String var0) {
      String var1 = normalize(var0);
      return "food".equals(var1)
         || "medical".equals(var1)
         || "combat".equals(var1)
         || "crafting".equals(var1)
         || "clothing".equals(var1)
         || "books".equals(var1);
   }

   private static String normalize(String var0) {
      return var0 != null ? var0.trim().toLowerCase() : "";
   }

   private static boolean canReach(IsoPlayer var0, PartyBuildingLootController.Source var1) {
      if (var0 != null && var1 != null) {
         return var1.container != null
            ? NPCContainerAccess.canReachContainer(var0, var1.container)
            : NPCContainerAccess.canReachWorldItem(var0, var1.worldObject);
      } else {
         return false;
      }
   }

   private static boolean nearCurrentPosition(IsoPlayer var0, NPCMoveTargets.Point var1) {
      if (var0 != null && var1 != null) {
         if (var1.z != (int)Math.floor(var0.getZ())) {
            return false;
         } else {
            float var2 = var0.getX() - var1.x;
            float var3 = var0.getY() - var1.y;
            return var2 * var2 + var3 * var3 <= 25.0F;
         }
      } else {
         return true;
      }
   }

   private static NPCMoveTargets.Point interactionPoint(IsoPlayer var0, PartyBuildingLootController.Source var1) {
      if (var1 == null) {
         return null;
      } else {
         return var1.container != null
            ? NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var1.container)
            : NPCContainerAccess.bestWorldItemInteractionPoint(var0, var1.worldObject);
      }
   }

   private static boolean atCapacityLimit(IsoPlayer var0) {
      return var0 == null || var0.getMaxWeight() <= 0 || var0.getInventoryWeight() >= var0.getMaxWeight() * 0.9F;
   }

   private static float capacityRemaining(IsoPlayer var0) {
      return Math.max(0.0F, var0.getMaxWeight() * 0.9F - var0.getInventoryWeight());
   }

   private static boolean reserve(IsoPlayer var0, PartyBuildingLootController.Source var1) {
      Object var2 = var1 != null ? var1.key() : null;
      if (var2 != null && !reservedByOther(var0, var1)) {
         RESERVATIONS.put(var2, var0);
         return true;
      } else {
         return false;
      }
   }

   private static boolean roomClaimedByOther(IsoPlayer var0, IsoRoom var1) {
      if (var1 == null) {
         return false;
      } else {
         for (Entry var3 : ACTIVE.entrySet()) {
            if (var3.getKey() != var0) {
               PartyBuildingLootController.State var4 = (PartyBuildingLootController.State)var3.getValue();
               if (var4 != null && var4.sweepingRoom == var1) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   private static boolean reservedByOther(IsoPlayer var0, PartyBuildingLootController.Source var1) {
      Object var2 = var1 != null ? var1.key() : null;
      IsoPlayer var3 = var2 != null ? RESERVATIONS.get(var2) : null;
      if (var3 != null && !ACTIVE.containsKey(var3)) {
         RESERVATIONS.remove(var2);
         var3 = null;
      }

      return var3 != null && var3 != var0;
   }

   private static boolean hasReservedSource(IsoPlayer var0, PartyBuildingLootController.State var1) {
      for (PartyBuildingLootController.Source var3 : var1.sources) {
         if (!var3.skipped
            && (!var3.searched || var1.isSpecific())
            && var3.isValid(var1.building)
            && (var1.isSpecific() || var3.worldObject == null || !eligibleItems(var3, var1.filterId).isEmpty())
            && isWorthVisiting(var1, var3)
            && (reservedByOther(var0, var3) || var1.isSpecific() && var3.retryAfterMs > System.currentTimeMillis())) {
            return true;
         }
      }

      return false;
   }

   private static void release(IsoPlayer var0, PartyBuildingLootController.Source var1) {
      Object var2 = var1 != null ? var1.key() : null;
      if (var2 != null && RESERVATIONS.get(var2) == var0) {
         RESERVATIONS.remove(var2);
      }
   }

   private static void releaseCurrent(IsoPlayer var0, PartyBuildingLootController.State var1) {
      release(var0, var1.current);
      var1.current = null;
      var1.task = null;
      var1.batch.clear();
   }

   private static void releaseAll(IsoPlayer var0) {
      RESERVATIONS.entrySet().removeIf(var1 -> var1.getValue() == var0);
   }

   private static void skipCurrent(IsoPlayer var0, PartyBuildingLootController.State var1) {
      if (var1.isSpecific() && var1.current != null && !var1.current.exhausted) {
         var1.searchFailed = true;
      }

      if (var1.current != null) {
         var1.current.skipped = true;
      }

      releaseCurrent(var0, var1);
   }

   private static void clearRuntimeTask(IsoPlayer var0, PartyBuildingLootController.State var1) {
      recordSpecificAcquisitions(var0, var1);
      var1.runner.reset(var0);
      VehicleAccess.cancelPath(var0);
      var1.task = null;
      var1.batch.clear();
   }

   private static void finish(IsoPlayer var0, String var1) {
      PartyBuildingLootController.State var2 = ACTIVE.remove(var0);
      if (var2 != null) {
         clearRuntimeTask(var0, var2);
         releaseAll(var0);
         if (var2.isSpecific()) {
            retainSpecificResult(var0, var2, var1);
         } else {
            if ("inventory capacity reached".equals(var1)) {
               emit(var0, var2.issuer, "loot.full");
            } else if ("building sweep complete".equals(var1) || "no reachable matching loot remains".equals(var1)) {
               emit(var0, var2.issuer, var2.lootedCount > 0 ? "loot.finished" : "loot.empty");
            }

            int var3 = 0;

            for (PartyBuildingLootController.Source var5 : var2.sources) {
               if (var5.skipped && var5.hasLoot && !var5.capacitySkipped && !eligibleItems(var5, var2.filterId).isEmpty()) {
                  var3++;
               }
            }

            boolean var7 = "building sweep complete".equals(var1) && var3 == 0;
            String var8 = (var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCId() : "original-player") + ":" + var2.startedAtMs;
            NPCDirectOrderController.partyActivityFinished(var0, "LOOT", var7, var2.lootedCount, var2.report(var1, var3), var2.speech(var1, var3, var8));
            String var6 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCId() : "original-player";
            DebugLog.log("[NPCFW] Building loot finished for " + var6 + ": " + var1 + ", items=" + var2.lootedCount);
         }
      }
   }

   private static void emit(IsoPlayer var0, IsoPlayer var1, String var2) {
      if (var0 instanceof IsoNPC) {
         GibberishBridge.emit((IsoNPC)var0, var2, var1, null, 0, "");
      }
   }

   private static boolean isSupportedLooter(IsoPlayer var0) {
      return var0 instanceof IsoNPC
         || var0 != null && NPCPossession.isPossessing() && NPCPossession.getOriginalPlayer() == var0 && NPCPossession.getOriginalPlayerAI() != null;
   }

   private static boolean isLiving(IsoPlayer var0) {
      try {
         return var0 != null && var0.isAlive() && !var0.isDead();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static String sourceLabel(PartyBuildingLootController.Source var0) {
      if (var0 == null) {
         return "unknown source";
      } else {
         String var1 = roomName(var0.room());
         if (var1.isEmpty()) {
            var1 = "building";
         }

         if (var0.container == null) {
            return var1 + " floor";
         } else {
            String var2;
            try {
               var2 = var0.container.getType();
            } catch (Throwable var4) {
               var2 = "container";
            }

            return var1 + " " + (var2 != null && !var2.isEmpty() ? var2 : "container");
         }
      }
   }

   private static <T> Set<T> identitySet() {
      return Collections.newSetFromMap(new IdentityHashMap<>());
   }

   private static void addSquares(Set<IsoGridSquare> var0, Iterable<IsoGridSquare> var1) {
      if (var1 != null) {
         for (IsoGridSquare var3 : var1) {
            if (var3 != null) {
               var0.add(var3);
            }
         }
      }
   }

   private static String pickLine(String var0, String var1) {
      String[] var2 = new String[5];

      for (int var3 = 0; var3 < 5; var3++) {
         var2[var3] = Translator.getText(var0 + (var3 + 1));
      }

      int var4 = Math.floorMod(var1 == null ? 0 : var1.hashCode(), var2.length);
      return var2[var4];
   }

   private static String topFinds(Map<String, Integer> var0) {
      ArrayList<Entry<String, Integer>> var1 = new ArrayList(var0.entrySet());
      var1.sort(Comparator.<Entry<String, Integer>>comparingInt(Entry::getValue).reversed());
      ArrayList var2 = new ArrayList();

      for (Entry var4 : var1) {
         if (var2.size() >= 2) {
            break;
         }

         String var5 = (String)var4.getKey();
         if (var5 != null && !var5.trim().isEmpty()) {
            var2.add(var5.trim().toLowerCase(Locale.ROOT));
         }
      }

      if (var2.isEmpty()) {
         return "";
      } else {
         return var2.size() == 1 ? (String)var2.get(0) : Translator.getText("IGUI_NPCFW_OrderSpeech_Complete_LOOT_FindPair", var2.get(0), var2.get(1));
      }
   }

   private static String describeFinds(Map<String, Integer> var0) {
      if (var0.isEmpty()) {
         return "";
      } else {
         ArrayList var1 = new ArrayList();
         int var2 = 0;

         for (Entry var4 : var0.entrySet()) {
            if (var1.size() >= 4) {
               var2++;
            } else {
               var1.add(var4.getValue() + " " + (String)var4.getKey());
            }
         }

         String var5 = var1.size() == 1
            ? (String)var1.get(0)
            : String.join(", ", var1.subList(0, var1.size() - 1)) + " and " + (String)var1.get(var1.size() - 1);
         if (var2 > 0) {
            var5 = var5 + " and " + var2 + " more";
         }

         return var5;
      }
   }

   private static enum Phase {
      MOVE,
      ROOM_LOOK,
      STARTLE,
      SEARCH,
      TAKE;
   }

   private static final class Source {
      final ItemContainer container;
      final IsoWorldInventoryObject worldObject;
      final int x;
      final int y;
      final int z;
      boolean skipped;
      int moveAttempts;
      int blockedAttempts;
      long retryAfterMs;
      boolean searched;
      IsoRoom cachedRoom;
      boolean cachedRoomResolved;
      boolean previouslyLooted;
      boolean hasLoot;
      boolean capacitySkipped;
      boolean exhausted;

      IsoRoom room() {
         if (!this.cachedRoomResolved) {
            IsoGridSquare var1 = this.square();
            this.cachedRoom = var1 != null ? var1.getRoom() : null;
            this.cachedRoomResolved = true;
         }

         return this.cachedRoom;
      }

      Source(ItemContainer var1) {
         this.container = var1;
         this.worldObject = null;
         IsoGridSquare var2 = this.square();
         this.x = var2 != null ? var2.getX() : 0;
         this.y = var2 != null ? var2.getY() : 0;
         this.z = var2 != null ? var2.getZ() : 0;
      }

      Source(IsoWorldInventoryObject var1) {
         this.container = null;
         this.worldObject = var1;
         IsoGridSquare var2 = this.square();
         this.x = var2 != null ? var2.getX() : 0;
         this.y = var2 != null ? var2.getY() : 0;
         this.z = var2 != null ? var2.getZ() : 0;
      }

      Object key() {
         return this.container != null ? this.container : this.worldObject;
      }

      IsoGridSquare square() {
         return this.container != null ? NPCContainerAccess.containerSquare(this.container) : (this.worldObject != null ? this.worldObject.getSquare() : null);
      }

      boolean isValid(IsoBuilding var1) {
         IsoGridSquare var2 = this.square();
         if (var2 == null || var2.getBuilding() != var1) {
            return false;
         } else {
            return this.container != null
               ? this.container.getCharacter() == null && this.container.getVehicle() == null && !this.container.isCorpse()
               : this.worldObject != null && this.worldObject.getItem() != null && this.worldObject.getItem().getWorldItem() == this.worldObject;
         }
      }
   }

   public static final class SpecificItem {
      public final InventoryItem item;
      public final int itemId;
      public final String fullType;
      public final int count;
      public final ItemContainer sourceContainer;
      public final IsoWorldInventoryObject sourceWorldObject;
      public final int sourceX;
      public final int sourceY;
      public final int sourceZ;
      public final String sourceLabel;

      private SpecificItem(InventoryItem var1, PartyBuildingLootController.Source var2) {
         this.item = var1;
         this.itemId = var1.getID();
         this.fullType = var1.getFullType();
         this.count = Math.max(1, var1.getCount());
         this.sourceContainer = var2 != null ? var2.container : null;
         this.sourceWorldObject = var2 != null ? var2.worldObject : null;
         this.sourceX = var2 != null ? var2.x : 0;
         this.sourceY = var2 != null ? var2.y : 0;
         this.sourceZ = var2 != null ? var2.z : 0;
         this.sourceLabel = PartyBuildingLootController.sourceLabel(var2);
      }
   }

   public static final class SpecificResult {
      public final List<PartyBuildingLootController.SpecificItem> items;
      public final String itemQuery;
      public final int requestedQuantity;
      public final boolean all;
      public final int foundCount;
      public final boolean finished;
      public final boolean complete;
      public final boolean partial;
      public final String reason;

      private SpecificResult(PartyBuildingLootController.State var1, boolean var2, boolean var3, String var4) {
         this.items = Collections.unmodifiableList(new ArrayList<>(var1.acquired));
         this.itemQuery = var1.itemQuery;
         this.requestedQuantity = var1.quantity;
         this.all = var1.all;
         this.foundCount = var1.lootedCount;
         this.finished = var2;
         this.complete = var3;
         this.partial = var2 && !var3;
         this.reason = var4;
      }
   }

   private static final class State {
      final IsoPlayer issuer;
      final IsoBuilding building;
      final String filterId;
      final ArrayList<PartyBuildingLootController.Source> sources;
      final NPCTaskRunner runner;
      final String itemQuery;
      final int quantity;
      final boolean all;
      final Set<InventoryItem> priorInventory;
      final Set<InventoryItem> acquiredIdentities;
      final List<PartyBuildingLootController.SpecificItem> acquired;
      PartyBuildingLootController.SpecificResult specificSnapshot;
      boolean searchFailed;
      final ArrayList<InventoryItem> batch = new ArrayList<>();
      PartyBuildingLootController.Source current;
      NPCTask task;
      PartyBuildingLootController.Phase phase;
      IsoRoom sweepingRoom;
      boolean roomEntered;
      boolean roomFindAnnounced;
      final Set<IsoRoom> announcedRooms = PartyBuildingLootController.identitySet();
      final Map<IsoRoom, Integer> decoysByRoom = new IdentityHashMap<>();
      boolean pausedForThreat;
      boolean foundDialogueEmitted;
      float elapsedSeconds;
      int lootedCount;
      int capacitySkipped;
      final Map<String, Integer> manifest = new LinkedHashMap<>();
      final long startedAtMs = System.currentTimeMillis();
      long phaseStartedAtMs = System.currentTimeMillis();
      long lastStartleMs;
      long lastStartleRevision = Long.MIN_VALUE;
      final int timingSalt;

      State(IsoPlayer var1, IsoBuilding var2, String var3, ArrayList<PartyBuildingLootController.Source> var4, NPCTaskRunner var5) {
         this(var1, var2, var3, var4, var5, "", 0, false);
      }

      State(
         IsoPlayer var1,
         IsoBuilding var2,
         String var3,
         ArrayList<PartyBuildingLootController.Source> var4,
         NPCTaskRunner var5,
         String var6,
         int var7,
         boolean var8
      ) {
         this.issuer = var1;
         this.building = var2;
         this.filterId = PartyBuildingLootController.normalize(var3);
         this.sources = var4;
         this.runner = var5;
         this.itemQuery = var6;
         this.quantity = Math.max(0, var7);
         this.all = var8;
         this.priorInventory = this.isSpecific() ? PartyBuildingLootController.identitySet() : Collections.emptySet();
         this.acquiredIdentities = this.isSpecific() ? PartyBuildingLootController.identitySet() : Collections.emptySet();
         this.acquired = (this.isSpecific() ? new ArrayList<>() : Collections.emptyList());
         this.timingSalt = Math.abs(System.identityHashCode(this) % 97);
      }

      boolean isSpecific() {
         return !this.itemQuery.isEmpty();
      }

      boolean quotaReached() {
         return this.isSpecific() && !this.all && this.lootedCount >= this.quantity;
      }

      Map<String, Integer> groupedFinds() {
         LinkedHashMap<String, Integer> var1 = new LinkedHashMap();

         for (Entry var3 : this.manifest.entrySet()) {
            String var4 = (String)var3.getKey();
            int var5 = var4.indexOf(" @ ");
            if (var5 > 0) {
               var4 = var4.substring(0, var5);
            }

            var4 = var4.trim();
            if (!var4.isEmpty()) {
               var1.merge(var4, (Integer)var3.getValue(), Integer::sum);
            }
         }

         return var1;
      }

      String report(String var1, int var2) {
         Map var3 = this.groupedFinds();
         StringBuilder var4 = new StringBuilder();
         if (this.lootedCount <= 0) {
            var4.append("Swept the place, nothing worth taking.");
         } else {
            var4.append("Swept the place, grabbed ").append(this.lootedCount).append(this.lootedCount == 1 ? " item" : " items");
            String var5 = PartyBuildingLootController.describeFinds(var3);
            if (!var5.isEmpty()) {
               var4.append(": ").append(var5);
            }

            var4.append('.');
         }

         if (this.capacitySkipped > 0) {
            var4.append(" Ran out of room.");
         } else if (var2 > 0) {
            var4.append(" Left ").append(var2).append(var2 == 1 ? " spot" : " spots").append(" I couldn't reach.");
         }

         if ("loot order timed out".equals(var1)) {
            var4.append(" Ran out of time.");
         }

         return var4.substring(0, Math.min(900, var4.length()));
      }

      String speech(String var1, int var2, String var3) {
         String var4 = this.lootedCount <= 0
            ? "Empty"
            : (
               this.capacitySkipped > 0
                  ? "Full"
                  : ("loot order timed out".equals(var1) ? "Timeout" : (var2 > 0 ? "Partial" : (this.lootedCount <= 4 ? "Small" : "Good")))
            );
         String var5 = PartyBuildingLootController.pickLine("IGUI_NPCFW_OrderSpeech_Complete_LOOT_" + var4 + "_", var3);
         if (this.lootedCount <= 0) {
            return var5;
         } else {
            String var6 = PartyBuildingLootController.topFinds(this.groupedFinds());
            return var6.isEmpty() ? var5 : var5 + " " + Translator.getText("IGUI_NPCFW_OrderSpeech_Complete_LOOT_Finds", var6);
         }
      }
   }
}
