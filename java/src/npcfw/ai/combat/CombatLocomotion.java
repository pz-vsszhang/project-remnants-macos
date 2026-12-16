package npcfw.ai.combat;

import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.core.NPCBootstrap;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import org.json.JSONObject;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.Vector2;

public final class CombatLocomotion {
   private CombatLocomotion() {
   }

   public static void update(IsoPlayer var0, Blackboard var1) {
      CombatLocomotion.State var2 = CombatTactics.get(var1).locomotion;
      if (var2.order != null && (var2.order != var1.getOrder() || var2.leader != var1.getFollowTarget() || var2.weapon != var0.getPrimaryHandItem())) {
         clear(var0, var1);
      }

      var2.order = var1.getOrder();
      var2.leader = var1.getFollowTarget();
      var2.weapon = var0.getPrimaryHandItem();
   }

   public static boolean owns(Blackboard var0, String var1) {
      return CombatTactics.peek(var0) != null
         && ("rangedPosition".equals(var1) || "combatFlank".equals(var1) || "threatInvestigate".equals(var1) || "combatRecovery".equals(var1));
   }

   private static CombatTactics.Contact focus(CombatTactics.Context var0, long var1) {
      if (var0.selected != null && var0.selected.visible && var1 <= var0.selected.expiresAt) {
         return var0.selected;
      } else if (var0.pressure.active(var1)) {
         return var0.pressure.direction;
      } else if (var0.searchContact != null && var1 <= var0.searchContact.alertUntil) {
         return var0.searchContact;
      } else if (var0.flank.contact != null && var1 <= var0.flank.contact.expiresAt) {
         return var0.flank.contact;
      } else {
         return var0.selected != null && var1 <= var0.selected.alertUntil ? var0.selected : null;
      }
   }

   private static boolean escape(Blackboard var0, CombatTactics.Context var1, long var2) {
      return var1.pressure.urgent(var2)
         || var1.withdrawalThreat != null
         || var0.getInt("ranged.positionIntent", 0) < 0
         || var1.position.stage == RangedPositioning.Stage.RETURNING;
   }

   public static void request(IsoPlayer var0, Blackboard var1, boolean var2) {
      update(var0, var1);
      CombatLocomotion.State var3 = CombatTactics.get(var1).locomotion;
      if (!var3.ownsPosture) {
         var3.priorSneaking = var0.isSneaking();
         var3.ownsPosture = true;
      }

      var3.crouch = var2;
   }

   public static Vector2 approachDirection(IsoPlayer var0, Blackboard var1, String var2, NavPath var3) {
      if (owns(var1, var2) && var3 != null && !var3.isComplete()) {
         NavPath.Waypoint var4 = var3.getCurrent();
         Vector2 var5 = new Vector2(var4.x - var0.getX(), var4.y - var0.getY());
         if (var5.getLengthSquared() < 0.04F) {
            return null;
         } else {
            var5.normalize();
            inspect(var0, var1, var5, var4.x, var4.y, var3);
            CombatLocomotion.State var6 = CombatTactics.get(var1).locomotion;
            return var6.corner && var4.z == NavGrid.levelOf(var0) ? var5 : null;
         }
      } else {
         return null;
      }
   }

   private static boolean clear(IsoPlayer var0, CombatLocomotion.State var1, float var2, float var3, float var4, float var5) {
      var1.probes++;
      return RangedCoverGeometry.clear(var0.getCell(), var2, var3, var0.getZ() + 0.7F, var4, var5, var0.getZ() + 0.7F, true, null);
   }

   private static void inspect(IsoPlayer var0, Blackboard var1, Vector2 var2, float var3, float var4, NavPath var5) {
      CombatTactics.Context var6 = CombatTactics.get(var1);
      CombatLocomotion.State var7 = var6.locomotion;
      long var8 = System.currentTimeMillis();
      CombatTactics.Contact var10 = focus(var6, var8);
      if (NavGrid.isStair(var0.getCurrentSquare())) {
         var7.corner = false;
      } else if (!escape(var1, var6, var8) && (var10 == null || !var10.visible)) {
         if (var7.corner) {
            float var11 = var7.edgeX - var0.getX();
            float var12 = var7.edgeY - var0.getY();
            if (!(var11 * var7.approachX + var12 * var7.approachY <= 0.25F) && !(var11 * var11 + var12 * var12 > 9.0F)) {
               return;
            }

            var7.checkedX = var7.edgeX;
            var7.checkedY = var7.edgeY;
            var7.checkedAt = var8;
            var7.corner = false;
         }

         if (var8 - var7.sampledAt >= 100L) {
            var7.sampledAt = var8;
            var7.probes = 0;
            float var24 = var0.getX();
            float var25 = var0.getY();
            float var13 = (float)Math.hypot(var3 - var24, var4 - var25);
            IsoGridSquare var14 = var0.getCurrentSquare();

            for (float var15 = 0.25F; var14 != null && var15 <= Math.min(2.25F, var13 + 0.75F); var15 += 0.25F) {
               IsoGridSquare var16 = NavGrid.getSquare((int)Math.floor(var24 + var2.x * var15), (int)Math.floor(var25 + var2.y * var15), NavGrid.levelOf(var0));
               if (var16 == null) {
                  break;
               }

               if (var16 != var14) {
                  if (var14.getDoorTo(var16) != null) {
                     opening(
                        var7,
                        var16.getX() + 0.5F + var2.x * 0.35F,
                        var16.getY() + 0.5F + var2.y * 0.35F,
                        var16.getX() + 0.5F + var2.x,
                        var16.getY() + 0.5F + var2.y,
                        var2,
                        var8
                     );
                     return;
                  }

                  var14 = var16;
               }
            }

            float var26 = Math.min(1.5F, var13);
            if (!(var26 < 0.25F)) {
               float var27 = var24 + var2.x * var26;
               float var17 = var25 + var2.y * var26;
               if (var5 != null && var5.getIndex() + 1 < var5.size() && var13 <= 1.5F) {
                  NavPath.Waypoint var18 = var5.getWaypoints().get(var5.getIndex() + 1);
                  if (var18.z == NavGrid.levelOf(var0)) {
                     float var19 = var18.x - var3;
                     float var20 = var18.y - var4;
                     float var21 = (float)Math.hypot(var19, var20);
                     if (var21 > 0.1F
                        && (var2.x * var19 + var2.y * var20) / var21 < 0.82F
                        && !clear(var0, var7, var24, var25, var3 + var19 / var21, var4 + var20 / var21)) {
                        opening(var7, var3, var4, var3 + var19 / var21, var4 + var20 / var21, var2, var8);
                        return;
                     }
                  }
               }

               for (int var31 : new int[]{-1, 1}) {
                  float var22 = -var2.y * var31;
                  float var23 = var2.x * var31;
                  if (!clear(var0, var7, var24, var25, var27 + var22 * 1.25F, var17 + var23 * 1.25F)
                     && clear(var0, var7, var27, var17, var27 + var22 * 1.25F, var17 + var23 * 1.25F)) {
                     opening(var7, var27, var17, var27 + var22, var17 + var23, var2, var8);
                     return;
                  }
               }
            }
         }
      } else {
         var7.corner = false;
      }
   }

   private static void opening(CombatLocomotion.State var0, float var1, float var2, float var3, float var4, Vector2 var5, long var6) {
      if (var6 - var0.checkedAt >= 2000L || !(CombatTactics.distanceSq(var1, var2, var0.checkedX, var0.checkedY) < 1.0F)) {
         var0.corner = true;
         var0.edgeX = var1;
         var0.edgeY = var2;
         var0.watchX = var3;
         var0.watchY = var4;
         var0.approachX = var5.x;
         var0.approachY = var5.y;
      }
   }

   public static boolean prepareDoor(IsoPlayer var0, Object var1, IsoGridSquare var2, IsoGridSquare var3, boolean var4) {
      Blackboard var5 = CombatTactics.blackboard(var0);
      if (var5 == null) {
         return false;
      } else {
         CombatTactics.Context var6 = CombatTactics.peek(var5);
         if ((var6 == null || var6.phase == CombatTactics.Phase.IDLE) && !var5.getBool("inCombat", false) && !CQBMode.appliesTo(var0, var5)) {
            return false;
         } else {
            if (var6 == null) {
               var6 = CombatTactics.get(var5);
            }

            long var7 = System.currentTimeMillis();
            if (escape(var5, var6, var7)) {
               return false;
            } else {
               update(var0, var5);
               CombatLocomotion.State var9 = var6.locomotion;
               boolean var10 = var0.isRunning() || var0.isSprinting() || NPCMovementUtil.getVars(var0) != null && NPCMovementUtil.getVars(var0).running;
               NavSpeedPolicy.holdWalk(var0, 250L);
               if (var9.door != var1 || var9.doorOpen != var4) {
                  var9.door = var1;
                  var9.doorOpen = var4;
                  var9.doorAt = var7;
               }

               Vector2 var11 = new Vector2(var3.getX() - var2.getX(), var3.getY() - var2.getY());
               var11.normalize();
               float var12 = var3.getX() + 0.5F + var11.x;
               float var13 = var3.getY() + 0.5F + var11.y;
               opening(var9, var3.getX() + 0.5F + var11.x * 0.35F, var3.getY() + 0.5F + var11.y * 0.35F, var12, var13, var11, var7);
               if (CombatTactics.weaponReady(var0) && var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged()) {
                  NPCMovementUtil.enterRangedCombatStance(var0, (HandWeapon)var0.getPrimaryHandItem());
               }

               boolean var14 = var6.selected != null
                  && var6.selected.visible
                  && (var6.selected.x - var0.getX()) * var11.x + (var6.selected.y - var0.getY()) * var11.y > 0.0F;
               if (!var6.fire.pending && !var0.isPerformingAttackAnimation()) {
                  if (var14) {
                     watch(var0, var5, var6.selected);
                  } else {
                     watch(var0, var12, var13);
                  }
               }

               boolean var15 = !var4
                  && (
                     var10
                        || var7 - var9.doorAt < 100L
                        || var0.getDotWithForwardDirection(var14 ? var6.selected.x : var12, var14 ? var6.selected.y : var13) < 0.92F
                  );
               var9.reason = var15 ? "checking_door" : "crossing_door";
               if (var15) {
                  var9.effective = CombatLocomotion.Gait.HOLD;
               }

               return var15;
            }
         }
      }
   }

   public static boolean apply(IsoPlayer var0, Blackboard var1, Vector2 var2, boolean var3, float var4, float var5, NavPath var6) {
      if (var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged()) {
         CombatTactics.Context var7 = CombatTactics.get(var1);
         CombatLocomotion.State var8 = var7.locomotion;
         long var9 = System.currentTimeMillis();
         if (var2 != null && !(var2.getLengthSquared() < 1.0E-5F)) {
            if (!Float.isFinite(var4) || !Float.isFinite(var5)) {
               var4 = var0.getX() + var2.x * 1.5F;
               var5 = var0.getY() + var2.y * 1.5F;
            }

            if (var3
               && !var8.corner
               && var9 >= var8.runAfter
               && var8.sampledAt != var9
               && var8.requested != CombatLocomotion.Gait.RUN
               && var8.requested != CombatLocomotion.Gait.CROUCH_RUN) {
               var8.sampledAt = var9 - 100L;
            }

            inspect(var0, var1, var2, var4, var5, var6);
            boolean var11 = VehicleAccess.hasTimedActions(var0) || var0.getVariableBoolean("isLoading") || var0.getVariableBoolean("isRacking");
            boolean var12 = escape(var1, var7, var9);
            NavPath.Waypoint var13 = var6 != null ? var6.getLast() : null;
            NavSpeedPolicy.combatDestination(var0, var13 != null ? var13.x : var4, var13 != null ? var13.y : var5);
            boolean var14 = CombatTactics.weaponReady(var0) && !var11;
            float var15 = Math.min(2.25F, (float)Math.hypot(var4 - var0.getX(), var5 - var0.getY()));
            boolean var16 = var3
               && var14
               && var7.selected != null
               && var7.selected.visible
               && var7.opportunity.result == RangedShotSafety.Result.READY
               && var7.opportunity.exposedThreat
               && RangedPositioning.protection(var0, var7.selected, var0.getX(), var0.getY(), var0.isSneaking()) < 0.3F
               && RangedPositioning.protection(var0, var7.selected, var0.getX() + var2.x * var15, var0.getY() + var2.y * var15, var0.isSneaking()) < 0.3F;
            boolean var17 = var14 && RangedFireControl.movingSuppression(var0, var1, var2.x, var2.y, var9);
            if (var14
               && var7.selected != null
               && var7.selected.visible
               && var7.opportunity.result == RangedShotSafety.Result.READY
               && (!var7.opportunity.exposedThreat || var7.selected.recovering)) {
               var8.aimUntil = var9 + 400L;
            }

            if (!var14 || var7.selected == null || var7.opportunity.result == RangedShotSafety.Result.RANGE) {
               var8.aimUntil = 0L;
            }

            boolean var18 = var14
               && var9 < var8.aimUntil
               && !var7.pressure.urgent(var9)
               && !var7.survival.immediate
               && CombatTactics.healthFraction(var0) > 0.25F;
            if (var16 || var17 || var18) {
               var3 = false;
            }

            if (var3 && var12 && !var11 && !var8.corner && var7.fire.pending && !var7.fire.claimed && NavSpeedPolicy.allowRunning(var0, var2, true)) {
               RangedCombatNode.cancelFire(var0, var1, "escape_preempts_shot");
            }

            boolean var19 = var0.isPerformingAttackAnimation() || var7.fire.pending;
            if (!var3 || var8.corner || var11 || var19) {
               var8.runAfter = var9 + 200L;
            }

            CombatLocomotion.Gait var20 = var3 && !var8.corner && !var11 && !var19
               ? (var8.crouch ? CombatLocomotion.Gait.CROUCH_RUN : CombatLocomotion.Gait.RUN)
               : (var14 ? CombatLocomotion.Gait.AIM_WALK : CombatLocomotion.Gait.CROUCH_WALK);
            if ((var20 == CombatLocomotion.Gait.RUN || var20 == CombatLocomotion.Gait.CROUCH_RUN) && var9 < var8.runAfter && !var12) {
               var20 = var14 ? CombatLocomotion.Gait.AIM_WALK : CombatLocomotion.Gait.CROUCH_WALK;
            }

            if (var20 != var8.requested) {
               var8.requested = var20;
               var8.changedAt = var9;
            }

            var8.appliedAt = var9;
            boolean var21 = var8.requested == CombatLocomotion.Gait.RUN || var8.requested == CombatLocomotion.Gait.CROUCH_RUN;
            boolean var22 = NavSpeedPolicy.apply(var0, var2, var21 && !var11 && !var19 && !var8.corner);
            if (var21 && !var22) {
               var8.runAfter = var9 + 200L;
            }

            var8.effective = var22 ? var8.requested : (var14 ? CombatLocomotion.Gait.AIM_WALK : CombatLocomotion.Gait.CROUCH_WALK);
            var8.reason = var8.corner
               ? "checking_opening"
               : (
                  var21 && !var22
                     ? NavSpeedPolicy.runReason(var0)
                     : (
                        var11
                           ? "native_action"
                           : (
                              var16
                                 ? "exposed_return_fire"
                                 : (var19 ? "aimed_fire_movement" : (var12 ? "urgent_travel" : (var22 ? "combat_travel" : "watching_angle")))
                           )
                     )
               );
            var7.position.fastTransit = var22;
            request(var0, var1, var8.crouch);
            var0.setSneaking(var8.crouch || !var11 && var8.effective == CombatLocomotion.Gait.CROUCH_WALK);
            if (var22) {
               if (var0.isAiming()) {
                  NPCMovementUtil.exitCombatStance(var0);
                  NPCVirtualAim.clear(var0, var1);
                  NPCBootstrap.clearRangedReticleData(var0);
                  var1.remove("ranged.aimHoldStartMs");
                  var1.remove("ranged.aimHoldTarget");
               }
            } else if (var14 || var11 && focus(var7, var9) != null) {
               if (var11) {
                  NPCMovementUtil.enterCombatStance(var0);
               } else {
                  NPCMovementUtil.enterRangedCombatStance(var0, (HandWeapon)var0.getPrimaryHandItem());
               }

               CombatTactics.Contact var23 = focus(var7, var9);
               if (var17) {
                  var23 = var7.area.point;
               }

               boolean var24 = var23 != null
                  && (
                     !var8.corner
                        || var7.fire.pending
                        || var7.position.stage == RangedPositioning.Stage.PEEKING
                        || var7.position.stage == RangedPositioning.Stage.RETURNING
                  );
               if (var24) {
                  watch(var0, var1, var23);
               } else if (var8.corner) {
                  watch(var0, var8.watchX, var8.watchY);
               } else {
                  watch(var0, var4, var5);
               }

               if (var8.corner
                  && !var24
                  && (var8.edgeX - var0.getX()) * var8.approachX + (var8.edgeY - var0.getY()) * var8.approachY <= 0.45F
                  && var0.getDotWithForwardDirection(var8.watchX, var8.watchY) < 0.92F) {
                  var2.set(0.0F, 0.0F);
                  var8.effective = CombatLocomotion.Gait.HOLD;
                  var8.reason = "orienting_to_opening";
               }
            }

            return var22;
         } else {
            var8.effective = CombatLocomotion.Gait.HOLD;
            return false;
         }
      } else {
         return NavSpeedPolicy.apply(var0, var2, var3);
      }
   }

   public static void watchThreat(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Contact var2 = focus(CombatTactics.get(var1), System.currentTimeMillis());
      if (var2 != null && !CombatTactics.incapacitated(var0)) {
         NPCMovementUtil.enterCombatStance(var0);
         watch(var0, var1, var2);
      }
   }

   public static void watch(IsoPlayer var0, Blackboard var1, CombatTactics.Contact var2) {
      if (var2 != null) {
         CombatTactics.Context var3 = CombatTactics.get(var1);
         if (!var2.visible
            && !var3.fire.pending
            && var3.position.stage != RangedPositioning.Stage.PEEKING
            && var3.position.stage != RangedPositioning.Stage.RETURNING) {
            for (String var7 : new String[]{"combatFlank", "threatInvestigate", "rangedPosition", "combatRecovery"}) {
               NavPath var8 = (NavPath)var1.get(var7 + ".path");
               if (var8 != null && !var8.isComplete()) {
                  if (var3.locomotion.corner) {
                     watch(var0, var3.locomotion.watchX, var3.locomotion.watchY);
                     return;
                  }

                  if (!RangedCoverGeometry.clear(var0.getCell(), var0.getX(), var0.getY(), var0.getZ() + 0.7F, var2.x, var2.y, var2.z + var2.height, true, null)
                     )
                   {
                     NavPath.Waypoint var9 = var8.getCurrent();
                     watch(var0, var9.x, var9.y);
                     return;
                  }
                  break;
               }
            }
         }

         if ((var2.visible || var3.fire.pending) && NPCVirtualAim.watch(var0, var1, var2)) {
            var3.locomotion.turnAt = System.currentTimeMillis();
         } else {
            watch(var0, var1, var2.x, var2.y, var2.z + var2.height, var2.observedAt);
         }
      }
   }

   public static void watch(IsoPlayer var0, float var1, float var2) {
      watch(var0, CombatTactics.blackboard(var0), var1, var2, var0.getZ() + RangedCoverGeometry.bodyHeight(var0), 0L);
   }

   private static void watch(IsoPlayer var0, Blackboard var1, float var2, float var3, float var4, long var5) {
      if (Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4)) {
         float var7 = (float)Math.hypot(var2 - var0.getX(), var3 - var0.getY());
         if (!(var7 < 0.01F)) {
            CombatLocomotion.State var8 = CombatTactics.get(var1).locomotion;
            long var9 = System.currentTimeMillis();
            long var11 = var9 - var8.turnAt;
            float var13 = var8.turnAt != 0L && var11 <= 250L ? Math.min(0.1F, (float)Math.max(0L, var11) / 1000.0F) : 0.016666668F;
            var8.turnAt = var9;
            double var14 = Math.atan2(var3 - var0.getY(), var2 - var0.getX());
            double var16 = Math.atan2(var0.getForwardDirection().y, var0.getForwardDirection().x);
            double var18 = Math.atan2(Math.sin(var14 - var16), Math.cos(var14 - var16));
            double var20 = var18 * (1.0 - Math.exp(-var13 / 0.1));
            double var22 = var16 + Math.max((double)(-6.0F * var13), Math.min((double)(6.0F * var13), var20));
            if (var0.isAiming() && var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged()) {
               var7 = Math.max(1.0F, var7);
               NPCVirtualAim.updatePoint(
                  var0,
                  var1,
                  (HandWeapon)var0.getPrimaryHandItem(),
                  var0.getX() + (float)Math.cos(var22) * var7,
                  var0.getY() + (float)Math.sin(var22) * var7,
                  var4,
                  var5
               );
            } else {
               var0.getForwardDirection().set((float)Math.cos(var22), (float)Math.sin(var22));
               var0.setDirectionAngle((float)Math.toDegrees(var22));
            }
         }
      }
   }

   public static void clear(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      if (var2 != null) {
         CombatLocomotion.State var3 = var2.locomotion;
         CombatTactics.Contact var4 = var2.withdrawalThreat;
         boolean var5 = var0 != null
            && var0.isSneaking()
            && var4 != null
            && !var4.visible
            && System.currentTimeMillis() > var4.expiresAt
            && RangedPositioning.protection(var0, var4, var0.getX(), var0.getY(), true) >= 0.3F;
         if (var0 != null && var3.ownsPosture && !var5 && !CQBMode.appliesTo(var0, var1)) {
            var0.setSneaking(var3.priorSneaking);
         }

         var3.reset();
         if (var0 != null) {
            NavSpeedPolicy.clearCombatTravel(var0);
         }
      }
   }

   public static JSONObject details(IsoPlayer var0, CombatLocomotion.State var1) {
      boolean var2 = var0.playerMoveDir != null && var0.playerMoveDir.getLengthSquared() > 1.0E-5F;
      AIBrainPlayerControlVars var3 = NPCMovementUtil.getVars(var0);
      CombatLocomotion.Gait var4 = !var2
         ? CombatLocomotion.Gait.HOLD
         : (
            var3 != null && var3.running
               ? (var0.isSneaking() ? CombatLocomotion.Gait.CROUCH_RUN : CombatLocomotion.Gait.RUN)
               : (var0.isAiming() ? CombatLocomotion.Gait.AIM_WALK : (var0.isSneaking() ? CombatLocomotion.Gait.CROUCH_WALK : CombatLocomotion.Gait.WALK))
         );
      JSONObject var5 = new JSONObject()
         .put("requested", var1.requested.name())
         .put("effective", var4.name())
         .put("reason", var1.reason)
         .put("corner", var1.corner)
         .put("probes", var1.probes);
      if (var1.corner) {
         var5.put("openingX", var1.edgeX).put("openingY", var1.edgeY).put("watchX", var1.watchX).put("watchY", var1.watchY);
      }

      return var5;
   }

   public static enum Gait {
      HOLD,
      WALK,
      AIM_WALK,
      CROUCH_WALK,
      CROUCH_RUN,
      RUN;
   }

   public static final class State {
      public CombatLocomotion.Gait requested = CombatLocomotion.Gait.HOLD;
      public CombatLocomotion.Gait effective = CombatLocomotion.Gait.HOLD;
      public String reason = "idle";
      public boolean crouch;
      public boolean corner;
      public boolean ownsPosture;
      public boolean priorSneaking;
      public float edgeX;
      public float edgeY;
      public float watchX;
      public float watchY;
      public float approachX;
      public float approachY;
      public float checkedX;
      public float checkedY;
      public long sampledAt;
      public long changedAt;
      public long appliedAt;
      public long checkedAt;
      public long aimUntil;
      public long runAfter;
      public long turnAt;
      public int probes;
      Blackboard.OrderType order;
      Object leader;
      Object weapon;
      Object door;
      boolean doorOpen;
      long doorAt;

      public void reset() {
         this.requested = this.effective = CombatLocomotion.Gait.HOLD;
         this.reason = "idle";
         this.crouch = this.corner = this.ownsPosture = this.priorSneaking = false;
         this.sampledAt = this.changedAt = this.appliedAt = this.checkedAt = this.aimUntil = this.runAfter = this.turnAt = 0L;
         this.probes = 0;
         this.order = null;
         this.leader = this.weapon = this.door = null;
         this.doorAt = 0L;
         this.doorOpen = false;
      }
   }
}
