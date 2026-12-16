package npcfw.core;

import npcfw.ai.NPCClassification;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatMath;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.RulesOfEngagement;
import npcfw.ai.combat.TargetSelector;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.ai.combat.WeaponRecovery;
import npcfw.ai.combat.WeaponSelector;
import npcfw.ai.combat.nodes.MeleeCombatNode;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.ai.leaves.ExitVehicleLeaf;
import npcfw.ai.leaves.FollowLeaf;
import npcfw.debug.CombatTracker;
import npcfw.debug.VehicleEntryDebug;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavInteract;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import org.joml.Vector3f;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.IsoPlayer;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;

public class PlayerAIController {
   private final IsoPlayer player;
   private final Blackboard bb;
   private final BehaviorNode followNode = new FollowLeaf();
   private final BehaviorNode rangedCombat = new RangedCombatNode();
   private final BehaviorNode meleeCombat = new MeleeCombatNode();
   private PlayerAIController.Order order = PlayerAIController.Order.FOLLOW;
   private IsoMovingObject followTarget = null;
   private float guardX;
   private float guardY;
   private float guardZ;
   private float postX;
   private float postY;
   private float postZ;
   private boolean postAnchorValid = false;
   private boolean wasInCombat = false;
   private boolean leaderRelocatingThisTick = false;
   private int orderPriorityTicks = 0;
   private static final int ORDER_PRIORITY_DURATION = 180;
   private static final int VEHICLE_ENTRY_ACTION_TICKS = 1800;
   private int vehicleEntryActionTicks = 0;
   private int vehicleEntryHeartbeatTicks = 0;
   private Object vehicleEntryTarget = null;
   private int vehicleEntrySeat = -1;
   private int vehicleEntryApproachSeat = -1;
   private static final float LEADER_RELOCATING_SPEED = 2.5F;
   private static final float SELF_DEFENSE_RANGE = 1.6F;
   private static final float EMERGENCY_LEASH = 5.5F;
   private static final float POST_SELF_DEFENSE_RANGE = 2.25F;
   private static final String BB_VEHICLE_RETURN_ORDER = "vehicle.returnOrder";
   private static final String BB_THREAT_HOLD_UNTIL = "playerAi.threatHoldUntil";
   private static final String BB_THREAT_HOLD_TARGET = "playerAi.threatHoldTarget";
   private static final String BB_THREAT_HOLD_REVISION = "playerAi.threatHoldRevision";
   private static final long THREAT_LOOK_HOLD_MS = 1050L;
   private static final long TARGET_SCAN_FAILURE_LOG_INTERVAL_MS = 60000L;
   private String targetScanFailureSignature;
   private long targetScanFailureLastLogMs;
   private int targetScanFailureCount;
   private static final ExitVehicleLeaf EXIT_VEHICLE = new ExitVehicleLeaf();
   private final Vector2 scratchDir = new Vector2();
   private NavPath currentPath = null;
   private int pathDestX = Integer.MIN_VALUE;
   private int pathDestY = Integer.MIN_VALUE;
   private int pathDestZ = Integer.MIN_VALUE;
   private int repathCooldown = 0;
   private int pathFailureCooldown = 0;
   private int pathFailureStreak = 0;
   private float verticalProgressDistance = Float.NaN;
   private int verticalProgressZ = Integer.MIN_VALUE;
   private int verticalProgressFrames = 0;
   private int verticalStallStreak = 0;
   private int stairRecoveryFrames = 0;
   private float stairRecoveryX = 0.0F;
   private float stairRecoveryY = 0.0F;
   private static final int REPATH_INTERVAL = 45;
   private static final int PATH_FAILURE_COOLDOWN = 90;
   private static final int PATH_FAILURE_MAX_COOLDOWN = 480;
   private static final int VERTICAL_STALL_WINDOW = 120;
   private static final float VERTICAL_PROGRESS_EPSILON = 0.15F;
   private static final int MAX_VERTICAL_STALL_REPATHS = 3;
   private static final int STAIR_RECOVERY_FRAMES = 24;
   private static final float WAYPOINT_REACH = 0.45F;
   private static final float STRAIGHT_LINE_FALLBACK = 4.0F;

   public PlayerAIController(IsoPlayer var1) {
      this.player = var1;
      this.bb = new Blackboard();
      this.seedCompanionBlackboard();
   }

   public void setOrderFollow(IsoMovingObject var1) {
      VehicleEntryDebug.log(
         "Order",
         "originalSetOrderFollow player="
            + VehicleEntryDebug.character(this.player)
            + " target="
            + VehicleEntryDebug.character(var1)
            + " cause="
            + VehicleEntryDebug.callSite()
            + " "
            + VehicleEntryDebug.pathState(this.player)
      );
      NPCVehicleDriver.stopDriving(this.player);
      this.resetOrderState();
      this.order = PlayerAIController.Order.FOLLOW;
      this.followTarget = var1;
      this.postAnchorValid = false;
      this.orderPriorityTicks = 180;
      this.seedCompanionBlackboard();
   }

   public void setOrderGuard() {
      NPCVehicleDriver.stopDriving(this.player);
      this.resetOrderState();
      this.order = PlayerAIController.Order.GUARD;
      this.followTarget = null;
      this.guardX = this.player.getX();
      this.guardY = this.player.getY();
      this.guardZ = this.player.getZ();
      this.capturePostAnchor();
      this.orderPriorityTicks = 180;
      this.seedCompanionBlackboard();
   }

   public void setOrderStay() {
      VehicleEntryDebug.log(
         "Order",
         "originalSetOrderStay player="
            + VehicleEntryDebug.character(this.player)
            + " cause="
            + VehicleEntryDebug.callSite()
            + " "
            + VehicleEntryDebug.pathState(this.player)
      );
      NPCVehicleDriver.stopDriving(this.player);
      this.resetOrderState();
      this.order = PlayerAIController.Order.STAY;
      this.followTarget = null;
      this.capturePostAnchor();
      this.orderPriorityTicks = 180;
      this.seedCompanionBlackboard();
   }

   public void clearOrder() {
      NPCVehicleDriver.stopDriving(this.player);
      this.resetOrderState();
      this.order = PlayerAIController.Order.NONE;
      this.followTarget = null;
      this.postAnchorValid = false;
      this.seedCompanionBlackboard();
   }

   public boolean requestEnterVehicle(Object var1, int var2) {
      VehicleEntryDebug.log(
         "OriginalAI",
         "requestEnterVehicle requested player="
            + VehicleEntryDebug.character(this.player)
            + " vehicle="
            + VehicleEntryDebug.vehicle(var1)
            + " seat="
            + var2
            + " cause="
            + VehicleEntryDebug.callSite()
            + " "
            + VehicleEntryDebug.pathState(this.player)
      );
      if (var1 != null && var2 >= 0) {
         NPCVehicleDriver.stopDriving(this.player);
         if (!(this.player instanceof IsoNPC)) {
            VehicleAccess.clearTimedActions(this.player);
            VehicleAccess.cancelPath(this.player);
            this.resetPathState();
            if (!VehicleAccess.reserveFinalSeat(this.player, var1, var2)) {
               VehicleEntryDebug.log(
                  "OriginalAI",
                  "requestEnterVehicle reservation failed player="
                     + VehicleEntryDebug.character(this.player)
                     + " vehicle="
                     + VehicleEntryDebug.vehicle(var1)
                     + " seat="
                     + var2
               );
               return false;
            } else {
               this.vehicleEntryTarget = var1;
               this.vehicleEntrySeat = var2;
               this.vehicleEntryApproachSeat = var2;
               this.vehicleEntryActionTicks = 1800;
               this.vehicleEntryHeartbeatTicks = 0;
               if (!VehicleAccess.requestVehicleEntry(this.player, var1, var2)) {
                  VehicleEntryDebug.log(
                     "OriginalAI",
                     "requestEnterVehicle trigger failed player="
                        + VehicleEntryDebug.character(this.player)
                        + " vehicle="
                        + VehicleEntryDebug.vehicle(var1)
                        + " seat="
                        + var2
                  );
                  this.clearVehicleEntryAction();
                  return false;
               } else {
                  VehicleEntryDebug.log(
                     "OriginalAI",
                     "requestEnterVehicle trigger ok player="
                        + VehicleEntryDebug.character(this.player)
                        + " vehicle="
                        + VehicleEntryDebug.vehicle(var1)
                        + " seat="
                        + var2
                        + " "
                        + VehicleEntryDebug.pathState(this.player)
                  );
                  return true;
               }
            }
         } else {
            IsoNPC var3 = (IsoNPC)this.player;
            var3.setOrderEnterVehicle(var1, var2);
            boolean var4 = var3.isVehicleEntryActionActive() || VehicleAccess.getCurrentVehicle(var3) == var1;
            VehicleEntryDebug.log(
               "OriginalAI",
               "requestEnterVehicle delegatedToIsoNPC player="
                  + VehicleEntryDebug.character(this.player)
                  + " vehicle="
                  + VehicleEntryDebug.vehicle(var1)
                  + " seat="
                  + var2
                  + " requested="
                  + var4
                  + " "
                  + VehicleEntryDebug.pathState(this.player)
            );
            return var4;
         }
      } else {
         VehicleEntryDebug.log(
            "OriginalAI",
            "requestEnterVehicle rejected invalid player="
               + VehicleEntryDebug.character(this.player)
               + " vehicle="
               + VehicleEntryDebug.vehicle(var1)
               + " seat="
               + var2
         );
         return false;
      }
   }

   public PlayerAIController.Order getOrder() {
      return this.order;
   }

   public IsoMovingObject getFollowTarget() {
      return this.followTarget;
   }

   public Blackboard getBlackboard() {
      return this.bb;
   }

   public boolean setVehicleEntryApproachSeat(Object var1, int var2) {
      if (this.vehicleEntryActionTicks > 0 && this.vehicleEntryTarget == var1 && var2 >= -2) {
         if (this.vehicleEntryApproachSeat != var2) {
            this.vehicleEntryApproachSeat = var2;
            this.resetPathState();
         }

         return true;
      } else {
         return false;
      }
   }

   public void tick() {
      if (this.player == null || !this.player.isAlive()) {
         CombatTactics.clear(this.player, this.bb);
      } else if (!PartyRestCoordinator.tickParticipant(this.player)) {
         this.seedCompanionBlackboard();
         if (this.player instanceof IsoNPC) {
            IsoNPC var1 = (IsoNPC)this.player;
            if (var1.isVehicleEntryActionActive()) {
               var1.tickVehicleEntryActionFromPlayerAI();
               return;
            }
         }

         if (!this.tickVehicleEntryAction()) {
            if (this.repathCooldown > 0) {
               this.repathCooldown--;
            }

            if (this.pathFailureCooldown > 0) {
               this.pathFailureCooldown--;
            }

            this.cleanupCombatLatches();
            if (this.order == PlayerAIController.Order.FOLLOW) {
               BehaviorNode.State var16 = this.mirrorFollowTargetVehicle();
               if (var16 != null) {
                  this.leaveCombatIfNeeded();
                  this.cleanupCombatLatches();
                  return;
               }
            }

            boolean var17 = false;
            boolean var2 = false;
            boolean var3 = false;
            Object var4 = null;

            try {
               TargetSelector.update(this.player, this.bb);
               CombatTactics.update(this.player, this.bb);
               var4 = this.bb.get("bestTarget");
               var2 = this.bb.getInt("enemyCount", 0) > 0 || var4 instanceof IsoMovingObject;
               IsoMovingObject var5 = this.effectiveLeader();
               this.leaderRelocatingThisTick = var5 != null && this.isLeaderRelocating(var5);
               if (!this.postAnchorValid && var5 == null) {
                  this.capturePostAnchor();
               }

               var17 = var4 instanceof IsoMovingObject && this.shouldEngage((IsoMovingObject)var4);
               var3 = !(var4 instanceof IsoMovingObject)
                  && (
                     ThreatAwareness.hasActiveMemory(this.bb)
                        || CombatTactics.hasSearch(this.bb)
                        || CombatTactics.hasAlert(this.bb)
                        || CombatTactics.hasResponse(this.bb)
                        || RangedPositioning.hasAction(this.bb)
                  );
               if (CQBMode.appliesTo(this.player, this.bb) && this.leaderRelocatingThisTick) {
                  var3 = false;
               } else if (var3
                  && !CombatTactics.hasSearch(this.bb)
                  && !CombatTactics.hasAlert(this.bb)
                  && !CombatTactics.hasResponse(this.bb)
                  && !RangedPositioning.hasAction(this.bb)
                  && !this.allowsThreatMemory(ThreatAwareness.bestActiveMemory(this.bb))) {
                  var3 = false;
               }

               this.bb.set("inCombat", var17 || var3);
               this.clearTargetScanFailure();
            } catch (Throwable var15) {
               var17 = false;
               var2 = false;
               var3 = false;
               var4 = null;
               this.bb.remove("bestTarget");
               this.bb.set("inCombat", false);
               this.reportTargetScanFailure(var15);
            }

            boolean var23 = var17 || var2 || var3 || CQBMode.prepare(this.player, this.bb);
            if (PartyCommandCoordinator.tick(this.player, var23)) {
               this.cleanupCombatLatches();
            } else if (SelfCareCoordinator.tick(this.player, var23)) {
               this.cleanupCombatLatches();
            } else {
               try {
                  if (RangedCombatNode.defendPassive(this.player, this.bb)) {
                     this.wasInCombat = true;
                     this.keepMovementAlive();
                  } else if (var17) {
                     this.wasInCombat = true;

                     try {
                        WeaponSelector.enforceROE(this.player, this.bb);
                     } catch (Throwable var12) {
                     }

                     this.runCombatNode();
                     this.keepMovementAlive();
                     this.faceTarget(this.bb.getMovingObject("bestTarget"));
                  } else if (var3) {
                     this.wasInCombat = true;
                     this.investigateThreatMemory();
                     this.keepMovementAlive();
                  } else if (WeaponRecovery.active(this.bb) && WeaponRecovery.tick(this.player, this.bb)) {
                     this.wasInCombat = true;
                     this.keepMovementAlive();
                  } else {
                     this.leaveCombatIfNeeded();
                     if (!this.applyOrderMovement()) {
                        this.stopAllMovement();
                     }
                  }
               } catch (Throwable var13) {
                  System.out.println("[NPCFW] PlayerAIController.tick error: " + var13.getMessage());
               } finally {
                  CombatTracker.get(this.player).sample(this.player, this.bb);
               }
            }
         }
      }
   }

   private void reportTargetScanFailure(Throwable var1) {
      String var2 = var1 != null ? var1.getClass().getName() + ":" + var1.getMessage() : "unknown";
      long var3 = System.currentTimeMillis();
      if (!var2.equals(this.targetScanFailureSignature)) {
         this.targetScanFailureSignature = var2;
         this.targetScanFailureCount = 0;
         this.targetScanFailureLastLogMs = 0L;
      }

      this.targetScanFailureCount++;
      if (this.targetScanFailureCount == 1 || var3 - this.targetScanFailureLastLogMs >= 60000L) {
         this.targetScanFailureLastLogMs = var3;
         System.out.println("[NPCFW] original-player target scan failed count=" + this.targetScanFailureCount + " cause=" + var2);
      }
   }

   private void clearTargetScanFailure() {
      if (this.targetScanFailureCount > 0) {
         System.out.println("[NPCFW] original-player target scan recovered after=" + this.targetScanFailureCount);
         this.targetScanFailureSignature = null;
         this.targetScanFailureLastLogMs = 0L;
         this.targetScanFailureCount = 0;
      }
   }

   private void seedCompanionBlackboard() {
      this.bb.setClassification(NPCClassification.COMPANION);
      switch (this.order) {
         case NONE:
         default:
            this.bb.setOrder(Blackboard.OrderType.NONE);
            this.bb.setFollowTarget(null);
            break;
         case FOLLOW:
            this.bb.setOrder(Blackboard.OrderType.FOLLOW);
            this.bb.setFollowTarget(this.followTarget);
            break;
         case GUARD:
            this.bb.setOrder(Blackboard.OrderType.GUARD);
            this.bb.setGuardPosition(this.guardX, this.guardY, this.guardZ);
            break;
         case STAY:
            this.bb.setOrder(Blackboard.OrderType.STAY);
      }

      this.bb.set("stance", CombatStance.get(this.player, this.bb));
      String var1 = RulesOfEngagement.storedOn(this.player);
      this.bb.set("roe", var1 != null ? var1 : "mixed");
   }

   private void resetOrderState() {
      this.clearVehicleEntryAction();
      this.resetPathState();
      CombatTactics.clear(this.player, this.bb);
      this.bb.reset();
   }

   private void resetPathState() {
      this.currentPath = null;
      this.pathDestX = Integer.MIN_VALUE;
      this.pathDestY = Integer.MIN_VALUE;
      this.pathDestZ = Integer.MIN_VALUE;
      this.repathCooldown = 0;
      this.pathFailureCooldown = 0;
      this.pathFailureStreak = 0;
      this.resetVerticalProgress();
      this.verticalStallStreak = 0;
      this.stairRecoveryFrames = 0;
      this.stairRecoveryX = 0.0F;
      this.stairRecoveryY = 0.0F;
   }

   private void clearVehicleEntryAction() {
      if (this.player instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)this.player;
         if (var1.isVehicleEntryActionActive()) {
            var1.finishVehicleEntryAction();
         }
      }

      if (this.vehicleEntryTarget != null) {
         VehicleEntryDebug.log(
            "OriginalAI",
            "clearVehicleEntryAction player="
               + VehicleEntryDebug.character(this.player)
               + " target="
               + VehicleEntryDebug.vehicle(this.vehicleEntryTarget)
               + " seat="
               + this.vehicleEntrySeat
               + " ticksLeft="
               + this.vehicleEntryActionTicks
               + " "
               + VehicleEntryDebug.pathState(this.player)
         );
      }

      this.vehicleEntryActionTicks = 0;
      this.vehicleEntryHeartbeatTicks = 0;
      this.vehicleEntryTarget = null;
      this.vehicleEntrySeat = -1;
      this.vehicleEntryApproachSeat = -1;
      VehicleAccess.releaseReservations(this.player);
      this.bb.clearVehicleOrder();
   }

   public void cancelVehicleEntryAction() {
      this.clearVehicleEntryAction();
   }

   private boolean tickVehicleEntryAction() {
      if (this.vehicleEntryActionTicks > 0 && this.vehicleEntryTarget != null) {
         Object var1 = this.vehicleEntryTarget;
         if (VehicleAccess.getCurrentVehicle(this.player) == var1) {
            if (this.vehicleEntryActionTicks % 30 == 0) {
               VehicleEntryDebug.log(
                  "OriginalAI",
                  "tickVehicleEntryAction attachedAwaitingOnEnter player="
                     + VehicleEntryDebug.character(this.player)
                     + " target="
                     + VehicleEntryDebug.vehicle(var1)
                     + " seat="
                     + this.vehicleEntrySeat
                     + " ticksLeft="
                     + this.vehicleEntryActionTicks
               );
            }

            this.vehicleEntryActionTicks--;
            if (this.vehicleEntryActionTicks <= 0) {
               VehicleEntryDebug.log(
                  "OriginalAI",
                  "tickVehicleEntryAction attached timeout player="
                     + VehicleEntryDebug.character(this.player)
                     + " target="
                     + VehicleEntryDebug.vehicle(var1)
                     + " seat="
                     + this.vehicleEntrySeat
               );
               this.clearVehicleEntryAction();
               return false;
            } else {
               return true;
            }
         } else {
            if (++this.vehicleEntryHeartbeatTicks % 120 == 0) {
               VehicleEntryDebug.log(
                  "OriginalAI",
                  "tickVehicleEntryAction active player="
                     + VehicleEntryDebug.character(this.player)
                     + " target="
                     + VehicleEntryDebug.vehicle(var1)
                     + " seat="
                     + this.vehicleEntrySeat
                     + " ticksLeft="
                     + this.vehicleEntryActionTicks
                     + " "
                     + VehicleEntryDebug.pathState(this.player)
               );
            }

            if (VehicleAccess.hasTimedActions(this.player)) {
               if (!NPCMovementUtil.followPathNext(this.player)) {
                  NPCMovementUtil.stopMovement(this.player, false);
               }
            } else {
               boolean var2 = this.vehicleEntryApproachSeat == -2;
               int var3 = this.vehicleEntryApproachSeat >= 0 ? this.vehicleEntryApproachSeat : this.vehicleEntrySeat;
               Vector3f var4 = !var2 && !(Math.abs(VehicleAccess.getSpeedKmh(var1)) > 0.8F)
                  ? VehicleAccess.getVehicleEntryStagingPosition(this.player, var1, var3)
                  : VehicleAccess.getVehicleCatchupPosition(this.player, var1);
               if (var4 == null) {
                  NPCMovementUtil.stopMovement(this.player, true);
               } else {
                  this.driveToward(var4.x, var4.y, NavGrid.levelOf(var4.z), 0.122499995F);
               }
            }

            return true;
         }
      } else {
         return false;
      }
   }

   private boolean shouldEngage(IsoMovingObject var1) {
      if (var1 == null) {
         return false;
      } else if (CQBMode.appliesTo(this.player, this.bb)) {
         return !CQBMode.shouldYieldCombat(this.player, this.bb, var1);
      } else {
         IsoMovingObject var2 = this.effectiveLeader();
         String var3 = CombatStance.effective(this.player, this.bb);
         if ("passive".equals(var3)) {
            return false;
         } else {
            float var4 = distSq(var1.getX(), var1.getY(), this.player.getX(), this.player.getY());
            if (var2 == null) {
               float var10 = this.postAnchorValid ? this.postX : this.player.getX();
               float var11 = this.postAnchorValid ? this.postY : this.player.getY();
               float var12 = distSq(var1.getX(), var1.getY(), var10, var11);
               return var4 <= 5.0625F || var12 <= postAnchorRangeSq(var3, this.player);
            } else {
               float var5 = distSq(var1.getX(), var1.getY(), var2.getX(), var2.getY());
               boolean var6 = this.player.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)this.player.getPrimaryHandItem()).isRanged();
               float var7 = CombatStance.engagementRange(var3, this.player);
               if (var5 > var7 * var7) {
                  return false;
               } else {
                  float var8 = distSq(this.player.getX(), this.player.getY(), var2.getX(), var2.getY());
                  if (var8 > 30.25F) {
                     return false;
                  } else if (CombatMath.holdFormationInsteadOfChasing(this.player, var2, var1, var6)) {
                     return false;
                  } else {
                     if (this.leaderRelocatingThisTick) {
                        boolean var9 = this.player.isPerformingAttackAnimation() || this.player.isPerformingShoveAnimation();
                        if (var4 > 2.5600002F && !var9) {
                           return false;
                        }
                     }

                     return true;
                  }
               }
            }
         }
      }
   }

   private void capturePostAnchor() {
      this.postX = this.player.getX();
      this.postY = this.player.getY();
      this.postZ = this.player.getZ();
      this.postAnchorValid = true;
   }

   public static float postAnchorRangeSq(String var0, boolean var1) {
      if ("aggressive".equals(var0)) {
         return Float.POSITIVE_INFINITY;
      } else if ("passive".equals(var0)) {
         return 0.0F;
      } else {
         float var2 = CombatStance.engagementRange(var0, var1);
         if (var2 < 2.25F) {
            var2 = 2.25F;
         }

         return var2 * var2;
      }
   }

   public static float postAnchorRangeSq(String var0, IsoPlayer var1) {
      if ("aggressive".equals(var0)) {
         return Float.POSITIVE_INFINITY;
      } else if ("passive".equals(var0)) {
         return 0.0F;
      } else {
         float var2 = Math.max(2.25F, CombatStance.engagementRange(var0, var1));
         return var2 * var2;
      }
   }

   private IsoMovingObject effectiveLeader() {
      IsoMovingObject var1 = this.followTarget;
      return var1 != null && isLivingMovingObject(var1) ? var1 : null;
   }

   private boolean allowsThreatMemory(ThreatAwareness.MemoryPoint var1) {
      if (var1 != null && var1.isFinite()) {
         String var2 = CombatStance.effective(this.player, this.bb);
         if ("passive".equals(var2)) {
            return false;
         } else {
            float var3 = CombatStance.memoryRange(var2);
            if (var3 <= 0.0F) {
               return false;
            } else {
               IsoMovingObject var4 = this.effectiveLeader();
               float var5 = var4 != null ? var4.getX() : this.postX;
               float var6 = var4 != null ? var4.getY() : this.postY;
               int var7 = var4 != null ? NavGrid.levelOf(var4) : NavGrid.levelOf(this.postZ);
               if (var4 == null && !this.postAnchorValid) {
                  var5 = this.player.getX();
                  var6 = this.player.getY();
                  var7 = this.currentTileZ();
               }

               return memoryWithinAnchorRange(var1.x, var1.y, NavGrid.levelOf(var1.z), var5, var6, var7, var3);
            }
         }
      } else {
         return false;
      }
   }

   public static boolean memoryWithinAnchorRange(float var0, float var1, int var2, float var3, float var4, int var5, float var6) {
      if (var2 != var5) {
         return false;
      } else if (!(var6 > 0.0F)) {
         return false;
      } else {
         float var7 = var0 - var3;
         float var8 = var1 - var4;
         return var7 * var7 + var8 * var8 <= var6 * var6;
      }
   }

   private static boolean isLivingMovingObject(IsoMovingObject var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (!(var0 instanceof IsoPlayer)) {
               return true;
            } else {
               IsoPlayer var1 = (IsoPlayer)var0;
               return var1.isAlive() && !var1.isDead();
            }
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private boolean isLeaderRelocating(IsoMovingObject var1) {
      long var2 = System.currentTimeMillis();
      float var4 = this.bb.getFloat("leader.lastX", Float.NaN);
      float var5 = this.bb.getFloat("leader.lastY", Float.NaN);
      long var6 = this.bb.getLong("leader.lastTime", 0L);
      this.bb.set("leader.lastX", var1.getX());
      this.bb.set("leader.lastY", var1.getY());
      this.bb.set("leader.lastTime", var2);
      if (!Float.isNaN(var4) && !Float.isNaN(var5) && var6 != 0L && var2 > var6) {
         float var8 = (float)Math.sqrt(distSq(var1.getX(), var1.getY(), var4, var5));
         float var9 = var8 / ((float)(var2 - var6) / 1000.0F);
         return var9 > 2.5F;
      } else {
         return false;
      }
   }

   private void runCombatNode() {
      BehaviorNode.State var1 = BehaviorNode.State.FAILURE;
      InventoryItem var2 = this.player.getPrimaryHandItem();
      if (var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged()) {
         try {
            var1 = this.rangedCombat.evaluate(this.player, this.bb);
         } catch (Throwable var5) {
         }
      } else {
         NPCVirtualAim.clear(this.player, this.bb);
      }

      if (var1 == BehaviorNode.State.FAILURE) {
         try {
            this.meleeCombat.evaluate(this.player, this.bb);
         } catch (Throwable var4) {
         }
      }
   }

   private void keepMovementAlive() {
      if (this.player.playerMoveDir != null && (this.player.playerMoveDir.x != 0.0F || this.player.playerMoveDir.y != 0.0F)) {
         this.player.setJustMoved(true);
         AIBrainPlayerControlVars var1 = NPCMovementUtil.getVars(this.player);
         if (var1 != null) {
            var1.justMoved = true;
         }
      }
   }

   private void faceTarget(Object var1) {
      if (var1 instanceof IsoMovingObject) {
         if (this.player.isAiming() || this.player.playerMoveDir == null || !(this.player.playerMoveDir.getLengthSquared() > 1.0E-6F)) {
            if (!RangedPositioning.isFastTransit(this.bb)) {
               if (!this.player.isPerformingAttackAnimation() && !this.player.isPerformingShoveAnimation()) {
                  if (NPCVirtualAim.hasVirtualAim(this.player)) {
                     NPCVirtualAim.applyAngleFromAim(this.player);
                  } else {
                     IsoMovingObject var2 = (IsoMovingObject)var1;
                     float var3 = var2.getX() - this.player.getX();
                     float var4 = var2.getY() - this.player.getY();
                     float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
                     if (!(var5 <= 0.01F)) {
                        try {
                           this.player.getForwardDirection().set(var3 / var5, var4 / var5);
                           this.player.setDirectionAngle((float)Math.toDegrees(Math.atan2(var4, var3)));
                        } catch (Exception var7) {
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void investigateThreatMemory() {
      if (!RangedPositioning.hasAction(this.bb) && !CombatTactics.hasResponse(this.bb)
         || RangedCombatNode.tickUnobserved(this.player, this.bb) == BehaviorNode.State.FAILURE) {
         if (!CombatTactics.hasSearch(this.bb) && !CombatTactics.hasAlert(this.bb)) {
            ThreatAwareness.MemoryPoint var1 = ThreatAwareness.bestActiveMemory(this.bb);
            if (var1 != null && var1.isFinite()) {
               NPCVirtualAim.clear(this.player, this.bb);
               NPCBootstrap.clearRangedReticleData(this.player);
               NPCMovementUtil.clearGroundAttackState(this.player);
               NPCMovementUtil.exitCombatStance(this.player);
               float var2 = var1.x;
               float var3 = var1.y;
               float var4 = var1.z;
               float var5 = var2 - this.player.getX();
               float var6 = var3 - this.player.getY();
               float var7 = var5 * var5 + var6 * var6;
               int var8 = NavGrid.levelOf(var4);
               boolean var9 = this.currentTileZ() == var8;
               this.facePoint(var2, var3);
               float var10 = var1.confidence;
               if (var9 && (var7 <= 1.3225F || var10 < 0.35F && var7 <= 9.0F)) {
                  NPCMovementUtil.stopMovement(this.player);
                  long var18 = System.currentTimeMillis();
                  Object var13 = this.bb.get("playerAi.threatHoldTarget");
                  long var14 = this.bb.getLong("playerAi.threatHoldRevision", Long.MIN_VALUE);
                  long var16 = this.bb.getLong("playerAi.threatHoldUntil", 0L);
                  if (var13 != var1.target || var14 != var1.revision || var16 == 0L) {
                     this.bb.set("playerAi.threatHoldTarget", var1.target);
                     this.bb.set("playerAi.threatHoldRevision", var1.revision);
                     this.bb.set("playerAi.threatHoldUntil", var18 + 1050L);
                  } else if (var18 > var16) {
                     ThreatAwareness.clearMemory(this.bb, var1);
                     this.clearThreatLookHold();
                  }
               } else {
                  this.clearThreatLookHold();
                  this.driveToward(var2, var3, var8, 1.3225F);
                  AIBrainPlayerControlVars var11 = NPCMovementUtil.getVars(this.player);
                  if (var11 != null) {
                     var11.running = false;
                  }
               }
            }
         } else {
            CombatTactics.tickSearch(this.player, this.bb);
         }
      }
   }

   private void clearThreatLookHold() {
      this.bb.remove("playerAi.threatHoldUntil");
      this.bb.remove("playerAi.threatHoldTarget");
      this.bb.remove("playerAi.threatHoldRevision");
   }

   private void facePoint(float var1, float var2) {
      float var3 = var1 - this.player.getX();
      float var4 = var2 - this.player.getY();
      float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
      if (!(var5 <= 0.01F)) {
         try {
            this.player.getForwardDirection().set(var3 / var5, var4 / var5);
            this.player.setDirectionAngle((float)Math.toDegrees(Math.atan2(var4, var3)));
         } catch (Exception var7) {
         }
      }
   }

   private void cleanupCombatLatches() {
      try {
         boolean var1 = this.player.isPerformingAttackAnimation();
         boolean var2 = this.player.isPerformingShoveAnimation();
         boolean var3 = RangedCombatNode.isFirePending(this.bb);
         boolean var4 = MeleeCombatNode.isAttackPending(this.bb, System.currentTimeMillis());
         AIBrainPlayerControlVars var5 = NPCMovementUtil.getVars(this.player);
         if (var5 != null && !var1 && !var2 && !var3 && !var4) {
            var5.melee = false;
            var5.initiateAttack = false;
         }

         if (!var1 && !var3 && !var4) {
            this.player.setAttackStarted(false);
         }

         if (!var2 && !var4) {
            this.player.setDoShove(false);
         }

         if (!var1 && !var2 && !var4) {
            NPCMovementUtil.clearGroundAttackState(this.player);
            this.player.setDoGrapple(false);
         }
      } catch (Exception var6) {
      }
   }

   private void leaveCombatIfNeeded() {
      this.clearThreatLookHold();
      if (this.wasInCombat) {
         this.wasInCombat = false;
         CombatTactics.clear(this.player, this.bb);
         NPCMovementUtil.exitCombatStance(this.player);
         this.player.setIsAiming(false);
         this.player.isCharging = false;
         this.player.setInitiateAttack(false);
         NPCMovementUtil.clearGroundAttackState(this.player);
         AIBrainPlayerControlVars var1 = NPCMovementUtil.getVars(this.player);
         if (var1 != null) {
            var1.aiming = false;
            var1.melee = false;
            var1.initiateAttack = false;
         }
      }
   }

   private void stopAllMovement() {
      NPCMovementUtil.stopMovement(this.player);
      NPCMovementUtil.exitCombatStance(this.player);
      if (this.player.playerMoveDir != null) {
         this.player.playerMoveDir.x = 0.0F;
         this.player.playerMoveDir.y = 0.0F;
      }

      this.player.setJustMoved(false);
      AIBrainPlayerControlVars var1 = NPCMovementUtil.getVars(this.player);
      if (var1 != null) {
         var1.justMoved = false;
         var1.running = false;
         var1.aiming = false;
         var1.melee = false;
         var1.initiateAttack = false;
         var1.strafeX = 0.0F;
         var1.strafeY = 0.0F;
      }
   }

   private boolean applyOrderMovement() {
      switch (this.order) {
         case NONE:
         default:
            return false;
         case FOLLOW:
            if (this.followTarget == null) {
               return false;
            }

            this.seedCompanionBlackboard();
            return this.followNode.evaluate(this.player, this.bb) != BehaviorNode.State.FAILURE;
         case GUARD:
            return this.driveToward(this.guardX, this.guardY, NavGrid.levelOf(this.guardZ), 0.25F);
         case STAY:
            NPCMovementUtil.stopMovement(this.player);
            return true;
      }
   }

   private BehaviorNode.State mirrorFollowTargetVehicle() {
      if (!(this.followTarget instanceof IsoPlayer)) {
         return null;
      } else if (NPCVehicleDriver.isDriving(this.player)) {
         return BehaviorNode.State.RUNNING;
      } else {
         Object var1 = VehicleAccess.getCurrentVehicle((IsoPlayer)this.followTarget);
         Object var2 = VehicleAccess.getCurrentVehicle(this.player);
         if (var1 != null) {
            if (var2 == var1) {
               NPCMovementUtil.stopMovement(this.player, true);
               return BehaviorNode.State.SUCCESS;
            } else if (var2 != null) {
               this.bb.set("vehicle.returnOrder", Blackboard.OrderType.FOLLOW);
               return EXIT_VEHICLE.evaluate(this.player, this.bb);
            } else {
               if (this.bb.getOrder() == Blackboard.OrderType.ENTER_VEHICLE || this.bb.getVehicleTarget() != null) {
                  VehicleAccess.clearTimedActions(this.player);
                  VehicleAccess.cancelPath(this.player);
                  this.bb.clearVehicleOrder();
               }

               NPCMovementUtil.stopMovement(this.player, true);
               return BehaviorNode.State.SUCCESS;
            }
         } else {
            if (this.bb.getOrder() == Blackboard.OrderType.ENTER_VEHICLE || this.bb.getVehicleTarget() != null) {
               VehicleAccess.clearTimedActions(this.player);
               VehicleAccess.cancelPath(this.player);
               this.bb.clearVehicleOrder();
            }

            if (var2 != null) {
               this.bb.set("vehicle.returnOrder", Blackboard.OrderType.FOLLOW);
               return EXIT_VEHICLE.evaluate(this.player, this.bb);
            } else {
               return null;
            }
         }
      }
   }

   private boolean driveToward(float var1, float var2, int var3, float var4) {
      float var5 = var1 - this.player.getX();
      float var6 = var2 - this.player.getY();
      float var7 = var5 * var5 + var6 * var6;
      boolean var8 = this.currentTileZ() == var3;
      if (var8 && var7 <= var4 && NavPath.lineWalkable(this.player.getX(), this.player.getY(), var1, var2, var3)) {
         NavMover.cancelSearchRequest(this.player);
         NPCMovementUtil.stopMovement(this.player);
         this.currentPath = null;
         this.pathDestX = Integer.MIN_VALUE;
         this.resetVerticalProgress();
         this.verticalStallStreak = 0;
         this.stairRecoveryFrames = 0;
         return true;
      } else {
         if (this.stairRecoveryFrames > 0) {
            if (NavPath.isStairRecoverySurface(this.player.getX(), this.player.getY(), this.currentTileZ())) {
               this.scratchDir.x = this.stairRecoveryX;
               this.scratchDir.y = this.stairRecoveryY;
               this.stairRecoveryFrames--;
               NPCMovementUtil.manualMovement(this.player, this.scratchDir);
               NavSpeedPolicy.apply(this.player, this.player.playerMoveDir, false);
               NavSpeedPolicy.enforce(this.player);
               return true;
            }

            this.stairRecoveryFrames = 0;
            this.currentPath = null;
            this.repathCooldown = 0;
            this.pathFailureCooldown = 0;
            this.resetVerticalProgress();
         }

         boolean var9 = var8 && var7 <= 4.0F && NavPath.lineWalkable(this.player.getX(), this.player.getY(), var1, var2, var3);
         if (var9) {
            NavMover.cancelSearchRequest(this.player);
         }

         if (!var9) {
            int var10 = (int)Math.floor(var1);
            int var11 = (int)Math.floor(var2);
            boolean var12 = var10 != this.pathDestX || var11 != this.pathDestY || var3 != this.pathDestZ;
            if (var12) {
               this.pathDestX = var10;
               this.pathDestY = var11;
               this.pathDestZ = var3;
               this.currentPath = null;
               this.repathCooldown = 0;
               this.pathFailureCooldown = 0;
               this.pathFailureStreak = 0;
               this.resetVerticalProgress();
               this.verticalStallStreak = 0;
            }

            boolean var13 = this.currentPath == null || this.currentPath.isComplete();
            if ((var13 || var12) && this.repathCooldown == 0 && this.pathFailureCooldown == 0 && NavMover.reserveSearchSlot(this.player)) {
               NavPath var14 = NPCPathfinder.findPath(
                  this.player, (int)Math.floor(this.player.getX()), (int)Math.floor(this.player.getY()), this.currentTileZ(), var10, var11, var3
               );
               if (var14 != null && !var14.isEmpty()) {
                  this.currentPath = var14;
                  this.pathDestX = var10;
                  this.pathDestY = var11;
                  this.pathDestZ = var3;
                  this.pathFailureStreak = 0;
               } else {
                  this.currentPath = null;
                  this.pathFailureStreak = Math.min(this.pathFailureStreak + 1, 4);
                  this.pathFailureCooldown = 90;

                  for (int var15 = 1; var15 < this.pathFailureStreak; var15++) {
                     this.pathFailureCooldown = Math.min(480, this.pathFailureCooldown * 2);
                  }
               }

               this.repathCooldown = 45;
            }
         }

         Vector2 var17 = null;
         if (this.currentPath != null && !this.currentPath.isComplete()) {
            boolean var21 = NavGrid.isStairTraversalSquare(this.player.getCurrentSquare())
               || this.currentPath.isVerticalTransition(this.player.getX(), this.player.getY(), this.currentTileZ(), 0.45F);
            if (var21 && this.verticalProgressStalled(this.currentPath)) {
               this.verticalStallStreak++;
               Vector2 var22 = this.currentPath.directionFrom(this.player.getX(), this.player.getY(), this.currentTileZ(), 0.45F);
               Vector2 var23 = NavPath.stairRecoveryDirection(this.player.getX(), this.player.getY(), this.currentTileZ(), var22);
               if (var23 != null && this.verticalStallStreak < 3) {
                  this.stairRecoveryX = var23.x;
                  this.stairRecoveryY = var23.y;
                  this.stairRecoveryFrames = 24;
               }

               this.currentPath = null;
               int var24 = Math.min(this.verticalStallStreak, 3);
               int var25 = Math.min(120, 30 * (1 << var24 - 1));
               this.repathCooldown = var25;
               this.pathFailureCooldown = this.verticalStallStreak >= 3 ? 480 : var25;
               NPCMovementUtil.stopMovement(this.player);
               return true;
            }

            if (!var21) {
               this.resetVerticalProgress();
               if (this.currentTileZ() == var3) {
                  this.verticalStallStreak = 0;
               }
            }

            var17 = this.currentPath.directionFrom(this.player.getX(), this.player.getY(), this.currentTileZ(), 0.45F);
            if (var17 == null && !this.currentPath.isComplete()) {
               this.currentPath = null;
               this.pathFailureCooldown = 90;
               NPCMovementUtil.stopMovement(this.player);
               return true;
            }
         } else {
            this.resetVerticalProgress();
         }

         if (var17 == null) {
            if (!var8 || !NavPath.lineWalkable(this.player.getX(), this.player.getY(), var1, var2, var3)) {
               NPCMovementUtil.stopMovement(this.player);
               return true;
            }

            this.scratchDir.x = var5;
            this.scratchDir.y = var6;
            this.scratchDir.normalize();
            var17 = this.scratchDir;
         } else {
            this.scratchDir.x = var17.x;
            this.scratchDir.y = var17.y;
            var17 = this.scratchDir;
         }

         var17 = NavPath.alignForStair(this.player.getX(), this.player.getY(), this.currentTileZ(), var17);
         this.scratchDir.x = var17.x;
         this.scratchDir.y = var17.y;
         var17 = this.scratchDir;

         try {
            this.player.getForwardDirection().set(var17.x, var17.y);
            this.player.setDirectionAngle((float)Math.toDegrees(Math.atan2(var17.y, var17.x)));
         } catch (Exception var16) {
         }

         if (this.interactForNextStep(var17).suppressesMovement()) {
            NPCMovementUtil.stopMovement(this.player);
            return true;
         } else {
            NPCMovementUtil.manualMovement(this.player, var17);
            NavSpeedPolicy.apply(this.player, this.player.playerMoveDir, var7 > 9.0F);
            NavSpeedPolicy.enforce(this.player);
            return true;
         }
      }
   }

   private boolean verticalProgressStalled(NavPath var1) {
      float var2 = var1 != null ? var1.verticalProgressDistance(this.player.getX(), this.player.getY(), this.currentTileZ()) : Float.NaN;
      int var3 = this.currentTileZ();
      if (!Float.isFinite(var2) || Float.isNaN(this.verticalProgressDistance) || this.verticalProgressZ == Integer.MIN_VALUE) {
         this.resetVerticalProgress();
         this.verticalProgressDistance = var2;
         return false;
      } else if (var3 == this.verticalProgressZ && !(var2 <= this.verticalProgressDistance - 0.15F)) {
         this.verticalProgressFrames++;
         if (this.verticalProgressFrames < 120) {
            return false;
         } else {
            this.resetVerticalProgress();
            return true;
         }
      } else {
         if (var3 != this.verticalProgressZ) {
            this.verticalStallStreak = 0;
         }

         this.resetVerticalProgress();
         this.verticalProgressDistance = var2;
         return false;
      }
   }

   private void resetVerticalProgress() {
      this.verticalProgressDistance = Float.NaN;
      this.verticalProgressZ = this.currentTileZ();
      this.verticalProgressFrames = 0;
   }

   private NavInteract.Result interactForNextStep(Vector2 var1) {
      try {
         IsoGridSquare var2 = this.player.getCurrentSquare();
         if (var2 != null && var1 != null && (!(Math.abs(var1.x) <= 0.001F) || !(Math.abs(var1.y) <= 0.001F))) {
            int var3 = (int)Math.signum(var1.x);
            int var4 = (int)Math.signum(var1.y);
            int var5 = Math.abs(var1.x) >= Math.abs(var1.y) ? var3 : 0;
            int var6 = var5 == 0 ? var4 : 0;
            if (var5 == 0 && var6 == 0) {
               var5 = var3;
               var6 = var4;
            }

            IsoGridSquare var7 = NavGrid.getSquare(var2.getX() + var5, var2.getY() + var6, var2.getZ());
            return NavInteract.tryInteract(this.player, var2, var7);
         } else {
            return NavInteract.Result.NONE;
         }
      } catch (Exception var8) {
         return NavInteract.Result.NONE;
      }
   }

   private int currentTileZ() {
      return NavGrid.levelOf(this.player);
   }

   private static float distSq(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }

   public static enum Order {
      NONE,
      FOLLOW,
      GUARD,
      STAY;
   }
}
