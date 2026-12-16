package npcfw.utils;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.concurrent.ConcurrentHashMap;
import npcfw.ai.combat.CombatTactics;
import npcfw.core.IsoNPC;
import npcfw.debug.PathfindingDebug;
import npcfw.nav.NavGrid;
import npcfw.nav.NavSpeedPolicy;
import npcfw.nav.PlayerAvoidanceSteering;
import npcfw.vehicle.VehicleAccess;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.ai.State;
import zombie.ai.states.ClimbOverFenceState;
import zombie.ai.states.ClimbOverWallState;
import zombie.ai.states.ClimbThroughWindowState;
import zombie.ai.states.OpenWindowState;
import zombie.characters.IsoPlayer;
import zombie.characters.component.AIComponent;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.WeaponType;
import zombie.iso.Vector2;
import zombie.pathfind.PathFindBehavior2;

public final class NPCMovementUtil {
   private static final ConcurrentHashMap<String, Integer> errCounts = new ConcurrentHashMap<>();
   private static final int MAX_LOGS_PER_SITE = 20;
   private static PrintWriter errWriter;

   private NPCMovementUtil() {
   }

   public static AIBrainPlayerControlVars getVars(IsoPlayer var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            AIComponent var1 = var0.tryGetECSComponent(AIComponent.class);
            if (var1 != null) {
               return var1.getHumanControlVars();
            }
         } catch (Exception var2) {
            logError("getVars", var2);
         }

         return null;
      }
   }

   public static boolean manualMovement(IsoPlayer var0, Vector2 var1) {
      return manualMovement(var0, var1, true);
   }

   public static boolean manualMovementUrgent(IsoPlayer var0, Vector2 var1) {
      return manualMovement(var0, var1, true, true);
   }

   public static boolean manualMovementToward(IsoPlayer var0, Vector2 var1, boolean var2, float var3, float var4, int var5) {
      float var6 = 0.65F;
      if (var0 != null && Float.isFinite(var3) && Float.isFinite(var4) && NavGrid.levelOf(var0) == var5) {
         float var7 = var3 - var0.getX();
         float var8 = var4 - var0.getY();
         var6 = Math.min(0.65F, (float)Math.sqrt(var7 * var7 + var8 * var8));
      }

      boolean var9 = manualMovement(var0, var1, var2, false, var6);
      if (var9
         && var0 instanceof IsoNPC
         && !isClimbing(var0)
         && NavGrid.levelOf(var0) == var5
         && var0.playerMoveDir != null
         && var0.playerMoveDir.getLengthSquared() > 1.0E-6F) {
         ((IsoNPC)var0).setManualMovementClamp(var3, var4, var5);
      }

      return var9;
   }

   public static boolean followPathNext(IsoPlayer var0) {
      if (var0 != null && !isClimbing(var0)) {
         try {
            PathFindBehavior2 var1 = var0.getPathFindBehavior2();
            if (var1 != null && !var1.getIsCancelled() && var1.pathNextIsSet) {
               float var2 = var1.pathNextX;
               float var3 = var1.pathNextY;
               if (Float.isFinite(var2) && Float.isFinite(var3)) {
                  Vector2 var4 = new Vector2(var2 - var0.getX(), var3 - var0.getY());
                  if (var4.x * var4.x + var4.y * var4.y < 0.0025F) {
                     return false;
                  } else {
                     var4.normalize();
                     clearManualMovementClamp(var0);
                     if (var0.playerMoveDir == null) {
                        return false;
                     } else {
                        var0.playerMoveDir.set(var4);
                        var0.setJustMoved(true);
                        var0.setRunning(false);
                        var0.setSprinting(false);
                        var0.setIsAiming(false);
                        var0.setForceRun(false);
                        var0.setForceSprint(false);

                        try {
                           var0.getForwardDirection().set(var4);
                           var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(var4.y, var4.x)));
                        } catch (Throwable var6) {
                        }

                        AIBrainPlayerControlVars var5 = getVars(var0);
                        if (var5 != null) {
                           var5.justMoved = true;
                           var5.running = false;
                           var5.aiming = false;
                           var5.strafeX = 0.0F;
                           var5.strafeY = 0.0F;
                        }

                        if (var0 instanceof IsoNPC) {
                           ((IsoNPC)var0).setManualMovementClamp(var2, var3, NavGrid.levelOf(var0));
                        }

                        PathfindingDebug.movement(var0, "vanilla-engine-path", var4, var4, "applied");
                        return true;
                     }
                  }
               } else {
                  return false;
               }
            } else {
               return false;
            }
         } catch (Exception var7) {
            logError("followPathNext", var7);
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean manualMovement(IsoPlayer var0, Vector2 var1, boolean var2) {
      return manualMovement(var0, var1, var2, false);
   }

   private static boolean manualMovement(IsoPlayer var0, Vector2 var1, boolean var2, boolean var3) {
      return manualMovement(var0, var1, var2, var3, 0.65F);
   }

   private static boolean manualMovement(IsoPlayer var0, Vector2 var1, boolean var2, boolean var3, float var4) {
      if (var0 != null && var1 != null) {
         clearManualMovementClamp(var0);
         if (isClimbing(var0)) {
            return true;
         } else if (!Float.isFinite(var1.x) || !Float.isFinite(var1.y)) {
            logError("manualMovement", new IllegalStateException("NaN direction"));
            stopMovement(var0, var2, false);
            PathfindingDebug.movement(var0, "manual", var1, null, "invalid-direction");
            return false;
         } else if (var1.x == 0.0F && var1.y == 0.0F) {
            stopMovement(var0, var2);
            return true;
         } else {
            try {
               Vector2 var5 = PlayerAvoidanceSteering.adjust(var0, new Vector2(var1.x, var1.y), var3);
               if (var5 != null && !(var5.x * var5.x + var5.y * var5.y <= 1.0E-6F)) {
                  boolean var6 = NavSpeedPolicy.isStairSafetyZone(var0, var5);
                  if (!var6 && NavGrid.isNavigationFloor(var0.getCurrentSquare()) && !NavSpeedPolicy.canSteer(var0, var5, var4)) {
                     stopMovement(var0, var2, false);
                     PathfindingDebug.movement(var0, "manual", var1, var5, "safety-veto");
                     return false;
                  } else {
                     if (var2) {
                        PathfindingDebug.cancelProbe(var0, "NPCMovementUtil.manualMovement");
                        PathFindBehavior2 var7 = var0.getPathFindBehavior2();
                        if (var7 != null) {
                           var7.cancel();
                        }

                        var0.setPath2(null);
                     }

                     if (var0.playerMoveDir == null) {
                        logError("manualMovement", new IllegalStateException("playerMoveDir null on " + var0));
                        return false;
                     } else {
                        if (!var0.isAiming() && !var0.isStrafing()) {
                           var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(var5.y, var5.x)));
                           var0.getForwardDirection().set(var5);
                        }

                        if (var0.isAnimatingBackwards()) {
                           var5.x = -var5.x;
                           var5.y = -var5.y;
                           if (!var0.isStrafing()) {
                              var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(var5.y, var5.x)));
                           }
                        }

                        if (var6) {
                           NavSpeedPolicy.forceWalk(var0);
                        }

                        var0.playerMoveDir.x = var5.x;
                        var0.playerMoveDir.y = var5.y;
                        var0.setJustMoved(true);
                        AIBrainPlayerControlVars var16 = getVars(var0);
                        if (var16 != null) {
                           var16.justMoved = true;
                           float var8 = var5.x;
                           float var9 = -var5.y;
                           float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
                           if (var10 > 0.001F) {
                              var8 /= var10;
                              var9 /= var10;
                           }

                           float var11 = 0.0F;

                           try {
                              var11 = var0.legsSprite.modelSlot.model.animPlayer.getRenderedAngle();
                           } catch (Exception var14) {
                              var11 = var0.getDirectionAngleRadians();
                           }

                           if (var11 > (float) (Math.PI * 2)) {
                              var11 -= (float) (Math.PI * 2);
                           }

                           if (var11 < 0.0F) {
                              var11 += (float) (Math.PI * 2);
                           }

                           float var12 = (float)Math.cos(var11);
                           float var13 = (float)Math.sin(var11);
                           var16.strafeX = var8 * var12 - var9 * var13;
                           var16.strafeY = var8 * var13 + var9 * var12;
                        }

                        PathfindingDebug.movement(var0, "manual", var1, var5, "applied");
                        return true;
                     }
                  }
               } else {
                  stopMovement(var0, var2, false);
                  PathfindingDebug.movement(var0, "manual", var1, var5, "avoidance-yield");
                  return true;
               }
            } catch (Exception var15) {
               logError("manualMovement", var15);
               PathfindingDebug.movement(var0, "manual", var1, null, "error-" + var15.getClass().getSimpleName());
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static void stopMovement(IsoPlayer var0) {
      stopMovement(var0, true);
   }

   public static void stopRangedMovement(IsoPlayer var0) {
      stopMovement(var0);
      if (var0 instanceof IsoNPC && !isClimbing(var0) && !CombatTactics.incapacitated(var0) && !VehicleAccess.hasTimedActions(var0)) {
         ((IsoNPC)var0).setManualMovementClamp(var0.getX(), var0.getY(), NavGrid.levelOf(var0));
      }
   }

   public static void stopMovement(IsoPlayer var0, boolean var1) {
      stopMovement(var0, var1, true);
   }

   private static void stopMovement(IsoPlayer var0, boolean var1, boolean var2) {
      clearManualMovementClamp(var0);
      if (!isClimbing(var0)) {
         try {
            if (var1) {
               PathfindingDebug.cancelProbe(var0, "NPCMovementUtil.stopMovement");
               PathFindBehavior2 var3 = var0.getPathFindBehavior2();
               if (var3 != null) {
                  var3.cancel();
               }

               var0.setPath2(null);
            }

            if (var0.playerMoveDir != null) {
               var0.playerMoveDir.x = 0.0F;
               var0.playerMoveDir.y = 0.0F;
            }

            var0.setJustMoved(false);
            NavSpeedPolicy.forceWalk(var0);
            AIBrainPlayerControlVars var5 = getVars(var0);
            if (var5 != null) {
               var5.justMoved = false;
               var5.running = false;
               var5.strafeX = 0.0F;
               var5.strafeY = 0.0F;
            }

            if (var2) {
               PathfindingDebug.movement(var0, "manual", null, null, "stopped");
            }
         } catch (Exception var4) {
            logError("stopMovement", var4);
         }
      }
   }

   private static void clearManualMovementClamp(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         ((IsoNPC)var0).clearManualMovementClamp();
      }
   }

   public static void enterCombatStance(IsoPlayer var0) {
      AIBrainPlayerControlVars var1 = getVars(var0);
      if (var1 != null) {
         var1.aiming = true;
      }

      var0.setIsAiming(true);
      var0.isCharging = true;

      try {
         setWeaponVisualType(var0, resolveWeaponTypeForVisuals(var0));
      } catch (Exception var3) {
         logError("enterCombatStance", var3);
      }
   }

   public static void enterUnarmedCombatStance(IsoPlayer var0) {
      AIBrainPlayerControlVars var1 = getVars(var0);
      if (var1 != null) {
         var1.aiming = true;
      }

      var0.setIsAiming(true);
      var0.isCharging = true;

      try {
         setWeaponVisualType(var0, WeaponType.UNARMED.getType());
      } catch (Exception var3) {
         logError("enterUnarmedCombatStance", var3);
      }
   }

   public static void enterRangedCombatStance(IsoPlayer var0, HandWeapon var1) {
      normalizeRangedHandState(var0, var1);
      enterCombatStance(var0);

      try {
         if (var1 != null) {
            setWeaponVisualType(var0, WeaponType.getWeaponType(var1).getType());
         }
      } catch (Exception var3) {
         logError("enterRangedCombatStance", var3);
      }
   }

   public static void exitCombatStance(IsoPlayer var0) {
      AIBrainPlayerControlVars var1 = getVars(var0);
      if (var1 != null) {
         var1.aiming = false;
      }

      var0.setIsAiming(false);
      var0.isCharging = false;
      var0.setInitiateAttack(false);
   }

   public static void clearGroundAttackState(IsoPlayer var0) {
      if (var0 != null) {
         boolean var1 = var0 instanceof IsoNPC && ((IsoNPC)var0).shouldPreserveGroundAttackVisual();

         try {
            var0.setAimAtFloor(false);
         } catch (Throwable var9) {
         }

         try {
            var0.targetOnGround = null;
         } catch (Throwable var8) {
         }

         try {
            var0.setShoveStompAnim(false);
         } catch (Throwable var7) {
         }

         try {
            var0.getAttackVars().targetOnGround.set(null);
            var0.getAttackVars().aimAtFloor = false;
         } catch (Throwable var6) {
         }

         if (!var1) {
            try {
               var0.clearVariable("AimFloorAnim");
            } catch (Throwable var5) {
            }
         }

         try {
            var0.clearVariable("NPCFWStompTargetId");
         } catch (Throwable var4) {
         }

         try {
            var0.clearVariable("NPCFWWeaponGroundAttack");
         } catch (Throwable var3) {
         }
      }
   }

   private static String resolveWeaponTypeForVisuals(IsoPlayer var0) {
      InventoryItem var1 = var0.getPrimaryHandItem();
      if (var1 instanceof HandWeapon) {
         HandWeapon var2 = (HandWeapon)var1;
         if (var2.isRanged()) {
            return WeaponType.getWeaponType(var2).getType();
         }
      }

      return WeaponType.getWeaponType(var0).getType();
   }

   private static void setWeaponVisualType(IsoPlayer var0, String var1) {
      String var2 = var1 != null ? var1 : "";
      var0.setVariable("Weapon", var2);
      var0.setVariable("rangedWeapon", "handgun".equals(var2) || "firearm".equals(var2));
   }

   private static void normalizeRangedHandState(IsoPlayer var0, HandWeapon var1) {
      if (var0 != null && var1 != null && var0.getPrimaryHandItem() == var1) {
         try {
            if (var1.isTwoHandWeapon() || var1.isRequiresEquippedBothHands()) {
               if (var0.getSecondaryHandItem() != var1) {
                  var0.setSecondaryHandItem(var1);
               }

               return;
            }

            InventoryItem var2 = var0.getSecondaryHandItem();
            if (var2 == var1 || var2 instanceof HandWeapon) {
               var0.setSecondaryHandItem(null);
            }
         } catch (Exception var3) {
            logError("normalizeRangedHandState", var3);
         }
      }
   }

   public static boolean isClimbing(IsoPlayer var0) {
      try {
         State var1 = var0.getCurrentState();
         return var1 == ClimbOverFenceState.instance()
            || var1 == ClimbThroughWindowState.instance()
            || var1 == ClimbOverWallState.instance()
            || var1 == OpenWindowState.instance();
      } catch (Exception var2) {
         return false;
      }
   }

   private static void logError(String var0, Throwable var1) {
      int var2 = errCounts.merge(var0, 1, Integer::sum);
      if (var2 <= 20) {
         try {
            if (errWriter == null) {
               errWriter = new PrintWriter(new FileWriter("NPCFW_movement_errors.log", true), true);
            }

            errWriter.println(System.currentTimeMillis() + " [" + var0 + " #" + var2 + "] " + var1);
            var1.printStackTrace(errWriter);
         } catch (Exception var4) {
         }
      }
   }
}
