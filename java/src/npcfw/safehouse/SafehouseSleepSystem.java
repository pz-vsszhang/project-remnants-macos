package npcfw.safehouse;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.SelfCareCoordinator;
import npcfw.data.NPCData;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.omni.OmniRuntime;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseLeisureIndex;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import se.krka.kahlua.integration.LuaReturn;
import zombie.GameTime;
import zombie.Lua.LuaManager;
import zombie.ai.sadisticAIDirector.SleepingEvent;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.pathfind.PathFindBehavior2;
import zombie.seating.SeatingManager;

public final class SafehouseSleepSystem {
   private static final String BB_MANUAL_SLEEP = "safehouse.sleep.manualRuntime";
   private static final String BB_AUTOMATIC_SLEEP = "safehouse.sleep.automaticRuntime";
   private static final String MANUAL_MOVE_SOURCE = "safehouseManualSleep";
   private static final int MANUAL_SLEEP_HOURS = 8;
   private static final int MAX_MOVE_ATTEMPTS = 3;
   private static final int FLOOR_SEARCH_RADIUS = 24;
   static final float FURNITURE_APPROACH_DIST_SQ = 0.122499995F;
   private static volatile float AUTO_SLEEP_FATIGUE = 0.6F;
   private static volatile boolean automaticSleepEnabled = true;
   private static final long AUTO_SLEEP_RETRY_DELAY_MS = 30000L;
   private static final int MAX_AUTOMATIC_ADMISSIONS_PER_FRAME = 4;
   private static final long AUTOMATIC_ADMISSION_BUDGET_NS = 2000000L;
   private static final float URGENT_WAKE_HEALTH = 0.35F;
   private static final float URGENT_WAKE_THIRST = 0.85F;
   private static final float URGENT_WAKE_HUNGER = 0.9F;
   private static final long RESUME_RESERVATION_TIMEOUT_MS = 5000L;
   private static final long WAKE_RELEASE_TIMEOUT_MS = 3000L;
   private static final String VANILLA_BED_TYPE_GOOD = "goodBed";
   private static final String VANILLA_BED_TYPE_AVERAGE = "averageBed";
   private static final String VANILLA_BED_TYPE_FLOOR = "floor";
   private static final Map<String, SafehouseSleepSystem.SleepSpot> SPOTS_BY_NPC = new HashMap<>();
   private static final Map<String, String> OWNERS_BY_SPOT = new HashMap<>();
   private static final Map<String, Long> AUTO_SLEEP_RETRY_AT = new HashMap<>();
   private static final Map<String, SafehouseSleepSystem.PendingResume> PENDING_RESUMES = new HashMap<>();
   private static final Map<String, SafehouseSleepSystem.InterruptedResume> INTERRUPTED_RESUMES = new HashMap<>();
   private static final Map<String, SafehouseSleepSystem.WakeRelease> WAKE_RELEASES = new HashMap<>();
   private static final Map<String, String> MANUAL_SLEEP_RESULTS = new HashMap<>();
   private static final Map<FactionBase, SafehouseSleepSystem.FloorSearch> FLOOR_SEARCHES = new WeakHashMap<>();
   private static final ArrayDeque<String> AUTOMATIC_ADMISSION_QUEUE = new ArrayDeque<>();
   private static final Map<String, SafehouseSleepSystem.AutomaticAdmissionRequest> AUTOMATIC_ADMISSION_REQUESTS = new HashMap<>();
   private static int automaticAdmissionFrame = Integer.MIN_VALUE;
   private static int automaticAdmissionCount;
   private static long automaticAdmissionNanos;

   private SafehouseSleepSystem() {
   }

   private static boolean sleepEligible(IsoNPC var0) {
      return var0 != null && (NPCManager.isBaseResident(var0) || OmniRuntime.canSleep(var0.getNPCData()));
   }

   public static void setAutoSleepThreshold(float var0) {
      AUTO_SLEEP_FATIGUE = Math.max(0.0F, Math.min(1.0F, var0));
   }

   public static synchronized void setAutomaticSleepEnabled(boolean var0) {
      automaticSleepEnabled = var0;
      if (!var0) {
         AUTOMATIC_ADMISSION_QUEUE.clear();
         AUTOMATIC_ADMISSION_REQUESTS.clear();
      }
   }

   public static synchronized SafehouseSleepSystem.SleepSpot reserve(IsoNPC var0) {
      String var1 = ownerKey(var0);
      if (!var1.isEmpty() && var0 != null && !var0.isDead() && sleepEligible(var0)) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0.getNPCData());
         if (var2 == null) {
            return null;
         } else {
            SafehouseSleepSystem.SleepSpot var3 = SPOTS_BY_NPC.get(var1);
            if (var3 != null && isStillPresent(var3, var2, var0) && !physicallyOccupied(var0, var3)) {
               return var3;
            } else {
               releaseReservation(var1);
               SafehouseSleepSystem.SleepSpot var4 = resolveAssignedBed(var0, var1, var2);
               if (isIndoor(var4) && claim(var1, var4)) {
                  return var4;
               } else {
                  List<SafehouseSleepSystem.SleepSpot> var5 = findCouches(var0, var2);

                  for (SafehouseSleepSystem.SleepSpot var7 : var5) {
                     if (isIndoor(var7) && claim(var1, var7)) {
                        return var7;
                     }
                  }

                  SafehouseSleepSystem.SleepSpot var9 = findFloor(var0, var2);
                  if (claim(var1, var9)) {
                     return var9;
                  } else if (!isIndoor(var4) && claim(var1, var4)) {
                     return var4;
                  } else {
                     for (SafehouseSleepSystem.SleepSpot var8 : var5) {
                        if (!isIndoor(var8) && claim(var1, var8)) {
                           return var8;
                        }
                     }

                     return null;
                  }
               }
            }
         }
      } else {
         return null;
      }
   }

   private static boolean isIndoor(SafehouseSleepSystem.SleepSpot var0) {
      if (var0 != null && !var0.furnitureParts.isEmpty()) {
         for (IsoObject var2 : var0.furnitureParts) {
            if (var2 == null || var2.getSquare() == null || var2.getSquare().isOutside()) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public static synchronized SafehouseSleepSystem.SleepSpot getReservation(IsoNPC var0) {
      return SPOTS_BY_NPC.get(ownerKey(var0));
   }

   static SafehouseSleepSystem.SleepSpot previewSpot(IsoPlayer var0, IsoObject var1) {
      if (var0 != null && var1 != null && var1.getSquare() != null) {
         ArrayList var2 = furnitureParts(var1, true);
         if (var2.isEmpty()) {
            return null;
         } else {
            IsoObject var3 = bedFootPart(var2, var1);
            IsoGridSquare var4 = var3.getSquare();
            return new SafehouseSleepSystem.SleepSpot(
               SafehouseSleepSystem.Kind.BED,
               "preview:" + System.identityHashCode(var0),
               var3,
               -1,
               var4.getX(),
               var4.getY(),
               var4.getZ(),
               var0.getX(),
               var0.getY(),
               Math.round(var0.getZ()),
               var2
            );
         }
      } else {
         return null;
      }
   }

   public static synchronized boolean hasReservation(IsoNPC var0) {
      return getReservation(var0) != null;
   }

   public static synchronized boolean canRequestManualSleep(IsoNPC var0) {
      if (var0 != null && !var0.isDead() && !var0.isAsleep() && var0.getVehicle() == null && activeRuntime(var0) == null && NPCManager.isBaseResident(var0)) {
         FactionBase var1 = SafehouseManager.getInstance().getBaseForNPC(var0);
         return var1 != null && inside(var1, (int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), (int)Math.floor(var0.getZ()));
      } else {
         return false;
      }
   }

   public static synchronized boolean requestManualSleep(IsoNPC var0) {
      if (!canRequestManualSleep(var0)) {
         return false;
      } else {
         cancelAutomaticAdmission(ownerKey(var0));
         SafehouseSleepSystem.SleepSpot var1 = reserve(var0);
         if (var1 == null) {
            return false;
         } else {
            MANUAL_SLEEP_RESULTS.remove(ownerKey(var0));
            pauseForManualSleep(var0);
            var0.getBlackboard().set("safehouse.sleep.manualRuntime", new SafehouseSleepSystem.ManualSleepRuntime(var1, false));
            reportSleepDestination(var0, var1);
            setTask(var0, "GOING_TO_SLEEP");
            DebugLog.log("[NPCFW] Manual sleep requested npc=" + ownerKey(var0) + " spot=" + var1.key);
            return true;
         }
      }
   }

   public static synchronized boolean tickManualSleep(IsoNPC var0, float var1, boolean var2) {
      if (tickWakeRelease(var0)) {
         return true;
      } else {
         SafehouseSleepSystem.ManualSleepRuntime var3 = manualRuntime(var0);
         if (var3 == null && PENDING_RESUMES.containsKey(ownerKey(var0))) {
            return tickPendingResume(var0, var2);
         } else if (var3 == null && INTERRUPTED_RESUMES.containsKey(ownerKey(var0))) {
            return tickInterruptedResume(var0, var2);
         } else {
            boolean var4 = tickSleepRuntime(var0, var3, var2);
            return var4 || WAKE_RELEASES.containsKey(ownerKey(var0));
         }
      }
   }

   public static synchronized boolean tickAutomaticSleep(IsoNPC var0, float var1, boolean var2) {
      if (tickWakeRelease(var0)) {
         return true;
      } else {
         SafehouseSleepSystem.ManualSleepRuntime var3 = automaticRuntime(var0);
         if (var3 != null) {
            boolean var15 = tickSleepRuntime(var0, var3, var2);
            return var15 || WAKE_RELEASES.containsKey(ownerKey(var0));
         } else {
            String var4 = ownerKey(var0);
            if (!INTERRUPTED_RESUMES.containsKey(var4) && canStartAutomaticSleep(var0, var2)) {
               long var5 = System.currentTimeMillis();
               Long var7 = AUTO_SLEEP_RETRY_AT.get(var4);
               if (var7 != null && var5 < var7) {
                  cancelAutomaticAdmission(var4);
                  return false;
               } else if (!claimAutomaticAdmission(var4)) {
                  return false;
               } else {
                  long var8 = System.nanoTime();

                  boolean var11;
                  try {
                     SafehouseSleepSystem.SleepSpot var10 = reserve(var0);
                     if (var10 != null) {
                        pauseForManualSleep(var0);
                        var0.getBlackboard().set("safehouse.sleep.automaticRuntime", new SafehouseSleepSystem.ManualSleepRuntime(var10, true));
                        reportSleepDestination(var0, var10);
                        AUTO_SLEEP_RETRY_AT.remove(var4);
                        setTask(var0, "GOING_TO_SLEEP");
                        DebugLog.log(
                           "[NPCFW] Automatic sleep requested npc=" + var4 + " fatigue=" + fatigueOf(var0) + " hour=" + timeOfDay() + " spot=" + var10.key
                        );
                        return true;
                     }

                     GibberishBridge.emit(var0, "safehouse.no_beds");
                     AUTO_SLEEP_RETRY_AT.put(var4, var5 + 30000L);
                     var11 = false;
                  } finally {
                     automaticAdmissionNanos = automaticAdmissionNanos + (System.nanoTime() - var8);
                  }

                  return var11;
               }
            } else {
               cancelAutomaticAdmission(var4);
               return false;
            }
         }
      }
   }

   private static boolean claimAutomaticAdmission(String var0) {
      int var1 = IsoWorld.instance.getFrameNo();
      if (automaticAdmissionFrame != var1) {
         automaticAdmissionFrame = var1;
         automaticAdmissionCount = 0;
         automaticAdmissionNanos = 0L;
      }

      SafehouseSleepSystem.AutomaticAdmissionRequest var2 = AUTOMATIC_ADMISSION_REQUESTS.get(var0);
      if (var2 == null) {
         var2 = new SafehouseSleepSystem.AutomaticAdmissionRequest();
         AUTOMATIC_ADMISSION_REQUESTS.put(var0, var2);
         AUTOMATIC_ADMISSION_QUEUE.addLast(var0);
      }

      var2.frame = var1;

      while (!AUTOMATIC_ADMISSION_QUEUE.isEmpty()) {
         String var3 = AUTOMATIC_ADMISSION_QUEUE.peekFirst();
         SafehouseSleepSystem.AutomaticAdmissionRequest var4 = AUTOMATIC_ADMISSION_REQUESTS.get(var3);
         if (var4 != null && (var4.frame == var1 || var4.frame + 1 == var1)) {
            break;
         }

         AUTOMATIC_ADMISSION_QUEUE.removeFirst();
         AUTOMATIC_ADMISSION_REQUESTS.remove(var3);
      }

      if (automaticAdmissionCount < 4 && automaticAdmissionNanos < 2000000L && var0.equals(AUTOMATIC_ADMISSION_QUEUE.peekFirst())) {
         AUTOMATIC_ADMISSION_QUEUE.removeFirst();
         AUTOMATIC_ADMISSION_REQUESTS.remove(var0);
         automaticAdmissionCount++;
         return true;
      } else {
         return false;
      }
   }

   private static void cancelAutomaticAdmission(String var0) {
      if (AUTOMATIC_ADMISSION_REQUESTS.remove(var0) != null) {
         AUTOMATIC_ADMISSION_QUEUE.remove(var0);
      }
   }

   private static boolean tickSleepRuntime(IsoNPC var0, SafehouseSleepSystem.ManualSleepRuntime var1, boolean var2) {
      if (var0 == null || var1 == null) {
         return false;
      } else if (var0.isDead() || var0.getVehicle() != null || !sleepEligible(var0)) {
         finishManualSleep(var0, false, "resident unavailable");
         return false;
      } else if (var1.spot.kind != SafehouseSleepSystem.Kind.FLOOR) {
         return tickFurnitureManualSleep(var0, var1, var2);
      } else {
         long var3 = System.currentTimeMillis();
         String var5 = wakeReasonFor(var0, var2);
         if (var5 != null && !var1.waking) {
            var1.interrupted = true;
            var1.interruptionReason = var5;
            var1.resumeWakeHour = forceWakeHourOf(var0);
            if (var0.isAsleep()) {
               try {
                  SleepingEvent.instance.wakeUp(var0);
               } catch (Throwable var7) {
                  var0.setAsleep(false);
               }
            }

            var1.waking = SafehouseSleepAnimationController.isActive(var0);
            if (!var1.waking) {
               finishManualSleep(var0, false, var5);
               return false;
            }

            SafehouseSleepAnimationController.beginWake(var0, var3);
         }

         if (var1.waking) {
            setTask(var0, "WAKING_UP");
            if (SafehouseSleepAnimationController.tick(var0, var3) == SafehouseSleepAnimationController.Phase.INACTIVE) {
               boolean var8 = !var1.interrupted;
               finishManualSleep(var0, var8, var8 ? "complete" : var1.interruptionReason);
               return false;
            } else {
               return true;
            }
         } else {
            if (!SafehouseSleepAnimationController.isActive(var0)) {
               if (!atSleepApproach(var0, var1)) {
                  return tickManualSleepMove(var0, var1);
               }

               var0.getTaskRunner().reset(var0);
               var1.moveTask = null;
               if (!SafehouseSleepAnimationController.start(var0, var1.spot, var3)) {
                  finishManualSleep(var0, false, "could not align with sleeping place");
                  return false;
               }
            }

            SafehouseSleepAnimationController.Phase var6 = SafehouseSleepAnimationController.tick(var0, var3);
            if (var6 == SafehouseSleepAnimationController.Phase.FAILED) {
               finishManualSleep(var0, false, "could not sit at sleeping place");
               return false;
            } else if (var6 != SafehouseSleepAnimationController.Phase.LYING) {
               setTask(var0, "GOING_TO_SLEEP");
               return true;
            } else if (!var1.sleepStarted && !startRuntimeSleep(var0, var1)) {
               var1.interrupted = true;
               var1.interruptionReason = "could not enter vanilla sleep";
               var1.waking = true;
               SafehouseSleepAnimationController.beginWake(var0, var3);
               setTask(var0, "WAKING_UP");
               return true;
            } else {
               enforceSleepDeadline(var0, var1);
               if (var0.isAsleep()) {
                  setTask(var0, "SLEEPING");
                  return true;
               } else {
                  var1.waking = true;
                  SafehouseSleepAnimationController.beginWake(var0, var3);
                  setTask(var0, "WAKING_UP");
                  return true;
               }
            }
         }
      }
   }

   private static boolean tickFurnitureManualSleep(IsoNPC var0, SafehouseSleepSystem.ManualSleepRuntime var1, boolean var2) {
      String var3 = wakeReasonFor(var0, var2);
      if (var3 != null && !var1.waking) {
         var1.interrupted = true;
         var1.interruptionReason = var3;
         var1.resumeWakeHour = forceWakeHourOf(var0);
         if (var0.isAsleep()) {
            try {
               SleepingEvent.instance.wakeUp(var0);
            } catch (Throwable var6) {
               var0.setAsleep(false);
            }
         }

         if (!var1.furnitureActionQueued) {
            finishManualSleep(var0, false, var3);
            return false;
         }

         var1.waking = true;
         callLuaBoolean("NPCFW_requestSleepPrototypeWake", var0);
      }

      if (!var1.furnitureActionQueued) {
         if (!atSleepApproach(var0, var1)) {
            return tickManualSleepMove(var0, var1);
         }

         if (physicallyOccupied(var0, var1.spot)) {
            finishManualSleep(var0, false, "sleeping side occupied");
            return false;
         }

         var0.getTaskRunner().reset(var0);
         var1.moveTask = null;
         if (!Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueSleepPrototype", var0, var1.spot.furniture, Boolean.FALSE))) {
            finishManualSleep(var0, false, "vanilla bed path unavailable");
            return false;
         }

         var1.furnitureActionQueued = true;
      }

      boolean var4 = var0.driveFurnitureTimedActionPath();
      if (var4) {
         var1.droveFurniturePath = true;
      } else if (var1.droveFurniturePath) {
         var0.clearTimedActionPathMovement();
         var1.droveFurniturePath = false;
      }

      String var5 = callLuaString("NPCFW_sleepPrototypeStatus", var0);
      if (var5 == null || "none".equals(var5) || "failed".equals(var5) || "cancelled".equals(var5)) {
         finishManualSleep(var0, false, "vanilla bed action " + (var5 != null ? var5 : "missing"));
         return false;
      } else if (var1.waking) {
         setTask(var0, "WAKING_UP");
         if ("complete".equals(var5)) {
            finishManualSleep(var0, !var1.interrupted, var1.interrupted ? var1.interruptionReason : "complete");
            return false;
         } else {
            return true;
         }
      } else if (!"lying".equals(var5)) {
         setTask(var0, "GOING_TO_SLEEP");
         return true;
      } else {
         if (!var1.sleepStarted) {
            if (!Boolean.TRUE.equals(callLuaBoolean("NPCFW_commitSleepPrototype", var0))) {
               finishManualSleep(var0, false, "could not commit vanilla bed pose");
               return false;
            }

            if (!startRuntimeSleep(var0, var1)) {
               var1.interrupted = true;
               var1.interruptionReason = "could not enter vanilla sleep";
               var1.waking = true;
               callLuaBoolean("NPCFW_requestSleepPrototypeWake", var0);
               setTask(var0, "WAKING_UP");
               return true;
            }
         }

         enforceSleepDeadline(var0, var1);
         if (var0.isAsleep()) {
            setTask(var0, "SLEEPING");
            return true;
         } else {
            var1.waking = true;
            callLuaBoolean("NPCFW_requestSleepPrototypeWake", var0);
            setTask(var0, "WAKING_UP");
            return true;
         }
      }
   }

   public static synchronized boolean hasManualSleepOrder(IsoNPC var0) {
      return manualRuntime(var0) != null;
   }

   public static synchronized String manualSleepStatus(IsoNPC var0) {
      if (var0 == null) {
         return "partial: resident unavailable";
      } else {
         String var1 = ownerKey(var0);
         return manualRuntime(var0) == null && !PENDING_RESUMES.containsKey(var1) && !INTERRUPTED_RESUMES.containsKey(var1) && !WAKE_RELEASES.containsKey(var1)
            ? MANUAL_SLEEP_RESULTS.getOrDefault(var1, "partial: sleep state unavailable")
            : "running";
      }
   }

   public static synchronized boolean beginResumeSleep(IsoNPC var0, NPCData var1) {
      if (var0 != null && var1 != null && var1.wasSleeping && !var0.isDead() && sleepEligible(var0)) {
         pauseForManualSleep(var0);

         try {
            var0.setAsleep(false);
         } catch (Throwable var3) {
         }

         clearSleepActions(var0);
         finishWakeRelease(var0, ownerKey(var0), true);
         PENDING_RESUMES.put(ownerKey(var0), new SafehouseSleepSystem.PendingResume(var1));
         setTask(var0, "GOING_TO_SLEEP");
         DebugLog.log("[NPCFW] Deferred sleep resume until furniture escape npc=" + ownerKey(var0) + " kind=" + var1.sleepKind);
         return true;
      } else {
         return false;
      }
   }

   private static boolean tickPendingResume(IsoNPC var0, boolean var1) {
      String var2 = ownerKey(var0);
      SafehouseSleepSystem.PendingResume var3 = PENDING_RESUMES.get(var2);
      if (var3 == null) {
         return false;
      } else {
         NPCData var4 = var3.data;
         if (var0 != null && !var0.isDead() && var0.getVehicle() == null && sleepEligible(var0) && wakeReasonFor(var0, false) == null) {
            long var5 = System.currentTimeMillis();
            if (var5 < var3.nextAttemptAtMs) {
               return true;
            } else {
               var3.nextAttemptAtMs = var5 + 500L;
               SafehouseSleepSystem.SleepSpot var7 = reserveSavedSpot(var0, var4);
               if (var7 == null) {
                  if (var5 - var3.startedAtMs < 5000L) {
                     return true;
                  } else {
                     PENDING_RESUMES.remove(var2);
                     var4.wasSleeping = false;
                     setTask(var0, "SLEEP_INTERRUPTED");
                     DebugLog.log("[NPCFW] Sleep resume gave up; saved spot unavailable npc=" + var2);
                     return false;
                  }
               } else {
                  SafehouseSleepSystem.ManualSleepRuntime var8 = new SafehouseSleepSystem.ManualSleepRuntime(var7, var4.sleepAutomatic);
                  var8.resuming = true;
                  var8.sleepStarted = false;
                  var8.sleepStartedWorldHours = var4.sleepStartedWorldHours;
                  var8.resumeWakeHour = var4.sleepWakeHour;
                  var0.getBlackboard().set(var8.automatic ? "safehouse.sleep.automaticRuntime" : "safehouse.sleep.manualRuntime", var8);
                  PENDING_RESUMES.remove(var2);
                  var4.wasSleeping = false;
                  reportSleepDestination(var0, var7);
                  setTask(var0, "GOING_TO_SLEEP");
                  DebugLog.log("[NPCFW] Resuming sleep after furniture escape npc=" + var2 + " kind=" + var4.sleepKind + " spot=" + var7.key);
                  return true;
               }
            }
         } else {
            PENDING_RESUMES.remove(var2);
            var4.wasSleeping = false;
            setTask(var0, "SLEEP_INTERRUPTED");
            return false;
         }
      }
   }

   private static boolean tickInterruptedResume(IsoNPC var0, boolean var1) {
      String var2 = ownerKey(var0);
      SafehouseSleepSystem.InterruptedResume var3 = INTERRUPTED_RESUMES.get(var2);
      if (var3 == null) {
         return false;
      } else if (var0 == null || var0.isDead() || var0.getVehicle() != null || !sleepEligible(var0)) {
         INTERRUPTED_RESUMES.remove(var2);
         releaseReservation(var2);
         return false;
      } else if (!var1 && wakeReasonFor(var0, false) == null && !SelfCareCoordinator.hasActiveWork(var0)) {
         FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0.getNPCData());
         if (var4 == null) {
            return false;
         } else {
            SafehouseSleepSystem.SleepSpot var5 = SPOTS_BY_NPC.get(var2);
            if (var5 == null || !var5.key.equals(var3.spot.key) || !isStillPresent(var5, var4, var0)) {
               releaseReservation(var2);
               var5 = reserve(var0);
            }

            if (var5 == null) {
               return false;
            } else {
               SafehouseSleepSystem.ManualSleepRuntime var6 = new SafehouseSleepSystem.ManualSleepRuntime(var5, var3.automatic);
               var6.resuming = true;
               var6.sleepStartedWorldHours = var3.sleepStartedWorldHours;
               var6.resumeWakeHour = var3.wakeHour;
               var0.getBlackboard().set(var6.automatic ? "safehouse.sleep.automaticRuntime" : "safehouse.sleep.manualRuntime", var6);
               INTERRUPTED_RESUMES.remove(var2);
               reportSleepDestination(var0, var5);
               setTask(var0, "GOING_TO_SLEEP");
               DebugLog.log("[NPCFW] Returning to interrupted sleep npc=" + var2 + " reason=" + var3.reason + " spot=" + var5.key);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean wakeForAssignedWork(IsoNPC var0) {
      if (var0 != null && !var0.isDead()) {
         String var1 = ownerKey(var0);
         cancelAutomaticAdmission(var1);
         AUTO_SLEEP_RETRY_AT.put(var1, System.currentTimeMillis() + 30000L);
         SafehouseSleepSystem.ManualSleepRuntime var2 = activeRuntime(var0);
         if (var2 != null) {
            finishManualSleep(var0, false, "assigned new work");
            return WAKE_RELEASES.containsKey(var1);
         } else {
            boolean var3 = PENDING_RESUMES.remove(var1) != null || INTERRUPTED_RESUMES.remove(var1) != null;
            boolean var4 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_hasSleepPrototypeAction", var0));
            boolean var5 = var3
               || var0.isAsleep()
               || var0.isSittingOnFurniture()
               || var0.isSitOnGround()
               || var0.isGettingUp()
               || SafehouseSleepAnimationController.isActive(var0)
               || var4;
            if (!var5) {
               return false;
            } else {
               if (var0.isAsleep()) {
                  try {
                     SleepingEvent.instance.wakeUp(var0);
                  } catch (Throwable var7) {
                     var0.setAsleep(false);
                  }
               }

               clearSleepRuntime(var0);
               clearSleepActions(var0);
               releaseReservation(var1);
               WAKE_RELEASES.put(var1, new SafehouseSleepSystem.WakeRelease());
               setTask(var0, "WAKING_UP");
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tickWakeRelease(IsoNPC var0) {
      String var1 = ownerKey(var0);
      SafehouseSleepSystem.WakeRelease var2 = WAKE_RELEASES.get(var1);
      if (var2 == null) {
         return false;
      } else if (var0 != null && !var0.isDead() && var0.getVehicle() == null) {
         clearPostSleepCombatState(var0);
         boolean var3 = Boolean.TRUE.equals(callLuaBoolean("NPCFW_hasSleepPrototypeAction", var0));
         boolean var4 = !var0.isAsleep()
            && !var0.isSittingOnFurniture()
            && !var0.isSitOnGround()
            && !var0.isGettingUp()
            && !var0.isBlockMovement()
            && !var0.getIgnoreMovement()
            && !SafehouseSleepAnimationController.isActive(var0)
            && !var3;
         if (var4) {
            finishWakeRelease(var0, var1, false);
            return false;
         } else if (System.currentTimeMillis() - var2.startedAtMs >= 3000L) {
            finishWakeRelease(var0, var1, true);
            DebugLog.log("[NPCFW] Forced stale wake-state cleanup npc=" + var1);
            return false;
         } else {
            NPCMovementUtil.stopMovement(var0);
            setTask(var0, "WAKING_UP");
            return true;
         }
      } else {
         WAKE_RELEASES.remove(var1);
         return false;
      }
   }

   private static void finishWakeRelease(IsoNPC var0, String var1, boolean var2) {
      if (var2) {
         callLuaBoolean("NPCFW_cancelSleepPrototype", var0);
         SafehouseSleepAnimationController.clear(var0);

         try {
            var0.setSittingOnFurniture(false);
         } catch (Throwable var9) {
         }

         try {
            var0.setSitOnGround(false);
         } catch (Throwable var8) {
         }

         try {
            var0.setSitOnFurnitureObject(null);
         } catch (Throwable var7) {
         }

         try {
            var0.setBlockMovement(false);
         } catch (Throwable var6) {
         }

         try {
            var0.setIgnoreMovement(false);
         } catch (Throwable var5) {
         }
      }

      try {
         var0.clearVariable("forceGetUp");
      } catch (Throwable var4) {
      }

      clearStaleFurniturePath(var0);
      clearPostSleepCombatState(var0);
      var0.clearTimedActionPathMovement();
      WAKE_RELEASES.remove(var1);
      setTask(var0, "IDLE");
   }

   private static void clearPostSleepCombatState(IsoNPC var0) {
      if (var0 != null) {
         try {
            NPCMovementUtil.exitCombatStance(var0);
         } catch (Throwable var5) {
         }

         try {
            var0.setIsAiming(false);
         } catch (Throwable var4) {
         }

         try {
            var0.setDoShove(false);
         } catch (Throwable var3) {
         }

         try {
            var0.setInitiateAttack(false);
         } catch (Throwable var2) {
         }
      }
   }

   private static void clearStaleFurniturePath(IsoNPC var0) {
      if (var0 != null) {
         try {
            PathFindBehavior2 var1 = var0.getPathFindBehavior2();
            if (var1 == null || !var1.isGoalSitOnFurniture()) {
               return;
            }

            var1.cancel();
            var1.reset();
            var0.setPath2(null);
         } catch (Throwable var2) {
         }
      }
   }

   public static synchronized void release(IsoNPC var0) {
      String var1 = ownerKey(var0);
      cancelAutomaticAdmission(var1);
      PENDING_RESUMES.remove(var1);
      INTERRUPTED_RESUMES.remove(var1);
      WAKE_RELEASES.remove(var1);
      clearSleepRuntime(var0);
      clearSleepActions(var0);
      AUTO_SLEEP_RETRY_AT.remove(var1);
      releaseReservation(var1);
   }

   public static synchronized void releaseByNpcId(String var0) {
      String var1 = clean(var0);
      if (!var1.isEmpty()) {
         cancelAutomaticAdmission(var1);
         PENDING_RESUMES.remove(var1);
         INTERRUPTED_RESUMES.remove(var1);
         WAKE_RELEASES.remove(var1);
         IsoNPC var2 = NPCManager.getInstance().getNPC(var1);
         clearSleepRuntime(var2);
         clearSleepActions(var2);
         AUTO_SLEEP_RETRY_AT.remove(var1);
         releaseReservation(var1);
      }
   }

   private static void releaseReservation(String var0) {
      SafehouseSleepSystem.SleepSpot var1 = SPOTS_BY_NPC.remove(var0);
      if (var1 != null) {
         if (var0.equals(OWNERS_BY_SPOT.get(var1.key))) {
            OWNERS_BY_SPOT.remove(var1.key);
         }

         SafehouseLeisureSystem.releaseFurnitureForSleep(reservationParts(var1), var0);
      }
   }

   public static synchronized void reset() {
      for (Entry var1 : new ArrayList<>(SPOTS_BY_NPC.entrySet())) {
         IsoNPC var2 = NPCManager.getInstance().getNPC((String)var1.getKey());
         clearSleepRuntime(var2);
         clearSleepActions(var2);
         SafehouseLeisureSystem.releaseFurnitureForSleep(reservationParts((SafehouseSleepSystem.SleepSpot)var1.getValue()), (String)var1.getKey());
      }

      SPOTS_BY_NPC.clear();
      OWNERS_BY_SPOT.clear();
      AUTO_SLEEP_RETRY_AT.clear();
      PENDING_RESUMES.clear();
      INTERRUPTED_RESUMES.clear();
      WAKE_RELEASES.clear();
      MANUAL_SLEEP_RESULTS.clear();
      FLOOR_SEARCHES.clear();
      AUTOMATIC_ADMISSION_QUEUE.clear();
      AUTOMATIC_ADMISSION_REQUESTS.clear();
      automaticAdmissionFrame = Integer.MIN_VALUE;
      automaticAdmissionCount = 0;
      automaticAdmissionNanos = 0L;
   }

   private static boolean tickManualSleepMove(IsoNPC var0, SafehouseSleepSystem.ManualSleepRuntime var1) {
      NPCTask var2 = var1.moveTask;
      if (var2 != null && var2.isActive()) {
         setTask(var0, "GOING_TO_SLEEP");
         return true;
      } else {
         if (var2 != null && var2.isDone()) {
            var1.moveTask = null;
            if (++var1.moveAttempts >= 3) {
               finishManualSleep(var0, false, "sleeping place unreachable");
               return false;
            }
         }

         var2 = NPCMoveTargets.moveToInteractionPoint(var1.approach, "safehouseManualSleep");
         if (var1.spot.kind != SafehouseSleepSystem.Kind.FLOOR) {
            NPCMoveTargets.markPreciseArrival(var2);
         }

         NPCMoveTargets.markWalkOnly(var2);
         var1.moveTask = var2;
         var0.getTaskRunner().addTask(var0, var2);
         setTask(var0, "GOING_TO_SLEEP");
         return true;
      }
   }

   private static boolean atSleepApproach(IsoNPC var0, SafehouseSleepSystem.ManualSleepRuntime var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else {
         return var1.spot.kind == SafehouseSleepSystem.Kind.FLOOR
            ? NPCMoveTargets.isAtPoint(var0, var1.approach, 2.25F)
            : NavGrid.levelOf(var0) == var1.approach.z && NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.approach.x, var1.approach.y) <= 0.122499995F;
      }
   }

   private static boolean startRuntimeSleep(IsoNPC var0, SafehouseSleepSystem.ManualSleepRuntime var1) {
      if (var1 != null && startVanillaSleep(var0, var1.spot)) {
         var1.sleepStarted = true;
         if (!var1.resuming || !Double.isFinite(var1.sleepStartedWorldHours)) {
            var1.sleepStartedWorldHours = worldAgeHours();
         }

         if (var1.resuming && Float.isFinite(var1.resumeWakeHour) && var1.resumeWakeHour >= 0.0F) {
            try {
               var0.setForceWakeUpTime(var1.resumeWakeHour);
            } catch (Throwable var3) {
            }
         }

         DebugLog.log(
            "[NPCFW] "
               + (var1.automatic ? "Automatic" : "Manual")
               + " sleep started npc="
               + ownerKey(var0)
               + " wakeHour="
               + var0.getForceWakeUpTime()
               + " spot="
               + var1.spot.key
         );
         return true;
      } else {
         return false;
      }
   }

   private static boolean startVanillaSleep(IsoNPC var0, SafehouseSleepSystem.SleepSpot var1) {
      try {
         configureVanillaSleepSurface(var0, var1);
         var0.setForceWakeUpTime(scheduledWakeHour(timeOfDay(), 8));
         var0.setAsleepTime(0.0F);
         var0.setAsleep(true);
         SleepingEvent.instance.setPlayerFallAsleep(var0, 8);
         return true;
      } catch (Throwable var6) {
         try {
            var0.setAsleep(false);
         } catch (Throwable var5) {
         }

         try {
            var0.setForceWakeUpTime(-1.0F);
         } catch (Throwable var4) {
         }

         DebugLog.log("[NPCFW] Manual sleep failed to enter vanilla sleep npc=" + ownerKey(var0) + " reason=" + var6.getMessage());
         return false;
      }
   }

   private static void enforceSleepDeadline(IsoNPC var0, SafehouseSleepSystem.ManualSleepRuntime var1) {
      if (var0 != null && var1 != null && var0.isAsleep() && !var1.deadlineWakeIssued && sleepDurationElapsed(var1.sleepStartedWorldHours, worldAgeHours(), 8)) {
         var1.deadlineWakeIssued = true;
         DebugLog.log("[NPCFW] " + (var1.automatic ? "Automatic" : "Manual") + " sleep reached duration npc=" + ownerKey(var0));

         try {
            SleepingEvent.instance.wakeUp(var0);
         } catch (Throwable var3) {
            var0.setAsleep(false);
         }
      }
   }

   private static float scheduledWakeHour(float var0, int var1) {
      if (!Float.isFinite(var0)) {
         var0 = 0.0F;
      }

      float var2 = (var0 + Math.max(0, var1)) % 24.0F;
      return var2 < 0.0F ? var2 + 24.0F : var2;
   }

   private static boolean sleepDurationElapsed(double var0, double var2, int var4) {
      return Double.isFinite(var0) && Double.isFinite(var2) && var2 >= var0 && var2 - var0 >= Math.max(0, var4);
   }

   private static double worldAgeHours() {
      try {
         return GameTime.getInstance() != null ? GameTime.getInstance().getWorldAgeHours() : Double.NaN;
      } catch (Throwable var1) {
         return Double.NaN;
      }
   }

   private static void configureVanillaSleepSurface(IsoNPC var0, SafehouseSleepSystem.SleepSpot var1) {
      if (var0 != null) {
         SafehouseSleepSystem.Kind var2 = var1 != null ? var1.kind : SafehouseSleepSystem.Kind.FLOOR;

         try {
            var0.setBed(var2 == SafehouseSleepSystem.Kind.FLOOR ? null : var1.furniture);
         } catch (Throwable var6) {
         }

         try {
            var0.setOnBed(var2 == SafehouseSleepSystem.Kind.BED);
         } catch (Throwable var5) {
         }

         try {
            var0.setBedType(vanillaBedTypeFor(var2));
         } catch (Throwable var4) {
         }
      }
   }

   private static String vanillaBedTypeFor(SafehouseSleepSystem.Kind var0) {
      if (var0 == SafehouseSleepSystem.Kind.BED) {
         return "goodBed";
      } else {
         return var0 == SafehouseSleepSystem.Kind.COUCH ? "averageBed" : "floor";
      }
   }

   private static void pauseForManualSleep(IsoNPC var0) {
      SafehouseSocialSystem.preemptForSleep(var0);
      SafehouseLeisureSystem.preemptForSleep(var0);

      try {
         SafehouseFoodSystem.tick(var0, 0.0F, true);
      } catch (Throwable var4) {
      }

      SafehouseLumberjackJob.pauseForExternalAction(var0, "LUMBERJACK_PAUSED_SLEEP");
      SafehouseFarmCareJob.pauseForExternalAction(var0, "FARM_CARE_PAUSED_SLEEP");
      SafehouseFarmerJob.pauseForExternalAction(var0, "FARM_WATERING_PAUSED_SLEEP");
      SafehouseFarmProductionJob.pauseForExternalAction(var0, "FARM_PRODUCTION_PAUSED");
      SafehouseGuardJob.pauseForExternalAction(var0, "GUARD_ARMING_PAUSED_SLEEP");

      try {
         var0.StopAllActionQueue();
      } catch (Throwable var3) {
      }

      try {
         var0.clearTimedActionPathMovement();
      } catch (Throwable var2) {
      }

      var0.cancelAllTasks();
      var0.getTaskRunner().reset(var0);
   }

   private static void finishManualSleep(IsoNPC var0, boolean var1, String var2) {
      if (var0 != null) {
         SafehouseSleepSystem.ManualSleepRuntime var3 = activeRuntime(var0);
         boolean var4 = var3 != null && var3.automatic;
         String var5 = ownerKey(var0);
         boolean var6 = var3 != null && var3.sleepStarted && isUrgentSelfCareInterruption(var2);
         boolean var7 = var3 != null && (var3.sleepStarted || var3.waking || var3.furnitureActionQueued)
            || var0.isSittingOnFurniture()
            || var0.isSitOnGround()
            || SafehouseSleepAnimationController.isActive(var0);
         if (var6) {
            INTERRUPTED_RESUMES.put(
               var5, new SafehouseSleepSystem.InterruptedResume(var3.spot, var3.automatic, var3.sleepStartedWorldHours, var3.resumeWakeHour, var2)
            );
         } else {
            INTERRUPTED_RESUMES.remove(var5);
         }

         var0.getBlackboard().remove(var4 ? "safehouse.sleep.automaticRuntime" : "safehouse.sleep.manualRuntime");

         try {
            var0.setAsleep(false);
         } catch (Throwable var9) {
         }

         clearSleepActions(var0);
         if (!var6) {
            releaseReservation(var5);
         }

         if (var4 && !var1 && !var6) {
            AUTO_SLEEP_RETRY_AT.put(var5, System.currentTimeMillis() + 30000L);
         } else if (var4) {
            AUTO_SLEEP_RETRY_AT.remove(var5);
         }

         if (var7 && !var0.isDead() && var0.getVehicle() == null) {
            WAKE_RELEASES.put(var5, new SafehouseSleepSystem.WakeRelease());
         }

         setTask(var0, var1 ? "IDLE" : "SLEEP_INTERRUPTED");
         if (!var4) {
            MANUAL_SLEEP_RESULTS.put(
               var5, var1 ? "completed: finished the requested eight-hour sleep" : "partial: " + (var2 != null ? var2 : "sleep interrupted")
            );
         }

         if (var1) {
            GibberishBridge.emit(var0, "sleep.rested");
         } else {
            reportSleepInterruption(var0, var2);
         }

         DebugLog.log("[NPCFW] " + (var4 ? "Automatic" : "Manual") + " sleep " + (var1 ? "finished" : "stopped") + " npc=" + ownerKey(var0) + " reason=" + var2);
      }
   }

   private static boolean isUrgentSelfCareInterruption(String var0) {
      String var1 = var0 != null ? var0.toLowerCase() : "";
      return var1.contains("severe thirst") || var1.contains("severe hunger");
   }

   private static float forceWakeHourOf(IsoNPC var0) {
      try {
         return var0 != null ? var0.getForceWakeUpTime() : -1.0F;
      } catch (Throwable var2) {
         return -1.0F;
      }
   }

   private static void reportSleepDestination(IsoNPC var0, SafehouseSleepSystem.SleepSpot var1) {
      if (var1 == null || var1.kind == SafehouseSleepSystem.Kind.FLOOR) {
         GibberishBridge.emit(var0, "sleep.floor_fallback");
      } else if (var1.kind == SafehouseSleepSystem.Kind.COUCH) {
         GibberishBridge.emit(var0, "Sleep|Using an available couch instead");
      } else {
         GibberishBridge.emit(var0, "Sleep|Going to the assigned bed");
      }
   }

   private static void reportSleepInterruption(IsoNPC var0, String var1) {
      String var2 = var1 != null ? var1.toLowerCase() : "";
      if (var2.contains("danger")) {
         GibberishBridge.emit(var0, "Sleep|Sleep interrupted by danger");
      } else if (var2.startsWith("woke")) {
         GibberishBridge.emit(var0, "Sleep|Waking because of an urgent need or danger");
      } else if (!var2.contains("unreachable") && !var2.contains("bed") && !var2.contains("sleeping place") && !var2.contains("sit")) {
         GibberishBridge.emit(var0, "Sleep|Waking before fully rested");
      } else {
         GibberishBridge.emit(var0, "Sleep|Assigned bed is unavailable or unreachable");
      }
   }

   private static SafehouseSleepSystem.ManualSleepRuntime manualRuntime(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.sleep.manualRuntime") : null;
      return var1 instanceof SafehouseSleepSystem.ManualSleepRuntime ? (SafehouseSleepSystem.ManualSleepRuntime)var1 : null;
   }

   private static SafehouseSleepSystem.ManualSleepRuntime automaticRuntime(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.sleep.automaticRuntime") : null;
      return var1 instanceof SafehouseSleepSystem.ManualSleepRuntime ? (SafehouseSleepSystem.ManualSleepRuntime)var1 : null;
   }

   private static SafehouseSleepSystem.ManualSleepRuntime activeRuntime(IsoNPC var0) {
      SafehouseSleepSystem.ManualSleepRuntime var1 = manualRuntime(var0);
      return var1 != null ? var1 : automaticRuntime(var0);
   }

   private static boolean canStartAutomaticSleep(IsoNPC var0, boolean var1) {
      if (automaticSleepEnabled
         && var0 != null
         && !var0.isDead()
         && !var0.isAsleep()
         && var0.getVehicle() == null
         && activeRuntime(var0) == null
         && !var1
         && sleepEligible(var0)) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0.getNPCData());
         if (var2 == null || !inside(var2, (int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), (int)Math.floor(var0.getZ()))) {
            return false;
         } else if (wakeReasonFor(var0, var1) != null) {
            return false;
         } else {
            return hasCriticalSleepWork(var0) ? false : shouldStartAutomaticSleep(fatigueOf(var0), false, false) || OmniRuntime.resting(var0.getNPCData());
         }
      } else {
         return false;
      }
   }

   static boolean shouldStartAutomaticSleep(float var0, boolean var1, boolean var2) {
      return !var1 && !var2 && var0 >= AUTO_SLEEP_FATIGUE;
   }

   private static float fatigueOf(IsoNPC var0) {
      return statOf(var0, CharacterStat.FATIGUE);
   }

   private static float statOf(IsoNPC var0, CharacterStat var1) {
      try {
         return var0 != null && var1 != null && var0.getStats() != null ? var0.getStats().get(var1) : 0.0F;
      } catch (Throwable var3) {
         return 0.0F;
      }
   }

   private static float timeOfDay() {
      try {
         return GameTime.getInstance() != null ? GameTime.getInstance().getTimeOfDay() : 12.0F;
      } catch (Throwable var1) {
         return 12.0F;
      }
   }

   private static String wakeReasonFor(IsoNPC var0, boolean var1) {
      if (var1) {
         return "interrupted by danger";
      } else if (var0 == null) {
         return null;
      } else {
         boolean var2 = false;
         int var3 = 0;

         try {
            var2 = var0.isOnFire();
         } catch (Throwable var13) {
         }

         try {
            if (var0.getBodyDamage() != null) {
               var3 = var0.getBodyDamage().getNumPartsBleeding();
            }
         } catch (Throwable var12) {
         }

         float var4 = 1.0F;

         try {
            var4 = var0.getHealth();
         } catch (Throwable var11) {
         }

         float var5 = statOf(var0, CharacterStat.HUNGER);
         float var6 = statOf(var0, CharacterStat.THIRST);
         if (!shouldWakeForUrgentNeed(var4, var3, var5, var6, var2)) {
            SafehouseSleepSystem.ManualSleepRuntime var7 = activeRuntime(var0);
            long var8 = System.currentTimeMillis();
            if (var7 != null && !var7.waking && var8 >= var7.nextCorpseCheckMs) {
               var7.nextCorpseCheckMs = var8 + 2000L;
               IsoGridSquare var10 = var7.spot.furniture != null
                  ? var7.spot.furniture.getSquare()
                  : (var0.getCell() != null ? var0.getCell().getGridSquare(var7.spot.x, var7.spot.y, var7.spot.z) : null);
               if (!SafehouseWorkRestController.isAwayFromCorpses(var10)) {
                  return "sleeping place has nearby corpses";
               }
            }

            return null;
         } else if (var2) {
            return "woke for fire";
         } else if (var3 > 0) {
            return "woke for bleeding";
         } else if (var4 <= 0.35F) {
            return "woke with critical health";
         } else {
            return var6 >= 0.85F ? "woke with severe thirst" : "woke with severe hunger";
         }
      }
   }

   static boolean shouldWakeForUrgentNeed(float var0, int var1, float var2, float var3, boolean var4) {
      return var4 || var1 > 0 || var0 <= 0.35F || var3 >= 0.85F || var2 >= 0.9F;
   }

   private static boolean hasCriticalSleepWork(IsoNPC var0) {
      return SafehouseFoodSystem.hasActiveRuntimeWork(var0)
         || SafehouseHaulerJob.hasActiveRuntimeWork(var0)
         || SafehouseLumberjackJob.hasCleanupRuntimeWork(var0)
         || SafehouseFarmCareJob.hasCleanupRuntimeWork(var0)
         || SafehouseFarmerJob.hasCleanupRuntimeWork(var0)
         || SafehouseFarmProductionJob.hasCleanupRuntimeWork(var0);
   }

   public static synchronized void captureForSave(IsoNPC var0, NPCData var1) {
      if (var1 != null) {
         if (PENDING_RESUMES.containsKey(ownerKey(var0))) {
            var1.wasSleeping = true;
         } else {
            SafehouseSleepSystem.ManualSleepRuntime var2 = var0 != null ? activeRuntime(var0) : null;
            if (shouldPersistSleep(var2 != null, var2 != null && var2.sleepStarted, var2 != null && var2.waking, var0 != null && var0.isAsleep())
               && var2.spot != null) {
               var1.wasSleeping = true;
               var1.sleepKind = var2.spot.kind.name();
               var1.sleepSpotX = var2.spot.x;
               var1.sleepSpotY = var2.spot.y;
               var1.sleepSpotZ = var2.spot.z;
               var1.sleepSpotSlot = var2.spot.slot;
               var1.sleepAutomatic = var2.automatic;
               var1.sleepStartedWorldHours = var2.sleepStartedWorldHours;
               float var3 = -1.0F;

               try {
                  var3 = var0.getForceWakeUpTime();
               } catch (Throwable var5) {
               }

               var1.sleepWakeHour = var3;
            } else {
               var1.wasSleeping = false;
            }
         }
      }
   }

   private static boolean shouldPersistSleep(boolean var0, boolean var1, boolean var2, boolean var3) {
      return var0 && var1 && !var2 && var3;
   }

   private static void clearSleepRuntime(IsoNPC var0) {
      if (var0 != null && activeRuntime(var0) != null) {
         var0.getBlackboard().remove("safehouse.sleep.manualRuntime");
         var0.getBlackboard().remove("safehouse.sleep.automaticRuntime");

         try {
            var0.setAsleep(false);
         } catch (Throwable var2) {
         }
      }
   }

   private static void clearSleepActions(IsoNPC var0) {
      if (var0 != null) {
         callLuaBoolean("NPCFW_cancelSleepPrototype", var0);
         var0.clearTimedActionPathMovement();
         SafehouseSleepAnimationController.clear(var0);

         try {
            var0.setForceWakeUpTime(-1.0F);
         } catch (Throwable var7) {
         }

         try {
            var0.setAsleepTime(0.0F);
         } catch (Throwable var6) {
         }

         try {
            var0.setTimeOfSleep(0.0F);
         } catch (Throwable var5) {
         }

         try {
            var0.setBed(null);
         } catch (Throwable var4) {
         }

         try {
            var0.setOnBed(false);
         } catch (Throwable var3) {
         }

         try {
            var0.setBedType("averageBed");
         } catch (Throwable var2) {
         }

         try {
            if (!var0.isSittingOnFurniture() && !var0.isSitOnGround() && !var0.isGettingUp()) {
               var0.clearVariable("forceGetUp");
            } else {
               var0.setVariable("forceGetUp", true);
            }
         } catch (Throwable var8) {
         }

         clearPostSleepCombatState(var0);
      }
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1;
      }
   }

   private static SafehouseSleepSystem.SleepSpot resolveAssignedBed(IsoNPC var0, String var1, FactionBase var2) {
      SafehouseManager var3 = SafehouseManager.getInstance();
      FactionBase.BedAssignment var4 = var3.playerBedAssignmentFor(var1);
      if (var4 == null) {
         return null;
      } else {
         IsoObject var5 = var3.resolvePlayerBedAssignment(var4);
         if (var5 != null && SafehouseWorkRestController.isAwayFromCorpses(var5.getSquare())) {
            SafehouseManager.BedInfo var6 = var3.inspectPlayerBed(var5);
            if (var6.validBed && var6.insideSafehouse && clean(var4.bedKey).equals(var6.key) && var4.slot >= 0 && var4.slot < var6.capacity) {
               ArrayList var7 = furnitureParts(var5, true);
               IsoObject var8 = bedFootPart(var7, var5, var4.slot);
               NPCMoveTargets.Point var9 = bestReachableBedSide(var0, var7, var8);
               return !var7.isEmpty() && allInside(var2, var7) && !physicallyOccupied(var0, var7, var6.key, var4.slot) && var9 != null
                  ? new SafehouseSleepSystem.SleepSpot(
                     SafehouseSleepSystem.Kind.BED, var6.key + "#" + var4.slot, var8, var4.slot, var6.x, var6.y, var6.z, var9.x, var9.y, var9.z, var7
                  )
                  : null;
            } else {
               return null;
            }
         } else {
            return null;
         }
      }
   }

   private static SafehouseSleepSystem.SleepSpot reserveSavedSpot(IsoNPC var0, NPCData var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var1);
      if (var0 != null && var1 != null && var2 != null) {
         SafehouseSleepSystem.Kind var3;
         try {
            var3 = SafehouseSleepSystem.Kind.valueOf(clean(var1.sleepKind).toUpperCase());
         } catch (IllegalArgumentException var7) {
            var3 = null;
         }

         SafehouseSleepSystem.SleepSpot var4 = null;
         if (var3 == SafehouseSleepSystem.Kind.BED) {
            SafehouseSleepSystem.SleepSpot var5 = resolveAssignedBed(var0, ownerKey(var0), var2);
            if (matchesSavedSpot(var5, var1)) {
               var4 = var5;
            }
         } else if (var3 == SafehouseSleepSystem.Kind.COUCH) {
            for (SafehouseSleepSystem.SleepSpot var6 : findCouches(var0, var2)) {
               if (matchesSavedSpot(var6, var1)) {
                  var4 = var6;
                  break;
               }
            }
         } else if (var3 == SafehouseSleepSystem.Kind.FLOOR && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
            IsoGridSquare var9 = IsoWorld.instance.currentCell.getGridSquare(var1.sleepSpotX, var1.sleepSpotY, var1.sleepSpotZ);
            if (isSafeFloor(var0, var9) && hasPath(var0, var9)) {
               var4 = new SafehouseSleepSystem.SleepSpot(
                  SafehouseSleepSystem.Kind.FLOOR,
                  floorKey(var1.sleepSpotX, var1.sleepSpotY, var1.sleepSpotZ),
                  null,
                  var1.sleepSpotSlot,
                  var1.sleepSpotX,
                  var1.sleepSpotY,
                  var1.sleepSpotZ,
                  var1.sleepSpotX + 0.5F,
                  var1.sleepSpotY + 0.5F,
                  var1.sleepSpotZ,
                  Collections.emptyList()
               );
            }
         }

         return claim(ownerKey(var0), var4) ? var4 : reserve(var0);
      } else {
         return null;
      }
   }

   private static boolean matchesSavedSpot(SafehouseSleepSystem.SleepSpot var0, NPCData var1) {
      return var0 != null
         && var1 != null
         && var0.x == var1.sleepSpotX
         && var0.y == var1.sleepSpotY
         && var0.z == var1.sleepSpotZ
         && var0.slot == var1.sleepSpotSlot;
   }

   private static List<SafehouseSleepSystem.SleepSpot> findCouches(IsoNPC var0, FactionBase var1) {
      ArrayList<SleepSpot> var2 = new ArrayList();
      HashSet var3 = new HashSet();
      List<IsoObject> var4 = SafehouseLeisureIndex.snapshot(var1).seats;

      for (IsoObject var6 : var4) {
         if (var6 != null && SafehouseWorkRestController.isAwayFromCorpses(var6.getSquare())) {
            SafehouseSleepSystem.CouchRef var7 = couchRefFor(var6);
            NPCMoveTargets.Point var8 = var7 != null ? bestReachablePart(var0, var7.parts) : null;
            if (var7 != null && var3.add(var7.key) && allInside(var1, var7.parts) && !physicallyOccupied(var0, var7.parts, var7.key, -1) && var8 != null) {
               var2.add(
                  new SafehouseSleepSystem.SleepSpot(
                     SafehouseSleepSystem.Kind.COUCH, var7.key, var7.anchor, 0, var7.x, var7.y, var7.z, var8.x, var8.y, var8.z, var7.parts
                  )
               );
            }
         }
      }

      var2.sort(Comparator.comparingDouble(var1x -> distanceSq(var0, var1x)));
      if (!var4.isEmpty()) {
         DebugLog.log("[NPCFW] Sleep couch scan npc=" + ownerKey(var0) + " indexedSeats=" + var4.size() + " candidates=" + var2.size());
      }

      return var2;
   }

   private static SafehouseSleepSystem.CouchRef couchRefFor(IsoObject var0) {
      try {
         if (var0 != null && var0.getSquare() != null && !SafehouseManager.getInstance().isAssignableBedObject(var0)) {
            ArrayList<IsoObject> var1 = furnitureParts(var0, false);
            int var2 = 0;
            HashSet var3 = new HashSet();

            for (IsoObject var5 : var1) {
               var2 += Math.max(0, SeatingManager.getInstance().getTilePositionCount(var5));
               IsoGridSquare var6 = var5.getSquare();
               if (var6 != null) {
                  var3.add(var6.getX() + ":" + var6.getY() + ":" + var6.getZ());
               }
            }

            if (var2 >= 1 && (var3.size() >= 2 || var2 >= 2)) {
               IsoObject var8 = (IsoObject)var1.get(0);
               IsoGridSquare var9 = var8.getSquare();
               SafehouseSleepSystem.CouchRef var10 = new SafehouseSleepSystem.CouchRef();
               var10.anchor = var8;
               var10.x = var9.getX();
               var10.y = var9.getY();
               var10.z = var9.getZ();
               var10.key = "couch:" + var10.x + ":" + var10.y + ":" + var10.z;
               var10.parts.addAll(var1);
               return var10;
            } else {
               return null;
            }
         } else {
            return null;
         }
      } catch (Throwable var7) {
         return null;
      }
   }

   private static SafehouseSleepSystem.SleepSpot findFloor(IsoNPC var0, FactionBase var1) {
      IsoCell var2 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      if (var2 == null) {
         return null;
      } else {
         String var3 = ownerKey(var0);
         IsoGridSquare var4 = var0.getCurrentSquare();
         if (var4 != null
            && var4.getX() == (int)Math.floor(var0.getX())
            && var4.getY() == (int)Math.floor(var0.getY())
            && var4.getZ() == (int)Math.floor(var0.getZ())
            && var2.getGridSquare(var4.getX(), var4.getY(), var4.getZ()) == var4
            && inside(var1, var4.getX(), var4.getY(), var4.getZ())) {
            String var5 = floorKey(var4.getX(), var4.getY(), var4.getZ());
            if (isSpotAvailable(var5, var3) && isSafeFloor(var0, var4)) {
               return new SafehouseSleepSystem.SleepSpot(
                  SafehouseSleepSystem.Kind.FLOOR,
                  var5,
                  null,
                  0,
                  var4.getX(),
                  var4.getY(),
                  var4.getZ(),
                  var4.getX() + 0.5F,
                  var4.getY() + 0.5F,
                  var4.getZ(),
                  Collections.emptyList()
               );
            }
         }

         SafehouseSleepSystem.FloorSearch var9 = FLOOR_SEARCHES.get(var1);
         if (var9 == null || !var9.matches(var0, var1, var2)) {
            var9 = buildFloorSearch(var0, var1, var2);
            FLOOR_SEARCHES.put(var1, var9);
         }

         for (SafehouseSleepSystem.FloorCandidate var7 : var9.candidates) {
            if (isSpotAvailable(var7.key, var3)) {
               IsoGridSquare var8 = var2.getGridSquare(var7.x, var7.y, var7.z);
               if (isSafeFloor(var0, var8) && hasPath(var0, var8)) {
                  return new SafehouseSleepSystem.SleepSpot(
                     SafehouseSleepSystem.Kind.FLOOR, var7.key, null, 0, var7.x, var7.y, var7.z, var7.x + 0.5F, var7.y + 0.5F, var7.z, Collections.emptyList()
                  );
               }
            }
         }

         return null;
      }
   }

   private static SafehouseSleepSystem.FloorSearch buildFloorSearch(IsoNPC var0, FactionBase var1, IsoCell var2) {
      ArrayList<FloorCandidate> var3 = new ArrayList();
      HashSet var4 = new HashSet();
      int var5 = Math.min(var1.minZ, var1.maxZ);
      int var6 = Math.max(var1.minZ, var1.maxZ);
      int var7 = (int)Math.floor(var0.getX());
      int var8 = (int)Math.floor(var0.getY());
      int var9 = var7;
      int var10 = var8;
      double var11 = Double.MAX_VALUE;

      for (FactionBase.Area var14 : var1.areas) {
         if (var14 != null) {
            int var15 = Math.max(var14.minX, Math.min(var14.maxX, var7));
            int var16 = Math.max(var14.minY, Math.min(var14.maxY, var8));
            double var17 = (double)(var15 - var7) * (var15 - var7) + (double)(var16 - var8) * (var16 - var8);
            if (var17 < var11) {
               var11 = var17;
               var9 = var15;
               var10 = var16;
            }
         }
      }

      for (FactionBase.Area var24 : var1.areas) {
         if (var24 != null) {
            int var25 = Math.max(var24.minX, var9 - 24);
            int var26 = Math.min(var24.maxX, var9 + 24);
            int var27 = Math.max(var24.minY, var10 - 24);
            int var18 = Math.min(var24.maxY, var10 + 24);

            for (int var19 = var5; var19 <= var6; var19++) {
               for (int var20 = var27; var20 <= var18; var20++) {
                  for (int var21 = var25; var21 <= var26; var21++) {
                     String var22 = floorKey(var21, var20, var19);
                     if (var4.add(var22)) {
                        var3.add(new SafehouseSleepSystem.FloorCandidate(var21, var20, var19, var22));
                     }
                  }
               }
            }
         }
      }

      var3.sort(Comparator.comparingDouble(var1x -> distanceSq(var0, var1x.x + 0.5, var1x.y + 0.5, var1x.z)));
      return new SafehouseSleepSystem.FloorSearch(var0, var1, var2, var3);
   }

   private static boolean claim(String var0, SafehouseSleepSystem.SleepSpot var1) {
      if (var1 != null && isSpotAvailable(var1.key, var0)) {
         if (!SafehouseLeisureSystem.reserveFurnitureForSleep(reservationParts(var1), var0)) {
            return false;
         } else {
            SafehouseSleepSystem.SleepSpot var2 = SPOTS_BY_NPC.put(var0, var1);
            if (var2 != null && !var2.key.equals(var1.key)) {
               OWNERS_BY_SPOT.remove(var2.key);
               SafehouseLeisureSystem.releaseFurnitureForSleep(reservationParts(var2), var0);
            }

            OWNERS_BY_SPOT.put(var1.key, var0);
            return true;
         }
      } else {
         return false;
      }
   }

   private static List<IsoObject> reservationParts(SafehouseSleepSystem.SleepSpot var0) {
      if (var0 == null) {
         return Collections.emptyList();
      } else {
         return var0.kind == SafehouseSleepSystem.Kind.BED && var0.slot >= 0 && var0.furniture != null
            ? Collections.singletonList(var0.furniture)
            : var0.furnitureParts;
      }
   }

   private static boolean isSpotAvailable(String var0, String var1) {
      String var2 = OWNERS_BY_SPOT.get(var0);
      return var2 == null || var2.equals(var1);
   }

   private static boolean isStillPresent(SafehouseSleepSystem.SleepSpot var0, FactionBase var1, IsoNPC var2) {
      if (var0 == null || var1 == null || !inside(var1, var0.x, var0.y, var0.z)) {
         return false;
      } else if (var0.kind == SafehouseSleepSystem.Kind.FLOOR) {
         IsoCell var5 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
         return var5 != null && isSafeFloor(var2, var5.getGridSquare(var0.x, var0.y, var0.z));
      } else {
         for (IsoObject var4 : var0.furnitureParts) {
            if (var4 == null || var4.getSquare() == null || var4.getObjectIndex() < 0 || !SafehouseWorkRestController.isAwayFromCorpses(var4.getSquare())) {
               return false;
            }
         }

         return !var0.furnitureParts.isEmpty();
      }
   }

   private static ArrayList<IsoObject> furnitureParts(IsoObject var0, boolean var1) {
      ArrayList<IsoObject> var2 = new ArrayList();
      if (var0 != null && var0.hasSpriteGrid()) {
         var0.getSpriteGridObjectsIncludingSelf(var2);
      }

      if (var2.isEmpty() && var0 != null) {
         var2.add(var0);
      }

      ArrayList<IsoObject> var3 = new ArrayList();

      for (IsoObject var5 : var2) {
         if (var5 != null && var5.getSquare() != null && (!var1 || var5.hasProperty(IsoFlagType.bed)) && !var3.contains(var5)) {
            var3.add(var5);
         }
      }

      var3.sort((var0x, var1x) -> {
         IsoGridSquare var2x = var0x.getSquare();
         IsoGridSquare var3x = var1x.getSquare();
         int var4 = Integer.compare(var2x.getZ(), var3x.getZ());
         if (var4 == 0) {
            var4 = Integer.compare(var2x.getX(), var3x.getX());
         }

         if (var4 == 0) {
            var4 = Integer.compare(var2x.getY(), var3x.getY());
         }

         return var4 != 0 ? var4 : Integer.compare(var0x.getObjectIndex(), var1x.getObjectIndex());
      });
      return var3;
   }

   private static boolean allInside(FactionBase var0, List<IsoObject> var1) {
      if (var1 != null && !var1.isEmpty()) {
         for (IsoObject var3 : var1) {
            IsoGridSquare var4 = var3 != null ? var3.getSquare() : null;
            if (var4 == null || !inside(var0, var4.getX(), var4.getY(), var4.getZ())) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean inside(FactionBase var0, int var1, int var2, int var3) {
      if (var0 != null && var3 >= Math.min(var0.minZ, var0.maxZ) && var3 <= Math.max(var0.minZ, var0.maxZ)) {
         for (FactionBase.Area var5 : var0.areas) {
            if (var5 != null && var1 >= var5.minX && var1 <= var5.maxX && var2 >= var5.minY && var2 <= var5.maxY) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean physicallyOccupied(IsoNPC var0, List<IsoObject> var1, String var2, int var3) {
      for (IsoObject var5 : var1) {
         try {
            if (var3 < 0 && var5.isFurnitureOccupied(var0)) {
               return true;
            }
         } catch (Throwable var9) {
         }
      }

      for (IsoPlayer var12 : IsoPlayer.getPlayers()) {
         if (blocksSpot(var12, var0, var1, var2, var3)) {
            return true;
         }
      }

      for (IsoObject var13 : var1) {
         IsoGridSquare var6 = var13.getSquare();
         if (var6 != null && var6.getMovingObjects() != null) {
            for (IsoMovingObject var8 : var6.getMovingObjects()) {
               if (var8 instanceof IsoPlayer && blocksSpot((IsoPlayer)var8, var0, var1, var2, var3)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   private static boolean physicallyOccupied(IsoNPC var0, SafehouseSleepSystem.SleepSpot var1) {
      if (var1 != null && var1.kind != SafehouseSleepSystem.Kind.FLOOR) {
         String var2 = var1.key;
         int var3 = var1.kind == SafehouseSleepSystem.Kind.BED ? var1.slot : -1;
         int var4 = var3 >= 0 ? var2.lastIndexOf(35) : -1;
         if (var4 >= 0) {
            var2 = var2.substring(0, var4);
         }

         return physicallyOccupied(var0, var1.furnitureParts, var2, var3);
      } else {
         return false;
      }
   }

   private static boolean blocksSpot(IsoPlayer var0, IsoNPC var1, List<IsoObject> var2, String var3, int var4) {
      if (var0 != null && var0 != var1 && !var0.isDead()) {
         String var5 = var0 instanceof IsoNPC ? ownerKey((IsoNPC)var0) : "";
         SafehouseSleepSystem.SleepSpot var6 = SPOTS_BY_NPC.get(var5);
         IsoObject var7 = var4 >= 0 ? bedFootPart(var2, null, var4) : null;

         try {
            IsoObject var8 = var0.getBed();
            if (var0.isAsleep() && var8 != null && (var7 != null ? var8 == var7 : var2.contains(var8))) {
               return true;
            }

            IsoObject var9 = var0.getSitOnFurnitureObject();
            if (var0.isSittingOnFurniture() && var9 != null && (var7 != null ? var9 == var7 : var2.contains(var9))) {
               return true;
            }
         } catch (Throwable var11) {
         }

         if (var4 >= 0 && var6 != null && var6.kind == SafehouseSleepSystem.Kind.BED && var6.key.startsWith(var3 + "#") && !var6.key.equals(var3 + "#" + var4)) {
            return false;
         } else {
            IsoGridSquare var12 = var0.getCurrentSquare();
            if (var12 == null) {
               return false;
            } else if (var0 == var1) {
               return false;
            } else if (var7 != null) {
               return var7.getSquare() == var12;
            } else {
               for (IsoObject var10 : var2) {
                  if (var10.getSquare() == var12) {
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

   private static NPCMoveTargets.Point bestReachablePart(IsoNPC var0, List<IsoObject> var1) {
      NPCMoveTargets.Point var2 = bestReachableSeatingPart(var0, var1);
      if (var2 != null) {
         return var2;
      } else {
         NPCMoveTargets.Point var3 = null;
         double var4 = Double.MAX_VALUE;

         for (IsoObject var7 : var1) {
            NPCMoveTargets.Point var8 = NPCContainerAccess.bestPathConfirmedObjectInteractionPoint(var0, var7);
            if (var8 != null) {
               double var9 = distanceSq(var0, var8.x, var8.y, var8.z);
               if (var9 < var4) {
                  var4 = var9;
                  var3 = var8;
               }
            }
         }

         return var3;
      }
   }

   private static NPCMoveTargets.Point bestReachableSeatingPart(IsoNPC var0, List<IsoObject> var1) {
      NPCMoveTargets.Point var2 = null;
      double var3 = Double.MAX_VALUE;

      for (IsoObject var6 : var1) {
         NPCMoveTargets.Point var7 = NPCContainerAccess.bestPathConfirmedSeatInteractionPoint(var0, var6);
         if (var7 != null) {
            double var8 = distanceSq(var0, var7.x, var7.y, var7.z);
            if (var8 < var3) {
               var3 = var8;
               var2 = var7;
            }
         }
      }

      return var2;
   }

   private static NPCMoveTargets.Point bestReachableBedSide(IsoNPC var0, List<IsoObject> var1, IsoObject var2) {
      if (var0 != null && var1 != null && !var1.isEmpty()) {
         if (var2 != null && var2.getSquare() != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
            int var3 = Integer.MAX_VALUE;
            int var4 = Integer.MIN_VALUE;
            int var5 = Integer.MAX_VALUE;
            int var6 = Integer.MIN_VALUE;
            int var7 = var2.getSquare().getZ();

            for (IsoObject var9 : var1) {
               IsoGridSquare var10 = var9 != null ? var9.getSquare() : null;
               if (var10 != null) {
                  var3 = Math.min(var3, var10.getX());
                  var4 = Math.max(var4, var10.getX());
                  var5 = Math.min(var5, var10.getY());
                  var6 = Math.max(var6, var10.getY());
               }
            }

            if (var3 == Integer.MAX_VALUE) {
               return null;
            } else {
               IsoGridSquare var22 = var2.getSquare();
               String var23 = bedFootFacing(var2);
               int var24 = "E".equals(var23) ? 1 : ("W".equals(var23) ? -1 : 0);
               int var11 = "S".equals(var23) ? 1 : ("N".equals(var23) ? -1 : 0);
               ArrayList<IsoGridSquare> var12 = new ArrayList();
               IsoCell var13 = IsoWorld.instance.currentCell;
               addOutsideBedSide(var12, var13, var22, var11, -var24, var3, var4, var5, var6, var7);
               addOutsideBedSide(var12, var13, var22, -var11, var24, var3, var4, var5, var6, var7);
               NPCMoveTargets.Point var14 = null;
               double var15 = Double.MAX_VALUE;

               for (IsoGridSquare var18 : var12) {
                  if (isSafeFloor(var0, var18) && hasPath(var0, var18)) {
                     NPCMoveTargets.Point var19 = new NPCMoveTargets.Point(var18.getX() + 0.5F, var18.getY() + 0.5F, var18.getZ());
                     double var20 = distanceSq(var0, var19.x, var19.y, var19.z);
                     if (var20 < var15) {
                        var14 = var19;
                        var15 = var20;
                     }
                  }
               }

               return var14 != null ? var14 : bestReachablePart(var0, var1);
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static void addOutsideBedSide(
      List<IsoGridSquare> var0, IsoCell var1, IsoGridSquare var2, int var3, int var4, int var5, int var6, int var7, int var8, int var9
   ) {
      int var10 = var2.getX() + var3;
      int var11 = var2.getY() + var4;
      if (var10 < var5 || var10 > var6 || var11 < var7 || var11 > var8) {
         addSquare(var0, var1.getGridSquare(var10, var11, var9));
      }
   }

   private static void addSquare(List<IsoGridSquare> var0, IsoGridSquare var1) {
      if (var1 != null && !var0.contains(var1)) {
         var0.add(var1);
      }
   }

   private static IsoObject bedFootPart(List<IsoObject> var0, IsoObject var1) {
      return bedFootPart(var0, var1, -1);
   }

   private static IsoObject bedFootPart(List<IsoObject> var0, IsoObject var1, int var2) {
      if (var0 != null && !var0.isEmpty()) {
         String var3 = bedFootFacing(var1 != null && var0.contains(var1) ? var1 : (IsoObject)var0.get(0));
         boolean var4 = "N".equals(var3) || "S".equals(var3);
         int var5 = "E".equals(var3) ? 1 : ("W".equals(var3) ? -1 : 0);
         int var6 = "S".equals(var3) ? 1 : ("N".equals(var3) ? -1 : 0);
         int var7 = Integer.MIN_VALUE;

         for (IsoObject var9 : var0) {
            IsoGridSquare var10 = var9 != null ? var9.getSquare() : null;
            if (var10 != null) {
               int var11 = var10.getX() * var5 + var10.getY() * var6;
               var7 = Math.max(var7, var11);
            }
         }

         ArrayList<IsoObject> var18 = new ArrayList();

         for (IsoObject var21 : var0) {
            IsoGridSquare var23 = var21 != null ? var21.getSquare() : null;
            if (var23 != null && var23.getX() * var5 + var23.getY() * var6 == var7) {
               var18.add(var21);
            }
         }

         var18.sort(Comparator.comparingInt(var1x -> {
            IsoGridSquare var2x = var1x.getSquare();
            return var4 ? var2x.getX() : var2x.getY();
         }));
         if (var2 >= 0) {
            return (IsoObject)var18.get(Math.min(var2, var18.size() - 1));
         } else {
            IsoGridSquare var20 = var1 != null ? var1.getSquare() : null;
            if (var20 == null) {
               return (IsoObject)var18.get(0);
            } else {
               IsoObject var22 = (IsoObject)var18.get(0);
               int var24 = var4 ? var20.getX() : var20.getY();
               int var12 = Integer.MAX_VALUE;

               for (IsoObject var14 : var18) {
                  IsoGridSquare var15 = var14.getSquare();
                  int var16 = var4 ? var15.getX() : var15.getY();
                  int var17 = Math.abs(var16 - var24);
                  if (var17 < var12) {
                     var22 = var14;
                     var12 = var17;
                  }
               }

               return var22;
            }
         }
      } else {
         return var1;
      }
   }

   static String bedFacing(IsoObject var0) {
      try {
         String var1 = var0 != null && var0.getProperties() != null ? var0.getProperties().get("Facing") : null;
         if ("N".equals(var1) || "S".equals(var1) || "E".equals(var1) || "W".equals(var1)) {
            return var1;
         }
      } catch (Throwable var3) {
      }

      try {
         String var4 = SeatingManager.getInstance().getFacingDirection(var0);
         if ("N".equals(var4) || "S".equals(var4) || "E".equals(var4) || "W".equals(var4)) {
            return var4;
         }
      } catch (Throwable var2) {
      }

      return "S";
   }

   static String bedFootFacing(IsoObject var0) {
      String var1 = bedFacing(var0);
      if ("N".equals(var1)) {
         return "S";
      } else if ("S".equals(var1)) {
         return "N";
      } else {
         return "E".equals(var1) ? "W" : "E";
      }
   }

   private static boolean isSafeFloor(IsoNPC var0, IsoGridSquare var1) {
      if (var1 != null
         && NavGrid.isNavigationFloor(var1)
         && !var1.HasStairs()
         && !var1.isOutside()
         && var1.getFire() == null
         && SafehouseWorkRestController.isAwayFromCorpses(var1)
         && !blocksDoorway(var1)) {
         boolean var2 = var0 != null && var0.getCurrentSquare() == var1;
         if (!var2 && !var1.isFree(true)) {
            return false;
         } else {
            if (!var2 && var0 != null) {
               try {
                  if (!var0.canStandAt(var1.getX() + 0.5F, var1.getY() + 0.5F, var1.getZ())) {
                     return false;
                  }
               } catch (Throwable var5) {
               }
            }

            if (var1.getMovingObjects() != null) {
               for (IsoMovingObject var4 : var1.getMovingObjects()) {
                  if (var4 instanceof IsoPlayer && var4 != var0) {
                     return false;
                  }
               }
            }

            return true;
         }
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

   private static boolean hasPath(IsoNPC var0, IsoGridSquare var1) {
      IsoGridSquare var2 = var0 != null ? var0.getCurrentSquare() : null;
      if (var2 == null || var1 == null) {
         return false;
      } else if (var2 == var1) {
         return true;
      } else {
         try {
            return NPCPathfinder.canReachNow(var0, var2.getX(), var2.getY(), NavGrid.levelOf(var0), var1.getX(), var1.getY(), var1.getZ());
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   private static boolean isFurnitureSpot(SafehouseSleepSystem.SleepSpot var0, IsoObject var1) {
      return var0 != null && var1 != null && var0.furnitureParts.contains(var1);
   }

   public static synchronized boolean isFurnitureReservedByOther(IsoObject var0, String var1) {
      for (Entry var3 : SPOTS_BY_NPC.entrySet()) {
         if (!((String)var3.getKey()).equals(var1) && isFurnitureSpot((SafehouseSleepSystem.SleepSpot)var3.getValue(), var0)) {
            return true;
         }
      }

      return false;
   }

   private static double distanceSq(IsoNPC var0, SafehouseSleepSystem.SleepSpot var1) {
      return var1 == null ? Double.MAX_VALUE : distanceSq(var0, var1.x + 0.5, var1.y + 0.5, var1.z);
   }

   private static double distanceSq(IsoNPC var0, IsoGridSquare var1) {
      return var1 == null ? Double.MAX_VALUE : distanceSq(var0, var1.getX() + 0.5, var1.getY() + 0.5, var1.getZ());
   }

   private static double distanceSq(IsoNPC var0, double var1, double var3, int var5) {
      if (var0 == null) {
         return Double.MAX_VALUE;
      } else {
         double var6 = var1 - var0.getX();
         double var8 = var3 - var0.getY();
         double var10 = var5 - var0.getZ();
         return var6 * var6 + var8 * var8 + var10 * var10 * 36.0;
      }
   }

   private static String floorKey(int var0, int var1, int var2) {
      return "floor:" + var0 + ":" + var1 + ":" + var2;
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null ? clean(var0.getNPCId()) : "";
   }

   private static String clean(String var0) {
      return var0 != null ? var0.trim() : "";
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
         DebugLog.log("[NPCFW] Sleep Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   private static final class AutomaticAdmissionRequest {
      int frame;
   }

   private static final class CouchRef {
      String key;
      IsoObject anchor;
      int x;
      int y;
      int z;
      final ArrayList<IsoObject> parts = new ArrayList<>();
   }

   private static final class FloorCandidate {
      final int x;
      final int y;
      final int z;
      final String key;

      FloorCandidate(int var1, int var2, int var3, String var4) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.key = var4;
      }
   }

   private static final class FloorSearch {
      final IsoCell cell;
      final float originX;
      final float originY;
      final float originZ;
      final int minZ;
      final int maxZ;
      final int[] areaBounds;
      final List<SafehouseSleepSystem.FloorCandidate> candidates;

      FloorSearch(IsoNPC var1, FactionBase var2, IsoCell var3, List<SafehouseSleepSystem.FloorCandidate> var4) {
         this.cell = var3;
         this.originX = var1.getX();
         this.originY = var1.getY();
         this.originZ = var1.getZ();
         this.minZ = var2.minZ;
         this.maxZ = var2.maxZ;
         this.candidates = var4;
         this.areaBounds = new int[var2.areas.size() * 5];

         for (int var5 = 0; var5 < var2.areas.size(); var5++) {
            FactionBase.Area var6 = var2.areas.get(var5);
            if (var6 != null) {
               int var7 = var5 * 5;
               this.areaBounds[var7] = 1;
               this.areaBounds[var7 + 1] = var6.minX;
               this.areaBounds[var7 + 2] = var6.minY;
               this.areaBounds[var7 + 3] = var6.maxX;
               this.areaBounds[var7 + 4] = var6.maxY;
            }
         }
      }

      boolean matches(IsoNPC var1, FactionBase var2, IsoCell var3) {
         if (this.cell == var3
            && this.originX == var1.getX()
            && this.originY == var1.getY()
            && this.originZ == var1.getZ()
            && this.minZ == var2.minZ
            && this.maxZ == var2.maxZ
            && this.areaBounds.length == var2.areas.size() * 5) {
            for (int var4 = 0; var4 < var2.areas.size(); var4++) {
               FactionBase.Area var5 = var2.areas.get(var4);
               int var6 = var4 * 5;
               if (var5 == null) {
                  if (this.areaBounds[var6] != 0) {
                     return false;
                  }
               } else if (this.areaBounds[var6] == 0
                  || this.areaBounds[var6 + 1] != var5.minX
                  || this.areaBounds[var6 + 2] != var5.minY
                  || this.areaBounds[var6 + 3] != var5.maxX
                  || this.areaBounds[var6 + 4] != var5.maxY) {
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      }
   }

   private static final class InterruptedResume {
      final SafehouseSleepSystem.SleepSpot spot;
      final boolean automatic;
      final double sleepStartedWorldHours;
      final float wakeHour;
      final String reason;

      InterruptedResume(SafehouseSleepSystem.SleepSpot var1, boolean var2, double var3, float var5, String var6) {
         this.spot = var1;
         this.automatic = var2;
         this.sleepStartedWorldHours = var3;
         this.wakeHour = var5;
         this.reason = var6;
      }
   }

   public static enum Kind {
      BED,
      COUCH,
      FLOOR;
   }

   private static final class ManualSleepRuntime {
      final SafehouseSleepSystem.SleepSpot spot;
      final NPCMoveTargets.Point approach;
      final boolean automatic;
      NPCTask moveTask;
      int moveAttempts;
      boolean sleepStarted;
      boolean waking;
      boolean interrupted;
      String interruptionReason;
      boolean furnitureActionQueued;
      boolean droveFurniturePath;
      boolean deadlineWakeIssued;
      boolean resuming;
      float resumeWakeHour = -1.0F;
      double sleepStartedWorldHours = Double.NaN;
      long nextCorpseCheckMs;

      ManualSleepRuntime(SafehouseSleepSystem.SleepSpot var1, boolean var2) {
         this.spot = var1;
         this.automatic = var2;
         this.approach = new NPCMoveTargets.Point(var1.approachX, var1.approachY, var1.approachZ);
      }
   }

   private static final class PendingResume {
      final NPCData data;
      final long startedAtMs = System.currentTimeMillis();
      long nextAttemptAtMs;

      PendingResume(NPCData var1) {
         this.data = var1;
      }
   }

   public static final class SleepSpot {
      public final SafehouseSleepSystem.Kind kind;
      public final String key;
      public final IsoObject furniture;
      public final int slot;
      public final int x;
      public final int y;
      public final int z;
      public final float approachX;
      public final float approachY;
      public final int approachZ;
      public final List<IsoObject> furnitureParts;

      private SleepSpot(
         SafehouseSleepSystem.Kind var1,
         String var2,
         IsoObject var3,
         int var4,
         int var5,
         int var6,
         int var7,
         float var8,
         float var9,
         int var10,
         List<IsoObject> var11
      ) {
         this.kind = var1;
         this.key = var2;
         this.furniture = var3;
         this.slot = var4;
         this.x = var5;
         this.y = var6;
         this.z = var7;
         this.approachX = var8;
         this.approachY = var9;
         this.approachZ = var10;
         this.furnitureParts = Collections.unmodifiableList(new ArrayList<>(var11));
      }
   }

   private static final class WakeRelease {
      final long startedAtMs = System.currentTimeMillis();
   }
}
