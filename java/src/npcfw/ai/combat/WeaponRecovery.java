package npcfw.ai.combat;

import java.util.Locale;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.core.IsoNPC;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.characters.IsoPlayer;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;

public final class WeaponRecovery {
   static final String NAV = "combatRecovery";
   private static long nextToken;

   private WeaponRecovery() {
   }

   public static boolean active(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      return var1 != null
         && var1.recovery.stage != WeaponRecovery.Stage.IDLE
         && var1.recovery.stage != WeaponRecovery.Stage.FAILED
         && (var1.recovery.token != 0L || System.currentTimeMillis() - var1.recovery.lastThreatAt < 12000L);
   }

   public static boolean ownsSelection(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      return var1 != null
         && (var1.recovery.stage != WeaponRecovery.Stage.IDLE && var1.recovery.stage != WeaponRecovery.Stage.FAILED || var1.recovery.lockedWeapon != null);
   }

   public static boolean failed(Blackboard var0, HandWeapon var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var0);
      return var2 != null && var2.recovery.stage == WeaponRecovery.Stage.FAILED && var2.recovery.weapon == var1;
   }

   public static boolean tick(IsoPlayer var0, Blackboard var1) {
      InventoryItem var2 = var0.getPrimaryHandItem();
      return tick(var0, var1, var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged() ? (HandWeapon)var2 : null);
   }

   public static boolean tickWhileFollowing(IsoPlayer var0, Blackboard var1) {
      if (active(var1)) {
         return tick(var0, var1);
      } else if (!CQBMode.appliesTo(var0, var1)) {
         return false;
      } else if (var0 instanceof IsoNPC && ((IsoNPC)var0).isEquipping()) {
         return false;
      } else {
         InventoryItem var2 = var0.getPrimaryHandItem();
         if (!(var2 instanceof HandWeapon)) {
            return false;
         } else {
            HandWeapon var3 = (HandWeapon)var2;
            return var3.isRanged()
               && var3.getCondition() > 0
               && !CombatTactics.weaponReady(var0, var3)
               && (var3.isJammed() || WeaponSelector.isLoaded(var3))
               && tick(var0, var1, var3);
         }
      }
   }

   public static void reconcile(IsoPlayer var0, Blackboard var1) {
      WeaponRecovery.State var2 = CombatTactics.get(var1).recovery;
      if (var2.order != null
         && (
            var2.order != var1.getOrder()
               || var2.followTarget != var1.getFollowTarget()
               || !var2.roe.equals(var1.getString("roe", "mixed"))
               || var2.guardX != var1.getGuardX()
               || var2.guardY != var1.getGuardY()
               || var2.guardZ != var1.getGuardZ()
               || var2.lockedWeapon != null && var0.getPrimaryHandItem() != var2.lockedWeapon && var2.stage != WeaponRecovery.Stage.SWITCH
         )) {
         clear(var0, var1);
      }
   }

   public static String startTacticalReload(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      WeaponRecovery.State var3 = CombatTactics.get(var1).recovery;
      if (var3.stage != WeaponRecovery.Stage.IDLE || var3.token != 0L || VehicleAccess.hasTimedActions(var0)) {
         return "busy";
      } else if (!CQBMode.mayStartReload(var0, var1)) {
         return "covering";
      } else {
         long var4 = System.currentTimeMillis();
         own(var0, var1, var3, var2, var4);
         if (!begin(var0, var3, var2, "TACTICAL_RELOAD", WeaponRecovery.Stage.RELOAD, var4)) {
            String var6 = var3.nativeStage;
            clear(var0, var1);
            return var6;
         } else {
            var1.set("ranged.needsReload", true);
            return "queued";
         }
      }
   }

   private static void own(IsoPlayer var0, Blackboard var1, WeaponRecovery.State var2, HandWeapon var3, long var4) {
      var2.weapon = var3;
      var2.startedAt = var2.lastThreatAt = var4;
      var2.stage = WeaponRecovery.Stage.SEEK_COVER;
      var2.order = var1.getOrder();
      var2.followTarget = var1.getFollowTarget();
      var2.roe = var1.getString("roe", "mixed");
      var2.guardX = var1.getGuardX();
      var2.guardY = var1.getGuardY();
      var2.guardZ = var1.getGuardZ();
      RangedCombatNode.cancelFire(var0, var1, "weapon_recovery");
   }

   public static boolean tick(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      CombatTactics.Context var3 = CombatTactics.get(var1);
      WeaponRecovery.State var4 = var3.recovery;
      long var5 = System.currentTimeMillis();
      CombatSurvival.State var7 = CombatSurvival.assess(var0, var1, var5);
      if (var2 == null && var4.token != 0L) {
         var2 = var4.weapon;
      }

      if (!CombatTactics.autonomous(var0) || var2 == null) {
         clear(var0, var1);
         return false;
      } else if (!var3.fire.pending && !var0.isPerformingAttackAnimation() && !var0.isPerformingShoveAnimation()) {
         boolean var8 = CombatTactics.weaponReady(var0);
         if (var4.stage == WeaponRecovery.Stage.IDLE && var8) {
            return false;
         } else {
            if (var4.weapon != null && var4.weapon != var2 && var4.backup != var2) {
               clear(var0, var1);
            }

            if (var4.stage == WeaponRecovery.Stage.IDLE) {
               own(var0, var1, var4, var2, var5);
            }

            CombatTactics.Contact var9 = RangedPositioning.currentThreat(var0, var1, var3.selected, var5);
            if (var9 != null && (var9.visible || var3.pressure.active(var5))) {
               var4.lastThreatAt = var5;
            }

            float var10 = var9 == null ? Float.POSITIVE_INFINITY : (float)Math.hypot(var0.getX() - var9.x, var0.getY() - var9.y);
            boolean var11 = var7.protectedHere;
            boolean var12 = var7.exposed;
            boolean var13 = var7.immediate || var12 && var3.pressure.urgent(var5);
            var1.set("ranged.needsReload", !var8);
            var3.phase = CombatTactics.Phase.WEAPON_RECOVERY;
            NPCVirtualAim.clear(var0, var1);
            if (var5 >= var4.nextScanAt) {
               var4.nextScanAt = var5 + 500L;
               var4.supply = WeaponSelector.hasReloadSupply(var0, var2);
               int var14 = var2.getCurrentAmmoCount() * 31
                  + (var2.isRoundChambered() ? 1 : 0)
                  + (var2.isContainsClip() ? 2 : 0)
                  + (var2.isJammed() ? 4 : 0)
                  + (var4.supply ? 8 : 0);
               if (var4.signature != var14) {
                  var4.signature = var14;
                  var4.failures = 0;
               }

               if (var4.token == 0L) {
                  var4.backup = WeaponSelector.findLoadedAlternative(var0, var1, var2);
               }
            }

            if (var4.token != 0L) {
               KahluaTable var21 = table(call("recoveryStatus", var0, (double)var4.token));
               String var15 = word(var21, "status", "failed");
               String var16 = word(var21, "stage", "");
               float var17 = number(var21, "progress", 0.0F);
               if (!var16.equals(var4.nativeStage) || var17 > var4.progress + 0.001F) {
                  var4.nativeStage = var16;
                  var4.progress = var17;
                  var4.lastProgressAt = var5;
               }

               if ("busy".equals(var15) || "cancelling".equals(var15)) {
                  var3.position.progressAt = var5;
                  WeaponRecovery.Stage var25 = var4.stage;
                  boolean var19 = var5 - var4.lastProgressAt > 5000L;
                  boolean var20 = !var4.cancelRequested
                     && (!var4.cycling || Math.min(var10, var7.closestZombie) <= 1.25F)
                     && (
                        var7.immediate
                           || var4.stage != WeaponRecovery.Stage.SWITCH
                              && !var11
                              && var13
                              && (
                                 var4.backup != null
                                    || (var10 <= 2.25F || var3.pressure.urgent(var5))
                                       && (var4.escaping || startEscape(var0, var1, var4, var9, var5))
                                       && (var10 <= 2.25F || CombatSurvival.protection(var0, var1, var4.escapeX, var4.escapeY, false, var5) >= 0.3F)
                              )
                     );
                  var4.stage = var25;
                  if (!var4.cancelRequested && (var19 || var20)) {
                     var4.cancelRequested = true;
                     var4.stage = WeaponRecovery.Stage.CANCELLING;
                     if (var19) {
                        var4.failures++;
                     }

                     call("cancelRecovery", var0, (double)var4.token);
                  }

                  if (var4.cancelRequested || !flag(var21, "canWalk")) {
                     stop(var0, var1);
                  } else if (var4.cycling && var3.position.chosen == null) {
                     if (!RangedCombatNode.continueRetreat(var0, var1, var3, var5, true)) {
                        stop(var0, var1);
                     }

                     NavSpeedPolicy.forceWalk(var0);
                  } else {
                     if (!var12 && !var7.immediate && CQBMode.moveInFormationWhileReloading(var0, var1)) {
                        var4.escaping = false;
                     } else if (var11 && !var7.immediate) {
                        var4.escaping = false;
                        var3.position.planning = false;
                        stop(var0, var1);
                     } else if (RangedPositioning.tick(var0, var1, var2, true)) {
                        var4.escaping = false;
                     } else if (var12
                        && var4.stage != WeaponRecovery.Stage.SWITCH
                        && !var4.cycling
                        && (var4.escaping || startEscape(var0, var1, var4, var9, var5))) {
                        if (!moveEscape(var0, var1, var4, var5)) {
                           var4.escaping = false;
                        }
                     } else {
                        stop(var0, var1);
                     }

                     var4.stage = var25;
                     if (!flag(var21, "canRun")) {
                        NavSpeedPolicy.forceWalk(var0);
                     }
                  }

                  choose(var3, var4, var4.cancelRequested ? "recovery_cancel" : "recovery_" + var4.stage.name().toLowerCase(Locale.ROOT), var5);
                  if (var0.playerMoveDir.getLengthSquared() < 1.0E-5F) {
                     CombatLocomotion.watchThreat(var0, var1);
                  }

                  return true;
               }

               boolean var18 = var4.backup != null && var4.backup == var0.getPrimaryHandItem();
               var4.token = 0L;
               var4.cancelRequested = false;
               var4.nativeStage = "";
               var4.nextScanAt = 0L;
               if (var18) {
                  var4.lockedWeapon = (HandWeapon)var0.getPrimaryHandItem();
                  var4.weapon = var4.lockedWeapon;
               }

               if ("failed".equals(var15) || "ready".equals(var15) && !CombatTactics.weaponReady(var0)) {
                  var4.failures++;
               }

               if ("cancelled".equals(var15)) {
                  var4.nextRequestAt = var5 + (var4.backup != null ? 0L : 750L);
                  if (var4.backup != null && var13) {
                     var4.escaping = false;
                  }
               }

               var4.stage = WeaponRecovery.Stage.SEEK_COVER;
               if (!(var0.getPrimaryHandItem() instanceof HandWeapon)) {
                  clear(var0, var1);
                  return false;
               }

               var2 = (HandWeapon)var0.getPrimaryHandItem();
               var8 = CombatTactics.weaponReady(var0);
               if (!var8) {
                  var4.cycling = false;
               }
            }

            String var22 = var8 ? "READY" : RangedCombatNode.recoveryOperation(var0, var2, var4.supply);
            if (var8 || !var22.isEmpty() && var4.failures < 2) {
               if (var4.stage == WeaponRecovery.Stage.FAILED) {
                  var4.stage = WeaponRecovery.Stage.SEEK_COVER;
               }

               if (var8 || var11 && !var7.immediate) {
                  var4.escaping = false;
               }

               if (var7.immediate && var7.closestZombie <= 1.25F && var4.token == 0L) {
                  var4.stage = WeaponRecovery.Stage.SEEK_COVER;
                  return false;
               } else {
                  if (var4.escaping) {
                     if (moveEscape(var0, var1, var4, var5)) {
                        choose(var3, var4, "recovery_escape", var5);
                        return true;
                     }

                     var4.escaping = false;
                  }

                  if (var8) {
                     var4.stage = WeaponRecovery.Stage.IDLE;
                     var4.cycling = false;
                     var1.set("ranged.needsReload", false);
                     CQBMode.finishReload(var0);
                     return false;
                  } else if (VehicleAccess.hasTimedActions(var0)) {
                     stop(var0, var1);
                     choose(var3, var4, "recovery_other_action", var5);
                     return true;
                  } else if ("READY".equals(var22)) {
                     var4.stage = WeaponRecovery.Stage.IDLE;
                     var1.set("ranged.needsReload", false);
                     CQBMode.finishReload(var0);
                     return false;
                  } else {
                     boolean var23 = var2.isRackAfterShoot()
                        && var2.isSpentRoundChambered()
                        && !var2.isJammed()
                        && !var2.isRoundChambered()
                        && var2.getCurrentAmmoCount() >= Math.max(1, var2.getAmmoPerShoot());
                     if (var23
                        && (var10 > 1.25F || var11)
                        && var5 >= var4.nextRequestAt
                        && var4.failures < 2
                        && begin(var0, var4, var2, "RACK", WeaponRecovery.Stage.RACK, var5)) {
                        var4.cycling = true;
                        stop(var0, var1);
                        choose(var3, var4, "recovery_rack", var5);
                        return true;
                     } else if ((var13 || var12 && var10 <= 5.0F)
                        && var4.backup != null
                        && var5 >= var4.nextRequestAt
                        && var4.failures < 2
                        && begin(var0, var4, var4.backup, "EQUIP", WeaponRecovery.Stage.SWITCH, var5)) {
                        stop(var0, var1);
                        choose(var3, var4, "recovery_switch", var5);
                        return true;
                     } else {
                        boolean var24 = !var11 && RangedPositioning.tick(var0, var1, var2, true);
                        if (var24 && !var11) {
                           var4.stage = WeaponRecovery.Stage.SEEK_COVER;
                           choose(var3, var4, "recovery_cover", var5);
                           return true;
                        } else if (var12 && var3.position.planning && var5 - var4.startedAt < 1500L) {
                           if (RangedPositioning.evadeWhilePlanning(var0, var1)) {
                              choose(var3, var4, "recovery_find_cover", var5);
                              return true;
                           } else {
                              stop(var0, var1);
                              choose(var3, var4, "recovery_find_cover", var5);
                              return true;
                           }
                        } else if (var13 && !var11 && startEscape(var0, var1, var4, var9, var5) && (var10 <= 5.0F || var4.escapeProtection >= 0.3F)) {
                           moveEscape(var0, var1, var4, var5);
                           choose(var3, var4, "recovery_escape", var5);
                           return true;
                        } else if (var5 >= var4.nextRequestAt && !var22.isEmpty() && var4.failures < 2 && CQBMode.mayStartReload(var0, var1)) {
                           stop(var0, var1);
                           if (begin(var0, var4, var2, var22, "RACK".equals(var22) ? WeaponRecovery.Stage.RACK : WeaponRecovery.Stage.RELOAD, var5)) {
                              choose(var3, var4, "recovery_" + var4.stage.name().toLowerCase(Locale.ROOT), var5);
                           } else {
                              choose(var3, var4, "recovery_refused_" + var4.nativeStage, var5);
                           }

                           return true;
                        } else {
                           stop(var0, var1);
                           var4.stage = WeaponRecovery.Stage.SEEK_COVER;
                           choose(var3, var4, "recovery_wait", var5);
                           if (var5 - var4.lastThreatAt >= 12000L) {
                              clear(var0, var1);
                              return false;
                           } else {
                              return true;
                           }
                        }
                     }
                  }
               }
            } else {
               var4.escaping = false;
               if (var4.backup != null
                  && var5 >= var4.nextRequestAt
                  && var4.failures <= 2
                  && begin(var0, var4, var4.backup, "EQUIP", WeaponRecovery.Stage.SWITCH, var5)) {
                  stop(var0, var1);
                  choose(var3, var4, "recovery_switch", var5);
                  return true;
               } else {
                  if (var4.stage != WeaponRecovery.Stage.FAILED) {
                     stop(var0, var1);
                  }

                  var4.stage = WeaponRecovery.Stage.FAILED;
                  var4.lockedWeapon = null;
                  CQBMode.finishReload(var0);
                  choose(var3, var4, "recovery_unavailable", var5);
                  return false;
               }
            }
         }
      } else {
         return false;
      }
   }

   private static boolean begin(IsoPlayer var0, WeaponRecovery.State var1, HandWeapon var2, String var3, WeaponRecovery.Stage var4, long var5) {
      long var7 = ++nextToken;
      Object var9 = call("beginRecovery", var0, var2, var3, (double)var7);
      var1.nextRequestAt = var5 + 250L;
      if (!"queued".equals(var9)) {
         var1.nativeStage = var9 == null ? "unavailable" : var9.toString();
         if (!"busy".equals(var9)) {
            var1.failures++;
         }

         return false;
      } else {
         var1.token = var7;
         var1.stage = var4;
         var1.lastProgressAt = var5;
         var1.progress = -1.0F;
         var1.nativeStage = "";
         return true;
      }
   }

   private static boolean startEscape(IsoPlayer var0, Blackboard var1, WeaponRecovery.State var2, CombatTactics.Contact var3, long var4) {
      if (var3 != null && var4 >= var2.nextEscapeAt) {
         var2.nextEscapeAt = var4 + 750L;
         double var6 = Math.atan2(var0.getY() - var3.y, var0.getX() - var3.x);
         float var8 = -Float.MAX_VALUE;

         for (double var12 : new double[]{0.0, 0.785, -0.785, 1.57, -1.57}) {
            float var14 = var0.getX() + (float)Math.cos(var6 + var12) * 3.0F;
            float var15 = var0.getY() + (float)Math.sin(var6 + var12) * 3.0F;
            if (CombatTactics.permitsPosition(var0, var1, var14, var15, NavGrid.levelOf(var0))
               && NavPath.corridorWalkable(var0.getX(), var0.getY(), var14, var15, NavGrid.levelOf(var0))) {
               boolean var16 = true;

               for (int var17 = 1; var17 < 6; var17++) {
                  var16 &= CombatTactics.permitsPosition(
                     var0, var1, var0.getX() + (var14 - var0.getX()) * var17 / 6.0F, var0.getY() + (var15 - var0.getY()) * var17 / 6.0F, NavGrid.levelOf(var0)
                  );
               }

               if (var16 && CombatSurvival.safeSegment(var0, var1, var0.getX(), var0.getY(), var14, var15, var4)) {
                  float var20 = CombatSurvival.protection(var0, var1, var14, var15, false, var4);
                  float var18 = (float)Math.hypot(var14 - var3.x, var15 - var3.y);
                  float var19 = var20 * 100.0F + var18 * 2.0F - CombatSurvival.zombiePenalty(var0, var1, var14, var15, var4);
                  if (var19 > var8) {
                     var8 = var19;
                     var2.escapeX = var14;
                     var2.escapeY = var15;
                     var2.escapeProtection = var20;
                  }
               }
            }
         }

         if (var8 == -Float.MAX_VALUE) {
            return false;
         } else {
            var2.escapeAt = var2.escapeProgressAt = var4;
            var2.progressX = var0.getX();
            var2.progressY = var0.getY();
            var2.escaping = true;
            var2.stage = WeaponRecovery.Stage.ESCAPE;
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean moveEscape(IsoPlayer var0, Blackboard var1, WeaponRecovery.State var2, long var3) {
      float var5 = (float)Math.hypot(var0.getX() - var2.escapeX, var0.getY() - var2.escapeY);
      if (!CombatSurvival.safeSegment(var0, var1, var0.getX(), var0.getY(), var2.escapeX, var2.escapeY, var3)) {
         stop(var0, var1);
         return false;
      } else if (!(var5 <= 0.3F) && CombatTactics.permitsPosition(var0, var1, var2.escapeX, var2.escapeY, NavGrid.levelOf(var0))) {
         if (Math.hypot(var0.getX() - var2.progressX, var0.getY() - var2.progressY) > 0.2F) {
            var2.progressX = var0.getX();
            var2.progressY = var0.getY();
            var2.escapeProgressAt = var3;
         }

         if (var3 - var2.escapeProgressAt >= 1600L) {
            stop(var0, var1);
            return false;
         } else {
            var2.stage = WeaponRecovery.Stage.ESCAPE;
            boolean var6 = RangedPositioning.travelPosture(var0, var1, var5, false);
            NavSpeedPolicy.combatDestination(var0, var2.escapeX, var2.escapeY);
            NavMover.moveToward(var0, var1, "combatRecovery", var2.escapeX, var2.escapeY, NavGrid.levelOf(var0), var6);
            return true;
         }
      } else {
         stop(var0, var1);
         return false;
      }
   }

   private static void choose(CombatTactics.Context var0, WeaponRecovery.State var1, String var2, long var3) {
      var1.reason = var2;
      var0.movementOwner = "weapon_recovery";
      var0.choose(var1.escaping ? CombatTactics.Action.BACK_OFF : CombatTactics.Action.RECOVER, var2, var3);
   }

   private static void stop(IsoPlayer var0, Blackboard var1) {
      NavMover.clear(var1, "combatRecovery");
      NavSpeedPolicy.clearCombatTravel(var0);
      NPCMovementUtil.stopMovement(var0);
      NavSpeedPolicy.forceWalk(var0);
   }

   public static void clear(IsoPlayer var0, Blackboard var1) {
      CQBMode.finishReload(var0);
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      if (var2 != null) {
         if (var0 != null && var2.recovery.token != 0L) {
            call("cancelRecovery", var0, (double)var2.recovery.token);
         }

         var2.recovery.reset();
         var1.remove("ranged.needsReload");
         NavMover.clear(var1, "combatRecovery");
      }
   }

   private static Object call(String var0, Object... var1) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var2 = LuaManager.env.rawget("NPCFW_RangedActions_" + var0);
            if (var2 == null) {
               return null;
            } else {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var1);
               return var3 != null && var3.isSuccess() && var3.size() > 0 ? var3.get(0) : null;
            }
         } else {
            return null;
         }
      } catch (Exception var4) {
         return null;
      }
   }

   private static KahluaTable table(Object var0) {
      return var0 instanceof KahluaTable ? (KahluaTable)var0 : null;
   }

   private static String word(KahluaTable var0, String var1, String var2) {
      Object var3 = var0 == null ? null : var0.rawget(var1);
      return var3 == null ? var2 : var3.toString();
   }

   private static float number(KahluaTable var0, String var1, float var2) {
      Object var3 = var0 == null ? null : var0.rawget(var1);
      return var3 instanceof Number ? ((Number)var3).floatValue() : var2;
   }

   private static boolean flag(KahluaTable var0, String var1) {
      return var0 != null && Boolean.TRUE.equals(var0.rawget(var1));
   }

   public static enum Stage {
      IDLE,
      SEEK_COVER,
      RELOAD,
      RACK,
      SWITCH,
      CANCELLING,
      ESCAPE,
      FAILED;
   }

   public static final class State {
      public WeaponRecovery.Stage stage = WeaponRecovery.Stage.IDLE;
      public HandWeapon weapon;
      public HandWeapon backup;
      public HandWeapon lockedWeapon;
      public long token;
      public long startedAt;
      public long lastThreatAt;
      public long nextScanAt;
      public long lastProgressAt;
      public long nextRequestAt;
      public float progress;
      public float escapeX;
      public float escapeY;
      public float escapeProtection;
      public float progressX;
      public float progressY;
      public long escapeAt;
      public long escapeProgressAt;
      public long nextEscapeAt;
      public int failures;
      public int signature;
      public boolean supply;
      public boolean escaping;
      public boolean cancelRequested;
      public boolean cycling;
      public String nativeStage = "";
      public String reason = "idle";
      public Blackboard.OrderType order;
      public Object followTarget;
      public String roe;
      public float guardX;
      public float guardY;
      public float guardZ;

      public void reset() {
         this.stage = WeaponRecovery.Stage.IDLE;
         this.weapon = this.backup = this.lockedWeapon = null;
         this.token = this.startedAt = this.lastThreatAt = this.nextScanAt = this.lastProgressAt = this.nextRequestAt = this.escapeAt = this.nextEscapeAt = 0L;
         this.failures = this.signature = 0;
         this.supply = this.escaping = this.cancelRequested = this.cycling = false;
         this.progress = 0.0F;
         this.nativeStage = "";
         this.reason = "idle";
         this.order = null;
         this.followTarget = null;
         this.roe = null;
      }
   }
}
