package npcfw.safehouse.guard;

import java.util.ArrayList;
import java.util.List;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCBootstrap;
import npcfw.core.NPCManager;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.safehouse.SafehouseJob;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.iso.IsoMovingObject;

public final class GuardCombatCoordinator {
   private static final String BB_ACTIVE = "guardCombat.active";
   private static final String BB_ORIGIN_X = "guardCombat.originX";
   private static final String BB_ORIGIN_Y = "guardCombat.originY";
   private static final String BB_ORIGIN_Z = "guardCombat.originZ";
   private static final String BB_LAST_THREAT_AT = "guardCombat.lastThreatAt";
   private static final String BB_LAST_RECOVERY_AT = "guardCombat.lastRecoveryAt";
   private static final String BB_SUPPRESSED = "guardCombat.leashSuppressed";
   private static final float POST_ENGAGEMENT_RADIUS = 10.0F;
   private static final float PATROL_ENGAGEMENT_RADIUS = 8.0F;
   private static final float SELF_DEFENSE_RADIUS = 2.35F;
   private static final float MAX_GUARD_DISPLACEMENT_PADDING = 4.0F;

   private GuardCombatCoordinator() {
   }

   public static boolean permitsPosition(IsoPlayer var0, Blackboard var1, float var2, float var3, int var4) {
      if (var1 != null && var1.getOrder() == Blackboard.OrderType.GUARD) {
         float var5 = 14.0F;
         float var6 = var2 - var1.getGuardX();
         float var7 = var3 - var1.getGuardY();
         if (NavGrid.levelOf(var1.getGuardZ()) != var4 || var6 * var6 + var7 * var7 > var5 * var5) {
            return false;
         }
      }

      if (var0 instanceof IsoNPC && isAssignedGuard((IsoNPC)var0)) {
         GuardJobConfig var8 = ((IsoNPC)var0).getNPCData().getGuardJobConfig();
         if (!hasAssignment(var8)) {
            return true;
         } else {
            float var9 = var8.getFocus() == GuardJobConfig.Focus.PATROL ? 8.0F : 10.0F;
            var9 += 4.0F;
            return distanceSqToAssignment(var8, var2, var3, var4) <= var9 * var9;
         }
      } else {
         return true;
      }
   }

   public static boolean afterThreatScan(IsoNPC var0, boolean var1, boolean var2) {
      if (var0 != null && var0.getBlackboard() != null) {
         Blackboard var3 = var0.getBlackboard();
         if (!isAssignedGuard(var0)) {
            if (var3.getBool("guardCombat.active", false)) {
               clear(var0);
            }

            return var2;
         } else {
            boolean var4 = filterThreat(var0, var3, var2);
            if (var4) {
               beginOrContinue(var0, var3);
               return true;
            } else {
               if (var1 || var3.getBool("guardCombat.active", false)) {
                  recover(var0, var3, var2 ? "leash" : "neutralized");
               }

               return false;
            }
         }
      } else {
         return var2;
      }
   }

   public static boolean filterThreat(IsoPlayer var0, Blackboard var1, boolean var2) {
      if (var2 && var0 instanceof IsoNPC && var1 != null && isAssignedGuard((IsoNPC)var0)) {
         IsoNPC var3 = (IsoNPC)var0;
         GuardJobConfig var4 = var3.getNPCData().getGuardJobConfig();
         GuardCombatCoordinator.ThreatPoint var5 = threatPoint(var1);
         if (var5 != null && hasAssignment(var4)) {
            float var6 = var5.x - var3.getX();
            float var7 = var5.y - var3.getY();
            boolean var8 = var6 * var6 + var7 * var7 <= 5.5224996F || var3.isPerformingAttackAnimation() || var3.isPerformingShoveAnimation();
            float var9 = var4.getFocus() == GuardJobConfig.Focus.PATROL ? 8.0F : 10.0F;
            float var10 = distanceSqToAssignment(var4, var5.x, var5.y, var5.z);
            float var11 = distanceSqToAssignment(var4, var3.getX(), var3.getY(), var3.getZ());
            float var12 = var9 + 4.0F;
            boolean var13 = var8 || var10 <= var9 * var9 && var11 <= var12 * var12;
            var1.set("guardCombat.leashSuppressed", !var13);
            return var13;
         } else {
            var1.set("guardCombat.leashSuppressed", false);
            return true;
         }
      } else {
         return var2;
      }
   }

   public static void clear(IsoNPC var0) {
      if (var0 != null && var0.getBlackboard() != null) {
         Blackboard var1 = var0.getBlackboard();
         var1.remove("guardCombat.active");
         var1.remove("guardCombat.originX");
         var1.remove("guardCombat.originY");
         var1.remove("guardCombat.originZ");
         var1.remove("guardCombat.lastThreatAt");
         var1.remove("guardCombat.leashSuppressed");
      }
   }

   public static float distanceSqToRectangle(float var0, float var1, int var2, int var3, int var4, int var5) {
      float var6 = var2;
      float var7 = var3;
      float var8 = var4 + 1.0F;
      float var9 = var5 + 1.0F;
      float var10 = Math.max(var6, Math.min(var8, var0));
      float var11 = Math.max(var7, Math.min(var9, var1));
      float var12 = var0 - var10;
      float var13 = var1 - var11;
      return var12 * var12 + var13 * var13;
   }

   public static float distanceSqToRoute(float var0, float var1, int var2, List<GuardJobConfig.RouteTile> var3) {
      if (var3 != null && !var3.isEmpty()) {
         float var4 = Float.POSITIVE_INFINITY;

         for (GuardJobConfig.RouteTile var6 : var3) {
            if (var6 != null && var6.getZ() == var2) {
               float var7 = var0 - (var6.getX() + 0.5F);
               float var8 = var1 - (var6.getY() + 0.5F);
               var4 = Math.min(var4, var7 * var7 + var8 * var8);
            }
         }

         return var4;
      } else {
         return Float.POSITIVE_INFINITY;
      }
   }

   private static void beginOrContinue(IsoNPC var0, Blackboard var1) {
      long var2 = System.currentTimeMillis();
      if (!var1.getBool("guardCombat.active", false)) {
         var1.set("guardCombat.active", true);
         var1.set("guardCombat.originX", var0.getX());
         var1.set("guardCombat.originY", var0.getY());
         var1.set("guardCombat.originZ", var0.getZ());
         int var4 = var1.getInt("enemyCount", 0);
         GibberishBridge.emit(
            var0,
            var4 >= 3 ? "Safehouse|Safehouse perimeter appears unsafe" : "Guard|Threat spotted while guarding",
            null,
            var1.getMovingObject("bestTarget"),
            var4,
            ""
         );
      }

      var1.set("guardCombat.lastThreatAt", var2);
      var1.set("guardCombat.leashSuppressed", false);
   }

   private static void recover(IsoNPC var0, Blackboard var1, String var2) {
      CombatTactics.clear(var0, var1);
      NPCVirtualAim.clear(var0, var1);
      NPCBootstrap.clearRangedReticleData(var0);
      ThreatAwareness.clear(var1);
      NavMover.clear(var1, "approach");
      NavMover.clear(var1, "zombieInvestigate");
      NavMover.clear(var1, "threatInvestigate");
      var1.set("inCombat", false);
      var1.remove("bestTarget");
      var1.set("enemyCount", 0);
      var1.set("dangerousTargets", new ArrayList());
      var1.set("hostileSurvivors", new ArrayList());
      var1.remove("combat.lastMoveDir");
      var1.remove("melee.aimStartedAt");
      var1.set("melee.retreating", false);
      var1.remove("melee.retreatX");
      var1.remove("melee.retreatY");
      var1.remove("melee.retreatUntil");
      var1.remove("melee.stompTarget");
      var1.remove("melee.attackPendingUntil");
      var1.remove("ranged.aimHoldTarget");
      var1.remove("ranged.aimHoldStartMs");
      var1.remove("ranged.firePendingUntil");
      var1.remove("ranged.needsReload");
      NPCMovementUtil.clearGroundAttackState(var0);
      NPCMovementUtil.stopMovement(var0, true);
      NPCMovementUtil.exitCombatStance(var0);
      var0.setAttackStarted(false);
      var0.setInitiateAttack(false);
      var0.setDoShove(false);

      try {
         var0.setJustMoved(false);
      } catch (Throwable var7) {
      }

      try {
         var0.setRunning(false);
      } catch (Throwable var6) {
      }

      try {
         var0.setSprinting(false);
      } catch (Throwable var5) {
      }

      long var3 = System.currentTimeMillis();
      var1.set("guardCombat.lastRecoveryAt", var3);
      var1.remove("guardCombat.active");
      var1.remove("guardCombat.lastThreatAt");
      var1.remove("guardCombat.leashSuppressed");
      if ("neutralized".equals(var2)) {
         GibberishBridge.emit(var0, "Guard|Area appears clear");
      }

      DebugLog.log("[NPCFW] Guard combat recovery " + ownerKey(var0) + " reason=" + var2);
   }

   private static float distanceSqToAssignment(GuardJobConfig var0, float var1, float var2, float var3) {
      if (var0 == null) {
         return Float.POSITIVE_INFINITY;
      } else {
         int var4 = (int)Math.floor(var3 + 0.01F);
         if (var0.getFocus() == GuardJobConfig.Focus.PATROL && var0.hasPatrolRoute()) {
            return distanceSqToRoute(var1, var2, var4, var0.getPatrolRoute());
         } else {
            GuardJobConfig.GuardPost var5 = var0.getGuardPost();
            return var5 != null && var5.getZ() == var4
               ? distanceSqToRectangle(var1, var2, var5.getMinX(), var5.getMinY(), var5.getMaxX(), var5.getMaxY())
               : Float.POSITIVE_INFINITY;
         }
      }
   }

   private static boolean hasAssignment(GuardJobConfig var0) {
      if (var0 == null) {
         return false;
      } else {
         return var0.getFocus() == GuardJobConfig.Focus.PATROL ? var0.hasPatrolRoute() : var0.hasGuardPost();
      }
   }

   private static GuardCombatCoordinator.ThreatPoint threatPoint(Blackboard var0) {
      IsoMovingObject var1 = var0.getMovingObject("bestTarget");
      if (var1 != null) {
         return new GuardCombatCoordinator.ThreatPoint(var1.getX(), var1.getY(), var1.getZ());
      } else {
         ThreatAwareness.MemoryPoint var2 = ThreatAwareness.bestActiveMemory(var0);
         return var2 != null && var2.isFinite() ? new GuardCombatCoordinator.ThreatPoint(var2.x, var2.y, var2.z) : null;
      }
   }

   private static boolean isAssignedGuard(IsoNPC var0) {
      return var0 != null
         && var0.getNPCData() != null
         && NPCManager.isBaseResident(var0.getNPCData())
         && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.GUARD;
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null && var0.getNPCId() != null ? var0.getNPCId() : "";
   }

   private static final class ThreatPoint {
      private final float x;
      private final float y;
      private final float z;

      private ThreatPoint(float var1, float var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }
   }
}
