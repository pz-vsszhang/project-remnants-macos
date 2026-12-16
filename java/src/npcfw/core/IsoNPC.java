package npcfw.core;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Map.Entry;
import npcfw.ai.NPCAssignment;
import npcfw.ai.NPCClassification;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.NPCSensorScan;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RulesOfEngagement;
import npcfw.ai.combat.TargetSelector;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.data.NPCData;
import npcfw.debug.CombatTracker;
import npcfw.debug.PathfindingDebug;
import npcfw.debug.VehicleEntryDebug;
import npcfw.modules.INPCModule;
import npcfw.nav.NavGrid;
import npcfw.nav.NavInteract;
import npcfw.nav.NavMover;
import npcfw.nav.NavSpeedPolicy;
import npcfw.nav.PlayerAvoidanceSteering;
import npcfw.omni.OmniRuntime;
import npcfw.safehouse.SafehouseFarmCareJob;
import npcfw.safehouse.SafehouseFarmProductionJob;
import npcfw.safehouse.SafehouseFarmerJob;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseLumberjackJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseSleepAnimationController;
import npcfw.safehouse.SafehouseSleepSystem;
import npcfw.safehouse.SafehouseWorkRestController;
import npcfw.safehouse.guard.GuardCombatCoordinator;
import npcfw.safehouse.guard.GuardRifleAnimationController;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.tasks.NPCTaskRunner;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.PapaChadVehicleCompatibility;
import npcfw.vehicle.VehicleAccess;
import org.joml.Vector3f;
import zombie.CombatManager;
import zombie.GameTime;
import zombie.GameWindow;
import zombie.UpdateSchedulerSimulationLevel;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.ai.states.IdleState;
import zombie.ai.states.PlayerFallDownState;
import zombie.ai.states.PlayerGetUpState;
import zombie.ai.states.PlayerHitReactionPVPState;
import zombie.ai.states.PlayerHitReactionState;
import zombie.ai.states.PlayerKnockedDown;
import zombie.ai.states.StaggerBackState;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.Stats;
import zombie.characters.SurvivorDesc;
import zombie.characters.SurvivorFactory;
import zombie.characters.component.AIComponent;
import zombie.characters.component.CharacterInputComponent;
import zombie.chat.ChatElement;
import zombie.core.random.Rand;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.WeaponType;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.Vector2;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.pathfind.PathFindBehavior2;
import zombie.ui.TextDrawObject;

public class IsoNPC extends IsoPlayer {
   private static final String BB_PHASE_SUSPENDED = "runtime.phaseSuspended";
   private NPCData npcData;
   private String npcId;
   private boolean possessed = false;
   private int equipDelayTicks = 0;
   private InventoryItem pendingEquipItem = null;
   private boolean pendingTwoHand = false;
   private static final int VEHICLE_ENTRY_ACTION_TICKS = 1800;
   private static final String VEHICLE_ENTRY_NAV_PREFIX = "vehicleEntry";
   private static final float VEHICLE_ENTRY_STAGE_REACH_SQ = 0.122499995F;
   private static final float LEISURE_INDOOR_WALK_SCALE = 1.0F;
   private static final float LEISURE_OUTDOOR_WALK_SCALE = 1.0F;
   private static final float MAX_AI_DELTA_SECONDS = 0.25F;
   private static final long COMBAT_HIT_RECOVERY_MS = 150L;
   private static volatile double npcFatigueRate = 1.0;
   private static volatile double npcHungerRate = 1.0;
   private static volatile double npcThirstRate = 1.0;
   private int vehicleEntryActionTicks = 0;
   private int vehicleEntryHeartbeatTicks = 0;
   private Object vehicleEntryTarget = null;
   private int vehicleEntrySeat = -1;
   private int vehicleEntryApproachSeat = -1;
   private long combatHitRecoveryUntilMs;
   private long combatHitEpisodeUntilMs;
   private boolean attackCollisionCancelled;
   private boolean groundAttackVisualLock;
   private boolean manualMovementClampActive;
   private float manualMovementClampX;
   private float manualMovementClampY;
   private int manualMovementClampZ;
   private String lastGibberishTask = "IDLE";
   private long nextGibberishObservationMs;
   private final LinkedHashMap<String, INPCModule> modules = new LinkedHashMap<>();
   private final LinkedList<NPCTask> taskQueue = new LinkedList<>();
   private NPCTask currentTask;
   private static final int MAX_TASKS = 32;
   private final NPCTaskRunner taskRunner = new NPCTaskRunner();
   private final Blackboard blackboard = new Blackboard();
   private BehaviorNode behaviorTree;
   private float btEvalTimer = 999.0F;
   private static final float BT_EVAL_INTERVAL = 2.0F;
   private float threatScanTimer = 999.0F;
   private static final float CALM_THREAT_SCAN_INTERVAL = 0.15F;
   private static final float CALM_THREAT_SCAN_STAGGER = 0.015F;
   private boolean updateInProgress = false;
   private boolean deathInProgress = false;
   private long physicalUpdateHeartbeat = 0L;
   private long observedPhysicalUpdateHeartbeat = -1L;
   private long lastPhysicalUpdateMs = System.currentTimeMillis();
   private long nextPhysicalUpdateRepairMs = 0L;
   private int missedPhysicalUpdateTicks = 0;
   private IsoGridSquare invalidTileEscapeTarget;
   private ArrayList<IsoGridSquare> invalidTileEscapeBedTiles;
   private long invalidTileEscapeProgressAtMs;
   private int invalidTileEscapeSourceX = Integer.MIN_VALUE;
   private int invalidTileEscapeSourceY = Integer.MIN_VALUE;
   private int invalidTileEscapeSourceZ = Integer.MIN_VALUE;
   private static final int PHYSICAL_UPDATE_STALL_TICKS = 45;
   private static final long PHYSICAL_UPDATE_STALL_MS = 1200L;
   private static final long PHYSICAL_UPDATE_REPAIR_COOLDOWN_MS = 2000L;
   private static final long INVALID_TILE_ESCAPE_SNAP_MS = 1500L;
   private static final float INVALID_TILE_ESCAPE_PROGRESS_SQ = 0.0064F;
   private static final long FURNITURE_ROUTE_IDLE_GRACE_MS = 1500L;
   private long furnitureRouteIdleSinceMs;
   private NPCController cachedController;
   private final Vector2 scratchMoveDir = new Vector2();
   private static final AIBrainPlayerControlVars FALLBACK_VARS = new AIBrainPlayerControlVars();
   private static Field fDeltaX;
   private static Field fDeltaY;

   public void setPossessed(boolean var1) {
      if (this.possessed == var1) {
         try {
            super.setNpc(!var1);
         } catch (Exception var3) {
         }
      } else {
         this.clearManualMovementClamp();
         CombatTactics.clear(this, this.blackboard);
         if (this.groundAttackVisualLock) {
            this.groundAttackVisualLock = false;
            this.clearVariable("AimFloorAnim");
         }

         if (var1) {
            if (SafehouseFoodSystem.hasActiveRuntimeWork(this)) {
               SafehouseFoodSystem.tick(this, 0.0F, true);
            }

            NPCEquipmentLightSystem.release(this);
            SafehouseSocialSystem.cancel(this);
            SafehouseLeisureSystem.cancelAndRecover(this, true);
            SafehouseFarmCareJob.cancelAndRecover(this);
            SafehouseFarmProductionJob.cancelAndRecover(this);
            SafehouseFarmerJob.cancelAndRecover(this);
            GuardRifleAnimationController.clear(this);
            this.possessed = false;

            try {
               super.setNpc(false);
            } catch (Exception var5) {
            }

            this.possessed = true;
         } else {
            this.possessed = false;

            try {
               super.setNpc(true);
            } catch (Exception var4) {
            }
         }

         if (var1) {
            if (!this.isSittingOnFurniture() && !this.isAsleep() && !SafehouseSleepAnimationController.isActive(this)) {
               this.setIgnoreAimingInput(false);
            }

            super.updateVisionEffects();
         }
      }
   }

   public boolean isPossessed() {
      return this.possessed;
   }

   @Override
   public void updateLOS() {
      if (this.possessed) {
         super.updateLOS();
      }
   }

   @Override
   public void updateVisionEffects() {
      if (this.possessed) {
         super.updateVisionEffects();
      }
   }

   @Override
   public void updateVisionEffectTargets() {
      if (this.possessed) {
         super.updateVisionEffectTargets();
      }
   }

   public static void setNPCFatigueRate(double var0) {
      npcFatigueRate = clampNeedRate(var0);
   }

   public static void setNPCHungerRate(double var0) {
      npcHungerRate = clampNeedRate(var0);
   }

   public static void setNPCThirstRate(double var0) {
      npcThirstRate = clampNeedRate(var0);
   }

   private static double clampNeedRate(double var0) {
      return Math.max(0.0, Math.min(2.0, var0));
   }

   static float scaledNeedValue(float var0, float var1, double var2) {
      if (var2 == 0.0) {
         return 0.0F;
      } else {
         return var1 <= var0 ? var1 : (float)(var0 + (var1 - var0) * var2);
      }
   }

   private static void applyNeedRate(Stats var0, CharacterStat var1, float var2, double var3) {
      float var5 = var0.get(var1);
      float var6 = scaledNeedValue(var2, var5, var3);
      if (var6 != var5) {
         var0.set(var1, var6);
      }
   }

   public void setPhaseSuspended(boolean var1) {
      if (var1) {
         CombatTactics.clear(this, this.blackboard);
         SafehouseSocialSystem.pauseForDistance(this);
         SafehouseLeisureSystem.pauseForDistance(this);
         SafehouseFarmCareJob.pauseForExternalAction(this, "FARM_CARE_PAUSED_DISTANCE");
         SafehouseFarmProductionJob.pauseForExternalAction(this, "FARM_PRODUCTION_PAUSED_DISTANCE");
         SafehouseFarmerJob.pauseForExternalAction(this, "FARM_WATERING_PAUSED_DISTANCE");
         GuardRifleAnimationController.clear(this);
         if (!this.isPhaseSuspended()) {
            NPCMovementUtil.stopMovement(this, false);
         }

         this.blackboard.set("runtime.phaseSuspended", true);
      } else {
         this.blackboard.remove("runtime.phaseSuspended");
      }
   }

   public boolean isPhaseSuspended() {
      return this.blackboard.getBool("runtime.phaseSuspended", false);
   }

   public void equipWithDelay(InventoryItem var1, int var2) {
      this.pendingEquipItem = var1;
      this.pendingTwoHand = var1 instanceof HandWeapon && ((HandWeapon)var1).isTwoHandWeapon();
      this.equipDelayTicks = var2;
   }

   public boolean isEquipping() {
      return this.equipDelayTicks > 0;
   }

   public boolean isEquipping(InventoryItem var1) {
      return var1 != null && this.equipDelayTicks > 0 && this.pendingEquipItem == var1;
   }

   public void beginVehicleEntryAction(Object var1, int var2) {
      NavMover.clear(this.blackboard, "vehicleEntry");
      this.vehicleEntryTarget = var1;
      this.vehicleEntrySeat = var2;
      this.vehicleEntryApproachSeat = var2;
      this.vehicleEntryActionTicks = 1800;
      this.vehicleEntryHeartbeatTicks = 0;
      VehicleEntryDebug.log(
         "IsoNPC",
         "beginVehicleEntryAction npc="
            + VehicleEntryDebug.character(this)
            + " target="
            + VehicleEntryDebug.vehicle(var1)
            + " seat="
            + var2
            + " "
            + VehicleEntryDebug.pathState(this)
      );
   }

   public void endVehicleEntryAction() {
      if (this.vehicleEntryTarget != null) {
         VehicleEntryDebug.log(
            "IsoNPC",
            "endVehicleEntryAction npc="
               + VehicleEntryDebug.character(this)
               + " target="
               + VehicleEntryDebug.vehicle(this.vehicleEntryTarget)
               + " seat="
               + this.vehicleEntrySeat
               + " ticksLeft="
               + this.vehicleEntryActionTicks
               + " "
               + VehicleEntryDebug.pathState(this)
         );
      }

      this.vehicleEntryActionTicks = 0;
      this.vehicleEntryHeartbeatTicks = 0;
      this.vehicleEntryTarget = null;
      this.vehicleEntrySeat = -1;
      this.vehicleEntryApproachSeat = -1;
      NavMover.clear(this.blackboard, "vehicleEntry");
      this.clearManualMovementClamp();
   }

   public boolean setVehicleEntryApproachSeat(Object var1, int var2) {
      if (this.isVehicleEntryActionActive() && this.vehicleEntryTarget == var1 && var2 >= -2) {
         if (this.vehicleEntryApproachSeat != var2) {
            this.vehicleEntryApproachSeat = var2;
            NavMover.clear(this.blackboard, "vehicleEntry");
         }

         return true;
      } else {
         return false;
      }
   }

   public void finishVehicleEntryAction() {
      Object var1 = this.vehicleEntryTarget;
      boolean var2 = var1 != null && VehicleAccess.getCurrentVehicle(this) == var1;
      VehicleEntryDebug.log(
         "IsoNPC",
         "finishVehicleEntryAction fromLua npc="
            + VehicleEntryDebug.character(this)
            + " entered="
            + var2
            + " target="
            + VehicleEntryDebug.vehicle(var1)
            + " seat="
            + this.vehicleEntrySeat
            + " "
            + VehicleEntryDebug.pathState(this)
      );
      this.finishVehicleEntryOrder(var2);
   }

   public boolean isVehicleEntryActionActive() {
      return this.vehicleEntryActionTicks > 0 && this.vehicleEntryTarget != null;
   }

   private boolean tickVehicleEntryAction() {
      if (!this.isVehicleEntryActionActive()) {
         return false;
      } else {
         Object var1 = this.vehicleEntryTarget;
         if (!this.isDead() && var1 != null) {
            if (VehicleAccess.getCurrentVehicle(this) == var1) {
               if (this.vehicleEntryActionTicks % 30 == 0) {
                  VehicleEntryDebug.log(
                     "IsoNPC",
                     "tickVehicleEntryAction attachedAwaitingOnEnter npc="
                        + VehicleEntryDebug.character(this)
                        + " target="
                        + VehicleEntryDebug.vehicle(var1)
                        + " seat="
                        + this.vehicleEntrySeat
                        + " ticksLeft="
                        + this.vehicleEntryActionTicks
                  );
               }

               this.clearVehicleEntryMovement();
               this.vehicleEntryActionTicks--;
               if (this.vehicleEntryActionTicks <= 0) {
                  VehicleEntryDebug.log(
                     "IsoNPC",
                     "tickVehicleEntryAction attached timeout npc="
                        + VehicleEntryDebug.character(this)
                        + " target="
                        + VehicleEntryDebug.vehicle(var1)
                        + " seat="
                        + this.vehicleEntrySeat
                  );
                  this.finishVehicleEntryOrder(true);
                  return false;
               } else {
                  return true;
               }
            } else {
               if (++this.vehicleEntryHeartbeatTicks % 120 == 0) {
                  VehicleEntryDebug.log(
                     "IsoNPC",
                     "tickVehicleEntryAction active npc="
                        + VehicleEntryDebug.character(this)
                        + " target="
                        + VehicleEntryDebug.vehicle(var1)
                        + " seat="
                        + this.vehicleEntrySeat
                        + " ticksLeft="
                        + this.vehicleEntryActionTicks
                        + " "
                        + VehicleEntryDebug.pathState(this)
                  );
               }

               if (VehicleAccess.hasTimedActions(this)) {
                  this.updateVehicleEntryPathMovement(var1);
               } else {
                  this.updateVehicleEntryApproachMovement(var1);
               }

               return true;
            }
         } else {
            VehicleEntryDebug.log(
               "IsoNPC",
               "tickVehicleEntryAction abort deadOrNoTarget npc="
                  + VehicleEntryDebug.character(this)
                  + " target="
                  + VehicleEntryDebug.vehicle(var1)
                  + " seat="
                  + this.vehicleEntrySeat
            );
            this.finishVehicleEntryOrder(false);
            return false;
         }
      }
   }

   boolean tickVehicleEntryActionFromPlayerAI() {
      return this.tickVehicleEntryAction();
   }

   public void clearTimedActionPathMovement() {
      this.clearVehicleEntryMovement();
      this.clearManualMovementClamp();
   }

   public boolean driveFurnitureTimedActionPath() {
      try {
         PathFindBehavior2 var1 = this.getPathFindBehavior2();
         if (var1 == null || !var1.isGoalSitOnFurniture() || var1.getIsCancelled()) {
            return false;
         } else if (!this.isSittingOnFurniture() && !this.isSitOnGround() && !this.isCurrentActionPathfinding() && !var1.isMovingUsingPathFind()) {
            long var9 = System.currentTimeMillis();
            if (this.furnitureRouteIdleSinceMs == 0L) {
               this.furnitureRouteIdleSinceMs = var9;
            }

            if (var9 - this.furnitureRouteIdleSinceMs < 1500L) {
               this.clearVehicleEntryMovement();
               this.clearManualMovementClamp();
               return true;
            } else {
               PathfindingDebug.cancelProbe(this, "furniture-route-stale");
               PathfindingDebug.event("furniture-route-stale", this, "goal=sit-on-furniture state=standing actionPath=false; canceling vanilla PFB2 goal");

               try {
                  var1.cancel();
               } catch (Throwable var7) {
               }

               try {
                  var1.reset();
               } catch (Throwable var6) {
               }

               try {
                  this.setPath2(null);
               } catch (Throwable var5) {
               }

               this.furnitureRouteIdleSinceMs = 0L;
               this.clearVehicleEntryMovement();
               this.clearManualMovementClamp();
               return false;
            }
         } else {
            this.furnitureRouteIdleSinceMs = 0L;
            if (!var1.pathNextIsSet) {
               if (PathfindingDebug.isEnabled(this)) {
                  PathfindingDebug.heartbeat("furniture", this, "goal=sit-on-furniture waiting-for-next-waypoint");
               }

               this.clearVehicleEntryMovement();
               this.clearManualMovementClamp();
               return true;
            } else {
               float var2 = var1.pathNextX;
               float var3 = var1.pathNextY;
               Vector2 var4 = this.scratchMoveDir;
               var4.x = var2 - this.getX();
               var4.y = var3 - this.getY();
               if (var4.x * var4.x + var4.y * var4.y <= 0.0025F) {
                  if (PathfindingDebug.isEnabled(this)) {
                     PathfindingDebug.heartbeat("furniture", this, "goal=sit-on-furniture at-waypoint=" + var2 + "," + var3);
                  }

                  this.clearVehicleEntryMovement();
                  this.clearManualMovementClamp();
                  return true;
               } else {
                  this.clearManualMovementClamp();
                  this.primeFurnitureTimedActionPathMovement(var4);
                  return true;
               }
            }
         }
      } catch (Throwable var8) {
         this.clearVehicleEntryMovement();
         this.clearManualMovementClamp();
         return false;
      }
   }

   private void updateVehicleEntryPathMovement(Object var1) {
      try {
         PathFindBehavior2 var2 = this.getPathFindBehavior2();
         if (var2 == null || !var2.isGoalVehicleSeat() || var2.getIsCancelled() || !var2.pathNextIsSet) {
            this.clearVehicleEntryMovement();
            this.clearManualMovementClamp();
            return;
         }

         if (!NPCMovementUtil.followPathNext(this)) {
            this.clearVehicleEntryMovement();
            this.clearManualMovementClamp();
         }
      } catch (Throwable var3) {
         this.clearVehicleEntryMovement();
         this.clearManualMovementClamp();
      }
   }

   private void updateVehicleEntryApproachMovement(Object var1) {
      boolean var2 = this.vehicleEntryApproachSeat == -2;
      int var3 = this.vehicleEntryApproachSeat >= 0 ? this.vehicleEntryApproachSeat : this.vehicleEntrySeat;
      boolean var4 = Math.abs(VehicleAccess.getSpeedKmh(var1)) > 0.8F;
      Vector3f var5 = !var4 && !var2 ? VehicleAccess.getVehicleEntryStagingPosition(this, var1, var3) : VehicleAccess.getVehicleCatchupPosition(this, var1);
      if (var5 == null) {
         this.clearVehicleEntryMovement();
         this.clearManualMovementClamp();
      } else {
         float var6 = var5.x - this.getX();
         float var7 = var5.y - this.getY();
         int var8 = NavGrid.levelOf(var5.z);
         if (NavGrid.levelOf(this) == var8 && var6 * var6 + var7 * var7 <= 0.122499995F) {
            NavMover.clear(this.blackboard, "vehicleEntry");
            NPCMovementUtil.stopMovement(this, true);
         } else {
            boolean var9 = var4 || var6 * var6 + var7 * var7 > 25.0F;
            NavMover.moveToward(this, this.blackboard, "vehicleEntry", var5.x, var5.y, var8, var9);
         }
      }
   }

   private void primeFurnitureTimedActionPathMovement(Vector2 var1) {
      if (var1 != null && !(var1.x * var1.x + var1.y * var1.y <= 1.0E-6F)) {
         var1.normalize();
         this.primePathMovement(var1);
      } else {
         this.clearVehicleEntryMovement();
      }
   }

   private void primePathMovement(Vector2 var1) {
      if (this.playerMoveDir != null) {
         this.playerMoveDir.x = var1.x;
         this.playerMoveDir.y = var1.y;
      }

      this.setJustMoved(true);

      try {
         this.getForwardDirection().set(var1.x, var1.y);
         this.setDirectionAngle((float)Math.toDegrees(Math.atan2(var1.y, var1.x)));
      } catch (Exception var3) {
      }

      AIBrainPlayerControlVars var2 = this.getHumanControlVars();
      if (var2 != null) {
         var2.justMoved = true;
         var2.running = false;
         var2.aiming = false;
         var2.strafeX = 0.0F;
         var2.strafeY = 0.0F;
      }

      this.setRunning(false);
      this.setSprinting(false);
      this.setIsAiming(false);
      this.setForceRun(false);
      this.setForceSprint(false);
      PathfindingDebug.movement(this, "furniture-engine-path", var1, var1, "applied");
   }

   @Override
   protected Vector2 getDeferredMovement(Vector2 var1, boolean var2) {
      Vector2 var3 = super.getDeferredMovement(var1, var2);

      try {
         PathFindBehavior2 var4 = this.getPathFindBehavior2();
         if (!this.possessed && var4 != null && (var4.isGoalSitOnFurniture() || var4.isGoalVehicleSeat()) && !var4.getIsCancelled() && var4.pathNextIsSet) {
            clampDeferredMovement(var3, var4.pathNextX - this.getX(), var4.pathNextY - this.getY());
         }
      } catch (Throwable var6) {
      }

      if (!this.possessed && this.manualMovementClampActive && NavGrid.levelOf(this) == this.manualMovementClampZ && !CombatTactics.incapacitated(this)) {
         float var7 = this.manualMovementClampX - this.getX();
         float var5 = this.manualMovementClampY - this.getY();
         clampDeferredMovement(var3, var7, var5);
      }

      return var3;
   }

   @Override
   protected void calculateWalkSpeed() {
      super.calculateWalkSpeed();
      if (!this.possessed && NPCMoveTargets.usesLeisurePace(this.getCurrentTask())) {
         IsoGridSquare var4 = this.getCurrentSquare();
         float var2 = var4 != null && var4.getBuilding() != null ? 1.0F : 1.0F;
         float var3 = this.getVariableFloat("WalkSpeed", 1.0F);
         if (Float.isFinite(var3)) {
            this.setVariable("WalkSpeed", Math.max(0.2F, var3 * var2));
         }
      } else {
         IsoMovingObject var1 = this.blackboard != null ? this.blackboard.getFollowTarget() : null;
         if (this.possessed
            || this.blackboard == null
            || this.blackboard.getOrder() != Blackboard.OrderType.FOLLOW
            || !NPCManager.isActivePartyMember(this)
            || !PartyLinkManager.isLinkedToLeader(this, var1)
            || !NavSpeedPolicy.matchFollowerSpeed(this, var1)) {
            ;
         }
      }
   }

   public static Vector2 clampDeferredMovement(Vector2 var0, float var1, float var2) {
      if (var0 == null) {
         return null;
      } else {
         float var3 = var1 * var1 + var2 * var2;
         float var4 = var0.x * var0.x + var0.y * var0.y;
         if (Float.isFinite(var3) && Float.isFinite(var4)) {
            if (var4 > var3) {
               if (var3 <= 1.0E-6F) {
                  var0.set(0.0F, 0.0F);
               } else {
                  var0.setLength((float)Math.sqrt(var3));
               }
            }

            return var0;
         } else {
            return var0;
         }
      }
   }

   public void setManualMovementClamp(float var1, float var2, int var3) {
      if (Float.isFinite(var1) && Float.isFinite(var2)) {
         this.manualMovementClampX = var1;
         this.manualMovementClampY = var2;
         this.manualMovementClampZ = var3;
         this.manualMovementClampActive = true;
      } else {
         this.clearManualMovementClamp();
      }
   }

   public void clearManualMovementClamp() {
      this.manualMovementClampActive = false;
   }

   private void clearVehicleEntryMovement() {
      try {
         if (this.playerMoveDir != null) {
            this.playerMoveDir.x = 0.0F;
            this.playerMoveDir.y = 0.0F;
         }

         AIBrainPlayerControlVars var1 = this.getHumanControlVars();
         if (var1 != null) {
            var1.justMoved = false;
            var1.running = false;
            var1.strafeX = 0.0F;
            var1.strafeY = 0.0F;
         }
      } catch (Exception var2) {
      }
   }

   private void finishVehicleEntryOrder(boolean var1) {
      VehicleEntryDebug.log(
         "IsoNPC",
         "finishVehicleEntryOrder npc="
            + VehicleEntryDebug.character(this)
            + " entered="
            + var1
            + " target="
            + VehicleEntryDebug.vehicle(this.vehicleEntryTarget)
            + " requestedSeat="
            + this.vehicleEntrySeat
            + " currentSeat="
            + VehicleAccess.getSeat(VehicleAccess.getCurrentVehicle(this), this)
            + " "
            + VehicleEntryDebug.pathState(this)
      );
      this.clearVehicleEntryMovement();
      this.endVehicleEntryAction();
      VehicleAccess.releaseReservations(this);
      this.blackboard.clearVehicleOrder();
      if (this.blackboard.getOrder() == Blackboard.OrderType.ENTER_VEHICLE) {
         if (this.blackboard.getFollowTarget() != null) {
            this.blackboard.setOrder(Blackboard.OrderType.FOLLOW);
         } else {
            this.blackboard.setOrder(Blackboard.OrderType.STAY);
         }
      }
   }

   private void tickEquipDelay() {
      if (this.equipDelayTicks > 0) {
         this.equipDelayTicks--;
         if (this.equipDelayTicks <= 0 && this.pendingEquipItem != null) {
            this.removeAttachedItem(this.pendingEquipItem);
            this.setPrimaryHandItem(this.pendingEquipItem);
            if (this.pendingTwoHand) {
               this.setSecondaryHandItem(this.pendingEquipItem);
            } else {
               this.setSecondaryHandItem(null);
            }

            this.pendingEquipItem = null;
         }
      }
   }

   @Override
   public boolean isNpc() {
      return this.possessed ? false : super.isNpc();
   }

   @Override
   public boolean isLocalPlayer() {
      return this.possessed;
   }

   @Override
   public boolean isGhostMode() {
      return this.possessed && super.isGhostMode();
   }

   @Override
   public boolean isZombiesDontAttack() {
      return this.possessed && super.isZombiesDontAttack();
   }

   @Override
   public UpdateSchedulerSimulationLevel getMinimumSimulationLevel() {
      return UpdateSchedulerSimulationLevel.FULL;
   }

   public NPCController getCachedController() {
      return this.cachedController;
   }

   public void setCachedController(NPCController var1) {
      this.cachedController = var1;
   }

   public IsoNPC() {
      super(IsoWorld.instance.currentCell, null, 0, 0, 0);
      this.initNPCDefaults();
   }

   public IsoNPC(IsoCell var1, SurvivorDesc var2, int var3, int var4, int var5) {
      super(var1, var2, var3, var4, var5);
      if (var2 != null) {
         var2.setInstance(this);
      }

      this.initNPCDefaults();
   }

   private void initNPCDefaults() {
      this.possessed = false;
      this.setNpc(true);
      this.playerIndex = 0;
      this.setCollidable(true);
      this.setAvoidDamage(false);
      this.setUnlimitedEndurance(false);
      this.setNoDamage(false);
   }

   public void bindData(NPCData var1) {
      this.possessed = false;
      this.setNpc(true);
      this.playerIndex = 0;
      this.npcData = var1;
      this.npcId = var1.npcId;
      this.lastGibberishTask = var1.currentSafehouseTask != null ? var1.currentSafehouseTask : "IDLE";
      this.nextGibberishObservationMs = System.currentTimeMillis() + Math.floorMod(var1.npcId != null ? var1.npcId.hashCode() : 0, 2000);
      this.syncSurvivalTimeToData();
      this.setHoursSurvived(var1.hoursSurvived);
      this.setUsername(var1.displayName);
      if (this.getDescriptor() == null) {
         this.setDescriptor(SurvivorFactory.CreateSurvivor());
      }

      if (this.getDescriptor() != null && var1.displayName != null) {
         String[] var2 = var1.displayName.split(" ", 2);
         if (var2.length > 0) {
            this.getDescriptor().setForename(var2[0]);
         }

         if (var2.length > 1) {
            this.getDescriptor().setSurname(var2[1]);
         } else {
            this.getDescriptor().setSurname("");
         }
      }

      this.setFemale(var1.isFemale);
      if (this.getDescriptor() != null) {
         this.getDescriptor().setVoicePrefix(var1.isFemale ? "VoiceFemale" : "VoiceMale");
      }
   }

   public void syncToData() {
      if (this.npcData != null) {
         this.syncSurvivalTimeToData();
         NPCPositionGuard.record(this.npcData, this.getX(), this.getY(), this.getZ());
         this.npcData.health = this.getHealth();
         NPCTask var1 = this.findMoveToIntent();
         if (var1 != null && NPCPositionGuard.isUsable(var1.targetX, var1.targetY)) {
            this.npcData.hasMetaTarget = true;
            this.npcData.metaTargetX = var1.targetX;
            this.npcData.metaTargetY = var1.targetY;
         } else {
            this.npcData.hasMetaTarget = false;
         }

         this.npcData.classification = this.blackboard.getClassification() != null
            ? this.blackboard.getClassification().name()
            : NPCClassification.INDEPENDENT.name();
         if (this.npcData.assignment == null || this.npcData.assignment.isEmpty()) {
            this.npcData.assignment = NPCAssignment.fromString(null, this.blackboard.getClassification()).name();
         }

         this.npcData.order = this.persistentOrderForSave().name();
         this.npcData.guardX = this.blackboard.getGuardX();
         this.npcData.guardY = this.blackboard.getGuardY();
         this.npcData.guardZ = this.blackboard.getGuardZ();
         this.npcData.roe = RulesOfEngagement.normalize(this.blackboard.getString("roe", "mixed"));
         this.npcData.stance = CombatStance.get(this, this.blackboard);
         this.npcData.safehouseJob = SafehouseJob.normalizeId(this.npcData.safehouseJob);
         if (this.npcData.currentSafehouseTask == null || this.npcData.currentSafehouseTask.isEmpty()) {
            this.npcData.currentSafehouseTask = "IDLE";
         }

         this.npcData.followTargetNpcId = null;
         this.npcData.followPlayerIndex = -1;
         IsoMovingObject var2 = this.blackboard.getFollowTarget();
         if (var2 instanceof IsoNPC) {
            this.npcData.followTargetNpcId = ((IsoNPC)var2).getNPCId();
         } else if (var2 instanceof IsoPlayer && IsoPlayer.players != null) {
            for (int var3 = 0; var3 < IsoPlayer.players.length; var3++) {
               if (IsoPlayer.players[var3] == var2) {
                  this.npcData.followPlayerIndex = var3;
                  break;
               }
            }
         }

         SafehouseSleepSystem.captureForSave(this, this.npcData);
      }
   }

   private void syncSurvivalTimeToData() {
      if (this.npcData != null && !this.npcData.isDead) {
         try {
            GameTime var1 = GameTime.getInstance();
            if (var1 == null) {
               return;
            }

            this.npcData.updateSurvivalTime(var1.getWorldAgeHours());
            this.setHoursSurvived(this.npcData.hoursSurvived);
         } catch (Throwable var2) {
         }
      }
   }

   private Blackboard.OrderType persistentOrderForSave() {
      Blackboard.OrderType var1 = this.blackboard.getOrder();
      if (var1 != Blackboard.OrderType.ENTER_VEHICLE && var1 != Blackboard.OrderType.EXIT_VEHICLE) {
         return var1 != null ? var1 : Blackboard.OrderType.NONE;
      } else {
         Object var2 = this.blackboard.get("vehicle.returnOrder");
         return var2 != Blackboard.OrderType.FOLLOW && var2 != Blackboard.OrderType.GUARD && var2 != Blackboard.OrderType.STAY
            ? Blackboard.OrderType.NONE
            : (Blackboard.OrderType)var2;
      }
   }

   private NPCTask findMoveToIntent() {
      NPCTask var1 = this.getCurrentTask();
      if (this.isActiveMoveTask(var1)) {
         return var1;
      } else {
         for (NPCTask var3 : this.taskRunner.getTaskQueue()) {
            if (this.isActiveMoveTask(var3)) {
               return var3;
            }
         }

         for (NPCTask var5 : this.taskQueue) {
            if (this.isActiveMoveTask(var5)) {
               return var5;
            }
         }

         return null;
      }
   }

   private boolean isActiveMoveTask(NPCTask var1) {
      return var1 != null && var1.isActive() && ("MoveTo".equals(var1.type) || "MoveToSmart".equals(var1.type));
   }

   public boolean isBehavesLikeZombie() {
      return false;
   }

   public boolean isHostileTo(IsoGameCharacter var1) {
      return var1 instanceof IsoPlayer && !((IsoPlayer)var1).isNpc();
   }

   public void unbindData() {
      this.syncToData();
      this.npcData = null;
      this.npcId = null;
      this.lastGibberishTask = "IDLE";
      this.nextGibberishObservationMs = 0L;
   }

   public NPCData getNPCData() {
      return this.npcData;
   }

   public String getNPCId() {
      return this.npcId;
   }

   public Blackboard getBlackboard() {
      return this.blackboard;
   }

   public void setBehaviorTree(BehaviorNode var1) {
      this.behaviorTree = var1;
   }

   public BehaviorNode getBehaviorTree() {
      return this.behaviorTree;
   }

   public void setClassification(NPCClassification var1) {
      this.blackboard.setClassification(var1);
   }

   public NPCClassification getClassification() {
      return this.blackboard.getClassification();
   }

   public AIBrainPlayerControlVars getHumanControlVars() {
      try {
         AIComponent var1 = this.getECSComponent(AIComponent.class);
         if (var1 != null) {
            return var1.getHumanControlVars();
         }
      } catch (Exception var2) {
      }

      return null;
   }

   public AIBrainPlayerControlVars vars() {
      AIBrainPlayerControlVars var1 = this.getHumanControlVars();
      return var1 != null ? var1 : FALLBACK_VARS;
   }

   public void manualMovement(Vector2 var1) {
      if (var1.x == 0.0F && var1.y == 0.0F) {
         this.stopMovement();
      } else {
         try {
            Vector2 var2 = PlayerAvoidanceSteering.adjust(this, var1);
            if (var2 == null || var2.x * var2.x + var2.y * var2.y <= 1.0E-6F) {
               this.stopMovement();
               return;
            }

            Vector2 var3 = this.scratchMoveDir;
            var3.x = var2.x;
            var3.y = var2.y;
            PathfindingDebug.cancelProbe(this, "IsoNPC.manualMovement");
            PathFindBehavior2 var4 = this.getPathFindBehavior2();
            if (var4 != null) {
               var4.cancel();
            }

            this.setPath2(null);
            this.playerMoveDir.x = var3.x;
            this.playerMoveDir.y = var3.y;
            this.setJustMoved(true);
            AIBrainPlayerControlVars var5 = this.getHumanControlVars();
            if (var5 != null) {
               var5.justMoved = true;
               float var6 = var3.x;
               float var7 = -var3.y;
               float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
               if (var8 > 0.001F) {
                  var6 /= var8;
                  var7 /= var8;
               }

               float var9 = 0.0F;

               try {
                  var9 = this.legsSprite.modelSlot.model.animPlayer.getRenderedAngle();
               } catch (Exception var12) {
                  var9 = this.getDirectionAngleRadians();
               }

               if (var9 > (float) (Math.PI * 2)) {
                  var9 -= (float) (Math.PI * 2);
               }

               if (var9 < 0.0F) {
                  var9 += (float) (Math.PI * 2);
               }

               float var10 = (float)Math.cos(var9);
               float var11 = (float)Math.sin(var9);
               var5.strafeX = var6 * var10 - var7 * var11;
               var5.strafeY = var6 * var11 + var7 * var10;
            }

            this.getBlackboard().set("combat.lastMoveDir", new Vector2(var3.x, var3.y));
         } catch (Exception var13) {
         }
      }
   }

   public void enterCombatStance() {
      AIBrainPlayerControlVars var1 = this.getHumanControlVars();
      if (var1 != null) {
         var1.aiming = true;
      }

      this.setIsAiming(true);
      this.isCharging = true;

      try {
         String var2 = WeaponType.getWeaponType(this).getType();
         this.setVariable("Weapon", var2);
         this.setVariable("Weapon", var2);
      } catch (Exception var4) {
      }

      try {
         CombatManager.getInstance().calculateAttackVars(this);
         CombatManager.getInstance().calculateHitInfoList(this);
         this.updateHasTargetFlag();
      } catch (Exception var3) {
      }
   }

   public void exitCombatStance() {
      AIBrainPlayerControlVars var1 = this.getHumanControlVars();
      if (var1 != null) {
         var1.aiming = false;
      }

      this.setIsAiming(false);
      this.isCharging = false;
      this.setInitiateAttack(false);
   }

   public void stopMovement() {
      try {
         PathfindingDebug.cancelProbe(this, "IsoNPC.stopMovement");
         PathFindBehavior2 var1 = this.getPathFindBehavior2();
         if (var1 != null) {
            var1.cancel();
         }

         this.setPath2(null);
         this.playerMoveDir.x = 0.0F;
         this.playerMoveDir.y = 0.0F;
         this.getBlackboard().set("combat.lastMoveDir", new Vector2(0.0F, 0.0F));
         AIBrainPlayerControlVars var2 = this.getHumanControlVars();
         if (var2 != null) {
            var2.justMoved = false;
            var2.running = false;
            var2.strafeX = 0.0F;
            var2.strafeY = 0.0F;
         }
      } catch (Exception var3) {
      }
   }

   private void writeDelta(float var1, float var2) {
      try {
         if (fDeltaX != null) {
            fDeltaX.setFloat(this, var1);
         }

         if (fDeltaY != null) {
            fDeltaY.setFloat(this, var2);
         }
      } catch (Exception var4) {
      }
   }

   public void setOrderFollow(IsoMovingObject var1) {
      this.setOrderFollow(var1, false);
   }

   public void setOrderFollow(IsoMovingObject var1, boolean var2) {
      if (var1 != this) {
         PathfindingDebug.event(
            "order-follow",
            this,
            "target="
               + (var1 == null ? "null" : var1.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(var1)))
               + " beforeTask="
               + this.taskRunnerState()
         );
         VehicleEntryDebug.log(
            "Order",
            "setOrderFollow npc="
               + VehicleEntryDebug.character(this)
               + " target="
               + VehicleEntryDebug.character(var1)
               + " cause="
               + VehicleEntryDebug.callSite()
               + " "
               + VehicleEntryDebug.pathState(this)
         );
         NPCVehicleDriver.stopDriving(this);
         this.endVehicleEntryAction();
         if (!var2) {
            VehicleAccess.clearTimedActions(this);
         }

         VehicleAccess.releaseReservations(this);
         this.setRosterState(NPCAssignment.ACTIVE_PARTY, NPCClassification.COMPANION);
         this.blackboard.setClassification(NPCClassification.COMPANION);
         this.blackboard.setOrder(Blackboard.OrderType.FOLLOW);
         this.blackboard.setFollowTarget(var1);
         this.blackboard.clearVehicleOrder();
         if (this.npcData != null) {
            this.npcData.currentSafehouseTask = "IN_PARTY";
         }

         this.cancelAllTasks();
         PathfindingDebug.event(
            "order-follow-applied", this, "target=" + (var1 == null ? "null" : var1.getClass().getSimpleName()) + " afterTask=" + this.taskRunnerState()
         );
      }
   }

   public void setOrderGuard() {
      NPCVehicleDriver.stopDriving(this);
      this.endVehicleEntryAction();
      VehicleAccess.clearTimedActions(this);
      VehicleAccess.releaseReservations(this);
      boolean var1 = NPCManager.isBaseResident(this);
      if (!var1) {
         this.setRosterState(NPCAssignment.ACTIVE_PARTY, NPCClassification.COMPANION);
      }

      this.blackboard.setClassification(var1 ? NPCClassification.FACTION : NPCClassification.COMPANION);
      this.blackboard.setOrder(Blackboard.OrderType.GUARD);
      this.blackboard.setGuardPosition(this.getX(), this.getY(), this.getZ());
      this.blackboard.setFollowTarget(null);
      this.blackboard.clearVehicleOrder();
      this.cancelAllTasks();
      SafehouseGuardJob.prioritizeIssuedFirearm(this);
   }

   public void setOrderStay() {
      VehicleEntryDebug.log(
         "Order", "setOrderStay npc=" + VehicleEntryDebug.character(this) + " cause=" + VehicleEntryDebug.callSite() + " " + VehicleEntryDebug.pathState(this)
      );
      NPCVehicleDriver.stopDriving(this);
      this.endVehicleEntryAction();
      VehicleAccess.clearTimedActions(this);
      VehicleAccess.releaseReservations(this);
      boolean var1 = NPCManager.isBaseResident(this);
      if (!var1) {
         this.setRosterState(NPCAssignment.ACTIVE_PARTY, NPCClassification.COMPANION);
      }

      this.blackboard.setClassification(var1 ? NPCClassification.FACTION : NPCClassification.COMPANION);
      this.blackboard.setOrder(Blackboard.OrderType.STAY);
      this.blackboard.setFollowTarget(null);
      this.blackboard.clearVehicleOrder();
      this.cancelAllTasks();
   }

   public void setOrderEnterVehicle(Object var1, int var2) {
      VehicleEntryDebug.log(
         "IsoNPC",
         "setOrderEnterVehicle requested npc="
            + VehicleEntryDebug.character(this)
            + " vehicle="
            + VehicleEntryDebug.vehicle(var1)
            + " seat="
            + var2
            + " order="
            + this.blackboard.getOrder()
            + " cause="
            + VehicleEntryDebug.callSite()
            + " "
            + VehicleEntryDebug.pathState(this)
      );
      NPCVehicleDriver.stopDriving(this);
      VehicleAccess.clearTimedActions(this);
      VehicleAccess.cancelPath(this);
      VehicleAccess.releaseReservations(this);
      if (var1 == null || var2 < 0) {
         VehicleEntryDebug.log(
            "IsoNPC", "setOrderEnterVehicle invalid npc=" + VehicleEntryDebug.character(this) + " vehicle=" + VehicleEntryDebug.vehicle(var1) + " seat=" + var2
         );
         this.endVehicleEntryAction();
         this.blackboard.clearVehicleOrder();
         if (this.blackboard.getOrder() == Blackboard.OrderType.ENTER_VEHICLE) {
            this.blackboard.setOrder(Blackboard.OrderType.STAY);
         }

         this.cancelAllTasks();
      } else if (!VehicleAccess.reserveFinalSeat(this, var1, var2)) {
         VehicleEntryDebug.log(
            "IsoNPC",
            "setOrderEnterVehicle seat reservation failed npc="
               + VehicleEntryDebug.character(this)
               + " vehicle="
               + VehicleEntryDebug.vehicle(var1)
               + " seat="
               + var2
         );
         this.endVehicleEntryAction();
      } else {
         this.setRosterState(NPCAssignment.ACTIVE_PARTY, NPCClassification.COMPANION);
         this.blackboard.setClassification(NPCClassification.COMPANION);
         if (this.blackboard.getOrder() != Blackboard.OrderType.ENTER_VEHICLE) {
            this.blackboard.set("vehicle.returnOrder", this.blackboard.getOrder());
         }

         this.blackboard.setOrder(Blackboard.OrderType.ENTER_VEHICLE);
         this.blackboard.setVehicleOrder(var1, var2);
         this.cancelAllTasks();
         this.beginVehicleEntryAction(var1, var2);
         if (!VehicleAccess.requestVehicleEntry(this, var1, var2)) {
            VehicleEntryDebug.log(
               "IsoNPC",
               "setOrderEnterVehicle requestVehicleEntry failed npc="
                  + VehicleEntryDebug.character(this)
                  + " vehicle="
                  + VehicleEntryDebug.vehicle(var1)
                  + " seat="
                  + var2
            );
            this.finishVehicleEntryOrder(false);
         } else {
            VehicleEntryDebug.log(
               "IsoNPC",
               "setOrderEnterVehicle requestVehicleEntry ok npc="
                  + VehicleEntryDebug.character(this)
                  + " vehicle="
                  + VehicleEntryDebug.vehicle(var1)
                  + " seat="
                  + var2
                  + " "
                  + VehicleEntryDebug.pathState(this)
            );
         }
      }
   }

   public void setOrderExitVehicle() {
      VehicleEntryDebug.log(
         "Order",
         "setOrderExitVehicle npc=" + VehicleEntryDebug.character(this) + " cause=" + VehicleEntryDebug.callSite() + " " + VehicleEntryDebug.pathState(this)
      );
      NPCVehicleDriver.stopDriving(this);
      this.endVehicleEntryAction();
      VehicleAccess.clearTimedActions(this);
      VehicleAccess.releaseReservations(this);
      Blackboard.OrderType var1 = this.blackboard.getOrder();
      boolean var2 = var1 == Blackboard.OrderType.FOLLOW || this.blackboard.get("vehicle.returnOrder") == Blackboard.OrderType.FOLLOW;
      if (var2 && this.blackboard.getFollowTarget() != null) {
         this.blackboard.set("vehicle.returnOrder", Blackboard.OrderType.FOLLOW);
      }

      this.setRosterState(NPCAssignment.ACTIVE_PARTY, NPCClassification.COMPANION);
      this.blackboard.setClassification(NPCClassification.COMPANION);
      this.blackboard.setOrder(Blackboard.OrderType.EXIT_VEHICLE);
      if (!var2) {
         this.blackboard.setFollowTarget(null);
      }

      this.blackboard.setVehicleOrder(this.getVehicle(), -1);
      this.cancelAllTasks();
   }

   public void clearOrder() {
      NPCVehicleDriver.stopDriving(this);
      this.endVehicleEntryAction();
      VehicleAccess.clearTimedActions(this);
      VehicleAccess.releaseReservations(this);
      this.setRosterState(NPCAssignment.WORLD, NPCClassification.INDEPENDENT);
      this.blackboard.setClassification(NPCClassification.INDEPENDENT);
      this.blackboard.setOrder(Blackboard.OrderType.NONE);
      this.blackboard.setFollowTarget(null);
      this.blackboard.clearVehicleOrder();
      if (this.npcData != null) {
         this.npcData.safehouseJob = SafehouseJob.NONE.name();
         this.npcData.safehouseJobEnabled = true;
         this.npcData.currentSafehouseTask = "IDLE";
      }

      this.cancelAllTasks();
   }

   public void setBaseResidentGuard() {
      this.setBaseResidentJob(SafehouseJob.GUARD.name());
   }

   public void setBaseResidentIdle() {
      this.setBaseResidentJob(SafehouseJob.NONE.name());
   }

   public void setBaseResidentJob(String var1) {
      SafehouseSocialSystem.preemptForPrimaryWork(this);
      SafehouseJob var2 = SafehouseJob.fromString(var1);
      if (this.npcData != null) {
         if (var2 == SafehouseJob.GUARD && !this.npcData.getGuardJobConfig().hasGuardPost()) {
            this.npcData.getGuardJobConfig().ensureGuardPostAt(this.getX(), this.getY(), this.getZ());
            this.npcData.guardX = this.getX();
            this.npcData.guardY = this.getY();
            this.npcData.guardZ = this.getZ();
         }

         this.npcData.safehouseJob = var2.name();
         this.npcData.safehouseJobEnabled = true;
         this.npcData.currentSafehouseTask = "IDLE";
      }

      this.applyBaseResidentState(var2 == SafehouseJob.GUARD ? Blackboard.OrderType.GUARD : Blackboard.OrderType.NONE);
      if (var2 != SafehouseJob.LUMBERJACK) {
         SafehouseLumberjackJob.requestJobChangeCleanup(this);
      }

      if (var2 != SafehouseJob.FARMER) {
         SafehouseFarmCareJob.requestJobChangeCleanup(this);
         SafehouseFarmProductionJob.requestJobChangeCleanup(this);
         SafehouseFarmerJob.requestJobChangeCleanup(this);
      }

      if (var2 != SafehouseJob.HAULER) {
         SafehouseHaulerJob.cancel(this, true);
      }

      if (var2 != SafehouseJob.NONE) {
         SafehouseSleepSystem.wakeForAssignedWork(this);
      }

      if (var2 == SafehouseJob.GUARD) {
         SafehouseGuardJob.prioritizeIssuedFirearm(this);
      }
   }

   private void applyBaseResidentState(Blackboard.OrderType var1) {
      NPCVehicleDriver.stopDriving(this);
      this.endVehicleEntryAction();
      VehicleAccess.clearTimedActions(this);
      VehicleAccess.releaseReservations(this);
      this.setRosterState(NPCAssignment.BASE_RESIDENT, NPCClassification.FACTION);
      this.blackboard.setClassification(NPCClassification.FACTION);
      this.blackboard.setOrder(var1 != null ? var1 : Blackboard.OrderType.NONE);
      if (var1 == Blackboard.OrderType.GUARD) {
         this.blackboard.setGuardPosition(this.getX(), this.getY(), this.getZ());
      }

      this.blackboard.setFollowTarget(null);
      this.blackboard.clearVehicleOrder();
      this.cancelAllTasks();
      this.stopMovement();
      this.exitCombatStance();
   }

   private void setRosterState(NPCAssignment var1, NPCClassification var2) {
      if (this.npcData != null) {
         NPCDirectOrderController.interruptForRosterChange(this);
         PartyCommandCoordinator.cancel(this, true);
         SafehouseWorkRestController.cancel(this, true);
         SafehouseSocialSystem.cancel(this);
         SafehouseLeisureSystem.cancelAndRecover(this);
         if (var1 != NPCAssignment.BASE_RESIDENT) {
            SafehouseHaulerJob.cancel(this, true);
            SafehouseLumberjackJob.requestJobChangeCleanup(this);
            SafehouseFarmCareJob.requestJobChangeCleanup(this);
            SafehouseFarmProductionJob.requestJobChangeCleanup(this);
            SafehouseFarmerJob.requestJobChangeCleanup(this);
            SafehouseSleepSystem.release(this);
            SafehouseGuardJob.cancelRuntime(this);
            this.setBlockMovement(false);
            this.setIgnoreMovement(false);
            this.blockTurning = false;
         }

         VehicleAccess.cancelPath(this);
         this.clearTimedActionPathMovement();
         this.npcData.assignment = var1 != null ? var1.name() : NPCAssignment.WORLD.name();
         this.npcData.classification = var2 != null ? var2.name() : NPCClassification.INDEPENDENT.name();
         if (var1 != NPCAssignment.ACTIVE_PARTY && var1 != NPCAssignment.BASE_RESIDENT) {
            this.npcData.factionId = null;
         } else {
            this.npcData.factionId = "PLAYER";
         }
      }
   }

   public void cancelAllTasks() {
      PathfindingDebug.event("task-cancel-all", this, this.taskRunnerState());
      this.taskRunner.reset(this);
      this.clearTasks();
      this.btEvalTimer = 2.0F;
   }

   public void attachModule(INPCModule var1) {
      String var2 = var1.getModuleId();
      if (this.modules.containsKey(var2)) {
         DebugLog.log("[NPCFW] Warning: replacing existing module '" + var2 + "' on " + this.npcId);
         this.modules.get(var2).onDetach(this);
      }

      this.modules.put(var2, var1);
      var1.onAttach(this);
   }

   public INPCModule detachModule(String var1) {
      INPCModule var2 = this.modules.remove(var1);
      if (var2 != null) {
         var2.onDetach(this);
      }

      return var2;
   }

   public INPCModule getModule(String var1) {
      return this.modules.get(var1);
   }

   public boolean hasModule(String var1) {
      return this.modules.containsKey(var1);
   }

   public void addTask(NPCTask var1) {
      if (this.taskQueue.size() >= 32) {
         DebugLog.log("[NPCFW] Task queue full for " + this.npcId + ", dropping oldest");
         this.taskQueue.removeFirst();
      }

      this.taskQueue.addLast(var1);
   }

   public void addTaskFirst(NPCTask var1) {
      if (this.taskQueue.size() >= 32) {
         DebugLog.log("[NPCFW] Task queue full for " + this.npcId + ", dropping oldest");
         this.taskQueue.removeLast();
      }

      this.taskQueue.addFirst(var1);
   }

   public NPCTask getCurrentTask() {
      NPCTask var1 = this.taskRunner.getActiveTask();
      return var1 != null ? var1 : this.currentTask;
   }

   public NPCTaskRunner getTaskRunner() {
      return this.taskRunner;
   }

   public void clearTasks() {
      this.taskRunner.cancelActive(this);
      if (this.currentTask != null) {
         this.currentTask.cancel();
         this.currentTask = null;
      }

      for (NPCTask var2 : this.taskQueue) {
         var2.cancel();
      }

      this.taskQueue.clear();
   }

   public LinkedList<NPCTask> getTaskQueue() {
      return this.taskQueue;
   }

   private void processTaskQueue() {
      if (this.currentTask != null && this.currentTask.isDone()) {
         this.currentTask = null;
      }

      if (this.currentTask == null && !this.taskQueue.isEmpty()) {
         this.currentTask = this.taskQueue.removeFirst();
         this.currentTask.start();
      }
   }

   private float estimateDelta() {
      try {
         return boundedAIDelta(GameTime.instance.getMultipliedSecondsSinceLastUpdate());
      } catch (Exception var2) {
         return 0.016666668F;
      }
   }

   public static float boundedAIDelta(float var0) {
      return Float.isFinite(var0) && !(var0 <= 0.0F) ? Math.min(var0, 0.25F) : 0.016666668F;
   }

   private float calmThreatScanReset() {
      int var1 = Math.floorMod(this.npcId != null ? this.npcId.hashCode() : 0, 4);
      return -var1 * 0.015F;
   }

   @Override
   public boolean isWeaponReady() {
      return true;
   }

   @Override
   public float getLookAngleRadians() {
      return this.possessed ? super.getLookAngleRadians() : this.getDirectionAngleRadians();
   }

   @Override
   public boolean isJustMoved() {
      return this.playerMoveDir.x == 0.0F && this.playerMoveDir.y == 0.0F ? super.isJustMoved() : true;
   }

   @Override
   public float getCorpseSicknessDefense(float var1, boolean var2) {
      return !this.possessed && this.npcData != null && SafehouseJob.fromString(this.npcData.safehouseJob) == SafehouseJob.HAULER
         ? 100.0F
         : super.getCorpseSicknessDefense(var1, var2);
   }

   @Override
   public void update() {
      if (!this.updateInProgress) {
         this.updateInProgress = true;
         this.physicalUpdateHeartbeat++;
         this.lastPhysicalUpdateMs = System.currentTimeMillis();

         try {
            this.tickEquipDelay();
            if (!this.possessed) {
               this.setUnlimitedEndurance(
                  this.isDraggingCorpse() && this.npcData != null && SafehouseJob.fromString(this.npcData.safehouseJob) == SafehouseJob.HAULER
               );
            }

            boolean var1 = npcFatigueRate != 1.0 || npcHungerRate != 1.0 || npcThirstRate != 1.0;
            Stats var2 = var1 ? this.getStats() : null;
            float var3 = var1 ? var2.get(CharacterStat.FATIGUE) : 0.0F;
            float var4 = var1 ? var2.get(CharacterStat.HUNGER) : 0.0F;
            float var5 = var1 ? var2.get(CharacterStat.THIRST) : 0.0F;
            super.update();
            if (var1) {
               applyNeedRate(var2, CharacterStat.FATIGUE, var3, npcFatigueRate);
               applyNeedRate(var2, CharacterStat.HUNGER, var4, npcHungerRate);
               applyNeedRate(var2, CharacterStat.THIRST, var5, npcThirstRate);
            }

            if (!this.possessed && this.isNpc() && this.isJustMoved() && NPCTraitCompatibility.needsPlayerMoveEvent(this)) {
               NPCTraitCompatibility.runMoreTraitsPlayerMove(this);
            }

            NPCTraitCompatibility.runSomewhatTraitsUpdate(this);
            this.syncSurvivalTimeToData();
            NavInteract.tickDoorDiscipline(this);
            if (this.npcData != null) {
               NPCPositionGuard.record(this.npcData, this.getX(), this.getY(), this.getZ());
            }
         } finally {
            this.updateInProgress = false;
         }
      }
   }

   private void recoverFrozenPhysicalBody() {
      if (this.physicalUpdateHeartbeat != this.observedPhysicalUpdateHeartbeat) {
         this.observedPhysicalUpdateHeartbeat = this.physicalUpdateHeartbeat;
         this.missedPhysicalUpdateTicks = 0;
      } else {
         boolean var1 = VehicleAccess.getCurrentVehicle(this) != null;
         if ((var1 || this.playerMoveDir.x != 0.0F || this.playerMoveDir.y != 0.0F) && !this.isDead() && !VehicleAccess.isVehicleTransitionActive(this)) {
            long var2 = System.currentTimeMillis();
            if (++this.missedPhysicalUpdateTicks >= 45 && var2 - this.lastPhysicalUpdateMs >= 1200L && var2 >= this.nextPhysicalUpdateRepairMs) {
               this.nextPhysicalUpdateRepairMs = var2 + 2000L;
               if (NPCManager.getInstance().ensureWorldReady(this, false)) {
                  DebugLog.log("[NPCFW] Repaired frozen physical NPC body: " + this.getNPCId());
                  this.missedPhysicalUpdateTicks = 0;
               }
            }
         } else {
            this.missedPhysicalUpdateTicks = 0;
         }
      }
   }

   private void resetPhysicalUpdateWatchdog() {
      this.observedPhysicalUpdateHeartbeat = this.physicalUpdateHeartbeat;
      this.missedPhysicalUpdateTicks = 0;
   }

   private boolean escapeSolidTile() {
      if (VehicleAccess.getCurrentVehicle(this) == null && !VehicleAccess.isVehicleTransitionActive(this)) {
         IsoGridSquare var1 = this.getCurrentSquare();
         if (var1 == null) {
            this.clearInvalidTileEscape();
            return false;
         } else {
            try {
               PathFindBehavior2 var2 = this.getPathFindBehavior2();
               boolean var3 = var2 != null
                  && var2.isGoalSitOnFurniture()
                  && (!var2.getIsCancelled() && this.isCurrentActionPathfinding() || this.hasTimedActions());
               if (this.isAsleep()
                  || this.isSittingOnFurniture()
                  || this.isSitOnGround()
                  || SafehouseSleepAnimationController.isActive(this)
                  || NPCMovementUtil.isClimbing(this)
                  || var3) {
                  this.clearInvalidTileEscape();
                  return false;
               }
            } catch (Throwable var11) {
            }

            if (!this.isEscapeStandable(var1) && !NavGrid.isStairTraversalSquare(var1)) {
               int var12 = (int)Math.floor(this.getX());
               int var13 = (int)Math.floor(this.getY());
               int var4 = var1.getZ();
               IsoCell var5 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
               if (var5 == null) {
                  var5 = this.getCell();
               }

               if (var5 == null) {
                  this.clearInvalidTileEscape();
                  return false;
               } else {
                  boolean var6 = this.invalidTileEscapeSourceX != var12 || this.invalidTileEscapeSourceY != var13 || this.invalidTileEscapeSourceZ != var4;
                  if (var6) {
                     this.invalidTileEscapeTarget = null;
                     this.invalidTileEscapeBedTiles = null;
                     this.invalidTileEscapeProgressAtMs = System.currentTimeMillis();
                  }

                  if (!var6 && this.invalidTileEscapeTarget == null && System.currentTimeMillis() - this.invalidTileEscapeProgressAtMs < 500L) {
                     return true;
                  } else {
                     if (this.invalidTileEscapeTarget == null
                        || !this.isEscapeStandable(this.invalidTileEscapeTarget) && !this.isBedEscapeTile(this.invalidTileEscapeTarget)
                        || !this.escapeEdgeOpen(var1, this.invalidTileEscapeTarget)) {
                        this.invalidTileEscapeTarget = this.nearestEscapeSquare(var5, var1, var12, var13, var4);
                        this.invalidTileEscapeSourceX = var12;
                        this.invalidTileEscapeSourceY = var13;
                        this.invalidTileEscapeSourceZ = var4;
                        PathfindingDebug.event(
                           "invalid-tile-target",
                           this,
                           "from="
                              + var12
                              + ","
                              + var13
                              + ","
                              + var4
                              + " target="
                              + squareSummary(this.invalidTileEscapeTarget)
                              + " pathState="
                              + this.taskRunnerState()
                        );
                     }

                     IsoGridSquare var7 = this.invalidTileEscapeTarget;
                     if (var7 == null) {
                        this.invalidTileEscapeBedTiles = null;
                        this.invalidTileEscapeProgressAtMs = System.currentTimeMillis();
                        if (PathfindingDebug.isEnabled(this)) {
                           PathfindingDebug.heartbeat("invalid-tile-escape", this, "result=no-standable-neighbor current=" + var12 + "," + var13 + "," + var4);
                        }

                        return true;
                     } else {
                        long var8 = System.currentTimeMillis();
                        if (var8 - this.invalidTileEscapeProgressAtMs >= 1500L) {
                           PathfindingDebug.event(
                              "invalid-tile-snap",
                              this,
                              "from="
                                 + var12
                                 + ","
                                 + var13
                                 + ","
                                 + var4
                                 + " target="
                                 + squareSummary(var7)
                                 + " elapsedMs="
                                 + (var8 - this.invalidTileEscapeProgressAtMs)
                           );
                           this.relocateFromInvalidTile(var1, var7);
                           this.clearInvalidTileEscape();
                           return true;
                        } else {
                           Vector2 var10 = this.scratchMoveDir.set(var7.getX() + 0.5F - this.getX(), var7.getY() + 0.5F - this.getY());
                           if (var10.getLengthSquared() > 1.0E-6F) {
                              if (PathfindingDebug.isEnabled(this)) {
                                 PathfindingDebug.heartbeat(
                                    "invalid-tile-escape", this, "result=steering target=" + squareSummary(var7) + " dir=" + var10.x + "," + var10.y
                                 );
                              }

                              var10.normalize();
                              NPCMovementUtil.manualMovement(this, var10, true);
                              NavSpeedPolicy.apply(this, var10, false);
                           }

                           return true;
                        }
                     }
                  }
               }
            } else {
               this.clearInvalidTileEscape();
               return false;
            }
         }
      } else {
         this.clearInvalidTileEscape();
         return false;
      }
   }

   private IsoGridSquare nearestEscapeSquare(IsoCell var1, IsoGridSquare var2, int var3, int var4, int var5) {
      if (this.invalidTileEscapeBedTiles == null) {
         this.invalidTileEscapeBedTiles = new ArrayList<>();

         for (int var6 = 0; var6 < var2.getObjects().size(); var6++) {
            IsoObject var7 = var2.getObjects().get(var6);
            if (SafehouseManager.getInstance().isAssignableBedObject(var7)) {
               ArrayList<IsoObject> var8 = new ArrayList();
               if (var7.hasSpriteGrid()) {
                  var7.getSpriteGridObjectsIncludingSelf(var8);
               } else {
                  var8.add(var7);
               }

               if (var8.size() <= 16) {
                  for (IsoObject var10 : var8) {
                     IsoGridSquare var11 = var10 != null ? var10.getSquare() : null;
                     if (var11 != null
                        && var11.getZ() == var5
                        && SafehouseManager.getInstance().isAssignableBedObject(var10)
                        && !this.invalidTileEscapeBedTiles.contains(var11)) {
                        this.invalidTileEscapeBedTiles.add(var11);
                     }
                  }
                  break;
               }
            }
         }
      }

      IsoGridSquare var19 = null;
      double var20 = Double.MAX_VALUE;
      int[] var21 = new int[]{1, -1, 0, 0, 1, 1, -1, -1};
      int[] var22 = new int[]{0, 0, 1, -1, 1, -1, 1, -1};

      for (int var23 = 0; var23 < var21.length; var23++) {
         IsoGridSquare var12 = var1.getGridSquare(var3 + var21[var23], var4 + var22[var23], var5);
         if (this.isEscapeStandable(var12) && this.escapeEdgeOpen(var2, var12)) {
            double var13 = var12.getX() + 0.5 - this.getX();
            double var15 = var12.getY() + 0.5 - this.getY();
            double var17 = var13 * var13 + var15 * var15;
            if (var17 < var20) {
               var19 = var12;
               var20 = var17;
            }
         }
      }

      if (var19 == null && this.invalidTileEscapeBedTiles.contains(var2)) {
         ArrayList var24 = new ArrayList();
         LinkedHashMap var25 = new LinkedHashMap();
         var24.add(var2);
         var25.put(var2, var2);

         for (int var26 = 0; var26 < var24.size() && var26 < 16; var26++) {
            IsoGridSquare var14 = (IsoGridSquare)var24.get(var26);

            for (int var27 = 0; var27 < 4; var27++) {
               IsoGridSquare var16 = var1.getGridSquare(var14.getX() + var21[var27], var14.getY() + var22[var27], var5);
               if (var16 != null && !var25.containsKey(var16) && this.escapeEdgeOpen(var14, var16)) {
                  IsoGridSquare var28 = var14 == var2 ? var16 : (IsoGridSquare)var25.get(var14);
                  if (this.isEscapeStandable(var16)) {
                     return var28;
                  }

                  if (this.isBedEscapeTile(var16)) {
                     var25.put(var16, var28);
                     var24.add(var16);
                  }
               }
            }
         }

         return null;
      } else {
         return var19;
      }
   }

   private boolean isBedEscapeTile(IsoGridSquare var1) {
      if (var1 != null
         && this.invalidTileEscapeBedTiles != null
         && this.invalidTileEscapeBedTiles.contains(var1)
         && var1.hasFloor()
         && !var1.HasStairs()
         && var1.getFire() == null) {
         for (int var2 = 0; var2 < var1.getMovingObjects().size(); var2++) {
            if (var1.getMovingObjects().get(var2) != this) {
               return false;
            }
         }

         boolean var5 = false;

         for (int var3 = 0; var3 < var1.getObjects().size(); var3++) {
            IsoObject var4 = var1.getObjects().get(var3);
            if (var4 != null) {
               if (SafehouseManager.getInstance().isAssignableBedObject(var4)) {
                  var5 = true;
               } else if (var4.hasProperty(IsoFlagType.solid) || var4.hasProperty(IsoFlagType.solidtrans)) {
                  return false;
               }
            }
         }

         return var5;
      } else {
         return false;
      }
   }

   private boolean bedOnlyCollisionEdge(IsoGridSquare var1, IsoGridSquare var2, int var3, int var4) {
      if ((var3 == 0 || var4 == 0) && this.invalidTileEscapeBedTiles != null && this.invalidTileEscapeBedTiles.contains(var1)) {
         IsoGridSquare var5 = var3 >= 0 && var4 >= 0 ? var2 : var1;
         if (!this.invalidTileEscapeBedTiles.contains(var5)) {
            return false;
         } else {
            IsoFlagType var6 = var3 == 0 ? IsoFlagType.collideN : IsoFlagType.collideW;
            boolean var7 = false;

            for (int var8 = 0; var8 < var5.getObjects().size(); var8++) {
               IsoObject var9 = var5.getObjects().get(var8);
               if (var9 != null && var9.hasProperty(var6)) {
                  if (!SafehouseManager.getInstance().isAssignableBedObject(var9)) {
                     return false;
                  }

                  var7 = true;
               }
            }

            return var7;
         }
      } else {
         return false;
      }
   }

   private boolean escapeEdgeOpen(IsoGridSquare var1, IsoGridSquare var2) {
      if (var1 != null && var2 != null && var1.getZ() == var2.getZ()) {
         int var3 = var2.getX() - var1.getX();
         int var4 = var2.getY() - var1.getY();
         if (Math.abs(var3) <= 1 && Math.abs(var4) <= 1 && (var3 != 0 || var4 != 0)) {
            try {
               if (NavGrid.requiresInteraction(var1, var2)
                  || var1.isWallTo(var2) && !this.bedOnlyCollisionEdge(var1, var2, var3, var4)
                  || var1.isWindowBlockedTo(var2)
                  || var1.isStairBlockedTo(var2)) {
                  return false;
               }
            } catch (Throwable var8) {
               return false;
            }

            if (var3 != 0 && var4 != 0) {
               IsoCell var5 = this.getCell();
               if (var5 == null) {
                  return false;
               } else {
                  IsoGridSquare var6 = var5.getGridSquare(var1.getX() + var3, var1.getY(), var1.getZ());
                  IsoGridSquare var7 = var5.getGridSquare(var1.getX(), var1.getY() + var4, var1.getZ());
                  return this.isEscapeStandable(var6) && this.isEscapeStandable(var7);
               }
            } else {
               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private void relocateFromInvalidTile(IsoGridSquare var1, IsoGridSquare var2) {
      if ((this.isEscapeStandable(var2) || this.isBedEscapeTile(var2)) && this.escapeEdgeOpen(var1, var2)) {
         NPCMovementUtil.stopMovement(this, true);

         try {
            if (var1 != null && var1.getMovingObjects() != null) {
               var1.getMovingObjects().remove(this);
            }

            this.setX(var2.getX() + 0.5F);
            this.setY(var2.getY() + 0.5F);
            this.setZ(var2.getZ());
            this.setCurrent(var2);
            this.setCurrentSquareFromPosition();
            this.setMovingSquareNow();
            this.ensureOnTile();
            if (var2.getMovingObjects() != null && !var2.getMovingObjects().contains(this)) {
               var2.getMovingObjects().add(this);
            }

            DebugLog.log(
               "[NPCFW] Recovered NPC from invalid furniture tile npc=" + this.getNPCId() + " to=" + var2.getX() + "," + var2.getY() + "," + var2.getZ()
            );
            PathfindingDebug.event("invalid-tile-recovered", this, "target=" + squareSummary(var2));
         } catch (Throwable var4) {
            DebugLog.log("[NPCFW] Invalid furniture recovery failed npc=" + this.getNPCId() + " reason=" + var4.getMessage());
            PathfindingDebug.event(
               "invalid-tile-recovery-failed", this, "target=" + squareSummary(var2) + " error=" + var4.getClass().getSimpleName() + ":" + var4.getMessage()
            );
         }
      }
   }

   private void clearInvalidTileEscape() {
      this.invalidTileEscapeTarget = null;
      this.invalidTileEscapeBedTiles = null;
      this.invalidTileEscapeProgressAtMs = 0L;
      this.invalidTileEscapeSourceX = Integer.MIN_VALUE;
      this.invalidTileEscapeSourceY = Integer.MIN_VALUE;
      this.invalidTileEscapeSourceZ = Integer.MIN_VALUE;
   }

   private String taskRunnerState() {
      NPCTask var1 = this.taskRunner != null ? this.taskRunner.getActiveTask() : null;
      return "active="
         + (var1 == null ? "none" : var1.type + ":" + var1.status)
         + " queued="
         + (this.taskRunner != null ? this.taskRunner.getTaskQueue().size() : 0);
   }

   private static String squareSummary(IsoGridSquare var0) {
      return var0 == null ? "none" : var0.getX() + "," + var0.getY() + "," + var0.getZ();
   }

   private boolean isEscapeStandable(IsoGridSquare var1) {
      if (var1 != null && NavGrid.isNavigationFloor(var1)) {
         try {
            for (int var2 = 0; var2 < var1.getObjects().size(); var2++) {
               IsoObject var3 = var1.getObjects().get(var2);
               if (var3 != null && SafehouseManager.getInstance().isAssignableBedObject(var3)) {
                  return false;
               }
            }
         } catch (Throwable var7) {
         }

         boolean var8 = var1 == this.getCurrentSquare();
         float var9 = var8 ? this.getX() : var1.getX() + 0.5F;
         float var4 = var8 ? this.getY() : var1.getY() + 0.5F;
         if (!var8 && !var1.isFree(true)) {
            return false;
         } else {
            try {
               return this.canStandAt(var9, var4, var1.getZ()) ? true : var8 && this.canStandAt(var1.getX() + 0.5F, var1.getY() + 0.5F, var1.getZ());
            } catch (Throwable var6) {
               return var8 || var1.hasFloor();
            }
         }
      } else {
         return false;
      }
   }

   public void tickAI() {
      if (this.isDead()) {
         CombatTactics.clear(this, this.blackboard);
      } else {
         VehicleAccess.reconcilePassengerPosition(this);
         if (!this.possessed && !this.isPhaseSuspended()) {
            this.recoverFrozenPhysicalBody();
            PathfindingDebug.observe(this);
            if (this.groundAttackVisualLock) {
               if (!this.isPerformingAttackAnimation() && !this.isAttackStarted()) {
                  this.groundAttackVisualLock = false;
                  this.clearVariable("AimFloorAnim");
               } else if (!this.getVariableBoolean("AimFloorAnim")) {
                  this.setVariable("AimFloorAnim", true);
               }
            }

            this.reportGibberishTaskChange();
            this.reportGibberishObservation();
            if (SafehouseHaulerJob.tickCorpseReleaseRecovery(this)) {
               SafehouseSocialSystem.preemptForPrimaryWork(this);
               SafehouseLeisureSystem.preemptForPrimaryWork(this);
               NavSpeedPolicy.enforce(this);
            } else if (SafehouseWorkRestController.tickExitRecovery(this)) {
               SafehouseSocialSystem.preemptForPrimaryWork(this);
               SafehouseLeisureSystem.preemptForPrimaryWork(this);
               NavSpeedPolicy.enforce(this);
            } else if (PartyRestCoordinator.tickParticipant(this)) {
               SafehouseSocialSystem.preemptForSleep(this);
               SafehouseLeisureSystem.preemptForPrimaryWork(this);
               SafehouseLumberjackJob.pauseForExternalAction(this, "LUMBERJACK_PAUSED_SLEEP");
               SafehouseFarmCareJob.pauseForExternalAction(this, "FARM_CARE_PAUSED_SLEEP");
               SafehouseFarmerJob.pauseForExternalAction(this, "FARM_WATERING_PAUSED_SLEEP");
               SafehouseGuardJob.pauseForExternalAction(this, "GUARD_ARMING_PAUSED_SLEEP");
            } else if (this.behaviorTree != null) {
               if (!this.escapeSolidTile()) {
                  float var1 = this.estimateDelta();
                  if (!this.tickVehicleEntryAction()) {
                     boolean var2 = this.blackboard.getBool("inCombat", false);

                     boolean var3;
                     try {
                        this.threatScanTimer = this.threatScanTimer + Math.max(0.0F, var1);
                        boolean var4 = var2
                           || this.blackboard.getInt("enemyCount", 0) > 0
                           || this.blackboard.has("bestTarget")
                           || ThreatAwareness.hasActiveMemory(this.blackboard)
                           || CombatTactics.hasResponse(this.blackboard)
                           || CombatTactics.hasAlert(this.blackboard);
                        if (CQBMode.appliesTo(this, this.blackboard) || var4 || this.threatScanTimer >= 0.15F) {
                           TargetSelector.update(this, this.blackboard);
                           this.threatScanTimer = var4 ? 0.0F : this.calmThreatScanReset();
                        }

                        this.blackboard.set("targetScan.fresh", true);
                        CombatTactics.update(this, this.blackboard);
                        boolean var5 = this.blackboard.getInt("enemyCount", 0) > 0
                           || this.blackboard.has("bestTarget")
                           || CombatTactics.hasSearch(this.blackboard)
                           || CombatTactics.hasAlert(this.blackboard)
                           || ThreatAwareness.hasActiveMemory(this.blackboard)
                           || CombatTactics.hasResponse(this.blackboard)
                           || CombatTactics.hasAlert(this.blackboard);
                        var3 = GuardCombatCoordinator.afterThreatScan(this, var2, var5);
                     } catch (Throwable var21) {
                        var3 = true;
                     }

                     boolean var22 = var2 && !var3 && !CQBMode.appliesTo(this, this.blackboard);
                     if (var22) {
                        CombatStance.disengage(this, this.blackboard);
                     }

                     if (!PapaChadVehicleCompatibility.tick(this, this.blackboard)) {
                        if (CQBMode.prepare(this, this.blackboard)) {
                           var3 = true;
                        }

                        if (var3) {
                           SafehouseSocialSystem.interrupt(this);
                           SafehouseLeisureSystem.interrupt(this);
                        }

                        boolean var23 = SafehouseSocialSystem.hasActive(this) || SafehouseLeisureSystem.hasActive(this);
                        boolean var6 = var23 && SelfCareCoordinator.shouldPreemptLeisure(this);
                        if (var6 && SafehouseSocialSystem.hasActive(this)) {
                           SafehouseSocialSystem.preemptForBasicNeed(this);
                        }

                        if (var6 && SafehouseLeisureSystem.hasActive(this)) {
                           SafehouseLeisureSystem.preemptForBasicNeed(this);
                        }

                        if (!NPCDirectOrderController.tick(this, var1, var3)) {
                           if (PartyCommandCoordinator.tick(this, var1, var3)) {
                              SafehouseSocialSystem.preemptForPrimaryWork(this);
                           } else {
                              boolean var7 = SafehouseSleepSystem.tickManualSleep(this, var1, var3);
                              if (!var7 && SelfCareCoordinator.tick(this, var3)) {
                                 SafehouseSocialSystem.preemptForBasicNeed(this);
                                 SafehouseLeisureSystem.preemptForPrimaryWork(this);
                                 if (!this.isCurrentActionPathfinding()) {
                                    this.taskRunner.tick(this, var1);
                                 }

                                 NavSpeedPolicy.enforce(this);
                              } else {
                                 boolean var8 = !var7 && SafehouseSleepSystem.tickAutomaticSleep(this, var1, var3);
                                 boolean var9 = var7 || var8;
                                 if (var9 || !OmniRuntime.tickLive(this, var1, var3)) {
                                    if (!var9
                                       && !SafehouseLumberjackJob.hasActiveRuntimeWork(this)
                                       && !SafehouseFarmProductionJob.hasActiveRuntimeWork(this)
                                       && !SafehouseFarmCareJob.hasActiveRuntimeWork(this)
                                       && !SafehouseFarmerJob.hasActiveRuntimeWork(this)
                                       && !SafehouseFoodSystem.hasActiveRuntimeWork(this)
                                       && !SafehouseHaulerJob.hasActiveRuntimeWork(this)
                                       && !SafehouseGuardJob.hasActiveRuntimeWork(this)) {
                                       SafehouseLumberjackJob.ensureBorrowedAxeRecovery(this);
                                       if (!SafehouseLumberjackJob.hasActiveRuntimeWork(this)) {
                                          SafehouseFarmCareJob.ensureBorrowedSupplyRecovery(this);
                                       }

                                       if (!SafehouseLumberjackJob.hasActiveRuntimeWork(this) && !SafehouseFarmCareJob.hasActiveRuntimeWork(this)) {
                                          SafehouseFarmerJob.ensureBorrowedCarrierRecovery(this);
                                       }
                                    }

                                    boolean var10 = var9;
                                    boolean var11 = false;
                                    boolean var12 = false;
                                    boolean var13 = false;
                                    boolean var14 = false;
                                    if (!var9 && this.findMoveToIntent() == null && SafehouseFarmProductionJob.hasCleanupRuntimeWork(this)) {
                                       var11 = true;
                                       var10 = SafehouseFarmProductionJob.tick(this, var1, var3);
                                    }

                                    if (!var10 && SafehouseFarmCareJob.hasCleanupRuntimeWork(this)) {
                                       var12 = true;
                                       var10 = SafehouseFarmCareJob.tick(this, var1, var3);
                                    }

                                    if (!var10 && SafehouseFarmerJob.hasCleanupRuntimeWork(this)) {
                                       var13 = true;
                                       var10 = SafehouseFarmerJob.tick(this, var1, var3);
                                    }

                                    if (!var10 && SafehouseLumberjackJob.hasCleanupRuntimeWork(this)) {
                                       var14 = true;
                                       var10 = SafehouseLumberjackJob.tick(this, var1, var3);
                                    }

                                    if (!var10) {
                                       var10 = SafehouseGuardJob.tick(this, var1, var3);
                                    }

                                    if (!var10) {
                                       var10 = SafehouseFoodSystem.tick(this, var1, var3);
                                    }

                                    if (!var10) {
                                       var10 = SafehouseGuardJob.tickDuty(this, var1, var3);
                                    }

                                    if (!var10) {
                                       var10 = SafehouseHaulerJob.tick(this, var1, var3);
                                    }

                                    if (!var10 && !var13) {
                                       var10 = SafehouseFarmerJob.tick(this, var1, var3);
                                    }

                                    if (!var10 && !var12) {
                                       var10 = SafehouseFarmCareJob.tick(this, var1, var3);
                                    }

                                    if (!var10 && !var11) {
                                       var10 = SafehouseFarmProductionJob.tick(this, var1, var3);
                                    }

                                    SafehouseFarmProductionJob.applyDeferredStatus(this);
                                    SafehouseFarmCareJob.applyDeferredStatus(this);
                                    if (!var10 && !var14) {
                                       var10 = SafehouseLumberjackJob.tick(this, var1, var3);
                                    }

                                    if (var10) {
                                       if (var9) {
                                          SafehouseSocialSystem.preemptForSleep(this);
                                          SafehouseLeisureSystem.interrupt(this);
                                       } else {
                                          SafehouseSocialSystem.preemptForPrimaryWork(this);
                                          SafehouseLeisureSystem.preemptForPrimaryWork(this);
                                       }
                                    } else {
                                       var10 = SafehouseSocialSystem.tick(this, var1, var3);
                                       if (!var10) {
                                          var10 = SafehouseLeisureSystem.tick(this, var1, var3);
                                       }
                                    }

                                    if (!var10) {
                                       this.btEvalTimer += var1;
                                       if (var2) {
                                          if (this.btEvalTimer >= 0.16F) {
                                             this.btEvalTimer = 0.0F;
                                             NPCSensorScan.scanFriendlies(this, this.blackboard);
                                          }
                                       } else if (this.btEvalTimer >= 0.5F) {
                                          this.btEvalTimer = 0.0F;
                                          NPCSensorScan.scanFriendlies(this, this.blackboard);
                                       }

                                       try {
                                          this.behaviorTree.evaluate(this, this.blackboard);
                                       } catch (Exception var20) {
                                          DebugLog.log("[NPCFW] BT error for " + this.npcId + ": " + var20.getMessage());
                                       }

                                       if (!var22 && !this.blackboard.getBool("inCombat", false) && var2 && !CQBMode.appliesTo(this, this.blackboard)) {
                                          CombatStance.disengage(this, this.blackboard);
                                       }
                                    }

                                    boolean var15 = this.driveFurnitureTimedActionPath();
                                    if (!var15 && !this.isCurrentActionPathfinding()) {
                                       this.taskRunner.tick(this, var1);
                                    }

                                    for (INPCModule var17 : this.modules.values()) {
                                       try {
                                          var17.onTick(this);
                                       } catch (Exception var19) {
                                          DebugLog.log("[NPCFW] Module '" + var17.getModuleId() + "' tick error: " + var19.getMessage());
                                       }
                                    }

                                    CombatTracker.get(this).sample(this, this.blackboard);
                                    NavSpeedPolicy.enforce(this);
                                    PathfindingDebug.animationFrame(this, "post-ai");
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         } else {
            this.resetPhysicalUpdateWatchdog();
         }
      }
   }

   private void reportGibberishTaskChange() {
      String var1 = this.npcData != null && this.npcData.currentSafehouseTask != null ? this.npcData.currentSafehouseTask : "IDLE";
      if (!var1.equals(this.lastGibberishTask)) {
         String var2 = this.lastGibberishTask;
         this.lastGibberishTask = var1;
         GibberishBridge.taskChanged(this, var2, var1);
      }
   }

   private void reportGibberishObservation() {
      long var1 = System.currentTimeMillis();
      if (var1 >= this.nextGibberishObservationMs) {
         this.nextGibberishObservationMs = var1 + 2000L;
         GibberishBridge.observe(this);
      }
   }

   @Override
   public CharacterInputComponent getCharacterInputComponent() {
      return this.possessed ? super.getCharacterInputComponent() : null;
   }

   @Override
   public void setIgnoreAimingInput(boolean var1) {
      CharacterInputComponent var2 = super.getCharacterInputComponent();
      if (var2 != null) {
         var2.setIgnoreAimingInput(var1);
      }
   }

   @Override
   public void OnDeath() {
      if (!this.deathInProgress) {
         this.deathInProgress = true;

         try {
            super.OnDeath();
            this.StopAllActionQueue();
            VehicleAccess.clearTimedActions(this);
            VehicleAccess.releaseReservations(this);
            NPCVehicleDriver.stopDriving(this);
            this.endVehicleEntryAction();
            this.blackboard.clearVehicleOrder();
            this.blackboard.setOrder(Blackboard.OrderType.NONE);
            SafehouseGuardJob.cancelRuntime(this);
            SafehouseFarmCareJob.cancel(this);
            SafehouseFarmProductionJob.cancel(this);
            SafehouseFarmerJob.cancel(this);
            SafehouseSocialSystem.cancel(this);
            SafehouseLeisureSystem.cancel(this);
            SafehouseSleepSystem.release(this);
            NavInteract.clearDoorDiscipline(this);

            for (INPCModule var2 : this.modules.values()) {
               try {
                  var2.onDeath(this);
               } catch (Exception var7) {
                  DebugLog.log("[NPCFW] Module '" + var2.getModuleId() + "' death error: " + var7.getMessage());
               }
            }

            if (this.npcData != null) {
               this.npcData.isDead = true;
               this.syncToData();
            }

            NPCManager.onNPCDeath(this);
         } finally {
            this.deathInProgress = false;
         }
      }
   }

   @Override
   public float Hit(HandWeapon var1, IsoGameCharacter var2, float var3, boolean var4, float var5, boolean var6) {
      float var7 = super.Hit(var1, var2, var3, var4, var5, var6);
      if (var7 == 0.0F && var2 instanceof IsoPlayer && !((IsoPlayer)var2).isNpc()) {
         float var8 = var1.getMinDamage();
         float var9 = var1.getMaxDamage();
         var7 = var8 + Rand.Next((int)(var9 - var8 + 1.0F));
         var7 *= var3;
         if (var2.isAiming()) {
            var7 *= 1.2F;
         }

         this.getBodyDamage().DamageFromWeapon(var1, -1);
         this.setHitReaction("Hit");
         this.addBlood(null, false, true, false);
      }

      if (var2 != null && var2 != this && !this.isDead()) {
         if (var2 instanceof IsoPlayer && TargetSelector.canObserve(this, this.blackboard, var2)) {
            NPCFactionRelations.recordAttack(this, (IsoPlayer)var2);
         }

         this.groundAttackVisualLock = false;
         this.interruptAutonomousCombatAttack();
      }

      for (INPCModule var14 : this.modules.values()) {
         try {
            var14.onDamage(this, var7, var2);
         } catch (Exception var11) {
            DebugLog.log("[NPCFW] Module '" + var14.getModuleId() + "' damage error: " + var11.getMessage());
         }
      }

      return var7;
   }

   public void interruptAutonomousCombatAttack() {
      if (!this.possessed) {
         PathfindingDebug.animationFrame(this, "interrupt-before");
         Blackboard var1 = this.getBlackboard();
         long var2 = System.currentTimeMillis();
         boolean var4 = this.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)this.getPrimaryHandItem()).isRanged();
         if (!var4 || var2 >= this.combatHitEpisodeUntilMs || this.isNativeCombatHitReaction()) {
            if (var2 >= this.combatHitEpisodeUntilMs) {
               this.combatHitRecoveryUntilMs = var2 + (var4 ? 0L : 150L);
               this.combatHitEpisodeUntilMs = var2 + 600L;
            }

            this.attackCollisionCancelled = true;
            var1.remove("melee.aimStartedAt");
            var1.remove("melee.attackPendingUntil");
            var1.remove("ranged.firePendingUntil");
            RangedCombatNode.cancelFire(this, var1, "hit_reaction");

            try {
               this.setAttackStarted(false);
            } catch (Throwable var13) {
            }

            try {
               this.setInitiateAttack(false);
            } catch (Throwable var12) {
            }

            try {
               this.setDoShove(false);
            } catch (Throwable var11) {
            }

            try {
               this.isCharging = false;
            } catch (Throwable var10) {
            }

            try {
               this.getAttackVars().clear();
            } catch (Throwable var9) {
            }

            try {
               this.clearHitInfo();
            } catch (Throwable var8) {
            }

            try {
               this.setLastHitCount(0);
            } catch (Throwable var7) {
            }

            try {
               AIBrainPlayerControlVars var5 = this.getHumanControlVars();
               if (var5 != null) {
                  var5.melee = false;
                  var5.initiateAttack = false;
               }
            } catch (Throwable var6) {
            }

            NPCMovementUtil.clearGroundAttackState(this);
            if (this.isNativeCombatHitReaction()) {
               NPCMovementUtil.stopMovement(this, false);
            }

            PathfindingDebug.animationFrame(this, "interrupt-after");
         }
      }
   }

   public boolean isCombatAttackInterrupted() {
      return !this.possessed && (System.currentTimeMillis() < this.combatHitRecoveryUntilMs || this.isNativeCombatHitReaction());
   }

   public boolean isNativeCombatHitReaction() {
      return this.isBlockMovement()
         || this.hasHitReaction()
         || this.getStateMachine() != null
            && (
               this.isCurrentState(PlayerHitReactionState.instance())
                  || this.isCurrentState(PlayerHitReactionPVPState.instance())
                  || this.isCurrentState(PlayerFallDownState.instance())
                  || this.isCurrentState(PlayerKnockedDown.instance())
                  || this.isCurrentState(PlayerGetUpState.instance())
                  || this.isCurrentState(StaggerBackState.instance())
                  || this.isOnFloor()
            );
   }

   public boolean isAttackCollisionCancelled() {
      return !this.possessed && this.attackCollisionCancelled;
   }

   public boolean shouldPreserveGroundAttackVisual() {
      return !this.possessed && this.groundAttackVisualLock && (this.isPerformingAttackAnimation() || this.isAttackStarted());
   }

   public void beginAutonomousCombatAttack() {
      if (!this.possessed) {
         this.combatHitRecoveryUntilMs = 0L;
         this.attackCollisionCancelled = false;
         this.groundAttackVisualLock = this.isAimAtFloor() && this.getVariableBoolean("NPCFWWeaponGroundAttack");
         PathfindingDebug.animationFrame(this, "attack-begin");
      }
   }

   public void saveNPCFWKnowledge(ByteBuffer var1) {
      var1.putInt(1);
      writeStrings(var1, this.getKnownRecipes());
      this.saveKnownMediaLines(var1);
      writeStrings(var1, this.getAlreadyReadBook());
      var var2 = this.getReadLiterature();
      var1.putInt(var2 != null ? var2.size() : 0);
      if (var2 != null) {
         for (Entry var4 : var2.entrySet()) {
            GameWindow.WriteString(var1, (String)var4.getKey());
            var1.putInt(var4.getValue() != null ? (Integer)var4.getValue() : 0);
         }
      }

      writeStrings(var1, this.getReadPrintMedia());
   }

   public void loadNPCFWKnowledge(ByteBuffer var1, int var2) throws IOException {
      this.clearNPCFWKnowledge();
      if (var1.getInt() != 1) {
         throw new IOException("Unsupported NPC knowledge snapshot");
      } else {
         readStrings(var1, this.getKnownRecipes());
         this.loadKnownMediaLines(var1, var2);
         readStrings(var1, this.getAlreadyReadBook());
         int var3 = checkedCount(var1.getInt());

         for (int var4 = 0; var4 < var3; var4++) {
            String var5 = GameWindow.ReadString(var1);
            int var6 = var1.getInt();
            if (var5 != null && !var5.isEmpty()) {
               this.getReadLiterature().put(var5, var6);
            }
         }

         readStrings(var1, this.getReadPrintMedia());
      }
   }

   public void clearNPCFWKnowledge() {
      try {
         this.getKnownRecipes().clear();
      } catch (Exception var6) {
      }

      try {
         this.clearKnownMediaLines();
      } catch (Exception var5) {
      }

      try {
         this.getAlreadyReadBook().clear();
      } catch (Exception var4) {
      }

      try {
         this.getReadLiterature().clear();
      } catch (Exception var3) {
      }

      try {
         this.getReadPrintMedia().clear();
      } catch (Exception var2) {
      }
   }

   private static void writeStrings(ByteBuffer var0, Collection<String> var1) {
      var0.putInt(var1 != null ? var1.size() : 0);
      if (var1 != null) {
         for (String var3 : var1) {
            GameWindow.WriteString(var0, var3);
         }
      }
   }

   private static void readStrings(ByteBuffer var0, Collection<String> var1) throws IOException {
      int var2 = checkedCount(var0.getInt());

      for (int var3 = 0; var3 < var2; var3++) {
         String var4 = GameWindow.ReadString(var0);
         if (var4 != null && !var4.isEmpty()) {
            var1.add(var4);
         }
      }
   }

   private static int checkedCount(int var0) throws IOException {
      if (var0 >= 0 && var0 <= 65536) {
         return var0;
      } else {
         throw new IOException("Invalid NPC knowledge count: " + var0);
      }
   }

   public void resetForPool() {
      NPCEquipmentLightSystem.release(this);
      SafehouseFoodSystem.release(this, "cook body recycled");
      SafehouseHaulerJob.cancel(this, true);
      SafehouseWorkRestController.cancel(this, false);
      SafehouseLumberjackJob.cancel(this);
      SafehouseFarmCareJob.cancelAndRecover(this);
      SafehouseFarmProductionJob.cancelAndRecover(this);
      SafehouseFarmerJob.cancelAndRecover(this);
      SafehouseGuardJob.cancelRuntime(this);
      SafehouseSocialSystem.cancel(this);
      SafehouseLeisureSystem.cancelAndRecover(this);
      SafehouseLeisureSystem.releaseRuntimeIdentity(this);
      SafehouseSleepSystem.release(this);
      NavInteract.clearDoorDiscipline(this);
      this.possessed = false;
      this.vehicleEntryActionTicks = 0;
      this.vehicleEntryTarget = null;
      this.vehicleEntrySeat = -1;
      this.combatHitRecoveryUntilMs = 0L;
      this.combatHitEpisodeUntilMs = 0L;
      NPCFactionRelations.forgetAttacks(this);
      this.attackCollisionCancelled = false;
      this.groundAttackVisualLock = false;
      this.setNpc(true);
      this.playerIndex = 0;
      this.setBlockMovement(false);

      for (INPCModule var2 : new ArrayList<>(this.modules.values())) {
         var2.onDetach(this);
      }

      this.modules.clear();
      this.taskRunner.reset(this);
      this.cachedController = null;
      this.clearTasks();
      this.unbindData();

      try {
         if (this.getModData() != null) {
            this.getModData().wipe();
         }
      } catch (Exception var10) {
      }

      this.clearNPCFWKnowledge();

      try {
         this.setHealth(1.0F);
      } catch (Exception var9) {
      }

      try {
         if (this.getBodyDamage() != null) {
            this.getBodyDamage().RestoreToFullHealth();
         }
      } catch (Exception var8) {
      }

      try {
         if (this.getStats() != null) {
            this.getStats().resetStats();
         }
      } catch (Exception var7) {
      }

      CombatTactics.clear(this, this.blackboard);
      this.blackboard.reset();
      this.btEvalTimer = 0.0F;
      this.threatScanTimer = 999.0F;
      this.setPrimaryHandItem(null);
      this.setSecondaryHandItem(null);

      try {
         this.getWornItems().clear();
      } catch (Exception var6) {
      }

      try {
         this.getInventory().clear();
      } catch (Exception var5) {
      }

      try {
         this.onWornItemsChanged();
      } catch (Exception var4) {
      }

      try {
         NPCMovementUtil.stopMovement(this);
         NPCMovementUtil.exitCombatStance(this);
         this.playerMoveDir.x = 0.0F;
         this.playerMoveDir.y = 0.0F;
         this.setJustMoved(false);
         this.setIsAiming(false);
         this.setDoShove(false);
         this.setInitiateAttack(false);
         this.isCharging = false;
      } catch (Exception var3) {
      }

      this.clearVariables();
      this.setIgnoreMovement(false);
      this.setCollidable(true);
      this.setOnFloor(false);
      this.setKnockedDown(false);
      this.setFallOnFront(false);
      this.setbFalling(false);
      this.changeState(IdleState.instance());
      this.clearDiedBody();
      this.setOnKillDone(false);
      this.setOnDeathDone(false);
      this.deathFinished = false;
      this.updateInProgress = false;
      this.deathInProgress = false;
      this.physicalUpdateHeartbeat = 0L;
      this.observedPhysicalUpdateHeartbeat = -1L;
      this.lastPhysicalUpdateMs = System.currentTimeMillis();
      this.nextPhysicalUpdateRepairMs = 0L;
      this.missedPhysicalUpdateTicks = 0;
      this.clearInvalidTileEscape();
      DebugLog.log("[NPCFW] NPC reset for pool return");
   }

   @Override
   public void Say(String var1) {
      if (this.possessed) {
         super.Say(var1);
      } else if (var1 != null && !var1.isEmpty() && this.isAllowConversation()) {
         this.addLineChatElement(var1);
      }
   }

   public void sayWithDuration(String var1, int var2) {
      this.Say(var1);
      if (!this.possessed && var1 != null && !var1.isEmpty() && this.isAllowConversation()) {
         try {
            ChatElement var3 = this.getChatElement();
            Field var4 = var3.getClass().getDeclaredField("playerLines");
            var4.setAccessible(true);

            for (Object var8 : (Object[])var4.get(var3)) {
               if (var8 != null) {
                  Field var9 = var8.getClass().getDeclaredField("chatLines");
                  var9.setAccessible(true);
                  Object[] var10 = (Object[])var9.get(var8);
                  if (var10.length > 0 && var10[0] instanceof TextDrawObject) {
                     ((TextDrawObject)var10[0]).setInternalTickClock(var2);
                  }
               }
            }
         } catch (Throwable var11) {
            DebugLog.log("[NPCFW][LLM] Could not extend reply display time: " + var11.getMessage());
         }
      }
   }

   public boolean sayStreaming(String var1, String var2, int var3) {
      if (!this.possessed && var1 != null && !var1.isEmpty() && var2 != null && !var2.isEmpty() && this.isAllowConversation()) {
         String var4 = "NPCFW_LLM:" + var1;

         try {
            ChatElement var5 = this.getChatElement();
            Field var6 = var5.getClass().getDeclaredField("playerLines");
            var6.setAccessible(true);
            Object[] var7 = (Object[])var6.get(var5);
            boolean var8 = false;

            for (Object var12 : var7) {
               if (var12 != null) {
                  Field var13 = var12.getClass().getDeclaredField("chatLines");
                  var13.setAccessible(true);

                  for (Object var17 : (Object[])var13.get(var12)) {
                     if (var17 instanceof TextDrawObject) {
                        TextDrawObject var18 = (TextDrawObject)var17;
                        if (var4.equals(var18.getCustomTag())) {
                           var18.ReadString(var2);
                           var18.setInternalTickClock(var3);
                           var8 = true;
                        }
                     }
                  }
               }
            }

            if (var8) {
               return true;
            } else {
               this.Say(var2);
               boolean var20 = false;

               for (Object var24 : var7) {
                  if (var24 != null) {
                     Field var25 = var24.getClass().getDeclaredField("chatLines");
                     var25.setAccessible(true);
                     Object[] var26 = (Object[])var25.get(var24);
                     if (var26.length != 0 && var26[0] instanceof TextDrawObject) {
                        TextDrawObject var27 = (TextDrawObject)var26[0];
                        var27.setCustomTag(var4);
                        var27.setInternalTickClock(var3);
                        var20 = true;
                     }
                  }
               }

               return var20;
            }
         } catch (Throwable var19) {
            DebugLog.log("[NPCFW][LLM] Could not update streaming reply: " + var19.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   public void clearStreamingSay(String var1) {
      if (!this.possessed && var1 != null && !var1.isEmpty()) {
         String var2 = "NPCFW_LLM:" + var1;

         try {
            ChatElement var3 = this.getChatElement();
            Field var4 = var3.getClass().getDeclaredField("playerLines");
            var4.setAccessible(true);

            for (Object var8 : (Object[])var4.get(var3)) {
               if (var8 != null) {
                  Field var9 = var8.getClass().getDeclaredField("chatLines");
                  var9.setAccessible(true);

                  for (Object var13 : (Object[])var9.get(var8)) {
                     if (var13 instanceof TextDrawObject) {
                        TextDrawObject var14 = (TextDrawObject)var13;
                        if (var2.equals(var14.getCustomTag())) {
                           var14.Clear();
                           var14.setInternalTickClock(0.0F);
                           var14.setCustomTag("");
                        }
                     }
                  }
               }
            }
         } catch (Throwable var15) {
            DebugLog.log("[NPCFW][LLM] Could not clear streaming reply: " + var15.getMessage());
         }
      }
   }

   @Override
   public void setAngleFromAim() {
      if (this.possessed) {
         super.setAngleFromAim();
      } else {
         NPCVirtualAim.applyAngleFromAim(this);
      }
   }

   @Override
   public Vector2 getAimVector(Vector2 var1) {
      if (this.possessed) {
         return super.getAimVector(var1);
      } else {
         if (var1 == null) {
            var1 = new Vector2();
         }

         if (NPCVirtualAim.hasVirtualAim(this)) {
            return NPCVirtualAim.getAimVector(this, var1);
         } else {
            Vector2 var2 = this.getForwardDirection();
            return var2 == null ? var1.set(0.0F, 0.0F) : var1.set(var2.x, var2.y);
         }
      }
   }

   @Override
   public String toString() {
      return "IsoNPC{" + (this.npcId != null ? this.npcId : "unbound") + "}";
   }

   static {
      try {
         fDeltaX = IsoPlayer.class.getDeclaredField("deltaX");
         fDeltaX.setAccessible(true);
         fDeltaY = IsoPlayer.class.getDeclaredField("deltaY");
         fDeltaY.setAccessible(true);
      } catch (Exception var1) {
      }
   }
}
