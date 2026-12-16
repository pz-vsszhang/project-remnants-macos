package npcfw.safehouse;

import java.util.Map;
import java.util.WeakHashMap;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.CharacterStat;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;

public final class SafehouseWorkRestController {
   private static final float START_ENDURANCE = 0.25F;
   private static final float RESUME_ENDURANCE = 0.96F;
   private static final long MIN_REST_MS = 12000L;
   private static final long SIT_TIMEOUT_MS = 6000L;
   private static final long GET_UP_TIMEOUT_MS = 3000L;
   private static final int CORPSE_REST_RADIUS_SQ = 16;
   private static final int REST_SEARCH_RADIUS = 12;
   private static final int MAX_PATH_CHECKS = 12;
   private static final String REST_MOVE_SOURCE = "safehouseWorkRest";
   private static final Map<IsoNPC, SafehouseWorkRestController.Session> SESSIONS = new WeakHashMap<>();

   private SafehouseWorkRestController() {
   }

   public static synchronized boolean shouldBegin(IsoNPC var0) {
      return var0 != null && NPCManager.isBaseResident(var0) && !SESSIONS.containsKey(var0) && endurance(var0) <= 0.25F;
   }

   public static synchronized boolean isActive(IsoNPC var0) {
      return var0 != null && SESSIONS.containsKey(var0);
   }

   public static synchronized boolean tick(IsoNPC var0, String var1) {
      if (var0 == null || var0.isDead() || var0.isAsleep()) {
         cancel(var0, true);
         return false;
      } else if (!NPCManager.isBaseResident(var0)) {
         cancel(var0, true);
         return tickExitRecovery(var0);
      } else {
         SafehouseWorkRestController.Session var2 = SESSIONS.get(var0);
         long var3 = System.currentTimeMillis();
         if (var2 == null) {
            if (endurance(var0) > 0.25F) {
               return false;
            }

            var2 = new SafehouseWorkRestController.Session(var3);
            SESSIONS.put(var0, var2);
            var0.getTaskRunner().reset(var0);
            var2.phase = SafehouseWorkRestController.Phase.MOVING;
         }

         setTask(var0, var1);

         try {
            var0.exitCombatStance();
         } catch (Throwable var7) {
         }

         if (var2.phase != SafehouseWorkRestController.Phase.MOVING && var2.phase != SafehouseWorkRestController.Phase.EXITING && var3 >= var2.nextSafetyCheck) {
            var2.nextSafetyCheck = var3 + 2000L;
            if (!clearOfCorpses(var0)) {
               var0.setIsResting(false);
               var0.setVariable("forceGetUp", true);
               var2.phase = SafehouseWorkRestController.Phase.MOVING;
            }
         }

         if (var2.phase != SafehouseWorkRestController.Phase.MOVING) {
            NPCMovementUtil.stopMovement(var0, true);
            if (var2.phase == SafehouseWorkRestController.Phase.SITTING) {
               if (var0.isSitOnGround()) {
                  var2.phase = SafehouseWorkRestController.Phase.RESTING;
                  var2.phaseStartedAtMs = var3;
                  var0.setIsResting(true);
                  return true;
               } else {
                  if (var3 - var2.lastSitRequestAtMs >= 6000L && !sitTransitionActive(var0)) {
                     requestSit(var0, var2, var3);
                  }

                  return true;
               }
            } else if (var2.phase != SafehouseWorkRestController.Phase.RESTING) {
               return tickExitRecovery(var0);
            } else if (var0.isSitOnGround()) {
               var0.setIsResting(true);
               long var5 = var3 - var2.phaseStartedAtMs;
               if (shouldResume(endurance(var0), var5)) {
                  var0.setIsResting(false);
                  var0.setVariable("forceGetUp", true);
                  var2.phase = SafehouseWorkRestController.Phase.EXITING;
                  var2.phaseStartedAtMs = var3;
               }

               return true;
            } else if (sitTransitionActive(var0)) {
               return true;
            } else {
               var2.phase = SafehouseWorkRestController.Phase.SITTING;
               requestSit(var0, var2, var3);
               return true;
            }
         } else if (var2.moveTask == null && !isSeated(var0) && shouldResume(endurance(var0), var3 - var2.phaseStartedAtMs)) {
            forceClear(var0);
            SESSIONS.remove(var0);
            return false;
         } else if (var2.moveTask == null && var3 < var2.nextSafetyCheck) {
            return true;
         } else {
            if (NPCMoveTargets.isAtPoint(var0, var2.restPoint, 2.25F) || var2.moveTask == null || var2.moveTask.isDone()) {
               var0.getTaskRunner().reset(var0);
               var2.moveTask = null;
               if (!clearOfCorpses(var0)) {
                  if (var3 >= var2.nextSafetyCheck) {
                     var2.nextSafetyCheck = var3 + 2000L;
                     queueMoveAwayFromCorpse(var0, var2);
                  }

                  return true;
               }

               var2.phase = SafehouseWorkRestController.Phase.SITTING;
               NPCMovementUtil.stopMovement(var0, true);
               requestSit(var0, var2, var3);
            }

            return true;
         }
      }
   }

   public static synchronized void cancel(IsoNPC var0, boolean var1) {
      if (var0 != null) {
         SafehouseWorkRestController.Session var2 = SESSIONS.get(var0);
         if (var2 != null && var2.phase == SafehouseWorkRestController.Phase.MOVING) {
            var0.getTaskRunner().reset(var0);
            NPCMovementUtil.stopMovement(var0, true);
         }

         var1 = var1 && !var0.isDead() && !var0.isAsleep();

         try {
            var0.setIsResting(false);
         } catch (Throwable var9) {
         }

         if (var1 && isSeated(var0)) {
            long var3 = System.currentTimeMillis();
            SafehouseWorkRestController.Session var5 = SESSIONS.get(var0);
            if (var5 == null) {
               var5 = new SafehouseWorkRestController.Session(var3);
               SESSIONS.put(var0, var5);
            }

            if (var5.phase != SafehouseWorkRestController.Phase.EXITING) {
               var5.phase = SafehouseWorkRestController.Phase.EXITING;
               var5.phaseStartedAtMs = var3;
            }

            try {
               var0.setVariable("forceGetUp", true);
            } catch (Throwable var7) {
            }
         } else {
            SESSIONS.remove(var0);

            try {
               var0.clearVariable("forceGetUp");
            } catch (Throwable var8) {
            }
         }
      }
   }

   public static synchronized boolean tickExitRecovery(IsoNPC var0) {
      SafehouseWorkRestController.Session var1 = var0 != null ? SESSIONS.get(var0) : null;
      if (var1 == null || var1.phase != SafehouseWorkRestController.Phase.EXITING) {
         return false;
      } else if (!var0.isDead() && !var0.isAsleep()) {
         NPCMovementUtil.stopMovement(var0, true);
         if (isSeated(var0) && System.currentTimeMillis() - var1.phaseStartedAtMs < 3000L) {
            try {
               var0.setVariable("forceGetUp", true);
            } catch (Throwable var3) {
            }

            return true;
         } else {
            forceClear(var0);
            SESSIONS.remove(var0);
            return false;
         }
      } else {
         SESSIONS.remove(var0);

         try {
            var0.setIsResting(false);
         } catch (Throwable var5) {
         }

         try {
            var0.clearVariable("forceGetUp");
         } catch (Throwable var4) {
         }

         return false;
      }
   }

   public static synchronized void reset() {
      for (IsoNPC var1 : SESSIONS.keySet()) {
         forceClear(var1);
      }

      SESSIONS.clear();
   }

   public static boolean shouldResume(float var0, long var1) {
      return var1 >= 12000L && var0 >= 0.96F;
   }

   private static boolean queueMoveAwayFromCorpse(IsoNPC var0, SafehouseWorkRestController.Session var1) {
      NPCMoveTargets.Point var2 = findRestPointAwayFromCorpse(var0);
      if (var2 == null) {
         return false;
      } else {
         NPCTask var3 = NPCMoveTargets.moveToInteractionPoint(var2, "safehouseWorkRest");
         NPCMoveTargets.markWalkOnly(var3);
         var0.getTaskRunner().addTask(var0, var3);
         var1.phase = SafehouseWorkRestController.Phase.MOVING;
         var1.restPoint = var2;
         var1.moveTask = var3;
         return true;
      }
   }

   private static NPCMoveTargets.Point findRestPointAwayFromCorpse(IsoNPC var0) {
      FactionBase var1 = SafehouseManager.getInstance().getBaseForNPC(var0);
      FactionBase.CorpseZone var2 = var1 != null ? var1.corpseZone : null;
      if (var0 != null && !clearOfCorpses(var0) && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         NPCMoveTargets.Point var3 = scanRestPoint(var0, var1, var2, false);
         return var3 != null ? var3 : scanRestPoint(var0, var1, var2, true);
      } else {
         return null;
      }
   }

   private static NPCMoveTargets.Point scanRestPoint(IsoNPC var0, FactionBase var1, FactionBase.CorpseZone var2, boolean var3) {
      IsoCell var4 = IsoWorld.instance.currentCell;
      int var5 = (int)Math.floor(var0.getX());
      int var6 = (int)Math.floor(var0.getY());
      int var7 = NavGrid.levelOf(var0);
      int var8 = 0;

      for (int var9 = 1; var9 <= 12; var9++) {
         for (int var10 = -var9; var10 <= var9; var10++) {
            for (int var11 = -var9; var11 <= var9; var11++) {
               if (Math.abs(var10) == var9 || Math.abs(var11) == var9) {
                  int var12 = var5 + var10;
                  int var13 = var6 + var11;
                  if (awayFromCorpseZone(var12, var13, var7, var2) && inside(var1, var12, var13, var7)) {
                     IsoGridSquare var14 = var4.getGridSquare(var12, var13, var7);
                     if (safeRestSquare(var0, var14, var3)) {
                        if (++var8 > 12) {
                           return null;
                        }

                        try {
                           if (NPCPathfinder.canPlanRoute(var0, var5, var6, var7, var12, var13, var7)) {
                              return new NPCMoveTargets.Point(var12 + 0.5F, var13 + 0.5F, var7);
                           }
                        } catch (Throwable var16) {
                        }
                     }
                  }
               }
            }
         }
      }

      return null;
   }

   private static boolean safeRestSquare(IsoNPC var0, IsoGridSquare var1, boolean var2) {
      if (var1 != null
         && NavGrid.isNavigationFloor(var1)
         && !var1.HasStairs()
         && (var2 || !var1.isOutside())
         && var1.getFire() == null
         && isAwayFromCorpses(var1)
         && var1.isFree(true)) {
         try {
            return var0.canStandAt(var1.getX() + 0.5F, var1.getY() + 0.5F, var1.getZ());
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean inside(FactionBase var0, int var1, int var2, int var3) {
      if (var0 != null && var3 >= Math.min(var0.minZ, var0.maxZ) && var3 <= Math.max(var0.minZ, var0.maxZ)) {
         for (FactionBase.Area var5 : var0.areas) {
            if (var5 != null && var1 >= var5.minX && var1 <= var5.maxX && var2 >= var5.minY && var2 <= var5.maxY) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean clearOfCorpses(IsoNPC var0) {
      FactionBase var1 = SafehouseManager.getInstance().getBaseForNPC(var0);
      return awayFromCorpseZone((int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), NavGrid.levelOf(var0), var1 != null ? var1.corpseZone : null)
         && isAwayFromCorpses(var0.getCurrentSquare());
   }

   public static boolean isAwayFromCorpses(IsoGridSquare var0) {
      if (var0 != null && var0.getCell() != null) {
         for (int var1 = -3; var1 <= 3; var1++) {
            for (int var2 = -3; var2 <= 3; var2++) {
               if (var1 * var1 + var2 * var2 < 16) {
                  IsoGridSquare var3 = var0.getCell().getGridSquare(var0.getX() + var1, var0.getY() + var2, var0.getZ());
                  if (var3 != null && var3.getDeadBody() != null) {
                     return false;
                  }
               }
            }
         }

         return true;
      } else {
         return false;
      }
   }

   static boolean awayFromCorpseZone(int var0, int var1, int var2, FactionBase.CorpseZone var3) {
      if (var3 != null && var2 == var3.z) {
         int var4 = var0 - var3.x;
         int var5 = var1 - var3.y;
         return var4 * var4 + var5 * var5 >= 16;
      } else {
         return true;
      }
   }

   private static void requestSit(IsoNPC var0, SafehouseWorkRestController.Session var1, long var2) {
      try {
         var0.clearVariable("forceGetUp");
         if (var1.lastSitRequestAtMs == 0L) {
            var0.clearVariable("SitGroundStarted");
         }

         var0.reportEvent("EventSitOnGround");
      } catch (Throwable var5) {
      }

      var1.lastSitRequestAtMs = var2;
   }

   private static boolean sitTransitionActive(IsoNPC var0) {
      try {
         return var0.getVariableBoolean("SitGroundStarted") && !var0.getVariableBoolean("forceGetUp");
      } catch (Throwable var2) {
         return false;
      }
   }

   private static void forceClear(IsoNPC var0) {
      try {
         var0.setIsResting(false);
      } catch (Throwable var4) {
      }

      try {
         var0.setSitOnGround(false);
      } catch (Throwable var3) {
      }

      try {
         var0.clearVariable("forceGetUp");
      } catch (Throwable var2) {
      }
   }

   private static boolean isSeated(IsoNPC var0) {
      try {
         return var0 != null && (var0.isSittingOnFurniture() || var0.isSitOnGround());
      } catch (Throwable var2) {
         return false;
      }
   }

   private static float endurance(IsoNPC var0) {
      try {
         return var0.getStats().get(CharacterStat.ENDURANCE);
      } catch (Throwable var2) {
         return 1.0F;
      }
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1;
      }
   }

   private static enum Phase {
      MOVING,
      SITTING,
      RESTING,
      EXITING;
   }

   private static final class Session {
      SafehouseWorkRestController.Phase phase = SafehouseWorkRestController.Phase.SITTING;
      long phaseStartedAtMs;
      long lastSitRequestAtMs;
      long nextSafetyCheck;
      NPCMoveTargets.Point restPoint;
      NPCTask moveTask;

      Session(long var1) {
         this.phaseStartedAtMs = var1;
      }
   }
}
