package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.core.PartyLinkManager;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseThreatAlert;
import npcfw.vehicle.PapaChadVehicleCompatibility;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.characters.Stats;
import zombie.characters.Moodles.Moodles;
import zombie.core.textures.ColorInfo;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.LosUtil;
import zombie.iso.LosUtil.TestResults;
import zombie.iso.weather.ClimateManager;
import zombie.scripting.objects.CharacterTrait;
import zombie.scripting.objects.MoodleType;
import zombie.vehicles.BaseVehicle;

public final class TargetSelector {
   public static final float VISUAL_RANGE = 30.0F;
   public static final float CLOSE_THREAT_RANGE = 2.0F;
   private static final float CLOSE_THREAT_RANGE_SQ = 4.0F;
   private static final float BITE_COMMIT_RANGE = 1.3F;
   private static final float BITE_COMMIT_RANGE_SQ = 1.6899998F;
   private static final float STANDING_OVERRIDE_RANGE = 1.75F;
   private static final float STANDING_OVERRIDE_RANGE_SQ = 3.0625F;
   private static final long TARGET_COMMIT_MS = 650L;
   private static final long RANGED_TARGET_COMMIT_MS = 1100L;
   private static final double TARGET_SWITCH_MARGIN = 4.0;
   private static final double MELEE_CLAIM_PENALTY = 1000.0;
   private static final double KILLABLE_STAGGER_BONUS = 30.0;
   private static final double KILLABLE_ISOLATED_BONUS = 18.0;
   private static final double KILLABLE_CLOSE_BONUS = 12.0;
   private static final float KILLABLE_CLOSE_DIST = 1.6F;
   private static final float ISOLATION_RADIUS = 2.5F;
   private static final float ISOLATION_RADIUS_SQ = 6.25F;
   private static final long MELEE_CLAIM_MS = 900L;
   private static final long RANGED_CLAIM_MS = 1200L;
   private static final long RANGED_BLOCKED_RETRY_MS = 650L;
   private static final long MELEE_BLOCKED_RETRY_MS = 1600L;
   private static final String BB_TARGET_COMMIT_UNTIL = "combat.targetCommitUntil";
   private static final String BB_BLOCKED_MELEE_TARGETS = "combat.blockedMeleeTargets";
   private static final String BB_BLOCKED_RANGED_TARGETS = "combat.blockedRangedTargets";
   private static final String BB_ZOMBIE_CANDIDATES = "targetScan.zombieCandidates";
   private static final String BB_MOB_NEAR = "targetScan.mobNear";
   private static final String BB_NEXT_SCAN_AT = "targetScan.nextAt";
   private static final long TARGET_SCAN_BASE_MS = 80L;
   private static final long TARGET_SCAN_STAGGER_MS = 10L;
   private static final float NPC_SIGHT_RANGE_SQ = 100.0F;
   private static final long NPC_SIGHT_INTERVAL_MS = 250L;
   private static final int NPC_SIGHT_BATCH_SIZE = 12;
   private static final String BB_NPC_SIGHT_NEXT_AT = "targetScan.npcSightNextAt";
   private static final String BB_NPC_SIGHT_CURSOR = "targetScan.npcSightCursor";
   private static final String BB_NPC_SIGHT_CANDIDATES = "targetScan.npcSightCandidates";
   public static final String BB_MELEE_ROLE = "melee.coordinationRole";
   public static final String MELEE_PRIMARY = "primary";
   public static final String MELEE_SUPPORT = "support";
   public static final String MELEE_RESERVE = "reserve";
   private static final Map<IsoMovingObject, TargetSelector.MeleeClaim> MELEE_CLAIMS = new WeakHashMap<>();
   private static final Map<IsoMovingObject, Map<String, TargetSelector.RangedClaim>> RANGED_CLAIMS = new WeakHashMap<>();

   private TargetSelector() {
   }

   public static boolean shouldRefreshTargets(long var0, long var2) {
      return var2 <= 0L || var0 >= var2;
   }

   public static long targetScanIntervalMillis(int var0) {
      return 80L + Math.floorMod(var0, 4) * 10L;
   }

   public static int nearbyZombiePriority(boolean var0, boolean var1) {
      if (var0) {
         return 2;
      } else {
         return var1 ? 1 : 0;
      }
   }

   public static void update(IsoPlayer var0, Blackboard var1) {
      IsoCell var2 = var0.getCell();
      if (var2 == null) {
         clearCombatSelection(var1);
      } else {
         String var3 = CombatStance.effective(var0, var1);
         boolean var4 = var0 instanceof IsoNPC && NPCManager.isActivePartyMember((IsoNPC)var0) || NPCPossession.isAIControlledOriginal(var0);
         long var5 = System.currentTimeMillis();
         CombatTeamwork.update(var0, var1, var5);
         ArrayList<IsoZombie> var7 = var2.getZombieList();
         boolean var8 = var0 instanceof IsoNPC && !((IsoNPC)var0).isPossessed() && var5 >= var1.getLong("targetScan.npcSightNextAt", 0L);
         if ("passive".equals(var3)) {
            if (shouldRefreshTargets(var5, var1.getLong("targetScan.nextAt", 0L))) {
               clearCombatSelection(var1);
               var1.set("targetScan.nextAt", var5 + targetScanIntervalMillis(System.identityHashCode(var0)));
               ArrayList var69 = reuseList(var1, "dangerousTargets");

               for (IsoZombie var72 : var7) {
                  float var73 = distanceSq(var0, var72);
                  if (!(var73 > 7.8399997F)
                     && NavGrid.levelOf(var0) == NavGrid.levelOf(var72)
                     && CombatTargetState.isCombatAttackable(var72)
                     && (CombatTargetState.isStandingShoveTarget(var72) || var72.isCrawling())
                     && (var72.getTarget() == var0 || !(var73 > 4.0F))
                     && canObserve(var0, var1, var72)) {
                     var69.add(var72);
                  }
               }

               var1.set("enemyCount", var69.size());
               if (var8) {
                  var1.set("targetScan.npcSightNextAt", var5 + 250L);
                  ArrayList var71 = reuseList(var1, "targetScan.npcSightCandidates");
                  collectNpcSightCandidates(var0, var7, var71);
                  spotNpcForZombies(var0, var1, var2, var71);
               }
            }
         } else if (shouldRefreshTargets(var5, var1.getLong("targetScan.nextAt", 0L))) {
            int var9 = var0 instanceof IsoNPC && ((IsoNPC)var0).getNPCId() != null ? ((IsoNPC)var0).getNPCId().hashCode() : System.identityHashCode(var0);
            var1.set("targetScan.nextAt", var5 + targetScanIntervalMillis(var9));
            ArrayList var10 = null;
            if (var8) {
               var1.set("targetScan.npcSightNextAt", var5 + 250L);
               var10 = reuseList(var1, "targetScan.npcSightCandidates");
            }

            boolean var11 = "aggressive".equals(var3);
            boolean var12 = CQBMode.appliesTo(var0, var1);
            InventoryItem var13 = var0.getPrimaryHandItem();
            boolean var14 = PapaChadVehicleCompatibility.isActiveGunner(var0);
            boolean var15 = !var14 && (!(var13 instanceof HandWeapon) || !((HandWeapon)var13).isRanged());
            boolean var16 = !var15;
            float var17 = 30.0F;
            float var18 = var14 ? PapaChadVehicleCompatibility.targetRange(var0, var17) : var17;
            float var19 = var18 * var18;
            IsoMovingObject var20 = var1.getMovingObject("bestTarget");
            float var21 = var0.getX();
            float var22 = var0.getY();
            float var23 = var0.getZ();
            int var24 = (int)var21;
            int var25 = (int)var22;
            int var26 = NavGrid.levelOf(var0);
            ArrayList var27 = reuseList(var1, "targetScan.zombieCandidates");
            ArrayList var28 = reuseList(var1, "dangerousTargets");
            IsoMovingObject var29 = null;
            IsoMovingObject var30 = null;
            float var31 = Float.MAX_VALUE;
            int var32 = 0;
            double var33 = Double.NEGATIVE_INFINITY;
            double var35 = Double.NEGATIVE_INFINITY;
            double var37 = Double.NEGATIVE_INFINITY;
            boolean var39 = false;
            ArrayList var40 = reuseList(var1, "targetScan.mobNear");
            int var41 = (int)Math.ceil(2.0);

            for (int var42 = var24 - var41; var42 <= var24 + var41; var42++) {
               for (int var43 = var25 - var41; var43 <= var25 + var41; var43++) {
                  IsoGridSquare var44 = var2.getGridSquare(var42, var43, var26);
                  if (var44 != null) {
                     for (IsoMovingObject var46 : var44.getMovingObjects()) {
                        if (var46 instanceof IsoZombie) {
                           IsoZombie var47 = (IsoZombie)var46;
                           if (CombatTargetState.isCombatAttackable(var47)) {
                              float var48 = var21 - var47.getX();
                              float var49 = var22 - var47.getY();
                              if (var48 * var48 + var49 * var49 <= 4.0F) {
                                 var40.add(var47);
                              }
                           }
                        }
                     }
                  }
               }
            }

            IsoMovingObject var74 = NPCDirectOrderController.directedTarget(var0);

            for (IsoZombie var77 : var7) {
               if (CombatTargetState.isCombatAttackable(var77) && isVerticalTargetAllowed(var16, var23, var77.getZ())) {
                  float var79 = var21 - var77.getX();
                  float var82 = var22 - var77.getY();
                  float var85 = var79 * var79 + var82 * var82;
                  if (var10 != null && var85 <= 100.0F && Math.abs(var23 - var77.getZ()) < 0.5F) {
                     var10.add(var77);
                  }

                  if (!(var85 > var19)) {
                     boolean var89 = var12 ? isAggroedToCQBGroup(var0, var1, var77) : isAggroedToParty(var0, var77);
                     boolean var93 = var12 && CQBMode.isCloseThreatToGroup(var0, var1, var77);
                     boolean var50 = var77 == var74;
                     boolean var51 = var77 == var20 && CombatMath.isLocalZombieMelee(var0, var77);
                     if (var12
                        ? var50 || var51 || CQBMode.allowsZombie(var0, var1, var77, var89)
                        : var50 || var51 || CombatStance.allowsTarget(var3, var89, CombatTargetState.isActivelyAttacking(var77, var0), var85)) {
                        if (var15 && NavGrid.hasFenceBetween(var0, var77)) {
                           if (var1.get("zombieAwareness.target") == var77) {
                              ZombieThreatAwareness.clear(var1);
                           }
                        } else {
                           var27.add(var77);
                           float var52 = (float)Math.sqrt(var85);
                           if (isVisibleThreat(var0, var1, var77, var2, var24, var25, var26, var85)) {
                              var28.add(var77);
                              if (!insidePlayerBase(var0) && !insidePlayerBase(var77) && seenThroughWindow(var0, var2, var24, var25, var26, var77)) {
                                 var28.remove(var77);
                                 var27.remove(var77);
                                 if (var1.get("zombieAwareness.target") == var77) {
                                    ZombieThreatAwareness.clear(var1);
                                 }
                              } else {
                                 if (var85 <= 36.0F) {
                                    CombatTactics.get(var1).see(var0, var77, var77.getX(), var77.getY(), var77.getZ(), var5);
                                 }

                                 if (var11) {
                                    primeZombieAggro(var0, var77);
                                 }

                                 IsoPlayer var53 = threatenedGroupMember(var0, var1, var77);
                                 float var54 = distanceSq(var77, var53);
                                 boolean var55 = var53 != null && CombatTargetState.isActivelyAttacking(var77, var53);
                                 boolean var56 = var55 || var54 <= 1.6899998F;
                                 boolean var57 = isImmediateSelfThreat(var0, var77, var85);
                                 if (!var12 && shouldSkipBlockedTarget(var0, var1, var77, var5, var15, var57, var56)) {
                                    var28.remove(var77);
                                    var27.remove(var77);
                                 } else {
                                    double var58 = var18 - var52;
                                    if (var12) {
                                       var58 += CQBMode.targetScoreBonus(var0, var1, var77, var93);
                                    }

                                    var58 += groupThreatPriorityBonus(var1, var77, var53, var54, var55);
                                    boolean var60 = CombatTargetState.isGroundAttackable(var77);
                                    boolean var61 = CombatTargetState.isStandingShoveTarget(var77);
                                    boolean var62 = var77.isCrawling() || var77.isBecomeCrawler();
                                    int var63 = var85 <= 4.0F ? nearbyZombiePriority(var61, var62) : 0;
                                    if (var63 == 0 && var61 && (var85 <= 3.0625F || var56)) {
                                       boolean var64 = false;
                                       boolean var65 = false;

                                       try {
                                          var64 = var77.getTarget() == var0;
                                       } catch (Exception var68) {
                                       }

                                       try {
                                          var65 = var77.isZombieAttacking(var0);
                                       } catch (Exception var67) {
                                       }

                                       if (var64 || var65 || var85 <= 1.6899998F || var56) {
                                          var63 = 2;
                                       }
                                    } else if (var63 == 0 && var62 && isImmediateSelfThreat(var0, var77, var85)) {
                                       var63 = 1;
                                    }

                                    if (var15 && (var61 || var62)) {
                                       if (var57) {
                                          var63 = Math.max(var63, 4);
                                       } else if (var61 && (var85 <= 4.0F || var85 <= 9.0F && var77.getTarget() == var0)) {
                                          var63 = Math.max(var63, 3);
                                       }
                                    }

                                    float var118 = var63 >= 3 ? var85 : Math.min(var85, var54);
                                    if (var63 > var32 || var63 == var32 && var63 > 0 && var118 < var31) {
                                       var32 = var63;
                                       var31 = var118;
                                       var30 = var77;
                                    }

                                    if (var60) {
                                       if (var52 < 0.8F) {
                                          var58 *= 2.0;
                                       } else if (!isImmediateSelfThreat(var0, var77, var85)) {
                                          var58 *= 0.3;
                                       }
                                    } else if (var61) {
                                       if (var52 < 2.0F) {
                                          var58 *= 4.0;
                                       }

                                       if (var77.speedType >= 1) {
                                          var58 *= 1.5;
                                       }
                                    } else {
                                       var58 *= 0.5;
                                    }

                                    if (var77.getTarget() == var0) {
                                       var58 *= 2.0;
                                    }

                                    if (var40.size() >= 2) {
                                       if (CombatTargetState.isTemporarilyVulnerable(var77)) {
                                          var58 += 30.0;
                                       }

                                       if (var52 < 1.6F) {
                                          var58 += 12.0;
                                       }

                                       if (countNearbyDangerous(var40, var77) == 0) {
                                          var58 += 18.0;
                                       }
                                    }

                                    var58 += meleeClaimAdjustment(var0, var1, var77, var57, var5);
                                    var58 += rangedClaimAdjustment(var0, var1, var77, var56, var5);
                                    if (var77 == var30) {
                                       var33 = var58;
                                    }

                                    if (var77 == var20) {
                                       var37 = var58;
                                       var39 = true;
                                    }

                                    if (var58 > var35) {
                                       var35 = var58;
                                       var29 = var77;
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }

            if (var10 != null) {
               spotNpcForZombies(var0, var1, var2, var10);
            }

            ArrayList var76 = reuseList(var1, "hostileSurvivors");
            ArrayList var78 = reuseList(var1, "combat.humanCandidates");

            for (IsoMovingObject var83 : var2.getObjectList()) {
               if (var83 instanceof IsoPlayer && var83 != var0) {
                  IsoPlayer var86 = (IsoPlayer)var83;
                  if (CombatTargetState.isCombatAttackable(var86)
                     && NPCFactionRelations.isHostile(var0, var86)
                     && isVerticalTargetAllowed(var16, var23, var86.getZ())) {
                     float var90 = var21 - var86.getX();
                     float var94 = var22 - var86.getY();
                     float var97 = var90 * var90 + var94 * var94;
                     if (!(var97 > var19)) {
                        var78.add(var86);
                     }
                  }
               }
            }

            ArrayList<IsoPlayer> var81 = reuseList(var1, "combat.humanBatch");
            selectHumanSightBatch(var1, var78, var81, var20, var74);
            CombatTactics.Context var84 = CombatTactics.get(var1);
            var84.visibilityChecks = 0;

            for (IsoPlayer var91 : var81) {
               float var95 = var21 - var91.getX();
               float var98 = var22 - var91.getY();
               float var101 = var95 * var95 + var98 * var98;
               var84.visibilityChecks++;
               if (!isVisibleHostileSurvivor(var0, var1, var91, var2, var24, var25, var26, var101)) {
                  var84.forgetVisibility(var91);
               } else {
                  var84.see(var0, var91, var91.getX(), var91.getY(), var91.getZ(), var5);
                  boolean var103 = var12 ? isTargetingCQBGroup(var0, var1, var91) : isTargetingParty(var0, var91);
                  boolean var104 = var12 && CQBMode.isCloseThreatToGroup(var0, var1, var91);
                  boolean var105 = var91 == var74;
                  if (var12
                     ? var105 || CQBMode.allowsHostileHuman(var0, var1, var101)
                     : var105 || var4 || CombatStance.allowsTarget(var3, var103, CombatTargetState.isActivelyAttacking(var91, var0), var101)) {
                     var76.add(var91);
                     IsoPlayer var106 = threatenedGroupMember(var0, var1, var91);
                     float var107 = distanceSq(var91, var106);
                     boolean var108 = var106 != null && CombatTargetState.isActivelyAttacking(var91, var106);
                     boolean var112 = var108 || var107 <= 1.6899998F;
                     boolean var59 = isImmediateSelfThreat(var0, var91, var101);
                     if (!var12 && shouldSkipBlockedTarget(var0, var1, var91, var5, var15, var59, var112)) {
                        var76.remove(var91);
                     } else {
                        float var113 = (float)Math.sqrt(var101);
                        double var114 = var18 - var113;
                        if (var12) {
                           var114 += CQBMode.targetScoreBonus(var0, var1, var91, var104);
                        }

                        var114 += groupThreatPriorityBonus(var1, var91, var106, var107, var108);
                        if (var101 <= 4.0F) {
                           var114 *= 2.0;
                        }

                        var114 += meleeClaimAdjustment(var0, var1, var91, var59, var5);
                        var114 += rangedClaimAdjustment(var0, var1, var91, var112, var5);
                        if ((var59 || var112) && (var32 < 3 || var59) && Math.min(var101, var107) < var31) {
                           var31 = Math.min(var101, var107);
                           var30 = var91;
                           var33 = var114;
                        }

                        if (var91 == var20) {
                           var37 = var114;
                           var39 = true;
                        }

                        if (var114 > var35) {
                           var35 = var114;
                           var29 = var91;
                        }
                     }
                  }
               }
            }

            if (var74 != null && (var28.contains(var74) || var76.contains(var74))) {
               var29 = var74;
               var35 = Double.POSITIVE_INFINITY;
            }

            if (var30 != null) {
               var29 = var30;
               var35 = var33;
            }

            float var88 = var14 ? PapaChadVehicleCompatibility.loadedExplosionRadius(var0) : 0.0F;
            IsoZombie var92 = var88 > 0.0F ? bestExplosiveTarget(var0, var28, var20, var88) : null;
            if (var92 != null) {
               var29 = var92;
               var35 = Double.POSITIVE_INFINITY;
            } else if (var88 > 0.0F && var29 != null && !PapaChadVehicleCompatibility.isBlastSafe(var0, (IsoMovingObject)var29, var88)) {
               var29 = null;
               var35 = Double.NEGATIVE_INFINITY;
            }

            boolean var96 = var29 != var20
               && (var74 != null && var29 == var74 || var30 != null && var29 == var30 || var92 != null && var29 == var92 || var88 > 0.0F && var29 == null);
            if (!var12 && var29 != var20 && shouldKeepCommittedTarget(var39, var96, var5, var1.getLong("combat.targetCommitUntil", 0L), var37, var35)) {
               var29 = var20;
            }

            var1.set("dangerousTargets", var28);
            var1.set("hostileSurvivors", var76);
            var1.set("enemyCount", var28.size() + var76.size());
            if (var15
               && !var96
               && StaggerPressure.update(var0, var1, var20, var28, var5)
               && meleeClaimAdjustment(var0, var1, var20, isImmediateSelfThreat(var0, var20, distanceSq(var0, var20)), var5) > -1000.0) {
               var29 = var20;
            }

            if (var12 && var29 != null && !CQBMode.isAssignedResponder(var0, var1, (IsoMovingObject)var29)) {
               var29 = null;
            }

            if (var29 != null) {
               if (var29 != var20) {
                  var1.set("combat.targetCommitUntil", var5 + (var16 ? 1100L : 650L));
               } else if (!var1.has("combat.targetCommitUntil")) {
                  var1.set("combat.targetCommitUntil", var5 + (var16 ? 1100L : 650L));
               }

               var1.set("bestTarget", var29);
               var84.see(var0, (IsoMovingObject)var29, var29.getX(), var29.getY(), var29.getZ(), var5);
               var84.selected = var84.contact((IsoMovingObject)var29);
               if (var12) {
                  boolean var99 = CQBMode.isCloseThreatToGroup(var0, var1, (IsoMovingObject)var29);
                  CQBMode.claimTarget(var0, var1, (IsoMovingObject)var29, var99);
                  releaseMeleeClaims(var0, null, var5);
                  releaseRangedClaims(var0, null, var5);
                  clearMeleeRole(var1);
               } else if (var16) {
                  assignRangedClaim(var0, var1, (IsoMovingObject)var29, var5);
                  releaseMeleeClaims(var0, null, var5);
                  clearMeleeRole(var1);
               } else {
                  releaseRangedClaims(var0, null, var5);
                  assignMeleeRole(
                     var0, var1, (IsoMovingObject)var29, isImmediateSelfThreat(var0, (IsoMovingObject)var29, distanceSq(var0, (IsoMovingObject)var29)), var5
                  );
               }
            } else {
               var1.remove("bestTarget");
               var1.remove("combat.targetCommitUntil");
               releaseMeleeClaims(var0, null, var5);
               releaseRangedClaims(var0, null, var5);
               clearMeleeRole(var1);
            }

            if (var20 != null && var20 != var29) {
               var84.forgetVisibility(var20);
            }

            ThreatAwareness.update(var0, var1, var2, var27, var28, var76, (IsoMovingObject)var29);
            CombatTeamwork.report(var0, var1, (IsoMovingObject)var29, var5);
            int var100 = var28.size() + var76.size();
            if (var0 instanceof IsoNPC) {
               SafehouseThreatAlert.report((IsoNPC)var0, (IsoMovingObject)var29, var100);
            }

            boolean var102 = var20 instanceof IsoZombie && var27.contains(var20) && lineOccluded(var0, var20, var2);
            reportGeneralThreatDialogue(var0, var1, var20, (IsoMovingObject)var29, var100, var102);
            if (var12) {
               CQBMode.reportThreatDialogue(var0, var1, var20, (IsoMovingObject)var29, var100, var102);
            }
         }
      }
   }

   private static void reportGeneralThreatDialogue(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, IsoMovingObject var3, int var4, boolean var5) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var6 = (IsoNPC)var0;
         IsoMovingObject var7 = var1.getFollowTarget();
         int var8 = var1.getInt("gibberishThreatCount", 0);
         var1.set("gibberishThreatCount", var4);
         if (var3 != null && var4 >= 4 && var8 < 4) {
            GibberishBridge.emit(var6, "combat.horde", var7, var3, var4, "");
         } else if (var3 != null && var4 >= 2 && var8 < 2) {
            GibberishBridge.emit(var6, "Danger|Multiple zombies spotted", var7, var3, var4, "");
         } else if (var3 != null && var4 == 1 && var8 == 0) {
            GibberishBridge.emit(var6, "Danger|Single zombie spotted", var7, var3, 1, "");
         }

         if (var3 == null) {
            var1.remove("gibberishCloseThreat");
            var1.remove("gibberishLeaderDanger");
            var1.remove("gibberishThreatInsideBase");
            if (var2 != null && var8 > 0 && var4 == 0) {
               boolean var15 = var2 instanceof IsoZombie && ((IsoZombie)var2).isDead();
               if (var15 || var5) {
                  GibberishBridge.emit(var6, var15 ? "Danger|Threat area cleared" : "Danger|Lost line of sight to a threat", var7, var2, 0, "");
               }
            }
         } else {
            float var9 = var3.getX() - var6.getX();
            float var10 = var3.getY() - var6.getY();
            boolean var11 = var9 * var9 + var10 * var10 <= 4.0F;
            if (var11 && !var1.getBool("gibberishCloseThreat", false)) {
               GibberishBridge.emit(var6, "Danger|Zombie is too close", var7, var3, var4, "");
            }

            var1.set("gibberishCloseThreat", var11);
            if (var7 instanceof IsoPlayer) {
               float var12 = var3.getX() - var7.getX();
               float var13 = var3.getY() - var7.getY();
               boolean var14 = var12 * var12 + var13 * var13 <= 1.6899998F;
               if (var14 && !var1.getBool("gibberishLeaderDanger", false)) {
                  GibberishBridge.emit(
                     var6,
                     NPCManager.isActivePartyMember(var6) ? "Party|Leader moves into immediate danger" : "Danger|Player is in immediate danger",
                     var7,
                     var3,
                     var4,
                     ""
                  );
               }

               var1.set("gibberishLeaderDanger", var14);
            }

            boolean var16 = NPCManager.isBaseResident(var6) && insidePlayerBase(var3);
            if (var16 && !var1.getBool("gibberishThreatInsideBase", false)) {
               GibberishBridge.emit(var6, "Danger|Threat entered the safehouse", var7, var3, var4, "");
            }

            var1.set("gibberishThreatInsideBase", var16);
         }
      }
   }

   private static boolean insidePlayerBase(IsoMovingObject var0) {
      FactionBase var1 = SafehouseManager.getInstance().getPlayerBase();
      if (var1 != null && var0 != null) {
         int var2 = (int)Math.floor(var0.getX());
         int var3 = (int)Math.floor(var0.getY());
         int var4 = (int)Math.floor(var0.getZ());
         if (var4 >= var1.minZ && var4 <= var1.maxZ) {
            if (!var1.areas.isEmpty()) {
               for (FactionBase.Area var6 : var1.areas) {
                  if (var2 >= var6.minX && var2 <= var6.maxX && var3 >= var6.minY && var3 <= var6.maxY) {
                     return true;
                  }
               }

               return false;
            } else {
               return var2 >= var1.minX && var2 <= var1.maxX && var3 >= var1.minY && var3 <= var1.maxY;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static void clearCombatSelection(Blackboard var0) {
      if (var0 != null) {
         CombatTactics.Context var1 = CombatTactics.peek(var0);
         if (var1 != null) {
            var1.reset();
         }

         var0.remove("bestTarget");
         reuseList(var0, "dangerousTargets");
         reuseList(var0, "hostileSurvivors");
         reuseList(var0, "targetScan.zombieCandidates");
         reuseList(var0, "targetScan.mobNear");
         var0.remove("combat.blockedMeleeTargets");
         var0.remove("combat.blockedRangedTargets");
         var0.set("enemyCount", 0);
         var0.set("gibberishThreatCount", 0);
         var0.remove("gibberishCloseThreat");
         var0.remove("gibberishLeaderDanger");
         var0.remove("gibberishThreatInsideBase");
         var0.remove("combat.targetCommitUntil");
         var0.remove("targetScan.nextAt");
         clearMeleeRole(var0);
         StaggerPressure.clear(var0);
         ThreatAwareness.clear(var0);
      }
   }

   public static void selectHumanSightBatch(Blackboard var0, ArrayList<IsoPlayer> var1, ArrayList<IsoPlayer> var2, IsoMovingObject var3, IsoMovingObject var4) {
      var2.clear();
      if (!var1.isEmpty()) {
         if (var3 instanceof IsoPlayer && var1.contains(var3)) {
            var2.add((IsoPlayer)var3);
         }

         if (var4 instanceof IsoPlayer && var4 != var3 && var1.contains(var4)) {
            var2.add((IsoPlayer)var4);
         }

         CombatTactics.Context var5 = CombatTactics.get(var0);
         int var6 = Math.floorMod(var5.humanCursor, var1.size());
         int var7 = 0;

         while (var7 < var1.size() && var2.size() < 8) {
            IsoPlayer var8 = (IsoPlayer)var1.get((var6 + var7++) % var1.size());
            if (!var2.contains(var8)) {
               var2.add(var8);
            }
         }

         var5.humanCursor = (var6 + var7) % var1.size();
      }
   }

   public static boolean canObserve(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (var0 != null && var2 != null && var0.getCell() != null) {
         float var3 = distanceSq(var0, var2);
         boolean var4 = var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged();
         float var5 = 30.0F;
         float var6 = PapaChadVehicleCompatibility.isActiveGunner(var0) ? PapaChadVehicleCompatibility.targetRange(var0, var5) : var5;
         if (!isVerticalTargetAllowed(var4, var0.getZ(), var2.getZ()) || var3 > var6 * var6) {
            return false;
         } else {
            return var2 instanceof IsoPlayer
               ? isVisibleHostileSurvivor(var0, var1, (IsoPlayer)var2, var0.getCell(), (int)var0.getX(), (int)var0.getY(), NavGrid.levelOf(var0), var3)
               : var2 instanceof IsoZombie
                  && isVisibleThreat(var0, var1, (IsoZombie)var2, var0.getCell(), (int)var0.getX(), (int)var0.getY(), NavGrid.levelOf(var0), var3);
         }
      } else {
         return false;
      }
   }

   public static boolean shouldKeepCommittedTarget(boolean var0, boolean var1, long var2, long var4, double var6, double var8) {
      if (!var0 || var1) {
         return false;
      } else if (!Double.isFinite(var8)) {
         return true;
      } else {
         double var10 = var8 - var6;
         return var2 < var4 && var10 < 500.0 ? true : var10 < 4.0;
      }
   }

   public static double threatTimeToContactScore(float var0, float var1, boolean var2) {
      if (var2) {
         return 40.0;
      } else if (Float.isFinite(var0) && Float.isFinite(var1) && !(var1 <= 0.0F)) {
         float var3 = Math.max(0.0F, var0 - 0.75F) / var1;
         return Math.max(0.0, 30.0 - var3 * 6.0);
      } else {
         return 0.0;
      }
   }

   public static double rangedClaimScoreAdjustment(boolean var0, boolean var1, boolean var2) {
      if (!var1) {
         return 0.0;
      } else if (var0) {
         return 6.0;
      } else {
         return var2 ? -4.0 : -24.0;
      }
   }

   public static void reportRangedTargetBlocked(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (var0 != null && var1 != null && var2 != null && !CQBMode.appliesTo(var0, var1)) {
         long var3 = System.currentTimeMillis();
         blockTarget(var1, var2, false, var3 + 650L);
         var1.remove("combat.targetCommitUntil");
         releaseRangedClaims(var0, null, var3);
      }
   }

   public static void reportMeleeTargetBlocked(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      if (var0 != null && var1 != null && var2 != null && !CQBMode.appliesTo(var0, var1)) {
         long var3 = System.currentTimeMillis();
         blockTarget(var1, var2, true, var3 + 1600L);
         var1.remove("combat.targetCommitUntil");
         if (var1.getMovingObject("bestTarget") == var2) {
            var1.remove("bestTarget");
         }

         releaseMeleeClaims(var0, null, var3);
         clearMeleeRole(var1);
         StaggerPressure.clear(var1);
         ThreatAwareness.clear(var1);
      }
   }

   public static void extendRangedTargetCommit(Blackboard var0, IsoMovingObject var1, long var2) {
      if (var0 != null && var1 != null && var0.getMovingObject("bestTarget") == var1) {
         var0.set("combat.targetCommitUntil", Math.max(var0.getLong("combat.targetCommitUntil", 0L), var2 + 1100L));
      }
   }

   private static double meleeClaimAdjustment(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, boolean var3, long var4) {
      if (isCoordinatedMelee(var0, var1) && var2 != null && !var3) {
         synchronized (MELEE_CLAIMS) {
            TargetSelector.MeleeClaim var7 = liveMeleeClaim(var2, PartyLinkManager.getGroupId(var0), var4);
            return var7 != null && var7.primary != var0 ? -1000.0 : 0.0;
         }
      } else {
         return 0.0;
      }
   }

   private static double rangedClaimAdjustment(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, boolean var3, long var4) {
      if (isCoordinatedRanged(var0, var1) && var2 != null) {
         synchronized (RANGED_CLAIMS) {
            TargetSelector.RangedClaim var7 = liveRangedClaim(var2, PartyLinkManager.getGroupId(var0), var4);
            return rangedClaimScoreAdjustment(var7 != null && var7.owner == var0, var7 != null, var3);
         }
      } else {
         return 0.0;
      }
   }

   private static void assignRangedClaim(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, long var3) {
      if (isCoordinatedRanged(var0, var1) && var2 != null) {
         String var5 = PartyLinkManager.getGroupId(var0);
         synchronized (RANGED_CLAIMS) {
            releaseRangedClaimsLocked(var0, var2, var3);
            TargetSelector.RangedClaim var7 = liveRangedClaim(var2, var5, var3);
            if (var7 == null) {
               RANGED_CLAIMS.computeIfAbsent(var2, var0x -> new HashMap<>()).put(var5, new TargetSelector.RangedClaim(var0, var3));
            } else if (var7.owner == var0) {
               var7.at = var3;
            }
         }
      } else {
         releaseRangedClaims(var0, null, var3);
      }
   }

   private static boolean isCoordinatedRanged(IsoPlayer var0, Blackboard var1) {
      if (var0 != null
         && var1 != null
         && !CQBMode.appliesTo(var0, var1)
         && var1.getOrder() == Blackboard.OrderType.FOLLOW
         && var1.getFollowTarget() != null
         && PartyLinkManager.isLinkedToLeader(var0, var1.getFollowTarget())) {
         InventoryItem var2 = var0.getPrimaryHandItem();
         return var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged();
      } else {
         return false;
      }
   }

   private static void releaseRangedClaims(IsoPlayer var0, IsoMovingObject var1, long var2) {
      synchronized (RANGED_CLAIMS) {
         releaseRangedClaimsLocked(var0, var1, var2);
      }
   }

   private static void releaseRangedClaimsLocked(IsoPlayer var0, IsoMovingObject var1, long var2) {
      Iterator var4 = RANGED_CLAIMS.entrySet().iterator();

      while (var4.hasNext()) {
         Entry var5 = (Entry)var4.next();
         IsoMovingObject var6 = (IsoMovingObject)var5.getKey();
         Map<String, RangedClaim> var7 = (Map)var5.getValue();
         var7.values()
            .removeIf(var5x -> var5x == null || var5x.owner == null || var5x.owner.isDead() || var2 - var5x.at > 1200L || var6 != var1 && var5x.owner == var0);
         if (var7.isEmpty() || !CombatTargetState.isCombatAttackable(var6)) {
            var4.remove();
         }
      }
   }

   private static TargetSelector.RangedClaim liveRangedClaim(IsoMovingObject var0, String var1, long var2) {
      Map var4 = RANGED_CLAIMS.get(var0);
      if (var4 == null) {
         return null;
      } else {
         TargetSelector.RangedClaim var5 = (TargetSelector.RangedClaim)var4.get(var1);
         if (var5 == null) {
            return null;
         } else if (CombatTargetState.isCombatAttackable(var0) && var5.owner != null && !var5.owner.isDead() && var2 - var5.at <= 1200L) {
            return var5;
         } else {
            var4.remove(var1);
            if (var4.isEmpty()) {
               RANGED_CLAIMS.remove(var0);
            }

            return null;
         }
      }
   }

   private static boolean shouldSkipBlockedTarget(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, long var3, boolean var5, boolean var6, boolean var7) {
      if (!targetCoolingDown(var1, var2, var5, var3)) {
         return false;
      } else {
         return !var5
            ? !var6 && !var7
            : !var6
               || distanceSq(var0, var2) > 1.6899998F
               || NavGrid.levelOf(var0) != NavGrid.levelOf(var2)
               || !NavPath.corridorWalkable(var0.getX(), var0.getY(), var2.getX(), var2.getY(), NavGrid.levelOf(var0));
      }
   }

   private static Map<IsoMovingObject, Long> blockedTargets(Blackboard var0, boolean var1, boolean var2) {
      String var3 = var1 ? "combat.blockedMeleeTargets" : "combat.blockedRangedTargets";
      Object var4 = var0 != null ? var0.get(var3) : null;
      if (var4 instanceof Map) {
         return (Map<IsoMovingObject, Long>)var4;
      } else if (var2 && var0 != null) {
         WeakHashMap var5 = new WeakHashMap();
         var0.set(var3, var5);
         return var5;
      } else {
         return null;
      }
   }

   private static void blockTarget(Blackboard var0, IsoMovingObject var1, boolean var2, long var3) {
      Map var5 = blockedTargets(var0, var2, true);
      Long var6 = (Long)var5.get(var1);
      var5.put(var1, var6 != null ? Math.max(var6, var3) : var3);
   }

   private static boolean targetCoolingDown(Blackboard var0, IsoMovingObject var1, boolean var2, long var3) {
      String var5 = var2 ? "combat.blockedMeleeTargets" : "combat.blockedRangedTargets";
      var var6 = blockedTargets(var0, var2, false);
      if (var6 == null) {
         return false;
      } else {
         var6.entrySet()
            .removeIf(
               var2x -> var2x.getKey() == null
                  || var2x.getValue() == null
                  || (Long)var2x.getValue() <= var3
                  || !CombatTargetState.isCombatAttackable((IsoMovingObject)var2x.getKey())
            );
         Long var7 = (Long)var6.get(var1);
         if (var6.isEmpty()) {
            var0.remove(var5);
         }

         return var7 != null && var7 > var3;
      }
   }

   private static void assignMeleeRole(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, boolean var3, long var4) {
      if (isCoordinatedMelee(var0, var1) && var2 != null) {
         String var6 = PartyLinkManager.getGroupId(var0);
         synchronized (MELEE_CLAIMS) {
            releaseMeleeClaimsLocked(var0, var2, var4);
            TargetSelector.MeleeClaim var8 = liveMeleeClaim(var2, var6, var4);
            if (var8 == null) {
               var8 = new TargetSelector.MeleeClaim(var6, var0, var4);
               MELEE_CLAIMS.put(var2, var8);
               var1.set("melee.coordinationRole", "primary");
            } else if (var8.primary == var0) {
               var8.primaryAt = var4;
               var1.set("melee.coordinationRole", "primary");
            } else if (var3 && var1.getInt("enemyCount", 0) != 1) {
               IsoPlayer var9 = var8.primary;
               var8.primary = var0;
               var8.primaryAt = var4;
               var8.support = var9;
               var8.supportAt = var4;
               var1.set("melee.coordinationRole", "primary");
            } else if (var8.support != null && var8.support != var0 && !var8.support.isDead() && var4 - var8.supportAt <= 900L) {
               var1.set("melee.coordinationRole", "reserve");
            } else {
               var8.support = var0;
               var8.supportAt = var4;
               var1.set("melee.coordinationRole", "support");
            }
         }
      } else {
         releaseMeleeClaims(var0, null, var4);
         clearMeleeRole(var1);
      }
   }

   private static boolean isCoordinatedMelee(IsoPlayer var0, Blackboard var1) {
      if (var0 != null
         && var1 != null
         && !CQBMode.appliesTo(var0, var1)
         && var1.getOrder() == Blackboard.OrderType.FOLLOW
         && var1.getFollowTarget() != null
         && PartyLinkManager.isLinkedToLeader(var0, var1.getFollowTarget())) {
         InventoryItem var2 = var0.getPrimaryHandItem();
         return !(var2 instanceof HandWeapon) || !((HandWeapon)var2).isRanged();
      } else {
         return false;
      }
   }

   private static void releaseMeleeClaims(IsoPlayer var0, IsoMovingObject var1, long var2) {
      synchronized (MELEE_CLAIMS) {
         releaseMeleeClaimsLocked(var0, var1, var2);
      }
   }

   private static void releaseMeleeClaimsLocked(IsoPlayer var0, IsoMovingObject var1, long var2) {
      Iterator var4 = MELEE_CLAIMS.entrySet().iterator();

      while (var4.hasNext()) {
         Entry var5 = (Entry)var4.next();
         TargetSelector.MeleeClaim var6 = (TargetSelector.MeleeClaim)var5.getValue();
         if (var6 != null && CombatTargetState.isCombatAttackable((IsoMovingObject)var5.getKey())) {
            if (var5.getKey() != var1) {
               if (var6.primary == var0) {
                  if (var6.support == null || var6.support.isDead() || var2 - var6.supportAt > 900L) {
                     var4.remove();
                     continue;
                  }

                  var6.primary = var6.support;
                  var6.primaryAt = var6.supportAt;
                  var6.support = null;
                  var6.supportAt = 0L;
               }

               if (var6.support == var0) {
                  var6.support = null;
                  var6.supportAt = 0L;
               }
            }
         } else {
            var4.remove();
         }
      }
   }

   private static TargetSelector.MeleeClaim liveMeleeClaim(IsoMovingObject var0, String var1, long var2) {
      TargetSelector.MeleeClaim var4 = MELEE_CLAIMS.get(var0);
      if (var4 != null && var4.groupId.equals(var1)) {
         if (CombatTargetState.isCombatAttackable(var0) && var4.primary != null && !var4.primary.isDead() && var2 - var4.primaryAt <= 900L) {
            return var4;
         } else {
            MELEE_CLAIMS.remove(var0);
            return null;
         }
      } else {
         return null;
      }
   }

   private static double groupThreatPriorityBonus(Blackboard var0, IsoMovingObject var1, IsoPlayer var2, float var3, boolean var4) {
      if (var2 != null && Float.isFinite(var3)) {
         double var5 = threatTimeToContactScore((float)Math.sqrt(var3), estimatedClosingSpeed(var1), var4);
         if (var0 != null && var2 == var0.getFollowTarget()) {
            var5 += 8.0;
         }

         return var5 + CombatTeamwork.supportBonus(var0, var1);
      } else {
         return CombatTeamwork.supportBonus(var0, var1);
      }
   }

   private static float estimatedClosingSpeed(IsoMovingObject var0) {
      if (var0 instanceof IsoZombie) {
         return ((IsoZombie)var0).speedType == 1 ? 1.45F : 0.65F;
      } else {
         return var0 instanceof IsoPlayer ? 1.0F : 0.0F;
      }
   }

   private static IsoPlayer threatenedGroupMember(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      Object var3 = null;

      try {
         if (var2 instanceof IsoZombie) {
            var3 = ((IsoZombie)var2).getTarget();
         } else if (var2 instanceof IsoPlayer) {
            IsoPlayer var4 = (IsoPlayer)var2;
            if (visiblyAimingAt(var4, var0)) {
               var3 = var0;
            } else if (var1.getFollowTarget() instanceof IsoPlayer && visiblyAimingAt(var4, (IsoPlayer)var1.getFollowTarget())) {
               var3 = var1.getFollowTarget();
            }
         }
      } catch (Throwable var5) {
      }

      return var3 instanceof IsoPlayer && isPartyGroupMember(var0, var1, var3) ? (IsoPlayer)var3 : CombatTeamwork.threatenedAlly(var0, var1, var2);
   }

   private static boolean isImmediateSelfThreat(IsoPlayer var0, IsoMovingObject var1, float var2) {
      return var0 != null && var1 != null ? var2 <= 1.6899998F || CombatTargetState.isActivelyAttacking(var1, var0) : false;
   }

   private static float distanceSq(IsoMovingObject var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null) {
         float var2 = var0.getX() - var1.getX();
         float var3 = var0.getY() - var1.getY();
         return var2 * var2 + var3 * var3;
      } else {
         return Float.MAX_VALUE;
      }
   }

   private static int countNearbyDangerous(ArrayList<IsoZombie> var0, IsoZombie var1) {
      if (var0 != null && var1 != null) {
         int var2 = 0;

         for (IsoZombie var4 : var0) {
            if (var4 != null && var4 != var1 && distanceSq(var1, var4) <= 6.25F) {
               var2++;
            }
         }

         return var2;
      } else {
         return 0;
      }
   }

   private static IsoZombie bestExplosiveTarget(IsoPlayer var0, ArrayList<IsoZombie> var1, IsoMovingObject var2, float var3) {
      IsoZombie var4 = null;
      double var5 = Double.NEGATIVE_INFINITY;
      float var7 = var3 * var3;

      for (IsoZombie var9 : var1) {
         if (PapaChadVehicleCompatibility.isBlastSafe(var0, var9, var3)) {
            int var10 = 0;

            for (IsoZombie var12 : var1) {
               if ((int)var12.getZ() == (int)var9.getZ() && distanceSq(var9, var12) <= var7) {
                  var10++;
               }
            }

            double var13 = PapaChadVehicleCompatibility.explosiveClusterScore(var10, distanceSq(var0, var9), var9 == var2);
            if (var13 > var5) {
               var5 = var13;
               var4 = var9;
            }
         }
      }

      return var4;
   }

   private static void clearMeleeRole(Blackboard var0) {
      if (var0 != null) {
         var0.remove("melee.coordinationRole");
      }
   }

   private static boolean isAggroedToParty(IsoPlayer var0, IsoZombie var1) {
      try {
         IsoMovingObject var2 = var1.getTarget();
         if (var2 == var0) {
            return true;
         }

         if (var2 instanceof IsoPlayer && isFriendlyPartyMember(var0, (IsoPlayer)var2)) {
            return true;
         }
      } catch (Exception var4) {
      }

      try {
         if (var1.isZombieAttacking(var0)) {
            return true;
         }
      } catch (Exception var3) {
      }

      try {
         IsoMovingObject var6 = var1.spottedLast;
         return var6 instanceof IsoPlayer && isFriendlyPartyMember(var0, (IsoPlayer)var6) && var1.getTargetSeenTime() > 0.0F;
      } catch (Exception var5) {
         return false;
      }
   }

   private static boolean isFriendlyPartyMember(IsoPlayer var0, IsoPlayer var1) {
      return var1 != null && var1.isAlive() && NPCFactionRelations.relationBetween(var0, var1) == NPCFactionRelations.Relation.FRIENDLY;
   }

   private static boolean isAggroedToCQBGroup(IsoPlayer var0, Blackboard var1, IsoZombie var2) {
      try {
         if (isPartyGroupMember(var0, var1, var2.getTarget())) {
            return true;
         } else {
            return var2.isZombieAttacking(var0) ? true : var2.getTargetSeenTime() > 0.0F && isPartyGroupMember(var0, var1, var2.spottedLast);
         }
      } catch (Throwable var4) {
         return false;
      }
   }

   private static boolean isTargetingParty(IsoPlayer var0, IsoPlayer var1) {
      if (visiblyAimingAt(var1, var0)) {
         return true;
      } else {
         Blackboard var2 = CombatTactics.blackboard(var0);
         return var2 != null && var2.getFollowTarget() instanceof IsoPlayer && visiblyAimingAt(var1, (IsoPlayer)var2.getFollowTarget());
      }
   }

   private static boolean isTargetingCQBGroup(IsoPlayer var0, Blackboard var1, IsoPlayer var2) {
      return visiblyAimingAt(var2, var0) || var1.getFollowTarget() instanceof IsoPlayer && visiblyAimingAt(var2, (IsoPlayer)var1.getFollowTarget());
   }

   private static boolean visiblyAimingAt(IsoPlayer var0, IsoPlayer var1) {
      if (var0 != null && var1 != null) {
         try {
            return (var0.isAiming() || var0.isPerformingAttackAnimation()) && var0.getDotWithForwardDirection(var1.getX(), var1.getY()) >= 0.85F;
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isPartyGroupMember(IsoPlayer var0, Blackboard var1, Object var2) {
      return var2 != var0 && (var1 == null || var2 != var1.getFollowTarget())
         ? var2 instanceof IsoPlayer && var1 != null && var1.getFollowTarget() != null && PartyLinkManager.isLinkedToLeader(var2, var1.getFollowTarget())
         : true;
   }

   private static boolean isVisibleHostileSurvivor(IsoPlayer var0, Blackboard var1, IsoPlayer var2, IsoCell var3, int var4, int var5, int var6, float var7) {
      return var0.getDotWithForwardDirection(var2.getX(), var2.getY()) >= visionDot(var0, var1) && RangedCoverGeometry.canSee(var0, var2);
   }

   public static boolean isVerticalTargetAllowed(boolean var0, float var1, float var2) {
      return var0 || Math.abs(var2 - var1) < 0.5F;
   }

   private static boolean isVisibleThreat(IsoPlayer var0, Blackboard var1, IsoZombie var2, IsoCell var3, int var4, int var5, int var6, float var7) {
      boolean var8 = var7 <= 1.6899998F && (var2.getTarget() == var0 || CombatTargetState.isActivelyAttacking(var2, var0));
      return (
            var8 || ZombieThreatAwareness.canHearCloseThreat(var0, var7) || var0.getDotWithForwardDirection(var2.getX(), var2.getY()) >= visionDot(var0, var1)
         )
         && RangedCoverGeometry.canSee(var0, var2);
   }

   public static float visionDot(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.get(var1);
      long var3 = System.currentTimeMillis();
      if (var2.visionAt != 0L && var3 >= var2.visionAt && var3 - var2.visionAt < 100L) {
         return var2.visionDot;
      } else {
         float var5 = ClimateManager.getInstance().getDayLightStrength();
         float var6 = 1.0F - var5;
         Stats var7 = var0.getStats();
         float var8 = var7 == null ? 0.0F : var7.get(CharacterStat.FATIGUE);
         BaseVehicle var9 = var0.getVehicle();
         float var10 = var9 == null ? 144.0F - 72.0F * var8 : 324.0F - 540.0F * var6;
         if (var7 != null && var7.isAtMaximum(CharacterStat.FATIGUE)) {
            var10 -= 36.0F;
         }

         Moodles var11 = var0.getMoodles();
         if (var11 != null) {
            if (var11.getMoodleLevel(MoodleType.DRUNK) >= 2 && var7 != null) {
               var10 -= 0.36F * var7.get(CharacterStat.INTOXICATION);
            }

            if (var11.getMoodleLevel(MoodleType.PANIC) == 4) {
               var10 -= 36.0F;
            }
         }

         if (var9 == null) {
            IsoGridSquare var12 = var0.getCurrentSquare();
            IsoGridSquare var13 = var12 != null && var0.getDir() != null ? var12.getAdjacentSquare(var0.getDir()) : null;
            float var14 = 1.0F - Math.max(luminance(var12), luminance(var13));
            var10 -= 126.0F * (var0.isInARoom() ? var14 : Math.min(var6, var14));
            var10 = Math.max(18.0F, Math.min(180.0F, var10));
            if (var0.hasTrait(CharacterTrait.EAGLE_EYED)) {
               var10 += 36.0F * var5;
            }
         }

         if (var0.hasTrait(CharacterTrait.NIGHT_VISION)) {
            var10 += 36.0F * var6;
         }

         if (var9 != null && var9.getHeadlightsOn() && var9.getHeadlightCanEmmitLight()) {
            var10 = Math.max(36.0F, var10);
         }

         float var17 = var0.getWornItemsVisionMultiplier();
         if (!Float.isFinite(var17) || var17 <= 0.0F) {
            var17 = 1.0F;
         }

         var10 = Math.max(18.0F, Math.min(360.0F, var10 * var17));
         boolean var18 = !(var0 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var0) || NPCManager.isActivePartyMember((IsoNPC)var0);
         var2.visionDot = (float)Math.cos(Math.acos(Math.max(-1.0F, Math.min(1.0F, 1.0F - var10 / 180.0F))) * (var18 ? 1.0 : 0.81));
         var2.visionAt = var3;
         return var2.visionDot;
      }
   }

   private static float luminance(IsoGridSquare var0) {
      if (var0 == null) {
         return 0.0F;
      } else {
         ColorInfo var1 = var0.getLightInfo(IsoPlayer.getPlayerIndex());
         return var1 == null ? 0.0F : var1.r * 0.299F + var1.g * 0.587F + var1.b * 0.114F;
      }
   }

   private static boolean seenThroughWindow(IsoPlayer var0, IsoCell var1, int var2, int var3, int var4, IsoZombie var5) {
      try {
         return LosUtil.lineClear(var1, var2, var3, var4, (int)var5.getX(), (int)var5.getY(), (int)var5.getZ(), false) == TestResults.ClearThroughWindow;
      } catch (Throwable var7) {
         return false;
      }
   }

   private static boolean lineOccluded(IsoPlayer var0, IsoMovingObject var1, IsoCell var2) {
      return !RangedCoverGeometry.canSee(var0, var1);
   }

   private static void collectNpcSightCandidates(IsoPlayer var0, Iterable<IsoZombie> var1, ArrayList<IsoZombie> var2) {
      float var3 = var0.getX();
      float var4 = var0.getY();

      for (IsoZombie var6 : var1) {
         if (CombatTargetState.isCombatAttackable(var6)) {
            float var7 = var3 - var6.getX();
            float var8 = var4 - var6.getY();
            if (var7 * var7 + var8 * var8 <= 100.0F && Math.abs(var0.getZ() - var6.getZ()) < 0.5F) {
               var2.add(var6);
            }
         }
      }
   }

   private static void spotNpcForZombies(IsoPlayer var0, Blackboard var1, IsoCell var2, ArrayList<IsoZombie> var3) {
      int var4 = var3.size();
      if (var4 != 0) {
         if (var0.getCurrentSquare() == null) {
            var3.clear();
         } else {
            int var5 = Math.floorMod(var1.getInt("targetScan.npcSightCursor", 0), var4);
            int var6 = Math.min(var4, 12);

            for (int var7 = 0; var7 < var6; var7++) {
               IsoZombie var8 = (IsoZombie)var3.get((var5 + var7) % var4);
               if (var8.getCurrentSquare() != null) {
                  try {
                     TestResults var9 = LosUtil.lineClear(
                        var2, (int)var8.getX(), (int)var8.getY(), (int)var8.getZ(), (int)var0.getX(), (int)var0.getY(), (int)var0.getZ(), false
                     );
                     if (var9 != TestResults.Blocked && var9 != TestResults.ClearThroughClosedDoor) {
                        primeZombieAggro(var0, var8);
                     }
                  } catch (Exception var10) {
                  }
               }
            }

            var1.set("targetScan.npcSightCursor", (var5 + var6) % var4);
            var3.clear();
         }
      }
   }

   private static void primeZombieAggro(IsoPlayer var0, IsoZombie var1) {
      try {
         if (var1.getTarget() != var0 && var1.isZombieAttacking()) {
            return;
         }

         var1.spotted(var0, false);
      } catch (Exception var3) {
      }
   }

   private static <T> ArrayList<T> reuseList(Blackboard var0, String var1) {
      Object var2 = var0.get(var1);
      if (var2 instanceof ArrayList) {
         ArrayList var4 = (ArrayList)var2;
         var4.clear();
         return var4;
      } else {
         ArrayList var3 = new ArrayList();
         var0.set(var1, var3);
         return var3;
      }
   }

   private static final class MeleeClaim {
      final String groupId;
      IsoPlayer primary;
      long primaryAt;
      IsoPlayer support;
      long supportAt;

      MeleeClaim(String var1, IsoPlayer var2, long var3) {
         this.groupId = var1;
         this.primary = var2;
         this.primaryAt = var3;
      }
   }

   private static final class RangedClaim {
      final IsoPlayer owner;
      long at;

      RangedClaim(IsoPlayer var1, long var2) {
         this.owner = var1;
         this.at = var2;
      }
   }
}
