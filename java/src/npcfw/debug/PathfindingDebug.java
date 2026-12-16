package npcfw.debug;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Stack;
import npcfw.ai.bt.Blackboard;
import npcfw.core.IsoNPC;
import npcfw.nav.PlayerAvoidanceSteering;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.core.skinnedmodel.animation.AnimationMultiTrack;
import zombie.core.skinnedmodel.animation.AnimationPlayer;
import zombie.core.skinnedmodel.animation.AnimationTrack;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;
import zombie.pathfind.Path;
import zombie.pathfind.PathFindBehavior2;

public final class PathfindingDebug {
   private static final Object LOCK = new Object();
   private static final Map<String, String> STATES = new HashMap<>();
   private static volatile String selectedNpcKey;
   private static File selectedFile;
   private static BufferedWriter writer;
   private static WeakReference<IsoZombie> recentZombie = new WeakReference<>(null);
   private static long recentZombieAtMs;
   private static long animationSampleIndex;

   private PathfindingDebug() {
   }

   public static boolean isEnabled(IsoPlayer var0) {
      String var1 = npcKey(var0);
      return var1 != null && var1.equals(selectedNpcKey);
   }

   public static boolean toggle(IsoPlayer var0) {
      if (!(var0 instanceof IsoNPC)) {
         return false;
      } else {
         synchronized (LOCK) {
            if (isEnabled(var0)) {
               emit("debug-stop", var0, "file=" + selectedFile);
               closeWriter();
               selectedNpcKey = null;
               selectedFile = null;
               STATES.clear();
               recentZombie = new WeakReference<>(null);
               recentZombieAtMs = 0L;
               animationSampleIndex = 0L;
               return false;
            } else {
               closeWriter();
               selectedNpcKey = npcKey(var0);
               selectedFile = logFile(var0);
               STATES.clear();
               recentZombie = new WeakReference<>(null);
               recentZombieAtMs = 0L;
               animationSampleIndex = 0L;
               ensureWriter();
               emit("debug-start", var0, "file=" + selectedFile);
               return true;
            }
         }
      }
   }

   public static boolean setEnabled(IsoPlayer var0, boolean var1) {
      if (!var1) {
         if (isEnabled(var0)) {
            toggle(var0);
         }

         return false;
      } else {
         return isEnabled(var0) || toggle(var0);
      }
   }

   public static String getPath(IsoPlayer var0) {
      File var1 = isEnabled(var0) ? selectedFile : logFile(var0);
      return var1 != null ? var1.getAbsolutePath() : "NPCFW_character_debug.log";
   }

   public static void event(String var0, IsoPlayer var1, String var2) {
      if (isEnabled(var1)) {
         emit(var0, var1, var2);
      }
   }

   public static void heartbeat(String var0, IsoPlayer var1, String var2) {
      if (isEnabled(var1)) {
         state("route:" + var0, "route-state", var1, semanticRouteState(var2), "owner=" + var0 + " " + var2);
      }
   }

   public static void observe(IsoNPC var0) {
      if (isEnabled(var0)) {
         animationFrame(var0, "pre-ai");
         String var1 = "IDLE";

         try {
            if (var0.getNPCData() != null && var0.getNPCData().currentSafehouseTask != null) {
               var1 = var0.getNPCData().currentSafehouseTask;
            }
         } catch (Throwable var11) {
         }

         state("activity", "activity-state", var0, var1, "activity=" + var1);
         NPCTask var2 = null;
         int var3 = 0;

         try {
            var2 = var0.getTaskRunner().getActiveTask();
            var3 = var0.getTaskRunner().getTaskQueue().size();
         } catch (Throwable var10) {
         }

         String var4 = task(var2) + " queued=" + var3;
         state("task", "task-state", var0, var4, var4);
         String var5 = "unknown";

         try {
            var5 = String.valueOf(var0.getBlackboard().getOrder());
         } catch (Throwable var9) {
         }

         state("order", "order-state", var0, var5, "order=" + var5);
         String var6 = square(var0);
         state("square", "tile-enter", var0, squareCoordinates(var0), var6);
         String var7 = pathFindState(var0);
         state("engine-path", "engine-path", var0, var7, var7);
         String var8 = "input="
            + sector(var0.playerMoveDir)
            + " actual="
            + sector(safeActualMovement(var0))
            + " run="
            + safeRunning(var0)
            + " blocked="
            + safeBlocked(var0)
            + " collision="
            + collision(var0);
         state("engine-move", "engine-movement", var0, var8, var8);
      }
   }

   public static void animationFrame(IsoNPC var0, String var1) {
      if (isEnabled(var0)) {
         try {
            long var2 = System.currentTimeMillis();
            Blackboard var4 = var0.getBlackboard();
            IsoMovingObject var5 = var4 != null ? var4.getMovingObject("bestTarget") : null;
            IsoZombie var6 = var5 instanceof IsoZombie ? (IsoZombie)var5 : null;
            if (var6 == null && var0.targetOnGround instanceof IsoZombie) {
               var6 = (IsoZombie)var0.targetOnGround;
            }

            if (var6 != null) {
               recentZombie = new WeakReference<>(var6);
               recentZombieAtMs = var2;
            } else if (var2 - recentZombieAtMs <= 5000L) {
               var6 = recentZombie.get();
            } else {
               recentZombie = new WeakReference<>(null);
            }

            AIBrainPlayerControlVars var7 = NPCMovementUtil.getVars(var0);
            StringBuilder var8 = new StringBuilder(768)
               .append(" phase=")
               .append(safe(var1))
               .append(" pos=")
               .append(round(var0.getX()))
               .append(',')
               .append(round(var0.getY()))
               .append(',')
               .append(round(var0.getZ()))
               .append(" state=")
               .append(safe(var0.getCurrentStateName()))
               .append('/')
               .append(safe(var0.getCurrentActionContextStateName()))
               .append('/')
               .append(safe(var0.getAnimationStateName()))
               .append(" combat=")
               .append(var4 != null && var4.getBool("inCombat", false))
               .append(" enemies=")
               .append(var4 != null ? var4.getInt("enemyCount", 0) : 0)
               .append(" attackAnim=")
               .append(var0.isPerformingAttackAnimation())
               .append(" shoveAnim=")
               .append(var0.isPerformingShoveAnimation())
               .append(" attackStarted=")
               .append(var0.isAttackStarted())
               .append(" initiateAttack=")
               .append(var7 != null && var7.initiateAttack)
               .append(" doShove=")
               .append(var0.isDoShove())
               .append(" aimFloor=")
               .append(var0.isAimAtFloor())
               .append(" pendingMs=")
               .append(var4 != null ? Math.max(0L, var4.getLong("melee.attackPendingUntil", 0L) - var2) : 0L)
               .append(" aimHeldMs=")
               .append(var4 != null && var4.getLong("melee.aimStartedAt", 0L) > 0L ? var2 - var4.getLong("melee.aimStartedAt", 0L) : 0L)
               .append(" meleeDelay=")
               .append(round(var0.getMeleeDelay()))
               .append(" recoilDelay=")
               .append(round(var0.getRecoilDelay()))
               .append(" attackCancelled=")
               .append(var0.isAttackCollisionCancelled())
               .append(" hitRecovery=")
               .append(var0.isCombatAttackInterrupted())
               .append(" bestTarget=")
               .append(reference(var5))
               .append(" groundTarget=")
               .append(reference(var0.targetOnGround));
            InventoryItem var9 = var0.getPrimaryHandItem();
            InventoryItem var10 = var0.getSecondaryHandItem();
            var8.append(" primary=")
               .append(var9 != null ? safe(var9.getFullType()) : "none")
               .append(" secondary=")
               .append(var10 != null ? safe(var10.getFullType()) : "none")
               .append(" sameHands=")
               .append(var9 != null && var9 == var10)
               .append(" twoHandWeapon=")
               .append(var9 instanceof HandWeapon && ((HandWeapon)var9).isTwoHandWeapon())
               .append(" weaponVar=")
               .append(safe(var0.getVariableString("Weapon")))
               .append(" attackTypeVar=")
               .append(safe(var0.getVariableString("AttackType")))
               .append(" aimFloorVar=")
               .append(safe(var0.getVariableString("AimFloorAnim")))
               .append(" groundAttackVar=")
               .append(safe(var0.getVariableString("NPCFWWeaponGroundAttack")))
               .append(" stompTargetVar=")
               .append(safe(var0.getVariableString("NPCFWStompTargetId")));
            if (var6 != null) {
               float var11 = var6.getX() - var0.getX();
               float var12 = var6.getY() - var0.getY();
               var8.append(" zombie=")
                  .append(reference(var6))
                  .append(" zombieDist=")
                  .append(round((float)Math.sqrt(var11 * var11 + var12 * var12)))
                  .append(" zombiePos=")
                  .append(round(var6.getX()))
                  .append(',')
                  .append(round(var6.getY()))
                  .append(',')
                  .append(round(var6.getZ()))
                  .append(" zombieState=")
                  .append(safe(var6.getCurrentStateName()))
                  .append('/')
                  .append(safe(var6.getAnimationStateName()))
                  .append(" zombieKnocked=")
                  .append(var6.isKnockedDown())
                  .append(" zombieFloor=")
                  .append(var6.isOnFloor())
                  .append(" zombieProne=")
                  .append(var6.isProne())
                  .append(" zombieGettingUp=")
                  .append(var6.isGettingUp())
                  .append(" zombieDead=")
                  .append(var6.isDead());
            } else {
               var8.append(" zombie=none");
            }

            appendAnimationTracks(var8, var0);
            synchronized (LOCK) {
               if (!isEnabled(var0)) {
                  return;
               }

               ensureWriter();
               if (writer == null) {
                  return;
               }

               writer.write(
                  "[NPCFW-CHAR] "
                     + timestamp()
                     + " kind=anim-frame sample="
                     + ++animationSampleIndex
                     + " npc="
                     + reference(var0)
                     + " id="
                     + safe(var0.getNPCId())
                     + var8
               );
               writer.newLine();
               writer.flush();
            }
         } catch (Throwable var15) {
            state(
               "animation-capture-error",
               "animation-capture-error",
               var0,
               var15.getClass().getName(),
               "phase=" + safe(var1) + " error=" + var15.getClass().getSimpleName()
            );
         }
      }
   }

   private static void appendAnimationTracks(StringBuilder var0, IsoNPC var1) {
      try {
         AnimationPlayer var2 = var1.getAnimationPlayer();
         if (var2 == null) {
            var0.append(" tracks=none");
            return;
         }

         var0.append(" animAngle=").append(round(var2.getAngle())).append(" renderedAngle=").append(round(var2.getRenderedAngle()));
         AnimationMultiTrack var3 = var2.getMultiTrack();
         if (var3 == null) {
            var0.append(" tracks=none");
            return;
         }

         int var4 = var3.getTrackCount();
         var0.append(" tracks=").append(var4).append('[');

         for (int var5 = 0; var5 < Math.min(var4, 16); var5++) {
            AnimationTrack var6 = var3.getTrackAt(var5);
            if (var5 > 0) {
               var0.append('|');
            }

            if (var6 == null) {
               var0.append("null");
            } else {
               String var7 = var6.getClip() != null ? var6.getClip().name : var6.getName();
               var0.append(var6.getId())
                  .append(':')
                  .append(safe(var7))
                  .append('@')
                  .append(round(var6.getCurrentTrackTime()))
                  .append('/')
                  .append(round(var6.getDuration()))
                  .append(':')
                  .append(round(var6.getBlendWeight()))
                  .append(':')
                  .append(var6.getLayerIdx())
                  .append(':')
                  .append(var6.isPlaying)
                  .append(':')
                  .append(var6.isPrimary);
            }
         }

         if (var4 > 16) {
            var0.append("|+").append(var4 - 16);
         }

         var0.append(']');
      } catch (Throwable var8) {
         var0.append(" tracksError=").append(var8.getClass().getSimpleName());
      }
   }

   public static void movement(IsoPlayer var0, String var1, Vector2 var2, Vector2 var3, String var4) {
      if (isEnabled(var0)) {
         String var5 = movementCaller();
         String var6 = safe(var1) + "|" + safe(var4) + "|" + sector(var2) + "|" + sector(var3) + "|" + var5;
         state(
            "manual-movement",
            "movement",
            var0,
            var6,
            "owner="
               + safe(var1)
               + " result="
               + safe(var4)
               + " caller="
               + var5
               + " requested="
               + vector(var2)
               + " applied="
               + vector(var3)
               + " avoidance="
               + PlayerAvoidanceSteering.debugState(var0)
         );
      }
   }

   private static void state(String var0, String var1, IsoPlayer var2, String var3, String var4) {
      String var5;
      synchronized (LOCK) {
         var5 = STATES.put(var0, var3);
      }

      if (!var3.equals(var5)) {
         emit(var1, var2, var4);
      }
   }

   private static String semanticRouteState(String var0) {
      if (var0 != null && !var0.trim().isEmpty()) {
         StringBuilder var1 = new StringBuilder();

         for (String var5 : var0.trim().split("\\s+")) {
            if (!var5.startsWith("dist=")
               && !var5.startsWith("checkpointDist=")
               && !var5.startsWith("steer=")
               && !var5.startsWith("dir=")
               && !var5.startsWith("applied=")
               && !var5.startsWith("remaining=")
               && !var5.startsWith("cooldown=")
               && !var5.startsWith("repath=")) {
               if (var1.length() > 0) {
                  var1.append(' ');
               }

               var1.append(var5);
            }
         }

         return var1.toString();
      } else {
         return "";
      }
   }

   private static void emit(String var0, IsoPlayer var1, String var2) {
      if (isEnabled(var1)) {
         String var3 = "[NPCFW-CHAR] " + timestamp() + " kind=" + safe(var0) + " " + describe(var1) + (var2 != null && !var2.isEmpty() ? " " + var2 : "");
         synchronized (LOCK) {
            ensureWriter();
            if (writer != null) {
               try {
                  writer.write(var3);
                  writer.newLine();
                  writer.flush();
               } catch (Throwable var7) {
               }
            }
         }
      }
   }

   private static String describe(IsoPlayer var0) {
      if (var0 == null) {
         return "npc=null";
      } else {
         StringBuilder var1 = new StringBuilder("npc=")
            .append(var0.getClass().getSimpleName())
            .append('@')
            .append(Integer.toHexString(System.identityHashCode(var0)));

         try {
            var1.append(" id=").append(var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCId() : "player");
         } catch (Throwable var12) {
         }

         try {
            var1.append(" pos=").append(round(var0.getX())).append(',').append(round(var0.getY())).append(',').append(round(var0.getZ()));
         } catch (Throwable var11) {
         }

         try {
            var1.append(" square=").append(square(var0));
         } catch (Throwable var10) {
         }

         try {
            var1.append(" input=")
               .append(vector(var0.playerMoveDir))
               .append(" actual=")
               .append(vector(var0.getMovementLastFrame()))
               .append(" speed=")
               .append(round(var0.currentSpeed))
               .append(" facing=")
               .append(round(var0.getForwardDirectionX()))
               .append(',')
               .append(round(var0.getForwardDirectionY()));
         } catch (Throwable var9) {
         }

         try {
            var1.append(" pose=stand:")
               .append(var0.isStanding())
               .append(",floor:")
               .append(var0.isOnFloor())
               .append(",getUp:")
               .append(var0.isGettingUp())
               .append(",climb:")
               .append(var0.isClimbing())
               .append(",asleep:")
               .append(var0.isAsleep())
               .append(",sitFurniture:")
               .append(var0.isSittingOnFurniture())
               .append(",sitGround:")
               .append(var0.isSitOnGround());
         } catch (Throwable var8) {
         }

         try {
            var1.append(" state=")
               .append(safe(var0.getCurrentStateName()))
               .append('/')
               .append(safe(var0.getCurrentActionContextStateName()))
               .append('/')
               .append(safe(var0.getAnimationStateName()));
         } catch (Throwable var7) {
         }

         try {
            var1.append(" collision=").append(collision(var0));
         } catch (Throwable var6) {
         }

         try {
            if (var0 instanceof IsoNPC) {
               IsoNPC var2 = (IsoNPC)var0;
               Blackboard var3 = var2.getBlackboard();
               if (var3 != null) {
                  var1.append(" order=").append(var3.getOrder()).append(" follow=").append(reference(var3.getFollowTarget()));
               }

               var1.append(" activeTask=")
                  .append(task(var2.getTaskRunner().getActiveTask()))
                  .append(" queued=")
                  .append(var2.getTaskRunner().getTaskQueue().size());
            }
         } catch (Throwable var5) {
         }

         try {
            var1.append(" pfb=").append(pathFindState(var0));
         } catch (Throwable var4) {
         }

         try {
            Stack var14 = var0.getCharacterActions();
            var1.append(" action=")
               .append(action(var14 != null && !var14.isEmpty() ? (BaseAction)var14.get(0) : null))
               .append(" stack=")
               .append(var14 == null ? 0 : var14.size())
               .append(" actionPathfind=")
               .append(var0.isCurrentActionPathfinding());
         } catch (Throwable var13) {
         }

         return var1.toString();
      }
   }

   private static String action(BaseAction var0) {
      if (var0 == null) {
         return "none";
      } else {
         StringBuilder var1 = new StringBuilder(var0.getClass().getSimpleName());

         try {
            var1.append(",started:").append(var0.isStarted());
         } catch (Throwable var9) {
         }

         try {
            var1.append(",bar:").append(var0.useProgressBar);
         } catch (Throwable var8) {
         }

         try {
            var1.append(",forceBar:").append(var0.forceProgressBar);
         } catch (Throwable var7) {
         }

         try {
            var1.append(",pathfind:").append(var0.pathfinding);
         } catch (Throwable var6) {
         }

         try {
            var1.append(",maxTime:").append(var0.maxTime);
         } catch (Throwable var5) {
         }

         try {
            var1.append(",delta:").append(round(var0.getJobDelta()));
         } catch (Throwable var4) {
         }

         try {
            var1.append(",stalled:").append(var0.hasStalled());
         } catch (Throwable var3) {
         }

         return var1.toString();
      }
   }

   public static void cancelProbe(IsoPlayer var0, String var1) {
      if (isEnabled(var0)) {
         PathFindBehavior2 var2;
         try {
            var2 = var0.getPathFindBehavior2();
         } catch (Throwable var5) {
            return;
         }

         if (var2 != null && !var2.getIsCancelled()) {
            try {
               if (var2.isGoalNone() && !var2.pathNextIsSet) {
                  return;
               }
            } catch (Throwable var4) {
            }

            emit("pfb-cancel", var0, "owner=" + safe(var1) + " caller=" + cancelCaller() + " pfb=" + pathFindState(var0));
         }
      }
   }

   private static String cancelCaller() {
      try {
         for (StackTraceElement var3 : Thread.currentThread().getStackTrace()) {
            String var4 = var3.getClassName();
            if (var4.startsWith("npcfw.")) {
               String var5 = var3.getMethodName();
               if (!var4.equals(PathfindingDebug.class.getName())
                  && !var4.equals("npcfw.utils.NPCMovementUtil")
                  && (!var4.equals("npcfw.core.IsoNPC") || !"stopMovement".equals(var5) && !"manualMovement".equals(var5))) {
                  int var6 = var4.lastIndexOf(46);
                  return (var6 >= 0 ? var4.substring(var6 + 1) : var4) + "." + var5 + ":" + var3.getLineNumber();
               }
            }
         }
      } catch (Throwable var7) {
      }

      return "unknown";
   }

   private static String pathFindState(IsoPlayer var0) {
      PathFindBehavior2 var1 = var0.getPathFindBehavior2();
      if (var1 == null) {
         return "pfb=null";
      } else {
         StringBuilder var2 = new StringBuilder("goal=").append(pathGoal(var1));

         try {
            var2.append(",cancelled:")
               .append(var1.getIsCancelled())
               .append(",moving:")
               .append(var1.isMovingUsingPathFind())
               .append(",started:")
               .append(var1.hasStartedMoving())
               .append(",stopping:")
               .append(var1.stopping)
               .append(",nextSet:")
               .append(var1.pathNextIsSet)
               .append(",next:")
               .append(round(var1.pathNextX))
               .append(',')
               .append(round(var1.pathNextY))
               .append(",target:")
               .append(round(var1.getTargetX()))
               .append(',')
               .append(round(var1.getTargetY()))
               .append(',')
               .append(round(var1.getTargetZ()));
         } catch (Throwable var6) {
         }

         try {
            Path var3 = var0.getPath2();
            var2.append(",path2:").append(var3 == null ? "none" : var3.size());
         } catch (Throwable var5) {
         }

         try {
            var2.append(",finder:").append(var0.getFinder().progress);
         } catch (Throwable var4) {
         }

         return var2.toString();
      }
   }

   private static String pathGoal(PathFindBehavior2 var0) {
      if (var0.isGoalNone()) {
         return "none";
      } else if (var0.isGoalCharacter()) {
         return "character";
      } else if (var0.isGoalLocation()) {
         return "location";
      } else if (var0.isGoalSound()) {
         return "sound";
      } else if (var0.isGoalSitOnFurniture()) {
         return "sit-furniture";
      } else if (var0.isGoalVehicleAdjacent()) {
         return "vehicle-adjacent";
      } else if (var0.isGoalVehicleArea()) {
         return "vehicle-area";
      } else {
         return var0.isGoalVehicleSeat() ? "vehicle-seat" : "other";
      }
   }

   private static String task(NPCTask var0) {
      return var0 == null
         ? "none"
         : var0.type
            + ":"
            + var0.status
            + ":source="
            + var0.getExtraString("source", "-")
            + ":target="
            + round(var0.targetX)
            + ","
            + round(var0.targetY)
            + ","
            + round(var0.targetZ);
   }

   private static String square(IsoPlayer var0) {
      IsoGridSquare var1 = var0.getCurrentSquare();
      return var1 == null
         ? "null"
         : var1.getX()
            + ","
            + var1.getY()
            + ","
            + var1.getZ()
            + ":solid="
            + var1.isSolid()
            + ":solidTrans="
            + var1.isSolidTrans()
            + ":floor="
            + var1.isSolidFloor()
            + ":stairs="
            + var1.HasStairs();
   }

   private static String squareCoordinates(IsoPlayer var0) {
      IsoGridSquare var1 = var0.getCurrentSquare();
      return var1 == null ? "null" : var1.getX() + "," + var1.getY() + "," + var1.getZ();
   }

   private static String collision(IsoPlayer var0) {
      try {
         return "frame:"
            + var0.isCollidedThisFrame()
            + ",edges:"
            + (var0.isCollidedN() ? 78 : 45)
            + (var0.isCollidedE() ? 69 : 45)
            + (var0.isCollidedS() ? 83 : 45)
            + (var0.isCollidedW() ? 87 : 45)
            + ",door:"
            + var0.isCollidedWithDoor()
            + ",vehicle:"
            + var0.isCollidedWithVehicle()
            + ",type:"
            + safe(var0.getCollideType())
            + ",object:"
            + reference(var0.getCollidedObject());
      } catch (Throwable var2) {
         return "unknown";
      }
   }

   private static Vector2 safeActualMovement(IsoPlayer var0) {
      try {
         return var0.getMovementLastFrame();
      } catch (Throwable var2) {
         return null;
      }
   }

   private static boolean safeRunning(IsoPlayer var0) {
      try {
         return var0.isRunning() || var0.isSprinting();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean safeBlocked(IsoPlayer var0) {
      try {
         return var0.isBlockMovement() || var0.getIgnoreMovement();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static String sector(Vector2 var0) {
      if (var0 != null && !(var0.x * var0.x + var0.y * var0.y <= 1.0E-6F)) {
         double var1 = Math.atan2(var0.y, var0.x);
         int var3 = (int)Math.round(var1 / (Math.PI / 8));
         if (var3 < 0) {
            var3 += 16;
         }

         return Integer.toString(var3 & 15);
      } else {
         return "stop";
      }
   }

   private static String movementCaller() {
      try {
         for (StackTraceElement var3 : Thread.currentThread().getStackTrace()) {
            String var4 = var3.getClassName();
            if (var4.startsWith("npcfw.") && !var4.equals(PathfindingDebug.class.getName()) && !var4.equals("npcfw.utils.NPCMovementUtil")) {
               int var5 = var4.lastIndexOf(46);
               return (var5 >= 0 ? var4.substring(var5 + 1) : var4) + "." + var3.getMethodName() + ":" + var3.getLineNumber();
            }
         }
      } catch (Throwable var6) {
      }

      return "unknown";
   }

   private static String vector(Vector2 var0) {
      return var0 == null ? "null" : round(var0.x) + "," + round(var0.y);
   }

   private static String reference(Object var0) {
      return var0 == null ? "null" : var0.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(var0));
   }

   private static String npcKey(IsoPlayer var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            if (var0 instanceof IsoNPC) {
               String var1 = ((IsoNPC)var0).getNPCId();
               if (var1 != null && !var1.trim().isEmpty()) {
                  return var1.trim();
               }
            }
         } catch (Throwable var2) {
         }

         return var0.getClass().getSimpleName() + "-" + Integer.toHexString(System.identityHashCode(var0));
      }
   }

   private static String safe(String var0) {
      return var0 == null ? "null" : var0.replace(' ', '_');
   }

   private static String safeFile(String var0) {
      return var0 == null ? "unknown" : var0.replaceAll("[^A-Za-z0-9._-]", "_");
   }

   private static String round(float var0) {
      return String.format(Locale.US, "%.3f", var0);
   }

   private static File logFile(IsoPlayer var0) {
      String var1 = "NPCFW_character_" + safeFile(npcKey(var0)) + ".log";

      try {
         String var2 = System.getProperty("user.home");
         if (var2 != null && !var2.trim().isEmpty()) {
            return new File(new File(var2, "Zomboid"), var1);
         }
      } catch (Throwable var3) {
      }

      return new File(var1);
   }

   private static void ensureWriter() {
      if (writer == null && selectedFile != null) {
         try {
            File var0 = selectedFile.getParentFile();
            if (var0 != null && !var0.exists()) {
               var0.mkdirs();
            }

            writer = new BufferedWriter(new FileWriter(selectedFile, true));
            writer.write("\n========== NPCFW CHARACTER DEBUG " + timestamp() + " ==========");
            writer.newLine();
            writer.flush();
         } catch (Throwable var1) {
            writer = null;
         }
      }
   }

   private static void closeWriter() {
      if (writer != null) {
         try {
            writer.flush();
            writer.close();
         } catch (Throwable var1) {
         }

         writer = null;
      }
   }

   private static String timestamp() {
      try {
         return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
      } catch (Throwable var1) {
         return Long.toString(System.currentTimeMillis());
      }
   }
}
