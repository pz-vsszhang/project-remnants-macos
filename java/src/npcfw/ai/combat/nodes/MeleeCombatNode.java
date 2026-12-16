package npcfw.ai.combat.nodes;

import java.util.ArrayList;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatLocomotion;
import npcfw.ai.combat.CombatMath;
import npcfw.ai.combat.CombatProfile;
import npcfw.ai.combat.CombatSurvival;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.CombatTargetState;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.StaggerPressure;
import npcfw.ai.combat.TargetSelector;
import npcfw.core.IsoNPC;
import npcfw.core.NPCController;
import npcfw.debug.CombatTracker;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.utils.NPCCombatAudio;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.CombatManager;
import zombie.WorldSoundManager;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.core.skinnedmodel.animation.AnimationPlayer;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.LosUtil;
import zombie.iso.Vector2;
import zombie.iso.Vector3;

public class MeleeCombatNode extends BehaviorNode {
   private static final float W_ERROR = 1.2F;
   private static final float W_PREDICT = 0.3F;
   private static final float PREDICT_T = 0.25F;
   private static final float SMOOTH_A = 0.5F;
   private static final float DEADBAND = 0.15F;
   private static final float WALL_PROBE = 1.5F;
   private static final String BB_PVX = "sp.pvx";
   private static final String BB_PVY = "sp.pvy";
   private static final String BB_PTX = "sp.ptx";
   private static final String BB_PTY = "sp.pty";
   private static final String BB_VX = "sp.vx";
   private static final String BB_VY = "sp.vy";
   private static final String BB_TRACKED_TARGET = "sp.target";
   private static final String BB_TARGET_SAMPLE_AT = "sp.targetSampleAt";
   private static final String BB_SPACING_SAMPLE_AT = "sp.sampleAt";
   private static final float DEAD_IN_MULT = 0.95F;
   private static final float DEAD_OUT_MULT = 1.15F;
   private static final float DEAD_BAND_MIN = 0.2F;
   private static final float APPROACH_MIN_FORWARD_WEIGHT = 0.35F;
   private static final float STAGGER_MIN_FORWARD_WEIGHT = 0.85F;
   private static final float ENGAGE_MARGIN = 0.2F;
   private static final float STANCE_MIN_DIST = 1.3F;
   private static final float STANCE_MAX_DIST = 3.5F;
   private static final float STANCE_HYSTERESIS = 0.35F;
   private static final float DOWNED_BRAKE_MARGIN = 0.4F;
   private static final float DOWNED_BRAKE_HYSTERESIS = 0.25F;
   private static final long AIM_UP_MS = 135L;
   private static final long SHOVE_CD_MS = 500L;
   private static final float SHOVE_RANGE = 1.6F;
   private static final int SHOVE_THRESH = 2;
   private static final float BITE_RANGE = 1.0F;
   private static final float IMMEDIATE_SELF_DEFENSE_RANGE = 1.3F;
   private static final float FLOOR_STOMP_RANGE = 0.58F;
   private static final float CRAWLER_SPACING_RANGE = 2.6F;
   private static final float CRAWLER_SPACING_WEIGHT = 1.05F;
   private static final float STOMP_ANCHOR_DEADBAND_SQ = 0.0064F;
   private static final float STOMP_ANCHOR_MAX_OFFSET_SQ = 1.44F;
   private static final long STOMP_LOCK_MS = 350L;
   private static final long ATTACK_PENDING_MS = 350L;
   private static final float[] POSITION_OFFSETS_DEG = new float[]{0.0F, 30.0F, -30.0F, 60.0F, -60.0F, 100.0F, -100.0F, 180.0F};
   private static final int POSITION_ALL_MASK = (1 << POSITION_OFFSETS_DEG.length) - 1;
   private static final String BB_AIM = "melee.aimStartedAt";
   private static final String BB_LAST_SHOVE = "melee.lastShoveMs";
   private static final String BB_RETREATING = "melee.retreating";
   private static final String BB_RETREAT_X = "melee.retreatX";
   private static final String BB_RETREAT_Y = "melee.retreatY";
   private static final String BB_RETREAT_T = "melee.retreatUntil";
   private static final String BB_RETREAT_CD = "melee.retreatCooldownMs";
   private static final String BB_STOMP_TARGET = "melee.stompTarget";
   private static final String BB_STOMP_X = "melee.stompX";
   private static final String BB_STOMP_Y = "melee.stompY";
   private static final String BB_STOMP_Z = "melee.stompZ";
   private static final String BB_STOMP_LOCK_UNTIL = "melee.stompLockUntil";
   private static final String BB_ATTACK_PENDING = "melee.attackPendingUntil";
   private static final String BB_POSITION_TARGET = "melee.positionTarget";
   private static final String BB_POSITION_X = "melee.positionX";
   private static final String BB_POSITION_Y = "melee.positionY";
   private static final String BB_POSITION_TARGET_X = "melee.positionTargetX";
   private static final String BB_POSITION_TARGET_Y = "melee.positionTargetY";
   private static final String BB_POSITION_INDEX = "melee.positionIndex";
   private static final String BB_POSITION_UNTIL = "melee.positionUntil";
   private static final String BB_REJECTED_POSITION_TARGET = "melee.rejectedPositionTarget";
   private static final String BB_REJECTED_POSITION_TARGET_X = "melee.rejectedPositionTargetX";
   private static final String BB_REJECTED_POSITION_TARGET_Y = "melee.rejectedPositionTargetY";
   private static final String BB_REJECTED_POSITION_MASK = "melee.rejectedPositionMask";
   private static final long POSITION_COMMIT_MS = 550L;
   private static final float POSITION_TARGET_MOVE_SQ = 0.20249999F;
   private static final String NAV_PREFIX = "meleeApproach";

   public MeleeCombatNode() {
      super("MeleeCombat");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      if (!VehicleAccess.hasTimedActions(var1) && (!NPCController.has(var1) || !NPCController.get(var1).isEquipping()) && !CombatTactics.incapacitated(var1)) {
         NPCVirtualAim.clear(var1, var2);
         IsoMovingObject var3 = var2.getMovingObject("bestTarget");
         if (!CombatTargetState.isCombatAttackable(var3)) {
            clearFirearmApproach(var2);
            var2.remove("bestTarget");
            var2.remove("melee.aimStartedAt");
            var2.remove("melee.attackPendingUntil");
            StaggerPressure.clear(var2);
            clearStompAnchor(var2);
            clearCommittedPosition(var2);
            clearRejectedPositions(var2);
            NPCMovementUtil.clearGroundAttackState(var1);
            return BehaviorNode.State.FAILURE;
         } else if (NavGrid.hasFenceBetween(var1, var3)) {
            TargetSelector.reportMeleeTargetBlocked(var1, var2, var3);
            clearCommittedPosition(var2);
            clearRejectedPositions(var2);
            NPCMovementUtil.clearGroundAttackState(var1);
            NPCMovementUtil.stopMovement(var1, false);
            return BehaviorNode.State.SUCCESS;
         } else if (var1 instanceof IsoNPC && ((IsoNPC)var1).isCombatAttackInterrupted()) {
            clearFirearmApproach(var2);
            var2.remove("melee.aimStartedAt");
            var2.remove("melee.attackPendingUntil");
            StaggerPressure.clear(var2);
            clearCommittedPosition(var2);
            clearRejectedPositions(var2);
            NPCMovementUtil.clearGroundAttackState(var1);
            NPCMovementUtil.stopMovement(var1, false);
            return BehaviorNode.State.SUCCESS;
         } else {
            long var4 = System.currentTimeMillis();
            if (!var1.isPerformingAttackAnimation() && !var1.isPerformingShoveAnimation()) {
               isAttackPending(var2, var4);
            } else {
               var2.remove("melee.attackPendingUntil");
            }

            HandWeapon var6 = currentMelee(var1);
            boolean var7 = var6 != null && !isBareHandsWeapon(var6);
            float var8 = CombatMath.effectiveMeleeRange(var1, var6);
            float var9 = CombatMath.reliableMeleeRange(var8) * 0.95F;
            float var10 = var8 * 0.95F;
            float var11 = var7 ? Math.max(0.58F, CombatMath.reliableMeleeRange(var8)) : 0.58F;
            float var12 = var1.getX();
            float var13 = var1.getY();
            float var14 = var3.getX();
            float var15 = var3.getY();
            float var16 = var14 - var12;
            float var17 = var15 - var13;
            float var18 = (float)Math.sqrt(var16 * var16 + var17 * var17);
            boolean var19 = var3 instanceof IsoZombie && CombatTargetState.isPostureTransition((IsoZombie)var3);
            boolean var20 = CombatTargetState.isGroundAttackable(var3);
            MeleeCombatNode.StompAnchor var21 = var20 && !var7 && var3 instanceof IsoZombie ? updateStompAnchor(var2, var3, var4) : null;
            if (var21 != null) {
               var14 = var21.x;
               var15 = var21.y;
               var16 = var14 - var12;
               var17 = var15 - var13;
               var18 = (float)Math.hypot(var16, var17);
            } else {
               clearStompAnchor(var2);
            }

            boolean var22 = CombatTargetState.isStandingShoveTarget(var3);
            int var23 = Math.max(1, var2.getInt("enemyCount", 1));
            boolean var24 = CombatTargetState.isTemporarilyVulnerable(var3);
            boolean var25 = CombatTargetState.isActivelyAttacking(var3, var1);
            float var26 = estimatedClosingSpeed(var3, var16, var17, var18);
            boolean var27 = var3 instanceof IsoZombie && ((IsoZombie)var3).speedType == 1;
            float var28 = combatStanceDistance(var8, var23, var25, var24, var20, var27, var26, var1.isAiming());
            if (var3 instanceof IsoPlayer && var25 && TargetSelector.canObserve(var1, var2, var3)) {
               var28 = Math.max(var28, CombatMath.observedMeleeRange(var3) + 0.5F);
            }

            ArrayList var29 = (ArrayList)var2.get("dangerousTargets");
            boolean var30 = StaggerPressure.update(var1, var2, var3, var29, var4);
            boolean var31 = StaggerPressure.shouldCharge(var30, var23);
            boolean var32 = shouldRushDownedTarget(var20 && CombatTargetState.isTransientlyDown(var3), var23, var18, var11, var1.isAimAtFloor());
            boolean var33 = NavGrid.levelOf(var1) != NavGrid.levelOf(var3) || !NavPath.corridorWalkable(var12, var13, var14, var15, NavGrid.levelOf(var1));
            if (approachFirearm(var1, var2, var3, var6, var8, var4)) {
               return BehaviorNode.State.SUCCESS;
            } else {
               boolean var34 = var2.get("melee.rushTarget") == var3 && var4 < var2.getLong("melee.rushUntil", 0L);
               if (disengage(var1, var2, var3, var6, var8, var30 || var34, var4)) {
                  return BehaviorNode.State.SUCCESS;
               } else {
                  if (!var33) {
                     clearRejectedPositions(var2);
                  }

                  if (var21 != null && maintainStompLock(var1, var2, var3, var21, var4)) {
                     return BehaviorNode.State.SUCCESS;
                  } else {
                     MeleeCombatNode.MeleePosition var35 = !var20 || var33 || var21 == null && var23 > 1 && !var30
                        ? committedPosition(var1, var2, var3, var29, var9, var20, var33, var4)
                        : new MeleeCombatNode.MeleePosition(var14, var15, -1);
                     if (var35 == null && !var33 && var18 <= 1.3F) {
                        var35 = new MeleeCombatNode.MeleePosition(var12, var13, -1);
                     }

                     if (var35 == null) {
                        clearCommittedPosition(var2);
                        clearRejectedPositions(var2);
                        TargetSelector.reportMeleeTargetBlocked(var1, var2, var3);
                        NPCMovementUtil.stopMovement(var1, false);
                        return BehaviorNode.State.SUCCESS;
                     } else {
                        float var36 = var35.x;
                        float var37 = var35.y;
                        if (var31 && !var33) {
                           var36 = var14;
                           var37 = var15;
                           clearCommittedPosition(var2);
                        }

                        if (!var20) {
                           clearStompAnchor(var2);
                        }

                        if (var33) {
                           var2.remove("melee.aimStartedAt");
                           StaggerPressure.clear(var2);
                           NPCMovementUtil.clearGroundAttackState(var1);
                           if (!var1.isPerformingAttackAnimation() && !var1.isPerformingShoveAnimation()) {
                              exitStance(var1);
                              moveTowardCombatPosition(var1, var2, var3, var36, var37, NavGrid.levelOf(var3), false);
                           }

                           return BehaviorNode.State.SUCCESS;
                        } else {
                           if (!var1.isPerformingAttackAnimation() && !var1.isPerformingShoveAnimation()) {
                              CombatLocomotion.watch(var1, var14, var15);
                           }

                           IsoGridSquare var38 = var3.getCurrentSquare();
                           if (var38 != null) {
                              var1.setAttackTargetSquare(var38);
                           }

                           boolean var39 = var19
                              && (var1.isPerformingAttackAnimation() || var1.isPerformingShoveAnimation() || ((IsoZombie)var3).isOnFloor())
                              && (var1.targetOnGround == null || var1.targetOnGround == var3);
                           if (!var39) {
                              if (var32) {
                                 NPCMovementUtil.clearGroundAttackState(var1);
                              } else if (var20 && var7) {
                                 setGroundWeaponIntent(var1, var3, var18);
                              } else if (var20) {
                                 setStompIntent(var1, var3, var18);
                              } else {
                                 NPCMovementUtil.clearGroundAttackState(var1);
                              }
                           }

                           if (var18 > var28) {
                              exitStance(var1);
                              moveTowardCombatPosition(var1, var2, var3, var36, var37, NavGrid.levelOf(var3), var31 || var32);
                              var2.remove("melee.aimStartedAt");
                              return BehaviorNode.State.SUCCESS;
                           } else {
                              NavMover.clear(var2, "meleeApproach");
                              enterStance(var1, var6);
                              if (var20 && var18 > var11) {
                                 if (var32) {
                                    exitStance(var1);
                                 }

                                 primeAim(var2, var4, 135L);
                                 moveTowardCombatPosition(var1, var2, var3, var36, var37, NavGrid.levelOf(var3), var32);
                                 return BehaviorNode.State.SUCCESS;
                              } else {
                                 int var40 = 0;
                                 boolean var41 = false;
                                 if (var29 != null) {
                                    for (int var42 = 0; var42 < var29.size(); var42++) {
                                       IsoZombie var43 = (IsoZombie)var29.get(var42);
                                       float var44 = distSq(var1, var43);
                                       if (CombatTargetState.isStandingShoveTarget(var43) && var44 < 2.5600002F) {
                                          var40++;
                                       }

                                       if (CombatTargetState.isStandingShoveTarget(var43) && var44 < 2.25F) {
                                          try {
                                             if (var43.getTarget() == var1 && var44 <= 1.0F && var43.isZombieAttacking(var1)) {
                                                var41 = true;
                                             }
                                          } catch (Exception var59) {
                                          }
                                       }
                                    }
                                 }

                                 long var61 = getLong(var2, "melee.lastShoveMs");
                                 boolean var62 = isAttackLocked(var1, var2, var4);
                                 boolean var45 = !var1.isPerformingShoveAnimation() && !var62 && var4 - var61 >= 500L;
                                 boolean var46 = false;
                                 if (var20 && !var7 && var45 && var18 <= 0.58F) {
                                    var46 = true;
                                 } else if (!var22 || !var45 || !var41 && (!var25 || !(var18 <= 1.0F))) {
                                    if (var22 && !var7 && var30 && var45 && var18 <= 1.6F) {
                                       var46 = true;
                                    } else if (var22
                                       && var45
                                       && !var1.isPerformingAttackAnimation()
                                       && (var40 >= 2 || var6 == null && var18 <= 1.6F && (var40 >= 1 || var3 instanceof IsoPlayer))
                                       && var1.getMeleeDelay() <= 0.0F) {
                                       var46 = true;
                                    }
                                 } else {
                                    var46 = true;
                                 }

                                 if (var46
                                    && var45
                                    && !var19
                                    && (var21 != null ? var18 <= 0.58F && !var33 : CombatMath.canMeleeContact(var1, var3, var20 ? 0.58F : 1.6F))
                                    && var1.getDotWithForwardDirection(var14, var15) >= 0.8F) {
                                    NPCMovementUtil.stopMovement(var1);
                                    if (var20) {
                                       facePoint(var1, var14, var15);
                                       setStompIntent(var1, var3, var18);
                                    } else {
                                       NPCMovementUtil.clearGroundAttackState(var1);
                                    }

                                    try {
                                       if (var1 instanceof IsoNPC) {
                                          ((IsoNPC)var1).beginAutonomousCombatAttack();
                                       }

                                       var1.setAttackStarted(false);
                                       var1.setInitiateAttack(false);
                                       var1.setDoShove(true);
                                       var1.setVariable("NPCFWShoveSound", true);
                                       var1.clearVariable("PlayedSwingSound");
                                       var1.clearVariable("PlayerVoiceSound");
                                       playAutonomousNpcAttackSound(var1, var20 ? "AttackStomp" : "AttackShove");
                                       if (var20) {
                                          primeStompCollision(var1, var3, var18);
                                       }

                                       var1.getActionContext().reportEvent("EventAttack");
                                       commitAttackInput(var1, true);
                                       var2.set("melee.attackPendingUntil", var4 + 350L);
                                       if (var21 != null) {
                                          lockStompAnchor(var2, var3, var21, var4);
                                       }
                                    } catch (Exception var58) {
                                       var2.remove("melee.attackPendingUntil");
                                       CombatTracker.get(var1).logEvent("shove pressedAttack threw: " + var58.getClass().getSimpleName());
                                    }

                                    var2.set("melee.lastShoveMs", var4);
                                    var2.remove("melee.aimStartedAt");
                                    CombatTracker.get(var1).logEvent("SHOVE close=" + var40);
                                    return BehaviorNode.State.SUCCESS;
                                 } else if (var20 && !var7 && var18 <= 0.58F) {
                                    NPCMovementUtil.stopMovement(var1);
                                    facePoint(var1, var14, var15);
                                    setStompIntent(var1, var3, var18);
                                    primeAim(var2, var4, StaggerPressure.requiredAimMillis(135L, var30));
                                    return BehaviorNode.State.SUCCESS;
                                 } else {
                                    if (!var1.isPerformingShoveAnimation() && !var1.isPerformingAttackAnimation()) {
                                       var1.setDoShove(false);
                                    }

                                    this.applySpacingController(
                                       var1,
                                       var2,
                                       var3,
                                       var29,
                                       var12,
                                       var13,
                                       var14,
                                       var15,
                                       var36,
                                       var37,
                                       var18,
                                       var8,
                                       var9,
                                       var10,
                                       var4,
                                       var20,
                                       var24,
                                       var25,
                                       var30,
                                       var31
                                    );
                                    if (var19) {
                                       var2.remove("melee.aimStartedAt");
                                       return BehaviorNode.State.SUCCESS;
                                    } else {
                                       long var47 = StaggerPressure.requiredAimMillis(135L, var30);
                                       if (var20) {
                                          primeAim(var2, var4, var47);
                                       }

                                       if (isAttackLocked(var1, var2, var4)) {
                                          if (!var30 && !var20) {
                                             var2.remove("melee.aimStartedAt");
                                          } else {
                                             primeAim(var2, var4, var47);
                                          }

                                          return BehaviorNode.State.SUCCESS;
                                       } else if (var1.isPerformingAttackAnimation()) {
                                          var2.remove("melee.aimStartedAt");
                                          return BehaviorNode.State.SUCCESS;
                                       } else if (!(var1.getMeleeDelay() > 0.0F) && !(var1.getRecoilDelay() > 0.0F)) {
                                          float var49 = var30 ? StaggerPressure.strikeRange(var8) : CombatMath.reliableMeleeRange(var8);
                                          boolean var50 = CombatMath.canMeleeContact(var1, var3, var20 ? var11 : var49);
                                          if (!var50) {
                                             primeAim(var2, var4, var47);
                                             return BehaviorNode.State.SUCCESS;
                                          } else if (var6 == null) {
                                             primeAim(var2, var4, var47);
                                             return BehaviorNode.State.SUCCESS;
                                          } else if (var1.getDotWithForwardDirection(var14, var15) < Math.max(0.8F, var6.getMinAngle())) {
                                             primeAim(var2, var4, var47);
                                             return BehaviorNode.State.SUCCESS;
                                          } else {
                                             long var51 = var2.getLong("melee.aimStartedAt", 0L);
                                             if (var51 <= 0L) {
                                                var2.set("melee.aimStartedAt", var4);
                                                return BehaviorNode.State.SUCCESS;
                                             } else {
                                                long var53 = Math.max(0L, var4 - var51);
                                                if (!aimReady(var51, var4, var47)) {
                                                   return BehaviorNode.State.SUCCESS;
                                                } else {
                                                   var2.remove("melee.aimStartedAt");
                                                   float var55 = (float)var53 * 60.0F / 1000.0F;
                                                   var1.useChargeDelta = Math.min(Math.max(var55, 8.1F) * 2.0F, 45.0F);
                                                   HandWeapon var56 = currentMelee(var1);

                                                   try {
                                                      if (var1 instanceof IsoNPC) {
                                                         ((IsoNPC)var1).beginAutonomousCombatAttack();
                                                      }

                                                      var1.setAttackStarted(false);
                                                      var1.setInitiateAttack(false);
                                                      var1.setDoShove(false);
                                                      AIBrainPlayerControlVars var57 = NPCMovementUtil.getVars(var1);
                                                      if (var57 != null) {
                                                         var57.melee = false;
                                                         var57.initiateAttack = false;
                                                      }

                                                      var1.clearVariable("PlayedSwingSound");
                                                      var1.clearVariable("PlayerVoiceSound");
                                                      var1.clearVariable("NPCFWShoveSound");
                                                      if (var56 != null) {
                                                         playAutonomousNpcAttackSound(var1, var56.getSwingSound());
                                                      }

                                                      if (var20 && var56 != null && !isBareHandsWeapon(var56)) {
                                                         setGroundWeaponIntent(var1, var3, var18);
                                                      } else {
                                                         var1.clearVariable("NPCFWStompTargetId");
                                                         var1.clearVariable("NPCFWWeaponGroundAttack");
                                                      }

                                                      var1.getActionContext().reportEvent("EventAttack");
                                                      if (var20 && var56 != null && !isBareHandsWeapon(var56)) {
                                                         primeGroundWeaponCollision(var1, var3, var18);
                                                      }

                                                      if (var56 != null) {
                                                         WorldSoundManager.instance
                                                            .addSound(
                                                               var1,
                                                               (int)var1.getX(),
                                                               (int)var1.getY(),
                                                               NavGrid.levelOf(var1),
                                                               var56.getSoundRadius(),
                                                               var56.getSoundVolume()
                                                            );
                                                      }

                                                      commitAttackInput(var1, false);
                                                      var2.set("melee.attackPendingUntil", var4 + 350L);
                                                   } catch (Exception var60) {
                                                      var2.remove("melee.attackPendingUntil");
                                                      CombatTracker.get(var1).logEvent("swing pressedAttack threw: " + var60.getClass().getSimpleName());
                                                   }

                                                   CombatTracker.get(var1)
                                                      .logEvent(
                                                         String.format(
                                                            "SWING dist=%.2f doShove=%s weapon=%s%s%s",
                                                            var18,
                                                            var1.isDoShove(),
                                                            var56 != null ? var56.getFullType() : "bareHands",
                                                            var20 ? " STOMP" : "",
                                                            var30 ? " PRESSURE" : ""
                                                         )
                                                      );
                                                   return BehaviorNode.State.SUCCESS;
                                                }
                                             }
                                          }
                                       } else {
                                          var2.remove("melee.aimStartedAt");
                                          return BehaviorNode.State.SUCCESS;
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      } else {
         var2.remove("melee.aimStartedAt");
         return BehaviorNode.State.RUNNING;
      }
   }

   private static boolean approachFirearm(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, HandWeapon var3, float var4, long var5) {
      CombatTactics.Context var7 = CombatTactics.get(var1);
      CombatTactics.Contact var8 = var7.contact(var2);
      boolean var9 = var1.get("melee.rushTarget") == var2 && var5 < var1.getLong("melee.rushUntil", 0L);
      float var10 = var0.getStats() == null ? 1.0F : var0.getStats().get(CharacterStat.ENDURANCE);
      if (var2 instanceof IsoPlayer
         && var3 != null
         && !isBareHandsWeapon(var3)
         && var8 != null
         && currentDanger(var8, var0, var5)
         && var8.armed
         && TargetSelector.canObserve(var0, var1, var2)
         && var5 >= var8.reactAt
         && var1.getOrder() != Blackboard.OrderType.STAY
         && !(CombatTactics.healthFraction(var0) < CombatProfile.courage(var0).exposedHealth)
         && !(var10 < 0.35F)
         && !var0.isPerformingAttackAnimation()
         && !var0.isPerformingShoveAnimation()
         && !isAttackPending(var1, var5)) {
         for (CombatTactics.Contact var12 : var7.contacts) {
            if (var12 != var8
               && currentDanger(var12, var0, var5)
               && (var12.armed && var12.aimingAtObserver || Math.hypot(var12.x - var0.getX(), var12.y - var0.getY()) < 4.0)) {
               clearFirearmApproach(var1);
               return false;
            }
         }

         float var29 = CombatMath.distance(var0, var2);
         float var30 = CombatMath.reliableMeleeRange(var4) + 0.25F;
         boolean var13 = CombatMath.canMeleeContact(var0, var2, var29 + 0.05F);
         boolean var14 = var8.hasOpening(var5);
         float var15 = CombatProfile.courage(var0) == CombatProfile.Courage.BOLD ? 1.25F : 0.65F;
         boolean var16 = var13 && (var29 <= var4 + var15 || var14 && var29 <= var4 + 2.5F || var9 && !var8.aimingAtObserver && var29 <= var4 + 3.0F);
         if (var16 && CombatTactics.permitsPosition(var0, var1, var8.x, var8.y, NavGrid.levelOf(var0))) {
            if (!var9) {
               var1.set("melee.rushTarget", var2);
               var1.set("melee.rushUntil", var5 + 1800L);
            }

            var1.remove("melee.retreating");
            var1.remove("melee.retreatUntil");
            var1.remove("melee.coverUntil");
            clearCommittedPosition(var1);
            NavMover.clear(var1, "meleeApproach");
            if (var29 <= var30) {
               enterStance(var0, var3);
               CombatLocomotion.watch(var0, var8.x, var8.y);
               primeAim(var1, var5, 135L);
               return false;
            } else {
               exitStance(var0);
               var0.setForwardDirection((var8.x - var0.getX()) / var29, (var8.y - var0.getY()) / var29);
               applyMovement(var0, (var8.x - var0.getX()) / var29, (var8.y - var0.getY()) / var29, true);
               var1.remove("melee.aimStartedAt");
               var7.choose(CombatTactics.Action.TRAVEL, "melee_rush", var5);
               return true;
            }
         } else {
            var1.remove("melee.rushTarget");
            var1.remove("melee.rushUntil");
            if (var29 <= var30) {
               return false;
            } else {
               float var17 = var1.getFloat("melee.coverX", var0.getX());
               float var18 = var1.getFloat("melee.coverY", var0.getY());
               if (var1.get("melee.coverTarget") != var2
                  || var5 >= var1.getLong("melee.coverUntil", 0L)
                  || Math.hypot(var17 - var0.getX(), var18 - var0.getY()) < 0.35F
                  || !safeCoveredStep(var0, var1, var8, var17, var18, var5)) {
                  if (var5 < var1.getLong("melee.coverCheckAt", 0L)) {
                     return false;
                  }

                  var1.set("melee.coverCheckAt", var5 + 300L);
                  float var19 = 0.0F;
                  double var20 = Math.atan2(var8.y - var0.getY(), var8.x - var0.getX());

                  for (int var22 = 0; var22 < 16; var22++) {
                     double var23 = var20 + var22 * Math.PI / 8.0;
                     float var25 = var0.getX() + (float)Math.cos(var23) * 2.0F;
                     float var26 = var0.getY() + (float)Math.sin(var23) * 2.0F;
                     float var27 = var29 - (float)Math.hypot(var25 - var8.x, var26 - var8.y);
                     if (!(var27 < 0.15F) && safeCoveredStep(var0, var1, var8, var25, var26, var5)) {
                        float var28 = var27 + RangedPositioning.protection(var0, var8, var25, var26, false) * 2.0F;
                        if (var28 > var19) {
                           var19 = var28;
                           var17 = var25;
                           var18 = var26;
                        }
                     }
                  }

                  if (var19 == 0.0F) {
                     var1.remove("melee.coverUntil");
                     return false;
                  }

                  var1.set("melee.coverTarget", var2);
                  var1.set("melee.coverX", var17);
                  var1.set("melee.coverY", var18);
                  var1.set("melee.coverUntil", var5 + 1200L);
               }

               var1.remove("melee.retreating");
               var1.remove("melee.retreatUntil");
               clearCommittedPosition(var1);
               NavMover.clear(var1, "meleeApproach");
               exitStance(var0);
               float var31 = (float)Math.hypot(var17 - var0.getX(), var18 - var0.getY());
               var0.setForwardDirection((var17 - var0.getX()) / var31, (var18 - var0.getY()) / var31);
               applyMovement(var0, (var17 - var0.getX()) / var31, (var18 - var0.getY()) / var31, true);
               var7.choose(CombatTactics.Action.TRAVEL, "melee_covered_approach", var5);
               return true;
            }
         }
      } else {
         clearFirearmApproach(var1);
         return false;
      }
   }

   private static boolean safeCoveredStep(IsoPlayer var0, Blackboard var1, CombatTactics.Contact var2, float var3, float var4, long var5) {
      int var7 = NavGrid.levelOf(var0);
      if (CombatTactics.permitsPosition(var0, var1, var3, var4, var7)
         && NavGrid.isWalkable(NavGrid.getSquare((int)Math.floor(var3), (int)Math.floor(var4), var7))
         && NavPath.corridorWalkable(var0.getX(), var0.getY(), var3, var4, var7)
         && CombatSurvival.safeSegment(var0, var1, var0.getX(), var0.getY(), var3, var4, var5)
         && !(RangedPositioning.protection(var0, var2, var3, var4, false) < 0.3F)) {
         float var8 = RangedPositioning.protection(var0, var2, var0.getX(), var0.getY(), false);
         return var8 < 0.3F || RangedPositioning.protection(var0, var2, (var3 + var0.getX()) * 0.5F, (var4 + var0.getY()) * 0.5F, false) >= 0.3F;
      } else {
         return false;
      }
   }

   private static void clearFirearmApproach(Blackboard var0) {
      var0.remove("melee.rushTarget");
      var0.remove("melee.rushUntil");
      var0.remove("melee.coverTarget");
      var0.remove("melee.coverUntil");
      var0.remove("melee.coverCheckAt");
   }

   private static boolean disengage(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, HandWeapon var3, float var4, boolean var5, long var6) {
      CombatTactics.Context var8 = CombatTactics.get(var1);
      boolean var9 = var1.getBool("melee.retreating", false);
      IsoMovingObject var10 = var1.getFollowTarget();
      boolean var11 = var2 instanceof IsoZombie
         && var1.getOrder() == Blackboard.OrderType.FOLLOW
         && var10 != null
         && CombatMath.distance(var0, var10) > (var1.getBool("melee.regrouping", false) ? 8.0F : 12.0F);
      var1.set("melee.regrouping", var11);
      int var12 = 0;
      boolean var13 = false;
      boolean var14 = false;
      float var15 = Float.POSITIVE_INFINITY;
      CombatTactics.Contact var16 = null;

      for (CombatTactics.Contact var18 : var8.contacts) {
         if (currentDanger(var18, var0, var6)
            && (
               !var11
                  || !(var18.target instanceof IsoZombie)
                  || !CombatTargetState.isGroundAttackable(var18.target)
                  || ((IsoZombie)var18.target).isCrawling()
                  || ((IsoZombie)var18.target).isBecomeCrawler()
            )) {
            float var19 = (float)Math.hypot(var18.x - var0.getX(), var18.y - var0.getY());
            var15 = Math.min(var15, var19);
            if (var19 < (var9 ? 6.0F : 4.0F)) {
               var12++;
               var13 |= var0.getDotWithForwardDirection(var18.x, var18.y) < -0.2F;
            }

            if (var18.armed && var18.aimingAtObserver && var19 > var4 + 0.65F && (var18.target != var2 || !var5)) {
               var14 = true;
               var16 = var18;
            }
         }
      }

      float var32 = var0.getStats() == null ? 1.0F : var0.getStats().get(CharacterStat.ENDURANCE);
      boolean var33 = CombatTactics.healthFraction(var0) < CombatProfile.courage(var0).exposedHealth + (var9 ? 0.1F : 0.0F) || var32 < (var9 ? 0.4F : 0.25F);
      boolean var34 = var11 || var33 && (Float.isFinite(var15) || var9) || var12 >= 3 || var12 >= 2 && var13 || var14;
      if (!var34 || var1.getOrder() == Blackboard.OrderType.STAY) {
         var1.remove("melee.retreating");
         var1.remove("melee.retreatUntil");
         return false;
      } else if (!var0.isPerformingAttackAnimation() && !var0.isPerformingShoveAnimation() && !isAttackPending(var1, var6) && !(var15 <= 1.0F)) {
         var1.set("melee.retreating", true);
         StaggerPressure.clear(var1);
         clearCommittedPosition(var1);
         if (var11 && !Float.isFinite(var15)) {
            NPCMovementUtil.clearGroundAttackState(var0);
            exitStance(var0);
            NavMover.moveToward(var0, var1, "meleeApproach", var10.getX(), var10.getY(), NavGrid.levelOf(var10), true);
            var1.remove("melee.aimStartedAt");
            var8.choose(CombatTactics.Action.BACK_OFF, "melee_regroup", var6);
            return true;
         } else {
            NavMover.clear(var1, "meleeApproach");
            if (!var14 && var15 > 4.5F) {
               NPCMovementUtil.stopMovement(var0, false);
               enterStance(var0, var3);
               CombatLocomotion.watch(var0, var2.getX(), var2.getY());
               var8.choose(CombatTactics.Action.WAIT, "melee_recover_spacing", var6);
               return true;
            } else {
               float var20 = var1.getFloat("melee.retreatX", var0.getX());
               float var21 = var1.getFloat("melee.retreatY", var0.getY());
               if (var6 >= var1.getLong("melee.retreatUntil", 0L)
                  || Math.hypot(var20 - var0.getX(), var21 - var0.getY()) < 0.35F
                  || !NavPath.corridorWalkable(var0.getX(), var0.getY(), var20, var21, NavGrid.levelOf(var0))
                  || escapeSeparation(var0, var8, var20, var21, var6) == Float.NEGATIVE_INFINITY) {
                  if (var6 < var1.getLong("melee.retreatCooldownMs", 0L)) {
                     if (CombatMath.distance(var0, var2) <= var4) {
                        return false;
                     }

                     NPCMovementUtil.stopMovement(var0, false);
                     enterStance(var0, var3);
                     CombatLocomotion.watch(var0, var2.getX(), var2.getY());
                     return true;
                  }

                  var1.set("melee.retreatCooldownMs", var6 + 300L);
                  float var22 = -Float.MAX_VALUE;
                  double var23 = Math.atan2(var0.getY() - var2.getY(), var0.getX() - var2.getX());

                  for (int var25 = 0; var25 < 8; var25++) {
                     double var26 = var23 + var25 * Math.PI / 4.0;
                     float var28 = var0.getX() + (float)Math.cos(var26) * 2.0F;
                     float var29 = var0.getY() + (float)Math.sin(var26) * 2.0F;
                     if (NavGrid.isWalkable(NavGrid.getSquare((int)Math.floor(var28), (int)Math.floor(var29), NavGrid.levelOf(var0)))
                        && NavPath.corridorWalkable(var0.getX(), var0.getY(), var28, var29, NavGrid.levelOf(var0))) {
                        float var30 = escapeSeparation(var0, var8, var28, var29, var6);
                        if (var30 != Float.NEGATIVE_INFINITY) {
                           float var31 = var30 - var15 + (float)Math.cos(var26 - var23) * 0.15F;
                           if (var11) {
                              var31 += (CombatMath.distance(var0, var10) - (float)Math.hypot(var28 - var10.getX(), var29 - var10.getY())) * 1.5F;
                           }

                           if (var16 != null) {
                              var31 += RangedPositioning.protection(var0, var16, var28, var29, false) * 6.0F;
                           }

                           if (var31 > var22 && var31 > 0.1F) {
                              var22 = var31;
                              var20 = var28;
                              var21 = var29;
                           }
                        }
                     }
                  }

                  if (var22 == -Float.MAX_VALUE) {
                     var1.remove("melee.retreatUntil");
                     if (CombatMath.distance(var0, var2) <= var4) {
                        return false;
                     }

                     NPCMovementUtil.stopMovement(var0, false);
                     enterStance(var0, var3);
                     CombatLocomotion.watch(var0, var2.getX(), var2.getY());
                     var8.choose(CombatTactics.Action.WAIT, "melee_escape_blocked", var6);
                     return true;
                  }

                  var1.set("melee.retreatX", var20);
                  var1.set("melee.retreatY", var21);
                  var1.set("melee.retreatUntil", var6 + 900L);
               }

               boolean var35 = var15 > 2.5F && var32 > 0.3F;
               if (var35) {
                  exitStance(var0);
               } else {
                  enterStance(var0, var3);
               }

               float var36 = var20 - var0.getX();
               float var24 = var21 - var0.getY();
               float var37 = (float)Math.hypot(var36, var24);
               if (var35) {
                  var0.setForwardDirection(var36 / var37, var24 / var37);
               } else {
                  CombatLocomotion.watch(var0, var2.getX(), var2.getY());
               }

               applyMovement(var0, var36 / var37, var24 / var37, var35);
               var1.remove("melee.aimStartedAt");
               var8.choose(
                  CombatTactics.Action.BACK_OFF,
                  var11 ? "melee_regroup" : (var14 ? "melee_armed_opponent" : (var33 ? "melee_outmatched" : "melee_outnumbered")),
                  var6
               );
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static float escapeSeparation(IsoPlayer var0, CombatTactics.Context var1, float var2, float var3, long var4) {
      float var6 = Float.POSITIVE_INFINITY;
      float var7 = var2 - var0.getX();
      float var8 = var3 - var0.getY();
      float var9 = var7 * var7 + var8 * var8;
      if (var9 < 0.001F) {
         return Float.NEGATIVE_INFINITY;
      } else {
         for (CombatTactics.Contact var11 : var1.contacts) {
            if (currentDanger(var11, var0, var4)) {
               float var12 = (float)Math.hypot(var11.x - var0.getX(), var11.y - var0.getY());
               float var13 = Math.max(0.0F, Math.min(1.0F, ((var11.x - var0.getX()) * var7 + (var11.y - var0.getY()) * var8) / var9));
               if (Math.hypot(var0.getX() + var13 * var7 - var11.x, var0.getY() + var13 * var8 - var11.y)
                  < Math.min(var11.armed ? 1.3F : CombatMath.observedMeleeRange(var11.target) + 0.2F, var12 - 0.1F)) {
                  return Float.NEGATIVE_INFINITY;
               }

               var6 = Math.min(var6, (float)Math.hypot(var2 - var11.x, var3 - var11.y));
            }
         }

         return var6;
      }
   }

   private static boolean currentDanger(CombatTactics.Contact var0, IsoPlayer var1, long var2) {
      return var0.visible
         && var2 >= var0.visualAt
         && var2 - var0.visualAt <= 250L
         && CombatTargetState.isCombatAttackable(var0.target)
         && NavGrid.levelOf(var1) == NavGrid.levelOf(var0.z);
   }

   private static void commitAttackInput(IsoPlayer var0, boolean var1) {
      var0.pressedAttack();
      var0.setAttackStarted(true);
      var0.setInitiateAttack(true);
      AIBrainPlayerControlVars var2 = NPCMovementUtil.getVars(var0);
      if (var2 != null) {
         var2.melee = var1;
         var2.initiateAttack = true;
      }
   }

   private static void playAutonomousNpcAttackSound(IsoPlayer var0, String var1) {
      if (var0 instanceof IsoNPC && !((IsoNPC)var0).isPossessed()) {
         if (var1 != null && !var1.trim().isEmpty()) {
            if (NPCCombatAudio.playAt(var0, var1) != 0L) {
               var0.setVariable("PlayedSwingSound", true);
            } else {
               var0.clearVariable("PlayedSwingSound");
            }
         }
      }
   }

   private void applySpacingController(
      IsoPlayer var1,
      Blackboard var2,
      IsoMovingObject var3,
      ArrayList<IsoZombie> var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10,
      float var11,
      float var12,
      float var13,
      float var14,
      long var15,
      boolean var17,
      boolean var18,
      boolean var19,
      boolean var20,
      boolean var21
   ) {
      if (var2.getOrder() == Blackboard.OrderType.STAY) {
         NPCMovementUtil.stopMovement(var1, false);
      } else {
         if (var2.get("sp.target") != var3) {
            var2.set("sp.target", var3);
            var2.remove("sp.ptx");
            var2.remove("sp.pty");
            var2.remove("sp.vx");
            var2.remove("sp.vy");
            var2.remove("sp.targetSampleAt");
            var2.remove("sp.pvx");
            var2.remove("sp.pvy");
            var2.remove("sp.sampleAt");
         }

         float var22 = var2.getFloat("sp.ptx", Float.NaN);
         float var23 = var2.getFloat("sp.pty", Float.NaN);
         float var24 = getFloat(var2, "sp.vx");
         float var25 = getFloat(var2, "sp.vy");
         long var26 = var2.getLong("sp.targetSampleAt", 0L);
         long var28 = var26 > 0L ? var15 - var26 : 0L;
         if (Float.isFinite(var22) && Float.isFinite(var23) && var28 > 0L && var28 <= 350L) {
            float var30 = frameRetention(0.8F, var28);
            float var31 = velocityPerSecond(var7 - var22, var28);
            float var32 = velocityPerSecond(var8 - var23, var28);
            var24 = var24 * var30 + var31 * (1.0F - var30);
            var25 = var25 * var30 + var32 * (1.0F - var30);
         } else if (var28 > 350L) {
            var24 = 0.0F;
            var25 = 0.0F;
         }

         var2.set("sp.ptx", var7);
         var2.set("sp.pty", var8);
         var2.set("sp.vx", var24);
         var2.set("sp.vy", var25);
         var2.set("sp.targetSampleAt", var15);
         boolean var63 = var1.getMeleeDelay() > 0.0F || var1.getRecoilDelay() > 0.0F;
         boolean var64 = var3 instanceof IsoPlayer
            && var19
            && !var18
            && !var20
            && TargetSelector.canObserve(var1, var2, var3)
            && ((IsoPlayer)var3).getDotWithForwardDirection(var1.getX(), var1.getY()) >= 0.3F
            && (!(((IsoPlayer)var3).getPrimaryHandItem() instanceof HandWeapon) || !((HandWeapon)((IsoPlayer)var3).getPrimaryHandItem()).isRanged());
         float var65 = var64 ? CombatMath.observedMeleeRange(var3) : var12;
         boolean var33 = var64 && (var63 || var65 >= var12 - 0.15F);
         boolean var34 = var63 && var19 && !var18;
         boolean var35 = !var34 && !var33;
         float var36 = var20 ? var12 * 0.55F : (var63 && !var35 ? var12 * 1.15F : var14);
         float var37 = var20 ? StaggerPressure.closeBoundary(var12) : approachOuterBoundary(var12, var63, var19, var18);
         if (var33) {
            var36 = Math.max(var36, var65 + 0.25F);
            var37 = var36 + 0.25F;
            var13 = var37;
         }

         if (var36 > var37 - 0.2F) {
            var36 = Math.max(0.0F, var37 - 0.2F);
         }

         float var38 = 0.0F;
         float var39 = 0.0F;
         if (var11 > 0.01F) {
            float var40 = (var7 - var5) / var11;
            float var41 = (var8 - var6) / var11;
            float var42 = var9 - var5;
            float var43 = var10 - var6;
            float var44 = (float)Math.sqrt(var42 * var42 + var43 * var43);
            if (var17 && var11 > var12 * 0.5F) {
               var38 = var40 * 0.8F;
               var39 = var41 * 0.8F;
            } else if (var11 > var37 && !var33) {
               float var71 = Math.min(1.0F, (var11 - var37) / 1.5F);
               if (var35) {
                  var71 = Math.max(0.35F, var71);
               }

               if (var20) {
                  var71 = Math.max(0.85F, var71);
               }

               if (var44 > 0.05F) {
                  var38 = var42 / var44 * var71 * 1.2F;
                  var39 = var43 / var44 * var71 * 1.2F;
               } else {
                  var38 = var40 * var71 * 1.2F;
                  var39 = var41 * var71 * 1.2F;
               }
            } else if (var11 < var36) {
               float var45 = Math.min(1.0F, (var36 - var11) / 1.0F);
               if (var33) {
                  var45 = Math.max(0.55F, var45);
               }

               var38 = -var40 * var45 * 1.2F;
               var39 = -var41 * var45 * 1.2F;
            }
         }

         float var66 = var7 + var24 * 0.25F;
         float var67 = var8 + var25 * 0.25F;
         float var68 = var66 - var5;
         float var69 = var67 - var6;
         float var70 = (float)Math.sqrt(var68 * var68 + var69 * var69);
         float var72 = 0.0F;
         float var46 = 0.0F;
         if (!var20 && !var33 && var70 > 0.01F) {
            float var47 = Math.max(-1.0F, Math.min(1.0F, (var70 - var13) / 2.0F));
            var72 = var68 / var70 * var47 * 0.3F;
            var46 = var69 / var70 * var47 * 0.3F;
         }

         float var73 = var38 + var72;
         float var48 = var39 + var46;
         if (var4 != null) {
            for (IsoZombie var50 : var4) {
               if (var50 != var3 && (var50.isCrawling() || var50.isBecomeCrawler())) {
                  float var51 = var5 - var50.getX();
                  float var52 = var6 - var50.getY();
                  float var53 = (float)Math.sqrt(var51 * var51 + var52 * var52);
                  if (var53 < 2.6F && var53 > 0.01F) {
                     float var54 = (2.6F - var53) / 2.6F;
                     var73 += var51 / var53 * (0.35F + var54 * 1.05F);
                     var48 += var52 / var53 * (0.35F + var54 * 1.05F);
                  }
               }
            }
         }

         float var74 = (float)Math.sqrt(var73 * var73 + var48 * var48);
         if (var74 > 0.3F) {
            float var75 = var73 / var74;
            float var77 = var48 / var74;
            float[] var79 = this.wallAvoid(var1, var75, var77, var74);
            var73 = var79[0];
            var48 = var79[1];
         }

         float var76 = getFloat(var2, "sp.pvx");
         float var78 = getFloat(var2, "sp.pvy");
         float var80 = !var20 && !var33 ? (var35 ? 0.15F : 0.5F) : 0.05F;
         long var81 = var2.getLong("sp.sampleAt", 0L);
         long var55 = var81 > 0L ? Math.max(1L, var15 - var81) : 17L;
         float var57 = frameRetention(var80, var55);
         float var58 = var76 * var57 + var73 * (1.0F - var57);
         float var59 = var78 * var57 + var48 * (1.0F - var57);
         var2.set("sp.pvx", var58);
         var2.set("sp.pvy", var59);
         var2.set("sp.sampleAt", var15);
         float var60 = (float)Math.sqrt(var58 * var58 + var59 * var59);
         if (var60 < 0.15F) {
            NPCMovementUtil.stopMovement(var1, false);
         } else {
            float var61 = var58 / var60;
            float var62 = var59 / var60;
            applyMovement(var1, var61, var62, var21);
         }
      }
   }

   private static MeleeCombatNode.MeleePosition committedPosition(
      IsoPlayer var0, Blackboard var1, IsoMovingObject var2, ArrayList<IsoZombie> var3, float var4, boolean var5, boolean var6, long var7
   ) {
      String var9 = var1.getString("melee.coordinationRole", "");
      float var10 = var5 ? Math.max(0.45F, Math.min(0.7F, var4 * 0.45F)) : var4;
      float var11 = var1.getFloat("melee.positionTargetX", Float.NaN);
      float var12 = var1.getFloat("melee.positionTargetY", Float.NaN);
      float var13 = var2.getX() - var11;
      float var14 = var2.getY() - var12;
      float var15 = var1.getFloat("melee.positionX", Float.NaN);
      float var16 = var1.getFloat("melee.positionY", Float.NaN);
      int var17 = rejectedPositionMask(var1, var2);
      int var18 = var1.getInt("melee.positionIndex", -1);
      if (var1.get("melee.positionTarget") == var2
         && var7 < var1.getLong("melee.positionUntil", 0L)
         && Float.isFinite(var15)
         && Float.isFinite(var16)
         && Float.isFinite(var11)
         && Float.isFinite(var12)
         && var18 >= 0
         && (var17 & 1 << var18) == 0
         && var13 * var13 + var14 * var14 <= 0.20249999F
         && validCombatPosition(var0, var15, var16, var2, var6)) {
         return new MeleeCombatNode.MeleePosition(var15, var16, var18);
      } else {
         IsoMovingObject var20 = var1.getFollowTarget();
         float var19;
         if (!var9.isEmpty() && var20 != null && NavGrid.levelOf(var20) == NavGrid.levelOf(var2)) {
            var19 = (float)Math.atan2(var20.getY() - var2.getY(), var20.getX() - var2.getX());
         } else {
            var19 = (float)Math.atan2(var0.getY() - var2.getY(), var0.getX() - var2.getX());
         }

         float var21 = stableSide(var0);
         if ("support".equals(var9)) {
            var19 += var21 * (float)Math.toRadians(70.0);
         }

         MeleeCombatNode.MeleePosition var22 = null;
         float var23 = -Float.MAX_VALUE;
         Object var24 = var1.get("nearbyFriendlies");
         ArrayList var25 = var24 instanceof ArrayList ? (ArrayList)var24 : null;

         for (int var26 = 0; var26 < POSITION_OFFSETS_DEG.length; var26++) {
            if ((var17 & 1 << var26) == 0) {
               float var27 = var19 + var21 * (float)Math.toRadians(POSITION_OFFSETS_DEG[var26]);
               float var28 = var2.getX() + (float)Math.cos(var27) * var10;
               float var29 = var2.getY() + (float)Math.sin(var27) * var10;
               if (validCombatPosition(var0, var28, var29, var2, var6)) {
                  float var30 = positionScore(var0, var2, var3, var25, var28, var29, var26);
                  if (var30 > var23) {
                     var23 = var30;
                     var22 = new MeleeCombatNode.MeleePosition(var28, var29, var26);
                  }
               }
            }
         }

         if (var22 == null) {
            return null;
         } else {
            var1.set("melee.positionTarget", var2);
            var1.set("melee.positionX", var22.x);
            var1.set("melee.positionY", var22.y);
            var1.set("melee.positionTargetX", var2.getX());
            var1.set("melee.positionTargetY", var2.getY());
            var1.set("melee.positionIndex", var22.index);
            var1.set("melee.positionUntil", var7 + 550L);
            return var22;
         }
      }
   }

   private static float positionScore(
      IsoPlayer var0, IsoMovingObject var1, ArrayList<IsoZombie> var2, ArrayList<IsoPlayer> var3, float var4, float var5, int var6
   ) {
      float var7 = var4 - var0.getX();
      float var8 = var5 - var0.getY();
      float var9 = -((float)Math.sqrt(var7 * var7 + var8 * var8)) - var6 * 0.35F;
      int var10 = NavGrid.levelOf(var1);
      if (NavPath.corridorWalkable(var0.getX(), var0.getY(), var4, var5, var10)) {
         var9++;
      }

      if (var2 != null) {
         for (IsoZombie var12 : var2) {
            if (var12 != null && var12 != var1 && CombatTargetState.isCombatAttackable(var12)) {
               float var13 = var4 - var12.getX();
               float var14 = var5 - var12.getY();
               float var15 = (float)Math.sqrt(var13 * var13 + var14 * var14);
               if (var15 < 2.5F) {
                  var9 -= (2.5F - var15) * 6.0F;
               }
            }
         }
      }

      if (var3 != null) {
         for (IsoPlayer var18 : var3) {
            if (var18 != null && var18 != var0) {
               float var20 = var4 - var18.getX();
               float var22 = var5 - var18.getY();
               float var23 = (float)Math.sqrt(var20 * var20 + var22 * var22);
               if (var23 < 0.9F) {
                  var9 -= (0.9F - var23) * 8.0F;
               }
            }
         }
      }

      float var17 = var4 - var1.getX();
      float var19 = var5 - var1.getY();
      float var21 = (float)Math.sqrt(var17 * var17 + var19 * var19);
      if (var21 > 0.01F && NavPath.corridorWalkable(var4, var5, var4 + var17 / var21, var5 + var19 / var21, var10)) {
         var9 += 2.0F;
      }

      return var9;
   }

   private static boolean validCombatPosition(IsoPlayer var0, float var1, float var2, IsoMovingObject var3, boolean var4) {
      if (var0 != null && Float.isFinite(var1) && Float.isFinite(var2) && var3 != null) {
         int var5 = NavGrid.levelOf(var3);
         IsoGridSquare var6 = NavGrid.getSquare((int)Math.floor(var1), (int)Math.floor(var2), var5);
         return NavGrid.isWalkable(var6) && NavPath.corridorWalkable(var1, var2, var3.getX(), var3.getY(), var5)
            ? var4 || NavGrid.levelOf(var0) == var5 && NavPath.corridorWalkable(var0.getX(), var0.getY(), var1, var2, var5)
            : false;
      } else {
         return false;
      }
   }

   private static float stableSide(IsoPlayer var0) {
      String var1 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCId() : null;
      int var2 = var1 != null ? var1.hashCode() : System.identityHashCode(var0);
      return (var2 & 1) == 0 ? 1.0F : -1.0F;
   }

   private static void moveTowardCombatPosition(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, float var3, float var4, int var5, boolean var6) {
      if (var1.getOrder() == Blackboard.OrderType.STAY) {
         NPCMovementUtil.stopMovement(var0, false);
      } else {
         float var7 = var3 - var0.getX();
         float var8 = var4 - var0.getY();
         float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
         if (var9 <= 0.12F) {
            NPCMovementUtil.stopMovement(var0, false);
         } else if (NavPath.corridorWalkable(var0.getX(), var0.getY(), var3, var4, NavGrid.levelOf(var0))) {
            NavMover.clear(var1, "meleeApproach");
            applyMovement(var0, var7 / var9, var8 / var9, var6);
         } else {
            NavMover.moveToward(var0, var1, "meleeApproach", var3, var4, var5, var6);
            if (NavMover.lastSearchFailed(var1, "meleeApproach")) {
               int var10 = rejectCommittedPosition(var1, var2);
               NavMover.clear(var1, "meleeApproach");
               clearCommittedPosition(var1);
               if ((var10 & POSITION_ALL_MASK) == POSITION_ALL_MASK) {
                  clearRejectedPositions(var1);
                  TargetSelector.reportMeleeTargetBlocked(var0, var1, var2);
               }

               NPCMovementUtil.stopMovement(var0, false);
            }
         }
      }
   }

   private static void clearCommittedPosition(Blackboard var0) {
      var0.remove("melee.positionTarget");
      var0.remove("melee.positionX");
      var0.remove("melee.positionY");
      var0.remove("melee.positionTargetX");
      var0.remove("melee.positionTargetY");
      var0.remove("melee.positionIndex");
      var0.remove("melee.positionUntil");
   }

   private static int rejectedPositionMask(Blackboard var0, IsoMovingObject var1) {
      if (var0.get("melee.rejectedPositionTarget") != var1) {
         clearRejectedPositions(var0);
         return 0;
      } else {
         float var2 = var0.getFloat("melee.rejectedPositionTargetX", Float.NaN);
         float var3 = var0.getFloat("melee.rejectedPositionTargetY", Float.NaN);
         float var4 = var1.getX() - var2;
         float var5 = var1.getY() - var3;
         if (Float.isFinite(var2) && Float.isFinite(var3) && !(var4 * var4 + var5 * var5 > 0.20249999F)) {
            return var0.getInt("melee.rejectedPositionMask", 0);
         } else {
            clearRejectedPositions(var0);
            return 0;
         }
      }
   }

   private static int rejectCommittedPosition(Blackboard var0, IsoMovingObject var1) {
      int var2 = var0.getInt("melee.positionIndex", -1);
      if (var2 >= 0 && var2 < POSITION_OFFSETS_DEG.length) {
         int var3 = rejectedPositionMask(var0, var1) | 1 << var2;
         var0.set("melee.rejectedPositionTarget", var1);
         var0.set("melee.rejectedPositionTargetX", var1.getX());
         var0.set("melee.rejectedPositionTargetY", var1.getY());
         var0.set("melee.rejectedPositionMask", var3);
         return var3;
      } else {
         return POSITION_ALL_MASK;
      }
   }

   private static void clearRejectedPositions(Blackboard var0) {
      var0.remove("melee.rejectedPositionTarget");
      var0.remove("melee.rejectedPositionTargetX");
      var0.remove("melee.rejectedPositionTargetY");
      var0.remove("melee.rejectedPositionMask");
   }

   private static void primeAim(Blackboard var0, long var1, long var3) {
      if (var0.getLong("melee.aimStartedAt", 0L) <= 0L) {
         var0.set("melee.aimStartedAt", var1 - Math.max(0L, var3));
      }
   }

   public static boolean aimReady(long var0, long var2, long var4) {
      return var0 > 0L && var2 >= var0 && var2 - var0 >= var4;
   }

   public static float velocityPerSecond(float var0, long var1) {
      return var1 > 0L ? var0 * 1000.0F / (float)var1 : 0.0F;
   }

   public static float frameRetention(float var0, long var1) {
      float var3 = Math.max(0.0F, Math.min(1.0F, var0));
      return var1 <= 0L ? var3 : (float)Math.pow(var3, var1 * 60.0 / 1000.0);
   }

   public static float combatStanceDistance(float var0, int var1, boolean var2, boolean var3, boolean var4, boolean var5, float var6, boolean var7) {
      float var8 = CombatMath.reliableMeleeRange(var0);
      float var9;
      if (!var4 && !var3) {
         var9 = var8 + 0.65F + Math.min(0.9F, Math.max(0.0F, var6) * 0.75F);
         if (var2) {
            var9 = Math.max(var9, 3.0F);
         }

         if (var5 && var6 > 0.0F) {
            var9 = Math.max(var9, 3.2F);
         }

         if (var1 >= 2) {
            var9 = Math.max(var9, 2.8F);
         }

         if (var1 >= 4) {
            var9 = Math.max(var9, 3.1F);
         }
      } else {
         var9 = var8 + 0.4F;
      }

      if (var7) {
         var9 += 0.35F;
      }

      return Math.max(1.3F, Math.min(3.5F, var9));
   }

   public static boolean shouldRushDownedTarget(boolean var0, int var1, float var2, float var3, boolean var4) {
      if (var0 && var1 <= 1) {
         float var5 = var3 + 0.4F + (var4 ? 0.25F : 0.0F);
         return var2 > var5;
      } else {
         return false;
      }
   }

   private static float estimatedClosingSpeed(IsoMovingObject var0, float var1, float var2, float var3) {
      if (var0 instanceof IsoZombie && !(var3 <= 0.001F)) {
         IsoZombie var4 = (IsoZombie)var0;
         if (!var4.isMoving()) {
            return 0.0F;
         } else {
            Vector2 var5 = var4.getForwardDirection();
            if (var5 == null) {
               return 0.0F;
            } else {
               float var6 = var5.x * (-var1 / var3) + var5.y * (-var2 / var3);
               return var6 <= 0.0F ? 0.0F : var6 * (var4.speedType == 1 ? 1.45F : 0.65F);
            }
         }
      } else {
         return 0.0F;
      }
   }

   private float[] wallAvoid(IsoPlayer var1, float var2, float var3, float var4) {
      int var5 = (int)var1.getX();
      int var6 = (int)var1.getY();
      int var7 = NavGrid.levelOf(var1);
      if (probeClear(var5, var6, var7, var1.getX() + var2 * 1.5F, var1.getY() + var3 * 1.5F)) {
         return new float[]{var2 * var4, var3 * var4};
      } else {
         double[] var8 = new double[]{
            Math.toRadians(25.0),
            Math.toRadians(-25.0),
            Math.toRadians(50.0),
            Math.toRadians(-50.0),
            Math.toRadians(75.0),
            Math.toRadians(-75.0),
            Math.toRadians(110.0),
            Math.toRadians(-110.0)
         };

         for (double var12 : var8) {
            float var14 = (float)Math.cos(var12);
            float var15 = (float)Math.sin(var12);
            float var16 = var2 * var14 - var3 * var15;
            float var17 = var2 * var15 + var3 * var14;
            if (probeClear(var5, var6, var7, var1.getX() + var16 * 1.5F, var1.getY() + var17 * 1.5F)) {
               return new float[]{var16 * var4, var17 * var4};
            }
         }

         return new float[]{0.0F, 0.0F};
      }
   }

   private static boolean probeClear(int var0, int var1, int var2, float var3, float var4) {
      try {
         return !LosUtil.lineClearCollide(var0, var1, var2, (int)var3, (int)var4, var2, true);
      } catch (Exception var6) {
         return true;
      }
   }

   private static void applyMovement(IsoPlayer var0, float var1, float var2, boolean var3) {
      Vector2 var4 = new Vector2(var1, var2);
      NPCMovementUtil.manualMovement(var0, var4);
      AIBrainPlayerControlVars var5 = NPCMovementUtil.getVars(var0);
      if (var5 != null) {
         var5.running = var3;
      }
   }

   @Override
   public void reset(IsoPlayer var1, Blackboard var2) {
      NavMover.clear(var2, "meleeApproach");
      clearCommittedPosition(var2);
      clearRejectedPositions(var2);
      var2.remove("melee.aimStartedAt");
      var2.remove("sp.target");
      var2.remove("sp.targetSampleAt");
      var2.remove("sp.sampleAt");
      var2.remove("melee.retreating");
      var2.remove("melee.retreatUntil");
      var2.remove("melee.retreatCooldownMs");
      var2.remove("melee.regrouping");
      clearStompAnchor(var2);
      clearFirearmApproach(var2);
      StaggerPressure.clear(var2);
   }

   private static void playAISound(IsoPlayer var0, String var1) {
      if (var0 != null && var1 != null && !var1.isEmpty()) {
         try {
            var0.playSound(var1);
         } catch (Exception var5) {
            try {
               var0.getEmitter().playSound(var1, var0);
            } catch (Exception var4) {
            }
         }
      }
   }

   private static void stopMovement(IsoPlayer var0) {
      NPCMovementUtil.stopMovement(var0);
   }

   private static MeleeCombatNode.StompAnchor updateStompAnchor(Blackboard var0, IsoMovingObject var1, long var2) {
      if (var0 != null && var1 != null) {
         Vector3 var4 = new Vector3();
         if (!resolvePreferredStompAnchor(var1, var4)) {
            var4.set(var1.getX(), var1.getY(), var1.getZ());
         }

         boolean var5 = var0.get("melee.stompTarget") == var1;
         float var6 = var0.getFloat("melee.stompX", Float.NaN);
         float var7 = var0.getFloat("melee.stompY", Float.NaN);
         float var8 = var0.getFloat("melee.stompZ", Float.NaN);
         long var9 = var0.getLong("melee.stompLockUntil", 0L);
         if (var5 && Float.isFinite(var6) && Float.isFinite(var7) && Float.isFinite(var8)) {
            float var11 = var4.x - var6;
            float var12 = var4.y - var7;
            if (var9 > var2 || var11 * var11 + var12 * var12 <= 0.0064F) {
               return new MeleeCombatNode.StompAnchor(var6, var7, var8);
            }
         }

         var0.set("melee.stompTarget", var1);
         var0.set("melee.stompX", var4.x);
         var0.set("melee.stompY", var4.y);
         var0.set("melee.stompZ", var4.z);
         return new MeleeCombatNode.StompAnchor(var4.x, var4.y, var4.z);
      } else {
         return null;
      }
   }

   private static boolean maintainStompLock(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, MeleeCombatNode.StompAnchor var3, long var4) {
      if (var0 != null && var1 != null && var2 != null && var3 != null) {
         if (var1.get("melee.stompTarget") != var2) {
            clearStompAnchor(var1);
            return false;
         } else {
            boolean var6 = false;

            try {
               var6 = var0.isAimAtFloor() && (var0.isPerformingStompAnimation() || var0.isPerformingShoveAnimation());
            } catch (Exception var10) {
            }

            long var7 = var1.getLong("melee.stompLockUntil", 0L);
            if (!var6 && var7 <= var4) {
               return false;
            } else {
               float var9 = distance2D(var0.getX(), var0.getY(), var3.x, var3.y);
               NPCMovementUtil.stopMovement(var0);
               facePoint(var0, var3.x, var3.y);
               setStompIntent(var0, var2, var9);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static void lockStompAnchor(Blackboard var0, IsoMovingObject var1, MeleeCombatNode.StompAnchor var2, long var3) {
      if (var0 != null && var1 != null) {
         var0.set("melee.stompTarget", var1);
         if (var2 != null) {
            var0.set("melee.stompX", var2.x);
            var0.set("melee.stompY", var2.y);
            var0.set("melee.stompZ", var2.z);
         }

         var0.set("melee.stompLockUntil", var3 + 350L);
      }
   }

   private static void clearStompAnchor(Blackboard var0) {
      if (var0 != null) {
         var0.remove("melee.stompTarget");
         var0.remove("melee.stompX");
         var0.remove("melee.stompY");
         var0.remove("melee.stompZ");
         var0.remove("melee.stompLockUntil");
      }
   }

   private static boolean resolvePreferredStompAnchor(IsoMovingObject var0, Vector3 var1) {
      if (resolveStompBone(var0, "Bip01_Head", var1)) {
         return true;
      } else if (!(var0 instanceof IsoZombie)) {
         return false;
      } else {
         IsoZombie var2 = (IsoZombie)var0;
         Vector2 var3 = var2.getForwardDirection();
         if (var3 != null && !(var3.getLengthSquared() < 0.001F)) {
            float var4 = !var2.isFallOnFront() && !var2.isCrawling() && !var2.isBecomeCrawler() ? -0.7F : 0.7F;
            float var5 = var4 / var3.getLength();
            var1.set(var0.getX() + var3.x * var5, var0.getY() + var3.y * var5, var0.getZ());
            return true;
         } else {
            return false;
         }
      }
   }

   private static boolean resolveStompBone(IsoMovingObject var0, String var1, Vector3 var2) {
      if (var0 != null && var1 != null && var2 != null) {
         try {
            if (!(var0 instanceof IsoGameCharacter)) {
               return false;
            } else {
               AnimationPlayer var3 = ((IsoGameCharacter)var0).getAnimationPlayer();
               if (var3 != null && var3.isReady() && var3.getSkinningBoneIndex(var1, -1) >= 0) {
                  CombatManager.getBoneWorldPos(var0, var1, var2);
                  if (!isUsefulStompAnchor(var0, var2)) {
                     return false;
                  } else {
                     var2.z = var0.getZ();
                     return true;
                  }
               } else {
                  return false;
               }
            }
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isUsefulStompAnchor(IsoMovingObject var0, Vector3 var1) {
      if (var0 != null && var1 != null && Float.isFinite(var1.x) && Float.isFinite(var1.y) && Float.isFinite(var1.z)) {
         float var2 = var1.x - var0.getX();
         float var3 = var1.y - var0.getY();
         return var2 * var2 + var3 * var3 <= 1.44F;
      } else {
         return false;
      }
   }

   private static void facePoint(IsoPlayer var0, float var1, float var2) {
      if (var0 != null) {
         float var3 = var1 - var0.getX();
         float var4 = var2 - var0.getY();
         float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         if (var5 > 0.001F) {
            var0.setForwardDirection(var3 / var5, var4 / var5);
         }
      }
   }

   private static void setStompIntent(IsoPlayer var0, IsoMovingObject var1, float var2) {
      if (var0 != null) {
         var0.clearVariable("NPCFWWeaponGroundAttack");
         var0.setAimAtFloor(true, var2);
         if (var1 instanceof IsoGameCharacter) {
            IsoGameCharacter var3 = (IsoGameCharacter)var1;

            try {
               var0.targetOnGround = var3;
            } catch (Throwable var7) {
            }

            try {
               var0.setVariable("NPCFWStompTargetId", String.valueOf(var3.getID()));
            } catch (Throwable var6) {
            }

            try {
               var0.getAttackVars().targetOnGround.set(var3);
               var0.getAttackVars().aimAtFloor = true;
               var0.getAttackVars().doShove = true;
               var0.getAttackVars().targetDistance = var2;
            } catch (Throwable var5) {
            }
         }
      }
   }

   private static void setGroundWeaponIntent(IsoPlayer var0, IsoMovingObject var1, float var2) {
      if (var0 != null) {
         var0.setDoShove(false);
         var0.setAimAtFloor(true, var2);
         var0.setShoveStompAnim(false);
         var0.setVariable("NPCFWWeaponGroundAttack", true);
         var0.setVariable("AimFloorAnim", true);
         if (var1 instanceof IsoGameCharacter) {
            IsoGameCharacter var3 = (IsoGameCharacter)var1;

            try {
               var0.targetOnGround = var3;
            } catch (Throwable var7) {
            }

            try {
               var0.setVariable("NPCFWStompTargetId", String.valueOf(var3.getID()));
            } catch (Throwable var6) {
            }

            try {
               var0.getAttackVars().targetOnGround.set(var3);
               var0.getAttackVars().aimAtFloor = true;
               var0.getAttackVars().doShove = false;
               var0.getAttackVars().targetDistance = var2;
            } catch (Throwable var5) {
            }
         }
      }
   }

   private static void primeGroundWeaponCollision(IsoPlayer var0, IsoMovingObject var1, float var2) {
      if (var0 != null && var1 instanceof IsoGameCharacter) {
         var0.setDoShove(false);
         var0.setShoveStompAnim(false);
         setGroundWeaponIntent(var0, var1, var2);
      }
   }

   private static void primeStompCollision(IsoPlayer var0, IsoMovingObject var1, float var2) {
      if (var0 != null && var1 instanceof IsoGameCharacter) {
         float var3 = Math.min(var2, 0.58F);
         var0.setDoShove(true);
         var0.setAimAtFloor(true, var3);
         var0.setShoveStompAnim(true);
         setStompIntent(var0, var1, var3);
      }
   }

   private static float distance2D(float var0, float var1, float var2, float var3) {
      float var4 = var2 - var0;
      float var5 = var3 - var1;
      return (float)Math.sqrt(var4 * var4 + var5 * var5);
   }

   private static HandWeapon currentMelee(IsoPlayer var0) {
      InventoryItem var1 = var0.getPrimaryHandItem();
      if (var1 instanceof HandWeapon) {
         HandWeapon var2 = (HandWeapon)var1;
         if (!var2.isRanged()) {
            return var2;
         }
      }

      return null;
   }

   private static boolean isBareHandsWeapon(HandWeapon var0) {
      if (var0 == null) {
         return true;
      } else {
         try {
            return var0.isBareHands();
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static float distSq(IsoPlayer var0, IsoMovingObject var1) {
      float var2 = var0.getX() - var1.getX();
      float var3 = var0.getY() - var1.getY();
      return var2 * var2 + var3 * var3;
   }

   private static long getLong(Blackboard var0, String var1) {
      Object var2 = var0.get(var1);
      return var2 instanceof Long ? (Long)var2 : 0L;
   }

   public static boolean isAttackPending(Blackboard var0, long var1) {
      if (var0 == null) {
         return false;
      } else {
         long var3 = var0.getLong("melee.attackPendingUntil", 0L);
         if (var3 > var1) {
            return true;
         } else {
            if (var3 != 0L) {
               var0.remove("melee.attackPendingUntil");
            }

            return false;
         }
      }
   }

   private static boolean isAttackLocked(IsoPlayer var0, Blackboard var1, long var2) {
      if (var0 instanceof IsoNPC && ((IsoNPC)var0).isCombatAttackInterrupted()) {
         return true;
      } else {
         boolean var4 = false;

         try {
            var4 = var0.isAimAtFloor() && var0.isPerformingStompAnimation();
         } catch (Exception var6) {
         }

         return var0.isPerformingAttackAnimation()
            || var0.isPerformingShoveAnimation()
            || var4
            || isAttackPending(var1, var2)
            || var0.getMeleeDelay() > 0.0F
            || var0.getRecoilDelay() > 0.0F;
      }
   }

   public static float approachOuterBoundary(float var0, boolean var1, boolean var2, boolean var3) {
      float var4 = var0 * 1.15F;
      boolean var5 = var1 && var2 && !var3;
      return !var5 ? CombatMath.reliableMeleeRange(var0) : var4 * 1.15F;
   }

   private static float getFloat(Blackboard var0, String var1) {
      Object var2 = var0.get(var1);
      return var2 instanceof Number ? ((Number)var2).floatValue() : 0.0F;
   }

   private static void enterStance(IsoPlayer var0, HandWeapon var1) {
      if (var1 == null) {
         NPCMovementUtil.enterUnarmedCombatStance(var0);
      } else {
         NPCMovementUtil.enterCombatStance(var0);
      }
   }

   private static void exitStance(IsoPlayer var0) {
      NPCMovementUtil.exitCombatStance(var0);
   }

   private static final class MeleePosition {
      final float x;
      final float y;
      final int index;

      MeleePosition(float var1, float var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.index = var3;
      }
   }

   private static final class StompAnchor {
      final float x;
      final float y;
      final float z;

      StompAnchor(float var1, float var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }
   }
}
