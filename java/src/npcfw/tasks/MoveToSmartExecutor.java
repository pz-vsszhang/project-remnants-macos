package npcfw.tasks;

import npcfw.ai.bt.Blackboard;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.debug.PathfindingDebug;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;

public class MoveToSmartExecutor implements NPCTaskExecutor {
   private static final String TASK_TYPE = "MoveToSmart";
   private static final String NAV_PREFIX = "moveToSmart";
   private static final float ARRIVAL_DIST = 0.45F;
   private static final float ARRIVAL_DIST_SQ = 0.20249999F;
   private static final float PRECISE_ARRIVAL_DIST = 0.12F;
   private static final float PRECISE_ARRIVAL_DIST_SQ = 0.0144F;
   private static final float WALK_DIST_SQ = 25.0F;
   private static final float MAX_SWEPT_STEP_SQ = 16.0F;
   private static final String KEY_TARGET_OBJECT_X = "smart.objectX";
   private static final String KEY_TARGET_OBJECT_Y = "smart.objectY";
   private static final String KEY_TARGET_OBJECT_Z = "smart.objectZ";
   private static final String KEY_PREVIOUS_X = "smart.previousX";
   private static final String KEY_PREVIOUS_Y = "smart.previousY";
   private static final String KEY_PREVIOUS_Z = "smart.previousZ";

   @Override
   public String getTaskType() {
      return "MoveToSmart";
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      PathfindingDebug.event("move-start", var1, taskSummary(var2));
      this.clearRoute(var1);
      boolean var3 = var2.targetObject != null ? this.resolveMovingTarget(var1, var2) : this.resolveFinalTarget(var1, var2);
      if (!var3) {
         this.terminalFailure(var1, var2, "destination is invalid");
      } else {
         this.rememberTargetObject(var2);
         this.rememberPosition(var1, var2);
         if (this.arrived(var1, var2)) {
            this.complete(var1, var2);
         }
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      if (!var2.isDone()) {
         if (this.movingTargetChanged(var1, var2)) {
            if (!this.resolveMovingTarget(var1, var2)) {
               PathfindingDebug.event("move-target-invalid", var1, taskSummary(var2));
               this.terminalFailure(var1, var2, "moving destination became invalid");
               return;
            }

            this.rememberPosition(var1, var2);
         }

         if (this.arrived(var1, var2)) {
            PathfindingDebug.event("move-arrived", var1, taskSummary(var2));
            this.complete(var1, var2);
         } else if (!(var1 instanceof IsoNPC)) {
            this.terminalFailure(var1, var2, "navigator requires IsoNPC");
         } else {
            Blackboard var4 = ((IsoNPC)var1).getBlackboard();
            NavMover.moveToward(var1, var4, "moveToSmart", var2.targetX, var2.targetY, targetZ(var2), this.shouldRun(var1, var2));
            if (this.arrived(var1, var2)) {
               this.complete(var1, var2);
            } else if (NavMover.isUnreachable(var4, "moveToSmart")) {
               PathfindingDebug.event("move-unreachable", var1, taskSummary(var2) + " nullStreak=" + var4.getInt("moveToSmart.nullStreak", 0));
               this.terminalFailure(var1, var2, "no traversable route");
            } else {
               this.rememberPosition(var1, var2);
            }
         }
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      PathfindingDebug.event("move-cancel", var1, taskSummary(var2));
      this.stop(var1);
      this.clearRoute(var1);
   }

   private boolean resolveFinalTarget(IsoPlayer var1, NPCTask var2) {
      if (var1 == null || var2 == null || !Float.isFinite(var2.targetX) || !Float.isFinite(var2.targetY) || !Float.isFinite(var2.targetZ)) {
         return false;
      } else if (NPCMoveTargets.requiresPreciseArrival(var2)) {
         return true;
      } else {
         NPCMoveTargets.Point var3 = NPCMoveTargets.resolveInteractionPoint(
            var1, var2.targetX, var2.targetY, var2.targetZ, NPCMoveTargets.allowTargetSquare(var2, true)
         );
         if (var3 == null) {
            return !NPCMoveTargets.isInteractionTarget(var2);
         } else {
            setTarget(var2, var3);
            return true;
         }
      }
   }

   private boolean resolveMovingTarget(IsoPlayer var1, NPCTask var2) {
      if (var2.targetObject == null) {
         return true;
      } else {
         NPCMoveTargets.Point var3 = NPCMoveTargets.resolveInteractionPoint(
            var1, var2.targetObject.getX(), var2.targetObject.getY(), (float)NavGrid.levelOf(var2.targetObject), false
         );
         if (var3 == null) {
            return false;
         } else {
            setTarget(var2, var3);
            this.rememberTargetObject(var2);
            return true;
         }
      }
   }

   private void terminalFailure(IsoPlayer var1, NPCTask var2, String var3) {
      this.stop(var1);
      this.clearRoute(var1);
      DebugLog.log("[NPCFW] MoveToSmart route failure (" + var3 + ") to " + var2.targetX + "," + var2.targetY + "," + targetZ(var2) + sourceSuffix(var2));
      if (var1 instanceof IsoNPC && !Boolean.TRUE.equals(var2.getExtra("corpseHaul"))) {
         GibberishBridge.emit((IsoNPC)var1, "Pathfinding|Cannot find a route to the destination");
      }

      PathfindingDebug.event("move-failed", var1, taskSummary(var2) + " reason=" + var3);
      var2.fail();
   }

   private void complete(IsoPlayer var1, NPCTask var2) {
      PathfindingDebug.event("move-complete", var1, taskSummary(var2));
      this.stop(var1);
      this.clearRoute(var1);
      var2.complete();
   }

   private void clearRoute(IsoPlayer var1) {
      if (var1 instanceof IsoNPC) {
         NavMover.clear(((IsoNPC)var1).getBlackboard(), "moveToSmart");
      }
   }

   private boolean shouldRun(IsoPlayer var1, NPCTask var2) {
      float var3 = var2.targetX - var1.getX();
      float var4 = var2.targetY - var1.getY();
      return !var1.isDraggingCorpse() && !NPCMoveTargets.isWalkOnly(var2) && var3 * var3 + var4 * var4 > 25.0F;
   }

   private boolean arrived(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var2 != null && currentZ(var1) == targetZ(var2)) {
         if (NPCMoveTargets.requiresPreciseArrival(var2)
            || !NPCMoveTargets.isOnTargetTile(var1, var2.targetX, var2.targetY, targetZ(var2)) && !this.crossedTargetTile(var1, var2)) {
            float var3 = var1.getX() - var2.targetX;
            float var4 = var1.getY() - var2.targetY;
            float var5 = NPCMoveTargets.requiresPreciseArrival(var2) ? 0.0144F : 0.20249999F;
            return var3 * var3 + var4 * var4 <= var5 && NavPath.lineWalkable(var1.getX(), var1.getY(), var2.targetX, var2.targetY, targetZ(var2));
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private boolean crossedTargetTile(IsoPlayer var1, NPCTask var2) {
      Object var3 = var2.getExtra("smart.previousX");
      Object var4 = var2.getExtra("smart.previousY");
      Object var5 = var2.getExtra("smart.previousZ");
      if (var3 instanceof Number && var4 instanceof Number && var5 instanceof Number && ((Number)var5).intValue() == targetZ(var2)) {
         float var6 = ((Number)var3).floatValue();
         float var7 = ((Number)var4).floatValue();
         float var8 = var1.getX() - var6;
         float var9 = var1.getY() - var7;
         return var8 * var8 + var9 * var9 <= 16.0F
            && NPCMoveTargets.segmentIntersectsTargetTile(var6, var7, var1.getX(), var1.getY(), var2.targetX, var2.targetY);
      } else {
         return false;
      }
   }

   private void rememberPosition(IsoPlayer var1, NPCTask var2) {
      var2.setExtra("smart.previousX", var1.getX());
      var2.setExtra("smart.previousY", var1.getY());
      var2.setExtra("smart.previousZ", currentZ(var1));
   }

   private boolean movingTargetChanged(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var2 != null && var2.targetObject != null) {
         int var3 = (int)Math.floor(var2.targetObject.getX());
         int var4 = (int)Math.floor(var2.targetObject.getY());
         int var5 = NavGrid.levelOf(var2.targetObject);
         return var3 != integer(var2, "smart.objectX", var3) || var4 != integer(var2, "smart.objectY", var4) || var5 != integer(var2, "smart.objectZ", var5);
      } else {
         return false;
      }
   }

   private void rememberTargetObject(NPCTask var1) {
      if (var1 != null && var1.targetObject != null) {
         var1.setExtra("smart.objectX", (int)Math.floor(var1.targetObject.getX()));
         var1.setExtra("smart.objectY", (int)Math.floor(var1.targetObject.getY()));
         var1.setExtra("smart.objectZ", NavGrid.levelOf(var1.targetObject));
      }
   }

   private void stop(IsoPlayer var1) {
      if (var1 != null) {
         NPCMovementUtil.stopMovement(var1, true);

         try {
            var1.setMoving(false);
         } catch (Throwable var5) {
         }

         try {
            var1.setVariable("bMoving", false);
         } catch (Throwable var4) {
         }

         try {
            var1.setVariable("bPathfind", false);
         } catch (Throwable var3) {
         }
      }
   }

   private static void setTarget(NPCTask var0, NPCMoveTargets.Point var1) {
      var0.targetX = var1.x;
      var0.targetY = var1.y;
      var0.targetZ = var1.z;
   }

   private static int currentZ(IsoPlayer var0) {
      return NavGrid.levelOf(var0);
   }

   private static int targetZ(NPCTask var0) {
      return NavGrid.levelOf(var0.targetZ);
   }

   private static int integer(NPCTask var0, String var1, int var2) {
      Object var3 = var0.getExtra(var1);
      return var3 instanceof Number ? ((Number)var3).intValue() : var2;
   }

   private static String sourceSuffix(NPCTask var0) {
      String var1 = var0.getExtraString("source", "");
      return var1.isEmpty() ? "" : " source=" + var1;
   }

   private static String taskSummary(NPCTask var0) {
      return var0 == null
         ? "task=null"
         : "type="
            + var0.type
            + " status="
            + var0.status
            + " source="
            + var0.getExtraString("source", "-")
            + " target="
            + var0.targetX
            + ","
            + var0.targetY
            + ","
            + var0.targetZ;
   }
}
