package npcfw.ai.leaves;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.WeaponRecovery;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.core.PartyFormation;
import npcfw.core.PlayerAIController;
import npcfw.debug.PathfindingDebug;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavInteract;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.nav.PathDebugRenderer;
import npcfw.nav.PlayerAvoidanceSteering;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import zombie.GameTime;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;

public class FollowLeaf extends BehaviorNode {
   private static final float STOP_DIST = 1.5F;
   private static final float GROUP_STOP_DIST = 0.75F;
   private static final float GROUP_RESUME_DIST = 1.5F;
   private static final float DEFAULT_RESUME_DIST = 2.1F;
   private static final float WALK_DIST = 3.0F;
   private static final int REPATH_INTERVAL = 30;
   private static final float REPATH_DIST_SQ = 1.5625F;
   private static final float LEADER_MOVED_EPS_SQ = 6.2500004E-4F;
   private static final float WAYPOINT_REACH = 0.4F;
   private static final long STUCK_WINDOW_MS = 750L;
   private static final float STUCK_DISP_THRESHOLD = 0.1F;
   private static final int STUCK_REPATH_COOLDOWN = 30;
   private static final int NULL_PATH_COOLDOWN = 120;
   private static final int NULL_PATH_MAX_COOLDOWN = 600;
   private static volatile float normalFollowDistance = 3.0F;
   private static final float REQUESTED_VISIBLE_GAP = 0.5F;
   private static final float FOLLOWER_BODY_WIDTH = 0.55F;
   private static final float FOLLOWER_BACK_SPACING = 1.05F;
   private static final float FOLLOWER_YIELD_RADIUS = 0.99749994F;
   private static final float STAIR_QUEUE_SAME_LEVEL_RADIUS = 3.0F;
   private static final float STAIR_QUEUE_ADJACENT_LEVEL_RADIUS = 1.5F;
   private static final int STAIR_STALL_WINDOW = 90;
   private static final float STAIR_PROGRESS_THRESHOLD = 0.3F;
   private static final int STAIR_RECOVERY_FRAMES = 24;
   private static final float FOLLOWER_SEPARATION_RADIUS = 1.05F;
   private static final float FOLLOWER_SEPARATION_STRENGTH = 1.4F;
   private static final float FOLLOW_FORWARD_BLEND = 0.22F;
   private static final float FOLLOW_REVERSE_BLEND = 0.65F;
   private static final float DIRECT_STEER_BLEND = 0.45F;
   private static final float DISTANT_CATCHUP_ENTER_SQ = 64.0F;
   private static final float DISTANT_CATCHUP_EXIT_SQ = 36.0F;
   private static final float DIRECT_LOOKAHEAD_DIST = 0.75F;
   private static final float DIRECT_SHOULDER_RADIUS = 0.22F;
   private static final float POST_VEHICLE_DOOR_CLEAR_DISTANCE = 0.52F;
   private static final int DIRECT_BLOCKED_FRAMES = 2;
   private static final int CQB_DIRECT_BLOCKED_FRAMES = 6;
   private static final int DIRECT_CLEAR_FRAMES = 8;
   private static final float FORMATION_WINDOW_BLOCK_DIST = 5.0F;
   private static final String BB_PATH = "follow.path";
   private static final String BB_REPATH_COUNTER = "follow.repathCounter";
   private static final String BB_LAST_TARGET_X = "follow.lastTargetX";
   private static final String BB_LAST_TARGET_Y = "follow.lastTargetY";
   private static final String BB_LAST_TARGET_Z = "follow.lastTargetZ";
   private static final String BB_WINDOW_START_X = "follow.windowStartX";
   private static final String BB_WINDOW_START_Y = "follow.windowStartY";
   private static final String BB_WINDOW_STARTED_AT = "follow.windowStartedAt";
   private static final String BB_STUCK_COOLDOWN = "follow.stuckCooldown";
   private static final String BB_NULL_COOLDOWN = "follow.nullCooldown";
   private static final String BB_NULL_STREAK = "follow.nullStreak";
   private static final String BB_STUCK_STREAK = "follow.stuckStreak";
   private static final String BB_DIRECT_MODE = "follow.directMode";
   private static final String BB_DIRECT_CLEAR_FRAMES = "follow.directClearFrames";
   private static final String BB_DIRECT_BLOCKED_FRAMES = "follow.directBlockedFrames";
   private static final String BB_FOLLOW_STOPPED = "follow.stopped";
   private static final String BB_DISTANT_CATCHUP = "follow.distantCatchup";
   private static final String BB_DISTANT_CATCHUP_TARGET = "follow.distantCatchupTarget";
   private static final String BB_STEER_X = "follow.steerX";
   private static final String BB_STEER_Y = "follow.steerY";
   private static final String BB_STAIR_PROGRESS_X = "follow.stairProgressX";
   private static final String BB_STAIR_PROGRESS_Y = "follow.stairProgressY";
   private static final String BB_STAIR_PROGRESS_Z = "follow.stairProgressZ";
   private static final String BB_STAIR_PROGRESS_FRAMES = "follow.stairProgressFrames";
   private static final String BB_STAIR_RECOVERY_FRAMES = "follow.stairRecoveryFrames";
   private static final String BB_STAIR_RECOVERY_X = "follow.stairRecoveryX";
   private static final String BB_STAIR_RECOVERY_Y = "follow.stairRecoveryY";
   private static final String BB_VEHICLE_ESCAPE_X = "follow.vehicleEscapeX";
   private static final String BB_VEHICLE_ESCAPE_Y = "follow.vehicleEscapeY";
   private static final String BB_VEHICLE_ESCAPE_FRAMES = "follow.vehicleEscapeFrames";
   private static final String BB_VEHICLE_RETURN_ORDER = "vehicle.returnOrder";
   private static final String BB_POST_VEHICLE_RECOVERY = "follow.postVehicleRecoveryTicks";
   private static final String BB_POST_VEHICLE_CATCHUP = "follow.postVehicleCatchupTicks";
   private static final String BB_POST_VEHICLE_DOOR_CLEAR_FRAMES = "follow.postVehicleDoorClearFrames";
   private static final String BB_POST_VEHICLE_DOOR_CLEAR_X = "follow.postVehicleDoorClearX";
   private static final String BB_POST_VEHICLE_DOOR_CLEAR_Y = "follow.postVehicleDoorClearY";
   private static final String BB_DIALOGUE_ROUTE_LOST = "follow.dialogueRouteLost";
   private static final String BB_DIALOGUE_SPLIT = "follow.dialogueSplit";
   private static final String BB_DIALOGUE_VEHICLE_LEFT = "follow.dialogueVehicleLeft";
   private static final ExitVehicleLeaf EXIT_VEHICLE = new ExitVehicleLeaf();
   private static final int VEHICLE_ESCAPE_COMMIT_FRAMES = 48;
   private static final int POST_VEHICLE_DOOR_CLEAR_FRAMES = 30;
   private static final int POST_VEHICLE_CATCHUP_FRAMES = 360;

   public FollowLeaf() {
      super("Follow");
   }

   public static void resetAfterVehicleExit(IsoPlayer var0, Blackboard var1, Object var2) {
      if (var1 != null) {
         var1.remove("follow.path");
         var1.set("follow.repathCounter", 0);
         var1.remove("follow.lastTargetX");
         var1.remove("follow.lastTargetY");
         var1.remove("follow.lastTargetZ");
         var1.remove("follow.windowStartX");
         var1.remove("follow.windowStartY");
         var1.remove("follow.windowStartedAt");
         var1.set("follow.stuckCooldown", 0);
         var1.set("follow.nullCooldown", 0);
         var1.set("follow.nullStreak", 0);
         var1.set("follow.stuckStreak", 0);
         var1.set("follow.directMode", true);
         var1.set("follow.directClearFrames", 0);
         var1.set("follow.directBlockedFrames", 0);
         var1.set("follow.stopped", false);
         var1.remove("follow.running");
         var1.set("follow.distantCatchup", false);
         var1.remove("follow.distantCatchupTarget");
         var1.remove("follow.steerX");
         var1.remove("follow.steerY");
         var1.remove("follow.stairProgressX");
         var1.remove("follow.stairProgressY");
         var1.remove("follow.stairProgressZ");
         var1.set("follow.stairProgressFrames", 0);
         var1.set("follow.stairRecoveryFrames", 0);
         var1.set("follow.stairStalls", 0);
         var1.remove("follow.stairRecoveryX");
         var1.remove("follow.stairRecoveryY");
         clearVehicleEscape(var1);
         if (var0 != null && var2 != null) {
            float var3 = var0.getX() - VehicleAccess.getVehicleX(var2);
            float var4 = var0.getY() - VehicleAccess.getVehicleY(var2);
            float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
            if (var5 > 0.001F) {
               var1.set("follow.vehicleEscapeX", var3 / var5);
               var1.set("follow.vehicleEscapeY", var4 / var5);
               var1.set("follow.postVehicleDoorClearX", var0.getX());
               var1.set("follow.postVehicleDoorClearY", var0.getY());
               var1.set("follow.postVehicleDoorClearFrames", 30);
            }
         }

         PlayerAvoidanceSteering.reset(var0);
         var1.set("follow.leaderMoved", true);
         var1.remove("follow.leaderMotionX");
         var1.remove("follow.leaderMotionY");
         var1.remove("follow.leaderMotionZ");
         var1.set("follow.postVehicleRecoveryTicks", 1);
         var1.set("follow.postVehicleCatchupTicks", 360);
         if (var0 != null) {
            NPCMovementUtil.stopMovement(var0, true);
         }
      }
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      var2.remove("melee.regrouping");
      var2.set("follow.slotActive", false);
      IsoMovingObject var3 = var2.getFollowTarget();
      if (var3 == null) {
         PathfindingDebug.event("follow-no-target", var1, "order=" + var2.getOrder());
         var2.remove("follow.dialogueRouteLost");
         var2.remove("follow.dialogueSplit");
         var2.remove("follow.dialogueVehicleLeft");
         var2.set("follow.distantCatchup", false);
         var2.remove("follow.distantCatchupTarget");
         NPCMovementUtil.stopMovement(var1, true);
         log(var1, "no target");
         return BehaviorNode.State.FAILURE;
      } else {
         int var4 = var2.getInt("follow.postVehicleRecoveryTicks", 0);
         if (var4 > 0 && VehicleAccess.recoverPostExitMovement(var1)) {
            var2.remove("follow.postVehicleRecoveryTicks");
         }

         BehaviorNode.State var5 = this.mirrorFollowTargetVehicle(var1, var3, var2);
         if (var5 != null) {
            return var5;
         } else if (WeaponRecovery.tickWhileFollowing(var1, var2)) {
            return BehaviorNode.State.RUNNING;
         } else {
            FollowLeaf.FollowGoal var6 = this.computeFollowGoal(var1, var3, var2);
            boolean var7 = CQBMode.appliesTo(var1, var2);
            int var8 = var2.getInt("follow.postVehicleCatchupTicks", 0);
            boolean var9 = var8 > 0;
            float var10 = var3.getX() - var1.getX();
            float var11 = var3.getY() - var1.getY();
            boolean var12 = !var7
               && var6.rank >= 0
               && this.currentTileZ(var1) == var6.z
               && shouldCatchUpToLeader(
                  var2.get("follow.distantCatchupTarget") == var3 && var2.getBool("follow.distantCatchup", false),
                  var10 * var10 + var11 * var11,
                  (float)Math.hypot(var6.x - var3.getX(), var6.y - var3.getY())
               );
            var2.set("follow.distantCatchup", var12);
            var2.set("follow.distantCatchupTarget", var3);
            FollowLeaf.FollowGoal var13 = !var9 && !var12 ? var6 : this.directCatchupGoal(var3, var6);
            float var14 = this.distanceTo(var1, var13);
            if (PathfindingDebug.isEnabled(var1)) {
               PathfindingDebug.heartbeat(
                  "follow",
                  var1,
                  "target="
                     + var3.getX()
                     + ","
                     + var3.getY()
                     + ","
                     + NavGrid.levelOf(var3)
                     + " goal="
                     + var13.x
                     + ","
                     + var13.y
                     + ","
                     + var13.z
                     + " dist="
                     + var14
                     + " postVehicle="
                     + var9
               );
            }

            if (var9 && this.drivePostVehicleDoorClear(var1, var3, var2, var14)) {
               return BehaviorNode.State.RUNNING;
            } else {
               if (var9) {
                  int var15 = var2.getInt("follow.postVehicleCatchupTicks", 0) - 1;
                  if ((!(var14 <= 1.5F) || !this.hasLineOfSight(var1, var3) || this.directCorridorBlockedByVehicle(var1, var6)) && var15 > 0) {
                     var2.set("follow.postVehicleCatchupTicks", var15);
                  } else {
                     var2.remove("follow.postVehicleCatchupTicks");
                     var9 = false;
                     var13 = var12 ? this.directCatchupGoal(var3, var6) : var6;
                     var14 = this.distanceTo(var1, var13);
                  }
               }

               float var46 = var13.x;
               float var16 = var13.y;
               boolean var17 = var7 && var3 instanceof IsoPlayer && CQBMode.leaderIsMoving((IsoPlayer)var3);
               float var18 = var17 ? 0.25F : (var7 ? 0.75F : (var13.rank >= 0 ? 0.75F : 1.5F));
               float var19 = var17 ? 0.4F : (var7 ? 1.0F : (var13.rank >= 0 ? 1.5F : 2.1F));
               boolean var20 = this.isControlledCharacterOnActualStair(var3);
               boolean var21 = this.canFollowOnSameStair(var1, var3);
               boolean var22 = !var7
                  && var13.rank >= 0
                  && var13.leaderMoved
                  && !var9
                  && !var20
                  && this.currentTileZ(var1) == var13.z
                  && !this.isOnStairTraversal(var1)
                  && !this.isOnStairTraversal(var3);
               boolean var23 = var2.getBool("follow.stopped", false);
               var2.set("follow.slotX", var46);
               var2.set("follow.slotY", var16);
               if (var17
                  || var22
                  || !(var14 < var18) && (!var23 || !(var14 < var19))
                  || !var21 && (!this.hasLineOfSight(var1, var3) || !NavPath.lineWalkable(var1.getX(), var1.getY(), var46, var16, var13.z, false))) {
                  var2.set("follow.stopped", false);
                  int var24 = var2.getInt("follow.nullCooldown", 0);
                  if (var24 > 0) {
                     var2.set("follow.nullCooldown", var24 - 1);
                  }

                  if (var24 > 0 && var2.getInt("follow.stairStalls", 0) >= 3) {
                     float var25 = var2.getFloat("follow.lastTargetX", var3.getX());
                     float var26 = var2.getFloat("follow.lastTargetY", var3.getY());
                     if (NavGrid.levelOf(var3) == var2.getInt("follow.lastTargetZ", NavGrid.levelOf(var3))
                        && (var3.getX() - var25) * (var3.getX() - var25) + (var3.getY() - var26) * (var3.getY() - var26) <= 1.5625F) {
                        NPCMovementUtil.stopMovement(var1, true);
                        return BehaviorNode.State.RUNNING;
                     }

                     var2.set("follow.stairStalls", 0);
                     var2.set("follow.nullCooldown", 0);
                  }

                  NavPath var47 = (NavPath)var2.get("follow.path");
                  boolean var48 = var47 != null && var47.isVerticalTransition(var1.getX(), var1.getY(), this.currentTileZ(var1), 0.4F);
                  boolean var27 = var48 || this.isOnStairTraversal(var1) || var21;
                  int var28 = var2.getInt("follow.stairRecoveryFrames", 0);
                  if (var28 > 0) {
                     if (NavPath.isStairRecoverySurface(var1.getX(), var1.getY(), this.currentTileZ(var1))) {
                        Vector2 var54 = new Vector2(var2.getFloat("follow.stairRecoveryX", 0.0F), var2.getFloat("follow.stairRecoveryY", 0.0F));
                        var2.set("follow.stairRecoveryFrames", var28 - 1);
                        this.applyMove(var1, var3, var2, var54, 0.0F);
                        this.resetStairProgress(var1, var2);
                        return BehaviorNode.State.RUNNING;
                     }

                     var2.set("follow.stairRecoveryFrames", 0);
                     var47 = null;
                     var2.remove("follow.path");
                  }

                  boolean var29 = var21 || !var20 && this.shouldUseDirectSteering(var1, var2, var13, var47, var17);
                  boolean var30 = var27 ? false : this.checkStuck(var1, var2);
                  if (var17 && var29) {
                     var30 = false;
                     var2.set("follow.stuckStreak", 0);
                     var2.set("follow.stuckCooldown", 0);
                     this.resetStuckWindow(var1, var2);
                  }

                  boolean var31 = var2.getInt("follow.stuckCooldown", 0) > 0;
                  if (var30) {
                     var2.set("follow.directMode", false);
                  }

                  boolean var32 = var21 || var29 && !var30 && !var31;
                  if (var32) {
                     NavMover.cancelSearchRequest(var1);
                     clearVehicleEscape(var2);
                     var2.remove("follow.path");
                     if (var21) {
                        var2.set("follow.repathCounter", 0);
                        var2.set("follow.nullCooldown", 0);
                     }

                     var2.set("follow.nullStreak", 0);
                     var2.remove("follow.dialogueRouteLost");
                     boolean var55 = (var17 || var22) && !var9 && !var27;
                     Vector2 var56 = var21
                        ? this.directLine(var1, var3)
                        : (
                           var17 && var55
                              ? CQBMode.movingFormationDirection(var1.getX(), var1.getY(), var46, var16, var13.forwardX, var13.forwardY)
                              : (
                                 var22 && var55
                                    ? movingNormalFormationDirection(var1.getX(), var1.getY(), var46, var16, var13.forwardX, var13.forwardY)
                                    : this.directLineTo(var1, var46, var16)
                              )
                        );
                     if (var22 && var55 && !this.movementProbeClear(var1, var56, var13.z)) {
                        var55 = false;
                        var56 = this.directLineTo(var1, var46, var16);
                     }

                     var2.set("follow.slotActive", var22 && var55 && var56.x * var13.forwardX + var56.y * var13.forwardY > 0.7F);
                     if (var55 && Math.abs(var56.x) < 0.001F && Math.abs(var56.y) < 0.001F) {
                        NPCMovementUtil.stopMovement(var1, false);
                        this.resetStuckWindow(var1, var2);
                        CQBMode.applyFollowPosture(var1, var3, false);
                        return BehaviorNode.State.RUNNING;
                     } else if (var27 && this.shouldQueueForStair(var1, var3, var13, var56)) {
                        NPCMovementUtil.stopMovement(var1, true);
                        this.resetStairProgress(var1, var2);
                        return BehaviorNode.State.RUNNING;
                     } else {
                        boolean var58 = NavPath.isStairRecoverySurface(var1.getX(), var1.getY(), this.currentTileZ(var1));
                        if (var58 && this.stairProgressStalled(var1, var2)) {
                           this.beginStairRecovery(var1, var2, var56);
                           return BehaviorNode.State.RUNNING;
                        } else if (!var27 && this.shouldYieldToFollowerAhead(var1, var3, var13, var17)) {
                           NPCMovementUtil.stopMovement(var1, true);
                           this.resetStuckWindow(var1, var2);
                           CQBMode.applyFollowPosture(var1, var3, false);
                           return BehaviorNode.State.RUNNING;
                        } else {
                           if (!var27 && !var17 && !var22 && !NavSpeedPolicy.requiresPrecision(var1, var56)) {
                              var56 = this.applyFollowerSeparation(var1, var3, var13, var56);
                           }

                           if (!var21 && !var55) {
                              Vector2 var61 = this.smoothDirectSteering(var2, var56);
                              var56 = NavSpeedPolicy.canSteer(var1, var61, 0.95F) ? var61 : var56;
                           } else {
                              var2.set("follow.steerX", var56.x);
                              var2.set("follow.steerY", var56.y);
                           }

                           var56 = NavPath.alignForStair(var1.getX(), var1.getY(), this.currentTileZ(var1), var56);
                           NavInteract.Result var59 = this.interactForNextStep(var1, var3, var13, var56);
                           this.reportPartyBlock(var1, var2, var59);
                           if (var59.suppressesMovement()) {
                              NPCMovementUtil.stopMovement(var1, true);
                              return BehaviorNode.State.RUNNING;
                           } else {
                              if (!var27 && !var55) {
                                 this.applyMoveToward(var1, var3, var2, var56, var14, var13.x, var13.y, var13.z);
                              } else {
                                 this.applyMove(var1, var3, var2, var56, var14);
                              }

                              PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), null);
                              return BehaviorNode.State.RUNNING;
                           }
                        }
                     }
                  } else {
                     if (this.pathBlockedByVehicle(var1, var47)) {
                        var47 = null;
                        var2.remove("follow.path");
                        var2.set("follow.nullCooldown", 0);
                        var2.set("follow.repathCounter", 30);
                        var2.set("follow.directMode", false);
                        this.resetStuckWindow(var1, var2);
                     }

                     if (var47 == null
                        && !var27
                        && var2.getInt("follow.vehicleEscapeFrames", 0) > 0
                        && this.directCorridorBlockedByVehicle(var1, var13)
                        && this.tryVehicleEscape(var1, var3, var13, var2, var14)) {
                        return BehaviorNode.State.RUNNING;
                     } else {
                        var48 = var47 != null && var47.isVerticalTransition(var1.getX(), var1.getY(), this.currentTileZ(var1), 0.4F);
                        var27 = var48 || this.isOnStairTraversal(var1);
                        if (var27) {
                           var30 = false;
                           this.resetStuckWindow(var1, var2);
                           var2.set("follow.stuckStreak", 0);
                        }

                        boolean var33 = false;
                        boolean var34 = false;
                        boolean var35 = var27 && var47 != null && !var47.isComplete();
                        boolean var36 = !var35 && this.shouldRepath(var1, var13.pathX, var13.pathY, var13.pathZ, var2, var47, var30, var13.leaderMoved);
                        if (var36 && !NavMover.reserveSearchSlot(var1)) {
                           if (var47 == null) {
                              NPCMovementUtil.stopMovement(var1, true);
                              this.resetStuckWindow(var1, var2);
                              return BehaviorNode.State.RUNNING;
                           }

                           var36 = false;
                        }

                        if (var36) {
                           PathfindingDebug.event(
                              "follow-repath-request",
                              var1,
                              "goal="
                                 + var13.pathX
                                 + ","
                                 + var13.pathY
                                 + ","
                                 + var13.pathZ
                                 + " reason="
                                 + (var30 ? "stuck" : (var47 == null ? "missing" : "timer"))
                                 + " path="
                                 + followPathInfo(var47)
                                 + " nullCd="
                                 + var2.getInt("follow.nullCooldown", 0)
                                 + " leaderMoved="
                                 + var13.leaderMoved
                           );
                           var34 = var30;
                           int var37 = var30 ? var2.getInt("follow.stuckStreak", 0) + 1 : 0;
                           var2.set("follow.stuckStreak", var37);
                           if (var37 >= 3) {
                              var2.set("follow.stuckStreak", 0);
                              var2.remove("follow.path");
                              this.registerPathFailure(var1, var3, var2);
                              this.resetStuckWindow(var1, var2);
                              NPCMovementUtil.stopMovement(var1, true);
                              return BehaviorNode.State.RUNNING;
                           }

                           NavPath var38 = this.computePath(var1, var13.pathX, var13.pathY, var13.pathZ);
                           if (var38 == null) {
                              var47 = null;
                              var2.remove("follow.path");
                              this.registerPathFailure(var1, var3, var2);
                              PathfindingDebug.event(
                                 "follow-path-search",
                                 var1,
                                 "result=none goal="
                                    + var13.pathX
                                    + ","
                                    + var13.pathY
                                    + ","
                                    + var13.pathZ
                                    + " nullStreak="
                                    + var2.getInt("follow.nullStreak", 0)
                                    + " nullCd="
                                    + var2.getInt("follow.nullCooldown", 0)
                              );
                           } else {
                              var47 = var38;
                              var2.set("follow.nullStreak", 0);
                              var2.remove("follow.dialogueRouteLost");
                              PathfindingDebug.event(
                                 "follow-path-search", var1, "result=ok size=" + var38.size() + " goal=" + var13.pathX + "," + var13.pathY + "," + var13.pathZ
                              );
                           }

                           var2.set("follow.path", var47);
                           var2.set("follow.repathCounter", 0);
                           var2.set("follow.lastTargetX", var13.pathX);
                           var2.set("follow.lastTargetY", var13.pathY);
                           var2.set("follow.lastTargetZ", var13.pathZ);
                           this.resetStuckWindow(var1, var2);
                           if (var30) {
                              var2.set("follow.stuckCooldown", 30);
                           }

                           var33 = true;
                        }

                        boolean var60 = !var27 && this.directCorridorBlockedByVehicle(var1, var13);
                        if ((var47 == null || var47.isComplete()) && var60) {
                           if (this.tryVehicleEscape(var1, var3, var13, var2, var14)) {
                              return BehaviorNode.State.RUNNING;
                           } else {
                              var2.set("follow.nullCooldown", 0);
                              var2.set("follow.repathCounter", 30);
                              NPCMovementUtil.stopMovement(var1, true);
                              PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), null);
                              return BehaviorNode.State.RUNNING;
                           }
                        } else {
                           clearVehicleEscape(var2);
                           if (var47 == null && var2.getInt("follow.nullCooldown", 0) > 0) {
                              if (PathfindingDebug.isEnabled(var1)) {
                                 PathfindingDebug.heartbeat(
                                    "follow:cooldown",
                                    var1,
                                    "route-paused cooldown="
                                       + var2.getInt("follow.nullCooldown", 0)
                                       + " goal="
                                       + var13.pathX
                                       + ","
                                       + var13.pathY
                                       + ","
                                       + var13.pathZ
                                 );
                              }

                              NPCMovementUtil.stopMovement(var1, true);
                              PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), null);
                              return BehaviorNode.State.RUNNING;
                           } else {
                              String var39;
                              Vector2 var62;
                              if (var47 != null && !var47.isComplete()) {
                                 var62 = var47.directionFrom(var1.getX(), var1.getY(), this.currentTileZ(var1), 0.4F);
                                 var48 = var47.isVerticalTransition(var1.getX(), var1.getY(), this.currentTileZ(var1), 0.4F);
                                 var27 = var48 || this.isOnStairTraversal(var1);
                                 if (var62 == null && !var47.isComplete()) {
                                    PathfindingDebug.event(
                                       "follow-checkpoint-invalid",
                                       var1,
                                       "path=" + followPathInfo(var47) + " goal=" + var13.pathX + "," + var13.pathY + "," + var13.pathZ
                                    );
                                    var2.remove("follow.path");
                                    var2.set("follow.nullCooldown", 0);
                                    var2.set("follow.repathCounter", 30);
                                    this.resetStuckWindow(var1, var2);
                                    if (!var27 && this.tryVehicleEscape(var1, var3, var13, var2, var14)) {
                                       return BehaviorNode.State.RUNNING;
                                    }

                                    NPCMovementUtil.stopMovement(var1, true);
                                    PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), null);
                                    return BehaviorNode.State.RUNNING;
                                 }

                                 if (var62 == null) {
                                    var62 = this.directLineTo(var1, var13.pathX, var13.pathY);
                                    var39 = "pathComplete";
                                 } else {
                                    var39 = "wp" + var47.getIndex() + "/" + var47.size();
                                 }
                              } else {
                                 var48 = false;
                                 var27 = this.isOnStairTraversal(var1);
                                 var62 = this.directLineTo(var1, var13.pathX, var13.pathY);
                                 var39 = var47 == null ? "directA*null" : "directComplete";
                              }

                              var62 = NavPath.alignForStair(var1.getX(), var1.getY(), this.currentTileZ(var1), var62);
                              if (!var27 && this.shouldYieldToFollowerAhead(var1, var3, var13, var17)) {
                                 NPCMovementUtil.stopMovement(var1, true);
                                 CQBMode.applyFollowPosture(var1, var3, false);
                                 this.resetStuckWindow(var1, var2);
                                 var2.set("follow.stuckStreak", 0);
                                 PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), var47);
                                 log(
                                    var1,
                                    String.format(
                                       "YIELD slot=%d/%d goal=(%.1f,%.1f) npc=(%.1f,%.1f)", var13.rank + 1, var13.total, var46, var16, var1.getX(), var1.getY()
                                    )
                                 );
                                 return BehaviorNode.State.RUNNING;
                              } else if (var27 && this.shouldQueueForStair(var1, var3, var13, var62)) {
                                 NPCMovementUtil.stopMovement(var1, true);
                                 this.resetStairProgress(var1, var2);
                                 PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), var47);
                                 return BehaviorNode.State.RUNNING;
                              } else if (var27 && this.stairProgressStalled(var1, var2)) {
                                 this.beginStairRecovery(var1, var2, var62);
                                 PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), null);
                                 return BehaviorNode.State.RUNNING;
                              } else {
                                 if (!var27) {
                                    if (!this.isOnStairTraversal(var3) && this.currentTileZ(var1) == NavGrid.levelOf(var3)) {
                                       var2.set("follow.stairStalls", 0);
                                    }

                                    this.resetStairProgress(var1, var2);
                                    if (!var17 && !var22 && !NavSpeedPolicy.requiresPrecision(var1, var62)) {
                                       var62 = this.applyFollowerSeparation(var1, var3, var13, var62);
                                    }
                                 }

                                 NavInteract.Result var40 = this.interactForNextStep(var1, var3, var13, var47, var62);
                                 this.reportPartyBlock(var1, var2, var40);
                                 if (var40 == NavInteract.Result.BLOCKED) {
                                    PathfindingDebug.event(
                                       "follow-interaction-blocked",
                                       var1,
                                       "goal=" + var13.pathX + "," + var13.pathY + "," + var13.pathZ + " path=" + followPathInfo(var47)
                                    );
                                 }

                                 if (var40.suppressesMovement()) {
                                    NPCMovementUtil.stopMovement(var1, true);
                                    PathfindingDebug.heartbeat(
                                       "follow:interaction",
                                       var1,
                                       "movement-suppressed result=" + var40 + " goal=" + var13.pathX + "," + var13.pathY + "," + var13.pathZ
                                    );
                                    PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), var47);
                                    String var64 = "?";

                                    try {
                                       var64 = var1.getCurrentState() != null ? var1.getCurrentState().getClass().getSimpleName() : "null";
                                    } catch (Exception var44) {
                                    }

                                    log(
                                       var1,
                                       String.format("%s dist=%.1f src=%s state=%s npc=(%.1f,%.1f)", var40, var14, var39, var64, var1.getX(), var1.getY())
                                    );
                                    return BehaviorNode.State.RUNNING;
                                 } else {
                                    NavPath.Waypoint var41 = var47 != null ? var47.getCurrent() : null;
                                    if (var27) {
                                       this.applyMove(var1, var3, var2, var62, var14);
                                    } else {
                                       this.applyMoveToward(
                                          var1,
                                          var3,
                                          var2,
                                          var62,
                                          var14,
                                          var41 != null ? var41.x : var13.pathX,
                                          var41 != null ? var41.y : var13.pathY,
                                          var41 != null ? var41.z : var13.pathZ
                                       );
                                    }

                                    PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), var47);
                                    float var42 = var1.playerMoveDir != null ? var1.playerMoveDir.x : 0.0F;
                                    float var43 = var1.playerMoveDir != null ? var1.playerMoveDir.y : 0.0F;
                                    log(
                                       var1,
                                       String.format(
                                          "dist=%.1f stuck=%b%s%s dir=%.2f,%.2f pmDir=%.2f,%.2f src=%s npc=(%.1f,%.1f) tgt=(%.1f,%.1f) nullCd=%d interact=%s",
                                          var14,
                                          var30,
                                          var33 ? (var34 ? " REPATH-STUCK" : " REPATH") : "",
                                          var13.total > 1 ? String.format(" slot=%d/%d goal=(%.1f,%.1f)", var13.rank + 1, var13.total, var46, var16) : "",
                                          var62.x,
                                          var62.y,
                                          var42,
                                          var43,
                                          var39,
                                          var1.getX(),
                                          var1.getY(),
                                          var3.getX(),
                                          var3.getY(),
                                          var24,
                                          var40
                                       )
                                    );
                                    if (PathfindingDebug.isEnabled(var1)) {
                                       PathfindingDebug.heartbeat(
                                          "follow:steering",
                                          var1,
                                          "dir="
                                             + var62.x
                                             + ","
                                             + var62.y
                                             + " applied="
                                             + var42
                                             + ","
                                             + var43
                                             + " source="
                                             + var39
                                             + " goal="
                                             + var13.pathX
                                             + ","
                                             + var13.pathY
                                             + ","
                                             + var13.pathZ
                                             + " checkpoint="
                                             + (var41 == null ? "goal" : var41.x + "," + var41.y + "," + var41.z + ",mandatory:" + var41.mandatory)
                                             + " path="
                                             + followPathInfo(var47)
                                             + " dist="
                                             + var14
                                             + " stuck="
                                             + var30
                                             + " stuckCd="
                                             + var2.getInt("follow.stuckCooldown", 0)
                                             + " stuckStreak="
                                             + var2.getInt("follow.stuckStreak", 0)
                                             + " nullCd="
                                             + var2.getInt("follow.nullCooldown", 0)
                                             + " repath="
                                             + var2.getInt("follow.repathCounter", 0)
                                             + " stair="
                                             + var27
                                             + " interact="
                                             + var40
                                       );
                                    }

                                    return BehaviorNode.State.RUNNING;
                                 }
                              }
                           }
                        }
                     }
                  }
               } else {
                  NavMover.cancelSearchRequest(var1);
                  NPCMovementUtil.stopMovement(var1, true);
                  if (!var7 || !var2.getBool("cqb.watchAim", false)) {
                     var1.faceThisObject(var3);
                  }

                  if (!var7) {
                     try {
                        var1.setSneaking(var3 instanceof IsoPlayer && ((IsoPlayer)var3).isSneaking());
                     } catch (Exception var45) {
                     }
                  }

                  CQBMode.applyFollowPosture(var1, var3, false);
                  var2.set("follow.stopped", true);
                  var2.remove("follow.running");
                  var2.set("follow.directMode", true);
                  var2.remove("follow.path");
                  var2.set("follow.stuckStreak", 0);
                  var2.set("follow.nullStreak", 0);
                  var2.remove("follow.dialogueRouteLost");
                  var2.remove("follow.dialogueSplit");
                  var2.set("follow.nullCooldown", 0);
                  var2.set("follow.stuckCooldown", 0);
                  var2.set("follow.stairRecoveryFrames", 0);
                  this.resetStuckWindow(var1, var2);
                  this.resetStairProgress(var1, var2);
                  PathfindingDebug.event("follow-stopped", var1, "dist=" + var14 + " stopDist=" + var18 + " target=" + var3.getX() + "," + var3.getY());
                  PlayerAvoidanceSteering.yieldIdleFollower(var1);
                  return BehaviorNode.State.SUCCESS;
               }
            }
         }
      }
   }

   private static String followPathInfo(NavPath var0) {
      if (var0 == null) {
         return "none";
      } else {
         return var0.isComplete() ? "complete/" + var0.size() : var0.getIndex() + "/" + var0.size();
      }
   }

   private boolean drivePostVehicleDoorClear(IsoPlayer var1, IsoMovingObject var2, Blackboard var3, float var4) {
      int var5 = var3.getInt("follow.postVehicleDoorClearFrames", 0);
      if (var5 <= 0) {
         return false;
      } else {
         Vector2 var6 = this.normalized(var3.getFloat("follow.vehicleEscapeX", 0.0F), var3.getFloat("follow.vehicleEscapeY", 0.0F));
         if (var6.x * var6.x + var6.y * var6.y <= 1.0E-4F) {
            clearPostVehicleDoorClear(var3);
            return false;
         } else {
            float var7 = var1.getX() - var3.getFloat("follow.postVehicleDoorClearX", var1.getX());
            float var8 = var1.getY() - var3.getFloat("follow.postVehicleDoorClearY", var1.getY());
            if (var7 * var7 + var8 * var8 >= 0.2704F) {
               clearPostVehicleDoorClear(var3);
               return false;
            } else {
               var3.set("follow.postVehicleDoorClearFrames", var5 - 1);
               this.applyMove(var1, var2, var3, var6, var4, true);
               return true;
            }
         }
      }
   }

   private BehaviorNode.State mirrorFollowTargetVehicle(IsoPlayer var1, IsoMovingObject var2, Blackboard var3) {
      if (!(var2 instanceof IsoPlayer)) {
         return null;
      } else if (NPCVehicleDriver.isDriving(var1)) {
         return BehaviorNode.State.RUNNING;
      } else {
         Object var4 = VehicleAccess.getCurrentVehicle((IsoPlayer)var2);
         Object var5 = VehicleAccess.getCurrentVehicle(var1);
         if (var5 == null && ExitVehicleLeaf.isExitInProgress(var3)) {
            return EXIT_VEHICLE.evaluate(var1, var3);
         } else if (var4 != null) {
            if (var1 instanceof IsoNPC && ((IsoNPC)var1).isVehicleEntryActionActive()) {
               return BehaviorNode.State.RUNNING;
            } else if (var5 == var4) {
               var3.remove("follow.dialogueVehicleLeft");
               NPCMovementUtil.stopMovement(var1, true);
               var3.set("follow.stopped", true);
               return BehaviorNode.State.SUCCESS;
            } else if (var5 != null) {
               var3.remove("follow.dialogueVehicleLeft");
               if (!VehicleAccess.hasTimedActions(var1) && !VehicleAccess.isVehicleTransitionActive(var1)) {
                  var3.set("vehicle.returnOrder", Blackboard.OrderType.FOLLOW);
                  return EXIT_VEHICLE.evaluate(var1, var3);
               } else {
                  NPCMovementUtil.stopMovement(var1, true);
                  var3.set("follow.stopped", true);
                  return BehaviorNode.State.RUNNING;
               }
            } else if (var3.getOrder() == Blackboard.OrderType.ENTER_VEHICLE && var3.getVehicleTarget() == var4) {
               var3.remove("follow.dialogueVehicleLeft");
               return BehaviorNode.State.RUNNING;
            } else {
               if (var3.getOrder() == Blackboard.OrderType.ENTER_VEHICLE || var3.getVehicleTarget() != null) {
                  VehicleAccess.clearTimedActions(var1);
                  VehicleAccess.cancelPath(var1);
                  if (var1 instanceof IsoNPC) {
                     ((IsoNPC)var1).endVehicleEntryAction();
                  }

                  var3.clearVehicleOrder();
               }

               float var6 = var2.getX() - var1.getX();
               float var7 = var2.getY() - var1.getY();
               boolean var8 = VehicleAccess.getSpeedKmh(var4) > 1.0F && var6 * var6 + var7 * var7 > 4.0F;
               if (var8 && !var3.getBool("follow.dialogueVehicleLeft", false) && var1 instanceof IsoNPC) {
                  GibberishBridge.emit((IsoNPC)var1, "Party|Party vehicle leaves while the NPC is still outside");
                  var3.set("follow.dialogueVehicleLeft", true);
               } else if (!var8) {
                  var3.remove("follow.dialogueVehicleLeft");
               }

               NPCMovementUtil.stopMovement(var1, true);
               var3.set("follow.stopped", true);
               return BehaviorNode.State.SUCCESS;
            }
         } else {
            var3.remove("follow.dialogueVehicleLeft");
            if (var5 != null && VehicleAccess.isVehicleTransitionActive(var1)) {
               NPCMovementUtil.stopMovement(var1, true);
               var3.set("follow.stopped", true);
               return BehaviorNode.State.RUNNING;
            } else {
               if (var5 != null && VehicleAccess.hasTimedActions(var1)) {
                  VehicleAccess.clearTimedActions(var1);
               }

               if (var3.getOrder() == Blackboard.OrderType.ENTER_VEHICLE || var3.getVehicleTarget() != null) {
                  VehicleAccess.clearTimedActions(var1);
                  VehicleAccess.cancelPath(var1);
                  if (var1 instanceof IsoNPC) {
                     ((IsoNPC)var1).endVehicleEntryAction();
                  }

                  var3.clearVehicleOrder();
               }

               if (var5 != null) {
                  var3.set("vehicle.returnOrder", Blackboard.OrderType.FOLLOW);
                  return EXIT_VEHICLE.evaluate(var1, var3);
               } else {
                  return null;
               }
            }
         }
      }
   }

   private boolean shouldUseDirectSteering(IsoPlayer var1, Blackboard var2, FollowLeaf.FollowGoal var3, NavPath var4, boolean var5) {
      boolean var6;
      if (var5) {
         Vector2 var7 = CQBMode.movingFormationDirection(var1.getX(), var1.getY(), var3.x, var3.y, var3.forwardX, var3.forwardY);
         boolean var8 = Math.abs(var7.x) < 0.001F && Math.abs(var7.y) < 0.001F;
         if (!var8) {
            float var9 = var1.getX() + var7.x * 0.75F;
            float var10 = var1.getY() + var7.y * 0.75F;
            if (VehicleAccess.corridorIntersectsVehicle(var1.getX(), var1.getY(), var9, var10, var3.z, null, 0.22F)) {
               var2.set("follow.directMode", false);
               var2.set("follow.directClearFrames", 0);
               var2.set("follow.directBlockedFrames", 6);
               return false;
            }
         }

         var6 = var8 || this.movementProbeClear(var1, var7, var3.z);
      } else {
         if (this.directCorridorBlockedByVehicle(var1, var3)) {
            var2.set("follow.directMode", false);
            var2.set("follow.directClearFrames", 0);
            var2.set("follow.directBlockedFrames", 2);
            return false;
         }

         var6 = this.directCorridorClear(var1, var3);
      }

      boolean var11 = var2.getBool("follow.directMode", true);
      if (var6) {
         int var13 = var2.getInt("follow.directClearFrames", 0) + 1;
         var2.set("follow.directClearFrames", var13);
         var2.set("follow.directBlockedFrames", 0);
         if (!var11 && var4 != null && !var4.isComplete() && var13 < 8) {
            return false;
         } else {
            var2.set("follow.directMode", true);
            return true;
         }
      } else {
         int var12 = var2.getInt("follow.directBlockedFrames", 0) + 1;
         var2.set("follow.directBlockedFrames", var12);
         var2.set("follow.directClearFrames", 0);
         int var14 = var5 ? 6 : 2;
         if (var11 && var12 < var14 && this.movementProbeClear(var1, this.directLineTo(var1, var3.x, var3.y), var3.z)) {
            return true;
         } else {
            var2.set("follow.directMode", false);
            return false;
         }
      }
   }

   private boolean pathBlockedByVehicle(IsoPlayer var1, NavPath var2) {
      if (var1 != null && var2 != null && !var2.isComplete()) {
         NavPath.Waypoint var3 = var2.getCurrent();
         return var3 != null && this.currentTileZ(var1) == var3.z
            ? VehicleAccess.corridorIntersectsVehicle(var1.getX(), var1.getY(), var3.x, var3.y, var3.z, null, 0.22F)
            : false;
      } else {
         return false;
      }
   }

   private boolean shouldRepath(IsoPlayer var1, float var2, float var3, int var4, Blackboard var5, NavPath var6, boolean var7, boolean var8) {
      int var9 = var5.getInt("follow.repathCounter", 30) + 1;
      var5.set("follow.repathCounter", var9);
      int var10 = var5.getInt("follow.lastTargetZ", Integer.MIN_VALUE);
      float var11 = var5.getFloat("follow.lastTargetX", Float.NaN);
      float var12 = var5.getFloat("follow.lastTargetY", Float.NaN);
      float var13 = var2 - var11;
      float var14 = var3 - var12;
      boolean var15 = var10 != var4 || Float.isNaN(var11) || Float.isNaN(var12) || var13 * var13 + var14 * var14 > 1.5625F;
      if (var15) {
         var5.set("follow.nullCooldown", 0);
         return true;
      } else {
         int var16 = var5.getInt("follow.nullCooldown", 0);
         if (var16 > 0) {
            return false;
         } else if (var6 == null) {
            return true;
         } else if (var7) {
            return true;
         } else if (var6 != null && var6.isComplete()) {
            return true;
         } else {
            return !var8 ? false : var9 >= 30;
         }
      }
   }

   private NavPath computePath(IsoPlayer var1, float var2, float var3, int var4) {
      int var5 = floorTile(var1.getX());
      int var6 = floorTile(var1.getY());
      int var7 = this.currentTileZ(var1);
      int var8 = floorTile(var2);
      int var9 = floorTile(var3);
      return NPCPathfinder.findPath(var1, var5, var6, var7, var8, var9, var4);
   }

   private void registerPathFailure(IsoPlayer var1, IsoMovingObject var2, Blackboard var3) {
      int var4 = Math.min(var3.getInt("follow.nullStreak", 0) + 1, 4);
      int var5 = 120;

      for (int var6 = 1; var6 < var4; var6++) {
         var5 = Math.min(600, var5 * 2);
      }

      var3.set("follow.nullStreak", var4);
      var3.set("follow.nullCooldown", var5);
      if (var4 >= 2 && var1 instanceof IsoNPC && !var3.getBool("follow.dialogueRouteLost", false)) {
         GibberishBridge.emit((IsoNPC)var1, "Party|NPC cannot find a route to the party leader", var2, null, 0, "");
         var3.set("follow.dialogueRouteLost", true);
      }
   }

   private void reportPartyBlock(IsoPlayer var1, Blackboard var2, NavInteract.Result var3) {
      if (var3 != NavInteract.Result.BLOCKED) {
         var2.remove("follow.dialogueSplit");
      } else {
         var2.remove("follow.path");
         var2.set("follow.nullCooldown", 0);
         var2.set("follow.repathCounter", 30);
         var2.set("follow.directMode", false);
         this.resetStuckWindow(var1, var2);
         if (var1 instanceof IsoNPC && !var2.getBool("follow.dialogueSplit", false)) {
            GibberishBridge.emit((IsoNPC)var1, "Party|Party is split by a locked door or impassable route");
            var2.set("follow.dialogueSplit", true);
         }
      }
   }

   private boolean checkStuck(IsoPlayer var1, Blackboard var2) {
      if (PlayerAvoidanceSteering.isYielding(var1)) {
         this.resetStuckWindow(var1, var2);
         return false;
      } else {
         int var3 = var2.getInt("follow.stuckCooldown", 0);
         if (var3 > 0) {
            var2.set("follow.stuckCooldown", var3 - 1);
            if (var3 == 1) {
               this.resetStuckWindow(var1, var2);
            }

            return false;
         } else {
            long var4 = System.currentTimeMillis();
            long var6 = var2.getLong("follow.windowStartedAt", 0L);
            float var8 = var2.getFloat("follow.windowStartX", var1.getX());
            float var9 = var2.getFloat("follow.windowStartY", var1.getY());
            if (var6 != 0L && var4 >= var6) {
               if (var4 - var6 < 750L) {
                  return false;
               } else {
                  float var10 = (float)Math.sqrt((var1.getX() - var8) * (var1.getX() - var8) + (var1.getY() - var9) * (var1.getY() - var9));
                  this.resetStuckWindow(var1, var2);
                  return var10 < 0.1F;
               }
            } else {
               this.resetStuckWindow(var1, var2);
               return false;
            }
         }
      }
   }

   private void resetStuckWindow(IsoPlayer var1, Blackboard var2) {
      var2.set("follow.windowStartedAt", System.currentTimeMillis());
      var2.set("follow.windowStartX", var1.getX());
      var2.set("follow.windowStartY", var1.getY());
   }

   private Vector2 directLine(IsoPlayer var1, IsoMovingObject var2) {
      return this.directLineTo(var1, var2.getX(), var2.getY());
   }

   private Vector2 directLineTo(IsoPlayer var1, float var2, float var3) {
      float var4 = var2 - var1.getX();
      float var5 = var3 - var1.getY();
      float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
      return var6 < 0.1F ? new Vector2(0.0F, 0.0F) : new Vector2(var4 / var6, var5 / var6);
   }

   private boolean directCorridorClear(IsoPlayer var1, FollowLeaf.FollowGoal var2) {
      if (this.currentTileZ(var1) != var2.z) {
         return false;
      } else {
         float var3 = var1.getX();
         float var4 = var1.getY();
         if (!NavPath.lineWalkable(var3, var4, var2.x, var2.y, var2.z)) {
            return false;
         } else if (VehicleAccess.lineIntersectsVehicle(var3, var4, var2.x, var2.y, var2.z, null)) {
            return false;
         } else {
            Vector2 var5 = this.directLineTo(var1, var2.x, var2.y);
            if (Math.abs(var5.x) < 0.001F && Math.abs(var5.y) < 0.001F) {
               return true;
            } else if (!this.lookaheadWalkable(var1, var5, var2.z)) {
               return false;
            } else {
               float var6 = (var2.x - var3) * (var2.x - var3) + (var2.y - var4) * (var2.y - var4);
               if (var6 < 1.0F) {
                  return true;
               } else {
                  float var7 = -var5.y * 0.22F;
                  float var8 = var5.x * 0.22F;
                  return NavPath.lineWalkable(var3 + var7, var4 + var8, var2.x + var7, var2.y + var8, var2.z)
                     && NavPath.lineWalkable(var3 - var7, var4 - var8, var2.x - var7, var2.y - var8, var2.z)
                     && !VehicleAccess.lineIntersectsVehicle(var3 + var7, var4 + var8, var2.x + var7, var2.y + var8, var2.z, null)
                     && !VehicleAccess.lineIntersectsVehicle(var3 - var7, var4 - var8, var2.x - var7, var2.y - var8, var2.z, null);
               }
            }
         }
      }
   }

   private boolean directCorridorBlockedByVehicle(IsoPlayer var1, FollowLeaf.FollowGoal var2) {
      if (this.currentTileZ(var1) != var2.z) {
         return false;
      } else {
         float var3 = var1.getX();
         float var4 = var1.getY();
         if (VehicleAccess.lineIntersectsVehicle(var3, var4, var2.x, var2.y, var2.z, null)) {
            return true;
         } else {
            Vector2 var5 = this.directLineTo(var1, var2.x, var2.y);
            if (Math.abs(var5.x) < 0.001F && Math.abs(var5.y) < 0.001F) {
               return false;
            } else {
               float var6 = var3 + var5.x * 0.75F;
               float var7 = var4 + var5.y * 0.75F;
               if (VehicleAccess.lineIntersectsVehicle(var3, var4, var6, var7, var2.z, null)) {
                  return true;
               } else {
                  float var8 = -var5.y * 0.22F;
                  float var9 = var5.x * 0.22F;
                  return VehicleAccess.lineIntersectsVehicle(var3 + var8, var4 + var9, var2.x + var8, var2.y + var9, var2.z, null)
                     || VehicleAccess.lineIntersectsVehicle(var3 - var8, var4 - var9, var2.x - var8, var2.y - var9, var2.z, null);
               }
            }
         }
      }
   }

   private Vector2 vehicleAvoidanceDir(IsoPlayer var1, FollowLeaf.FollowGoal var2) {
      Vector2 var3 = this.directLineTo(var1, var2.pathX, var2.pathY);
      if (Math.abs(var3.x) < 0.001F && Math.abs(var3.y) < 0.001F) {
         var3 = this.directLineTo(var1, var2.x, var2.y);
      }

      if (Math.abs(var3.x) < 0.001F && Math.abs(var3.y) < 0.001F) {
         return new Vector2(0.0F, 0.0F);
      } else {
         Vector2 var4 = null;
         float var5 = Float.MAX_VALUE;
         float var6 = (float)Math.atan2(var3.y, var3.x);

         for (int var7 = 0; var7 < 16; var7++) {
            float var8 = var6 + (float)(var7 * Math.PI * 2.0 / 16.0);
            Vector2 var9 = new Vector2((float)Math.cos(var8), (float)Math.sin(var8));
            if (this.movementProbeClear(var1, var9, var2.z)) {
               float var10 = var1.getX() + var9.x * 0.75F;
               float var11 = var1.getY() + var9.y * 0.75F;
               float var12 = var2.pathX - var10;
               float var13 = var2.pathY - var11;
               boolean var14 = !VehicleAccess.corridorIntersectsVehicle(var10, var11, var2.pathX, var2.pathY, var2.z, null, 0.22F);
               float var15 = var9.x * var3.x + var9.y * var3.y;
               float var16 = var12 * var12 + var13 * var13 - (var14 ? 4.0F : 0.0F) - var15 * 0.25F;
               if (var16 < var5) {
                  var4 = var9;
                  var5 = var16;
               }
            }
         }

         return var4;
      }
   }

   private boolean tryVehicleEscape(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, Blackboard var4, float var5) {
      if (!this.directCorridorBlockedByVehicle(var1, var3)) {
         return false;
      } else {
         Vector2 var6 = this.stableVehicleEscapeDir(var1, var3, var4);
         if (var6 != null && !(var6.x * var6.x + var6.y * var6.y <= 1.0E-4F)) {
            var4.remove("follow.path");
            var4.set("follow.nullCooldown", 0);
            var4.set("follow.nullStreak", 0);
            var4.set("follow.repathCounter", 30);
            this.resetStuckWindow(var1, var4);
            var4.set("follow.stuckStreak", 0);
            this.applyMove(var1, var2, var4, var6, var5);
            PathDebugRenderer.draw(var1.getX(), var1.getY(), var1.getZ(), null);
            return true;
         } else {
            return false;
         }
      }
   }

   private Vector2 stableVehicleEscapeDir(IsoPlayer var1, FollowLeaf.FollowGoal var2, Blackboard var3) {
      int var4 = var3.getInt("follow.vehicleEscapeFrames", 0);
      float var5 = var3.getFloat("follow.vehicleEscapeX", Float.NaN);
      float var6 = var3.getFloat("follow.vehicleEscapeY", Float.NaN);
      if (var4 > 0 && Float.isFinite(var5) && Float.isFinite(var6)) {
         Vector2 var7 = this.normalized(var5, var6);
         if (this.movementProbeClear(var1, var7, var2.z)) {
            var3.set("follow.vehicleEscapeFrames", var4 - 1);
            return var7;
         }
      }

      Vector2 var8 = this.vehicleAvoidanceDir(var1, var2);
      if (var8 != null && !(var8.x * var8.x + var8.y * var8.y <= 1.0E-4F)) {
         var3.set("follow.vehicleEscapeX", var8.x);
         var3.set("follow.vehicleEscapeY", var8.y);
         var3.set("follow.vehicleEscapeFrames", 48);
         return var8;
      } else {
         clearVehicleEscape(var3);
         return var8;
      }
   }

   private static void clearVehicleEscape(Blackboard var0) {
      if (var0 != null) {
         var0.remove("follow.vehicleEscapeX");
         var0.remove("follow.vehicleEscapeY");
         var0.set("follow.vehicleEscapeFrames", 0);
         clearPostVehicleDoorClear(var0);
      }
   }

   private static void clearPostVehicleDoorClear(Blackboard var0) {
      var0.set("follow.postVehicleDoorClearFrames", 0);
      var0.remove("follow.postVehicleDoorClearX");
      var0.remove("follow.postVehicleDoorClearY");
   }

   private Vector2 normalized(float var1, float var2) {
      float var3 = (float)Math.sqrt(var1 * var1 + var2 * var2);
      return var3 < 0.001F ? new Vector2(0.0F, 0.0F) : new Vector2(var1 / var3, var2 / var3);
   }

   private boolean movementProbeClear(IsoPlayer var1, Vector2 var2, int var3) {
      if (var2 != null && (!(Math.abs(var2.x) < 0.001F) || !(Math.abs(var2.y) < 0.001F))) {
         float var4 = var1.getX() + var2.x * 0.75F;
         float var5 = var1.getY() + var2.y * 0.75F;
         if (!NavPath.corridorWalkable(var1.getX(), var1.getY(), var4, var5, var3)) {
            return false;
         } else {
            IsoGridSquare var6 = var1.getCurrentSquare();
            IsoGridSquare var7 = NavGrid.getSquare(floorTile(var4), floorTile(var5), var3);
            return var6 != null && NavGrid.isWalkable(var7) ? var6 == var7 || NavGrid.canStep(var6, var7) : false;
         }
      } else {
         return false;
      }
   }

   private boolean lookaheadWalkable(IsoPlayer var1, Vector2 var2, int var3) {
      IsoGridSquare var4 = var1.getCurrentSquare();
      if (var4 == null) {
         return false;
      } else {
         float var5 = var1.getX() + var2.x * 0.75F;
         float var6 = var1.getY() + var2.y * 0.75F;
         IsoGridSquare var7 = NavGrid.getSquare(floorTile(var5), floorTile(var6), var3);
         if (!NavGrid.isWalkable(var7)) {
            return false;
         } else {
            return var4 == var7 ? true : NavGrid.canStep(var4, var7);
         }
      }
   }

   private FollowLeaf.FollowGoal computeFollowGoal(IsoPlayer var1, IsoMovingObject var2, Blackboard var3) {
      CQBMode.Formation var4 = !this.isOnStairTraversal(var1) && !this.isOnStairTraversal(var2) ? CQBMode.formationFor(var1, var3) : null;
      if (var4 != null) {
         return !this.isUsableGoal(var4.x, var4.y, var2)
            ? new FollowLeaf.FollowGoal(
               var2.getX(),
               var2.getY(),
               NavGrid.levelOf(var2),
               var2.getX(),
               var2.getY(),
               NavGrid.levelOf(var2),
               var4.rank,
               var4.total,
               var4.travelX,
               var4.travelY,
               false
            )
            : new FollowLeaf.FollowGoal(var4.x, var4.y, var4.z, var4.anchorX, var4.anchorY, var4.z, var4.rank, var4.total, var4.travelX, var4.travelY, false);
      } else {
         List var5 = this.sameFollowGroup(var2);
         int var6 = var5.size();
         int var7 = this.indexOf(var5, var1);
         int var8 = NavGrid.levelOf(var2);
         if (!this.isOnStairTraversal(var1) && !this.isOnStairTraversal(var2)) {
            var7 = Math.max(0, var7);
            var6 = Math.max(1, var6);
            Vector2 var9 = this.targetForward(var2, var3);
            if (this.currentTileZ(var1) != var8) {
               return new FollowLeaf.FollowGoal(var2.getX(), var2.getY(), var8, var2.getX(), var2.getY(), var8, var7, var6, var9.x, var9.y, true);
            } else {
               PartyFormation var10 = PartyFormation.get(var2);
               float var11 = var10.back(var7, normalFollowDistance);
               float var12 = var10.side(var7);
               float var13 = var2.getX() - var9.x * var11 - var9.y * var12;
               float var14 = var2.getY() - var9.y * var11 + var9.x * var12;
               if (!this.isUsableGoal(var13, var14, var2)) {
                  var11 = normalFollowDistance + var7 * 1.25F;
                  var13 = var2.getX() - var9.x * var11;
                  var14 = var2.getY() - var9.y * var11;
                  if (!this.isUsableGoal(var13, var14, var2)) {
                     boolean var15 = false;

                     for (int var16 = 0; var16 < 8; var16++) {
                        double var17 = Math.atan2(-var9.y, -var9.x) + (var16 / 2 + 1) * Math.PI / 4.0 * (var16 % 2 == 0 ? 1 : -1);
                        float var19 = var2.getX() + (float)Math.cos(var17) * normalFollowDistance;
                        float var20 = var2.getY() + (float)Math.sin(var17) * normalFollowDistance;
                        if (this.isUsableGoal(var19, var20, var2)) {
                           var13 = var19;
                           var14 = var20;
                           var15 = true;
                           break;
                        }
                     }

                     if (!var15) {
                        return new FollowLeaf.FollowGoal(
                           var1.getX(), var1.getY(), this.currentTileZ(var1), var2.getX(), var2.getY(), var8, var7, var6, var9.x, var9.y, false
                        );
                     }
                  }
               }

               boolean var24 = var3.getBool("follow.leaderMoved", true);
               return new FollowLeaf.FollowGoal(var13, var14, var8, var2.getX(), var2.getY(), var8, var7, var6, var9.x, var9.y, var24);
            }
         } else {
            return new FollowLeaf.FollowGoal(var2.getX(), var2.getY(), var8, var2.getX(), var2.getY(), var8, var7, Math.max(var6, 1), 0.0F, 0.0F, true);
         }
      }
   }

   public static void setNormalFollowDistance(double var0) {
      normalFollowDistance = Double.isFinite(var0) ? (float)Math.max(1.5, Math.min(6.0, var0)) : 3.0F;
   }

   public static float normalFollowDistance() {
      return normalFollowDistance;
   }

   public static boolean shouldRunFollowing(boolean var0, float var1, boolean var2, float var3) {
      return Float.isFinite(var1) && (var1 > (var0 ? 1.5F : 3.0F) || var2 && var3 >= normalFollowDistance + (var0 ? -0.45F : 0.25F));
   }

   private FollowLeaf.FollowGoal directCatchupGoal(IsoMovingObject var1, FollowLeaf.FollowGoal var2) {
      int var3 = NavGrid.levelOf(var1);
      return new FollowLeaf.FollowGoal(var1.getX(), var1.getY(), var3, var1.getX(), var1.getY(), var3, -1, 1, var2.forwardX, var2.forwardY, true);
   }

   private float distanceTo(IsoPlayer var1, FollowLeaf.FollowGoal var2) {
      float var3 = var2.x - var1.getX();
      float var4 = var2.y - var1.getY();
      return (float)Math.sqrt(var3 * var3 + var4 * var4);
   }

   private Vector2 targetForward(IsoMovingObject var1, Blackboard var2) {
      float var3 = var2.getFloat("follow.leaderMotionX", Float.NaN);
      float var4 = var2.getFloat("follow.leaderMotionY", Float.NaN);
      int var5 = var2.getInt("follow.leaderMotionZ", Integer.MIN_VALUE);
      int var6 = NavGrid.levelOf(var1);
      var2.set("follow.leaderMotionX", var1.getX());
      var2.set("follow.leaderMotionY", var1.getY());
      var2.set("follow.leaderMotionZ", var6);
      boolean var7 = Float.isNaN(var3) || Float.isNaN(var4) || var5 == Integer.MIN_VALUE;
      float var8 = var7 ? 0.0F : var1.getX() - var3;
      float var9 = var7 ? 0.0F : var1.getY() - var4;
      boolean var10 = !var7 && var6 != var5;
      Vector2 var11 = this.movementDirection(var1);
      boolean var12 = var11 != null || !var7 && (var10 || var8 * var8 + var9 * var9 > 6.2500004E-4F);
      long var13 = System.currentTimeMillis();
      if (var12) {
         var2.set("follow.leaderMovingUntil", var13 + 150L);
      }

      var2.set("follow.leaderMoved", var7 || var12 || var13 < var2.getLong("follow.leaderMovingUntil", 0L));
      if (var11 != null) {
         return this.smoothForward(var2, var11.x, var11.y);
      } else {
         float var15 = (float)Math.sqrt(var8 * var8 + var9 * var9);
         if (var12 && var15 > 0.05F) {
            return this.smoothForward(var2, var8 / var15, var9 / var15);
         } else {
            var8 = var2.getFloat("follow.forwardX", Float.NaN);
            var9 = var2.getFloat("follow.forwardY", Float.NaN);
            var15 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            if (!Float.isNaN(var8) && !Float.isNaN(var9) && var15 > 0.05F) {
               return new Vector2(var8 / var15, var9 / var15);
            } else {
               if (var1 instanceof IsoPlayer) {
                  try {
                     Vector2 var16 = ((IsoPlayer)var1).getForwardDirection();
                     if (var16 != null) {
                        var8 = var16.x;
                        var9 = var16.y;
                        var15 = (float)Math.sqrt(var8 * var8 + var9 * var9);
                        if (var15 > 0.05F) {
                           return this.rememberForward(var2, var8 / var15, var9 / var15);
                        }
                     }
                  } catch (Exception var17) {
                  }
               }

               return this.rememberForward(var2, 0.0F, 1.0F);
            }
         }
      }
   }

   private Vector2 smoothForward(Blackboard var1, float var2, float var3) {
      float var4 = var1.getFloat("follow.forwardX", Float.NaN);
      float var5 = var1.getFloat("follow.forwardY", Float.NaN);
      float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
      if (!Float.isNaN(var4) && !Float.isNaN(var5) && !(var6 < 0.05F)) {
         var4 /= var6;
         var5 /= var6;
         float var7 = var4 * var2 + var5 * var3;
         float var8 = this.frameAdjustedBlend(var7 < -0.1F ? 0.65F : 0.22F);
         float var9 = var4 + (var2 - var4) * var8;
         float var10 = var5 + (var3 - var5) * var8;
         float var11 = (float)Math.sqrt(var9 * var9 + var10 * var10);
         return var11 < 0.05F ? this.rememberForward(var1, var2, var3) : this.rememberForward(var1, var9 / var11, var10 / var11);
      } else {
         return this.rememberForward(var1, var2, var3);
      }
   }

   private Vector2 rememberForward(Blackboard var1, float var2, float var3) {
      var1.set("follow.forwardX", var2);
      var1.set("follow.forwardY", var3);
      return new Vector2(var2, var3);
   }

   private Vector2 smoothDirectSteering(Blackboard var1, Vector2 var2) {
      if (var2 == null) {
         return new Vector2(0.0F, 0.0F);
      } else if (Math.abs(var2.x) < 0.001F && Math.abs(var2.y) < 0.001F) {
         return var2;
      } else {
         float var3 = var1.getFloat("follow.steerX", Float.NaN);
         float var4 = var1.getFloat("follow.steerY", Float.NaN);
         float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         if (!Float.isNaN(var3) && !Float.isNaN(var4) && !(var5 < 0.05F)) {
            var3 /= var5;
            var4 /= var5;
            float var6 = this.frameAdjustedBlend(0.45F);
            float var7 = var3 + (var2.x - var3) * var6;
            float var8 = var4 + (var2.y - var4) * var6;
            float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
            if (var9 < 0.05F) {
               return var2;
            } else {
               var7 /= var9;
               var8 /= var9;
               var1.set("follow.steerX", var7);
               var1.set("follow.steerY", var8);
               return new Vector2(var7, var8);
            }
         } else {
            var1.set("follow.steerX", var2.x);
            var1.set("follow.steerY", var2.y);
            return var2;
         }
      }
   }

   public static Vector2 movingNormalFormationDirection(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
      float var7 = var2 - var0;
      float var8 = var3 - var1;
      if (Float.isFinite(var6) && !(var6 < 0.001F)) {
         var4 /= var6;
         var5 /= var6;
         float var15 = var4 + var7 * 0.5F;
         float var10 = var5 + var8 * 0.5F;
         float var11 = (float)Math.sqrt(var15 * var15 + var10 * var10);
         if (var11 < 0.05F) {
            float var12 = (float)Math.hypot(var7, var8);
            return new Vector2(var7 / var12, var8 / var12);
         } else {
            return new Vector2(var15 / var11, var10 / var11);
         }
      } else {
         float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
         return Float.isFinite(var9) && !(var9 < 0.001F) ? new Vector2(var7 / var9, var8 / var9) : new Vector2(0.0F, 0.0F);
      }
   }

   public static boolean shouldCatchUpToLeader(boolean var0, float var1) {
      return !Float.isFinite(var1) ? false : var1 > (var0 ? 36.0F : 64.0F);
   }

   public static boolean shouldCatchUpToLeader(boolean var0, float var1, float var2) {
      if (Float.isFinite(var1) && Float.isFinite(var2)) {
         float var3 = var0 ? Math.max(6.0F, var2 + 1.0F) : Math.max(8.0F, var2 + 3.0F);
         return var1 > var3 * var3;
      } else {
         return false;
      }
   }

   private Vector2 movementDirection(IsoMovingObject var1) {
      if (!(var1 instanceof IsoPlayer)) {
         return null;
      } else {
         Vector2 var2 = ((IsoPlayer)var1).playerMoveDir;
         if (var2 == null) {
            return null;
         } else {
            float var3 = (float)Math.sqrt(var2.x * var2.x + var2.y * var2.y);
            return Float.isFinite(var3) && !(var3 < 0.001F) ? new Vector2(var2.x / var3, var2.y / var3) : null;
         }
      }
   }

   private float frameAdjustedBlend(float var1) {
      try {
         float var2 = GameTime.instance.getRealworldSecondsSinceLastUpdate();
         if (Float.isFinite(var2) && var2 > 0.0F) {
            return 1.0F - (float)Math.pow(1.0F - var1, Math.min(var2, 0.25F) * 60.0F);
         }
      } catch (Throwable var3) {
      }

      return var1;
   }

   private boolean shouldYieldToFollowerAhead(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, boolean var4) {
      if (var3.rank <= 0) {
         return false;
      } else {
         List var5 = this.sameFollowGroup(var2);
         int var6 = this.indexOf(var5, var1);
         if (var6 <= 0) {
            return false;
         } else {
            Vector2 var7 = var4 ? this.normalized(var3.forwardX, var3.forwardY) : this.directLineTo(var1, var3.x, var3.y);
            if (var7.x * var7.x + var7.y * var7.y < 1.0E-4F) {
               return false;
            } else {
               float var8 = 0.99500614F;

               for (int var9 = 0; var9 < var6; var9++) {
                  IsoPlayer var10 = (IsoPlayer)var5.get(var9);
                  if (var10 != null && this.currentTileZ(var10) == this.currentTileZ(var1)) {
                     float var11 = var10.getX() - var1.getX();
                     float var12 = var10.getY() - var1.getY();
                     float var13 = var11 * var11 + var12 * var12;
                     if (!(var13 > var8)) {
                        float var14 = var11 * var7.x + var12 * var7.y;
                        if (!(var14 <= 0.05F)) {
                           float var15 = Math.abs(var11 * var7.y - var12 * var7.x);
                           if (!(var15 > 0.55F)) {
                              return true;
                           }
                        }
                     }
                  }
               }

               return false;
            }
         }
      }
   }

   private boolean shouldQueueForStair(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, Vector2 var4) {
      if (var3.rank > 0 && var4 != null) {
         List var5 = this.sameFollowGroup(var2);
         int var6 = this.indexOf(var5, var1);
         if (var6 <= 0) {
            return false;
         } else {
            int var7 = this.currentTileZ(var1);
            int var8 = Integer.compare(var3.pathZ, var7);
            float var9 = 9.0F;
            float var10 = 2.25F;
            IsoPlayer var11 = (IsoPlayer)var5.get(var6 - 1);
            if (var11 != null && !var11.isDead()) {
               int var12 = this.currentTileZ(var11);
               int var13 = var12 - var7;
               if (Math.abs(var13) > 1) {
                  return false;
               } else {
                  float var14 = var11.getX() - var1.getX();
                  float var15 = var11.getY() - var1.getY();
                  float var16 = var14 * var14 + var15 * var15;
                  if (var13 == 0) {
                     if (var16 > var9) {
                        return false;
                     } else {
                        float var17 = var14 * var4.x + var15 * var4.y;
                        return var17 <= 0.05F ? false : this.isOnActualStair(var11) || var16 < 1.44F;
                     }
                  } else {
                     return var8 != 0 && Integer.signum(var13) == var8 && var16 <= var10 && this.isOnActualStair(var11);
                  }
               }
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private boolean stairProgressStalled(IsoPlayer var1, Blackboard var2) {
      if (PlayerAvoidanceSteering.isYielding(var1)) {
         this.resetStairProgress(var1, var2);
         return false;
      } else {
         float var3 = var2.getFloat("follow.stairProgressX", Float.NaN);
         float var4 = var2.getFloat("follow.stairProgressY", Float.NaN);
         int var5 = var2.getInt("follow.stairProgressZ", Integer.MIN_VALUE);
         int var6 = this.currentTileZ(var1);
         if (!Float.isNaN(var3) && !Float.isNaN(var4) && var5 != Integer.MIN_VALUE) {
            float var7 = var1.getX() - var3;
            float var8 = var1.getY() - var4;
            float var9 = 0.09F;
            if (var6 == var5 && !(var7 * var7 + var8 * var8 >= var9)) {
               int var10 = var2.getInt("follow.stairProgressFrames", 0) + 1;
               var2.set("follow.stairProgressFrames", var10);
               return var10 >= 90;
            } else {
               this.resetStairProgress(var1, var2);
               return false;
            }
         } else {
            this.resetStairProgress(var1, var2);
            return false;
         }
      }
   }

   private void resetStairProgress(IsoPlayer var1, Blackboard var2) {
      var2.set("follow.stairProgressX", var1.getX());
      var2.set("follow.stairProgressY", var1.getY());
      var2.set("follow.stairProgressZ", this.currentTileZ(var1));
      var2.set("follow.stairProgressFrames", 0);
   }

   private void beginStairRecovery(IsoPlayer var1, Blackboard var2, Vector2 var3) {
      int var4 = var2.getInt("follow.stairStalls", 0) + 1;
      var2.set("follow.stairStalls", var4);
      if (var4 >= 3) {
         var2.remove("follow.path");
         var2.set("follow.stairRecoveryFrames", 0);
         var2.set("follow.nullCooldown", 600);
         IsoMovingObject var6 = var2.getFollowTarget();
         if (var6 != null) {
            var2.set("follow.lastTargetX", var6.getX());
            var2.set("follow.lastTargetY", var6.getY());
            var2.set("follow.lastTargetZ", NavGrid.levelOf(var6));
         }

         this.resetStairProgress(var1, var2);
         NPCMovementUtil.stopMovement(var1, true);
      } else {
         Vector2 var5 = NavPath.stairRecoveryDirection(var1.getX(), var1.getY(), this.currentTileZ(var1), var3);
         if (var5 != null) {
            var2.set("follow.stairRecoveryX", var5.x);
            var2.set("follow.stairRecoveryY", var5.y);
            var2.set("follow.stairRecoveryFrames", 24);
         }

         var2.remove("follow.path");
         var2.set("follow.repathCounter", 30);
         var2.set("follow.nullCooldown", 0);
         var2.set("follow.directMode", false);
         this.resetStuckWindow(var1, var2);
         this.resetStairProgress(var1, var2);
         NPCMovementUtil.stopMovement(var1, true);
      }
   }

   private Vector2 applyFollowerSeparation(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, Vector2 var4) {
      if (var3.rank >= 0 && var4 != null) {
         List<IsoPlayer> var5 = this.sameFollowGroup(var2);
         if (var5.size() <= 1) {
            return var4;
         } else {
            float var6 = 0.0F;
            float var7 = 0.0F;
            float var8 = 1.1024998F;

            for (IsoPlayer var10 : var5) {
               if (var10 != null && var10 != var1 && this.currentTileZ(var10) == this.currentTileZ(var1)) {
                  float var11 = var1.getX() - var10.getX();
                  float var12 = var1.getY() - var10.getY();
                  float var13 = var11 * var11 + var12 * var12;
                  if (!(var13 >= var8)) {
                     int var14 = this.indexOf(var5, var10);
                     float var15 = (float)Math.sqrt(Math.max(var13, 1.0E-4F));
                     float var16 = (1.05F - var15) / 1.05F;
                     if (var13 < 1.0E-4F) {
                        float var17 = var3.rank <= var14 ? -1.0F : 1.0F;
                        var6 += -var3.forwardY * var17 * var16;
                        var7 += var3.forwardX * var17 * var16;
                     } else {
                        var6 += var11 / var15 * var16;
                        var7 += var12 / var15 * var16;
                     }
                  }
               }
            }

            if (Math.abs(var6) < 0.001F && Math.abs(var7) < 0.001F) {
               return var4;
            } else {
               float var18 = var4.x + var6 * 1.4F;
               float var19 = var4.y + var7 * 1.4F;
               float var20 = (float)Math.sqrt(var18 * var18 + var19 * var19);
               return var20 < 0.001F ? var4 : new Vector2(var18 / var20, var19 / var20);
            }
         }
      } else {
         return var4;
      }
   }

   public static boolean isLeaderBeyondFenceEdge(float var0, float var1, int var2, int var3, int var4, int var5) {
      return NavGrid.isBeyondEdge(var0, var1, var2, var3, var4, var5);
   }

   private boolean shouldAllowFollowTallFence(IsoMovingObject var1, IsoGridSquare var2, IsoGridSquare var3) {
      return var1 != null
         && var2 != null
         && var3 != null
         && isLeaderBeyondFenceEdge(var1.getX(), var1.getY(), var2.getX(), var2.getY(), var3.getX(), var3.getY());
   }

   private boolean shouldAllowFollowWindow(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, IsoGridSquare var4, IsoGridSquare var5) {
      if (NavGrid.windowEdgeObject(var4, var5) == null) {
         return true;
      } else if (var3.rank >= 0 && !var3.leaderMoved) {
         if (var4 != null && var5 != null && var4.getZ() == NavGrid.levelOf(var2)) {
            float var6 = var2.getX() - var1.getX();
            float var7 = var2.getY() - var1.getY();
            float var8 = 25.0F;
            if (var6 * var6 + var7 * var7 > var8) {
               return true;
            } else {
               float var9 = var2.getX() - (var4.getX() + 0.5F);
               float var10 = var2.getY() - (var4.getY() + 0.5F);
               float var11 = var2.getX() - (var5.getX() + 0.5F);
               float var12 = var2.getY() - (var5.getY() + 0.5F);
               float var13 = var9 * var9 + var10 * var10;
               float var14 = var11 * var11 + var12 * var12;
               return var14 + 0.25F < var13;
            }
         } else {
            return true;
         }
      } else {
         return true;
      }
   }

   private List<IsoPlayer> sameFollowGroup(IsoMovingObject var1) {
      ArrayList var2 = new ArrayList();

      try {
         for (IsoNPC var4 : NPCManager.getInstance().getPhasedInNPCs()) {
            if (var4 != null && !var4.isDead() && NPCManager.isActivePartyMember(var4)) {
               Blackboard var5 = var4.getBlackboard();
               if (var5 != null && var5.getOrder() == Blackboard.OrderType.FOLLOW && var5.getFollowTarget() == var1) {
                  var2.add(var4);
               }
            }
         }

         IsoPlayer var7 = NPCPossession.getOriginalPlayer();
         PlayerAIController var8 = NPCPossession.getOriginalPlayerAI();
         if (var7 != null
            && var8 != null
            && var7.isAlive()
            && var8.getOrder() == PlayerAIController.Order.FOLLOW
            && var8.getFollowTarget() == var1
            && !var2.contains(var7)) {
            var2.add(var7);
         }
      } catch (Exception var6) {
      }

      var2.sort(Comparator.comparing(this::followGroupSortKey));
      return var2;
   }

   private int indexOf(List<IsoPlayer> var1, IsoPlayer var2) {
      for (int var3 = 0; var3 < var1.size(); var3++) {
         if (var1.get(var3) == var2) {
            return var3;
         }
      }

      return -1;
   }

   private String followGroupSortKey(IsoPlayer var1) {
      if (var1 instanceof IsoNPC) {
         String var2 = ((IsoNPC)var1).getNPCId();
         return var2 != null ? "1-" + var2 : "1-" + System.identityHashCode(var1);
      } else {
         return "0-original";
      }
   }

   private boolean isUsableGoal(float var1, float var2, IsoMovingObject var3) {
      int var4 = NavGrid.levelOf(var3);
      IsoGridSquare var5 = NavGrid.getSquare(floorTile(var1), floorTile(var2), var4);
      return !NavGrid.isWalkable(var5)
         ? false
         : NavPath.lineWalkable(var3.getX(), var3.getY(), var1, var2, var4, false)
            && !VehicleAccess.lineIntersectsVehicle(var3.getX(), var3.getY(), var1, var2, var4, null);
   }

   private boolean hasLineOfSight(IsoPlayer var1, IsoMovingObject var2) {
      int var3 = this.currentTileZ(var1);
      return var3 != NavGrid.levelOf(var2)
         ? false
         : !NavGrid.lineBlocked(var1.getX(), var1.getY(), var2.getX(), var2.getY(), var3)
            && !VehicleAccess.lineIntersectsVehicle(var1.getX(), var1.getY(), var2.getX(), var2.getY(), var3, null);
   }

   private int currentTileZ(IsoPlayer var1) {
      return NavGrid.levelOf(var1);
   }

   private boolean isOnStairTraversal(IsoMovingObject var1) {
      if (var1 == null) {
         return false;
      } else {
         IsoGridSquare var2 = NavGrid.getSquare(floorTile(var1.getX()), floorTile(var1.getY()), NavGrid.levelOf(var1));
         return NavGrid.isStairTraversalSquare(var2);
      }
   }

   private boolean isOnActualStair(IsoMovingObject var1) {
      if (var1 == null) {
         return false;
      } else {
         IsoGridSquare var2 = NavGrid.getSquare(floorTile(var1.getX()), floorTile(var1.getY()), NavGrid.levelOf(var1));
         return NavGrid.isStair(var2);
      }
   }

   private boolean isControlledCharacterOnActualStair(IsoMovingObject var1) {
      if (!(var1 instanceof IsoPlayer)) {
         return false;
      } else {
         IsoPlayer var2 = (IsoPlayer)var1;
         return NPCPossession.isControlledCharacter(var2) && this.isOnActualStair(var2);
      }
   }

   private boolean canFollowOnSameStair(IsoPlayer var1, IsoMovingObject var2) {
      if (!this.isOnActualStair(var1) && !this.isOnActualStair(var2)) {
         return false;
      } else {
         IsoGridSquare var3 = NavGrid.staircaseTopForSurface(var1.getCurrentSquare());
         IsoGridSquare var4 = NavGrid.staircaseTopForSurface(var2.getCurrentSquare());
         return var3 != null && var3 == var4;
      }
   }

   private void applyMove(IsoPlayer var1, IsoMovingObject var2, Blackboard var3, Vector2 var4, float var5) {
      this.applyMove(var1, var2, var3, var4, var5, false);
   }

   private void applyMove(IsoPlayer var1, IsoMovingObject var2, Blackboard var3, Vector2 var4, float var5, boolean var6) {
      this.applyMove(var1, var2, var3, var4, var5, var6, Float.NaN, Float.NaN, Integer.MIN_VALUE);
   }

   private void applyMoveToward(IsoPlayer var1, IsoMovingObject var2, Blackboard var3, Vector2 var4, float var5, float var6, float var7, int var8) {
      this.applyMove(var1, var2, var3, var4, var5, false, var6, var7, var8);
   }

   private void applyMove(IsoPlayer var1, IsoMovingObject var2, Blackboard var3, Vector2 var4, float var5, boolean var6, float var7, float var8, int var9) {
      boolean var10 = CQBMode.appliesTo(var1, var3);
      boolean var11 = var10 && var3.getBool("cqb.watchAim", false);
      if (!var11 && (Math.abs(var4.x) > 0.001F || Math.abs(var4.y) > 0.001F)) {
         float var12 = (float)Math.toDegrees(Math.atan2(var4.y, var4.x));

         try {
            var1.setDirectionAngle(var12);
         } catch (Exception var17) {
         }
      }

      if (var6) {
         NPCMovementUtil.manualMovementUrgent(var1, var4);
      } else if (Float.isFinite(var7) && Float.isFinite(var8)) {
         NPCMovementUtil.manualMovementToward(var1, var4, true, var7, var8, var9);
      } else {
         NPCMovementUtil.manualMovement(var1, var4, true);
      }

      boolean var18 = !var10
         && this.movementDirection(var2) != null
         && var2 instanceof IsoPlayer
         && (((IsoPlayer)var2).isRunning() || ((IsoPlayer)var2).isSprinting());
      float var13 = var3.getBool("follow.slotActive", false)
         ? Math.max(
            0.0F,
            (var3.getFloat("follow.slotX", var1.getX()) - var1.getX()) * var3.getFloat("follow.forwardX", 0.0F)
               + (var3.getFloat("follow.slotY", var1.getY()) - var1.getY()) * var3.getFloat("follow.forwardY", 0.0F)
         )
         : var5;
      boolean var14 = var10
         ? var5 > 3.0F && var3.getInt("enemyCount", 0) <= 0
         : shouldRunFollowing(var3.getBool("follow.running", false), var13, var18, (float)Math.hypot(var1.getX() - var2.getX(), var1.getY() - var2.getY()));
      var3.set("follow.running", var14);
      NavSpeedPolicy.apply(var1, var1.playerMoveDir, var14);
      if (!var10 && var2 instanceof IsoPlayer) {
         try {
            var1.setSneaking(((IsoPlayer)var2).isSneaking());
         } catch (Exception var16) {
         }
      }

      CQBMode.applyFollowPosture(var1, var2, true);
   }

   private NavInteract.Result interactForNextStep(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, Vector2 var4) {
      return this.interactForNextStep(var1, var2, var3, null, var4);
   }

   private NavInteract.Result interactForNextStep(IsoPlayer var1, IsoMovingObject var2, FollowLeaf.FollowGoal var3, NavPath var4, Vector2 var5) {
      try {
         IsoGridSquare var6 = var1.getCurrentSquare();
         if (var6 != null && var5 != null && (!(Math.abs(var5.x) <= 0.001F) || !(Math.abs(var5.y) <= 0.001F))) {
            int var7 = (int)Math.signum(var5.x);
            int var8 = (int)Math.signum(var5.y);
            int var9 = Math.abs(var5.x) >= Math.abs(var5.y) ? var7 : 0;
            int var10 = var9 == 0 ? var8 : 0;
            if (var9 == 0 && var10 == 0) {
               var9 = var7;
               var10 = var8;
            }

            IsoGridSquare var11 = var4 != null ? var4.nextInteractionSquare(var1.getX(), var1.getY(), this.currentTileZ(var1)) : null;
            if (var11 == null) {
               var11 = NavGrid.getSquare(var6.getX() + var9, var6.getY() + var10, var6.getZ());
            }

            return !this.shouldAllowFollowWindow(var1, var2, var3, var6, var11)
               ? NavInteract.Result.BLOCKED
               : NavInteract.tryInteract(var1, var6, var11, this.shouldAllowFollowTallFence(var2, var6, var11));
         } else {
            return NavInteract.Result.NONE;
         }
      } catch (Exception var12) {
         return NavInteract.Result.NONE;
      }
   }

   private static int floorTile(float var0) {
      return (int)Math.floor(var0);
   }

   private static void log(IsoPlayer var0, String var1) {
   }

   private static final class FollowGoal {
      final float x;
      final float y;
      final int z;
      final float pathX;
      final float pathY;
      final int pathZ;
      final int rank;
      final int total;
      final float forwardX;
      final float forwardY;
      final boolean leaderMoved;

      FollowGoal(float var1, float var2, int var3, float var4, float var5, int var6, int var7, int var8, float var9, float var10, boolean var11) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.pathX = var4;
         this.pathY = var5;
         this.pathZ = var6;
         this.rank = var7;
         this.total = var8;
         this.forwardX = var9;
         this.forwardY = var10;
         this.leaderMoved = var11;
      }
   }
}
