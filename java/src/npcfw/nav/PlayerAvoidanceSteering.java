package npcfw.nav;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatMath;
import npcfw.ai.combat.CombatSurvival;
import npcfw.ai.combat.CombatTactics;
import npcfw.core.IsoNPC;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector2;

public final class PlayerAvoidanceSteering {
   private static final float LOOKAHEAD = 1.45F;
   private static final float MAX_LOOKAHEAD = 3.0F;
   private static final float CORRIDOR_HALF_WIDTH = 0.62F;
   private static final float BODY_CLEARANCE = 0.48F;
   private static final float PROBE_DISTANCE = 0.95F;
   private static final float STATIC_PASS_RELEASE_FORWARD = 0.62F;
   private static final float STATIC_PASS_MAX_DISTANCE = 3.0F;
   private static final long SIDE_HOLD_MS = 900L;
   private static final long YIELD_BEFORE_SQUEEZE_MS = 1400L;
   private static final long PRECISION_HOLD_MS = 450L;
   private static final Map<IsoPlayer, PlayerAvoidanceSteering.State> STATES = Collections.synchronizedMap(new WeakHashMap<>());

   private PlayerAvoidanceSteering() {
   }

   public static Vector2 adjust(IsoPlayer var0, Vector2 var1) {
      return adjust(var0, var1, false);
   }

   public static Vector2 adjust(IsoPlayer var0, Vector2 var1, boolean var2) {
      Vector2 var3 = normalized(var1);
      if (var0 != null && var3 != null && isAIControlled(var0)) {
         PlayerAvoidanceSteering.State var4 = stateFor(var0);
         var4.playerPriority = var4.target != null && NPCFactionRelations.allowsPlayerPassage(var0, var4.target);
         if (var4.playerPriority) {
            var2 = false;
         }

         Vector2 var5 = VehicleAccess.steerOutOfVehicleContact(var0, var3, var4.vehicleContactLatched);
         var4.vehicleContactLatched = var5 != null;
         if (var5 != null) {
            return var5;
         } else {
            long var6 = System.currentTimeMillis();
            IsoPlayer var8 = nearestBlockingPlayer(var0, var3);
            if (var8 == null) {
               Vector2 var21 = continueStaticPass(var0, var3, var4, var6, var2);
               if (var21 != null) {
                  markPrecision(var4, var6, var2);
                  return var21;
               } else {
                  var4.blockedSinceMs = 0L;
                  clearStaticPass(var4);
                  var4.target = null;
                  return var3;
               }
            } else {
               if (var4.target != var8) {
                  var4.target = var8;
                  var4.side = 0;
                  var4.sideHoldUntilMs = 0L;
                  var4.blockedSinceMs = var6;
                  clearStaticPass(var4);
               } else if (var4.blockedSinceMs == 0L) {
                  var4.blockedSinceMs = var6;
               }

               var4.playerPriority = NPCFactionRelations.allowsPlayerPassage(var0, var8);
               if (var4.playerPriority) {
                  var2 = false;
               }

               if (!var4.staticPass && isStationary(var8)) {
                  var4.staticPass = true;
                  var4.passDirectionX = var3.x;
                  var4.passDirectionY = var3.y;
               }

               IsoGridSquare var9 = var0.getCurrentSquare();
               boolean var10 = var9 != null && (var9.HasStairs() || NavGrid.stairDown(var9) != null);
               if (var10) {
                  markPrecision(var4, var6, var2);
                  return waitOrSqueeze(var4, var3, var6, var2);
               } else {
                  Vector2 var11 = var4.staticPass ? new Vector2(var4.passDirectionX, var4.passDirectionY) : var3;
                  int var12 = var4.side != 0 && var6 <= var4.sideHoldUntilMs ? var4.side : deterministicSide(var0, var8);
                  Vector2 var13 = detour(var0, var8, var11, var12);
                  boolean var14 = isSafeDetour(var0, var8, var13);
                  Vector2 var15 = detour(var0, var8, var11, -var12);
                  boolean var16 = isSafeDetour(var0, var8, var15);
                  Vector2 var17 = null;
                  int var18 = 0;
                  if (var14 && var16) {
                     float var19 = staticClearanceScore(var0, var13);
                     float var20 = staticClearanceScore(var0, var15);
                     if (var4.side != 0 && var6 <= var4.sideHoldUntilMs) {
                        var17 = var13;
                        var18 = var12;
                     } else if (var20 > var19 + 0.05F) {
                        var17 = var15;
                        var18 = -var12;
                     } else {
                        var17 = var13;
                        var18 = var12;
                     }
                  } else if (var14) {
                     var17 = var13;
                     var18 = var12;
                  } else if (var16) {
                     var17 = var15;
                     var18 = -var12;
                  }

                  if (var17 == null) {
                     markPrecision(var4, var6, var2);
                     return waitOrSqueeze(var4, var3, var6, var2);
                  } else {
                     var4.side = var18;
                     var4.sideHoldUntilMs = var6 + 900L;
                     var4.blockedSinceMs = 0L;
                     markPrecision(var4, var6, var2);
                     return var17;
                  }
               }
            }
         }
      } else {
         return var3 != null ? var3 : new Vector2(0.0F, 0.0F);
      }
   }

   private static Vector2 continueStaticPass(IsoPlayer var0, Vector2 var1, PlayerAvoidanceSteering.State var2, long var3, boolean var5) {
      IsoPlayer var6 = var2.target;
      if (!var2.staticPass || var6 == null) {
         return null;
      } else if (isRequiredContactTarget(var0, var6)) {
         return null;
      } else {
         try {
            if (var6.isDead() || NavGrid.levelOf(var6) != NavGrid.levelOf(var0)) {
               return null;
            }
         } catch (Throwable var15) {
            return null;
         }

         float var7 = var0.getX() - var6.getX();
         float var8 = var0.getY() - var6.getY();
         float var9 = var7 * var7 + var8 * var8;
         float var10 = var1.x * var2.passDirectionX + var1.y * var2.passDirectionY;
         if (!hasPassedStaticBlocker(var7, var8, var2.passDirectionX, var2.passDirectionY) && !(var9 > 9.0F) && !(var10 < 0.15F)) {
            int var11 = var2.side != 0 ? var2.side : deterministicSide(var0, var6);
            Vector2 var12 = new Vector2(var2.passDirectionX, var2.passDirectionY);
            Vector2 var13 = detour(var0, var6, var12, var11);
            if (isSafeDetour(var0, var6, var13)) {
               var2.side = var11;
               var2.sideHoldUntilMs = var3 + 900L;
               return var13;
            } else {
               Vector2 var14 = detour(var0, var6, var12, -var11);
               if (isSafeDetour(var0, var6, var14)) {
                  var2.side = -var11;
                  var2.sideHoldUntilMs = var3 + 900L;
                  return var14;
               } else {
                  return waitOrSqueeze(var2, var12, var3, var5);
               }
            }
         } else {
            return null;
         }
      }
   }

   public static boolean isPrecisionSteering(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         synchronized (STATES) {
            PlayerAvoidanceSteering.State var2 = STATES.get(var0);
            return var2 != null && System.currentTimeMillis() <= var2.precisionUntilMs;
         }
      }
   }

   public static boolean isYielding(IsoPlayer var0) {
      synchronized (STATES) {
         PlayerAvoidanceSteering.State var2 = STATES.get(var0);
         return var2 != null && System.currentTimeMillis() < var2.yieldUntilMs;
      }
   }

   public static void reset(IsoPlayer var0) {
      if (var0 != null) {
         synchronized (STATES) {
            STATES.remove(var0);
         }
      }
   }

   public static String debugState(IsoPlayer var0) {
      if (var0 == null) {
         return "avoidance=nil";
      } else {
         synchronized (STATES) {
            PlayerAvoidanceSteering.State var2 = STATES.get(var0);
            if (var2 == null) {
               return "avoidance=none";
            } else {
               long var3 = var2.blockedSinceMs > 0L ? Math.max(0L, System.currentTimeMillis() - var2.blockedSinceMs) : 0L;
               return "avoidance[target="
                  + (var2.target != null ? var2.target.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(var2.target)) : "nil")
                  + ",staticPass="
                  + var2.staticPass
                  + ",blockedMs="
                  + var3
                  + ",side="
                  + var2.side
                  + "]";
            }
         }
      }
   }

   public static boolean blocksCorridor(float var0, float var1, float var2, float var3) {
      Vector2 var4 = normalized(new Vector2(var2, var3));
      if (var4 == null) {
         return false;
      } else {
         float var5 = var0 * var0 + var1 * var1;
         if (var5 > 2.1025002F) {
            return false;
         } else {
            float var6 = var0 * var4.x + var1 * var4.y;
            if (!(var6 < -0.05F) && !(var6 > 1.45F)) {
               float var7 = Math.abs(var0 * var4.y - var1 * var4.x);
               return var7 <= 0.62F;
            } else {
               return false;
            }
         }
      }
   }

   public static boolean hasPassedStaticBlocker(float var0, float var1, float var2, float var3) {
      Vector2 var4 = normalized(new Vector2(var2, var3));
      if (var4 == null) {
         return true;
      } else {
         float var5 = var0 * var4.x + var1 * var4.y;
         return var5 >= 0.62F;
      }
   }

   private static IsoPlayer nearestBlockingPlayer(IsoPlayer var0, Vector2 var1) {
      IsoPlayer[] var2 = IsoPlayer.players;
      IsoPlayer var3 = null;
      float var4 = Float.MAX_VALUE;
      int var5 = NavGrid.levelOf(var0);

      for (IsoPlayer var9 : var2 != null ? var2 : new IsoPlayer[0]) {
         if (isBlockingCandidate(var0, var9) && NavGrid.levelOf(var9) == var5 && !isRequiredContactTarget(var0, var9)) {
            float var10 = var9.getX() - var0.getX();
            float var11 = var9.getY() - var0.getY();
            if (blocksMovement(var0, var9, var1)) {
               float var12 = var10 * var10 + var11 * var11;
               if (var12 < var4) {
                  var4 = var12;
                  var3 = var9;
               }
            }
         }
      }

      int var16 = 0;

      for (int var17 = (int)Math.floor(var0.getX() - 1.45F); var17 <= (int)Math.floor(var0.getX() + 1.45F); var17++) {
         for (int var18 = (int)Math.floor(var0.getY() - 1.45F); var18 <= (int)Math.floor(var0.getY() + 1.45F); var18++) {
            IsoGridSquare var19 = NavGrid.getSquare(var17, var18, var5);
            if (var19 != null) {
               for (IsoMovingObject var21 : var19.getMovingObjects()) {
                  if (var21 instanceof IsoPlayer) {
                     if (++var16 > 32) {
                        return var3;
                     }

                     IsoPlayer var22 = (IsoPlayer)var21;
                     if (isBlockingCandidate(var0, var22) && NavGrid.levelOf(var22) == var5 && !isRequiredContactTarget(var0, var22)) {
                        float var13 = var22.getX() - var0.getX();
                        float var14 = var22.getY() - var0.getY();
                        float var15 = var13 * var13 + var14 * var14;
                        if (var15 < var4 && blocksMovement(var0, var22, var1)) {
                           var3 = var22;
                           var4 = var15;
                        }
                     }
                  }
               }
            }
         }
      }

      return var3;
   }

   private static boolean isAIControlled(IsoPlayer var0) {
      try {
         return var0.isNpc();
      } catch (Throwable var2) {
         return var0 instanceof IsoNPC;
      }
   }

   private static Vector2 velocity(IsoPlayer var0, Vector2 var1) {
      Vector2 var2 = normalized(var1 != null ? var1 : var0.playerMoveDir);
      if (var2 == null) {
         return new Vector2();
      } else {
         var2.scale(var0.isSprinting() ? 5.0F : (var0.isRunning() ? 3.0F : 1.4F));
         return var2;
      }
   }

   public static boolean predictedContact(float var0, float var1, float var2, float var3) {
      return var0 * var0 + var1 * var1 <= 9.0F && pointSegmentDistanceSq(0.0F, 0.0F, var0, var1, var0 + var2 * 0.4F, var1 + var3 * 0.4F) < 0.3844F;
   }

   private static boolean blocksMovement(IsoPlayer var0, IsoPlayer var1, Vector2 var2) {
      float var3 = var1.getX() - var0.getX();
      float var4 = var1.getY() - var0.getY();
      if (blocksCorridor(var3, var4, var2.x, var2.y)) {
         return true;
      } else if (!(var3 * var3 + var4 * var4 > 9.0F) && NPCFactionRelations.allowsPlayerPassage(var0, var1)) {
         Vector2 var5 = velocity(var0, var2);
         Vector2 var6 = velocity(var1, null);
         return predictedContact(var3, var4, var6.x - var5.x, var6.y - var5.y)
            || inRetreatLane(var1, var0.getX() + var2.x * 0.95F, var0.getY() + var2.y * 0.95F);
      } else {
         return false;
      }
   }

   private static boolean inRetreatLane(IsoPlayer var0, float var1, float var2) {
      Vector2 var3 = normalized(var0.playerMoveDir);
      if (var3 == null) {
         if (!var0.isAiming()) {
            return false;
         }

         var3 = normalized(var0.getForwardDirection());
         if (var3 == null) {
            return false;
         }

         var3.scale(-1.0F);
      }

      float var4 = var1 - var0.getX();
      float var5 = var2 - var0.getY();
      float var6 = var4 * var3.x + var5 * var3.y;
      return var6 > 0.0F && var6 < 1.5F && Math.abs(var4 * var3.y - var5 * var3.x) < 0.65F;
   }

   public static boolean yieldIdleFollower(IsoPlayer var0) {
      if (var0 != null
         && isAIControlled(var0)
         && !var0.isPerformingAttackAnimation()
         && !var0.isPerformingShoveAnimation()
         && !NPCMovementUtil.isClimbing(var0)
         && !VehicleAccess.hasTimedActions(var0)
         && (!(var0 instanceof IsoNPC) || !((IsoNPC)var0).isEquipping())) {
         if (IsoPlayer.players == null) {
            return false;
         } else {
            for (IsoPlayer var4 : IsoPlayer.players) {
               if (var4 != null
                  && NPCFactionRelations.allowsPlayerPassage(var0, var4)
                  && NavGrid.levelOf(var0) == NavGrid.levelOf(var4)
                  && inRetreatLane(var4, var0.getX(), var0.getY())) {
                  if (var0.getCurrentSquare() != null && (var0.getCurrentSquare().HasStairs() || NavGrid.stairDown(var0.getCurrentSquare()) != null)) {
                     return false;
                  }

                  PlayerAvoidanceSteering.State var5 = stateFor(var0);
                  var5.target = var4;
                  var5.playerPriority = true;
                  Vector2 var6 = normalized(var4.playerMoveDir);
                  if (var6 == null) {
                     var6 = normalized(var4.getForwardDirection());
                  }

                  if (var6 == null) {
                     return false;
                  }

                  int var7 = var5.side == 0 ? deterministicSide(var0, var4) : var5.side;

                  for (int var8 = 0; var8 < 2; var8++) {
                     int var9 = var8 == 0 ? var7 : -var7;
                     Vector2 var10 = new Vector2(-var6.y * var9, var6.x * var9);
                     if (isSafeDetour(var0, var4, var10) && !inRetreatLane(var4, var0.getX() + var10.x * 0.95F, var0.getY() + var10.y * 0.95F)) {
                        var5.side = var9;
                        var5.sideHoldUntilMs = System.currentTimeMillis() + 900L;
                        NPCMovementUtil.manualMovement(var0, var10);
                        NavSpeedPolicy.forceWalk(var0);
                        return true;
                     }
                  }
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isBlockingCandidate(IsoPlayer var0, IsoPlayer var1) {
      if (var1 != null && var1 != var0) {
         try {
            return var1.isDead() ? false : var1.getVehicle() == null;
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isRequiredContactTarget(IsoPlayer var0, IsoPlayer var1) {
      if (!NPCFactionRelations.allowsPlayerPassage(var0, var1)) {
         if (!(var0 instanceof IsoNPC)) {
            return false;
         } else {
            IsoNPC var6 = (IsoNPC)var0;

            try {
               NPCTask var3 = var6.getCurrentTask();
               if (var3 != null && var3.targetObject == var1) {
                  return true;
               }
            } catch (Throwable var5) {
            }

            try {
               Object var7 = var6.getBlackboard().get("bestTarget");
               if (var7 == var1) {
                  return true;
               }

               var7 = var6.getBlackboard().get("nearestEnemy");
               if (var7 == var1) {
                  return true;
               }
            } catch (Throwable var4) {
            }

            return false;
         }
      } else {
         Blackboard var2 = CombatTactics.blackboard(var0);
         return var2 != null && var2.getBool("inCombat", false) && CombatMath.isLocalZombieMelee(var0, var2.getMovingObject("bestTarget"));
      }
   }

   private static Vector2 detour(IsoPlayer var0, IsoPlayer var1, Vector2 var2, int var3) {
      float var4 = var1.getX() - var0.getX();
      float var5 = var1.getY() - var0.getY();
      float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
      float var7 = clamp((1.45F - var6) / 0.97F, 0.0F, 1.0F);
      float var8 = -var2.y * var3;
      float var9 = var2.x * var3;
      float var10 = var6 > 0.001F ? -var4 / var6 : var8;
      float var11 = var6 > 0.001F ? -var5 / var6 : var9;
      float var12 = 0.35F + 0.55F * var7;
      float var13 = 0.25F * var7;
      return normalized(new Vector2(var2.x * 0.85F + var8 * var12 + var10 * var13, var2.y * 0.85F + var9 * var12 + var11 * var13));
   }

   private static boolean isSafeDetour(IsoPlayer var0, IsoPlayer var1, Vector2 var2) {
      if (var2 == null) {
         return false;
      } else {
         int var3 = NavGrid.levelOf(var0);
         float var4 = var0.getX() + var2.x * 0.95F;
         float var5 = var0.getY() + var2.y * 0.95F;
         if (!NavPath.corridorWalkable(var0.getX(), var0.getY(), var4, var5, var3)) {
            return false;
         } else {
            Blackboard var6 = CombatTactics.blackboard(var0);
            if (var6 != null && !CombatSurvival.safeSegment(var0, var6, var0.getX(), var0.getY(), var4, var5, System.currentTimeMillis())) {
               return false;
            } else {
               int var7 = 0;

               label96:
               for (int var8 = (int)Math.floor(var4 - 1.0F); var8 <= (int)Math.floor(var4 + 1.0F); var8++) {
                  for (int var9 = (int)Math.floor(var5 - 1.0F); var9 <= (int)Math.floor(var5 + 1.0F); var9++) {
                     IsoGridSquare var10 = NavGrid.getSquare(var8, var9, var3);
                     if (var10 != null) {
                        for (IsoMovingObject var12 : var10.getMovingObjects()) {
                           if (var12 instanceof IsoPlayer && var12 != var0 && var12 != var1) {
                              if (++var7 > 32) {
                                 break label96;
                              }

                              if (var12 instanceof IsoNPC && !((IsoNPC)var12).isPossessed() || !isRequiredContactTarget(var0, (IsoPlayer)var12)) {
                                 float var13 = distanceSq(var0.getX(), var0.getY(), var12.getX(), var12.getY());
                                 if (pointSegmentDistanceSq(var12.getX(), var12.getY(), var0.getX(), var0.getY(), var4, var5)
                                    < Math.min(0.42249995F, var13 - 0.01F)) {
                                    return false;
                                 }
                              }
                           }
                        }
                     }
                  }
               }

               if (NPCFactionRelations.allowsPlayerPassage(var0, var1)) {
                  Vector2 var14 = velocity(var1, null);
                  float var16 = var1.getX() + var14.x * 0.4F;
                  float var18 = var1.getY() + var14.y * 0.4F;
                  if (pointSegmentDistanceSq(var16, var18, var0.getX(), var0.getY(), var4, var5)
                     < Math.min(0.42249995F, distanceSq(var0.getX(), var0.getY(), var16, var18) - 0.01F)) {
                     return false;
                  }

                  if (inRetreatLane(var1, var4, var5) && !inRetreatLane(var1, var0.getX(), var0.getY())) {
                     return false;
                  }
               }

               float var15 = distanceSq(var0.getX(), var0.getY(), var1.getX(), var1.getY());
               float var17 = pointSegmentDistanceSq(var1.getX(), var1.getY(), var0.getX(), var0.getY(), var4, var5);
               if (var15 < 0.2304F) {
                  float var19 = distanceSq(var4, var5, var1.getX(), var1.getY());
                  return var19 > var15 + 0.02F;
               } else {
                  return var17 >= 0.2304F;
               }
            }
         }
      }
   }

   private static float staticClearanceScore(IsoPlayer var0, Vector2 var1) {
      int var2 = NavGrid.levelOf(var0);
      float var3 = var0.getX() + var1.x * 0.55F;
      float var4 = var0.getY() + var1.y * 0.55F;
      float var5 = var0.getX() + var1.x * 1.15F;
      float var6 = var0.getY() + var1.y * 1.15F;
      float var7 = NavPath.lineWalkable(var0.getX(), var0.getY(), var3, var4, var2) ? 1.0F : 0.0F;
      if (NavPath.lineWalkable(var3, var4, var5, var6, var2)) {
         var7++;
      }

      return var7;
   }

   private static Vector2 waitOrSqueeze(PlayerAvoidanceSteering.State var0, Vector2 var1, long var2, boolean var4) {
      if (var0.playerPriority) {
         var0.yieldUntilMs = var2 + 150L;
         return new Vector2();
      } else if (var4) {
         return var1;
      } else {
         if (var0.blockedSinceMs == 0L) {
            var0.blockedSinceMs = var2;
         }

         if (var2 - var0.blockedSinceMs < 1400L) {
            var0.yieldUntilMs = var2 + 150L;
            return new Vector2(0.0F, 0.0F);
         } else {
            return var1;
         }
      }
   }

   private static void markPrecision(PlayerAvoidanceSteering.State var0, long var1, boolean var3) {
      if (var0 != null && !var3) {
         var0.precisionUntilMs = Math.max(var0.precisionUntilMs, var1 + 450L);
      }
   }

   private static boolean isStationary(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0.isJustMoved()) {
               return false;
            } else {
               Vector2 var1 = var0.playerMoveDir;
               return var1 == null || var1.x * var1.x + var1.y * var1.y <= 4.0E-4F;
            }
         } catch (Throwable var2) {
            return true;
         }
      }
   }

   private static void clearStaticPass(PlayerAvoidanceSteering.State var0) {
      if (var0 != null) {
         var0.staticPass = false;
         var0.passDirectionX = 0.0F;
         var0.passDirectionY = 0.0F;
      }
   }

   private static PlayerAvoidanceSteering.State stateFor(IsoPlayer var0) {
      synchronized (STATES) {
         PlayerAvoidanceSteering.State var2 = STATES.get(var0);
         if (var2 == null) {
            var2 = new PlayerAvoidanceSteering.State();
            STATES.put(var0, var2);
         }

         return var2;
      }
   }

   private static int deterministicSide(IsoPlayer var0, IsoPlayer var1) {
      if (isAIControlled(var1)) {
         return 1;
      } else {
         int var2 = System.identityHashCode(var0) ^ Integer.rotateLeft(System.identityHashCode(var1), 13);
         return (var2 & 1) == 0 ? 1 : -1;
      }
   }

   private static Vector2 normalized(Vector2 var0) {
      if (var0 != null && Float.isFinite(var0.x) && Float.isFinite(var0.y)) {
         float var1 = var0.x * var0.x + var0.y * var0.y;
         if (var1 <= 1.0E-6F) {
            return null;
         } else {
            float var2 = 1.0F / (float)Math.sqrt(var1);
            return new Vector2(var0.x * var2, var0.y * var2);
         }
      } else {
         return null;
      }
   }

   private static float pointSegmentDistanceSq(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = var4 - var2;
      float var7 = var5 - var3;
      float var8 = var6 * var6 + var7 * var7;
      if (var8 <= 1.0E-6F) {
         return distanceSq(var0, var1, var2, var3);
      } else {
         float var9 = ((var0 - var2) * var6 + (var1 - var3) * var7) / var8;
         var9 = clamp(var9, 0.0F, 1.0F);
         return distanceSq(var0, var1, var2 + var6 * var9, var3 + var7 * var9);
      }
   }

   private static float distanceSq(float var0, float var1, float var2, float var3) {
      float var4 = var2 - var0;
      float var5 = var3 - var1;
      return var4 * var4 + var5 * var5;
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class State {
      IsoPlayer target;
      int side;
      long sideHoldUntilMs;
      long blockedSinceMs;
      long precisionUntilMs;
      long yieldUntilMs;
      boolean staticPass;
      boolean vehicleContactLatched;
      boolean playerPriority;
      float passDirectionX;
      float passDirectionY;
   }
}
