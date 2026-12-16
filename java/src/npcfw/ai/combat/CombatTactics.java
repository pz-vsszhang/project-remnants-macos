package npcfw.ai.combat;

import java.util.ArrayList;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.core.IsoNPC;
import npcfw.core.NPCBootstrap;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.core.PlayerAIController;
import npcfw.core.SelfCareCoordinator;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.nav.NavPath;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.guard.GuardCombatCoordinator;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;

public final class CombatTactics {
   public static final String KEY = "combat.tactics";
   public static final String SEARCH_NAV = "threatInvestigate";
   public static final int MAX_CONTACTS = 16;
   public static final int VISIBILITY_BUDGET = 8;

   private CombatTactics() {
   }

   public static CombatTactics.Context get(Blackboard var0) {
      Object var1 = var0.get("combat.tactics");
      if (var1 instanceof CombatTactics.Context) {
         return (CombatTactics.Context)var1;
      } else {
         CombatTactics.Context var2 = new CombatTactics.Context();
         var0.set("combat.tactics", var2);
         return var2;
      }
   }

   public static CombatTactics.Context peek(Blackboard var0) {
      Object var1 = var0 != null ? var0.get("combat.tactics") : null;
      return var1 instanceof CombatTactics.Context ? (CombatTactics.Context)var1 : null;
   }

   public static Blackboard blackboard(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         return ((IsoNPC)var0).getBlackboard();
      } else {
         PlayerAIController var1 = NPCPossession.getOriginalPlayerAI();
         return NPCPossession.isAIControlledOriginal(var0) && var1 != null ? var1.getBlackboard() : null;
      }
   }

   public static boolean autonomous(IsoPlayer var0) {
      return var0 != null
         && !var0.isDead()
         && (var0 instanceof IsoNPC ? !((IsoNPC)var0).isPossessed() && !((IsoNPC)var0).isPhaseSuspended() : NPCPossession.isAIControlledOriginal(var0));
   }

   public static long visualReactionDelay(boolean var0, long var1, long var3) {
      return var0 && var3 >= var1 && var3 - var1 <= 750L ? 0L : 300L;
   }

   public static float healthFraction(IsoPlayer var0) {
      float var1 = var0.getBodyDamage() == null ? var0.getHealth() : var0.getBodyDamage().getOverallBodyHealth() / 100.0F;
      return Float.isFinite(var1) ? Math.max(0.0F, Math.min(1.0F, var1)) : 0.0F;
   }

   public static boolean incapacitated(IsoPlayer var0) {
      return var0 instanceof IsoNPC ? ((IsoNPC)var0).isNativeCombatHitReaction() : var0.isBlockMovement() || var0.hasHitReaction() || var0.isOnFloor();
   }

   public static CombatTactics.SearchMode chooseSearchMode(boolean var0, boolean var1, boolean var2, float var3, boolean var4, boolean var5, boolean var6) {
      if (!var0 && var1 && var2 && !(var3 < 0.35F)) {
         return !var6 || !var4 && !var5 ? CombatTactics.SearchMode.LOCAL : CombatTactics.SearchMode.PURSUE;
      } else {
         return CombatTactics.SearchMode.HOLD;
      }
   }

   public static long searchDuration(CombatTactics.SearchMode var0) {
      return var0 == CombatTactics.SearchMode.PURSUE ? 30000L : 20000L;
   }

   public static boolean refreshVisualTarget(IsoPlayer var0, Blackboard var1, long var2) {
      IsoMovingObject var4 = var1.getMovingObject("bestTarget");
      if (var4 == null) {
         return false;
      } else {
         boolean var5 = CombatTargetState.isCombatAttackable(var4)
            && (!(var4 instanceof IsoPlayer) || NPCFactionRelations.isHostile(var0, (IsoPlayer)var4))
            && TargetSelector.canObserve(var0, var1, var4);
         CombatTactics.Context var6 = get(var1);
         if (var5) {
            var6.see(var0, var4, var4.getX(), var4.getY(), var4.getZ(), var2);
            var6.selected = var6.contact(var4);
            return true;
         } else {
            var6.forgetVisibility(var4);
            var1.remove("bestTarget");
            var1.remove("ranged.burstRemaining");
            var1.remove("ranged.firePendingUntil");
            var6.fire.cancel();
            if (!validContact(var0, var4) || !NPCVirtualAim.watch(var0, var1, var6.contact(var4))) {
               NPCVirtualAim.clear(var0, var1);
               NPCBootstrap.clearRangedReticleData(var0);
            }

            var0.setInitiateAttack(false);
            return false;
         }
      }
   }

   public static void update(IsoPlayer var0, Blackboard var1) {
      if (var1 != null && var0 != null) {
         WeaponRecovery.reconcile(var0, var1);
         CombatTactics.Context var2 = get(var1);
         if (autonomous(var0) && !"passive".equals(CombatStance.effective(var0, var1))) {
            CombatLocomotion.update(var0, var1);
            long var3 = System.currentTimeMillis();

            for (CombatTactics.Contact var6 : var2.contacts) {
               if (var6.confirmed
                  && var6.target instanceof IsoPlayer
                  && var6.observedAt > var6.consumedAt
                  && validContact(var0, var6.target)
                  && Math.abs(var0.getZ() - var6.z) <= 2.0F
                  && distanceSq(var0.getX(), var0.getY(), var6.x, var6.y) <= 1600.0F
                  && (var1.getFollowTarget() == null || permitsPosition(var0, var1, var6.x, var6.y, NavGrid.levelOf(var6.z)))) {
                  var6.alertUntil = Math.max(var6.alertUntil, var3 + 1000L);
               }
            }

            var2.contacts.removeIf(var3x -> var3x != var2.selected && var3x != var2.searchContact && var3 > var3x.alertUntil);
            if (!var2.anchored) {
               var2.anchorX = var0.getX();
               var2.anchorY = var0.getY();
               var2.anchorZ = var0.getZ();
            }

            boolean var12 = NPCDirectOrderController.directedTarget(var0) != null;
            var2.objective = var1.getOrder() != Blackboard.OrderType.STAY && var1.getOrder() != Blackboard.OrderType.GUARD
               ? (
                  var1.getFollowTarget() != null
                     ? CombatTactics.Objective.PROTECT
                     : (var12 ? CombatTactics.Objective.PURSUE : CombatTactics.Objective.ENGAGE_LOCAL)
               )
               : CombatTactics.Objective.HOLD;
            boolean var13 = RangedFlanking.retain(var0, var1, var3);
            if (refreshVisualTarget(var0, var1, var3)) {
               if (!var2.anchored) {
                  var2.anchored = true;
               }

               stopSearch(var1, var2);
               boolean var14 = !weaponReady(var0) || var1.getBool("ranged.needsReload", false) || VehicleAccess.hasTimedActions(var0);
               var2.phase = var14
                  ? CombatTactics.Phase.WEAPON_RECOVERY
                  : (var3 < var2.selected.reactAt && var2.selected.target instanceof IsoPlayer ? CombatTactics.Phase.OBSERVING : CombatTactics.Phase.ENGAGING);
               var2.movementOwner = var14 ? "weapon_recovery" : "ranged";
            } else {
               if (var2.selected != null) {
                  var2.selected.visible = false;
               }

               if (var13) {
                  stopSearch(var1, var2);
                  var2.phase = CombatTactics.Phase.ENGAGING;
                  var2.movementOwner = "flank";
               } else if (hasResponse(var1)) {
                  if (!var2.anchored) {
                     var2.anchored = true;
                  }

                  stopSearch(var1, var2);
                  var2.phase = CombatTactics.Phase.ENGAGING;
                  var2.movementOwner = "incoming_fire";
               } else if (RangedPositioning.retain(var0, var1, var2, var3)) {
                  stopSearch(var1, var2);
               } else {
                  ThreatAwareness.MemoryPoint var7 = ThreatAwareness.bestActiveMemory(var1);
                  if (var7 != null && var7.isFinite()) {
                     CombatTactics.Contact var8 = var2.contact(var7.target);
                     if (var8 == null) {
                        boolean var9 = !var7.zombie;
                        long var10 = var9 ? var7.revision : var1.getLong("zombieAwareness.lastUpdated", var3);
                        var2.hear(
                           var7.target,
                           var7.x,
                           var7.y,
                           var7.z,
                           var7.confidence,
                           1.0F,
                           var9 ? var1.getString("characterAwareness.source", "heard") : "heard_zombie",
                           var10,
                           var3,
                           var3,
                           var3 + (var9 ? 4200L : 3500L)
                        );
                     }
                  }

                  CombatTactics.Contact var15 = var2.searchContact;
                  if (var15 == null || var15.observedAt <= var15.consumedAt) {
                     var15 = var2.selected;
                     if (var15 != null && var3 > var15.alertUntil) {
                        var15 = null;
                     }

                     for (CombatTactics.Contact var18 : var2.contacts) {
                        if (!var18.visible
                           && var3 >= var18.reactAt
                           && var18.observedAt > var18.consumedAt
                           && var3 <= var18.alertUntil
                           && validContact(var0, var18.target)
                           && (var15 == null || var15.observedAt <= var15.consumedAt || var18.observedAt > var15.observedAt)) {
                           var15 = var18;
                        }
                     }
                  }

                  if (var15 != null
                     && !var15.visible
                     && var15.observedAt > var15.consumedAt
                     && var3 >= var15.reactAt
                     && var3 <= var15.alertUntil
                     && validContact(var0, var15.target)) {
                     if (!var2.anchored) {
                        var2.anchored = true;
                     }

                     if (var2.searchContact == null && var3 < var2.search.nextPlan && var15.observedAt <= var2.searchEvidenceAt) {
                        var2.phase = CombatTactics.Phase.ALERT;
                        var2.movementOwner = "watch";
                     } else {
                        boolean var17 = var1.getOrder() == Blackboard.OrderType.STAY || CQBMode.appliesTo(var0, var1);
                        boolean var19 = permitsPosition(var0, var1, var15.x, var15.y, NavGrid.levelOf(var15.z));
                        CombatTactics.SearchMode var11 = chooseSearchMode(
                           var17,
                           var19,
                           weaponReady(var0) && CombatSearch.healthy(var0),
                           var15.confidenceAt(var3),
                           var12,
                           "aggressive".equals(CombatStance.effective(var0, var1)),
                           var15.confirmed
                        );
                        if (var11 == CombatTactics.SearchMode.HOLD
                           && !var17
                           && var19
                           && var15.confirmed
                           && var15.target instanceof IsoPlayer
                           && weaponReady(var0)
                           && CombatSearch.healthy(var0)) {
                           var11 = CombatTactics.SearchMode.LOCAL;
                        }

                        if (var2.withdrawalThreat != null || var15.confirmed && var3 - var15.visualAt <= 750L) {
                           var11 = CombatTactics.SearchMode.HOLD;
                        }

                        if (var2.searchContact != var15 || var15.observedAt > var2.searchEvidenceAt) {
                           stopSearch(var1, var2);
                        }

                        var2.planSearch(var15, var11, var3, var0.getX(), var0.getY());
                        if (var3 >= var2.searchDeadline) {
                           finishSearch(var0, var1, var2);
                        }
                     }
                  } else {
                     var2.phase = hasAlert(var1) ? CombatTactics.Phase.ALERT : (var2.anchored ? CombatTactics.Phase.DISENGAGING : CombatTactics.Phase.IDLE);
                     WeaponRecovery.clear(var0, var1);
                     var2.movementOwner = hasAlert(var1) ? "watch" : "none";
                     stopSearch(var1, var2);
                     if (!hasAlert(var1)) {
                        var2.anchored = false;
                     }
                  }
               }
            }
         } else {
            clear(var0, var1);
         }
      }
   }

   public static boolean hasSearch(Blackboard var0) {
      CombatTactics.Context var1 = peek(var0);
      return var1 != null && var1.phase == CombatTactics.Phase.SEARCHING && var1.searchContact != null;
   }

   public static boolean hasResponse(Blackboard var0) {
      CombatTactics.Context var1 = peek(var0);
      if (var1 == null) {
         return false;
      } else {
         long var2 = System.currentTimeMillis();
         if (!var1.pressure.active(var2) && !var1.area.active(var2) && !WeaponRecovery.active(var0) && !RangedFlanking.active(var0)) {
            if (!RangedPositioning.evading(var0) && (var1.withdrawalThreat == null || var2 > var1.withdrawalThreat.expiresAt)) {
               for (CombatTactics.Contact var5 : var1.contacts) {
                  if (CombatTargetState.isCombatAttackable(var5.target)
                     && !var5.visible
                     && var5.confirmed
                     && var5.firedAt > var1.area.consumedEvidence
                     && var2 - var5.firedAt <= 3000L) {
                     return true;
                  }
               }

               return false;
            } else {
               return true;
            }
         } else {
            return true;
         }
      }
   }

   private static boolean validContact(IsoPlayer var0, IsoMovingObject var1) {
      return CombatTargetState.isCombatAttackable(var1) && (!(var1 instanceof IsoPlayer) || NPCFactionRelations.isHostile(var0, (IsoPlayer)var1));
   }

   public static boolean permitsPosition(IsoPlayer var0, Blackboard var1, float var2, float var3, int var4) {
      if (Float.isFinite(var2) && Float.isFinite(var3)) {
         if (var1.getOrder() == Blackboard.OrderType.STAY) {
            return NavGrid.levelOf(var0) == var4 && distanceSq(var0.getX(), var0.getY(), var2, var3) <= 0.0625F;
         } else {
            IsoMovingObject var5 = var1.getFollowTarget();
            boolean var6 = var5 != null
               && NavGrid.sameStairFlight(var0.getCurrentSquare(), var5.getCurrentSquare())
               && NavGrid.sameStairFlight(var0.getCurrentSquare(), NavGrid.getSquare((int)Math.floor(var2), (int)Math.floor(var3), var4));
            if (CQBMode.appliesTo(var0, var1) && !CQBMode.permitsCombatPosition(var0, var1, var2, var3, var4)) {
               return false;
            } else if (var5 == null || (var6 || NavGrid.levelOf(var5) == var4) && !(distanceSq(var5.getX(), var5.getY(), var2, var3) > 30.25F)) {
               if (!GuardCombatCoordinator.permitsPosition(var0, var1, var2, var3, var4)) {
                  return false;
               } else {
                  if (var0 instanceof IsoNPC && NPCManager.isBaseResident((IsoNPC)var0)) {
                     FactionBase var7 = SafehouseManager.getInstance().getBaseForNPC((IsoNPC)var0);
                     if (var7 != null && !insideBase(var7, var2, var3, var4)) {
                        return false;
                     }
                  }

                  CombatTactics.Context var10 = peek(var1);
                  float var8 = 15.0F;
                  CombatTactics.Contact var9 = var10 == null ? null : (var10.selected != null ? var10.selected : var10.searchContact);
                  if (var9 != null
                     && var9.confirmed
                     && var9.target instanceof IsoPlayer
                     && System.currentTimeMillis() <= var9.alertUntil
                     && var0.getPrimaryHandItem() instanceof HandWeapon
                     && ((HandWeapon)var0.getPrimaryHandItem()).isRanged()) {
                     var8 = Math.max(var8, Math.min(40.0F, (float)Math.hypot(var9.x - var10.anchorX, var9.y - var10.anchorY) + 12.0F));
                  }

                  return var5 != null
                     || var1.getOrder() == Blackboard.OrderType.GUARD
                     || var10 == null
                     || !var10.anchored
                     || Math.abs(NavGrid.levelOf(var10.anchorZ) - var4) <= 2 && distanceSq(var10.anchorX, var10.anchorY, var2, var3) <= var8 * var8;
               }
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean insideBase(FactionBase var0, float var1, float var2, int var3) {
      if (var3 >= var0.minZ && var3 <= var0.maxZ) {
         if (!var0.areas.isEmpty()) {
            for (FactionBase.Area var5 : var0.areas) {
               if (var5 != null && var1 >= var5.minX && var1 < var5.maxX + 1.0F && var2 >= var5.minY && var2 < var5.maxY + 1.0F) {
                  return true;
               }
            }

            return false;
         } else {
            return var1 >= var0.minX && var1 < var0.maxX + 1.0F && var2 >= var0.minY && var2 < var0.maxY + 1.0F;
         }
      } else {
         return false;
      }
   }

   public static boolean hasAlert(Blackboard var0) {
      CombatTactics.Context var1 = peek(var0);
      if (var1 == null) {
         return false;
      } else {
         long var2 = System.currentTimeMillis();

         for (CombatTactics.Contact var5 : var1.contacts) {
            if (var5.target instanceof IsoPlayer && CombatTargetState.isCombatAttackable(var5.target) && var2 < var5.alertUntil) {
               return true;
            }
         }

         return false;
      }
   }

   public static BehaviorNode.State tickSearch(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = peek(var1);
      return var2 != null && var2.searchContact != null && var2.searchContact.target instanceof IsoZombie
         ? tickZombieSearch(var0, var1)
         : CombatSearch.tick(var0, var1);
   }

   private static BehaviorNode.State tickZombieSearch(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = peek(var1);
      if (var2 == null || !hasSearch(var1)) {
         return BehaviorNode.State.FAILURE;
      } else if (hasResponse(var1)) {
         NavMover.clear(var1, "threatInvestigate");
         NPCMovementUtil.stopMovement(var0);
         return BehaviorNode.State.FAILURE;
      } else if (var1.has("bestTarget")) {
         stopSearch(var1, var2);
         return BehaviorNode.State.FAILURE;
      } else {
         long var3 = System.currentTimeMillis();
         if (var3 < var2.searchDeadline && autonomous(var0)) {
            NPCVirtualAim.clear(var0, var1);
            NPCBootstrap.clearRangedReticleData(var0);
            NPCMovementUtil.clearGroundAttackState(var0);
            if (var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged() && weaponReady(var0)) {
               NPCMovementUtil.enterRangedCombatStance(var0, (HandWeapon)var0.getPrimaryHandItem());
            } else {
               NPCMovementUtil.exitCombatStance(var0);
            }

            var0.setInitiateAttack(false);
            var0.setDoShove(false);
            facePoint(var0, var2.searchX, var2.searchY);
            int var5 = NavGrid.levelOf(var2.searchZ);
            if (var2.searchMode != CombatTactics.SearchMode.HOLD && permitsPosition(var0, var1, var2.searchX, var2.searchY, var5)) {
               float var6 = distanceSq(var0.getX(), var0.getY(), var2.searchX, var2.searchY);
               if (NavGrid.levelOf(var0) == var5 && var6 <= 1.3225F) {
                  NavMover.clear(var1, "threatInvestigate");
                  NPCMovementUtil.stopMovement(var0);
                  if (var2.arriveUntil == 0L) {
                     var2.arriveUntil = var3 + 1000L;
                  }

                  if (var3 < var2.arriveUntil) {
                     return BehaviorNode.State.RUNNING;
                  }

                  if (var2.searchMode != CombatTactics.SearchMode.PURSUE || var2.searchPoint >= 2 || !nextSearchPoint(var0, var1, var2)) {
                     finishSearch(var0, var1, var2);
                     return BehaviorNode.State.SUCCESS;
                  }
               }

               if (distanceSq(var0.getX(), var0.getY(), var2.progressX, var2.progressY) > 0.16F) {
                  var2.progressX = var0.getX();
                  var2.progressY = var0.getY();
                  var2.progressAt = var3;
               } else if (var3 - var2.progressAt >= 1600L || var1.getInt("threatInvestigate.nullStreak", 0) > 0) {
                  var2.blockSearch(var3);
                  NavMover.clear(var1, "threatInvestigate");
                  NPCMovementUtil.stopMovement(var0);
                  var2.movementOwner = "watch";
                  return BehaviorNode.State.RUNNING;
               }

               boolean var7 = RangedPositioning.travelPosture(var0, var1, (float)Math.sqrt(var6), false);
               NavMover.moveToward(var0, var1, "threatInvestigate", var2.searchX, var2.searchY, var5, var7);
               if (!permitsPosition(var0, var1, var0.getX() + var0.playerMoveDir.x * 0.6F, var0.getY() + var0.playerMoveDir.y * 0.6F, NavGrid.levelOf(var0))) {
                  var2.blockSearch(var3);
                  NavMover.clear(var1, "threatInvestigate");
                  NPCMovementUtil.stopMovement(var0);
               }

               return BehaviorNode.State.RUNNING;
            } else {
               NavMover.clear(var1, "threatInvestigate");
               NPCMovementUtil.stopMovement(var0);
               return BehaviorNode.State.RUNNING;
            }
         } else {
            finishSearch(var0, var1, var2);
            return BehaviorNode.State.SUCCESS;
         }
      }
   }

   private static boolean nextSearchPoint(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2) {
      CombatTactics.Contact var3 = var2.searchContact;
      int var4 = NavGrid.levelOf(var3.z);

      for (int var5 = 0; var5 < 4; var5++) {
         double var6 = (var2.searchPoint * 2 + var5) * Math.PI / 2.0;
         float var8 = var3.x + (float)Math.cos(var6) * 2.5F;
         float var9 = var3.y + (float)Math.sin(var6) * 2.5F;
         if (permitsPosition(var0, var1, var8, var9, var4)
            && NavGrid.isWalkable(NavGrid.getSquare((int)Math.floor(var8), (int)Math.floor(var9), var4))
            && NavPath.corridorWalkable(var0.getX(), var0.getY(), var8, var9, var4)) {
            var2.searchX = var8;
            var2.searchY = var9;
            var2.searchPoint++;
            var2.arriveUntil = 0L;
            var2.progressAt = System.currentTimeMillis();
            var2.progressX = var0.getX();
            var2.progressY = var0.getY();
            return true;
         }
      }

      return false;
   }

   static void finishSearch(IsoPlayer var0, Blackboard var1, CombatTactics.Context var2) {
      NavMover.clear(var1, "threatInvestigate");
      boolean var3 = var2.searchContact != null && var2.searchContact.target instanceof IsoZombie;
      if (var3) {
         RangedPositioning.clear(var0, var1);
         ZombieThreatAwareness.clear(var1);
      }

      var2.position.planning = false;
      if (var2.searchContact != null && var2.searchContact.confirmed && var2.searchContact.target instanceof IsoPlayer && var2.search.seen != 511) {
         stopSearch(var1, var2);
         var2.search.nextPlan = var2.search.resumeAt = System.currentTimeMillis() + 4000L;
         var2.search.visited.clear();
         var2.phase = CombatTactics.Phase.ALERT;
         var2.movementOwner = "watch";
      } else {
         var2.finishSearch();
      }

      if (var3 && !hasAlert(var1)) {
         var2.phase = CombatTactics.Phase.DISENGAGING;
         var2.anchored = false;
         var2.movementOwner = "none";
      }

      NPCMovementUtil.stopMovement(var0);
   }

   private static void stopSearch(Blackboard var0, CombatTactics.Context var1) {
      if (var1.searchContact != null) {
         NavMover.clear(var0, "threatInvestigate");
      }

      var1.searchContact = null;
      var1.arriveUntil = 0L;
      var1.searchPoint = 0;
      var1.search.interrupt();
   }

   public static boolean weaponReady(IsoPlayer var0) {
      try {
         InventoryItem var1 = var0.getPrimaryHandItem();
         return var1 instanceof HandWeapon && ((HandWeapon)var1).isRanged() ? weaponReady(var0, (HandWeapon)var1) : true;
      } catch (Throwable var2) {
         return false;
      }
   }

   public static boolean weaponReady(IsoPlayer var0, HandWeapon var1) {
      try {
         return var1 != null
            && var1.isRanged()
            && !var1.isJammed()
            && var1.getCondition() > 0
            && (!var1.isSelectFire() || !"Safe".equalsIgnoreCase(var1.getFireMode()))
            && (
               var0.isUnlimitedAmmo()
                  || var1.haveChamber() && var1.isRoundChambered()
                  || !var1.haveChamber() && var1.getCurrentAmmoCount() >= Math.max(1, var1.getAmmoPerShoot())
            );
      } catch (Throwable var3) {
         return false;
      }
   }

   public static void clear(IsoPlayer var0, Blackboard var1) {
      SelfCareCoordinator.cancelCombatBandage(var0);
      CombatTactics.Context var2 = peek(var1);
      CombatTactics.Contact var3 = var2 == null ? null : (var2.withdrawalThreat != null ? var2.withdrawalThreat : var2.selected);
      boolean var4 = var0 != null
         && var0.isSneaking()
         && !CombatSearch.healthy(var0)
         && var3 != null
         && !var3.visible
         && !"passive".equals(CombatStance.effective(var0, var1))
         && RangedPositioning.protection(var0, var3, var0.getX(), var0.getY(), true) >= 0.3F;
      RangedFlanking.clear(var0, var1);
      WeaponRecovery.clear(var0, var1);
      RangedPositioning.clear(var0, var1);
      CombatLocomotion.clear(var0, var1);
      CombatTactics.Context var5 = peek(var1);
      if (var5 != null) {
         var5.fire.cancel();
      }

      if (var5 != null) {
         var5.reset();
      }

      var1.remove("ranged.burstRemaining");
      var1.remove("ranged.firePendingUntil");
      var1.remove("ranged.burstTarget");
      var1.remove("ranged.burstWeapon");
      var1.remove("ranged.burstUntil");
      var1.remove("ranged.nextBurstAt");
      var1.remove("ranged.aimHoldTarget");
      var1.remove("ranged.aimHoldStartMs");
      var1.remove("ranged.needsReload");
      var1.remove("ranged.positionBlocked");
      var1.remove("ranged.positionIntent");
      var1.remove("combat.fireReason");
      var1.remove("combat.humanCandidates");
      var1.remove("combat.humanBatch");
      NavMover.clear(var1, "threatInvestigate");
      if (var0 != null) {
         NPCVirtualAim.clear(var0, var1);
         NPCBootstrap.clearRangedReticleData(var0);
         var0.setInitiateAttack(false);
         var0.setAttackStarted(false);
         if (var4) {
            var0.setSneaking(true);
         }
      }
   }

   public static float distanceSq(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }

   private static void facePoint(IsoPlayer var0, float var1, float var2) {
      float var3 = var1 - var0.getX();
      float var4 = var2 - var0.getY();
      float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
      if (var5 > 0.001F) {
         var0.getForwardDirection().set(var3 / var5, var4 / var5);
         var0.setDirectionAngle((float)Math.toDegrees(Math.atan2(var4, var3)));
      }
   }

   public static enum Action {
      WAIT,
      HOLD_FIRE,
      AIM_MOVE,
      TRAVEL,
      CHANGE_ANGLE,
      RECOVER,
      BACK_OFF;
   }

   public static final class Contact {
      public final IsoMovingObject target;
      public float x;
      public float y;
      public float z;
      public float confidence;
      public float uncertainty;
      public float height = 0.6F;
      public float muzzleHeight = 0.55F;
      public long observedAt;
      public long visualAt;
      public long reactAt;
      public long expiresAt;
      public long revision;
      public long consumedAt;
      public long firedAt;
      public long firingEvidence;
      public long alertUntil;
      public float directionX;
      public float directionY;
      public float fireX;
      public float fireY;
      public float fireZ;
      public String source = "seen";
      public boolean visible;
      public boolean confirmed;
      public boolean armed;
      public boolean aimingAtObserver;
      public boolean recovering;
      public boolean turnedAway;

      public float uncertaintyAt(long var1) {
         return Math.min(8.0F, this.uncertainty + (float)Math.max(0L, var1 - this.observedAt) * 1.5E-4F);
      }

      public float confidenceAt(long var1) {
         return this.confidence * Math.max(0.0F, 1.0F - (float)Math.max(0L, var1 - this.observedAt) / 60000.0F);
      }

      public boolean hasOpening(long var1) {
         return this.hasOpening(var1, false);
      }

      public boolean hasOpening(long var1, boolean var3) {
         return this.visualAt > 0L
            && var1 >= this.reactAt
            && var1 - this.visualAt <= (this.visible ? 200L : 1200L)
            && this.firedAt <= this.visualAt
            && !this.aimingAtObserver
            && (this.recovering || this.visible && (this.turnedAway || var3 && this.armed));
      }

      Contact(IsoMovingObject var1) {
         this.target = var1;
      }
   }

   public static final class Context {
      public final CombatTeamwork.State team = new CombatTeamwork.State();
      public final ArrayList<CombatTactics.Contact> contacts = new ArrayList<>(16);
      public final CombatSearch.State search = new CombatSearch.State();
      public final RangedPositioning.State position = new RangedPositioning.State();
      public final CombatLocomotion.State locomotion = new CombatLocomotion.State();
      public final RangedFlanking.State flank = new RangedFlanking.State();
      public final RangedShotSafety.Opportunity opportunity = new RangedShotSafety.Opportunity();
      public final RangedFireControl.State fire = new RangedFireControl.State();
      public final CombatPressure pressure = new CombatPressure();
      public final RangedFireControl.Area area = new RangedFireControl.Area();
      public final WeaponRecovery.State recovery = new WeaponRecovery.State();
      public final CombatSurvival.State survival = new CombatSurvival.State();
      public CombatTactics.Action action = CombatTactics.Action.WAIT;
      public String actionReason = "idle";
      public String transitionReason = "idle";
      public long actionAt;
      public long laneBlockedAt;
      public long openingAt;
      public long visionAt;
      public float visionDot;
      public IsoPlayer pendingActor;
      public HandWeapon aimWeapon;
      public CombatTactics.Phase phase = CombatTactics.Phase.IDLE;
      public CombatTactics.Objective objective = CombatTactics.Objective.ENGAGE_LOCAL;
      public CombatTactics.SearchMode searchMode = CombatTactics.SearchMode.HOLD;
      public CombatTactics.Contact selected;
      public CombatTactics.Contact searchContact;
      public CombatTactics.Contact withdrawalThreat;
      public long withdrawalAt;
      public float withdrawalX;
      public float withdrawalY;
      public float withdrawalThreatX;
      public float withdrawalThreatY;
      public boolean withdrawalStopped;
      public String movementOwner = "none";
      public String fireReason = "idle";
      public String fireBlock = "idle";
      public String routeCancellation = "";
      public String advanceReason = "not_evaluated";
      public long advanceEvaluatedAt;
      public boolean nativeSuspended;
      public float anchorX;
      public float anchorY;
      public float anchorZ;
      public float searchX;
      public float searchY;
      public float searchZ;
      public float progressX;
      public float progressY;
      public long searchStartedAt;
      public long searchDeadline;
      public long searchEvidenceAt;
      public long arriveUntil;
      public long progressAt;
      public long blockedUntil;
      public int searchPoint;
      public int visibilityChecks;
      public int humanCursor;
      public boolean anchored;

      public CombatTactics.Contact contact(IsoMovingObject var1) {
         for (CombatTactics.Contact var3 : this.contacts) {
            if (var3.target == var1) {
               return var3;
            }
         }

         return null;
      }

      public CombatTactics.Contact remember(IsoMovingObject var1, long var2) {
         CombatTactics.Contact var4 = this.contact(var1);
         if (var4 != null) {
            return var4;
         } else {
            if (this.contacts.size() >= 16) {
               CombatTactics.Contact var5 = null;

               for (CombatTactics.Contact var7 : this.contacts) {
                  if (var7 != this.selected && var7 != this.searchContact && (var5 == null || var7.observedAt < var5.observedAt)) {
                     var5 = var7;
                  }
               }

               if (var5 == null) {
                  var5 = this.contacts.get(0);
               }

               this.contacts.remove(var5);
            }

            var4 = new CombatTactics.Contact(var1);
            this.contacts.add(var4);
            return var4;
         }
      }

      public void see(IsoMovingObject var1, float var2, float var3, float var4, long var5) {
         CombatTactics.Contact var7 = this.remember(var1, var5);
         if (!var7.confirmed || !var7.visible && var5 - var7.visualAt > 200L || var5 - var7.visualAt > 750L) {
            var7.reactAt = Math.max(var7.reactAt, var5 + CombatTactics.visualReactionDelay(var7.confirmed, var7.visualAt, var5));
         }

         if (var7.visible && var5 > var7.visualAt && var5 - var7.visualAt <= 750L) {
            float var8 = var2 - var7.x;
            float var9 = var3 - var7.y;
            float var10 = (float)Math.hypot(var8, var9);
            if (var10 > 0.02F) {
               var7.directionX = var8 / var10;
               var7.directionY = var9 / var10;
            }
         }

         var7.alertUntil = var5 + 60000L;
         var7.x = var2;
         var7.y = var3;
         var7.z = var4;
         var7.confidence = 1.0F;
         var7.uncertainty = 0.15F;
         var7.observedAt = var5;
         var7.visualAt = var5;
         var7.visible = true;
         var7.confirmed = true;
         var7.armed = var7.aimingAtObserver = var7.recovering = var7.turnedAway = false;
         var7.height = RangedCoverGeometry.bodyHeight(var1);
         var7.muzzleHeight = var1 instanceof IsoPlayer ? RangedCoverGeometry.muzzle((IsoPlayer)var1).z - var1.getZ() : var7.height;
         var7.source = "seen";
         var7.revision = var5;
         var7.expiresAt = var7.firedAt > 0L ? Math.max(var5 + 3500L, var7.firedAt + 12000L) : var5 + 3500L;
         if (!(var1 instanceof IsoPlayer)) {
            var7.alertUntil = var7.expiresAt;
         }
      }

      public void see(IsoPlayer var1, IsoMovingObject var2, float var3, float var4, float var5, long var6) {
         CombatTactics.Contact var8 = this.contact(var2);
         boolean var9 = var8 != null && (!var8.visible || var6 - var8.visualAt > 750L);
         long var10 = var8 == null ? 0L : var8.reactAt;
         boolean var12 = var8 != null
            && var8.confirmed
            && var6 <= var8.alertUntil
            && var1.isAiming()
            && CombatTactics.weaponReady(var1)
            && var1.getDotWithForwardDirection(var3, var4) >= 0.85F;
         this.see(var2, var3, var4, var5, var6);
         if (var9 && var12) {
            this.contact(var2).reactAt = Math.max(var10, var6);
         }

         float var13 = RangedCoverGeometry.observedHeight(var1, var2);
         if (Float.isFinite(var13)) {
            this.contact(var2).height = var13;
         }

         if (var2 instanceof IsoPlayer) {
            IsoPlayer var14 = (IsoPlayer)var2;
            CombatTactics.Contact var15 = this.contact(var2);
            var15.armed = var14.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var14.getPrimaryHandItem()).isRanged();
            var15.recovering = var14.getVariableBoolean("isLoading")
               || var14.getVariableBoolean("isRacking")
               || var14.getVariableBoolean("isUnloading")
               || "Bandage".equalsIgnoreCase(var14.getVariableString("PerformingAction"))
               || CombatTargetState.isTemporarilyVulnerable(var14)
               || var14.isKnockedDown()
               || var14.isOnFloor();
            var15.turnedAway = var15.armed && var14.getDotWithForwardDirection(var1.getX(), var1.getY()) < -0.25F;
            var15.aimingAtObserver = var15.armed
               && !var15.recovering
               && (var14.isAiming() || var14.isPerformingAttackAnimation())
               && var14.getDotWithForwardDirection(var1.getX(), var1.getY()) >= 0.85F;
         }
      }

      public void hear(
         IsoMovingObject var1, float var2, float var3, float var4, float var5, float var6, String var7, long var8, long var10, long var12, long var14
      ) {
         if (Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4)) {
            CombatTactics.Contact var16 = this.remember(var1, var12);
            if (!var16.visible && (var16.revision != var8 || var16.observedAt <= 0L)) {
               var16.x = var2;
               var16.y = var3;
               var16.z = var4;
               var16.confidence = var5;
               var16.uncertainty = var6;
               var16.source = var7;
               var16.revision = var8;
               var16.reactAt = var10;
               var16.observedAt = var12;
               var16.expiresAt = var14;
               var16.alertUntil = var1 instanceof IsoPlayer ? var12 + 60000L : var14;
            }
         }
      }

      public void forgetVisibility(IsoMovingObject var1) {
         CombatTactics.Contact var2 = this.contact(var1);
         if (var2 != null) {
            var2.visible = false;
         }
      }

      public void planSearch(CombatTactics.Contact var1, CombatTactics.SearchMode var2, long var3, float var5, float var6) {
         boolean var7 = var1.target instanceof IsoPlayer
            && this.search.evidence == var1
            && var1.observedAt - this.searchEvidenceAt <= 10000L
            && CombatTactics.distanceSq(this.search.evidenceX, this.search.evidenceY, var1.x, var1.y) <= 4.0F
            && NavGrid.levelOf(this.search.evidenceZ) == NavGrid.levelOf(var1.z);
         if (this.searchContact != var1 || var1.observedAt > this.searchEvidenceAt) {
            if (!var7) {
               this.search.reset();
               this.search.evidence = var1;
               this.search.evidenceAt = var1.observedAt;
               this.search.evidenceX = var1.x;
               this.search.evidenceY = var1.y;
               this.search.evidenceZ = var1.z;
               this.searchStartedAt = var3;
            } else {
               this.search.interrupt();
               if (var1.observedAt > this.searchEvidenceAt) {
                  this.search.seen = 0;
               }
            }

            this.searchContact = var1;
            this.searchEvidenceAt = var1.observedAt;
            this.searchX = var1.x;
            this.searchY = var1.y;
            this.searchZ = var1.z;
            this.progressX = var5;
            this.progressY = var6;
            this.progressAt = var3;
            this.arriveUntil = this.blockedUntil = 0L;
            this.searchPoint = 0;
         }

         this.searchMode = this.blockedUntil > 0L ? CombatTactics.SearchMode.HOLD : var2;
         this.searchDeadline = Math.min(var1.alertUntil, Math.max(this.searchStartedAt, this.search.resumeAt) + CombatTactics.searchDuration(this.searchMode));
         if (!(var1.target instanceof IsoPlayer)) {
            this.searchDeadline = this.searchStartedAt
               + (this.searchMode == CombatTactics.SearchMode.PURSUE ? 12000L : (this.searchMode == CombatTactics.SearchMode.LOCAL ? 4000L : 3500L));
            if (this.searchMode == CombatTactics.SearchMode.LOCAL) {
               this.searchDeadline = Math.min(this.searchDeadline, var1.expiresAt);
            }
         }

         if (this.blockedUntil > 0L) {
            this.searchDeadline = Math.min(this.searchDeadline, this.blockedUntil);
         }

         this.phase = CombatTactics.Phase.SEARCHING;
         this.movementOwner = this.searchMode == CombatTactics.SearchMode.HOLD ? "watch" : "search";
      }

      public void blockSearch(long var1) {
         this.searchMode = CombatTactics.SearchMode.HOLD;
         this.blockedUntil = Math.min(this.searchDeadline, var1 + 1000L);
         this.searchDeadline = this.blockedUntil;
         this.movementOwner = "watch";
      }

      public void finishSearch() {
         if (this.searchContact != null) {
            this.searchContact.consumedAt = this.searchContact.observedAt;
         }

         this.searchContact = null;
         this.arriveUntil = this.blockedUntil = 0L;
         this.searchPoint = 0;
         this.search.interrupt();
         this.phase = CombatTactics.Phase.ALERT;
         this.movementOwner = "watch";
      }

      public void reset() {
         this.search.reset();
         this.locomotion.reset();
         this.flank.reset();
         this.recovery.reset();
         this.survival.reset();
         this.pressure.reset();
         this.area.reset();
         this.fire.cancel();
         this.position.reset();
         this.opportunity.reset();
         this.action = CombatTactics.Action.WAIT;
         this.actionReason = this.transitionReason = "idle";
         this.actionAt = this.laneBlockedAt = this.openingAt = 0L;
         this.advanceReason = "not_evaluated";
         this.advanceEvaluatedAt = 0L;
         this.pendingActor = null;
         this.aimWeapon = null;
         this.team.reset();
         this.contacts.clear();
         this.selected = this.searchContact = null;
         this.withdrawalThreat = null;
         this.withdrawalAt = 0L;
         this.withdrawalStopped = false;
         this.phase = CombatTactics.Phase.IDLE;
         this.objective = CombatTactics.Objective.ENGAGE_LOCAL;
         this.searchMode = CombatTactics.SearchMode.HOLD;
         this.movementOwner = "none";
         this.fireReason = "idle";
         this.fireBlock = "idle";
         this.routeCancellation = "";
         this.nativeSuspended = false;
         this.anchored = false;
         this.searchStartedAt = this.searchDeadline = this.arriveUntil = this.progressAt = 0L;
         this.searchEvidenceAt = this.blockedUntil = 0L;
         this.searchPoint = this.visibilityChecks = this.humanCursor = 0;
      }

      public void choose(CombatTactics.Action var1, String var2, long var3) {
         if (this.action != var1 || !this.actionReason.equals(var2)) {
            this.transitionReason = this.action + "/" + this.actionReason + " -> " + var1 + "/" + var2;
            this.actionAt = var3;
         }

         this.action = var1;
         this.actionReason = var2;
      }
   }

   public static enum Objective {
      HOLD,
      PROTECT,
      ENGAGE_LOCAL,
      PURSUE;
   }

   public static enum Phase {
      IDLE,
      OBSERVING,
      ENGAGING,
      WEAPON_RECOVERY,
      SEARCHING,
      ALERT,
      DISENGAGING;
   }

   public static enum SearchMode {
      HOLD,
      LOCAL,
      PURSUE;
   }
}
