package npcfw.safehouse.social;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import npcfw.ai.bt.Blackboard;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.SelfCareCoordinator;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import se.krka.kahlua.integration.LuaReturn;
import zombie.GameTime;
import zombie.Lua.LuaManager;
import zombie.characters.CharacterStat;
import zombie.core.random.Rand;
import zombie.debug.DebugLog;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.iso.LosUtil;
import zombie.iso.LosUtil.TestResults;

public final class SafehouseSocialSystem {
   private static final float MAX_PARTNER_DISTANCE_SQ = 900.0F;
   private static final float CONVERSATION_DISTANCE_SQ = 7.5625F;
   private static final long APPROACH_TIMEOUT_MS = 35000L;
   private static final int MAX_APPROACH_ATTEMPTS = 3;
   private static final int[][] MEETING_OFFSETS = new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
   private static final Map<IsoNPC, SafehouseSocialSystem.Session> PARTICIPANTS = new IdentityHashMap<>();
   private static final Map<String, Double> NEXT_OPPORTUNITY_WORLD_HOURS = new HashMap<>();
   private static final Map<String, String> LAST_PARTNER_BY_OWNER = new HashMap<>();
   private static final String[] SPEAKER_GESTURES = new String[]{"undecided", "shrug", "no", "yes", "thumbsdown", "stop", "thumbsup", "thankyou"};
   private static final String[] LISTENER_GESTURES = new String[]{"yes", "no", "undecided", "shrug", "thumbsdown", "thumbsup", "thankyou"};

   private SafehouseSocialSystem() {
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 != null && var0.getNPCData() != null) {
         SafehouseSocialSystem.Session var3;
         synchronized (SafehouseSocialSystem.class) {
            var3 = PARTICIPANTS.get(var0);
         }

         if (var3 == null) {
            double var14 = worldAgeHours();
            String var6 = ownerKey(var0);
            synchronized (SafehouseSocialSystem.class) {
               Double var8 = NEXT_OPPORTUNITY_WORLD_HOURS.get(var6);
               if (var8 != null && var8 > var14) {
                  return false;
               }
            }

            if (!canStart(var0)) {
               return false;
            } else {
               synchronized (SafehouseSocialSystem.class) {
                  Double var17 = NEXT_OPPORTUNITY_WORLD_HOURS.get(var6);
                  if (var17 == null) {
                     NEXT_OPPORTUNITY_WORLD_HOURS.put(var6, var14 + SafehouseSocialSchedule.retryDelayHours(randomUnit()));
                     return false;
                  }

                  if (var17 > var14) {
                     return false;
                  }
               }

               float var16 = stat(var0, CharacterStat.BOREDOM);
               float var18 = stat(var0, CharacterStat.UNHAPPINESS);
               float var9 = stat(var0, CharacterStat.STRESS);
               if (!SafehouseSocialSchedule.shouldStart(timeOfDay(), var16, var18, var9, randomUnit())) {
                  deferRetry(var0, var14);
                  return false;
               } else {
                  SafehouseSocialSystem.PartnerPlan var10 = selectPartner(var0);
                  if (var10 != null && begin(var0, var10, var14)) {
                     return true;
                  } else {
                     deferRetry(var0, var14);
                     return false;
                  }
               }
            }
         } else if (var2 || !canContinue(var3.initiator) || !canContinue(var3.partner)) {
            finish(var3, false, "priority or eligibility changed");
            return true;
         } else if (!SafehouseLeisureSystem.reserveActivityResource(var3.meetingSquare, var3.owner, SafehouseLeisureSystem.ResourceKind.OBJECT)) {
            finish(var3, false, "meeting tile reservation was lost");
            return true;
         } else {
            return tickSession(var0, var3);
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean hasActive(IsoNPC var0) {
      return var0 != null && PARTICIPANTS.containsKey(var0);
   }

   public static void preemptForPrimaryWork(IsoNPC var0) {
      cancelParticipant(var0, "primary work");
   }

   public static void preemptForBasicNeed(IsoNPC var0) {
      cancelParticipant(var0, "basic need");
   }

   public static void preemptForSleep(IsoNPC var0) {
      cancelParticipant(var0, "sleep");
   }

   public static void interrupt(IsoNPC var0) {
      cancelParticipant(var0, "danger or urgent interruption");
   }

   public static void pauseForDistance(IsoNPC var0) {
      cancelParticipant(var0, "distance phase-out");
   }

   public static void cancel(IsoNPC var0) {
      cancelParticipant(var0, "roster or runtime cleanup");
   }

   public static void prepareForSave() {
      ArrayList<SafehouseSocialSystem.Session> var0;
      synchronized (SafehouseSocialSystem.class) {
         var0 = uniqueSessions();
      }

      for (SafehouseSocialSystem.Session var2 : var0) {
         finish(var2, false, "save snapshot");
      }
   }

   public static void reset() {
      ArrayList<SafehouseSocialSystem.Session> var0;
      synchronized (SafehouseSocialSystem.class) {
         var0 = uniqueSessions();
      }

      for (SafehouseSocialSystem.Session var2 : var0) {
         finish(var2, false, "framework reset");
      }

      synchronized (SafehouseSocialSystem.class) {
         PARTICIPANTS.clear();
         NEXT_OPPORTUNITY_WORLD_HOURS.clear();
         LAST_PARTNER_BY_OWNER.clear();
      }
   }

   private static boolean tickSession(IsoNPC var0, SafehouseSocialSystem.Session var1) {
      if (var1 != null && (var0 == var1.initiator || var0 == var1.partner)) {
         if (var1.phase == SafehouseSocialSystem.Phase.APPROACHING) {
            holdPartner(var1);
            return var0 != var1.initiator ? true : tickApproach(var1);
         } else {
            return tickConversation(var1);
         }
      } else {
         return false;
      }
   }

   private static boolean tickApproach(SafehouseSocialSystem.Session var0) {
      IsoNPC var1 = var0.initiator;
      if (conversationReady(var0)) {
         cancelExactPending(var0);
         startConversation(var0);
         return true;
      } else if (System.currentTimeMillis() >= var0.approachDeadlineMs) {
         finish(var0, false, "approach timed out");
         return true;
      } else {
         if (var0.pendingMove != null) {
            if (var0.pendingMove.isActive()) {
               setTask(var1, "SOCIAL_APPROACHING");
               return true;
            }

            boolean var2 = var0.pendingMove.status == NPCTask.Status.COMPLETED;
            var0.pendingMove = null;
            if (!var2 && ++var0.approachAttempts >= 3) {
               finish(var0, false, "approach path failed");
               return true;
            }

            SafehouseSocialSystem.PartnerPlan var3 = planMeeting(var1, var0.partner);
            if (var3 == null) {
               finish(var0, false, "partner is no longer reachable");
               return true;
            }

            if (!replaceMeetingReservation(var0, var3)) {
               finish(var0, false, "meeting tile was claimed");
               return true;
            }
         }

         NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var0.meetingPoint, "safehouseSocialConversation");
         NPCMoveTargets.markWalkOnly(var4);
         var1.getTaskRunner().addTask(var1, var4);
         var0.pendingMove = var4;
         setTask(var1, "SOCIAL_APPROACHING");
         return true;
      }
   }

   private static boolean tickConversation(SafehouseSocialSystem.Session var0) {
      if (!conversationReady(var0)) {
         finish(var0, false, "participants separated");
         return true;
      } else {
         faceEachOther(var0);
         double var1 = worldAgeHours();
         if (var0.phase == SafehouseSocialSystem.Phase.CLOSING) {
            if (var1 >= var0.endsAtWorldHours) {
               finish(var0, true, "completed");
            } else {
               updateConversationTasks(var0);
            }

            return true;
         } else if (var1 >= var0.endsAtWorldHours) {
            applyMoodBenefit(var0.initiator);
            applyMoodBenefit(var0.partner);
            if (Rand.Next(100) < 45) {
               var0.phase = SafehouseSocialSystem.Phase.CLOSING;
               var0.speaker = Rand.Next(2) == 0 ? var0.initiator : var0.partner;
               clearGesture(var0.initiator);
               clearGesture(var0.partner);
               playGesture(var0.speaker, "wavebye");
               var0.endsAtWorldHours = var1 + randomMinutes(0.8, 1.3) / 60.0;
               updateConversationTasks(var0);
               return true;
            } else {
               finish(var0, true, "completed");
               return true;
            }
         } else {
            if (var1 >= var0.nextTurnWorldHours) {
               var0.speaker = var0.speaker == var0.initiator ? var0.partner : var0.initiator;
               IsoNPC var3 = var0.speaker == var0.initiator ? var0.partner : var0.initiator;
               clearGesture(var0.initiator);
               clearGesture(var0.partner);
               playGesture(var0.speaker, randomElement(SPEAKER_GESTURES));
               if (Rand.Next(100) < 70) {
                  playGesture(var3, randomElement(LISTENER_GESTURES));
               }

               var0.nextTurnWorldHours = var1 + randomMinutes(0.9, 1.8) / 60.0;
            }

            updateConversationTasks(var0);
            return true;
         }
      }
   }

   private static void startConversation(SafehouseSocialSystem.Session var0) {
      var0.phase = SafehouseSocialSystem.Phase.CONVERSING;
      double var1 = worldAgeHours();
      var0.endsAtWorldHours = var1 + SafehouseSocialSchedule.sessionDurationHours(randomUnit());
      var0.nextTurnWorldHours = var1 + randomMinutes(0.8, 1.8) / 60.0;
      var0.speaker = var0.initiator;
      stopIfUnowned(var0.initiator);
      stopIfUnowned(var0.partner);
      faceEachOther(var0);
      playGesture(var0.initiator, "wavehi");
      updateConversationTasks(var0);
      DebugLog.log("[NPCFW] Social conversation active pair=" + var0.owner + " durationMinutes=" + Math.round((var0.endsAtWorldHours - var1) * 60.0));
   }

   private static boolean begin(IsoNPC var0, SafehouseSocialSystem.PartnerPlan var1, double var2) {
      if (var0 != null && var1 != null && var1.partner != null && var1.meetingPoint != null && var1.meetingSquare != null) {
         String var4 = pairOwner(var0, var1.partner);
         synchronized (SafehouseSocialSystem.class) {
            if (PARTICIPANTS.containsKey(var0) || PARTICIPANTS.containsKey(var1.partner)) {
               return false;
            }

            if (!SafehouseLeisureSystem.reserveActivityResource(var1.meetingSquare, var4, SafehouseLeisureSystem.ResourceKind.OBJECT)) {
               return false;
            }

            SafehouseSocialSystem.Session var6 = new SafehouseSocialSystem.Session(var0, var1.partner, var4, var1.meetingPoint, var1.meetingSquare);
            var6.approachDeadlineMs = System.currentTimeMillis() + 35000L;
            PARTICIPANTS.put(var0, var6);
            PARTICIPANTS.put(var1.partner, var6);
            NEXT_OPPORTUNITY_WORLD_HOURS.put(ownerKey(var0), var2 + SafehouseSocialSchedule.retryDelayHours(randomUnit()));
            NEXT_OPPORTUNITY_WORLD_HOURS.put(ownerKey(var1.partner), var2 + SafehouseSocialSchedule.retryDelayHours(randomUnit()));
         }

         if (SafehouseLeisureSystem.hasActive(var1.partner)) {
            SafehouseLeisureSystem.cancelAndRecover(var1.partner);
         }

         SafehouseLeisureSystem.deferAfterExternalActivity(var0);
         SafehouseLeisureSystem.deferAfterExternalActivity(var1.partner);
         setTask(var0, "SOCIAL_APPROACHING");
         setTask(var1.partner, "SOCIAL_WAITING_FOR_PARTNER");
         DebugLog.log("[NPCFW] Social conversation start pair=" + var4);
         SafehouseSocialSystem.Session var11;
         synchronized (SafehouseSocialSystem.class) {
            var11 = PARTICIPANTS.get(var0);
         }

         if (conversationReady(var11)) {
            startConversation(var11);
         }

         return true;
      } else {
         return false;
      }
   }

   private static SafehouseSocialSystem.PartnerPlan selectPartner(IsoNPC var0) {
      SafehouseSocialSystem.PartnerPlan var1 = null;
      float var2 = Float.MAX_VALUE;
      String var3 = LAST_PARTNER_BY_OWNER.get(ownerKey(var0));

      for (IsoNPC var5 : new ArrayList<>(NPCManager.getInstance().getPhasedInNPCs())) {
         if (var5 != null && var5 != var0 && canJoinConversation(var5)) {
            float var6 = spatialDistanceSq(var0, var5);
            if (!(var6 > 900.0F)) {
               SafehouseSocialSystem.PartnerPlan var7 = planMeeting(var0, var5);
               if (var7 != null) {
                  float var8 = ownerKey(var5).equals(var3) ? 36.0F : 0.0F;
                  float var9 = var6 + var8 + Rand.Next(1000) / 100.0F;
                  if (var9 < var2) {
                     var2 = var9;
                     var1 = var7;
                  }
               }
            }
         }
      }

      return var1;
   }

   private static boolean canJoinConversation(IsoNPC var0) {
      if (!SafehouseLeisureSystem.hasActive(var0)) {
         return canStart(var0);
      } else {
         String var1 = currentTask(var0);
         return canContinue(var0)
            && var1 != null
            && var1.startsWith("LEISURE_")
            && SafehouseLeisureSystem.canYieldToConversation(var0)
            && !blocksDoorway(var0.getCurrentSquare());
      }
   }

   private static SafehouseSocialSystem.PartnerPlan planMeeting(IsoNPC var0, IsoNPC var1) {
      if (var0 != null && var1 != null && var1.getCurrentSquare() != null) {
         if (SafehouseManager.getInstance().getBaseForNPC(var0) != SafehouseManager.getInstance().getBaseForNPC(var1)) {
            return null;
         } else if (isDirectlyConversable(var0, var1)) {
            IsoGridSquare var22 = var0.getCurrentSquare();
            return var22 != null
               ? new SafehouseSocialSystem.PartnerPlan(var1, new NPCMoveTargets.Point(var0.getX(), var0.getY(), NavGrid.levelOf(var0)), var22)
               : null;
         } else {
            NPCMoveTargets.Point var2 = NPCMoveTargets.resolveInteractionPoint(
               var0, (int)Math.floor(var1.getX()), (int)Math.floor(var1.getY()), NavGrid.levelOf(var1), false
            );
            ArrayList<NPCMoveTargets.Point> var3 = new ArrayList();
            if (var2 != null) {
               var3.add(var2);
            }

            int var4 = (int)Math.floor(var1.getX());
            int var5 = (int)Math.floor(var1.getY());
            int var6 = NavGrid.levelOf(var1);

            for (int[] var10 : MEETING_OFFSETS) {
               NPCMoveTargets.Point var11 = new NPCMoveTargets.Point(var4 + var10[0] + 0.5F, var5 + var10[1] + 0.5F, var6);
               if (!samePoint(var11, var2)) {
                  var3.add(var11);
               }
            }

            int var23 = (int)Math.floor(var0.getX());
            int var24 = (int)Math.floor(var0.getY());
            int var25 = NavGrid.levelOf(var0);
            IsoCell var26 = currentCell(var0);
            if (var26 == null) {
               return null;
            } else {
               SafehouseSocialSystem.PartnerPlan var27 = null;
               float var12 = Float.MAX_VALUE;

               for (NPCMoveTargets.Point var14 : var3) {
                  int var15 = (int)Math.floor(var14.x);
                  int var16 = (int)Math.floor(var14.y);
                  if (insideSafehouse(var0, var15, var16, var14.z) && lineClear(var26, var15, var16, var14.z, var4, var5, var6)) {
                     IsoGridSquare var17 = var26.getGridSquare(var15, var16, var14.z);
                     if (standableMeetingSquare(var0, var17, var15, var16, var14.z)
                        && (
                           var23 == var15 && var24 == var16 && var25 == var14.z || NPCPathfinder.canPlanRoute(var0, var23, var24, var25, var15, var16, var14.z)
                        )) {
                        float var18 = var0.getX() - var14.x;
                        float var19 = var0.getY() - var14.y;
                        float var20 = var25 - var14.z;
                        float var21 = var18 * var18 + var19 * var19 + var20 * var20 * 36.0F;
                        if (var21 < var12) {
                           var12 = var21;
                           var27 = new SafehouseSocialSystem.PartnerPlan(var1, var14, var17);
                        }
                     }
                  }
               }

               return var27;
            }
         }
      } else {
         return null;
      }
   }

   private static boolean replaceMeetingReservation(SafehouseSocialSystem.Session var0, SafehouseSocialSystem.PartnerPlan var1) {
      if (var0 != null && var1 != null) {
         if (var0.meetingSquare != var1.meetingSquare) {
            if (!SafehouseLeisureSystem.reserveActivityResource(var1.meetingSquare, var0.owner, SafehouseLeisureSystem.ResourceKind.OBJECT)) {
               return false;
            }

            SafehouseLeisureSystem.releaseActivityResource(var0.meetingSquare, var0.owner);
            var0.meetingSquare = var1.meetingSquare;
         }

         var0.meetingPoint = var1.meetingPoint;
         return true;
      } else {
         return false;
      }
   }

   private static boolean conversationReady(SafehouseSocialSystem.Session var0) {
      return var0 != null && isDirectlyConversable(var0.initiator, var0.partner);
   }

   private static boolean isDirectlyConversable(IsoNPC var0, IsoNPC var1) {
      if (var0 != null && var1 != null && NavGrid.levelOf(var0) == NavGrid.levelOf(var1) && !(spatialDistanceSq(var0, var1) > 7.5625F)) {
         IsoCell var2 = currentCell(var0);
         return var2 == null
            ? false
            : lineClear(var2, (int)var0.getX(), (int)var0.getY(), NavGrid.levelOf(var0), (int)var1.getX(), (int)var1.getY(), NavGrid.levelOf(var1));
      } else {
         return false;
      }
   }

   private static boolean lineClear(IsoCell var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      if (var0 != null && var3 == var6) {
         try {
            TestResults var7 = LosUtil.lineClear(var0, var1, var2, var3, var4, var5, var6, false);
            return var7 != TestResults.Blocked && var7 != TestResults.ClearThroughClosedDoor;
         } catch (Throwable var8) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean standableMeetingSquare(IsoNPC var0, IsoGridSquare var1, int var2, int var3, int var4) {
      if (var0 != null && var1 != null && !blocksDoorway(var1)) {
         boolean var5 = (int)Math.floor(var0.getX()) == var2 && (int)Math.floor(var0.getY()) == var3 && NavGrid.levelOf(var0) == var4;

         try {
            return !var5 && !var1.isFree(true) ? false : var5 || var0.canStandAt(var2 + 0.5F, var3 + 0.5F, var4);
         } catch (Throwable var9) {
            try {
               return var5 || var1.hasFloor();
            } catch (Throwable var8) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean blocksDoorway(IsoGridSquare var0) {
      IsoCell var1 = currentCell(null);
      if (var0 != null && var1 != null) {
         int[] var2 = new int[]{1, -1, 0, 0};
         int[] var3 = new int[]{0, 0, 1, -1};

         for (int var4 = 0; var4 < var2.length; var4++) {
            IsoGridSquare var5 = var1.getGridSquare(var0.getX() + var2[var4], var0.getY() + var3[var4], var0.getZ());
            if (var5 != null) {
               try {
                  if (var0.getDoorTo(var5) != null || var5.getDoorTo(var0) != null) {
                     return true;
                  }
               } catch (Throwable var7) {
               }
            }
         }

         return false;
      } else {
         return true;
      }
   }

   private static boolean samePoint(NPCMoveTargets.Point var0, NPCMoveTargets.Point var1) {
      return var0 != null
         && var1 != null
         && (int)Math.floor(var0.x) == (int)Math.floor(var1.x)
         && (int)Math.floor(var0.y) == (int)Math.floor(var1.y)
         && var0.z == var1.z;
   }

   private static boolean canStart(IsoNPC var0) {
      if (canContinue(var0) && !SafehouseLeisureSystem.hasActive(var0) && !hasBusyRuntime(var0) && !isSeated(var0) && !blocksDoorway(var0.getCurrentSquare())) {
         String var1 = currentTask(var0);
         return var1 == null || var1.isEmpty() || "IDLE".equals(var1) || "LEISURE_DECIDING".equals(var1) || var1.startsWith("SOCIAL_");
      } else {
         return false;
      }
   }

   private static boolean canContinue(IsoNPC var0) {
      return var0 != null
            && var0.getNPCData() != null
            && NPCManager.isBaseResident(var0)
            && !var0.isPossessed()
            && !var0.isPhaseSuspended()
            && !var0.isDead()
            && !var0.isAsleep()
            && var0.getVehicle() == null
            && !SelfCareCoordinator.shouldPreemptLeisure(var0)
            && !hasThreatState(var0)
         ? insideSafehouse(var0, (int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), NavGrid.levelOf(var0))
         : false;
   }

   private static boolean hasThreatState(IsoNPC var0) {
      try {
         Blackboard var1 = var0.getBlackboard();
         return var1 != null && (var1.getBool("inCombat", false) || var1.getInt("enemyCount", 0) > 0 || var1.has("bestTarget"));
      } catch (Throwable var2) {
         return true;
      }
   }

   private static boolean hasBusyRuntime(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         discardLegacyIdleWait(var0);
         if (var0.getTaskRunner().getActiveTask() == null && var0.getTaskRunner().getTaskQueue().isEmpty()) {
            try {
               return var0.getCharacterActions() != null && !var0.getCharacterActions().isEmpty();
            } catch (Throwable var2) {
               return true;
            }
         } else {
            return true;
         }
      } else {
         return true;
      }
   }

   private static void discardLegacyIdleWait(IsoNPC var0) {
      NPCTask var1 = var0.getTaskRunner().getActiveTask();
      if (isLegacyIdleWait(var1)) {
         var0.getTaskRunner().cancelActive(var0);
      }

      Iterator var2 = var0.getTaskRunner().getTaskQueue().iterator();

      while (var2.hasNext()) {
         NPCTask var3 = (NPCTask)var2.next();
         if (isLegacyIdleWait(var3)) {
            var2.remove();
            var3.cancel();
         }
      }
   }

   private static boolean isLegacyIdleWait(NPCTask var0) {
      if (var0 != null && "Wait".equals(var0.type)) {
         String var1 = var0.getExtraString("source", "");
         return var1.isEmpty() || "IdleLeaf".equals(var1);
      } else {
         return false;
      }
   }

   private static boolean isSeated(IsoNPC var0) {
      try {
         return var0.isSittingOnFurniture() || var0.isSitOnGround();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static void holdPartner(SafehouseSocialSystem.Session var0) {
      IsoNPC var1 = var0 != null ? var0.partner : null;
      if (var1 != null) {
         stopIfUnowned(var1);

         try {
            var1.faceLocationF(var0.initiator.getX(), var0.initiator.getY());
         } catch (Throwable var3) {
         }

         setTask(var1, "SOCIAL_WAITING_FOR_PARTNER");
      }
   }

   private static void faceEachOther(SafehouseSocialSystem.Session var0) {
      if (var0 != null) {
         stopIfUnowned(var0.initiator);
         stopIfUnowned(var0.partner);

         try {
            var0.initiator.faceLocationF(var0.partner.getX(), var0.partner.getY());
            var0.partner.faceLocationF(var0.initiator.getX(), var0.initiator.getY());
         } catch (Throwable var2) {
         }
      }
   }

   private static void stopIfUnowned(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         if (var0.getTaskRunner().getActiveTask() == null && var0.getTaskRunner().getTaskQueue().isEmpty() && !var0.hasTimedActions()) {
            try {
               var0.stopMovement();
            } catch (Throwable var2) {
            }
         }
      }
   }

   private static void updateConversationTasks(SafehouseSocialSystem.Session var0) {
      if (var0 != null && var0.speaker != null) {
         IsoNPC var1 = var0.speaker == var0.initiator ? var0.partner : var0.initiator;
         setTask(var0.speaker, "SOCIAL_TALKING");
         setTask(var1, "SOCIAL_LISTENING");
      }
   }

   private static void applyMoodBenefit(IsoNPC var0) {
      if (var0 != null && var0.getStats() != null) {
         try {
            var0.getStats().set(CharacterStat.BOREDOM, Math.max(0.0F, stat(var0, CharacterStat.BOREDOM) - 0.06F));
            var0.getStats().set(CharacterStat.UNHAPPINESS, Math.max(0.0F, stat(var0, CharacterStat.UNHAPPINESS) - 0.035F));
            var0.getStats().set(CharacterStat.STRESS, Math.max(0.0F, stat(var0, CharacterStat.STRESS) - 0.02F));
         } catch (Throwable var2) {
         }
      }
   }

   private static void cancelParticipant(IsoNPC var0, String var1) {
      SafehouseSocialSystem.Session var2;
      synchronized (SafehouseSocialSystem.class) {
         var2 = var0 != null ? PARTICIPANTS.get(var0) : null;
      }

      if (var2 != null) {
         finish(var2, false, var1);
      }
   }

   private static void finish(SafehouseSocialSystem.Session var0, boolean var1, String var2) {
      if (var0 != null) {
         synchronized (SafehouseSocialSystem.class) {
            if (PARTICIPANTS.get(var0.initiator) != var0 && PARTICIPANTS.get(var0.partner) != var0) {
               return;
            }

            PARTICIPANTS.remove(var0.initiator);
            PARTICIPANTS.remove(var0.partner);
         }

         cancelExactPending(var0);
         SafehouseLeisureSystem.releaseActivityResource(var0.meetingSquare, var0.owner);
         clearGesture(var0.initiator);
         clearGesture(var0.partner);
         clearSocialTask(var0.initiator);
         clearSocialTask(var0.partner);
         SafehouseLeisureSystem.deferAfterExternalActivity(var0.initiator);
         SafehouseLeisureSystem.deferAfterExternalActivity(var0.partner);
         double var11 = worldAgeHours();
         synchronized (SafehouseSocialSystem.class) {
            double var6 = var1 ? SafehouseSocialSchedule.completionCooldownHours(randomUnit()) : SafehouseSocialSchedule.retryDelayHours(randomUnit());
            NEXT_OPPORTUNITY_WORLD_HOURS.put(ownerKey(var0.initiator), var11 + var6);
            NEXT_OPPORTUNITY_WORLD_HOURS.put(ownerKey(var0.partner), var11 + var6);
            if (var1) {
               LAST_PARTNER_BY_OWNER.put(ownerKey(var0.initiator), ownerKey(var0.partner));
               LAST_PARTNER_BY_OWNER.put(ownerKey(var0.partner), ownerKey(var0.initiator));
            }
         }

         DebugLog.log("[NPCFW] Social conversation " + (var1 ? "complete" : "ended") + " pair=" + var0.owner + " reason=" + var2);
      }
   }

   private static void cancelExactPending(SafehouseSocialSystem.Session var0) {
      if (var0 != null && var0.pendingMove != null) {
         NPCTask var1 = var0.pendingMove;
         IsoNPC var2 = var0.initiator;
         if (var2 != null && var2.getTaskRunner() != null) {
            if (var2.getTaskRunner().getActiveTask() == var1) {
               var2.getTaskRunner().cancelActive(var2);
            } else if (var2.getTaskRunner().getTaskQueue().remove(var1)) {
               var1.cancel();
            }
         }

         var0.pendingMove = null;
      }
   }

   private static void playGesture(IsoNPC var0, String var1) {
      if (var0 != null && var1 != null) {
         callLuaBoolean("NPCFW_playSocialGesture", var0, var1);
      }
   }

   private static void clearGesture(IsoNPC var0) {
      if (var0 != null) {
         callLuaBoolean("NPCFW_clearSocialGesture", var0);
      }
   }

   private static void deferRetry(IsoNPC var0, double var1) {
      synchronized (SafehouseSocialSystem.class) {
         NEXT_OPPORTUNITY_WORLD_HOURS.put(ownerKey(var0), var1 + SafehouseSocialSchedule.retryDelayHours(randomUnit()));
      }
   }

   private static boolean insideSafehouse(IsoNPC var0, int var1, int var2, int var3) {
      FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var4 != null && var3 >= Math.min(var4.minZ, var4.maxZ) && var3 <= Math.max(var4.minZ, var4.maxZ)) {
         for (FactionBase.Area var6 : var4.areas) {
            if (var6 != null && var1 >= var6.minX && var1 <= var6.maxX && var2 >= var6.minY && var2 <= var6.maxY) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static IsoCell currentCell(IsoNPC var0) {
      if (IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         return IsoWorld.instance.currentCell;
      } else {
         return var0 != null ? var0.getCell() : null;
      }
   }

   private static float spatialDistanceSq(IsoNPC var0, IsoNPC var1) {
      if (var0 != null && var1 != null) {
         float var2 = var0.getX() - var1.getX();
         float var3 = var0.getY() - var1.getY();
         float var4 = NavGrid.levelOf(var0) - NavGrid.levelOf(var1);
         return var2 * var2 + var3 * var3 + var4 * var4 * 36.0F;
      } else {
         return Float.MAX_VALUE;
      }
   }

   private static float stat(IsoNPC var0, CharacterStat var1) {
      try {
         return var0 != null && var0.getStats() != null ? var0.getStats().get(var1) : 0.0F;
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

   private static double worldAgeHours() {
      try {
         return GameTime.getInstance().getWorldAgeHours();
      } catch (Throwable var1) {
         return System.currentTimeMillis() / 3600000.0;
      }
   }

   private static double randomMinutes(double var0, double var2) {
      return var2 <= var0 ? var0 : var0 + randomUnit() * (var2 - var0);
   }

   private static float randomUnit() {
      return Rand.Next(1000000) / 1000000.0F;
   }

   private static String randomElement(String[] var0) {
      return var0 != null && var0.length != 0 ? var0[Rand.Next(var0.length)] : null;
   }

   private static String currentTask(IsoNPC var0) {
      return var0 != null && var0.getNPCData() != null ? var0.getNPCData().currentSafehouseTask : null;
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1 != null && !var1.isEmpty() ? var1 : "IDLE";
      }
   }

   private static void clearSocialTask(IsoNPC var0) {
      String var1 = currentTask(var0);
      if (var1 != null && var1.startsWith("SOCIAL_")) {
         setTask(var0, "IDLE");
      }
   }

   private static String ownerKey(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null && !var0.getNPCData().npcId.isEmpty()) {
         return var0.getNPCData().npcId;
      } else {
         return var0 != null ? "npc@" + System.identityHashCode(var0) : "unknown";
      }
   }

   private static String pairOwner(IsoNPC var0, IsoNPC var1) {
      String var2 = ownerKey(var0);
      String var3 = ownerKey(var1);
      return var2.compareTo(var3) <= 0 ? "social:" + var2 + "|" + var3 : "social:" + var3 + "|" + var2;
   }

   private static ArrayList<SafehouseSocialSystem.Session> uniqueSessions() {
      ArrayList var0 = new ArrayList();

      for (SafehouseSocialSystem.Session var2 : PARTICIPANTS.values()) {
         if (var2 != null && !var0.contains(var2)) {
            var0.add(var2);
         }
      }

      return var0;
   }

   private static Boolean callLuaBoolean(String var0, Object... var1) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var2 = LuaManager.env.rawget(var0);
            if (var2 == null) {
               return null;
            } else {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var1);
               if (var3 != null && var3.isSuccess() && var3.size() > 0) {
                  Object var4 = var3.get(0);
                  return var4 instanceof Boolean ? (Boolean)var4 : null;
               } else {
                  return null;
               }
            }
         } else {
            return null;
         }
      } catch (Throwable var5) {
         DebugLog.log("[NPCFW] Social Lua call failed " + var0 + ": " + var5.getMessage());
         return null;
      }
   }

   private static final class PartnerPlan {
      final IsoNPC partner;
      final NPCMoveTargets.Point meetingPoint;
      final IsoGridSquare meetingSquare;

      PartnerPlan(IsoNPC var1, NPCMoveTargets.Point var2, IsoGridSquare var3) {
         this.partner = var1;
         this.meetingPoint = var2;
         this.meetingSquare = var3;
      }
   }

   private static enum Phase {
      APPROACHING,
      CONVERSING,
      CLOSING;
   }

   private static final class Session {
      final IsoNPC initiator;
      final IsoNPC partner;
      final String owner;
      NPCMoveTargets.Point meetingPoint;
      IsoGridSquare meetingSquare;
      SafehouseSocialSystem.Phase phase = SafehouseSocialSystem.Phase.APPROACHING;
      NPCTask pendingMove;
      IsoNPC speaker;
      long approachDeadlineMs;
      int approachAttempts;
      double endsAtWorldHours;
      double nextTurnWorldHours;

      Session(IsoNPC var1, IsoNPC var2, String var3, NPCMoveTargets.Point var4, IsoGridSquare var5) {
         this.initiator = var1;
         this.partner = var2;
         this.owner = var3;
         this.meetingPoint = var4;
         this.meetingSquare = var5;
      }
   }
}
