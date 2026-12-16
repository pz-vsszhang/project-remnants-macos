package npcfw.safehouse.leisure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.inventory.NPCContainerAccess;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseToolRole;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.safehouse.SafehouseWorkRestController;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.vehicle.VehicleAccess;
import se.krka.kahlua.integration.LuaReturn;
import zombie.GameTime;
import zombie.Lua.LuaManager;
import zombie.characterTextures.BloodBodyPartType;
import zombie.characters.CharacterStat;
import zombie.core.random.Rand;
import zombie.core.skinnedmodel.visual.HumanVisual;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.Literature;
import zombie.inventory.types.Radio;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.Vector2;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoRadio;
import zombie.iso.objects.IsoTelevision;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWaveSignal;
import zombie.iso.objects.IsoWindow;
import zombie.iso.weather.ClimateManager;
import zombie.radio.devices.DeviceData;
import zombie.scripting.objects.CharacterTrait;
import zombie.seating.SeatingManager;

public final class SafehouseLeisureSystem {
   private static final long RESERVATION_TTL_MS = 30000L;
   private static final long RESERVATION_HOUSEKEEP_INTERVAL_MS = 1000L;
   private static long nextReservationHousekeepAtMs;
   private static final long RETRY_DELAY_MS = 5000L;
   private static final long SEAT_SETTLE_GRACE_MS = 3000L;
   private static final int MAX_SEAT_RETRIES = 2;
   private static final long WINDOW_SESSION_MAX_REAL_MS = 20000L;
   private static final int MAX_ATTEMPTS = 3;
   private static final int MAX_PASSIVE_CONTINUITY_CYCLES = 4;
   private static final int MIN_DECISION_PAUSE_MINUTES = 1;
   private static final int MAX_DECISION_PAUSE_MINUTES = 4;
   private static final int MAX_REACHABLE_TARGETS = 3;
   private static final int MAX_AMMUNITION_STEPS = 12;
   private static final int MAX_SECURITY_STOPS = 4;
   private static final float BATH_WATER_SCALE = 0.3F;
   private static final float BATH_SOIL_THRESHOLD = 0.75F;
   private static final double WET_ITEM_RETRY_HOURS = 6.0;
   private static final String TEMP_CIGARETTE_TYPE = "Base.CigaretteSingle";
   private static final String TEMP_LIGHTER_TYPE = "Base.LighterDisposable";
   private static final String TEMP_JOURNAL_TYPE = "Base.Journal";
   private static final String TEMP_WRITING_TOOL_TYPE = "Base.Pen";
   private static final Map<IsoNPC, SafehouseLeisureSystem.Session> SESSIONS = new IdentityHashMap<>();
   private static final Map<Object, SafehouseLeisureSystem.Reservation> RESERVATIONS = new IdentityHashMap<>();
   private static final Map<IsoNPC, Long> COOLDOWNS = new IdentityHashMap<>();
   private static final Map<IsoNPC, SafehouseLeisureSelector.Activity> LAST_COMPLETED = new IdentityHashMap<>();
   private static final Map<String, Double> NEXT_DECISION_WORLD_HOURS = new HashMap<>();
   private static final Map<String, EnumMap<SafehouseLeisureSelector.Activity, Double>> ACTIVITY_READY_WORLD_HOURS = new HashMap<>();
   private static final Map<String, Map<Integer, Double>> WET_ITEM_READY_WORLD_HOURS = new HashMap<>();
   private static final Set<String> POST_PRIORITY_DECISION_BUFFER = new HashSet<>();
   private static final Map<String, SafehouseLeisureSystem.LeisureIntent> PHASED_INTENTS = new HashMap<>();
   private static final Map<IsoNPC, String> DIRECTED_RESULTS = new WeakHashMap<>();

   private SafehouseLeisureSystem() {
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         SafehouseLeisureSystem.Session var3;
         synchronized (SafehouseLeisureSystem.class) {
            housekeep(System.currentTimeMillis());
            var3 = SESSIONS.get(var0);
         }

         if (var3 != null) {
            if (NPCManager.isBaseResident(var0) || var3.directed && var3.directPartyAllowed && NPCManager.isActivePartyMember(var0)) {
               if (!var2 && !var0.isDead() && !var0.isAsleep() && var0.getVehicle() == null) {
                  if (var3.suspended) {
                     if (hasBusyAction(var0)) {
                        if (!isWorkSuspension(var3)) {
                           setTask(var0, "LEISURE_PAUSED_" + var3.suspensionReason);
                        }

                        return false;
                     }

                     if (!resumeSuspended(var0, var3)) {
                        return true;
                     }
                  }

                  renew(var3);
                  var3.deferred = false;
                  return tickSession(var0, var3, Math.max(0.0F, var1));
               } else {
                  interrupt(var0);
                  return false;
               }
            } else {
               cancelAndRecover(var0);
               return false;
            }
         } else if (!NPCManager.isBaseResident(var0)) {
            synchronized (SafehouseLeisureSystem.class) {
               String var5 = ownerKey(var0);
               PHASED_INTENTS.remove(var5);
               NEXT_DECISION_WORLD_HOURS.remove(var5);
               ACTIVITY_READY_WORLD_HOURS.remove(var5);
               POST_PRIORITY_DECISION_BUFFER.remove(var5);
               return false;
            }
         } else if (!var2 && eligibleResident(var0)) {
            double var19 = worldAgeHours();
            synchronized (SafehouseLeisureSystem.class) {
               String var7 = ownerKey(var0);
               if (POST_PRIORITY_DECISION_BUFFER.remove(var7)) {
                  NEXT_DECISION_WORLD_HOURS.put(var7, var19 + randomMinutes(1, 4) / 60.0);
                  setTask(var0, "LEISURE_DECIDING");
                  return false;
               }

               Double var8 = NEXT_DECISION_WORLD_HOURS.get(var7);
               if (var8 != null && var8 > var19) {
                  setTask(var0, "LEISURE_DECIDING");
                  return false;
               }

               if (var8 != null) {
                  NEXT_DECISION_WORLD_HOURS.remove(var7);
               }
            }

            long var21 = System.currentTimeMillis();
            synchronized (SafehouseLeisureSystem.class) {
               Long var9 = COOLDOWNS.get(var0);
               if (var9 != null && var9 > var21) {
                  setTask(var0, "IDLE");
                  return false;
               }

               if (var9 != null) {
                  COOLDOWNS.remove(var0);
               }
            }

            discardStandingIdleTasks(var0);
            if (hasBusyAction(var0)) {
               return false;
            } else {
               SafehouseLeisureSystem.Session var23 = restorePhasedIntent(var0);
               if (var23 == null) {
                  var23 = selectSession(var0);
               }

               if (var23 == null) {
                  setTask(var0, "IDLE");
                  synchronized (SafehouseLeisureSystem.class) {
                     COOLDOWNS.put(var0, var21 + 750L);
                     return false;
                  }
               } else {
                  synchronized (SafehouseLeisureSystem.class) {
                     if (!reserveSelected(var23)) {
                        COOLDOWNS.put(var0, var21 + 500L);
                        setTask(var0, "IDLE");
                        return false;
                     }

                     SESSIONS.put(var0, var23);
                     var23.runtimeState = SafehouseLeisureSystem.ActivityRuntimeState.MOVING_TO_TARGET;
                     if (var23.fromPhasedIntent) {
                        PHASED_INTENTS.remove(var23.owner);
                     }
                  }

                  if (var23.activity == SafehouseLeisureSelector.Activity.INSPECT_SECURITY) {
                     GibberishBridge.emit(var0, "safehouse.inspection_started");
                  }

                  DebugLog.log(
                     "[NPCFW] Leisure " + (var23.fromPhasedIntent ? "resume" : "start") + " npc=" + ownerKey(var0) + " activity=" + var23.activity.name()
                  );
                  return tickSession(var0, var23, var1);
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean hasActive(IsoNPC var0) {
      return var0 != null && SESSIONS.containsKey(var0);
   }

   public static synchronized boolean requestOneOff(IsoNPC var0, String var1) {
      return requestOneOff(var0, var1, null);
   }

   public static synchronized boolean requestOneOff(IsoNPC var0, String var1, InventoryItem var2) {
      boolean var3 = var0 != null && NPCManager.isActivePartyMember(var0) && ("ammo".equals(var1) || "battery".equals(var1) || "inspect".equals(var1));
      if (var0 != null
         && (NPCManager.isBaseResident(var0) || var3)
         && !SESSIONS.containsKey(var0)
         && !hasBusyAction(var0)
         && (var2 == null || SafehouseEquipmentReadiness.isInventoryOwned(var0, var2))) {
         String var5 = var1 != null ? var1 : "";
         SafehouseLeisureSelector.Activity[] var4;
         switch (var5) {
            case "wash_self":
               var4 = new SafehouseLeisureSelector.Activity[]{SafehouseLeisureSelector.Activity.BATHE};
               break;
            case "wring_clothes":
               var4 = new SafehouseLeisureSelector.Activity[]{SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING};
               break;
            case "secure":
               var4 = new SafehouseLeisureSelector.Activity[]{SafehouseLeisureSelector.Activity.INSPECT_SECURITY};
               break;
            case "ammo":
               var4 = new SafehouseLeisureSelector.Activity[]{SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION};
               break;
            case "battery":
               var4 = new SafehouseLeisureSelector.Activity[]{SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE};
               break;
            case "inspect":
               var4 = new SafehouseLeisureSelector.Activity[]{SafehouseLeisureSelector.Activity.CHECK_WEAPON, SafehouseLeisureSelector.Activity.CHECK_TOOL};
               break;
            default:
               return false;
         }

         for (SafehouseLeisureSelector.Activity var8 : var4) {
            SafehouseLeisureSystem.Session var9 = selectSession(var0, new SafehouseLeisureSystem.LeisureIntent(var8, var2));
            if (var9 != null && "secure".equals(var1)) {
               FactionBase var10 = SafehouseManager.getInstance().getBaseForNPC(var0);
               var9.securityRoute = selectSecurityRoute(var0, SafehouseLeisureIndex.snapshot(var10).exteriorAccess, true);
               if (var9.securityRoute.isEmpty()) {
                  return false;
               }
            }

            if (var3 && var9 != null && var9.itemRef != null) {
               var9 = null;
            }

            if (var9 != null && reserveSelected(var9)) {
               var9.directed = true;
               var9.directPartyAllowed = var3;
               var9.runtimeState = SafehouseLeisureSystem.ActivityRuntimeState.MOVING_TO_TARGET;
               SESSIONS.put(var0, var9);
               DIRECTED_RESULTS.put(var0, "running");
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean canRead(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && Boolean.TRUE.equals(callLuaBoolean("NPCFW_canLeisureRead", var0, var1));
   }

   public static synchronized boolean requestDirectedRead(IsoNPC var0, InventoryItem var1, FactionBase.StorageAssignment var2) {
      if (var0 != null
         && var1 != null
         && !SESSIONS.containsKey(var0)
         && !hasBusyAction(var0)
         && SafehouseEquipmentReadiness.isInventoryOwned(var0, var1)
         && canRead(var0, var1)) {
         SafehouseLeisureSystem.Session var3 = new SafehouseLeisureSystem.Session(var0, SafehouseLeisureSelector.Activity.READ);
         var3.borrowedItem = var1;
         var3.returnStorage = var2;
         var3.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
         var3.directed = true;
         var3.directPartyAllowed = true;
         if (!reserveSelected(var3)) {
            return false;
         } else {
            SESSIONS.put(var0, var3);
            DIRECTED_RESULTS.put(var0, "running");
            return true;
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean requestWashClothes(IsoNPC var0, String var1) {
      if (var0 != null && NPCManager.isBaseResident(var0) && !SESSIONS.containsKey(var0) && !hasBusyAction(var0)) {
         Clothing var2 = null;
         String var3 = var1 != null ? var1.toLowerCase(Locale.ROOT).trim() : "";

         for (InventoryItem var5 : carriedItems(var0.getInventory())) {
            if (var5 instanceof Clothing && (var5.hasBlood() || var5.hasDirt())) {
               String var6 = (var5.getFullType() + " " + var5.getDisplayName()).toLowerCase(Locale.ROOT);
               if (var3.isEmpty() || var3.contains("dirty") || var3.contains("clothes") || var3.contains("clothing") || var6.contains(var3)) {
                  var2 = (Clothing)var5;
                  break;
               }
            }
         }

         FactionBase var7 = SafehouseManager.getInstance().getBaseForNPC(var0);
         SafehouseWaterSourceAccess.SourceCandidate var8 = var7 != null
            ? SafehouseWaterSourceAccess.nearestUsableSource(var7, var0, null, SafehouseWaterSourceAccess.Usage.BATHING)
            : null;
         if (var2 != null && var8 != null) {
            SafehouseLeisureSystem.Session var9 = new SafehouseLeisureSystem.Session(var0, SafehouseLeisureSelector.Activity.BATHE);
            var9.directed = true;
            var9.directMode = "wash_clothes";
            var9.equipmentItem = var2;
            var9.waterAssignment = var8.assignment;
            var9.waterSource = var8.object;
            var9.strollTarget = var8.point;
            var9.standingSquare = squareFor(var8.point);
            var9.phase = SafehouseLeisureSystem.Phase.MOVE_STROLL;
            if (!reserveSelected(var9)) {
               return false;
            } else {
               SESSIONS.put(var0, var9);
               DIRECTED_RESULTS.put(var0, "running");
               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static synchronized String oneOffStatus(IsoNPC var0) {
      return var0 != null && SESSIONS.containsKey(var0) ? "running" : DIRECTED_RESULTS.getOrDefault(var0, "failed");
   }

   private static List<InventoryItem> carriedItems(ItemContainer var0) {
      ArrayList var1 = new ArrayList();
      collectCarriedItems(var0, var1, 0);
      return var1;
   }

   private static void collectCarriedItems(ItemContainer var0, List<InventoryItem> var1, int var2) {
      if (var0 != null && var0.getItems() != null && var2 <= 5) {
         for (InventoryItem var4 : var0.getItems()) {
            if (var4 != null) {
               var1.add(var4);
               if (var4 instanceof InventoryContainer) {
                  collectCarriedItems(((InventoryContainer)var4).getInventory(), var1, var2 + 1);
               }
            }
         }
      }
   }

   public static synchronized boolean canYieldToConversation(IsoNPC var0) {
      SafehouseLeisureSystem.Session var1 = var0 != null ? SESSIONS.get(var0) : null;
      return var1 != null && !var1.suspended && runtimeStateFor(var1.phase) == SafehouseLeisureSystem.ActivityRuntimeState.ACTIVE;
   }

   public static void deferAfterExternalActivity(IsoNPC var0) {
      markPostPriorityDecision(var0);
   }

   public static synchronized boolean isItemInUse(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         for (SafehouseLeisureSystem.Session var2 : SESSIONS.values()) {
            if (var2 != null && var2.phase != SafehouseLeisureSystem.Phase.DONE) {
               if (var2.item() != var0 && var2.borrowedItem != var0) {
                  if (var2.primaryProp != var0 && var2.secondaryProp != var0) {
                     if (var2.wetClothing != var0
                        && var2.clothingReplacement != var0
                        && var2.deviceItem != var0
                        && var2.replacementBattery != var0
                        && var2.generatedBattery != var0
                        && var2.returnItemOverride != var0) {
                        continue;
                     }

                     return true;
                  }

                  return true;
               }

               return true;
            }
         }

         return false;
      }
   }

   public static synchronized boolean reserveFurnitureForSleep(List<IsoObject> var0, String var1) {
      if (var0 != null && !var0.isEmpty()) {
         String var2 = var1 != null ? var1.trim() : "";
         if (var2.isEmpty()) {
            return false;
         } else {
            long var3 = System.currentTimeMillis();

            for (IsoObject var6 : var0) {
               if (var6 != null) {
                  SafehouseLeisureSystem.Reservation var7 = RESERVATIONS.get(var6);
                  if (var7 != null && var7.expiresAtMs > var3 && !var7.owner.equals(var2)) {
                     return false;
                  }
               }
            }

            for (IsoObject var9 : var0) {
               if (var9 != null) {
                  RESERVATIONS.put(var9, new SafehouseLeisureSystem.Reservation(var2, Long.MAX_VALUE, SafehouseLeisureSystem.ResourceKind.FURNITURE));
               }
            }

            return true;
         }
      } else {
         return true;
      }
   }

   public static synchronized boolean reserveActivityResource(Object var0, String var1, SafehouseLeisureSystem.ResourceKind var2) {
      String var3 = var1 != null ? var1.trim() : "";
      return var0 != null && !var3.isEmpty() && var2 != null ? reserveKey(var0, var3, System.currentTimeMillis(), var2) : false;
   }

   public static synchronized void releaseActivityResource(Object var0, String var1) {
      releaseKey(var0, var1 != null ? var1.trim() : "");
   }

   public static synchronized void releaseFurnitureForSleep(List<IsoObject> var0, String var1) {
      if (var0 != null && !var0.isEmpty()) {
         String var2 = var1 != null ? var1.trim() : "";

         for (IsoObject var4 : var0) {
            releaseKey(var4, var2);
         }
      }
   }

   public static synchronized IsoObject reserveFurnitureForMedicalCare(IsoNPC var0, String var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var0 != null && var2 != null && var1 != null && !var1.trim().isEmpty()) {
         int var3 = (int)Math.floor(var0.getZ());
         ArrayList<IsoObject> var4 = new ArrayList();

         for (IsoObject var6 : SafehouseLeisureIndex.snapshot(var2).seats) {
            if (var6 != null && var6.getSquare() != null && var6.getSquare().getZ() == var3) {
               var4.add(var6);
            }
         }

         for (IsoObject var9 : freeSeats(var0, var4, null)) {
            ArrayList var7 = furnitureParts(var9);
            if (reserveFurnitureForSleep(var7, var1)) {
               return var9;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public static synchronized void releaseFurnitureForMedicalCare(IsoObject var0, String var1) {
      releaseFurnitureForSleep(furnitureParts(var0), var1);
   }

   private static ArrayList<IsoObject> furnitureParts(IsoObject var0) {
      ArrayList var1 = new ArrayList();
      if (var0 != null && var0.hasSpriteGrid()) {
         var0.getSpriteGridObjectsIncludingSelf(var1);
      }

      if (var1.isEmpty() && var0 != null) {
         var1.add(var0);
      }

      return var1;
   }

   public static synchronized boolean hasActiveRuntimeWork(IsoNPC var0) {
      SafehouseLeisureSystem.Session var1 = var0 != null ? SESSIONS.get(var0) : null;
      return var1 != null
            && (
               var1.borrowedItem != null
                  || var1.tapeInserted
                  || isCarried(var0, var1.item())
                  || var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING
                  || var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE
            )
         || LeisureTemporaryItemManager.hasTrackedItems(var0);
   }

   public static synchronized boolean attachTemporaryItemToken(IsoNPC var0, String var1) {
      SafehouseLeisureSystem.Session var2 = var0 != null ? SESSIONS.get(var0) : null;
      String var3 = var1 != null ? var1.trim() : "";
      if (var2 != null && !var3.isEmpty()) {
         var2.temporaryItemToken = var3;
         return true;
      } else {
         return false;
      }
   }

   public static void preemptForPrimaryWork(IsoNPC var0) {
      markPostPriorityDecision(var0);
      LeisureTemporaryItemManager.cleanupOwner(var0, "work preemption");
      SafehouseLeisureSystem.Session var1 = session(var0);
      if (var1 != null) {
         String var2 = currentTask(var0);
         suspend(var0, var1, "WORK");
         if (var2 != null && !var2.isEmpty() && !var2.startsWith("LEISURE_")) {
            setTask(var0, var2);
         }
      }
   }

   public static void preemptForBasicNeed(IsoNPC var0) {
      markPostPriorityDecision(var0);
      LeisureTemporaryItemManager.cleanupOwner(var0, "basic-need preemption");
      SafehouseLeisureSystem.Session var1 = session(var0);
      if (var1 != null) {
         SafehouseLeisureSelector.Activity var2 = var1.activity;
         suspend(var0, var1, "BASIC_NEED");

         try {
            if (var0.isSittingOnFurniture() || var0.isSitOnGround()) {
               var0.setVariable("forceGetUp", true);
            }
         } catch (Throwable var4) {
         }

         finish(var0, var1, false, true);
         DebugLog.log("[NPCFW] Leisure ended for basic need npc=" + ownerKey(var0) + " activity=" + var2.name());
      }
   }

   public static void preemptForSleep(IsoNPC var0) {
      markPostPriorityDecision(var0);
      LeisureTemporaryItemManager.cleanupOwner(var0, "sleep preemption");
      SafehouseLeisureSystem.Session var1 = session(var0);
      if (var1 != null) {
         SafehouseLeisureSelector.Activity var2 = var1.activity;
         finish(var0, var1, false, true);
         DebugLog.log("[NPCFW] Leisure ended for sleep npc=" + ownerKey(var0) + " activity=" + var2.name());
      }
   }

   public static void interrupt(IsoNPC var0) {
      LeisureTemporaryItemManager.cleanupOwner(var0, "danger interruption");
      SafehouseLeisureSystem.Session var1 = session(var0);
      if (var1 != null) {
         suspend(var0, var1, "INTERRUPTED");
      }
   }

   public static void pauseForDistance(IsoNPC var0) {
      LeisureTemporaryItemManager.cleanupOwner(var0, "distance phase-out");
      SafehouseLeisureSystem.Session var1 = session(var0);
      if (var1 != null) {
         if (isRestartOnlyActivity(var1.activity)) {
            finish(var0, var1, false, true);
         } else {
            detachForDistance(var0, var1);
         }
      }
   }

   public static void cancel(IsoNPC var0) {
      LeisureTemporaryItemManager.cleanupOwner(var0, "death or cancellation");
      SafehouseLeisureSystem.Session var1 = session(var0);
      if (var1 != null) {
         inferDeviceOwnership(var1);
         recoverTapeFromDevice(var0, var1);
         turnOffOwnedTelevision(var1);
         finish(var0, var1, false, false);
      }
   }

   public static void cancelAndRecover(IsoNPC var0) {
      cancelAndRecover(var0, false);
   }

   public static void cancelAndRecover(IsoNPC var0, boolean var1) {
      LeisureTemporaryItemManager.cleanupOwner(var0, "pool or roster cleanup");
      finish(var0, session(var0), false, true, var1);
   }

   public static synchronized void releaseRuntimeIdentity(IsoNPC var0) {
      COOLDOWNS.remove(var0);
      LAST_COMPLETED.remove(var0);
   }

   public static synchronized void prepareForSave() {
      for (SafehouseLeisureSystem.Session var1 : new ArrayList<>(SESSIONS.values())) {
         if (var1 != null
            && (
               var1.temporaryItemToken != null
                  || var1.equipmentStateCaptured
                  || var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING
                  || var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE
            )) {
            finish(var1.npc, var1, false, true);
         }
      }

      LeisureTemporaryItemManager.cleanupAll("save");
   }

   public static synchronized void reset() {
      for (SafehouseLeisureSystem.Session var1 : new ArrayList<>(SESSIONS.values())) {
         clearHeadLook(var1.npc);
         callLuaBoolean("NPCFW_cancelLeisureActions", var1.npc);
         rememberGeneratedAmmunition(var1.npc, var1);
         if (var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING) {
            settleWetClothingState(var1.npc, var1);
         }

         if (var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE) {
            settleDeviceMaintenanceState(var1);
            rememberGeneratedBattery(var1.npc, var1);
         }

         chooseUpkeepReturnItem(var1.npc, var1);
         restoreEquipmentState(var1.npc, var1);
         returnCarriedItemDirect(var1.npc, var1);
      }

      SESSIONS.clear();
      RESERVATIONS.clear();
      nextReservationHousekeepAtMs = 0L;
      COOLDOWNS.clear();
      LAST_COMPLETED.clear();
      NEXT_DECISION_WORLD_HOURS.clear();
      ACTIVITY_READY_WORLD_HOURS.clear();
      WET_ITEM_READY_WORLD_HOURS.clear();
      POST_PRIORITY_DECISION_BUFFER.clear();
      PHASED_INTENTS.clear();
      LeisureTemporaryItemManager.cleanupAll("framework reset");
      SafehouseLeisureIndex.reset();
   }

   private static boolean tickSession(IsoNPC var0, SafehouseLeisureSystem.Session var1, float var2) {
      if (var1 != null && var1.npc == var0) {
         var1.runtimeState = runtimeStateFor(var1.phase);
         long var3 = System.currentTimeMillis();
         if (var1.seat != null
            && (var1.phase == SafehouseLeisureSystem.Phase.ACTIVITY || var1.phase == SafehouseLeisureSystem.Phase.SEATED_LINGER)
            && var3 >= var1.nextCorpseCheckMs) {
            var1.nextCorpseCheckMs = var3 + 2000L;
            if (!SafehouseWorkRestController.isAwayFromCorpses(var1.seat.getSquare())) {
               callLuaBoolean("NPCFW_cancelLeisureActions", var0);
               var1.luaQueued = false;
               var1.nextRetryMs = 0L;
               var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
            }
         }

         if (var1.activity == SafehouseLeisureSelector.Activity.OBSERVE_WINDOW && var1.hardDeadlineMs > 0L && var3 >= var1.hardDeadlineMs) {
            DebugLog.log("[NPCFW] Leisure window session capped npc=" + var1.owner + " phase=" + var1.phase.name());
            finish(var0, var1, true, false);
            return true;
         } else if (var1.nextRetryMs > var3) {
            setTask(var0, "LEISURE_RETURN_PENDING");
            return true;
         } else {
            switch (var1.phase) {
               case MOVE_SOURCE:
                  return tickMoveSource(var0, var1);
               case TAKE_ITEM:
                  return tickTakeItem(var0, var1);
               case MOVE_DEVICE_PREPARE:
                  return tickMoveDevice(var0, var1, false);
               case PREPARE_DEVICE:
                  return tickPrepareDevice(var0, var1);
               case MOVE_SEAT:
                  return tickMoveSeat(var0, var1);
               case MOVE_STROLL:
                  return tickMoveStroll(var0, var1);
               case STROLL_PAUSE:
                  return tickStrollPause(var0, var1);
               case WINDOW_OBSERVATION:
                  return tickWindowObservation(var0, var1, var2);
               case SECURITY_MOVE:
                  return tickSecurityMove(var0, var1);
               case SECURITY_INSPECT:
                  return tickSecurityInspect(var0, var1);
               case QUEUE_ACTIVITY:
                  return tickQueueActivity(var0, var1);
               case ACTIVITY:
                  return tickActivity(var0, var1, var2);
               case SEATED_LINGER:
                  return tickSeatedLinger(var0, var1, var2);
               case GET_UP:
                  return tickGetUp(var0, var1);
               case MOVE_DEVICE_CLEANUP:
                  return tickMoveDevice(var0, var1, true);
               case CLEANUP_DEVICE:
                  return tickCleanupDevice(var0, var1);
               case MOVE_RETURN:
                  return tickMoveReturn(var0, var1);
               case RETURN_ITEM:
                  return tickReturnItem(var0, var1);
               default:
                  finish(var0, var1, true, false);
                  return true;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tickMoveSource(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      InventoryItem var2 = var1.item();
      if (isCarried(var0, var2)) {
         var1.borrowedItem = var2;
         if (var1.itemRef != null) {
            var1.returnStorage = var1.itemRef.storage;
         }

         if (var1.itemRef != null && var1.activity == SafehouseLeisureSelector.Activity.READ) {
            SafehouseFoodSystem.markUsedReturnItem(var2);
         }

         var1.phase = postPickupPhase(var1);
         clearPending(var1);
         return true;
      } else {
         ItemContainer var3 = sourceContainer(var1);
         if (var3 == null || var2 == null || !var3.contains(var2)) {
            terminalFailure(var0, var1, "assigned leisure item disappeared");
            return false;
         } else if (NPCContainerAccess.canReachContainer(var0, var3)) {
            var1.phase = SafehouseLeisureSystem.Phase.TAKE_ITEM;
            clearPending(var1);
            return true;
         } else if (!settlePending(var0, var1, "storage move")) {
            return true;
         } else {
            NPCMoveTargets.Point var4 = SafehouseStorageAccess.reachableStoragePoint(var0, var1.itemRef.storage);
            if (var4 != null && queuePending(var0, var1, leisureMove(var4, "safehouseLeisureSource"))) {
               setTask(var0, "LEISURE_FETCHING");
            } else {
               retryOrFail(var0, var1, "cannot reach assigned leisure storage", SafehouseLeisureSystem.Phase.MOVE_SOURCE);
            }

            return true;
         }
      }
   }

   private static boolean tickTakeItem(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      InventoryItem var2 = var1.item();
      if (isCarried(var0, var2)) {
         var1.borrowedItem = var2;
         if (var1.itemRef != null) {
            var1.returnStorage = var1.itemRef.storage;
         }

         if (var1.itemRef != null && var1.activity == SafehouseLeisureSelector.Activity.READ) {
            SafehouseFoodSystem.markUsedReturnItem(var2);
         }

         SafehouseLeisureIndex.invalidate();
         var1.phase = postPickupPhase(var1);
         clearPending(var1);
         return true;
      } else if (!settlePending(var0, var1, "item transfer")) {
         return true;
      } else {
         ItemContainer var3 = sourceContainer(var1);
         if (var3 == null || var2 == null || !var3.contains(var2)) {
            terminalFailure(var0, var1, "leisure item unavailable during pickup");
            return false;
         } else if (!NPCContainerAccess.canReachContainer(var0, var3)) {
            var1.phase = SafehouseLeisureSystem.Phase.MOVE_SOURCE;
            return true;
         } else {
            queuePending(var0, var1, NPCItemTransferExecutor.takeFromContainer(var2, var3));
            setTask(var0, "LEISURE_TAKING_ITEM");
            return true;
         }
      }
   }

   private static boolean tickMoveDevice(IsoNPC var0, SafehouseLeisureSystem.Session var1, boolean var2) {
      IsoWaveSignal var3 = sessionDevice(var1);
      if (!validDevice(var3)) {
         if (var2 && usesInsertedMedia(var1.activity)) {
            recoverTapeFromDevice(var0, var1);
            var1.phase = SafehouseLeisureSystem.Phase.MOVE_RETURN;
            return true;
         } else {
            terminalFailure(var0, var1, "leisure device disappeared");
            return false;
         }
      } else if (NPCContainerAccess.canReachObject(var0, var3)) {
         clearPending(var1);
         var1.phase = var2 ? SafehouseLeisureSystem.Phase.CLEANUP_DEVICE : SafehouseLeisureSystem.Phase.PREPARE_DEVICE;
         return true;
      } else if (!settlePending(var0, var1, "television move")) {
         return true;
      } else {
         NPCMoveTargets.Point var4 = NPCContainerAccess.bestObjectInteractionPoint(var0, var3);
         if (var4 == null) {
            terminalFailure(var0, var1, "leisure device has no reachable path");
         } else {
            NPCTask var5 = leisureMove(var4, "safehouseLeisureDevice");
            if (!queuePending(var0, var1, var5)) {
               retryOrFail(
                  var0,
                  var1,
                  "cannot reach leisure device",
                  var2 ? SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP : SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE
               );
            } else {
               setTask(var0, var2 ? "LEISURE_CLEANING_DEVICE" : taskName(var1.activity));
            }
         }

         return true;
      }
   }

   private static boolean tickPrepareDevice(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      IsoWaveSignal var2 = sessionDevice(var1);
      DeviceData var3 = deviceData(var2);
      if (var3 == null) {
         terminalFailure(var0, var1, "leisure device has no device data");
         return false;
      } else if (!var1.luaQueued) {
         String var6 = var1.activity == SafehouseLeisureSelector.Activity.WATCH_VHS
            ? "prepareVhs"
            : (var1.activity == SafehouseLeisureSelector.Activity.LISTEN_MUSIC ? "prepareMusic" : "prepareLive");
         boolean var5 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureDeviceAction", var0, var2, var6, var1.item(), Boolean.FALSE));
         if (!var5) {
            retryOrFail(var0, var1, "vanilla leisure-device action unavailable", SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE);
            return true;
         } else {
            beginLuaPhase(var1);
            setTask(var0, "LEISURE_PREPARING_DEVICE");
            return true;
         }
      } else {
         String var4 = luaStatus(var0);
         if (!"complete".equals(var4)) {
            if (luaFailedOrVanished(var0, var1, var4)) {
               retryOrFail(var0, var1, "leisure-device action failed", SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE);
            }

            return true;
         } else {
            var1.luaQueued = false;
            var1.turnedOnByNpc = !var1.wasDeviceOn && var3.getIsTurnedOn();
            var1.mediaInsertedByNpc = !var1.wasMediaPresent && var3.hasMedia();
            var1.startedMediaByNpc = !var1.wasMediaPlaying && var3.isPlayingMedia();
            if (usesInsertedMedia(var1.activity)) {
               var1.tapeInserted = var3.hasMedia();
               if (!var1.tapeInserted || !var3.isPlayingMedia()) {
                  retryOrFail(var0, var1, "recorded media did not start", SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE);
                  return true;
               }
            }

            var1.phase = activityStartPhase(var1);
            return true;
         }
      }
   }

   private static boolean tickMoveSeat(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var1.seat == null) {
         if (var1.activity == SafehouseLeisureSelector.Activity.REST) {
            GibberishBridge.emit(var0, "Safehouse|Safehouse has no usable couch or rest spot");
            terminalFailure(var0, var1, "rest requires an available seat");
            return false;
         } else {
            var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
            return true;
         }
      } else if (var1.seat.getSquare() != null && var1.seat.getObjectIndex() >= 0) {
         var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
         setTask(var0, "LEISURE_QUEUEING_SEAT");
         return true;
      } else {
         terminalFailure(var0, var1, "reserved seat disappeared");
         return false;
      }
   }

   private static boolean tickMoveStroll(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      NPCMoveTargets.Point var2 = var1.strollTarget;
      if (var2 == null) {
         terminalFailure(var0, var1, "stroll destination disappeared");
         return false;
      } else if (NPCMoveTargets.isAtPoint(var0, var2, 2.25F)) {
         return advanceStrollArrival(var0, var1);
      } else if (var1.pendingTask != null && !var1.pendingTask.isActive() && !settlePending(var0, var1, "stroll move")) {
         return true;
      } else if (var1.pendingTask != null) {
         return true;
      } else {
         NPCMoveTargets.Point var3 = NPCMoveTargets.resolveInteractionPoint(var0, var2.x, var2.y, (float)var2.z, true);
         if (var3 != null && NPCMoveTargets.isOnTargetTile(var0, var3.x, var3.y, var3.z)) {
            return advanceStrollArrival(var0, var1);
         } else {
            NPCTask var4 = leisureMove(var2, "safehouseLeisureStroll");
            if (!queuePending(var0, var1, var4)) {
               retryOrFail(var0, var1, "cannot reach leisure destination", SafehouseLeisureSystem.Phase.MOVE_STROLL);
            } else {
               setTask(var0, taskName(var1.activity));
            }

            return true;
         }
      }
   }

   private static boolean advanceStrollArrival(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      cancelExactPending(var0, var1);
      if (var1.activity == SafehouseLeisureSelector.Activity.OBSERVE_WINDOW) {
         var1.lingerUntilWorldHours = worldAgeHours() + randomMinutes(4, 7) / 60.0;
         var1.phase = SafehouseLeisureSystem.Phase.WINDOW_OBSERVATION;
         setTask(var0, taskName(var1.activity));
         return true;
      } else if (var1.activity != SafehouseLeisureSelector.Activity.SMOKE
         && var1.activity != SafehouseLeisureSelector.Activity.PLAN_MAP
         && var1.activity != SafehouseLeisureSelector.Activity.BATHE) {
         var1.lingerUntilWorldHours = worldAgeHours() + randomMinutes(3, 8) / 60.0;

         try {
            var0.setHeadLookAround(true);
            var0.setHeadLookAroundDirection(Rand.Next(-70, 71) / 100.0F, 0.0F);
         } catch (Throwable var3) {
         }

         var1.phase = SafehouseLeisureSystem.Phase.STROLL_PAUSE;
         setTask(var0, "LEISURE_LOOKING_AROUND");
         return true;
      } else {
         var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
         setTask(var0, taskName(var1.activity));
         return true;
      }
   }

   private static boolean tickStrollPause(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      setTask(var0, "LEISURE_LOOKING_AROUND");
      if (worldAgeHours() >= var1.lingerUntilWorldHours) {
         clearHeadLook(var0);
         var1.phase = SafehouseLeisureSystem.Phase.DONE;
      }

      return true;
   }

   private static boolean tickWindowObservation(IsoNPC var0, SafehouseLeisureSystem.Session var1, float var2) {
      IsoWindow var3 = var1.window;
      if (!validWindowTarget(var3, var1.strollTarget)) {
         clearHeadLook(var0);
         terminalFailure(var0, var1, "observation window disappeared");
         return false;
      } else {
         setTask(var0, taskName(var1.activity));
         updateWindowHeadLook(var0, var3, var2);
         if (worldAgeHours() >= var1.lingerUntilWorldHours) {
            clearHeadLook(var0);
            var1.phase = SafehouseLeisureSystem.Phase.DONE;
         }

         return true;
      }
   }

   private static boolean tickSecurityMove(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      SafehouseLeisureSystem.SecurityTarget var2;
      for (var2 = currentSecurityTarget(var1); var2 != null && !validSecurityAccess(var2.object); var2 = currentSecurityTarget(var1)) {
         advanceSecurityTarget(var1);
      }

      if (var2 == null) {
         clearPending(var1);
         var1.phase = SafehouseLeisureSystem.Phase.DONE;
         return true;
      } else if (NPCContainerAccess.canReachObject(var0, var2.object) || NPCMoveTargets.isAtPoint(var0, var2.point, 2.25F)) {
         cancelExactPending(var0, var1);
         var1.phase = SafehouseLeisureSystem.Phase.SECURITY_INSPECT;
         return true;
      } else if (!settlePending(var0, var1, "security inspection move")) {
         return true;
      } else {
         NPCTask var3 = leisureMove(var2.point, "safehouseLeisureSecurity");
         if (!queuePending(var0, var1, var3)) {
            if (++var1.securityTargetFailures >= 3) {
               advanceSecurityTarget(var1);
            } else {
               var1.nextRetryMs = System.currentTimeMillis() + 5000L;
            }
         } else {
            setTask(var0, taskName(var1.activity));
         }

         return true;
      }
   }

   private static boolean tickSecurityInspect(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      SafehouseLeisureSystem.SecurityTarget var2 = currentSecurityTarget(var1);
      if (var2 == null) {
         var1.phase = SafehouseLeisureSystem.Phase.DONE;
         return true;
      } else if (!validSecurityAccess(var2.object)) {
         advanceSecurityTarget(var1);
         return true;
      } else {
         if (!var1.securityTargetReported && isSecurityAccessOpen(var2.object)) {
            String var3 = var2.object instanceof IsoWindow ? "Safehouse|Exterior window found open" : "Safehouse|Exterior door found open";
            GibberishBridge.emit(var0, var3);
            var1.securityTargetReported = true;
         }

         if (!var1.luaQueued) {
            boolean var5 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureSecurityInspection", var0, var2.object));
            if (!var5) {
               if (++var1.securityTargetFailures >= 3) {
                  advanceSecurityTarget(var1);
               } else {
                  var1.nextRetryMs = System.currentTimeMillis() + 5000L;
                  var1.phase = SafehouseLeisureSystem.Phase.SECURITY_MOVE;
               }

               return true;
            } else {
               beginLuaPhase(var1);
               setTask(var0, taskName(var1.activity));
               return true;
            }
         } else {
            String var4 = luaStatus(var0);
            if ("complete".equals(var4)) {
               var1.luaQueued = false;
               DebugLog.log(
                  "[NPCFW] Security access inspected npc="
                     + var1.owner
                     + " object="
                     + var2.object.getClass().getSimpleName()
                     + " openAfter="
                     + isSecurityAccessOpen(var2.object)
               );
               advanceSecurityTarget(var1);
            } else if (luaFailedOrVanished(var0, var1, var4)) {
               var1.luaQueued = false;
               if (++var1.securityTargetFailures >= 3) {
                  advanceSecurityTarget(var1);
               } else {
                  var1.nextRetryMs = System.currentTimeMillis() + 5000L;
                  var1.phase = SafehouseLeisureSystem.Phase.SECURITY_MOVE;
               }
            }

            return true;
         }
      }
   }

   private static SafehouseLeisureSystem.SecurityTarget currentSecurityTarget(SafehouseLeisureSystem.Session var0) {
      return var0 != null && var0.securityRoute != null && var0.securityRouteIndex >= 0 && var0.securityRouteIndex < var0.securityRoute.size()
         ? var0.securityRoute.get(var0.securityRouteIndex)
         : null;
   }

   private static void advanceSecurityTarget(SafehouseLeisureSystem.Session var0) {
      if (var0 != null) {
         SafehouseLeisureSystem.SecurityTarget var1 = currentSecurityTarget(var0);
         if (var1 != null) {
            releaseKey(var1.object, var0.owner);
            var0.reservedResources.remove(var1.object);
         }

         clearPending(var0);
         var0.luaQueued = false;
         var0.securityTargetReported = false;
         var0.securityTargetFailures = 0;
         var0.nextRetryMs = 0L;
         var0.securityRouteIndex++;
         var0.phase = currentSecurityTarget(var0) != null ? SafehouseLeisureSystem.Phase.SECURITY_MOVE : SafehouseLeisureSystem.Phase.DONE;
      }
   }

   private static boolean tickQueueActivity(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var1.luaQueued) {
         var1.phase = SafehouseLeisureSystem.Phase.ACTIVITY;
         return true;
      } else if (hasBusyAction(var0)) {
         return true;
      } else if (var1.activity == SafehouseLeisureSelector.Activity.REST && !isUsableReservedSeat(var0, var1.seat, var1.owner)) {
         terminalFailure(var0, var1, "rest seat disappeared or became occupied before sitting");
         return false;
      } else if (var1.activity == SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION) {
         return tickQueueAmmunitionStep(var0, var1);
      } else if (var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE) {
         return tickQueueDeviceMaintenanceStep(var0, var1);
      } else {
         if (var1.seat != null) {
            try {
               var0.clearVariable("forceGetUp");
            } catch (Throwable var4) {
            }
         }

         boolean var2;
         switch (var1.activity) {
            case READ:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureRead", var0, var1.item(), var1.seat));
               break;
            case WATCH_TV:
            case WATCH_VHS:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureWatch", var0, var1.seat, (double)randomMinutes(14, 26), var1.television));
               break;
            case REST:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureRest", var0, var1.seat, (double)randomMinutes(8, 18)));
               break;
            case EXERCISE:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureExercise", var0, randomExercise(), (double)randomMinutes(10, 20)));
               break;
            case LISTEN_RADIO:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureAmbient", var0, "radio", (double)randomMinutes(18, 32), sessionDevice(var1)));
               break;
            case LISTEN_MUSIC:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureAmbient", var0, "music", (double)randomMinutes(24, 42), sessionDevice(var1)));
               break;
            case SMOKE:
               boolean var3 = ensureTemporaryProps(var1);
               if (!var3) {
                  GibberishBridge.emit(var0, "Leisure|No cigarettes or ignition source");
               }

               var2 = var3 && Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureSmoke", var0, var1.primaryProp, var1.secondaryProp));
               break;
            case WRITE_JOURNAL:
               var2 = ensureTemporaryProps(var1)
                  && Boolean.TRUE
                     .equals(
                        callLuaBoolean(
                           "NPCFW_queueLeisurePersonal", var0, "journal", (double)randomMinutes(45, 75), var1.primaryProp, var1.secondaryProp, var1.seat
                        )
                     );
               break;
            case PLAN_MAP:
               var2 = Boolean.TRUE
                  .equals(callLuaBoolean("NPCFW_queueLeisurePersonal", var0, "map", (double)randomMinutes(45, 75), var1.item(), null, var1.seat));
               break;
            case CHECK_WEAPON:
               var2 = Boolean.TRUE
                  .equals(callLuaBoolean("NPCFW_queueLeisureEquipmentInspection", var0, "weapon", (double)randomMinutes(5, 9), var1.equipmentItem));
               break;
            case CHECK_TOOL:
               var2 = Boolean.TRUE
                  .equals(callLuaBoolean("NPCFW_queueLeisureEquipmentInspection", var0, "tool", (double)randomMinutes(4, 8), var1.equipmentItem));
               break;
            case MANAGE_WET_CLOTHING:
               var2 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureWetClothing", var0, var1.wetClothing, var1.clothingReplacement));
               break;
            case BATHE:
               var2 = var1.waterSource != null
                  && SafehouseWaterSourceAccess.isAssigned(SafehouseManager.getInstance().getBaseForNPC(var0), var1.waterAssignment)
                  && SafehouseWaterSourceAccess.allows(var1.waterAssignment, SafehouseWaterSourceAccess.Usage.BATHING)
                  && SafehouseWaterSourceAccess.isUsableWaterSource(var1.waterSource)
                  && Boolean.TRUE
                     .equals(
                        callLuaBoolean(
                           var1.directMode.equals("wash_clothes") ? "NPCFW_queueLeisureWashClothes" : "NPCFW_queueLeisureBath",
                           var0,
                           var1.waterSource,
                           var1.directMode.equals("wash_clothes") ? var1.equipmentItem : 0.3F
                        )
                     );
               break;
            default:
               var2 = false;
         }

         if (!var2) {
            retryOrFail(var0, var1, "vanilla leisure action unavailable", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
            return true;
         } else {
            beginLuaPhase(var1);
            var1.phase = SafehouseLeisureSystem.Phase.ACTIVITY;
            setTask(var0, taskName(var1.activity));
            return true;
         }
      }
   }

   private static boolean tickActivity(IsoNPC var0, SafehouseLeisureSystem.Session var1, float var2) {
      if (var1.activity == SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION) {
         return tickAmmunitionStep(var0, var1);
      } else if (var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE) {
         return tickDeviceMaintenanceStep(var0, var1);
      } else {
         setTask(var0, taskName(var1.activity));
         if (var1.activity == SafehouseLeisureSelector.Activity.WATCH_TV || var1.activity == SafehouseLeisureSelector.Activity.WATCH_VHS) {
            updateTelevisionHeadLook(var0, var1.television, var2);
         } else if (var1.activity == SafehouseLeisureSelector.Activity.LISTEN_RADIO || var1.activity == SafehouseLeisureSelector.Activity.LISTEN_MUSIC) {
            updateDeviceHeadLook(var0, sessionDevice(var1), var2);
         }

         String var3 = luaStatus(var0);
         if (!"complete".equals(var3)) {
            if (luaFailedOrVanished(var0, var1, var3)) {
               var0.clearTimedActionPathMovement();
               clearHeadLook(var0);
               var1.luaQueued = false;
               if (var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING) {
                  terminalFailure(var0, var1, "wet-clothing action was interrupted before completion");
                  return false;
               }

               if (var1.seat != null && !var0.isSittingOnFurniture() && !ownsSeatTransition(var0, var1) && retryDifferentSeat(var0, var1)) {
                  return true;
               }

               var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
            }

            return true;
         } else {
            var1.luaQueued = false;
            if (var1.activity == SafehouseLeisureSelector.Activity.CHECK_WEAPON || var1.activity == SafehouseLeisureSelector.Activity.CHECK_TOOL) {
               logEquipmentInspection(var1);
            }

            if (var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING) {
               settleWetClothingState(var0, var1);
               chooseUpkeepReturnItem(var0, var1);
            }

            var0.clearTimedActionPathMovement();
            if (var1.seat != null && (var0.isSittingOnFurniture() || ownsSeatTransition(var0, var1))) {
               try {
                  var0.clearVariable("forceGetUp");
               } catch (Throwable var5) {
               }

               var1.seatRetries = 0;
               var1.seatSettleDeadlineMs = System.currentTimeMillis() + 3000L;
               var1.lingerUntilWorldHours = worldAgeHours() + randomMinutes(4, 10) / 60.0;
               var1.phase = SafehouseLeisureSystem.Phase.SEATED_LINGER;
            } else if (var1.seat != null) {
               if (retrySeatSit(var0, var1)) {
                  return true;
               }

               clearHeadLook(var0);
               var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
            } else {
               clearHeadLook(var0);
               var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
            }

            return true;
         }
      }
   }

   private static boolean tickQueueAmmunitionStep(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 == null || var1 == null || var1.firearm == null || !SafehouseEquipmentReadiness.isInventoryOwned(var0, var1.firearm)) {
         terminalFailure(var0, var1, "selected firearm disappeared before ammunition preparation");
         return false;
      } else if (var1.ammoSteps >= 12) {
         terminalFailure(var0, var1, "ammunition preparation exceeded its bounded action count");
         return false;
      } else {
         SafehouseEquipmentReadiness.AmmoPlan var2 = SafehouseEquipmentReadiness.nextAmmoPlan(var0, var1.firearm);
         if (var2 == null) {
            DebugLog.log("[NPCFW] Ammunition preparation complete npc=" + var1.owner + " weapon=" + var1.firearm.getFullType() + " steps=" + var1.ammoSteps);
            var1.phase = SafehouseLeisureSystem.Phase.DONE;
            return true;
         } else {
            InventoryItem var3 = var2.item;
            if (var3 != null && SafehouseEquipmentReadiness.isInventoryOwned(var0, var3)) {
               synchronized (SafehouseLeisureSystem.class) {
                  if (!reserveSessionResource(var1, var3, SafehouseLeisureSystem.ResourceKind.ITEM, System.currentTimeMillis())) {
                     retryOrFail(var0, var1, "ammunition target is already reserved", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
                     return true;
                  }
               }

               rememberOriginalItemContainer(var1, var3);
               var1.ammoAction = var2.action;
               var1.ammoTarget = var3;
               var1.ammoStartRounds = Math.max(0, var3.getCurrentAmmoCount());
               var1.ammoStartContainsClip = var1.firearm.isContainsClip();
               var1.ammoStartChambered = var1.firearm.isRoundChambered();
               var1.ammoStepInventory = inventoryIdentitySet(var0);
               if (var2.action == SafehouseEquipmentReadiness.AmmoAction.TOP_UP_WEAPON) {
                  equipFirearmForAmmoAction(var0, var1);
               }

               boolean var7 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureAmmoAction", var0, var2.action.luaMode, var3));
               if (!var7) {
                  releaseAmmoTarget(var1);
                  retryOrFail(var0, var1, "vanilla ammunition action unavailable", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
                  return true;
               } else {
                  var1.ammoSteps++;
                  beginLuaPhase(var1);
                  var1.phase = SafehouseLeisureSystem.Phase.ACTIVITY;
                  setTask(var0, taskName(var1.activity));
                  DebugLog.log("[NPCFW] Ammunition preparation npc=" + var1.owner + " action=" + var2.action.name() + " item=" + var3.getFullType());
                  return true;
               }
            } else {
               terminalFailure(var0, var1, "ammunition target disappeared before its vanilla action");
               return false;
            }
         }
      }
   }

   private static boolean tickAmmunitionStep(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      setTask(var0, taskName(var1.activity));
      String var2 = luaStatus(var0);
      if ("complete".equals(var2)) {
         var1.luaQueued = false;
         rememberGeneratedAmmunition(var0, var1);
         boolean var4 = ammunitionStepProgressed(var1);
         releaseAmmoTarget(var1);
         if (!var4) {
            if (++var1.ammoNoProgress >= 3) {
               terminalFailure(var0, var1, "vanilla ammunition action made no item progress");
               return false;
            }

            var1.nextRetryMs = System.currentTimeMillis() + 5000L;
         } else {
            var1.ammoNoProgress = 0;
         }

         var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
         return true;
      } else {
         if (luaFailedOrVanished(var0, var1, var2)) {
            var1.luaQueued = false;
            rememberGeneratedAmmunition(var0, var1);
            boolean var3 = ammunitionStepProgressed(var1);
            releaseAmmoTarget(var1);
            if (!var3 && ++var1.ammoNoProgress >= 3) {
               terminalFailure(var0, var1, "vanilla ammunition action repeatedly failed");
               return false;
            }

            if (var3) {
               var1.ammoNoProgress = 0;
            }

            var1.nextRetryMs = System.currentTimeMillis() + 5000L;
            var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
         }

         return true;
      }
   }

   private static boolean tickQueueDeviceMaintenanceStep(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.deviceItem != null && SafehouseEquipmentReadiness.isInventoryOwned(var0, var1.deviceItem)) {
         SafehouseResidentUpkeep.DevicePlan var2 = var1.devicePlan;
         if (var2 == null) {
            terminalFailure(var0, var1, "device maintenance plan disappeared");
            return false;
         } else {
            rememberOriginalItemContainer(var1, var1.deviceItem);
            if (var1.replacementBattery != null) {
               rememberOriginalItemContainer(var1, var1.replacementBattery);
            }

            if (var2.kind == SafehouseResidentUpkeep.DeviceKind.RADIO) {
               if (var1.deviceMaintenanceDone) {
                  chooseUpkeepReturnItem(var0, var1);
                  var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
                  return true;
               } else {
                  boolean var3 = Boolean.TRUE
                     .equals(
                        callLuaBoolean("NPCFW_queueLeisureRadioMaintenance", var0, var1.deviceItem, var1.replacementBattery, var2.turnOff, var2.replaceBattery)
                     );
                  if (!var3) {
                     retryOrFail(var0, var1, "vanilla radio maintenance action unavailable", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
                     return true;
                  } else {
                     var1.deviceStepMode = "radio";
                     beginLuaPhase(var1);
                     var1.phase = SafehouseLeisureSystem.Phase.ACTIVITY;
                     setTask(var0, taskName(var1.activity));
                     return true;
                  }
               }
            } else if (!var2.turnOff || var1.deviceTurnOffDone) {
               var1.deviceTurnOffDone = true;
               if (var2.replaceBattery && !var1.deviceBatteryRemoved) {
                  if (var1.deviceItem.getCurrentUsesFloat() <= 0.0F) {
                     var1.deviceBatteryRemoved = true;
                     return tickQueueDeviceMaintenanceStep(var0, var1);
                  } else {
                     return queueFlashlightStep(var0, var1, "removeBattery");
                  }
               } else if (var2.replaceBattery && !var1.deviceBatteryInserted) {
                  return queueFlashlightStep(var0, var1, "insertBattery");
               } else {
                  var1.deviceMaintenanceDone = true;
                  chooseUpkeepReturnItem(var0, var1);
                  var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
                  return true;
               }
            } else if (!var1.deviceItem.isActivated()) {
               var1.deviceTurnOffDone = true;
               return tickQueueDeviceMaintenanceStep(var0, var1);
            } else {
               return queueFlashlightStep(var0, var1, "turnOff");
            }
         }
      } else {
         terminalFailure(var0, var1, "carried device disappeared before maintenance");
         return false;
      }
   }

   private static boolean queueFlashlightStep(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2) {
      boolean var3 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureFlashlightStep", var0, var1.deviceItem, var1.replacementBattery, var2));
      if (!var3) {
         retryOrFail(var0, var1, "vanilla flashlight battery recipe unavailable", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
         return true;
      } else {
         var1.deviceStepMode = var2;
         beginLuaPhase(var1);
         var1.phase = SafehouseLeisureSystem.Phase.ACTIVITY;
         setTask(var0, taskName(var1.activity));
         return true;
      }
   }

   private static boolean tickDeviceMaintenanceStep(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      setTask(var0, taskName(var1.activity));
      String var2 = luaStatus(var0);
      if (!"complete".equals(var2)) {
         if (luaFailedOrVanished(var0, var1, var2)) {
            var1.luaQueued = false;
            rememberGeneratedBattery(var0, var1);
            var1.deviceStepMode = null;
            retryOrFail(var0, var1, "device maintenance action failed", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
         }

         return true;
      } else {
         var1.luaQueued = false;
         String var3 = var1.deviceStepMode;
         rememberGeneratedBattery(var0, var1);
         if ("turnOff".equals(var3)) {
            var1.deviceTurnOffDone = !var1.deviceItem.isActivated();
         } else if ("removeBattery".equals(var3)) {
            var1.deviceBatteryRemoved = var1.deviceItem.getCurrentUsesFloat() <= 0.0F;
         } else if ("insertBattery".equals(var3)) {
            var1.deviceBatteryInserted = var1.deviceItem.getCurrentUsesFloat() > 0.1F;
         } else if ("radio".equals(var3)) {
            DeviceData var4 = var1.devicePlan != null && var1.devicePlan.kind == SafehouseResidentUpkeep.DeviceKind.RADIO
               ? ((Radio)var1.deviceItem).getDeviceData()
               : null;
            boolean var5 = !var1.devicePlan.turnOff || var4 != null && !var4.getIsTurnedOn();
            boolean var6 = !var1.devicePlan.replaceBattery || var4 != null && var4.getHasBattery() && var4.getPower() > 0.1F;
            var1.deviceMaintenanceDone = var5 && var6;
         }

         var1.deviceStepMode = null;
         if ((!"turnOff".equals(var3) || var1.deviceTurnOffDone)
            && (!"removeBattery".equals(var3) || var1.deviceBatteryRemoved)
            && (!"insertBattery".equals(var3) || var1.deviceBatteryInserted)
            && (!"radio".equals(var3) || var1.deviceMaintenanceDone)) {
            var1.attempts = 0;
            var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
         } else {
            retryOrFail(var0, var1, "device maintenance action made no state progress", SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY);
         }

         return true;
      }
   }

   private static boolean ammunitionStepProgressed(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.ammoAction != null && var0.ammoTarget != null) {
         int var1 = Math.max(0, var0.ammoTarget.getCurrentAmmoCount());
         switch (var0.ammoAction) {
            case LOAD_MAGAZINE:
               return var1 > var0.ammoStartRounds;
            case UNLOAD_MAGAZINE:
               return var1 < var0.ammoStartRounds;
            case TOP_UP_WEAPON:
               return var1 > var0.ammoStartRounds
                  || var0.firearm.isContainsClip() != var0.ammoStartContainsClip
                  || var0.firearm.isRoundChambered() != var0.ammoStartChambered;
            default:
               return false;
         }
      } else {
         return false;
      }
   }

   private static void releaseAmmoTarget(SafehouseLeisureSystem.Session var0) {
      if (var0 != null) {
         InventoryItem var1 = var0.ammoTarget;
         if (var1 != null && var1 != var0.equipmentItem) {
            releaseKey(var1, var0.owner);
            var0.reservedResources.remove(var1);
         }

         var0.ammoTarget = null;
         var0.ammoAction = null;
         var0.ammoStepInventory = null;
      }
   }

   private static void logEquipmentInspection(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.equipmentItem != null) {
         InventoryItem var1 = var0.equipmentItem;
         if (var0.activity == SafehouseLeisureSelector.Activity.CHECK_WEAPON && var1 instanceof HandWeapon) {
            HandWeapon var2 = (HandWeapon)var1;
            DebugLog.log(
               "[NPCFW] Weapon readiness checked npc="
                  + var0.owner
                  + " item="
                  + var1.getFullType()
                  + " condition="
                  + var1.getCondition()
                  + "/"
                  + var1.getConditionMax()
                  + " attachments="
                  + SafehouseEquipmentReadiness.attachmentCount(var2)
                  + " ranged="
                  + var2.isRanged()
                  + " ammo="
                  + var2.getCurrentAmmoCount()
                  + "/"
                  + var2.getMaxAmmo()
                  + " clip="
                  + var2.isContainsClip()
                  + " chambered="
                  + var2.isRoundChambered()
                  + " jammed="
                  + var2.isJammed()
            );
         } else {
            DebugLog.log(
               "[NPCFW] Tool readiness checked npc="
                  + var0.owner
                  + " item="
                  + var1.getFullType()
                  + " condition="
                  + var1.getCondition()
                  + "/"
                  + var1.getConditionMax()
                  + " returningBorrowed="
                  + (var0.returnStorage != null)
            );
         }
      }
   }

   private static boolean tickSeatedLinger(IsoNPC var0, SafehouseLeisureSystem.Session var1, float var2) {
      if (var1.seat == null || var1.seat.getSquare() == null || var1.seat.getObjectIndex() < 0) {
         clearHeadLook(var0);
         var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
         return true;
      } else if (!var0.isSittingOnFurniture()) {
         if (ownsSeatTransition(var0, var1) && System.currentTimeMillis() <= var1.seatSettleDeadlineMs) {
            try {
               var0.clearVariable("forceGetUp");
            } catch (Throwable var4) {
            }

            setTask(var0, taskName(var1.activity));
            return true;
         } else {
            clearHeadLook(var0);
            var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
            return true;
         }
      } else {
         var1.seatSettleDeadlineMs = 0L;

         try {
            var0.clearVariable("forceGetUp");
         } catch (Throwable var5) {
         }

         setTask(var0, taskName(var1.activity));
         if (var1.activity == SafehouseLeisureSelector.Activity.WATCH_TV || var1.activity == SafehouseLeisureSelector.Activity.WATCH_VHS) {
            updateTelevisionHeadLook(var0, var1.television, var2);
         }

         if (worldAgeHours() >= var1.lingerUntilWorldHours) {
            if (canContinueSeated(var0, var1) && var1.continuityCycles < 4) {
               var1.continuityCycles++;
               var1.lingerUntilWorldHours = worldAgeHours() + randomMinutes(7, 16) / 60.0;
               setTask(var0, taskName(var1.activity));
               return true;
            }

            clearHeadLook(var0);
            var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
         }

         return true;
      }
   }

   private static boolean canContinueSeated(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 == null || var1 == null || var1.seat == null || var1.borrowedItem != null || isCarried(var0, var1.item()) || var1.tapeInserted) {
         return false;
      } else if (var1.activity != SafehouseLeisureSelector.Activity.REST && var1.activity != SafehouseLeisureSelector.Activity.WATCH_TV) {
         return false;
      } else {
         return NPCManager.isBaseResident(var0) && !var0.isDead() && !var0.isAsleep() && var0.getVehicle() == null
            ? stat(var0, CharacterStat.PANIC) < 0.35F
            : false;
      }
   }

   private static boolean ownsSeatTransition(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.seat != null) {
         try {
            return var0.getSitOnFurnitureObject() == var1.seat;
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean retrySeatSit(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 == null || var1 == null || var1.seat == null) {
         return false;
      } else if (var1.seat.getSquare() != null && var1.seat.getObjectIndex() >= 0) {
         if (++var1.seatRetries > 2) {
            DebugLog.log("[NPCFW] seat sit gave up after retries npc=" + var1.owner + " activity=" + var1.activity);
            return false;
         } else {
            try {
               var0.clearVariable("forceGetUp");
            } catch (Throwable var3) {
            }

            var1.luaQueued = false;
            var1.nextRetryMs = System.currentTimeMillis() + 5000L;
            var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
            DebugLog.log("[NPCFW] re-queueing seat sit npc=" + var1.owner + " activity=" + var1.activity + " attempt=" + var1.seatRetries);
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean retryDifferentSeat(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.seat != null && ++var1.seatRetries <= 2) {
         IsoObject var2 = var1.seat;
         var1.failedSeats.add(var2);
         synchronized (SafehouseLeisureSystem.class) {
            releaseKey(var2, var1.owner);
            var1.reservedResources.remove(var2);
         }

         FactionBase var13 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var13 == null) {
            return false;
         } else {
            SafehouseLeisureIndex.Snapshot var4 = SafehouseLeisureIndex.snapshot(var13);
            ArrayList<IsoObject> var5 = freeSeats(var0, var4.seats, null);
            var5.removeIf(var1.failedSeats::contains);
            IsoObject var6 = null;
            if (var1.television != null) {
               for (SafehouseLeisureSystem.TvSeat var8 : televisionSeatPairs(var0, var4, var5, null, null, var1.television)) {
                  if (var8.television == var1.television) {
                     var6 = var8.seat;
                     break;
                  }
               }
            } else {
               var6 = bestSeat(var0, var5, null);
            }

            if (var6 == null) {
               return false;
            } else {
               synchronized (SafehouseLeisureSystem.class) {
                  if (!reserveSessionResource(var1, var6, SafehouseLeisureSystem.ResourceKind.FURNITURE, System.currentTimeMillis())) {
                     return false;
                  }
               }

               var1.seat = var6;
               var1.nextRetryMs = System.currentTimeMillis() + 5000L;
               var1.phase = SafehouseLeisureSystem.Phase.MOVE_SEAT;

               try {
                  var0.clearVariable("forceGetUp");
               } catch (Throwable var10) {
               }

               DebugLog.log("[NPCFW] Vanilla seat path failed; trying another seat npc=" + var1.owner + " attempt=" + var1.seatRetries);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tickGetUp(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      clearHeadLook(var0);
      if (!var0.isSittingOnFurniture() && !var0.isSitOnGround()) {
         var1.luaQueued = false;
         afterGetUp(var0, var1);
         return true;
      } else if (!var1.luaQueued) {
         if (!Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureGetUp", var0))) {
            try {
               var0.setVariable("forceGetUp", true);
            } catch (Throwable var3) {
            }

            if (!var1.getUpForcedAtMs) {
               var1.getUpForcedAtMs = true;
               var1.getUpDeadlineMs = System.currentTimeMillis() + 3000L;
               return true;
            } else if (System.currentTimeMillis() < var1.getUpDeadlineMs) {
               return true;
            } else {
               callLuaBoolean("NPCFW_cancelLeisureActions", var0);
               var1.luaQueued = false;
               var1.getUpForcedAtMs = false;
               return true;
            }
         } else {
            beginLuaPhase(var1);
            setTask(var0, "LEISURE_GETTING_UP");
            return true;
         }
      } else {
         String var2 = luaStatus(var0);
         if ("complete".equals(var2) || luaFailedOrVanished(var0, var1, var2)) {
            var1.luaQueued = false;
            afterGetUp(var0, var1);
         }

         return true;
      }
   }

   private static void afterGetUp(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      releaseKey(var1.seat, var1.owner);
      var1.seat = null;
      var1.seatRetries = 0;
      var1.getUpForcedAtMs = false;
      var1.getUpDeadlineMs = 0L;
      if (!usesInsertedMedia(var1.activity)
         || !var1.mediaInsertedByNpc && !var1.startedMediaByNpc && (var1.borrowedItem == null || !deviceHasMedia(sessionDevice(var1)))) {
         if (var1.turnedOnByNpc) {
            if (!transferPowerResponsibility(var1)) {
               var1.phase = SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP;
               return;
            }

            var1.turnedOnByNpc = false;
         }

         var1.phase = upkeepReturnItem(var1) == null && var1.borrowedItem == null && !isCarried(var0, var1.item())
            ? SafehouseLeisureSystem.Phase.DONE
            : SafehouseLeisureSystem.Phase.MOVE_RETURN;
      } else {
         var1.phase = SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP;
      }
   }

   private static boolean tickCleanupDevice(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      IsoWaveSignal var2 = sessionDevice(var1);
      if (!var1.luaQueued) {
         String var5 = var1.activity == SafehouseLeisureSelector.Activity.WATCH_VHS
            ? "cleanupVhs"
            : (var1.activity == SafehouseLeisureSelector.Activity.LISTEN_MUSIC ? "cleanupMusic" : "cleanupLive");
         boolean var4 = Boolean.TRUE
            .equals(
               callLuaBoolean(
                  "NPCFW_queueLeisureDeviceAction", var0, var2, var5, var1.item(), var1.turnedOnByNpc, var1.mediaInsertedByNpc, var1.startedMediaByNpc
               )
            );
         if (!var4) {
            if (++var1.attempts >= 3) {
               recoverTapeFromDevice(var0, var1);
               turnOffOwnedTelevision(var1);
               var1.phase = SafehouseLeisureSystem.Phase.MOVE_RETURN;
            } else {
               var1.nextRetryMs = System.currentTimeMillis() + 5000L;
               var1.phase = SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP;
            }

            return true;
         } else {
            beginLuaPhase(var1);
            setTask(var0, "LEISURE_CLEANING_DEVICE");
            return true;
         }
      } else {
         String var3 = luaStatus(var0);
         if (!"complete".equals(var3)) {
            if (luaFailedOrVanished(var0, var1, var3)) {
               var1.luaQueued = false;
               if (++var1.attempts >= 3) {
                  recoverTapeFromDevice(var0, var1);
                  turnOffOwnedTelevision(var1);
                  var1.phase = SafehouseLeisureSystem.Phase.MOVE_RETURN;
               } else {
                  var1.phase = SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP;
               }
            }

            return true;
         } else {
            var1.luaQueued = false;
            var1.tapeInserted = false;
            var1.mediaInsertedByNpc = false;
            var1.startedMediaByNpc = false;
            var1.turnedOnByNpc = false;
            releaseKey(var2, var1.owner);
            var1.phase = var1.borrowedItem == null && !isCarried(var0, var1.item())
               ? SafehouseLeisureSystem.Phase.DONE
               : SafehouseLeisureSystem.Phase.MOVE_RETURN;
            return true;
         }
      }
   }

   private static boolean tickMoveReturn(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      InventoryItem var2 = upkeepReturnItem(var1);
      if (var2 == null) {
         var1.phase = SafehouseLeisureSystem.Phase.DONE;
         return true;
      } else {
         ItemContainer var3 = sourceContainer(var1);
         if (var3 != null && var2.getContainer() == var3) {
            var1.phase = SafehouseLeisureSystem.Phase.DONE;
            return true;
         } else if (!isCarried(var0, var2)) {
            if (usesInsertedMedia(var1.activity) && var1.mediaInsertedByNpc && deviceHasMedia(sessionDevice(var1))) {
               var1.phase = SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP;
            } else {
               var1.phase = SafehouseLeisureSystem.Phase.DONE;
            }

            return true;
         } else {
            FactionBase.StorageAssignment var4 = returnStorage(var0, var1);
            if (var4 == null) {
               var1.nextRetryMs = System.currentTimeMillis() + 5000L;
               setTask(var0, "LEISURE_RETURN_PENDING");
               return false;
            } else {
               var1.returnStorage = var4;
               ItemContainer var5 = SafehouseStorageAccess.resolveStorage(var4);
               if (var5 != null && NPCContainerAccess.canReachContainer(var0, var5)) {
                  clearPending(var1);
                  var1.phase = SafehouseLeisureSystem.Phase.RETURN_ITEM;
                  return true;
               } else if (!settlePending(var0, var1, "return move")) {
                  return true;
               } else {
                  NPCMoveTargets.Point var6 = SafehouseStorageAccess.reachableStoragePoint(var0, var4);
                  if (var6 != null && queuePending(var0, var1, leisureMove(var6, "safehouseLeisureReturn"))) {
                     setTask(var0, "LEISURE_RETURNING_ITEM");
                  } else {
                     var1.nextRetryMs = System.currentTimeMillis() + 5000L;
                     setTask(var0, "LEISURE_RETURN_PENDING");
                  }

                  return true;
               }
            }
         }
      }
   }

   private static boolean tickReturnItem(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      InventoryItem var2 = upkeepReturnItem(var1);
      ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.returnStorage);
      if (var3 != null && var2 != null && var2.getContainer() == var3) {
         SafehouseFoodSystem.clearUsedReturnItem(var2);
         if (var1.activity == SafehouseLeisureSelector.Activity.CHECK_TOOL) {
            SafehouseEquipmentReadiness.clearBorrowedToolOrigin(var2);
         }

         SafehouseLeisureIndex.invalidate();
         var1.phase = SafehouseLeisureSystem.Phase.DONE;
         clearPending(var1);
         return true;
      } else if (!settlePending(var0, var1, "return transfer")) {
         return true;
      } else if (!isCarried(var0, var2)) {
         var1.phase = SafehouseLeisureSystem.Phase.DONE;
         return true;
      } else if (var3 != null
         && SafehouseStorageAccess.acceptsItem(var1.returnStorage, var2)
         && NPCContainerAccess.canReachContainer(var0, var3)
         && SafehouseStorageAccess.storageCanAccept(var3, var2, var0)) {
         queuePending(var0, var1, NPCItemTransferExecutor.requireAssignedStorage(NPCItemTransferExecutor.storeInContainer(var2, var3)));
         setTask(var0, "LEISURE_RETURNING_ITEM");
         return true;
      } else {
         var1.phase = SafehouseLeisureSystem.Phase.MOVE_RETURN;
         var1.nextRetryMs = System.currentTimeMillis() + 5000L;
         return false;
      }
   }

   private static SafehouseLeisureSystem.Session selectSession(IsoNPC var0) {
      return selectSession(var0, null);
   }

   private static SafehouseLeisureSystem.Session selectSession(IsoNPC var0, SafehouseLeisureSystem.LeisureIntent var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var2 == null) {
         return null;
      } else {
         SafehouseLeisureIndex.Snapshot var3 = SafehouseLeisureIndex.snapshot(var2);
         ArrayList var4 = new ArrayList();

         for (SafehouseLeisureIndex.StoredItem var6 : var3.readables) {
            if (var6.isStillStored()
               && isReservationAvailable(var6.item, ownerKey(var0))
               && Boolean.TRUE.equals(callLuaBoolean("NPCFW_canLeisureRead", var0, var6.item))) {
               var4.add(var6);
            }
         }

         ArrayList<IsoObject> var43 = freeSeats(var0, var3.seats, var1 != null ? var1.preferredSeat : null);
         ArrayList var44 = televisionSeatPairs(
            var0, var3, var43, null, var1 != null ? var1.preferredSeat : null, var1 != null ? var1.preferredTelevision : null
         );
         ArrayList var7 = new ArrayList();

         for (SafehouseLeisureIndex.StoredItem var9 : var3.tapes) {
            if (var9.isStillStored() && isReservationAvailable(var9.item, ownerKey(var0))) {
               for (SafehouseLeisureSystem.TvSeat var11 : televisionSeatPairs(
                  var0, var3, var43, var9.item, var1 != null ? var1.preferredSeat : null, var1 != null ? var1.preferredTelevision : null
               )) {
                  if (isReservationAvailable(var11.television, ownerKey(var0))) {
                     var7.add(new SafehouseLeisureSystem.TapePair(var9, var11));
                  }
               }
            }
         }

         ArrayList var45 = availableStoredItems(var3.maps, ownerKey(var0));
         ArrayList var46 = usableRadios(var0, var3.radios, var1 != null ? var1.preferredRadio : null);
         ArrayList var47 = liveRadioTargets(var46);
         ArrayList var48 = musicChoices(var0, var46, var3.musicMedia, var1 != null ? var1.item : null, var1 != null ? var1.preferredRadio : null);
         ArrayList var12 = windowTargets(var0, var3.windows, var1 != null ? var1.preferredWindow : null);
         NPCMoveTargets.Point var13 = selectStrollPoint(var0, var2);
         NPCMoveTargets.Point var14 = selectPersonalStandingPoint(var0, var2);
         HandWeapon var15 = var1 != null && var1.item != null
            ? (var1.item instanceof HandWeapon ? (HandWeapon)var1.item : null)
            : SafehouseEquipmentReadiness.selectInspectionWeapon(var0);
         HandWeapon var16 = var1 != null && var1.item != null
            ? (
               var1.item instanceof HandWeapon
                     && ((HandWeapon)var1.item).isRanged()
                     && SafehouseEquipmentReadiness.nextAmmoPlan(var0, (HandWeapon)var1.item) != null
                  ? (HandWeapon)var1.item
                  : null
            )
            : SafehouseEquipmentReadiness.selectAmmoWeapon(var0);
         InventoryItem var17 = var1 != null && var1.item != null
            ? (SafehouseToolRole.storageRoleFor(var1.item) != null ? var1.item : null)
            : SafehouseEquipmentReadiness.selectAssignedTool(var0);
         String var18 = ownerKey(var0);
         double var19 = worldAgeHours();
         SafehouseResidentUpkeep.WetClothingPlan var21 = SafehouseResidentUpkeep.selectWetClothing(
            var0, availableStoredItems(var3.clothing, var18), var3x -> wetItemCoolingDown(var18, var3x, var19)
         );
         SafehouseResidentUpkeep.DevicePlan var22 = SafehouseResidentUpkeep.selectDevice(
            var0, availableStoredItems(var3.batteries, var18), var1 != null ? var1.item : null
         );
         ArrayList var23 = selectSecurityRoute(var0, var3.exteriorAccess);
         SafehouseLeisureSystem.BathPlan var24 = selectBathPlan(var0, var2, var18, var1 != null && var1.activity == SafehouseLeisureSelector.Activity.BATHE);
         float var25 = stat(var0, CharacterStat.BOREDOM);
         float var26 = stat(var0, CharacterStat.UNHAPPINESS);
         float var27 = stat(var0, CharacterStat.STRESS);
         float var28 = stat(var0, CharacterStat.FATIGUE);
         float var29 = stat(var0, CharacterStat.ENDURANCE);
         float var30 = stat(var0, CharacterStat.PAIN);
         float var31 = stat(var0, CharacterStat.HUNGER);
         float var32 = stat(var0, CharacterStat.THIRST);
         float var33 = stat(var0, CharacterStat.PANIC);
         if (!(var33 > 0.58F) && !(var28 > 0.92F)) {
            SafehouseLeisureSelector.Weights var34 = SafehouseLeisureSelector.weights(
               var25,
               var26,
               var27,
               var28,
               var29,
               var30,
               var31,
               var32,
               !var4.isEmpty(),
               !var44.isEmpty(),
               !var7.isEmpty(),
               !var43.isEmpty(),
               var0.getPrimaryHandItem() == null && var0.getSecondaryHandItem() == null
            );
            var34 = SafehouseLeisureSelector.withStroll(var34, var13 != null ? 0.8F + var25 * 1.2F + var27 * 0.45F : 0.0F);
            boolean var35 = var0.getPrimaryHandItem() == null && var0.getSecondaryHandItem() == null;
            boolean var36 = hasTrait(var0, CharacterTrait.SMOKER);
            boolean var37 = !hasTrait(var0, CharacterTrait.ILLITERATE);
            float var38 = weatherObservationInterest();
            var34 = SafehouseLeisureSelector.withSmartActivities(
               var34,
               !var47.isEmpty() ? 0.52F + var25 * 1.25F + var27 * 0.5F : 0.0F,
               !var48.isEmpty() ? 0.62F + var25 * 1.55F + var26 * 0.85F + var27 * 0.55F : 0.0F,
               var36 && var35 && var14 != null ? 0.18F + var27 * 1.75F + var25 * 0.35F : 0.0F,
               !var12.isEmpty() ? 0.4F + var25 * 0.65F + var38 : 0.0F,
               var37 && var35 && !var43.isEmpty() ? 0.34F + var26 * 1.2F + var27 * 1.05F + var25 * 0.45F : 0.0F,
               !var35 || var45.isEmpty() || var43.isEmpty() && var14 == null ? 0.0F : 0.28F + var25 * 0.65F
            );
            var34 = SafehouseLeisureSelector.withEquipmentReadiness(
               var34, var15 != null ? 0.22F + var27 * 0.12F : 0.0F, var16 != null ? 1.1F : 0.0F, var17 != null ? 0.2F : 0.0F
            );
            var34 = SafehouseLeisureSelector.withResidentUpkeep(
               var34, var21 != null ? 2.35F : 0.0F, var22 != null ? 1.55F : 0.0F, !var23.isEmpty() ? 0.36F : 0.0F
            );
            var34 = SafehouseLeisureSelector.withBathing(var34, var24 != null ? 2.65F + var24.soilScore * 0.18F : 0.0F);
            var34 = SafehouseLeisureSelector.forTimeOfDay(var34, timeOfDay());
            var34 = applyActivityCooldowns(var34, ownerKey(var0), worldAgeHours());
            synchronized (SafehouseLeisureSystem.class) {
               var34 = SafehouseLeisureSelector.without(var34, LAST_COMPLETED.get(var0));
            }

            SafehouseLeisureSelector.Activity var57 = var1 != null ? var1.activity : SafehouseLeisureSelector.choose(var34, randomUnit());
            if (var57 == null) {
               return null;
            } else if (!activityAvailable(
               var57,
               var4,
               var44,
               var7,
               var45,
               var47,
               var48,
               var12,
               var43,
               var13 != null,
               var14 != null,
               var36,
               var37,
               var0,
               var15,
               var16,
               var17,
               var21,
               var22,
               var23,
               var24
            )) {
               return null;
            } else {
               SafehouseLeisureSystem.Session var40 = new SafehouseLeisureSystem.Session(var0, var57);
               switch (var57) {
                  case READ:
                     var40.itemRef = preferredStoredItem(var4, var1 != null ? var1.item : null);
                     var40.seat = bestSeat(var0, var43, var1 != null ? var1.preferredSeat : null);
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_SOURCE;
                     break;
                  case WATCH_TV:
                     SafehouseLeisureSystem.TvSeat var60 = bestPair(var44);
                     if (var60 == null) {
                        return null;
                     }

                     var40.television = var60.television;
                     var40.seat = var60.seat;
                     var40.wasTvOn = deviceIsOn(var40.television);
                     var40.wasDeviceOn = var40.wasTvOn;
                     var40.phase = var40.wasTvOn ? activityStartPhase(var40) : SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE;
                     break;
                  case WATCH_VHS:
                     SafehouseLeisureSystem.TapePair var59 = preferredTapePair(var7, var1 != null ? var1.item : null);
                     if (var59 == null) {
                        return null;
                     }

                     var40.itemRef = var59.tape;
                     var40.television = var59.tvSeat.television;
                     var40.seat = var59.tvSeat.seat;
                     var40.wasTvOn = deviceIsOn(var40.television);
                     var40.wasDeviceOn = var40.wasTvOn;
                     rememberInitialMediaState(var40);
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_SOURCE;
                     break;
                  case REST:
                     var40.seat = bestSeat(var0, var43, var1 != null ? var1.preferredSeat : null);
                     if (var40.seat == null) {
                        return null;
                     }

                     var40.phase = activityStartPhase(var40);
                     break;
                  case EXERCISE:
                     var40.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
                     break;
                  case LISTEN_RADIO:
                     var40.radio = preferredRadio(var47, var1 != null ? var1.preferredRadio : null);
                     if (var40.radio == null) {
                        return null;
                     }

                     rememberInitialDeviceState(var40);
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE;
                     break;
                  case LISTEN_MUSIC:
                     SafehouseLeisureSystem.MusicChoice var58 = preferredMusicChoice(
                        var48, var1 != null ? var1.item : null, var1 != null ? var1.preferredRadio : null
                     );
                     if (var58 == null) {
                        return null;
                     }

                     var40.radio = var58.radio;
                     var40.itemRef = var58.media;
                     rememberInitialDeviceState(var40);
                     var40.phase = var58.media != null ? SafehouseLeisureSystem.Phase.MOVE_SOURCE : SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE;
                     break;
                  case SMOKE:
                     var40.strollTarget = var14;
                     var40.standingSquare = squareFor(var14);
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_STROLL;
                     break;
                  case WRITE_JOURNAL:
                     var40.seat = bestSeat(var0, var43, var1 != null ? var1.preferredSeat : null);
                     if (var40.seat == null) {
                        return null;
                     }

                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_SEAT;
                     break;
                  case PLAN_MAP:
                     var40.itemRef = preferredStoredItem(var45, var1 != null ? var1.item : null);
                     if (var40.itemRef == null) {
                        return null;
                     }

                     var40.seat = bestSeat(var0, var43, var1 != null ? var1.preferredSeat : null);
                     if (var40.seat == null) {
                        var40.strollTarget = var14;
                        var40.standingSquare = squareFor(var14);
                     }

                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_SOURCE;
                     break;
                  case CHECK_WEAPON:
                     var40.equipmentItem = var15;
                     var40.firearm = var15;
                     captureEquipmentState(var0, var40);
                     var40.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
                     break;
                  case CHECK_TOOL:
                     var40.equipmentItem = var17;
                     var40.returnStorage = SafehouseEquipmentReadiness.borrowedToolOrigin(var2, var17);
                     if (var40.returnStorage != null) {
                        var40.borrowedItem = var17;
                     }

                     captureEquipmentState(var0, var40);
                     var40.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
                     break;
                  case MANAGE_WET_CLOTHING:
                     if (var21 == null) {
                        return null;
                     }

                     var40.wetClothing = var21.wetItem;
                     var40.clothingReplacement = var21.replacement;
                     var40.itemRef = var21.replacementRef;
                     if (var40.clothingReplacement == null) {
                        GibberishBridge.emit(var0, "Gear|No dry replacement clothing available");
                     }

                     markWetItemAttempt(var18, var40.wetClothing.getID(), var19);
                     var40.phase = var40.itemRef != null ? SafehouseLeisureSystem.Phase.MOVE_SOURCE : SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
                     break;
                  case BATHE:
                     if (var24 == null) {
                        return null;
                     }

                     var40.waterAssignment = var24.assignment;
                     var40.waterSource = var24.source;
                     var40.strollTarget = var24.point;
                     var40.standingSquare = squareFor(var24.point);
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_STROLL;
                     break;
                  case STROLL:
                     var40.strollTarget = var13;
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_STROLL;
                     break;
                  case OBSERVE_WINDOW:
                     SafehouseLeisureSystem.WindowTarget var41 = preferredWindowTarget(var12, var1 != null ? var1.preferredWindow : null);
                     if (var41 == null) {
                        return null;
                     }

                     var40.window = var41.window;
                     var40.strollTarget = var41.point;
                     var40.standingSquare = var41.square;
                     var40.hardDeadlineMs = System.currentTimeMillis() + 20000L;
                     var40.phase = SafehouseLeisureSystem.Phase.MOVE_STROLL;
                     break;
                  case PREPARE_AMMUNITION:
                     var40.equipmentItem = var16;
                     var40.firearm = var16;
                     captureEquipmentState(var0, var40);
                     var40.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
                     break;
                  case MAINTAIN_DEVICE:
                     if (var22 == null) {
                        return null;
                     }

                     var40.devicePlan = var22;
                     var40.deviceItem = var22.device;
                     var40.equipmentItem = var22.device;
                     var40.replacementBattery = var22.replacementBattery;
                     var40.itemRef = var22.replacementBatteryRef;
                     var40.upkeepInventoryBefore = inventoryIdentitySet(var0);
                     captureEquipmentState(var0, var40);
                     rememberOriginalItemContainer(var40, var40.deviceItem);
                     if (var40.replacementBattery != null) {
                        rememberOriginalItemContainer(var40, var40.replacementBattery);
                     }

                     var40.phase = var40.itemRef != null ? SafehouseLeisureSystem.Phase.MOVE_SOURCE : SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
                     break;
                  case INSPECT_SECURITY:
                     if (var23.isEmpty()) {
                        return null;
                     }

                     var40.securityRoute = new ArrayList<>(var23);
                     var40.phase = SafehouseLeisureSystem.Phase.SECURITY_MOVE;
                     break;
                  default:
                     return null;
               }

               return var40;
            }
         } else {
            return null;
         }
      }
   }

   private static SafehouseLeisureSystem.BathPlan selectBathPlan(IsoNPC var0, FactionBase var1, String var2, boolean var3) {
      if (var0 != null && var1 != null && var1.waterSources != null) {
         HumanVisual var4;
         try {
            var4 = var0.getHumanVisual();
         } catch (Throwable var15) {
            return null;
         }

         if (var4 == null) {
            return null;
         } else {
            float var5 = 0.0F;
            int var6 = 0;

            for (int var7 = 0; var7 < BloodBodyPartType.MAX.index(); var7++) {
               BloodBodyPartType var8 = BloodBodyPartType.FromIndex(var7);
               if (var8 != null) {
                  float var9 = Math.max(0.0F, var4.getDirt(var8));
                  float var10 = Math.max(0.0F, var4.getBlood(var8));
                  var5 += var9 + var10 * 0.65F;
                  if (var9 + var10 > 0.001F) {
                     var6++;
                  }
               }
            }

            if (var3 || var6 > 0 && !(var5 < 0.75F)) {
               float var17 = var6 * 0.3F;
               SafehouseLeisureSystem.BathPlan var18 = null;
               float var19 = Float.MAX_VALUE;
               Iterator var20 = var1.waterSources.iterator();

               while (true) {
                  FactionBase.WaterSourceAssignment var11;
                  IsoObject var12;
                  while (true) {
                     if (!var20.hasNext()) {
                        return var18;
                     }

                     var11 = (FactionBase.WaterSourceAssignment)var20.next();
                     if (SafehouseWaterSourceAccess.allows(var11, SafehouseWaterSourceAccess.Usage.BATHING)) {
                        var12 = SafehouseWaterSourceAccess.resolveSource(var11);
                        if (var12 != null && isReservationAvailable(var12, var2)) {
                           try {
                              if (var12.hasFluid() && !(var12.getFluidAmount() + 0.001F < var17)) {
                                 break;
                              }
                           } catch (Throwable var16) {
                           }
                        }
                     }
                  }

                  NPCMoveTargets.Point var13 = NPCContainerAccess.bestObjectInteractionPoint(var0, var12);
                  if (var13 != null) {
                     float var14 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var13.x, var13.y);
                     if (var14 < var19) {
                        var19 = var14;
                        var18 = new SafehouseLeisureSystem.BathPlan(var11, var12, var13, var5, var17);
                     }
                  }
               }
            } else {
               return null;
            }
         }
      } else {
         return null;
      }
   }

   private static boolean activityAvailable(
      SafehouseLeisureSelector.Activity var0,
      List<SafehouseLeisureIndex.StoredItem> var1,
      List<SafehouseLeisureSystem.TvSeat> var2,
      List<SafehouseLeisureSystem.TapePair> var3,
      List<SafehouseLeisureIndex.StoredItem> var4,
      List<IsoRadio> var5,
      List<SafehouseLeisureSystem.MusicChoice> var6,
      List<SafehouseLeisureSystem.WindowTarget> var7,
      List<IsoObject> var8,
      boolean var9,
      boolean var10,
      boolean var11,
      boolean var12,
      IsoNPC var13,
      HandWeapon var14,
      HandWeapon var15,
      InventoryItem var16,
      SafehouseResidentUpkeep.WetClothingPlan var17,
      SafehouseResidentUpkeep.DevicePlan var18,
      List<SafehouseLeisureSystem.SecurityTarget> var19,
      SafehouseLeisureSystem.BathPlan var20
   ) {
      switch (var0) {
         case READ:
            return !var1.isEmpty();
         case WATCH_TV:
            return !var2.isEmpty();
         case WATCH_VHS:
            return !var3.isEmpty();
         case REST:
            return !var8.isEmpty();
         case EXERCISE:
            return var13 != null && var13.getPrimaryHandItem() == null && var13.getSecondaryHandItem() == null;
         case LISTEN_RADIO:
            return !var5.isEmpty();
         case LISTEN_MUSIC:
            return !var6.isEmpty();
         case SMOKE:
            return var11 && var10 && var13 != null && var13.getPrimaryHandItem() == null && var13.getSecondaryHandItem() == null;
         case WRITE_JOURNAL:
            return var12 && !var8.isEmpty() && var13 != null && var13.getPrimaryHandItem() == null && var13.getSecondaryHandItem() == null;
         case PLAN_MAP:
            return !var4.isEmpty() && (!var8.isEmpty() || var10) && var13 != null && var13.getPrimaryHandItem() == null && var13.getSecondaryHandItem() == null;
         case CHECK_WEAPON:
            return var14 != null;
         case CHECK_TOOL:
            return var16 != null;
         case MANAGE_WET_CLOTHING:
            return var17 != null;
         case BATHE:
            return var20 != null;
         case STROLL:
            return var9;
         case OBSERVE_WINDOW:
            return !var7.isEmpty();
         case PREPARE_AMMUNITION:
            return var15 != null;
         case MAINTAIN_DEVICE:
            return var18 != null;
         case INSPECT_SECURITY:
            return var19 != null && !var19.isEmpty();
         default:
            return false;
      }
   }

   private static ArrayList<SafehouseLeisureSystem.TvSeat> televisionSeatPairs(
      IsoNPC var0, SafehouseLeisureIndex.Snapshot var1, List<IsoObject> var2, InventoryItem var3, IsoObject var4, IsoTelevision var5
   ) {
      ArrayList<TvSeat> var6 = new ArrayList();
      String var7 = ownerKey(var0);

      for (IsoTelevision var9 : var1.televisions) {
         DeviceData var10 = deviceData(var9);
         if (var10 != null
            && validDevice(var9)
            && (var10.getIsTurnedOn() || var10.canBePoweredHere() || var10.getIsBatteryPowered() && var10.getPower() > 0.0F)
            && (var3 == null || !var10.hasMedia() && var10.getMediaType() == var3.getMediaType() && isReservationAvailable(var9, var7))) {
            for (IsoObject var12 : var2) {
               if (isReservationAvailable(var12, var7)) {
                  IsoGridSquare var13 = var9.getSquare();
                  IsoGridSquare var14 = var12.getSquare();
                  if (var13 != null && var14 != null && var13.getZ() == var14.getZ()) {
                     float var15 = var13.getX() - var14.getX();
                     float var16 = var13.getY() - var14.getY();
                     float var17 = var15 * var15 + var16 * var16;
                     if (!(var17 < 2.0F) && !(var17 > 49.0F)) {
                        float var18 = seatFacingError(var12, var15, var16);
                        float var19 = squareDistanceSq(var0, var14);
                        float var20 = (var12 == var4 ? -12.0F : 0.0F) + (var9 == var5 ? -12.0F : 0.0F);
                        var6.add(new SafehouseLeisureSystem.TvSeat(var9, var12, var17 + var18 * 8.0F + var19 * 0.35F + var20));
                     }
                  }
               }
            }
         }
      }

      var6.sort((var0x, var1x) -> Float.compare(var0x.score, var1x.score));
      return var6;
   }

   private static ArrayList<IsoObject> freeSeats(IsoNPC var0, List<IsoObject> var1, IsoObject var2) {
      ArrayList var3 = new ArrayList();
      String var4 = ownerKey(var0);

      for (IsoObject var6 : nearestFirst(var0, var1, var2)) {
         if (isUsableReservedSeat(var0, var6, var4)) {
            var3.add(var6);
            if (var3.size() >= 3) {
               break;
            }
         }
      }

      return var3;
   }

   private static boolean isUsableReservedSeat(IsoNPC var0, IsoObject var1, String var2) {
      if (var1 != null
         && var1.getSquare() != null
         && var1.getObjectIndex() >= 0
         && isReservationAvailable(var1, var2)
         && insideSafehouse(var0, var1.getSquare())
         && SafehouseWorkRestController.isAwayFromCorpses(var1.getSquare())
         && !blocksDoorway(var1.getSquare())) {
         try {
            return SeatingManager.getInstance().getTilePositionCount(var1) <= 0 ? false : !var1.isFurnitureOccupied(var0);
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static float seatFacingError(IsoObject var0, float var1, float var2) {
      String var3 = null;

      try {
         var3 = SeatingManager.getInstance().getFacingDirection(var0);
      } catch (Throwable var8) {
      }

      float var4 = 0.0F;
      float var5 = 1.0F;
      if ("N".equalsIgnoreCase(var3)) {
         var5 = -1.0F;
      } else if ("E".equalsIgnoreCase(var3)) {
         var4 = 1.0F;
         var5 = 0.0F;
      } else if ("W".equalsIgnoreCase(var3)) {
         var4 = -1.0F;
         var5 = 0.0F;
      }

      float var6 = (float)Math.sqrt(var1 * var1 + var2 * var2);
      if (var6 <= 0.001F) {
         return 0.0F;
      } else {
         float var7 = Math.max(-1.0F, Math.min(1.0F, var4 * (var1 / var6) + var5 * (var2 / var6)));
         return (float)Math.acos(var7);
      }
   }

   private static IsoObject bestSeat(IsoNPC var0, List<IsoObject> var1, IsoObject var2) {
      IsoObject var3 = null;
      float var4 = Float.MAX_VALUE;

      for (IsoObject var6 : var1) {
         if (var6 != null && var6.getSquare() != null) {
            float var7 = seatScore(var0, var6, var2);
            if (var7 < var4) {
               var4 = var7;
               var3 = var6;
            }
         }
      }

      return var3;
   }

   private static float seatScore(IsoNPC var0, IsoObject var1, IsoObject var2) {
      return var1 != null && var1.getSquare() != null ? squareDistanceSq(var0, var1.getSquare()) + (var1 == var2 ? -12.0F : 0.0F) : Float.MAX_VALUE;
   }

   private static float squareDistanceSq(IsoNPC var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         float var2 = var1.getX() + 0.5F - var0.getX();
         float var3 = var1.getY() + 0.5F - var0.getY();
         float var4 = var1.getZ() - var0.getZ();
         return var2 * var2 + var3 * var3 + var4 * var4 * 36.0F;
      } else {
         return Float.MAX_VALUE;
      }
   }

   private static <T extends IsoObject> ArrayList<T> nearestFirst(IsoNPC var0, List<T> var1, T var2) {
      ArrayList<T> var3 = var1 != null ? new ArrayList(var1) : new ArrayList();
      var3.sort(
         (var1x, var2x) -> Float.compare(
            squareDistanceSq(var0, var1x != null ? var1x.getSquare() : null), squareDistanceSq(var0, var2x != null ? var2x.getSquare() : null)
         )
      );
      if (var2 != null && var3.remove(var2)) {
         var3.add(0, var2);
      }

      return var3;
   }

   private static boolean insideSafehouse(IsoNPC var0, IsoGridSquare var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var2 != null && var1 != null && var1.getZ() >= Math.min(var2.minZ, var2.maxZ) && var1.getZ() <= Math.max(var2.minZ, var2.maxZ)) {
         try {
            if (!var1.hasFloor()) {
               return false;
            }
         } catch (Throwable var6) {
            try {
               if (var1.getFloor() == null) {
                  return false;
               }
            } catch (Throwable var5) {
               return false;
            }
         }

         for (FactionBase.Area var4 : var2.areas) {
            if (var4 != null && var1.getX() >= var4.minX && var1.getX() <= var4.maxX && var1.getY() >= var4.minY && var1.getY() <= var4.maxY) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean blocksDoorway(IsoGridSquare var0) {
      if (var0 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         int[] var1 = new int[]{1, -1, 0, 0};
         int[] var2 = new int[]{0, 0, 1, -1};

         for (int var3 = 0; var3 < var1.length; var3++) {
            IsoGridSquare var4 = IsoWorld.instance.currentCell.getGridSquare(var0.getX() + var1[var3], var0.getY() + var2[var3], var0.getZ());
            if (var4 != null) {
               try {
                  if (var0.getDoorTo(var4) != null || var4.getDoorTo(var0) != null) {
                     return true;
                  }
               } catch (Throwable var6) {
               }
            }
         }

         return false;
      } else {
         return true;
      }
   }

   private static SafehouseLeisureSystem.TvSeat bestPair(List<SafehouseLeisureSystem.TvSeat> var0) {
      return var0 != null && !var0.isEmpty() ? (SafehouseLeisureSystem.TvSeat)var0.get(0) : null;
   }

   private static SafehouseLeisureIndex.StoredItem preferredStoredItem(List<SafehouseLeisureIndex.StoredItem> var0, InventoryItem var1) {
      if (var0 != null && !var0.isEmpty()) {
         if (var1 != null) {
            for (SafehouseLeisureIndex.StoredItem var3 : var0) {
               if (var3 != null && var3.item == var1) {
                  return var3;
               }
            }
         }

         return randomElement(var0);
      } else {
         return null;
      }
   }

   private static SafehouseLeisureSystem.TapePair preferredTapePair(List<SafehouseLeisureSystem.TapePair> var0, InventoryItem var1) {
      if (var0 != null && !var0.isEmpty()) {
         SafehouseLeisureSystem.TapePair var2 = null;

         for (SafehouseLeisureSystem.TapePair var4 : var0) {
            if (var4 != null) {
               if (var1 != null && var4.tape.item == var1) {
                  return var4;
               }

               if (var2 == null || var4.tvSeat.score < var2.tvSeat.score) {
                  var2 = var4;
               }
            }
         }

         return var2;
      } else {
         return null;
      }
   }

   private static void updateTelevisionHeadLook(IsoNPC var0, IsoTelevision var1, float var2) {
      if (var0 != null && var1 != null && var1.getSquare() != null && var0.isSittingOnFurniture()) {
         float var3 = var1.getSquare().getX() + 0.5F - var0.getX();
         float var4 = var1.getSquare().getY() + 0.5F - var0.getY();
         float var5 = var3 * var3 + var4 * var4;
         if (var5 <= 0.001F) {
            clearHeadLook(var0);
         } else {
            float var6 = 1.0F / (float)Math.sqrt(var5);
            var3 *= var6;
            var4 *= var6;
            Vector2 var7 = var0.getForwardDirection();
            if (var7 != null) {
               float var8 = (float)Math.sqrt(var7.x * var7.x + var7.y * var7.y);
               if (!(var8 <= 0.001F)) {
                  float var9 = var7.x / var8;
                  float var10 = var7.y / var8;
                  float var11 = (float)Math.atan2(var9 * var4 - var10 * var3, var9 * var3 + var10 * var4);
                  float var12 = Math.max(0.01F, var0.getHeadLookAngleMax());
                  float var13 = Math.max(-1.0F, Math.min(1.0F, var11 / var12));
                  float var14 = var0.getHeadLookHorizontal();
                  float var15 = Math.max(0.08F, Math.min(0.35F, var2 * 3.5F));
                  var0.setHeadLookAround(true);
                  var0.setHeadLookAroundDirection(var14 + (var13 - var14) * var15, 0.0F);
               }
            }
         }
      } else {
         clearHeadLook(var0);
      }
   }

   private static void updateDeviceHeadLook(IsoNPC var0, IsoWaveSignal var1, float var2) {
      if (var0 != null && var1 != null && var1.getSquare() != null) {
         try {
            var0.faceThisObject(var1);
         } catch (Throwable var6) {
         }

         float var3 = (float)Math.sin(System.currentTimeMillis() / 4200.0) * 0.22F;
         float var4 = var0.getHeadLookHorizontal();
         float var5 = Math.max(0.025F, Math.min(0.12F, var2 * 1.25F));
         var0.setHeadLookAround(true);
         var0.setHeadLookAroundDirection(var4 + (var3 - var4) * var5, 0.0F);
      } else {
         clearHeadLook(var0);
      }
   }

   private static void updateWindowHeadLook(IsoNPC var0, IsoWindow var1, float var2) {
      if (var0 != null && var1 != null && var1.getSquare() != null) {
         IsoGridSquare var3 = var1.getOppositeSquare();
         if (var3 == null) {
            clearHeadLook(var0);
         } else {
            try {
               var0.faceLocationF(var3.getX() + 0.5F, var3.getY() + 0.5F);
            } catch (Throwable var8) {
            }

            float var4 = (float)Math.sin(System.currentTimeMillis() / 5200.0) * 0.34F;
            float var5 = (float)Math.sin(System.currentTimeMillis() / 7300.0) * 0.08F;
            float var6 = var0.getHeadLookHorizontal();
            float var7 = Math.max(0.02F, Math.min(0.1F, var2));
            var0.setHeadLookAround(true);
            var0.setHeadLookAroundDirection(var6 + (var4 - var6) * var7, var5);
         }
      } else {
         clearHeadLook(var0);
      }
   }

   private static void clearHeadLook(IsoNPC var0) {
      if (var0 != null) {
         try {
            var0.setHeadLookAroundDirection(0.0F, 0.0F);
            var0.setHeadLookAround(false);
         } catch (Throwable var2) {
         }
      }
   }

   private static void suspend(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2) {
      if (var0 != null && var1 != null) {
         if (isRestartOnlyActivity(var1.activity)) {
            finish(var0, var1, false, true);
         } else if (var1.suspended) {
            var1.suspensionReason = var2;
            if (!isWorkSuspension(var1)) {
               setTask(var0, "LEISURE_PAUSED_" + var2);
            }
         } else {
            callLuaBoolean("NPCFW_cancelLeisureActions", var0);
            VehicleAccess.cancelPath(var0);
            var0.clearTimedActionPathMovement();
            inferDeviceOwnership(var1);
            var1.luaQueued = false;
            var1.luaGraceTicks = 0;
            clearHeadLook(var0);
            cancelExactPending(var0, var1);
            if (var1.activity == SafehouseLeisureSelector.Activity.WATCH_VHS) {
               recoverTapeFromDevice(var0, var1);
            }

            if (var1.turnedOnByNpc) {
               if (!transferPowerResponsibility(var1)) {
                  turnOffOwnedTelevision(var1);
               } else {
                  var1.turnedOnByNpc = false;
               }
            }

            releaseSession(var1);
            var1.suspended = true;
            var1.deferred = true;
            var1.suspensionReason = var2;
            var1.resumeAttempts = 0;
            var1.nextRetryMs = 0L;
            if (!isWorkSuspension(var1)) {
               setTask(var0, "LEISURE_PAUSED_" + var2);
            }

            DebugLog.log("[NPCFW] Leisure paused npc=" + var1.owner + " activity=" + var1.activity.name() + " reason=" + var2);
         }
      }
   }

   private static boolean resumeSuspended(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.suspended) {
         long var2 = System.currentTimeMillis();
         if (var1.nextRetryMs > var2) {
            setTask(var0, "LEISURE_WAITING_TO_RESUME");
            return false;
         } else if (var0.isSittingOnFurniture() || var0.isSitOnGround()) {
            try {
               var0.setVariable("forceGetUp", true);
            } catch (Throwable var5) {
            }

            setTask(var0, isWorkSuspension(var1) ? "LEISURE_WAITING_TO_RESUME" : "LEISURE_PAUSED_" + var1.suspensionReason);
            return false;
         } else if (!replanSuspendedSession(var0, var1)) {
            var1.nextRetryMs = var2 + 3000L;
            if (++var1.resumeAttempts >= 3) {
               DebugLog.log("[NPCFW] Leisure resume abandoned npc=" + var1.owner + " activity=" + var1.activity.name());
               finish(var0, var1, false, true);
            } else {
               setTask(var0, "LEISURE_WAITING_TO_RESUME");
            }

            return false;
         } else {
            var1.suspended = false;
            var1.deferred = false;
            var1.suspensionReason = "";
            var1.resumeAttempts = 0;
            var1.nextRetryMs = 0L;
            DebugLog.log("[NPCFW] Leisure resumed npc=" + var1.owner + " activity=" + var1.activity.name());
            return true;
         }
      } else {
         return true;
      }
   }

   private static boolean replanSuspendedSession(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var2 == null) {
         return false;
      } else {
         IsoObject var3 = var1.seat;
         IsoTelevision var4 = var1.television;
         SafehouseLeisureIndex.Snapshot var5 = SafehouseLeisureIndex.snapshot(var2);
         ArrayList var6 = freeSeats(var0, var5.seats, var3);
         var1.pendingTask = null;
         var1.luaQueued = false;
         var1.attempts = 0;
         var1.continuityCycles = 0;
         var1.returnStorage = null;
         var1.tapeInserted = false;
         var1.turnedOnByNpc = false;
         switch (var1.activity) {
            case READ:
               InventoryItem var13 = var1.item();
               boolean var15 = isCarried(var0, var13);
               SafehouseLeisureIndex.StoredItem var16 = var15 ? var1.itemRef : findStoredItem(var5.readables, var13);
               if (!var15) {
                  if (var16 == null || !Boolean.TRUE.equals(callLuaBoolean("NPCFW_canLeisureRead", var0, var16.item))) {
                     return false;
                  }

                  var1.itemRef = var16;
                  var1.borrowedItem = null;
               } else if (!Boolean.TRUE.equals(callLuaBoolean("NPCFW_canLeisureRead", var0, var13))) {
                  return false;
               }

               var1.seat = bestSeat(var0, var6, var3);
               if (var1.seat == null) {
                  return false;
               }

               var1.phase = var15 ? SafehouseLeisureSystem.Phase.MOVE_SEAT : SafehouseLeisureSystem.Phase.MOVE_SOURCE;
               break;
            case WATCH_TV:
               ArrayList var12 = televisionSeatPairs(var0, var5, var6, null, var3, var4);
               SafehouseLeisureSystem.TvSeat var14 = bestPair(var12);
               if (var14 == null) {
                  return false;
               }

               var1.television = var14.television;
               var1.seat = var14.seat;
               var1.wasTvOn = deviceIsOn(var1.television);
               var1.phase = var1.wasTvOn ? activityStartPhase(var1) : SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE;
               break;
            case WATCH_VHS:
               InventoryItem var7 = var1.item();
               boolean var8 = isCarried(var0, var7);
               SafehouseLeisureIndex.StoredItem var9 = var8 ? var1.itemRef : findStoredItem(var5.tapes, var7);
               if (!var8 && var9 == null) {
                  return false;
               }

               if (!var8) {
                  var1.itemRef = var9;
                  var1.borrowedItem = null;
                  var7 = var9.item;
               }

               ArrayList var10 = televisionSeatPairs(var0, var5, var6, var7, var3, var4);
               SafehouseLeisureSystem.TvSeat var11 = bestPair(var10);
               if (var11 == null) {
                  return false;
               }

               var1.television = var11.television;
               var1.seat = var11.seat;
               var1.wasTvOn = deviceIsOn(var1.television);
               var1.phase = var8 ? SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE : SafehouseLeisureSystem.Phase.MOVE_SOURCE;
               break;
            case REST:
               var1.seat = bestSeat(var0, var6, var3);
               if (var1.seat == null) {
                  return false;
               }

               var1.phase = activityStartPhase(var1);
               break;
            case EXERCISE:
               if (var0.getPrimaryHandItem() != null || var0.getSecondaryHandItem() != null) {
                  return false;
               }

               var1.phase = SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
               break;
            case LISTEN_RADIO:
            case LISTEN_MUSIC:
            case SMOKE:
            case WRITE_JOURNAL:
            case PLAN_MAP:
            case CHECK_WEAPON:
            case CHECK_TOOL:
            case MANAGE_WET_CLOTHING:
            case BATHE:
            default:
               return false;
            case STROLL:
               var1.strollTarget = selectStrollPoint(var0, var2);
               if (var1.strollTarget == null) {
                  return false;
               }

               var1.phase = SafehouseLeisureSystem.Phase.MOVE_STROLL;
         }

         return reserveSelected(var1);
      }
   }

   private static SafehouseLeisureIndex.StoredItem findStoredItem(List<SafehouseLeisureIndex.StoredItem> var0, InventoryItem var1) {
      if (var0 != null && var1 != null) {
         for (SafehouseLeisureIndex.StoredItem var3 : var0) {
            if (var3 != null && var3.item == var1 && var3.isStillStored()) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static SafehouseLeisureSystem.Session restorePhasedIntent(IsoNPC var0) {
      if (var0 != null && NPCManager.isBaseResident(var0)) {
         SafehouseLeisureSystem.LeisureIntent var1;
         synchronized (SafehouseLeisureSystem.class) {
            var1 = PHASED_INTENTS.get(ownerKey(var0));
         }

         if (var1 == null) {
            return null;
         } else {
            var1.restoreReaderState(var0);
            SafehouseLeisureSystem.Session var7 = selectSession(var0, var1);
            if (var7 != null) {
               var7.fromPhasedIntent = true;
               return var7;
            } else {
               if (++var1.restoreAttempts >= 3) {
                  synchronized (SafehouseLeisureSystem.class) {
                     PHASED_INTENTS.remove(ownerKey(var0));
                  }

                  DebugLog.log("[NPCFW] Leisure phased intent expired npc=" + ownerKey(var0) + " activity=" + var1.activity.name());
               }

               return null;
            }
         }
      } else {
         return null;
      }
   }

   private static void detachForDistance(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null) {
         SafehouseLeisureSystem.LeisureIntent var2 = new SafehouseLeisureSystem.LeisureIntent(var1);
         callLuaBoolean("NPCFW_cancelLeisureActions", var0);
         VehicleAccess.cancelPath(var0);
         var0.clearTimedActionPathMovement();
         inferDeviceOwnership(var1);
         var1.luaQueued = false;
         clearHeadLook(var0);
         cancelExactPending(var0, var1);
         recoverTapeFromDevice(var0, var1);
         if (var1.turnedOnByNpc) {
            if (!transferPowerResponsibility(var1)) {
               turnOffOwnedTelevision(var1);
            } else {
               var1.turnedOnByNpc = false;
            }
         }

         boolean var3 = var1.activity != SafehouseLeisureSelector.Activity.WATCH_VHS || !deviceHasMedia(var1.television);
         boolean var4 = returnCarriedItemDirect(var0, var1);
         if (var3 && var4) {
            synchronized (SafehouseLeisureSystem.class) {
               releaseSession(var1);
               SESSIONS.remove(var0);
               COOLDOWNS.remove(var0);
               PHASED_INTENTS.put(var1.owner, var2);
            }

            SafehouseLeisureIndex.invalidate();
            setTask(var0, "LEISURE_PAUSED_DISTANCE");
            DebugLog.log("[NPCFW] Leisure phased intent stored npc=" + var1.owner + " activity=" + var1.activity.name());
         } else {
            suspend(var0, var1, "DISTANCE");
         }
      }
   }

   private static void deferCleanup(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2) {
      if (var0 != null && var1 != null) {
         renew(var1);
         if (!var1.deferred) {
            var1.deferred = true;
            callLuaBoolean("NPCFW_cancelLeisureActions", var0);
            VehicleAccess.cancelPath(var0);
            var0.clearTimedActionPathMovement();
            inferDeviceOwnership(var1);
            var1.luaQueued = false;
            clearHeadLook(var0);
            cancelExactPending(var0, var1);
            releaseKey(var1.seat, var1.owner);
            var1.seat = null;

            try {
               if (var0.isSittingOnFurniture() || var0.isSitOnGround()) {
                  var0.setVariable("forceGetUp", true);
               }
            } catch (Throwable var4) {
            }

            if (var1.activity != SafehouseLeisureSelector.Activity.WATCH_VHS || !var1.tapeInserted && !deviceHasMedia(var1.television)) {
               if (var1.turnedOnByNpc) {
                  var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
               } else {
                  if (!isCarried(var0, var1.item()) && var1.borrowedItem == null) {
                     finish(var0, var1, false, false);
                     return;
                  }

                  var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
               }
            } else {
               var1.phase = SafehouseLeisureSystem.Phase.GET_UP;
            }

            setTask(var0, "LEISURE_PAUSED_" + var2.toUpperCase());
         }
      }
   }

   private static void inferDeviceOwnership(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && sessionDevice(var0) != null) {
         DeviceData var1 = deviceData(sessionDevice(var0));
         if (var1 != null) {
            if (!var0.wasDeviceOn && var1.getIsTurnedOn()) {
               var0.turnedOnByNpc = true;
            }

            if (usesInsertedMedia(var0.activity) && var1.hasMedia()) {
               var0.tapeInserted = true;
               var0.mediaInsertedByNpc = !var0.wasMediaPresent;
               var0.startedMediaByNpc = !var0.wasMediaPlaying && var1.isPlayingMedia();
            }
         }
      }
   }

   private static void terminalFailure(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2) {
      DebugLog.log("[NPCFW] Leisure terminal failure npc=" + ownerKey(var0) + " activity=" + (var1 != null ? var1.activity : "unknown") + " reason=" + var2);
      if (var1 != null) {
         coolDownActivity(var0, var1.activity);
      }

      if (var1 != null && var1.phase == SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP) {
         clearPending(var1);
         recoverTapeFromDevice(var0, var1);
         turnOffOwnedTelevision(var1);
         var1.attempts = 0;
         var1.phase = SafehouseLeisureSystem.Phase.MOVE_RETURN;
      } else if (var1 == null
         || var1.activity != SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING && var1.activity != SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE) {
         inferDeviceOwnership(var1);
         if (var1 == null
            || !isCarried(var0, var1.item())
               && var1.borrowedItem == null
               && !var1.tapeInserted
               && !var1.mediaInsertedByNpc
               && !var1.startedMediaByNpc
               && !var1.turnedOnByNpc) {
            finish(var0, var1, false, false);
         } else {
            deferCleanup(var0, var1, "failure");
         }
      } else {
         finish(var0, var1, false, true);
      }
   }

   private static void retryOrFail(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2, SafehouseLeisureSystem.Phase var3) {
      clearPending(var1);
      var1.luaQueued = false;
      if (++var1.attempts >= 3) {
         terminalFailure(var0, var1, var2);
      } else {
         var1.phase = var3;
         var1.nextRetryMs = System.currentTimeMillis() + 5000L;
      }
   }

   private static synchronized void finish(IsoNPC var0, SafehouseLeisureSystem.Session var1, boolean var2, boolean var3) {
      finish(var0, var1, var2, var3, false);
   }

   private static synchronized void finish(IsoNPC var0, SafehouseLeisureSystem.Session var1, boolean var2, boolean var3, boolean var4) {
      if (var0 != null) {
         callLuaBoolean("NPCFW_cancelLeisureActions", var0, var4);
         VehicleAccess.cancelPath(var0);
         var0.clearTimedActionPathMovement();
         if (var1 != null && SESSIONS.get(var0) == var1) {
            var1.runtimeState = SafehouseLeisureSystem.ActivityRuntimeState.CLEANING_UP;
            if (var1.temporaryItemToken != null) {
               LeisureTemporaryItemManager.cleanupToken(var1.temporaryItemToken, "leisure session finish");
               var1.temporaryItemToken = null;
            }

            LeisureTemporaryItemManager.cleanupOwner(var0, "leisure session owner cleanup");
            clearHeadLook(var0);
            cancelExactPending(var0, var1);
            rememberGeneratedAmmunition(var0, var1);
            if (var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING) {
               settleWetClothingState(var0, var1);
            }

            if (var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE) {
               settleDeviceMaintenanceState(var1);
               rememberGeneratedBattery(var0, var1);
            }

            chooseUpkeepReturnItem(var0, var1);
            restoreEquipmentState(var0, var1);
            if (var3) {
               inferDeviceOwnership(var1);
               recoverTapeFromDevice(var0, var1);
               turnOffOwnedTelevision(var1);
               if (!returnCarriedItemDirect(var0, var1)) {
                  DebugLog.log("[NPCFW] Leisure recovery kept an item in NPC inventory; no safe return tile was available");
               }
            }

            releaseSession(var1);
            SESSIONS.remove(var0);
            if (var2) {
               var1.runtimeState = SafehouseLeisureSystem.ActivityRuntimeState.COMPLETED;
               LAST_COMPLETED.put(var0, var1.activity);
               coolDownActivity(var0, var1.activity);
               COOLDOWNS.remove(var0);
               setTask(var0, "LEISURE_DECIDING");
               if (var1.activity == SafehouseLeisureSelector.Activity.INSPECT_SECURITY) {
                  GibberishBridge.emit(var0, "safehouse.inspection_finished");
               }
            } else {
               var1.runtimeState = SafehouseLeisureSystem.ActivityRuntimeState.FAILED;
               COOLDOWNS.put(var0, System.currentTimeMillis() + 5000L);
               setTask(var0, "IDLE");
            }

            if (var1.directed) {
               DIRECTED_RESULTS.put(var0, var2 ? "completed" : "failed");
            }

            SafehouseLeisureIndex.invalidate();
            if (var2) {
               DebugLog.log("[NPCFW] Leisure complete npc=" + ownerKey(var0) + " activity=" + var1.activity.name());
            }
         } else {
            LeisureTemporaryItemManager.cleanupOwner(var0, "orphan leisure cleanup");
         }
      }
   }

   private static boolean returnCarriedItemDirect(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      InventoryItem var2 = upkeepReturnItem(var1);
      if (!SafehouseEquipmentReadiness.isInventoryOwned(var0, var2)) {
         return true;
      } else {
         FactionBase.StorageAssignment var3 = returnStorage(var0, var1);
         ItemContainer var4 = SafehouseStorageAccess.resolveStorage(var3);
         if (var4 != null && SafehouseStorageAccess.storageCanAccept(var4, var2, var0)) {
            try {
               var4.AddItem(var2);
               var4.setDrawDirty(true);
               var0.getInventory().setDrawDirty(true);
               boolean var5 = var2.getContainer() == var4;
               if (var5) {
                  SafehouseFoodSystem.clearUsedReturnItem(var2);
               }

               if (var5 && var1.activity == SafehouseLeisureSelector.Activity.CHECK_TOOL) {
                  SafehouseEquipmentReadiness.clearBorrowedToolOrigin(var2);
               }

               return var5 || dropCarriedItemAtNpc(var0, var1, var2);
            } catch (Throwable var6) {
               return dropCarriedItemAtNpc(var0, var1, var2);
            }
         } else {
            return dropCarriedItemAtNpc(var0, var1, var2);
         }
      }
   }

   private static boolean dropCarriedItemAtNpc(IsoNPC var0, SafehouseLeisureSystem.Session var1, InventoryItem var2) {
      IsoGridSquare var3 = var0 != null ? var0.getCurrentSquare() : null;
      if (var3 != null && var2 != null && var2.getContainer() == var0.getInventory()) {
         try {
            var3.AddWorldInventoryItem(var2, 0.5F, 0.5F, 0.0F, false);
            if (var2.getWorldItem() != null && var2.getWorldItem().getSquare() == var3) {
               var0.getInventory().Remove(var2);
               var0.getInventory().setDrawDirty(true);
               if (var1.activity == SafehouseLeisureSelector.Activity.CHECK_TOOL) {
                  SafehouseEquipmentReadiness.clearBorrowedToolOrigin(var2);
               }

               DebugLog.log(
                  "[NPCFW] Item placed on floor npc="
                     + var1.owner
                     + " source=SafehouseLeisure recovery activity="
                     + var1.activity
                     + " item="
                     + var2.getFullType()
                     + " square="
                     + var3.getX()
                     + ","
                     + var3.getY()
                     + ","
                     + var3.getZ()
               );
               return var2.getContainer() == null && var2.getWorldItem() != null;
            } else {
               return false;
            }
         } catch (Throwable var5) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void recoverTapeFromDevice(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && usesInsertedMedia(var1.activity)) {
         DeviceData var2 = deviceData(sessionDevice(var1));
         if (var2 != null) {
            try {
               if (var1.startedMediaByNpc && var2.isPlayingMedia()) {
                  var2.StopPlayMedia();
               }

               if ((var1.mediaInsertedByNpc || var1.activity == SafehouseLeisureSelector.Activity.WATCH_VHS) && var2.hasMedia()) {
                  var2.removeMediaItem(var0.getInventory());
               }

               var1.tapeInserted = false;
               var1.mediaInsertedByNpc = false;
               var1.startedMediaByNpc = false;
               if (isCarried(var0, var1.item())) {
                  var1.borrowedItem = var1.item();
               }
            } catch (Throwable var4) {
            }
         }
      }
   }

   private static void turnOffOwnedTelevision(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.turnedOnByNpc) {
         DeviceData var1 = deviceData(sessionDevice(var0));

         try {
            if (var1 != null && var1.getIsTurnedOn()) {
               var1.setIsTurnedOn(false);
            }
         } catch (Throwable var3) {
         }

         var0.turnedOnByNpc = false;
      }
   }

   private static boolean transferPowerResponsibility(SafehouseLeisureSystem.Session var0) {
      synchronized (SafehouseLeisureSystem.class) {
         for (SafehouseLeisureSystem.Session var3 : SESSIONS.values()) {
            if (var3 != var0
               && sessionDevice(var3) == sessionDevice(var0)
               && !var3.suspended
               && (
                  var3.activity == SafehouseLeisureSelector.Activity.WATCH_TV
                     || var3.activity == SafehouseLeisureSelector.Activity.WATCH_VHS
                     || var3.activity == SafehouseLeisureSelector.Activity.LISTEN_RADIO
                     || var3.activity == SafehouseLeisureSelector.Activity.LISTEN_MUSIC
               )
               && var3.phase != SafehouseLeisureSystem.Phase.MOVE_DEVICE_CLEANUP
               && var3.phase != SafehouseLeisureSystem.Phase.CLEANUP_DEVICE
               && var3.phase != SafehouseLeisureSystem.Phase.MOVE_RETURN
               && var3.phase != SafehouseLeisureSystem.Phase.RETURN_ITEM
               && var3.phase != SafehouseLeisureSystem.Phase.DONE) {
               var3.turnedOnByNpc = true;
               return true;
            }
         }

         return false;
      }
   }

   private static FactionBase.StorageAssignment returnStorage(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      InventoryItem var2 = upkeepReturnItem(var1);
      if (var1 != null && var2 != null) {
         FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var3 != null
            && var3.storageAssignments.contains(var1.returnStorage)
            && SafehouseStorageAccess.acceptsItem(var1.returnStorage, var2)
            && SafehouseStorageAccess.storageCanAccept(SafehouseStorageAccess.resolveStorage(var1.returnStorage), var2, var0)) {
            return var1.returnStorage;
         } else {
            return var3 == null ? null : SafehouseStorageAccess.findDestination(var3, var2, var0, null);
         }
      } else {
         return null;
      }
   }

   private static ItemContainer sourceContainer(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.itemRef != null) {
         ItemContainer var1 = SafehouseStorageAccess.resolveStorage(var0.itemRef.storage);
         return var1 != null ? var1 : var0.itemRef.container;
      } else {
         return null;
      }
   }

   private static boolean settlePending(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2) {
      NPCTask var3 = var1.pendingTask;
      if (var3 == null) {
         return true;
      } else if (var3.isActive()) {
         return false;
      } else {
         var1.pendingTask = null;
         if (var3.status == NPCTask.Status.COMPLETED) {
            var1.attempts = 0;
            return true;
         } else if (++var1.attempts >= 3) {
            terminalFailure(var0, var1, var2 + " failed");
            return false;
         } else {
            return true;
         }
      }
   }

   private static boolean queuePending(IsoNPC var0, SafehouseLeisureSystem.Session var1, NPCTask var2) {
      if (var0 != null && var1 != null && var2 != null && var1.pendingTask == null) {
         var0.getTaskRunner().addTask(var0, var2);
         var1.pendingTask = var2;
         return true;
      } else {
         return false;
      }
   }

   private static NPCTask leisureMove(NPCMoveTargets.Point var0, String var1) {
      return NPCMoveTargets.markLeisurePace(NPCMoveTargets.moveToInteractionPoint(var0, var1));
   }

   private static void clearPending(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && (var0.pendingTask == null || !var0.pendingTask.isActive())) {
         var0.pendingTask = null;
      }
   }

   private static void cancelExactPending(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.pendingTask != null) {
         NPCTask var2 = var1.pendingTask;
         if (var0.getTaskRunner().getActiveTask() == var2) {
            var0.getTaskRunner().cancelActive(var0);
         } else {
            var0.getTaskRunner().getTaskQueue().remove(var2);
            var2.cancel();
         }

         var1.pendingTask = null;
      }
   }

   private static boolean hasBusyAction(IsoNPC var0) {
      if (var0 == null) {
         return true;
      } else if (var0.getTaskRunner().getActiveTask() == null && var0.getTaskRunner().getTaskQueue().isEmpty()) {
         try {
            if (var0.getCharacterActions() != null && !var0.getCharacterActions().isEmpty()) {
               return true;
            }
         } catch (Throwable var2) {
         }

         Boolean var1 = callLuaBoolean("NPCFW_hasNonLeisureTimedAction", var0);
         return Boolean.TRUE.equals(var1);
      } else {
         return true;
      }
   }

   private static void discardStandingIdleTasks(IsoNPC var0) {
      if (var0 != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         if (isStandingIdleTask(var1)) {
            var0.getTaskRunner().cancelActive(var0);
         }

         Iterator var2 = var0.getTaskRunner().getTaskQueue().iterator();

         while (var2.hasNext()) {
            NPCTask var3 = (NPCTask)var2.next();
            if (isStandingIdleTask(var3)) {
               var2.remove();
               var3.cancel();
            }
         }
      }
   }

   private static boolean isStandingIdleTask(NPCTask var0) {
      if (var0 != null && "Wait".equals(var0.type)) {
         String var1 = var0.getExtraString("source", "");
         return var1.isEmpty() || "IdleLeaf".equals(var1);
      } else {
         return false;
      }
   }

   private static boolean eligibleResident(IsoNPC var0) {
      return NPCManager.isBaseResident(var0) && !var0.isDead() && !var0.isAsleep() && var0.getVehicle() == null;
   }

   private static boolean validDevice(IsoWaveSignal var0) {
      return var0 != null && var0.getSquare() != null && var0.getObjectIndex() >= 0 && deviceData(var0) != null;
   }

   private static DeviceData deviceData(IsoWaveSignal var0) {
      try {
         return var0 != null ? var0.getDeviceData() : null;
      } catch (Throwable var2) {
         return null;
      }
   }

   private static boolean deviceIsOn(IsoWaveSignal var0) {
      DeviceData var1 = deviceData(var0);
      return var1 != null && var1.getIsTurnedOn();
   }

   private static boolean deviceHasMedia(IsoWaveSignal var0) {
      DeviceData var1 = deviceData(var0);
      return var1 != null && var1.hasMedia();
   }

   private static boolean deviceCanRun(DeviceData var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.getIsTurnedOn() && var0.getPower() > 0.0F || var0.canBePoweredHere() || var0.getIsBatteryPowered() && var0.getPower() > 0.0F;
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static IsoWaveSignal sessionDevice(SafehouseLeisureSystem.Session var0) {
      if (var0 == null) {
         return null;
      } else {
         return (IsoWaveSignal)(var0.radio != null ? var0.radio : var0.television);
      }
   }

   private static boolean usesInsertedMedia(SafehouseLeisureSelector.Activity var0) {
      return var0 == SafehouseLeisureSelector.Activity.WATCH_VHS || var0 == SafehouseLeisureSelector.Activity.LISTEN_MUSIC;
   }

   private static boolean isRestartOnlyActivity(SafehouseLeisureSelector.Activity var0) {
      return var0 == SafehouseLeisureSelector.Activity.LISTEN_RADIO
         || var0 == SafehouseLeisureSelector.Activity.LISTEN_MUSIC
         || var0 == SafehouseLeisureSelector.Activity.SMOKE
         || var0 == SafehouseLeisureSelector.Activity.OBSERVE_WINDOW
         || var0 == SafehouseLeisureSelector.Activity.WRITE_JOURNAL
         || var0 == SafehouseLeisureSelector.Activity.PLAN_MAP
         || var0 == SafehouseLeisureSelector.Activity.CHECK_WEAPON
         || var0 == SafehouseLeisureSelector.Activity.PREPARE_AMMUNITION
         || var0 == SafehouseLeisureSelector.Activity.CHECK_TOOL
         || var0 == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING
         || var0 == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE
         || var0 == SafehouseLeisureSelector.Activity.INSPECT_SECURITY
         || var0 == SafehouseLeisureSelector.Activity.BATHE;
   }

   private static SafehouseLeisureSystem.Phase postPickupPhase(SafehouseLeisureSystem.Session var0) {
      if (var0 == null) {
         return SafehouseLeisureSystem.Phase.DONE;
      } else if (usesInsertedMedia(var0.activity)) {
         return SafehouseLeisureSystem.Phase.MOVE_DEVICE_PREPARE;
      } else if (var0.activity == SafehouseLeisureSelector.Activity.PLAN_MAP && var0.seat == null && var0.strollTarget != null) {
         return SafehouseLeisureSystem.Phase.MOVE_STROLL;
      } else {
         return var0.activity != SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING && var0.activity != SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE
            ? activityStartPhase(var0)
            : SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
      }
   }

   private static void rememberInitialDeviceState(SafehouseLeisureSystem.Session var0) {
      DeviceData var1 = deviceData(sessionDevice(var0));
      if (var0 != null && var1 != null) {
         var0.wasDeviceOn = var1.getIsTurnedOn();
         var0.wasTvOn = var0.wasDeviceOn;
         var0.wasMediaPresent = var1.hasMedia();
         var0.wasMediaPlaying = var1.isPlayingMedia();
      }
   }

   private static void rememberInitialMediaState(SafehouseLeisureSystem.Session var0) {
      rememberInitialDeviceState(var0);
   }

   private static boolean ensureTemporaryProps(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.npc != null) {
         if (var0.primaryProp == null
            || !LeisureTemporaryItemManager.isTemporary(var0.primaryProp)
            || var0.activity == SafehouseLeisureSelector.Activity.WRITE_JOURNAL
               && (var0.secondaryProp == null || !LeisureTemporaryItemManager.isTemporary(var0.secondaryProp))) {
            String var1 = LeisureTemporaryItemManager.begin(var0.npc, var0.activity);
            if (var1 == null) {
               return false;
            } else {
               String var2;
               String var3;
               String var4;
               String var5;
               if (var0.activity == SafehouseLeisureSelector.Activity.SMOKE) {
                  var2 = "Base.CigaretteSingle";
                  var3 = "Base.LighterDisposable";
                  var4 = "smoking prop";
                  var5 = "ignition prop";
               } else {
                  if (var0.activity != SafehouseLeisureSelector.Activity.WRITE_JOURNAL) {
                     return false;
                  }

                  var2 = "Base.Journal";
                  var3 = "Base.Pen";
                  var4 = "journal prop";
                  var5 = "writing-tool prop";
               }

               InventoryItem var6 = LeisureTemporaryItemManager.spawn(var0.npc, var1, var0.activity, var4, var2);
               InventoryItem var7 = LeisureTemporaryItemManager.spawn(var0.npc, var1, var0.activity, var5, var3);
               if (var6 != null && var7 != null) {
                  long var8 = System.currentTimeMillis();
                  if (reserveSessionResource(var0, var6, SafehouseLeisureSystem.ResourceKind.ITEM, var8)
                     && reserveSessionResource(var0, var7, SafehouseLeisureSystem.ResourceKind.ITEM, var8)) {
                     var0.primaryProp = var6;
                     var0.secondaryProp = var7;
                     var0.temporaryItemToken = var1;
                     return true;
                  } else {
                     LeisureTemporaryItemManager.cleanupToken(var1, "temporary leisure prop reservation failed");
                     releaseKey(var6, var0.owner);
                     releaseKey(var7, var0.owner);
                     var0.reservedResources.remove(var6);
                     var0.reservedResources.remove(var7);
                     return false;
                  }
               } else {
                  LeisureTemporaryItemManager.cleanupToken(var1, "temporary leisure prop creation failed");
                  return false;
               }
            }
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean hasTrait(IsoNPC var0, CharacterTrait var1) {
      try {
         return var0 != null && var1 != null && var0.hasTrait(var1);
      } catch (Throwable var3) {
         return false;
      }
   }

   private static float weatherObservationInterest() {
      try {
         ClimateManager var0 = ClimateManager.getInstance();
         return var0 == null ? 0.0F : (!var0.isRaining() && !var0.isSnowing() ? 0.0F : 0.55F) + var0.getFogIntensity() * 0.25F + var0.getWindIntensity() * 0.2F;
      } catch (Throwable var1) {
         return 0.0F;
      }
   }

   private static boolean validWindowTarget(IsoWindow var0, NPCMoveTargets.Point var1) {
      if (var0 != null && var1 != null && var0.getSquare() != null && var0.getObjectIndex() >= 0 && var0.isExterior() && !var0.isBarricaded()) {
         try {
            if (var0.HasCurtains() != null && !var0.HasCurtains().IsOpen()) {
               return false;
            } else {
               IsoGridSquare var2 = var0.getIndoorSquare();
               IsoGridSquare var3 = var0.getOppositeSquare();
               return var2 != null
                  && var3 != null
                  && var3.isOutside()
                  && var2.getX() == (int)Math.floor(var1.x)
                  && var2.getY() == (int)Math.floor(var1.y)
                  && var2.getZ() == var1.z;
            }
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static IsoGridSquare squareFor(NPCMoveTargets.Point var0) {
      try {
         return var0 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null
            ? IsoWorld.instance.currentCell.getGridSquare((int)Math.floor(var0.x), (int)Math.floor(var0.y), var0.z)
            : null;
      } catch (Throwable var2) {
         return null;
      }
   }

   private static boolean isCarried(IsoNPC var0, InventoryItem var1) {
      return var0 != null && var1 != null && var1.getContainer() == var0.getInventory();
   }

   private static boolean isWorn(IsoNPC var0, InventoryItem var1) {
      try {
         return var0 != null && var1 != null && var0.getWornItems() != null && var0.getWornItems().contains(var1);
      } catch (Throwable var3) {
         return false;
      }
   }

   private static void settleWetClothingState(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.wetClothing != null) {
         Clothing var2 = var1.wetClothing;
         Clothing var3 = var1.clothingReplacement;
         if (var3 == null) {
            if (!isWorn(var0, var2) && SafehouseEquipmentReadiness.isInventoryOwned(var0, var2) && var2.getBodyLocation() != null) {
               try {
                  var0.setWornItem(var2.getBodyLocation(), var2);
               } catch (Throwable var5) {
               }
            }
         } else if (!isWorn(var0, var3) && !isWorn(var0, var2)) {
            if (SafehouseEquipmentReadiness.isInventoryOwned(var0, var3) && var3.getBodyLocation() != null && var3.getWetness() <= 20.0F) {
               try {
                  var0.setWornItem(var3.getBodyLocation(), var3);
               } catch (Throwable var7) {
               }
            } else if (SafehouseEquipmentReadiness.isInventoryOwned(var0, var2) && var2.getBodyLocation() != null) {
               try {
                  var0.setWornItem(var2.getBodyLocation(), var2);
               } catch (Throwable var6) {
               }
            }
         }
      }
   }

   private static void settleDeviceMaintenanceState(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.devicePlan != null && var0.devicePlan.turnOff && var0.deviceItem != null) {
         try {
            if (var0.devicePlan.kind == SafehouseResidentUpkeep.DeviceKind.RADIO) {
               DeviceData var1 = ((Radio)var0.deviceItem).getDeviceData();
               if (var1 != null && var1.getIsTurnedOn()) {
                  var1.setIsTurnedOn(false);
               }
            } else if (var0.deviceItem.isActivated()) {
               var0.deviceItem.setActivated(false);
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static void rememberGeneratedBattery(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.upkeepInventoryBefore != null && var1.returnItemOverride == null && var1.generatedBattery == null) {
         InventoryItem var2 = null;
         float var3 = Float.MAX_VALUE;

         for (InventoryItem var5 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
            if (!var1.upkeepInventoryBefore.contains(var5) && SafehouseResidentUpkeep.isBattery(var5) && var5 != var1.replacementBattery) {
               float var6 = SafehouseResidentUpkeep.batteryPower(var5);
               if (!(var6 > 0.120000005F) && (var2 == null || var6 < var3)) {
                  var2 = var5;
                  var3 = var6;
               }
            }
         }

         if (var2 != null) {
            var1.generatedBattery = var2;
            if (var1.devicePlan != null && var1.devicePlan.kind == SafehouseResidentUpkeep.DeviceKind.FLASHLIGHT && var1.devicePlan.replaceBattery) {
               var1.generatedBatteryWasFavorite = var2.isFavorite();
               if (!var2.isFavorite()) {
                  try {
                     var2.setFavorite(true);
                     var1.generatedBatteryProtected = true;
                  } catch (Throwable var9) {
                  }
               }
            }

            synchronized (SafehouseLeisureSystem.class) {
               reserveSessionResource(var1, var2, SafehouseLeisureSystem.ResourceKind.ITEM, System.currentTimeMillis());
            }
         }
      }
   }

   private static void chooseUpkeepReturnItem(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var1 != null && var1.itemRef != null) {
         if (var1.activity == SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING) {
            if (var1.clothingReplacement != null && isWorn(var0, var1.clothingReplacement)) {
               var1.returnItemOverride = var1.wetClothing;
            } else {
               var1.returnItemOverride = var1.clothingReplacement;
            }
         } else if (var1.activity == SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE) {
            rememberGeneratedBattery(var0, var1);
            restoreGeneratedBatteryFavorite(var1);
            var1.returnItemOverride = var1.generatedBattery != null
               ? var1.generatedBattery
               : (SafehouseEquipmentReadiness.isInventoryOwned(var0, var1.replacementBattery) ? var1.replacementBattery : null);
         }
      }
   }

   private static void restoreGeneratedBatteryFavorite(SafehouseLeisureSystem.Session var0) {
      if (var0 != null && var0.generatedBattery != null && var0.generatedBatteryProtected) {
         try {
            var0.generatedBattery.setFavorite(var0.generatedBatteryWasFavorite);
         } catch (Throwable var2) {
         }

         var0.generatedBatteryProtected = false;
      }
   }

   private static InventoryItem upkeepReturnItem(SafehouseLeisureSystem.Session var0) {
      if (var0 == null) {
         return null;
      } else if (var0.returnItemOverride != null) {
         return var0.returnItemOverride;
      } else {
         return var0.activity != SafehouseLeisureSelector.Activity.MANAGE_WET_CLOTHING && var0.activity != SafehouseLeisureSelector.Activity.MAINTAIN_DEVICE
            ? var0.item()
            : null;
      }
   }

   private static void captureEquipmentState(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && !var1.equipmentStateCaptured) {
         var1.originalPrimaryHand = var0.getPrimaryHandItem();
         var1.originalSecondaryHand = var0.getSecondaryHandItem();
         var1.equipmentStateCaptured = true;
      }
   }

   private static void equipFirearmForAmmoAction(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && var1.firearm != null) {
         captureEquipmentState(var0, var1);
         HandWeapon var2 = var1.firearm;

         try {
            InventoryItem var3 = var0.getPrimaryHandItem();
            if (var3 != var2) {
               if (var0.getSecondaryHandItem() == var3) {
                  var0.setSecondaryHandItem(null);
               }

               var0.setPrimaryHandItem(null);
               var0.setPrimaryHandItem(var2);
            }

            if (var2.isRequiresEquippedBothHands()) {
               var0.setSecondaryHandItem(var2);
            }
         } catch (Throwable var4) {
            DebugLog.log("[NPCFW] Could not temporarily equip firearm for " + var1.owner + ": " + var4.getMessage());
         }
      }
   }

   private static void rememberOriginalItemContainer(SafehouseLeisureSystem.Session var0, InventoryItem var1) {
      if (var0 != null && var1 != null && !var0.originalItemContainers.containsKey(var1)) {
         var0.originalItemContainers.put(var1, var1.getContainer());
      }
   }

   private static Set<InventoryItem> inventoryIdentitySet(IsoNPC var0) {
      Set var1 = Collections.newSetFromMap(new IdentityHashMap());
      var1.addAll(SafehouseEquipmentReadiness.inventoryItems(var0));
      return var1;
   }

   private static void rememberGeneratedAmmunition(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null
         && var1 != null
         && var1.ammoAction == SafehouseEquipmentReadiness.AmmoAction.UNLOAD_MAGAZINE
         && var1.ammoStepInventory != null
         && var1.ammoTarget != null) {
         ItemContainer var2 = var1.originalItemContainers.get(var1.ammoTarget);
         if (var2 == null) {
            var2 = var0.getInventory();
         }

         String var3 = SafehouseEquipmentReadiness.ammoType(var1.firearm);

         for (InventoryItem var5 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
            if (!var1.ammoStepInventory.contains(var5) && var5 != null && var5.getFullType() != null && var5.getFullType().equalsIgnoreCase(var3)) {
               var1.originalItemContainers.put(var5, var2);
            }
         }
      }
   }

   private static void restoreEquipmentState(IsoNPC var0, SafehouseLeisureSystem.Session var1) {
      if (var0 != null && var1 != null && !var1.equipmentStateRestored) {
         if (!var1.equipmentStateCaptured) {
            var1.equipmentStateRestored = true;
         } else {
            for (Entry var3 : new ArrayList<>(var1.originalItemContainers.entrySet())) {
               InventoryItem var4 = (InventoryItem)var3.getKey();
               ItemContainer var5 = (ItemContainer)var3.getValue();
               if (var4 != null && var5 != null && var4.getContainer() != var5 && SafehouseEquipmentReadiness.isInventoryOwned(var0, var4)) {
                  boolean var6 = var5 == var0.getInventory();
                  if (!var6) {
                     try {
                        var6 = var5.isInCharacterInventory(var0);
                     } catch (Throwable var12) {
                        var6 = false;
                     }
                  }

                  if (var6) {
                     try {
                        var5.AddItem(var4);
                        var5.setDrawDirty(true);
                        var0.getInventory().setDrawDirty(true);
                     } catch (Throwable var11) {
                        DebugLog.log(
                           "[NPCFW] Could not restore ammunition container npc=" + var1.owner + " item=" + var4.getFullType() + ": " + var11.getMessage()
                        );
                     }
                  }
               }
            }

            boolean var13 = var1.activity == SafehouseLeisureSelector.Activity.CHECK_TOOL && var1.returnStorage != null;
            if (var13 && SafehouseEquipmentReadiness.isInventoryOwned(var0, var1.equipmentItem)) {
               try {
                  var0.removeFromHands(var1.equipmentItem);
               } catch (Throwable var10) {
               }
            }

            InventoryItem var14 = var1.originalPrimaryHand;
            InventoryItem var15 = var1.originalSecondaryHand;
            if (var13 && var14 == var1.equipmentItem) {
               var14 = null;
            }

            if (var13 && var15 == var1.equipmentItem) {
               var15 = null;
            }

            if (!SafehouseEquipmentReadiness.isInventoryOwned(var0, var14)) {
               var14 = null;
            }

            if (!SafehouseEquipmentReadiness.isInventoryOwned(var0, var15)) {
               var15 = null;
            }

            try {
               var0.setPrimaryHandItem(var14);
            } catch (Throwable var9) {
            }

            try {
               var0.setSecondaryHandItem(var15);
            } catch (Throwable var8) {
            }

            var1.equipmentStateRestored = true;
         }
      }
   }

   private static float stat(IsoNPC var0, CharacterStat var1) {
      try {
         return var0.getStats().get(var1);
      } catch (Throwable var3) {
         return 0.0F;
      }
   }

   private static ArrayList<SafehouseLeisureIndex.StoredItem> availableStoredItems(List<SafehouseLeisureIndex.StoredItem> var0, String var1) {
      ArrayList var2 = new ArrayList();
      if (var0 == null) {
         return var2;
      } else {
         for (SafehouseLeisureIndex.StoredItem var4 : var0) {
            if (var4 != null && var4.isStillStored() && isReservationAvailable(var4.item, var1)) {
               var2.add(var4);
            }
         }

         return var2;
      }
   }

   private static ArrayList<IsoRadio> usableRadios(IsoNPC var0, List<IsoRadio> var1, IsoRadio var2) {
      ArrayList<IsoRadio> var3 = new ArrayList();
      if (var1 == null) {
         return var3;
      } else {
         String var4 = ownerKey(var0);

         for (IsoRadio var6 : nearestFirst(var0, var1, var2)) {
            DeviceData var7 = deviceData(var6);
            if (validDevice(var6)
               && var7 != null
               && !var7.getIsTelevision()
               && isReservationAvailable(var6, var4)
               && deviceCanRun(var7)
               && NPCContainerAccess.bestObjectInteractionPoint(var0, var6) != null) {
               var3.add(var6);
               if (var3.size() >= 3) {
                  break;
               }
            }
         }

         var3.sort(
            (var2x, var3x) -> Float.compare(
               squareDistanceSq(var0, var2x.getSquare()) + (var2x == var2 ? -12.0F : 0.0F),
               squareDistanceSq(var0, var3x.getSquare()) + (var3x == var2 ? -12.0F : 0.0F)
            )
         );
         return var3;
      }
   }

   private static ArrayList<IsoRadio> liveRadioTargets(List<IsoRadio> var0) {
      ArrayList var1 = new ArrayList();
      if (var0 == null) {
         return var1;
      } else {
         for (IsoRadio var3 : var0) {
            DeviceData var4 = deviceData(var3);
            if (var4 != null && !var4.isPlayingMedia()) {
               var1.add(var3);
            }
         }

         return var1;
      }
   }

   private static ArrayList<SafehouseLeisureSystem.MusicChoice> musicChoices(
      IsoNPC var0, List<IsoRadio> var1, List<SafehouseLeisureIndex.StoredItem> var2, InventoryItem var3, IsoRadio var4
   ) {
      ArrayList<MusicChoice> var5 = new ArrayList();
      ArrayList var6 = availableStoredItems(var2, ownerKey(var0));
      if (var1 == null) {
         return var5;
      } else {
         label72:
         for (IsoRadio var8 : var1) {
            DeviceData var9 = deviceData(var8);
            if (var9 != null) {
               float var10 = squareDistanceSq(var0, var8.getSquare()) + (var8 == var4 ? -12.0F : 0.0F);
               if (var9.hasMedia() && var9.getMediaType() == 0) {
                  var5.add(new SafehouseLeisureSystem.MusicChoice(var8, null, var10));
               } else if (!var9.hasMedia()) {
                  Iterator var11 = var6.iterator();

                  while (true) {
                     SafehouseLeisureIndex.StoredItem var12;
                     while (true) {
                        if (!var11.hasNext()) {
                           continue label72;
                        }

                        var12 = (SafehouseLeisureIndex.StoredItem)var11.next();
                        if (var12 != null && var12.item != null) {
                           try {
                              if (var9.getMediaType() != var12.item.getMediaType()) {
                                 continue;
                              }
                              break;
                           } catch (Throwable var14) {
                           }
                        }
                     }

                     float var13 = var10 + (var12.item == var3 ? -10.0F : 0.0F);
                     var5.add(new SafehouseLeisureSystem.MusicChoice(var8, var12, var13));
                  }
               }
            }
         }

         var5.sort((var0x, var1x) -> Float.compare(var0x.score, var1x.score));
         return var5;
      }
   }

   private static ArrayList<SafehouseLeisureSystem.WindowTarget> windowTargets(IsoNPC var0, List<IsoWindow> var1, IsoWindow var2) {
      ArrayList<WindowTarget> var3 = new ArrayList();
      if (var0 != null && var1 != null) {
         String var4 = ownerKey(var0);

         for (IsoWindow var6 : nearestFirst(var0, var1, var2)) {
            if (var6 != null
               && var6.getSquare() != null
               && var6.getObjectIndex() >= 0
               && var6.isExterior()
               && !var6.isBarricaded()
               && isReservationAvailable(var6, var4)) {
               try {
                  if (var6.HasCurtains() != null && !var6.HasCurtains().IsOpen()) {
                     continue;
                  }
               } catch (Throwable var12) {
               }

               IsoGridSquare var7 = var6.getIndoorSquare();
               IsoGridSquare var8 = var6.getOppositeSquare();
               if (var7 != null && var8 != null && var8.isOutside() && insideSafehouse(var0, var7) && !blocksDoorway(var7)) {
                  NPCMoveTargets.Point var9 = new NPCMoveTargets.Point(var7.getX() + 0.5F, var7.getY() + 0.5F, var7.getZ());
                  if (validWindowTarget(var6, var9)) {
                     try {
                        if (!var0.canStandAt(var9.x, var9.y, var9.z)) {
                           continue;
                        }
                     } catch (Throwable var11) {
                        continue;
                     }

                     float var10 = squareDistanceSq(var0, var7) + (var6 == var2 ? -12.0F : 0.0F);
                     var3.add(new SafehouseLeisureSystem.WindowTarget(var6, var7, var9, var10));
                     if (var3.size() >= 3) {
                        break;
                     }
                  }
               }
            }
         }

         var3.sort((var0x, var1x) -> Float.compare(var0x.score, var1x.score));
         return var3;
      } else {
         return var3;
      }
   }

   private static IsoRadio preferredRadio(List<IsoRadio> var0, IsoRadio var1) {
      if (var0 == null || var0.isEmpty()) {
         return null;
      } else if (var1 != null && var0.contains(var1)) {
         return var1;
      } else {
         int var2 = Math.min(3, var0.size());
         return (IsoRadio)var0.get(Rand.Next(var2));
      }
   }

   private static SafehouseLeisureSystem.MusicChoice preferredMusicChoice(List<SafehouseLeisureSystem.MusicChoice> var0, InventoryItem var1, IsoRadio var2) {
      if (var0 != null && !var0.isEmpty()) {
         for (SafehouseLeisureSystem.MusicChoice var4 : var0) {
            if (var4 != null && var4.radio == var2 && (var1 == null || var4.media != null && var4.media.item == var1)) {
               return var4;
            }
         }

         return (SafehouseLeisureSystem.MusicChoice)var0.get(Rand.Next(Math.min(3, var0.size())));
      } else {
         return null;
      }
   }

   private static SafehouseLeisureSystem.WindowTarget preferredWindowTarget(List<SafehouseLeisureSystem.WindowTarget> var0, IsoWindow var1) {
      if (var0 != null && !var0.isEmpty()) {
         for (SafehouseLeisureSystem.WindowTarget var3 : var0) {
            if (var3 != null && var3.window == var1) {
               return var3;
            }
         }

         return (SafehouseLeisureSystem.WindowTarget)var0.get(Rand.Next(Math.min(3, var0.size())));
      } else {
         return null;
      }
   }

   private static NPCMoveTargets.Point selectPersonalStandingPoint(IsoNPC var0, FactionBase var1) {
      if (var0 != null && var1 != null && var1.areas != null && !var1.areas.isEmpty() && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         IsoCell var2 = IsoWorld.instance.currentCell;
         int var3 = (int)Math.floor(var0.getX());
         int var4 = (int)Math.floor(var0.getY());
         int var5 = (int)Math.floor(var0.getZ());
         String var6 = ownerKey(var0);

         for (int var7 = 0; var7 < 24; var7++) {
            FactionBase.Area var8 = var1.areas.get(Rand.Next(var1.areas.size()));
            if (var8 != null) {
               int var9 = Rand.Next(var8.minX, var8.maxX + 1);
               int var10 = Rand.Next(var8.minY, var8.maxY + 1);
               float var11 = var9 - var3;
               float var12 = var10 - var4;
               float var13 = var11 * var11 + var12 * var12;
               if (!(var13 < 1.0F) && !(var13 > 49.0F)) {
                  IsoGridSquare var14 = var2.getGridSquare(var9, var10, var5);
                  if (var14 != null && insideSafehouse(var0, var14) && !blocksDoorway(var14) && isReservationAvailable(var14, var6)) {
                     try {
                        if (var14.hasFloor() && var14.isFree(true) && var0.canStandAt(var9 + 0.5F, var10 + 0.5F, var5)) {
                           return new NPCMoveTargets.Point(var9 + 0.5F, var10 + 0.5F, var5);
                        }
                     } catch (Throwable var16) {
                     }
                  }
               }
            }
         }

         IsoGridSquare var17 = var2.getGridSquare(var3, var4, var5);
         return var17 != null && insideSafehouse(var0, var17) && !blocksDoorway(var17) && isReservationAvailable(var17, var6)
            ? new NPCMoveTargets.Point(var0.getX(), var0.getY(), var5)
            : null;
      } else {
         return null;
      }
   }

   private static NPCMoveTargets.Point selectStrollPoint(IsoNPC var0, FactionBase var1) {
      if (var0 != null && var1 != null && var1.areas != null && !var1.areas.isEmpty()) {
         IsoCell var2 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
         if (var2 == null) {
            return null;
         } else {
            int var3 = (int)Math.floor(var0.getX());
            int var4 = (int)Math.floor(var0.getY());
            int var5 = (int)Math.floor(var0.getZ());

            for (int var6 = 0; var6 < 28; var6++) {
               FactionBase.Area var7 = var1.areas.get(Rand.Next(var1.areas.size()));
               if (var7 != null) {
                  int var8 = Rand.Next(var7.minX, var7.maxX + 1);
                  int var9 = Rand.Next(var7.minY, var7.maxY + 1);
                  float var10 = var8 - var3;
                  float var11 = var9 - var4;
                  float var12 = var10 * var10 + var11 * var11;
                  if (!(var12 < 9.0F) && !(var12 > 144.0F)) {
                     IsoGridSquare var13 = var2.getGridSquare(var8, var9, var5);
                     if (var13 != null && insideSafehouse(var0, var13) && !blocksDoorway(var13)) {
                        try {
                           if (var13.hasFloor() && var13.isFree(true) && var0.canStandAt(var8 + 0.5F, var9 + 0.5F, var5)) {
                              return new NPCMoveTargets.Point(var8 + 0.5F, var9 + 0.5F, var5);
                           }
                        } catch (Throwable var15) {
                        }
                     }
                  }
               }
            }

            return null;
         }
      } else {
         return null;
      }
   }

   private static ArrayList<SafehouseLeisureSystem.SecurityTarget> selectSecurityRoute(IsoNPC var0, List<IsoObject> var1) {
      return selectSecurityRoute(var0, var1, false);
   }

   private static ArrayList<SafehouseLeisureSystem.SecurityTarget> selectSecurityRoute(IsoNPC var0, List<IsoObject> var1, boolean var2) {
      ArrayList<SecurityTarget> var3 = new ArrayList();
      if (var0 != null && var1 != null) {
         String var4 = ownerKey(var0);
         int var5 = var2 ? Integer.MAX_VALUE : Math.min(4, 2 + Rand.Next(3));
         ArrayList<IsoObject> var6 = nearestFirst(var0, var1, null);
         var6.sort((var0x, var1x) -> Boolean.compare(isSecurityAccessOpen(var1x), isSecurityAccessOpen(var0x)));

         for (IsoObject var8 : var6) {
            if (validSecurityAccess(var8) && (!var2 || isSecurityAccessOpen(var8)) && isReservationAvailable(var8, var4)) {
               NPCMoveTargets.Point var9 = NPCContainerAccess.bestObjectInteractionPoint(var0, var8);
               if (var9 != null) {
                  float var10 = var9.x - var0.getX();
                  float var11 = var9.y - var0.getY();
                  float var12 = var10 * var10 + var11 * var11 + (isSecurityAccessOpen(var8) ? -1000.0F : 0.0F) + Rand.Next(0.0F, 1.0F);
                  var3.add(new SafehouseLeisureSystem.SecurityTarget(var8, var9, var12));
                  if (var3.size() >= var5) {
                     break;
                  }
               }
            }
         }

         var3.sort((var0x, var1x) -> Float.compare(var0x.score, var1x.score));
         return var3;
      } else {
         return var3;
      }
   }

   private static boolean validSecurityAccess(IsoObject var0) {
      if (var0 != null && var0.getSquare() != null && var0.getObjectIndex() >= 0) {
         IsoGridSquare var1 = null;

         try {
            if (var0 instanceof IsoWindow) {
               IsoWindow var2 = (IsoWindow)var0;
               if (!var2.isExterior() || var2.isDestroyed() || var2.isBarricaded()) {
                  return false;
               }

               var1 = var2.getOppositeSquare();
            } else if (var0 instanceof IsoDoor) {
               IsoDoor var5 = (IsoDoor)var0;
               if (var5.isDestroyed() || var5.isBarricaded()) {
                  return false;
               }

               var1 = var5.getOppositeSquare();
            } else {
               if (!(var0 instanceof IsoThumpable)) {
                  return false;
               }

               IsoThumpable var6 = (IsoThumpable)var0;
               if (!var6.isDoor() || var6.isDestroyed() || var6.isBarricaded()) {
                  return false;
               }

               var1 = var6.getOppositeSquare();
            }

            return var1 != null && var0.getSquare().isOutside() != var1.isOutside();
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isSecurityAccessOpen(IsoObject var0) {
      try {
         if (var0 instanceof IsoWindow) {
            return ((IsoWindow)var0).IsOpen();
         }

         if (var0 instanceof IsoDoor) {
            return ((IsoDoor)var0).IsOpen();
         }

         if (var0 instanceof IsoThumpable) {
            IsoThumpable var1 = (IsoThumpable)var0;
            return var1.isDoor() && var1.IsOpen();
         }
      } catch (Throwable var2) {
      }

      return false;
   }

   private static boolean wetItemCoolingDown(String var0, int var1, double var2) {
      synchronized (SafehouseLeisureSystem.class) {
         Map var5 = WET_ITEM_READY_WORLD_HOURS.get(var0);
         if (var5 == null) {
            return false;
         } else {
            Double var6 = (Double)var5.get(var1);
            if (var6 == null) {
               return false;
            } else if (var6 <= var2) {
               var5.remove(var1);
               if (var5.isEmpty()) {
                  WET_ITEM_READY_WORLD_HOURS.remove(var0);
               }

               return false;
            } else {
               return true;
            }
         }
      }
   }

   private static void markWetItemAttempt(String var0, int var1, double var2) {
      synchronized (SafehouseLeisureSystem.class) {
         WET_ITEM_READY_WORLD_HOURS.computeIfAbsent(var0, var0x -> new HashMap<>()).put(var1, var2 + 6.0);
      }
   }

   private static SafehouseLeisureSelector.Weights applyActivityCooldowns(SafehouseLeisureSelector.Weights var0, String var1, double var2) {
      if (var0 != null && var1 != null) {
         SafehouseLeisureSelector.Weights var4 = var0;
         synchronized (SafehouseLeisureSystem.class) {
            EnumMap var6 = ACTIVITY_READY_WORLD_HOURS.get(var1);
            if (var6 == null) {
               return var0;
            } else {
               SafehouseLeisureSelector.Activity var7 = null;
               double var8 = Double.MAX_VALUE;
               Iterator var10 = var6.entrySet().iterator();

               while (var10.hasNext()) {
                  Entry var11 = (Entry)var10.next();
                  if (var11.getValue() != null && !((Double)var11.getValue() <= var2)) {
                     if (activityWeight(var4, (SafehouseLeisureSelector.Activity)var11.getKey()) > 0.0F && (Double)var11.getValue() < var8) {
                        var8 = (Double)var11.getValue();
                        var7 = (SafehouseLeisureSelector.Activity)var11.getKey();
                     }

                     var0 = SafehouseLeisureSelector.blocked(var0, (SafehouseLeisureSelector.Activity)var11.getKey());
                  } else {
                     var10.remove();
                  }
               }

               if (var6.isEmpty()) {
                  ACTIVITY_READY_WORLD_HOURS.remove(var1);
               }

               if (var0.total <= 0.0F && var4.total > 0.0F && var7 != null) {
                  var0 = SafehouseLeisureSelector.only(var4, var7);
               }

               return var0;
            }
         }
      } else {
         return var0;
      }
   }

   private static float activityWeight(SafehouseLeisureSelector.Weights var0, SafehouseLeisureSelector.Activity var1) {
      if (var0 != null && var1 != null) {
         switch (var1) {
            case READ:
               return var0.read;
            case WATCH_TV:
               return var0.television;
            case WATCH_VHS:
               return var0.vhs;
            case REST:
               return var0.rest;
            case EXERCISE:
               return var0.exercise;
            case LISTEN_RADIO:
               return var0.radio;
            case LISTEN_MUSIC:
               return var0.music;
            case SMOKE:
               return var0.smoke;
            case WRITE_JOURNAL:
               return var0.journal;
            case PLAN_MAP:
               return var0.map;
            case CHECK_WEAPON:
               return var0.weapon;
            case CHECK_TOOL:
               return var0.tool;
            case MANAGE_WET_CLOTHING:
               return var0.wetClothing;
            case BATHE:
               return var0.bath;
            case STROLL:
               return var0.stroll;
            case OBSERVE_WINDOW:
               return var0.window;
            case PREPARE_AMMUNITION:
               return var0.ammunition;
            case MAINTAIN_DEVICE:
               return var0.device;
            case INSPECT_SECURITY:
               return var0.security;
            default:
               return 0.0F;
         }
      } else {
         return 0.0F;
      }
   }

   private static void coolDownActivity(IsoNPC var0, SafehouseLeisureSelector.Activity var1) {
      if (var0 != null && var1 != null) {
         String var2 = ownerKey(var0);
         double var3 = worldAgeHours();
         EnumMap var5 = ACTIVITY_READY_WORLD_HOURS.computeIfAbsent(var2, var0x -> new EnumMap<>(SafehouseLeisureSelector.Activity.class));
         var5.put(var1, var3 + activityCooldownHours(var1));
         NEXT_DECISION_WORLD_HOURS.put(var2, var3 + randomMinutes(1, 4) / 60.0);
      }
   }

   private static synchronized void markPostPriorityDecision(IsoNPC var0) {
      if (var0 != null) {
         POST_PRIORITY_DECISION_BUFFER.add(ownerKey(var0));
      }
   }

   private static double activityCooldownHours(SafehouseLeisureSelector.Activity var0) {
      switch (var0) {
         case READ:
            return 0.75;
         case WATCH_TV:
            return 1.25;
         case WATCH_VHS:
            return 4.0;
         case REST:
            return 1.0;
         case EXERCISE:
            return 12.0;
         case LISTEN_RADIO:
            return 1.5;
         case LISTEN_MUSIC:
            return 2.5;
         case SMOKE:
            return 1.0;
         case WRITE_JOURNAL:
            return 8.0;
         case PLAN_MAP:
            return 6.0;
         case CHECK_WEAPON:
            return 4.0;
         case CHECK_TOOL:
            return 6.0;
         case MANAGE_WET_CLOTHING:
            return 2.0;
         case BATHE:
            return 8.0;
         case STROLL:
            return 0.35;
         case OBSERVE_WINDOW:
            return 1.25;
         case PREPARE_AMMUNITION:
            return 2.0;
         case MAINTAIN_DEVICE:
            return 4.0;
         case INSPECT_SECURITY:
            return 3.0;
         default:
            return 0.5;
      }
   }

   private static int randomMinutes(int var0, int var1) {
      return var1 <= var0 ? var0 : Rand.Next(var0, var1 + 1);
   }

   private static float timeOfDay() {
      try {
         return GameTime.getInstance() != null ? GameTime.getInstance().getTimeOfDay() : 12.0F;
      } catch (Throwable var1) {
         return 12.0F;
      }
   }

   private static double worldAgeHours() {
      try {
         return GameTime.getInstance().getWorldAgeHours();
      } catch (Throwable var1) {
         return System.currentTimeMillis() / 3600000.0;
      }
   }

   private static float randomUnit() {
      return Rand.Next(1000000) / 1000000.0F;
   }

   private static String randomExercise() {
      int var0 = Rand.Next(3);
      return var0 == 0 ? "squats" : (var0 == 1 ? "pushups" : "situp");
   }

   private static <T> T randomElement(List<T> var0) {
      return (T)(var0 != null && !var0.isEmpty() ? var0.get(Rand.Next(var0.size())) : null);
   }

   private static String taskName(SafehouseLeisureSelector.Activity var0) {
      if (var0 == null) {
         return "IDLE";
      } else {
         switch (var0) {
            case READ:
               return "LEISURE_READING";
            case WATCH_TV:
               return "LEISURE_WATCHING_TV";
            case WATCH_VHS:
               return "LEISURE_WATCHING_VHS";
            case REST:
               return "LEISURE_RESTING";
            case EXERCISE:
               return "LEISURE_EXERCISING";
            case LISTEN_RADIO:
               return "LEISURE_LISTENING_RADIO";
            case LISTEN_MUSIC:
               return "LEISURE_LISTENING_MUSIC";
            case SMOKE:
               return "LEISURE_SMOKING";
            case WRITE_JOURNAL:
               return "LEISURE_WRITING_JOURNAL";
            case PLAN_MAP:
               return "LEISURE_PLANNING_MAP";
            case CHECK_WEAPON:
               return "LEISURE_CHECKING_WEAPON";
            case CHECK_TOOL:
               return "LEISURE_CHECKING_TOOL";
            case MANAGE_WET_CLOTHING:
               return "LEISURE_MANAGING_WET_CLOTHING";
            case BATHE:
               return "LEISURE_BATHING";
            case STROLL:
               return "LEISURE_STROLLING";
            case OBSERVE_WINDOW:
               return "LEISURE_OBSERVING_WINDOW";
            case PREPARE_AMMUNITION:
               return "LEISURE_PREPARING_AMMUNITION";
            case MAINTAIN_DEVICE:
               return "LEISURE_MAINTAINING_DEVICE";
            case INSPECT_SECURITY:
               return "LEISURE_INSPECTING_SECURITY";
            default:
               return "IDLE";
         }
      }
   }

   private static SafehouseLeisureSystem.Phase activityStartPhase(SafehouseLeisureSystem.Session var0) {
      return var0 != null && var0.seat != null ? SafehouseLeisureSystem.Phase.MOVE_SEAT : SafehouseLeisureSystem.Phase.QUEUE_ACTIVITY;
   }

   private static SafehouseLeisureSystem.ActivityRuntimeState runtimeStateFor(SafehouseLeisureSystem.Phase var0) {
      if (var0 == null) {
         return SafehouseLeisureSystem.ActivityRuntimeState.NONE;
      } else {
         switch (var0) {
            case MOVE_SOURCE:
            case MOVE_DEVICE_PREPARE:
            case MOVE_SEAT:
            case MOVE_STROLL:
            case SECURITY_MOVE:
            case MOVE_DEVICE_CLEANUP:
            case MOVE_RETURN:
               return SafehouseLeisureSystem.ActivityRuntimeState.MOVING_TO_TARGET;
            case TAKE_ITEM:
            case PREPARE_DEVICE:
            case QUEUE_ACTIVITY:
               return SafehouseLeisureSystem.ActivityRuntimeState.PREPARING;
            case STROLL_PAUSE:
            case WINDOW_OBSERVATION:
            case SECURITY_INSPECT:
            case ACTIVITY:
            case SEATED_LINGER:
               return SafehouseLeisureSystem.ActivityRuntimeState.ACTIVE;
            case GET_UP:
            case CLEANUP_DEVICE:
            case RETURN_ITEM:
               return SafehouseLeisureSystem.ActivityRuntimeState.CLEANING_UP;
            case DONE:
               return SafehouseLeisureSystem.ActivityRuntimeState.COMPLETED;
            default:
               return SafehouseLeisureSystem.ActivityRuntimeState.NONE;
         }
      }
   }

   private static boolean isWorkSuspension(SafehouseLeisureSystem.Session var0) {
      return var0 != null && "WORK".equals(var0.suspensionReason);
   }

   private static String currentTask(IsoNPC var0) {
      return var0 != null && var0.getNPCData() != null ? var0.getNPCData().currentSafehouseTask : null;
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null && !var1.isEmpty() ? var1 : "IDLE";
      }
   }

   private static String ownerKey(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null) {
         return var0.getNPCData().npcId;
      } else {
         return var0 != null ? "npc@" + System.identityHashCode(var0) : "unknown";
      }
   }

   private static SafehouseLeisureSystem.Session session(IsoNPC var0) {
      synchronized (SafehouseLeisureSystem.class) {
         return var0 != null ? SESSIONS.get(var0) : null;
      }
   }

   private static boolean reserveSelected(SafehouseLeisureSystem.Session var0) {
      if (var0 == null) {
         return false;
      } else if (var0.activity == SafehouseLeisureSelector.Activity.REST && var0.seat == null) {
         return false;
      } else {
         long var1 = System.currentTimeMillis();
         if (!reserveSessionResource(var0, var0.item(), SafehouseLeisureSystem.ResourceKind.ITEM, var1)) {
            return false;
         } else if (!reserveSessionResource(var0, var0.equipmentItem, SafehouseLeisureSystem.ResourceKind.ITEM, var1)) {
            releaseSession(var0);
            return false;
         } else if (!reserveSessionResource(var0, var0.wetClothing, SafehouseLeisureSystem.ResourceKind.ITEM, var1)
            || !reserveSessionResource(var0, var0.clothingReplacement, SafehouseLeisureSystem.ResourceKind.ITEM, var1)
            || !reserveSessionResource(var0, var0.replacementBattery, SafehouseLeisureSystem.ResourceKind.ITEM, var1)) {
            releaseSession(var0);
            return false;
         } else if (!reserveSessionResource(var0, var0.seat, SafehouseLeisureSystem.ResourceKind.FURNITURE, var1)) {
            releaseSession(var0);
            return false;
         } else if ((
               var0.activity == SafehouseLeisureSelector.Activity.WATCH_VHS
                  || var0.activity == SafehouseLeisureSelector.Activity.LISTEN_RADIO
                  || var0.activity == SafehouseLeisureSelector.Activity.LISTEN_MUSIC
            )
            && !reserveSessionResource(var0, sessionDevice(var0), SafehouseLeisureSystem.ResourceKind.DEVICE, var1)) {
            releaseSession(var0);
            return false;
         } else if (!reserveSessionResource(var0, var0.waterSource, SafehouseLeisureSystem.ResourceKind.OBJECT, var1)) {
            releaseSession(var0);
            return false;
         } else if (reserveSessionResource(var0, var0.window, SafehouseLeisureSystem.ResourceKind.OBJECT, var1)
            && reserveSessionResource(var0, var0.standingSquare, SafehouseLeisureSystem.ResourceKind.OBJECT, var1)) {
            if (var0.securityRoute != null) {
               for (SafehouseLeisureSystem.SecurityTarget var4 : var0.securityRoute) {
                  if (var4 == null || !reserveSessionResource(var0, var4.object, SafehouseLeisureSystem.ResourceKind.OBJECT, var1)) {
                     releaseSession(var0);
                     return false;
                  }
               }
            }

            return true;
         } else {
            releaseSession(var0);
            return false;
         }
      }
   }

   private static boolean reserveKey(Object var0, String var1, long var2) {
      return reserveKey(var0, var1, var2, SafehouseLeisureSystem.ResourceKind.OBJECT);
   }

   private static boolean reserveKey(Object var0, String var1, long var2, SafehouseLeisureSystem.ResourceKind var4) {
      if (var0 == null) {
         return true;
      } else {
         SafehouseLeisureSystem.Reservation var5 = RESERVATIONS.get(var0);
         if (var5 != null && var5.expiresAtMs > var2 && !var5.owner.equals(var1)) {
            return false;
         } else {
            RESERVATIONS.put(
               var0, new SafehouseLeisureSystem.Reservation(var1, var2 + 30000L, var4 != null ? var4 : SafehouseLeisureSystem.ResourceKind.OBJECT)
            );
            return true;
         }
      }
   }

   private static synchronized boolean reserveSessionResource(
      SafehouseLeisureSystem.Session var0, Object var1, SafehouseLeisureSystem.ResourceKind var2, long var3
   ) {
      if (var1 == null) {
         return true;
      } else if (var2 == SafehouseLeisureSystem.ResourceKind.FURNITURE && var1 instanceof IsoObject) {
         IsoObject var5 = (IsoObject)var1;
         ArrayList<IsoObject> var6 = furnitureParts(var5);

         for (IsoObject var8 : var6) {
            if (!isReservationAvailable(var8, var0.owner)) {
               return false;
            }
         }

         for (IsoObject var10 : var6) {
            reserveKey(var10, var0.owner, var3, var2);
            var0.reservedResources.put(var10, var2);
         }

         return true;
      } else if (!reserveKey(var1, var0.owner, var3, var2)) {
         return false;
      } else {
         var0.reservedResources.put(var1, var2);
         return true;
      }
   }

   private static boolean isReservationAvailable(Object var0, String var1) {
      if (var0 == null) {
         return true;
      } else {
         synchronized (SafehouseLeisureSystem.class) {
            long var3 = System.currentTimeMillis();
            SafehouseLeisureSystem.Reservation var5 = RESERVATIONS.get(var0);
            return var5 == null || var5.expiresAtMs <= var3 || var5.owner.equals(var1);
         }
      }
   }

   private static void renew(SafehouseLeisureSystem.Session var0) {
      if (var0 != null) {
         synchronized (SafehouseLeisureSystem.class) {
            long var2 = System.currentTimeMillis();

            for (Object var5 : var0.reservedResources.keySet()) {
               renewKey(var5, var0.owner, var2);
            }
         }
      }
   }

   private static void renewKey(Object var0, String var1, long var2) {
      if (var0 != null) {
         SafehouseLeisureSystem.Reservation var4 = RESERVATIONS.get(var0);
         if (var4 != null && var4.owner.equals(var1)) {
            var4.expiresAtMs = var2 + 30000L;
         }
      }
   }

   private static void releaseSession(SafehouseLeisureSystem.Session var0) {
      if (var0 != null) {
         for (Object var2 : new ArrayList<>(var0.reservedResources.keySet())) {
            releaseKey(var2, var0.owner);
         }

         var0.reservedResources.clear();
         releaseKey(var0.item(), var0.owner);
         releaseKey(var0.equipmentItem, var0.owner);
         releaseKey(var0.ammoTarget, var0.owner);
         releaseKey(var0.seat, var0.owner);
         releaseKey(var0.television, var0.owner);
         releaseKey(var0.radio, var0.owner);
         releaseKey(var0.window, var0.owner);
         releaseKey(var0.standingSquare, var0.owner);
         releaseKey(var0.wetClothing, var0.owner);
         releaseKey(var0.clothingReplacement, var0.owner);
         releaseKey(var0.replacementBattery, var0.owner);
         releaseKey(var0.returnItemOverride, var0.owner);
      }
   }

   private static void releaseKey(Object var0, String var1) {
      if (var0 != null) {
         synchronized (SafehouseLeisureSystem.class) {
            SafehouseLeisureSystem.Reservation var3 = RESERVATIONS.get(var0);
            if (var3 != null && var3.owner.equals(var1)) {
               RESERVATIONS.remove(var0);
            }
         }
      }
   }

   private static void housekeep(long var0) {
      if (var0 >= nextReservationHousekeepAtMs) {
         nextReservationHousekeepAtMs = var0 + 1000L;
         Iterator var2 = RESERVATIONS.entrySet().iterator();

         while (var2.hasNext()) {
            if (((SafehouseLeisureSystem.Reservation)((Entry)var2.next()).getValue()).expiresAtMs <= var0) {
               var2.remove();
            }
         }
      }
   }

   private static void beginLuaPhase(SafehouseLeisureSystem.Session var0) {
      var0.luaQueued = true;
      var0.luaGraceTicks = 0;
      var0.attempts = 0;
   }

   private static String luaStatus(IsoNPC var0) {
      String var1 = callLuaString("NPCFW_leisureActionStatus", var0);
      return var1 != null ? var1 : "failed";
   }

   private static boolean luaFailedOrVanished(IsoNPC var0, SafehouseLeisureSystem.Session var1, String var2) {
      if ("failed".equals(var2) || "cancelled".equals(var2)) {
         return true;
      } else if (!"running".equals(var2)) {
         return false;
      } else {
         Boolean var3 = callLuaBoolean("NPCFW_hasLeisureAction", var0);
         if (Boolean.TRUE.equals(var3)) {
            var1.luaGraceTicks = 0;
            return false;
         } else {
            return ++var1.luaGraceTicks > 3;
         }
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
         DebugLog.log("[NPCFW] Leisure Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   public static enum ActivityRuntimeState {
      NONE,
      SELECTING_TARGET,
      RESERVING_TARGET,
      MOVING_TO_TARGET,
      PREPARING,
      ACTIVE,
      CLEANING_UP,
      COMPLETED,
      FAILED;
   }

   private static final class BathPlan {
      final FactionBase.WaterSourceAssignment assignment;
      final IsoObject source;
      final NPCMoveTargets.Point point;
      final float soilScore;
      final float requiredWater;

      BathPlan(FactionBase.WaterSourceAssignment var1, IsoObject var2, NPCMoveTargets.Point var3, float var4, float var5) {
         this.assignment = var1;
         this.source = var2;
         this.point = var3;
         this.soilScore = var4;
         this.requiredWater = var5;
      }
   }

   private static final class LeisureIntent {
      final SafehouseLeisureSelector.Activity activity;
      final InventoryItem item;
      final IsoObject preferredSeat;
      final IsoTelevision preferredTelevision;
      final IsoRadio preferredRadio;
      final IsoWindow preferredWindow;
      final String readingFullType;
      final int readingPages;
      final ArrayList<String> knownRecipes;
      final ArrayList<String> completedBooks;
      int restoreAttempts;

      LeisureIntent(SafehouseLeisureSelector.Activity var1) {
         this(var1, null);
      }

      LeisureIntent(SafehouseLeisureSelector.Activity var1, InventoryItem var2) {
         this.activity = var1;
         this.item = var2;
         this.preferredSeat = null;
         this.preferredTelevision = null;
         this.preferredRadio = null;
         this.preferredWindow = null;
         this.readingFullType = null;
         this.readingPages = 0;
         this.knownRecipes = new ArrayList<>();
         this.completedBooks = new ArrayList<>();
      }

      LeisureIntent(SafehouseLeisureSystem.Session var1) {
         this.activity = var1.activity;
         this.item = var1.item();
         this.preferredSeat = var1.seat;
         this.preferredTelevision = var1.television;
         this.preferredRadio = var1.radio;
         this.preferredWindow = var1.window;
         String var2 = null;
         int var3 = 0;
         ArrayList var4 = new ArrayList();
         ArrayList var5 = new ArrayList();

         try {
            if (this.item != null) {
               var2 = this.item.getFullType();
               var3 = var1.npc.getAlreadyReadPages(var2);
            }

            var4.addAll(var1.npc.getKnownRecipes());
            var5.addAll(var1.npc.getAlreadyReadBook());
         } catch (Throwable var7) {
         }

         this.readingFullType = var2;
         this.readingPages = var3;
         this.knownRecipes = var4;
         this.completedBooks = var5;
      }

      void restoreReaderState(IsoNPC var1) {
         if (var1 != null) {
            try {
               if (this.readingFullType != null && this.readingPages > 0) {
                  var1.setAlreadyReadPages(this.readingFullType, this.readingPages);
                  if (this.item instanceof Literature) {
                     ((Literature)this.item).setAlreadyReadPages(this.readingPages);
                  }
               }

               for (String var3 : this.knownRecipes) {
                  if (var3 != null && !var1.getKnownRecipes().contains(var3)) {
                     var1.getKnownRecipes().add(var3);
                  }
               }

               for (String var6 : this.completedBooks) {
                  if (var6 != null && !var1.getAlreadyReadBook().contains(var6)) {
                     var1.getAlreadyReadBook().add(var6);
                  }
               }
            } catch (Throwable var4) {
            }
         }
      }
   }

   private static final class MusicChoice {
      final IsoRadio radio;
      final SafehouseLeisureIndex.StoredItem media;
      final float score;

      MusicChoice(IsoRadio var1, SafehouseLeisureIndex.StoredItem var2, float var3) {
         this.radio = var1;
         this.media = var2;
         this.score = var3;
      }
   }

   private static enum Phase {
      MOVE_SOURCE,
      TAKE_ITEM,
      MOVE_DEVICE_PREPARE,
      PREPARE_DEVICE,
      MOVE_SEAT,
      MOVE_STROLL,
      STROLL_PAUSE,
      WINDOW_OBSERVATION,
      SECURITY_MOVE,
      SECURITY_INSPECT,
      QUEUE_ACTIVITY,
      ACTIVITY,
      SEATED_LINGER,
      GET_UP,
      MOVE_DEVICE_CLEANUP,
      CLEANUP_DEVICE,
      MOVE_RETURN,
      RETURN_ITEM,
      DONE;
   }

   private static final class Reservation {
      final String owner;
      final SafehouseLeisureSystem.ResourceKind kind;
      long expiresAtMs;

      Reservation(String var1, long var2, SafehouseLeisureSystem.ResourceKind var4) {
         this.owner = var1;
         this.expiresAtMs = var2;
         this.kind = var4;
      }
   }

   public static enum ResourceKind {
      ITEM,
      OBJECT,
      FURNITURE,
      DEVICE;
   }

   private static final class SecurityTarget {
      final IsoObject object;
      final NPCMoveTargets.Point point;
      final float score;

      SecurityTarget(IsoObject var1, NPCMoveTargets.Point var2, float var3) {
         this.object = var1;
         this.point = var2;
         this.score = var3;
      }
   }

   private static final class Session {
      final IsoNPC npc;
      final String owner;
      final SafehouseLeisureSelector.Activity activity;
      SafehouseLeisureIndex.StoredItem itemRef;
      InventoryItem borrowedItem;
      IsoTelevision television;
      IsoRadio radio;
      IsoWindow window;
      FactionBase.WaterSourceAssignment waterAssignment;
      IsoObject waterSource;
      IsoObject seat;
      NPCMoveTargets.Point strollTarget;
      IsoGridSquare standingSquare;
      FactionBase.StorageAssignment returnStorage;
      SafehouseLeisureSystem.Phase phase;
      NPCTask pendingTask;
      boolean luaQueued;
      int luaGraceTicks;
      int attempts;
      long nextRetryMs;
      long nextCorpseCheckMs;
      boolean wasTvOn;
      boolean turnedOnByNpc;
      boolean tapeInserted;
      boolean deferred;
      boolean suspended;
      String suspensionReason = "";
      int resumeAttempts;
      boolean fromPhasedIntent;
      double lingerUntilWorldHours;
      long hardDeadlineMs;
      long seatSettleDeadlineMs;
      boolean getUpForcedAtMs;
      long getUpDeadlineMs;
      int seatRetries;
      final Set<IsoObject> failedSeats = Collections.newSetFromMap(new IdentityHashMap<>());
      int continuityCycles;
      boolean wasDeviceOn;
      boolean wasMediaPresent;
      boolean wasMediaPlaying;
      boolean mediaInsertedByNpc;
      boolean startedMediaByNpc;
      InventoryItem primaryProp;
      InventoryItem secondaryProp;
      InventoryItem equipmentItem;
      HandWeapon firearm;
      Clothing wetClothing;
      Clothing clothingReplacement;
      SafehouseResidentUpkeep.DevicePlan devicePlan;
      InventoryItem deviceItem;
      InventoryItem replacementBattery;
      InventoryItem generatedBattery;
      InventoryItem returnItemOverride;
      Set<InventoryItem> upkeepInventoryBefore;
      String deviceStepMode;
      boolean deviceTurnOffDone;
      boolean deviceBatteryRemoved;
      boolean deviceBatteryInserted;
      boolean deviceMaintenanceDone;
      boolean generatedBatteryWasFavorite;
      boolean generatedBatteryProtected;
      ArrayList<SafehouseLeisureSystem.SecurityTarget> securityRoute;
      int securityRouteIndex;
      int securityTargetFailures;
      boolean securityTargetReported;
      InventoryItem originalPrimaryHand;
      InventoryItem originalSecondaryHand;
      InventoryItem ammoTarget;
      SafehouseEquipmentReadiness.AmmoAction ammoAction;
      int ammoStartRounds;
      boolean ammoStartContainsClip;
      boolean ammoStartChambered;
      int ammoSteps;
      int ammoNoProgress;
      boolean equipmentStateCaptured;
      boolean equipmentStateRestored;
      Set<InventoryItem> ammoStepInventory;
      final IdentityHashMap<InventoryItem, ItemContainer> originalItemContainers = new IdentityHashMap<>();
      SafehouseLeisureSystem.ActivityRuntimeState runtimeState = SafehouseLeisureSystem.ActivityRuntimeState.NONE;
      String temporaryItemToken;
      boolean directed;
      boolean directPartyAllowed;
      String directMode = "";
      final IdentityHashMap<Object, SafehouseLeisureSystem.ResourceKind> reservedResources = new IdentityHashMap<>();

      Session(IsoNPC var1, SafehouseLeisureSelector.Activity var2) {
         this.npc = var1;
         this.owner = SafehouseLeisureSystem.ownerKey(var1);
         this.activity = var2;
      }

      InventoryItem item() {
         return this.itemRef != null ? this.itemRef.item : this.borrowedItem;
      }
   }

   private static final class TapePair {
      final SafehouseLeisureIndex.StoredItem tape;
      final SafehouseLeisureSystem.TvSeat tvSeat;

      TapePair(SafehouseLeisureIndex.StoredItem var1, SafehouseLeisureSystem.TvSeat var2) {
         this.tape = var1;
         this.tvSeat = var2;
      }
   }

   private static final class TvSeat {
      final IsoTelevision television;
      final IsoObject seat;
      final float score;

      TvSeat(IsoTelevision var1, IsoObject var2, float var3) {
         this.television = var1;
         this.seat = var2;
         this.score = var3;
      }
   }

   private static final class WindowTarget {
      final IsoWindow window;
      final IsoGridSquare square;
      final NPCMoveTargets.Point point;
      final float score;

      WindowTarget(IsoWindow var1, IsoGridSquare var2, NPCMoveTargets.Point var3, float var4) {
         this.window = var1;
         this.square = var2;
         this.point = var3;
         this.score = var4;
      }
   }
}
