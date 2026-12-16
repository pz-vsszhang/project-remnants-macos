package npcfw.ai.combat;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.debug.CombatReplayRecorder;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.Vector3;
import zombie.vehicles.BaseVehicle;

public final class RangedPositioning {
   public static final String NAV = "rangedPosition";
   public static final int MAX_CANDIDATES = 32;
   private static final ArrayDeque<WeakReference<RangedPositioning.State>> WAITERS = new ArrayDeque<>();
   private static final WeakHashMap<RangedPositioning.State, Boolean> QUEUED = new WeakHashMap<>();
   private static long frame;
   private static long planningSpent;
   private static int used;

   private RangedPositioning() {
   }

   public static void beginFrame() {
      frame++;
      used = 0;
      planningSpent = 0L;
   }

   public static boolean hasAction(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      return var1 != null && var1.position.chosen != null && var1.position.contact != null;
   }

   public static boolean isFastTransit(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      return var1 != null && var1.position.fastTransit;
   }

   public static boolean evading(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      return var1 != null && var1.position.evadeUntil > System.currentTimeMillis();
   }

   public static void holdFiringAngle(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      CombatTactics.Context var5 = CombatTactics.get(var1);
      CombatTactics.Contact var6 = var5.selected;
      if (var6 != null && var6.visible && var2 != null) {
         RangedPositioning.State var7 = var5.position;
         var7.contact = var6;
         var7.weapon = var2;
         var7.allowAngles = true;
         var7.originX = var0.getX();
         var7.originY = var0.getY();
         RangedPositioning.Candidate var8 = new RangedPositioning.Candidate(var0.getX(), var0.getY());
         var8.crouch = var8.fireCrouch = var0.isSneaking();
         if (firingPoint(var0, var1, var7, var8, var8.x, var8.y, var8.crouch ? 0.34F : 0.55F, RangedWeaponProfile.of(var0, var2), var3)) {
            var8.protection = protection(var0, var6, var8.x, var8.y, var8.crouch);
            var8.angleOnly = var8.protection < 0.3F;
            var7.chosen = var8;
            var7.planX = var6.x;
            var7.planY = var6.y;
            var7.planZ = var6.z;
            CombatTeamwork.reserve(var0, var1, var8, var3);
            var7.commitUntil = var3 + CombatProfile.discipline(var0).commitmentMs;
            var7.nextPlanAt = var7.validationAt = var3 + 500L;
            var7.reason = "flank_firing_position";
            enter(var7, RangedPositioning.Stage.HOLDING, var0, var3);
            stop(var0, var1);
         }
      }
   }

   public static boolean evadeWhilePlanning(IsoPlayer var0, Blackboard var1) {
      return evadeWhilePlanning(var0, var1, false);
   }

   public static boolean reconsiderFiringAngle(IsoPlayer var0, Blackboard var1, long var2) {
      RangedPositioning.State var4 = CombatTactics.get(var1).position;
      if (var4.chosen != null
         && var4.chosen.angleOnly
         && var4.stage == RangedPositioning.Stage.HOLDING
         && !var4.planning
         && var2 >= var4.commitUntil
         && var1.getOrder() != Blackboard.OrderType.STAY) {
         var4.allowAngles = true;
         score(var0, var1, var4, var4.chosen, RangedWeaponProfile.of(var0, var4.weapon), var2);
         var4.allowAngles = false;
         var4.forceReplan = false;
         startPlan(var0, var1, var4, var4.contact, var2);
         var4.reason = "flank_exposed_reassessment";
         return true;
      } else {
         return false;
      }
   }

   public static boolean evadeWhilePlanning(IsoPlayer var0, Blackboard var1, boolean var2) {
      CombatTactics.Context var3 = CombatTactics.get(var1);
      RangedPositioning.State var4 = var3.position;
      long var5 = System.currentTimeMillis();
      if (var4.chosen == null
         && var4.planning
         && var4.contact != null
         && !VehicleAccess.hasTimedActions(var0)
         && !CombatTactics.incapacitated(var0)
         && !var0.isPerformingShoveAnimation()) {
         float var7 = protection(var0, var4.contact, var0.getX(), var0.getY(), false);
         boolean var8 = var2 && var4.evadeUntil > var5 && protection(var0, var4.contact, var4.evadeX, var4.evadeY, false) + 0.01F < var7;
         if (var8) {
            var4.evadeUntil = 0L;
         }

         if (var4.evadeUntil <= var5) {
            if (var5 < var4.nextEvadeAt && !var8 || var5 > var4.contact.expiresAt) {
               return false;
            }

            var4.nextEvadeAt = var5 + 750L;
            double var9 = Math.atan2(var0.getY() - var4.contact.y, var0.getX() - var4.contact.x);
            float var11 = -Float.MAX_VALUE;
            float[] var12 = var2 ? new float[]{1.1F, 2.25F} : new float[]{2.25F};
            double[] var13 = var2 ? new double[]{Math.PI / 2, -Math.PI / 2, Math.PI / 4, -Math.PI / 4, 0.0} : new double[]{0.0, 0.785, -0.785, 1.57, -1.57};

            for (float var17 : var12) {
               for (double var21 : var13) {
                  float var23 = var0.getX() + (float)Math.cos(var9 + var21) * var17;
                  float var24 = var0.getY() + (float)Math.sin(var9 + var21) * var17;
                  if (standable(var0, var1, var23, var24)
                     && segmentPermitted(var0, var1, var0.getX(), var0.getY(), var23, var24)
                     && safeApproach(var4, var0.getX(), var0.getY(), var23, var24)
                     && NavPath.corridorWalkable(var0.getX(), var0.getY(), var23, var24, NavGrid.levelOf(var0))) {
                     float var25 = protection(var0, var4.contact, var23, var24, false);
                     if (!var2
                        || !(var25 < 0.3F)
                        || !(var25 + 0.01F < var7)
                           && !(
                              CombatTactics.distanceSq(var23, var24, var4.contact.x, var4.contact.y)
                                 < CombatTactics.distanceSq(var0.getX(), var0.getY(), var4.contact.x, var4.contact.y)
                           )
                           && !(routeExposure(var0, var4.contact, var0.getX(), var0.getY(), var23, var24) > 1.0F - var7 + 0.01F)) {
                        float var26 = var2
                           ? var25 * 20.0F - var17 - routeExposure(var0, var4.contact, var0.getX(), var0.getY(), var23, var24) * var17 * 4.0F
                           : var25 * 20.0F + (float)Math.hypot(var23 - var4.contact.x, var24 - var4.contact.y) * 0.1F;
                        if (var26 > var11) {
                           var11 = var26;
                           var4.evadeX = var23;
                           var4.evadeY = var24;
                        }
                     }
                  }
               }
            }

            if (var11 == -Float.MAX_VALUE) {
               return false;
            }

            var4.evadeUntil = var5 + 2500L;
         }

         float var27 = (float)Math.hypot(var0.getX() - var4.evadeX, var0.getY() - var4.evadeY);
         if (!(var27 <= 0.2F) && permits(var0, var1, var4.evadeX, var4.evadeY)) {
            boolean var10 = protection(var0, var4.contact, var4.evadeX, var4.evadeY, false) >= 0.3F;
            boolean var28 = !var10
               && var3.withdrawalThreat == null
               && CombatTactics.weaponReady(var0)
               && var3.opportunity.result != RangedShotSafety.Result.RANGE;
            boolean var29 = travelPosture(var0, var1, var28 ? 0.0F : var27, false);
            NavSpeedPolicy.combatDestination(var0, var4.evadeX, var4.evadeY);
            NavMover.moveToward(var0, var1, "rangedPosition", var4.evadeX, var4.evadeY, NavGrid.levelOf(var0), var29);
            var3.choose(var29 ? CombatTactics.Action.TRAVEL : CombatTactics.Action.AIM_MOVE, var10 ? "seeking_protection" : "evasive_fire_step", var5);
            var3.movementOwner = "cover_planning";
            return true;
         } else {
            var4.evadeUntil = 0L;
            stop(var0, var1);
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean retain(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2, long var3) {
      RangedPositioning.State var5 = var2.position;
      if ((var5.chosen != null || var5.planning) && var5.contact != null) {
         boolean var6 = !CombatTactics.weaponReady(var0) || var1.getBool("ranged.needsReload", false);
         if (CombatTactics.autonomous(var0)
            && var5.weapon == var0.getPrimaryHandItem()
            && (var5.contact.target == null || CombatTargetState.isCombatAttackable(var5.contact.target))
            && (var5.chosen == null || permits(var0, var1, var5.chosen.x, var5.chosen.y))) {
            if (var6) {
               if (var5.recoveryAt == 0L) {
                  var5.recoveryAt = var3;
               }

               if (var3 - var5.recoveryAt <= 12000L) {
                  var2.phase = CombatTactics.Phase.WEAPON_RECOVERY;
                  var2.movementOwner = "cover_recovery";
                  return true;
               }
            }

            if (var3 <= positioningUntil(var5.contact) && var5.contact.observedAt > var5.contact.consumedAt) {
               var2.phase = CombatTactics.Phase.SEARCHING;
               var2.movementOwner = "cover_" + var5.stage.name().toLowerCase(Locale.ROOT);
               return true;
            } else {
               clear(var0, var1);
               return false;
            }
         } else {
            clear(var0, var1);
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean tick(IsoPlayer var0, Blackboard var1, HandWeapon var2, boolean var3) {
      return tick(var0, var1, var2, var3, false);
   }

   private static long positioningUntil(CombatTactics.Contact var0) {
      return var0.confirmed && var0.target instanceof IsoPlayer
         ? Math.max(var0.expiresAt, Math.min(var0.alertUntil, var0.observedAt + CombatTactics.searchDuration(CombatTactics.SearchMode.LOCAL)))
         : var0.expiresAt;
   }

   public static boolean tick(IsoPlayer var0, Blackboard var1, HandWeapon var2, boolean var3, boolean var4) {
      CombatTactics.Context var5 = CombatTactics.get(var1);
      RangedPositioning.State var6 = var5.position;
      long var7 = System.currentTimeMillis();
      CombatTactics.Contact var9 = var5.selected;
      boolean var10 = var5.pressure.hold(var7);
      boolean var11 = var5.pressure.blocksExposure(var0, var7);
      if (var9 == null || !var9.confirmed || var7 > positioningUntil(var9)) {
         var9 = var6.contact;
      }

      var9 = currentThreat(var0, var1, var9, var7);
      if (var9 == var5.pressure.direction && !var5.pressure.active(var7)) {
         clear(var0, var1, "pressure_expired");
         return false;
      } else if (var9 != null && (var9.confirmed || var9 == var5.pressure.direction) && (var3 || var7 <= positioningUntil(var9))) {
         if (var6.contact != var9 || var6.weapon != var2) {
            clear(var0, var1, "threat_or_weapon_changed");
            var6.contact = var9;
            var6.weapon = var2;
         }

         boolean var12 = var3
            || var5.withdrawalThreat != null
            || CombatSurvival.assess(var0, var1, var7).seekSafety
            || var11
               && (
                  var9.target == null
                     || var5.opportunity.result != RangedShotSafety.Result.READY
                     || protection(var0, var9, var0.getX(), var0.getY(), var0.isSneaking()) < 0.3F
               );
         if (var6.shelter != var12) {
            var6.shelter = var12;
            var6.planning = false;
            var6.nextPlanAt = 0L;
            var6.forceReplan = true;
         }

         if (var6.allowAngles != (var4 && !var3)) {
            var6.allowAngles = var4 && !var3;
            var6.planning = false;
            var6.nextPlanAt = 0L;
            if (var3 && var6.chosen != null && var6.chosen.angleOnly) {
               invalidate(var0, var1, var6, "recovery_needs_protection", var7);
            }
         }

         RangedWeaponProfile var13 = RangedWeaponProfile.of(var0, var2);
         if (var6.chosen != null && (var7 >= var6.validationAt || !permits(var0, var1, var6.chosen.x, var6.chosen.y))) {
            var6.validationAt = var7 + 500L;
            if (!validCover(var0, var1, var6, var13)) {
               invalidate(var0, var1, var6, "cover_changed", var7);
            }
         }

         boolean var14 = CombatTactics.distanceSq(var6.planX, var6.planY, var9.x, var9.y) > 2.25F || var6.planZ != var9.z;
         if (!var6.planning
            && var7 >= var6.nextPlanAt
            && (var9.visible || var6.chosen != null || var10)
            && var6.stage != RangedPositioning.Stage.RETURNING
            && var6.stage != RangedPositioning.Stage.PEEKING
            && (var6.chosen == null || var14 || var6.forceReplan)) {
            startPlan(var0, var1, var6, var9, var7);
         }

         if (var6.planning && var6.stage != RangedPositioning.Stage.PEEKING && var6.stage != RangedPositioning.Stage.RETURNING) {
            plan(var0, var1, var6, var13, var7);
         }

         if (var6.chosen == null) {
            var5.movementOwner = "ranged";
            return false;
         } else {
            RangedPositioning.Candidate var15 = var6.chosen;
            var6.evadeUntil = 0L;
            if (var3) {
               if (var6.recoveryAt == 0L) {
                  var6.recoveryAt = var7;
               }

               if (var6.stage != RangedPositioning.Stage.RECOVERING) {
                  enter(var6, RangedPositioning.Stage.RECOVERING, var0, var7);
               }

               boolean var16 = VehicleAccess.hasTimedActions(var0);
               if (var16) {
                  var6.fastTransit = false;
                  posture(var0, var6, var15.crouch);
               } else {
                  travelPosture(var0, var1, var6);
               }

               move(var0, var1, var6, var15.x, var15.y, var7);
               if (var16) {
                  NavSpeedPolicy.forceWalk(var0);
               }
            } else {
               var6.recoveryAt = 0L;
               switch (var6.stage) {
                  case MOVING:
                  case RETURNING:
                  case RECOVERING:
                     travelPosture(var0, var1, var6);
                     if (move(var0, var1, var6, var15.x, var15.y, var7)) {
                        posture(var0, var6, var15.crouch);
                        enter(var6, RangedPositioning.Stage.HOLDING, var0, var7);
                     }
                     break;
                  case HOLDING:
                     posture(var0, var6, var15.crouch);
                     if (near(var0, var15.x, var15.y) && (var15.angleOnly || !(protection(var0, var9, var0.getX(), var0.getY(), var15.crouch) < 0.3F))) {
                        stop(var0, var1);
                        if (!var12 && !var15.shelterOnly && !var11 && !failed(var6, var15.fireX, var15.fireY, var7)) {
                           if (var15.samePoint() && var15.crouch == var15.fireCrouch) {
                              posture(var0, var6, var15.fireCrouch);
                           } else if (var9.visible || var7 - var6.stageAt >= 150L) {
                              enter(var6, RangedPositioning.Stage.PEEKING, var0, var7);
                              var6.fireFinished = false;
                              var1.remove("ranged.aimHoldStartMs");
                              var1.remove("ranged.aimHoldTarget");
                           }
                        }
                     } else {
                        if (!validCover(var0, var1, var6, var13)) {
                           invalidate(var0, var1, var6, "cover_exposed", var7);
                           stop(var0, var1);
                           return false;
                        }

                        enter(var6, RangedPositioning.Stage.RETURNING, var0, var7);
                        travelPosture(var0, var1, var6);
                        move(var0, var1, var6, var15.x, var15.y, var7);
                     }
                     break;
                  case PEEKING:
                     if (var6.fireFinished) {
                        enter(var6, RangedPositioning.Stage.RETURNING, var0, var7);
                        travelPosture(var0, var1, var6);
                        move(var0, var1, var6, var15.x, var15.y, var7);
                     } else if (var11 && !var5.fire.pending && !var0.isPerformingAttackAnimation()) {
                        var6.reason = "incoming_fire_return";
                        enter(var6, RangedPositioning.Stage.RETURNING, var0, var7);
                     } else {
                        posture(var0, var6, var15.fireCrouch);
                        boolean var21 = move(var0, var1, var6, var15.fireX, var15.fireY, var7);
                        boolean var17 = RangedCombatNode.isFirePending(var1) || var0.isPerformingAttackAnimation();
                        if (var21 && var6.contact.visible) {
                           var6.peekObserved = true;
                        }

                        updatePeekProgress(var0, var6, var7);
                        boolean var18 = var6.peekObserved && !var6.contact.visible;
                        boolean var19 = var7 - var6.peekProgressAt >= 2500L;
                        if (!var17 && (var18 || var19)) {
                           failAngle(var6, var15.fireX, var15.fireY, var7);
                           var6.nextPlanAt = var7;
                           var6.commitUntil = var7;
                           var6.forceReplan = true;
                           var6.reason = var18 ? "peek_lost_sight" : (var21 ? "peek_no_progress" : "peek_blocked");
                           enter(var6, RangedPositioning.Stage.RETURNING, var0, var7);
                        }
                     }
                     break;
                  default:
                     enter(var6, RangedPositioning.Stage.MOVING, var0, var7);
               }
            }

            var5.movementOwner = "cover_" + var6.stage.name().toLowerCase(Locale.ROOT);
            return var6.chosen != null;
         }
      } else {
         clear(var0, var1, "contact_or_order_invalid");
         return false;
      }
   }

   public static boolean permitsFire(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      if (var2 == null) {
         return true;
      } else if (var2.position.fastTransit) {
         return false;
      } else if (CombatTactics.incapacitated(var0)) {
         return false;
      } else if (var2.position.chosen == null) {
         return true;
      } else {
         RangedPositioning.State var3 = var2.position;
         if (returningPeek(var3) && !var2.fire.pending && var1.getInt("ranged.burstRemaining", 0) <= 0) {
            return false;
         } else if ((
               var3.stage == RangedPositioning.Stage.MOVING
                  || var3.stage == RangedPositioning.Stage.RETURNING
                  || var3.stage == RangedPositioning.Stage.RECOVERING
            )
            && var0.isAiming()
            && var0.playerMoveDir != null
            && var0.playerMoveDir.getLengthSquared() > 1.0E-5F) {
            return true;
         } else {
            boolean var4 = var2.fire.pending && var0.isPerformingAttackAnimation() && var2.fire.requestedAt <= var2.pressure.lastAt;
            if (!var4
               && !var2.pressure.pinned
               && var2.pressure.blocksExposure(var0, System.currentTimeMillis())
               && protection(var0, var2.pressure.direction, var0.getX(), var0.getY(), var0.isSneaking()) < 0.3F) {
               return false;
            } else {
               RangedPositioning.Candidate var5 = var3.chosen;
               if (var5.shelterOnly) {
                  return var3.stage == RangedPositioning.Stage.HOLDING
                     && near(var0, var5.x, var5.y)
                     && protection(var0, var3.contact, var0.getX(), var0.getY(), var0.isSneaking()) >= 0.3F;
               } else {
                  return var3.stage == RangedPositioning.Stage.HOLDING && var5.samePoint() && var5.crouch == var5.fireCrouch
                     ? near(var0, var5.x, var5.y)
                     : var3.stage == RangedPositioning.Stage.PEEKING
                        && (
                           near(var0, var5.fireX, var5.fireY)
                              || var0.isAiming() && var0.playerMoveDir != null && var0.playerMoveDir.getLengthSquared() > 1.0E-5F
                        )
                        && var0.isSneaking() == var5.fireCrouch
                        && (!var3.fireFinished || var0.isPerformingAttackAnimation() && RangedCombatNode.isFirePending(var1));
               }
            }
         }
      }
   }

   public static void onShot(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      if (var1 != null && var1.position.stage == RangedPositioning.Stage.PEEKING) {
         var1.position.peekProgressAt = System.currentTimeMillis();
         var1.position.peekShots++;
      }
   }

   public static void returnToProtection(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      if (var1 != null && var1.position.stage == RangedPositioning.Stage.PEEKING) {
         var1.position.fireFinished = true;
         var1.position.reason = "visible_aim_threat";
         if (var1.pressure.hold(System.currentTimeMillis())) {
            failAngle(var1.position, var1.position.chosen.fireX, var1.position.chosen.fireY, System.currentTimeMillis());
         }
      }
   }

   private static void updatePeekProgress(IsoPlayer var0, RangedPositioning.State var1, long var2) {
      float var4 = var0.getAimingDelay();
      float var5 = var0.getRecoilDelay();
      NPCVirtualAim.Snapshot var6 = NPCVirtualAim.snapshot(var0);
      float var7 = var6 != null && var6.active ? var6.errorDegrees : Float.POSITIVE_INFINITY;
      if (var1.progressAt > var1.peekProgressAt || var4 < var1.peekAimDelay - 0.01F || var5 < var1.peekRecoil - 0.01F || var7 < var1.peekError - 0.1F) {
         var1.peekProgressAt = var2;
      }

      var1.peekAimDelay = var4;
      var1.peekRecoil = var5;
      var1.peekError = var7;
   }

   public static void blocked(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      if (var2 != null && var2.position.chosen != null) {
         RangedPositioning.State var3 = var2.position;
         if ((var3.stage == RangedPositioning.Stage.PEEKING || var3.stage == RangedPositioning.Stage.HOLDING)
            && !(
               CombatTactics.distanceSq(var0.getX(), var0.getY(), var3.chosen.fireX, var3.chosen.fireY)
                  > (var3.stage == RangedPositioning.Stage.PEEKING && !var3.chosen.samePoint() ? 0.0025F : 0.01F)
            )
            && var0.isSneaking() == var3.chosen.fireCrouch) {
            long var4 = System.currentTimeMillis();
            failAngle(var3, var3.chosen.fireX, var3.chosen.fireY, var4);
            var3.commitUntil = var3.nextPlanAt = var4;
            var3.reason = "shot_blocked";
            var3.forceReplan = true;
            if (var3.stage == RangedPositioning.Stage.PEEKING) {
               var3.fireFinished = true;
            }
         }
      }
   }

   private static void startPlan(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, CombatTactics.Contact var3, long var4) {
      var2.candidates.clear();
      var2.ranked.clear();
      var2.cursor = var2.routeChecks = var2.scanIndex = var2.angleIndex = 0;
      var2.routeBest = null;
      var2.planX = var3.x;
      var2.planY = var3.y;
      var2.planZ = var3.z;
      var2.originX = var0.getX();
      var2.originY = var0.getY();
      var2.planning = true;
      var2.nextPlanAt = var4 + 500L;
      add(var2, var0.getX(), var0.getY());
      if (var1.getOrder() == Blackboard.OrderType.STAY) {
         var2.scanIndex = 169;
         var2.angleIndex = 8;
      }
   }

   private static boolean sameDirection(IsoPlayer var0, CombatTactics.Contact var1, CombatTactics.Contact var2) {
      float var3 = var1.x - var0.getX();
      float var4 = var1.y - var0.getY();
      float var5 = var2.x - var0.getX();
      float var6 = var2.y - var0.getY();
      return var3 * var5 + var4 * var6 >= 0.707F * Math.hypot(var3, var4) * Math.hypot(var5, var6);
   }

   public static CombatTactics.Contact currentThreat(IsoPlayer var0, Blackboard var1, CombatTactics.Contact var2, long var3) {
      CombatPressure var5 = CombatTactics.get(var1).pressure;
      return !var5.active(var3) || var2 != null && (var2.visible || var5.lastAt <= var2.observedAt) && sameDirection(var0, var2, var5.direction)
         ? var2
         : var5.direction;
   }

   private static void plan(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, RangedWeaponProfile var3, long var4) {
      long var6 = System.nanoTime();

      try {
         int var8 = 0;

         while (var8++ < 4 && reserve(var2)) {
            if (var2.cursor < var2.candidates.size()) {
               RangedPositioning.Candidate var9 = var2.candidates.get(var2.cursor++);
               var2.evaluations++;
               boolean var10 = score(var0, var1, var2, var9, var3, var4);
               if (var10) {
                  var2.ranked.add(var9);
               } else {
                  var2.rejected++;
                  var2.candidates.remove(--var2.cursor);
               }

               CombatReplayRecorder.candidate(var0, var9, var10, var10 ? "scored" : "not_viable");
            } else if (!var2.allowAngles || var2.angleIndex >= 8 || var2.candidates.size() >= 32) {
               if (var2.allowAngles && var2.angleIndex >= 8 && !var2.ranked.isEmpty()) {
                  var2.scanIndex = 169;
               }

               if (var2.candidates.size() >= 32 || var2.scanIndex >= 169) {
                  if (var2.routeChecks == 0) {
                     for (RangedPositioning.Candidate var22 : var2.ranked) {
                        float var26 = CombatTeamwork.positionAdjustment(var0, var1, var22, var2.contact, var4);
                        var22.score = var22.score + (var26 - var22.teamScore);
                        var22.teamScore = var26;
                     }

                     var2.ranked.sort(Comparator.<RangedPositioning.Candidate>comparingDouble(var0x -> var0x.score).reversed());
                  }

                  if (var2.routeChecks >= Math.min(8, var2.ranked.size()) || var2.routeChecks >= 2 && var2.routeBest != null) {
                     RangedPositioning.Candidate var21 = var2.routeBest;
                     if (var21 == null
                        || !var2.forceReplan
                           && !shouldReplace(var2.chosen != null, var4, var2.commitUntil, var2.chosen != null ? var2.chosen.score : 0.0F, var21.score)) {
                        if (var2.forceReplan && var21 == null) {
                           invalidate(var0, var1, var2, "angles_exhausted", var4);
                        } else if (var2.chosen == null) {
                           var2.reason = "no_reachable_cover";
                        }
                     } else {
                        var2.chosen = var21;
                        var2.commitUntil = var4 + CombatProfile.discipline(var0).commitmentMs;
                        CombatTeamwork.reserve(var0, var1, var21, var4);
                        var2.reason = var21.angleOnly ? "firing_angle" : "protected_position";
                        NavMover.clear(var1, "rangedPosition");
                        if (var21.route != null) {
                           ArrayList var25 = new ArrayList<>(var21.route.getWaypoints());
                           var25.add(new NavPath.Waypoint(var21.x, var21.y, NavGrid.levelOf(var0)));
                           var21.route = NavPath.committed(var25);
                           var1.set("rangedPosition.path", var21.route);
                        }

                        enter(var2, RangedPositioning.Stage.MOVING, var0, var4);
                     }

                     var2.forceReplan = false;
                     var2.planning = false;
                     var2.nextPlanAt = var4 + 500L;
                     return;
                  }

                  RangedPositioning.Candidate var20 = var2.ranked.get(var2.routeChecks);
                  boolean var23 = false;
                  if (!near(var0, var20.x, var20.y) && !NavPath.corridorWalkable(var0.getX(), var0.getY(), var20.x, var20.y, NavGrid.levelOf(var0))) {
                     if (!NavMover.reserveSearchSlot(var0)) {
                        var2.pathWaits++;
                        return;
                     }

                     var20.route = NPCPathfinder.findPath(
                        var0,
                        (int)Math.floor(var0.getX()),
                        (int)Math.floor(var0.getY()),
                        NavGrid.levelOf(var0),
                        (int)Math.floor(var20.x),
                        (int)Math.floor(var20.y),
                        NavGrid.levelOf(var0),
                        600
                     );
                     var23 = routePermitted(var0, var1, var2, var20.route, var20.x, var20.y);
                  } else {
                     var23 = segmentPermitted(var0, var1, var0.getX(), var0.getY(), var20.x, var20.y)
                        && safeApproach(var2, var0.getX(), var0.getY(), var20.x, var20.y);
                  }

                  var2.routeChecks++;
                  if (!var23) {
                     failAngle(var2, var20.x, var20.y, var4);
                     CombatReplayRecorder.candidate(var0, var20, false, "unreachable_route");
                  }

                  if (var23) {
                     if (var20.route != null) {
                        var20.score = var20.score - pathExposure(var0, var2.contact, var20.route) * (var2.shelter ? 5.0F : 2.0F);
                     }

                     if (var2.routeBest == null || var20.score > var2.routeBest.score) {
                        var2.routeBest = var20;
                     }
                  }
               } else {
                  generate(var0, var1, var2);
               }
            } else {
               double var18 = var2.angleIndex++ * Math.PI / 4.0;
               float var11 = CQBMode.appliesTo(var0, var1) ? 0.75F : 2.0F;
               add(var2, var2.originX + (float)Math.cos(var18) * var11, var2.originY + (float)Math.sin(var18) * var11);
            }
         }
      } finally {
         long var14 = System.nanoTime() - var6;
         var2.planningNanos += var14;
         planningSpent += var14;
      }
   }

   private static void generate(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2) {
      int var3 = var2.scanIndex++;
      int var4 = var3 == 0 ? 0 : (int)Math.ceil((Math.sqrt(var3 + 1) - 1.0) / 2.0);
      int var5 = Math.max(1, var4 * 2);
      int var6 = (var4 * 2 - 1) * (var4 * 2 - 1);
      int var7 = Math.max(0, var3 - var6);
      int var8 = var7 / var5;
      int var9 = var7 % var5;
      int var10 = var4 == 0 ? 0 : (var8 == 0 ? -var4 + var9 : (var8 == 1 ? var4 : (var8 == 2 ? var4 - var9 : -var4)));
      int var11 = var4 == 0 ? 0 : (var8 == 0 ? -var4 : (var8 == 1 ? -var4 + var9 : (var8 == 2 ? var4 : var4 - var9)));
      int var12 = (int)Math.floor(var2.originX) + var10;
      int var13 = (int)Math.floor(var2.originY) + var11;
      IsoGridSquare var14 = var0.getCell().getGridSquare(var12, var13, NavGrid.levelOf(var0));
      if (var14 != null) {
         int var15 = Math.min(48, var14.getObjects().size());

         for (int var16 = 0; var16 < var15 && var2.candidates.size() < 32; var16++) {
            IsoObject var17 = var14.getObjects().get(var16);
            if (var17 != null && var17.getSprite() != null) {
               for (RangedCoverGeometry.Shape var19 : RangedCoverGeometry.objectShapes(var17)) {
                  around(var0, var1, var2, var19);
               }
            }
         }

         if (var3 == 0) {
            for (BaseVehicle var21 : var0.getCell().getVehicles()) {
               if (!(Math.abs(var21.getX() - var2.originX) > 9.0F)
                  && !(Math.abs(var21.getY() - var2.originY) > 9.0F)
                  && !(Math.abs(var21.getCurrentSpeedKmHour()) > 1.0F)
                  && !var21.isRemovedFromWorld()) {
                  for (RangedCoverGeometry.Shape var23 : RangedCoverGeometry.vehicleShapes(var21)) {
                     around(var0, var1, var2, var23);
                  }
               }
            }
         }
      }
   }

   private static void around(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, RangedCoverGeometry.Shape var3) {
      if (!(var3.protection <= 0.0F)) {
         float var4 = (var3.minX + var3.maxX) / 2.0F;
         float var5 = (var3.minY + var3.maxY) / 2.0F;
         float[][] var6 = new float[][]{
            {var3.minX - 0.45F, var5},
            {var3.maxX + 0.45F, var5},
            {var4, var3.minY - 0.45F},
            {var4, var3.maxY + 0.45F},
            {var3.minX - 0.45F, var3.minY - 0.45F},
            {var3.maxX + 0.45F, var3.maxY + 0.45F},
            {var3.minX - 0.45F, var3.maxY + 0.45F},
            {var3.maxX + 0.45F, var3.minY - 0.45F}
         };

         for (float[] var10 : var6) {
            if (inRadius(var2.originX, var2.originY, var10[0], var10[1]) && permits(var0, var1, var10[0], var10[1])) {
               add(var2, var10[0], var10[1]);
            }
         }
      }
   }

   private static void add(RangedPositioning.State var0, float var1, float var2) {
      if (var0.candidates.size() < 32) {
         for (RangedPositioning.Candidate var4 : var0.candidates) {
            if (CombatTactics.distanceSq(var4.x, var4.y, var1, var2) < 0.09F) {
               return;
            }
         }

         var0.candidates.add(new RangedPositioning.Candidate(var1, var2));
      }
   }

   private static boolean score(
      IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, RangedPositioning.Candidate var3, RangedWeaponProfile var4, long var5
   ) {
      if (standable(var0, var1, var3.x, var3.y) && !failed(var2, var3.x, var3.y, var5)) {
         float var7 = protection(var0, var2.contact, var3.x, var3.y, true);
         float var8 = protection(var0, var2.contact, var3.x, var3.y, false);
         if (var2.shelter) {
            var7 = Math.min(var7, CombatSurvival.protection(var0, var1, var3.x, var3.y, true, var5));
            var8 = Math.min(var8, CombatSurvival.protection(var0, var1, var3.x, var3.y, false, var5));
         }

         var3.crouch = var7 > var8 + 0.08F || var2.shelter && var7 >= 0.3F && var7 >= var8;
         var3.protection = var3.crouch ? var7 : var8;
         var3.angleOnly = var3.protection < 0.3F;
         if (!var3.angleOnly || var2.allowAngles && !var2.shelter) {
            RangedCoverGeometry.Hit var9 = RangedCoverGeometry.trace(
               var0.getCell(),
               var3.x,
               var3.y,
               surfaceHeight(var0, var3.x, var3.y) + 0.25F,
               var2.contact.x,
               var2.contact.y,
               var2.contact.z + var2.contact.muzzleHeight,
               false,
               null
            );
            var3.source = var9.source;
            float var10 = (float)Math.hypot(var3.x - var2.contact.x, var3.y - var2.contact.y);
            float var11 = var9.blocked ? var9.distance * var10 : 0.0F;
            if (!var3.angleOnly && var10 > 0.01F) {
               float var12 = (var3.y - var2.contact.y) / var10 * 0.15F;
               float var13 = (var2.contact.x - var3.x) / var10 * 0.15F;
               float var14 = Math.min(
                  protection(var0, var2.contact, var3.x + var12, var3.y + var13, var3.crouch),
                  protection(var0, var2.contact, var3.x - var12, var3.y - var13, var3.crouch)
               );
               if (var14 < 0.3F) {
                  return false;
               }

               var3.protection = Math.min(var3.protection, var14);
            }

            float var23 = var3.crouch ? 0.34F : 0.55F;
            var3.shelterOnly = var2.shelter;
            if (var2.shelter) {
               var3.fireX = var3.x;
               var3.fireY = var3.y;
               var3.fireCrouch = var3.crouch;
            } else if (var3.angleOnly) {
               if (!firingPoint(var0, var1, var2, var3, var3.x, var3.y, var23, var4, var5)) {
                  return false;
               }

               var3.fireCrouch = var3.crouch;
            } else if (firingPoint(var0, var1, var2, var3, var3.x, var3.y, var23, var4, var5)) {
               var3.fireCrouch = var3.crouch;
            } else if (var3.crouch && firingPoint(var0, var1, var2, var3, var3.x, var3.y, 0.55F, var4, var5)) {
               var3.fireCrouch = false;
            } else {
               float var24 = var2.contact.x - var3.x;
               float var27 = var2.contact.y - var3.y;
               float var15 = (float)Math.sqrt(var24 * var24 + var27 * var27);
               if (var15 < 0.01F) {
                  return false;
               }

               var24 /= var15;
               var27 /= var15;
               boolean var16 = false;

               for (float var20 : new float[]{0.7F, -0.7F, 1.2F, -1.2F}) {
                  float var21 = var3.x - var27 * var20;
                  float var22 = var3.y + var24 * var20;
                  if (NavPath.corridorWalkable(var3.x, var3.y, var21, var22, NavGrid.levelOf(var0))
                     && segmentPermitted(var0, var1, var3.x, var3.y, var21, var22)
                     && firingPoint(var0, var1, var2, var3, var21, var22, 0.55F, var4, var5)) {
                     var16 = true;
                     break;
                  }
               }

               if (!var16) {
                  return false;
               }
            }

            float var26 = (float)Math.sqrt(CombatTactics.distanceSq(var0.getX(), var0.getY(), var3.x, var3.y));
            float var29 = (float)Math.sqrt(CombatTactics.distanceSq(var2.contact.x, var2.contact.y, var3.fireX, var3.fireY));
            float var30 = routeExposure(var0, var2.contact, var0.getX(), var0.getY(), var3.x, var3.y);
            float var31 = Math.max(0.0F, (float)Math.hypot(var0.getX() - var2.contact.x, var0.getY() - var2.contact.y) - var10);
            float var32 = 0.0F;
            int var33 = 0;

            for (CombatTactics.Contact var35 : CombatTactics.get(var1).contacts) {
               if (var35 != var2.contact && var35.confirmed && var35.armed && var5 <= var35.expiresAt && var33++ < 8) {
                  var32 += 1.0F - protection(var0, var35, var3.x, var3.y, var3.crouch);
               }
            }

            var3.teamScore = CombatTeamwork.positionAdjustment(var0, var1, var3, var2.contact, var5);
            var3.score = (var2.allowAngles ? 25.0F + var3.protection * 15.0F : var3.protection * 100.0F)
               - var26 * (var2.allowAngles ? 6.0F : 3.0F)
               - (var2.shelter ? 0.0F : var4.distancePenalty(var29) * 3.0F)
               - var30 * var26 * (var2.shelter ? 10.0F : 5.0F)
               - var32 * 25.0F
               - Math.max(0.0F, var11 - 1.5F) * 6.0F
               - (var2.shelter ? var31 * 6.0F : 0.0F)
               - CombatSurvival.zombiePenalty(var0, var1, var3.x, var3.y, var5)
               + var3.teamScore;
            return Float.isFinite(var3.score);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean firingPoint(
      IsoPlayer var0,
      Blackboard var1,
      RangedPositioning.State var2,
      RangedPositioning.Candidate var3,
      float var4,
      float var5,
      float var6,
      RangedWeaponProfile var7,
      long var8
   ) {
      if (standable(var0, var1, var4, var5) && !failed(var2, var4, var5, var8)) {
         float var10 = CombatTactics.distanceSq(var4, var5, var2.contact.x, var2.contact.y);
         if (!(var7.range <= 0.0F)
            && !(var10 > var7.range * var7.range)
            && RangedShotSafety.checkLane(
                  var0,
                  var2.contact.target,
                  var7.range,
                  var4,
                  var5,
                  surfaceHeight(var0, var4, var5) + var6,
                  var2.contact.x,
                  var2.contact.y,
                  var2.contact.z + var2.contact.height
               )
               == RangedShotSafety.Result.READY) {
            var3.fireX = var4;
            var3.fireY = var5;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static float protection(IsoPlayer var0, CombatTactics.Contact var1, float var2, float var3, boolean var4) {
      return protection(var0, var1, var2, var3, surfaceHeight(var0, var2, var3), var4);
   }

   private static float surfaceHeight(IsoPlayer var0, float var1, float var2) {
      return CombatTactics.distanceSq(var0.getX(), var0.getY(), var1, var2) < 1.0E-6F ? var0.getZ() : NavGrid.surfaceHeight(var1, var2, NavGrid.levelOf(var0));
   }

   public static float protection(IsoPlayer var0, CombatTactics.Contact var1, float var2, float var3, float var4, boolean var5) {
      if (var1 == null) {
         return 0.0F;
      } else {
         float var6 = 0.0F;

         for (float var10 : var5 ? new float[]{0.25F, 0.4F, 0.5F} : new float[]{0.3F, 0.55F, 0.72F}) {
            RangedCoverGeometry.Hit var11 = RangedCoverGeometry.trace(
               var0.getCell(), var1.x, var1.y, var1.z + var1.muzzleHeight, var2, var3, var4 + var10, false, null
            );
            var6 += var11.unknown ? 0.0F : var11.protection;
         }

         return var6 / 3.0F;
      }
   }

   private static float routeExposure(IsoPlayer var0, CombatTactics.Contact var1, float var2, float var3, float var4, float var5) {
      float var6 = 0.0F;

      for (int var7 = 1; var7 <= 4; var7++) {
         float var8 = var7 / 4.0F;
         var6 += 1.0F - protection(var0, var1, var2 + (var4 - var2) * var8, var3 + (var5 - var3) * var8, false);
      }

      return var6 / 4.0F;
   }

   private static float pathExposure(IsoPlayer var0, CombatTactics.Contact var1, NavPath var2) {
      List var3 = var2.getWaypoints();
      float var4 = 0.0F;
      int var5 = Math.min(8, var3.size());

      for (int var6 = 0; var6 < var5; var6++) {
         NavPath.Waypoint var7 = (NavPath.Waypoint)var3.get(var6 * var3.size() / var5);
         var4 += 1.0F - protection(var0, var1, var7.x, var7.y, false);
      }

      return var5 == 0 ? 0.0F : var4 / var5 * var3.size();
   }

   private static boolean validCover(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, RangedWeaponProfile var3) {
      RangedPositioning.Candidate var4 = var2.chosen;
      if (!(var4.source instanceof BaseVehicle)
         || !(Math.abs(((BaseVehicle)var4.source).getCurrentSpeedKmHour()) > 1.0F) && !((BaseVehicle)var4.source).isRemovedFromWorld()) {
         if (standable(var0, var1, var4.x, var4.y) && standable(var0, var1, var4.fireX, var4.fireY)) {
            float var5 = protection(var0, var2.contact, var4.x, var4.y, var4.crouch);
            if (var2.shelter) {
               var5 = Math.min(var5, CombatSurvival.protection(var0, var1, var4.x, var4.y, var4.crouch, System.currentTimeMillis()));
            }

            if (!var4.angleOnly && var5 < 0.3F) {
               return false;
            } else {
               var4.protection = var5;
               if (var4.shelterOnly) {
                  return true;
               } else {
                  float var6 = CombatTactics.distanceSq(var4.fireX, var4.fireY, var2.contact.x, var2.contact.y);
                  if (var6 > var3.range * var3.range
                     || !RangedCoverGeometry.clear(
                        var0.getCell(),
                        var4.fireX,
                        var4.fireY,
                        surfaceHeight(var0, var4.fireX, var4.fireY) + (var4.fireCrouch ? 0.34F : 0.55F),
                        var2.contact.x,
                        var2.contact.y,
                        var2.contact.z + var2.contact.height,
                        false,
                        null
                     )) {
                     if (var4.angleOnly) {
                        return false;
                     }

                     failAngle(var2, var4.fireX, var4.fireY, System.currentTimeMillis());
                     if (var2.stage == RangedPositioning.Stage.PEEKING) {
                        var2.fireFinished = true;
                     }

                     var2.forceReplan = true;
                     var2.commitUntil = var2.nextPlanAt = 0L;
                  }

                  return true;
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean standable(IsoPlayer var0, Blackboard var1, float var2, float var3) {
      int var4 = NavGrid.levelOf(var0);
      IsoGridSquare var5 = var0.getCell().getGridSquare((int)Math.floor(var2), (int)Math.floor(var3), var4);
      if (permits(var0, var1, var2, var3) && NavGrid.isWalkable(var5)) {
         if (var5.HasStairs() && !NavGrid.sameStairFlight(var0.getCurrentSquare(), var5)) {
            return false;
         } else {
            float var6 = surfaceHeight(var0, var2, var3);
            if (RangedCoverGeometry.trace(var0.getCell(), var2, var3, var6 + 0.15F, var2, var3, var6 + 0.5F, false, var0.getVehicle()).blocked) {
               return false;
            } else {
               for (IsoMovingObject var8 : var5.getMovingObjects()) {
                  if (var8 != var0
                     && var8 != null
                     && (!(var8 instanceof IsoPlayer) || !((IsoPlayer)var8).isDead())
                     && CombatTactics.distanceSq(var2, var3, var8.getX(), var8.getY()) < 0.16F) {
                     return false;
                  }
               }

               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean safeApproach(RangedPositioning.State var0, float var1, float var2, float var3, float var4) {
      CombatTactics.Contact var5 = var0.contact;
      float var6 = Math.min(3.0F, (float)Math.hypot(var0.originX - var5.x, var0.originY - var5.y) - 0.5F);
      if (var6 <= 0.0F) {
         return true;
      } else {
         float var7 = var3 - var1;
         float var8 = var4 - var2;
         float var9 = var7 * var7 + var8 * var8;
         float var10 = var9 < 1.0E-4F ? 0.0F : Math.max(0.0F, Math.min(1.0F, ((var5.x - var1) * var7 + (var5.y - var2) * var8) / var9));
         return CombatTactics.distanceSq(var1 + var7 * var10, var2 + var8 * var10, var5.x, var5.y) >= var6 * var6;
      }
   }

   private static boolean routePermitted(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, NavPath var3, float var4, float var5) {
      if (var3 != null && var3.size() <= 96) {
         float var6 = var0.getX();
         float var7 = var0.getY();
         float var8 = 0.0F;
         float var9 = Math.min(24.0F, (float)Math.hypot(var4 - var6, var5 - var7) * 1.75F + 3.0F);

         for (NavPath.Waypoint var11 : var3.getWaypoints()) {
            var8 += (float)Math.hypot(var11.x - var6, var11.y - var7);
            if (var8 > var9) {
               return false;
            }

            if (var11.z != NavGrid.levelOf(var0)
               || !segmentPermitted(var0, var1, var6, var7, var11.x, var11.y)
               || !safeApproach(var2, var6, var7, var11.x, var11.y)
               || !NavPath.corridorWalkable(var6, var7, var11.x, var11.y, var11.z)) {
               return false;
            }

            var6 = var11.x;
            var7 = var11.y;
         }

         return var8 + Math.hypot(var4 - var6, var5 - var7) <= var9
            && segmentPermitted(var0, var1, var6, var7, var4, var5)
            && safeApproach(var2, var6, var7, var4, var5)
            && NavPath.corridorWalkable(var6, var7, var4, var5, NavGrid.levelOf(var0));
      } else {
         return false;
      }
   }

   private static boolean segmentPermitted(IsoPlayer var0, Blackboard var1, float var2, float var3, float var4, float var5) {
      if (!CombatSurvival.safeSegment(var0, var1, var2, var3, var4, var5, System.currentTimeMillis())) {
         return false;
      } else {
         int var6 = Math.max(1, (int)Math.ceil(Math.sqrt(CombatTactics.distanceSq(var2, var3, var4, var5)) * 4.0));

         for (int var7 = 0; var7 <= var6; var7++) {
            float var8 = (float)var7 / var6;
            if (!permits(var0, var1, var2 + (var4 - var2) * var8, var3 + (var5 - var3) * var8)) {
               return false;
            }
         }

         return true;
      }
   }

   private static boolean move(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, float var3, float var4, long var5) {
      if (near(var0, var3, var4)) {
         boolean var7 = var2.chosen != null && !var2.chosen.angleOnly && var2.stage != RangedPositioning.Stage.PEEKING;
         boolean var8 = true;
         if (var2.stage == RangedPositioning.Stage.PEEKING && !var2.chosen.samePoint()) {
            Vector3 var9 = RangedCoverGeometry.muzzle(var0);
            var8 = var2.contact.visible && var2.contact.target != null
               ? RangedCoverGeometry.clearShot(var0, var2.contact.target)
               : RangedCoverGeometry.clear(
                  var0.getCell(), var9.x, var9.y, var9.z, var2.contact.x, var2.contact.y, var2.contact.z + var2.contact.height, false, var0.getVehicle()
               );
         }

         if (var8
            && (
               !var7
                  || protection(var0, var2.contact, var0.getX(), var0.getY(), var2.chosen.crouch) >= 0.3F
                     && (!var2.shelter || CombatSurvival.protection(var0, var1, var0.getX(), var0.getY(), var2.chosen.crouch, var5) >= 0.3F)
            )) {
            stop(var0, var1);
            return true;
         }

         if (!var8 && CombatTactics.distanceSq(var0.getX(), var0.getY(), var3, var4) <= 0.0025F) {
            stop(var0, var1);
            return false;
         }

         if (CombatTactics.distanceSq(var0.getX(), var0.getY(), var3, var4) < 6.25E-4F) {
            invalidate(var0, var1, var2, "cover_exposed", var5);
            stop(var0, var1);
            return false;
         }
      }

      if (!permits(var0, var1, var3, var4)) {
         invalidate(var0, var1, var2, "order_boundary", var5);
         return false;
      } else {
         if (CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.progressX, var2.progressY) > 0.04F) {
            var2.progressX = var0.getX();
            var2.progressY = var0.getY();
            var2.progressAt = var5;
         } else if (var5 - var2.progressAt >= 1600L && !VehicleAccess.hasTimedActions(var0)) {
            invalidate(var0, var1, var2, "no_progress", var5);
            stop(var0, var1);
            return false;
         }

         CombatLocomotion.request(
            var0,
            var1,
            var2.stage != RangedPositioning.Stage.PEEKING && !returningPeek(var2) ? var2.chosen != null && var2.chosen.crouch : var2.chosen.fireCrouch
         );
         if (var2.fastTransit) {
            NavSpeedPolicy.combatDestination(var0, var3, var4);
         } else {
            NavSpeedPolicy.clearCombatTravel(var0);
         }

         NavPath var10 = (NavPath)var1.get("rangedPosition.path");
         NavPath.Waypoint var11 = var10 == null ? null : var10.getLast();
         if (var11 == null || var11.z != NavGrid.levelOf(var0) || CombatTactics.distanceSq(var11.x, var11.y, var3, var4) > 1.0E-4F) {
            if (!segmentPermitted(var0, var1, var0.getX(), var0.getY(), var3, var4)
               || !NavPath.corridorWalkable(var0.getX(), var0.getY(), var3, var4, NavGrid.levelOf(var0))) {
               invalidate(var0, var1, var2, "cover_route_changed", var5);
               stop(var0, var1);
               return false;
            }

            var10 = NavPath.committed(List.of(new NavPath.Waypoint(var3, var4, NavGrid.levelOf(var0))));
            var1.set("rangedPosition.path", var10);
         }

         NavPath.Waypoint var12 = var10.getCurrent();
         if (var12 != null && !CombatSurvival.safeSegment(var0, var1, var0.getX(), var0.getY(), var12.x, var12.y, var5)) {
            invalidate(var0, var1, var2, "cover_route_unsafe", var5);
            stop(var0, var1);
            return false;
         } else {
            NavMover.followCommitted(var0, var1, "rangedPosition", var2.fastTransit);
            if (var1.get("rangedPosition.path") == null) {
               invalidate(var0, var1, var2, "cover_route_blocked", var5);
               stop(var0, var1);
               return false;
            } else {
               if (var2.fastTransit && NPCMovementUtil.getVars(var0) != null && !NPCMovementUtil.getVars(var0).running) {
                  var2.reason = "travel_precision_or_endurance";
               }

               if (!permits(var0, var1, var0.getX() + var0.playerMoveDir.x * 0.4F, var0.getY() + var0.playerMoveDir.y * 0.4F)) {
                  stop(var0, var1);
                  invalidate(var0, var1, var2, "route_boundary", var5);
               }

               return false;
            }
         }
      }
   }

   private static void enter(RangedPositioning.State var0, RangedPositioning.Stage var1, IsoPlayer var2, long var3) {
      var0.stage = var1;
      var0.stageAt = var3;
      var0.progressAt = var3;
      var0.fastTransit = false;
      var0.progressX = var2.getX();
      var0.progressY = var2.getY();
      if (var1 == RangedPositioning.Stage.PEEKING) {
         var0.peekObserved = false;
         var0.peekProgressAt = var3;
         var0.peekShots = 0;
         var0.peekAimDelay = var0.peekRecoil = var0.peekError = Float.POSITIVE_INFINITY;
      }
   }

   private static void posture(IsoPlayer var0, RangedPositioning.State var1, boolean var2) {
      if (!var1.ownsPosture) {
         var1.priorSneaking = var0.isSneaking();
         var1.ownsPosture = true;
      }

      var0.setSneaking(var2);
   }

   private static void travelPosture(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2) {
      CombatTactics.Context var3 = CombatTactics.get(var1);
      boolean var4 = var2.chosen != null
         && var2.chosen.angleOnly
         && var2.contact != null
         && var2.contact.visible
         && CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.chosen.x, var2.chosen.y) <= 9.0F;
      if ((returningPeek(var2) || var4)
         && CombatTactics.weaponReady(var0)
         && !var3.survival.immediate
         && !var3.pressure.blocksExposure(var0, System.currentTimeMillis())) {
         var2.fastTransit = false;
         CombatLocomotion.request(var0, var1, var2.chosen.fireCrouch);
      } else {
         travelPosture(var0, var1, (float)Math.sqrt(CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.chosen.x, var2.chosen.y)), var2.chosen.crouch);
      }
   }

   private static boolean returningPeek(RangedPositioning.State var0) {
      return var0.stage == RangedPositioning.Stage.RETURNING && var0.peekShots > 0 && var0.chosen != null && !var0.chosen.samePoint();
   }

   public static boolean travelPosture(IsoPlayer var0, Blackboard var1, float var2, boolean var3) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      RangedPositioning.State var5 = var4.position;
      boolean var6 = var4.opportunity.exposedThreat
         || var5.allowAngles
         || var5.stage == RangedPositioning.Stage.RETURNING
         || var1.getInt("ranged.positionIntent", 0) < 0
         || var4.withdrawalThreat != null
         || var4.pressure.active(System.currentTimeMillis());
      var5.fastTransit = shouldTravelFast(var2, var5.fastTransit, var6) && !VehicleAccess.hasTimedActions(var0);
      CombatLocomotion.request(var0, var1, var3);
      if (var2 <= 0.2F) {
         posture(var0, var5, var3);
      }

      return var5.fastTransit;
   }

   public static boolean shouldTravelFast(float var0, boolean var1, boolean var2) {
      return Float.isFinite(var0) && var0 > (var1 ? 0.65F : (var2 ? 0.9F : 2.0F));
   }

   private static void stop(IsoPlayer var0, Blackboard var1) {
      NavSpeedPolicy.clearCombatTravel(var0);
      NavMover.clear(var1, "rangedPosition");
      NPCMovementUtil.stopRangedMovement(var0);
   }

   private static void invalidate(IsoPlayer var0, Blackboard var1, RangedPositioning.State var2, String var3, long var4) {
      CombatTeamwork.release(var1);
      CombatTactics.get(var1).routeCancellation = var3;
      if (var2.chosen != null) {
         failAngle(var2, var2.chosen.x, var2.chosen.y, var4);
      }

      var2.chosen = null;
      var2.stage = RangedPositioning.Stage.NONE;
      var2.reason = var3;
      var2.fastTransit = false;
      if (var2.ownsPosture && !CQBMode.appliesTo(var0, var1)) {
         var0.setSneaking(var2.priorSneaking);
      }

      var2.ownsPosture = false;
      var2.commitUntil = 0L;
      var2.nextPlanAt = var4;
      var2.planning = false;
      NavMover.clear(var1, "rangedPosition");
   }

   public static void clear(IsoPlayer var0, Blackboard var1) {
      clear(var0, var1, "tactical_reset");
   }

   public static void clear(IsoPlayer var0, Blackboard var1, String var2) {
      CombatTeamwork.release(var1);
      NavSpeedPolicy.clearCombatTravel(var0);
      CombatTactics.Context var3 = CombatTactics.peek(var1);
      if (var3 != null) {
         RangedPositioning.State var4 = var3.position;
         if (var4.chosen != null || var4.evadeUntil > System.currentTimeMillis()) {
            var3.routeCancellation = var2;
         }

         CombatTactics.Contact var5 = var3.withdrawalThreat;
         boolean var6 = var0 != null
            && var0.isSneaking()
            && var5 != null
            && !var5.visible
            && System.currentTimeMillis() > var5.expiresAt
            && protection(var0, var5, var0.getX(), var0.getY(), true) >= 0.3F;
         if (var0 != null && var4.ownsPosture && !var6 && !CQBMode.appliesTo(var0, var1)) {
            var0.setSneaking(var4.priorSneaking);
         }

         var4.reset();
         QUEUED.remove(var4);
         NavMover.clear(var1, "rangedPosition");
         WAITERS.removeIf(var1x -> var1x.get() == null || var1x.get() == var4);
      }
   }

   private static void failAngle(RangedPositioning.State var0, float var1, float var2, long var3) {
      var0.failures.removeIf(var2x -> var2x.until < var3);
      if (var0.failures.size() >= 8) {
         var0.failures.remove(0);
      }

      var0.failures.add(new RangedPositioning.Failure(var1, var2, var3 + 3000L));
   }

   private static boolean failed(RangedPositioning.State var0, float var1, float var2, long var3) {
      for (RangedPositioning.Failure var6 : var0.failures) {
         if (var6.until > var3 && CombatTactics.distanceSq(var1, var2, var6.x, var6.y) < 0.16F) {
            return true;
         }
      }

      return false;
   }

   static boolean reserve(RangedPositioning.State var0) {
      var0.requestedFrame = frame;
      if (var0.operationsFrame != frame) {
         var0.operationsFrame = frame;
         var0.frameOperations = 0;
      }

      if (var0.frameOperations >= 4) {
         return false;
      } else {
         if (!QUEUED.containsKey(var0)) {
            WAITERS.addLast(new WeakReference<>(var0));
            QUEUED.put(var0, true);
         }

         while (!WAITERS.isEmpty()) {
            RangedPositioning.State var1 = WAITERS.peekFirst().get();
            if (var1 != null && var1.planning && QUEUED.containsKey(var1) && var1.requestedFrame >= frame - 1L) {
               if (used < 16 && var1 == var0 && planningSpent < 2000000L) {
                  WAITERS.removeFirst();
                  QUEUED.remove(var0);
                  used++;
                  var0.frameOperations++;
                  return true;
               }

               return false;
            }

            WAITERS.removeFirst();
            if (var1 != null) {
               QUEUED.remove(var1);
            }
         }

         return false;
      }
   }

   static void spent(long var0) {
      planningSpent += var0;
   }

   static int recentFailures(RangedPositioning.State var0, long var1) {
      int var3 = 0;

      for (RangedPositioning.Failure var5 : var0.failures) {
         if (var5.until > var1) {
            var3++;
         }
      }

      return var3;
   }

   public static boolean shouldReplace(boolean var0, long var1, long var3, float var5, float var6) {
      return !var0 || var1 >= var3 && var6 >= var5 + 10.0F;
   }

   public static boolean inRadius(float var0, float var1, float var2, float var3) {
      return Float.isFinite(var2) && Float.isFinite(var3) && CombatTactics.distanceSq(var0, var1, var2, var3) <= 36.0F;
   }

   public static String describe(RangedPositioning.State var0) {
      RangedPositioning.Candidate var1 = var0.chosen;
      return (
            var1 == null
               ? "none"
               : String.format(
                  Locale.ROOT, "%.2f,%.2f peek=%.2f,%.2f protection=%.2f crouch=%s", var1.x, var1.y, var1.fireX, var1.fireY, var1.protection, var1.crouch
               )
         )
         + " kind="
         + (var1 != null && var1.angleOnly ? "angle" : "cover")
         + " fastTransit="
         + var0.fastTransit
         + " checks="
         + var0.evaluations
         + " rejected="
         + var0.rejected
         + " planningUs="
         + var0.planningNanos / 1000L
         + " pathWaits="
         + var0.pathWaits;
   }

   private static boolean permits(IsoPlayer var0, Blackboard var1, float var2, float var3) {
      return CombatTactics.permitsPosition(var0, var1, var2, var3, NavGrid.levelOf(var0));
   }

   private static boolean near(IsoPlayer var0, float var1, float var2) {
      return CombatTactics.distanceSq(var0.getX(), var0.getY(), var1, var2) <= 0.01F;
   }

   public static final class Candidate {
      public final float x;
      public final float y;
      public float fireX;
      public float fireY;
      public float protection;
      public float score;
      public float teamScore;
      public boolean crouch;
      public boolean fireCrouch;
      public boolean angleOnly;
      public boolean shelterOnly;
      public Object source;
      public NavPath route;

      Candidate(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }

      boolean samePoint() {
         return CombatTactics.distanceSq(this.x, this.y, this.fireX, this.fireY) < 0.01F;
      }
   }

   private static final class Failure {
      final float x;
      final float y;
      final long until;

      Failure(float var1, float var2, long var3) {
         this.x = var1;
         this.y = var2;
         this.until = var3;
      }
   }

   public static enum Stage {
      NONE,
      MOVING,
      HOLDING,
      PEEKING,
      RETURNING,
      RECOVERING;
   }

   public static final class State {
      public RangedPositioning.Stage stage = RangedPositioning.Stage.NONE;
      public RangedPositioning.Candidate chosen;
      RangedPositioning.Candidate routeBest;
      public CombatTactics.Contact contact;
      public String reason = "idle";
      public long nextPlanAt;
      public long commitUntil;
      public long stageAt;
      public long progressAt;
      public long recoveryAt;
      public long planningNanos;
      public long pathWaits;
      public long validationAt;
      public long requestedFrame;
      public long operationsFrame;
      public long peekProgressAt;
      public long evadeUntil;
      public long nextEvadeAt;
      public float evadeX;
      public float evadeY;
      public int frameOperations;
      public int evaluations;
      public int rejected;
      public int cursor;
      public int routeChecks;
      public int scanIndex;
      public int angleIndex;
      public int peekShots;
      public float peekAimDelay;
      public float peekRecoil;
      public float peekError;
      public float progressX;
      public float progressY;
      public float planX;
      public float planY;
      public float planZ;
      public float originX;
      public float originY;
      public boolean planning;
      public boolean fireFinished;
      public boolean ownsPosture;
      public boolean priorSneaking;
      public boolean forceReplan;
      public boolean fastTransit;
      public boolean allowAngles;
      public boolean peekObserved;
      public boolean shelter;
      final ArrayList<RangedPositioning.Candidate> candidates = new ArrayList<>(32);
      final ArrayList<RangedPositioning.Candidate> ranked = new ArrayList<>(32);
      final ArrayList<RangedPositioning.Failure> failures = new ArrayList<>(8);
      HandWeapon weapon;

      public void reset() {
         this.stage = RangedPositioning.Stage.NONE;
         this.chosen = this.routeBest = null;
         this.contact = null;
         this.weapon = null;
         this.candidates.clear();
         this.ranked.clear();
         this.failures.clear();
         this.reason = "idle";
         this.planning = this.fireFinished = this.ownsPosture = this.forceReplan = this.fastTransit = false;
         this.nextPlanAt = this.commitUntil = this.stageAt = this.progressAt = this.recoveryAt = this.planningNanos = this.pathWaits = 0L;
         this.evaluations = this.rejected = this.cursor = this.routeChecks = this.scanIndex = 0;
         this.validationAt = this.requestedFrame = 0L;
         this.allowAngles = this.peekObserved = this.shelter = false;
         this.angleIndex = this.peekShots = 0;
         this.peekProgressAt = 0L;
         this.evadeUntil = this.nextEvadeAt = 0L;
      }
   }
}
