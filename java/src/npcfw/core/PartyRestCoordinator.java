package npcfw.core;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import npcfw.ai.NPCClassification;
import npcfw.utils.NPCMovementUtil;
import se.krka.kahlua.vm.KahluaTable;
import zombie.GameTime;
import zombie.ZomboidGlobals;
import zombie.ai.sadisticAIDirector.SleepingEvent;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoObject;

public final class PartyRestCoordinator {
   public static final int STATUS_NONE = 0;
   public static final int STATUS_PREPARING = 1;
   public static final int STATUS_READY = 2;
   public static final int STATUS_PLAYER_SLEEPING = 3;
   public static final int STATUS_ABORTED = -1;
   private static final String OLD_PARTY_REST_MARKER = "npcfwPartyRest";
   private static final double STRESS_TICKS_PER_GAME_HOUR = 1800.0;
   private static final double SLEEP_MOOD_RECOVERY_SCALE = 0.1;
   private static final double MAX_RECOVERY_SLICE_HOURS = 24.0;
   private static PartyRestCoordinator.SleepSession active;
   private static IsoPlayer lastLeader;
   private static int lastStatus = 0;
   private static String lastMessage = "";

   private PartyRestCoordinator() {
   }

   public static synchronized int begin(IsoPlayer var0, Object var1) {
      lastLeader = var0;
      lastStatus = 0;
      lastMessage = "";
      return 0;
   }

   public static synchronized void update() {
      if (active != null) {
         if (!isLiving(active.leader)) {
            finishActive(false);
         } else {
            repairSleepControlSlot(active.leader, false);
            if (!active.leader.isAsleep()) {
               applySleepMoodRecovery(active, true);
               finishActive(true);
            } else {
               maintainParticipants(active);
               applySleepMoodRecovery(active, false);
            }
         }
      } else {
         IsoPlayer var0 = findSleepingLeader();
         if (var0 != null) {
            repairSleepControlSlot(var0, false);
            beginTrackingSleep(var0);
         } else {
            recoverOrphanedSleepers();
         }
      }
   }

   public static synchronized boolean kickVanillaSleepGate(IsoPlayer var0) {
      IsoPlayer var1 = isSleepingLiving(var0) ? var0 : findSleepingLeader();
      if (var1 == null) {
         update();
         return vanillaSleepGateReady();
      } else {
         repairSleepControlSlot(var1, true);
         if (active == null) {
            beginTrackingSleep(var1);
         } else if (active.leader != var1) {
            finishActive(false);
            beginTrackingSleep(var1);
         }

         return vanillaSleepGateReady();
      }
   }

   public static synchronized boolean tickParticipant(IsoPlayer var0) {
      if (active != null && var0 != null && var0 != active.leader) {
         PartyRestCoordinator.SleepSnapshot var1 = active.participants.get(var0);
         if (var1 == null) {
            return false;
         } else {
            maintainParticipant(var0, var1, active.leader);
            return true;
         }
      } else {
         return false;
      }
   }

   public static synchronized int getStatus(IsoPlayer var0) {
      if (active != null && active.leader == var0) {
         return 3;
      } else if (isSleepingLiving(var0)) {
         return 3;
      } else {
         return var0 == lastLeader ? lastStatus : 0;
      }
   }

   public static synchronized String getMessage(IsoPlayer var0) {
      return var0 == lastLeader ? lastMessage : "";
   }

   public static synchronized void cancel(IsoPlayer var0) {
      if (active != null && (var0 == null || active.leader == var0)) {
         finishActive(false);
      }
   }

   public static synchronized boolean isControlSwitchBlocked() {
      return active != null || findSleepingLeader() != null || anyLivingPlayerAsleep();
   }

   public static synchronized void reset() {
      if (active != null) {
         finishActive(false);
      }

      lastLeader = null;
      lastStatus = 0;
      lastMessage = "";
      recoverOrphanedSleepers();
   }

   public static synchronized void recoverAfterLoad() {
      reset();
   }

   private static void beginTrackingSleep(IsoPlayer var0) {
      List<IsoPlayer> var1 = collectParticipants(var0);
      active = new PartyRestCoordinator.SleepSession(var0);

      for (IsoPlayer var3 : var1) {
         PartyRestCoordinator.SleepSnapshot var4 = new PartyRestCoordinator.SleepSnapshot(var3);
         active.participants.put(var3, var4);
         enterVanillaSleep(var3, var4, var0);
      }

      lastLeader = var0;
      lastStatus = 3;
      lastMessage = "";
      System.out.println("[NPCFW] Party sleep benefit tracking " + active.participants.size() + " companion(s).");
   }

   private static void finishActive(boolean var0) {
      PartyRestCoordinator.SleepSession var1 = active;
      active = null;
      if (var1 != null) {
         wakeParticipants(var1, var0);
         lastLeader = var1.leader;
         lastStatus = 0;
         lastMessage = "";
      }
   }

   private static void maintainParticipants(PartyRestCoordinator.SleepSession var0) {
      for (Entry var2 : var0.participants.entrySet()) {
         IsoPlayer var3 = (IsoPlayer)var2.getKey();
         if (isLiving(var3) && var3 != var0.leader) {
            maintainParticipant(var3, (PartyRestCoordinator.SleepSnapshot)var2.getValue(), var0.leader);
         }
      }
   }

   private static void maintainParticipant(IsoPlayer var0, PartyRestCoordinator.SleepSnapshot var1, IsoPlayer var2) {
      try {
         NPCMovementUtil.stopMovement(var0);
      } catch (Throwable var6) {
      }

      try {
         NPCMovementUtil.exitCombatStance(var0);
      } catch (Throwable var5) {
      }

      try {
         if (!var0.isAsleep()) {
            var0.setAsleep(true);
         }

         var0.setForceWakeUpTime(-1.0F);
         var0.setBed(var2 != null ? var2.getBed() : var1.bed);
         var0.setBedType(var2 != null ? var2.getBedType() : var1.bedType);
      } catch (Throwable var4) {
      }
   }

   private static void applySleepMoodRecovery(PartyRestCoordinator.SleepSession var0, boolean var1) {
      double var2 = GameTime.getInstance().getWorldAgeHours();
      double var4 = var2 - var0.lastMoodRecoveryWorldHours;
      var0.lastMoodRecoveryWorldHours = var2;
      if (!Double.isNaN(var4) && !Double.isInfinite(var4) && !(var4 <= 0.0)) {
         var4 = Math.min(var4, 24.0);
         float var6 = (float)(ZomboidGlobals.stressReduction * 1800.0 * var4);
         float var7 = (float)(ZomboidGlobals.boredomDecreaseRate * 0.1 * GameTime.getInstance().getMinutesPerDay() * 60.0 * var4);
         recoverSleepMood(var0.leader, var6, var7, var1);

         for (IsoPlayer var9 : var0.participants.keySet()) {
            recoverSleepMood(var9, var6, var7, false);
         }
      }
   }

   private static void recoverSleepMood(IsoPlayer var0, float var1, float var2, boolean var3) {
      if (isLiving(var0) && (var0.isAsleep() || var3)) {
         try {
            var0.getStats().remove(CharacterStat.STRESS, var1);
            var0.getStats().remove(CharacterStat.BOREDOM, var2);
            var0.getStats().remove(CharacterStat.UNHAPPINESS, var2);
         } catch (Throwable var5) {
         }
      }
   }

   private static void enterVanillaSleep(IsoPlayer var0, PartyRestCoordinator.SleepSnapshot var1, IsoPlayer var2) {
      try {
         NPCMovementUtil.stopMovement(var0);
         NPCMovementUtil.exitCombatStance(var0);
         var0.setBed(var2.getBed());
         var0.setBedType(var2.getBedType());
         var0.setForceWakeUpTime(var2.getForceWakeUpTime());
         var0.setAsleepTime(0.0F);
         var0.setAsleep(true);
         SleepingEvent.instance.setPlayerFallAsleep(var0, remainingSleepHours(var2));
         var0.setForceWakeUpTime(-1.0F);
      } catch (Throwable var4) {
         System.out.println("[NPCFW] Failed to start vanilla party sleep: " + var4.getMessage());
         maintainParticipant(var0, var1, var2);
      }
   }

   private static int remainingSleepHours(IsoPlayer var0) {
      float var1 = GameTime.getInstance().getTimeOfDay();
      float var2 = var0.getForceWakeUpTime();
      float var3 = var2 - var1;
      if (var3 <= 0.0F) {
         var3 += 24.0F;
      }

      return Math.max(1, Math.min(16, Math.round(var3)));
   }

   private static void wakeParticipants(PartyRestCoordinator.SleepSession var0, boolean var1) {
      int var2 = 0;

      for (Entry var4 : var0.participants.entrySet()) {
         IsoPlayer var5 = (IsoPlayer)var4.getKey();
         PartyRestCoordinator.SleepSnapshot var6 = (PartyRestCoordinator.SleepSnapshot)var4.getValue();
         if (var5 != null && var5 != var0.leader) {
            try {
               if (var1 && var5.isAsleep()) {
                  SleepingEvent.instance.wakeUp(var5);
               } else {
                  var5.setAsleep(false);
               }

               var5.setAsleep(var6.wasAsleep);
               var5.setBed(var6.bed);
               var5.setBedType(var6.bedType);
               var5.setForceWakeUpTime(var6.forceWakeUpTime);
               var5.setAsleepTime(var6.asleepTime);
               var5.setTimeOfSleep(0.0F);
               var5.setDelayToSleep(0.0F);
               if (!var6.wasAsleep) {
                  var5.setLastHourSleeped((int)var5.getHoursSurvived());
               }

               if (var5.getMoodles() != null) {
                  var5.getMoodles().Update();
               }

               var2++;
            } catch (Throwable var8) {
               System.out.println("[NPCFW] Failed to restore party sleeper: " + var8.getMessage());
            }
         }
      }

      System.out.println("[NPCFW] Vanilla party sleep ended for " + var2 + " companion(s).");
   }

   public static IsoPlayer getVanillaStatsGatePlayer(IsoGameCharacter var0) {
      if (var0 instanceof IsoPlayer) {
         IsoPlayer var1 = (IsoPlayer)var0;
         if (usesFrameworkVanillaStats(var1)) {
            return var1;
         }
      }

      return getInstance();
   }

   private static boolean usesFrameworkVanillaStats(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else if (NPCPossession.isAIControlledOriginal(var0)) {
         return true;
      } else if (var0 instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)var0;
         if (var1.isPossessed()) {
            return true;
         } else {
            NPCClassification var2 = var1.getClassification();
            return var2 == NPCClassification.COMPANION || var2 == NPCClassification.FACTION;
         }
      } else {
         return false;
      }
   }

   private static List<IsoPlayer> collectParticipants(IsoPlayer var0) {
      ArrayList var1 = new ArrayList();

      for (IsoNPC var3 : NPCManager.getInstance().getPhasedInNPCs()) {
         if (var3 != null && var3 != var0 && isLiving(var3) && NPCManager.isActivePartyMember(var3)) {
            var1.add(var3);
         }
      }

      IsoPlayer var4 = NPCPossession.getOriginalPlayer();
      if (NPCPossession.getOriginalPlayerAI() != null && var4 != null && var4 != var0 && isLiving(var4) && !var1.contains(var4)) {
         var1.add(var4);
      }

      return var1;
   }

   private static void recoverOrphanedSleepers() {
      for (IsoNPC var1 : NPCManager.getInstance().getPhasedInNPCs()) {
         clearOldPartyRestMarker(var1);
      }

      clearOldPartyRestMarker(NPCPossession.getOriginalPlayer());
   }

   private static IsoPlayer findSleepingLeader() {
      IsoPlayer var0 = getPlayerSlot(0);
      if (isEligibleSleepLeader(var0)) {
         return var0;
      } else {
         IsoPlayer var1 = getInstance();
         if (isEligibleSleepLeader(var1)) {
            return var1;
         } else {
            for (IsoPlayer var5 : getPlayerSlots()) {
               if (isEligibleSleepLeader(var5)) {
                  return var5;
               }
            }

            for (IsoNPC var7 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (isSleepingLiving(var7) && var7.isPossessed()) {
                  return var7;
               }
            }

            return null;
         }
      }
   }

   private static boolean isEligibleSleepLeader(IsoPlayer var0) {
      return isSleepingLiving(var0) && (!(var0 instanceof IsoNPC) || ((IsoNPC)var0).isPossessed());
   }

   private static boolean anyLivingPlayerAsleep() {
      for (IsoPlayer var3 : getPlayerSlots()) {
         if (isSleepingLiving(var3)) {
            return true;
         }
      }

      IsoPlayer var4 = NPCPossession.getOriginalPlayer();
      return NPCPossession.getOriginalPlayerAI() != null && isSleepingLiving(var4);
   }

   private static void repairSleepControlSlot(IsoPlayer var0, boolean var1) {
      if (isLiving(var0) && IsoPlayer.players != null && IsoPlayer.players.length != 0) {
         boolean var2 = var1 || var0 == getInstance() || var0 == getPlayerSlot(0) || var0 instanceof IsoNPC && ((IsoNPC)var0).isPossessed();
         if (var2) {
            try {
               if (var0 instanceof IsoNPC) {
                  ((IsoNPC)var0).setPossessed(true);
               }

               IsoPlayer var3 = NPCPossession.getOriginalPlayer();
               if (NPCPossession.getOriginalPlayerAI() != null && var3 != null && var3 != var0) {
                  NPCManager.clearPlayerSlotReferences(var3);
                  var3.playerIndex = 1;
               }

               boolean var4 = IsoPlayer.players[0] != var0 || var0.playerIndex != 0 || getInstance() != var0;
               var0.playerIndex = 0;
               NPCPossession.refreshControlledPlayer(var0);
               normalizeSinglePlayerSleepGate(var0);
               if (var4) {
                  System.out.println("[NPCFW] Repaired sleeping controlled player slot for vanilla timeskip.");
               }
            } catch (Throwable var5) {
               System.out.println("[NPCFW] Sleep player-slot repair failed: " + var5.getMessage());
            }
         }
      }
   }

   private static void normalizeSinglePlayerSleepGate(IsoPlayer var0) {
      if (IsoPlayer.players != null && var0 != null) {
         IsoPlayer.numPlayers = 1;
      }
   }

   private static boolean vanillaSleepGateReady() {
      try {
         return IsoPlayer.allPlayersAsleep();
      } catch (Throwable var1) {
         return false;
      }
   }

   private static void clearOldPartyRestMarker(IsoPlayer var0) {
      if (var0 != null) {
         try {
            KahluaTable var1 = var0.getModData();
            if (var1 != null && var1.rawget("npcfwPartyRest") != null) {
               var1.rawset("npcfwPartyRest", null);
               if (var0 != IsoPlayer.getInstance() && var0.isAsleep()) {
                  var0.setAsleep(false);
                  var0.setBed(null);
                  var0.setForceWakeUpTime(-1.0F);
                  var0.setTimeOfSleep(0.0F);
                  var0.setDelayToSleep(0.0F);
               }
            }
         } catch (Throwable var2) {
         }
      }
   }

   private static boolean isSleepingLiving(IsoPlayer var0) {
      return isLiving(var0) && var0.isAsleep();
   }

   private static boolean isLiving(IsoPlayer var0) {
      try {
         return var0 != null && var0.isAlive() && !var0.isDead();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static IsoPlayer getInstance() {
      try {
         return IsoPlayer.getInstance();
      } catch (Throwable var1) {
         return null;
      }
   }

   private static IsoPlayer getPlayerSlot(int var0) {
      try {
         return IsoPlayer.players != null && var0 >= 0 && var0 < IsoPlayer.players.length ? IsoPlayer.players[var0] : null;
      } catch (Throwable var2) {
         return null;
      }
   }

   private static IsoPlayer[] getPlayerSlots() {
      return IsoPlayer.players != null ? IsoPlayer.players : new IsoPlayer[0];
   }

   private static final class SleepSession {
      final IsoPlayer leader;
      final Map<IsoPlayer, PartyRestCoordinator.SleepSnapshot> participants = new IdentityHashMap<>();
      double lastMoodRecoveryWorldHours;

      SleepSession(IsoPlayer var1) {
         this.leader = var1;
         this.lastMoodRecoveryWorldHours = GameTime.getInstance().getWorldAgeHours();
      }
   }

   private static final class SleepSnapshot {
      final boolean wasAsleep;
      final IsoObject bed;
      final String bedType;
      final float forceWakeUpTime;
      final float asleepTime;

      SleepSnapshot(IsoPlayer var1) {
         this.wasAsleep = var1.isAsleep();
         this.bed = var1.getBed();
         this.bedType = var1.getBedType();
         this.forceWakeUpTime = var1.getForceWakeUpTime();
         this.asleepTime = var1.getAsleepTime();
      }
   }
}
