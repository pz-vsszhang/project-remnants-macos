package npcfw.safehouse.guard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;
import npcfw.ai.combat.WeaponRecovery;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.inventory.NPCContainerAccess;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import se.krka.kahlua.vm.KahluaTable;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;

public final class SafehouseGuardJob {
   private static final String BB_PLAN = "safehouse.guard.firearmPlan";
   private static final String BB_RETRY_AT = "safehouse.guard.firearmRetryAt";
   private static final String BB_RETRY_TYPE = "safehouse.guard.firearmRetryType";
   private static final String BB_MAGAZINE_PLAN = "safehouse.guard.magazinePlan";
   private static final String BB_MAGAZINE_RETRY_AT = "safehouse.guard.magazineRetryAt";
   private static final String BB_MAGAZINE_RETRY_TYPE = "safehouse.guard.magazineRetryType";
   private static final String BB_DUTY_STATE = "safehouse.guard.dutyState";
   private static final String BB_DUTY_RETRY_AT = "safehouse.guard.dutyRetryAt";
   private static final String TASK_SOURCE = "SafehouseGuardFirearm";
   private static final String DUTY_TASK_SOURCE = "SafehouseGuardDuty";
   private static final String ISSUED_OWNER_MARKER = "npcfwGuardIssuedOwner";
   private static final float ARRIVAL_DIST_SQ = 0.42249995F;
   private static final int MAX_MOVE_ATTEMPTS = 3;
   private static final int MAX_TRANSFER_ATTEMPTS = 2;
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long UNAVAILABLE_RETRY_MS = 1000L;
   private static final long FAILED_RETRY_MS = 5000L;
   private static final long HOUSEKEEPING_INTERVAL_MS = 5000L;
   private static final long DUTY_RETRY_MS = 1500L;
   private static final long POST_REPOSITION_MIN_MS = 12000L;
   private static final long POST_REPOSITION_VARIANCE_MS = 7000L;
   private static final int MAX_INVENTORY_DEPTH = 4;
   private static final int MAX_DUTY_MOVE_ATTEMPTS = 3;
   private static final int PATROL_PAUSE_MIN_LEGS = 2;
   private static final int PATROL_PAUSE_LEG_VARIANCE = 3;
   private static final HashMap<String, SafehouseGuardJob.Reservation> RESERVATIONS = new HashMap<>();
   private static long lastHousekeepingMs;

   private SafehouseGuardJob() {
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      lastHousekeepingMs = 0L;
      GuardAmmunitionLogistics.reset();
      GuardArmoryScanner.invalidateAll();
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      SafehouseGuardJob.DutyState var1 = dutyState(var0);
      return var0 != null
         && (
            plan(var0) != null || magazinePlan(var0) != null || GuardAmmunitionLogistics.hasActiveRuntimeWork(var0) || var1 != null && var1.pendingTask != null
         );
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         long var3 = System.currentTimeMillis();
         housekeep(var3);
         SafehouseGuardJob.GuardPlan var5 = plan(var0);
         SafehouseGuardJob.MagazinePlan var6 = magazinePlan(var0);
         SafehouseGuardJob.DutyState var7 = dutyState(var0);
         boolean var8 = NPCManager.isBaseResident(var0.getNPCData()) && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.GUARD;
         GuardJobConfig var9 = var0.getNPCData().getGuardJobConfig();
         String var10 = safe(var9.getSelectedFirearmType());
         if (var0.isDead()) {
            cancelRuntime(var0);
            return false;
         } else {
            if (var5 != null && (!var8 || !sameType(var5.firearmType, var10))) {
               finishInterruptedPlan(var0, var5, sameType(var5.firearmType, var10));
               var5 = null;
            }

            if (var6 != null && (!var8 || !sameType(var6.firearmType, var10))) {
               finishInterruptedMagazinePlan(var0, var6);
               var6 = null;
            }

            if (var7 != null && (!var8 || !var7.matches(var9))) {
               cancelDuty(var0, var7);
               var7 = null;
            }

            if (!var8 || var10.isEmpty()) {
               GuardAmmunitionLogistics.cancel(var0);
            }

            HandWeapon var11 = reconcileIssuedFirearm(var0, var9);
            if (var5 != null && isCarried(var0, var5.firearm)) {
               issue(var0, var5.firearm);
               completePlan(var0, var5);
               var11 = var5.firearm;
               var5 = null;
            }

            if (var6 != null && isCarried(var0, var6.magazine)) {
               completeMagazinePlan(var0, var6);
               var6 = null;
            }

            if (var2 || var0.getVehicle() != null || var0.isAsleep()) {
               GuardRifleAnimationController.clear(var0);
               if (var5 != null) {
                  renew(var0, var5, var3);
                  pause(var0, var5);
                  setTask(var0, var2 ? "GUARD_ARMING_PAUSED_THREAT" : "GUARD_ARMING_PAUSED");
               }

               if (var6 != null) {
                  renew(var0, var6, var3);
                  pause(var0, var6);
                  setTask(var0, var2 ? "GUARD_MAGAZINES_PAUSED_THREAT" : "GUARD_MAGAZINES_PAUSED");
               }

               if (GuardAmmunitionLogistics.hasActiveRuntimeWork(var0)) {
                  GuardAmmunitionLogistics.pause(var0, var2 ? "GUARD_AMMO_PAUSED_THREAT" : "GUARD_AMMO_PAUSED");
               }

               if (var7 != null) {
                  renew(var0, var7, var3);
                  pause(var0, var7);
                  boolean var19 = var9.getFocus() == GuardJobConfig.Focus.PATROL;
                  setTask(
                     var0, var2 ? (var19 ? "GUARD_PATROL_PAUSED_THREAT" : "GUARD_POST_PAUSED_THREAT") : (var19 ? "GUARD_PATROL_PAUSED" : "GUARD_POST_PAUSED")
                  );
               }

               return false;
            } else if (var5 != null) {
               GuardRifleAnimationController.clear(var0);
               renew(var0, var5, var3);
               return tickPlan(var0, var5);
            } else if (var6 != null) {
               GuardRifleAnimationController.clear(var0);
               renew(var0, var6, var3);
               return tickMagazinePlan(var0, var6);
            } else if (!var8) {
               GuardRifleAnimationController.clear(var0);
               return false;
            } else if (var10.isEmpty()) {
               clearMagazineRetry(var0);
               setTask(var0, "GUARD_FIREARM_NOT_SELECTED");
               return false;
            } else {
               if (var11 != null && sameType(var11.getFullType(), var10)) {
                  clearRetry(var0);
                  equipIssuedFirearm(var0, var11);
               } else {
                  HandWeapon var12 = findCarriedFirearm(var0, var10);
                  if (var12 != null) {
                     issue(var0, var12);
                     clearRetry(var0);
                     equipIssuedFirearm(var0, var12);
                     var11 = var12;
                  }
               }

               FactionBase var18 = SafehouseManager.getInstance().getBaseForNPC(var0);
               if (var11 == null) {
                  clearMagazineRetry(var0);
                  if (retryPending(var0, var10, var3)) {
                     return false;
                  } else {
                     SafehouseGuardJob.SourceSearch var20 = findStoredFirearm(var0, var18, var10, var3);
                     if (var20.source == null) {
                        setTask(var0, var20.task);
                        setRetry(var0, var10, var3 + 1000L);
                        return false;
                     } else {
                        SafehouseGuardJob.GuardPlan var21 = new SafehouseGuardJob.GuardPlan(
                           var20.source.firearm, var10, var20.source.storage, var20.source.reservationKey
                        );
                        if (!reserve(var0, var21, var3)) {
                           setTask(var0, "GUARD_FIREARM_RESERVED");
                           setRetry(var0, var10, var3 + 1000L);
                           return false;
                        } else {
                           var0.getBlackboard().set("safehouse.guard.firearmPlan", var21);
                           if (var7 != null) {
                              pause(var0, var7);
                           }

                           var0.getTaskRunner().reset(var0);
                           var21.phase = SafehouseGuardJob.Phase.MOVE_STORAGE;
                           setTask(var0, "GUARD_FETCHING_FIREARM");
                           DebugLog.log("[NPCFW] Guard firearm issuance started for " + ownerKey(var0) + " type=" + var10);
                           return true;
                        }
                     }
                  }
               } else {
                  String var13 = safe(var11.getMagazineType());
                  if (var11.usesExternalMagazine() && !var13.isEmpty()) {
                     int var14 = Math.max(1, Math.min(20, var9.getRequestedMagazineCount()));
                     int var15 = countCarriedMagazines(var0, var13);
                     if (requiredLooseMagazines(var14, var11.isContainsClip(), var15) <= 0) {
                        clearMagazineRetry(var0);
                        if (GuardAmmunitionLogistics.shouldTick(var0, var11, var9, var3)) {
                           if (var7 != null) {
                              pause(var0, var7);
                           }

                           GuardRifleAnimationController.clear(var0);
                           return GuardAmmunitionLogistics.tick(var0, var11, var18, var9, var3);
                        } else {
                           setTask(var0, "GUARD_ARMED");
                           return false;
                        }
                     } else {
                        if (GuardAmmunitionLogistics.hasActiveRuntimeWork(var0)) {
                           GuardAmmunitionLogistics.cancel(var0);
                        }

                        if (magazineRetryPending(var0, var10, var13, var3)) {
                           return false;
                        } else {
                           SafehouseGuardJob.MagazineSourceSearch var16 = findStoredMagazine(var0, var18, var13, var3);
                           if (var16.source == null) {
                              setTask(var0, var16.task);
                              setMagazineRetry(var0, var10, var13, var3 + 1000L);
                              return false;
                           } else {
                              SafehouseGuardJob.MagazinePlan var17 = new SafehouseGuardJob.MagazinePlan(
                                 var16.source.magazine, var10, var13, var16.source.storage, var16.source.reservationKey
                              );
                              if (!reserve(var0, var17, var3)) {
                                 setTask(var0, "GUARD_MAGAZINE_RESERVED");
                                 setMagazineRetry(var0, var10, var13, var3 + 1000L);
                                 return false;
                              } else {
                                 var0.getBlackboard().set("safehouse.guard.magazinePlan", var17);
                                 if (var7 != null) {
                                    pause(var0, var7);
                                 }

                                 var0.getTaskRunner().reset(var0);
                                 var17.phase = SafehouseGuardJob.MagazinePhase.MOVE_STORAGE;
                                 setTask(var0, "GUARD_FETCHING_MAGAZINE");
                                 return true;
                              }
                           }
                        }
                     }
                  } else {
                     clearMagazineRetry(var0);
                     if (GuardAmmunitionLogistics.shouldTick(var0, var11, var9, var3)) {
                        if (var7 != null) {
                           pause(var0, var7);
                        }

                        GuardRifleAnimationController.clear(var0);
                        return GuardAmmunitionLogistics.tick(var0, var11, var18, var9, var3);
                     } else {
                        setTask(var0, "GUARD_ARMED");
                        return false;
                     }
                  }
               }
            }
         }
      } else {
         return false;
      }
   }

   public static boolean tickDuty(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null
         && var0.getNPCData() != null
         && !var0.isDead()
         && !var2
         && var0.getVehicle() == null
         && !var0.isAsleep()
         && plan(var0) == null
         && magazinePlan(var0) == null
         && !GuardAmmunitionLogistics.hasActiveRuntimeWork(var0)) {
         boolean var3 = NPCManager.isBaseResident(var0.getNPCData()) && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.GUARD;
         if (!var3) {
            clearDuty(var0);
            return false;
         } else {
            return tickDuty(var0, var0.getNPCData().getGuardJobConfig(), System.currentTimeMillis());
         }
      } else {
         GuardRifleAnimationController.clear(var0);
         return false;
      }
   }

   public static int requiredLooseMagazines(int var0, boolean var1, int var2) {
      int var3 = Math.max(1, var0);
      int var4 = Math.max(0, var2) + (var1 ? 1 : 0);
      return Math.max(0, var3 - var4);
   }

   private static boolean tickDuty(IsoNPC var0, GuardJobConfig var1, long var2) {
      return var1.getFocus() == GuardJobConfig.Focus.PATROL ? tickPatrolDuty(var0, var1, var2) : tickGuardPostDuty(var0, var1, var2);
   }

   private static boolean tickGuardPostDuty(IsoNPC var0, GuardJobConfig var1, long var2) {
      if (!var1.hasGuardPost()) {
         clearDuty(var0);
         setTask(var0, "GUARD_POST_NOT_ASSIGNED");
         return false;
      } else {
         SafehouseGuardJob.DutyState var4 = dutyState(var0);
         if (var4 != null && !var4.matches(var1)) {
            cancelDuty(var0, var4);
            var4 = null;
         }

         if (var4 != null && !reserve(var0, var4, var2)) {
            cancelDuty(var0, var4);
            var4 = null;
         }

         if (var4 == null) {
            if (var0.getBlackboard().getLong("safehouse.guard.dutyRetryAt", 0L) > var2) {
               setTask(var0, "GUARD_POST_WAITING");
               return false;
            }

            SafehouseGuardJob.PostTargetSearch var5 = findGuardPostTarget(var0, var1, var2);
            if (var5.point == null) {
               var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
               setTask(var0, var5.task);
               return false;
            }

            var4 = new SafehouseGuardJob.DutyState(var1, var5.point, var5.reservationKey, ownerKey(var0).hashCode());
            if (!reserve(var0, var4, var2)) {
               var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
               setTask(var0, "GUARD_POST_OCCUPIED");
               return false;
            }

            var0.getBlackboard().remove("safehouse.guard.dutyRetryAt");
            var0.getBlackboard().set("safehouse.guard.dutyState", var4);
            scheduleNextReposition(var0, var4, var2);
         }

         renew(var0, var4, var2);
         if (NPCMoveTargets.isAtPoint(var0, var4.target, 0.42249995F)) {
            finishDutyArrival(var0, var4);
            if (var4.nextRepositionAt <= 0L) {
               scheduleNextReposition(var0, var4, var2);
            }

            boolean var7 = GuardRifleAnimationController.canReposition(var0) || !GuardRifleAnimationController.hasEquippedRifle(var0);
            if (var2 >= var4.nextRepositionAt && var7 && beginPostReposition(var0, var1, var4, var2)) {
               return true;
            } else {
               GuardRifleAnimationController.tickAtPost(var0, var2);
               setTask(var0, "GUARDING_POST");
               return true;
            }
         } else {
            GuardRifleAnimationController.clear(var0);
            if (var4.pendingTask != null) {
               if (var4.pendingTask.isActive()) {
                  setTask(var0, "GUARD_MOVING_TO_POST");
                  return true;
               }

               var4.pendingTask = null;
            }

            if (var4.moveAttempts < 3 && guardPostTargetLoaded(var0, var4.target)) {
               NPCTask var6 = NPCMoveTargets.moveToInteractionPoint(var4.target, "SafehouseGuardDuty");
               NPCMoveTargets.markWalkOnly(var6);
               var0.getTaskRunner().addTask(var0, var6);
               var4.pendingTask = var6;
               var4.moveAttempts++;
               setTask(var0, "GUARD_MOVING_TO_POST");
               return true;
            } else {
               cancelDuty(var0, var4);
               var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
               setTask(var0, "GUARD_POST_UNREACHABLE");
               return false;
            }
         }
      }
   }

   private static boolean tickPatrolDuty(IsoNPC var0, GuardJobConfig var1, long var2) {
      List var4 = var1.getPatrolRoute();
      if (var4.size() < 2) {
         clearDuty(var0);
         setTask(var0, var4.isEmpty() ? "GUARD_PATROL_NOT_ASSIGNED" : "GUARD_PATROL_ROUTE_TOO_SHORT");
         return false;
      } else {
         SafehouseGuardJob.DutyState var5 = dutyState(var0);
         if (var5 != null && !var5.matches(var1)) {
            cancelDuty(var0, var5);
            var5 = null;
         }

         if (var5 != null && !reserve(var0, var5, var2)) {
            cancelDuty(var0, var5);
            var5 = null;
         }

         if (var5 == null) {
            if (var0.getBlackboard().getLong("safehouse.guard.dutyRetryAt", 0L) > var2) {
               setTask(var0, "GUARD_PATROL_WAITING");
               return false;
            }

            SafehouseGuardJob.PatrolTargetSearch var6 = findPatrolEntryTarget(var0, var1, var2);
            if (var6.point == null) {
               var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
               setTask(var0, var6.task);
               return false;
            }

            var5 = SafehouseGuardJob.DutyState.forPatrol(
               var1, var6.routeIndex, initialPatrolDirection(var0, var6.routeIndex, var4.size(), var1.isPatrolRouteClosed()), var6.point, var6.reservationKey
            );
            if (!reserve(var0, var5, var2)) {
               var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
               setTask(var0, "GUARD_PATROL_TILE_OCCUPIED");
               return false;
            }

            var0.getBlackboard().remove("safehouse.guard.dutyRetryAt");
            var0.getBlackboard().set("safehouse.guard.dutyState", var5);
            scheduleNextPatrolPause(var0, var5);
         }

         renew(var0, var5, var2);
         if (NPCMoveTargets.isAtPoint(var0, var5.target, 0.42249995F)) {
            finishDutyArrival(var0, var5);
            if (var5.nextPatrolMoveAt > var2) {
               GuardRifleAnimationController.clear(var0);
               setTask(var0, "GUARD_PATROL_WAITING");
               return true;
            } else if (var5.patrolAdvancePending) {
               return beginNextPatrolLeg(var0, var5, var2);
            } else {
               if (var5.patrolScanActive) {
                  if (!GuardRifleAnimationController.tickPatrolPause(var0, var2, var5.patrolLookRight)) {
                     setTask(var0, "GUARD_PATROL_SCANNING");
                     return true;
                  }

                  var5.patrolScanActive = false;
                  scheduleNextPatrolPause(var0, var5);
               } else {
                  var5.patrolLegsUntilPause--;
                  if (var5.patrolLegsUntilPause <= 0) {
                     var5.patrolScanActive = true;
                     var5.patrolLookRight = !var5.patrolLookRight;
                     if (!GuardRifleAnimationController.tickPatrolPause(var0, var2, var5.patrolLookRight)) {
                        setTask(var0, "GUARD_PATROL_SCANNING");
                        return true;
                     }

                     var5.patrolScanActive = false;
                     scheduleNextPatrolPause(var0, var5);
                  }
               }

               return beginNextPatrolLeg(var0, var5, var2);
            }
         } else {
            GuardRifleAnimationController.clear(var0);
            if (var5.pendingTask != null) {
               if (var5.pendingTask.isActive()) {
                  setTask(var0, "GUARD_PATROLLING");
                  return true;
               }

               var5.pendingTask = null;
            }

            if (var5.moveAttempts < 3 && guardPostTargetLoaded(var0, var5.target)) {
               NPCTask var7 = NPCMoveTargets.moveToInteractionPoint(var5.target, "SafehouseGuardDuty");
               NPCMoveTargets.markWalkOnly(var7);
               var0.getTaskRunner().addTask(var0, var7);
               var5.pendingTask = var7;
               var5.moveAttempts++;
               setTask(var0, "GUARD_PATROLLING");
               return true;
            } else {
               cancelDuty(var0, var5);
               var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
               setTask(var0, "GUARD_PATROL_UNREACHABLE");
               return false;
            }
         }
      }
   }

   private static void finishDutyArrival(IsoNPC var0, SafehouseGuardJob.DutyState var1) {
      finishPendingMove(var0, var1.pendingTask);
      var1.pendingTask = null;
      var1.moveAttempts = 0;
   }

   private static void finishPendingMove(IsoNPC var0, NPCTask var1) {
      if (var1 != null && var0.getTaskRunner() != null) {
         var0.getTaskRunner().reset(var0);
      }

      NPCMovementUtil.stopMovement(var0, true);
   }

   private static boolean beginNextPatrolLeg(IsoNPC var0, SafehouseGuardJob.DutyState var1, long var2) {
      GuardPatrolNavigator.Step var4 = GuardPatrolNavigator.next(var1.patrolIndex, var1.patrolDirection, var1.patrolRoute.size(), var1.patrolClosed);
      int var5 = var4.getIndex();
      GuardJobConfig.RouteTile var6 = var1.patrolRoute.get(var5);
      NPCMoveTargets.Point var7 = resolvePatrolPoint(var0, var6);
      if (var7 == null) {
         cancelDuty(var0, var1);
         var0.getBlackboard().set("safehouse.guard.dutyRetryAt", var2 + 1500L);
         setTask(var0, "GUARD_PATROL_UNREACHABLE");
         return false;
      } else {
         String var8 = dutyKey(var7);
         if (!reserve(var0, var8, var2)) {
            var1.patrolAdvancePending = true;
            var1.nextPatrolMoveAt = var2 + 1500L;
            setTask(var0, "GUARD_PATROL_TILE_OCCUPIED");
            return true;
         } else {
            String var9 = var1.reservationKey;
            var1.patrolIndex = var5;
            var1.patrolDirection = var4.getDirection();
            var1.target = var7;
            var1.reservationKey = var8;
            var1.patrolAdvancePending = false;
            var1.nextPatrolMoveAt = 0L;
            var1.moveAttempts = 0;
            release(var0, var9);
            GuardRifleAnimationController.clear(var0);
            NPCTask var10 = NPCMoveTargets.moveToInteractionPoint(var7, "SafehouseGuardDuty");
            NPCMoveTargets.markWalkOnly(var10);
            var0.getTaskRunner().addTask(var0, var10);
            var1.pendingTask = var10;
            var1.moveAttempts = 1;
            setTask(var0, "GUARD_PATROLLING");
            return true;
         }
      }
   }

   private static SafehouseGuardJob.PatrolTargetSearch findPatrolEntryTarget(IsoNPC var0, GuardJobConfig var1, long var2) {
      List var4 = var1.getPatrolRoute();
      IsoCell var5 = currentCell(var0);
      if (!var4.isEmpty() && var5 != null) {
         boolean var6 = false;
         boolean var7 = false;
         NPCMoveTargets.Point var8 = null;
         String var9 = "";
         int var10 = -1;
         float var11 = Float.MAX_VALUE;

         for (int var12 = 0; var12 < var4.size(); var12++) {
            GuardJobConfig.RouteTile var13 = (GuardJobConfig.RouteTile)var4.get(var12);
            IsoGridSquare var14 = var5.getGridSquare(var13.getX(), var13.getY(), var13.getZ());
            if (var14 != null) {
               var6 = true;
               NPCMoveTargets.Point var15 = resolvePatrolPoint(var0, var13);
               if (var15 != null) {
                  String var16 = dutyKey(var15);
                  if (isReservedByOther(var0, var16, var2)) {
                     var7 = true;
                  } else {
                     float var17 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var15.x, var15.y);
                     if (var17 < var11) {
                        var11 = var17;
                        var8 = var15;
                        var9 = var16;
                        var10 = var12;
                     }
                  }
               }
            }
         }

         if (var8 != null) {
            return SafehouseGuardJob.PatrolTargetSearch.found(var8, var9, var10);
         } else if (!var6) {
            return SafehouseGuardJob.PatrolTargetSearch.blocked("GUARD_PATROL_NOT_LOADED");
         } else {
            return var7
               ? SafehouseGuardJob.PatrolTargetSearch.blocked("GUARD_PATROL_TILE_OCCUPIED")
               : SafehouseGuardJob.PatrolTargetSearch.blocked("GUARD_PATROL_UNREACHABLE");
         }
      } else {
         return SafehouseGuardJob.PatrolTargetSearch.blocked("GUARD_PATROL_NOT_LOADED");
      }
   }

   private static NPCMoveTargets.Point resolvePatrolPoint(IsoNPC var0, GuardJobConfig.RouteTile var1) {
      if (var1 == null) {
         return null;
      } else {
         NPCMoveTargets.Point var2 = NPCMoveTargets.resolveInteractionPoint(var0, var1.getX(), var1.getY(), var1.getZ(), true);
         return var2 != null && (int)Math.floor(var2.x) == var1.getX() && (int)Math.floor(var2.y) == var1.getY() && var2.z == var1.getZ() ? var2 : null;
      }
   }

   private static int initialPatrolDirection(IsoNPC var0, int var1, int var2, boolean var3) {
      if (var3 || var1 <= 0) {
         return 1;
      } else if (var1 >= var2 - 1) {
         return -1;
      } else {
         return (ownerKey(var0).hashCode() & 1) == 0 ? 1 : -1;
      }
   }

   private static void scheduleNextPatrolPause(IsoNPC var0, SafehouseGuardJob.DutyState var1) {
      var1.patrolPauseOrdinal++;
      long var2 = ownerKey(var0).hashCode() * 1664525L + var1.patrolPauseOrdinal * 1013904223L;
      var1.patrolLegsUntilPause = 2 + (int)Math.floorMod(var2, 4L);
   }

   private static boolean beginPostReposition(IsoNPC var0, GuardJobConfig var1, SafehouseGuardJob.DutyState var2, long var3) {
      SafehouseGuardJob.PostTargetSearch var5 = findGuardPostTarget(var0, var1, var3, var2.target);
      if (var5.point == null) {
         scheduleNextReposition(var0, var2, var3);
         return false;
      } else if (!reserve(var0, var5.reservationKey, var3)) {
         var2.nextRepositionAt = var3 + 1500L;
         return false;
      } else {
         String var6 = var2.reservationKey;
         var2.target = var5.point;
         var2.reservationKey = var5.reservationKey;
         var2.moveAttempts = 0;
         var2.repositionCount++;
         scheduleNextReposition(var0, var2, var3);
         release(var0, var6);
         GuardRifleAnimationController.clear(var0);
         NPCTask var7 = NPCMoveTargets.moveToInteractionPoint(var2.target, "SafehouseGuardDuty");
         NPCMoveTargets.markWalkOnly(var7);
         var0.getTaskRunner().addTask(var0, var7);
         var2.pendingTask = var7;
         var2.moveAttempts = 1;
         setTask(var0, "GUARD_REPOSITIONING");
         return true;
      }
   }

   private static void scheduleNextReposition(IsoNPC var0, SafehouseGuardJob.DutyState var1, long var2) {
      if (var1 != null) {
         long var4 = ownerKey(var0).hashCode() * 1103515245L + var1.repositionCount * 2654435761L;
         long var6 = Math.floorMod(var4, 7001L);
         var1.nextRepositionAt = var2 + 12000L + var6;
      }
   }

   private static SafehouseGuardJob.PostTargetSearch findGuardPostTarget(IsoNPC var0, GuardJobConfig var1, long var2) {
      return findGuardPostTarget(var0, var1, var2, null);
   }

   private static SafehouseGuardJob.PostTargetSearch findGuardPostTarget(IsoNPC var0, GuardJobConfig var1, long var2, NPCMoveTargets.Point var4) {
      GuardJobConfig.GuardPost var5 = var1.getGuardPost();
      IsoCell var6 = currentCell(var0);
      if (var5 != null && var6 != null) {
         boolean var7 = false;
         boolean var8 = false;
         NPCMoveTargets.Point var9 = null;
         String var10 = "";
         boolean var11 = var4 != null;
         boolean var12 = false;
         float var13 = var11 ? -1.0F : Float.MAX_VALUE;

         for (int var14 = var5.getMinX(); var14 <= var5.getMaxX(); var14++) {
            for (int var15 = var5.getMinY(); var15 <= var5.getMaxY(); var15++) {
               IsoGridSquare var16 = var6.getGridSquare(var14, var15, var5.getZ());
               if (var16 != null) {
                  var7 = true;
                  NPCMoveTargets.Point var17 = NPCMoveTargets.resolveInteractionPoint(var0, var14, var15, var5.getZ(), true);
                  if (var17 != null && (int)Math.floor(var17.x) == var14 && (int)Math.floor(var17.y) == var15 && !sameDutyTile(var17, var4)) {
                     if (var11) {
                        var12 = true;
                     }

                     String var18 = dutyKey(var17);
                     if (isReservedByOther(var0, var18, var2)) {
                        var8 = true;
                     } else {
                        float var19 = var11
                           ? NPCMoveTargets.distanceSq(var4.x, var4.y, var17.x, var17.y)
                           : NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var17.x, var17.y);
                        if (!var11 && var19 < var13 || var11 && var19 > var13) {
                           var13 = var19;
                           var9 = var17;
                           var10 = var18;
                        }
                     }
                  }
               }
            }
         }

         if (var9 != null) {
            return SafehouseGuardJob.PostTargetSearch.found(var9, var10);
         } else if (!var7) {
            return SafehouseGuardJob.PostTargetSearch.blocked("GUARD_POST_NOT_LOADED");
         } else if (var8) {
            return SafehouseGuardJob.PostTargetSearch.blocked("GUARD_POST_OCCUPIED");
         } else {
            return var11 && !var12
               ? SafehouseGuardJob.PostTargetSearch.blocked("GUARD_POST_NO_ALTERNATE_TILE")
               : SafehouseGuardJob.PostTargetSearch.blocked("GUARD_POST_UNREACHABLE");
         }
      } else {
         return SafehouseGuardJob.PostTargetSearch.blocked("GUARD_POST_NOT_LOADED");
      }
   }

   private static boolean sameDutyTile(NPCMoveTargets.Point var0, NPCMoveTargets.Point var1) {
      return var0 != null
         && var1 != null
         && (int)Math.floor(var0.x) == (int)Math.floor(var1.x)
         && (int)Math.floor(var0.y) == (int)Math.floor(var1.y)
         && var0.z == var1.z;
   }

   private static boolean guardPostTargetLoaded(IsoNPC var0, NPCMoveTargets.Point var1) {
      if (var1 == null) {
         return false;
      } else {
         IsoCell var2 = currentCell(var0);
         IsoGridSquare var3 = var2 != null ? var2.getGridSquare((int)Math.floor(var1.x), (int)Math.floor(var1.y), var1.z) : null;
         return var3 != null && var3.hasFloor();
      }
   }

   private static IsoCell currentCell(IsoNPC var0) {
      IsoCell var1 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      return var1 != null ? var1 : (var0 != null ? var0.getCell() : null);
   }

   public static void pauseForExternalAction(IsoNPC var0, String var1) {
      if (var0 != null) {
         GuardRifleAnimationController.clear(var0);
         SafehouseGuardJob.GuardPlan var2 = plan(var0);
         SafehouseGuardJob.MagazinePlan var3 = magazinePlan(var0);
         SafehouseGuardJob.DutyState var4 = dutyState(var0);
         long var5 = System.currentTimeMillis();
         if (var2 != null) {
            renew(var0, var2, var5);
            pause(var0, var2);
            if (isCarried(var0, var2.firearm)) {
               issue(var0, var2.firearm);
               completePlan(var0, var2);
            } else {
               setTask(var0, var1 != null ? var1 : "GUARD_ARMING_PAUSED");
            }
         }

         if (var3 != null) {
            renew(var0, var3, var5);
            pause(var0, var3);
            if (isCarried(var0, var3.magazine)) {
               completeMagazinePlan(var0, var3);
            } else {
               setTask(var0, var1 != null ? var1 : "GUARD_MAGAZINES_PAUSED");
            }
         }

         if (GuardAmmunitionLogistics.hasActiveRuntimeWork(var0)) {
            GuardAmmunitionLogistics.pause(var0, var1 != null ? var1 : "GUARD_AMMO_PAUSED");
         }

         if (var4 != null) {
            renew(var0, var4, var5);
            pause(var0, var4);
            setTask(var0, var1 != null ? var1 : "GUARD_POST_PAUSED");
         }
      }
   }

   public static void cancelRuntime(IsoNPC var0) {
      if (var0 != null) {
         GuardRifleAnimationController.clear(var0);
         GuardCombatCoordinator.clear(var0);
         SafehouseGuardJob.GuardPlan var1 = plan(var0);
         if (var1 != null) {
            finishInterruptedPlan(var0, var1);
         }

         SafehouseGuardJob.MagazinePlan var2 = magazinePlan(var0);
         if (var2 != null) {
            finishInterruptedMagazinePlan(var0, var2);
         }

         GuardAmmunitionLogistics.cancel(var0);
         SafehouseGuardJob.DutyState var3 = dutyState(var0);
         if (var3 != null) {
            cancelDuty(var0, var3);
         }

         var0.getBlackboard().remove("safehouse.guard.firearmPlan");
         var0.getBlackboard().remove("safehouse.guard.magazinePlan");
         var0.getBlackboard().remove("safehouse.guard.dutyState");
         var0.getBlackboard().remove("safehouse.guard.dutyRetryAt");
      }
   }

   public static HandWeapon findIssuedFirearm(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getInventory() != null) {
         GuardJobConfig var1 = var0.getNPCData().getGuardJobConfig();
         if (!var1.hasIssuedFirearm()) {
            return null;
         } else {
            InventoryItem var2 = var0.getInventory().getItemWithIDRecursiv(var1.getIssuedFirearmItemId());
            if (var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged() && sameType(var2.getFullType(), var1.getIssuedFirearmType())) {
               return (HandWeapon)var2;
            } else {
               for (InventoryItem var4 : inventoryItems(var0)) {
                  if (var4 instanceof HandWeapon
                     && ((HandWeapon)var4).isRanged()
                     && sameType(var4.getFullType(), var1.getIssuedFirearmType())
                     && ownerKey(var0).equals(issuedOwner(var4))) {
                     return (HandWeapon)var4;
                  }
               }

               return null;
            }
         }
      } else {
         return null;
      }
   }

   public static boolean prioritizeIssuedFirearm(IsoNPC var0) {
      HandWeapon var1 = findIssuedFirearm(var0);
      if (var1 != null && var1.getCondition() > 0) {
         equipIssuedFirearm(var0, var1);
         return true;
      } else {
         return false;
      }
   }

   private static boolean tickPlan(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      switch (var1.phase) {
         case MOVE_STORAGE:
            return tickMoveStorage(var0, var1);
         case TAKE_FIREARM:
            return tickTakeFirearm(var0, var1);
         default:
            return fail(var0, var1, "GUARD_FIREARM_ISSUE_FAILED", "unknown phase");
      }
   }

   private static boolean tickMagazinePlan(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      switch (var1.phase) {
         case MOVE_STORAGE:
            return tickMoveMagazineStorage(var0, var1);
         case TAKE_MAGAZINE:
            return tickTakeMagazine(var0, var1);
         default:
            return failMagazine(var0, var1, "GUARD_MAGAZINE_ISSUE_FAILED", "unknown phase");
      }
   }

   private static boolean tickMoveMagazineStorage(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      if (isCarried(var0, var1.magazine)) {
         completeMagazinePlan(var0, var1);
         return false;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 == null || !var2.contains(var1.magazine)) {
            return failMagazine(var0, var1, "GUARD_MAGAZINES_UNAVAILABLE", "selected magazine disappeared before transfer");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            finishPendingMove(var0, var1.pendingTask);
            var1.pendingTask = null;
            var1.pendingFailed = false;
            var1.phase = SafehouseGuardJob.MagazinePhase.TAKE_MAGAZINE;
            var1.moveAttempts = 0;
            return true;
         } else if (!settlePending(var1)) {
            return true;
         } else {
            if (var1.pendingFailed) {
               var1.pendingFailed = false;
               if (var1.moveAttempts >= 3) {
                  return failMagazine(var0, var1, "GUARD_MAGAZINE_STORAGE_BLOCKED", "could not reach Weapons or Ammo storage");
               }
            }

            NPCMoveTargets.Point var3 = SafehouseStorageAccess.reachableStoragePoint(var0, var1.storage);
            if (var3 == null) {
               return failMagazine(var0, var1, "GUARD_MAGAZINE_STORAGE_BLOCKED", "magazine storage has no reachable interaction point");
            } else {
               NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var3, "SafehouseGuardFirearm");
               NPCMoveTargets.markWalkOnly(var4);
               var0.getTaskRunner().addTask(var0, var4);
               var1.pendingTask = var4;
               var1.moveAttempts++;
               setTask(var0, "GUARD_FETCHING_MAGAZINE");
               return true;
            }
         }
      }
   }

   private static boolean tickTakeMagazine(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      if (isCarried(var0, var1.magazine)) {
         completeMagazinePlan(var0, var1);
         return false;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.transferAttempts > 2) {
               return failMagazine(var0, var1, "GUARD_MAGAZINE_TRANSFER_FAILED", "vanilla magazine transfer failed");
            }
         }

         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 == null || !var2.contains(var1.magazine)) {
            return failMagazine(var0, var1, "GUARD_MAGAZINES_UNAVAILABLE", "selected magazine disappeared during transfer");
         } else if (!NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.phase = SafehouseGuardJob.MagazinePhase.MOVE_STORAGE;
            return true;
         } else if (!var0.getInventory().hasRoomFor(var0, var1.magazine)) {
            return failMagazine(var0, var1, "GUARD_CANNOT_CARRY_MAGAZINE", "guard inventory has no room for another magazine");
         } else {
            NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.magazine, var2);
            var0.getTaskRunner().addTask(var0, var3);
            var1.pendingTask = var3;
            setTask(var0, "GUARD_TAKING_MAGAZINE");
            return true;
         }
      }
   }

   private static boolean tickMoveStorage(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      if (isCarried(var0, var1.firearm)) {
         issue(var0, var1.firearm);
         completePlan(var0, var1);
         return false;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 == null || !var2.contains(var1.firearm)) {
            return fail(var0, var1, "GUARD_SELECTED_FIREARM_UNAVAILABLE", "selected firearm disappeared before transfer");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            finishPendingMove(var0, var1.pendingTask);
            var1.pendingTask = null;
            var1.pendingFailed = false;
            var1.phase = SafehouseGuardJob.Phase.TAKE_FIREARM;
            var1.moveAttempts = 0;
            return true;
         } else if (!settlePending(var1)) {
            return true;
         } else {
            if (var1.pendingFailed) {
               var1.pendingFailed = false;
               if (var1.moveAttempts >= 3) {
                  return fail(var0, var1, "GUARD_FIREARM_STORAGE_BLOCKED", "could not reach Weapons storage");
               }
            }

            NPCMoveTargets.Point var3 = SafehouseStorageAccess.reachableStoragePoint(var0, var1.storage);
            if (var3 == null) {
               return fail(var0, var1, "GUARD_FIREARM_STORAGE_BLOCKED", "Weapons storage has no reachable interaction point");
            } else {
               NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var3, "SafehouseGuardFirearm");
               NPCMoveTargets.markWalkOnly(var4);
               var0.getTaskRunner().addTask(var0, var4);
               var1.pendingTask = var4;
               var1.moveAttempts++;
               setTask(var0, "GUARD_FETCHING_FIREARM");
               return true;
            }
         }
      }
   }

   private static boolean tickTakeFirearm(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      if (isCarried(var0, var1.firearm)) {
         issue(var0, var1.firearm);
         completePlan(var0, var1);
         return false;
      } else if (!settlePending(var1)) {
         return true;
      } else {
         if (var1.pendingFailed) {
            var1.pendingFailed = false;
            if (++var1.transferAttempts > 2) {
               return fail(var0, var1, "GUARD_FIREARM_TRANSFER_FAILED", "vanilla firearm transfer failed");
            }
         }

         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 == null || !var2.contains(var1.firearm)) {
            return fail(var0, var1, "GUARD_SELECTED_FIREARM_UNAVAILABLE", "selected firearm disappeared during transfer");
         } else if (!NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.phase = SafehouseGuardJob.Phase.MOVE_STORAGE;
            return true;
         } else if (!var0.getInventory().hasRoomFor(var0, var1.firearm)) {
            return fail(var0, var1, "GUARD_CANNOT_CARRY_FIREARM", "guard inventory has no room for the selected firearm");
         } else {
            NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.firearm, var2);
            var0.getTaskRunner().addTask(var0, var3);
            var1.pendingTask = var3;
            setTask(var0, "GUARD_TAKING_FIREARM");
            return true;
         }
      }
   }

   private static HandWeapon reconcileIssuedFirearm(IsoNPC var0, GuardJobConfig var1) {
      HandWeapon var2 = findIssuedFirearm(var0);
      if (var2 != null) {
         if (var2.getID() != var1.getIssuedFirearmItemId()) {
            NPCManager.getInstance().markGuardIssuedFirearm(ownerKey(var0), var2.getID(), var2.getFullType());
            GuardArmoryScanner.invalidate(ownerKey(var0));
         }

         return var2;
      } else {
         if (var1.hasIssuedFirearm()) {
            NPCManager.getInstance().clearGuardIssuedFirearm(ownerKey(var0));
            GuardArmoryScanner.invalidate(ownerKey(var0));
         }

         return null;
      }
   }

   private static void issue(IsoNPC var0, HandWeapon var1) {
      if (var0 != null && var1 != null && isCarried(var0, var1)) {
         try {
            KahluaTable var2 = var1.getModData();
            if (var2 != null) {
               var2.rawset("npcfwGuardIssuedOwner", ownerKey(var0));
            }
         } catch (Throwable var3) {
         }

         NPCManager.getInstance().markGuardIssuedFirearm(ownerKey(var0), var1.getID(), var1.getFullType());
         GuardArmoryScanner.invalidate(ownerKey(var0));
         equipIssuedFirearm(var0, var1);
      }
   }

   private static void equipIssuedFirearm(IsoNPC var0, HandWeapon var1) {
      if (var0 == null || !WeaponRecovery.ownsSelection(var0.getBlackboard())) {
         if (var0 != null && var1 != null && var0.getPrimaryHandItem() != var1 && !var0.isEquipping(var1)) {
            try {
               var0.equipWithDelay(var1, 25);
            } catch (Throwable var3) {
            }
         }
      }
   }

   private static HandWeapon findCarriedFirearm(IsoNPC var0, String var1) {
      for (InventoryItem var3 : inventoryItems(var0)) {
         if (var3 instanceof HandWeapon && ((HandWeapon)var3).isRanged() && var3.getCondition() > 0 && sameType(var3.getFullType(), var1)) {
            return (HandWeapon)var3;
         }
      }

      return null;
   }

   private static SafehouseGuardJob.SourceSearch findStoredFirearm(IsoNPC var0, FactionBase var1, String var2, long var3) {
      if (var1 == null) {
         return SafehouseGuardJob.SourceSearch.blocked("GUARD_NEEDS_SAFEHOUSE");
      } else {
         boolean var5 = false;
         boolean var6 = false;
         boolean var7 = false;
         boolean var8 = false;
         SafehouseGuardJob.FirearmSource var9 = null;
         float var10 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var12 : var1.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var12, "WEAPONS_FIREARMS")) {
               var5 = true;
               ItemContainer var13 = SafehouseStorageAccess.resolveStorage(var12);
               if (var13 != null && var13.getItems() != null) {
                  var6 = true;
                  NPCMoveTargets.Point var14 = SafehouseStorageAccess.reachableStoragePoint(var0, var12);

                  for (InventoryItem var16 : new ArrayList<>(var13.getItems())) {
                     if (var16 instanceof HandWeapon) {
                        HandWeapon var17 = (HandWeapon)var16;
                        if (var17.isRanged() && var17.getCondition() > 0 && sameType(var17.getFullType(), var2)) {
                           var7 = true;
                           String var18 = firearmKey(var12, var17);
                           if (isReservedByOther(var0, var18, var3)) {
                              var8 = true;
                           } else if (var14 != null && var0.getInventory().hasRoomFor(var0, var17)) {
                              float var19 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var14.x, var14.y)
                                 - (var17.isContainsClip() ? 100000.0F : 0.0F)
                                 - Math.max(0, var17.getCurrentAmmoCount()) * 1000.0F
                                 - Math.max(0, var17.getCondition()) * 0.001F;
                              if (var19 < var10) {
                                 var10 = var19;
                                 var9 = new SafehouseGuardJob.FirearmSource(var17, var12, var18);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         if (var9 != null) {
            return SafehouseGuardJob.SourceSearch.found(var9);
         } else if (!var5) {
            return SafehouseGuardJob.SourceSearch.blocked("GUARD_NEEDS_WEAPONS_STORAGE");
         } else if (!var6) {
            return SafehouseGuardJob.SourceSearch.blocked("GUARD_WEAPONS_STORAGE_NOT_LOADED");
         } else if (var8) {
            return SafehouseGuardJob.SourceSearch.blocked("GUARD_FIREARM_RESERVED");
         } else {
            return var7
               ? SafehouseGuardJob.SourceSearch.blocked("GUARD_FIREARM_STORAGE_BLOCKED")
               : SafehouseGuardJob.SourceSearch.blocked("GUARD_SELECTED_FIREARM_UNAVAILABLE");
         }
      }
   }

   private static SafehouseGuardJob.MagazineSourceSearch findStoredMagazine(IsoNPC var0, FactionBase var1, String var2, long var3) {
      if (var1 == null) {
         return SafehouseGuardJob.MagazineSourceSearch.blocked("GUARD_NEEDS_SAFEHOUSE");
      } else {
         boolean var5 = false;
         boolean var6 = false;
         boolean var7 = false;
         boolean var8 = false;
         SafehouseGuardJob.MagazineSource var9 = null;
         int var10 = -1;
         float var11 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var13 : var1.storageAssignments) {
            boolean var14 = SafehouseStorageAccess.acceptsRole(var13, "WEAPONS_FIREARMS");
            boolean var15 = SafehouseStorageAccess.acceptsRole(var13, "AMMO_MAGAZINES");
            if (var14 || var15) {
               var5 = true;
               ItemContainer var16 = SafehouseStorageAccess.resolveStorage(var13);
               if (var16 != null && var16.getItems() != null) {
                  var6 = true;
                  NPCMoveTargets.Point var17 = SafehouseStorageAccess.reachableStoragePoint(var0, var13);

                  for (InventoryItem var19 : new ArrayList<>(var16.getItems())) {
                     if (var19 != null && sameType(var19.getFullType(), var2)) {
                        var7 = true;
                        String var20 = magazineKey(var13, var19);
                        if (isReservedByOther(var0, var20, var3)) {
                           var8 = true;
                        } else if (var17 != null && var0.getInventory().hasRoomFor(var0, var19)) {
                           int var21 = Math.max(0, var19.getCurrentAmmoCount());
                           float var22 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var17.x, var17.y);
                           if (var21 > var10 || var21 == var10 && var22 < var11) {
                              var10 = var21;
                              var11 = var22;
                              var9 = new SafehouseGuardJob.MagazineSource(var19, var13, var20);
                           }
                        }
                     }
                  }
               }
            }
         }

         if (var9 != null) {
            return SafehouseGuardJob.MagazineSourceSearch.found(var9);
         } else if (!var5) {
            return SafehouseGuardJob.MagazineSourceSearch.blocked("GUARD_NEEDS_AMMO_STORAGE");
         } else if (!var6) {
            return SafehouseGuardJob.MagazineSourceSearch.blocked("GUARD_AMMO_STORAGE_NOT_LOADED");
         } else if (var8) {
            return SafehouseGuardJob.MagazineSourceSearch.blocked("GUARD_MAGAZINE_RESERVED");
         } else {
            return var7
               ? SafehouseGuardJob.MagazineSourceSearch.blocked("GUARD_MAGAZINE_STORAGE_BLOCKED")
               : SafehouseGuardJob.MagazineSourceSearch.blocked("GUARD_MAGAZINES_UNAVAILABLE");
         }
      }
   }

   private static int countCarriedMagazines(IsoNPC var0, String var1) {
      int var2 = 0;

      for (InventoryItem var4 : inventoryItems(var0)) {
         if (!(var4 instanceof HandWeapon) && sameType(var4.getFullType(), var1)) {
            long var5 = (long)var2 + Math.max(1, var4.getCount());
            var2 = var5 >= 2147483647L ? Integer.MAX_VALUE : (int)var5;
         }
      }

      return var2;
   }

   private static ArrayList<InventoryItem> inventoryItems(IsoNPC var0) {
      ArrayList var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);
      return var1;
   }

   private static void collectItems(ItemContainer var0, ArrayList<InventoryItem> var1, int var2) {
      if (var0 != null && var0.getItems() != null && var2 <= 4) {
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

   private static boolean settlePending(SafehouseGuardJob.GuardPlan var0) {
      if (var0.pendingTask == null) {
         return true;
      } else if (var0.pendingTask.isActive()) {
         return false;
      } else {
         var0.pendingFailed = var0.pendingTask.status != NPCTask.Status.COMPLETED;
         var0.pendingTask = null;
         return true;
      }
   }

   private static boolean settlePending(SafehouseGuardJob.MagazinePlan var0) {
      if (var0.pendingTask == null) {
         return true;
      } else if (var0.pendingTask.isActive()) {
         return false;
      } else {
         var0.pendingFailed = var0.pendingTask.status != NPCTask.Status.COMPLETED;
         var0.pendingTask = null;
         return true;
      }
   }

   private static void pause(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      if (var0.getTaskRunner() != null) {
         var0.getTaskRunner().reset(var0);
      }

      var1.pendingTask = null;
      var1.pendingFailed = false;
   }

   private static void pause(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      if (var0.getTaskRunner() != null) {
         var0.getTaskRunner().reset(var0);
      }

      var1.pendingTask = null;
      var1.pendingFailed = false;
   }

   private static void pause(IsoNPC var0, SafehouseGuardJob.DutyState var1) {
      if (var1 != null) {
         GuardRifleAnimationController.clear(var0);
         if (var1.pendingTask != null && var0.getTaskRunner() != null) {
            var0.getTaskRunner().reset(var0);
         }

         var1.pendingTask = null;
      }
   }

   private static boolean fail(IsoNPC var0, SafehouseGuardJob.GuardPlan var1, String var2, String var3) {
      pause(var0, var1);
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.firearmPlan");
      setRetry(var0, safe(var1.firearmType), System.currentTimeMillis() + 5000L);
      setTask(var0, var2);
      DebugLog.log("[NPCFW] Guard firearm issuance failed for " + ownerKey(var0) + ": " + var3);
      return false;
   }

   private static boolean failMagazine(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1, String var2, String var3) {
      pause(var0, var1);
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.magazinePlan");
      setMagazineRetry(var0, safe(var1.firearmType), safe(var1.magazineType), System.currentTimeMillis() + 5000L);
      setTask(var0, var2);
      DebugLog.log("[NPCFW] Guard magazine issuance failed for " + ownerKey(var0) + ": " + var3);
      return false;
   }

   private static void completePlan(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.firearmPlan");
      clearRetry(var0);
      setTask(var0, "GUARD_ARMED");
      DebugLog.log("[NPCFW] Guard firearm issued to " + ownerKey(var0) + " item=" + var1.firearm.getFullType() + "#" + var1.firearm.getID());
   }

   private static void finishInterruptedPlan(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      finishInterruptedPlan(var0, var1, true);
   }

   private static void finishInterruptedPlan(IsoNPC var0, SafehouseGuardJob.GuardPlan var1, boolean var2) {
      pause(var0, var1);
      if (var2 && isCarried(var0, var1.firearm)) {
         issue(var0, var1.firearm);
      }

      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.firearmPlan");
   }

   private static void completeMagazinePlan(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.magazinePlan");
      clearMagazineRetry(var0);
      GuardArmoryScanner.invalidate(ownerKey(var0));
      setTask(var0, "GUARD_ARMED");
      DebugLog.log("[NPCFW] Guard magazine issued to " + ownerKey(var0) + " item=" + var1.magazine.getFullType() + "#" + var1.magazine.getID());
   }

   private static void finishInterruptedMagazinePlan(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      pause(var0, var1);
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.magazinePlan");
      if (isCarried(var0, var1.magazine)) {
         GuardArmoryScanner.invalidate(ownerKey(var0));
      }
   }

   private static SafehouseGuardJob.GuardPlan plan(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.guard.firearmPlan") : null;
      return var1 instanceof SafehouseGuardJob.GuardPlan ? (SafehouseGuardJob.GuardPlan)var1 : null;
   }

   private static SafehouseGuardJob.MagazinePlan magazinePlan(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.guard.magazinePlan") : null;
      return var1 instanceof SafehouseGuardJob.MagazinePlan ? (SafehouseGuardJob.MagazinePlan)var1 : null;
   }

   private static SafehouseGuardJob.DutyState dutyState(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.guard.dutyState") : null;
      return var1 instanceof SafehouseGuardJob.DutyState ? (SafehouseGuardJob.DutyState)var1 : null;
   }

   private static void clearDuty(IsoNPC var0) {
      GuardRifleAnimationController.clear(var0);
      SafehouseGuardJob.DutyState var1 = dutyState(var0);
      if (var1 != null) {
         cancelDuty(var0, var1);
      }

      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.guard.dutyState");
         var0.getBlackboard().remove("safehouse.guard.dutyRetryAt");
      }
   }

   private static void cancelDuty(IsoNPC var0, SafehouseGuardJob.DutyState var1) {
      if (var0 != null && var1 != null) {
         pause(var0, var1);
         release(var0, var1);
         var0.getBlackboard().remove("safehouse.guard.dutyState");
      }
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && var0.getInventory() != null ? var0.getInventory().getItemWithIDRecursiv(var1.getID()) == var1 : false;
   }

   private static boolean retryPending(IsoNPC var0, String var1, long var2) {
      if (var0 == null) {
         return false;
      } else {
         String var4 = var0.getBlackboard().getString("safehouse.guard.firearmRetryType", "");
         if (!sameType(var4, var1)) {
            clearRetry(var0);
            return false;
         } else {
            return var0.getBlackboard().getLong("safehouse.guard.firearmRetryAt", 0L) > var2;
         }
      }
   }

   private static void setRetry(IsoNPC var0, String var1, long var2) {
      if (var0 != null) {
         var0.getBlackboard().set("safehouse.guard.firearmRetryType", safe(var1));
         var0.getBlackboard().set("safehouse.guard.firearmRetryAt", var2);
      }
   }

   private static void clearRetry(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.guard.firearmRetryType");
         var0.getBlackboard().remove("safehouse.guard.firearmRetryAt");
      }
   }

   private static boolean magazineRetryPending(IsoNPC var0, String var1, String var2, long var3) {
      if (var0 == null) {
         return false;
      } else {
         String var5 = var0.getBlackboard().getString("safehouse.guard.magazineRetryType", "");
         String var6 = magazineRetryType(var1, var2);
         if (!var5.equalsIgnoreCase(var6)) {
            clearMagazineRetry(var0);
            return false;
         } else {
            return var0.getBlackboard().getLong("safehouse.guard.magazineRetryAt", 0L) > var3;
         }
      }
   }

   private static void setMagazineRetry(IsoNPC var0, String var1, String var2, long var3) {
      if (var0 != null) {
         var0.getBlackboard().set("safehouse.guard.magazineRetryType", magazineRetryType(var1, var2));
         var0.getBlackboard().set("safehouse.guard.magazineRetryAt", var3);
      }
   }

   private static void clearMagazineRetry(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.guard.magazineRetryType");
         var0.getBlackboard().remove("safehouse.guard.magazineRetryAt");
      }
   }

   private static String magazineRetryType(String var0, String var1) {
      return safe(var0) + "|" + safe(var1);
   }

   private static boolean reserve(IsoNPC var0, SafehouseGuardJob.GuardPlan var1, long var2) {
      return reserve(var0, var1.reservationKey, var2);
   }

   private static boolean reserve(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1, long var2) {
      return reserve(var0, var1.reservationKey, var2);
   }

   private static boolean reserve(IsoNPC var0, SafehouseGuardJob.DutyState var1, long var2) {
      return reserve(var0, var1.reservationKey, var2);
   }

   private static boolean reserve(IsoNPC var0, String var1, long var2) {
      synchronized (RESERVATIONS) {
         SafehouseGuardJob.Reservation var5 = RESERVATIONS.get(var1);
         String var6 = ownerKey(var0);
         if (var5 != null && var5.expiresAt > var2 && !var6.equals(var5.owner)) {
            return false;
         } else if (var5 != null && var6.equals(var5.owner)) {
            var5.expiresAt = var2 + 30000L;
            return true;
         } else {
            RESERVATIONS.put(var1, new SafehouseGuardJob.Reservation(var6, var2 + 30000L));
            return true;
         }
      }
   }

   private static void renew(IsoNPC var0, SafehouseGuardJob.GuardPlan var1, long var2) {
      renew(var0, var1.reservationKey, var2);
   }

   private static void renew(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1, long var2) {
      renew(var0, var1.reservationKey, var2);
   }

   private static void renew(IsoNPC var0, SafehouseGuardJob.DutyState var1, long var2) {
      renew(var0, var1.reservationKey, var2);
   }

   private static void renew(IsoNPC var0, String var1, long var2) {
      synchronized (RESERVATIONS) {
         SafehouseGuardJob.Reservation var5 = RESERVATIONS.get(var1);
         if (var5 != null && ownerKey(var0).equals(var5.owner)) {
            var5.expiresAt = var2 + 30000L;
         }
      }
   }

   private static void release(IsoNPC var0, SafehouseGuardJob.GuardPlan var1) {
      release(var0, var1.reservationKey);
   }

   private static void release(IsoNPC var0, SafehouseGuardJob.MagazinePlan var1) {
      release(var0, var1.reservationKey);
   }

   private static void release(IsoNPC var0, SafehouseGuardJob.DutyState var1) {
      release(var0, var1.reservationKey);
   }

   private static void release(IsoNPC var0, String var1) {
      synchronized (RESERVATIONS) {
         SafehouseGuardJob.Reservation var3 = RESERVATIONS.get(var1);
         if (var3 != null && ownerKey(var0).equals(var3.owner)) {
            RESERVATIONS.remove(var1);
         }
      }
   }

   private static boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      synchronized (RESERVATIONS) {
         SafehouseGuardJob.Reservation var5 = RESERVATIONS.get(var1);
         return var5 != null && var5.expiresAt > var2 && !ownerKey(var0).equals(var5.owner);
      }
   }

   private static void housekeep(long var0) {
      if (var0 - lastHousekeepingMs >= 5000L) {
         lastHousekeepingMs = var0;
         synchronized (RESERVATIONS) {
            Iterator var3 = RESERVATIONS.entrySet().iterator();

            while (var3.hasNext()) {
               if (((SafehouseGuardJob.Reservation)((Entry)var3.next()).getValue()).expiresAt <= var0) {
                  var3.remove();
               }
            }
         }
      }
   }

   private static String firearmKey(FactionBase.StorageAssignment var0, HandWeapon var1) {
      return SafehouseStorageAccess.storageKey(var0) + "#firearm:" + var1.getID();
   }

   private static String magazineKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return SafehouseStorageAccess.storageKey(var0) + "#magazine:" + var1.getID();
   }

   private static String dutyKey(NPCMoveTargets.Point var0) {
      return var0 != null ? "guard-duty:" + (int)Math.floor(var0.x) + ":" + (int)Math.floor(var0.y) + ":" + var0.z : "guard-duty:invalid";
   }

   private static String issuedOwner(InventoryItem var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            KahluaTable var1 = var0.getModData();
            Object var2 = var1 != null ? var1.rawget("npcfwGuardIssuedOwner") : null;
            return var2 != null ? String.valueOf(var2) : "";
         } catch (Throwable var3) {
            return "";
         }
      }
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null && var0.getNPCId() != null ? var0.getNPCId() : "";
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null && !var1.isEmpty() ? var1 : "IDLE";
      }
   }

   private static String safe(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   private static boolean sameType(String var0, String var1) {
      String var2 = safe(var0);
      String var3 = safe(var1);
      return !var2.isEmpty() && var2.toLowerCase(Locale.ROOT).equals(var3.toLowerCase(Locale.ROOT));
   }

   private static final class DutyState {
      private final GuardJobConfig.Focus focus;
      private final int minX;
      private final int minY;
      private final int maxX;
      private final int maxY;
      private final int z;
      private final ArrayList<GuardJobConfig.RouteTile> patrolRoute;
      private final boolean patrolClosed;
      private NPCMoveTargets.Point target;
      private String reservationKey;
      private NPCTask pendingTask;
      private int moveAttempts;
      private int repositionCount;
      private long nextRepositionAt;
      private int patrolIndex;
      private int patrolDirection;
      private int patrolPauseOrdinal;
      private int patrolLegsUntilPause;
      private boolean patrolScanActive;
      private boolean patrolLookRight;
      private boolean patrolAdvancePending;
      private long nextPatrolMoveAt;

      private DutyState(GuardJobConfig var1, NPCMoveTargets.Point var2, String var3, int var4) {
         GuardJobConfig.GuardPost var5 = var1.getGuardPost();
         this.focus = GuardJobConfig.Focus.GUARD_POST;
         this.minX = var5.getMinX();
         this.minY = var5.getMinY();
         this.maxX = var5.getMaxX();
         this.maxY = var5.getMaxY();
         this.z = var5.getZ();
         this.patrolRoute = new ArrayList<>();
         this.patrolClosed = false;
         this.target = var2;
         this.reservationKey = var3;
         this.repositionCount = var4;
      }

      private DutyState(GuardJobConfig var1, int var2, int var3, NPCMoveTargets.Point var4, String var5) {
         this.focus = GuardJobConfig.Focus.PATROL;
         this.minX = 0;
         this.minY = 0;
         this.maxX = 0;
         this.maxY = 0;
         this.z = 0;
         this.patrolRoute = new ArrayList<>(var1.getPatrolRoute());
         this.patrolClosed = var1.isPatrolRouteClosed();
         this.patrolIndex = var2;
         this.patrolDirection = var3;
         this.patrolLookRight = var3 < 0;
         this.target = var4;
         this.reservationKey = var5;
      }

      private static SafehouseGuardJob.DutyState forPatrol(GuardJobConfig var0, int var1, int var2, NPCMoveTargets.Point var3, String var4) {
         return new SafehouseGuardJob.DutyState(var0, var1, var2, var3, var4);
      }

      private boolean matches(GuardJobConfig var1) {
         if (var1 == null || var1.getFocus() != this.focus) {
            return false;
         } else if (this.focus == GuardJobConfig.Focus.PATROL) {
            return this.patrolClosed == var1.isPatrolRouteClosed() && this.patrolRoute.equals(var1.getPatrolRoute());
         } else if (!var1.hasGuardPost()) {
            return false;
         } else {
            GuardJobConfig.GuardPost var2 = var1.getGuardPost();
            return this.minX == var2.getMinX()
               && this.minY == var2.getMinY()
               && this.maxX == var2.getMaxX()
               && this.maxY == var2.getMaxY()
               && this.z == var2.getZ();
         }
      }
   }

   private static final class FirearmSource {
      private final HandWeapon firearm;
      private final FactionBase.StorageAssignment storage;
      private final String reservationKey;

      private FirearmSource(HandWeapon var1, FactionBase.StorageAssignment var2, String var3) {
         this.firearm = var1;
         this.storage = var2;
         this.reservationKey = var3;
      }
   }

   private static final class GuardPlan {
      private final HandWeapon firearm;
      private final String firearmType;
      private final FactionBase.StorageAssignment storage;
      private final String reservationKey;
      private SafehouseGuardJob.Phase phase;
      private NPCTask pendingTask;
      private boolean pendingFailed;
      private int moveAttempts;
      private int transferAttempts;

      private GuardPlan(HandWeapon var1, String var2, FactionBase.StorageAssignment var3, String var4) {
         this.firearm = var1;
         this.firearmType = var2;
         this.storage = var3;
         this.reservationKey = var4;
      }
   }

   private static enum MagazinePhase {
      MOVE_STORAGE,
      TAKE_MAGAZINE;
   }

   private static final class MagazinePlan {
      private final InventoryItem magazine;
      private final String firearmType;
      private final String magazineType;
      private final FactionBase.StorageAssignment storage;
      private final String reservationKey;
      private SafehouseGuardJob.MagazinePhase phase;
      private NPCTask pendingTask;
      private boolean pendingFailed;
      private int moveAttempts;
      private int transferAttempts;

      private MagazinePlan(InventoryItem var1, String var2, String var3, FactionBase.StorageAssignment var4, String var5) {
         this.magazine = var1;
         this.firearmType = var2;
         this.magazineType = var3;
         this.storage = var4;
         this.reservationKey = var5;
      }
   }

   private static final class MagazineSource {
      private final InventoryItem magazine;
      private final FactionBase.StorageAssignment storage;
      private final String reservationKey;

      private MagazineSource(InventoryItem var1, FactionBase.StorageAssignment var2, String var3) {
         this.magazine = var1;
         this.storage = var2;
         this.reservationKey = var3;
      }
   }

   private static final class MagazineSourceSearch {
      private final SafehouseGuardJob.MagazineSource source;
      private final String task;

      private MagazineSourceSearch(SafehouseGuardJob.MagazineSource var1, String var2) {
         this.source = var1;
         this.task = var2;
      }

      private static SafehouseGuardJob.MagazineSourceSearch found(SafehouseGuardJob.MagazineSource var0) {
         return new SafehouseGuardJob.MagazineSourceSearch(var0, "");
      }

      private static SafehouseGuardJob.MagazineSourceSearch blocked(String var0) {
         return new SafehouseGuardJob.MagazineSourceSearch(null, var0);
      }
   }

   private static final class PatrolTargetSearch {
      private final NPCMoveTargets.Point point;
      private final String reservationKey;
      private final int routeIndex;
      private final String task;

      private PatrolTargetSearch(NPCMoveTargets.Point var1, String var2, int var3, String var4) {
         this.point = var1;
         this.reservationKey = var2;
         this.routeIndex = var3;
         this.task = var4;
      }

      private static SafehouseGuardJob.PatrolTargetSearch found(NPCMoveTargets.Point var0, String var1, int var2) {
         return new SafehouseGuardJob.PatrolTargetSearch(var0, var1, var2, "");
      }

      private static SafehouseGuardJob.PatrolTargetSearch blocked(String var0) {
         return new SafehouseGuardJob.PatrolTargetSearch(null, "", -1, var0);
      }
   }

   private static enum Phase {
      MOVE_STORAGE,
      TAKE_FIREARM;
   }

   private static final class PostTargetSearch {
      private final NPCMoveTargets.Point point;
      private final String reservationKey;
      private final String task;

      private PostTargetSearch(NPCMoveTargets.Point var1, String var2, String var3) {
         this.point = var1;
         this.reservationKey = var2;
         this.task = var3;
      }

      private static SafehouseGuardJob.PostTargetSearch found(NPCMoveTargets.Point var0, String var1) {
         return new SafehouseGuardJob.PostTargetSearch(var0, var1, "");
      }

      private static SafehouseGuardJob.PostTargetSearch blocked(String var0) {
         return new SafehouseGuardJob.PostTargetSearch(null, "", var0);
      }
   }

   private static final class Reservation {
      private final String owner;
      private long expiresAt;

      private Reservation(String var1, long var2) {
         this.owner = var1;
         this.expiresAt = var2;
      }
   }

   private static final class SourceSearch {
      private final SafehouseGuardJob.FirearmSource source;
      private final String task;

      private SourceSearch(SafehouseGuardJob.FirearmSource var1, String var2) {
         this.source = var1;
         this.task = var2;
      }

      private static SafehouseGuardJob.SourceSearch found(SafehouseGuardJob.FirearmSource var0) {
         return new SafehouseGuardJob.SourceSearch(var0, "");
      }

      private static SafehouseGuardJob.SourceSearch blocked(String var0) {
         return new SafehouseGuardJob.SourceSearch(null, var0);
      }
   }
}
