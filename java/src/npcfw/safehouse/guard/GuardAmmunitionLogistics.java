package npcfw.safehouse.guard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.inventory.NPCContainerAccess;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.tasks.NPCCraftRecipeExecutor;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import se.krka.kahlua.integration.LuaReturn;
import zombie.Lua.LuaManager;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.scripting.entity.components.crafting.CraftRecipe;

public final class GuardAmmunitionLogistics {
   private static final String BB_STATE = "safehouse.guard.ammunitionState";
   private static final String BB_RETRY_AT = "safehouse.guard.ammunitionRetryAt";
   private static final String BB_RETRY_TYPE = "safehouse.guard.ammunitionRetryType";
   private static final String TASK_SOURCE = "SafehouseGuardAmmunition";
   private static final int MAX_MOVE_ATTEMPTS = 3;
   private static final int MAX_TRANSFER_ATTEMPTS = 2;
   private static final int MAX_ACTION_ATTEMPTS = 2;
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long BLOCKED_RETRY_MS = 5000L;
   private static final long FAILED_RETRY_MS = 8000L;
   private static final long HOUSEKEEPING_INTERVAL_MS = 5000L;
   private static final long MAGAZINE_FILL_TIMEOUT_MS = 45000L;
   private static final long WEAPON_RELOAD_TIMEOUT_MS = 15000L;
   private static final HashMap<String, GuardAmmunitionLogistics.Reservation> RESERVATIONS = new HashMap<>();
   private static long lastHousekeepingMs;

   private GuardAmmunitionLogistics() {
   }

   public static synchronized void reset() {
      RESERVATIONS.clear();
      lastHousekeepingMs = 0L;
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      return state(var0) != null;
   }

   public static boolean shouldTick(IsoNPC var0, HandWeapon var1, GuardJobConfig var2, long var3) {
      if (state(var0) != null) {
         return true;
      } else if (!valid(var0, var1, var2)) {
         return false;
      } else {
         return retryPending(var0, var1, var3) ? false : maintenanceNeeded(var0, var1, var2);
      }
   }

   public static boolean tick(IsoNPC var0, HandWeapon var1, FactionBase var2, GuardJobConfig var3, long var4) {
      housekeep(var4);
      GuardAmmunitionLogistics.AmmoState var6 = state(var0);
      if (!valid(var0, var1, var3)) {
         if (var6 != null) {
            cancel(var0);
         }

         return false;
      } else {
         if (var6 != null && !var6.matches(var1, var3)) {
            cancel(var0);
            var6 = null;
         }

         if (var6 == null) {
            if (retryPending(var0, var1, var4) || !maintenanceNeeded(var0, var1, var3)) {
               return false;
            }

            var6 = new GuardAmmunitionLogistics.AmmoState(var1, var3);
            var0.getBlackboard().set("safehouse.guard.ammunitionState", var6);
         }

         renew(var0, var6, var4);
         finishReachableStorageMove(var0, var6);
         if (!settlePending(var0, var6)) {
            return true;
         } else {
            if (var6.pendingFailed) {
               var6.pendingFailed = false;
               if (++var6.phaseAttempts > phaseAttemptLimit(var6.phase)) {
                  return fail(var0, var6, var1, "GUARD_AMMO_ACTION_FAILED", "vanilla ammunition task failed in " + var6.phase);
               }
            }

            switch (var6.phase) {
               case PREPARE:
                  return tickPrepare(var0, var1, var2, var3, var6, var4);
               case MOVE_SUPPLY:
                  return tickMoveSupply(var0, var6);
               case TAKE_SUPPLY:
                  return tickTakeSupply(var0, var6);
               case OPEN_BOX:
                  return tickOpenBox(var0, var6);
               case FILL_MAGAZINE:
                  return tickFillMagazine(var0, var1, var6, var4);
               case TOP_UP_WEAPON:
                  return tickTopUpWeapon(var0, var1, var6, var4);
               case MOVE_RETURN:
                  return tickMoveReturn(var0, var6);
               case RETURN_SUPPLY:
                  return tickReturnSupply(var0, var1, var3, var6);
               default:
                  return fail(var0, var6, var1, "GUARD_AMMO_ACTION_FAILED", "unknown ammunition phase");
            }
         }
      }
   }

   public static void pause(IsoNPC var0, String var1) {
      GuardAmmunitionLogistics.AmmoState var2 = state(var0);
      if (var0 != null && var2 != null) {
         renew(var0, var2, System.currentTimeMillis());
         if (var2.luaActionStarted) {
            callLua("NPCFW_RangedActions_cancelGuardAmmo", var0, null);
            var2.luaActionStarted = false;
            var2.luaActionStartedAt = 0L;
         }

         if (var2.pendingTask != null && var0.getTaskRunner() != null) {
            var0.getTaskRunner().reset(var0);
         }

         var2.pendingTask = null;
         var2.pendingFailed = false;
         normalizeAfterPause(var0, var2);
         setTask(var0, var1 != null ? var1 : "GUARD_AMMO_PAUSED");
      }
   }

   public static void cancel(IsoNPC var0) {
      GuardAmmunitionLogistics.AmmoState var1 = state(var0);
      if (var0 != null && var1 != null) {
         pause(var0, "GUARD_AMMO_CANCELLED");
         release(var0, var1);
         var0.getBlackboard().remove("safehouse.guard.ammunitionState");
         clearRetry(var0);
         GuardArmoryScanner.invalidate(ownerKey(var0));
      } else {
         clearRetry(var0);
      }
   }

   public static int requiredInternalReserveRounds(int var0, int var1) {
      long var2 = (long)Math.max(0, var0) * Math.max(1, var1);
      return var2 >= 2147483647L ? Integer.MAX_VALUE : (int)var2;
   }

   public static int resupplyLowWaterRounds(int var0, int var1) {
      int var2 = Math.max(0, var0);
      if (var2 == 0) {
         return 0;
      } else {
         return var1 <= 1 ? 1 : var2;
      }
   }

   public static boolean externalResupplyRequired(int var0, int var1, int var2, boolean var3) {
      if (var1 <= 0) {
         return false;
      } else if (!var3) {
         return true;
      } else {
         return var2 <= 1 ? false : Math.max(0, var0) <= resupplyLowWaterRounds(var1, var2);
      }
   }

   private static boolean tickPrepare(IsoNPC var0, HandWeapon var1, FactionBase var2, GuardJobConfig var3, GuardAmmunitionLogistics.AmmoState var4, long var5) {
      var4.phaseAttempts = 0;
      if (loadoutReady(var0, var1, var3)) {
         if (var1.usesExternalMagazine() && nextBorrowedRound(var0, var4) != null) {
            var4.phase = GuardAmmunitionLogistics.Phase.MOVE_RETURN;
            return true;
         } else {
            complete(var0, var4);
            return false;
         }
      } else {
         InventoryItem var7 = findMagazineNeedingRounds(var0, var1, var3);
         int var8 = carriedRoundCount(var0, var4.ammoType);
         if (var7 != null && var8 > 0) {
            String var9 = callLua("NPCFW_RangedActions_requestFillMagazine", var0, var7);
            if ("queued".equals(var9)) {
               var4.phase = GuardAmmunitionLogistics.Phase.FILL_MAGAZINE;
               var4.targetMagazine = var7;
               var4.actionStartRounds = Math.max(0, var7.getCurrentAmmoCount());
               var4.luaActionStarted = true;
               var4.luaActionStartedAt = var5;
               setTask(var0, "GUARD_FILLING_MAGAZINE");
               return true;
            }

            if ("busy".equals(var9)) {
               setTask(var0, "GUARD_AMMO_WAITING");
               return true;
            }

            if ("ready".equals(var9)) {
               return true;
            }

            if (!"noAmmo".equals(var9)) {
               return fail(var0, var4, var1, "GUARD_AMMO_ACTION_FAILED", "vanilla magazine loading was unavailable: " + var9);
            }
         }

         if (needsWeaponService(var1) && (var8 > 0 || hasLoadedCompatibleMagazine(var0, var1))) {
            String var10 = callLua("NPCFW_RangedActions_requestGuardTopUp", var0, var1);
            if ("queued".equals(var10)) {
               var4.phase = GuardAmmunitionLogistics.Phase.TOP_UP_WEAPON;
               var4.actionStartRounds = Math.max(0, var1.getCurrentAmmoCount());
               var4.actionStartedWithClip = var1.isContainsClip();
               var4.luaActionStarted = true;
               var4.luaActionStartedAt = var5;
               setTask(var0, "GUARD_RELOADING");
               return true;
            }

            if ("busy".equals(var10)) {
               setTask(var0, "GUARD_AMMO_WAITING");
               return true;
            }

            if ("ready".equals(var10)) {
               return true;
            }

            if (!"noAmmo".equals(var10)) {
               return fail(var0, var4, var1, "GUARD_AMMO_ACTION_FAILED", "vanilla weapon reload was unavailable: " + var10);
            }
         }

         GuardAmmunitionLogistics.AmmoSupplySearch var11 = findStoredSupply(var0, var1, var2, var4, var5);
         if (var11.supply == null) {
            setRetry(var0, var1, var5 + 5000L);
            setTask(var0, var11.task);
            release(var0, var4);
            var0.getBlackboard().remove("safehouse.guard.ammunitionState");
            return false;
         } else {
            var4.supply = var11.supply.item;
            var4.supplyItems.clear();
            var4.supplyItems.addAll(var11.supply.items);
            var4.storage = var11.supply.storage;
            var4.boxRecipe = var11.supply.boxRecipe;
            var4.reservationKey = var11.supply.reservationKey;
            var4.phase = GuardAmmunitionLogistics.Phase.MOVE_SUPPLY;
            var4.phaseAttempts = 0;
            if (!reserve(var0, var4, var5)) {
               setRetry(var0, var1, var5 + 5000L);
               setTask(var0, "GUARD_AMMO_RESERVED");
               var0.getBlackboard().remove("safehouse.guard.ammunitionState");
               return false;
            } else {
               return true;
            }
         }
      }
   }

   private static boolean tickMoveSupply(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      if (allCarried(var0, var1.supplyItems)) {
         var1.phase = var1.boxRecipe != null ? GuardAmmunitionLogistics.Phase.OPEN_BOX : GuardAmmunitionLogistics.Phase.PREPARE;
         if (var1.boxRecipe == null) {
            rememberBorrowed(var1, var1.supplyItems);
         }

         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 == null || !allContained(var2, var1.supplyItems)) {
            return fail(var0, var1, var1.firearm, "GUARD_AMMO_UNAVAILABLE", "selected ammunition disappeared before transfer");
         } else if (NPCContainerAccess.canReachContainer(var0, var2)) {
            var1.phase = GuardAmmunitionLogistics.Phase.TAKE_SUPPLY;
            var1.phaseAttempts = 0;
            return true;
         } else {
            NPCMoveTargets.Point var3 = SafehouseStorageAccess.reachableStoragePoint(var0, var1.storage);
            if (var3 == null) {
               return fail(var0, var1, var1.firearm, "GUARD_AMMO_STORAGE_BLOCKED", "Ammo storage has no reachable interaction point");
            } else {
               NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var3, "SafehouseGuardAmmunition");
               NPCMoveTargets.markWalkOnly(var4);
               var0.getTaskRunner().addTask(var0, var4);
               var1.pendingTask = var4;
               setTask(var0, "GUARD_FETCHING_AMMO");
               return true;
            }
         }
      }
   }

   private static boolean tickTakeSupply(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      if (allCarried(var0, var1.supplyItems)) {
         release(var0, var1);
         if (var1.boxRecipe != null) {
            var1.phase = GuardAmmunitionLogistics.Phase.OPEN_BOX;
         } else {
            rememberBorrowed(var1, var1.supplyItems);
            var1.phase = GuardAmmunitionLogistics.Phase.PREPARE;
         }

         var1.phaseAttempts = 0;
         return true;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 != null && allContained(var2, var1.supplyItems)) {
            if (!NPCContainerAccess.canReachContainer(var0, var2)) {
               var1.phase = GuardAmmunitionLogistics.Phase.MOVE_SUPPLY;
               return true;
            } else {
               for (InventoryItem var4 : var1.supplyItems) {
                  if (!var0.getInventory().hasRoomFor(var0, var4)) {
                     return fail(var0, var1, var1.firearm, "GUARD_CANNOT_CARRY_AMMO", "guard inventory has no room for ammunition batch");
                  }
               }

               NPCTask var5 = NPCItemTransferExecutor.takeFromContainer(var1.supplyItems, var2);
               var0.getTaskRunner().addTask(var0, var5);
               var1.pendingTask = var5;
               setTask(var0, var1.boxRecipe != null ? "GUARD_TAKING_AMMO_BOX" : "GUARD_TAKING_AMMO");
               return true;
            }
         } else {
            return fail(var0, var1, var1.firearm, "GUARD_AMMO_UNAVAILABLE", "selected ammunition disappeared during transfer");
         }
      }
   }

   private static boolean tickOpenBox(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      if (!isCarried(var0, var1.supply)) {
         if (carriedRoundCount(var0, var1.ammoType) > 0) {
            var1.phase = GuardAmmunitionLogistics.Phase.PREPARE;
            return true;
         } else {
            return fail(var0, var1, var1.firearm, "GUARD_AMMO_BOX_FAILED", "ammunition package vanished before opening");
         }
      } else if (var1.boxRecipe == null) {
         return fail(var0, var1, var1.firearm, "GUARD_AMMO_BOX_FAILED", "ammunition package has no compatible vanilla recipe");
      } else {
         ArrayList var2 = new ArrayList();
         var2.add(var0.getInventory());
         NPCTask var3 = NPCCraftRecipeExecutor.handcraft(var1.boxRecipe, var1.supply, var2, "GUARD_OPENING_AMMO_BOX");
         var0.getTaskRunner().addTask(var0, var3);
         var1.pendingTask = var3;
         setTask(var0, "GUARD_OPENING_AMMO_BOX");
         return true;
      }
   }

   private static boolean tickFillMagazine(IsoNPC var0, HandWeapon var1, GuardAmmunitionLogistics.AmmoState var2, long var3) {
      if (var2.luaActionStarted) {
         String var5 = guardAmmoActionStatus(var0);
         if ("busy".equals(var5) && var3 - var2.luaActionStartedAt < 45000L) {
            setTask(var0, "GUARD_FILLING_MAGAZINE");
            return true;
         }

         if ("busy".equals(var5)) {
            recoverTimedOutLuaAction(var0, var2);
         }
      }

      var2.luaActionStarted = false;
      var2.luaActionStartedAt = 0L;
      InventoryItem var7 = var2.targetMagazine;
      var2.targetMagazine = null;
      if (var7 != null && isCarried(var0, var7)) {
         int var6 = Math.max(0, var7.getCurrentAmmoCount());
         if (var6 <= var2.actionStartRounds && carriedRoundCount(var0, var2.ammoType) > 0 && ++var2.actionAttempts > 2) {
            return fail(var0, var2, var1, "GUARD_AMMO_ACTION_FAILED", "vanilla magazine action made no progress");
         } else {
            if (var6 > var2.actionStartRounds) {
               var2.actionAttempts = 0;
            }

            var2.phase = GuardAmmunitionLogistics.Phase.PREPARE;
            GuardArmoryScanner.invalidate(ownerKey(var0));
            return true;
         }
      } else {
         return fail(var0, var2, var1, "GUARD_AMMO_ACTION_FAILED", "target magazine disappeared while loading");
      }
   }

   private static boolean tickTopUpWeapon(IsoNPC var0, HandWeapon var1, GuardAmmunitionLogistics.AmmoState var2, long var3) {
      if (var2.luaActionStarted) {
         String var5 = guardAmmoActionStatus(var0);
         if ("busy".equals(var5) && var3 - var2.luaActionStartedAt < 15000L) {
            setTask(var0, "GUARD_RELOADING");
            return true;
         }

         if ("busy".equals(var5)) {
            recoverTimedOutLuaAction(var0, var2);
         }
      }

      var2.luaActionStarted = false;
      var2.luaActionStartedAt = 0L;
      int var7 = Math.max(0, var1.getCurrentAmmoCount());
      boolean var6 = var7 > var2.actionStartRounds || !var2.actionStartedWithClip && var1.isContainsClip();
      if (!var6 && ++var2.actionAttempts > 2) {
         return fail(var0, var2, var1, "GUARD_AMMO_ACTION_FAILED", "vanilla reload action made no progress");
      } else {
         if (var6) {
            var2.actionAttempts = 0;
         }

         var2.phase = GuardAmmunitionLogistics.Phase.PREPARE;
         GuardArmoryScanner.invalidate(ownerKey(var0));
         return true;
      }
   }

   private static boolean tickMoveReturn(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      InventoryItem var2 = nextBorrowedRound(var0, var1);
      if (var2 == null) {
         complete(var0, var1);
         return false;
      } else {
         ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var3 == null) {
            return fail(var0, var1, var1.firearm, "GUARD_AMMO_RETURN_BLOCKED", "original Ammo storage is not loaded");
         } else if (NPCContainerAccess.canReachContainer(var0, var3)) {
            var1.phase = GuardAmmunitionLogistics.Phase.RETURN_SUPPLY;
            var1.phaseAttempts = 0;
            return true;
         } else {
            NPCMoveTargets.Point var4 = SafehouseStorageAccess.reachableStoragePoint(var0, var1.storage);
            if (var4 == null) {
               return fail(var0, var1, var1.firearm, "GUARD_AMMO_RETURN_BLOCKED", "original Ammo storage is unreachable");
            } else {
               NPCTask var5 = NPCMoveTargets.moveToInteractionPoint(var4, "SafehouseGuardAmmunition");
               NPCMoveTargets.markWalkOnly(var5);
               var0.getTaskRunner().addTask(var0, var5);
               var1.pendingTask = var5;
               setTask(var0, "GUARD_RETURNING_EXTRA_AMMO");
               return true;
            }
         }
      }
   }

   private static boolean tickReturnSupply(IsoNPC var0, HandWeapon var1, GuardJobConfig var2, GuardAmmunitionLogistics.AmmoState var3) {
      if (!loadoutReady(var0, var1, var2)) {
         var3.phase = GuardAmmunitionLogistics.Phase.PREPARE;
         return true;
      } else {
         InventoryItem var4 = nextBorrowedRound(var0, var3);
         if (var4 == null) {
            complete(var0, var3);
            return false;
         } else {
            ItemContainer var5 = SafehouseStorageAccess.resolveStorage(var3.storage);
            if (var5 == null) {
               return fail(var0, var3, var1, "GUARD_AMMO_RETURN_BLOCKED", "original Ammo storage is not loaded");
            } else if (!NPCContainerAccess.canReachContainer(var0, var5)) {
               var3.phase = GuardAmmunitionLogistics.Phase.MOVE_RETURN;
               return true;
            } else if (var5.hasRoomFor(var0, var4) && var5.isItemAllowed(var4)) {
               NPCTask var6 = NPCItemTransferExecutor.storeInContainer(var4, var5);
               var0.getTaskRunner().addTask(var0, var6);
               var3.pendingTask = var6;
               setTask(var0, "GUARD_RETURNING_EXTRA_AMMO");
               return true;
            } else {
               return fail(var0, var3, var1, "GUARD_AMMO_RETURN_BLOCKED", "original Ammo storage has no room");
            }
         }
      }
   }

   private static void finishReachableStorageMove(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      if (var1.phase == GuardAmmunitionLogistics.Phase.MOVE_SUPPLY || var1.phase == GuardAmmunitionLogistics.Phase.MOVE_RETURN) {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         if (var2 != null && NPCContainerAccess.canReachContainer(var0, var2)) {
            if (var1.pendingTask != null && var0.getTaskRunner() != null) {
               var0.getTaskRunner().reset(var0);
            }

            NPCMovementUtil.stopMovement(var0, true);
            var1.pendingTask = null;
            var1.pendingFailed = false;
            var1.phaseAttempts = 0;
         }
      }
   }

   private static boolean settlePending(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      NPCTask var2 = var1.pendingTask;
      if (var2 == null) {
         return true;
      } else if (var2.isActive()) {
         setTask(var0, taskFor(var1.phase));
         return false;
      } else {
         var1.pendingFailed = var2.status != NPCTask.Status.COMPLETED;
         if (!var1.pendingFailed && var1.phase == GuardAmmunitionLogistics.Phase.OPEN_BOX) {
            for (InventoryItem var4 : NPCCraftRecipeExecutor.createdItems(var2)) {
               if (sameType(var4 != null ? var4.getFullType() : "", var1.ammoType)) {
                  rememberBorrowed(var1, var4);
               }
            }

            var1.supply = null;
            var1.boxRecipe = null;
            var1.phase = GuardAmmunitionLogistics.Phase.PREPARE;
            GuardArmoryScanner.invalidate(ownerKey(var0));
         }

         var1.pendingTask = null;
         return true;
      }
   }

   private static GuardAmmunitionLogistics.AmmoSupplySearch findStoredSupply(
      IsoNPC var0, HandWeapon var1, FactionBase var2, GuardAmmunitionLogistics.AmmoState var3, long var4
   ) {
      if (var2 == null) {
         return GuardAmmunitionLogistics.AmmoSupplySearch.blocked("GUARD_NEEDS_SAFEHOUSE");
      } else {
         boolean var6 = false;
         boolean var7 = false;
         boolean var8 = false;
         boolean var9 = false;
         GuardAmmunitionLogistics.AmmoSupply var10 = null;
         GuardAmmunitionLogistics.AmmoSupply var11 = null;
         float var12 = Float.MAX_VALUE;
         float var13 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var15 : var2.storageAssignments) {
            boolean var16 = SafehouseStorageAccess.acceptsRole(var15, "WEAPONS_FIREARMS");
            boolean var17 = SafehouseStorageAccess.acceptsRole(var15, "AMMO_MAGAZINES");
            if (var16 || var17) {
               var6 = true;
               ItemContainer var18 = SafehouseStorageAccess.resolveStorage(var15);
               if (var18 != null && var18.getItems() != null) {
                  var7 = true;
                  NPCMoveTargets.Point var19 = SafehouseStorageAccess.reachableStoragePoint(var0, var15);
                  if (var19 != null) {
                     float var20 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var19.x, var19.y);

                     for (InventoryItem var22 : new ArrayList<>(var18.getItems())) {
                        if (var22 != null && !(var22 instanceof HandWeapon)) {
                           GuardArmoryScanner.AmmoBoxMatch var23 = null;
                           boolean var24 = sameType(var22.getFullType(), var3.ammoType);
                           if (!var24) {
                              var23 = GuardArmoryScanner.matchAmmoBox(var22, var3.ammoType, safe(var1.getAmmoBox()));
                           }

                           if (var24 || var23 != null) {
                              var8 = true;
                              String var25 = var24 ? looseSupplyKey(var15, var3.ammoType) : supplyKey(var15, var22);
                              if (isReservedByOther(var0, var25, var4)) {
                                 var9 = true;
                              } else if (var0.getInventory().hasRoomFor(var0, var22)) {
                                 GuardAmmunitionLogistics.AmmoSupply var26 = new GuardAmmunitionLogistics.AmmoSupply(
                                    var22, var15, var23 != null ? var23.getRecipe() : null, var25
                                 );
                                 if (var24 && var20 < var12) {
                                    var12 = var20;
                                    var10 = var26;
                                 } else if (!var24 && var20 < var13) {
                                    var13 = var20;
                                    var11 = var26;
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         if (var10 != null) {
            return GuardAmmunitionLogistics.AmmoSupplySearch.found(batchLooseSupply(var0, var1, var3, var10));
         } else if (var11 != null) {
            return GuardAmmunitionLogistics.AmmoSupplySearch.found(var11);
         } else if (!var6) {
            return GuardAmmunitionLogistics.AmmoSupplySearch.blocked("GUARD_NEEDS_AMMO_STORAGE");
         } else if (!var7) {
            return GuardAmmunitionLogistics.AmmoSupplySearch.blocked("GUARD_AMMO_STORAGE_NOT_LOADED");
         } else if (var9) {
            return GuardAmmunitionLogistics.AmmoSupplySearch.blocked("GUARD_AMMO_RESERVED");
         } else {
            return var8
               ? GuardAmmunitionLogistics.AmmoSupplySearch.blocked("GUARD_AMMO_STORAGE_BLOCKED")
               : GuardAmmunitionLogistics.AmmoSupplySearch.blocked("GUARD_AMMO_UNAVAILABLE");
         }
      }
   }

   private static GuardAmmunitionLogistics.AmmoSupply batchLooseSupply(
      IsoNPC var0, HandWeapon var1, GuardAmmunitionLogistics.AmmoState var2, GuardAmmunitionLogistics.AmmoSupply var3
   ) {
      ItemContainer var4 = SafehouseStorageAccess.resolveStorage(var3.storage);
      if (var4 != null && var4.getItems() != null) {
         int var5 = Math.max(1, serviceRoundsNeeded(var0, var1, var2.requestedLoads));
         ArrayList var6 = new ArrayList();

         for (InventoryItem var8 : new ArrayList<>(var4.getItems())) {
            if (var8 != null && !(var8 instanceof HandWeapon) && sameType(var8.getFullType(), var2.ammoType) && var0.getInventory().hasRoomFor(var0, var8)) {
               var6.add(var8);
               if (var6.size() >= var5) {
                  break;
               }
            }
         }

         return var6.isEmpty() ? var3 : new GuardAmmunitionLogistics.AmmoSupply(var6, var3.storage, null, var3.reservationKey);
      } else {
         return var3;
      }
   }

   private static boolean loadoutReady(IsoNPC var0, HandWeapon var1, GuardJobConfig var2) {
      if (!valid(var0, var1, var2)) {
         return true;
      } else {
         int var3 = Math.max(1, Math.min(20, var2.getRequestedMagazineCount()));
         if (var1.usesExternalMagazine() && !safe(var1.getMagazineType()).isEmpty()) {
            if (!externalWeaponOperational(var1)) {
               return false;
            } else {
               int var8 = 0;
               String var5 = safe(var1.getMagazineType());

               for (InventoryItem var7 : inventoryItems(var0)) {
                  if (!(var7 instanceof HandWeapon)
                     && sameType(var7.getFullType(), var5)
                     && var7.getMaxAmmo() > 0
                     && var7.getCurrentAmmoCount() >= var7.getMaxAmmo()) {
                     var8 += Math.max(1, var7.getCount());
                     if (var8 >= var3 - 1) {
                        return true;
                     }
                  }
               }

               return var8 >= var3 - 1;
            }
         } else {
            int var4 = requiredInternalReserveRounds(var1.getMaxAmmo(), var3);
            return !needsWeaponService(var1) && carriedRoundCount(var0, ammoType(var1)) >= var4;
         }
      }
   }

   private static boolean maintenanceNeeded(IsoNPC var0, HandWeapon var1, GuardJobConfig var2) {
      if (!valid(var0, var1, var2)) {
         return false;
      } else {
         int var3 = Math.max(1, Math.min(20, var2.getRequestedMagazineCount()));
         int var4 = Math.max(0, var1.getMaxAmmo());
         if (var4 <= 0) {
            return false;
         } else if (var1.usesExternalMagazine() && !safe(var1.getMagazineType()).isEmpty()) {
            return externalResupplyRequired(externalIssuedRounds(var0, var1, var3), var4, var3, externalWeaponOperational(var1));
         } else {
            long var5 = (long)Math.max(0, var1.getCurrentAmmoCount()) + carriedRoundCount(var0, ammoType(var1));
            return var5 <= resupplyLowWaterRounds(var4, var3);
         }
      }
   }

   private static InventoryItem findMagazineNeedingRounds(IsoNPC var0, HandWeapon var1, GuardJobConfig var2) {
      return findMagazineNeedingRounds(var0, var1, var2.getRequestedMagazineCount());
   }

   private static InventoryItem findMagazineNeedingRounds(IsoNPC var0, HandWeapon var1, int var2) {
      if (var0 != null && var1 != null && var1.usesExternalMagazine()) {
         String var3 = safe(var1.getMagazineType());
         if (var3.isEmpty()) {
            return null;
         } else {
            int var4 = Math.max(1, Math.min(20, var2));
            int var5 = externalWeaponOperational(var1) ? 1 : 0;
            InventoryItem var6 = null;
            int var7 = -1;

            for (InventoryItem var9 : inventoryItems(var0)) {
               if (!(var9 instanceof HandWeapon) && sameType(var9.getFullType(), var3)) {
                  int var10 = Math.max(1, var9.getCount());
                  int var11 = Math.max(0, var9.getMaxAmmo());
                  int var12 = Math.max(0, var9.getCurrentAmmoCount());
                  if (var11 > 0 && var12 >= var11) {
                     var5 += var10;
                  } else if (var12 > var7) {
                     var7 = var12;
                     var6 = var9;
                  }
               }
            }

            return var5 >= var4 ? null : var6;
         }
      } else {
         return null;
      }
   }

   private static boolean hasLoadedCompatibleMagazine(IsoNPC var0, HandWeapon var1) {
      String var2 = var1 != null ? safe(var1.getMagazineType()) : "";
      if (var2.isEmpty()) {
         return false;
      } else {
         for (InventoryItem var4 : inventoryItems(var0)) {
            if (!(var4 instanceof HandWeapon) && sameType(var4.getFullType(), var2) && var4.getCurrentAmmoCount() > 0) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean needsWeaponService(HandWeapon var0) {
      if (var0 == null || var0.getMaxAmmo() <= 0) {
         return false;
      } else {
         return var0.usesExternalMagazine() && !safe(var0.getMagazineType()).isEmpty()
            ? !externalWeaponOperational(var0)
            : var0.getCurrentAmmoCount() < var0.getMaxAmmo();
      }
   }

   private static boolean externalWeaponOperational(HandWeapon var0) {
      return var0 != null && var0.isContainsClip() && var0.getCurrentAmmoCount() > 0;
   }

   private static int externalIssuedRounds(IsoNPC var0, HandWeapon var1, int var2) {
      if (var0 != null && var1 != null) {
         int var3 = Math.max(0, var1.getMaxAmmo());
         int var4 = Math.max(1, Math.min(20, var2));
         long var5 = var1.isContainsClip() ? Math.max(0, var1.getCurrentAmmoCount()) : 0L;
         String var7 = safe(var1.getMagazineType());

         for (InventoryItem var9 : inventoryItems(var0)) {
            if (!(var9 instanceof HandWeapon) && sameType(var9.getFullType(), var7)) {
               var5 += (long)Math.max(0, var9.getCurrentAmmoCount()) * Math.max(1, var9.getCount());
            }
         }

         long var10 = (long)var3 * var4;
         return (int)Math.min(2147483647L, Math.min(Math.max(0L, var5), var10));
      } else {
         return 0;
      }
   }

   private static int serviceRoundsNeeded(IsoNPC var0, HandWeapon var1, int var2) {
      if (var0 != null && var1 != null) {
         int var3 = Math.max(0, var1.getMaxAmmo());
         if (var3 <= 0) {
            return 1;
         } else {
            int var4 = Math.max(1, Math.min(20, var2));
            if (var1.usesExternalMagazine() && !safe(var1.getMagazineType()).isEmpty()) {
               ArrayList var12 = new ArrayList();
               String var13 = safe(var1.getMagazineType());

               for (InventoryItem var8 : inventoryItems(var0)) {
                  if (!(var8 instanceof HandWeapon) && sameType(var8.getFullType(), var13)) {
                     int var9 = Math.max(1, var8.getCount());
                     int var10 = Math.max(0, var8.getCurrentAmmoCount());

                     for (int var11 = 0; var11 < var9; var11++) {
                        var12.add(var10);
                     }
                  }
               }

               var12.sort(Collections.reverseOrder());
               long var15 = 0L;
               int var16 = var4;
               if (var1.isContainsClip()) {
                  var16 = var4 - 1;
                  if (!externalWeaponOperational(var1)) {
                     var15 += Math.max(0, var3 - Math.max(0, var1.getCurrentAmmoCount()));
                  }
               }

               for (int var17 = 0; var17 < var16; var17++) {
                  int var18 = var17 < var12.size() ? (Integer)var12.get(var17) : 0;
                  var15 += Math.max(0, var3 - var18);
               }

               return (int)Math.min(2147483647L, Math.max(1L, var15));
            } else {
               int var5 = Math.max(0, var3 - Math.max(0, var1.getCurrentAmmoCount()));
               int var6 = Math.max(0, requiredInternalReserveRounds(var3, var4) - carriedRoundCount(var0, ammoType(var1)));
               long var7 = (long)var5 + var6;
               return (int)Math.min(2147483647L, Math.max(1L, var7));
            }
         }
      } else {
         return 1;
      }
   }

   private static int carriedRoundCount(IsoNPC var0, String var1) {
      if (var0 != null && var0.getInventory() != null && !safe(var1).isEmpty()) {
         try {
            return Math.max(0, var0.getInventory().getCountTypeRecurse(var1));
         } catch (Throwable var8) {
            int var3 = 0;

            for (InventoryItem var5 : inventoryItems(var0)) {
               if (sameType(var5.getFullType(), var1)) {
                  long var6 = (long)var3 + Math.max(1, var5.getCount());
                  var3 = var6 >= 2147483647L ? Integer.MAX_VALUE : (int)var6;
               }
            }

            return var3;
         }
      } else {
         return 0;
      }
   }

   private static ArrayList<InventoryItem> inventoryItems(IsoNPC var0) {
      ArrayList var1 = new ArrayList();
      collectItems(var0 != null ? var0.getInventory() : null, var1, 0);
      return var1;
   }

   private static void collectItems(ItemContainer var0, List<InventoryItem> var1, int var2) {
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

   private static void rememberBorrowed(GuardAmmunitionLogistics.AmmoState var0, InventoryItem var1) {
      if (var0 != null && var1 != null && !var0.borrowedRounds.contains(var1)) {
         var0.borrowedRounds.add(var1);
      }
   }

   private static void rememberBorrowed(GuardAmmunitionLogistics.AmmoState var0, List<InventoryItem> var1) {
      if (var1 != null) {
         for (InventoryItem var3 : var1) {
            rememberBorrowed(var0, var3);
         }
      }
   }

   private static InventoryItem nextBorrowedRound(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      Iterator var2 = var1.borrowedRounds.iterator();

      while (var2.hasNext()) {
         InventoryItem var3 = (InventoryItem)var2.next();
         if (var3 != null && isCarried(var0, var3) && sameType(var3.getFullType(), var1.ammoType)) {
            return var3;
         }

         var2.remove();
      }

      return null;
   }

   private static void normalizeAfterPause(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      if (var1.supply != null && allCarried(var0, var1.supplyItems)) {
         var1.phase = var1.boxRecipe != null ? GuardAmmunitionLogistics.Phase.OPEN_BOX : GuardAmmunitionLogistics.Phase.PREPARE;
         if (var1.boxRecipe == null) {
            rememberBorrowed(var1, var1.supplyItems);
         }
      } else if (var1.phase != GuardAmmunitionLogistics.Phase.RETURN_SUPPLY && var1.phase != GuardAmmunitionLogistics.Phase.MOVE_RETURN) {
         var1.phase = GuardAmmunitionLogistics.Phase.PREPARE;
      } else {
         var1.phase = GuardAmmunitionLogistics.Phase.MOVE_RETURN;
      }

      var1.targetMagazine = null;
   }

   private static String callLua(String var0, IsoNPC var1, InventoryItem var2) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var3 = LuaManager.env.rawget(var0);
            if (var3 == null) {
               return "invalid";
            } else {
               LuaReturn var4 = var2 != null
                  ? LuaManager.caller.protectedCall(LuaManager.thread, var3, var1, var2)
                  : LuaManager.caller.protectedCall(LuaManager.thread, var3, var1);
               if (var4 != null && var4.isSuccess() && var4.size() > 0) {
                  Object var5 = var4.get(0);
                  if (var5 instanceof String) {
                     return (String)var5;
                  } else if (var5 instanceof Boolean) {
                     return (Boolean)var5 ? "ready" : "invalid";
                  } else {
                     return "invalid";
                  }
               } else {
                  return "invalid";
               }
            }
         } else {
            return "invalid";
         }
      } catch (Throwable var6) {
         return "invalid";
      }
   }

   private static String guardAmmoActionStatus(IsoNPC var0) {
      return callLua("NPCFW_RangedActions_guardAmmoStatus", var0, null);
   }

   private static void recoverTimedOutLuaAction(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      callLua("NPCFW_RangedActions_cancelGuardAmmo", var0, null);
      DebugLog.log(
         "[NPCFW] Guard ammunition action timed out for " + ownerKey(var0) + " phase=" + var1.phase + "; cancelled vanilla queue and checking item progress"
      );
   }

   private static void complete(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.ammunitionState");
      clearRetry(var0);
      GuardArmoryScanner.invalidate(ownerKey(var0));
      setTask(var0, "GUARD_ARMED");
      DebugLog.log("[NPCFW] Guard ammunition loadout ready for " + ownerKey(var0) + " weapon=" + var1.firearmType);
   }

   private static boolean fail(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1, HandWeapon var2, String var3, String var4) {
      if (var1.luaActionStarted) {
         callLua("NPCFW_RangedActions_cancelGuardAmmo", var0, null);
      }

      if (var1.pendingTask != null && var0.getTaskRunner() != null) {
         var0.getTaskRunner().reset(var0);
      }

      var1.pendingTask = null;
      release(var0, var1);
      var0.getBlackboard().remove("safehouse.guard.ammunitionState");
      setRetry(var0, var2, System.currentTimeMillis() + 8000L);
      setTask(var0, var3);
      GuardArmoryScanner.invalidate(ownerKey(var0));
      DebugLog.log("[NPCFW] Guard ammunition maintenance failed for " + ownerKey(var0) + ": " + var4);
      return false;
   }

   private static boolean valid(IsoNPC var0, HandWeapon var1, GuardJobConfig var2) {
      return var0 != null
         && var0.getInventory() != null
         && var0.getNPCData() != null
         && var1 != null
         && var1.isRanged()
         && isCarried(var0, var1)
         && var2 != null
         && sameType(var1.getFullType(), var2.getSelectedFirearmType())
         && !ammoType(var1).isEmpty();
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && var0.getInventory() != null ? var0.getInventory().getItemWithIDRecursiv(var1.getID()) == var1 : false;
   }

   private static boolean allCarried(IsoNPC var0, List<InventoryItem> var1) {
      if (var1 != null && !var1.isEmpty()) {
         for (InventoryItem var3 : var1) {
            if (!isCarried(var0, var3)) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean allContained(ItemContainer var0, List<InventoryItem> var1) {
      if (var0 != null && var1 != null && !var1.isEmpty()) {
         for (InventoryItem var3 : var1) {
            if (var3 == null || !var0.contains(var3)) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static GuardAmmunitionLogistics.AmmoState state(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.guard.ammunitionState") : null;
      return var1 instanceof GuardAmmunitionLogistics.AmmoState ? (GuardAmmunitionLogistics.AmmoState)var1 : null;
   }

   private static boolean retryPending(IsoNPC var0, HandWeapon var1, long var2) {
      if (var0 != null && var1 != null) {
         String var4 = retryType(var1);
         String var5 = var0.getBlackboard().getString("safehouse.guard.ammunitionRetryType", "");
         if (!var4.equalsIgnoreCase(var5)) {
            clearRetry(var0);
            return false;
         } else {
            return var0.getBlackboard().getLong("safehouse.guard.ammunitionRetryAt", 0L) > var2;
         }
      } else {
         return false;
      }
   }

   private static void setRetry(IsoNPC var0, HandWeapon var1, long var2) {
      if (var0 != null && var1 != null) {
         var0.getBlackboard().set("safehouse.guard.ammunitionRetryType", retryType(var1));
         var0.getBlackboard().set("safehouse.guard.ammunitionRetryAt", var2);
      }
   }

   private static void clearRetry(IsoNPC var0) {
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.guard.ammunitionRetryType");
         var0.getBlackboard().remove("safehouse.guard.ammunitionRetryAt");
      }
   }

   private static String retryType(HandWeapon var0) {
      return safe(var0 != null ? var0.getFullType() : "") + "|" + ammoType(var0);
   }

   private static boolean reserve(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1, long var2) {
      if (var1 != null && !safe(var1.reservationKey).isEmpty()) {
         synchronized (RESERVATIONS) {
            GuardAmmunitionLogistics.Reservation var5 = RESERVATIONS.get(var1.reservationKey);
            String var6 = ownerKey(var0);
            if (var5 != null && var5.expiresAt > var2 && !var6.equals(var5.owner)) {
               return false;
            } else {
               RESERVATIONS.put(var1.reservationKey, new GuardAmmunitionLogistics.Reservation(var6, var2 + 30000L));
               return true;
            }
         }
      } else {
         return true;
      }
   }

   private static void renew(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1, long var2) {
      if (var1 != null && !safe(var1.reservationKey).isEmpty()) {
         synchronized (RESERVATIONS) {
            GuardAmmunitionLogistics.Reservation var5 = RESERVATIONS.get(var1.reservationKey);
            if (var5 != null && ownerKey(var0).equals(var5.owner)) {
               var5.expiresAt = var2 + 30000L;
            }
         }
      }
   }

   private static void release(IsoNPC var0, GuardAmmunitionLogistics.AmmoState var1) {
      if (var1 != null && !safe(var1.reservationKey).isEmpty()) {
         synchronized (RESERVATIONS) {
            GuardAmmunitionLogistics.Reservation var3 = RESERVATIONS.get(var1.reservationKey);
            if (var3 != null && ownerKey(var0).equals(var3.owner)) {
               RESERVATIONS.remove(var1.reservationKey);
            }
         }

         var1.reservationKey = "";
      }
   }

   private static boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      synchronized (RESERVATIONS) {
         GuardAmmunitionLogistics.Reservation var5 = RESERVATIONS.get(var1);
         return var5 != null && var5.expiresAt > var2 && !ownerKey(var0).equals(var5.owner);
      }
   }

   private static void housekeep(long var0) {
      if (var0 - lastHousekeepingMs >= 5000L) {
         lastHousekeepingMs = var0;
         synchronized (RESERVATIONS) {
            Iterator var3 = RESERVATIONS.entrySet().iterator();

            while (var3.hasNext()) {
               if (((GuardAmmunitionLogistics.Reservation)((Entry)var3.next()).getValue()).expiresAt <= var0) {
                  var3.remove();
               }
            }
         }
      }
   }

   private static String supplyKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return SafehouseStorageAccess.storageKey(var0) + "#ammo:" + (var1 != null ? var1.getID() : -1L);
   }

   private static String looseSupplyKey(FactionBase.StorageAssignment var0, String var1) {
      return SafehouseStorageAccess.storageKey(var0) + "#ammo-batch:" + safe(var1).toLowerCase(Locale.ROOT);
   }

   private static int phaseAttemptLimit(GuardAmmunitionLogistics.Phase var0) {
      if (var0 == GuardAmmunitionLogistics.Phase.MOVE_SUPPLY || var0 == GuardAmmunitionLogistics.Phase.MOVE_RETURN) {
         return 3;
      } else {
         return var0 != GuardAmmunitionLogistics.Phase.TAKE_SUPPLY && var0 != GuardAmmunitionLogistics.Phase.RETURN_SUPPLY ? 2 : 2;
      }
   }

   private static String taskFor(GuardAmmunitionLogistics.Phase var0) {
      switch (var0) {
         case MOVE_SUPPLY:
            return "GUARD_FETCHING_AMMO";
         case TAKE_SUPPLY:
            return "GUARD_TAKING_AMMO";
         case OPEN_BOX:
            return "GUARD_OPENING_AMMO_BOX";
         case FILL_MAGAZINE:
            return "GUARD_FILLING_MAGAZINE";
         case TOP_UP_WEAPON:
            return "GUARD_RELOADING";
         case MOVE_RETURN:
         case RETURN_SUPPLY:
            return "GUARD_RETURNING_EXTRA_AMMO";
         default:
            return "GUARD_AMMO_WAITING";
      }
   }

   private static String ammoType(HandWeapon var0) {
      return var0 != null && var0.getAmmoType() != null ? safe(var0.getAmmoType().getItemKey()) : "";
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null && !var1.isEmpty() ? var1 : "IDLE";
      }
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null && var0.getNPCId() != null ? var0.getNPCId() : "";
   }

   private static String safe(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   private static boolean sameType(String var0, String var1) {
      String var2 = safe(var0);
      String var3 = safe(var1);
      return !var2.isEmpty() && var2.toLowerCase(Locale.ROOT).equals(var3.toLowerCase(Locale.ROOT));
   }

   private static final class AmmoState {
      private final HandWeapon firearm;
      private final long firearmId;
      private final String firearmType;
      private final String ammoType;
      private final String magazineType;
      private final int requestedLoads;
      private final ArrayList<InventoryItem> borrowedRounds = new ArrayList<>();
      private final ArrayList<InventoryItem> supplyItems = new ArrayList<>();
      private GuardAmmunitionLogistics.Phase phase = GuardAmmunitionLogistics.Phase.PREPARE;
      private InventoryItem supply;
      private FactionBase.StorageAssignment storage;
      private CraftRecipe boxRecipe;
      private String reservationKey = "";
      private InventoryItem targetMagazine;
      private NPCTask pendingTask;
      private boolean pendingFailed;
      private boolean luaActionStarted;
      private long luaActionStartedAt;
      private boolean actionStartedWithClip;
      private int actionStartRounds;
      private int phaseAttempts;
      private int actionAttempts;

      private AmmoState(HandWeapon var1, GuardJobConfig var2) {
         this.firearm = var1;
         this.firearmId = var1.getID();
         this.firearmType = GuardAmmunitionLogistics.safe(var1.getFullType());
         this.ammoType = GuardAmmunitionLogistics.ammoType(var1);
         this.magazineType = GuardAmmunitionLogistics.safe(var1.getMagazineType());
         this.requestedLoads = Math.max(1, Math.min(20, var2.getRequestedMagazineCount()));
      }

      private boolean matches(HandWeapon var1, GuardJobConfig var2) {
         return var1 != null
            && var1.getID() == this.firearmId
            && GuardAmmunitionLogistics.sameType(var1.getFullType(), this.firearmType)
            && GuardAmmunitionLogistics.sameType(var1.getFullType(), var2.getSelectedFirearmType())
            && this.requestedLoads == Math.max(1, Math.min(20, var2.getRequestedMagazineCount()));
      }
   }

   private static final class AmmoSupply {
      private final InventoryItem item;
      private final ArrayList<InventoryItem> items = new ArrayList<>();
      private final FactionBase.StorageAssignment storage;
      private final CraftRecipe boxRecipe;
      private final String reservationKey;

      private AmmoSupply(InventoryItem var1, FactionBase.StorageAssignment var2, CraftRecipe var3, String var4) {
         this(var1 != null ? Collections.singletonList(var1) : Collections.emptyList(), var2, var3, var4);
      }

      private AmmoSupply(List<InventoryItem> var1, FactionBase.StorageAssignment var2, CraftRecipe var3, String var4) {
         if (var1 != null) {
            for (InventoryItem var6 : var1) {
               if (var6 != null && !this.items.contains(var6)) {
                  this.items.add(var6);
               }
            }
         }

         this.item = this.items.isEmpty() ? null : this.items.get(0);
         this.storage = var2;
         this.boxRecipe = var3;
         this.reservationKey = var4;
      }
   }

   private static final class AmmoSupplySearch {
      private final GuardAmmunitionLogistics.AmmoSupply supply;
      private final String task;

      private AmmoSupplySearch(GuardAmmunitionLogistics.AmmoSupply var1, String var2) {
         this.supply = var1;
         this.task = var2;
      }

      private static GuardAmmunitionLogistics.AmmoSupplySearch found(GuardAmmunitionLogistics.AmmoSupply var0) {
         return new GuardAmmunitionLogistics.AmmoSupplySearch(var0, "");
      }

      private static GuardAmmunitionLogistics.AmmoSupplySearch blocked(String var0) {
         return new GuardAmmunitionLogistics.AmmoSupplySearch(null, var0);
      }
   }

   private static enum Phase {
      PREPARE,
      MOVE_SUPPLY,
      TAKE_SUPPLY,
      OPEN_BOX,
      FILL_MAGAZINE,
      TOP_UP_WEAPON,
      MOVE_RETURN,
      RETURN_SUPPLY;
   }

   private static final class Reservation {
      private final String owner;
      private long expiresAt;

      private Reservation(String var1, long var2) {
         this.owner = var1;
         this.expiresAt = var2;
      }
   }
}
