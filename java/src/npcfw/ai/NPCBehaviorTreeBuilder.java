package npcfw.ai;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.bt.ConditionNode;
import npcfw.ai.bt.SelectorNode;
import npcfw.ai.bt.SequenceNode;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatMath;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.RangedFlanking;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.TargetSelector;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.ai.combat.WeaponRecovery;
import npcfw.ai.combat.WeaponSelector;
import npcfw.ai.combat.nodes.MeleeCombatNode;
import npcfw.ai.combat.nodes.RangedCombatNode;
import npcfw.ai.combat.nodes.ThreatInvestigateNode;
import npcfw.ai.leaves.ExitVehicleLeaf;
import npcfw.ai.leaves.FollowLeaf;
import npcfw.ai.leaves.GuardLeaf;
import npcfw.ai.leaves.IdleLeaf;
import npcfw.ai.leaves.StayLeaf;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.nav.NavGrid;
import npcfw.safehouse.guard.GuardCombatCoordinator;
import npcfw.utils.NPCMovementUtil;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.IsoPlayer;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;

public class NPCBehaviorTreeBuilder {
   private static final float LEADER_RELOCATING_SPEED = 2.5F;
   private static final float SELF_DEFENSE_RANGE = 1.6F;

   public static void buildAndAssign(IsoPlayer var0) {
   }

   public static BehaviorNode buildTree() {
      SelectorNode var0 = new SelectorNode("Root");
      var0.addChild(buildCombatBranch());
      var0.addChild(new ConditionNode("PassiveSelfDefense", RangedCombatNode::defendPassive));
      var0.addChild(buildOrdersBranch());
      var0.addChild(new IdleLeaf());
      return var0;
   }

   private static BehaviorNode buildCombatBranch() {
      SequenceNode var0 = new SequenceNode("Combat");
      var0.addChild(
         new ConditionNode(
            "HasThreat?",
            (var0x, var1x) -> {
               if (var1x.getOrder() == Blackboard.OrderType.EXIT_VEHICLE || var1x.getVehicleTarget() != null) {
                  WeaponRecovery.clear(var0x, var1x);
                  var1x.set("inCombat", false);
                  return false;
               } else if (var0x.getVehicle() != null) {
                  WeaponRecovery.clear(var0x, var1x);
                  var1x.set("inCombat", false);
                  NPCMovementUtil.stopMovement(var0x, false);
                  NPCMovementUtil.exitCombatStance(var0x);
                  AIBrainPlayerControlVars var26 = NPCMovementUtil.getVars(var0x);
                  if (var26 != null) {
                     var26.melee = false;
                     var26.initiateAttack = false;
                     var26.running = false;
                     var26.aiming = false;
                     var26.strafeX = 0.0F;
                     var26.strafeY = 0.0F;
                  }

                  var0x.setAttackStarted(false);
                  var0x.setDoShove(false);
                  return false;
               } else {
                  if (var1x.getBool("targetScan.fresh", false)) {
                     var1x.remove("targetScan.fresh");
                  } else {
                     TargetSelector.update(var0x, var1x);
                     CombatTactics.update(var0x, var1x);
                  }

                  boolean var2x = var1x.has("bestTarget");
                  if (CombatTactics.get(var1x).flank.stage == RangedFlanking.Stage.EXITING) {
                     var1x.set("inCombat", true);
                     return true;
                  } else {
                     boolean var3 = var2x
                        || ThreatAwareness.hasActiveMemory(var1x)
                        || CombatTactics.hasSearch(var1x)
                        || CombatTactics.hasAlert(var1x)
                        || CombatTactics.hasResponse(var1x)
                        || RangedPositioning.hasAction(var1x);
                     boolean var4 = NPCDirectOrderController.directedTarget(var0x) != null;
                     String var5 = CombatStance.effective(var0x, var1x);
                     if ("passive".equals(var5)) {
                        var3 = false;
                     }

                     if (var3 && !var4 && var1x.getClassification() == NPCClassification.COMPANION) {
                        IsoMovingObject var6 = var1x.getFollowTarget();
                        if (var6 != null && !CombatMath.isLocalZombieMelee(var0x, var1x.getMovingObject("bestTarget"))) {
                           IsoMovingObject var7 = var1x.getMovingObject("bestTarget");
                           long var8 = System.currentTimeMillis();
                           float var10 = var1x.getFloat("leader.lastX", Float.NaN);
                           float var11 = var1x.getFloat("leader.lastY", Float.NaN);
                           long var12 = var1x.getLong("leader.lastTime", 0L);
                           float var14 = 0.0F;
                           if (!Float.isNaN(var10) && var12 != 0L && var8 > var12) {
                              float var15 = var6.getX() - var10;
                              float var16 = var6.getY() - var11;
                              float var17 = (float)Math.sqrt(var15 * var15 + var16 * var16);
                              var14 = var17 / ((float)(var8 - var12) / 1000.0F);
                           }

                           var1x.set("leader.lastX", var6.getX());
                           var1x.set("leader.lastY", var6.getY());
                           var1x.set("leader.lastTime", var8);
                           boolean var31 = var14 > 2.5F;
                           if (var7 != null) {
                              float var33 = var7.getX() - var6.getX();
                              float var36 = var7.getY() - var6.getY();
                              float var38 = (float)Math.sqrt(var33 * var33 + var36 * var36);
                              boolean var40 = var0x.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0x.getPrimaryHandItem()).isRanged();
                              float var42 = CombatStance.engagementRange(var5, var0x);
                              if (var38 > var42) {
                                 var3 = false;
                              }

                              if (var3 && var31) {
                                 float var43 = var7.getX() - var0x.getX();
                                 float var44 = var7.getY() - var0x.getY();
                                 float var45 = (float)Math.sqrt(var43 * var43 + var44 * var44);
                                 boolean var46 = var0x.isPerformingAttackAnimation() || var0x.isPerformingShoveAnimation();
                                 if (var45 > 1.6F && !var46) {
                                    var3 = false;
                                 }
                              }

                              if (var3 && CombatMath.holdFormationInsteadOfChasing(var0x, var6, var7, var40)) {
                                 var3 = false;
                              }
                           } else {
                              ThreatAwareness.MemoryPoint var32 = ThreatAwareness.bestActiveMemory(var1x);
                              if ((var32 == null || !var32.isFinite())
                                 && !CombatTactics.hasSearch(var1x)
                                 && !CombatTactics.hasAlert(var1x)
                                 && !CombatTactics.hasResponse(var1x)
                                 && !RangedPositioning.hasAction(var1x)) {
                                 var3 = false;
                              } else if (var32 != null && var32.isFinite()) {
                                 if (NavGrid.levelOf(var32.z) != NavGrid.levelOf(var6)) {
                                    var3 = false;
                                 }

                                 float var35 = var32.x;
                                 float var18 = var32.y;
                                 float var19 = var35 - var6.getX();
                                 float var20 = var18 - var6.getY();
                                 float var21 = (float)Math.sqrt(var19 * var19 + var20 * var20);
                                 if (var21 > CombatStance.memoryRange(var5)) {
                                    var3 = false;
                                 }

                                 if (var3 && var31) {
                                    float var22 = var35 - var0x.getX();
                                    float var23 = var18 - var0x.getY();
                                    float var24 = (float)Math.sqrt(var22 * var22 + var23 * var23);
                                    boolean var25 = var0x.isPerformingAttackAnimation() || var0x.isPerformingShoveAnimation();
                                    if (var24 > 1.6F && !var25) {
                                       var3 = false;
                                    }
                                 }
                              }
                           }

                           float var34 = var0x.getX() - var6.getX();
                           float var37 = var0x.getY() - var6.getY();
                           float var39 = (float)Math.sqrt(var34 * var34 + var37 * var37);
                           if (var39 > 5.5F) {
                              var3 = false;
                           }

                           if (CQBMode.appliesTo(var0x, var1x)) {
                              if (var2x && var7 != null) {
                                 var3 = var3 && !CQBMode.shouldYieldCombat(var0x, var1x, var7);
                              } else {
                                 CombatTactics.Context var41 = CombatTactics.peek(var1x);
                                 var3 = var3
                                    && !var31
                                    && (!CQBMode.needsCombatReturn(var0x, var1x) || WeaponRecovery.active(var1x) || var41.pressure.blocksExposure(var0x, var8))
                                    && (
                                       CombatTactics.hasResponse(var1x)
                                          || (CombatTactics.hasSearch(var1x) || CombatTactics.hasAlert(var1x))
                                             && var41.searchMode == CombatTactics.SearchMode.HOLD
                                    );
                              }
                           }
                        }
                     }

                     var3 = GuardCombatCoordinator.filterThreat(var0x, var1x, var3);
                     var1x.set("inCombat", var3);
                     if (!var3 && !WeaponRecovery.active(var1x)) {
                        WeaponRecovery.clear(var0x, var1x);
                     }

                     if (var2x && var3) {
                        WeaponSelector.enforceROE(var0x, var1x);
                     }

                     boolean var28 = MeleeCombatNode.isAttackPending(var1x, System.currentTimeMillis());
                     boolean var29 = RangedCombatNode.isFirePending(var1x);
                     AIBrainPlayerControlVars var30 = NPCMovementUtil.getVars(var0x);
                     if (var30 != null && !var0x.isPerformingAttackAnimation() && !var0x.isPerformingShoveAnimation() && !var28 && !var29) {
                        var30.melee = false;
                        var30.initiateAttack = false;
                     }

                     if (!var0x.isPerformingAttackAnimation() && !var28 && !var29) {
                        var0x.setAttackStarted(false);
                     }

                     if (!var0x.isPerformingShoveAnimation() && !var28) {
                        var0x.setDoShove(false);
                     }

                     return var3;
                  }
               }
            }
         )
      );
      SelectorNode var1 = new SelectorNode("WeaponPath");
      SequenceNode var2 = new SequenceNode("RangedSeq");
      var2.addChild(new ConditionNode("HasRanged?", (var0x, var1x) -> {
         InventoryItem var2x = var0x.getPrimaryHandItem();
         return WeaponRecovery.active(var1x) || RangedFlanking.active(var1x) || var2x instanceof HandWeapon && ((HandWeapon)var2x).isRanged();
      }));
      var2.addChild(new RangedCombatNode());
      var1.addChild(var2);
      var1.addChild(new MeleeCombatNode());
      var1.addChild(new ThreatInvestigateNode());
      var0.addChild(var1);
      return var0;
   }

   private static BehaviorNode buildOrdersBranch() {
      SelectorNode var0 = new SelectorNode("OrdersGoals");
      SequenceNode var1 = new SequenceNode("CompanionOrders");
      var1.addChild(
         new ConditionNode(
            "HasRosterOrder?",
            (var0x, var1x) -> (var1x.getClassification() == NPCClassification.COMPANION || var1x.getClassification() == NPCClassification.FACTION)
               && var1x.getOrder() != Blackboard.OrderType.NONE
         )
      );
      SelectorNode var2 = new SelectorNode("OrderRouter");
      SequenceNode var3 = new SequenceNode("ExitVehicleOrder");
      var3.addChild(new ConditionNode("OrderIsExitVehicle?", (var0x, var1x) -> var1x.getOrder() == Blackboard.OrderType.EXIT_VEHICLE));
      var3.addChild(new ExitVehicleLeaf());
      var2.addChild(var3);
      SequenceNode var4 = new SequenceNode("FollowOrder");
      var4.addChild(
         new ConditionNode(
            "OrderIsFollow?", (var0x, var1x) -> var1x.getClassification() == NPCClassification.COMPANION && var1x.getOrder() == Blackboard.OrderType.FOLLOW
         )
      );
      var4.addChild(new FollowLeaf());
      var2.addChild(var4);
      SequenceNode var5 = new SequenceNode("GuardOrder");
      var5.addChild(new ConditionNode("OrderIsGuard?", (var0x, var1x) -> var1x.getOrder() == Blackboard.OrderType.GUARD));
      var5.addChild(new GuardLeaf());
      var2.addChild(var5);
      SequenceNode var6 = new SequenceNode("StayOrder");
      var6.addChild(new ConditionNode("OrderIsStay?", (var0x, var1x) -> var1x.getOrder() == Blackboard.OrderType.STAY));
      var6.addChild(new StayLeaf());
      var2.addChild(var6);
      var1.addChild(var2);
      var0.addChild(var1);
      SequenceNode var7 = new SequenceNode("IndependentGoal");
      var7.addChild(new ConditionNode("IsIndependent?", (var0x, var1x) -> var1x.getClassification() == NPCClassification.INDEPENDENT));
      var7.addChild(new IdleLeaf());
      var0.addChild(var7);
      return var0;
   }
}
