package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCBootstrap;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.core.PartyCommandCoordinator;
import npcfw.core.PartyLinkManager;
import npcfw.core.PlayerAIController;
import npcfw.nav.NavGrid;
import npcfw.nav.NavInteract;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.ai.State;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.Vector2;

public final class CQBMode {
   public static final String MOD_DATA_KEY = "npcfwCQBMode";
   private static final float CATCHUP_ENTER_SLOT_ERROR = 1.25F;
   private static final float CATCHUP_EXIT_SLOT_ERROR = 0.55F;
   private static final float COLUMN_FIRST_BACK = 0.85F;
   private static final float COLUMN_SPACING = 1.05F;
   private static final float TRAIL_CURVE_LOOKBACK = 3.25F;
   private static final float SHARP_TURN_DOT = 0.75F;
   public static final float SLOT_TOLERANCE = 0.75F;
   public static final float MOVING_SLOT_TOLERANCE = 0.25F;
   public static final float MOVING_SLOT_RESUME_TOLERANCE = 0.4F;
   private static final float MOVING_LATERAL_STEER_MAX = 0.35F;
   private static final float TRAIL_SAMPLE_SPACING_SQ = 0.0064F;
   private static final float TRAIL_RESET_DISTANCE_SQ = 6.25F;
   private static final int TRAIL_MAX_POINTS = 64;
   private static final long TRAIL_SETTLE_MS = 350L;
   private static final float IMMEDIATE_RANGE_SQ = 2.25F;
   private static final float PRESSURE_RANGE_SQ = 25.0F;
   private static final float CURRENT_AIM_HALF_ARC_DEGREES = 35.0F;
   private static final long HEADING_HYSTERESIS_MS = 300L;
   private static final long SHOULDER_COMMIT_MS = 2000L;
   private static final long COVERAGE_LANE_COMMIT_MS = 800L;
   private static final long THREAT_FOCUS_COMMIT_MS = 1200L;
   private static final long FORMATION_OPEN_COMMIT_MS = 800L;
   private static final long THRESHOLD_CLEAR_COMMIT_MS = 650L;
   private static final long FORMATION_SNAPSHOT_MS = 80L;
   private static final long SLOT_REPORT_TTL_MS = 350L;
   private static final long PACE_SAMPLE_MS = 200L;
   private static final float WATCH_AIM_TURN_DEGREES_PER_SECOND = 210.0F;
   private static final long WATCH_AIM_REBASE_MS = 250L;
   private static final long WATCH_SCAN_DWELL_MS = 900L;
   private static final long GEOMETRY_CACHE_MS = 180L;
   private static final int GEOMETRY_LANE_COUNT = 8;
   private static final float GEOMETRY_RAY_RANGE = 3.0F;
   private static final float PORTAL_SCAN_RANGE_SQ = 5.0625F;
   private static final float THRESHOLD_RANGE_SQ = 0.80999994F;
   private static final long TARGET_CLAIM_MS = 1200L;
   private static final long ASSIGNMENT_BLOCKED_MS = 400L;
   private static final long ASSIGNMENT_RETRY_MS = 900L;
   private static final long ALIGNED_FIRE_WATCHDOG_MS = 700L;
   private static final float ALIGNED_FIRE_WATCHDOG_DEGREES = 12.0F;
   private static final long RELOAD_CLAIM_MS = 5000L;
   private static final Map<IsoMovingObject, CQBMode.TargetClaim> TARGET_CLAIMS = new WeakHashMap<>();
   private static final Map<String, CQBMode.ReloadClaim> RELOAD_CLAIMS = new HashMap<>();
   private static final Map<IsoMovingObject, CQBMode.BreadcrumbTrail> LEADER_TRAILS = new WeakHashMap<>();
   private static final Map<IsoMovingObject, CQBMode.FormationState> FORMATION_STATES = new WeakHashMap<>();

   private CQBMode() {
   }

   public static boolean isEnabled(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            Object var1 = var0.getModData().rawget("npcfwCQBMode");
            if (var1 instanceof Boolean) {
               return (Boolean)var1;
            } else {
               return var1 instanceof Number
                  ? ((Number)var1).intValue() != 0
                  : var1 != null && ("true".equalsIgnoreCase(var1.toString()) || "on".equalsIgnoreCase(var1.toString()) || "1".equals(var1.toString()));
            }
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static void setEnabled(IsoPlayer var0, boolean var1) {
      if (var0 != null) {
         try {
            var0.getModData().rawset("npcfwCQBMode", var1);
         } catch (Throwable var3) {
         }

         Blackboard var2 = blackboardFor(var0);
         if (var1) {
            PartyCommandCoordinator.cancel(var0, false);
         } else {
            clearTransient(var0, var2);
         }
      }
   }

   public static boolean appliesTo(IsoPlayer var0, Blackboard var1) {
      if (!isEnabled(var0) || var1 == null || var1.getOrder() != Blackboard.OrderType.FOLLOW) {
         return false;
      } else if (var0 instanceof IsoNPC && ((IsoNPC)var0).getNPCData() != null && ((IsoNPC)var0).getNPCData().directOrder != null) {
         return false;
      } else {
         IsoMovingObject var2 = var1.getFollowTarget();
         return var2 instanceof IsoPlayer && var2 != var0 && PartyLinkManager.isLinkedToLeader(var0, var2);
      }
   }

   public static boolean prepare(IsoPlayer var0, Blackboard var1) {
      if (!appliesTo(var0, var1)) {
         return false;
      } else if (var0.getVehicle() == null && !NPCMovementUtil.isClimbing(var0) && !PartyCommandCoordinator.isActive(var0) && !hasTimedAction(var0)) {
         WeaponSelector.enforceROE(var0, var1);
         return true;
      } else {
         return false;
      }
   }

   public static List<IsoPlayer> followersOf(IsoMovingObject var0) {
      ArrayList var1 = new ArrayList();
      if (var0 == null) {
         return var1;
      } else {
         try {
            for (IsoNPC var3 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var3 != null && !var3.isDead() && NPCManager.isActivePartyMember(var3)) {
                  Blackboard var4 = var3.getBlackboard();
                  if (var4 != null
                     && var4.getOrder() == Blackboard.OrderType.FOLLOW
                     && var4.getFollowTarget() == var0
                     && PartyLinkManager.isLinkedToLeader(var3, var0)) {
                     var1.add(var3);
                  }
               }
            }

            IsoPlayer var6 = NPCPossession.getOriginalPlayer();
            PlayerAIController var7 = NPCPossession.getOriginalPlayerAI();
            if (var6 != null
               && var7 != null
               && var6.isAlive()
               && var7.getOrder() == PlayerAIController.Order.FOLLOW
               && var7.getFollowTarget() == var0
               && !var1.contains(var6)
               && PartyLinkManager.isLinkedToLeader(var6, var0)) {
               var1.add(var6);
            }
         } catch (Throwable var5) {
         }

         var1.sort(Comparator.comparing(CQBMode::sortKey));
         return var1;
      }
   }

   public static CQBMode.Formation formationFor(IsoPlayer var0, Blackboard var1) {
      if (!appliesTo(var0, var1)) {
         return null;
      } else {
         IsoMovingObject var2 = var1.getFollowTarget();
         if (NavGrid.levelOf(var0) == NavGrid.levelOf(var2)
            && !NPCMovementUtil.isClimbing(var0)
            && (!(var2 instanceof IsoPlayer) || !NPCMovementUtil.isClimbing((IsoPlayer)var2))) {
            CQBMode.FormationSnapshot var3 = formationSnapshot(var2);
            List var4 = var3.followers;
            int var5 = var4.indexOf(var0);
            if (var5 < 0) {
               return null;
            } else {
               int var6 = Math.min(3, var4.size());
               var5 = Math.min(var5, 2);
               Vector2 var7 = new Vector2(var3.forwardX, var3.forwardY);
               boolean var8 = var3.column;
               float var9 = var8 ? columnBack(var5) : slotBack(var6, var5);
               CQBMode.Breadcrumb var10 = var2 instanceof IsoPlayer ? breadcrumbFor((IsoPlayer)var2, var9) : null;
               Vector2 var11 = var10 != null ? new Vector2(var10.forwardX, var10.forwardY) : var7;
               float var12 = var8 ? 0.0F : slotSide(var6, var5);
               if (var6 == 1) {
                  var12 *= chooseShoulder(var0, var2, var1, var11);
               }

               float var13 = -var7.y;
               float var14 = var7.x;
               boolean var15 = false;
               float var16 = var2.getX() - var7.x * var9;
               float var17 = var2.getY() - var7.y * var9;
               float var18 = var16 + var13 * var12;
               float var19 = var17 + var14 * var12;
               if (!usableSlot(var2, var18, var19)) {
                  var18 = var2.getX() - var7.x * var9 * 0.65F + var13 * var12 * 0.65F;
                  var19 = var2.getY() - var7.y * var9 * 0.65F + var14 * var12 * 0.65F;
                  if (!usableSlot(var2, var18, var19)) {
                     var15 = true;
                     var18 = var2.getX();
                     var19 = var2.getY();
                  }
               }

               if (var10 != null) {
                  float var20 = -var10.forwardY;
                  float var21 = var10.forwardX;
                  float var22 = var10.x + var20 * var12;
                  float var23 = var10.y + var21 * var12;
                  if (!usableTrailSlot(var10, var22, var23, NavGrid.levelOf(var2))) {
                     var22 = var10.x + var20 * var12 * 0.65F;
                     var23 = var10.y + var21 * var12 * 0.65F;
                     if (!usableTrailSlot(var10, var22, var23, NavGrid.levelOf(var2))) {
                        var15 = true;
                        CQBMode.Breadcrumb var24 = !var8 && var2 instanceof IsoPlayer ? breadcrumbFor((IsoPlayer)var2, columnBack(var5)) : null;
                        if (var24 != null) {
                           var10 = var24;
                           var11 = new Vector2(var24.forwardX, var24.forwardY);
                           var22 = var24.x;
                           var23 = var24.y;
                        } else {
                           var22 = var10.x;
                           var23 = var10.y;
                        }
                     }
                  }

                  float var27 = var18;
                  float var25 = var19;
                  var16 += (var10.x - var16) * var10.weight;
                  var17 += (var10.y - var17) * var10.weight;
                  var18 += (var22 - var18) * var10.weight;
                  var19 += (var23 - var19) * var10.weight;
                  if (!walkablePoint(var18, var19, NavGrid.levelOf(var2))) {
                     var15 = true;
                     var18 = var10.weight >= 0.5F ? var22 : var27;
                     var19 = var10.weight >= 0.5F ? var23 : var25;
                  }
               }

               if (!walkablePoint(var16, var17, NavGrid.levelOf(var2))) {
                  var16 = var10 != null ? var10.x : var2.getX();
                  var17 = var10 != null ? var10.y : var2.getY();
               }

               reportFormationSlot(
                  var2, var0, (float)Math.sqrt((var18 - var0.getX()) * (var18 - var0.getX()) + (var19 - var0.getY()) * (var19 - var0.getY())), var15
               );
               return new CQBMode.Formation(
                  var18, var19, NavGrid.levelOf(var2), var5, var6, var8, var7.x, var7.y, var16, var17, var11.x, var11.y, var3.threshold
               );
            }
         } else {
            return null;
         }
      }
   }

   public static void applyFollowPosture(IsoPlayer var0, IsoMovingObject var1, boolean var2) {
      Blackboard var3 = blackboardFor(var0);
      if (prepare(var0, var3) && var1 instanceof IsoPlayer) {
         IsoPlayer var4 = (IsoPlayer)var1;
         boolean var5 = leaderIsFast(var4);
         CQBMode.Formation var6 = formationFor(var0, var3);
         boolean var7 = updateCatchup(var3, formationError(var0, var6));
         CQBMode.PostureState var8 = desiredPosture(false, var2 || leaderIsMoving(var4), var5, var7);
         applyPostureState(var0, var3, var4, var6, heldRanged(var0), null, var8, var2);
      } else {
         if (var3 != null) {
            var3.remove("cqb.posture");
         }

         clearWatchAim(var0, var3);
      }
   }

   public static boolean applyCombatPosture(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, HandWeapon var3) {
      if (prepare(var0, var1) && var2 != null && var3 != null) {
         IsoMovingObject var4 = var1.getFollowTarget();
         if (!(var4 instanceof IsoPlayer)) {
            return false;
         } else {
            CQBMode.Formation var5 = formationFor(var0, var1);
            updateCatchup(var1, formationError(var0, var5));
            applyPostureState(var0, var1, (IsoPlayer)var4, var5, var3, var2, CQBMode.PostureState.ENGAGE, var0.isJustMoved());
            return true;
         }
      } else {
         return false;
      }
   }

   public static CQBMode.PostureState desiredPosture(boolean var0, boolean var1, boolean var2, boolean var3) {
      if (var0) {
         return CQBMode.PostureState.ENGAGE;
      } else if (!var2 && !var3) {
         return var1 ? CQBMode.PostureState.ADVANCE : CQBMode.PostureState.HOLD;
      } else {
         return CQBMode.PostureState.CATCH_UP;
      }
   }

   public static boolean permitsCombatPosition(IsoPlayer var0, Blackboard var1, float var2, float var3, int var4) {
      IsoMovingObject var5 = var1.getFollowTarget();
      if (var5 != null
         && NavGrid.sameStairFlight(var0.getCurrentSquare(), var5.getCurrentSquare())
         && NavGrid.sameStairFlight(var0.getCurrentSquare(), NavGrid.getSquare((int)Math.floor(var2), (int)Math.floor(var3), var4))) {
         return true;
      } else {
         CQBMode.Formation var6 = formationFor(var0, var1);
         CombatTactics.Context var7 = CombatTactics.peek(var1);
         boolean var8 = var7 != null
            && var7.selected != null
            && var7.selected.confirmed
            && (var7.selected.target instanceof IsoPlayer || var7.selected.visible)
            && System.currentTimeMillis() <= var7.selected.alertUntil;
         float var9 = !var8 && (!"passive".equals(CombatStance.effective(var0, var1)) || var1.getInt("enemyCount", 0) <= 0) ? 1.15F : 3.0F;
         return var6 != null && NavGrid.levelOf(var0) == var4 && CombatTactics.distanceSq(var2, var3, var6.x, var6.y) <= var9 * var9;
      }
   }

   public static boolean needsCombatReturn(IsoPlayer var0, Blackboard var1) {
      return appliesTo(var0, var1) && !permitsCombatPosition(var0, var1, var0.getX(), var0.getY(), NavGrid.levelOf(var0));
   }

   private static void applyPostureState(
      IsoPlayer var0, Blackboard var1, IsoPlayer var2, CQBMode.Formation var3, HandWeapon var4, IsoMovingObject var5, CQBMode.PostureState var6, boolean var7
   ) {
      var1.set("cqb.posture", var6.name());
      boolean var8 = var6 == CQBMode.PostureState.CATCH_UP && leaderIsFast(var2);

      try {
         var0.setSneaking(!var8);
         var0.setRunning(var8 && (var2.isRunning() || var2.isSprinting()));
         var0.setSprinting(var8 && var2.isSprinting());
      } catch (Throwable var15) {
      }

      if (!var8) {
         NavSpeedPolicy.matchFollowerSpeed(var0, var2);
         if (var4 == null || var3 == null) {
            clearWatchAim(var0, var1);
         } else if (var6 == CQBMode.PostureState.ENGAGE && var5 != null) {
            aimAt(var0, var1, var4, var5.getX() - var0.getX(), var5.getY() - var0.getY());
         } else {
            NPCVirtualAim.clear(var0, var1);
            NPCBootstrap.clearRangedReticleData(var0);
            if (var6 == CQBMode.PostureState.CATCH_UP) {
               aimAt(var0, var1, var4, var3.travelX, var3.travelY);
            } else {
               boolean var9 = leaderIsMoving(var2);
               float var10 = coverageCenterDegrees(var0, var1, var3, var9);
               CQBMode.ThreatFocus var11 = sharedThreatFocus(var0, var1);
               if (var11 != null && pointInWatchArc(var0, var1, var11.x, var11.y)) {
                  aimAt(var0, var1, var4, var11.x - var0.getX(), var11.y - var0.getY());
               } else {
                  float var12 = var9 ? 7.0F : 22.0F;
                  int var13 = (int)Math.floorMod(System.currentTimeMillis() / 900L + Math.floorMod(sortKey(var0).hashCode(), 4), 4L);
                  var10 += scanOffsetDegrees(var1.getInt("cqb.geometryMask", 255), var1.getInt("cqb.coverageLane", 0), var13, var12);
                  float var14 = (float)Math.atan2(var3.forwardY, var3.forwardX) + (float)Math.toRadians(var10);
                  aimAt(var0, var1, var4, (float)Math.cos(var14), (float)Math.sin(var14));
               }
            }
         }
      } else {
         if (var7 && var0.playerMoveDir != null) {
            NavSpeedPolicy.apply(var0, var0.playerMoveDir, var2.isRunning() || var2.isSprinting());
         }

         clearWatchAim(var0, var1);
      }
   }

   public static boolean shouldYieldCombat(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (!appliesTo(var0, var1)) {
         return false;
      } else if (!prepare(var0, var1)) {
         return true;
      } else if (CombatMath.isLocalZombieMelee(var0, var2)) {
         return false;
      } else {
         IsoMovingObject var3 = var1.getFollowTarget();
         if (var3 instanceof IsoPlayer && !leaderIsFast((IsoPlayer)var3)) {
            if (var2 != null) {
               if (isAssignedResponder(var0, var1, var2)) {
                  return false;
               }

               if (distanceSq(var0, var2) <= 2.5600002F) {
                  return false;
               }
            }

            CQBMode.Formation var4 = formationFor(var0, var1);
            boolean var5 = updateCatchup(var1, formationError(var0, var4));
            return var5 || var4 == null || !directFormationRoute(var0, var4);
         } else {
            return true;
         }
      }
   }

   public static boolean moveInFormationWhileAiming(IsoPlayer var0, Blackboard var1) {
      return !prepare(var0, var1) ? false : moveInFormation(var0, var1, true);
   }

   public static boolean moveInFormationWhileReloading(IsoPlayer var0, Blackboard var1) {
      return appliesTo(var0, var1) && var0.getVehicle() == null && !NPCMovementUtil.isClimbing(var0) && !PartyCommandCoordinator.isActive(var0)
         ? moveInFormation(var0, var1, false)
         : false;
   }

   private static boolean moveInFormation(IsoPlayer var0, Blackboard var1, boolean var2) {
      IsoMovingObject var3 = var1.getFollowTarget();
      if (var3 instanceof IsoPlayer && (leaderIsMoving((IsoPlayer)var3) || var2 && needsCombatReturn(var0, var1)) && !leaderIsFast((IsoPlayer)var3)) {
         CQBMode.Formation var4 = formationFor(var0, var1);
         if (var4 == null) {
            return false;
         } else {
            Vector2 var5 = movingFormationDirection(var0.getX(), var0.getY(), var4.x, var4.y, var4.travelX, var4.travelY);
            if (var2 && tryClimbAhead(var0, var3, var5)) {
               return true;
            } else if (!directFormationRoute(var0, var4)) {
               return false;
            } else if (Math.abs(var5.x) < 0.001F && Math.abs(var5.y) < 0.001F) {
               NPCMovementUtil.stopMovement(var0, false);
               return true;
            } else if (!NavSpeedPolicy.canSteer(var0, var5, 0.85F)) {
               return false;
            } else {
               NPCMovementUtil.manualMovement(var0, var5, true);
               NavSpeedPolicy.forceWalk(var0);
               NavSpeedPolicy.matchFollowerSpeed(var0, var3);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tryClimbAhead(IsoPlayer var0, IsoMovingObject var1, Vector2 var2) {
      IsoGridSquare var3 = NavGrid.getSquare((int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), NavGrid.levelOf(var0));
      if (var3 == null) {
         return false;
      } else {
         NavInteract.Result var4 = NavInteract.continueActiveInteraction(var0);
         if (var4.suppressesMovement()) {
            NPCMovementUtil.stopMovement(var0, true);
            NavSpeedPolicy.forceWalk(var0);
            return true;
         } else {
            if (var4 == NavInteract.Result.BLOCKED) {
               NavInteract.recoverStalledInteraction(var0);
            }

            Vector2 var5 = normalized(var2);
            if (var5 == null) {
               return false;
            } else {
               int var6 = Math.abs(var5.x) >= Math.abs(var5.y) ? (var5.x > 0.0F ? 1 : -1) : 0;
               int var7 = var6 == 0 ? (var5.y > 0.0F ? 1 : -1) : 0;
               IsoGridSquare var8 = NavGrid.getSquare(var3.getX() + var6, var3.getY() + var7, var3.getZ());
               boolean var9 = var1 == null
                  || !PartyLinkManager.isLinkedToLeader(var0, var1)
                  || var8 != null && NavGrid.isBeyondEdge(var1.getX(), var1.getY(), var3.getX(), var3.getY(), var8.getX(), var8.getY());
               NavInteract.Result var10 = NavInteract.tryInteract(var0, var3, var8, var9);
               if (var10.suppressesMovement()) {
                  NPCMovementUtil.stopMovement(var0, true);
                  NavSpeedPolicy.forceWalk(var0);
                  return true;
               } else {
                  return false;
               }
            }
         }
      }
   }

   public static Vector2 movingFormationDirection(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
      float var7 = var2 - var0;
      float var8 = var3 - var1;
      if (Float.isFinite(var6) && !(var6 < 0.001F)) {
         var4 /= var6;
         var5 /= var6;
         if (var7 * var4 + var8 * var5 < -0.25F) {
            return new Vector2(0.0F, 0.0F);
         } else {
            float var17 = -var5;
            float var11 = Math.max(-0.35F, Math.min(0.35F, (var7 * var17 + var8 * var4) * 0.5F));
            float var12 = var4 + var17 * var11;
            float var13 = var5 + var4 * var11;
            float var14 = (float)Math.sqrt(var12 * var12 + var13 * var13);
            return new Vector2(var12 / var14, var13 / var14);
         }
      } else {
         float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
         return Float.isFinite(var9) && !(var9 < 0.001F) ? new Vector2(var7 / var9, var8 / var9) : new Vector2(0.0F, 0.0F);
      }
   }

   public static boolean allowsZombie(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, boolean var3) {
      if (!appliesTo(var0, var1) || var2 == null) {
         return false;
      } else {
         return !var3 && !isPressureThreatToGroup(var0, var1, var2)
            ? distanceSq(var0, var2) <= effectiveWeaponRangeSq(var0)
               && (pointInWatchArc(var0, var1, var2.getX(), var2.getY()) || pointInCurrentAimArc(var0, var2.getX(), var2.getY()))
            : true;
      }
   }

   public static boolean isCloseThreatToGroup(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (appliesTo(var0, var1) && var2 != null) {
         IsoMovingObject var3 = var1.getFollowTarget();
         if (var3 != null && distanceSq(var3, var2) <= 2.25F) {
            return true;
         } else {
            for (IsoPlayer var5 : followersFor(var3)) {
               if (distanceSq(var5, var2) <= 2.25F) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isPressureThreatToGroup(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (appliesTo(var0, var1) && var2 != null) {
         IsoMovingObject var3 = var1.getFollowTarget();
         if (var3 != null && distanceSq(var3, var2) <= 25.0F) {
            return true;
         } else {
            for (IsoPlayer var5 : followersFor(var3)) {
               if (distanceSq(var5, var2) <= 25.0F) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean pointInCurrentAimArc(IsoPlayer var0, float var1, float var2) {
      if (var0 == null) {
         return false;
      } else {
         Vector2 var3 = normalized(var0.getForwardDirection());
         float var4 = var1 - var0.getX();
         float var5 = var2 - var0.getY();
         float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         if (var3 != null && !(var6 < 0.001F)) {
            float var7 = var3.x * var4 / var6 + var3.y * var5 / var6;
            return var7 >= Math.cos(Math.toRadians(35.0));
         } else {
            return false;
         }
      }
   }

   public static boolean allowsHostileHuman(IsoPlayer var0, Blackboard var1, float var2) {
      return appliesTo(var0, var1) && var2 <= effectiveWeaponRangeSq(var0);
   }

   public static boolean pointInWatchArc(IsoPlayer var0, Blackboard var1, float var2, float var3) {
      CQBMode.Formation var4 = formationFor(var0, var1);
      if (var4 == null) {
         return false;
      } else {
         IsoMovingObject var5 = var1.getFollowTarget();
         float var6 = (float)Math.toDegrees(Math.atan2(var3 - var5.getY(), var2 - var5.getX()));
         float var7 = (float)Math.toDegrees(Math.atan2(var4.forwardY, var4.forwardX));
         boolean var8 = var5 instanceof IsoPlayer && leaderIsMoving((IsoPlayer)var5);
         float var9 = var7 + coverageCenterDegrees(var0, var1, var4, var8);
         float var10 = coverageHalfArcDegrees(var4.total);
         return Math.abs(angleDelta(var6, var9)) <= var10;
      }
   }

   public static double targetScoreBonus(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, boolean var3) {
      if (appliesTo(var0, var1) && var2 != null) {
         boolean var4 = isPressureThreatToGroup(var0, var1, var2);
         synchronized (TARGET_CLAIMS) {
            long var6 = System.currentTimeMillis();
            IsoPlayer var8 = preferredShooter(var1, var2, var6);
            if (var8 != null) {
               if (var8 != var0) {
                  return -60.0;
               }

               return var3 ? 60.0 : (var4 ? 36.0 : 18.0);
            }
         }

         return !var3 && !var4 && !assignmentCoolingDown(var1, var2, System.currentTimeMillis()) ? 6.0 * sectorAffinity(var0, var1, var2) : -60.0;
      } else {
         return 0.0;
      }
   }

   public static void claimTarget(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, boolean var3) {
      if (appliesTo(var0, var1) && var2 != null) {
         boolean var4 = false;
         synchronized (TARGET_CLAIMS) {
            long var6 = System.currentTimeMillis();
            if (assignmentCoolingDown(var1, var2, var6) && !isCloseThreatToGroup(var0, var1, var2)) {
               return;
            }

            IsoPlayer var8 = preferredShooter(var1, var2, var6);
            if (var8 != null && var8 != var0) {
               return;
            }

            CQBMode.TargetClaim var9 = liveTargetClaim(var2, var6);
            String var10 = PartyLinkManager.getGroupId(var0);
            if (var9 != null && var9.groupId.equals(var10)) {
               if (var9.owner != var0) {
                  return;
               }

               var9.at = var6;
               return;
            }

            TARGET_CLAIMS.put(var2, new CQBMode.TargetClaim(var0, var10, var6));
            var4 = true;
         }

         if (var4 && var0 instanceof IsoNPC) {
            GibberishBridge.emit((IsoNPC)var0, "cqb.claim", var1.getFollowTarget(), var2, var1.getInt("enemyCount", 0), "");
         }
      }
   }

   public static void reportThreatDialogue(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, IsoMovingObject var3, int var4, boolean var5) {
      if (var0 instanceof IsoNPC && appliesTo(var0, var1)) {
         IsoNPC var6 = (IsoNPC)var0;
         IsoMovingObject var7 = var1.getFollowTarget();
         long var8 = System.currentTimeMillis();
         int var10 = var1.getInt("cqb.gibberishThreatCount", 0);
         var1.set("cqb.gibberishThreatCount", var4);
         if (var3 != null) {
            var1.set("cqb.gibberishHadThreat", true);
            var1.set("cqb.gibberishLastTarget", var3);
            var1.remove("cqb.gibberishClearAt");
            reportClosingThreat(var6, var1, var7, var3, var4, var8);
            if (var1.getMovingObject("cqb.gibberishAnnouncedTarget") == var3) {
               if (var4 > var10 && var4 >= 2) {
                  GibberishBridge.emit(var6, "cqb.multiple", var7, var3, var4, var10 >= 2 ? "growing" : "additional");
               }
            } else {
               var1.set("cqb.gibberishAnnouncedTarget", var3);
               String var16 = relativeSector(var7, var3);
               float var12 = groupDistanceSq(var0, var7, var3);
               String var14 = "";
               String var17;
               if (var12 <= 2.25F) {
                  var17 = "cqb.emergency";
                  if ("rear".equals(var16)) {
                     var14 = "rear";
                  } else if (distanceSq(var0, var3) <= 0.7225F) {
                     var14 = "onme";
                  } else if (CombatTargetState.isActivelyAttacking(var3, var0)) {
                     var14 = "unsafe";
                  } else if (var12 <= 1.5625F) {
                     var14 = "retreat";
                  }
               } else {
                  String var15 = nearbyThreatPortal(var0, var3);
                  if (var15 != null) {
                     var17 = "cqb.portal";
                     var14 = var15;
                  } else if (var4 >= 2) {
                     var17 = "cqb.multiple";
                     if (var10 >= 2 && var4 > var10) {
                        var14 = "growing";
                     } else if (var10 > 0 && var4 > var10) {
                        var14 = "additional";
                     }
                  } else if ("front".equals(var16)) {
                     var17 = "cqb.ahead";
                  } else if ("rear".equals(var16)) {
                     var17 = "cqb.behind";
                  } else if (var12 <= 16.0F) {
                     var17 = "cqb.closing";
                  } else {
                     var17 = "cqb.single";
                     if (var12 > 100.0F) {
                        var14 = "unknown";
                     } else if (isMovingTowardParty(var3, var0, var7)) {
                        var14 = "closing";
                     }
                  }
               }

               GibberishBridge.emit(var6, var17, var7, var3, var4, var14);
            }
         } else {
            var1.remove("cqb.gibberishDistanceTarget");
            if (var2 != null && var5) {
               GibberishBridge.emit(var6, "cqb.contact_lost", var7, var2, var4, "");
               var1.set("cqb.gibberishClearAt", var8 + 10500L);
            } else if (var1.getBool("cqb.gibberishHadThreat", false) && !var1.has("cqb.gibberishClearAt")) {
               var1.set("cqb.gibberishClearAt", var8 + 1500L);
            }

            long var11 = var1.getLong("cqb.gibberishClearAt", Long.MAX_VALUE);
            if (var8 >= var11) {
               IsoMovingObject var13 = var1.getMovingObject("cqb.gibberishLastTarget");
               GibberishBridge.emit(var6, "cqb.sector_clear", var7, var13, 0, "");
               var1.remove("cqb.gibberishHadThreat");
               var1.remove("cqb.gibberishLastTarget");
               var1.remove("cqb.gibberishAnnouncedTarget");
               var1.remove("cqb.gibberishClearAt");
            }
         }
      }
   }

   public static boolean isEmergencyResponder(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      return !isCloseThreatToGroup(var0, var1, var2) ? false : isAssignedResponder(var0, var1, var2);
   }

   public static boolean isAssignedResponder(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (!appliesTo(var0, var1) || var2 == null) {
         return false;
      } else if (CombatMath.isLocalZombieMelee(var0, var2)) {
         return true;
      } else if (var2 instanceof IsoPlayer) {
         return NPCFactionRelations.isHostile(var0, (IsoPlayer)var2);
      } else {
         synchronized (TARGET_CLAIMS) {
            return preferredShooter(var1, var2, System.currentTimeMillis()) == var0;
         }
      }
   }

   public static void reportAssignmentBlocked(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, String var3) {
      if (appliesTo(var0, var1) && var2 != null && var3 != null) {
         long var4 = System.currentTimeMillis();
         synchronized (TARGET_CLAIMS) {
            CQBMode.TargetClaim var7 = liveTargetClaim(var2, var4);
            if (var7 != null && var7.owner == var0) {
               if (!var3.equals(var7.blockedReason)) {
                  var7.blockedReason = var3;
                  var7.blockedAt = var4;
               } else if (var4 - var7.blockedAt >= 400L) {
                  TARGET_CLAIMS.remove(var2);
                  var1.set("cqb.failedAssignmentTarget", var2);
                  var1.set("cqb.failedAssignmentUntil", var4 + 900L);
               }
            }
         }
      }
   }

   public static void reportAssignmentRecovered(IsoPlayer var0, IsoMovingObject var1, String var2) {
      if (var0 != null && var1 != null && var2 != null) {
         synchronized (TARGET_CLAIMS) {
            CQBMode.TargetClaim var4 = liveTargetClaim(var1, System.currentTimeMillis());
            if (var4 != null && var4.owner == var0 && var2.equals(var4.blockedReason)) {
               var4.blockedReason = null;
               var4.blockedAt = 0L;
            }
         }
      }
   }

   public static void reportAssignmentShot(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (var0 != null && var2 != null) {
         synchronized (TARGET_CLAIMS) {
            CQBMode.TargetClaim var4 = liveTargetClaim(var2, System.currentTimeMillis());
            if (var4 != null && var4.owner == var0) {
               var4.at = System.currentTimeMillis();
               var4.blockedReason = null;
               var4.blockedAt = 0L;
            }
         }

         if (var1 != null && var1.get("cqb.failedAssignmentTarget") == var2) {
            var1.remove("cqb.failedAssignmentTarget");
            var1.remove("cqb.failedAssignmentUntil");
         }
      }
   }

   public static boolean alignedFireWatchdog(long var0, float var2) {
      return var0 >= 700L && Float.isFinite(var2) && var2 <= 12.0F;
   }

   public static boolean hasClearShot(IsoPlayer var0, IsoMovingObject var1) {
      return RangedCoverGeometry.clearShot(var0, var1);
   }

   public static double shooterAssignmentScore(float var0, float var1, double var2, float var4, boolean var5, boolean var6, boolean var7) {
      if (var7 && Float.isFinite(var0) && Float.isFinite(var1)) {
         float var8 = Float.isFinite(var4) ? Math.min(var4, 5.0F) * 1.5F : 8.0F;
         return var0 * 0.08 + Math.abs(var1) / 90.0 + (1.0 - Math.max(-1.0, Math.min(1.0, var2))) * 3.0 + var8 + (var5 ? 0.0 : 18.0) + (var6 ? 30.0 : 0.0);
      } else {
         return Double.POSITIVE_INFINITY;
      }
   }

   public static boolean mayStartReload(IsoPlayer var0, Blackboard var1) {
      if (!appliesTo(var0, var1)) {
         return true;
      } else {
         String var2 = PartyLinkManager.getGroupId(var0);
         long var3 = System.currentTimeMillis();
         synchronized (RELOAD_CLAIMS) {
            CQBMode.ReloadClaim var6 = RELOAD_CLAIMS.get(var2);
            if (var6 != null && (var3 - var6.at > 5000L || var6.owner == null || var6.owner.isDead())) {
               RELOAD_CLAIMS.remove(var2);
               var6 = null;
            }

            if (var6 != null && var6.owner != var0 && hasLoadedCover(var0, var1)) {
               return false;
            } else {
               RELOAD_CLAIMS.put(var2, new CQBMode.ReloadClaim(var0, var3));
               return true;
            }
         }
      }
   }

   public static void finishReload(IsoPlayer var0) {
      if (var0 != null) {
         String var1 = PartyLinkManager.getGroupId(var0);
         synchronized (RELOAD_CLAIMS) {
            CQBMode.ReloadClaim var3 = RELOAD_CLAIMS.get(var1);
            if (var3 != null && var3.owner == var0) {
               RELOAD_CLAIMS.remove(var1);
            }
         }
      }
   }

   public static float slotBack(int var0, int var1) {
      if (var0 <= 1) {
         return 1.05F;
      } else if (var0 == 2) {
         return 0.9F;
      } else {
         return var1 == 2 ? 1.15F : 0.25F;
      }
   }

   public static float columnBack(int var0) {
      return 0.85F + Math.max(0, var0) * 1.05F;
   }

   public static float slotSide(int var0, int var1) {
      if (var0 <= 1) {
         return 0.55F;
      } else if (var0 == 2) {
         return var1 == 0 ? -0.72F : 0.72F;
      } else if (var1 == 0) {
         return -0.95F;
      } else {
         return var1 == 1 ? 0.95F : 0.0F;
      }
   }

   public static float sectorCenterDegrees(int var0, int var1, boolean var2) {
      if (var0 <= 1) {
         return var2 ? 0.0F : 180.0F;
      } else if (var0 == 2) {
         return var1 == 0 ? -135.0F : 135.0F;
      } else if (var1 == 0) {
         return -90.0F;
      } else {
         return var1 == 1 ? 90.0F : 180.0F;
      }
   }

   public static int assignedCoverageLane(int var0, int var1, int var2, boolean var3) {
      int var4 = Math.max(2, Math.min(4, var0 + 1));
      if (var0 <= 1 && var3) {
         return 0;
      } else {
         var2 = Math.floorMod(var2, var4);
         var1 = Math.max(0, Math.min(var0 - 1, var1));
         int var5 = 0;

         for (int var6 = 0; var6 < var4; var6++) {
            if (var6 != var2 && var5++ == var1) {
               return var6;
            }
         }

         return Math.floorMod(var2 + 1, var4);
      }
   }

   public static int nearestCoverageLane(int var0, float var1) {
      var0 = Math.max(2, Math.min(4, var0));
      float var2 = 360.0F / var0;
      return Math.floorMod(Math.round(var1 / var2), var0);
   }

   public static float coverageLaneOffsetDegrees(int var0, int var1) {
      var0 = Math.max(2, Math.min(4, var0));
      float var2 = Math.floorMod(var1, var0) * (360.0F / var0);
      return var2 > 180.0F ? var2 - 360.0F : var2;
   }

   public static float coverageHalfArcDegrees(int var0) {
      int var1 = Math.max(2, Math.min(4, var0 + 1));
      return 180.0F / var1 + 10.0F;
   }

   public static float scanOffsetDegrees(int var0, int var1, int var2, float var3) {
      if ((var2 & 1) != 0 && !(var3 <= 0.0F)) {
         int var4 = var0 & 0xFF;
         var1 = Math.floorMod(var1, 8);
         boolean var5 = (var4 & 1 << Math.floorMod(var1 - 1, 8)) != 0;
         boolean var6 = (var4 & 1 << Math.floorMod(var1 + 1, 8)) != 0;
         if (!var5 && !var6) {
            return 0.0F;
         } else if (var5 && var6) {
            return var2 == 1 ? -var3 : var3;
         } else {
            return var5 ? -var3 : var3;
         }
      } else {
         return 0.0F;
      }
   }

   public static int assignedGeometryCoverageLane(int var0, int var1, int var2, int var3, boolean var4) {
      int var5 = var0 & 0xFF;
      if (var5 == 0) {
         var5 = 17;
      }

      if (var1 <= 1 && var4) {
         return nearestOpenCoverageLane(var5, 0);
      } else {
         var1 = Math.max(1, Math.min(3, var1));
         var2 = Math.max(0, Math.min(var1 - 1, var2));
         int[] var6 = new int[8];
         var6[nearestOpenCoverageLane(var5, var3)] = 1;
         int var7 = 0;

         for (int var8 = 0; var8 <= var2; var8++) {
            int var9 = nearestGeometryLane(sectorCenterDegrees(var1, var8, var4));
            var7 = bestCoverageLane(var5, var9, var6);
            var6[var7]++;
         }

         return var7;
      }
   }

   public static int assignedThreatCoverageLane(int var0, int var1, int var2, int var3, boolean var4, int var5, int var6) {
      int var7 = var0 & 0xFF;
      if (var7 == 0) {
         var7 = 17;
      }

      var1 = Math.max(1, Math.min(3, var1));
      var2 = Math.max(0, Math.min(var1 - 1, var2));
      int var8 = nearestOpenCoverageLane(var7, var5);
      int var9 = var6 >= 0 && var6 < var1 ? var6 : 0;
      if (var6 < 0 || var6 >= var1) {
         int var10 = 8;

         for (int var11 = 0; var11 < var1; var11++) {
            int var12 = assignedGeometryCoverageLane(var7, var1, var11, var3, var4);
            int var13 = laneDistance(var12, var8);
            if (var13 < var10) {
               var9 = var11;
               var10 = var13;
            }
         }
      }

      if (var2 == var9) {
         return var8;
      } else {
         int[] var17 = new int[8];
         var17[nearestOpenCoverageLane(var7, var3)]++;
         var17[var8]++;
         int var18 = var7 & ~(1 << var8);
         if (var18 == 0) {
            var18 = var7;
         }

         for (int var19 = 0; var19 < var1; var19++) {
            if (var19 != var9) {
               int var20 = nearestGeometryLane(sectorCenterDegrees(var1, var19, var4));
               int var14 = bestCoverageLane(var18, var20, var17);
               var17[var14]++;
               if (var19 == var2) {
                  return var14;
               }
            }
         }

         return var8;
      }
   }

   public static int assignedThresholdCoverageLane(int var0, int var1, int var2, int var3, int var4) {
      int var5 = var0 & 0xFF;
      if (var5 == 0) {
         var5 = 17;
      }

      var2 = Math.max(1, Math.min(3, var2));
      var3 = Math.max(0, Math.min(var2 - 1, var3));
      int var6 = var2 - 1;
      int var7 = nearestOpenCoverageLane(var5, 4);
      if (var3 == var6) {
         return var7;
      } else {
         int var8 = var1 & var5 & 0xFF;
         int[] var9 = new int[8];
         var9[nearestOpenCoverageLane(var5, var4)]++;
         var9[var7]++;

         for (int var10 = 0; var10 < var6; var10++) {
            int var11 = nearestGeometryLane(sectorCenterDegrees(var2, var10, false));
            int var12 = var8 != 0 ? var8 : var5;
            int var13 = bestCoverageLane(var12, var11, var9);
            var8 &= ~(1 << var13);
            var9[var13]++;
            if (var10 == var3) {
               return var13;
            }
         }

         return var7;
      }
   }

   private static int laneDistance(int var0, int var1) {
      int var2 = Math.abs(Math.floorMod(var0, 8) - Math.floorMod(var1, 8));
      return Math.min(var2, 8 - var2);
   }

   private static int bestCoverageLane(int var0, int var1, int[] var2) {
      int var3 = nearestOpenCoverageLane(var0, var1);
      int var4 = Integer.MAX_VALUE;

      for (int var5 = 0; var5 < 8; var5++) {
         if ((var0 & 1 << var5) != 0) {
            int var6 = Math.abs(var5 - var1);
            var6 = Math.min(var6, 8 - var6);
            int var7 = var6 * 3 + var2[var5] * 2;
            if (var7 < var4) {
               var3 = var5;
               var4 = var7;
            }
         }
      }

      return var3;
   }

   public static int nearestOpenCoverageLane(int var0, int var1) {
      int var2 = var0 & 0xFF;
      var1 = Math.floorMod(var1, 8);
      if (var2 == 0) {
         return var1;
      } else {
         int var3 = var1;
         int var4 = 8;

         for (int var5 = 0; var5 < 8; var5++) {
            if ((var2 & 1 << var5) != 0) {
               int var6 = Math.abs(var5 - var1);
               var6 = Math.min(var6, 8 - var6);
               if (var6 < var4) {
                  var3 = var5;
                  var4 = var6;
               }
            }
         }

         return var3;
      }
   }

   public static boolean shouldAimWhileMoving(int var0, boolean var1) {
      return true;
   }

   public static float formationPaceScale(IsoPlayer var0, IsoPlayer var1) {
      Blackboard var2 = blackboardFor(var0);
      if (var1 != null && leaderIsMoving(var1) && !leaderIsFast(var1)) {
         CQBMode.Formation var3 = formationFor(var0, var2);
         if (var3 == null) {
            return 1.0F;
         } else {
            float var4 = var3.x - var0.getX();
            float var5 = var3.y - var0.getY();
            float var6 = Math.max(0.0F, var4 * var3.travelX + var5 * var3.travelY);
            float var7 = paceScaleForSlotError(var6);
            long var8 = System.currentTimeMillis();
            long var10 = var2.getLong("cqb.paceAt", 0L);
            float var12 = var2.getFloat("cqb.paceScale", 1.0F);
            if (var10 == 0L || var8 - var10 > 1000L) {
               var12 = 1.0F;
               var2.set("cqb.paceError", var6);
               var2.set("cqb.paceScale", var12);
               var2.set("cqb.paceAt", var8);
            } else if (var8 - var10 >= 200L) {
               var12 = progressPaceFeedback(var12, var2.getFloat("cqb.paceError", var6), var6);
               var2.set("cqb.paceError", var6);
               var2.set("cqb.paceScale", var12);
               var2.set("cqb.paceAt", var8);
            }

            return Math.max(0.96F, Math.min(1.12F, var7 * var12));
         }
      } else {
         return 1.0F;
      }
   }

   public static float paceScaleForSlotError(float var0) {
      return Float.isFinite(var0) && !(var0 <= 0.25F) ? Math.min(1.12F, 1.0F + (var0 - 0.25F) * 0.12F) : 1.0F;
   }

   public static float progressPaceFeedback(float var0, float var1, float var2) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2) && !(var2 <= 0.25F)) {
         float var3 = Math.max(0.96F, Math.min(1.08F, 1.0F + (var2 - var1) * 0.5F));
         return Math.max(0.96F, Math.min(1.08F, var0 + (var3 - var0) * 0.5F));
      } else {
         return 1.0F;
      }
   }

   public static boolean usesTacticalSneak(IsoPlayer var0, IsoPlayer var1) {
      Blackboard var2 = blackboardFor(var0);
      return prepare(var0, var2) && var1 != null && !leaderIsFast(var1) && var0.isSneaking();
   }

   private static Blackboard blackboardFor(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         return ((IsoNPC)var0).getBlackboard();
      } else {
         try {
            if (var0 == NPCPossession.getOriginalPlayer() && NPCPossession.getOriginalPlayerAI() != null) {
               return NPCPossession.getOriginalPlayerAI().getBlackboard();
            }
         } catch (Throwable var2) {
         }

         return null;
      }
   }

   private static CQBMode.FormationSnapshot formationSnapshot(IsoMovingObject var0) {
      long var1 = System.currentTimeMillis();
      synchronized (FORMATION_STATES) {
         CQBMode.FormationState var4 = FORMATION_STATES.get(var0);
         if (var4 == null) {
            var4 = new CQBMode.FormationState();
            FORMATION_STATES.put(var0, var4);
         }

         if (var4.snapshot != null && var1 - var4.snapshotAt <= 80L) {
            return var4.snapshot;
         } else {
            List var5 = followersOf(var0);
            Vector2 var6 = stableHeading(var0, var4, var1);
            boolean var7 = var0 instanceof IsoPlayer && leaderIsMoving((IsoPlayer)var0);
            CQBMode.BreadcrumbTrail var8 = var0 instanceof IsoPlayer ? trailFor((IsoPlayer)var0, var7, var1) : null;
            int var9 = Math.min(3, var5.size());
            boolean var10 = false;
            float var11 = 0.0F;
            int var12 = 0;

            for (int var13 = 0; var13 < var9; var13++) {
               IsoPlayer var14 = (IsoPlayer)var5.get(var13);
               CQBMode.SlotReport var15 = var4.reports.get(var14);
               if (var15 != null && var1 - var15.at <= 350L) {
                  var12++;
                  var10 |= var15.blocked;
                  if (Float.isFinite(var15.error)) {
                     var11 = Math.max(var11, var15.error);
                  }
               }
            }

            if (nearPortalThreshold(var0)) {
               var4.thresholdUntil = var1 + 650L;
            }

            boolean var18 = var1 <= var4.thresholdUntil;
            boolean var19 = var18 || needsColumnFormation(var0, var6, var9) || var7 && var8 != null && var8.hasSharpTurn(3.25F, 0.75F) || var10;
            boolean var20 = shouldCompressFormation(var19, var7, var9, var12, var11);
            if (var20) {
               var4.column = true;
               var4.openAt = 0L;
            } else if (var4.column) {
               if (!formationCohesive(var9, var12, var11)) {
                  var4.openAt = 0L;
               } else if (var4.openAt == 0L) {
                  var4.openAt = var1;
               } else if (var1 - var4.openAt >= 800L) {
                  var4.column = false;
                  var4.openAt = 0L;
               }
            }

            var4.snapshot = new CQBMode.FormationSnapshot(var5, var6.x, var6.y, var4.column, var18);
            var4.snapshotAt = var1;
            return var4.snapshot;
         }
      }
   }

   public static boolean shouldCompressFormation(boolean var0, boolean var1, int var2, int var3, float var4) {
      return var0 || var4 > 1.25F || var1 && var3 < var2;
   }

   public static boolean formationCohesive(int var0, int var1, float var2) {
      return var1 >= var0 && var2 <= 0.55F;
   }

   private static void reportFormationSlot(IsoMovingObject var0, IsoPlayer var1, float var2, boolean var3) {
      synchronized (FORMATION_STATES) {
         CQBMode.FormationState var5 = FORMATION_STATES.get(var0);
         if (var5 == null) {
            var5 = new CQBMode.FormationState();
            FORMATION_STATES.put(var0, var5);
         }

         var5.reports.put(var1, new CQBMode.SlotReport(var2, var3, System.currentTimeMillis()));
      }
   }

   private static Vector2 stableHeading(IsoMovingObject var0, CQBMode.FormationState var1, long var2) {
      Vector2 var4 = null;
      boolean var5 = false;
      float var6 = var1.headingX;
      float var7 = var1.headingY;
      if (var0 instanceof IsoPlayer) {
         IsoPlayer var8 = (IsoPlayer)var0;
         if (leaderIsMoving(var8)) {
            var4 = normalized(var8.playerMoveDir);
            var5 = true;
         }

         if (var4 == null && Float.isFinite(var6) && Float.isFinite(var7)) {
            return new Vector2(var6, var7);
         }

         if (var4 == null) {
            var4 = normalized(var8.getForwardDirection());
         }
      }

      if (var4 == null) {
         var4 = new Vector2(0.0F, -1.0F);
      }

      if (Float.isFinite(var6) && Float.isFinite(var7) && !var5) {
         if (var6 * var4.x + var7 * var4.y > 0.995F) {
            var1.pendingHeadingAt = 0L;
            return new Vector2(var6, var7);
         } else {
            float var12 = var1.pendingHeadingX;
            float var9 = var1.pendingHeadingY;
            long var10 = var1.pendingHeadingAt;
            if (!Float.isFinite(var12) || var12 * var4.x + var9 * var4.y < 0.995F) {
               var1.pendingHeadingX = var4.x;
               var1.pendingHeadingY = var4.y;
               var1.pendingHeadingAt = var2;
               return new Vector2(var6, var7);
            } else if (var2 - var10 < 300L) {
               return new Vector2(var6, var7);
            } else {
               storeHeading(var1, var4);
               return var4;
            }
         }
      } else {
         storeHeading(var1, var4);
         return var4;
      }
   }

   private static void storeHeading(CQBMode.FormationState var0, Vector2 var1) {
      var0.headingX = var1.x;
      var0.headingY = var1.y;
      var0.pendingHeadingX = Float.NaN;
      var0.pendingHeadingY = Float.NaN;
      var0.pendingHeadingAt = 0L;
   }

   private static float coverageCenterDegrees(IsoPlayer var0, Blackboard var1, CQBMode.Formation var2, boolean var3) {
      int var4 = geometryCoverageMask(var0, var1, var2);
      int var5 = nearestOpenCoverageLane(var4, 0);
      CQBMode.ThreatFocus var7 = sharedThreatFocus(var0, var1);
      int var6;
      if (var7 != null) {
         float var8 = (float)Math.toDegrees(Math.atan2(var2.forwardY, var2.forwardX));
         IsoMovingObject var9 = var1.getFollowTarget();
         float var10 = (float)Math.toDegrees(Math.atan2(var7.y - var9.getY(), var7.x - var9.getX()));
         int var11 = nearestGeometryLane(var10 - var8);
         int var12 = -1;
         if (var7.target != null && isCloseThreatToGroup(var0, var1, var7.target)) {
            IsoPlayer var13;
            synchronized (TARGET_CLAIMS) {
               CQBMode.TargetClaim var15 = liveTargetClaim(var7.target, System.currentTimeMillis());
               var13 = var15 != null ? var15.owner : null;
            }

            var12 = formationSnapshot(var9).followers.indexOf(var13);
         }

         var6 = assignedThreatCoverageLane(var4, var2.total, var2.rank, var5, var3, var11, var12);
      } else if (var2.threshold) {
         var6 = assignedThresholdCoverageLane(var4, var1.getInt("cqb.portalMask", 0), var2.total, var2.rank, var5);
      } else {
         var6 = assignedGeometryCoverageLane(var4, var2.total, var2.rank, var5, var3);
      }

      int var18 = committedCoverageLane(var1, var4, var6);
      reportCoverageAssignment(var0, var1, var18);
      return geometryLaneOffsetDegrees(var18);
   }

   private static void reportCoverageAssignment(IsoPlayer var0, Blackboard var1, int var2) {
      if (var0 instanceof IsoNPC && !var1.getBool("cqb.gibberishAssignmentReported", false)) {
         long var3 = System.currentTimeMillis();
         int var5 = var1.getInt("cqb.gibberishCoverageLane", Integer.MIN_VALUE);
         if (var5 != var2) {
            var1.set("cqb.gibberishCoverageLane", var2);
            var1.set("cqb.gibberishCoverageSince", var3);
         } else if (var1.getInt("cqb.gibberishReportedLane", Integer.MIN_VALUE) != var2 && var3 - var1.getLong("cqb.gibberishCoverageSince", var3) >= 3200L) {
            float var6 = geometryLaneOffsetDegrees(var2);
            String var7 = null;
            String var8 = "";
            if (Math.abs(var6) >= 135.0F) {
               var7 = "cqb.assignment.rear";
            } else if (Math.abs(var6) >= 45.0F) {
               var7 = "cqb.assignment.side";
               var8 = (var1.getInt("cqb.windowPortalMask", 0) & 1 << var2) != 0 ? "window" : (var6 > 0.0F ? "right" : "left");
            }

            var1.set("cqb.gibberishReportedLane", var2);
            if (var7 != null) {
               var1.set("cqb.gibberishAssignmentReported", true);
               GibberishBridge.emit((IsoNPC)var0, var7, var1.getFollowTarget(), null, var1.getInt("enemyCount", 0), var8);
            }
         }
      }
   }

   private static CQBMode.ThreatFocus sharedThreatFocus(IsoPlayer var0, Blackboard var1) {
      IsoMovingObject var2 = var1 != null ? var1.getFollowTarget() : null;
      if (var2 == null) {
         return null;
      } else {
         ThreatAwareness.MemoryPoint var3 = ThreatAwareness.bestActiveMemory(var1);
         long var4 = System.currentTimeMillis();
         synchronized (FORMATION_STATES) {
            CQBMode.FormationState var7 = FORMATION_STATES.get(var2);
            if (var7 == null) {
               var7 = new CQBMode.FormationState();
               FORMATION_STATES.put(var2, var7);
            }

            if (var3 != null && var3.isFinite() && Math.round(var3.z) == NavGrid.levelOf(var2)) {
               boolean var8 = var4 > var7.threatUntil;
               boolean var9 = var3.target != null
                  ? var3.target == var7.threatTarget
                  : var7.threatTarget == null && pointDistanceSq(var3.x, var3.y, var7.threatX, var7.threatY) <= 0.5625F;
               if (shouldReplaceThreatFocus(var8, var9, var7.threatConfidence, var3.confidence)) {
                  var7.threatTarget = var3.target;
                  var7.threatX = var3.x;
                  var7.threatY = var3.y;
                  var7.threatZ = var3.z;
                  var7.threatConfidence = var3.confidence;
                  var7.threatUntil = var4 + 1200L;
               }
            }

            if (var4 > var7.threatUntil) {
               var7.threatTarget = null;
               var7.threatConfidence = 0.0F;
               return null;
            } else {
               return new CQBMode.ThreatFocus(var7.threatTarget, var7.threatX, var7.threatY, var7.threatZ);
            }
         }
      }
   }

   public static boolean shouldReplaceThreatFocus(boolean var0, boolean var1, float var2, float var3) {
      return var0 || var1 || var3 >= var2 + 0.2F;
   }

   private static int geometryCoverageMask(IsoPlayer var0, Blackboard var1, CQBMode.Formation var2) {
      int var3 = (int)Math.floor(var0.getX());
      int var4 = (int)Math.floor(var0.getY());
      int var5 = NavGrid.levelOf(var0);
      int var6 = nearestGeometryLane((float)Math.toDegrees(Math.atan2(var2.forwardY, var2.forwardX)));
      long var7 = System.currentTimeMillis();
      if (var7 - var1.getLong("cqb.geometryAt", 0L) <= 180L
         && var1.getInt("cqb.geometryTileX", Integer.MIN_VALUE) == var3
         && var1.getInt("cqb.geometryTileY", Integer.MIN_VALUE) == var4
         && var1.getInt("cqb.geometryZ", Integer.MIN_VALUE) == var5
         && var1.getInt("cqb.geometryHeading", Integer.MIN_VALUE) == var6) {
         return var1.getInt("cqb.geometryMask", 0);
      } else {
         int var9 = 0;
         int var10 = 0;
         int var11 = 0;
         float var12 = (float)Math.atan2(var2.forwardY, var2.forwardX);

         try {
            for (int var13 = 0; var13 < 8; var13++) {
               float var14 = var12 + (float)Math.toRadians(geometryLaneOffsetDegrees(var13));
               float var15 = var0.getX() + (float)Math.cos(var14) * 3.0F;
               float var16 = var0.getY() + (float)Math.sin(var14) * 3.0F;
               if (!NavGrid.lineBlocked(var0.getX(), var0.getY(), var15, var16, var5)
                  && !VehicleAccess.lineIntersectsVehicle(var0.getX(), var0.getY(), var15, var16, var5, null)) {
                  var9 |= 1 << var13;
               }
            }

            var10 = nearbyPortalCoverageMask(var0, var12, var3, var4, var5, false);
            var11 = nearbyPortalCoverageMask(var0, var12, var3, var4, var5, true);
            var9 |= var10;
         } catch (Throwable var17) {
            var9 = 255;
            var10 = 0;
            var11 = 0;
         }

         if (var9 == 0) {
            var9 = 17;
         }

         var1.set("cqb.geometryMask", var9);
         var1.set("cqb.portalMask", var10);
         var1.set("cqb.windowPortalMask", var11);
         var1.set("cqb.geometryAt", var7);
         var1.set("cqb.geometryTileX", var3);
         var1.set("cqb.geometryTileY", var4);
         var1.set("cqb.geometryZ", var5);
         var1.set("cqb.geometryHeading", var6);
         return var9;
      }
   }

   private static int nearbyPortalCoverageMask(IsoPlayer var0, float var1, int var2, int var3, int var4, boolean var5) {
      int var6 = 0;

      for (int var7 = var3 - 2; var7 <= var3 + 2; var7++) {
         for (int var8 = var2 - 2; var8 <= var2 + 2; var8++) {
            IsoGridSquare var9 = NavGrid.getSquare(var8, var7, var4);
            if (var9 != null) {
               var6 |= portalCoverageLane(var0, var1, var9, NavGrid.getSquare(var8 + 1, var7, var4), var4, var5);
               var6 |= portalCoverageLane(var0, var1, var9, NavGrid.getSquare(var8, var7 + 1, var4), var4, var5);
            }
         }
      }

      return var6;
   }

   private static int portalCoverageLane(IsoPlayer var0, float var1, IsoGridSquare var2, IsoGridSquare var3, int var4, boolean var5) {
      if (var5) {
         if (var2 == null || var3 == null || NavGrid.windowEdgeObject(var2, var3) == null || NavGrid.windowEdgeCost(var0, var2, var3) == -1) {
            return 0;
         }
      } else if (!accessiblePortal(var0, var2, var3)) {
         return 0;
      }

      float var6 = (var2.getX() + var3.getX() + 1.0F) * 0.5F;
      float var7 = (var2.getY() + var3.getY() + 1.0F) * 0.5F;
      float var8 = var6 - var0.getX();
      float var9 = var7 - var0.getY();
      float var10 = var8 * var8 + var9 * var9;
      if (!(var10 > 5.0625F) && !(var10 < 0.01F)) {
         float var11 = (float)Math.sqrt(var10);
         float var12 = var6 - var8 / var11 * 0.15F;
         float var13 = var7 - var9 / var11 * 0.15F;
         if (NavGrid.lineBlocked(var0.getX(), var0.getY(), var12, var13, var4)) {
            return 0;
         } else {
            float var14 = (float)Math.atan2(var9, var8) - var1;
            return 1 << nearestGeometryLane((float)Math.toDegrees(var14));
         }
      } else {
         return 0;
      }
   }

   private static int nearestGeometryLane(float var0) {
      return Math.floorMod(Math.round(var0 / 45.0F), 8);
   }

   private static float geometryLaneOffsetDegrees(int var0) {
      float var1 = Math.floorMod(var0, 8) * 45.0F;
      return var1 > 180.0F ? var1 - 360.0F : var1;
   }

   private static int committedCoverageLane(Blackboard var0, int var1, int var2) {
      int var3 = var0.getInt("cqb.coverageLane", Integer.MIN_VALUE);
      if (var3 == Integer.MIN_VALUE || (var1 & 1 << var3) == 0) {
         var0.set("cqb.coverageLane", var2);
         var0.remove("cqb.pendingCoverageLane");
         var0.remove("cqb.pendingCoverageLaneAt");
         return var2;
      } else if (var3 == var2) {
         var0.remove("cqb.pendingCoverageLane");
         var0.remove("cqb.pendingCoverageLaneAt");
         return var3;
      } else {
         long var4 = System.currentTimeMillis();
         int var6 = var0.getInt("cqb.pendingCoverageLane", Integer.MIN_VALUE);
         if (var6 != var2) {
            var0.set("cqb.pendingCoverageLane", var2);
            var0.set("cqb.pendingCoverageLaneAt", var4);
            return var3;
         } else if (var4 - var0.getLong("cqb.pendingCoverageLaneAt", var4) < 800L) {
            return var3;
         } else {
            var0.set("cqb.coverageLane", var2);
            var0.remove("cqb.pendingCoverageLane");
            var0.remove("cqb.pendingCoverageLaneAt");
            return var2;
         }
      }
   }

   private static float chooseShoulder(IsoPlayer var0, IsoMovingObject var1, Blackboard var2, Vector2 var3) {
      float var4 = var2.getFloat("cqb.shoulder", 0.0F);
      long var5 = var2.getLong("cqb.shoulderUntil", 0L);
      if (var4 != 0.0F && System.currentTimeMillis() < var5 && shoulderUsable(var1, var3, var4)) {
         return var4;
      } else {
         boolean var7 = shoulderUsable(var1, var3, -1.0F);
         boolean var8 = shoulderUsable(var1, var3, 1.0F);
         float var9 = var7 && var8 ? ((sortKey(var0).hashCode() & 1) == 0 ? -1.0F : 1.0F) : (var7 ? -1.0F : (var8 ? 1.0F : (var4 != 0.0F ? var4 : -1.0F)));
         var2.set("cqb.shoulder", var9);
         var2.set("cqb.shoulderUntil", System.currentTimeMillis() + 2000L);
         return var9;
      }
   }

   private static boolean shoulderUsable(IsoMovingObject var0, Vector2 var1, float var2) {
      float var3 = -var1.y;
      float var4 = var1.x;
      float var5 = var0.getX() - var1.x * slotBack(1, 0) + var3 * slotSide(1, 0) * var2;
      float var6 = var0.getY() - var1.y * slotBack(1, 0) + var4 * slotSide(1, 0) * var2;
      return usableSlot(var0, var5, var6);
   }

   private static boolean needsColumnFormation(IsoMovingObject var0, Vector2 var1, int var2) {
      if (var0 != null && var1 != null && var2 > 1) {
         float var3 = -var1.y;
         float var4 = var1.x;

         for (int var5 = 0; var5 < var2; var5++) {
            float var6 = slotSide(var2, var5);
            if (!(Math.abs(var6) < 0.01F)) {
               float var7 = slotBack(var2, var5);
               float var8 = var0.getX() - var1.x * var7 + var3 * var6;
               float var9 = var0.getY() - var1.y * var7 + var4 * var6;
               if (!usableSlot(var0, var8, var9)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean nearPortalThreshold(IsoMovingObject var0) {
      if (var0 != null && var0.getCurrentSquare() != null) {
         IsoGridSquare var1 = var0.getCurrentSquare();
         int var2 = var1.getX();
         int var3 = var1.getY();
         int var4 = var1.getZ();
         return nearAccessiblePortal(var0, var1, NavGrid.getSquare(var2 + 1, var3, var4))
            || nearAccessiblePortal(var0, var1, NavGrid.getSquare(var2 - 1, var3, var4))
            || nearAccessiblePortal(var0, var1, NavGrid.getSquare(var2, var3 + 1, var4))
            || nearAccessiblePortal(var0, var1, NavGrid.getSquare(var2, var3 - 1, var4));
      } else {
         return false;
      }
   }

   private static boolean nearAccessiblePortal(IsoMovingObject var0, IsoGridSquare var1, IsoGridSquare var2) {
      IsoPlayer var3 = var0 instanceof IsoPlayer ? (IsoPlayer)var0 : null;
      if (!accessiblePortal(var3, var1, var2)) {
         return false;
      } else {
         float var4 = (var1.getX() + var2.getX() + 1.0F) * 0.5F;
         float var5 = (var1.getY() + var2.getY() + 1.0F) * 0.5F;
         float var6 = var4 - var0.getX();
         float var7 = var5 - var0.getY();
         return var6 * var6 + var7 * var7 <= 0.80999994F;
      }
   }

   private static void reportClosingThreat(IsoNPC var0, Blackboard var1, IsoMovingObject var2, IsoMovingObject var3, int var4, long var5) {
      float var7 = (float)Math.sqrt(groupDistanceSq(var0, var2, var3));
      if (var1.getMovingObject("cqb.gibberishDistanceTarget") != var3) {
         var1.set("cqb.gibberishDistanceTarget", var3);
         var1.set("cqb.gibberishThreatDistance", var7);
         var1.set("cqb.gibberishDistanceAt", var5);
      } else {
         long var8 = var1.getLong("cqb.gibberishDistanceAt", var5);
         if (var5 - var8 >= 500L) {
            float var10 = var1.getFloat("cqb.gibberishThreatDistance", var7);
            var1.set("cqb.gibberishThreatDistance", var7);
            var1.set("cqb.gibberishDistanceAt", var5);
            if (!(var10 - var7 < 0.25F) && var5 - var1.getLong("cqb.gibberishRapidAt", 0L) >= 2000L) {
               var1.set("cqb.gibberishRapidAt", var5);
               GibberishBridge.emit(var0, "cqb.closing", var2, var3, var4, "rapid");
            }
         }
      }
   }

   private static float groupDistanceSq(IsoMovingObject var0, IsoMovingObject var1, IsoMovingObject var2) {
      return Math.min(distanceSq(var0, var2), distanceSq(var1, var2));
   }

   private static String relativeSector(IsoMovingObject var0, IsoMovingObject var1) {
      if (var0 instanceof IsoPlayer && var1 != null) {
         try {
            float var2 = (float)Math.toRadians(((IsoPlayer)var0).getDirectionAngle());
            float var3 = var1.getX() - var0.getX();
            float var4 = var1.getY() - var0.getY();
            float var5 = var3 * (float)Math.cos(var2) + var4 * (float)Math.sin(var2);
            float var6 = var3 * (float)(-Math.sin(var2)) + var4 * (float)Math.cos(var2);
            if (Math.abs(var6) <= Math.abs(var5) * 0.6F) {
               return var5 >= 0.0F ? "front" : "rear";
            } else {
               return var6 >= 0.0F ? "right" : "left";
            }
         } catch (Throwable var7) {
            return "side";
         }
      } else {
         return "side";
      }
   }

   private static boolean isMovingTowardParty(IsoMovingObject var0, IsoMovingObject var1, IsoMovingObject var2) {
      try {
         if (var0 instanceof IsoZombie) {
            IsoMovingObject var3 = ((IsoZombie)var0).getTarget();
            return var3 == var1 || var3 == var2;
         }
      } catch (Throwable var4) {
      }

      return false;
   }

   private static String nearbyThreatPortal(IsoPlayer var0, IsoMovingObject var1) {
      IsoGridSquare var2 = var1 != null ? var1.getCurrentSquare() : null;
      if (var2 == null) {
         return null;
      } else {
         boolean var3 = false;

         try {
            if (var1 instanceof IsoZombie) {
               State var4 = ((IsoZombie)var1).getCurrentState();
               var3 = var4 != null && var4.getClass().getSimpleName().contains("Climb");
            }
         } catch (Throwable var11) {
         }

         int var12 = var2.getX();
         int var5 = var2.getY();
         int var6 = var2.getZ();

         for (IsoGridSquare var10 : new IsoGridSquare[]{
            NavGrid.getSquare(var12 + 1, var5, var6),
            NavGrid.getSquare(var12 - 1, var5, var6),
            NavGrid.getSquare(var12, var5 + 1, var6),
            NavGrid.getSquare(var12, var5 - 1, var6)
         }) {
            if (var10 != null) {
               if (var2.getDoorTo(var10) != null && accessiblePortal(var0, var2, var10)) {
                  return var3 ? "entering" : "door";
               }

               if (NavGrid.windowEdgeObject(var2, var10) != null && accessiblePortal(var0, var2, var10)) {
                  return var3 ? "entering" : "window";
               }
            }
         }

         return null;
      }
   }

   private static boolean accessiblePortal(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      if (var1 != null && var2 != null) {
         IsoObject var3 = var1.getDoorTo(var2);
         return var3 != null
            ? NavGrid.doorEdgeCost(var0, var1, var2) != -1
            : NavGrid.windowEdgeObject(var1, var2) != null && NavGrid.windowEdgeCost(var0, var1, var2) != -1;
      } else {
         return false;
      }
   }

   private static boolean usableSlot(IsoMovingObject var0, float var1, float var2) {
      int var3 = NavGrid.levelOf(var0);
      return walkablePoint(var1, var2, var3)
         && !NavGrid.lineBlocked(var0.getX(), var0.getY(), var1, var2, var3)
         && !VehicleAccess.lineIntersectsVehicle(var0.getX(), var0.getY(), var1, var2, var3, null);
   }

   private static boolean usableTrailSlot(CQBMode.Breadcrumb var0, float var1, float var2, int var3) {
      return walkablePoint(var1, var2, var3)
         && !NavGrid.lineBlocked(var0.x, var0.y, var1, var2, var3)
         && !VehicleAccess.lineIntersectsVehicle(var0.x, var0.y, var1, var2, var3, null);
   }

   private static boolean walkablePoint(float var0, float var1, int var2) {
      return NavGrid.isWalkable(NavGrid.getSquare((int)Math.floor(var0), (int)Math.floor(var1), var2));
   }

   private static CQBMode.Breadcrumb breadcrumbFor(IsoPlayer var0, float var1) {
      boolean var2 = leaderIsMoving(var0);
      long var3 = System.currentTimeMillis();
      return trailFor(var0, var2, var3).sample(var1, var2, var3);
   }

   private static CQBMode.BreadcrumbTrail trailFor(IsoPlayer var0, boolean var1, long var2) {
      synchronized (LEADER_TRAILS) {
         CQBMode.BreadcrumbTrail var5 = LEADER_TRAILS.get(var0);
         if (var5 == null) {
            var5 = new CQBMode.BreadcrumbTrail();
            LEADER_TRAILS.put(var0, var5);
         }

         var5.record(var0.getX(), var0.getY(), NavGrid.levelOf(var0), var1, var2);
         return var5;
      }
   }

   private static boolean directFormationRoute(IsoPlayer var0, CQBMode.Formation var1) {
      if (var1 != null && NavGrid.levelOf(var0) == var1.z) {
         if (VehicleAccess.lineIntersectsVehicle(var0.getX(), var0.getY(), var1.x, var1.y, var1.z, null)) {
            return false;
         } else {
            return !NavGrid.lineBlocked(var0.getX(), var0.getY(), var1.x, var1.y, var1.z)
               ? true
               : NavPath.lineEndsAtClimbableFence(var0.getX(), var0.getY(), var1.x, var1.y, var1.z);
         }
      } else {
         return false;
      }
   }

   private static void aimAt(IsoPlayer var0, Blackboard var1, HandWeapon var2, float var3, float var4) {
      float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
      if (!(var5 < 0.001F)) {
         float var6 = (float)Math.toDegrees(Math.atan2(var4, var3));
         long var7 = System.currentTimeMillis();
         long var9 = var1.getLong("cqb.watchAimAt", 0L);
         float var11 = var1.getFloat("cqb.watchAimAngle", Float.NaN);
         if (!Float.isFinite(var11) || var7 - var9 > 250L) {
            Vector2 var12 = normalized(var0.getForwardDirection());
            var11 = var12 == null ? var6 : (float)Math.toDegrees(Math.atan2(var12.y, var12.x));
            var9 = var7 - 16L;
         }

         long var21 = Math.max(8L, Math.min(50L, var7 - var9));
         float var14 = (float)var21 * 210.0F / 1000.0F;
         float var15 = approachAngleDegrees(var11, var6, var14);
         float var16 = (float)Math.toRadians(var15);
         var3 = (float)Math.cos(var16);
         var4 = (float)Math.sin(var16);
         var1.set("cqb.watchAimAngle", var15);
         var1.set("cqb.watchAimAt", var7);
         NPCMovementUtil.enterRangedCombatStance(var0, var2);

         try {
            var0.getForwardDirection().set(var3, var4);
            var0.setDirectionAngle(var15);
         } catch (Throwable var18) {
         }

         var1.set("cqb.watchAim", true);
      }
   }

   public static float approachAngleDegrees(float var0, float var1, float var2) {
      float var3 = Math.max(0.0F, var2);
      float var4 = angleDelta(var1, var0);
      return Math.abs(var4) <= var3 ? angleDelta(var1, 0.0F) : angleDelta(var0 + Math.copySign(var3, var4), 0.0F);
   }

   private static void clearWatchAim(IsoPlayer var0, Blackboard var1) {
      if (var1 != null
         && !var1.getBool("inCombat", false)
         && (var1.getBool("cqb.watchAim", false) || isEnabled(var0))
         && !hasTimedAction(var0)
         && !NPCMovementUtil.isClimbing(var0)) {
         var1.remove("cqb.watchAim");
         var1.remove("cqb.watchAimAngle");
         var1.remove("cqb.watchAimAt");
         NPCVirtualAim.clear(var0, var1);
         NPCBootstrap.clearRangedReticleData(var0);
         NPCMovementUtil.exitCombatStance(var0);
      }
   }

   private static void clearTransient(IsoPlayer var0, Blackboard var1) {
      finishReload(var0);
      synchronized (LEADER_TRAILS) {
         LEADER_TRAILS.remove(var0);
      }

      synchronized (FORMATION_STATES) {
         FORMATION_STATES.remove(var0);

         for (CQBMode.FormationState var4 : FORMATION_STATES.values()) {
            var4.reports.remove(var0);
         }
      }

      synchronized (TARGET_CLAIMS) {
         Iterator var13 = TARGET_CLAIMS.entrySet().iterator();

         while (var13.hasNext()) {
            if (((CQBMode.TargetClaim)((Entry)var13.next()).getValue()).owner == var0) {
               var13.remove();
            }
         }
      }

      if (var1 != null) {
         clearWatchAim(var0, var1);

         for (String var5 : new String[]{
            "cqb.posture",
            "cqb.shoulder",
            "cqb.shoulderUntil",
            "cqb.coverageLane",
            "cqb.pendingCoverageLane",
            "cqb.pendingCoverageLaneAt",
            "cqb.watchAimAngle",
            "cqb.watchAimAt",
            "cqb.geometryMask",
            "cqb.portalMask",
            "cqb.windowPortalMask",
            "cqb.geometryAt",
            "cqb.geometryTileX",
            "cqb.geometryTileY",
            "cqb.geometryZ",
            "cqb.geometryHeading",
            "cqb.catchup",
            "cqb.paceError",
            "cqb.paceScale",
            "cqb.paceAt",
            "cqb.failedAssignmentTarget",
            "cqb.failedAssignmentUntil",
            "cqb.gibberishThreatCount",
            "cqb.gibberishHadThreat",
            "cqb.gibberishLastTarget",
            "cqb.gibberishAnnouncedTarget",
            "cqb.gibberishClearAt",
            "cqb.gibberishDistanceTarget",
            "cqb.gibberishThreatDistance",
            "cqb.gibberishDistanceAt",
            "cqb.gibberishRapidAt",
            "cqb.gibberishCoverageLane",
            "cqb.gibberishCoverageSince",
            "cqb.gibberishReportedLane",
            "cqb.gibberishAssignmentReported"
         }) {
            var1.remove(var5);
         }
      }
   }

   private static boolean hasLoadedCover(IsoPlayer var0, Blackboard var1) {
      IsoMovingObject var2 = var1.getFollowTarget();
      if (var2 instanceof IsoPlayer && var2 != var0 && WeaponSelector.hasLoadedRanged((IsoPlayer)var2)) {
         return true;
      } else {
         for (IsoPlayer var4 : followersFor(var2)) {
            if (var4 != var0 && WeaponSelector.hasLoadedRanged(var4)) {
               return true;
            }
         }

         return false;
      }
   }

   private static float effectiveWeaponRangeSq(IsoPlayer var0) {
      HandWeapon var1 = heldRanged(var0);
      if (var1 == null) {
         var1 = WeaponSelector.findUsableRanged(var0);
      }

      if (var1 == null) {
         return 2.25F;
      } else {
         try {
            float var2 = var1.getMaxRange(var0);

            try {
               var2 *= Math.max(1.0F, var1.getRangeMod(var0));
            } catch (Throwable var4) {
            }

            var2 = Math.max(5.0F, Math.min(15.0F, var2));
            return var2 * var2;
         } catch (Throwable var5) {
            return 64.0F;
         }
      }
   }

   private static HandWeapon heldRanged(IsoPlayer var0) {
      InventoryItem var1 = var0 != null ? var0.getPrimaryHandItem() : null;
      return var1 instanceof HandWeapon && ((HandWeapon)var1).isRanged() ? (HandWeapon)var1 : null;
   }

   private static CQBMode.TargetClaim liveTargetClaim(IsoMovingObject var0, long var1) {
      CQBMode.TargetClaim var3 = TARGET_CLAIMS.get(var0);
      if (var3 == null || var1 - var3.at <= 1200L && var3.owner != null && !var3.owner.isDead()) {
         return var3;
      } else {
         TARGET_CLAIMS.remove(var0);
         return null;
      }
   }

   private static IsoPlayer preferredShooter(Blackboard var0, IsoMovingObject var1, long var2) {
      if (var0 != null && var1 != null) {
         String var4 = PartyLinkManager.getGroupId(var0.getFollowTarget());
         CQBMode.TargetClaim var5 = liveTargetClaim(var1, var2);
         if (var5 != null && var5.groupId.equals(var4) && assignmentCandidateScore(var5.owner, var1, var2) < Double.POSITIVE_INFINITY) {
            return var5.owner;
         } else {
            if (var5 != null && var5.groupId.equals(var4)) {
               TARGET_CLAIMS.remove(var1);
            }

            IsoPlayer var6 = null;
            double var7 = Double.POSITIVE_INFINITY;

            for (IsoPlayer var10 : followersFor(var0.getFollowTarget())) {
               double var11 = assignmentCandidateScore(var10, var1, var2);
               if (var11 < var7 - 1.0E-4 || Math.abs(var11 - var7) <= 1.0E-4 && (var6 == null || sortKey(var10).compareTo(sortKey(var6)) < 0)) {
                  var6 = var10;
                  var7 = var11;
               }
            }

            return var6;
         }
      } else {
         return null;
      }
   }

   private static double assignmentCandidateScore(IsoPlayer var0, IsoMovingObject var1, long var2) {
      if (var0 != null && var1 != null && !var0.isDead()) {
         Blackboard var4 = blackboardFor(var0);
         boolean var5 = isCloseThreatToGroup(var0, var4, var1);
         boolean var6 = isPressureThreatToGroup(var0, var4, var1);
         if (appliesTo(var0, var4)
            && var0.getVehicle() == null
            && !NPCMovementUtil.isClimbing(var0)
            && !hasTimedAction(var0)
            && (var5 || !assignmentCoolingDown(var4, var1, var2))) {
            if (!var6 && !pointInWatchArc(var0, var4, var1.getX(), var1.getY()) && !pointInCurrentAimArc(var0, var1.getX(), var1.getY())) {
               return Double.POSITIVE_INFINITY;
            } else {
               HandWeapon var7 = heldRanged(var0);
               if (var7 == null || !WeaponSelector.rangedUsable(var0, var7)) {
                  var7 = WeaponSelector.findUsableRanged(var0);
               }

               if (var7 == null) {
                  if (var6 && hasClearShot(var0, var1)) {
                     CQBMode.Formation var16 = formationFor(var0, var4);
                     float var17 = formationError(var0, var16);
                     return 100.0 + distanceSq(var0, var1) + (Float.isFinite(var17) ? Math.min(var17, 5.0F) : 8.0F);
                  } else {
                     return Double.POSITIVE_INFINITY;
                  }
               } else if (distanceSq(var0, var1) > effectiveWeaponRangeSq(var0)) {
                  return Double.POSITIVE_INFINITY;
               } else {
                  boolean var8 = hasClearShot(var0, var1);
                  float var9 = var1.getX() - var0.getX();
                  float var10 = var1.getY() - var0.getY();
                  float var11 = var9 * var9 + var10 * var10;
                  Vector2 var12 = normalized(var0.getForwardDirection());
                  float var13 = 0.0F;
                  float var14 = (float)Math.sqrt(var11);
                  if (var12 != null && var14 > 0.001F) {
                     float var15 = Math.max(-1.0F, Math.min(1.0F, var12.x * var9 / var14 + var12.y * var10 / var14));
                     var13 = (float)Math.toDegrees(Math.acos(var15));
                  }

                  CQBMode.Formation var18 = formationFor(var0, var4);
                  return shooterAssignmentScore(
                     var11,
                     var13,
                     sectorAffinity(var0, var4, var1),
                     formationError(var0, var18),
                     WeaponSelector.hasLoadedRanged(var0),
                     ownsOtherTarget(var0, var1, var2),
                     var8
                  );
               }
            }
         } else {
            return Double.POSITIVE_INFINITY;
         }
      } else {
         return Double.POSITIVE_INFINITY;
      }
   }

   private static boolean assignmentCoolingDown(Blackboard var0, IsoMovingObject var1, long var2) {
      if (var0 != null && var0.get("cqb.failedAssignmentTarget") == var1) {
         long var4 = var0.getLong("cqb.failedAssignmentUntil", 0L);
         if (var2 < var4) {
            return true;
         } else {
            var0.remove("cqb.failedAssignmentTarget");
            var0.remove("cqb.failedAssignmentUntil");
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean ownsOtherTarget(IsoPlayer var0, IsoMovingObject var1, long var2) {
      for (Entry var5 : TARGET_CLAIMS.entrySet()) {
         CQBMode.TargetClaim var6 = (CQBMode.TargetClaim)var5.getValue();
         if (var5.getKey() != var1 && var6 != null && var6.owner == var0 && var2 - var6.at <= 1200L) {
            return true;
         }
      }

      return false;
   }

   private static double sectorAffinity(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      CQBMode.Formation var3 = formationFor(var0, var1);
      IsoMovingObject var4 = var1.getFollowTarget();
      if (var3 != null && var4 != null) {
         float var5 = (float)Math.toDegrees(Math.atan2(var2.getY() - var4.getY(), var2.getX() - var4.getX()));
         float var6 = (float)Math.toDegrees(Math.atan2(var3.forwardY, var3.forwardX));
         boolean var7 = var4 instanceof IsoPlayer && leaderIsMoving((IsoPlayer)var4);
         float var8 = var6 + coverageCenterDegrees(var0, var1, var3, var7);
         return Math.cos(Math.toRadians(angleDelta(var5, var8)));
      } else {
         return -1.0;
      }
   }

   public static boolean leaderIsMoving(IsoPlayer var0) {
      try {
         return var0.isJustMoved()
            && var0.playerMoveDir != null
            && var0.playerMoveDir.x * var0.playerMoveDir.x + var0.playerMoveDir.y * var0.playerMoveDir.y > 1.0E-4F;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static List<IsoPlayer> followersFor(IsoMovingObject var0) {
      return formationSnapshot(var0).followers;
   }

   private static boolean leaderIsFast(IsoPlayer var0) {
      try {
         return var0.isRunning() || var0.isSprinting();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static float formationError(IsoPlayer var0, CQBMode.Formation var1) {
      if (var0 != null && var1 != null) {
         float var2 = var1.x - var0.getX();
         float var3 = var1.y - var0.getY();
         return (float)Math.sqrt(var2 * var2 + var3 * var3);
      } else {
         return Float.POSITIVE_INFINITY;
      }
   }

   public static boolean catchupForSlotError(boolean var0, float var1) {
      if (!Float.isFinite(var1) || var1 > 1.25F) {
         return true;
      } else {
         return var1 <= 0.55F ? false : var0;
      }
   }

   private static boolean updateCatchup(Blackboard var0, float var1) {
      boolean var2 = catchupForSlotError(var0.getBool("cqb.catchup", false), var1);
      var0.set("cqb.catchup", var2);
      return var2;
   }

   private static boolean hasTimedAction(IsoPlayer var0) {
      try {
         return var0.getCharacterActions() != null && !var0.getCharacterActions().isEmpty();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static Vector2 normalized(Vector2 var0) {
      if (var0 == null) {
         return null;
      } else {
         float var1 = (float)Math.sqrt(var0.x * var0.x + var0.y * var0.y);
         return var1 > 0.001F ? new Vector2(var0.x / var1, var0.y / var1) : null;
      }
   }

   private static float distanceSq(IsoMovingObject var0, IsoMovingObject var1) {
      return var0 != null && var1 != null ? pointDistanceSq(var0.getX(), var0.getY(), var1.getX(), var1.getY()) : Float.MAX_VALUE;
   }

   private static float pointDistanceSq(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }

   private static float angleDelta(float var0, float var1) {
      float var2 = (var0 - var1) % 360.0F;
      if (var2 > 180.0F) {
         var2 -= 360.0F;
      }

      if (var2 < -180.0F) {
         var2 += 360.0F;
      }

      return var2;
   }

   private static String sortKey(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         String var1 = ((IsoNPC)var0).getNPCId();
         return var1 != null ? "1-" + var1 : "1-" + System.identityHashCode(var0);
      } else {
         return "0-original";
      }
   }

   public static final class Breadcrumb {
      public final float x;
      public final float y;
      public final float forwardX;
      public final float forwardY;
      public final float weight;

      Breadcrumb(float var1, float var2, float var3, float var4, float var5) {
         this.x = var1;
         this.y = var2;
         this.forwardX = var3;
         this.forwardY = var4;
         this.weight = var5;
      }
   }

   public static final class BreadcrumbTrail {
      private final ArrayList<CQBMode.TrailPoint> points = new ArrayList<>();
      private float currentX;
      private float currentY;
      private int z = Integer.MIN_VALUE;
      private long lastMovingAt = Long.MIN_VALUE;

      public void record(float var1, float var2, int var3, boolean var4, long var5) {
         this.currentX = var1;
         this.currentY = var2;
         if (!this.points.isEmpty() && this.z == var3) {
            CQBMode.TrailPoint var7 = this.points.get(0);
            float var8 = var1 - var7.x;
            float var9 = var2 - var7.y;
            float var10 = var8 * var8 + var9 * var9;
            if (var10 > 6.25F) {
               this.reset(var1, var2, var3, var4, var5);
            } else {
               if (var4) {
                  this.lastMovingAt = var5;
               }

               if (!(var10 < 0.0064F)) {
                  this.points.add(0, new CQBMode.TrailPoint(var1, var2));
                  if (this.points.size() > 64) {
                     this.points.remove(this.points.size() - 1);
                  }
               }
            }
         } else {
            this.reset(var1, var2, var3, var4, var5);
         }
      }

      public CQBMode.Breadcrumb sample(float var1, boolean var2, long var3) {
         float var5 = var2 ? 1.0F : this.settleWeight(var3);
         if (Float.isFinite(var1) && !(var1 <= 0.0F) && !(var5 <= 0.0F)) {
            float var6 = var1;
            float var7 = this.currentX;
            float var8 = this.currentY;

            for (CQBMode.TrailPoint var10 : this.points) {
               float var11 = var7 - var10.x;
               float var12 = var8 - var10.y;
               float var13 = (float)Math.sqrt(var11 * var11 + var12 * var12);
               if (!(var13 <= 0.001F)) {
                  if (var6 <= var13) {
                     float var14 = var6 / var13;
                     return new CQBMode.Breadcrumb(var7 + (var10.x - var7) * var14, var8 + (var10.y - var8) * var14, var11 / var13, var12 / var13, var5);
                  }

                  var6 -= var13;
                  var7 = var10.x;
                  var8 = var10.y;
               }
            }

            return null;
         } else {
            return null;
         }
      }

      public boolean hasSharpTurn(float var1, float var2) {
         float var3 = Math.max(0.0F, var1);
         float var4 = this.currentX;
         float var5 = this.currentY;
         float var6 = Float.NaN;
         float var7 = Float.NaN;

         for (CQBMode.TrailPoint var9 : this.points) {
            float var10 = var4 - var9.x;
            float var11 = var5 - var9.y;
            float var12 = (float)Math.sqrt(var10 * var10 + var11 * var11);
            if (!(var12 <= 0.001F)) {
               float var13 = var10 / var12;
               float var14 = var11 / var12;
               if (Float.isFinite(var6) && var6 * var13 + var7 * var14 < var2) {
                  return true;
               }

               var6 = var13;
               var7 = var14;
               var3 -= var12;
               if (var3 <= 0.0F) {
                  return false;
               }

               var4 = var9.x;
               var5 = var9.y;
            }
         }

         return false;
      }

      private float settleWeight(long var1) {
         return this.lastMovingAt == Long.MIN_VALUE ? 0.0F : Math.max(0.0F, Math.min(1.0F, 1.0F - (float)(var1 - this.lastMovingAt) / 350.0F));
      }

      private void reset(float var1, float var2, int var3, boolean var4, long var5) {
         this.points.clear();
         this.points.add(new CQBMode.TrailPoint(var1, var2));
         this.z = var3;
         this.lastMovingAt = var4 ? var5 : Long.MIN_VALUE;
      }
   }

   public static final class Formation {
      public final float x;
      public final float y;
      public final int z;
      public final int rank;
      public final int total;
      public final boolean column;
      public final float forwardX;
      public final float forwardY;
      public final float anchorX;
      public final float anchorY;
      public final float travelX;
      public final float travelY;
      public final boolean threshold;

      Formation(
         float var1,
         float var2,
         int var3,
         int var4,
         int var5,
         boolean var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         boolean var13
      ) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.rank = var4;
         this.total = var5;
         this.column = var6;
         this.forwardX = var7;
         this.forwardY = var8;
         this.anchorX = var9;
         this.anchorY = var10;
         this.travelX = var11;
         this.travelY = var12;
         this.threshold = var13;
      }
   }

   private static final class FormationSnapshot {
      final List<IsoPlayer> followers;
      final float forwardX;
      final float forwardY;
      final boolean column;
      final boolean threshold;

      FormationSnapshot(List<IsoPlayer> var1, float var2, float var3, boolean var4, boolean var5) {
         this.followers = var1;
         this.forwardX = var2;
         this.forwardY = var3;
         this.column = var4;
         this.threshold = var5;
      }
   }

   private static final class FormationState {
      final Map<IsoPlayer, CQBMode.SlotReport> reports = new WeakHashMap<>();
      CQBMode.FormationSnapshot snapshot;
      long snapshotAt;
      float headingX = Float.NaN;
      float headingY = Float.NaN;
      float pendingHeadingX = Float.NaN;
      float pendingHeadingY = Float.NaN;
      long pendingHeadingAt;
      boolean column;
      long openAt;
      IsoMovingObject threatTarget;
      float threatX;
      float threatY;
      float threatZ;
      float threatConfidence;
      long threatUntil;
      long thresholdUntil;
   }

   public static enum PostureState {
      HOLD,
      ADVANCE,
      ENGAGE,
      CATCH_UP;
   }

   private static final class ReloadClaim {
      final IsoPlayer owner;
      final long at;

      ReloadClaim(IsoPlayer var1, long var2) {
         this.owner = var1;
         this.at = var2;
      }
   }

   private static final class SlotReport {
      final float error;
      final boolean blocked;
      final long at;

      SlotReport(float var1, boolean var2, long var3) {
         this.error = var1;
         this.blocked = var2;
         this.at = var3;
      }
   }

   private static final class TargetClaim {
      final IsoPlayer owner;
      final String groupId;
      long at;
      String blockedReason;
      long blockedAt;

      TargetClaim(IsoPlayer var1, String var2, long var3) {
         this.owner = var1;
         this.groupId = var2;
         this.at = var3;
      }
   }

   private static final class ThreatFocus {
      final IsoMovingObject target;
      final float x;
      final float y;
      final float z;

      ThreatFocus(IsoMovingObject var1, float var2, float var3, float var4) {
         this.target = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
      }
   }

   private static final class TrailPoint {
      final float x;
      final float y;

      TrailPoint(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }
   }
}
