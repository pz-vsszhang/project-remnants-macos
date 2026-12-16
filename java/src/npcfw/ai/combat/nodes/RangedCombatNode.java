package npcfw.ai.combat.nodes;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatLocomotion;
import npcfw.ai.combat.CombatMath;
import npcfw.ai.combat.CombatProfile;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.CombatSurvival;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.CombatTargetState;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RangedCoverGeometry;
import npcfw.ai.combat.RangedFireControl;
import npcfw.ai.combat.RangedFlanking;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.RangedShotSafety;
import npcfw.ai.combat.RangedWeaponProfile;
import npcfw.ai.combat.TargetSelector;
import npcfw.ai.combat.WeaponRecovery;
import npcfw.ai.combat.WeaponSelector;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCBootstrap;
import npcfw.core.NPCController;
import npcfw.core.NPCPossession;
import npcfw.core.PartyLinkManager;
import npcfw.debug.CombatTracker;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import se.krka.kahlua.integration.LuaReturn;
import zombie.Lua.LuaManager;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.core.physics.BallisticsController;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;
import zombie.iso.Vector3;
import zombie.scripting.objects.WeaponReloadType;

public class RangedCombatNode extends BehaviorNode {
   private static final long ACTION_REQUEST_INTERVAL_MS = 250L;
   private static final long FIRE_PENDING_MS = 2000L;
   private static final long BURST_WINDOW_MS = 2200L;
   private static final float CQB_RELOAD_ESCAPE_RADIUS = 1.15F;
   private static final float EMERGENCY_SHOVE_RANGE = 1.25F;
   private static final long EMERGENCY_SHOVE_COOLDOWN_MS = 650L;
   private static final boolean DEBUG_AIM = false;
   private static PrintWriter debugWriter;

   public RangedCombatNode() {
      super("RangedCombat");
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      CombatTactics.Context var3 = CombatTactics.get(var2);
      if (!CombatTactics.autonomous(var1)) {
         return BehaviorNode.State.FAILURE;
      } else {
         var3.fireBlock = "evaluating";
         if (suspendForNativeReaction(var1, var2)) {
            return BehaviorNode.State.RUNNING;
         } else if (NPCController.has(var1) && NPCController.get(var1).isEquipping()) {
            logFireGate(var1, var2, "equipping");
            var3.choose(CombatTactics.Action.WAIT, "equipping", System.currentTimeMillis());
            holdStill(var1);
            return BehaviorNode.State.RUNNING;
         } else if (var1 instanceof IsoNPC && ((IsoNPC)var1).isCombatAttackInterrupted()) {
            var3.choose(CombatTactics.Action.WAIT, "hit_reaction", System.currentTimeMillis());
            if (((IsoNPC)var1).isNativeCombatHitReaction()) {
               holdStill(var1);
            } else {
               HandWeapon var42 = getRangedWeapon(var1);
               if (var42 != null) {
                  RangedPositioning.tick(var1, var2, var42, false, false);
                  RangedPositioning.evadeWhilePlanning(var1, var2, true);
                  CombatTactics.Contact var43 = var3.position.contact;
                  if (var43 != null && !RangedPositioning.isFastTransit(var2) && var1.playerMoveDir.getLengthSquared() < 1.0E-5F) {
                     if (CombatTactics.weaponReady(var1)) {
                        NPCMovementUtil.enterRangedCombatStance(var1, var42);
                     }

                     CombatLocomotion.watch(var1, var43.x, var43.y);
                  }
               }
            }

            return BehaviorNode.State.RUNNING;
         } else if (var1.isPerformingShoveAnimation() || MeleeCombatNode.isAttackPending(var2, System.currentTimeMillis())) {
            var3.choose(CombatTactics.Action.WAIT, "shove", System.currentTimeMillis());
            holdStill(var1);
            return BehaviorNode.State.RUNNING;
         } else if (RangedFlanking.exitStairs(var1, var2, System.currentTimeMillis())) {
            return BehaviorNode.State.RUNNING;
         } else {
            IsoMovingObject var4 = var2.getMovingObject("bestTarget");
            if (!CombatTargetState.isCombatAttackable(var4)) {
               clearBurst(var2);
               var2.remove("bestTarget");
               return tickUnobserved(var1, var2);
            } else {
               HandWeapon var5 = getRangedWeapon(var1);
               if (var5 != null) {
                  long var6 = System.currentTimeMillis();
                  if (!CombatTactics.refreshVisualTarget(var1, var2, var6)) {
                     clearBurst(var2);
                     return tickUnobserved(var1, var2);
                  } else {
                     if (var3.fire.pending && var3.fire.mode == RangedFireControl.TargetMode.REMEMBERED_POSITION && !RangedFireControl.matches(var3.fire, var2)
                        )
                      {
                        cancelFire(var1, var2, "visual_reacquired");
                     }

                     var3.area.stop();
                     if (var3.aimWeapon != var5) {
                        if (var3.fire.pending) {
                           cancelFire(var1, var2, "weapon_changed");
                        }

                        var3.aimWeapon = var5;
                        var1.resetAimingDelay();
                        var2.remove("ranged.aimHoldTarget");
                        var2.remove("ranged.aimHoldStartMs");
                        clearBurst(var2);
                     }

                     RangedFlanking.preemptRecovery(var1, var2, var6);
                     if (tryEmergencyShove(var1, var2, var4, distanceBetween(var1, var4))) {
                        var3.choose(CombatTactics.Action.BACK_OFF, "emergency_shove", var6);
                        clearBurst(var2);
                        clearCrosshair(var1, var2);
                        return BehaviorNode.State.RUNNING;
                     } else if (WeaponRecovery.tick(var1, var2, var5)) {
                        return BehaviorNode.State.RUNNING;
                     } else if (WeaponRecovery.failed(var2, var5)) {
                        return handleFailedRecovery(var1, var2, var5, var4, var6);
                     } else {
                        updateAimHold(var2, var4);
                        if (var4 instanceof IsoPlayer && var6 < var3.selected.reactAt) {
                           var3.choose(CombatTactics.Action.WAIT, "reaction", var6);
                           clearBurst(var2);
                           chooseAction(var1, var2, var5, RangedWeaponProfile.of(var1, var5), false, false, false, var6);
                           if (!RangedPositioning.isFastTransit(var2)) {
                              enterAimPose(var1, var2, var4, var5, 0.0F, distanceBetween(var1, var4));
                           }

                           logFireGate(var1, var2, "reaction_delay");
                           return BehaviorNode.State.RUNNING;
                        } else {
                           reportWeaponState(var1, var2, var5);
                           float var8 = var1.getX();
                           float var9 = var1.getY();
                           float var10 = var4.getX();
                           float var11 = var4.getY();
                           float var12 = var10 - var8;
                           float var13 = var11 - var9;
                           float var14 = (float)Math.sqrt(var12 * var12 + var13 * var13);
                           RangedWeaponProfile var15 = RangedWeaponProfile.of(var1, var5);
                           float var16 = var15.range;
                           float var17 = computeUrgency(var1, var2, var4, var14);
                           boolean var18 = isBurstContinuation(var2, var4, var5);
                           if (shouldYieldRangedToFallback(var1, var5)) {
                              clearBurst(var2);
                              logFireGate(var1, var2, "ranged_unusable_handoff " + getWeaponName(var5));
                              return handoffToMeleeBehavior(var1, var2, var5);
                           } else {
                              CQBMode.applyCombatPosture(var1, var2, var4, var5);
                              boolean var19 = isWeaponReadyToFire(var1, var5);
                              boolean var20 = !var19 || var2.getBool("ranged.needsReload", false);
                              boolean var21 = VehicleAccess.hasTimedActions(var1);
                              NPCVirtualAim.Snapshot var22 = NPCVirtualAim.snapshot(var1);
                              boolean var23 = !var20
                                 && !var21
                                 && var1.isAiming()
                                 && var22 != null
                                 && var6 - var22.updatedAt <= 200L
                                 && var1.getRecoilDelay() <= 0.0F
                                 && var1.getMeleeDelay() <= 0.0F
                                 && var6 - var2.getLong("ranged.lastFireAt", 0L) >= var15.triggerMs
                                 && shouldPullTrigger(var1, var5, var4, var14, var17, updateAimHold(var2, var4), getMuzzleAngleDegrees(var1, var4), var22);
                              chooseAction(var1, var2, var5, var15, var20, var18, var23, var6);
                              if (RangedFlanking.concealedApproach(var1, var2, var6)) {
                                 logFireGate(var1, var2, "concealed_flank_approach");
                                 return BehaviorNode.State.RUNNING;
                              } else if (RangedPositioning.isFastTransit(var2)) {
                                 clearBurst(var2);
                                 clearCrosshair(var1, var2);
                                 logFireGate(var1, var2, "lowered_aim_travel");
                                 return BehaviorNode.State.RUNNING;
                              } else {
                                 NPCVirtualAim.Snapshot var24 = enterAimPose(var1, var2, var4, var5, var17, var14);
                                 serviceFireHandoff(var1, var2, var5, var6);
                                 if (var21) {
                                    logFireGate(var1, var2, "native_action");
                                    CQBMode.reportAssignmentBlocked(var1, var2, var4, "weapon_unready");
                                    return BehaviorNode.State.RUNNING;
                                 } else if (!var19) {
                                    clearBurst(var2);
                                    CQBMode.reportAssignmentBlocked(var1, var2, var4, "weapon_unready");
                                    return handleUnableToShoot(var1, var2, var5);
                                 } else {
                                    CQBMode.reportAssignmentRecovered(var1, var4, "weapon_unready");
                                    CQBMode.finishReload(var1);
                                    var2.set("ranged.needsReload", false);
                                    var2.remove("ranged.gibberishReload");
                                    clearLegacyReloadState(var1, var2);
                                    if (!var18
                                       && var3.opportunity.result != RangedShotSafety.Result.READY
                                       && shouldTacticalReload(
                                          readyRounds(var5),
                                          weaponCapacity(var5),
                                          hasBetterMagazine(var1, var5),
                                          Math.min(var14, findClosestThreatDist(var1, var2)),
                                          false
                                       )) {
                                       String var25 = WeaponRecovery.startTacticalReload(var1, var2, var5);
                                       if ("covering".equals(var25)) {
                                          logFireGate(var1, var2, "tactical_reload_stagger_covering");
                                          return BehaviorNode.State.RUNNING;
                                       }

                                       NavSpeedPolicy.forceWalk(var1);
                                       if ("queued".equals(var25) || "busy".equals(var25)) {
                                          var2.set("ranged.needsReload", true);
                                          if ("queued".equals(var25)) {
                                             reportReload(var1, var2);
                                          }

                                          logActionStatus(var1, var2, "TACTICAL_RELOAD", var25);
                                          return BehaviorNode.State.RUNNING;
                                       }
                                    }

                                    if (var14 > var16) {
                                       CQBMode.reportAssignmentBlocked(var1, var2, var4, "out_of_range");
                                       logFireGate(var1, var2, String.format("out_of_range dist=%.1f max=%.1f", var14, var16));
                                       return BehaviorNode.State.RUNNING;
                                    } else {
                                       CQBMode.reportAssignmentRecovered(var1, var4, "out_of_range");
                                       if (isFirePending(var2)) {
                                          logFireGate(var1, var2, "fire_pending");
                                          return BehaviorNode.State.RUNNING;
                                       } else if (var1.isPerformingAttackAnimation()) {
                                          CQBMode.reportAssignmentBlocked(var1, var2, var4, "fire_request");
                                          logFireGate(var1, var2, "attack_animation");
                                          return BehaviorNode.State.RUNNING;
                                       } else {
                                          boolean var44 = var18 && RangedWeaponProfile.automaticMode(var5);
                                          if ((!(var1.getRecoilDelay() > 0.0F) || var44) && !(var1.getMeleeDelay() > 0.0F)) {
                                             float var26 = getMuzzleAngleDegrees(var1, var4);
                                             long var27 = updateAimHold(var2, var4);
                                             long var29 = var18 ? computeBurstCadenceMs(var1, var5) : computeTriggerCooldownMs(var1, var5);
                                             long var31 = var2.getLong("ranged.lastFireAt", 0L);
                                             long var33 = System.currentTimeMillis() - var31;
                                             if (var31 > 0L && var33 < var29) {
                                                logFireGate(var1, var2, "trigger_cooldown " + (var29 - var33) + "ms");
                                                return BehaviorNode.State.RUNNING;
                                             } else {
                                                boolean var35 = var18
                                                   ? shouldContinueBurstFire(var14, var17, var26, var24)
                                                   : shouldPullTrigger(var1, var5, var4, var14, var17, var27, var26, var24);
                                                boolean var36 = !var35
                                                   && CQBMode.appliesTo(var1, var2)
                                                   && CQBMode.alignedFireWatchdog(var27, var26)
                                                   && CQBMode.hasClearShot(var1, var4);
                                                if (!var35 && !var36) {
                                                   logFireGate(
                                                      var1,
                                                      var2,
                                                      String.format(
                                                         "aiming held=%dms muzzle=%.1f reticle=%.1fpx/%.1fdeg urgency=%.2f aimDelay=%.1f",
                                                         var27,
                                                         var26,
                                                         var24 != null ? var24.screenErrorPixels : 999.0F,
                                                         var24 != null ? var24.errorDegrees : 90.0F,
                                                         var17,
                                                         var1.getAimingDelay()
                                                      )
                                                   );
                                                   return BehaviorNode.State.RUNNING;
                                                } else if (!CQBMode.hasClearShot(var1, var4)) {
                                                   clearBurst(var2);
                                                   CQBMode.reportAssignmentBlocked(var1, var2, var4, "shot_blocked");
                                                   RangedPositioning.blocked(var1, var2);
                                                   if (!RangedPositioning.hasAction(var2)) {
                                                      TargetSelector.reportRangedTargetBlocked(var1, var2, var4);
                                                   }

                                                   logFireGate(var1, var2, "shot_blocked");
                                                   return BehaviorNode.State.RUNNING;
                                                } else {
                                                   CQBMode.reportAssignmentRecovered(var1, var4, "shot_blocked");
                                                   int var37 = var18
                                                      ? 1
                                                      : var15.burstRounds(
                                                         readyRounds(var5), hasReloadSupply(var1, var5), var17, var14, var2.getInt("enemyCount", 0)
                                                      );
                                                   if (!var18
                                                      || !(var14 > var15.far)
                                                         && (var3.fire.intent != RangedWeaponProfile.FireIntent.EMERGENCY || !(var17 < 0.75F))) {
                                                      if (!var18) {
                                                         var15.selectMode(var5, var37);
                                                      }

                                                      if (RangedWeaponProfile.modeIs(var5.getFireMode(), "Burst")) {
                                                         var37 = Math.min(3, var37);
                                                      }

                                                      RangedShotSafety.Result var38 = RangedShotSafety.evaluate(var1, var2, var5);
                                                      if (var38 != RangedShotSafety.Result.READY) {
                                                         clearBurst(var2);
                                                         logFireGate(var1, var2, "combat_gate_" + var38.name());
                                                         return BehaviorNode.State.RUNNING;
                                                      } else {
                                                         var3.fire
                                                            .begin(
                                                               var5,
                                                               var4,
                                                               var37,
                                                               var18,
                                                               var18
                                                                  ? var3.fire.intent
                                                                  : var15.fireIntent(readyRounds(var5), hasReloadSupply(var1, var5), var17, var14),
                                                               var6
                                                            );
                                                         String var39 = issueFire(var1, var2, var5);
                                                         if (!"queued".equals(var39) && !"fired".equals(var39)) {
                                                            if (var3.fire.pending) {
                                                               var3.fire.cancel();
                                                            }

                                                            if ("busy".equals(var39)) {
                                                               CQBMode.reportAssignmentBlocked(var1, var2, var4, "fire_request");
                                                               logFireGate(var1, var2, "lua_busy");
                                                               return BehaviorNode.State.RUNNING;
                                                            } else if ("cannotShoot".equals(var39) || "noAmmo".equals(var39)) {
                                                               CQBMode.reportAssignmentBlocked(var1, var2, var4, "weapon_unready");
                                                               chooseAction(var1, var2, var5, var15, true, false, false, System.currentTimeMillis());
                                                               return handleUnableToShoot(var1, var2, var5);
                                                            } else if (var39 != null && var39.startsWith("blocked")) {
                                                               CQBMode.reportAssignmentBlocked(var1, var2, var4, "fire_request");
                                                               logFireGate(var1, var2, "lua_fire_" + var39 + " " + describeFireBlock(var1));
                                                               return BehaviorNode.State.RUNNING;
                                                            } else {
                                                               CQBMode.reportAssignmentBlocked(var1, var2, var4, "fire_request");
                                                               logFireGate(var1, var2, "lua_fire_" + var39);
                                                               return BehaviorNode.State.RUNNING;
                                                            }
                                                         } else {
                                                            long var40 = System.currentTimeMillis();
                                                            recordFireHandoff(var1, var2, var3.fire.pending ? "queued" : "fired", var40);
                                                            CombatTracker.get(var1)
                                                               .logEvent(
                                                                  String.format(
                                                                     "RANGED FIRE_REQUEST dist=%.1f urgency=%.2f held=%dms muzzle=%.1f reticle=%.1fpx mode=%s plan=%d remaining=%d ammo=%d chamber=%s",
                                                                     var14,
                                                                     var17,
                                                                     var27,
                                                                     var26,
                                                                     var24 != null ? var24.screenErrorPixels : 999.0F,
                                                                     getFireMode(var5),
                                                                     var37,
                                                                     var2.getInt("ranged.burstRemaining", 0),
                                                                     safeAmmoCount(var5),
                                                                     isRoundChambered(var5)
                                                                  )
                                                               );
                                                            return BehaviorNode.State.RUNNING;
                                                         }
                                                      }
                                                   } else {
                                                      clearBurst(var2);
                                                      return BehaviorNode.State.RUNNING;
                                                   }
                                                }
                                             }
                                          } else {
                                             logFireGate(
                                                var1, var2, String.format("attack_delay recoil=%.1f melee=%.1f", var1.getRecoilDelay(), var1.getMeleeDelay())
                                             );
                                             return BehaviorNode.State.RUNNING;
                                          }
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               } else if (WeaponRecovery.tick(var1, var2, null)) {
                  return BehaviorNode.State.RUNNING;
               } else {
                  clearBurst(var2);
                  clearCrosshair(var1, var2);
                  return BehaviorNode.State.FAILURE;
               }
            }
         }
      }
   }

   public static void chooseAction(
      IsoPlayer var0, Blackboard var1, HandWeapon var2, RangedWeaponProfile var3, boolean var4, boolean var5, boolean var6, long var7
   ) {
      CombatTactics.Context var9 = CombatTactics.get(var1);
      var9.advanceReason = "higher_priority_action";
      var9.advanceEvaluatedAt = var7;
      IsoMovingObject var10 = var1.getMovingObject("bestTarget");
      RangedShotSafety.Opportunity var11 = RangedShotSafety.assessOpportunity(var0, var1, var2, var7);
      if (var4) {
         var9.choose(CombatTactics.Action.RECOVER, "weapon_unready", var7);
         var9.movementOwner = "weapon_recovery";
         moveWhileReloading(var0, var1, var10);
      } else if (VehicleAccess.hasTimedActions(var0)) {
         holdPosition(var0, var1, "native_action", var7);
         var9.choose(CombatTactics.Action.WAIT, "native_action", var7);
      } else if (!spaceFromMelee(var0, var1, var7, false)) {
         if (CQBMode.needsCombatReturn(var0, var1) && CQBMode.moveInFormationWhileAiming(var0, var1)) {
            RangedPositioning.clear(var0, var1);
            var9.choose(CombatTactics.Action.AIM_MOVE, "formation", var7);
            var9.movementOwner = "formation";
         } else if (var11.result != RangedShotSafety.Result.VISIBILITY && var10 != null) {
            boolean var12 = var9.pressure.blocksExposure(var0, var7);
            CombatSurvival.State var13 = CombatSurvival.assess(var0, var1, var7);
            var9.pressure.pinned = false;
            boolean var14 = var13.protectedHere;
            boolean var15 = var11.result == RangedShotSafety.Result.READY;
            boolean var16 = RangedFireControl.committed(var0, var1, var7);
            boolean var17 = !var11.exposedThreat
               || !var12 && (var9.fire.pending || var5 || var0.isPerformingAttackAnimation() || var6 && var9.fire.confirmedSequence == 0L);
            float var18 = distanceBetween(var0, var10);
            RangedPositioning.State var19 = var9.position;
            int var20 = visibleArmedThreats(var9, var7);
            float var21 = var0.getStats() == null ? 1.0F : var0.getStats().get(CharacterStat.ENDURANCE);
            if (var9.withdrawalThreat == null && var13.seekSafety && !var13.immediate && var13.danger != null && var1.getOrder() != Blackboard.OrderType.STAY) {
               beginWithdrawal(var0, var9, var13.danger, var7);
            }

            if (var9.withdrawalThreat != null) {
               RangedFlanking.cancel(var0, var1, "flank_withdrawal", var7);
            }

            if (var9.withdrawalThreat == null || var14 || !continueWithdrawal(var0, var1, var9, var2, var7)) {
               boolean var22 = var9.withdrawalThreat != null && var14 && (var19.chosen == null || var19.stage == RangedPositioning.Stage.HOLDING);
               if (var15 && var10 instanceof IsoPlayer && var22 && isWeaponReadyToFire(var0, var2)) {
                  holdPosition(var0, var1, "protected_return_fire", var7);
               } else {
                  if (var12 && !var14) {
                     RangedFlanking.cancel(var0, var1, "flank_danger", var7);
                     if (RangedPositioning.tick(var0, var1, var2, false, false)
                        || var18 <= var3.range && RangedPositioning.evadeWhilePlanning(var0, var1, true)) {
                        var9.choose(CombatTactics.Action.BACK_OFF, "incoming_fire_cover", var7);
                        return;
                     }

                     var9.pressure.pinned = !var9.position.planning;
                     if (var19.planning && !var15) {
                        holdPosition(var0, var1, "finding_protection", var7);
                        return;
                     }
                  }

                  int var23 = rangedMovementIntent(
                     distanceBetween(var0, var10),
                     var3.range,
                     findClosestThreatDist(var0, var1),
                     var1.getInt("enemyCount", 0),
                     var1.getInt("ranged.positionIntent", 0)
                  );
                  if (var23 < 0 && closeThreatLevel(var0, var10) && !CQBMode.appliesTo(var0, var1)) {
                     RangedFlanking.cancel(var0, var1, "flank_close_threat", var7);
                     RangedPositioning.clear(var0, var1);
                     positionForRangedCombat(var0, var1, var10, var3);
                  } else {
                     float var24 = spacingDistance(var3);
                     if (var15
                        && !var14
                        && !RangedPositioning.hasAction(var1)
                        && !CQBMode.appliesTo(var0, var1)
                        && var1.getOrder() != Blackboard.OrderType.STAY
                        && closeThreatLevel(var0, var10)
                        && var10 instanceof IsoPlayer
                        && var9.selected.armed
                        && var18 > 0.01F
                        && var7 >= var9.selected.reactAt
                        && !var9.selected.hasOpening(var7)
                        && !RangedFlanking.active(var1)
                        && var18 < var24 - (var1.getInt("ranged.positionIntent", 0) < 0 ? 0.0F : 0.9F)) {
                        RangedFlanking.cancel(var0, var1, "flank_close_threat", var7);
                        var1.set("ranged.positionIntent", -1);
                        moveForSpacing(
                           var0, var1, (var0.getX() - var10.getX()) / var18, (var0.getY() - var10.getY()) / var18, var24 - var18, -1, "weapon_spacing"
                        );
                     } else if (var9.withdrawalThreat == null || !continueWithdrawal(var0, var1, var9, var2, var7)) {
                        if (var15
                           && var9.selected.hasOpening(var7)
                           && !var12
                           && var9.withdrawalThreat == null
                           && var13.armedThreats <= 1
                           && var7 >= var9.selected.reactAt
                           && CombatSurvival.canAdvance(var0, var1, var7)
                           && RangedPositioning.hasAction(var1)
                           && !RangedPositioning.permitsFire(var0, var1)) {
                           RangedPositioning.clear(var0, var1, "visible_opening");
                        }

                        float var25 = CombatProfile.courage(var0).approachRange(var3);
                        if (!var9.selected.hasOpening(var7)) {
                           var25 = Math.max(var25, var24);
                        }

                        var9.advanceReason = advanceGate(var0, var1, var3, var11, var12, var20, var18, var25, var21, var7);
                        if (var9.advanceReason.equals("eligible")) {
                           if (RangedPositioning.hasAction(var1) || var19.planning) {
                              RangedPositioning.clear(var0, var1);
                           }

                           positionForRangedCombat(var0, var1, var10, var3, 1, var25);
                        } else if (!RangedFlanking.tick(var0, var1, var2, var11, var7)) {
                           if (var11.result == RangedShotSafety.Result.BYSTANDER) {
                              if (var9.laneBlockedAt == 0L) {
                                 var9.laneBlockedAt = var7;
                              }
                           } else {
                              var9.laneBlockedAt = 0L;
                           }

                           boolean var26 = var11.result == RangedShotSafety.Result.BYSTANDER && var7 - var9.laneBlockedAt < 500L;
                           if (var26
                              || (!var15 || !var6 && !var16) && !var9.fire.pending && !var5 && !var0.isPerformingAttackAnimation()
                              || !RangedPositioning.evading(var1)
                              || !RangedPositioning.evadeWhilePlanning(var0, var1, true)) {
                              if (var15
                                 && var17
                                 && (var6 || var16 || var5 && RangedPositioning.permitsFire(var0, var1))
                                 && !RangedPositioning.isFastTransit(var1)) {
                                 if (RangedPositioning.hasAction(var1)) {
                                    tickPosition(var0, var1, var2, var19.allowAngles, var7);
                                 } else {
                                    if (var19.planning) {
                                       RangedPositioning.clear(var0, var1);
                                    }

                                    holdPosition(var0, var1, var16 ? "attack_committed" : "prepared_shot", var7);
                                 }
                              } else if (RangedPositioning.hasAction(var1)) {
                                 if (var19.stage == RangedPositioning.Stage.MOVING && var19.chosen.angleOnly && var15 && !var11.exposedThreat) {
                                    if (var9.openingAt == 0L) {
                                       var9.openingAt = var7;
                                    }

                                    if (var7 - var9.openingAt >= 300L) {
                                       RangedPositioning.clear(var0, var1);
                                       holdPosition(var0, var1, "new_opening", var7);
                                       return;
                                    }
                                 } else {
                                    var9.openingAt = 0L;
                                 }

                                 boolean var27 = var19.chosen.crouch == var19.chosen.fireCrouch
                                    && CombatTactics.distanceSq(var19.chosen.x, var19.chosen.y, var19.chosen.fireX, var19.chosen.fireY) < 0.01F;
                                 boolean var28 = var11.result == RangedShotSafety.Result.OBSTACLE
                                    || var11.result == RangedShotSafety.Result.BYSTANDER && !var26;
                                 if (var28 && (var19.stage == RangedPositioning.Stage.PEEKING || var19.stage == RangedPositioning.Stage.HOLDING && var27)) {
                                    RangedPositioning.blocked(var0, var1);
                                 }

                                 tickPosition(var0, var1, var2, var19.allowAngles || var28, var7);
                              } else {
                                 var9.openingAt = 0L;
                                 if (var19.planning && !var15) {
                                    tickPosition(var0, var1, var2, var19.allowAngles, var7);
                                 } else if (var26 || var15 && var17) {
                                    if (var19.planning || var19.ownsPosture || var19.fastTransit) {
                                       RangedPositioning.clear(var0, var1);
                                    }

                                    holdPosition(
                                       var0, var1, var26 ? "friendly_crossing" : (var9.selected.recovering ? "visible_recovery_opening" : "useful_shot"), var7
                                    );
                                 } else if (var11.exposedThreat) {
                                    tickPosition(var0, var1, var2, false, var7);
                                    if (!var19.planning
                                       && !RangedPositioning.hasAction(var1)
                                       && var11.result == RangedShotSafety.Result.RANGE
                                       && var3.range > 0.0F
                                       && NavGrid.levelOf(var0) == NavGrid.levelOf(var10)) {
                                       positionForRangedCombat(var0, var1, var10, var3);
                                    }
                                 } else if (var11.result == RangedShotSafety.Result.RANGE
                                    && var3.range > 0.0F
                                    && NavGrid.levelOf(var0) == NavGrid.levelOf(var10)) {
                                    positionForRangedCombat(var0, var1, var10, var3);
                                 } else if (var11.result != RangedShotSafety.Result.OBSTACLE && var11.result != RangedShotSafety.Result.BYSTANDER) {
                                    holdPosition(var0, var1, "no_usable_position", var7);
                                 } else {
                                    tickPosition(var0, var1, var2, true, var7);
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         } else {
            holdPosition(var0, var1, "lost_sight", var7);
         }
      }
   }

   private static String advanceGate(
      IsoPlayer var0,
      Blackboard var1,
      RangedWeaponProfile var2,
      RangedShotSafety.Opportunity var3,
      boolean var4,
      int var5,
      float var6,
      float var7,
      float var8,
      long var9
   ) {
      CombatTactics.Context var11 = CombatTactics.get(var1);
      IsoMovingObject var12 = var1.getMovingObject("bestTarget");
      if (var4) {
         return "incoming_fire";
      } else if (var11.fire.pending && RangedPositioning.evading(var1)) {
         return "firing_evasion";
      } else if (RangedFlanking.active(var1)) {
         return "flank_active";
      } else if (var11.flank.intent == RangedFlanking.Intent.ANGLE
         && "flank_opening".equals(var11.flank.reason)
         && var11.position.contact == var11.selected
         && var9 < var11.position.commitUntil) {
         return "angle_committed";
      } else if (!(var12 instanceof IsoPlayer)) {
         return "not_human_opponent";
      } else if (var1.getOrder() == Blackboard.OrderType.STAY) {
         return "stay_order";
      } else if (var9 < var11.selected.reactAt) {
         return "reaction_delay";
      } else if (RangedPositioning.hasAction(var1) && var11.position.stage != RangedPositioning.Stage.HOLDING) {
         return "cover_action";
      } else if (var3.result == RangedShotSafety.Result.BYSTANDER) {
         return "bystander";
      } else if (!CombatSurvival.canAdvance(var0, var1, var9)) {
         return "survival";
      } else if (!shouldAdvance(
         var11.selected.hasOpening(var9, !RangedPositioning.hasAction(var1)), var3.exposedThreat, var5, var6, var7, CombatTactics.healthFraction(var0), var8
      )) {
         return "no_safe_opening";
      } else {
         return NavGrid.levelOf(var0) != NavGrid.levelOf(var12) ? "different_floor" : "eligible";
      }
   }

   public static boolean suspendForNativeReaction(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.get(var1);
      long var3 = System.currentTimeMillis();
      if (CombatTactics.incapacitated(var0)) {
         if (!var2.nativeSuspended) {
            cancelFire(var0, var1, "native_hit_reaction");
         }

         var2.nativeSuspended = true;
         var2.position.fastTransit = false;
         NPCMovementUtil.stopMovement(var0, false);
         var2.choose(CombatTactics.Action.WAIT, "hit_reaction", var3);
         logFireGate(var0, var1, "native_hit_reaction");
         return true;
      } else {
         if (var2.nativeSuspended) {
            var2.nativeSuspended = false;
            var2.position.progressAt = var2.position.peekProgressAt = var2.flank.progressAt = var2.progressAt = var3;
            var2.position.progressX = var2.flank.progressX = var2.progressX = var0.getX();
            var2.position.progressY = var2.flank.progressY = var2.progressY = var0.getY();
         }

         return false;
      }
   }

   private static int visibleArmedThreats(CombatTactics.Context var0, long var1) {
      int var3 = 0;

      for (CombatTactics.Contact var5 : var0.contacts) {
         if (var5.visible && var5.armed && var1 - var5.visualAt <= 200L) {
            var3++;
         }
      }

      return var3;
   }

   public static boolean shouldWithdraw(boolean var0, int var1, float var2, float var3) {
      return var0 && (var2 < 0.45F || var3 < 0.2F);
   }

   public static boolean shouldAdvance(boolean var0, boolean var1, int var2, float var3, float var4, float var5, float var6) {
      return var0 && !var1 && var2 <= 1 && var5 >= 0.6F && var6 >= 0.3F && var4 > 0.0F && var3 > var4 + 1.0F;
   }

   private static void tickPosition(IsoPlayer var0, Blackboard var1, HandWeapon var2, boolean var3, long var4) {
      CombatTactics.Context var6 = CombatTactics.get(var1);
      boolean var7 = RangedPositioning.tick(var0, var1, var2, false, var3);
      RangedPositioning.State var8 = var6.position;
      if (!var7) {
         if (!var8.planning || !var6.opportunity.exposedThreat || !RangedPositioning.evadeWhilePlanning(var0, var1, var6.opportunity.exposedThreat)) {
            holdPosition(var0, var1, var8.planning ? "finding_position" : "no_reachable_position", var4);
            if (!var8.planning && var3 && var6.selected != null) {
               TargetSelector.reportRangedTargetBlocked(var0, var1, var6.selected.target);
            }
         }
      } else {
         CombatTactics.Action var9 = var8.fastTransit
            ? CombatTactics.Action.TRAVEL
            : (
               var8.stage != RangedPositioning.Stage.MOVING && var8.stage != RangedPositioning.Stage.RETURNING
                  ? CombatTactics.Action.HOLD_FIRE
                  : (var3 ? CombatTactics.Action.CHANGE_ANGLE : CombatTactics.Action.AIM_MOVE)
            );
         var6.choose(var9, var8.reason, var4);
      }
   }

   private static void holdPosition(IsoPlayer var0, Blackboard var1, String var2, long var3) {
      NavSpeedPolicy.clearCombatTravel(var0);
      NPCMovementUtil.stopRangedMovement(var0);
      NavSpeedPolicy.forceWalk(var0);
      CombatTactics.Context var5 = CombatTactics.get(var1);
      var5.position.fastTransit = false;
      var5.choose(CombatTactics.Action.HOLD_FIRE, var2, var3);
      var5.movementOwner = "ranged_hold";
      var1.remove("ranged.positionIntent");
   }

   public static BehaviorNode.State tickUnobserved(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.get(var1);
      var2.fireBlock = "no_visible_target";
      var2.advanceReason = "no_visible_target";
      var2.advanceEvaluatedAt = System.currentTimeMillis();
      if (suspendForNativeReaction(var0, var1)) {
         return BehaviorNode.State.RUNNING;
      } else {
         RangedFlanking.preemptRecovery(var0, var1, System.currentTimeMillis());
         if (WeaponRecovery.tick(var0, var1, getRangedWeapon(var0))) {
            return BehaviorNode.State.RUNNING;
         } else {
            if (var2.fire.pending && var2.fire.mode != RangedFireControl.TargetMode.REMEMBERED_POSITION) {
               cancelFire(var0, var1, "no_firing_target");
            }

            var2.opportunity.reset();
            var2.openingAt = var2.laneBlockedAt = 0L;
            HandWeapon var3 = getRangedWeapon(var0);
            long var4 = System.currentTimeMillis();
            if (!RangedPositioning.isFastTransit(var1)) {
               CombatLocomotion.watchThreat(var0, var1);
            }

            if (WeaponRecovery.failed(var1, var3)) {
               return handleFailedRecovery(var0, var1, var3, null, var4);
            } else {
               if (var3 != null && isWeaponReadyToFire(var0, var3) && !VehicleAccess.hasTimedActions(var0)) {
                  RangedFireControl.prepareArea(var0, var1, var3, var4);
               }

               if (continueRetreat(var0, var1, var2, var4, false)) {
                  if (!tickSuppression(var0, var1, var3, var4)) {
                     if (var2.fire.pending) {
                        cancelFire(var0, var1, "suppression_ended");
                     }

                     var2.area.stop();
                  }

                  return BehaviorNode.State.RUNNING;
               } else {
                  var2.choose(CombatTactics.Action.WAIT, "lost_sight", System.currentTimeMillis());
                  if (RangedFlanking.tick(var0, var1, getRangedWeapon(var0), null, System.currentTimeMillis())) {
                     return BehaviorNode.State.RUNNING;
                  } else if (!RangedPositioning.hasAction(var1) && !var2.position.planning && !CombatTactics.hasResponse(var1)) {
                     return BehaviorNode.State.FAILURE;
                  } else if (var3 != null && CombatTactics.autonomous(var0)) {
                     clearBurst(var1);
                     boolean var6 = RangedPositioning.hasAction(var1)
                        && (var2.position.stage == RangedPositioning.Stage.MOVING || var2.position.stage == RangedPositioning.Stage.RETURNING);
                     if (var6) {
                        RangedPositioning.tick(var0, var1, var3, false, var2.position.allowAngles);
                     }

                     if (!VehicleAccess.hasTimedActions(var0)
                        && isWeaponReadyToFire(var0, var3)
                        && var2.area.active(var4)
                        && tickSuppression(var0, var1, var3, var4)) {
                        return BehaviorNode.State.RUNNING;
                     } else if (var2.fire.pending && var2.fire.claimed) {
                        return BehaviorNode.State.RUNNING;
                     } else {
                        if (var2.fire.pending) {
                           cancelFire(var0, var1, "suppression_ended");
                        }

                        var2.area.stop();
                        if (var6) {
                           return BehaviorNode.State.RUNNING;
                        } else {
                           if (!var0.isPerformingAttackAnimation()) {
                              var0.setInitiateAttack(false);
                           }

                           if (!var0.isPerformingShoveAnimation()
                              && (!var0.isPerformingAttackAnimation() || var2.position.stage == RangedPositioning.Stage.RETURNING)
                              && (!(var0 instanceof IsoNPC) || !((IsoNPC)var0).isCombatAttackInterrupted())) {
                              boolean var7 = VehicleAccess.hasTimedActions(var0);
                              boolean var8 = !isWeaponReadyToFire(var0, var3) || var7 && var1.getBool("ranged.needsReload", false);
                              if (!var8) {
                                 var1.set("ranged.needsReload", false);
                                 var1.remove("ranged.gibberishReload");
                                 CQBMode.finishReload(var0);
                              }

                              boolean var9 = RangedPositioning.tick(var0, var1, var3, var8, !var8 && var2.position.allowAngles);
                              if (!var9 && RangedPositioning.evading(var1) && RangedPositioning.evadeWhilePlanning(var0, var1)) {
                                 return BehaviorNode.State.RUNNING;
                              } else {
                                 var2.choose(
                                    var8 ? CombatTactics.Action.RECOVER : CombatTactics.Action.TRAVEL,
                                    var8 ? "weapon_unready" : (var2.pressure.active(var4) ? "incoming_fire_cover" : "dated_cover_route"),
                                    var4
                                 );
                                 CombatTactics.Context var10 = CombatTactics.get(var1);
                                 CombatTactics.Contact var11 = var10.position.contact;
                                 if (var11 != null
                                    && !RangedPositioning.isFastTransit(var1)
                                    && (var0.isAiming() || var0.playerMoveDir.getLengthSquared() < 1.0E-6F)) {
                                    CombatLocomotion.watch(var0, var1, var11);
                                 }

                                 if (var8 && !var7) {
                                    return handleUnableToShoot(var0, var1, var3);
                                 } else if (!var9 && var2.pressure.active(var4)) {
                                    holdPosition(var0, var1, "watch_incoming_fire", var4);
                                    if (CombatTactics.weaponReady(var0) && !var7) {
                                       NPCMovementUtil.enterRangedCombatStance(var0, var3);
                                    }

                                    float var12 = var2.pressure.direction.x - var0.getX();
                                    float var13 = var2.pressure.direction.y - var0.getY();
                                    var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(var13, var12)));
                                    return BehaviorNode.State.RUNNING;
                                 } else {
                                    return !var9 && !var7 && !var2.position.planning ? BehaviorNode.State.FAILURE : BehaviorNode.State.RUNNING;
                                 }
                              }
                           } else {
                              return BehaviorNode.State.RUNNING;
                           }
                        }
                     }
                  } else {
                     RangedPositioning.clear(var0, var1);
                     return BehaviorNode.State.FAILURE;
                  }
               }
            }
         }
      }
   }

   private static boolean tickSuppression(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      CombatTactics.Context var5 = CombatTactics.get(var1);
      RangedFireControl.Area var6 = var5.area;
      if (!var6.active(var3) || var6.weapon != var2) {
         return false;
      } else if (RangedPositioning.isFastTransit(var1)) {
         return false;
      } else {
         NPCMovementUtil.enterRangedCombatStance(var0, var2);
         clearRangedAimAnimationState(var0);
         NPCVirtualAim.Snapshot var7 = NPCVirtualAim.updatePoint(var0, var1, var2, var6.point.x, var6.point.y, var6.point.z + var6.point.height, var6.evidence);
         NPCBootstrap.refreshRangedReticleData(var0, var2);
         IsoGridSquare var8 = var0.getCell().getGridSquare((int)Math.floor(var6.point.x), (int)Math.floor(var6.point.y), (int)Math.floor(var6.point.z));
         if (var8 != null) {
            var0.setAttackTargetSquare(var8);
         }

         if (var5.fire.pending) {
            serviceFireHandoff(var0, var1, var2, var3);
            if (var5.fire.pending && var5.fire.claimed) {
               return true;
            }
         }

         RangedShotSafety.Result var9 = RangedShotSafety.checkArea(var0, var1, var2);
         if (var9 != RangedShotSafety.Result.READY && var9 != RangedShotSafety.Result.AIM) {
            if (var5.fire.pending) {
               cancelFire(var0, var1, "suppression_" + var9.name());
            }

            var6.stop();
            return false;
         } else {
            if (var0.playerMoveDir.getLengthSquared() > 1.0E-5F) {
               var5.choose(CombatTactics.Action.BACK_OFF, "moving_suppression", var3);
            } else {
               holdPosition(var0, var1, "suppression", var3);
               var5.movementOwner = "suppression";
            }

            if (var5.fire.pending || var0.isPerformingAttackAnimation() || var0.getRecoilDelay() > 0.0F || var0.getMeleeDelay() > 0.0F) {
               return true;
            } else if (readyRounds(var2) > 2 && isWeaponReadyToFire(var0, var2)) {
               float var10 = (float)Math.hypot(var6.point.x - var0.getX(), var6.point.y - var0.getY());
               float var11 = pointAngle(var0, var6.point.x, var6.point.y);
               if (var9 == RangedShotSafety.Result.READY && shouldPullTrigger(var0, var2, null, var10, 0.0F, var3 - var6.aimAt, var11, var7)) {
                  RangedWeaponProfile var12 = RangedWeaponProfile.of(var0, var2);
                  var12.selectMode(var2, var6.remaining);
                  var5.fire
                     .begin(
                        var2,
                        null,
                        var6.remaining,
                        var6.fired > 0,
                        var12.automatic ? RangedWeaponProfile.FireIntent.CONTROLLED : RangedWeaponProfile.FireIntent.SINGLE,
                        var3
                     );
                  var5.fire.mode = RangedFireControl.TargetMode.REMEMBERED_POSITION;
                  var5.fire.evidence = var6.evidence;
                  String var13 = issueFire(var0, var1, var2);
                  if (!"queued".equals(var13) && !"fired".equals(var13)) {
                     if (var5.fire.pending) {
                        cancelFire(var0, var1, "suppression_" + var13);
                     }

                     if (!"busy".equals(var13)) {
                        var6.stop();
                     }
                  } else {
                     recordFireHandoff(var0, var1, var5.fire.pending ? "queued" : "fired", var3);
                  }

                  return true;
               } else {
                  return true;
               }
            } else {
               var6.stop();
               return false;
            }
         }
      }
   }

   private static String issueFire(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      if (var0 instanceof IsoNPC) {
         ((IsoNPC)var0).beginAutonomousCombatAttack();
      }

      primeVanillaAttackAnimation(var0);
      return requestRangedAction(var1, "fire", "NPCFW_RangedActions_requestFire", var0, var2, 0L);
   }

   private static float pointAngle(IsoPlayer var0, float var1, float var2) {
      float var3 = var1 - var0.getX();
      float var4 = var2 - var0.getY();
      float var5 = (float)Math.hypot(var3, var4);
      if (var5 < 0.001F) {
         return 180.0F;
      } else {
         Vector2 var6 = var0.getForwardDirection();
         float var7 = var6.x;
         float var8 = var6.y;
         BallisticsController var9 = var0.getBallisticsController();
         if (var9 != null && var9.getMuzzleDirection() != null) {
            Vector3 var10 = var9.getMuzzleDirection();
            float var11 = (float)Math.hypot(var10.x, var10.y);
            if (var11 > 0.01F) {
               var7 = var10.x / var11;
               var8 = var10.y / var11;
            }
         }

         return (float)Math.toDegrees(Math.acos(Math.max(-1.0F, Math.min(1.0F, (var7 * var3 + var8 * var4) / var5))));
      }
   }

   public static String recoveryOperation(IsoPlayer var0, HandWeapon var1, boolean var2) {
      if (CombatTactics.weaponReady(var0) || recoverMarzSelfLoadingCycle(var1)) {
         return "READY";
      } else if (var1.getCondition() <= 0 || isFireModeSafe(var1)) {
         return "";
      } else if (isJammed(var1)) {
         return "RACK";
      } else if (var2 && shouldReloadBeforeRacking(var1)) {
         return "RELOAD";
      } else if (shouldRackToReady(var1)) {
         return "RACK";
      } else {
         return var2 && canRequestReload(var1) ? "RELOAD" : "";
      }
   }

   private static BehaviorNode.State handleUnableToShoot(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      if (WeaponRecovery.tick(var0, var1, var2)) {
         return BehaviorNode.State.RUNNING;
      } else {
         var1.set("ranged.needsReload", !CombatTactics.weaponReady(var0, var2));
         setCrosshairState(var0, var1, "needs_reload");
         return BehaviorNode.State.RUNNING;
      }
   }

   private static void reportWeaponState(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var3 = (IsoNPC)var0;
         boolean var4 = CQBMode.appliesTo(var0, var1);
         boolean var5 = isJammed(var2);
         boolean var6 = false;

         try {
            var6 = var2.getCondition() <= 0;
         } catch (Throwable var13) {
         }

         int var7 = safeAmmoCount(var2) + (isRoundChambered(var2) ? 1 : 0);
         boolean var8 = hasReloadSupply(var0, var2);
         String var9 = var5 ? "jam" : (var6 ? "break" : (var7 <= 0 && !var8 ? "empty" : null));
         if (!var4 || var9 == null) {
            var1.remove("ranged.gibberishFailure");
         } else if (!var1.getBool("ranged.gibberishFailure", false)) {
            GibberishBridge.emit(var3, "cqb.weapon_failure", var1.getFollowTarget(), var1.getMovingObject("bestTarget"), var1.getInt("enemyCount", 0), var9);
            var1.set("ranged.gibberishFailure", true);
         }

         String var10 = var5 ? "Danger|Weapon jammed" : (var6 ? "Danger|Weapon broke" : null);
         if (!var4 && var10 != null && !var1.getBool("ranged.gibberishGeneralFailure", false)) {
            GibberishBridge.emit(var3, var10, var1.getFollowTarget(), var1.getMovingObject("bestTarget"), var1.getInt("enemyCount", 0), "");
            var1.set("ranged.gibberishGeneralFailure", true);
         } else if (var10 == null) {
            var1.remove("ranged.gibberishGeneralFailure");
         }

         boolean var11 = var7 <= 0 && !var8;
         if (var11 && !var4 && !var1.getBool("ranged.gibberishEmpty", false)) {
            GibberishBridge.emit(var3, "combat.ammo_empty");
         }

         if (var11) {
            var1.set("ranged.gibberishEmpty", true);
         } else {
            var1.remove("ranged.gibberishEmpty");
         }

         boolean var12 = var7 > 0 && var7 <= 2 && !var8;
         if (var12 && !var1.getBool("ranged.gibberishLow", false)) {
            GibberishBridge.emit(var3, "combat.ammo_low", var1.getFollowTarget(), var1.getMovingObject("bestTarget"), var1.getInt("enemyCount", 0), "");
         }

         if (var12) {
            var1.set("ranged.gibberishLow", true);
         } else {
            var1.remove("ranged.gibberishLow");
         }
      }
   }

   private static void reportReload(IsoPlayer var0, Blackboard var1) {
      if (var0 instanceof IsoNPC && !var1.getBool("ranged.gibberishReload", false)) {
         boolean var2 = CQBMode.appliesTo(var0, var1);
         int var3 = Math.floorMod(var1.getInt("cqb.coverageLane", 0), 8);
         String var4 = var3 == 4 ? "rear" : (var3 >= 1 && var3 <= 3 ? "right" : (var3 >= 5 && var3 <= 7 ? "left" : "front"));
         GibberishBridge.emit(
            (IsoNPC)var0,
            var2 ? "cqb.reload" : "Danger|Reloading under pressure",
            var1.getFollowTarget(),
            var1.getMovingObject("bestTarget"),
            var1.getInt("enemyCount", 0),
            var4
         );
         var1.set("ranged.gibberishReload", true);
      }
   }

   private static boolean shouldYieldRangedToFallback(IsoPlayer var0, HandWeapon var1) {
      try {
         if (var1 == null) {
            return false;
         } else if (isWeaponReadyToFire(var0, var1)) {
            return false;
         } else if (isFireModeSafe(var1)) {
            return true;
         } else if (isJammed(var1)) {
            return false;
         } else {
            return hasReloadSupply(var0, var1) ? false : !shouldRackToReady(var1);
         }
      } catch (Exception var3) {
         return false;
      }
   }

   private static BehaviorNode.State handoffToMeleeBehavior(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      return handleFailedRecovery(var0, var1, var2, var1.getMovingObject("bestTarget"), System.currentTimeMillis());
   }

   private static BehaviorNode.State handleFailedRecovery(IsoPlayer var0, Blackboard var1, HandWeapon var2, IsoMovingObject var3, long var4) {
      WeaponSelector.enforceROE(var0, var1);
      if (NPCController.has(var0) && NPCController.get(var0).isEquipping()) {
         return BehaviorNode.State.RUNNING;
      } else if (var0.getPrimaryHandItem() != var2) {
         return BehaviorNode.State.FAILURE;
      } else {
         CombatTactics.Context var6 = CombatTactics.get(var1);
         CombatTactics.Contact var7 = RangedPositioning.currentThreat(var0, var1, var6.selected, var4);
         if (var6.withdrawalThreat == null || var4 > var6.withdrawalThreat.expiresAt) {
            if (var7 == null || var4 > var7.expiresAt) {
               holdPosition(var0, var1, "weapon_unavailable", var4);
               return BehaviorNode.State.FAILURE;
            }

            beginWithdrawal(var0, var6, var7, var4);
         }

         RangedFlanking.cancel(var0, var1, "weapon_unavailable", var4);
         continueWithdrawal(var0, var1, var6, var2, var4);
         return BehaviorNode.State.RUNNING;
      }
   }

   private static NPCVirtualAim.Snapshot enterAimPose(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, HandWeapon var3, float var4, float var5) {
      NPCMovementUtil.enterRangedCombatStance(var0, var3);
      clearRangedAimAnimationState(var0);
      AIBrainPlayerControlVars var6 = NPCMovementUtil.getVars(var0);
      if (var6 != null) {
         var6.aiming = true;
         var6.melee = false;
         if (!isFirePending(var1)) {
            var6.initiateAttack = false;
         }
      }

      var0.setIsAiming(true);
      NPCVirtualAim.Snapshot var7 = NPCVirtualAim.update(var0, var1, var2, var3, var4, var5);
      NPCBootstrap.refreshRangedReticleData(var0, var3);
      IsoGridSquare var8 = var2.getCurrentSquare();
      if (var8 != null) {
         var0.setAttackTargetSquare(var8);
      }

      clearRangedAimAnimationState(var0);
      return var7;
   }

   private static void clearRangedAimAnimationState(IsoPlayer var0) {
      try {
         var0.setDoShove(false);
         var0.setDoGrapple(false);
         NPCMovementUtil.clearGroundAttackState(var0);
         var0.clearVariable("PistolWhipAnim");
      } catch (Throwable var2) {
      }
   }

   private static boolean shouldPullTrigger(
      IsoPlayer var0, HandWeapon var1, IsoMovingObject var2, float var3, float var4, long var5, float var7, NPCVirtualAim.Snapshot var8
   ) {
      if (var8 != null && var8.active) {
         float var9 = computeAlignmentLimitDeg(var3, var4);
         float var10 = computeReticleTolerancePixels(var3, var4);
         boolean var11 = var8.screenErrorPixels <= var10 || var8.errorDegrees <= var9;
         if (!var11) {
            return false;
         } else {
            boolean var12 = var7 <= var9;
            if (!var12) {
               return false;
            } else {
               float var13 = var0.getAimingDelay();
               float var14 = aimDelayLimit(var3, var4);
               if (var2 instanceof IsoZombie) {
                  IsoZombie var15 = (IsoZombie)var2;
                  if (var15.isBecomeCrawler() || var15.isKnockedDown()) {
                     var14 -= 2.0F;
                  }
               }

               RangedWeaponProfile var16 = RangedWeaponProfile.of(var0, var1);
               return var13 <= Math.max(3.0F, var14) || var5 >= (var3 <= var16.near ? 250L : 350L) && var3 <= var16.far;
            }
         }
      } else {
         return false;
      }
   }

   public static float aimDelayLimit(float var0, float var1) {
      float var2 = Math.max(0.0F, 1.0F - Math.max(0.0F, var0 - 3.0F) / 9.0F);
      return 8.0F + var2 * (5.0F + Math.max(0.0F, Math.min(1.0F, var1)) * 18.0F);
   }

   private static boolean shouldContinueBurstFire(float var0, float var1, float var2, NPCVirtualAim.Snapshot var3) {
      if (var3 != null && var3.active) {
         float var4 = Math.min(24.0F, computeAlignmentLimitDeg(var0, var1) * 1.5F);
         float var5 = computeReticleTolerancePixels(var0, var1) * 1.75F;
         return var2 <= var4 && (var3.errorDegrees <= var4 || var3.screenErrorPixels <= var5);
      } else {
         return false;
      }
   }

   public static boolean nativeAimPermits(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      CombatTactics.Context var3 = CombatTactics.get(var1);
      if (var3.fire.mode == RangedFireControl.TargetMode.REMEMBERED_POSITION) {
         RangedFireControl.Area var7 = var3.area;
         return shouldContinueBurstFire(
            (float)Math.hypot(var7.point.x - var0.getX(), var7.point.y - var0.getY()),
            0.0F,
            pointAngle(var0, var7.point.x, var7.point.y),
            NPCVirtualAim.snapshot(var0)
         );
      } else {
         IsoMovingObject var4 = var1.getMovingObject("bestTarget");
         if (var4 == null) {
            return false;
         } else {
            float var5 = distanceBetween(var0, var4);
            float var6 = computeUrgency(var0, var1, var4, var5);
            return shouldContinueBurstFire(var5, var6, getMuzzleAngleDegrees(var0, var4), NPCVirtualAim.snapshot(var0));
         }
      }
   }

   private static long computeTriggerCooldownMs(IsoPlayer var0, HandWeapon var1) {
      return RangedWeaponProfile.of(var0, var1).triggerMs;
   }

   private static long computeBurstCadenceMs(IsoPlayer var0, HandWeapon var1) {
      return RangedWeaponProfile.of(var0, var1).burstMs;
   }

   private static float computeAlignmentLimitDeg(float var0, float var1) {
      float var2 = 6.0F + var1 * 10.0F;
      if (var0 <= 2.25F) {
         var2 += 6.0F;
      }

      if (var0 > 8.0F) {
         var2 -= 2.0F;
      }

      return Math.max(4.0F, Math.min(22.0F, var2));
   }

   private static float computeReticleTolerancePixels(float var0, float var1) {
      float var2 = 11.0F + var1 * 18.0F;
      if (var0 <= 2.25F) {
         var2 += 18.0F;
      }

      if (var0 > 8.0F) {
         var2 -= 3.0F;
      }

      return Math.max(8.0F, Math.min(52.0F, var2));
   }

   private static boolean isWeaponReadyToFire(IsoPlayer var0, HandWeapon var1) {
      return CombatTactics.weaponReady(var0, var1);
   }

   private static boolean shouldRack(HandWeapon var0) {
      try {
         if (var0.isJammed()) {
            return true;
         }

         if (var0.haveChamber() && var0.isSpentRoundChambered()) {
            return true;
         }

         if (var0.haveChamber() && !var0.isRoundChambered() && var0.getCurrentAmmoCount() >= Math.max(1, var0.getAmmoPerShoot())) {
            return true;
         }
      } catch (Exception var2) {
      }

      return false;
   }

   private static boolean isJammed(HandWeapon var0) {
      try {
         return var0 != null && var0.isJammed();
      } catch (Exception var2) {
         return false;
      }
   }

   private static boolean shouldReloadBeforeRacking(HandWeapon var0) {
      try {
         if (var0 != null && !var0.isJammed()) {
            int var1 = Math.max(1, var0.getAmmoPerShoot());
            if (!var0.haveChamber()) {
               return var0.getCurrentAmmoCount() < var1;
            } else {
               return var0.isRoundChambered() ? false : var0.getCurrentAmmoCount() < var1;
            }
         } else {
            return false;
         }
      } catch (Exception var2) {
         return false;
      }
   }

   private static boolean shouldRackToReady(HandWeapon var0) {
      try {
         if (var0 == null || var0.isJammed() || !var0.haveChamber()) {
            return false;
         } else {
            return var0.isRoundChambered() ? false : var0.getCurrentAmmoCount() >= Math.max(1, var0.getAmmoPerShoot());
         }
      } catch (Exception var2) {
         return false;
      }
   }

   private static boolean canRequestReload(HandWeapon var0) {
      try {
         if (var0.isJammed()) {
            return false;
         } else {
            String var1 = var0.getMagazineType();
            return var1 != null && !var1.isEmpty() ? true : var0.getAmmoType() != null;
         }
      } catch (Exception var2) {
         return false;
      }
   }

   private static boolean hasReloadSupply(IsoPlayer var0, HandWeapon var1) {
      return WeaponSelector.hasReloadSupply(var0, var1);
   }

   private static String requestRangedAction(Blackboard var0, String var1, String var2, IsoPlayer var3, HandWeapon var4) {
      return requestRangedAction(var0, var1, var2, var3, var4, 250L);
   }

   private static String requestRangedAction(Blackboard var0, String var1, String var2, IsoPlayer var3, HandWeapon var4, long var5) {
      long var7 = System.currentTimeMillis();
      String var9 = var0.getString("ranged.lastLuaAction", "");
      long var10 = var0.getLong("ranged.lastLuaActionAt", 0L);
      if (var1.equals(var9) && var7 - var10 < Math.max(0L, var5)) {
         return "busy";
      } else {
         try {
            if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
               Object var12 = LuaManager.env.rawget(var2);
               if (var12 == null) {
                  return "invalid";
               } else {
                  LuaReturn var13 = LuaManager.caller.protectedCall(LuaManager.thread, var12, var3, var4);
                  if (var13 != null && var13.isSuccess() && var13.size() > 0) {
                     Object var14 = var13.get(0);
                     String var15 = var14 instanceof String ? (String)var14 : "invalid";
                     if ("queued".equals(var15) || "fired".equals(var15)) {
                        var0.set("ranged.lastLuaAction", var1);
                        var0.set("ranged.lastLuaActionAt", var7);
                     }

                     return var15;
                  } else {
                     return "invalid";
                  }
               }
            } else {
               return "invalid";
            }
         } catch (Throwable var16) {
            CombatTracker.get(var3).logEvent("RANGED LUA " + var1 + " FAILED " + var16.getClass().getSimpleName());
            return "invalid";
         }
      }
   }

   private static void primeVanillaAttackAnimation(IsoPlayer var0) {
      try {
         var0.getActionContext().reportEvent("EventAttack");
      } catch (Throwable var2) {
      }
   }

   private static void logActionStatus(IsoPlayer var0, Blackboard var1, String var2, String var3) {
      long var4 = System.currentTimeMillis();
      String var6 = var2 + ":" + var3;
      setCrosshairState(var0, var1, var2.toLowerCase() + "_" + var3);
      String var7 = var1.getString("ranged.lastActionStatus", "");
      long var8 = var1.getLong("ranged.lastActionStatusAt", 0L);
      if (!var6.equals(var7) || var4 - var8 >= 1000L) {
         var1.set("ranged.lastActionStatus", var6);
         var1.set("ranged.lastActionStatusAt", var4);
         CombatTracker.get(var0).logEvent("RANGED " + var2 + " " + var3);
      }
   }

   private static HandWeapon getRangedWeapon(IsoPlayer var0) {
      InventoryItem var1 = var0.getPrimaryHandItem();
      return var1 instanceof HandWeapon && ((HandWeapon)var1).isRanged() ? (HandWeapon)var1 : null;
   }

   private static void holdStill(IsoPlayer var0) {
      try {
         var0.playerMoveDir.x = 0.0F;
         var0.playerMoveDir.y = 0.0F;
         var0.setJustMoved(false);
      } catch (Exception var2) {
      }
   }

   private static void clearLegacyReloadState(IsoPlayer var0, Blackboard var1) {
      if (var1.getBool("ranged.needsReload", false) || var1.has("ranged.reloadPhase") || var1.has("ranged.reloadStartTick")) {
         var1.set("ranged.needsReload", false);
         var1.remove("ranged.reloadStartTick");
         var1.remove("ranged.reloadDuration");
         var1.remove("ranged.reloadPhase");

         try {
            var0.clearVariable("isLoading");
            var0.clearVariable("isRacking");
            var0.clearVariable("WeaponReloadType");
            var0.clearVariable("PerformingAction");
            var0.setVariable("IsPerformingAnAction", false);
         } catch (Exception var3) {
         }
      }
   }

   public static float getMuzzleAngleDegrees(IsoPlayer var0, IsoMovingObject var1) {
      float var2 = getForwardAngleDegrees(var0, var1);

      try {
         BallisticsController var3 = var0.getBallisticsController();
         if (var3 == null) {
            return var2;
         } else {
            Vector3 var4 = var3.getMuzzleDirection();
            if (var4 == null) {
               return var2;
            } else {
               float var5 = var4.x;
               float var6 = var4.y;
               float var7 = (float)Math.sqrt(var5 * var5 + var6 * var6);
               if (var7 < 0.01F) {
                  return var2;
               } else {
                  var5 /= var7;
                  var6 /= var7;
                  float var8 = var1.getX() - var0.getX();
                  float var9 = var1.getY() - var0.getY();
                  float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
                  if (var10 < 0.01F) {
                     return 0.0F;
                  } else {
                     var8 /= var10;
                     var9 /= var10;
                     float var11 = var5 * var8 + var6 * var9;
                     var11 = Math.max(-1.0F, Math.min(1.0F, var11));
                     return (float)Math.toDegrees(Math.acos(var11));
                  }
               }
            }
         }
      } catch (Exception var13) {
         return var2;
      }
   }

   private static float getForwardAngleDegrees(IsoPlayer var0, IsoMovingObject var1) {
      try {
         Vector2 var2 = var0.getForwardDirection();
         if (var2 == null) {
            return 90.0F;
         } else {
            float var3 = var2.x;
            float var4 = var2.y;
            float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
            if (var5 < 0.01F) {
               return 90.0F;
            } else {
               var3 /= var5;
               var4 /= var5;
               float var6 = var1.getX() - var0.getX();
               float var7 = var1.getY() - var0.getY();
               float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
               if (var8 < 0.01F) {
                  return 0.0F;
               } else {
                  var6 /= var8;
                  var7 /= var8;
                  float var9 = var3 * var6 + var4 * var7;
                  var9 = Math.max(-1.0F, Math.min(1.0F, var9));
                  return (float)Math.toDegrees(Math.acos(var9));
               }
            }
         }
      } catch (Exception var10) {
         return 90.0F;
      }
   }

   private static long updateAimHold(Blackboard var0, IsoMovingObject var1) {
      long var2 = System.currentTimeMillis();
      Object var4 = var0.get("ranged.aimHoldTarget");
      if (var4 != var1) {
         var0.set("ranged.aimHoldTarget", var1);
         var0.set("ranged.aimHoldStartMs", var2);
         return 0L;
      } else {
         long var5 = var0.getLong("ranged.aimHoldStartMs", var2);
         if (var5 <= 0L) {
            var0.set("ranged.aimHoldStartMs", var2);
            return 0L;
         } else {
            return Math.max(0L, var2 - var5);
         }
      }
   }

   private static boolean isBurstContinuation(Blackboard var0, IsoMovingObject var1, HandWeapon var2) {
      if (var0.getInt("ranged.burstRemaining", 0) <= 0) {
         return false;
      } else {
         long var3 = System.currentTimeMillis();
         boolean var5 = var0.getMovingObject("ranged.burstTarget") == var1;
         boolean var6 = var0.get("ranged.burstWeapon") == var2;
         if (var5 && var6 && var3 <= var0.getLong("ranged.burstUntil", 0L)) {
            return true;
         } else {
            clearBurst(var0);
            return false;
         }
      }
   }

   private static boolean updateBurstAfterShot(Blackboard var0, IsoMovingObject var1, HandWeapon var2, boolean var3, int var4, long var5) {
      if (var3) {
         int var7 = var0.getInt("ranged.burstRemaining", 0) - 1;
         if (var7 > 0) {
            var0.set("ranged.burstRemaining", var7);
            var0.set("ranged.burstUntil", var5 + 2200L);
            return true;
         } else {
            clearBurst(var0);
            return false;
         }
      } else if (var4 <= 1) {
         return false;
      } else {
         var0.set("ranged.burstTarget", var1);
         var0.set("ranged.burstWeapon", var2);
         var0.set("ranged.burstRemaining", var4 - 1);
         var0.set("ranged.burstUntil", var5 + 2200L);
         return true;
      }
   }

   private static void clearBurst(Blackboard var0) {
      if (var0 != null) {
         var0.remove("ranged.burstTarget");
         var0.remove("ranged.burstWeapon");
         var0.remove("ranged.burstRemaining");
         var0.remove("ranged.burstUntil");
      }
   }

   public static void onNativeShot(IsoPlayer var0, Blackboard var1, RangedFireControl.State var2) {
      long var3 = var2.confirmedAt;
      var1.set("ranged.lastFireAt", var3);
      if (var2.mode == RangedFireControl.TargetMode.REMEMBERED_POSITION) {
         CombatTactics.get(var1).area.confirm(var3);
         recordFireHandoff(var0, var1, "fired", var3);
         setCrosshairState(var0, var1, "suppression");
         NPCVirtualAim.onShot(var0, var2.weapon);
      } else {
         boolean var5 = updateBurstAfterShot(var1, var2.target, var2.weapon, var2.continuation, var2.rounds, var3);
         RangedPositioning.onShot(var1);
         RangedFlanking.onShot(var0, var1, var3);
         if (var5) {
            TargetSelector.extendRangedTargetCommit(var1, var2.target, var3);
         }

         recordFireHandoff(var0, var1, "fired", var3);
         setCrosshairState(var0, var1, "firing");
         NPCVirtualAim.onShot(var0, var2.weapon);
         CQBMode.reportAssignmentShot(var0, var1, var2.target);
      }
   }

   private static void serviceFireHandoff(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      RangedFireControl.State var5 = CombatTactics.get(var1).fire;
      if (var5.pending) {
         if (var5.weapon == var2 && RangedFireControl.matches(var5, var1) && var3 - var5.requestedAt < 2000L) {
            if (!var5.claimed) {
               RangedShotSafety.Result var6 = RangedShotSafety.evaluate(var0, var1, var2);
               if (var6 == RangedShotSafety.Result.AIM || var6 == RangedShotSafety.Result.REACTION) {
                  return;
               }

               if (var6 != RangedShotSafety.Result.READY) {
                  cancelFire(var0, var1, "shot_window_closed");
                  return;
               }

               if (!nativeAimPermits(var0, var1, var2)) {
                  return;
               }
            }

            if (var5.fallbackDue(var3)) {
               String var7 = requestRangedAction(var1, "resolveFire", "NPCFW_RangedActions_resolveFire", var0, var2, 0L);
               logFireGate(var0, var1, "native_handoff_fallback_" + var7);
            }
         } else {
            cancelFire(var0, var1, "native_handoff_cancelled");
         }
      }
   }

   public static void cancelFire(IsoPlayer var0, Blackboard var1, String var2) {
      CombatTactics.get(var1).fire.cancel();
      recordFireHandoff(var0, var1, "cancelled", System.currentTimeMillis());
      clearBurst(var1);
      var0.setInitiateAttack(false);
      AIBrainPlayerControlVars var3 = NPCMovementUtil.getVars(var0);
      if (var3 != null) {
         var3.initiateAttack = false;
      }

      logFireGate(var0, var1, var2);
   }

   private static int readyRounds(HandWeapon var0) {
      int var1 = Math.max(0, safeAmmoCount(var0));
      return var1 + (isRoundChambered(var0) ? 1 : 0);
   }

   public static boolean shouldTacticalReload(int var0, int var1, boolean var2, float var3, boolean var4) {
      return !var4 && var2 && var0 > 0 && var1 >= 4 && Float.isFinite(var3) ? var0 <= Math.max(2, var1 / 4) && var3 > 5.5F : false;
   }

   private static int weaponCapacity(HandWeapon var0) {
      try {
         return Math.max(0, var0.getMaxAmmo());
      } catch (Throwable var4) {
         try {
            return Math.max(0, var0.getClipSize());
         } catch (Throwable var3) {
            return 0;
         }
      }
   }

   private static boolean hasBetterMagazine(IsoPlayer var0, HandWeapon var1) {
      try {
         String var2 = var1.getMagazineType();
         if (var2 != null && !var2.isEmpty()) {
            InventoryItem var3 = var1.getBestMagazine(var0);
            return var3 != null && var3.getCurrentAmmoCount() > readyRounds(var1);
         } else {
            return false;
         }
      } catch (Throwable var4) {
         return false;
      }
   }

   private static float distanceBetween(IsoMovingObject var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null) {
         float var2 = var0.getX() - var1.getX();
         float var3 = var0.getY() - var1.getY();
         return (float)Math.sqrt(var2 * var2 + var3 * var3);
      } else {
         return Float.MAX_VALUE;
      }
   }

   private static boolean recoverMarzSelfLoadingCycle(HandWeapon var0) {
      try {
         int var1 = Math.max(1, var0.getAmmoPerShoot());
         int var2 = var0.getCurrentAmmoCount();
         if (!shouldRecoverMarzSelfLoadingCycle(
            var0.getFullType(), weaponReloadType(var0), var0.isRackAfterShoot(), var0.haveChamber(), var0.isRoundChambered(), var0.isJammed(), var2, var1
         )) {
            return false;
         } else {
            var0.setSpentRoundChambered(false);
            var0.setRoundChambered(true);
            var0.setCurrentAmmoCount(var2 - var1);
            return true;
         }
      } catch (Throwable var3) {
         return false;
      }
   }

   public static boolean shouldRecoverMarzSelfLoadingCycle(String var0, String var1, boolean var2, boolean var3, boolean var4, boolean var5, int var6, int var7) {
      return var0 != null
         && var0.startsWith("MarzGuns.")
         && var1 != null
         && var1.regionMatches(true, 0, "BOLT", 0, 4)
         && !var2
         && var3
         && !var4
         && !var5
         && var6 >= Math.max(1, var7);
   }

   private static void logFireGate(IsoPlayer var0, Blackboard var1, String var2) {
      long var3 = System.currentTimeMillis();
      CombatTactics.get(var1).fireBlock = var2;
      setCrosshairState(var0, var1, var2);
      if (shouldLogRanged(var0)) {
         String var5 = var1.getString("ranged.lastFireGateReason", "");
         long var6 = var1.getLong("ranged.lastFireGateAt", 0L);
         if (!var2.equals(var5) || var3 - var6 >= 1000L) {
            var1.set("ranged.lastFireGateReason", var2);
            var1.set("ranged.lastFireGateAt", var3);
            CombatTracker.get(var0).logEvent("RANGED WAIT " + var2);
         }
      }
   }

   public static boolean isFirePending(Blackboard var0) {
      if (var0 == null) {
         return false;
      } else {
         long var1 = var0.getLong("ranged.firePendingUntil", 0L);
         CombatTactics.Context var3 = CombatTactics.peek(var0);
         if (var3 != null && var3.fire.pending) {
            if (System.currentTimeMillis() - var3.fire.requestedAt < 2000L) {
               return true;
            }

            var3.fire.cancel();
         }

         IsoPlayer var4 = var3 != null ? var3.pendingActor : null;
         if (var1 <= System.currentTimeMillis() || var4 != null && !var4.isAttackStarted() && !var4.isPerformingAttackAnimation()) {
            var0.remove("ranged.firePendingUntil");
            if (var3 != null) {
               var3.pendingActor = null;
            }

            return false;
         } else {
            return true;
         }
      }
   }

   public static void recordFireHandoff(IsoPlayer var0, Blackboard var1, String var2, long var3) {
      boolean var5 = "queued".equals(var2);
      if (!"cancelled".equals(var2)) {
         CombatTactics.get(var1).fireBlock = var5 ? "fire_pending" : var2;
      }

      CombatTactics.get(var1).pendingActor = var5 ? var0 : null;
      if (var5) {
         var1.set("ranged.firePendingUntil", var3 + 2000L);
      } else {
         var1.remove("ranged.firePendingUntil");
      }
   }

   private static boolean shouldLogRanged(IsoPlayer var0) {
      return NPCController.has(var0) || NPCPossession.isAIControlledOriginal(var0);
   }

   private static String describeFireBlock(IsoPlayer var0) {
      try {
         return String.format(
            "atkStarted=%s auth=%s weaponReady=%s handCombat=%s recoil=%.1f aimDelay=%.1f",
            var0.isAttackStarted(),
            var0.isAuthorizeMeleeAction(),
            var0.isWeaponReady(),
            var0.canPerformHandToHandCombat(),
            var0.getRecoilDelay(),
            var0.getAimingDelay()
         );
      } catch (Throwable var2) {
         return "diag=" + var2.getClass().getSimpleName();
      }
   }

   private static void setCrosshairState(IsoPlayer var0, Blackboard var1, String var2) {
      if (var1 != null) {
         var1.set("ranged.crosshairState", var2 != null ? var2 : "aiming");
         var1.set("ranged.crosshairUpdatedAt", System.currentTimeMillis());
         NPCVirtualAim.setDebugState(var0, var2);
      }
   }

   private static void clearCrosshair(IsoPlayer var0, Blackboard var1) {
      NPCVirtualAim.clear(var0, var1);
      NPCBootstrap.clearRangedReticleData(var0);
      if (var1 != null) {
         var1.set("ranged.crosshairActive", false);
         var1.remove("ranged.crosshairTarget");
         var1.remove("ranged.crosshairX");
         var1.remove("ranged.crosshairY");
         var1.remove("ranged.crosshairZ");
         var1.remove("ranged.crosshairState");
      }
   }

   private static float computeUrgency(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, float var3) {
      float var4 = 0.0F;
      CombatTactics.Context var5 = CombatTactics.peek(var1);
      if (var5 != null && var5.selected != null && var5.selected.visible && var5.selected.aimingAtObserver) {
         var4 = var3 <= 6.0F ? 0.8F : 0.55F;
      }

      int var6 = var1.getInt("enemyCount", 0);
      var4 += Math.min(var6 / 5.0F, 1.0F) * 0.4F;
      float var7 = findClosestThreatDist(var0, var1);
      if (var7 < 5.0F) {
         var4 += (5.0F - var7) / 5.0F * 0.3F;
      }

      if (var2 instanceof IsoZombie) {
         IsoZombie var8 = (IsoZombie)var2;
         if (var8.speedType >= 1) {
            var4 += 0.1F;
         }

         if (var8.getTarget() == var0 && var3 < 6.0F) {
            var4 += 0.1F;
         }
      }

      if (var3 < 2.25F) {
         var4 += 0.2F;
      }

      var4 += groupThreatUrgency(var0, var1, var2);
      return Math.min(var4, 1.0F);
   }

   private static float groupThreatUrgency(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      Object var3 = null;

      try {
         if (var2 instanceof IsoZombie) {
            var3 = ((IsoZombie)var2).getTarget();
         } else if (var2 instanceof IsoPlayer) {
            IsoPlayer var4 = (IsoPlayer)var2;
            if (!TargetSelector.canObserve(var0, var1, var4)) {
               return 0.0F;
            }

            if (var4.isAiming() || var4.isPerformingAttackAnimation()) {
               if (var4.getDotWithForwardDirection(var0.getX(), var0.getY()) >= 0.85F) {
                  var3 = var0;
               } else if (var1.getFollowTarget() instanceof IsoPlayer
                  && var4.getDotWithForwardDirection(var1.getFollowTarget().getX(), var1.getFollowTarget().getY()) >= 0.85F) {
                  var3 = var1.getFollowTarget();
               }
            }
         }
      } catch (Throwable var10) {
      }

      if (!(var3 instanceof IsoPlayer)) {
         return 0.0F;
      } else {
         IsoMovingObject var11 = var1.getFollowTarget();
         if (var3 == var0 || var3 == var11 || var11 != null && PartyLinkManager.isLinkedToLeader(var3, var11)) {
            IsoPlayer var5 = (IsoPlayer)var3;
            float var6 = distanceBetween(var2, var5);
            float var7 = var2 instanceof IsoZombie ? (((IsoZombie)var2).speedType == 1 ? 1.45F : 0.65F) : 1.0F;
            double var8 = TargetSelector.threatTimeToContactScore(var6, var7, CombatTargetState.isActivelyAttacking(var2, var5));
            return (float)Math.min(0.4, var8 / 100.0);
         } else {
            return 0.0F;
         }
      }
   }

   private static float findClosestThreatDist(IsoPlayer var0, Blackboard var1) {
      float var2 = distanceBetween(var0, closestNearbyThreat(var0, var1, var1.getMovingObject("bestTarget")));
      return Float.isFinite(var2) && var2 < Float.MAX_VALUE ? var2 : 100.0F;
   }

   public static int rangedMovementIntent(float var0, float var1, float var2, int var3, int var4) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2)) {
         float var5 = var3 >= 4 ? 2.75F : (var3 >= 2 ? 2.25F : 1.9F);
         float var6 = var5 + 0.9F;
         if (var2 < (var4 == -1 ? var6 : var5)) {
            return -1;
         } else {
            float var7 = Math.max(2.0F, var1 - 1.0F);
            return var0 > (var4 == 1 ? var7 : var1) ? 1 : 0;
         }
      } else {
         return 0;
      }
   }

   public static boolean shouldEvadeWhileReloading(float var0, int var1) {
      return Float.isFinite(var0) && var0 <= (var1 >= 4 ? 6.0F : 4.5F);
   }

   private static boolean moveWhileReloading(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      HandWeapon var3 = getRangedWeapon(var0);
      if (spaceFromMelee(var0, var1, System.currentTimeMillis(), true)) {
         return true;
      } else if (var3 != null && RangedPositioning.tick(var0, var1, var3, true)) {
         return true;
      } else if (CQBMode.appliesTo(var0, var1) && CQBMode.moveInFormationWhileReloading(var0, var1)) {
         return true;
      } else {
         IsoMovingObject var4 = closestNearbyThreat(var0, var1, var2);
         float var5 = distanceBetween(var0, var4);
         if (shouldEvadeWhileReloading(var5, var1.getInt("enemyCount", 0)) && !(var5 < 0.01F)) {
            float var6 = (var0.getX() - var4.getX()) / var5;
            float var7 = (var0.getY() - var4.getY()) / var5;
            CQBMode.Formation var8 = CQBMode.appliesTo(var0, var1) ? CQBMode.formationFor(var0, var1) : null;
            if (!moveAlongClearCombatLine(var0, var6, var7, true, var8, false)) {
               NPCMovementUtil.stopMovement(var0);
               holdStill(var0);
               return false;
            } else {
               NavSpeedPolicy.forceWalk(var0);
               return true;
            }
         } else {
            NPCMovementUtil.stopMovement(var0);
            holdStill(var0);
            return false;
         }
      }
   }

   private static boolean closeThreatLevel(IsoPlayer var0, IsoMovingObject var1) {
      return var1 != null && (NavGrid.levelOf(var0) == NavGrid.levelOf(var1) || NavGrid.sameStairFlight(var0.getCurrentSquare(), var1.getCurrentSquare()));
   }

   private static IsoMovingObject closestNearbyThreat(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      IsoMovingObject var3 = CombatTargetState.isCombatAttackable(var2) && closeThreatLevel(var0, var2) && TargetSelector.canObserve(var0, var1, var2)
         ? var2
         : null;
      var3 = closerReloadThreat(var0, var1, var1.get("dangerousTargets"), var3);
      return closerReloadThreat(var0, var1, var1.get("hostileSurvivors"), var3);
   }

   private static IsoMovingObject closerReloadThreat(IsoPlayer var0, Blackboard var1, Object var2, IsoMovingObject var3) {
      if (!(var2 instanceof Iterable)) {
         return var3;
      } else {
         float var4 = distanceBetween(var0, var3);
         int var5 = 0;

         for (Object var7 : (Iterable)var2) {
            if (var5++ >= 8) {
               break;
            }

            if (var7 instanceof IsoMovingObject) {
               IsoMovingObject var8 = (IsoMovingObject)var7;
               if (CombatTargetState.isCombatAttackable(var8) && closeThreatLevel(var0, var8) && TargetSelector.canObserve(var0, var1, var8)) {
                  float var9 = distanceBetween(var0, var8);
                  if (var9 < var4) {
                     var4 = var9;
                     var3 = var8;
                  }
               }
            }
         }

         return var3;
      }
   }

   private static void positionForRangedCombat(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, RangedWeaponProfile var3) {
      positionForRangedCombat(var0, var1, var2, var3, 0, var3.range);
   }

   public static boolean continueRetreat(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2, long var3, boolean var5) {
      if (!var5 && var2.withdrawalThreat != null && continueWithdrawal(var0, var1, var2, getRangedWeapon(var0), var3)) {
         return true;
      } else {
         CombatTactics.Contact var6 = var2.selected;
         if (CombatTactics.autonomous(var0) && var1.getInt("ranged.positionIntent", 0) < 0 && var6 != null && (var5 || !VehicleAccess.hasTimedActions(var0))) {
            HandWeapon var7 = getRangedWeapon(var0);
            if (var7 != null && (var5 || isWeaponReadyToFire(var0, var7))) {
               if (spaceFromMelee(var0, var1, var3, false)) {
                  return true;
               } else {
                  float var8 = var0.getX() - var6.x;
                  float var9 = var0.getY() - var6.y;
                  float var10 = (float)Math.hypot(var8, var9);
                  boolean var11 = "outmatched_retreat".equals(var2.actionReason);
                  float var12 = spacingDistance(RangedWeaponProfile.of(var0, var7));
                  if (var3 - var6.visualAt > 750L
                     || !(var10 > 0.01F)
                     || !var11
                        && rangedMovementIntent(var10, RangedWeaponProfile.effectiveRange(var0, var7), var10, var1.getInt("enemyCount", 0), -1) >= 0
                        && (!(var6.target instanceof IsoPlayer) || !var6.armed || !(var10 < var12))) {
                     holdPosition(var0, var1, "lost_sight", var3);
                     if (!var5) {
                        NPCMovementUtil.enterRangedCombatStance(var0, var7);
                     }

                     if (var10 > 0.01F) {
                        var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(-var9, -var8)));
                     }

                     return true;
                  } else {
                     return moveForSpacing(
                        var0, var1, var8 / var10, var9 / var10, var11 ? 4.0F : Math.max(0.0F, var12 - var10), -1, var11 ? "outmatched_retreat" : "close_threat"
                     );
                  }
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      }
   }

   private static void beginWithdrawal(IsoPlayer var0, CombatTactics.Context var1, CombatTactics.Contact var2, long var3) {
      var1.withdrawalThreat = var2;
      var1.withdrawalAt = var3;
      var1.withdrawalStopped = false;
      var1.withdrawalX = var0.getX();
      var1.withdrawalY = var0.getY();
      var1.withdrawalThreatX = var2.x;
      var1.withdrawalThreatY = var2.y;
   }

   private static boolean continueWithdrawal(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2, HandWeapon var3, long var4) {
      CombatTactics.Contact var6 = var2.withdrawalThreat;
      boolean var7 = var3 != null && isWeaponReadyToFire(var0, var3);
      if (var3 != null && var6 != null && var4 <= var6.expiresAt && !VehicleAccess.hasTimedActions(var0) && (var7 || WeaponRecovery.failed(var1, var3))) {
         float var8 = var0.getX() - var6.x;
         float var9 = var0.getY() - var6.y;
         float var10 = (float)Math.hypot(var8, var9);
         if (var2.withdrawalStopped
            && var6.visible
            && var10 < 5.0F
            && var4 - var2.withdrawalAt >= 1500L
            && CombatTactics.distanceSq(var6.x, var6.y, var2.withdrawalThreatX, var2.withdrawalThreatY) > 4.0F) {
            beginWithdrawal(var0, var2, var6, var4);
         }

         float var11 = RangedPositioning.protection(var0, var6, var0.getX(), var0.getY(), false);
         float var12 = RangedPositioning.protection(var0, var6, var0.getX(), var0.getY(), true);
         if (var12 >= 0.3F && var12 >= var11) {
            RangedPositioning.travelPosture(var0, var1, 0.0F, true);
         }

         boolean var13 = (var0.isSneaking() ? var12 : var11) >= 0.3F
            && CombatSurvival.protection(var0, var1, var0.getX(), var0.getY(), var0.isSneaking(), var4) >= 0.3F;
         if (var13) {
            boolean var14 = var0.isSneaking();
            RangedPositioning.clear(var0, var1, "withdrawal_sheltered");
            var0.setSneaking(var14);
            var2.withdrawalStopped = true;
            holdPosition(var0, var1, "withdrawal_hold", var4);
            if (var7) {
               NPCMovementUtil.enterRangedCombatStance(var0, var3);
            }

            if (var10 > 0.01F) {
               var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(-var9, -var8)));
            }

            return true;
         } else if (RangedPositioning.tick(var0, var1, var3, !var7, false)) {
            var2.withdrawalStopped = true;
            if (var2.position.stage == RangedPositioning.Stage.HOLDING) {
               if (var7) {
                  NPCMovementUtil.enterRangedCombatStance(var0, var3);
               }

               if (var10 > 0.01F) {
                  var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(-var9, -var8)));
               }
            }

            var2.choose(CombatTactics.Action.BACK_OFF, "outmatched_cover", var4);
            return true;
         } else if (!var13 && RangedPositioning.evadeWhilePlanning(var0, var1, var10 <= RangedWeaponProfile.effectiveRange(var0, var3))) {
            var2.choose(CombatTactics.Action.BACK_OFF, "withdrawal_relocate", var4);
            return true;
         } else {
            if (!var13
               && !var2.withdrawalStopped
               && var4 - var2.withdrawalAt < 1000L
               && CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.withdrawalX, var2.withdrawalY) < 9.0F
               && var10 > 0.01F) {
               var1.set("ranged.positionIntent", -1);
               if (moveForSpacing(var0, var1, var8 / var10, var9 / var10, 3.0F, -1, "outmatched_retreat")) {
                  return true;
               }
            }

            var2.withdrawalStopped = true;
            holdPosition(var0, var1, "withdrawal_hold", var4);
            if (var7) {
               NPCMovementUtil.enterRangedCombatStance(var0, var3);
            }

            if (var10 > 0.01F) {
               var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(-var9, -var8)));
            }

            return true;
         }
      } else {
         return false;
      }
   }

   private static void positionForRangedCombat(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, RangedWeaponProfile var3, int var4, float var5) {
      IsoMovingObject var6 = closestNearbyThreat(var0, var1, var2);
      float var7 = distanceBetween(var0, var2);
      float var8 = distanceBetween(var0, var6);
      int var9 = var4 != 0 ? var4 : rangedMovementIntent(var7, var5, var8, var1.getInt("enemyCount", 0), var1.getInt("ranged.positionIntent", 0));
      var1.set("ranged.positionIntent", var9);
      if (var9 == 0) {
         var1.remove("ranged.positionBlocked");
         NPCMovementUtil.stopMovement(var0);
         holdStill(var0);
      } else {
         IsoMovingObject var10 = var9 < 0 && var6 != null ? var6 : var2;
         float var11 = distanceBetween(var0, var10);
         if (var10 != null && !(var11 < 0.01F)) {
            float var12 = (var10.getX() - var0.getX()) / var11 * var9;
            float var13 = (var10.getY() - var0.getY()) / var11 * var9;
            float var14 = var9 < 0 ? Math.max(0.0F, 3.65F - var8) : Math.max(0.0F, var7 - var5);
            if (var9 < 0 && (var8 < 1.4F || var4 < 0)) {
               var14 = 4.0F;
            }

            boolean var15 = moveForSpacing(
               var0,
               var1,
               var12,
               var13,
               var14,
               var9,
               var4 < 0 ? "outmatched_retreat" : (var4 > 0 ? "visible_opening_advance" : (var9 < 0 ? "close_threat" : "outside_weapon_range"))
            );
            if (!var15 && var9 > 0) {
               tickPosition(var0, var1, getRangedWeapon(var0), true, System.currentTimeMillis());
            }
         } else {
            NPCMovementUtil.stopMovement(var0);
            holdStill(var0);
         }
      }
   }

   private static float spacingDistance(RangedWeaponProfile var0) {
      return Math.min(var0.range, Math.max(2.8F, Math.min(6.0F, var0.near)) + 0.9F);
   }

   private static boolean spaceFromMelee(IsoPlayer var0, Blackboard var1, long var2, boolean var4) {
      if (var1.getOrder() == Blackboard.OrderType.STAY) {
         return false;
      } else {
         CombatTactics.Context var5 = CombatTactics.get(var1);
         CombatTactics.Contact var6 = null;
         float var7 = Float.POSITIVE_INFINITY;
         float var8 = 0.0F;

         for (CombatTactics.Contact var10 : var5.contacts) {
            if (var10.target instanceof IsoPlayer
               && !var10.armed
               && var10.visible
               && var2 >= var10.visualAt
               && var2 - var10.visualAt <= 250L
               && var2 >= var10.reactAt
               && CombatTargetState.isStandingShoveTarget(var10.target)
               && closeThreatLevel(var0, var10.target)
               && CombatMath.canMeleeContact(var0, var10.target, CombatMath.distance(var0, var10.target) + 0.05F)) {
               float var11 = (float)Math.hypot(var0.getX() - var10.x, var0.getY() - var10.y);
               float var12 = CombatMath.observedMeleeRange(var10.target) + 2.0F;
               boolean var13 = "melee_spacing".equals(var5.actionReason);
               if (var11 < var12 - (var13 ? 0.0F : 0.6F) && var11 < var7) {
                  var6 = var10;
                  var7 = var11;
                  var8 = var12;
               }
            }
         }

         if (var6 != null && !(var7 < 0.01F)) {
            RangedFlanking.cancel(var0, var1, "flank_close_melee", var2);
            RangedPositioning.clear(var0, var1);
            var1.set("ranged.positionIntent", -1);
            boolean var14 = moveForSpacing(var0, var1, (var0.getX() - var6.x) / var7, (var0.getY() - var6.y) / var7, var8 - var7, -1, "melee_spacing");
            if (var4) {
               NavSpeedPolicy.forceWalk(var0);
            }

            if (!var14) {
               var5.choose(CombatTactics.Action.HOLD_FIRE, "melee_escape_blocked", var2);
            }

            return true;
         } else {
            return false;
         }
      }
   }

   private static boolean moveForSpacing(IsoPlayer var0, Blackboard var1, float var2, float var3, float var4, int var5, String var6) {
      CombatTactics.Context var7 = CombatTactics.get(var1);
      CombatTactics.Contact var8 = var7.selected;
      HandWeapon var9 = getRangedWeapon(var0);
      float var10 = var9 == null ? 0.0F : RangedWeaponProfile.effectiveRange(var0, var9);
      boolean var11 = var5 > 0
         && var8 != null
         && var8.visible
         && var8.hasOpening(System.currentTimeMillis(), true)
         && var7.opportunity.result == RangedShotSafety.Result.READY;
      boolean var12 = var8 != null
         && (var11 || var5 < 0 && (var8.target instanceof IsoPlayer || var8.target instanceof IsoZombie && findClosestThreatDist(var0, var1) >= 1.4F))
         && var9 != null
         && isWeaponReadyToFire(var0, var9)
         && System.currentTimeMillis() - var8.visualAt <= 750L
         && CombatTactics.distanceSq(var0.getX(), var0.getY(), var8.x, var8.y) <= var10 * var10;
      boolean var13 = RangedPositioning.travelPosture(var0, var1, var12 ? 0.0F : var4, false);
      if (var12) {
         NPCMovementUtil.enterRangedCombatStance(var0, var9);
      }

      boolean var14 = moveAlongClearCombatLine(var0, var2, var3, var5 < 0, null, var11 || "weapon_spacing".equals(var6));
      if (!var14) {
         if (var5 < 0) {
            var1.set("ranged.positionBlocked", true);
         }

         holdPosition(var0, var1, "movement_blocked", System.currentTimeMillis());
         return false;
      } else {
         var1.remove("ranged.positionBlocked");
         if (var13) {
            NavSpeedPolicy.combatDestination(var0, var0.getX() + var0.playerMoveDir.x * var4, var0.getY() + var0.playerMoveDir.y * var4);
         } else {
            NavSpeedPolicy.clearCombatTravel(var0);
         }

         var13 = CombatLocomotion.apply(
            var0,
            var1,
            var0.playerMoveDir,
            var13,
            var0.getX() + var0.playerMoveDir.x * Math.max(0.1F, var4),
            var0.getY() + var0.playerMoveDir.y * Math.max(0.1F, var4),
            null
         );
         var7.choose(
            var5 < 0 ? CombatTactics.Action.BACK_OFF : (var13 ? CombatTactics.Action.TRAVEL : CombatTactics.Action.AIM_MOVE), var6, System.currentTimeMillis()
         );
         var7.movementOwner = "ranged_spacing";
         return true;
      }
   }

   private static boolean moveAlongClearCombatLine(IsoPlayer var0, float var1, float var2, boolean var3, CQBMode.Formation var4, boolean var5) {
      float[] var6 = var3 ? new float[]{0.0F, 32.0F, -32.0F, 64.0F, -64.0F, 90.0F, -90.0F} : new float[]{0.0F, 32.0F, -32.0F, 64.0F, -64.0F};
      float var7 = var3 ? 1.1F : 0.9F;
      int var8 = NavGrid.levelOf(var0);
      IsoGridSquare var9 = var0.getCurrentSquare();
      IsoGridSquare var10 = NavGrid.stairUp(var9);
      IsoGridSquare var11 = NavGrid.stairDown(var9);
      if (NavGrid.isStair(var9) || var11 != null) {
         var7 = 0.65F;
      }

      for (float var15 : var6) {
         double var16 = Math.toRadians(var15);
         float var18 = (float)Math.cos(var16);
         float var19 = (float)Math.sin(var16);
         Vector2 var20 = new Vector2(var1 * var18 - var2 * var19, var1 * var19 + var2 * var18);
         var20 = NavPath.alignForStair(var0.getX(), var0.getY(), var8, var20);
         if (var4 == null || reloadStepStaysInFormation(var0, var20, var4)) {
            float var21 = var0.getX() + var20.x * var7;
            float var22 = var0.getY() + var20.y * var7;
            IsoGridSquare var23 = var10 != null && var10.getX() == (int)Math.floor(var21) && var10.getY() == (int)Math.floor(var22)
               ? var10
               : (var11 != null && var11.getX() == (int)Math.floor(var21) && var11.getY() == (int)Math.floor(var22) ? var11 : null);
            if ((var23 == null || NavGrid.isWalkable(var23)) && (var23 != null || NavPath.corridorWalkable(var0.getX(), var0.getY(), var21, var22, var8))) {
               Blackboard var24 = CombatTactics.blackboard(var0);
               if ((var24 == null || CombatTactics.permitsPosition(var0, var24, var21, var22, var23 != null ? var23.getZ() : var8))
                  && (var24 == null || CombatSurvival.safeSegment(var0, var24, var0.getX(), var0.getY(), var21, var22, System.currentTimeMillis()))) {
                  if (var5 && var24 != null) {
                     CombatTactics.Contact var25 = CombatTactics.get(var24).selected;
                     Vector3 var26 = RangedCoverGeometry.muzzle(var0);
                     if (var25 == null
                        || !RangedCoverGeometry.clear(
                           var0.getCell(),
                           var26.x + var21 - var0.getX(),
                           var26.y + var22 - var0.getY(),
                           var26.z,
                           var25.x,
                           var25.y,
                           var25.z + var25.height,
                           false,
                           null
                        )) {
                        continue;
                     }
                  }

                  if (NPCMovementUtil.manualMovement(var0, var20)) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private static boolean reloadStepStaysInFormation(IsoPlayer var0, Vector2 var1, CQBMode.Formation var2) {
      float var3 = var0.getX() - var2.x;
      float var4 = var0.getY() - var2.y;
      float var5 = var3 * var3 + var4 * var4;
      float var6 = var0.getX() + var1.x * 0.35F - var2.x;
      float var7 = var0.getY() + var1.y * 0.35F - var2.y;
      float var8 = var6 * var6 + var7 * var7;
      float var9 = 1.3225F;
      return var5 <= var9 ? var8 <= var9 : var8 < var5;
   }

   public static boolean defendPassive(IsoPlayer var0, Blackboard var1) {
      if (!"passive".equals(CombatStance.effective(var0, var1))) {
         return false;
      } else {
         Object var2 = var1.get("dangerousTargets");
         if (var2 instanceof ArrayList && !((ArrayList)var2).isEmpty()) {
            ArrayList<IsoZombie> var3 = (ArrayList)var2;
            IsoZombie var4 = null;
            float var5 = Float.MAX_VALUE;

            for (IsoZombie var7 : var3) {
               float var8 = distanceBetween(var0, var7);
               if (CombatTargetState.isCombatAttackable(var7) && var8 < var5) {
                  var4 = var7;
                  var5 = var8;
               }
            }

            if (var4 == null || var5 > 2.8F) {
               return false;
            } else if (CombatTactics.incapacitated(var0)
               || var0.isPerformingShoveAnimation()
               || MeleeCombatNode.isAttackPending(var1, System.currentTimeMillis())) {
               return true;
            } else if (tryEmergencyShove(var0, var1, var4, var5)) {
               return true;
            } else {
               Vector2 var9 = CombatMath.getEscapeVector(var0, var3);
               if (!moveForSpacing(var0, var1, var9.x, var9.y, Math.max(0.1F, 3.0F - var5), -1, "passive_escape")) {
                  CombatLocomotion.watch(var0, var4.getX(), var4.getY());
               }

               return true;
            }
         } else {
            return false;
         }
      }
   }

   private static boolean tryEmergencyShove(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, float var3) {
      if (CombatTargetState.isStandingShoveTarget(var2)
         && NavGrid.levelOf(var0) == NavGrid.levelOf(var2)
         && !var0.isPerformingAttackAnimation()
         && !var0.isPerformingShoveAnimation()
         && !(var0.getMeleeDelay() > 0.0F)
         && !isFirePending(var1)
         && !MeleeCombatNode.isAttackPending(var1, System.currentTimeMillis())
         && !VehicleAccess.hasTimedActions(var0)) {
         float var4 = var1.getBool("ranged.positionBlocked", false) ? 1.5F : 1.25F;
         if (!(var3 > var4) && CombatMath.canMeleeContact(var0, var2, var4)) {
            int var5 = 0;
            Object var6 = var1.get("dangerousTargets");
            if (var6 instanceof ArrayList) {
               for (Object var8 : (ArrayList)var6) {
                  if (var8 instanceof IsoZombie && CombatTargetState.isStandingShoveTarget((IsoMovingObject)var8)) {
                     float var9 = ((IsoZombie)var8).getX() - var0.getX();
                     float var10 = ((IsoZombie)var8).getY() - var0.getY();
                     if (var9 * var9 + var10 * var10 <= 1.6899998F) {
                        var5++;
                     }
                  }
               }
            }

            boolean var13 = CombatTargetState.isActivelyAttacking(var2, var0);
            if (!var13 && var3 > 0.85F && var5 < 2 && !var1.getBool("ranged.positionBlocked", false)) {
               return false;
            } else {
               long var14 = System.currentTimeMillis();
               if (var14 - var1.getLong("melee.lastShoveMs", 0L) < 650L) {
                  return false;
               } else {
                  NPCMovementUtil.stopMovement(var0);
                  NPCMovementUtil.clearGroundAttackState(var0);
                  IsoGridSquare var15 = var2.getCurrentSquare();
                  if (var15 != null) {
                     var0.setAttackTargetSquare(var15);
                  }

                  CombatLocomotion.watch(var0, var2.getX(), var2.getY());
                  if (var0.getDotWithForwardDirection(var2.getX(), var2.getY()) < 0.8F) {
                     return false;
                  } else {
                     try {
                        if (var0 instanceof IsoNPC) {
                           ((IsoNPC)var0).beginAutonomousCombatAttack();
                        }

                        var0.setAttackStarted(false);
                        var0.setInitiateAttack(false);
                        var0.setDoShove(true);
                        var0.setVariable("NPCFWShoveSound", true);
                        var0.clearVariable("PlayedSwingSound");
                        var0.clearVariable("PlayerVoiceSound");
                        var0.getActionContext().reportEvent("EventAttack");
                        var0.pressedAttack();
                        var0.setAttackStarted(true);
                        var0.setInitiateAttack(true);
                        var1.set("melee.attackPendingUntil", var14 + 350L);
                     } catch (Throwable var12) {
                        CombatTracker.get(var0).logEvent("RANGED EMERGENCY SHOVE FAILED " + var12.getClass().getSimpleName());
                     }

                     var1.set("melee.lastShoveMs", var14);
                     var1.remove("ranged.positionBlocked");
                     CombatTracker.get(var0).logEvent(String.format("RANGED EMERGENCY SHOVE close=%d dist=%.2f", var5, var3));
                     return true;
                  }
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static float getAimingSkill(IsoPlayer var0) {
      try {
         return var0.getPerkLevel(Perks.Aiming);
      } catch (Exception var2) {
         return 0.0F;
      }
   }

   private static String weaponReloadType(HandWeapon var0) {
      try {
         WeaponReloadType var1 = var0.getWeaponReloadType();
         return var1 != null ? var1.toString().toUpperCase() : "";
      } catch (Exception var2) {
         return "";
      }
   }

   private static boolean isFireModeSafe(HandWeapon var0) {
      try {
         return var0.isSelectFire() && "Safe".equals(var0.getFireMode());
      } catch (Exception var2) {
         return false;
      }
   }

   private static String getFireMode(HandWeapon var0) {
      try {
         String var1 = var0.getFireMode();
         return var1 != null ? var1 : "";
      } catch (Exception var2) {
         return "";
      }
   }

   private static int safeAmmoCount(HandWeapon var0) {
      try {
         return var0.getCurrentAmmoCount();
      } catch (Exception var2) {
         return -1;
      }
   }

   private static boolean isRoundChambered(HandWeapon var0) {
      try {
         return var0.haveChamber() && var0.isRoundChambered();
      } catch (Exception var2) {
         return false;
      }
   }

   private static String getWeaponName(HandWeapon var0) {
      try {
         return var0.getFullType();
      } catch (Exception var2) {
         return String.valueOf(var0);
      }
   }

   private static long clampLong(long var0, long var2, long var4) {
      return Math.max(var2, Math.min(var4, var0));
   }

   private static void logRangedDebug(String var0) {
      try {
         if (debugWriter == null) {
            debugWriter = new PrintWriter(new FileWriter("NPCFW_ranged_debug.log", true), true);
         }

         debugWriter.println(System.currentTimeMillis() + " " + var0);
      } catch (Exception var2) {
      }
   }
}
