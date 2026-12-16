package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.core.SelfCareCoordinator;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;

public final class CombatSearch {
   private CombatSearch() {
   }

   public static boolean healthy(IsoPlayer var0) {
      return CombatTactics.healthFraction(var0) > Math.max(0.25F, CombatProfile.courage(var0).exposedHealth)
         && !SelfCareCoordinator.hasUntreatedBleeding(var0)
         && (var0.getStats() == null || var0.getStats().get(CharacterStat.ENDURANCE) >= 0.3F && var0.getStats().get(CharacterStat.FATIGUE) < 0.75F);
   }

   public static BehaviorNode.State tick(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      if (var2 != null && !var1.has("bestTarget") && CombatTactics.autonomous(var0) && !CombatTactics.hasResponse(var1)) {
         var2.fireBlock = "no_visible_target";
         if (RangedCombatNode.suspendForNativeReaction(var0, var1)) {
            return BehaviorNode.State.RUNNING;
         } else {
            long var3 = System.currentTimeMillis();
            CombatSearch.State var5 = var2.search;
            CombatTactics.Contact var6 = var2.searchContact;
            if (var6 == null) {
               for (CombatTactics.Contact var8 : var2.contacts) {
                  if (var3 < var8.alertUntil && (var6 == null || var8.observedAt > var6.observedAt)) {
                     var6 = var8;
                  }
               }
            }

            if (var6 == null) {
               return BehaviorNode.State.FAILURE;
            } else if (var2.searchContact == null
               && var6.observedAt <= var6.consumedAt
               && var1.getOrder() != Blackboard.OrderType.STAY
               && var2.withdrawalThreat == null
               && CombatTactics.weaponReady(var0)
               && !VehicleAccess.hasTimedActions(var0)
               && !RangedFlanking.active(var1)
               && var3 >= var2.flank.cooldownUntil) {
               if (!"complete".equals(var5.stage)) {
                  CombatStance.disengage(var0, var1);
               }

               var5.stage = "complete";
               var1.set("inCombat", false);
               var2.choose(CombatTactics.Action.WAIT, "search_complete", var3);
               var2.movementOwner = "none";
               return BehaviorNode.State.FAILURE;
            } else {
               if (var5.order != var1.getOrder()
                  || var5.leader != var1.getFollowTarget()
                  || var5.guardX != var1.getGuardX()
                  || var5.guardY != var1.getGuardY()
                  || var5.guardZ != var1.getGuardZ()) {
                  NavMover.clear(var1, "threatInvestigate");
                  var5.cancelRoute();
                  var5.nextPlan = 0L;
                  var5.order = var1.getOrder();
                  var5.leader = var1.getFollowTarget();
                  var5.guardX = var1.getGuardX();
                  var5.guardY = var1.getGuardY();
                  var5.guardZ = var1.getGuardZ();
               }

               var0.setInitiateAttack(false);
               var0.setDoShove(false);
               if (var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged()) {
                  HandWeapon var16 = (HandWeapon)var0.getPrimaryHandItem();
                  if (WeaponRecovery.tick(var0, var1, var16)) {
                     return BehaviorNode.State.RUNNING;
                  }

                  if (CombatTactics.weaponReady(var0)) {
                     NPCMovementUtil.enterRangedCombatStance(var0, var16);
                  }

                  if (var3 - var6.observedAt >= 750L && RangedFlanking.tick(var0, var1, var16, null, var3)) {
                     return BehaviorNode.State.RUNNING;
                  }
               }

               CombatLocomotion.watch(var0, var1, var6);
               if (var2.searchContact != null && var3 >= var2.searchDeadline) {
                  CombatTactics.finishSearch(var0, var1, var2);
               }

               boolean var17 = var2.searchContact == null
                  || var2.searchMode == CombatTactics.SearchMode.HOLD
                  || !CombatSurvival.canAdvance(var0, var1, var3)
                  || var3 - var6.observedAt < 750L;
               if (var17) {
                  NavMover.clear(var1, "threatInvestigate");
                  var5.cancelRoute();
                  NPCMovementUtil.stopMovement(var0);
                  var5.stage = var2.searchContact == null ? "alert" : "watch";
                  var2.choose(CombatTactics.Action.WAIT, var2.searchContact == null ? "alert_watch" : "watch_last_angle", var3);
                  var2.movementOwner = "watch";
                  return BehaviorNode.State.RUNNING;
               } else {
                  if (var5.route != null) {
                     if (!CombatTactics.permitsPosition(var0, var1, var5.x, var5.y, var5.z)) {
                        return reject(var0, var1, var2, "order_boundary", var3);
                     }

                     if (NavGrid.levelOf(var0) != var5.z || !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var5.x, var5.y) < 0.25F)) {
                        if (CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.progressX, var2.progressY) > 0.16F) {
                           var2.progressX = var0.getX();
                           var2.progressY = var0.getY();
                           var2.progressAt = var3;
                        } else if (var3 - var2.progressAt >= 1600L || var1.get("threatInvestigate.path") == null) {
                           return reject(var0, var1, var2, "route_blocked", var3);
                        }

                        var5.stage = "search";
                        var2.choose(CombatTactics.Action.TRAVEL, "search_viewpoint", var3);
                        var2.movementOwner = "search";
                        NavMover.followCommitted(
                           var0,
                           var1,
                           "threatInvestigate",
                           RangedPositioning.travelPosture(var0, var1, (float)Math.hypot(var5.x - var0.getX(), var5.y - var0.getY()), false)
                        );
                        return BehaviorNode.State.RUNNING;
                     }

                     NavMover.clear(var1, "threatInvestigate");
                     NPCMovementUtil.stopMovement(var0);
                     var5.stage = "check";
                     var2.choose(CombatTactics.Action.WAIT, "check_viewpoint", var3);
                     if (var0.getDotWithForwardDirection(var6.x, var6.y) < 0.85F) {
                        return BehaviorNode.State.RUNNING;
                     }

                     if (var5.checkUntil == 0L) {
                        var5.checkUntil = var3 + 1000L;
                     }

                     markSeen(var0, var6, var5, var3);
                     if (var3 < var5.checkUntil) {
                        return BehaviorNode.State.RUNNING;
                     }

                     var5.visited.add(key(var5.x, var5.y, var5.z));
                     var5.cancelRoute();
                     var5.nextPlan = var3 + 500L;
                  }

                  NPCMovementUtil.stopMovement(var0);
                  if (var3 < var5.nextPlan) {
                     return BehaviorNode.State.RUNNING;
                  } else {
                     var5.stage = "plan";
                     var2.position.planning = true;
                     if (var5.generated == 0 && var5.seen == 0) {
                        var5.uncertainty = Math.max(1.0F, Math.min(3.0F, var6.uncertaintyAt(var3)));
                     }

                     long var18 = System.nanoTime();

                     try {
                        while (var5.generated >= 24 || RangedPositioning.reserve(var2.position)) {
                           if (var5.generated < 24) {
                              candidate(var0, var1, var2, var6, var5.generated++, var3);
                           } else {
                              if (var5.cursor == 0) {
                                 var5.candidates.sort(Comparator.<float[]>comparingDouble(var0x -> var0x[3]).reversed());
                              }

                              if (var5.cursor < var5.candidates.size() && var5.attempts < 6) {
                                 if (NavMover.reserveSearchSlot(var0)) {
                                    float[] var20 = var5.candidates.get(var5.cursor++);
                                    var5.attempts++;
                                    NavPath var11 = NPCPathfinder.findPath(
                                       var0,
                                       (int)Math.floor(var0.getX()),
                                       (int)Math.floor(var0.getY()),
                                       NavGrid.levelOf(var0),
                                       (int)var20[0],
                                       (int)var20[1],
                                       (int)var20[2],
                                       NavGrid.levelOf(var0) == (int)var20[2] ? 600 : 1800
                                    );
                                    if (var11 == null || !validRoute(var0, var1, var6, var11)) {
                                       var5.visited.add(key(var20[0], var20[1], (int)var20[2]));
                                       var5.rejection = "route_unsafe_or_detour";
                                       continue;
                                    }

                                    var5.x = var20[0];
                                    var5.y = var20[1];
                                    var5.z = (int)var20[2];
                                    var5.route = NavPath.committed(var11.getWaypoints());
                                    var2.searchX = var5.x;
                                    var2.searchY = var5.y;
                                    var2.searchZ = var5.z;
                                    var2.progressAt = var3;
                                    var2.progressX = var0.getX();
                                    var2.progressY = var0.getY();
                                    var1.set("threatInvestigate.path", var5.route);
                                    var2.position.planning = false;
                                    return BehaviorNode.State.RUNNING;
                                 }

                                 return BehaviorNode.State.RUNNING;
                              }

                              var5.rejection = "no_useful_viewpoint";
                              var2.position.planning = false;
                              CombatTactics.finishSearch(var0, var1, var2);
                              return BehaviorNode.State.SUCCESS;
                           }
                        }
                     } finally {
                        RangedPositioning.spent(System.nanoTime() - var18);
                     }

                     return BehaviorNode.State.RUNNING;
                  }
               }
            }
         }
      } else {
         return BehaviorNode.State.FAILURE;
      }
   }

   private static BehaviorNode.State reject(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2, String var3, long var4) {
      CombatSearch.State var6 = var2.search;
      var6.visited.add(key(var6.x, var6.y, var6.z));
      var6.rejection = var3;
      var6.cancelRoute();
      var6.nextPlan = var4 + 500L;
      NavMover.clear(var1, "threatInvestigate");
      NPCMovementUtil.stopMovement(var0);
      return BehaviorNode.State.RUNNING;
   }

   private static String key(float var0, float var1, int var2) {
      return (int)Math.floor(var0) + ":" + (int)Math.floor(var1) + ":" + var2;
   }

   private static void candidate(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2, CombatTactics.Contact var3, int var4, long var5) {
      CombatSearch.State var7 = var2.search;
      double var8 = var4 % 8 * Math.PI / 4.0;
      float var10 = 2 + var4 / 8 * 2;
      float var11 = (float)Math.floor(var3.x + Math.cos(var8) * var10) + 0.5F;
      float var12 = (float)Math.floor(var3.y + Math.sin(var8) * var10) + 0.5F;
      int var13 = NavGrid.levelOf(var3.z);
      float var14 = Math.min(2.0F, (float)Math.hypot(var0.getX() - var3.x, var0.getY() - var3.y) - 0.5F);
      float var15 = (var13 - var3.z) * 3.0F;
      if (!(var14 > 0.0F) || !(CombatTactics.distanceSq(var11, var12, var3.x, var3.y) + var15 * var15 < var14 * var14)) {
         if (!var7.visited.contains(key(var11, var12, var13))
            && CombatTactics.permitsPosition(var0, var1, var11, var12, var13)
            && NavGrid.isNavigationFloor(NavGrid.getSquare((int)var11, (int)var12, var13))
            && NavPath.corridorWalkable(var11 - 0.18F, var12, var11 + 0.18F, var12, var13)
            && NavPath.corridorWalkable(var11, var12 - 0.18F, var11, var12 + 0.18F, var13)) {
            int var16 = 0;

            for (int var17 = 0; var17 < 9; var17++) {
               if ((var7.seen & 1 << var17) == 0) {
                  float var18 = var3.x + (var17 % 3 - 1) * var7.uncertainty;
                  float var19 = var3.y + (var17 / 3 - 1) * var7.uncertainty;
                  if (RangedCoverGeometry.clear(var0.getCell(), var11, var12, var13 + 0.7F, var18, var19, var3.z + Math.min(0.35F, var3.height), true, null)) {
                     var16++;
                  }
               }
            }

            if (var16 != 0) {
               float var20 = RangedPositioning.protection(var0, var3, var11, var12, var13, true);
               float var21 = var16 * 4
                  + var20 * 8.0F
                  - (float)Math.hypot(var11 - var0.getX(), var12 - var0.getY())
                  + ((var11 - var3.x) * var3.directionX + (var12 - var3.y) * var3.directionY) * 0.5F;
               var7.candidates.add(new float[]{var11, var12, var13, var21});
            }
         }
      }
   }

   private static void markSeen(IsoPlayer var0, CombatTactics.Contact var1, CombatSearch.State var2, long var3) {
      for (int var5 = 0; var5 < 9; var5++) {
         float var6 = var1.x + (var5 % 3 - 1) * var2.uncertainty;
         float var7 = var1.y + (var5 / 3 - 1) * var2.uncertainty;
         if (var0.getDotWithForwardDirection(var6, var7) >= TargetSelector.visionDot(var0, CombatTactics.blackboard(var0))
            && RangedCoverGeometry.clear(
               var0.getCell(), var0.getX(), var0.getY(), var0.getZ() + 0.7F, var6, var7, var1.z + Math.min(0.35F, var1.height), true, null
            )) {
            var2.seen |= 1 << var5;
         }
      }
   }

   public static boolean validRoute(IsoPlayer var0, Blackboard var1, CombatTactics.Contact var2, NavPath var3) {
      float var4 = var0.getX();
      float var5 = var0.getY();
      float var6 = 0.0F;
      float var7 = 0.0F;
      int var8 = NavGrid.levelOf(var0);
      NavPath.Waypoint var9 = var3.getLast();
      if (var9 == null) {
         return false;
      } else {
         float var10 = (float)Math.hypot(var9.x - var4, var9.y - var5) + Math.abs(var9.z - var8) * 2;

         for (NavPath.Waypoint var12 : var3.getWaypoints()) {
            if (!RangedFlanking.segmentPermitted(var0, var1, var2, var0.getX(), var0.getY(), var4, var5, var8, var12)) {
               return false;
            }

            float var13 = (float)Math.hypot(var12.x - var4, var12.y - var5) + Math.abs(var12.z - var8) * 2;
            var6 += var13;
            if (var6 > Math.min(24.0F, var10 * 1.75F + 3.0F)) {
               return false;
            }

            int var14 = Math.max(1, (int)Math.ceil(var13));

            for (int var15 = 1; var15 <= var14; var15++) {
               float var16 = (float)var15 / var14;
               float var17 = var4 + (var12.x - var4) * var16;
               float var18 = var5 + (var12.y - var5) * var16;
               if (var2.armed && RangedPositioning.protection(var0, var2, var17, var18, var8 + (var12.z - var8) * var16, false) < 0.3F) {
                  var7 += var13 / var14;
               }
            }

            var4 = var12.x;
            var5 = var12.y;
            var8 = var12.z;
         }

         return var7 <= Math.max(3.0F, var6 * 0.4F);
      }
   }

   public static final class State {
      public String stage = "watch";
      public String rejection = "";
      public long nextPlan;
      public long checkUntil;
      public long resumeAt;
      public int generated;
      public int attempts;
      public int cursor;
      public int seen;
      public float x;
      public float y;
      public float uncertainty;
      public int z;
      public NavPath route;
      CombatTactics.Contact evidence;
      float evidenceX;
      float evidenceY;
      float evidenceZ;
      long evidenceAt;
      final ArrayList<float[]> candidates = new ArrayList<>();
      final HashSet<String> visited = new HashSet<>();
      Blackboard.OrderType order;
      Object leader;
      float guardX;
      float guardY;
      float guardZ;

      public void cancelRoute() {
         this.route = null;
         this.candidates.clear();
         this.generated = this.attempts = this.cursor = 0;
         this.checkUntil = 0L;
      }

      public void interrupt() {
         this.cancelRoute();
      }

      public void reset() {
         this.cancelRoute();
         this.stage = "watch";
         this.rejection = "";
         this.nextPlan = this.resumeAt = 0L;
         this.seen = 0;
         this.visited.clear();
         this.order = null;
         this.leader = null;
         this.evidence = null;
         this.evidenceAt = 0L;
      }
   }
}
