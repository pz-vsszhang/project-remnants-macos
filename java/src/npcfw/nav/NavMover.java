package npcfw.nav;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.WeakHashMap;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatLocomotion;
import npcfw.core.PartyLinkManager;
import npcfw.debug.PathfindingDebug;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;

public final class NavMover {
   private static final int REPATH_INTERVAL = 60;
   private static final float REPATH_DIST_SQ = 1.0F;
   private static final float WAYPOINT_REACH = 0.4F;
   private static final float CORPSE_START_ANCHOR_REACH = 0.5F;
   private static final int STUCK_WINDOW = 24;
   private static final float STUCK_DISP_THRESHOLD = 0.4F;
   private static final int STUCK_REPATH_COOLDOWN = 24;
   private static final int NULL_PATH_COOLDOWN = 90;
   private static final int NULL_PATH_MAX_COOLDOWN = 480;
   public static final int INTERACTION_BLOCK_COOLDOWN = 90;
   private static final int MAX_STUCK_RECOVERIES = 3;
   private static final int VERTICAL_STALL_WINDOW = 120;
   private static final float VERTICAL_PROGRESS_EPSILON = 0.15F;
   private static final int MAX_VERTICAL_STALL_REPATHS = 3;
   private static final int STAIR_RECOVERY_FRAMES = 24;
   private static final long SEARCH_WINDOW_NANOS = 16000000L;
   private static final long SEARCH_WAITER_TTL_WINDOWS = 60L;
   private static long searchWindow = Long.MIN_VALUE;
   private static boolean searchUsed;
   private static final ArrayDeque<NavMover.SearchWaiter> SEARCH_WAITERS = new ArrayDeque<>();
   private static final WeakHashMap<IsoPlayer, NavMover.SearchWaiter> SEARCH_MEMBERS = new WeakHashMap<>();

   private NavMover() {
   }

   public static boolean moveToward(IsoPlayer var0, Blackboard var1, String var2, float var3, float var4, int var5, boolean var6) {
      return moveToward(var0, var1, var2, var3, var4, var5, var6, false);
   }

   public static boolean followCommitted(IsoPlayer var0, Blackboard var1, String var2, boolean var3) {
      NavPath var4 = (NavPath)var1.get(var2 + ".path");
      if (var4 != null && !var4.isComplete()) {
         NavPath.Waypoint var5 = var4.getLast();
         return moveToward(var0, var1, var2, var5.x, var5.y, var5.z, var3, true);
      } else {
         NPCMovementUtil.stopMovement(var0, true);
         return false;
      }
   }

   private static boolean moveToward(IsoPlayer var0, Blackboard var1, String var2, float var3, float var4, int var5, boolean var6, boolean var7) {
      String var8 = var2 + ".path";
      String var9 = var2 + ".repathCounter";
      String var10 = var2 + ".lastTargetX";
      String var11 = var2 + ".lastTargetY";
      String var12 = var2 + ".lastTargetZ";
      String var13 = var2 + ".windowStartX";
      String var14 = var2 + ".windowStartY";
      String var15 = var2 + ".windowFrames";
      String var16 = var2 + ".stuckCooldown";
      String var17 = var2 + ".nullCooldown";
      String var18 = var2 + ".interactionBlockCooldown";
      String var19 = var2 + ".nullStreak";
      String var20 = var2 + ".stuckStreak";
      String var21 = var2 + ".verticalDistance";
      String var22 = var2 + ".verticalZ";
      String var23 = var2 + ".verticalFrames";
      String var24 = var2 + ".verticalStalls";
      String var25 = var2 + ".stairRecoveryFrames";
      String var26 = var2 + ".stairRecoveryX";
      String var27 = var2 + ".stairRecoveryY";
      float var28 = var3 - var0.getX();
      float var29 = var4 - var0.getY();
      float var30 = (float)Math.sqrt(var28 * var28 + var29 * var29);
      int var31 = var1.getInt(var17, 0);
      if (var31 > 0) {
         var1.set(var17, var31 - 1);
      }

      int var32 = var1.getInt(var18, 0);
      if (var32 > 0) {
         var1.set(var18, var32 - 1);
      }

      NavPath var33 = (NavPath)var1.get(var8);
      if (PathfindingDebug.isEnabled(var0)) {
         PathfindingDebug.heartbeat(
            var2,
            var0,
            "target="
               + var3
               + ","
               + var4
               + ","
               + var5
               + " dist="
               + var30
               + " run="
               + var6
               + " path="
               + pathInfo(var33)
               + " nullCd="
               + var31
               + " repath="
               + var1.getInt(var9, 0)
         );
      }

      boolean var34 = isOnStairTraversal(var0) || var33 != null && var33.isVerticalTransition(var0.getX(), var0.getY(), currentTileZ(var0), 0.4F);
      int var35 = var1.getInt(var25, 0);
      if (var35 > 0) {
         if (NavPath.isStairRecoverySurface(var0.getX(), var0.getY(), currentTileZ(var0))) {
            Vector2 var51 = new Vector2(var1.getFloat(var26, 0.0F), var1.getFloat(var27, 0.0F));
            var1.set(var25, var35 - 1);
            apply(var0, var1, var2, var33, var51, false);
            if (PathfindingDebug.isEnabled(var0)) {
               PathfindingDebug.heartbeat(
                  var2 + ":recovery", var0, "mode=stair steer=" + var51.x + "," + var51.y + " remaining=" + var35 + " target=" + var3 + "," + var4 + "," + var5
               );
            }

            return true;
         }

         var1.set(var25, 0);
         NPCMovementUtil.stopMovement(var0, true);
      }

      boolean var36 = var34 ? false : checkStuck(var0, var1, var2, var16, var15, var13, var14);
      boolean var37 = var1.getInt(var16, 0) > 0;
      if (!var7 && !var36 && !var37 && var32 == 0 && directPathClear(var0, var3, var4, var5)) {
         cancelSearchRequest(var0);
         var1.remove(var8);
         resetVerticalProgress(var0, var1, var21, var22, var23);
         var1.set(var24, 0);
         var1.set(var19, 0);
         Vector2 var53 = unit(var28, var29);
         applyToward(var0, var1, var2, null, var53, var6, var3, var4, var5);
         PathDebugRenderer.drawTarget(var0.getX(), var0.getY(), var0.getZ(), var3, var4, var5);
         if (PathfindingDebug.isEnabled(var0)) {
            PathfindingDebug.heartbeat(
               var2 + ":steering",
               var0,
               "mode=direct steer=" + var53.x + "," + var53.y + " target=" + var3 + "," + var4 + "," + var5 + " dist=" + var30 + " run=" + var6
            );
         }

         return true;
      } else {
         var34 = isOnStairTraversal(var0) || var33 != null && var33.isVerticalTransition(var0.getX(), var0.getY(), currentTileZ(var0), 0.4F);
         if (var34 && verticalProgressStalled(var0, var33, var1, var21, var22, var23, var24)) {
            int var52 = var1.getInt(var24, 0) + 1;
            var1.set(var24, var52);
            if (var52 >= 3) {
               var1.remove(var8);
               var1.set(var19, 3);
               var1.set(var17, 480);
               var1.set(var25, 0);
               NPCMovementUtil.stopMovement(var0, true);
               return true;
            } else {
               Vector2 var56 = var33 != null ? var33.directionFrom(var0.getX(), var0.getY(), currentTileZ(var0), 0.4F) : unit(var28, var29);
               Vector2 var60 = NavPath.stairRecoveryDirection(var0.getX(), var0.getY(), currentTileZ(var0), var56);
               if (var60 != null) {
                  var1.set(var26, var60.x);
                  var1.set(var27, var60.y);
                  var1.set(var25, 24);
               }

               var1.remove(var8);
               var1.set(var9, 60);
               int var62 = Math.min(var52, 3);
               int var63 = Math.min(120, 30 * (1 << var62 - 1));
               var1.set(var17, var63);
               resetStuckWindow(var0, var1, var15, var13, var14);
               resetVerticalProgress(var0, var1, var21, var22, var23);
               NPCMovementUtil.stopMovement(var0, true);
               PathDebugRenderer.draw(var0.getX(), var0.getY(), var0.getZ(), null);
               return true;
            }
         } else {
            if (!var34) {
               resetVerticalProgress(var0, var1, var21, var22, var23);
               if (currentTileZ(var0) == var5) {
                  var1.set(var24, 0);
               }
            }

            if (var34) {
               var36 = false;
               resetStuckWindow(var0, var1, var15, var13, var14);
               var1.set(var20, 0);
            }

            boolean var38 = var34 && var33 != null && !var33.isComplete();
            if (var7 && var33 == null) {
               var1.remove(var8);
               NPCMovementUtil.stopMovement(var0, true);
               return false;
            } else {
               if (!var7 && shouldRepath(var0, var3, var4, var5, var1, var33, var36, var38, var9, var17, var10, var11, var12)) {
                  PathfindingDebug.event(
                     "repath-request",
                     var0,
                     "owner="
                        + var2
                        + " target="
                        + var3
                        + ","
                        + var4
                        + ","
                        + var5
                        + " reason="
                        + (var36 ? "stuck" : (var33 == null ? "missing" : "timer"))
                        + " path="
                        + pathInfo(var33)
                        + " nullCd="
                        + var31
                        + " streak="
                        + var1.getInt(var20, 0)
                  );
                  if (!reserveSearchSlot(var0)) {
                     if (var33 == null) {
                        PathfindingDebug.event("repath-throttled", var0, "owner=" + var2 + " result=no-search-slot target=" + var3 + "," + var4 + "," + var5);
                        NPCMovementUtil.stopMovement(var0, true);
                        PathDebugRenderer.drawEndpoints(var0.getX(), var0.getY(), var0.getZ(), var3, var4, var5);
                        return true;
                     }
                  } else {
                     int var39 = var36 ? var1.getInt(var20, 0) + 1 : 0;
                     var1.set(var20, var39);
                     if (var39 >= 3) {
                        var1.remove(var8);
                        var1.set(var19, 3);
                        NPCMovementUtil.stopMovement(var0, true);
                        PathDebugRenderer.drawEndpoints(var0.getX(), var0.getY(), var0.getZ(), var3, var4, var5);
                        return true;
                     }

                     NavPath var40 = computePath(var0, var3, var4, var5);
                     if (var40 == null) {
                        var33 = null;
                        var1.remove(var8);
                        registerPathFailure(var1, var17, var19);
                        PathfindingDebug.event(
                           "path-search",
                           var0,
                           "owner="
                              + var2
                              + " result=none target="
                              + var3
                              + ","
                              + var4
                              + ","
                              + var5
                              + " nullStreak="
                              + var1.getInt(var19, 0)
                              + " nullCd="
                              + var1.getInt(var17, 0)
                        );
                     } else {
                        var33 = var40;
                        var1.set(var19, 0);
                        PathfindingDebug.event(
                           "path-search", var0, "owner=" + var2 + " result=ok size=" + var40.size() + " target=" + var3 + "," + var4 + "," + var5
                        );
                     }

                     var1.set(var8, var33);
                     var1.set(var9, 0);
                     var1.set(var10, var3);
                     var1.set(var11, var4);
                     var1.set(var12, var5);
                     resetStuckWindow(var0, var1, var15, var13, var14);
                     if (var36) {
                        var1.set(var16, 24);
                     }
                  }
               }

               if (var33 == null && var1.getInt(var17, 0) > 0) {
                  if (PathfindingDebug.isEnabled(var0)) {
                     PathfindingDebug.heartbeat(
                        var2 + ":cooldown",
                        var0,
                        "route-paused reason=null-path cooldown=" + var1.getInt(var17, 0) + " target=" + var3 + "," + var4 + "," + var5
                     );
                  }

                  NPCMovementUtil.stopMovement(var0, true);
                  PathDebugRenderer.draw(var0.getX(), var0.getY(), var0.getZ(), null);
                  return true;
               } else {
                  Vector2 var54;
                  if (var33 != null && !var33.isComplete()) {
                     var54 = var0.isDraggingCorpse()
                        ? var33.directionFrom(var0.getX(), var0.getY(), currentTileZ(var0), 0.4F, 0.5F)
                        : var33.directionFrom(var0.getX(), var0.getY(), currentTileZ(var0), 0.4F);
                     if (var54 != null) {
                        Vector2 var57 = CombatLocomotion.approachDirection(var0, var1, var2, var33);
                        if (var57 != null) {
                           var54 = var57;
                        }
                     }

                     if (var54 == null && !var33.isComplete()) {
                        PathfindingDebug.event(
                           "checkpoint-invalid", var0, "owner=" + var2 + " path=" + pathInfo(var33) + " target=" + var3 + "," + var4 + "," + var5
                        );
                        var1.remove(var8);
                        registerPathFailure(var1, var17, var2 + ".invalidStreak");
                        var1.set(var9, 60);
                        resetStuckWindow(var0, var1, var15, var13, var14);
                        NPCMovementUtil.stopMovement(var0, true);
                        PathDebugRenderer.draw(var0.getX(), var0.getY(), var0.getZ(), null);
                        return true;
                     }

                     if (var54 == null) {
                        var54 = unit(var28, var29);
                     }
                  } else {
                     var54 = unit(var28, var29);
                  }

                  var54 = NavPath.alignForStair(var0.getX(), var0.getY(), currentTileZ(var0), var54);

                  try {
                     IsoGridSquare var58 = var0.getCurrentSquare();
                     if (var58 != null && (Math.abs(var54.x) > 0.001F || Math.abs(var54.y) > 0.001F)) {
                        int var41 = (int)Math.signum(var54.x);
                        int var42 = (int)Math.signum(var54.y);
                        int var43 = Math.abs(var54.x) >= Math.abs(var54.y) ? var41 : 0;
                        int var44 = var43 == 0 ? var42 : 0;
                        if (var43 == 0 && var44 == 0) {
                           var43 = var41;
                           var44 = var42;
                        }

                        IsoGridSquare var45 = var33 != null ? var33.nextInteractionSquare(var0.getX(), var0.getY(), currentTileZ(var0)) : null;
                        if (var45 == null) {
                           var45 = NavGrid.getSquare(var58.getX() + var43, var58.getY() + var44, var58.getZ());
                        }

                        IsoMovingObject var46 = var1.getFollowTarget();
                        boolean var47 = var46 == null
                           || !PartyLinkManager.isLinkedToLeader(var0, var46)
                           || NavGrid.isBeyondEdge(var46.getX(), var46.getY(), var58.getX(), var58.getY(), var45.getX(), var45.getY());
                        NavInteract.Result var48 = NavInteract.tryInteract(var0, var58, var45, var47);
                        if (var48 == NavInteract.Result.BLOCKED) {
                           PathfindingDebug.event(
                              "interaction-blocked",
                              var0,
                              "owner="
                                 + var2
                                 + " target="
                                 + var3
                                 + ","
                                 + var4
                                 + ","
                                 + var5
                                 + " path="
                                 + pathInfo(var33)
                                 + " from="
                                 + var58.getX()
                                 + ","
                                 + var58.getY()
                                 + ","
                                 + var58.getZ()
                                 + " to="
                                 + (var45 == null ? "none" : var45.getX() + "," + var45.getY() + "," + var45.getZ())
                           );
                           registerInteractionBlock(var1, var2);
                           resetStuckWindow(var0, var1, var15, var13, var14);
                           NPCMovementUtil.stopMovement(var0, true);
                           PathDebugRenderer.draw(var0.getX(), var0.getY(), var0.getZ(), null);
                           return true;
                        }

                        if (var48.suppressesMovement()) {
                           PathfindingDebug.heartbeat(
                              var2 + ":interaction", var0, "movement-suppressed interaction=" + var48 + " target=" + var3 + "," + var4 + "," + var5
                           );
                           NPCMovementUtil.stopMovement(var0, true);
                           PathDebugRenderer.draw(var0.getX(), var0.getY(), var0.getZ(), var33);
                           return false;
                        }
                     }
                  } catch (Exception var49) {
                  }

                  NavPath.Waypoint var59 = var33 != null ? var33.getCurrent() : null;
                  float var61 = var59 != null
                     ? (float)Math.sqrt((var59.x - var0.getX()) * (var59.x - var0.getX()) + (var59.y - var0.getY()) * (var59.y - var0.getY()))
                     : var30;
                  if (var59 != null) {
                     applyToward(var0, var1, var2, var33, var54, var6, var59.x, var59.y, var59.z);
                  } else {
                     applyToward(var0, var1, var2, var33, var54, var6, var3, var4, var5);
                  }

                  PathDebugRenderer.draw(var0.getX(), var0.getY(), var0.getZ(), var33);
                  if (PathfindingDebug.isEnabled(var0)) {
                     PathfindingDebug.heartbeat(
                        var2 + ":steering",
                        var0,
                        "mode=route steer="
                           + var54.x
                           + ","
                           + var54.y
                           + " route="
                           + pathInfo(var33)
                           + " checkpoint="
                           + waypointInfo(var59)
                           + " checkpointDist="
                           + var61
                           + " target="
                           + var3
                           + ","
                           + var4
                           + ","
                           + var5
                           + " dist="
                           + var30
                           + " run="
                           + var6
                           + " stuck="
                           + var36
                           + " stuckCd="
                           + var1.getInt(var16, 0)
                           + " stuckStreak="
                           + var1.getInt(var20, 0)
                           + " nullCd="
                           + var1.getInt(var17, 0)
                           + " repath="
                           + var1.getInt(var9, 0)
                           + " stair="
                           + var34
                     );
                  }

                  return true;
               }
            }
         }
      }
   }

   private static String pathInfo(NavPath var0) {
      if (var0 == null) {
         return "none";
      } else {
         return var0.isComplete() ? "complete/" + var0.size() : var0.getIndex() + "/" + var0.size();
      }
   }

   private static String waypointInfo(NavPath.Waypoint var0) {
      return var0 == null ? "goal" : var0.x + "," + var0.y + "," + var0.z + ",mandatory:" + var0.mandatory;
   }

   public static void clear(Blackboard var0, String var1) {
      var0.remove(var1 + ".path");
      var0.set(var1 + ".repathCounter", 0);
      var0.remove(var1 + ".lastTargetX");
      var0.remove(var1 + ".lastTargetY");
      var0.remove(var1 + ".lastTargetZ");
      var0.remove(var1 + ".windowStartX");
      var0.remove(var1 + ".windowStartY");
      var0.remove(var1 + ".windowStartDistance");
      var0.remove(var1 + ".windowPathIndex");
      var0.set(var1 + ".stuckStreak", 0);
      var0.set(var1 + ".stuckCooldown", 0);
      var0.set(var1 + ".windowFrames", 0);
      var0.set(var1 + ".nullStreak", 0);
      var0.set(var1 + ".invalidStreak", 0);
      var0.set(var1 + ".nullCooldown", 0);
      var0.set(var1 + ".interactionBlockCooldown", 0);
      var0.remove(var1 + ".verticalDistance");
      var0.remove(var1 + ".verticalZ");
      var0.set(var1 + ".verticalFrames", 0);
      var0.set(var1 + ".verticalStalls", 0);
      var0.set(var1 + ".stairRecoveryFrames", 0);
      var0.remove(var1 + ".stairRecoveryX");
      var0.remove(var1 + ".stairRecoveryY");
   }

   public static boolean isUnreachable(Blackboard var0, String var1) {
      return var0 != null
         && (var0.getInt(var1 + ".nullStreak", 0) >= 3 || var0.getInt(var1 + ".verticalStalls", 0) >= 3 || var0.getInt(var1 + ".invalidStreak", 0) >= 3);
   }

   public static boolean lastSearchFailed(Blackboard var0, String var1) {
      return var0 != null
         && (var0.getInt(var1 + ".nullStreak", 0) > 0 || var0.getInt(var1 + ".invalidStreak", 0) > 0 || var0.getInt(var1 + ".verticalStalls", 0) >= 3);
   }

   public static void registerInteractionBlock(Blackboard var0, String var1) {
      if (var0 != null && var1 != null) {
         var0.remove(var1 + ".path");
         registerPathFailure(var0, var1 + ".nullCooldown", var1 + ".nullStreak");
         var0.set(var1 + ".interactionBlockCooldown", 90);
         var0.set(var1 + ".repathCounter", 0);
      }
   }

   public static synchronized boolean reserveSearchSlot() {
      return reserveSearchSlot(null);
   }

   public static synchronized boolean reserveSearchSlot(IsoPlayer var0) {
      return reserveSearchSlot(var0, System.nanoTime() / 16000000L);
   }

   public static synchronized void cancelSearchRequest(IsoPlayer var0) {
      NavMover.SearchWaiter var1 = SEARCH_MEMBERS.remove(var0);
      if (var1 != null) {
         var1.window = Long.MIN_VALUE;
      }
   }

   private static boolean reserveSearchSlot(IsoPlayer var0, long var1) {
      if (var1 != searchWindow) {
         searchWindow = var1;
         searchUsed = false;
      }

      if (var0 != null) {
         NavMover.SearchWaiter var3 = SEARCH_MEMBERS.get(var0);
         if (var3 == null) {
            var3 = new NavMover.SearchWaiter(var0, var1);
            SEARCH_MEMBERS.put(var0, var3);
            SEARCH_WAITERS.addLast(var3);
         } else {
            var3.window = var1;
         }
      }

      pruneSearchWaiters(var1);
      if (searchUsed) {
         return false;
      } else if (var0 == null && !SEARCH_WAITERS.isEmpty()) {
         return false;
      } else {
         if (var0 != null) {
            NavMover.SearchWaiter var5 = SEARCH_WAITERS.peekFirst();
            if (var5 == null || var5.actor.get() != var0) {
               return false;
            }

            SEARCH_WAITERS.removeFirst();
            SEARCH_MEMBERS.remove(var0);
         }

         searchUsed = true;
         return true;
      }
   }

   private static void pruneSearchWaiters(long var0) {
      while (!SEARCH_WAITERS.isEmpty()) {
         NavMover.SearchWaiter var2 = SEARCH_WAITERS.peekFirst();
         IsoPlayer var3 = var2.actor.get();
         if (var3 != null && var2.window >= var0 - 60L) {
            return;
         }

         SEARCH_WAITERS.removeFirst();
         if (var3 != null && SEARCH_MEMBERS.get(var3) == var2) {
            SEARCH_MEMBERS.remove(var3);
         }
      }
   }

   private static boolean shouldRepath(
      IsoPlayer var0,
      float var1,
      float var2,
      int var3,
      Blackboard var4,
      NavPath var5,
      boolean var6,
      boolean var7,
      String var8,
      String var9,
      String var10,
      String var11,
      String var12
   ) {
      int var13 = var4.getInt(var12, Integer.MIN_VALUE);
      float var14 = var4.getFloat(var10, Float.NaN);
      float var15 = var4.getFloat(var11, Float.NaN);
      float var16 = var1 - var14;
      float var17 = var2 - var15;
      boolean var18 = var13 != var3 || Float.isNaN(var14) || Float.isNaN(var15) || var16 * var16 + var17 * var17 > 1.0F;
      if (var18) {
         var4.set(var9, 0);
         return true;
      } else if (var7) {
         return false;
      } else {
         int var19 = var4.getInt(var8, 60) + 1;
         var4.set(var8, var19);
         int var20 = var4.getInt(var9, 0);
         if (var20 > 0) {
            return false;
         } else {
            return (var5 == null || var5.isComplete()) && var20 == 0 ? true : var6;
         }
      }
   }

   private static NavPath computePath(IsoPlayer var0, float var1, float var2, int var3) {
      int var4 = (int)Math.floor(var0.getX());
      int var5 = (int)Math.floor(var0.getY());
      int var6 = currentTileZ(var0);
      int var7 = (int)Math.floor(var1);
      int var8 = (int)Math.floor(var2);
      return NPCPathfinder.findPath(var0, var4, var5, var6, var7, var8, var3);
   }

   private static void registerPathFailure(Blackboard var0, String var1, String var2) {
      int var3 = Math.min(var0.getInt(var2, 0) + 1, 4);
      int var4 = 90;

      for (int var5 = 1; var5 < var3; var5++) {
         var4 = Math.min(480, var4 * 2);
      }

      var0.set(var2, var3);
      var0.set(var1, var4);
   }

   private static boolean checkStuck(IsoPlayer var0, Blackboard var1, String var2, String var3, String var4, String var5, String var6) {
      if (PlayerAvoidanceSteering.isYielding(var0)) {
         resetStuckWindow(var0, var1, var4, var5, var6);
         return false;
      } else {
         int var7 = var1.getInt(var3, 0);
         if (var7 > 0) {
            var1.set(var3, var7 - 1);
            if (var7 == 1) {
               resetStuckWindow(var0, var1, var4, var5, var6);
            }

            return false;
         } else {
            int var8 = var1.getInt(var4, 0);
            float var9 = var1.getFloat(var5, var0.getX());
            float var10 = var1.getFloat(var6, var0.getY());
            if (var8 == 0) {
               var1.set(var5, var0.getX());
               var1.set(var6, var0.getY());
               var9 = var0.getX();
               var10 = var0.getY();
            }

            var1.set(var4, var8 + 1);
            // A normal backward corpse drag advances only ~0.3 tiles per 24 ticks.
            if (var8 + 1 < (var0.isDraggingCorpse() ? 72 : 24)) {
               return false;
            } else {
               float var11 = (float)Math.sqrt((var0.getX() - var9) * (var0.getX() - var9) + (var0.getY() - var10) * (var0.getY() - var10));
               var1.set(var4, 0);
               if (var11 >= 0.4F) {
                  var1.set(var2 + ".invalidStreak", 0);
               }

               return var11 < 0.4F;
            }
         }
      }
   }

   private static void resetStuckWindow(IsoPlayer var0, Blackboard var1, String var2, String var3, String var4) {
      var1.set(var2, 0);
      var1.set(var3, var0.getX());
      var1.set(var4, var0.getY());
   }

   private static boolean directPathClear(IsoPlayer var0, float var1, float var2, int var3) {
      int var4 = currentTileZ(var0);
      return var4 != var3 ? false : NavPath.corridorWalkable(var0.getX(), var0.getY(), var1, var2, var4);
   }

   private static int currentTileZ(IsoPlayer var0) {
      return NavGrid.levelOf(var0);
   }

   private static boolean isOnStairTraversal(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         IsoGridSquare var1 = NavGrid.getSquare((int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), currentTileZ(var0));
         return NavGrid.isStairTraversalSquare(var1);
      }
   }

   private static boolean verticalProgressStalled(IsoPlayer var0, NavPath var1, Blackboard var2, String var3, String var4, String var5, String var6) {
      if (var1 != null && !PlayerAvoidanceSteering.isYielding(var0)) {
         float var7 = var1.verticalProgressDistance(var0.getX(), var0.getY(), currentTileZ(var0));
         float var8 = var2.getFloat(var3, Float.NaN);
         int var9 = var2.getInt(var4, Integer.MIN_VALUE);
         int var10 = currentTileZ(var0);
         if (!Float.isFinite(var7) || Float.isNaN(var8) || var9 == Integer.MIN_VALUE) {
            resetVerticalProgress(var0, var2, var3, var4, var5);
            var2.set(var3, var7);
            return false;
         } else if (var10 == var9 && !(var7 <= var8 - 0.15F)) {
            int var11 = var2.getInt(var5, 0) + 1;
            var2.set(var5, var11);
            if (var11 < 120) {
               return false;
            } else {
               resetVerticalProgress(var0, var2, var3, var4, var5);
               return true;
            }
         } else {
            resetVerticalProgress(var0, var2, var3, var4, var5);
            var2.set(var3, var7);
            if (var10 != var9) {
               var2.set(var6, 0);
            }

            return false;
         }
      } else {
         resetVerticalProgress(var0, var2, var3, var4, var5);
         return false;
      }
   }

   private static void resetVerticalProgress(IsoPlayer var0, Blackboard var1, String var2, String var3, String var4) {
      var1.set(var2, Float.NaN);
      var1.set(var3, currentTileZ(var0));
      var1.set(var4, 0);
   }

   private static Vector2 unit(float var0, float var1) {
      float var2 = (float)Math.sqrt(var0 * var0 + var1 * var1);
      return var2 < 1.0E-4F ? new Vector2(0.0F, 0.0F) : new Vector2(var0 / var2, var1 / var2);
   }

   private static void apply(IsoPlayer var0, Blackboard var1, String var2, NavPath var3, Vector2 var4, boolean var5) {
      apply(var0, var1, var2, var3, var4, var5, Float.NaN, Float.NaN, Integer.MIN_VALUE);
   }

   private static void apply(IsoPlayer var0, Blackboard var1, String var2, NavPath var3, Vector2 var4, boolean var5, float var6, float var7, int var8) {
      var4 = NavPath.alignForStair(var0.getX(), var0.getY(), currentTileZ(var0), var4);
      boolean var9 = CombatLocomotion.owns(var1, var2);
      if (var9) {
         var5 = CombatLocomotion.apply(var0, var1, var4, var5, var6, var7, var3);
      }

      if (Float.isFinite(var6) && Float.isFinite(var7)) {
         NPCMovementUtil.manualMovementToward(var0, var4, true, var6, var7, var8);
      } else {
         NPCMovementUtil.manualMovement(var0, var4, true);
      }

      if (!var9) {
         NavSpeedPolicy.apply(var0, var0.playerMoveDir, var5);
      }
   }

   private static void applyToward(IsoPlayer var0, Blackboard var1, String var2, NavPath var3, Vector2 var4, boolean var5, float var6, float var7, int var8) {
      apply(var0, var1, var2, var3, var4, var5, var6, var7, var8);
   }

   private static final class SearchWaiter {
      final WeakReference<IsoPlayer> actor;
      long window;

      SearchWaiter(IsoPlayer var1, long var2) {
         this.actor = new WeakReference<>(var1);
         this.window = var2;
      }
   }
}
