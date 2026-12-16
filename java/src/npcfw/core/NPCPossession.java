package npcfw.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.data.NPCData;
import npcfw.debug.PathfindingDebug;
import npcfw.debug.RangedCrosshairDebugRenderer;
import npcfw.debug.VehicleEntryDebug;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import zombie.Lua.LuaEventManager;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.ai.states.IdleState;
import zombie.ai.states.PathFindState;
import zombie.characters.IsoPlayer;
import zombie.core.skinnedmodel.ModelManager;
import zombie.iso.IsoCamera;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoWorld;
import zombie.iso.PlayerCamera;
import zombie.iso.fboRenderChunk.ObjectRenderInfo;
import zombie.pathfind.PathFindBehavior2;

public class NPCPossession {
   private static IsoNPC possessedNpc = null;
   private static IsoPlayer originalPlayer = null;
   private static PlayerAIController originalPlayerAI = null;
   private static IsoPlayer switchRepairPlayer = null;
   private static int switchRepairTicks = 0;
   private static int switchRepairIndex = 0;
   private static final int SWITCH_REPAIR_TICKS = 45;
   private static final int REMOTE_SWITCH_REPAIR_TICKS = 600;
   private static String pendingSaveRestoreNpcId = "";
   private static long pendingSaveRestoreTime = 0L;
   private static final long PENDING_SAVE_RESTORE_TTL_MS = 60000L;
   private static String pendingLoadRestoreNpcId = "";
   private static int pendingLoadRestoreDelayTicks = 0;
   private static int pendingLoadRestoreRetryTicks = 0;
   private static final int LOAD_RESTORE_INITIAL_DELAY_TICKS = 30;
   private static final int LOAD_RESTORE_RETRY_INTERVAL_TICKS = 15;

   public static boolean isPossessing() {
      return possessedNpc != null;
   }

   public static boolean isControlledCharacter(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (IsoPlayer.getInstance() == var0) {
               return true;
            }
         } catch (Exception var2) {
         }

         try {
            return IsoPlayer.players != null && IsoPlayer.players.length > 0 && IsoPlayer.players[0] == var0;
         } catch (Exception var3) {
            return false;
         }
      }
   }

   public static boolean isCursorControlledCharacter(Object var0) {
      if (!(var0 instanceof IsoPlayer)) {
         return false;
      } else {
         IsoPlayer var1 = (IsoPlayer)var0;

         try {
            if (isAIControlledOriginal(var1)) {
               return false;
            }
         } catch (Throwable var7) {
         }

         try {
            if (var1.isNpc()) {
               return false;
            }
         } catch (Throwable var8) {
            return false;
         }

         IsoPlayer var2 = null;
         IsoPlayer var3 = null;

         try {
            if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
               var2 = IsoPlayer.players[0];
            }
         } catch (Throwable var6) {
         }

         try {
            var3 = IsoPlayer.getInstance();
         } catch (Throwable var5) {
         }

         if (var2 != null && var3 != null) {
            return var2 == var1 && var3 == var1;
         } else {
            return var2 != null ? var2 == var1 : var3 == var1;
         }
      }
   }

   public static IsoPlayer getCursorControlledPlayer() {
      IsoPlayer var0 = null;
      IsoPlayer var1 = null;

      try {
         if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
            var0 = IsoPlayer.players[0];
         }
      } catch (Throwable var4) {
      }

      try {
         var1 = IsoPlayer.getInstance();
      } catch (Throwable var3) {
      }

      if (var0 != null && var1 != null && var0 == var1 && isCursorControlledCharacter(var0)) {
         return var0;
      } else if (var0 != null && isCursorControlledCharacter(var0)) {
         return var0;
      } else {
         return var1 != null && isCursorControlledCharacter(var1) ? var1 : null;
      }
   }

   public static boolean isAIControlledOriginal(IsoPlayer var0) {
      return var0 != null && var0 == originalPlayer && originalPlayerAI != null;
   }

   public static void clearForLoad() {
      IsoPlayer var0 = originalPlayer;

      try {
         if (possessedNpc != null) {
            possessedNpc.setPossessed(false);
            possessedNpc.playerIndex = 0;
            stopControlledInput(possessedNpc);
         }

         if (originalPlayer != null) {
            try {
               originalPlayer.setNpc(false);
            } catch (Exception var8) {
            }

            originalPlayer.playerIndex = 0;
            originalPlayer.setBlockMovement(false);
            stopControlledInput(originalPlayer);
         }
      } catch (Exception var9) {
         System.out.println("[NPCFW] clearForLoad failed: " + var9.getMessage());
      } finally {
         possessedNpc = null;
         originalPlayer = null;
         originalPlayerAI = null;
         switchRepairPlayer = null;
         switchRepairTicks = 0;
         switchRepairIndex = 0;
         pendingLoadRestoreNpcId = "";
         pendingLoadRestoreDelayTicks = 0;
         pendingLoadRestoreRetryTicks = 0;
      }

      if (var0 != null) {
         try {
            NPCManager.clearPlayerSlotReferences(var0);
            var0.setNpc(false);
            var0.playerIndex = 0;
            var0.setBlockMovement(false);
            stopControlledInput(var0);
            if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
               IsoPlayer.players[0] = var0;
            }

            IsoPlayer.setInstance(var0);
            refreshControlledPlayer(var0);
         } catch (Exception var7) {
            System.out.println("[NPCFW] restore original player for load failed: " + var7.getMessage());
         }
      }

      NPCManager.repairPlayerSlotsForLoad();
   }

   public static void discardForNewSession() {
      try {
         if (possessedNpc != null) {
            possessedNpc.setPossessed(false);
            possessedNpc.playerIndex = 0;
            stopControlledInput(possessedNpc);
         }

         if (originalPlayer != null) {
            try {
               originalPlayer.setNpc(false);
            } catch (Exception var5) {
            }

            originalPlayer.playerIndex = 0;
            originalPlayer.setBlockMovement(false);
            stopControlledInput(originalPlayer);
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] discardForNewSession failed: " + var6.getMessage());
      } finally {
         possessedNpc = null;
         originalPlayer = null;
         originalPlayerAI = null;
         switchRepairPlayer = null;
         switchRepairTicks = 0;
         switchRepairIndex = 0;
         pendingSaveRestoreNpcId = "";
         pendingSaveRestoreTime = 0L;
         pendingLoadRestoreNpcId = "";
         pendingLoadRestoreDelayTicks = 0;
         pendingLoadRestoreRetryTicks = 0;
      }
   }

   public static void prepareForPlayerDBSave() {
      if (possessedNpc != null) {
         String var0 = prepareForSave();
         System.out.println("[NPCFW] Prepared possession before players.db save" + (var0 != null && !var0.isEmpty() ? "; restore control=" + var0 : ""));
      }
   }

   public static IsoPlayer playerForDatabaseSave(IsoPlayer var0) {
      return var0 == possessedNpc && isLiving(originalPlayer) ? originalPlayer : var0;
   }

   public static String prepareForSave() {
      if (possessedNpc == null) {
         return getPendingSaveRestoreNpcId();
      } else {
         String var0 = possessedNpc.getNPCId();
         if (var0 == null) {
            var0 = "";
         }

         pendingSaveRestoreNpcId = var0;
         pendingSaveRestoreTime = System.currentTimeMillis();
         if (isLiving(originalPlayer)) {
            revert();
            return getPendingSaveRestoreNpcId();
         } else {
            promotePossessedToPermanentPlayer("save with no living original player", originalPlayer);
            pendingSaveRestoreNpcId = "";
            pendingSaveRestoreTime = 0L;
            return "";
         }
      }
   }

   public static String getSaveRestoreNpcId() {
      if (possessedNpc != null) {
         String var0 = possessedNpc.getNPCId();
         return var0 != null ? var0 : "";
      } else {
         return getPendingSaveRestoreNpcId();
      }
   }

   public static void postSave() {
      pendingSaveRestoreNpcId = "";
      pendingSaveRestoreTime = 0L;
   }

   public static boolean restoreControlAfterLoad(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         try {
            IsoNPC var1 = NPCManager.getInstance().ensureAvailableForControl(var0);
            return var1 != null && !var1.isDead() ? transferControl(var1) : false;
         } catch (Exception var2) {
            System.out.println("[NPCFW] restoreControlAfterLoad failed: " + var2.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   public static void scheduleControlRestoreAfterLoad(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         if (restoreControlAfterLoad(var0)) {
            System.out.println("[NPCFW] Restored control during load initialization: " + var0);
         } else {
            pendingLoadRestoreNpcId = var0;
            pendingLoadRestoreDelayTicks = 30;
            pendingLoadRestoreRetryTicks = 0;
            System.out.println("[NPCFW] Scheduled control restore after world streaming: " + var0);
         }
      }
   }

   private static void tickPendingControlRestoreAfterLoad() {
      if (pendingLoadRestoreNpcId != null && !pendingLoadRestoreNpcId.isEmpty()) {
         if (pendingLoadRestoreDelayTicks > 0) {
            pendingLoadRestoreDelayTicks--;
         } else if (pendingLoadRestoreRetryTicks > 0) {
            pendingLoadRestoreRetryTicks--;
         } else {
            pendingLoadRestoreRetryTicks = 15;
            String var0 = pendingLoadRestoreNpcId;
            NPCData var1 = NPCManager.getInstance().getNPCData(var0);
            if (var1 != null && !var1.isDead) {
               if (restoreControlAfterLoad(var0)) {
                  pendingLoadRestoreNpcId = "";
                  pendingLoadRestoreDelayTicks = 0;
                  pendingLoadRestoreRetryTicks = 0;
                  System.out.println("[NPCFW] Restored deferred control to NPC " + var0);
               }
            } else {
               System.out.println("[NPCFW] Cancelled control restore; NPC data unavailable: " + var0);
               pendingLoadRestoreNpcId = "";
            }
         }
      }
   }

   public static void enforceControlInvariants() {
      if (!PartyRestCoordinator.isControlSwitchBlocked()) {
         try {
            IsoPlayer var0 = getActiveControlledPlayer();
            if (possessedNpc != null && var0 instanceof IsoNPC && possessedNpc != var0) {
               possessedNpc.setPossessed(false);
               possessedNpc.playerIndex = 0;
               stopControlledInput(possessedNpc);
               possessedNpc = (IsoNPC)var0;
            }

            if (originalPlayer instanceof IsoNPC && originalPlayer != var0 && originalPlayer != possessedNpc) {
               IsoNPC var1 = (IsoNPC)originalPlayer;
               if (var1.isPossessed() || !var1.isNpc()) {
                  var1.setPossessed(false);
                  var1.playerIndex = 0;
                  stopControlledInput(var1);
               }
            }

            if (isAIControlledOriginal(originalPlayer) && originalPlayer != var0) {
               try {
                  originalPlayer.setNpc(true);
               } catch (Exception var5) {
               }

               originalPlayer.playerIndex = 0;
               originalPlayer.setBlockMovement(false);
               NPCManager.clearPlayerSlotReferences(originalPlayer);
            }

            for (IsoNPC var2 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var2 != null && var2 != var0 && var2 != possessedNpc) {
                  if (var2.isPossessed() || !var2.isNpc()) {
                     var2.setPossessed(false);
                     var2.playerIndex = 0;
                     stopControlledInput(var2);
                  }

                  NPCManager.clearPlayerSlotReferences(var2);
               }
            }

            for (IsoNPC var10 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var10 != null
                  && var10 != var0
                  && var10 != possessedNpc
                  && var10.isPhaseSuspended()
                  && !NPCVehicleDriver.isMetaOccupant(var10)
                  && var10.getCurrentSquare() != null) {
                  try {
                     var10.setPhaseSuspended(false);
                     NPCManager.getInstance().ensureWorldReady(var10);
                  } catch (Exception var4) {
                  }
               }
            }

            if (IsoPlayer.players != null) {
               for (int var9 = 1; var9 < IsoPlayer.players.length; var9++) {
                  IsoPlayer var11 = IsoPlayer.players[var9];
                  if (var11 instanceof IsoNPC) {
                     IsoNPC var3 = (IsoNPC)var11;
                     if (var3 != var0 && var3 != possessedNpc) {
                        var3.setPossessed(false);
                        var3.playerIndex = 0;
                        stopControlledInput(var3);
                        IsoPlayer.players[var9] = null;
                     }
                  }
               }
            }
         } catch (Exception var6) {
            System.out.println("[NPCFW] enforceControlInvariants failed: " + var6.getMessage());
         }
      }
   }

   public static void protectActiveControlledPlayer() {
      try {
         IsoPlayer var0 = getActiveControlledPlayer();
         if (var0 == null) {
            return;
         }

         if (var0.isDead()) {
            if (IsoPlayer.getInstance() != var0) {
               IsoPlayer.setInstance(var0);
            }

            return;
         }

         int var1 = sanitizePlayerIndex(var0.playerIndex);
         if (var1 != 0 && (IsoPlayer.players == null || IsoPlayer.players.length == 0 || IsoPlayer.players[0] == var0 || IsoPlayer.getInstance() == var0)) {
            var1 = 0;
         }

         if (var0 instanceof IsoNPC) {
            ((IsoNPC)var0).setPossessed(true);
         } else {
            try {
               var0.setNpc(false);
            } catch (Exception var3) {
            }
         }

         NPCManager.clearPlayerSlotReferences(var0);
         var0.playerIndex = var1;
         if (IsoPlayer.players != null && IsoPlayer.players.length > var1) {
            IsoPlayer.players[var1] = var0;
         }

         if (IsoPlayer.getInstance() != var0) {
            IsoPlayer.setInstance(var0);
         }

         NPCVehicleDriver.repairOccupantVehicle(var0);
         protectControlledRenderState(var0);
         NPCManager.clampNumPlayers();
      } catch (Exception var4) {
         System.out.println("[NPCFW] protectActiveControlledPlayer failed: " + var4.getMessage());
      }
   }

   private static IsoPlayer getActiveControlledPlayer() {
      try {
         if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
            IsoPlayer var0 = IsoPlayer.players[0];
            if (var0 != null && (!(var0 instanceof IsoNPC) || ((IsoNPC)var0).isPossessed())) {
               return var0;
            }
         }
      } catch (Exception var2) {
      }

      try {
         IsoPlayer var3 = IsoPlayer.getInstance();
         if (var3 != null && (!(var3 instanceof IsoNPC) || ((IsoNPC)var3).isPossessed())) {
            return var3;
         }
      } catch (Exception var1) {
      }

      return possessedNpc;
   }

   private static void protectControlledRenderState(IsoPlayer var0) {
      if (var0 != null) {
         try {
            var0.setDoRender(true);
         } catch (Exception var7) {
         }

         try {
            var0.setSceneCulled(false);
         } catch (Exception var6) {
         }

         try {
            var0.setInvisible(false);
         } catch (Exception var5) {
         }

         if (VehicleAccess.getCurrentVehicle(var0) != null) {
            VehicleAccess.reconcilePassengerPosition(var0);
            forcePlayerVisibleAlpha(var0);
            forceCameraToControlledPlayer(var0);
         } else {
            try {
               var0.setBlockMovement(false);
            } catch (Exception var4) {
            }

            try {
               var0.setIgnoreMovement(false);
            } catch (Exception var3) {
            }

            forcePlayerVisibleAlpha(var0);
            forceCameraToControlledPlayer(var0);
            boolean var1 = false;

            try {
               IsoGridSquare var2 = var0.getCurrentSquare();
               var1 = var2 == null
                  || IsoWorld.instance == null
                  || IsoWorld.instance.currentCell == null
                  || !IsoWorld.instance.currentCell.getObjectList().contains(var0)
                  || !var2.getMovingObjects().contains(var0);
            } catch (Exception var9) {
               var1 = true;
            }

            if (var1) {
               ensurePlayerInWorld(var0);
            }

            try {
               if (!var0.hasActiveModel() || !var0.isAddedToModelManager()) {
                  forceModelManagerReady(var0);
               }
            } catch (Exception var8) {
            }
         }
      }
   }

   public static boolean possess(IsoPlayer var0) {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         System.out.println("[NPCFW] Control switch blocked during sleep.");
         return false;
      } else if (var0 == null) {
         return false;
      } else {
         IsoPlayer var1 = getActiveControlledPlayer();
         if (possessedNpc != null || var1 instanceof IsoNPC) {
            return transferControl(var0);
         } else if (!(var0 instanceof IsoNPC)) {
            return false;
         } else {
            IsoNPC var2 = (IsoNPC)var0;
            VehicleEntryDebug.log(
               "ControlSwitch", "possess requested current=" + VehicleEntryDebug.character(var1) + " target=" + VehicleEntryDebug.character(var2)
            );

            try {
               var2 = prepareNPCForControl(var2);
               if (var2 == null) {
                  return false;
               } else {
                  originalPlayer = getActiveControlledPlayer();
                  if (originalPlayer == null) {
                     return false;
                  } else {
                     int var3 = originalPlayer.playerIndex;
                     if (var3 < 0 || var3 >= IsoPlayer.players.length) {
                        var3 = 0;
                     }

                     if (originalPlayer instanceof IsoNPC) {
                        try {
                           ((IsoNPC)originalPlayer).setPossessed(false);
                        } catch (Exception var7) {
                        }
                     }

                     try {
                        originalPlayer.setNpc(true);
                     } catch (Exception var6) {
                        System.out.println("[NPCFW] setNpc(true) FAILED: " + var6.getMessage());
                     }

                     originalPlayer.playerIndex = 0;
                     originalPlayer.setBlockMovement(false);
                     ensurePlayerInWorld(originalPlayer);

                     try {
                        originalPlayer.setIsAiming(false);
                        originalPlayer.setInitiateAttack(false);
                        originalPlayer.setDoShove(false);
                        originalPlayer.isCharging = false;
                        originalPlayer.playerMoveDir.x = 0.0F;
                        originalPlayer.playerMoveDir.y = 0.0F;
                        AIBrainPlayerControlVars var4 = NPCMovementUtil.getVars(originalPlayer);
                        if (var4 != null) {
                           var4.justMoved = false;
                           var4.running = false;
                           var4.aiming = false;
                           var4.melee = false;
                           var4.initiateAttack = false;
                           var4.strafeX = 0.0F;
                           var4.strafeY = 0.0F;
                        }
                     } catch (Exception var5) {
                     }

                     originalPlayerAI = new PlayerAIController(originalPlayer);
                     retargetFollowers(originalPlayer, var2, var2);
                     syncPartyFollowersToLeader(var2, var2);
                     NPCManager.clearPlayerSlotReferences(originalPlayer);
                     NPCManager.clearPlayerSlotReferences(var2);
                     possessedNpc = var2;
                     activateControlledNPC(var2, var3);
                     NPCManager.clampNumPlayers();
                     VehicleEntryDebug.log(
                        "ControlSwitch",
                        "possess complete controlled=" + VehicleEntryDebug.character(var2) + " original=" + VehicleEntryDebug.character(originalPlayer)
                     );
                     return true;
                  }
               }
            } catch (Exception var8) {
               System.out.println("[NPCFW] Possess failed: " + var8.getMessage());
               revert();
               return false;
            }
         }
      }
   }

   public static void revert() {
      if (!isLiving(originalPlayer)) {
         promotePossessedToPermanentPlayer("revert requested after original player death", originalPlayer);
      } else {
         try {
            stopControlledInput(originalPlayer);
            PartyCommandCoordinator.cancel(originalPlayer, true, false);
            int var0 = possessedNpc != null ? possessedNpc.playerIndex : 0;
            if (var0 < 0 || var0 >= IsoPlayer.players.length) {
               var0 = 0;
            }

            try {
               originalPlayer.setNpc(false);
            } catch (Exception var10) {
            }

            originalPlayer.setBlockMovement(false);
            originalPlayer.playerIndex = var0;
            ensurePlayerInWorld(originalPlayer);

            try {
               NPCMovementUtil.stopMovement(originalPlayer);
               NPCMovementUtil.exitCombatStance(originalPlayer);
               AIBrainPlayerControlVars var1 = NPCMovementUtil.getVars(originalPlayer);
               if (var1 != null) {
                  var1.justMoved = false;
                  var1.running = false;
                  var1.aiming = false;
                  var1.melee = false;
                  var1.initiateAttack = false;
                  var1.strafeX = 0.0F;
                  var1.strafeY = 0.0F;
               }

               originalPlayer.playerMoveDir.x = 0.0F;
               originalPlayer.playerMoveDir.y = 0.0F;
               originalPlayer.setJustMoved(false);
               originalPlayer.setIsAiming(false);
               originalPlayer.setDoShove(false);
               originalPlayer.setInitiateAttack(false);
            } catch (Exception var9) {
            }

            if (possessedNpc != null) {
               possessedNpc.setPossessed(false);
               possessedNpc.playerIndex = 0;

               try {
                  NPCMovementUtil.stopMovement(possessedNpc);
                  NPCMovementUtil.exitCombatStance(possessedNpc);
                  possessedNpc.playerMoveDir.x = 0.0F;
                  possessedNpc.playerMoveDir.y = 0.0F;
                  possessedNpc.setJustMoved(false);
                  AIBrainPlayerControlVars var13 = NPCMovementUtil.getVars(possessedNpc);
                  if (var13 != null) {
                     var13.justMoved = false;
                     var13.running = false;
                     var13.aiming = false;
                     var13.melee = false;
                     var13.initiateAttack = false;
                     var13.strafeX = 0.0F;
                     var13.strafeY = 0.0F;
                  }
               } catch (Exception var8) {
               }

               assignReleasedBodyOrder(possessedNpc, originalPlayer);
            }

            retargetFollowers(possessedNpc, originalPlayer, null);
            syncPartyFollowersToLeader(originalPlayer, null);
            NPCManager.clearPlayerSlotReferences(possessedNpc);
            NPCManager.clearPlayerSlotReferences(originalPlayer);
            IsoPlayer.players[var0] = originalPlayer;
            IsoPlayer.setInstance(originalPlayer);
            startSwitchRepair(originalPlayer);
            refreshControlledPlayer(originalPlayer);
            NPCManager.clampNumPlayers();
         } catch (Exception var11) {
            System.out.println("[NPCFW] Revert failed: " + var11.getMessage());
         } finally {
            possessedNpc = null;
            originalPlayer = null;
            originalPlayerAI = null;
         }
      }
   }

   public static void tickOriginalPlayerAI() {
      tickSwitchRepair();
      tickPendingControlRestoreAfterLoad();
      if (originalPlayer != null && !isLiving(originalPlayer)) {
         handleOriginalPlayerDeath();
      } else {
         if (originalPlayerAI != null) {
            ensurePlayerInWorld(originalPlayer);
            originalPlayerAI.tick();
            RangedCrosshairDebugRenderer.draw(originalPlayer, originalPlayerAI.getBlackboard());
         }
      }
   }

   public static IsoPlayer getOriginalPlayer() {
      return originalPlayer;
   }

   public static PlayerAIController getOriginalPlayerAI() {
      return originalPlayerAI;
   }

   public static boolean transferControl(IsoPlayer var0) {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         System.out.println("[NPCFW] Control switch blocked during sleep.");
         return false;
      } else if (var0 == null) {
         return false;
      } else if (!(var0 instanceof IsoNPC)) {
         return false;
      } else {
         IsoNPC var1 = (IsoNPC)var0;
         VehicleEntryDebug.log(
            "ControlSwitch",
            "transfer requested current=" + VehicleEntryDebug.character(getActiveControlledPlayer()) + " target=" + VehicleEntryDebug.character(var1)
         );

         try {
            var1 = prepareNPCForControl(var1);
            if (var1 == null) {
               return false;
            } else {
               IsoPlayer var2 = getActiveControlledPlayer();
               int var3 = var2 != null ? var2.playerIndex : 0;
               var3 = sanitizePlayerIndex(var3);
               if (var2 == var1) {
                  possessedNpc = var1;
                  var1.setPossessed(true);
                  if (IsoPlayer.getInstance() != var1) {
                     repairControlledPlayer(var1, var3);
                  } else {
                     startSwitchRepair(var1);
                  }

                  boolean var12 = getActiveControlledPlayer() == var1 && IsoPlayer.getInstance() == var1;
                  VehicleEntryDebug.log("ControlSwitch", "transfer alreadyActive result=" + var12 + " controlled=" + VehicleEntryDebug.character(var1));
                  return var12;
               } else {
                  IsoNPC var4 = var2 instanceof IsoNPC ? (IsoNPC)var2 : null;
                  IsoNPC var5 = possessedNpc;
                  if (var4 != null && !isLiving(originalPlayer)) {
                     transferLocalSaveIdentity(var1, var4);
                  }

                  releaseControlledNPC(var4, var1);
                  if (var5 != var4) {
                     releaseControlledNPC(var5, var1);
                  }

                  if (var2 != null && !(var2 instanceof IsoNPC)) {
                     originalPlayer = var2;

                     try {
                        originalPlayer.setNpc(true);
                     } catch (Exception var8) {
                     }

                     originalPlayer.playerIndex = 0;
                     originalPlayer.setBlockMovement(false);
                     ensurePlayerInWorld(originalPlayer);
                     stopControlledInput(originalPlayer);
                     if (originalPlayerAI == null) {
                        originalPlayerAI = new PlayerAIController(originalPlayer);
                     }
                  }

                  Object var6 = var2 != null ? var2 : var5;
                  retargetFollowers((IsoMovingObject)var6, var1, var1);
                  syncPartyFollowersToLeader(var1, var1);
                  NPCManager.clearPlayerSlotReferences(var2);
                  NPCManager.clearPlayerSlotReferences(var1);
                  possessedNpc = var1;
                  activateControlledNPC(var1, var3);
                  NPCManager.clampNumPlayers();
                  if (getActiveControlledPlayer() != var1 || IsoPlayer.getInstance() != var1) {
                     repairControlledPlayer(var1, var3);
                  }

                  boolean var7 = getActiveControlledPlayer() == var1 && IsoPlayer.getInstance() == var1;
                  VehicleEntryDebug.log(
                     "ControlSwitch",
                     "transfer complete result="
                        + var7
                        + " previous="
                        + VehicleEntryDebug.character(var2)
                        + " controlled="
                        + VehicleEntryDebug.character(var1)
                        + " original="
                        + VehicleEntryDebug.character(originalPlayer)
                  );
                  return var7;
               }
            }
         } catch (Exception var9) {
            System.out.println("[NPCFW] transferControl failed: " + var9.getMessage());
            return false;
         }
      }
   }

   private static void releaseControlledNPC(IsoNPC var0, IsoMovingObject var1) {
      if (var0 != null && var0 != var1) {
         VehicleEntryDebug.log(
            "ControlSwitch", "release body released=" + VehicleEntryDebug.character(var0) + " newLeader=" + VehicleEntryDebug.character(var1)
         );

         try {
            var0.setPossessed(false);
            var0.playerIndex = 0;
            var0.setPhaseSuspended(false);
            stopControlledInput(var0);
            NPCManager.clearPlayerSlotReferences(var0);
         } catch (Exception var3) {
         }

         assignReleasedBodyOrder(var0, var1);
         NPCManager.getInstance().reattachRuntimeNPC(var0, "control released");
      }
   }

   private static void stopControlledInput(IsoPlayer var0) {
      if (var0 != null) {
         try {
            Blackboard var1 = CombatTactics.blackboard(var0);
            if (var1 != null) {
               CombatTactics.clear(var0, var1);
            } else {
               NPCVirtualAim.clear(var0);
            }

            NPCMovementUtil.stopMovement(var0);
            NPCMovementUtil.exitCombatStance(var0);
            var0.playerMoveDir.x = 0.0F;
            var0.playerMoveDir.y = 0.0F;
            var0.setJustMoved(false);
            var0.setIsAiming(false);
            var0.setDoShove(false);
            var0.setInitiateAttack(false);
            var0.isCharging = false;
            AIBrainPlayerControlVars var2 = NPCMovementUtil.getVars(var0);
            if (var2 != null) {
               var2.justMoved = false;
               var2.running = false;
               var2.aiming = false;
               var2.melee = false;
               var2.initiateAttack = false;
               var2.strafeX = 0.0F;
               var2.strafeY = 0.0F;
            }
         } catch (Exception var3) {
         }
      }
   }

   private static boolean isLiving(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0.isDead()) {
               return false;
            }
         } catch (Exception var3) {
         }

         try {
            if (!var0.isAlive()) {
               return false;
            }
         } catch (Exception var2) {
         }

         return true;
      }
   }

   private static String getPendingSaveRestoreNpcId() {
      if (pendingSaveRestoreNpcId != null && !pendingSaveRestoreNpcId.isEmpty()) {
         long var0 = System.currentTimeMillis();
         if (pendingSaveRestoreTime > 0L && var0 - pendingSaveRestoreTime <= 60000L) {
            return pendingSaveRestoreNpcId;
         } else {
            pendingSaveRestoreNpcId = "";
            pendingSaveRestoreTime = 0L;
            return pendingLoadRestoreNpcId != null ? pendingLoadRestoreNpcId : "";
         }
      } else {
         return pendingLoadRestoreNpcId != null ? pendingLoadRestoreNpcId : "";
      }
   }

   private static void handleOriginalPlayerDeath() {
      IsoPlayer var0 = originalPlayer;
      if (originalPlayerAI != null) {
         CombatTactics.clear(var0, originalPlayerAI.getBlackboard());
      }

      originalPlayer = null;
      originalPlayerAI = null;

      try {
         stopControlledInput(var0);
         releaseDeadPlayerControlReference(var0);
      } catch (Exception var2) {
      }

      if (possessedNpc != null) {
         retargetFollowers(var0, possessedNpc, possessedNpc);
         syncPartyFollowersToLeader(possessedNpc, possessedNpc);
         promotePossessedToPermanentPlayer("original player died", var0);
      }
   }

   private static void promotePossessedToPermanentPlayer(String var0) {
      promotePossessedToPermanentPlayer(var0, originalPlayer);
   }

   private static void promotePossessedToPermanentPlayer(String var0, IsoPlayer var1) {
      IsoNPC var2 = possessedNpc;
      if (var2 == null) {
         originalPlayer = null;
         originalPlayerAI = null;
         NPCManager.clampNumPlayers();
      } else {
         try {
            transferLocalSaveIdentity(var2, var1);
            NPCManager.getInstance().detachFromPersistence(var2, var0);
            var2.setPossessed(true);
            byte var3 = 0;
            NPCManager.clearPlayerSlotReferences(var2);
            if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
               IsoPlayer.players[var3] = var2;
            }

            var2.playerIndex = var3;
            IsoPlayer.setInstance(var2);
            refreshControlledPlayer(var2);
            syncPartyFollowersToLeader(var2, var2);
         } catch (Exception var7) {
            System.out.println("[NPCFW] promotePossessedToPermanentPlayer failed: " + var7.getMessage());
         } finally {
            possessedNpc = null;
            originalPlayer = null;
            originalPlayerAI = null;
            startSwitchRepair(var2);
            NPCManager.clampNumPlayers();
         }
      }
   }

   private static void transferLocalSaveIdentity(IsoPlayer var0, IsoPlayer var1) {
      if (var0 != null) {
         try {
            if (var1 != null && var1.sqlId > 0) {
               var0.sqlId = var1.sqlId;
            } else {
               var0.sqlId = 1;
            }
         } catch (Exception var4) {
         }

         try {
            if (var1 != null && var1.saveFileName != null) {
               var0.saveFileName = var1.saveFileName;
            }
         } catch (Exception var3) {
         }
      }
   }

   private static void releaseDeadPlayerControlReference(IsoPlayer var0) {
      if (var0 != null) {
         NPCManager.clearPlayerSlotReferences(var0);

         try {
            var0.setBlockMovement(false);
         } catch (Exception var6) {
         }

         try {
            var0.setIgnoreMovement(false);
         } catch (Exception var5) {
         }

         try {
            var0.setDoRender(true);
         } catch (Exception var4) {
         }

         try {
            var0.setSceneCulled(false);
         } catch (Exception var3) {
         }

         try {
            var0.setInvisible(false);
         } catch (Exception var2) {
         }
      }
   }

   private static IsoNPC prepareNPCForControl(IsoNPC var0) {
      if (var0 != null && var0.getModData().rawget("OmniCombatTest") != null) {
         return null;
      } else if (var0 == null) {
         return null;
      } else {
         try {
            String var1 = var0.getNPCId();
            if (var1 != null && !var1.isEmpty()) {
               IsoNPC var2 = NPCManager.getInstance().ensureAvailableForControl(var1);
               if (var2 != null) {
                  var0 = var2;
               }
            }

            if (NPCVehicleDriver.isMetaOccupant(var0)) {
               NPCVehicleDriver.materializeMetaOccupant(var0);
            }

            return !NPCManager.getInstance().ensureWorldReady(var0) && !NPCManager.isActivePartyMember(var0) ? null : var0;
         } catch (Exception var3) {
            System.out.println("[NPCFW] prepareNPCForControl failed: " + var3.getMessage());
            return null;
         }
      }
   }

   private static void activateControlledNPC(IsoNPC var0, int var1) {
      prepareControlledTarget(var0);
      var0.setPossessed(true);
      var0.playerIndex = var1;
      var0.setBlockMovement(false);
      var0.setIgnoreMovement(false);
      var0.setDoRender(true);
      NPCManager.getInstance().ensureWorldReady(var0);
      IsoPlayer.players[var1] = var0;
      IsoPlayer.setInstance(var0);
      NPCManager.clampNumPlayers();
      startSwitchRepair(var0);
      refreshControlledPlayer(var0);
   }

   static void refreshControlledPlayer(IsoPlayer var0) {
      if (var0 != null) {
         try {
            repairControlledPlayer(var0, var0.playerIndex);
         } catch (Exception var2) {
            System.out.println("[NPCFW] refreshControlledPlayer failed: " + var2.getMessage());
         }
      }
   }

   private static void startSwitchRepair(IsoPlayer var0) {
      switchRepairPlayer = var0;
      switchRepairTicks = var0 == null || var0.getCurrentSquare() != null && !NPCVehicleDriver.isMetaOccupant(var0) ? 45 : 600;
      switchRepairIndex = sanitizePlayerIndex(var0 != null ? var0.playerIndex : 0);
   }

   private static void tickSwitchRepair() {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         switchRepairPlayer = null;
         switchRepairTicks = 0;
         switchRepairIndex = 0;
      } else if (switchRepairPlayer != null && switchRepairTicks > 0) {
         try {
            repairControlledPlayer(switchRepairPlayer, switchRepairIndex);
         } finally {
            switchRepairTicks--;
            if (switchRepairTicks <= 0) {
               switchRepairPlayer = null;
               switchRepairIndex = 0;
            }
         }
      }
   }

   private static int sanitizePlayerIndex(int var0) {
      if (IsoPlayer.players != null && IsoPlayer.players.length != 0) {
         return var0 >= 0 && var0 < IsoPlayer.players.length ? var0 : 0;
      } else {
         return 0;
      }
   }

   private static void repairControlledPlayer(IsoPlayer var0, int var1) {
      if (var0 != null) {
         int var2 = sanitizePlayerIndex(var1);
         if (var0 instanceof IsoNPC) {
            ((IsoNPC)var0).setPossessed(true);
         } else {
            try {
               var0.setNpc(false);
            } catch (Exception var4) {
            }
         }

         NPCManager.clearPlayerSlotReferences(var0);
         var0.playerIndex = var2;
         if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
            IsoPlayer.players[var2] = var0;
         }

         IsoPlayer.setInstance(var0);
         NPCManager.clampNumPlayers();
         if (NPCVehicleDriver.isMetaOccupant(var0)) {
            NPCVehicleDriver.materializeMetaOccupant(var0);
         }

         NPCVehicleDriver.repairOccupantVehicle(var0);
         boolean var3 = ensurePlayerInWorld(var0);
         if (var3 && var0 instanceof IsoNPC) {
            NPCManager.getInstance().beginVehicleSeatRestoreForControl((IsoNPC)var0);
         }

         var0.setDoRender(true);
         var0.setSceneCulled(false);
         var0.setInvisible(false);
         var0.setBlockMovement(false);
         var0.setIgnoreMovement(false);
         forcePlayerVisibleAlpha(var0);
         forceCameraToControlledPlayer(var0);
         if (var3 && !VehicleAccess.hasTimedActions(var0) && !VehicleAccess.isVehicleTransitionActive(var0)) {
            forceModelManagerReady(var0);
         }
      }
   }

   private static boolean transferControlAfterPrimaryDeath(IsoPlayer var0, IsoNPC var1) {
      if (var0 != null && var1 != null && NPCManager.isActivePartyMember(var1) && !NPCFactionRelations.isHostile(var0, var1)) {
         try {
            var1 = prepareNPCForControl(var1);
            if (!isLiving(var1)) {
               return false;
            } else {
               int var2 = sanitizePlayerIndex(var0.playerIndex);
               stopControlledInput(var0);
               releaseDeadPlayerControlReference(var0);
               prepareControlledTarget(var1);
               transferLocalSaveIdentity(var1, var0);
               NPCManager.getInstance().detachFromPersistence(var1, "primary player death failover");
               retargetFollowers(var0, var1, var1);
               syncPartyFollowersToLeader(var1, var1);
               NPCManager.clearPlayerSlotReferences(var1);
               activateControlledNPC(var1, var2);
               possessedNpc = null;
               originalPlayer = null;
               originalPlayerAI = null;
               pendingSaveRestoreNpcId = "";
               pendingSaveRestoreTime = 0L;
               startSwitchRepair(var1);
               NPCManager.clampNumPlayers();
               System.out.println("[NPCFW] Permanent death failover: control -> " + var1.getUsername());
               return true;
            }
         } catch (Exception var3) {
            System.out.println("[NPCFW] transferControlAfterPrimaryDeath failed: " + var3.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   private static void forcePlayerVisibleAlpha(IsoPlayer var0) {
      try {
         for (int var1 = 0; var1 < 4; var1++) {
            var0.setAlphaAndTarget(var1, 1.0F);
            ObjectRenderInfo var2 = var0.getRenderInfo(var1);
            if (var2 != null) {
               var2.targetAlpha = 1.0F;
               var2.renderAlpha = 1.0F;
            }
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] forcePlayerVisibleAlpha failed: " + var3.getMessage());
      }
   }

   private static void forceCameraToControlledPlayer(IsoPlayer var0) {
      try {
         if (IsoPlayer.getInstance() != var0) {
            return;
         }

         int var1 = sanitizePlayerIndex(var0.playerIndex);
         IsoCamera.setCameraCharacter(var0);
         PlayerCamera var2 = IsoCamera.cameras != null && var1 >= 0 && var1 < IsoCamera.cameras.length ? IsoCamera.cameras[var1] : null;
         if (var2 != null) {
            var2.center();
         }

         if (IsoPlayer.players != null && var1 < IsoPlayer.players.length && IsoPlayer.players[var1] == var0) {
            IsoCamera.frameState.set(var1);
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] forceCameraToControlledPlayer failed: " + var3.getMessage());
      }
   }

   private static void prepareControlledTarget(IsoNPC var0) {
      if (var0 != null) {
         PartyCommandCoordinator.cancel(var0, true, false);
         NPCVehicleDriver.stopDriving(var0);
         VehicleAccess.stopDriverControls(var0, false);
         stopControlledInput(var0);

         try {
            PathfindingDebug.cancelProbe(var0, "NPCPossession.prepareControlledTarget");
            PathFindBehavior2 var1 = var0.getPathFindBehavior2();
            if (var1 != null) {
               var1.cancel();
               var1.reset();
            }

            var0.setPath2(null);
         } catch (Exception var4) {
         }

         try {
            if (var0.getCurrentState() == PathFindState.instance()) {
               var0.changeState(IdleState.instance());
            }
         } catch (Exception var3) {
         }

         try {
            var0.setPhaseSuspended(false);
            var0.setBlockMovement(false);
            var0.setIgnoreMovement(false);
            var0.setDoRender(true);
            var0.setSceneCulled(false);
            var0.setInvisible(false);
            var0.playerMoveDir.x = 0.0F;
            var0.playerMoveDir.y = 0.0F;
            var0.setJustMoved(false);
            var0.setIsAiming(false);
            var0.setDoShove(false);
            var0.setInitiateAttack(false);
            var0.isCharging = false;
         } catch (Exception var2) {
         }
      }
   }

   private static void forceModelManagerReady(IsoPlayer var0) {
      try {
         if (ModelManager.instance != null) {
            boolean var1 = !var0.hasActiveModel();
            boolean var2 = !var0.isAddedToModelManager();
            if (var1 || var2) {
               var0.setAddedToModelManager(ModelManager.instance, false);
               ModelManager.instance.Add(var0);
            }
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] forceModelManagerReady add failed: " + var4.getMessage());
      }

      try {
         if (!VehicleAccess.hasTimedActions(var0) && !VehicleAccess.isVehicleTransitionActive(var0)) {
            if (var0.hasActiveModel()) {
               var0.resetModel();
            }

            var0.resetModelNextFrame();
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] forceModelManagerReady reset failed: " + var3.getMessage());
      }
   }

   private static boolean ensurePlayerInWorld(IsoPlayer var0) {
      if (var0 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         try {
            if (VehicleAccess.getCurrentVehicle(var0) != null) {
               VehicleAccess.reconcilePassengerPosition(var0);
               var0.setDoRender(true);
               var0.setSceneCulled(false);
               var0.setInvisible(false);
               var0.setCollidable(false);
               return true;
            } else {
               IsoGridSquare var1 = var0.getCurrentSquare();
               if (var1 == null) {
                  var1 = IsoWorld.instance.currentCell.getGridSquare((int)var0.getX(), (int)var0.getY(), (int)var0.getZ());
               }

               if (var1 == null) {
                  return false;
               } else {
                  var0.setCurrent(var1);
                  var0.setDoRender(true);
                  var0.setSceneCulled(false);
                  var0.setInvisible(false);
                  var0.setBlockMovement(false);
                  var0.setIgnoreMovement(false);
                  if (!IsoWorld.instance.currentCell.getObjectList().contains(var0)) {
                     var0.addToWorld();
                     IsoWorld.instance.currentCell.getObjectList().add(var0);
                  }

                  if (!var1.getMovingObjects().contains(var0)) {
                     var1.getMovingObjects().add(var0);
                  }

                  if (!VehicleAccess.hasTimedActions(var0) && !VehicleAccess.isVehicleTransitionActive(var0)) {
                     var0.resetModelNextFrame();
                  }

                  return true;
               }
            }
         } catch (Exception var2) {
            System.out.println("[NPCFW] ensurePlayerInWorld failed: " + var2.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   private static void retargetFollowers(IsoMovingObject var0, IsoMovingObject var1, IsoNPC var2) {
      if (var0 != null && var1 != null) {
         try {
            for (IsoNPC var4 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var4 != null && var4 != var2 && !var4.isDead() && !NPCVehicleDriver.isDriving(var4)) {
                  Blackboard var5 = var4.getBlackboard();
                  if (var5 != null
                     && !PartyCommandCoordinator.isActive(var4)
                     && var5.getOrder() == Blackboard.OrderType.FOLLOW
                     && var5.getFollowTarget() == var0
                     && var4 != var1
                     && PartyLinkManager.isLinkedToLeader(var4, var1)) {
                     var4.setOrderFollow(var1, PartyLinkManager.canFollowWithTimedAction(var4));
                  }
               }
            }
         } catch (Exception var6) {
            System.out.println("[NPCFW] retargetFollowers error: " + var6.getMessage());
         }
      }
   }

   private static void assignReleasedBodyOrder(IsoNPC var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null && var0 != var1) {
         if (isLiving(var0)) {
            try {
               boolean var2 = PartyLinkManager.isLinkedToLeader(var0, var1);
               VehicleEntryDebug.log(
                  "ControlSwitch",
                  "assign released body follow=" + var2 + " released=" + VehicleEntryDebug.character(var0) + " newLeader=" + VehicleEntryDebug.character(var1)
               );
               if (preserveReleasedVehicleTransition(var0, var1, var2)) {
                  VehicleEntryDebug.log("ControlSwitch", "preserved released vehicle transition released=" + VehicleEntryDebug.character(var0));
                  return;
               }

               if (var2) {
                  var0.setOrderFollow(var1, PartyLinkManager.canFollowWithTimedAction(var0));
                  if (var0.isSitOnGround() || var0.isSittingOnFurniture()) {
                     var0.setVariable("forceGetUp", true);
                  }
               } else if (!var0.isSitOnGround() && !var0.isSittingOnFurniture()) {
                  PartyLinkManager.detachUnlinkedFollow(var0);
               } else {
                  Blackboard var3 = var0.getBlackboard();
                  if (var3 != null && var3.getOrder() == Blackboard.OrderType.FOLLOW) {
                     var3.setOrder(Blackboard.OrderType.STAY);
                     var3.setFollowTarget(null);
                  }
               }
            } catch (Exception var4) {
               System.out.println("[NPCFW] assignReleasedBodyOrder error: " + var4.getMessage());
            }
         }
      }
   }

   private static boolean preserveReleasedVehicleTransition(IsoNPC var0, IsoMovingObject var1, boolean var2) {
      if (NPCVehicleDriver.isDriving(var0)) {
         return true;
      } else {
         boolean var3 = var0.isVehicleEntryActionActive()
            || VehicleAccess.isVehicleTransitionActive(var0)
            || VehicleAccess.getCurrentVehicle(var0) != null && VehicleAccess.hasTimedActions(var0);
         if (!var3) {
            return false;
         } else {
            Blackboard var4 = var0.getBlackboard();
            if (var4 == null) {
               return false;
            } else {
               Blackboard.OrderType var5 = var2 ? Blackboard.OrderType.FOLLOW : Blackboard.OrderType.STAY;
               var4.set("vehicle.returnOrder", var5);
               var4.setFollowTarget(var2 ? var1 : null);
               if (var4.getOrder() != Blackboard.OrderType.ENTER_VEHICLE && var4.getOrder() != Blackboard.OrderType.EXIT_VEHICLE) {
                  var4.setOrder(var5);
               }

               return true;
            }
         }
      }
   }

   public static void syncPartyFollowersToActiveLeader() {
      IsoPlayer var0 = getCursorControlledPlayer();
      if (var0 == null) {
         try {
            var0 = IsoPlayer.getInstance();
         } catch (Exception var2) {
         }
      }

      IsoNPC var1 = var0 instanceof IsoNPC ? (IsoNPC)var0 : null;
      syncPartyFollowersToLeader(var0, var1);
   }

   private static void syncPartyFollowersToLeader(IsoMovingObject var0, IsoNPC var1) {
      if (var0 != null) {
         try {
            VehicleEntryDebug.log("ControlSwitch", "sync followers leader=" + VehicleEntryDebug.character(var0) + " skip=" + VehicleEntryDebug.character(var1));
            int var2 = PartyLinkManager.syncNPCFollowersToLeader(var0, var1);
            VehicleEntryDebug.log("ControlSwitch", "sync followers changed=" + var2 + " leader=" + VehicleEntryDebug.character(var0));
            if (originalPlayerAI != null && originalPlayer != null && originalPlayer != var0 && isLiving(originalPlayer)) {
               if (NPCVehicleDriver.isDriving(originalPlayer)) {
                  return;
               }

               if (PartyCommandCoordinator.isActive(originalPlayer)) {
                  VehicleEntryDebug.log("ControlSwitch", "original sync skipped partyCommand original=" + VehicleEntryDebug.character(originalPlayer));
                  return;
               }

               if (VehicleAccess.isVehicleTransitionActive(originalPlayer)
                  || VehicleAccess.getCurrentVehicle(originalPlayer) != null && VehicleAccess.hasTimedActions(originalPlayer)) {
                  VehicleEntryDebug.log(
                     "ControlSwitch",
                     "original sync preserved transition original="
                        + VehicleEntryDebug.character(originalPlayer)
                        + " "
                        + VehicleEntryDebug.pathState(originalPlayer)
                  );
                  return;
               }

               if (PartyLinkManager.isLinkedToLeader(originalPlayer, var0)) {
                  VehicleEntryDebug.log(
                     "ControlSwitch",
                     "original sync -> FOLLOW original=" + VehicleEntryDebug.character(originalPlayer) + " leader=" + VehicleEntryDebug.character(var0)
                  );
                  if (!PartyLinkManager.canFollowWithTimedAction(originalPlayer)) {
                     VehicleAccess.clearTimedActions(originalPlayer);
                  }

                  if (originalPlayer.isSitOnGround() || originalPlayer.isSittingOnFurniture()) {
                     originalPlayer.setVariable("forceGetUp", true);
                  }

                  originalPlayerAI.setOrderFollow(var0);
               } else if (originalPlayerAI.getBlackboard().getOrder() == Blackboard.OrderType.FOLLOW) {
                  VehicleEntryDebug.log(
                     "ControlSwitch",
                     "original sync -> STAY original=" + VehicleEntryDebug.character(originalPlayer) + " leader=" + VehicleEntryDebug.character(var0)
                  );
                  originalPlayerAI.setOrderStay();
               }
            }
         } catch (Exception var3) {
            System.out.println("[NPCFW] syncPartyFollowersToLeader error: " + var3.getMessage());
         }
      }
   }

   public static int orderFollowersIntoLeaderVehicle(IsoPlayer var0) {
      if (!isLiving(var0)) {
         VehicleEntryDebug.log("PartyEntry", "orderFollowersIntoLeaderVehicle skipped deadLeader leader=" + VehicleEntryDebug.character(var0));
         return 0;
      } else {
         Object var1 = VehicleAccess.getCurrentVehicle(var0);
         if (var1 == null) {
            VehicleEntryDebug.log("PartyEntry", "orderFollowersIntoLeaderVehicle skipped noVehicle leader=" + VehicleEntryDebug.character(var0));
            return 0;
         } else {
            try {
               VehicleEntryDebug.log("PartyEntry", "scan start leader=" + VehicleEntryDebug.character(var0) + " vehicle=" + VehicleEntryDebug.vehicle(var1));
               ArrayList<IsoPlayer> var2 = new ArrayList();

               for (IsoNPC var4 : NPCManager.getInstance().getPhasedInNPCs()) {
                  if (var4 == null) {
                     VehicleEntryDebug.log("PartyEntry", "skip null npc");
                  } else if (var4 == var0) {
                     VehicleEntryDebug.log("PartyEntry", "skip leader npc=" + VehicleEntryDebug.character(var4));
                  } else if (var4.isDead()) {
                     VehicleEntryDebug.log("PartyEntry", "skip dead npc=" + VehicleEntryDebug.character(var4));
                  } else if (VehicleAccess.getCurrentVehicle(var4) == var1) {
                     VehicleEntryDebug.log("PartyEntry", "skip alreadyInLeaderVehicle npc=" + VehicleEntryDebug.character(var4));
                  } else if (!NPCManager.isActivePartyMember(var4)) {
                     VehicleEntryDebug.log("PartyEntry", "skip notActiveParty npc=" + VehicleEntryDebug.character(var4));
                  } else {
                     Blackboard var5 = var4.getBlackboard();
                     if (var5 == null) {
                        VehicleEntryDebug.log("PartyEntry", "skip noBlackboard npc=" + VehicleEntryDebug.character(var4));
                     } else if (var5.getOrder() != Blackboard.OrderType.FOLLOW) {
                        VehicleEntryDebug.log("PartyEntry", "skip notFollow npc=" + VehicleEntryDebug.character(var4) + " order=" + var5.getOrder());
                     } else if (var5.getFollowTarget() != var0) {
                        VehicleEntryDebug.log(
                           "PartyEntry",
                           "skip differentFollowTarget npc="
                              + VehicleEntryDebug.character(var4)
                              + " target="
                              + VehicleEntryDebug.character(var5.getFollowTarget())
                        );
                     } else {
                        VehicleEntryDebug.log("PartyEntry", "candidate npc=" + VehicleEntryDebug.character(var4));
                        var2.add(var4);
                     }
                  }
               }

               if (originalPlayerAI != null
                  && originalPlayer != null
                  && originalPlayer != var0
                  && isLiving(originalPlayer)
                  && VehicleAccess.getCurrentVehicle(originalPlayer) != var1
                  && originalPlayerAI.getOrder() == PlayerAIController.Order.FOLLOW
                  && originalPlayerAI.getFollowTarget() == var0) {
                  VehicleEntryDebug.log("PartyEntry", "candidate originalPlayer=" + VehicleEntryDebug.character(originalPlayer));
                  var2.add(originalPlayer);
               } else {
                  VehicleEntryDebug.log(
                     "PartyEntry",
                     "originalPlayer notCandidate original="
                        + VehicleEntryDebug.character(originalPlayer)
                        + " ai="
                        + (originalPlayerAI != null)
                        + " order="
                        + (originalPlayerAI != null ? originalPlayerAI.getOrder() : null)
                        + " targetIsLeader="
                        + (originalPlayerAI != null && originalPlayerAI.getFollowTarget() == var0)
                        + " inVehicle="
                        + (originalPlayer != null && VehicleAccess.getCurrentVehicle(originalPlayer) == var1)
                  );
               }

               var2.sort(Comparator.comparing(NPCPossession::vehicleEntrySortKey));
               HashSet var12 = new HashSet();
               int var13 = VehicleAccess.getMaxPassengers(var1);

               for (int var14 = 0; var14 < var13; var14++) {
                  if (VehicleAccess.isSeatOccupied(var1, var14)) {
                     var12.add(var14);
                  }
               }

               int var15 = VehicleAccess.getSeat(var1, var0);
               if (var15 >= 0) {
                  var12.add(var15);
               }

               VehicleEntryDebug.log(
                  "PartyEntry", "seat scan maxPassengers=" + var13 + " leaderSeat=" + var15 + " reserved=" + var12 + " followers=" + var2.size()
               );
               int var6 = 0;

               for (IsoPlayer var8 : var2) {
                  VehicleEntryDebug.log("PartyEntry", "assign start follower=" + VehicleEntryDebug.character(var8) + " reservedBefore=" + var12);
                  int var9 = VehicleAccess.findAvailableSeat(var8, var1, var12);
                  if (var9 < 0) {
                     VehicleEntryDebug.log("PartyEntry", "assign failed noSeat follower=" + VehicleEntryDebug.character(var8) + " reserved=" + var12);
                     if (var8 instanceof IsoNPC) {
                        GibberishBridge.emit((IsoNPC)var8, "Party|NPC cannot find an available vehicle seat");
                     }
                  } else {
                     var12.add(var9);
                     if (var8 == originalPlayer && originalPlayerAI != null) {
                        boolean var10 = originalPlayerAI.requestEnterVehicle(var1, var9);
                        VehicleEntryDebug.log(
                           "PartyEntry",
                           "assign originalPlayer follower="
                              + VehicleEntryDebug.character(var8)
                              + " seat="
                              + var9
                              + " requested="
                              + var10
                              + " reservedAfter="
                              + var12
                        );
                        if (var10) {
                           var6++;
                        }
                     } else if (var8 instanceof IsoNPC) {
                        VehicleEntryDebug.log(
                           "PartyEntry", "assign IsoNPC follower=" + VehicleEntryDebug.character(var8) + " seat=" + var9 + " reservedAfter=" + var12
                        );
                        ((IsoNPC)var8).setOrderEnterVehicle(var1, var9);
                        var6++;
                     }
                  }
               }

               VehicleEntryDebug.log("PartyEntry", "scan complete ordered=" + var6 + " followers=" + var2.size() + " reservedFinal=" + var12);
               return var6;
            } catch (Exception var11) {
               VehicleEntryDebug.log("PartyEntry", "orderFollowersIntoLeaderVehicle error=" + VehicleEntryDebug.throwable(var11));
               System.out.println("[NPCFW] orderFollowersIntoLeaderVehicle error: " + var11.getMessage());
               return 0;
            }
         }
      }
   }

   private static String vehicleEntrySortKey(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         String var1 = ((IsoNPC)var0).getNPCId();
         return var1 != null ? "1-" + var1 : "1-" + System.identityHashCode(var0);
      } else {
         return "0-original";
      }
   }

   private static IsoNPC findLivingSuccessor(IsoPlayer var0) {
      IsoNPC var1 = null;
      String var2 = null;

      try {
         for (IsoNPC var4 : NPCManager.getInstance().getPhasedInNPCs()) {
            if (var4 != null
               && var4 != var0
               && isLiving(var4)
               && NPCManager.isActivePartyMember(var4)
               && (var0 == null || !NPCFactionRelations.isHostile(var0, var4))) {
               String var5 = var4.getNPCId();
               if (var2 == null || var5 != null && var5.compareTo(var2) < 0) {
                  var1 = var4;
                  var2 = var5;
               }
            }
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] findLivingSuccessor error: " + var6.getMessage());
      }

      return var1;
   }

   private static boolean transferControlBackToOriginalAfterDeath(IsoPlayer var0) {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         System.out.println("[NPCFW] Death failover blocked during sleep.");
         return false;
      } else {
         IsoPlayer var1 = originalPlayer;
         if (isLiving(var1) && var1 != var0) {
            try {
               revert();
               IsoPlayer var2 = IsoPlayer.getInstance();
               boolean var3 = var2 == var1 && isLiving(var1);
               if (var3) {
                  System.out.println("[NPCFW] Death failover (Java): control -> original/top body " + var1.getUsername());
               }

               return var3;
            } catch (Exception var4) {
               System.out.println("[NPCFW] transferControlBackToOriginalAfterDeath failed: " + var4.getMessage());
               return false;
            }
         } else {
            return false;
         }
      }
   }

   public static boolean hasLivingPartyMember() {
      try {
         IsoPlayer var0 = null;

         try {
            var0 = IsoPlayer.getInstance();
         } catch (Exception var2) {
         }

         return originalPlayer != null && originalPlayer != var0 && isLiving(originalPlayer) ? true : findLivingSuccessor(var0) != null;
      } catch (Throwable var3) {
         return false;
      }
   }

   public static void onLocalPlayerDeathEvent(String var0, Object var1) {
      try {
         if (var1 instanceof IsoPlayer && isControlledCharacter((IsoPlayer)var1)) {
            IsoPlayer var2 = (IsoPlayer)var1;
            if (transferControlBackToOriginalAfterDeath(var2)) {
               return;
            }

            IsoNPC var3 = findLivingSuccessor(var2);
            boolean var4 = possessedNpc == null && originalPlayer == null;
            boolean var5 = var3 != null && (var4 ? transferControlAfterPrimaryDeath(var2, var3) : transferControl(var3));
            if (var5) {
               System.out.println("[NPCFW] Death failover (Java): control -> " + var3.getUsername());
               return;
            }
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] onLocalPlayerDeathEvent error: " + var6.getMessage());
      }

      LuaEventManager.triggerEvent(var0, var1);
   }
}
