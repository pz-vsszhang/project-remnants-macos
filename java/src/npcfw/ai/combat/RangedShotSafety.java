package npcfw.ai.combat;

import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.core.NPCBootstrap;
import zombie.characters.IsoPlayer;
import zombie.core.physics.BallisticsController;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector3;

public final class RangedShotSafety {
   private RangedShotSafety() {
   }

   public static RangedShotSafety.Opportunity assessOpportunity(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      CombatTactics.Context var5 = CombatTactics.get(var1);
      RangedShotSafety.Opportunity var6 = var5.opportunity;
      CombatTactics.Contact var7 = var5.selected;
      if (var7 != null && var7.visible && var3 - var7.visualAt <= 200L) {
         float var8 = RangedWeaponProfile.effectiveRange(var0, var2);
         boolean var9 = nativeTargetRejected(var0, var7.target);
         NPCVirtualAim.Snapshot var10 = NPCVirtualAim.snapshot(var0);
         if (!var9
            || var6.target != var7.target
            || var6.weapon != var2
            || !var0.isAiming()
            || var5.fire.pending
            || var0.isPerformingAttackAnimation()
            || var0.getRecoilDelay() > 0.0F
            || var0.getAimingDelay() > RangedCombatNode.aimDelayLimit((float)Math.hypot(var7.x - var0.getX(), var7.y - var0.getY()), 0.0F)
            || RangedCombatNode.getMuzzleAngleDegrees(var0, var7.target) > 10.0F
            || var10 == null
            || !var10.active
            || var3 - var10.updatedAt > 200L
            || var10.errorDegrees > 2.0F
            || CombatTactics.distanceSq(var6.ax, var6.ay, var0.getX(), var0.getY()) > 0.25F
            || CombatTactics.distanceSq(var6.tx, var6.ty, var7.x, var7.y) > 0.25F) {
            var6.nativeRejectedAt = 0L;
         } else if (var6.nativeRejectedAt == 0L) {
            var6.nativeRejectedAt = var3;
         }

         boolean var11 = var6.nativeRejectedAt != 0L && var3 - var6.nativeRejectedAt >= 400L;
         if (var3 < var6.until
            && var6.target == var7.target
            && var6.weapon == var2
            && var6.blockedByNative == var11
            && var6.range == var8
            && var6.order == var1.getOrder()
            && var6.crouched == var0.isSneaking()
            && var6.aimedAt == var7.aimingAtObserver
            && var6.height == var7.height
            && var6.az == var0.getZ()
            && var6.tz == var7.z
            && CombatTactics.distanceSq(var6.ax, var6.ay, var0.getX(), var0.getY()) <= 0.0625F
            && CombatTactics.distanceSq(var6.tx, var6.ty, var7.x, var7.y) <= 0.25F) {
            return var6;
         } else {
            var6.target = var7.target;
            var6.weapon = var2;
            var6.range = var8;
            var6.order = var1.getOrder();
            var6.ax = var0.getX();
            var6.ay = var0.getY();
            var6.az = var0.getZ();
            var6.tx = var7.x;
            var6.ty = var7.y;
            var6.tz = var7.z;
            var6.height = var7.height;
            var6.crouched = var0.isSneaking();
            var6.aimedAt = var7.aimingAtObserver;
            var6.until = var3 + 100L;
            var6.exposedThreat = var7.aimingAtObserver && RangedPositioning.protection(var0, var7, var6.ax, var6.ay, var6.crouched) < 0.3F;
            Vector3 var12 = new Vector3();
            var6.result = !(var8 <= 0.0F) && !(CombatTactics.distanceSq(var6.ax, var6.ay, var7.x, var7.y) > var8 * var8)
               ? (
                  !RangedCoverGeometry.aimPoint(var0, var7.target, var12)
                     ? RangedShotSafety.Result.OBSTACLE
                     : checkLane(var0, var7.target, var8, var12.x, var12.y, var12.z)
               )
               : RangedShotSafety.Result.RANGE;
            if (var6.result == RangedShotSafety.Result.READY && var11) {
               var6.result = RangedShotSafety.Result.OBSTACLE;
            }

            var6.blockedByNative = var11;
            return var6;
         }
      } else {
         var6.reset();
         var6.result = RangedShotSafety.Result.VISIBILITY;
         return var6;
      }
   }

   static boolean nativeTargetRejected(IsoPlayer var0, IsoMovingObject var1) {
      BallisticsController var2 = var0.getBallisticsController();
      return var1 != null && (var2 != null && !var2.isValidTarget(var1.getID()) || NPCBootstrap.nativeReticleRejectsTarget(var0, var1));
   }

   public static RangedShotSafety.Result evaluate(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      CombatTactics.Context var3 = CombatTactics.peek(var1);
      RangedShotSafety.Result var4 = var3 != null && var3.fire.pending && var3.fire.mode == RangedFireControl.TargetMode.REMEMBERED_POSITION
         ? checkArea(var0, var1, var2)
         : check(var0, var1, var2);
      if (var4 == RangedShotSafety.Result.OBSTACLE) {
         NPCVirtualAim.refineBlockedShot(var0);
      }

      if (var1 != null) {
         var1.set("combat.fireReason", var4.name());
         CombatTactics.Context var5 = CombatTactics.peek(var1);
         if (var5 != null) {
            var5.fireReason = var4.name();
            if (var4 == RangedShotSafety.Result.OBSTACLE
               || var4 == RangedShotSafety.Result.BYSTANDER
               || var4 == RangedShotSafety.Result.VISIBILITY
               || var4 == RangedShotSafety.Result.RANGE) {
               var5.opportunity.until = 0L;
            }
         }
      }

      return var4;
   }

   public static RangedShotSafety.Result checkArea(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      if (CombatTactics.autonomous(var0) && var1 != null) {
         CombatTactics.Context var3 = CombatTactics.get(var1);
         RangedFireControl.Area var4 = var3.area;
         long var5 = System.currentTimeMillis();
         if (!var4.active(var5)
            || var4.weapon != var2
            || var0.getPrimaryHandItem() != var2
            || var1.has("bestTarget")
            || !(var4.source instanceof IsoPlayer)
            || !NPCFactionRelations.isHostile(var0, (IsoPlayer)var4.source)) {
            return RangedShotSafety.Result.TARGET;
         } else if (var1.getBool("inCombat", false)
            && !"passive".equals(CombatStance.effective(var0, var1))
            && (!"melee".equals(var1.getString("roe", "mixed")) || CQBMode.appliesTo(var0, var1))) {
            boolean var7 = var0.playerMoveDir != null && var0.playerMoveDir.getLengthSquared() > 1.0E-5F;
            if (!RangedPositioning.isFastTransit(var1)
               && !CombatTactics.incapacitated(var0)
               && (
                  var7
                     ? var0.isAiming() && RangedFireControl.movingSuppression(var0, var1, var0.playerMoveDir.x, var0.playerMoveDir.y, var5)
                     : !(RangedPositioning.protection(var0, var4.point, var0.getX(), var0.getY(), var0.isSneaking()) < 0.25F)
               )
               && (
                  !var3.pressure.urgent(var5)
                     || !(RangedPositioning.protection(var0, var3.pressure.direction, var0.getX(), var0.getY(), var0.isSneaking()) < 0.3F)
               )) {
               float var8 = RangedWeaponProfile.effectiveRange(var0, var2);
               if (!(var8 <= 0.0F) && !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var4.point.x, var4.point.y) > var8 * var8)) {
                  NPCVirtualAim.Snapshot var9 = NPCVirtualAim.snapshot(var0);
                  if (var9 != null && var9.active && var5 - var9.updatedAt <= 200L) {
                     RangedShotSafety.Result var10 = checkLane(var0, null, var8, var4.point.x, var4.point.y, var4.point.z + var4.point.height);
                     if (var10 != RangedShotSafety.Result.READY) {
                        return var10;
                     } else {
                        var10 = checkLane(var0, null, var8, var9.worldX, var9.worldY, var9.worldZ);
                        if (var10 == RangedShotSafety.Result.OBSTACLE) {
                           NPCVirtualAim.refineBlockedShot(var0);
                        }

                        return var10 == RangedShotSafety.Result.READY ? RangedShotSafety.Result.READY : RangedShotSafety.Result.AIM;
                     }
                  } else {
                     return RangedShotSafety.Result.AIM;
                  }
               } else {
                  return RangedShotSafety.Result.RANGE;
               }
            } else {
               return RangedShotSafety.Result.POSITION;
            }
         } else {
            return RangedShotSafety.Result.ORDERS;
         }
      } else {
         return RangedShotSafety.Result.CONTROL;
      }
   }

   private static RangedShotSafety.Result check(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      if (CombatTactics.autonomous(var0) && var1 != null) {
         if (var2 != null && var2.isRanged() && var0.getPrimaryHandItem() == var2) {
            IsoMovingObject var3 = var1.getMovingObject("bestTarget");
            if (CombatTargetState.isCombatAttackable(var3) && (!(var3 instanceof IsoPlayer) || NPCFactionRelations.isHostile(var0, (IsoPlayer)var3))) {
               long var4 = System.currentTimeMillis();
               if (!CombatTactics.refreshVisualTarget(var0, var1, var4)) {
                  return RangedShotSafety.Result.VISIBILITY;
               } else {
                  CombatTactics.Context var6 = CombatTactics.get(var1);
                  if (var6.selected.target instanceof IsoPlayer && var4 < var6.selected.reactAt) {
                     return RangedShotSafety.Result.REACTION;
                  } else if (!var1.getBool("inCombat", false)
                     || "passive".equals(CombatStance.effective(var0, var1))
                     || var6.phase != CombatTactics.Phase.ENGAGING) {
                     return RangedShotSafety.Result.ORDERS;
                  } else if (!RangedPositioning.permitsFire(var0, var1)) {
                     return RangedShotSafety.Result.POSITION;
                  } else {
                     float var7 = RangedWeaponProfile.effectiveRange(var0, var2);
                     if (!(var7 <= 0.0F) && !(CombatTactics.distanceSq(var0.getX(), var0.getY(), var3.getX(), var3.getY()) > var7 * var7)) {
                        NPCVirtualAim.Snapshot var8 = NPCVirtualAim.snapshot(var0);
                        if (var8 == null
                           || !var8.active
                           || var4 - var8.updatedAt > 200L
                           || !Float.isFinite(var8.worldX)
                           || !Float.isFinite(var8.worldY)
                           || !Float.isFinite(var8.worldZ)) {
                           return RangedShotSafety.Result.AIM;
                        } else if (!CQBMode.hasClearShot(var0, var3)) {
                           return RangedShotSafety.Result.OBSTACLE;
                        } else {
                           RangedShotSafety.Result var9 = checkLane(var0, var3, var7, var8.worldX, var8.worldY, var8.worldZ);
                           if (var9 != RangedShotSafety.Result.READY) {
                              return var9;
                           } else {
                              return nativeTargetRejected(var0, var3) ? RangedShotSafety.Result.AIM : RangedShotSafety.Result.READY;
                           }
                        }
                     } else {
                        return RangedShotSafety.Result.RANGE;
                     }
                  }
               }
            } else {
               return RangedShotSafety.Result.TARGET;
            }
         } else {
            return RangedShotSafety.Result.TARGET;
         }
      } else {
         return RangedShotSafety.Result.CONTROL;
      }
   }

   static RangedShotSafety.Result checkLane(IsoPlayer var0, IsoMovingObject var1, float var2, float var3, float var4, float var5) {
      Vector3 var6 = RangedCoverGeometry.muzzle(var0);
      float var7 = var6.x;
      float var8 = var6.y;
      float var9 = var6.z;
      return checkLane(var0, var1, var2, var7, var8, var9, var3, var4, var5);
   }

   static RangedShotSafety.Result checkLane(
      IsoPlayer var0, IsoMovingObject var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8
   ) {
      float var9 = var6 - var3;
      float var10 = var7 - var4;
      float var11 = var8 - var5;
      float var12 = (float)Math.sqrt(var9 * var9 + var10 * var10);
      if (Float.isFinite(var12) && !(var12 < 0.01F) && var0.getCell() != null) {
         if (!RangedCoverGeometry.clear(var0.getCell(), var3, var4, var5, var6, var7, var8, false, var0.getVehicle())) {
            return RangedShotSafety.Result.OBSTACLE;
         } else {
            float var13 = var2 / var12;
            float var14 = var3 + var9 * var13;
            float var15 = var4 + var10 * var13;
            float var16 = var5 + var11 * var13;

            for (IsoMovingObject var18 : var0.getCell().getObjectList()) {
               if (var18 instanceof IsoPlayer && var18 != var0 && var18 != var1) {
                  IsoPlayer var19 = (IsoPlayer)var18;
                  if (!var19.isDead() && NPCFactionRelations.isProtectedNonHostile(var0, var19)) {
                     float var20 = ((var19.getX() - var3) * var9 + (var19.getY() - var4) * var10) / (var12 * var12);
                     if (intersectsCorridor(
                           var3,
                           var4,
                           var5,
                           var14,
                           var15,
                           var16,
                           var19.getX(),
                           var19.getY(),
                           var19.getZ(),
                           var19.getZ() + (var19.isOnFloor() ? 0.3F : Math.max(0.65F, Math.min(0.85F, var19.getChestHeight() * 1.5F))),
                           0.5F
                        )
                        && RangedCoverGeometry.clear(
                           var0.getCell(), var3, var4, var5, var3 + var9 * var20, var4 + var10 * var20, var5 + var11 * var20, false, var0.getVehicle()
                        )) {
                        return RangedShotSafety.Result.BYSTANDER;
                     }
                  }
               }
            }

            return RangedShotSafety.Result.READY;
         }
      } else {
         return RangedShotSafety.Result.AIM;
      }
   }

   public static boolean intersectsCorridor(
      float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, float var10
   ) {
      if (Float.isFinite(var0)
         && Float.isFinite(var1)
         && Float.isFinite(var2)
         && Float.isFinite(var3)
         && Float.isFinite(var4)
         && Float.isFinite(var5)
         && Float.isFinite(var6)
         && Float.isFinite(var7)
         && Float.isFinite(var8)
         && Float.isFinite(var9)) {
         float var11 = var3 - var0;
         float var12 = var4 - var1;
         float var13 = var11 * var11 + var12 * var12;
         if (var13 < 1.0E-4F) {
            return false;
         } else {
            float var14 = ((var6 - var0) * var11 + (var7 - var1) * var12) / var13;
            if (!(var14 <= 0.0F) && !(var14 > 1.0F)) {
               float var15 = var0 + var11 * var14 - var6;
               float var16 = var1 + var12 * var14 - var7;
               float var17 = var2 + (var5 - var2) * var14;
               return var15 * var15 + var16 * var16 <= var10 * var10 && var17 >= var8 - 0.15F && var17 <= var9 + 0.15F;
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static final class Opportunity {
      public RangedShotSafety.Result result = RangedShotSafety.Result.TARGET;
      public boolean exposedThreat;
      long until;
      long nativeRejectedAt;
      IsoMovingObject target;
      HandWeapon weapon;
      Blackboard.OrderType order;
      float ax;
      float ay;
      float az;
      float tx;
      float ty;
      float tz;
      float height;
      float range;
      boolean crouched;
      boolean aimedAt;
      boolean blockedByNative;

      public void reset() {
         this.result = RangedShotSafety.Result.TARGET;
         this.until = this.nativeRejectedAt = 0L;
         this.target = null;
         this.weapon = null;
         this.exposedThreat = false;
         this.blockedByNative = false;
      }
   }

   public static enum Result {
      READY,
      CONTROL,
      TARGET,
      VISIBILITY,
      REACTION,
      ORDERS,
      POSITION,
      RANGE,
      AIM,
      OBSTACLE,
      BYSTANDER;
   }
}
