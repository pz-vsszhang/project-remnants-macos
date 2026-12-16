package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import npcfw.ai.bt.Blackboard;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;

public final class RangedFlanking {
   public static final String NAV = "combatFlank";
   public static final long TRAVEL_MS = 20000L;
   public static final long CHECK_MS = 2000L;
   public static final long COOLDOWN_MS = 4000L;
   public static final int MAX_SEARCHES = 8;

   private RangedFlanking() {
   }

   public static boolean active(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      return var1 != null
         && (
            var1.flank.stage == RangedFlanking.Stage.PLANNING
               || var1.flank.stage == RangedFlanking.Stage.TRAVELLING
               || var1.flank.stage == RangedFlanking.Stage.CHECKING
               || var1.flank.stage == RangedFlanking.Stage.EXITING
         );
   }

   public static boolean retain(IsoPlayer var0, Blackboard var1, long var2) {
      if (!active(var1)) {
         return false;
      } else {
         RangedFlanking.State var4 = CombatTactics.get(var1).flank;
         if (var4.contact != null && var4.contact.target != null && !CombatTargetState.isCombatAttackable(var4.contact.target)) {
            clear(var0, var1);
            return false;
         } else if (var4.stage == RangedFlanking.Stage.EXITING) {
            return true;
         } else if (CombatTactics.autonomous(var0)
            && var4.weapon == var0.getPrimaryHandItem()
            && var4.order == var1.getOrder()
            && var4.leader == var1.getFollowTarget()
            && (
               var4.order != Blackboard.OrderType.GUARD
                  || var4.guardX == var1.getGuardX() && var4.guardY == var1.getGuardY() && var4.guardZ == var1.getGuardZ()
            )) {
            if (var4.stage != RangedFlanking.Stage.PLANNING && !CombatTactics.permitsPosition(var0, var1, var4.x, var4.y, var4.z)) {
               cancel(var0, var1, "flank_boundary", var2);
               return active(var1);
            } else if (var2 <= var4.deadline || !var4.pushing && var4.stage == RangedFlanking.Stage.CHECKING) {
               return true;
            } else {
               cancel(var0, var1, "flank_expired", var2);
               return active(var1);
            }
         } else {
            cancel(var0, var1, "flank_order_changed", var2);
            return active(var1);
         }
      }
   }

   public static void preemptRecovery(IsoPlayer var0, Blackboard var1, long var2) {
      if (active(var1) && (!CombatTactics.weaponReady(var0) || var1.getBool("ranged.needsReload", false) || CombatTactics.get(var1).withdrawalThreat != null)) {
         cancel(var0, var1, "flank_recovery", var2);
      }
   }

   public static boolean tick(IsoPlayer var0, Blackboard var1, HandWeapon var2, RangedShotSafety.Opportunity var3, long var4) {
      CombatTactics.Context var6 = CombatTactics.get(var1);
      RangedFlanking.State var7 = var6.flank;
      var7.evaluatedAt = var4;
      var7.gate = "active";
      if (var7.stage == RangedFlanking.Stage.EXITING) {
         return exitStairs(var0, var1, var4);
      } else {
         boolean var8 = var6.selected != null && var6.selected.visible;
         boolean var9 = var8
            && var3 != null
            && var3.result == RangedShotSafety.Result.READY
            && !RangedShotSafety.nativeTargetRejected(var0, var6.selected.target);
         if (!active(var1)
            && "flank_opening".equals(var7.reason)
            && var7.revealedAt > 0L
            && !var7.reassessed
            && var4 - var7.revealedAt >= CombatProfile.discipline(var0).commitmentMs
            && var8
            && var4 - var6.selected.visualAt <= 200L
            && var6.selected.target == var7.evidenceTarget
            && var7.weapon == var2
            && var7.order == var1.getOrder()
            && var7.leader == var1.getFollowTarget()
            && var6.position.contact == var6.selected
            && var6.selected.aimingAtObserver
            && !var6.selected.hasOpening(var4)
            && !var6.fire.pending
            && !var0.isPerformingAttackAnimation()
            && var1.getInt("ranged.burstRemaining", 0) == 0) {
            var7.reassessed = RangedPositioning.reconsiderFiringAngle(var0, var1, var4);
         }

         if (active(var1)) {
            if (!retain(var0, var1, var4)) {
               return false;
            }

            if (var7.pushing
               && (
                  var4 - var7.contact.visualAt > 30000L
                     || var4 > var7.contact.alertUntil
                     || !CombatTargetState.isCombatAttackable(var7.contact.target)
                     || CombatSurvival.assess(var0, var1, var4).armedThreats > 1
                     || var6.pressure.blocksExposure(var0, var4)
               )) {
               cancel(var0, var1, "push_conditions_changed", var4);
               return false;
            }

            CombatTactics.Contact var10 = var6.pressure.active(var4) ? var6.pressure.direction : var7.contact;
            boolean var11 = var6.pressure.blocksExposure(var0, var4)
               && RangedPositioning.protection(var0, var10, var0.getX(), var0.getY(), var0.isSneaking()) < 0.3F;
            if (!CombatTactics.weaponReady(var0) || var6.withdrawalThreat != null || var11 || !CombatSurvival.canAdvance(var0, var1, var4)) {
               cancel(var0, var1, "flank_danger", var4);
               return false;
            }

            if (var8 && (var6.selected.target != var7.contact.target || NavGrid.levelOf(var6.selected.z) != NavGrid.levelOf(var7.contact.z))) {
               cancel(var0, var1, "flank_contact_changed", var4);
               return false;
            }

            if (var8 && CombatTactics.distanceSq(var6.selected.x, var6.selected.y, var7.contact.x, var7.contact.y) > 4.0F) {
               if (var7.intent != RangedFlanking.Intent.PUSH || var7.pushing || var7.stage != RangedFlanking.Stage.TRAVELLING) {
                  cancel(var0, var1, "flank_contact_changed", var4);
                  return false;
               }

               var7.intent = RangedFlanking.Intent.ANGLE;
               var7.contact.x = var6.selected.x;
               var7.contact.y = var6.selected.y;
               var7.contact.z = var6.selected.z;
               var7.contact.height = var6.selected.height;
               var7.contact.visualAt = var6.selected.visualAt;
               var7.contact.observedAt = var6.selected.observedAt;
               var7.contact.alertUntil = var6.selected.alertUntil;
            }

            if (var7.pushing && var7.stage != RangedFlanking.Stage.PLANNING && var4 >= var7.validationAt) {
               var7.validationAt = var4 + 200L;
               if (!standable(var0, var1, var7.x, var7.y, var7.z)
                  || var7.sheltered && localProtection(var0, var7.contact, var7.x, var7.y, var7.z, var7.crouch) < 0.3F) {
                  cancel(var0, var1, "push_cover_changed", var4);
                  return false;
               }
            }

            boolean var12 = pressing(var0, var1, var4);
            if (var9
               && !var12
               && (
                  var7.intent == RangedFlanking.Intent.PUSH && !var7.pushing
                     || !var3.exposedThreat
                     || RangedPositioning.protection(var0, var7.contact, var0.getX(), var0.getY(), var0.isSneaking()) >= 0.3F
               )) {
               if (var7.openingAt == 0L) {
                  var7.openingAt = var4;
               }

               if (var4 - var7.openingAt >= 300L) {
                  finish(var0, var1, "flank_opening", var4, false);
                  return false;
               }
            } else {
               var7.openingAt = 0L;
            }

            if (var7.stage != RangedFlanking.Stage.TRAVELLING && (var6.fire.pending || var0.isPerformingAttackAnimation())) {
               return false;
            }

            if (VehicleAccess.hasTimedActions(var0)) {
               NPCMovementUtil.stopMovement(var0, true);
               var7.progressAt = var4;
               return true;
            }
         } else {
            CombatTactics.Contact var21 = var6.selected;
            boolean var24 = var21 != null
               && (
                  var3 != null && (var3.result == RangedShotSafety.Result.OBSTACLE || var3.result == RangedShotSafety.Result.BYSTANDER)
                     || !var8
                        && !RangedCoverGeometry.clear(
                           var0.getCell(), var0.getX(), var0.getY(), var0.getZ() + 0.55F, var21.x, var21.y, var21.z + var21.height, false, var0.getVehicle()
                        )
               );
            if (var24) {
               if (var7.blockedAt == 0L) {
                  var7.blockedAt = var4;
               }
            } else {
               var7.blockedAt = 0L;
            }

            long var26 = CombatProfile.courage(var0).flankDelayMs;
            boolean var14 = sameArea(var0, var7, var21);
            boolean var15 = var21 != null && var21.hasOpening(var4);
            boolean var16 = var21 != null
               && !var8
               && CombatTactics.distanceSq(var0.getX(), var0.getY(), var21.x, var21.y) >= 12.25F
               && (
                  var15
                     || var4 - Math.max(var21.visualAt, var6.fire.confirmedAt) >= var26 * 4L
                        && (
                           !var24
                              || var14
                                 && (
                                    var7.attempts >= 2
                                       || var7.attempts >= 1
                                          && CombatProfile.courage(var0) == CombatProfile.Courage.BOLD
                                          && "flank_no_route".equals(var7.reason)
                                 )
                        )
               );
            boolean var17 = var24 && var4 - var7.blockedAt >= var26 && var4 - var6.fire.confirmedAt >= var26;
            if (var4 < var7.cooldownUntil) {
               var7.gate = "cooldown";
               return false;
            }

            if (var2 == null || !CombatTactics.weaponReady(var0)) {
               var7.gate = "weapon_unready";
               return false;
            }

            if (!CombatSurvival.canAdvance(var0, var1, var4) || var6.withdrawalThreat != null) {
               var7.gate = "survival";
               return false;
            }

            if (var6.position.planning && var6.position.contact != null && !var17 && !var16) {
               var7.gate = "cover_planning";
               return false;
            }

            if (var6.fire.pending) {
               var7.gate = "shot_in_progress";
               return false;
            }

            if (RangedPositioning.hasAction(var1)
               && (
                  var6.position.stage != RangedPositioning.Stage.HOLDING || !var6.position.chosen.shelterOnly && !var6.position.forceReplan && !var17 && !var16
               )) {
               var7.gate = "cover_action";
               return false;
            }

            if (VehicleAccess.hasTimedActions(var0)) {
               var7.gate = "native_action";
               return false;
            }

            if (var1.getOrder() == Blackboard.OrderType.STAY) {
               var7.gate = "stay_order";
               return false;
            }

            if (var6.pressure.blocksExposure(var0, var4)) {
               var7.gate = "incoming_fire";
               return false;
            }

            if (var21 == null
               || !(var21.target instanceof IsoPlayer)
               || !var21.confirmed
               || var4 > var21.alertUntil
               || var21.confidenceAt(var4) < 0.35F
               || var21.visualAt <= 0L) {
               var7.gate = "insufficient_contact";
               return false;
            }

            if (var14 && (var16 ? var7.pushes >= 3 : var7.attempts >= 2)) {
               var7.gate = "evidence_consumed";
               return false;
            }

            if (var16 && (var21.confidenceAt(var4) < 0.55F || var4 - var21.visualAt > 30000L || NavGrid.levelOf(var0) != NavGrid.levelOf(var21.z))) {
               var7.gate = "push_contact_uncertain";
               return false;
            }

            if (var16 && CombatSurvival.assess(var0, var1, var4).armedThreats > 1) {
               var7.gate = "multiple_threats";
               return false;
            }

            int var18 = 0;

            for (CombatTactics.Contact var20 : var6.contacts) {
               if (var20.visible && var20.armed) {
                  var18++;
               }
            }

            if (var18 > 1 || var9 && !var3.exposedThreat) {
               var7.gate = var18 > 1 ? "multiple_threats" : "useful_shot";
               var7.blockedAt = 0L;
               return false;
            }

            boolean var31 = "angles_exhausted".equals(var6.position.reason) || "no_reachable_cover".equals(var6.position.reason);
            if (!var16
               && (!var24 || var4 - var7.blockedAt < var26)
               && (!var31 || !var24)
               && (RangedPositioning.recentFailures(var6.position, var4) < 2 || !var24 && (var3 == null || !var3.exposedThreat))) {
               var7.gate = "no_flank_trigger";
               return false;
            }

            var7.gate = "planning";
            begin(var0, var1, var2, var21, var4, var16);
         }

         if (var7.stage == RangedFlanking.Stage.PLANNING) {
            plan(var0, var1, var4);
            if (var7.stage == RangedFlanking.Stage.PLANNING) {
               NPCMovementUtil.stopRangedMovement(var0);
               CombatLocomotion.watch(var0, var1, var8 ? var6.selected : var7.contact);
               var6.choose(CombatTactics.Action.WAIT, var7.pushing ? "push_planning" : "flank_planning", var4);
               var6.movementOwner = "flank";
               return true;
            }

            if (!active(var1)) {
               return false;
            }
         }

         if (var7.stage == RangedFlanking.Stage.CHECKING) {
            NPCMovementUtil.stopRangedMovement(var0);
            NavSpeedPolicy.forceWalk(var0);
            CombatLocomotion.watch(var0, var1, var8 ? var6.selected : var7.contact);
            if (var7.pushing) {
               CombatLocomotion.request(var0, var1, var7.crouch);
               var0.setSneaking(var7.crouch);
            }

            NPCMovementUtil.enterRangedCombatStance(var0, var2);
            var6.choose(CombatTactics.Action.WAIT, var7.pushing ? "push_checking" : "flank_checking", var4);
            var6.movementOwner = "flank";
            if (var4 < var7.checkUntil) {
               return true;
            } else if (!var8
               && (!var7.pushing || var7.sheltered)
               && var7.pushes < 3
               && var4 - var7.contact.visualAt < 30000L
               && CombatSearch.healthy(var0)
               && CombatTactics.distanceSq(var0.getX(), var0.getY(), var7.contact.x, var7.contact.y) >= 12.25F) {
               long var23 = Math.max(var7.deadline, var4 + 6000L);
               long var29 = var7.startedAt;
               var7.attempts = 1;
               var7.failedSide = 0;
               var7.failedUntil = 0L;
               var7.attemptedCandidates.clear();
               begin(var0, var1, var2, var7.contact, var4, true);
               var7.deadline = var23;
               var7.startedAt = var29;
               return true;
            } else {
               finish(var0, var1, var7.pushing ? "push_checkpoint" : "flank_contact_lost", var4, true);
               return false;
            }
         } else {
            NavPath var22 = (NavPath)var1.get("combatFlank.path");
            if (var22 == null) {
               cancel(var0, var1, "flank_route_blocked", var4);
               return false;
            } else if (!var22.isComplete()
               && (NavGrid.levelOf(var0) != var7.z || !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var7.x, var7.y) <= 0.0025F))) {
               NavPath.Waypoint var25 = var22.getCurrent();
               if (var7.repairing || !segmentPermitted(var0, var1, var7, var0.getX(), var0.getY(), var0.getZ(), var25)) {
                  if (var7.repairing || !recenter(var0, var1, var7, var22)) {
                     int var27 = repair(var0, var1, var7, var22);
                     if (var27 < 0) {
                        cancel(var0, var1, "flank_route_changed", var4);
                        return false;
                     }

                     if (var27 == 0) {
                        NPCMovementUtil.stopRangedMovement(var0);
                        CombatLocomotion.watch(var0, var1, var8 ? var6.selected : var7.contact);
                        var6.choose(CombatTactics.Action.WAIT, "flank_repairing", var4);
                        var6.movementOwner = "flank";
                        return true;
                     }
                  }

                  var22 = var7.route;
                  var25 = var22.getCurrent();
               }

               if (!(CombatTactics.distanceSq(var0.getX(), var0.getY(), var7.progressX, var7.progressY) > 0.04F)
                  && !(Math.abs(var0.getZ() - var7.progressZ) > 0.05F)) {
                  if (var4 - var7.progressAt > 2000L) {
                     cancel(var0, var1, "flank_stalled", var4);
                     return false;
                  }
               } else {
                  var7.progressX = var0.getX();
                  var7.progressY = var0.getY();
                  var7.progressZ = var0.getZ();
                  var7.progressAt = var4;
               }

               boolean var28 = var22.isVerticalTransition(var0.getX(), var0.getY(), NavGrid.levelOf(var0), 0.4F)
                  || var0.getCurrentSquare() != null && var0.getCurrentSquare().HasStairs();
               float var13 = (float)Math.hypot(var7.x - var0.getX(), var7.y - var0.getY());
               boolean var30 = RangedPositioning.travelPosture(var0, var1, var28 ? 0.0F : var13, var7.pushing && var7.crouch && var13 < 1.25F);
               if (!var30) {
                  NPCMovementUtil.enterRangedCombatStance(var0, var2);
               }

               if (var30) {
                  NavSpeedPolicy.combatDestination(var0, var25.x, var25.y);
               } else {
                  NavSpeedPolicy.clearCombatTravel(var0);
               }

               NavMover.followCommitted(var0, var1, "combatFlank", var30);
               var6.choose(CombatTactics.Action.TRAVEL, var7.pushing ? "push_travelling" : "flank_travelling", var4);
               var6.movementOwner = "flank";
               return true;
            } else if (var9) {
               finish(var0, var1, "flank_opening", var4, false);
               return false;
            } else {
               var7.stage = RangedFlanking.Stage.CHECKING;
               var7.reason = var7.pushing ? "push_checking" : "flank_checking";
               var7.checkUntil = var4 + (var7.pushing ? 750L : 2000L);
               NPCMovementUtil.stopRangedMovement(var0);
               var6.position.fastTransit = false;
               return true;
            }
         }
      }
   }

   private static float endurance(IsoPlayer var0) {
      return var0.getStats() == null ? 1.0F : var0.getStats().get(CharacterStat.ENDURANCE);
   }

   private static boolean recenter(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, NavPath var3) {
      if ("corridor_blocked".equals(var2.rejection)
         && var2.routeRepairs < 2
         && var0.getCurrentSquare() != null
         && !var0.getCurrentSquare().HasStairs()
         && !NPCMovementUtil.isClimbing(var0)) {
         int var4 = NavGrid.levelOf(var0);
         NavPath.Waypoint var5 = new NavPath.Waypoint((float)Math.floor(var0.getX()) + 0.5F, (float)Math.floor(var0.getY()) + 0.5F, var4);
         NavPath.Waypoint var6 = var3.getCurrent();
         if (var6.z == var4
            && !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var5.x, var5.y) < 0.01F)
            && segmentPermitted(var0, var1, var2, var0.getX(), var0.getY(), var0.getZ(), var5)
            && segmentPermitted(var0, var1, var2, var5.x, var5.y, var4, var6)) {
            ArrayList var7 = new ArrayList();
            var7.add(var5);
            var7.addAll(var3.getWaypoints().subList(var3.getIndex(), var3.size()));
            var2.route = NavPath.committed(var7);
            var2.routeRepairs++;
            var2.rejection = "";
            var1.set("combatFlank.path", var2.route);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static RangedFlanking.Intent intent(IsoPlayer var0, HandWeapon var1, CombatTactics.Contact var2, long var3) {
      if (!(CombatTactics.healthFraction(var0) < 0.65F) && !(endurance(var0) < 0.4F) && !(RangedWeaponProfile.effectiveRange(var0, var1) < 4.5F)) {
         boolean var5 = var2.hasOpening(var3);
         CombatProfile.Courage var6 = CombatProfile.courage(var0);
         return var6 != CombatProfile.Courage.BOLD
               && (!var5 || var6 != CombatProfile.Courage.BALANCED && !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.x, var2.y) <= 64.0F))
            ? RangedFlanking.Intent.ANGLE
            : RangedFlanking.Intent.PUSH;
      } else {
         return RangedFlanking.Intent.ANGLE;
      }
   }

   private static float pushRange(RangedWeaponProfile var0) {
      return Math.min(var0.far, 4.0F);
   }

   public static boolean pressing(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.peek(var1);
      if (var4 == null) {
         return false;
      } else {
         RangedFlanking.State var5 = var4.flank;
         CombatTactics.Contact var6 = var4.selected;
         return var5.intent == RangedFlanking.Intent.PUSH
            && !var5.pushing
            && var5.stage == RangedFlanking.Stage.TRAVELLING
            && var5.contact != null
            && var5.weapon == var0.getPrimaryHandItem()
            && var1.getOrder() != Blackboard.OrderType.STAY
            && var6 != null
            && var6.visible
            && var2 - var6.visualAt <= 200L
            && var6.target == var5.contact.target
            && var4.opportunity.result == RangedShotSafety.Result.READY
            && !var4.pressure.blocksExposure(var0, var2)
            && var4.withdrawalThreat == null
            && !(CombatTactics.healthFraction(var0) < 0.6F)
            && CombatSurvival.canAdvance(var0, var1, var2)
            && CombatSurvival.assess(var0, var1, var2).armedThreats <= 1
            && !VehicleAccess.hasTimedActions(var0)
            && NavGrid.levelOf(var0) == NavGrid.levelOf(var6.z);
      }
   }

   public static boolean concealedApproach(IsoPlayer var0, Blackboard var1, long var2) {
      if (!pressing(var0, var1, var2)) {
         return false;
      } else {
         CombatTactics.Context var4 = CombatTactics.get(var1);
         return var4.selected.turnedAway
            && !var4.selected.aimingAtObserver
            && !var4.selected.recovering
            && var4.selected.firedAt < var4.flank.startedAt
            && var4.fire.confirmedAt < var4.flank.startedAt
            && !var4.fire.pending
            && CombatTactics.distanceSq(var0.getX(), var0.getY(), var4.selected.x, var4.selected.y) > 20.25F;
      }
   }

   private static boolean sameArea(IsoPlayer var0, RangedFlanking.State var1, CombatTactics.Contact var2) {
      return var2 != null
         && var2.target == var1.evidenceTarget
         && (
            var1.contact == null
               ? var2.visualAt <= var1.consumedEvidence
               : NavGrid.levelOf(var2.z) == NavGrid.levelOf(var1.contact.z)
                  && CombatTactics.distanceSq(var2.x, var2.y, var1.contact.x, var1.contact.y) <= 4.0F
                  && CombatTactics.distanceSq(var0.getX(), var0.getY(), var1.originX, var1.originY) <= 4.0F
         );
   }

   private static void begin(IsoPlayer var0, Blackboard var1, HandWeapon var2, CombatTactics.Contact var3, long var4, boolean var6) {
      CombatTactics.Context var7 = CombatTactics.get(var1);
      RangedFlanking.State var8 = var7.flank;
      boolean var9 = sameArea(var0, var8, var3) || var6 && var8.pushing && var8.stage == RangedFlanking.Stage.CHECKING && var3.target == var8.evidenceTarget;
      RangedFlanking.Intent var10 = var6
         ? RangedFlanking.Intent.PUSH
         : (var9 && var8.attempts > 0 ? RangedFlanking.Intent.ANGLE : intent(var0, var2, var3, var4));
      if (!var9) {
         var8.attempts = var8.failedSide = var8.pushes = 0;
         var8.failedUntil = 0L;
         var8.attemptedCandidates.clear();
      } else if (var6 != var8.pushing
         || var10 != var8.intent
         || NavGrid.levelOf(var0) != NavGrid.levelOf(var8.originZ)
         || CombatTactics.distanceSq(var0.getX(), var0.getY(), var8.originX, var8.originY) > 4.0F) {
         var8.attemptedCandidates.clear();
      }

      var8.evidenceTarget = var3.target;
      var8.consumedEvidence = var3.visualAt;
      var8.pushing = var6;
      var8.intent = var10;
      if (var6) {
         var8.pushes++;
      } else {
         var8.attempts++;
      }

      boolean var11 = var0.isSneaking();
      RangedPositioning.clear(var0, var1);
      CombatLocomotion.request(var0, var1, var11);
      var0.setSneaking(var11);
      NavMover.clear(var1, "threatInvestigate");
      NavMover.clear(var1, "combatFlank");
      var7.position.planning = true;
      var8.stage = RangedFlanking.Stage.PLANNING;
      var8.reason = var6 ? "push_planning" : "flank_planning";
      var8.startedAt = var4;
      var8.deadline = var4 + 20000L;
      var8.revealedAt = 0L;
      var8.reassessed = false;
      var8.contact = new CombatTactics.Contact(var3.target);
      var8.contact.x = var3.x;
      var8.contact.y = var3.y;
      var8.contact.z = var3.z;
      var8.contact.height = var3.height;
      var8.contact.muzzleHeight = var3.muzzleHeight;
      var8.contact.visualAt = var3.visualAt;
      var8.contact.observedAt = var3.observedAt;
      var8.contact.expiresAt = var3.expiresAt;
      var8.contact.alertUntil = var3.alertUntil;
      var8.contact.confirmed = true;
      var8.originX = var8.progressX = var0.getX();
      var8.originY = var8.progressY = var0.getY();
      var8.originZ = var8.progressZ = var0.getZ();
      var8.progressAt = var4;
      var8.order = var1.getOrder();
      var8.leader = var1.getFollowTarget();
      var8.weapon = var2;
      var8.guardX = var1.getGuardX();
      var8.guardY = var1.getGuardY();
      var8.guardZ = var1.getGuardZ();
      var8.generated = var8.searches = var8.evaluated = var8.cursor = var8.routeRepairs = 0;
      var8.side = 0;
      var8.bestScore = 0.0F;
      var8.rejection = "";
      var8.openingAt = var8.validationAt = 0L;
      var8.crouch = var8.sheltered = false;
      var8.candidates.clear();
      var8.pending = var8.best = null;
      var8.route = null;
      var8.search = null;
      var8.repairing = false;
   }

   private static void plan(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      RangedFlanking.State var5 = var4.flank;
      if (!var5.pushing) {
         planFlank(var0, var1, var2);
      } else {
         while (var5.pending != null || RangedPositioning.reserve(var4.position)) {
            long var6 = System.nanoTime();

            try {
               if (var5.generated < 28) {
                  generateCheckpoint(var0, var1, var5, var5.generated++);
                  continue;
               }

               if (var5.pending == null) {
                  if (var5.cursor == 0) {
                     var5.candidates
                        .sort(
                           Comparator.<RangedFlanking.Candidate, Boolean>comparing(var0x -> var0x.protection >= 0.3F)
                              .thenComparingDouble(var0x -> var0x.score)
                              .reversed()
                        );
                  }

                  if (var5.cursor >= var5.candidates.size() || var5.searches >= 8) {
                     commit(var0, var1, var5, var2);
                     return;
                  }

                  var5.pending = var5.candidates.get(var5.cursor++);
               }

               if (!NavMover.reserveSearchSlot(var0)) {
                  return;
               }

               RangedFlanking.Candidate var8 = var5.pending;
               var5.pending = null;
               var5.searches++;
               var5.attemptedCandidates.set(var8.index);
               NavPath var9 = NPCPathfinder.findPath(
                  var0,
                  (int)Math.floor(var0.getX()),
                  (int)Math.floor(var0.getY()),
                  NavGrid.levelOf(var0),
                  (int)Math.floor(var8.x),
                  (int)Math.floor(var8.y),
                  var8.z,
                  600
               );
               if (var9 == null) {
                  var5.rejection = "path_unavailable";
                  continue;
               }

               ArrayList var10 = new ArrayList<>(var9.getWaypoints());
               if (var8.protection < 0.3F) {
                  float var11 = RangedWeaponProfile.effectiveRange(var0, var5.weapon);

                  for (int var12 = 0; var12 < var10.size(); var12++) {
                     NavPath.Waypoint var13 = (NavPath.Waypoint)var10.get(var12);
                     float var14 = CombatTactics.distanceSq(var13.x, var13.y, var5.contact.x, var5.contact.y);
                     if (!(var11 <= 0.0F)
                        && !(var14 < 12.25F)
                        && !(var14 > var11 * var11)
                        && !NavGrid.isStair(NavGrid.getSquare((int)var13.x, (int)var13.y, var13.z))
                        && !(CombatTactics.distanceSq(var13.x, var13.y, var5.originX, var5.originY) < 4.0F)
                        && RangedShotSafety.checkLane(
                              var0,
                              var5.contact.target,
                              var11,
                              var13.x,
                              var13.y,
                              var13.z + 0.55F,
                              var5.contact.x,
                              var5.contact.y,
                              var5.contact.z + var5.contact.height
                           )
                           == RangedShotSafety.Result.READY) {
                        var10 = new ArrayList(var10.subList(0, var12 + 1));
                        var8.x = var13.x;
                        var8.y = var13.y;
                        var8.z = var13.z;
                        var8.protection = localProtection(var0, var5.contact, var8.x, var8.y, var8.z, false);
                        var8.crouch = false;
                        break;
                     }
                  }
               }

               NavPath var20 = NavPath.committed(var10);
               float var21 = routeCost(var0, var1, var5, var20);
               if (!Float.isFinite(var21)) {
                  continue;
               }

               var8.route = var20;
               var8.score = score(var0, var5, var8) - var21;
               if (var5.best == null || var8.score > var5.best.score) {
                  var5.best = var8;
                  var5.bestScore = var8.score;
               }

               if (!(var8.protection >= 0.3F)) {
                  continue;
               }

               commit(var0, var1, var5, var2);
            } finally {
               long var16 = System.nanoTime() - var6;
               var5.planningNanos += var16;
               RangedPositioning.spent(var16);
            }

            return;
         }
      }
   }

   private static int tileCost(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, IsoGridSquare var3) {
      float var4 = var3.getX() + 0.5F;
      float var5 = var3.getY() + 0.5F;
      int var6 = var3.getZ();
      if (Math.abs(var6 - NavGrid.levelOf(var2.originZ)) <= 2
         && !(CombatTactics.distanceSq(var2.originX, var2.originY, var4, var5) > 1600.0F)
         && CombatTactics.permitsPosition(var0, var1, var4, var5, var6)
         && (NavGrid.levelOf(var2.contact.z) != var6 || !(CombatTactics.distanceSq(var4, var5, var2.contact.x, var2.contact.y) < 4.0F))) {
         boolean var7 = RangedCoverGeometry.clear(
            var0.getCell(), var4, var5, var6 + 0.55F, var2.contact.x, var2.contact.y, var2.contact.z + var2.contact.height, false, var0.getVehicle()
         );
         int var8 = var7 ? (CombatProfile.courage(var0) == CombatProfile.Courage.BOLD ? 18 : 40) : 0;
         float var9 = (var2.originX - var2.contact.x) * (var5 - var2.contact.y) - (var2.originY - var2.contact.y) * (var4 - var2.contact.x);
         if (var2.failedUntil > System.currentTimeMillis() && var2.failedSide == (var9 < 0.0F ? -1 : 1)) {
            var8 += 8;
         }

         return var8;
      } else {
         return -1;
      }
   }

   private static boolean firingGoal(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, IsoGridSquare var3) {
      float var4 = var3.getX() + 0.5F;
      float var5 = var3.getY() + 0.5F;
      int var6 = var3.getZ();
      if (!NavGrid.isStair(var3) && standable(var0, var1, var4, var5, var6) && !(CombatTactics.distanceSq(var2.originX, var2.originY, var4, var5) < 4.0F)) {
         float var7 = (float)Math.hypot(var2.originX - var2.contact.x, var2.originY - var2.contact.y);
         float var8 = Math.abs((var2.originX - var2.contact.x) * (var5 - var2.contact.y) - (var2.originY - var2.contact.y) * (var4 - var2.contact.x))
            / Math.max(1.0F, var7);
         if (var8 < 1.5F && var6 == NavGrid.levelOf(var2.originZ)) {
            return false;
         } else {
            RangedWeaponProfile var9 = RangedWeaponProfile.of(var0, var2.weapon);
            float var10 = (float)Math.hypot(var4 - var2.contact.x, var5 - var2.contact.y);
            float var11 = var2.intent == RangedFlanking.Intent.PUSH ? 2.5F : Math.max(3.5F, Math.min(var9.near, var7) * 0.65F);
            float var12 = var2.intent == RangedFlanking.Intent.PUSH ? Math.min(var9.range, pushRange(var9) + 0.5F) : var9.range;
            return !(var10 < var11) && !(var10 > var12) && (var2.intent != RangedFlanking.Intent.PUSH || var6 == NavGrid.levelOf(var2.contact.z))
               ? RangedShotSafety.checkLane(
                     var0, var2.contact.target, var9.range, var4, var5, var6 + 0.55F, var2.contact.x, var2.contact.y, var2.contact.z + var2.contact.height
                  )
                  == RangedShotSafety.Result.READY
               : false;
         }
      } else {
         return false;
      }
   }

   private static void planFlank(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      RangedFlanking.State var5 = var4.flank;
      if (var5.search == null) {
         if (!NavMover.reserveSearchSlot(var0)) {
            return;
         }

         var5.searches++;
         var5.search = new NPCPathfinder.Search(var0, var3 -> firingGoal(var0, var1, var5, var3), var3 -> tileCost(var0, var1, var5, var3), 1800);
      }

      while (!var5.search.complete() && RangedPositioning.reserve(var4.position)) {
         long var6 = System.nanoTime();
         var5.search.advance(4);
         long var8 = System.nanoTime() - var6;
         var5.planningNanos += var8;
         RangedPositioning.spent(var8);
      }

      var5.generated = var5.evaluated = var5.search.expanded();
      if (var5.search.complete()) {
         NavPath var10 = var5.search.path();
         var5.search = null;
         if (var10 != null && Float.isFinite(routeCost(var0, var1, var5, var10))) {
            NavPath.Waypoint var7 = var10.getLast();
            RangedFlanking.Candidate var11 = new RangedFlanking.Candidate();
            var11.x = var7.x;
            var11.y = var7.y;
            var11.z = var7.z;
            var11.route = NavPath.committed(var10.getWaypoints());
            var11.firing = true;
            float var9 = (var5.originX - var5.contact.x) * (var7.y - var5.contact.y) - (var5.originY - var5.contact.y) * (var7.x - var5.contact.x);
            var11.side = var9 < 0.0F ? -1 : 1;
            var11.score = score(var0, var5, var11);
            var5.best = var11;
            var5.bestScore = var11.score;
         }

         if (var5.best == null && var5.rejection.isEmpty()) {
            var5.rejection = "no_reachable_firing_position";
         }

         commit(var0, var1, var5, var2);
      }
   }

   private static int repair(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, NavPath var3) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      if (var2.search == null) {
         if (!"corridor_blocked".equals(var2.rejection)
            || var2.routeRepairs >= 3
            || NPCMovementUtil.isClimbing(var0)
            || var0.getCurrentSquare() == null
            || var0.getCurrentSquare().HasStairs()) {
            return -1;
         }

         if (!NavMover.reserveSearchSlot(var0)) {
            return 0;
         }

         float var5 = var0.getX();
         float var6 = var0.getY();
         int var7 = NavGrid.levelOf(var0);
         var2.routeRepairs++;
         var2.repairing = true;
         var4.position.planning = true;
         var2.search = new NPCPathfinder.Search(
            var0,
            var3x -> {
               for (int var4x = var3.getIndex(); var4x < Math.min(var3.size(), var3.getIndex() + 4); var4x++) {
                  NavPath.Waypoint var5x = var3.getWaypoints().get(var4x);
                  if (var5x.z != var7) {
                     break;
                  }

                  if (var3x.getZ() == var5x.z && var3x.getX() == (int)Math.floor(var5x.x) && var3x.getY() == (int)Math.floor(var5x.y)) {
                     var2.repairJoin = var4x;
                     return true;
                  }

                  if (var4x > var3.getIndex()
                     && NavGrid.requiresInteraction(
                        NavGrid.getSquare((int)var3.getWaypoints().get(var4x - 1).x, (int)var3.getWaypoints().get(var4x - 1).y, var7),
                        NavGrid.getSquare((int)var5x.x, (int)var5x.y, var7)
                     )) {
                     break;
                  }
               }

               return false;
            },
            var6x -> var6x.getZ() == var7 && !(CombatTactics.distanceSq(var5, var6, var6x.getX() + 0.5F, var6x.getY() + 0.5F) > 36.0F)
               ? tileCost(var0, var1, var2, var6x)
               : -1,
            256
         );
      }

      while (!var2.search.complete() && RangedPositioning.reserve(var4.position)) {
         long var9 = System.nanoTime();
         var2.search.advance(4);
         long var12 = System.nanoTime() - var9;
         var2.planningNanos += var12;
         RangedPositioning.spent(var12);
      }

      if (!var2.search.complete()) {
         return 0;
      } else {
         NavPath var10 = var2.search.path();
         var2.search = null;
         var2.repairing = false;
         var4.position.planning = false;
         if (var10 == null) {
            return -1;
         } else {
            ArrayList var11 = new ArrayList<>(var10.getWaypoints());
            var11.addAll(var3.getWaypoints().subList(var2.repairJoin + 1, var3.size()));
            NavPath var13 = NavPath.committed(var11);
            if (!Float.isFinite(routeCost(var0, var1, var2, var13))) {
               return -1;
            } else {
               var2.route = var13;
               var1.set("combatFlank.path", var13);
               var2.rejection = "";
               var2.progressAt = System.currentTimeMillis();
               return 1;
            }
         }
      }
   }

   private static void generateCheckpoint(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, int var3) {
      if (!var2.attemptedCandidates.get(var3)) {
         RangedWeaponProfile var4 = RangedWeaponProfile.of(var0, var2.weapon);
         double var5 = Math.atan2(var2.originY - var2.contact.y, var2.originX - var2.contact.x);
         float var7 = (float)Math.hypot(var2.originX - var2.contact.x, var2.originY - var2.contact.y);
         float var8 = (var7 < 6.0F ? 1.0F : 2.0F) + var3 / 7;
         float var9 = var3 % 7 - 3;
         RangedFlanking.Candidate var10 = new RangedFlanking.Candidate();
         var10.index = var3;
         var10.z = NavGrid.levelOf(var2.originZ);
         var10.x = (float)Math.floor(var2.originX - Math.cos(var5) * var8 - Math.sin(var5) * var9) + 0.5F;
         var10.y = (float)Math.floor(var2.originY - Math.sin(var5) * var8 + Math.cos(var5) * var9) + 0.5F;
         float var11 = (float)Math.hypot(var10.x - var2.contact.x, var10.y - var2.contact.y);
         if (!(var11 < 2.5F)
            && !(var11 > var7 - 0.75F)
            && !(CombatTactics.distanceSq(var10.x, var10.y, var2.originX, var2.originY) < 4.0F)
            && standable(var0, var1, var10.x, var10.y, var10.z)
            && !NavGrid.isStair(NavGrid.getSquare((int)var10.x, (int)var10.y, var10.z))) {
            RangedShotSafety.Result var12 = RangedShotSafety.checkLane(
               var0, var2.contact.target, var4.range, var10.x, var10.y, var10.z + 0.55F, var2.contact.x, var2.contact.y, var2.contact.z + var2.contact.height
            );
            if (var12 == RangedShotSafety.Result.READY || var12 == RangedShotSafety.Result.OBSTACLE || var12 == RangedShotSafety.Result.RANGE) {
               var10.firing = var12 == RangedShotSafety.Result.READY;
               var10.protection = localProtection(var0, var2.contact, var10.x, var10.y, var10.z, false);
               if (var10.protection < 0.3F) {
                  float var13 = localProtection(var0, var2.contact, var10.x, var10.y, var10.z, true);
                  if (var13 > var10.protection) {
                     var10.protection = var13;
                     var10.crouch = true;
                  }
               }

               if (var10.firing || !(var10.protection < 0.3F)) {
                  var10.score = score(var0, var2, var10);
                  var2.evaluated++;
                  var2.candidates.add(var10);
               }
            }
         }
      }
   }

   private static float score(IsoPlayer var0, RangedFlanking.State var1, RangedFlanking.Candidate var2) {
      float var3 = var1.pushing ? var2.protection : RangedPositioning.protection(var0, var1.contact, var2.x, var2.y, var2.z, true);
      float var4 = var3 * (!var1.pushing && var1.intent == RangedFlanking.Intent.PUSH ? 8.0F : 25.0F)
         + (var1.pushing && var3 >= 0.3F ? 40.0F : 20.0F)
         - (float)Math.hypot(var2.x - var1.originX, var2.y - var1.originY)
         - Math.abs(var2.z - NavGrid.levelOf(var1.originZ)) * 2.0F;
      float var5 = (float)Math.hypot(var1.originX - var1.contact.x, var1.originY - var1.contact.y);
      float var6 = (float)Math.hypot(var2.x - var1.contact.x, var2.y - var1.contact.y);
      return var4
         + Math.max(0.0F, var5 - var6) * (var1.pushing ? 4.0F : (var1.intent == RangedFlanking.Intent.PUSH ? 8.0F : 0.0F))
         - (
            !var1.pushing && var1.intent != RangedFlanking.Intent.PUSH
               ? Math.max(0.0F, Math.min(var5, RangedWeaponProfile.of(var0, var1.weapon).near) - var6) * 3.0F
               : 0.0F
         );
   }

   private static float localProtection(IsoPlayer var0, CombatTactics.Contact var1, float var2, float var3, int var4, boolean var5) {
      float var6 = (float)Math.hypot(var1.x - var2, var1.y - var3);
      float var7 = var6 > 0.01F ? Math.min(1.0F, 1.5F / var6) : 1.0F;
      float var8 = 0.0F;

      for (float var12 : var5 ? new float[]{0.25F, 0.4F, 0.5F} : new float[]{0.3F, 0.55F, 0.72F}) {
         RangedCoverGeometry.Hit var13 = RangedCoverGeometry.trace(
            var0.getCell(),
            var2,
            var3,
            var4 + var12,
            var2 + (var1.x - var2) * var7,
            var3 + (var1.y - var3) * var7,
            var4 + var12 + (var1.z + var1.muzzleHeight - var4 - var12) * var7,
            false,
            null
         );
         var8 += var13.unknown ? 0.0F : var13.protection;
      }

      return var8 / 3.0F;
   }

   private static boolean standable(IsoPlayer var0, Blackboard var1, float var2, float var3, int var4) {
      return CombatTactics.permitsPosition(var0, var1, var2, var3, var4)
         && NavGrid.isNavigationFloor(NavGrid.getSquare((int)Math.floor(var2), (int)Math.floor(var3), var4))
         && NavPath.corridorWalkable(var2 - 0.18F, var3, var2 + 0.18F, var3, var4)
         && NavPath.corridorWalkable(var2, var3 - 0.18F, var2, var3 + 0.18F, var4);
   }

   private static float routeCost(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, NavPath var3) {
      float var4 = var0.getX();
      float var5 = var0.getY();
      float var6 = 0.0F;
      float var7 = 0.0F;
      int var8 = NavGrid.levelOf(var0);
      NavPath.Waypoint var9 = var3.getLast();
      float var10 = var2.pushing ? Math.max(8.0F, (float)Math.hypot(var9.x - var4, var9.y - var5) * 1.75F + 2.0F) : 60.0F;

      for (NavPath.Waypoint var12 : var3.getWaypoints()) {
         if (!segmentPermitted(var0, var1, var2, var4, var5, var8, var12)) {
            return Float.POSITIVE_INFINITY;
         }

         float var13 = (float)Math.hypot(var12.x - var4, var12.y - var5) + Math.abs(var12.z - var8) * 2;
         var6 += var13;
         if (var6 > var10) {
            var2.rejection = "route_too_long";
            return Float.POSITIVE_INFINITY;
         }

         int var14 = Math.max(1, (int)Math.ceil(var13 / 2.0F));

         for (int var15 = 1; var15 <= var14; var15++) {
            float var16 = (float)var15 / var14;
            var7 += (
                  1.0F
                     - RangedPositioning.protection(
                        var0, var2.contact, var4 + (var12.x - var4) * var16, var5 + (var12.y - var5) * var16, var8 + (var12.z - var8) * var16, false
                     )
               )
               * var13
               / var14;
         }

         var4 = var12.x;
         var5 = var12.y;
         var8 = var12.z;
      }

      float var17 = var2.pushing
         ? Math.max(2.5F, var6 * (CombatProfile.courage(var0) == CombatProfile.Courage.BOLD ? 0.55F : 0.4F))
         : Math.max(12.0F, var6 * 0.75F);
      if (var7 > var17) {
         var2.rejection = "route_exposed";
         return Float.POSITIVE_INFINITY;
      } else {
         return var6 * 0.35F + var7 * 2.0F;
      }
   }

   private static boolean segmentPermitted(
      IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, float var3, float var4, float var5, NavPath.Waypoint var6
   ) {
      return segmentPermitted(var0, var1, var2.contact, var2.originX, var2.originY, var3, var4, var5, var6);
   }

   static boolean segmentPermitted(
      IsoPlayer var0, Blackboard var1, CombatTactics.Contact var2, float var3, float var4, float var5, float var6, float var7, NavPath.Waypoint var8
   ) {
      int var9 = NavGrid.levelOf(var7);
      if (var9 == var8.z && !CombatSurvival.safeSegment(var0, var1, var5, var6, var8.x, var8.y, System.currentTimeMillis())) {
         return rejectSegment(var1, "close_zombie");
      } else {
         float var10 = (float)Math.hypot(var8.x - var5, var8.y - var6);
         IsoGridSquare var11 = NavGrid.getSquare((int)Math.floor(var5), (int)Math.floor(var6), var9);
         IsoGridSquare var12 = NavGrid.getSquare((int)Math.floor(var8.x), (int)Math.floor(var8.y), var8.z);
         boolean var13 = var11 != null
            && var11.HasStairs()
            && (same(var12, NavGrid.stairUpperLanding(var11)) || same(var12, NavGrid.stairBottomApproach(var11)));
         if (var9 != var8.z) {
            IsoGridSquare var14 = NavGrid.getSquare((int)Math.floor(var5), (int)Math.floor(var6), var9);
            IsoGridSquare var15 = NavGrid.getSquare((int)Math.floor(var8.x), (int)Math.floor(var8.y), var8.z);
            IsoGridSquare var16 = NavGrid.stairLandingAbove(var14);
            IsoGridSquare var17 = NavGrid.stairApproachBelow(var14);
            if (var14 != null && var14.HasStairs()) {
               var16 = NavGrid.stairUpperLanding(var14);
               var17 = NavGrid.stairBottomApproach(var14);
            }

            if (!same(var15, var16) && !same(var15, var17)) {
               return rejectSegment(var1, "stair_transition");
            }
         } else if (!var13
            && var10 > 0.02F
            && !NavPath.corridorWalkable(var5, var6, var8.x, var8.y, var9)
            && !NavPath.canTraverseInteraction(var0, var11, var12)) {
            return rejectSegment(var1, "corridor_blocked");
         }

         int var22 = Math.max(1, (int)Math.ceil(var10 * 4.0F));
         float var23 = Math.min(2.0F, (float)Math.hypot(var3 - var2.x, var4 - var2.y) - 0.5F);

         for (int var24 = 0; var24 <= var22; var24++) {
            float var25 = (float)var24 / var22;
            float var18 = var5 + (var8.x - var5) * var25;
            float var19 = var6 + (var8.y - var6) * var25;
            int var20 = var24 == var22 ? var8.z : var9;
            if (!CombatTactics.permitsPosition(var0, var1, var18, var19, var20)) {
               return rejectSegment(var1, "order_boundary");
            }

            float var21 = (var7 + (var8.z - var7) * var25 - var2.z) * 3.0F;
            if (var23 > 0.0F && CombatTactics.distanceSq(var18, var19, var2.x, var2.y) + var21 * var21 < var23 * var23) {
               return rejectSegment(var1, "enemy_clearance");
            }
         }

         return true;
      }
   }

   private static boolean rejectSegment(Blackboard var0, String var1) {
      CombatTactics.get(var0).flank.rejection = var1;
      return false;
   }

   private static boolean same(IsoGridSquare var0, IsoGridSquare var1) {
      return var0 != null && var1 != null && var0.getX() == var1.getX() && var0.getY() == var1.getY() && var0.getZ() == var1.getZ();
   }

   private static void commit(IsoPlayer var0, Blackboard var1, RangedFlanking.State var2, long var3) {
      if (var2.best == null) {
         cancel(var0, var1, var2.pushing ? "push_no_route" : "flank_no_route", var3);
      } else {
         RangedFlanking.Candidate var5 = var2.best;
         var2.x = var5.x;
         var2.y = var5.y;
         var2.z = var5.z;
         var2.side = var5.side;
         var2.route = var5.route;
         var2.crouch = var5.crouch;
         var2.sheltered = var2.pushing && var5.protection >= 0.3F;
         var2.validationAt = var3;
         var2.stage = RangedFlanking.Stage.TRAVELLING;
         var2.reason = var2.pushing ? "push_travelling" : "flank_travelling";
         var2.rejection = "";
         var2.progressAt = var3;
         if (!var2.pushing) {
            float var6 = 0.0F;
            float var7 = var0.getX();
            float var8 = var0.getY();

            for (NavPath.Waypoint var10 : var2.route.getWaypoints()) {
               var6 = (float)(var6 + Math.hypot(var10.x - var7, var10.y - var8));
               var7 = var10.x;
               var8 = var10.y;
            }

            var2.deadline = var3 + Math.min(40000L, Math.max(20000L, (long)(var6 / 1.5F * 1000.0F) + 3000L));
         }

         CombatTactics.get(var1).position.planning = false;
         var1.set("combatFlank.path", var2.route);
         var1.set("combatFlank.lastTargetX", var2.x);
         var1.set("combatFlank.lastTargetY", var2.y);
         var1.set("combatFlank.lastTargetZ", var2.z);
      }
   }

   public static void cancel(IsoPlayer var0, Blackboard var1, String var2, long var3) {
      if (active(var1)) {
         RangedFlanking.State var5 = CombatTactics.get(var1).flank;
         if (var5.stage != RangedFlanking.Stage.EXITING) {
            IsoGridSquare var6 = var0.getCurrentSquare();
            NavPath.Waypoint var7 = var5.route != null ? var5.route.getCurrent() : null;
            if (CombatTactics.autonomous(var0) && var6 != null && var6.HasStairs() && var7 != null && Math.abs(var0.getZ() - Math.round(var0.getZ())) > 0.01F) {
               IsoGridSquare var8 = var7.z > var0.getZ() ? NavGrid.stairUpperLanding(var6) : NavGrid.stairBottomApproach(var6);
               if (var8 != null && NavGrid.isWalkable(var8)) {
                  var5.x = var8.getX() + 0.5F;
                  var5.y = var8.getY() + 0.5F;
                  var5.z = var8.getZ();
                  var5.route = NavPath.committed(List.of(new NavPath.Waypoint(var5.x, var5.y, var5.z)));
                  var5.stage = RangedFlanking.Stage.EXITING;
                  var5.reason = var2;
                  var5.deadline = var3 + 6000L;
                  RangedPositioning.clear(var0, var1);
                  NavMover.clear(var1, "combatFlank");
                  var1.set("combatFlank.path", var5.route);
                  return;
               }
            }

            finish(var0, var1, var2, var3, true);
         }
      }
   }

   public static boolean exitStairs(IsoPlayer var0, Blackboard var1, long var2) {
      RangedFlanking.State var4 = CombatTactics.get(var1).flank;
      if (var4.stage != RangedFlanking.Stage.EXITING) {
         return false;
      } else if (VehicleAccess.hasTimedActions(var0)) {
         NPCMovementUtil.stopMovement(var0, true);
         var4.deadline = var2 + 6000L;
         return true;
      } else if (var2 < var4.deadline
         && (!(Math.abs(var0.getZ() - var4.z) < 0.01F) || !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var4.x, var4.y) < 0.16F))) {
         NavMover.followCommitted(var0, var1, "combatFlank", false);
         NavSpeedPolicy.forceWalk(var0);
         CombatTactics.get(var1).choose(CombatTactics.Action.TRAVEL, "flank_stair_exit", var2);
         CombatTactics.get(var1).movementOwner = "flank";
         return true;
      } else {
         finish(var0, var1, var4.reason, var2, true);
         return true;
      }
   }

   public static void onShot(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.get(var1);
      if ((active(var1) || "flank_opening".equals(var4.flank.reason))
         && var4.flank.revealedAt == 0L
         && var4.selected != null
         && var4.selected.target == var4.flank.evidenceTarget
         && var4.flank.weapon == var0.getPrimaryHandItem()) {
         var4.flank.revealedAt = var2;
      }

      if (active(var1)
         && var4.flank.stage != RangedFlanking.Stage.EXITING
         && var4.selected != null
         && var4.selected.visible
         && var4.opportunity.result == RangedShotSafety.Result.READY
         && !pressing(var0, var1, var2)) {
         finish(var0, var1, "flank_opening", var2, false);
      }
   }

   private static void finish(IsoPlayer var0, Blackboard var1, String var2, long var3, boolean var5) {
      CombatTactics.Context var6 = CombatTactics.get(var1);
      RangedFlanking.State var7 = var6.flank;
      if (var5 && var6.search.evidence != null && var6.search.evidence.target == var7.evidenceTarget) {
         var6.search.resumeAt = var3;
      }

      if (!var5) {
         var7.attempts = 2;
         var7.pushes = 3;
      }

      if ("push_checkpoint".equals(var2)) {
         var7.attempts = 1;
         var7.failedSide = 0;
         var7.failedUntil = 0L;
         var7.attemptedCandidates.clear();
      }

      if (var5 && var7.side != 0) {
         var7.failedSide = var7.side;
         var7.failedUntil = var3 + 4000L + 20000L;
      }

      long var8 = "push_checkpoint".equals(var2)
         ? 750L
         : ("flank_no_route".equals(var2) && var7.attempts >= 2 ? CombatProfile.courage(var0).coverHoldMs : 4000L);
      var7.stage = RangedFlanking.Stage.COOLDOWN;
      var7.reason = var2;
      var7.cooldownUntil = var3 + var8;
      var7.blockedAt = var7.openingAt = 0L;
      var7.candidates.clear();
      var7.pending = var7.best = null;
      var7.route = null;
      var7.search = null;
      var7.repairing = false;
      boolean var10 = var0.isSneaking();
      RangedPositioning.clear(var0, var1);
      NavMover.clear(var1, "combatFlank");
      NPCMovementUtil.stopRangedMovement(var0);
      if (!var5) {
         var0.setSneaking(var10);
      }

      if (!var5) {
         RangedPositioning.holdFiringAngle(var0, var1, var7.weapon, var3);
      }
   }

   public static void clear(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      if (var2 != null) {
         if (active(var1)) {
            RangedPositioning.clear(var0, var1);
            if (var0 != null) {
               NPCMovementUtil.stopMovement(var0);
            }
         }

         NavMover.clear(var1, "combatFlank");
         var2.flank.reset();
      }
   }

   private static final class Candidate {
      float x;
      float y;
      float score;
      float protection;
      int z;
      int side;
      int index;
      boolean firing;
      boolean crouch;
      NavPath route;
   }

   public static enum Intent {
      ANGLE,
      PUSH;
   }

   public static enum Stage {
      NONE,
      PLANNING,
      TRAVELLING,
      CHECKING,
      EXITING,
      COOLDOWN;
   }

   public static final class State {
      public RangedFlanking.Stage stage = RangedFlanking.Stage.NONE;
      public RangedFlanking.Intent intent = RangedFlanking.Intent.ANGLE;
      public String reason = "idle";
      public String rejection = "";
      public String gate = "not_evaluated";
      public long evaluatedAt;
      public float bestScore;
      public CombatTactics.Contact contact;
      public NavPath route;
      public float x;
      public float y;
      public float originX;
      public float originY;
      public float originZ;
      public float progressX;
      public float progressY;
      public float progressZ;
      public int z;
      public int side;
      public int generated;
      public int searches;
      public int evaluated;
      public long startedAt;
      public long deadline;
      public long checkUntil;
      public long cooldownUntil;
      public long blockedAt;
      public long openingAt;
      public long progressAt;
      public long consumedEvidence;
      public long failedUntil;
      public long planningNanos;
      public long validationAt;
      public long revealedAt;
      public int failedSide;
      public int attempts;
      public int pushes;
      public int routeRepairs;
      public boolean pushing;
      public boolean crouch;
      public boolean sheltered;
      public boolean reassessed;
      public IsoMovingObject evidenceTarget;
      public IsoMovingObject leader;
      public HandWeapon weapon;
      Blackboard.OrderType order;
      float guardX;
      float guardY;
      float guardZ;
      final ArrayList<RangedFlanking.Candidate> candidates = new ArrayList<>();
      final BitSet attemptedCandidates = new BitSet(28);
      RangedFlanking.Candidate pending;
      RangedFlanking.Candidate best;
      NPCPathfinder.Search search;
      boolean repairing;
      int repairJoin;
      int cursor;

      public void reset() {
         this.stage = RangedFlanking.Stage.NONE;
         this.intent = RangedFlanking.Intent.ANGLE;
         this.reason = "idle";
         this.rejection = "";
         this.gate = "not_evaluated";
         this.evaluatedAt = 0L;
         this.bestScore = 0.0F;
         this.contact = null;
         this.route = null;
         this.weapon = null;
         this.candidates.clear();
         this.attemptedCandidates.clear();
         this.pending = this.best = null;
         this.search = null;
         this.repairing = false;
         this.startedAt = this.deadline = this.checkUntil = this.cooldownUntil = this.blockedAt = this.openingAt = this.progressAt = 0L;
         this.consumedEvidence = this.failedUntil = this.planningNanos = this.validationAt = 0L;
         this.evidenceTarget = this.leader = null;
         this.revealedAt = 0L;
         this.reassessed = false;
         this.generated = this.searches = this.evaluated = this.cursor = this.failedSide = this.side = this.attempts = this.pushes = this.routeRepairs = 0;
         this.pushing = this.crouch = this.sheltered = false;
      }
   }
}
