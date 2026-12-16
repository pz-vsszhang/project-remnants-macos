package npcfw.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatSurvival;
import npcfw.ai.combat.CombatTactics;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NavGrid;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseFarmCareJob;
import npcfw.safehouse.SafehouseFarmProductionJob;
import npcfw.safehouse.SafehouseFarmerJob;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseLumberjackJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseToolRole;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.utils.NPCMovementUtil;
import se.krka.kahlua.integration.LuaReturn;
import zombie.Lua.LuaManager;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.Stats;
import zombie.characters.BodyDamage.BodyDamage;
import zombie.characters.BodyDamage.BodyPart;
import zombie.characters.BodyDamage.BodyPartType;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.debug.DebugLog;
import zombie.entity.components.fluids.FluidCategory;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.scripting.objects.ItemTag;

public final class SelfCareCoordinator {
   private static final float HUNGER_THRESHOLD = 0.15F;
   private static final float THIRST_THRESHOLD = 0.12F;
   private static final float URGENT_NEED_THRESHOLD = 0.45F;
   private static final int START_ACTION_COOLDOWN = 30;
   private static final int MISSING_ITEM_COOLDOWN = 300;
   private static final int MEDICAL_RETRY_COOLDOWN = 60;
   private static final int MAX_INVENTORY_DEPTH = 6;
   private static final int MAX_MEDICAL_ATTEMPTS = 3;
   private static final float MAX_CAREGIVER_DISTANCE_SQ = 225.0F;
   private static final long PATIENT_SEAT_TIMEOUT_MS = 30000L;
   private static final float MIN_DRINK_AMOUNT = 0.05F;
   private static final String MEDICAL_TASK_SOURCE = "SafehouseMedicalCare";
   private static final String MEDICAL_SEAT_TASK_SOURCE = "SafehouseMedicalPatientSeat";
   private static final SelfCareCoordinator.SupplyKind[] MEDICAL_KIT_ORDER = new SelfCareCoordinator.SupplyKind[]{
      SelfCareCoordinator.SupplyKind.BULLET_TOOL,
      SelfCareCoordinator.SupplyKind.GLASS_TOOL,
      SelfCareCoordinator.SupplyKind.BURN_CLOTH,
      SelfCareCoordinator.SupplyKind.DISINFECTANT,
      SelfCareCoordinator.SupplyKind.SUTURE,
      SelfCareCoordinator.SupplyKind.NEEDLE,
      SelfCareCoordinator.SupplyKind.THREAD,
      SelfCareCoordinator.SupplyKind.SPLINT,
      SelfCareCoordinator.SupplyKind.SPLINT_SUPPORT,
      SelfCareCoordinator.SupplyKind.RIPPED_SHEET,
      SelfCareCoordinator.SupplyKind.BANDAGE
   };
   private static volatile boolean autoSelfCareEnabled = true;
   private static final Map<IsoPlayer, SelfCareCoordinator.State> STATES = new WeakHashMap<>();
   private static final Map<IsoPlayer, SelfCareCoordinator.MedicalSession> CAREGIVER_SESSIONS = new WeakHashMap<>();
   private static final Set<InventoryItem> RESERVED_MEDICAL_SUPPLIES = Collections.newSetFromMap(new IdentityHashMap<>());
   private static final Map<IsoNPC, String> DIRECTED_MEDICAL_RESULTS = new WeakHashMap<>();
   private static final Map<IsoNPC, String> DIRECTED_WATER_RESULTS = new WeakHashMap<>();

   private SelfCareCoordinator() {
   }

   public static void setAutoSelfCareEnabled(boolean var0) {
      autoSelfCareEnabled = var0;
   }

   public static void wakeForInventoryFood(IsoPlayer var0) {
      if (var0 != null) {
         SelfCareCoordinator.State var1 = stateFor(var0);
         var1.eatCooldown = 0;
         var1.drinkCooldown = Math.min(var1.drinkCooldown, 30);
      }
   }

   public static boolean hasBasicNeed(IsoPlayer var0) {
      if (autoSelfCareEnabled && canAutoCare(var0)) {
         try {
            Stats var1 = var0.getStats();
            return var1 != null && (var1.get(CharacterStat.HUNGER) >= 0.15F || var1.get(CharacterStat.THIRST) >= 0.12F);
         } catch (Throwable var2) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean shouldPreemptLeisure(IsoPlayer var0) {
      if (!canAutoCare(var0)) {
         return false;
      } else if (isDraggingCorpse(var0)) {
         return false;
      } else {
         try {
            SelfCareCoordinator.State var1 = stateFor(var0);
            if (var1.medicalCooldown <= 0 && var0 instanceof IsoNPC && isInsideSafehouse((IsoNPC)var0) && needsMedicalTreatment(var0.getBodyDamage())) {
               if (hasAvailableMedicalCare((IsoNPC)var0)) {
                  return true;
               }

               var1.medicalCooldown = 60;
            }

            if (var1.bandageCooldown <= 0 && findBleedingPart(var0.getBodyDamage()) != null) {
               if (findBandage(var0) != null) {
                  return true;
               }

               var1.bandageCooldown = 300;
            }

            if (!autoSelfCareEnabled) {
               return false;
            } else {
               Stats var2 = var0.getStats();
               if (var2 == null) {
                  return false;
               } else {
                  ArrayList var3 = null;
                  float var4 = var2.get(CharacterStat.THIRST);
                  if (var1.drinkCooldown <= 0 && var4 >= 0.12F) {
                     var3 = collectInventory(var0);
                     if (findFluidDrink(var3) != null || findDrinkFood(var3, var4) != null) {
                        return true;
                     }

                     if (var1.sourceTrip != null) {
                        return true;
                     }

                     if (var0 instanceof IsoNPC && planAssignedWaterTrip((IsoNPC)var0, var3) != null) {
                        var1.drinkCooldown = 30;
                        return true;
                     }

                     var1.drinkCooldown = 300;
                  }

                  float var5 = var2.get(CharacterStat.HUNGER);
                  if (var1.eatCooldown <= 0 && var5 >= 0.15F) {
                     if (var3 == null) {
                        var3 = collectInventory(var0);
                     }

                     if (findFood(var3, var5) != null) {
                        return true;
                     }

                     var1.eatCooldown = 300;
                  }

                  return false;
               }
            }
         } catch (Throwable var6) {
            return false;
         }
      }
   }

   public static boolean tick(IsoPlayer var0, boolean var1) {
      Blackboard var2 = CombatTactics.blackboard(var0);
      var1 |= CombatTactics.hasAlert(var2);
      if (var2 != null && (var1 || isCombatBandaging(var0)) && CombatSurvival.care(var0, var2, System.currentTimeMillis())) {
         return true;
      } else {
         SelfCareCoordinator.State var3 = var0 != null ? STATES.get(var0) : null;
         SelfCareCoordinator.MedicalSession var4 = var0 != null ? CAREGIVER_SESSIONS.get(var0) : null;
         if (var4 == null && var3 != null) {
            var4 = var3.medicalSession;
         }

         if (var4 != null) {
            boolean var13 = var4.phase == SelfCareCoordinator.MedicalPhase.RETURN_MOVE || var4.phase == SelfCareCoordinator.MedicalPhase.RETURN_TRANSFER;
            if (var13 && var1) {
               return false;
            } else {
               boolean var14 = playerMovedDuringTreatment(var4);
               if (isDraggingCorpse(var4.patient)
                  || isDraggingCorpse(var4.actor)
                  || !canContinueMedicalSession(var4)
                  || var1
                  || var14
                  || !var4.directed && isRunningOrSprinting(var0) && !medicalOwnsMovement(var4, var0)) {
                  cancelMedicalSession(
                     var4, var1 ? "treatment interrupted by danger" : (var14 ? "player moved away during treatment" : "unsafe or unavailable")
                  );
                  return false;
               } else {
                  return tickMedicalSession(var0, var4);
               }
            }
         } else if (isDraggingCorpse(var0)) {
            return false;
         } else if (!canAutoCare(var0)) {
            SelfCareCoordinator.State var12 = STATES.remove(var0);
            if (var12 != null) {
               cancelSourceTrip(var0, var12);
            }

            return false;
         } else {
            SelfCareCoordinator.State var5 = stateFor(var0);
            var5.tickCooldowns();
            if (!autoSelfCareEnabled && (var5.sourceTrip == null || !var5.sourceTrip.directed)) {
               cancelSourceTrip(var0, var5);
            }

            boolean var6 = isRunningOrSprinting(var0);
            boolean var7 = var1 || var6;
            String var8 = getVanillaSelfCareKind(var0);
            boolean var9 = var8 != null;
            if (var0 instanceof IsoNPC && !"eat".equals(var8)) {
               settleMealUse((IsoNPC)var0, var5);
            }

            if (var7) {
               if (var9) {
                  cancelVanillaSelfCare(var0);
                  if (var0 instanceof IsoNPC) {
                     settleMealUse((IsoNPC)var0, var5);
                  }
               }

               cancelSourceTrip(var0, var5);
               return false;
            } else if (!var9) {
               if (var5.sourceTrip != null && handleSourceTrip(var0, var5)) {
                  return true;
               } else if (!hasAnyTimedAction(var0) && !isBusyWithHostileAnimation(var0)) {
                  if (var5.medicalCooldown <= 0 && var0 instanceof IsoNPC && isInsideSafehouse((IsoNPC)var0) && needsMedicalTreatment(var0.getBodyDamage())) {
                     SelfCareCoordinator.MedicalSession var15 = startMedicalSession((IsoNPC)var0, var5);
                     if (var15 != null) {
                        return tickMedicalSession(var0, var15);
                     }

                     var5.medicalCooldown = 60;
                  }

                  if (var5.bandageCooldown <= 0 && tryBandage(var0, var5)) {
                     return true;
                  } else if (!autoSelfCareEnabled) {
                     return false;
                  } else {
                     Stats var16 = var0.getStats();
                     if (var16 == null) {
                        return false;
                     } else if (var0 instanceof IsoNPC && var16.get(CharacterStat.THIRST) >= 0.12F && tryMaintainWater((IsoNPC)var0, var5)) {
                        return true;
                     } else if (var5.drinkCooldown <= 0 && var16.get(CharacterStat.THIRST) >= 0.12F && tryDrink(var0, var5, var16.get(CharacterStat.THIRST))) {
                        return true;
                     } else {
                        return var5.eatCooldown <= 0 && var16.get(CharacterStat.HUNGER) >= 0.15F && tryEat(var0, var5, var16.get(CharacterStat.HUNGER))
                           ? !canKeepFollowingWhileEating(var0)
                           : var0 instanceof IsoNPC && tryMaintainWater((IsoNPC)var0, var5);
                     }
                  }
               } else {
                  return false;
               }
            } else {
               boolean var10 = "eat".equals(var8) && canKeepFollowingWhileEating(var0);
               if (var0 instanceof IsoNPC && !var10) {
                  SafehouseLumberjackJob.pauseForExternalAction((IsoNPC)var0, "LUMBERJACK_PAUSED_SELF_CARE");
                  SafehouseFarmCareJob.pauseForExternalAction((IsoNPC)var0, "FARM_CARE_PAUSED_SELF_CARE");
                  SafehouseFarmProductionJob.pauseForExternalAction((IsoNPC)var0, "FARM_PRODUCTION_PAUSED_SELF_CARE");
                  SafehouseFarmerJob.pauseForExternalAction((IsoNPC)var0, "FARM_WATERING_PAUSED_SELF_CARE");
                  SafehouseHaulerJob.pauseForExternalAction((IsoNPC)var0, "HAUL_PAUSED_SELF_CARE");
                  SafehouseGuardJob.pauseForExternalAction((IsoNPC)var0, "GUARD_ARMING_PAUSED_SELF_CARE");
               }

               if (!var10) {
                  holdStill(var0);
               }

               return !var10;
            }
         }
      }
   }

   public static boolean hasActiveWork(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         SelfCareCoordinator.State var1 = STATES.get(var0);
         return CAREGIVER_SESSIONS.containsKey(var0)
            || var1 != null && (var1.sourceTrip != null || var1.medicalSession != null)
            || getVanillaSelfCareKind(var0) != null;
      }
   }

   public static synchronized String requestDirectedMedical(IsoNPC var0, IsoPlayer var1, String var2) {
      if (var0 != null && var1 != null && !var0.isDead() && !var1.isDead() && !var0.isAsleep() && !var1.isAsleep()) {
         if (!CAREGIVER_SESSIONS.containsKey(var0) && (STATES.get(var1) == null || STATES.get(var1).medicalSession == null)) {
            String var3 = var2 != null ? var2.trim().toLowerCase() : "";
            if (!var3.isEmpty() && !hasBodyPart(var1, var3)) {
               return "unknown body part";
            } else if (!needsMedicalTreatment(var1.getBodyDamage(), var3, true)) {
               return "no treatable wound matches that order";
            } else if (!hasAvailableMedicalStep(var0, var1, var3)) {
               return "no applicable carried or assigned medical supplies";
            } else {
               SelfCareCoordinator.State var4 = stateFor(var1);
               SelfCareCoordinator.MedicalSession var5 = new SelfCareCoordinator.MedicalSession(var1, var0);
               var5.directed = true;
               var5.requestedBodyPart = var3;
               var5.allowStoredSupplies = isInsideSafehouse(var0) && (!(var1 instanceof IsoNPC) || isInsideSafehouse((IsoNPC)var1));
               var4.medicalSession = var5;
               CAREGIVER_SESSIONS.put(var0, var5);
               DIRECTED_MEDICAL_RESULTS.remove(var0);
               prepareForSelfCare(var1);
               if (var0 != var1) {
                  prepareForSelfCare(var0);
               }

               if (var1 instanceof IsoNPC && var0 != var1) {
                  beginPatientSeating(var5);
               }

               return "";
            }
         } else {
            return "medical care is already active";
         }
      } else {
         return "caregiver or patient unavailable";
      }
   }

   public static synchronized String directedMedicalStatus(IsoNPC var0) {
      if (var0 == null) {
         return "failed: caregiver unavailable";
      } else {
         return CAREGIVER_SESSIONS.containsKey(var0) ? "running" : DIRECTED_MEDICAL_RESULTS.getOrDefault(var0, "failed: medical session unavailable");
      }
   }

   public static synchronized void cancelDirectedMedical(IsoNPC var0, String var1) {
      SelfCareCoordinator.MedicalSession var2 = var0 != null ? CAREGIVER_SESSIONS.get(var0) : null;
      if (var2 != null && var2.directed) {
         cancelMedicalSession(var2, var1 != null ? var1 : "directed treatment interrupted");
      }
   }

   public static synchronized String requestDirectedConsume(IsoNPC var0, String var1, String var2, InventoryItem var3) {
      if (var0 != null && !var0.isDead() && !var0.isAsleep() && var3 != null && isSafeDirectedConsumable(var0, var1, var2, var3)) {
         boolean var4;
         if ("eat".equals(var1)) {
            var4 = queueVanillaSelfCare(var0, "eat", var3, null, 1.0F);
         } else if ("drink".equals(var1)) {
            FluidContainer var5 = var3.getFluidContainer();
            var4 = var5 != null
               ? queueVanillaSelfCare(var0, "drinkFluid", var3, null, Math.min(1.0F, Math.max(0.05F, 0.25F) / var5.getAmount()))
               : queueVanillaSelfCare(var0, "eat", var3, null, 1.0F);
         } else {
            var4 = queueVanillaSelfCare(var0, "medicine", var3, null, 1.0F);
         }

         if (var4 && Boolean.TRUE.equals(callLuaBoolean("NPCFW_markDirectedSelfCare", var0))) {
            return "";
         } else {
            cancelVanillaSelfCare(var0);
            return "the vanilla consume action could not start";
         }
      } else {
         return "no safe matching carried item is available";
      }
   }

   public static String directedConsumeStatus(IsoNPC var0) {
      String var1 = callLuaString("NPCFW_getDirectedSelfCareStatus", var0);
      return var1 != null ? var1 : "failed";
   }

   public static void cancelDirectedConsume(IsoNPC var0) {
      if (var0 != null) {
         cancelVanillaSelfCare(var0);
      }
   }

   public static synchronized String requestDirectedWaterFill(IsoNPC var0) {
      return requestDirectedWaterFill(var0, null);
   }

   public static synchronized String requestDirectedWaterFill(IsoNPC var0, InventoryItem var1) {
      if (var0 != null && NPCManager.isBaseResident(var0)) {
         SelfCareCoordinator.State var2 = stateFor(var0);
         if (var2.sourceTrip == null && getVanillaSelfCareKind(var0) == null) {
            FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
            ArrayList var4 = collectInventory(var0);
            InventoryItem var5 = var1 == null
               ? findDirectedRefillableWaterContainer(var4)
               : (var4.contains(var1) ? findDirectedRefillableWaterContainer(new ArrayList<>(Collections.singletonList(var1))) : null);
            SafehouseWaterSourceAccess.SourceCandidate var6 = var3 != null && var5 != null
               ? SafehouseWaterSourceAccess.nearestUsableSource(var3, var0, var5, null, SafehouseWaterSourceAccess.Usage.DRINKING)
               : null;
            SelfCareCoordinator.SourceTrip var7 = var6 != null ? new SelfCareCoordinator.SourceTrip(var6, var5) : null;
            if (var7 == null) {
               return "no carried fillable container has an assigned potable source";
            } else {
               var7.fillOnly = true;
               var7.directed = true;
               DIRECTED_WATER_RESULTS.put(var0, "running");
               if (!startSourceTrip(var0, var2, var7)) {
                  DIRECTED_WATER_RESULTS.put(var0, "failed");
                  return "the assigned potable source cannot be reached";
               } else {
                  return "";
               }
            }
         } else {
            return "self care is already active";
         }
      } else {
         return "only a safehouse resident can use assigned water";
      }
   }

   public static synchronized String requestDirectedWaterDrink(IsoNPC var0, IsoObject var1) {
      if (var0 != null && (NPCManager.isBaseResident(var0) || NPCManager.isActivePartyMember(var0))) {
         SelfCareCoordinator.State var2 = stateFor(var0);
         if (var2.sourceTrip == null && getVanillaSelfCareKind(var0) == null) {
            SelfCareCoordinator.SourceTrip var3;
            if (var1 != null) {
               NPCMoveTargets.Point var4 = SafehouseWaterSourceAccess.isSafeDrinkingSource(var1)
                  ? NPCContainerAccess.bestReachableObjectInteractionPoint(var0, var1)
                  : null;
               var3 = var4 != null ? new SelfCareCoordinator.SourceTrip(null, var1, var4, null) : null;
            } else {
               FactionBase var6 = SafehouseManager.getInstance().getBaseForNPC(var0);
               SafehouseWaterSourceAccess.SourceCandidate var5 = var6 != null
                  ? SafehouseWaterSourceAccess.nearestUsableSource(var6, var0, null, SafehouseWaterSourceAccess.Usage.DRINKING)
                  : null;
               var3 = var5 != null ? new SelfCareCoordinator.SourceTrip(var5, null) : null;
            }

            if (var3 == null) {
               return var1 != null ? "that potable water source cannot be reached" : "no assigned potable water source can be reached";
            } else {
               var3.directed = true;
               DIRECTED_WATER_RESULTS.put(var0, "running");
               if (!startSourceTrip(var0, var2, var3)) {
                  DIRECTED_WATER_RESULTS.put(var0, "failed");
                  return "the potable water source cannot be reached";
               } else {
                  return "";
               }
            }
         } else {
            return "self care is already active";
         }
      } else {
         return "only an assigned survivor can use a directed water source";
      }
   }

   public static synchronized String directedWaterStatus(IsoNPC var0) {
      SelfCareCoordinator.State var1 = var0 != null ? STATES.get(var0) : null;
      return var1 != null && var1.sourceTrip != null && var1.sourceTrip.directed ? "running" : DIRECTED_WATER_RESULTS.getOrDefault(var0, "failed");
   }

   public static synchronized void cancelDirectedWaterFill(IsoNPC var0) {
      SelfCareCoordinator.State var1 = var0 != null ? STATES.get(var0) : null;
      if (var1 != null && var1.sourceTrip != null && var1.sourceTrip.directed) {
         DIRECTED_WATER_RESULTS.put(var0, "partial");
         cancelVanillaSelfCare(var0);
         cancelSourceTrip(var0, var1);
      }
   }

   public static void cancelDirectedWaterDrink(IsoNPC var0) {
      cancelDirectedWaterFill(var0);
   }

   public static boolean isSafeDirectedConsumable(IsoPlayer var0, String var1, String var2, InventoryItem var3) {
      if (var3 != null && var1 != null) {
         String var4 = safeLower(var2).trim();
         if ("eat".equals(var1)) {
            return var3 instanceof Food && isSafeFood((Food)var3) && hungerRelief((Food)var3) > 0.0F && !isLikelyAlcoholic((Food)var3);
         } else if ("drink".equals(var1)) {
            FluidContainer var8 = var3.getFluidContainer();
            boolean var9 = isSafeDrinkFluid(var8) && var8.getAmount() >= 0.05F;
            if (!var9 && var3 instanceof Food) {
               var9 = isSafeFood((Food)var3) && ((Food)var3).getThirstChange() < -0.001F && !isLikelyAlcoholic((Food)var3);
            }

            if (!var9) {
               return false;
            } else {
               return !var4.contains("water") ? true : var8 != null && var8.isWaterSource() || safeLower(var3.getFullType()).contains("water");
            }
         } else if ("medicine".equals(var1) && !(var3.getCurrentUsesFloat() <= 0.0F)) {
            String var5 = safeLower(var3.getFullType()) + " " + safeLower(var3.getType()) + " " + safeLower(var3.getDisplayName());
            boolean var6 = var5.contains("painkiller")
               || var5.contains("antibiotic")
               || var5.contains("antidepress")
               || var5.contains("betablocker")
               || var5.contains("beta blocker")
               || var5.contains("sleepingtablet")
               || var5.contains("sleeping tablet");
            if (!var6) {
               return false;
            } else if (!var4.isEmpty() && !var4.equals("medicine") && !var4.equals("medication")) {
               return true;
            } else {
               Stats var7 = var0 != null ? var0.getStats() : null;
               return var7 != null
                  && (
                     var5.contains("painkiller") && var7.get(CharacterStat.PAIN) > 0.05F
                        || var5.contains("betablocker") && var7.get(CharacterStat.PANIC) > 0.05F
                        || var5.contains("antidepress") && (var7.get(CharacterStat.UNHAPPINESS) > 0.1F || var7.get(CharacterStat.STRESS) > 0.1F)
                        || var5.contains("sleeping") && var7.get(CharacterStat.FATIGUE) > 0.6F
                  );
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static SelfCareCoordinator.State stateFor(IsoPlayer var0) {
      SelfCareCoordinator.State var1 = STATES.get(var0);
      if (var1 == null) {
         var1 = new SelfCareCoordinator.State();
         STATES.put(var0, var1);
      }

      return var1;
   }

   private static boolean canAutoCare(IsoPlayer var0) {
      if (var0 == null || !var0.isAlive() || var0.isAsleep()) {
         return false;
      } else if (PartyRestCoordinator.isControlSwitchBlocked()) {
         return false;
      } else {
         return isManualControlled(var0) ? false : var0.getInventory() != null && var0.getBodyDamage() != null && var0.getStats() != null;
      }
   }

   private static boolean isManualControlled(IsoPlayer var0) {
      if (NPCPossession.isAIControlledOriginal(var0)) {
         return false;
      } else {
         try {
            if (var0 == IsoPlayer.getInstance()) {
               return true;
            }
         } catch (Throwable var3) {
         }

         try {
            if (IsoPlayer.players != null && IsoPlayer.players.length > 0 && var0 == IsoPlayer.players[0]) {
               return true;
            }
         } catch (Throwable var2) {
         }

         return var0 instanceof IsoNPC && ((IsoNPC)var0).isPossessed();
      }
   }

   private static boolean isBusyWithHostileAnimation(IsoPlayer var0) {
      try {
         return var0.isPerformingAttackAnimation() || var0.isPerformingShoveAnimation() || var0.isPerformingStompAnimation();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isRunningOrSprinting(IsoPlayer var0) {
      try {
         if (var0.isSprinting()) {
            return true;
         }

         if (var0.isRunning() && isActuallyMoving(var0)) {
            return true;
         }
      } catch (Throwable var2) {
      }

      try {
         AIBrainPlayerControlVars var1 = NPCMovementUtil.getVars(var0);
         return var1 != null && var1.running && isActuallyMoving(var0);
      } catch (Throwable var3) {
         return false;
      }
   }

   private static boolean isDraggingCorpse(IsoPlayer var0) {
      return var0 instanceof IsoNPC && SafehouseHaulerJob.isHandlingCorpse((IsoNPC)var0);
   }

   private static boolean isActuallyMoving(IsoPlayer var0) {
      try {
         if (var0.isJustMoved()) {
            return true;
         }
      } catch (Throwable var2) {
      }

      try {
         return var0.playerMoveDir != null && (Math.abs(var0.playerMoveDir.x) > 0.01F || Math.abs(var0.playerMoveDir.y) > 0.01F);
      } catch (Throwable var3) {
         return false;
      }
   }

   private static SelfCareCoordinator.MedicalSession startMedicalSession(IsoNPC var0, SelfCareCoordinator.State var1) {
      if (var0 != null && var1 != null && var1.medicalSession == null && !isDraggingCorpse(var0) && needsMedicalTreatment(var0.getBodyDamage())) {
         IsoNPC var2 = findIdleCaregiver(var0);
         IsoNPC var3 = var2 != null ? var2 : var0;
         if (!hasAvailableMedicalStep(var3, var0)) {
            return null;
         } else {
            SelfCareCoordinator.MedicalSession var4 = new SelfCareCoordinator.MedicalSession(var0, var3);
            var1.medicalSession = var4;
            if (var3 != var0) {
               CAREGIVER_SESSIONS.put(var3, var4);
            }

            prepareForSelfCare(var0);
            if (var3 != var0) {
               prepareForSelfCare(var3);
            }

            setSelfCareTask(var0, var3 == var0 ? "SELF_CARE_TREATING_WOUNDS" : "SELF_CARE_REQUESTING_TREATMENT");
            if (var3 != var0) {
               setSelfCareTask(var3, "SELF_CARE_RESPONDING_TO_PATIENT");
               GibberishBridge.emit(var0, "Health|Serious wound needs treatment");
               if (hasBulletWound(var0)
                  && findCarriedSupply(var3, SelfCareCoordinator.SupplyKind.BULLET_TOOL) == null
                  && findStoredMedicalSupply(var3, SelfCareCoordinator.SupplyKind.BULLET_TOOL) == null) {
                  GibberishBridge.emit(var3, "Health|Bullet cannot be removed without a tool");
               } else {
                  GibberishBridge.emit(var3, "Health|Caregiver accepts treatment request");
               }

               beginPatientSeating(var4);
            }

            DebugLog.log("[NPCFW] Medical care started patient=" + describe(var0) + " doctor=" + describe(var3));
            return var4;
         }
      } else {
         return null;
      }
   }

   private static boolean hasAvailableMedicalStep(IsoNPC var0, IsoPlayer var1) {
      return hasAvailableMedicalStep(var0, var1, "", false);
   }

   private static boolean hasAvailableMedicalStep(IsoNPC var0, IsoPlayer var1, String var2) {
      return hasAvailableMedicalStep(var0, var1, var2, true);
   }

   private static boolean hasAvailableMedicalStep(IsoNPC var0, IsoPlayer var1, String var2, boolean var3) {
      EnumSet var4 = EnumSet.noneOf(SelfCareCoordinator.SupplyKind.class);

      for (int var5 = 0; var5 <= SelfCareCoordinator.SupplyKind.values().length; var5++) {
         SelfCareCoordinator.TreatmentStep var6 = nextTreatmentStep(var0, var1, var4, var2, var3);
         if (var6 == null) {
            return false;
         }

         if (var6.missing == null || isInsideSafehouse(var0) && findStoredMedicalSupply(var0, var6.missing) != null) {
            return true;
         }

         var4.add(var6.missing);
      }

      return false;
   }

   private static boolean hasAvailableMedicalCare(IsoNPC var0) {
      IsoNPC var1 = findIdleCaregiver(var0);
      return hasAvailableMedicalStep(var1 != null ? var1 : var0, var0);
   }

   private static IsoNPC findIdleCaregiver(IsoNPC var0) {
      IsoNPC var1 = null;
      float var2 = -Float.MAX_VALUE;
      Iterator var3 = NPCManager.getInstance().getPhasedInNPCs().iterator();

      while (true) {
         IsoNPC var4;
         while (true) {
            if (!var3.hasNext()) {
               return var1;
            }

            var4 = (IsoNPC)var3.next();
            boolean var5 = SafehouseLeisureSystem.hasActive(var4) || SafehouseSocialSystem.hasActive(var4);
            if (var4 != null
               && var4 != var0
               && !var4.isDead()
               && !var4.isAsleep()
               && !var4.isPossessed()
               && !isDraggingCorpse(var4)
               && var4.getVehicle() == null
               && isInsideSafehouse(var4)
               && (var5 || !hasAnyTimedAction(var4))
               && (var5 || var4.getTaskRunner().getActiveTask() == null)
               && (var5 || var4.getTaskRunner().getTaskQueue().isEmpty())
               && !CAREGIVER_SESSIONS.containsKey(var4)
               && !needsMedicalTreatment(var4.getBodyDamage())
               && (var5 || isIdleMedicalTask(var4))) {
               try {
                  if (!var4.getBlackboard().getBool("inCombat", false)
                     && var4.getBlackboard().getInt("enemyCount", 0) <= 0
                     && !var4.getBlackboard().has("bestTarget")) {
                     break;
                  }
               } catch (Throwable var13) {
                  break;
               }
            }
         }

         float var6 = var4.getX() - var0.getX();
         float var7 = var4.getY() - var0.getY();
         float var8 = NavGrid.levelOf(var4) - NavGrid.levelOf(var0);
         float var9 = var6 * var6 + var7 * var7;
         if (var8 == 0.0F && !(var9 > 225.0F)) {
            int var10 = 0;

            try {
               var10 = var4.getPerkLevel(Perks.Doctor);
            } catch (Throwable var12) {
            }

            float var11 = var10 * 1000.0F - var9;
            if (var1 == null || var11 > var2) {
               var1 = var4;
               var2 = var11;
            }
         }
      }
   }

   private static boolean isIdleMedicalTask(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null) {
         String var1 = var0.getNPCData().currentSafehouseTask;
         return var1 == null || var1.isEmpty() || "IDLE".equals(var1) || var1.endsWith("_IDLE") || "LEISURE_DECIDING".equals(var1);
      } else {
         return false;
      }
   }

   private static void beginPatientSeating(SelfCareCoordinator.MedicalSession var0) {
      if (var0 != null && var0.actor != var0.patient && var0.patient instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)var0.patient;
         var0.patientSeatOwner = medicalSeatOwner(var0.patient);
         var0.patientSeat = SafehouseLeisureSystem.reserveFurnitureForMedicalCare(var1, var0.patientSeatOwner);
         if (var0.patientSeat != null) {
            NPCMoveTargets.Point var2 = NPCContainerAccess.bestPathConfirmedSeatInteractionPoint(var1, var0.patientSeat);
            if (var2 != null) {
               var0.patientSeatMoveTask = NPCMoveTargets.moveToPreciseInteractionPoint(var2, "SafehouseMedicalPatientSeat");
               NPCMoveTargets.markWalkOnly(var0.patientSeatMoveTask);
               var1.getTaskRunner().addTask(var1, var0.patientSeatMoveTask);
               var0.patientSeatQueued = true;
               var0.phase = SelfCareCoordinator.MedicalPhase.PATIENT_SEAT_MOVE;
               var0.patientSeatDeadlineMs = System.currentTimeMillis() + 30000L;
               setSelfCareTask(var0.patient, "SELF_CARE_FINDING_A_SEAT");
               setSelfCareTask(var0.actor, "SELF_CARE_WAITING_FOR_PATIENT_TO_SIT");
               return;
            }

            SafehouseLeisureSystem.releaseFurnitureForMedicalCare(var0.patientSeat, var0.patientSeatOwner);
            var0.patientSeat = null;
         }

         if (requestPatientFloorSeat(var0)) {
            var0.patientSeatQueued = true;
            var0.phase = SelfCareCoordinator.MedicalPhase.PATIENT_SEAT;
            var0.patientSeatDeadlineMs = System.currentTimeMillis() + 30000L;
            setSelfCareTask(var0.patient, "SELF_CARE_FINDING_A_SEAT");
            setSelfCareTask(var0.actor, "SELF_CARE_WAITING_FOR_PATIENT_TO_SIT");
         }
      }
   }

   private static boolean tickPatientSeatMove(SelfCareCoordinator.MedicalSession var0) {
      IsoNPC var1 = (IsoNPC)var0.patient;
      if (!var0.patient.isSittingOnFurniture() && !var0.patient.isSitOnGround()) {
         NPCTask var2 = var0.patientSeatMoveTask;
         long var3 = System.currentTimeMillis();
         if (var2 != null && var2.isActive() && var3 < var0.patientSeatDeadlineMs) {
            setSelfCareTask(var0.patient, "SELF_CARE_FINDING_A_SEAT");
            setSelfCareTask(var0.actor, "SELF_CARE_WAITING_FOR_PATIENT_TO_SIT");
            return true;
         } else {
            boolean var5 = var2 != null && var2.status == NPCTask.Status.COMPLETED;
            var1.getTaskRunner().reset(var1);
            var0.patientSeatMoveTask = null;
            if (var5 && Boolean.TRUE.equals(callLuaBoolean("NPCFW_queueLeisureRest", var0.patient, var0.patientSeat, 30.0))) {
               var0.phase = SelfCareCoordinator.MedicalPhase.PATIENT_SEAT;
               var0.patientSeatDeadlineMs = var3 + 30000L;
               return true;
            } else {
               releasePatientSeat(var0);
               if (requestPatientFloorSeat(var0)) {
                  var0.patientSeatQueued = true;
                  var0.phase = SelfCareCoordinator.MedicalPhase.PATIENT_SEAT;
                  var0.patientSeatDeadlineMs = var3 + 30000L;
               } else {
                  var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
               }

               return true;
            }
         }
      } else {
         var1.getTaskRunner().reset(var1);
         var0.patientSeatMoveTask = null;
         var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
         setSelfCareTask(var0.patient, "SELF_CARE_BEING_TREATED");
         return true;
      }
   }

   private static boolean tickPatientSeating(SelfCareCoordinator.MedicalSession var0) {
      if (!var0.patient.isSittingOnFurniture() && !var0.patient.isSitOnGround()) {
         String var1 = callLuaString("NPCFW_leisureActionStatus", var0.patient);
         if (System.currentTimeMillis() < var0.patientSeatDeadlineMs && !"failed".equals(var1) && !"cancelled".equals(var1) && !"complete".equals(var1)) {
            setSelfCareTask(var0.patient, "SELF_CARE_FINDING_A_SEAT");
            setSelfCareTask(var0.actor, "SELF_CARE_WAITING_FOR_PATIENT_TO_SIT");
            return true;
         } else {
            boolean var2 = var0.patientSeat != null;
            releasePatientSeat(var0);
            if (var2 && requestPatientFloorSeat(var0)) {
               var0.patientSeatQueued = true;
               var0.patientSeatDeadlineMs = System.currentTimeMillis() + 30000L;
               return true;
            } else {
               var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
               return true;
            }
         }
      } else {
         var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
         setSelfCareTask(var0.patient, "SELF_CARE_BEING_TREATED");
         return true;
      }
   }

   private static void releasePatientSeat(SelfCareCoordinator.MedicalSession var0) {
      if (var0 != null && var0.patientSeatQueued) {
         if (var0.patientSeatMoveTask != null) {
            IsoNPC var1 = (IsoNPC)var0.patient;
            var1.getTaskRunner().reset(var1);
            var0.patientSeatMoveTask = null;
         }

         if (var0.patientSeat != null) {
            callLuaBoolean("NPCFW_cancelLeisureActions", var0.patient);
            SafehouseLeisureSystem.releaseFurnitureForMedicalCare(var0.patientSeat, var0.patientSeatOwner);
         } else {
            try {
               var0.patient.setVariable("forceGetUp", true);
            } catch (Throwable var2) {
            }
         }

         var0.patientSeat = null;
         var0.patientSeatQueued = false;
      }
   }

   private static boolean requestPatientFloorSeat(SelfCareCoordinator.MedicalSession var0) {
      if (var0 != null && var0.patient != null) {
         try {
            var0.patient.clearVariable("forceGetUp");
            var0.patient.clearVariable("SitGroundStarted");
            var0.patient.reportEvent("EventSitOnGround");
            return true;
         } catch (Throwable var2) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static String medicalSeatOwner(IsoPlayer var0) {
      var var1 = var0 instanceof IsoNPC && ((IsoNPC)var0).getNPCData() != null ? ((IsoNPC)var0).getNPCData().npcId : null;
      return "medical:" + (var1 != null && !var1.isEmpty() ? var1 : System.identityHashCode(var0));
   }

   private static boolean canContinueMedicalSession(SelfCareCoordinator.MedicalSession var0) {
      boolean var1 = var0 != null
         && (var0.phase == SelfCareCoordinator.MedicalPhase.RETURN_MOVE || var0.phase == SelfCareCoordinator.MedicalPhase.RETURN_TRANSFER);
      if (var0 != null
         && var0.patient != null
         && var0.actor != null
         && var0.actor.isAlive()
         && !var0.actor.isAsleep()
         && !isDraggingCorpse(var0.actor)
         && var0.actor.getVehicle() == null
         && !var0.actor.isPossessed()
         && (var0.directed || isInsideSafehouse(var0.actor))
         && !PartyRestCoordinator.isControlSwitchBlocked()) {
         if (var1
            || var0.patient.isAlive()
               && !var0.patient.isAsleep()
               && !isDraggingCorpse(var0.patient)
               && var0.patient.getVehicle() == null
               && (!(var0.patient instanceof IsoNPC) || !((IsoNPC)var0.patient).isPossessed())
               && (var0.directed || var0.patient instanceof IsoNPC && isInsideSafehouse((IsoNPC)var0.patient))) {
            SelfCareCoordinator.State var2 = STATES.get(var0.patient);
            return var2 != null && var2.medicalSession == var0;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean medicalOwnsMovement(SelfCareCoordinator.MedicalSession var0, IsoPlayer var1) {
      if (var0 != null && var1 != null) {
         return var1 != var0.patient
               || var0.phase != SelfCareCoordinator.MedicalPhase.PATIENT_SEAT_MOVE && var0.phase != SelfCareCoordinator.MedicalPhase.PATIENT_SEAT
            ? var1 == var0.actor && var0.pendingTask != null && var0.pendingTask.isActive()
            : true;
      } else {
         return false;
      }
   }

   private static boolean tickMedicalSession(IsoPlayer var0, SelfCareCoordinator.MedicalSession var1) {
      if (var1 == null) {
         return false;
      } else {
         boolean var2 = var1.phase == SelfCareCoordinator.MedicalPhase.RETURN_MOVE || var1.phase == SelfCareCoordinator.MedicalPhase.RETURN_TRANSFER;
         if (var2 && var0 != var1.actor) {
            return false;
         } else {
            if (var2) {
               setSelfCareTask(var1.actor, "SELF_CARE_RETURNING_MEDICAL_SUPPLIES");
            } else if (var1.phase != SelfCareCoordinator.MedicalPhase.PATIENT_SEAT_MOVE && var1.phase != SelfCareCoordinator.MedicalPhase.PATIENT_SEAT) {
               if (!var1.patient.isLocalPlayer()) {
                  holdStill(var1.patient);
               }

               setSelfCareTask(var1.patient, var1.actor == var1.patient ? "SELF_CARE_TREATING_WOUNDS" : "SELF_CARE_BEING_TREATED");
            }

            if (var0 != var1.actor) {
               return true;
            } else {
               switch (var1.phase) {
                  case PATIENT_SEAT_MOVE:
                     return tickPatientSeatMove(var1);
                  case PATIENT_SEAT:
                     return tickPatientSeating(var1);
                  case PLAN:
                     return planMedicalStep(var1);
                  case FETCH_MOVE:
                     return tickMedicalFetchMove(var1);
                  case FETCH_TRANSFER:
                     return tickMedicalFetchTransfer(var1);
                  case MOVE_TO_PATIENT:
                     return tickMedicalMoveToPatient(var1);
                  case QUEUE_ACTION:
                     return tickMedicalQueueAction(var1);
                  case ACTION:
                     return tickMedicalAction(var1);
                  case RETURN_MOVE:
                     return tickMedicalReturnMove(var1);
                  case RETURN_TRANSFER:
                     return tickMedicalReturnTransfer(var1);
                  default:
                     finishMedicalSession(var1, false, "invalid phase");
                     return false;
               }
            }
         }
      }
   }

   private static boolean planMedicalStep(SelfCareCoordinator.MedicalSession var0) {
      if (var0.directed) {
         var0.kitPrepared = true;
      }

      if (!var0.kitPrepared && prepareMedicalKit(var0)) {
         return true;
      } else {
         for (int var1 = 0; var1 <= SelfCareCoordinator.SupplyKind.values().length; var1++) {
            SelfCareCoordinator.TreatmentStep var2 = nextTreatmentStep(var0.actor, var0.patient, var0.unavailable, var0.requestedBodyPart, var0.directed);
            if (var2 == null) {
               boolean var5 = !needsMedicalTreatment(var0.patient.getBodyDamage(), var0.requestedBodyPart, var0.directed);
               String var4 = var5 ? "treatment complete" : "best available treatment complete";
               if (beginMedicalSupplyReturn(var0, var5, var4)) {
                  return true;
               }

               finishMedicalSession(var0, var5, var4);
               return false;
            }

            if (var2.missing == null) {
               var0.step = var2;
               var0.attempts = 0;
               var0.phase = var0.actor != var0.patient && !isWithinMedicalReach(var0.actor, var0.patient)
                  ? SelfCareCoordinator.MedicalPhase.MOVE_TO_PATIENT
                  : SelfCareCoordinator.MedicalPhase.QUEUE_ACTION;
               return true;
            }

            SelfCareCoordinator.SupplyCandidate var3 = var0.allowStoredSupplies ? findStoredMedicalSupply(var0.actor, var2.missing) : null;
            if (var3 != null) {
               beginMedicalSupplyFetch(var0, var3);
               return true;
            }

            var0.unavailable.add(var2.missing);
            if (var2.missing == SelfCareCoordinator.SupplyKind.BANDAGE && var0.patient instanceof IsoNPC) {
               GibberishBridge.emit((IsoNPC)var0.patient, "Health|Bandage or medical item missing");
            }
         }

         finishMedicalSession(var0, false, "medical supplies unavailable");
         return false;
      }
   }

   private static boolean prepareMedicalKit(SelfCareCoordinator.MedicalSession var0) {
      SelfCareCoordinator.SupplyKind var1 = nextMedicalKitSupply(var0);
      if (var1 == null) {
         var0.kitPrepared = true;
         return false;
      } else {
         SelfCareCoordinator.SupplyCandidate var2 = var0.allowStoredSupplies ? findStoredMedicalSupply(var0.actor, var1) : null;
         if (var2 != null) {
            beginMedicalSupplyFetch(var0, var2);
            return true;
         } else {
            var0.unavailable.add(var1);
            if (var1 == SelfCareCoordinator.SupplyKind.BANDAGE && var0.patient instanceof IsoNPC) {
               GibberishBridge.emit((IsoNPC)var0.patient, "Health|Bandage or medical item missing");
            }

            return true;
         }
      }
   }

   private static void beginMedicalSupplyFetch(SelfCareCoordinator.MedicalSession var0, SelfCareCoordinator.SupplyCandidate var1) {
      var0.fetchBatch.clear();
      var0.fetchBatch.add(var1);
      RESERVED_MEDICAL_SUPPLIES.add(var1.item);

      for (SelfCareCoordinator.SupplyKind var5 : MEDICAL_KIT_ORDER) {
         int var6 = requiredMedicalSupplyCount(var0, var5) - carriedMedicalSupplyCount(var0.actor, var5) - selectedMedicalSupplyCount(var0.fetchBatch, var5);

         while (var6-- > 0) {
            InventoryItem var7 = findMedicalSupplyInContainer(var1.source, var5, var0.fetchBatch);
            if (var7 == null) {
               break;
            }

            SelfCareCoordinator.SupplyCandidate var8 = new SelfCareCoordinator.SupplyCandidate(var5, var7, var1.source, var1.storage);
            var0.fetchBatch.add(var8);
            RESERVED_MEDICAL_SUPPLIES.add(var7);
         }
      }

      var0.supply = var1;
      var0.phase = SelfCareCoordinator.MedicalPhase.FETCH_MOVE;
      setSelfCareTask(var0.actor, "SELF_CARE_FETCHING_MEDICAL_SUPPLIES");
   }

   private static boolean tickMedicalFetchMove(SelfCareCoordinator.MedicalSession var0) {
      SelfCareCoordinator.SupplyCandidate var1 = var0.supply;
      if (var1 != null && var1.item != null && var1.source != null) {
         if (var1.item.getContainer() == var0.actor.getInventory()) {
            rememberFetchedMedicalSupplies(var0);
            releaseMedicalSupply(var0);
            var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
            return true;
         } else if (!var1.source.contains(var1.item)) {
            return skipMissingMedicalSupply(var0, "reserved supply disappeared");
         } else if (NPCContainerAccess.canReachContainer(var0.actor, var1.source)) {
            var0.pendingTask = null;
            var0.phase = SelfCareCoordinator.MedicalPhase.FETCH_TRANSFER;
            return true;
         } else if (var0.pendingTask != null && var0.pendingTask.isActive()) {
            return true;
         } else if (var0.pendingTask != null && ++var0.attempts >= 3) {
            return skipMissingMedicalSupply(var0, "medical storage unreachable");
         } else {
            NPCMoveTargets.Point var2 = NPCContainerAccess.bestReachableContainerInteractionPoint(var0.actor, var1.source);
            if (var2 == null) {
               return skipMissingMedicalSupply(var0, "no medical storage interaction point");
            } else {
               var0.pendingTask = NPCMoveTargets.moveToPreciseInteractionPoint(var2, "SafehouseMedicalCare");
               var0.actor.getTaskRunner().addTask(var0.actor, var0.pendingTask);
               setSelfCareTask(var0.actor, "SELF_CARE_FETCHING_MEDICAL_SUPPLIES");
               return true;
            }
         }
      } else {
         return skipMissingMedicalSupply(var0, "missing supply reference");
      }
   }

   private static boolean tickMedicalFetchTransfer(SelfCareCoordinator.MedicalSession var0) {
      SelfCareCoordinator.SupplyCandidate var1 = var0.supply;
      if (var1 != null && var1.item != null && var1.source != null) {
         if (var1.item.getContainer() == var0.actor.getInventory()) {
            rememberFetchedMedicalSupplies(var0);
            releaseMedicalSupply(var0);
            var0.pendingTask = null;
            var0.attempts = 0;
            var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
            return true;
         } else if (var0.pendingTask != null && var0.pendingTask.isActive()) {
            return true;
         } else {
            if (var0.pendingTask != null) {
               if (++var0.attempts >= 3) {
                  return skipMissingMedicalSupply(var0, "medical supply transfer failed");
               }

               var0.pendingTask = null;
            }

            if (var1.source.contains(var1.item) && NPCContainerAccess.canReachContainer(var0.actor, var1.source)) {
               ArrayList var2 = new ArrayList();

               for (SelfCareCoordinator.SupplyCandidate var4 : var0.fetchBatch) {
                  if (var4 != null && var4.item != null && var4.item.getContainer() == var1.source) {
                     var2.add(var4.item);
                  }
               }

               NPCTask var5 = NPCItemTransferExecutor.takeFromContainer(var2, var1.source);
               var5.setExtra("source", "SafehouseMedicalCare");
               var0.pendingTask = var5;
               var0.actor.getTaskRunner().addTask(var0.actor, var5);
               setSelfCareTask(var0.actor, "SELF_CARE_TAKING_MEDICAL_SUPPLY");
               return true;
            } else {
               var0.phase = SelfCareCoordinator.MedicalPhase.FETCH_MOVE;
               return true;
            }
         }
      } else {
         return skipMissingMedicalSupply(var0, "missing supply transfer");
      }
   }

   private static boolean beginMedicalSupplyReturn(SelfCareCoordinator.MedicalSession var0, boolean var1, String var2) {
      if (var0 == null) {
         return false;
      } else {
         SelfCareCoordinator.SupplyCandidate var3 = nextBorrowedMedicalSupply(var0);
         if (var3 == null) {
            return false;
         } else {
            var0.treatmentComplete = var1;
            var0.finishReason = var2;
            var0.returnSupply = var3;
            var0.pendingTask = null;
            var0.attempts = 0;
            var0.phase = SelfCareCoordinator.MedicalPhase.RETURN_MOVE;
            return true;
         }
      }
   }

   private static boolean tickMedicalReturnMove(SelfCareCoordinator.MedicalSession var0) {
      SelfCareCoordinator.SupplyCandidate var1 = nextBorrowedMedicalSupply(var0);
      if (var1 == null) {
         return finishAfterMedicalSupplyReturn(var0);
      } else {
         var0.returnSupply = var1;
         if (NPCContainerAccess.canReachContainer(var0.actor, var1.source)) {
            var0.pendingTask = null;
            var0.attempts = 0;
            var0.phase = SelfCareCoordinator.MedicalPhase.RETURN_TRANSFER;
            return true;
         } else if (var0.pendingTask != null && var0.pendingTask.isActive()) {
            return true;
         } else if (var0.pendingTask != null && ++var0.attempts >= 3) {
            var0.borrowedSupplies.remove(var1);
            var0.pendingTask = null;
            return true;
         } else {
            NPCMoveTargets.Point var2 = NPCContainerAccess.bestReachableContainerInteractionPoint(var0.actor, var1.source);
            if (var2 == null) {
               var0.borrowedSupplies.remove(var1);
               return true;
            } else {
               var0.pendingTask = NPCMoveTargets.moveToPreciseInteractionPoint(var2, "SafehouseMedicalCare");
               var0.actor.getTaskRunner().addTask(var0.actor, var0.pendingTask);
               return true;
            }
         }
      }
   }

   private static boolean tickMedicalReturnTransfer(SelfCareCoordinator.MedicalSession var0) {
      SelfCareCoordinator.SupplyCandidate var1 = var0.returnSupply;
      if (var1 == null || var1.item.getContainer() != var0.actor.getInventory()) {
         var0.borrowedSupplies.remove(var1);
         var0.pendingTask = null;
         var0.phase = SelfCareCoordinator.MedicalPhase.RETURN_MOVE;
         return true;
      } else if (var1.source.contains(var1.item)) {
         var0.borrowedSupplies.remove(var1);
         var0.pendingTask = null;
         var0.phase = SelfCareCoordinator.MedicalPhase.RETURN_MOVE;
         return true;
      } else if (var0.pendingTask != null && var0.pendingTask.isActive()) {
         return true;
      } else {
         if (var0.pendingTask != null) {
            if (++var0.attempts >= 3) {
               var0.borrowedSupplies.remove(var1);
               var0.pendingTask = null;
               var0.phase = SelfCareCoordinator.MedicalPhase.RETURN_MOVE;
               return true;
            }

            var0.pendingTask = null;
         }

         if (!NPCContainerAccess.canReachContainer(var0.actor, var1.source)) {
            var0.phase = SelfCareCoordinator.MedicalPhase.RETURN_MOVE;
            return true;
         } else {
            var0.pendingTask = NPCItemTransferExecutor.storeInContainer(borrowedMedicalItemsForSource(var0, var1.source), var1.source);
            var0.pendingTask.setExtra("source", "SafehouseMedicalCare");
            var0.actor.getTaskRunner().addTask(var0.actor, var0.pendingTask);
            return true;
         }
      }
   }

   private static boolean finishAfterMedicalSupplyReturn(SelfCareCoordinator.MedicalSession var0) {
      boolean var1 = var0.treatmentComplete;
      String var2 = var0.finishReason;
      finishMedicalSession(var0, var1, var2 != null ? var2 : "treatment complete");
      return false;
   }

   private static void rememberBorrowedMedicalSupply(SelfCareCoordinator.MedicalSession var0, SelfCareCoordinator.SupplyCandidate var1) {
      if (var0 != null && var1 != null && !var0.borrowedSupplies.contains(var1)) {
         var0.borrowedSupplies.add(var1);
      }
   }

   private static void rememberFetchedMedicalSupplies(SelfCareCoordinator.MedicalSession var0) {
      if (var0 != null) {
         for (SelfCareCoordinator.SupplyCandidate var2 : var0.fetchBatch) {
            if (var2 != null && var2.item.getContainer() == var0.actor.getInventory()) {
               rememberBorrowedMedicalSupply(var0, var2);
            }
         }
      }
   }

   private static ArrayList<InventoryItem> borrowedMedicalItemsForSource(SelfCareCoordinator.MedicalSession var0, ItemContainer var1) {
      ArrayList var2 = new ArrayList();
      if (var0 != null && var1 != null) {
         for (SelfCareCoordinator.SupplyCandidate var4 : var0.borrowedSupplies) {
            if (var4 != null && var4.source == var1 && var4.item != null && var4.item.getContainer() == var0.actor.getInventory()) {
               var2.add(var4.item);
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   private static SelfCareCoordinator.SupplyCandidate nextBorrowedMedicalSupply(SelfCareCoordinator.MedicalSession var0) {
      if (var0 == null) {
         return null;
      } else {
         for (int var1 = var0.borrowedSupplies.size() - 1; var1 >= 0; var1--) {
            SelfCareCoordinator.SupplyCandidate var2 = var0.borrowedSupplies.get(var1);
            if (var2 == null || var2.item == null || var2.source == null || var2.item.getContainer() != var0.actor.getInventory()) {
               var0.borrowedSupplies.remove(var1);
            }
         }

         return var0.borrowedSupplies.isEmpty() ? null : var0.borrowedSupplies.get(0);
      }
   }

   private static boolean tickMedicalMoveToPatient(SelfCareCoordinator.MedicalSession var0) {
      if (isWithinMedicalReach(var0.actor, var0.patient)) {
         if (var0.pendingTask != null && var0.pendingTask.isActive()) {
            var0.actor.getTaskRunner().reset(var0.actor);
         }

         var0.pendingTask = null;
         var0.attempts = 0;
         var0.phase = SelfCareCoordinator.MedicalPhase.QUEUE_ACTION;
         return true;
      } else if (var0.pendingTask != null && var0.pendingTask.isActive()) {
         return true;
      } else if (var0.pendingTask != null && ++var0.attempts >= 3) {
         finishMedicalSession(var0, false, "patient unreachable");
         return false;
      } else {
         NPCMoveTargets.Point var1 = medicalInteractionPoint(var0.actor, var0.patient);
         if (var1 == null) {
            finishMedicalSession(var0, false, "no patient interaction point");
            return false;
         } else {
            var0.pendingTask = NPCMoveTargets.moveToPreciseInteractionPoint(var1, "SafehouseMedicalCare");
            var0.actor.getTaskRunner().addTask(var0.actor, var0.pendingTask);
            setSelfCareTask(var0.actor, "SELF_CARE_APPROACHING_PATIENT");
            return true;
         }
      }
   }

   private static boolean tickMedicalQueueAction(SelfCareCoordinator.MedicalSession var0) {
      if (var0.step == null) {
         var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
         return true;
      } else if (var0.actor != var0.patient && !isWithinMedicalReach(var0.actor, var0.patient)) {
         var0.phase = SelfCareCoordinator.MedicalPhase.MOVE_TO_PATIENT;
         return true;
      } else if (hasAnyTimedAction(var0.actor)) {
         return true;
      } else {
         holdStill(var0.actor);
         Boolean var1 = callLuaBoolean(
            "NPCFW_queueMedicalCareAction", var0.actor, var0.patient, var0.step.kind.name(), var0.step.primary, var0.step.secondary, var0.step.part
         );
         if (!Boolean.TRUE.equals(var1)) {
            if (++var0.attempts >= 3) {
               finishMedicalSession(var0, false, "vanilla medical action unavailable");
               return false;
            } else {
               return true;
            }
         } else {
            var0.phase = SelfCareCoordinator.MedicalPhase.ACTION;
            var0.actionSeen = true;
            if (var0.directed && var0.patient.isLocalPlayer()) {
               var0.patientAnchorX = var0.patient.getX();
               var0.patientAnchorY = var0.patient.getY();
               var0.patientAnchorZ = NavGrid.levelOf(var0.patient);
               var0.patientAnchored = true;
            }

            setSelfCareTask(var0.actor, "SELF_CARE_PERFORMING_" + var0.step.kind.name());
            return true;
         }
      }
   }

   private static boolean tickMedicalAction(SelfCareCoordinator.MedicalSession var0) {
      String var1 = getVanillaSelfCareKind(var0.actor);
      if (var1 != null) {
         return true;
      } else {
         SelfCareCoordinator.TreatmentStep var2 = nextTreatmentStep(var0.actor, var0.patient, var0.unavailable, var0.requestedBodyPart, var0.directed);
         if (var0.actionSeen && var0.step != null && var0.step.sameTreatment(var2) && ++var0.attempts >= 3) {
            finishMedicalSession(var0, false, "medical action made no progress");
            return false;
         } else {
            if (var0.step == null || !var0.step.sameTreatment(var2)) {
               var0.attempts = 0;
            }

            var0.actionSeen = false;
            var0.patientAnchored = false;
            var0.step = null;
            var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
            return true;
         }
      }
   }

   private static boolean skipMissingMedicalSupply(SelfCareCoordinator.MedicalSession var0, String var1) {
      if (var0 != null && var0.supply != null) {
         var0.unavailable.add(var0.supply.kind);
      }

      releaseMedicalSupply(var0);
      var0.pendingTask = null;
      var0.attempts = 0;
      var0.phase = SelfCareCoordinator.MedicalPhase.PLAN;
      DebugLog.log("[NPCFW] Medical care skipped supply: " + var1);
      return true;
   }

   private static void finishMedicalSession(SelfCareCoordinator.MedicalSession var0, boolean var1, String var2) {
      if (var0 != null) {
         boolean var3 = var0.phase == SelfCareCoordinator.MedicalPhase.RETURN_MOVE || var0.phase == SelfCareCoordinator.MedicalPhase.RETURN_TRANSFER;
         if (!var3 && canReturnMedicalSupplies(var0) && beginMedicalSupplyReturn(var0, var1, var2)) {
            releasePatientSeat(var0);
            cancelVanillaSelfCare(var0.actor);
            var0.actor.getTaskRunner().reset(var0.actor);
            clearSelfCareTask(var0.patient);
            setSelfCareTask(var0.actor, "SELF_CARE_RETURNING_MEDICAL_SUPPLIES");
         } else {
            releaseMedicalSupply(var0);
            releasePatientSeat(var0);
            cancelVanillaSelfCare(var0.actor);
            if (!isDraggingCorpse(var0.actor)) {
               var0.actor.getTaskRunner().reset(var0.actor);
            }

            CAREGIVER_SESSIONS.remove(var0.actor);
            if (var0.directed) {
               DIRECTED_MEDICAL_RESULTS.put(var0.actor, (var1 ? "completed: " : "partial: ") + (var2 != null ? var2 : "medical care ended"));
            }

            SelfCareCoordinator.State var4 = STATES.get(var0.patient);
            if (var4 != null && var4.medicalSession == var0) {
               var4.medicalSession = null;
               var4.medicalCooldown = var1 ? 30 : 60;
               var4.bandageCooldown = Math.max(var4.bandageCooldown, 30);
            }

            clearSelfCareTask(var0.actor);
            clearSelfCareTask(var0.patient);
            DebugLog.log("[NPCFW] Medical care ended patient=" + describe(var0.patient) + " result=" + var2);
         }
      }
   }

   private static void cancelMedicalSession(SelfCareCoordinator.MedicalSession var0, String var1) {
      finishMedicalSession(var0, false, var1);
   }

   private static void releaseMedicalSupply(SelfCareCoordinator.MedicalSession var0) {
      if (var0 != null) {
         for (SelfCareCoordinator.SupplyCandidate var2 : var0.fetchBatch) {
            if (var2 != null) {
               RESERVED_MEDICAL_SUPPLIES.remove(var2.item);
            }
         }

         var0.fetchBatch.clear();
         if (var0.supply != null) {
            RESERVED_MEDICAL_SUPPLIES.remove(var0.supply.item);
         }

         var0.supply = null;
      }
   }

   private static boolean canReturnMedicalSupplies(SelfCareCoordinator.MedicalSession var0) {
      return var0 != null
         && var0.actor != null
         && var0.actor.isAlive()
         && !var0.actor.isAsleep()
         && !isDraggingCorpse(var0.actor)
         && var0.actor.getVehicle() == null
         && !var0.actor.isPossessed()
         && isInsideSafehouse(var0.actor);
   }

   private static boolean needsMedicalTreatment(BodyDamage var0) {
      return needsMedicalTreatment(var0, "", false);
   }

   private static boolean needsMedicalTreatment(BodyDamage var0, String var1, boolean var2) {
      if (var0 != null && var0.getBodyParts() != null) {
         for (BodyPart var4 : var0.getBodyParts()) {
            if (var4 != null && (var1 == null || var1.isEmpty() || bodyPartMatches(var4, var1))) {
               if (!var4.bandaged()) {
                  if (var4.HasInjury()
                     || var4.stitched()
                     || var4.getSplintFactor() > 0.0F
                     || var4.haveBullet()
                     || var4.haveGlass()
                     || var4.isNeedBurnWash()
                     || var4.isInfectedWound()) {
                     return true;
                  }
               } else if (shouldReplaceBandage(var4, var2)
                  || var4.haveBullet()
                  || var4.haveGlass()
                  || var4.isNeedBurnWash()
                  || var4.stitched() && var4.getStitchTime() >= 40.0F
                  || var4.getSplintFactor() > 0.0F && var4.getFractureTime() <= 0.0F) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean shouldReplaceBandage(BodyPart var0, boolean var1) {
      return var1 && var0 != null && var0.isBandageDirty();
   }

   private static boolean hasBodyPart(IsoPlayer var0, String var1) {
      if (var0 != null && var0.getBodyDamage() != null && var0.getBodyDamage().getBodyParts() != null) {
         for (BodyPart var3 : var0.getBodyDamage().getBodyParts()) {
            if (bodyPartMatches(var3, var1)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean bodyPartMatches(BodyPart var0, String var1) {
      if (var0 != null && var0.getType() != null) {
         String var2 = var1 == null ? "" : var1.toLowerCase().replace('_', ' ').replace('-', ' ').trim();
         BodyPartType var3 = var0.getType();
         if (!var2.equals("arm") && !var2.equals("arms")
            || var3 != BodyPartType.UpperArm_L && var3 != BodyPartType.UpperArm_R && var3 != BodyPartType.ForeArm_L && var3 != BodyPartType.ForeArm_R) {
            if (!var2.equals("forearm") && !var2.equals("lower arm") || var3 != BodyPartType.ForeArm_L && var3 != BodyPartType.ForeArm_R) {
               if (!var2.equals("upper arm") || var3 != BodyPartType.UpperArm_L && var3 != BodyPartType.UpperArm_R) {
                  if (!var2.equals("hand") || var3 != BodyPartType.Hand_L && var3 != BodyPartType.Hand_R) {
                     if (!var2.equals("leg") && !var2.equals("legs")
                        || var3 != BodyPartType.UpperLeg_L
                           && var3 != BodyPartType.UpperLeg_R
                           && var3 != BodyPartType.LowerLeg_L
                           && var3 != BodyPartType.LowerLeg_R) {
                        if (!var2.equals("upper leg") && !var2.equals("thigh") || var3 != BodyPartType.UpperLeg_L && var3 != BodyPartType.UpperLeg_R) {
                           if (!var2.equals("lower leg") && !var2.equals("shin") && !var2.equals("calf")
                              || var3 != BodyPartType.LowerLeg_L && var3 != BodyPartType.LowerLeg_R) {
                              if (!var2.equals("foot") || var3 != BodyPartType.Foot_L && var3 != BodyPartType.Foot_R) {
                                 if (!var2.equals("torso") && !var2.equals("chest") && !var2.equals("body")
                                    || var3 != BodyPartType.Torso_Upper && var3 != BodyPartType.Torso_Lower) {
                                    if (!var2.equals("left arm") || var3 != BodyPartType.UpperArm_L && var3 != BodyPartType.ForeArm_L) {
                                       if (!var2.equals("right arm") || var3 != BodyPartType.UpperArm_R && var3 != BodyPartType.ForeArm_R) {
                                          if (!var2.equals("left leg") || var3 != BodyPartType.UpperLeg_L && var3 != BodyPartType.LowerLeg_L) {
                                             if (!var2.equals("right leg") || var3 != BodyPartType.UpperLeg_R && var3 != BodyPartType.LowerLeg_R) {
                                                String var4 = var3 == BodyPartType.Hand_L
                                                   ? "left hand"
                                                   : (
                                                      var3 == BodyPartType.Hand_R
                                                         ? "right hand"
                                                         : (
                                                            var3 == BodyPartType.ForeArm_L
                                                               ? "left forearm"
                                                               : (
                                                                  var3 == BodyPartType.ForeArm_R
                                                                     ? "right forearm"
                                                                     : (
                                                                        var3 == BodyPartType.UpperArm_L
                                                                           ? "left upper arm"
                                                                           : (
                                                                              var3 == BodyPartType.UpperArm_R
                                                                                 ? "right upper arm"
                                                                                 : (
                                                                                    var3 == BodyPartType.UpperLeg_L
                                                                                       ? "left upper leg"
                                                                                       : (
                                                                                          var3 == BodyPartType.UpperLeg_R
                                                                                             ? "right upper leg"
                                                                                             : (
                                                                                                var3 == BodyPartType.LowerLeg_L
                                                                                                   ? "left lower leg"
                                                                                                   : (
                                                                                                      var3 == BodyPartType.LowerLeg_R
                                                                                                         ? "right lower leg"
                                                                                                         : (
                                                                                                            var3 == BodyPartType.Foot_L
                                                                                                               ? "left foot"
                                                                                                               : (
                                                                                                                  var3 == BodyPartType.Foot_R
                                                                                                                     ? "right foot"
                                                                                                                     : var3.name()
                                                                                                                        .toLowerCase()
                                                                                                                        .replace('_', ' ')
                                                                                                               )
                                                                                                         )
                                                                                                   )
                                                                                             )
                                                                                       )
                                                                                 )
                                                                           )
                                                                     )
                                                               )
                                                         )
                                                   );
                                                return var4.equals(var2);
                                             } else {
                                                return true;
                                             }
                                          } else {
                                             return true;
                                          }
                                       } else {
                                          return true;
                                       }
                                    } else {
                                       return true;
                                    }
                                 } else {
                                    return true;
                                 }
                              } else {
                                 return true;
                              }
                           } else {
                              return true;
                           }
                        } else {
                           return true;
                        }
                     } else {
                        return true;
                     }
                  } else {
                     return true;
                  }
               } else {
                  return true;
               }
            } else {
               return true;
            }
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean hasBulletWound(IsoNPC var0) {
      if (var0 != null && var0.getBodyDamage() != null && var0.getBodyDamage().getBodyParts() != null) {
         for (BodyPart var2 : var0.getBodyDamage().getBodyParts()) {
            if (var2 != null && var2.haveBullet()) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean needsInfectedWoundDisinfection(BodyPart var0) {
      return var0 != null && var0.isInfectedWound() && var0.getAlcoholLevel() <= 0.01F;
   }

   private static SelfCareCoordinator.SupplyKind nextMedicalKitSupply(SelfCareCoordinator.MedicalSession var0) {
      for (SelfCareCoordinator.SupplyKind var4 : MEDICAL_KIT_ORDER) {
         if (!var0.unavailable.contains(var4) && carriedMedicalSupplyCount(var0.actor, var4) < requiredMedicalSupplyCount(var0, var4)) {
            return var4;
         }
      }

      return null;
   }

   private static int requiredMedicalSupplyCount(SelfCareCoordinator.MedicalSession var0, SelfCareCoordinator.SupplyKind var1) {
      if (var0 != null && var1 != null && var0.patient != null && var0.patient.getBodyDamage() != null && var0.patient.getBodyDamage().getBodyParts() != null) {
         int var2 = 0;
         int var3 = 0;
         int var4 = 0;
         int var5 = 0;
         boolean var6 = false;
         boolean var7 = false;
         boolean var8 = false;

         for (BodyPart var10 : var0.patient.getBodyDamage().getBodyParts()) {
            if (var10 != null && (var0.requestedBodyPart.isEmpty() || bodyPartMatches(var10, var0.requestedBodyPart))) {
               boolean var11 = var10.bandaged() && (shouldReplaceBandage(var10, var0.directed) || shouldExposeWound(var10, var0.unavailable));
               if ((!var10.bandaged() || var11) && isBandageableInjury(var10)) {
                  var2++;
               }

               if (var10.haveBullet()) {
                  var6 = true;
               }

               if (var10.haveGlass()) {
                  var7 = true;
               }

               if (var10.isNeedBurnWash()) {
                  var3++;
               }

               if ((!var10.bandaged() || var11) && var10.HasInjury() && var10.getAlcoholLevel() <= 0.01F) {
                  var8 = true;
               }

               if (var10.isDeepWounded() && !var10.stitched() && !var10.haveBullet() && !var10.haveGlass()) {
                  var4++;
               }

               if (canSplint(var10) && var10.getFractureTime() > 0.0F && var10.getSplintFactor() <= 0.0F) {
                  var5++;
               }
            }
         }

         switch (var1) {
            case BANDAGE:
               return var2 + var3 + (var0.unavailable.contains(SelfCareCoordinator.SupplyKind.SPLINT) ? var5 : 0);
            case BURN_CLOTH:
               return var3;
            case DISINFECTANT:
               return var8 ? 1 : 0;
            case BULLET_TOOL:
               return var6 ? 1 : 0;
            case GLASS_TOOL:
               return var7 ? 1 : 0;
            case SUTURE:
               return var4;
            case NEEDLE:
            case THREAD:
               return var4 > 0 && var0.unavailable.contains(SelfCareCoordinator.SupplyKind.SUTURE) ? 1 : 0;
            case SPLINT:
               return var5;
            case SPLINT_SUPPORT:
            case RIPPED_SHEET:
               return var5 > 0 && var0.unavailable.contains(SelfCareCoordinator.SupplyKind.SPLINT) ? var5 : 0;
            default:
               return 0;
         }
      } else {
         return 0;
      }
   }

   private static int carriedMedicalSupplyCount(IsoPlayer var0, SelfCareCoordinator.SupplyKind var1) {
      int var2 = 0;
      if (var0 == null) {
         return var2;
      } else {
         for (InventoryItem var4 : collectInventory(var0)) {
            if (matchesMedicalSupply(var4, var1)) {
               var2++;
            }
         }

         return var2;
      }
   }

   private static int selectedMedicalSupplyCount(List<SelfCareCoordinator.SupplyCandidate> var0, SelfCareCoordinator.SupplyKind var1) {
      int var2 = 0;
      if (var0 == null) {
         return var2;
      } else {
         for (SelfCareCoordinator.SupplyCandidate var4 : var0) {
            if (var4 != null && matchesMedicalSupply(var4.item, var1)) {
               var2++;
            }
         }

         return var2;
      }
   }

   private static InventoryItem findMedicalSupplyInContainer(
      ItemContainer var0, SelfCareCoordinator.SupplyKind var1, List<SelfCareCoordinator.SupplyCandidate> var2
   ) {
      if (var0 != null && var0.getItems() != null) {
         for (InventoryItem var4 : var0.getItems()) {
            if (var4 != null && !RESERVED_MEDICAL_SUPPLIES.contains(var4) && matchesMedicalSupply(var4, var1)) {
               boolean var5 = false;

               for (SelfCareCoordinator.SupplyCandidate var7 : var2) {
                  if (var7 != null && var7.item == var4) {
                     var5 = true;
                     break;
                  }
               }

               if (!var5 && var0.isRemoveItemAllowed(var4)) {
                  return var4;
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static SelfCareCoordinator.TreatmentStep nextTreatmentStep(
      IsoNPC var0, IsoPlayer var1, EnumSet<SelfCareCoordinator.SupplyKind> var2, String var3, boolean var4
   ) {
      if (var0 != null && var1 != null && var1.getBodyDamage() != null && var1.getBodyDamage().getBodyParts() != null) {
         SelfCareCoordinator.TreatmentStep var5 = null;
         int var6 = Integer.MIN_VALUE;

         for (BodyPart var8 : var1.getBodyDamage().getBodyParts()) {
            if (var3 == null || var3.isEmpty() || bodyPartMatches(var8, var3)) {
               SelfCareCoordinator.TreatmentStep var9 = treatmentForPart(var0, var1, var8, var2, var4);
               if (var9 != null) {
                  int var10 = woundPriority(var8);
                  if (var5 == null || var10 > var6) {
                     var5 = var9;
                     var6 = var10;
                  }
               }
            }
         }

         return var5;
      } else {
         return null;
      }
   }

   private static SelfCareCoordinator.TreatmentStep treatmentForPart(
      IsoNPC var0, IsoPlayer var1, BodyPart var2, EnumSet<SelfCareCoordinator.SupplyKind> var3, boolean var4
   ) {
      if (var2 == null) {
         return null;
      } else if (var2.bandaged()) {
         return !shouldReplaceBandage(var2, var4) && !shouldExposeWound(var2, var3)
            ? null
            : new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.REMOVE_BANDAGE, var2);
      } else if (var2.stitched() && var2.getStitchTime() >= 40.0F) {
         return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.REMOVE_STITCH, var2);
      } else if (var2.getSplintFactor() > 0.0F && var2.getFractureTime() <= 0.0F) {
         return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.REMOVE_SPLINT, var2);
      } else {
         if (var2.haveBullet()) {
            InventoryItem var5 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.BULLET_TOOL);
            if (var5 != null) {
               return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.REMOVE_BULLET, var2, var5, null);
            }

            if (!var3.contains(SelfCareCoordinator.SupplyKind.BULLET_TOOL)) {
               return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.BULLET_TOOL);
            }
         }

         if (var2.haveGlass()) {
            InventoryItem var13 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.GLASS_TOOL);
            if (var13 != null) {
               return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.REMOVE_GLASS, var2, var13, null);
            } else {
               return !var3.contains(SelfCareCoordinator.SupplyKind.GLASS_TOOL)
                  ? SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.GLASS_TOOL)
                  : new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.REMOVE_GLASS, var2);
            }
         } else if (var2.isNeedBurnWash() && !var3.contains(SelfCareCoordinator.SupplyKind.BURN_CLOTH)) {
            InventoryItem var12 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.BURN_CLOTH);
            return var12 != null
               ? new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.CLEAN_BURN, var2, var12, null)
               : SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.BURN_CLOTH);
         } else if (var2.HasInjury() && var2.getAlcoholLevel() <= 0.01F && !var3.contains(SelfCareCoordinator.SupplyKind.DISINFECTANT)) {
            InventoryItem var11 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.DISINFECTANT);
            return var11 != null
               ? new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.DISINFECT, var2, var11, null)
               : SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.DISINFECTANT);
         } else {
            if (var2.isDeepWounded() && !var2.stitched() && !var2.haveBullet() && !var2.haveGlass()) {
               InventoryItem var8 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.SUTURE);
               if (var8 != null) {
                  return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.STITCH, var2, var8, null);
               }

               if (!var3.contains(SelfCareCoordinator.SupplyKind.SUTURE)) {
                  return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.SUTURE);
               }

               InventoryItem var6 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.NEEDLE);
               InventoryItem var7 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.THREAD);
               if (var6 == null && !var3.contains(SelfCareCoordinator.SupplyKind.NEEDLE)) {
                  return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.NEEDLE);
               }

               if (var7 == null && !var3.contains(SelfCareCoordinator.SupplyKind.THREAD)) {
                  return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.THREAD);
               }

               if (var6 != null && var7 != null) {
                  return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.STITCH, var2, var7, var6);
               }
            }

            if (canSplint(var2) && var2.getFractureTime() > 0.0F && var2.getSplintFactor() <= 0.0F) {
               InventoryItem var9 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.SPLINT);
               if (var9 != null) {
                  return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.SPLINT, var2, var9, null);
               }

               if (!var3.contains(SelfCareCoordinator.SupplyKind.SPLINT)) {
                  return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.SPLINT);
               }

               InventoryItem var14 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.SPLINT_SUPPORT);
               InventoryItem var15 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.RIPPED_SHEET);
               if (var14 == null && !var3.contains(SelfCareCoordinator.SupplyKind.SPLINT_SUPPORT)) {
                  return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.SPLINT_SUPPORT);
               }

               if (var15 == null && !var3.contains(SelfCareCoordinator.SupplyKind.RIPPED_SHEET)) {
                  return SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.RIPPED_SHEET);
               }

               if (var14 != null && var15 != null) {
                  return new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.SPLINT, var2, var15, var14);
               }
            }

            if (isBandageableInjury(var2) && !var3.contains(SelfCareCoordinator.SupplyKind.BANDAGE)) {
               InventoryItem var10 = findTreatmentSupply(var0, var1, SelfCareCoordinator.SupplyKind.BANDAGE);
               return var10 != null
                  ? new SelfCareCoordinator.TreatmentStep(SelfCareCoordinator.TreatmentKind.BANDAGE, var2, var10, null)
                  : SelfCareCoordinator.TreatmentStep.missing(var2, SelfCareCoordinator.SupplyKind.BANDAGE);
            } else {
               return null;
            }
         }
      }
   }

   private static boolean shouldExposeWound(BodyPart var0, EnumSet<SelfCareCoordinator.SupplyKind> var1) {
      if (var0 == null) {
         return false;
      } else if (var0.stitched() && var0.getStitchTime() >= 40.0F) {
         return true;
      } else if (var0.getSplintFactor() > 0.0F && var0.getFractureTime() <= 0.0F) {
         return true;
      } else if (var0.haveGlass()) {
         return true;
      } else if (var0.haveBullet() && !var1.contains(SelfCareCoordinator.SupplyKind.BULLET_TOOL)) {
         return true;
      } else if (var0.isNeedBurnWash() && !var1.contains(SelfCareCoordinator.SupplyKind.BURN_CLOTH)) {
         return true;
      } else {
         return !var0.isDeepWounded()
               || var0.stitched()
               || var1.contains(SelfCareCoordinator.SupplyKind.SUTURE)
                  && (var1.contains(SelfCareCoordinator.SupplyKind.NEEDLE) || var1.contains(SelfCareCoordinator.SupplyKind.THREAD))
            ? canSplint(var0)
               && var0.getFractureTime() > 0.0F
               && var0.getSplintFactor() <= 0.0F
               && (
                  !var1.contains(SelfCareCoordinator.SupplyKind.SPLINT)
                     || !var1.contains(SelfCareCoordinator.SupplyKind.SPLINT_SUPPORT) && !var1.contains(SelfCareCoordinator.SupplyKind.RIPPED_SHEET)
               )
            : true;
      }
   }

   private static int woundPriority(BodyPart var0) {
      if (var0 == null) {
         return 0;
      } else {
         int var1 = var0.bleeding() ? 2000 + Math.max(0, (int)var0.getBleedingTime()) : 0;
         BodyPartType var2 = var0.getType();
         if (var2 == BodyPartType.Neck || var2 == BodyPartType.Head || var2 == BodyPartType.Torso_Upper || var2 == BodyPartType.Torso_Lower) {
            var1 += 900;
         }

         if (var0.haveBullet()) {
            var1 += 800;
         }

         if (var0.haveGlass()) {
            var1 += 600;
         }

         if (var0.isDeepWounded()) {
            var1 += 500;
         }

         if (var0.isNeedBurnWash()) {
            var1 += 400;
         }

         if (var0.getFractureTime() > 0.0F) {
            var1 += 300;
         }

         if (var0.isInfectedWound()) {
            var1 += 250;
         }

         return var1 + Math.max(0, (int)(100.0F - var0.getHealth()));
      }
   }

   private static boolean canSplint(BodyPart var0) {
      if (var0 == null) {
         return false;
      } else {
         BodyPartType var1 = var0.getType();
         return var1 != BodyPartType.Head && var1 != BodyPartType.Torso_Upper && var1 != BodyPartType.Torso_Lower;
      }
   }

   private static InventoryItem findCarriedSupply(IsoPlayer var0, SelfCareCoordinator.SupplyKind var1) {
      if (var0 != null && var1 != null) {
         for (InventoryItem var3 : collectInventory(var0)) {
            if (matchesMedicalSupply(var3, var1)) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static InventoryItem findTreatmentSupply(IsoNPC var0, IsoPlayer var1, SelfCareCoordinator.SupplyKind var2) {
      InventoryItem var3 = findCarriedSupply(var0, var2);
      return var3 == null && var1 != var0 ? findCarriedSupply(var1, var2) : var3;
   }

   private static SelfCareCoordinator.SupplyCandidate findStoredMedicalSupply(IsoNPC var0, SelfCareCoordinator.SupplyKind var1) {
      FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var0 != null && var2 != null && var1 != null) {
         SelfCareCoordinator.SupplyCandidate var3 = null;
         float var4 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var6 : var2.storageAssignments) {
            if (var6 != null && SafehouseStorageAccess.allowsTaking(var6)) {
               ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var6);
               InventoryItem var8 = findMedicalSupply(var7, var1, 0);
               if (var8 != null && var8.getContainer() != null && var8.getContainer().isRemoveItemAllowed(var8) && var0.getInventory().hasRoomFor(var0, var8)) {
                  NPCMoveTargets.Point var9 = NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var7);
                  if (var9 != null) {
                     float var10 = SafehouseStorageAccess.hasRole(var6, "MEDICAL") ? 0.0F : 100000.0F;
                     var10 += NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var9.x, var9.y) + Math.abs(NavGrid.levelOf(var0) - var9.z) * 1000.0F;
                     if (var3 == null || var10 < var4) {
                        var3 = new SelfCareCoordinator.SupplyCandidate(var1, var8, var8.getContainer(), var6);
                        var4 = var10;
                     }
                  }
               }
            }
         }

         return var3;
      } else {
         return null;
      }
   }

   private static InventoryItem findMedicalSupply(ItemContainer var0, SelfCareCoordinator.SupplyKind var1, int var2) {
      if (var0 != null && var0.getItems() != null && var2 <= 6) {
         for (InventoryItem var4 : var0.getItems()) {
            if (var4 != null && !RESERVED_MEDICAL_SUPPLIES.contains(var4)) {
               if (matchesMedicalSupply(var4, var1)) {
                  return var4;
               }

               if (var4 instanceof InventoryContainer) {
                  InventoryItem var5 = findMedicalSupply(((InventoryContainer)var4).getInventory(), var1, var2 + 1);
                  if (var5 != null) {
                     return var5;
                  }
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static boolean matchesMedicalSupply(InventoryItem var0, SelfCareCoordinator.SupplyKind var1) {
      if (var0 != null && var1 != null) {
         String var2 = var0.getType() != null ? var0.getType() : "";
         switch (var1) {
            case BANDAGE:
               return var0.getBandagePower() > 0.0F && !isDirtyBandage(var0);
            case BURN_CLOTH:
               return var0.getBandagePower() >= 2.0F && !isDirtyBandage(var0);
            case DISINFECTANT:
               if (var0.IsDrainable() && var0.getAlcoholPower() == 4.0F) {
                  return true;
               }

               FluidContainer var3 = var0.getFluidContainer();
               return var3 != null
                  && var3.getAmount() > 0.15F
                  && var3.getProperties() != null
                  && var3.getProperties().getAlcohol() / var3.getAmount() + 0.001F >= 0.4F;
            case BULLET_TOOL:
               return var0.hasTag(ItemTag.REMOVE_BULLET) || "Tweezers".equals(var2) || "SutureNeedleHolder".equals(var2);
            case GLASS_TOOL:
               return var0.hasTag(ItemTag.REMOVE_GLASS) || "Tweezers".equals(var2) || "SutureNeedleHolder".equals(var2);
            case SUTURE:
               return "SutureNeedle".equals(var2);
            case NEEDLE:
               return "Needle".equals(var2) || var0.hasTag(ItemTag.SEWING_NEEDLE);
            case THREAD:
               return ("Thread".equals(var2) || var0.hasTag(ItemTag.THREAD)) && var0.getCurrentUsesFloat() > 0.0F;
            case SPLINT:
               return "Splint".equals(var2);
            case SPLINT_SUPPORT:
               return "Plank".equals(var2)
                  || "TreeBranch2".equals(var2)
                  || "WoodenStick2".equals(var2)
                  || "TreeBranch".equals(var2)
                  || "WoodenStick".equals(var2);
            case RIPPED_SHEET:
               return "RippedSheets".equals(var2);
            default:
               return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isInsideSafehouse(IsoNPC var0) {
      FactionBase var1 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var0 != null
         && var1 != null
         && NPCManager.isBaseResident(var0)
         && NavGrid.levelOf(var0) >= Math.min(var1.minZ, var1.maxZ)
         && NavGrid.levelOf(var0) <= Math.max(var1.minZ, var1.maxZ)) {
         int var2 = (int)Math.floor(var0.getX());
         int var3 = (int)Math.floor(var0.getY());

         for (FactionBase.Area var5 : var1.areas) {
            if (var5 != null && var2 >= var5.minX && var2 <= var5.maxX && var3 >= var5.minY && var3 <= var5.maxY) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean isWithinMedicalReach(IsoNPC var0, IsoPlayer var1) {
      if (var0 != null
         && var1 != null
         && NavGrid.levelOf(var0) == NavGrid.levelOf(var1)
         && !(NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.getX(), var1.getY()) > 2.25F)) {
         IsoGridSquare var2 = var0.getSquare();
         IsoGridSquare var3 = var1.getSquare();
         return var2 != null && (var2 == var3 || var3 != null && NavGrid.canStep(var2, var3));
      } else {
         return false;
      }
   }

   private static boolean playerMovedDuringTreatment(SelfCareCoordinator.MedicalSession var0) {
      return var0 != null && var0.directed && var0.patientAnchored && var0.patient != null && var0.patient.isLocalPlayer()
         ? NavGrid.levelOf(var0.patient) != var0.patientAnchorZ
            || NPCMoveTargets.distanceSq(var0.patient.getX(), var0.patient.getY(), var0.patientAnchorX, var0.patientAnchorY) > 0.04F
            || isActuallyMoving(var0.patient)
         : false;
   }

   private static NPCMoveTargets.Point medicalInteractionPoint(IsoNPC var0, IsoPlayer var1) {
      if (var0 != null && var1 != null && var1.getCell() != null && var1.getSquare() != null) {
         int var2 = (int)Math.floor(var1.getX());
         int var3 = (int)Math.floor(var1.getY());
         int var4 = NavGrid.levelOf(var1);
         int[][] var5 = new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
         NPCMoveTargets.Point var6 = null;
         float var7 = Float.MAX_VALUE;

         for (int[] var11 : var5) {
            int var12 = var2 + var11[0];
            int var13 = var3 + var11[1];
            IsoGridSquare var14 = var1.getCell().getGridSquare(var12, var13, var4);
            if (var14 != null && NavGrid.canStep(var14, var1.getSquare())) {
               boolean var15 = var0.getSquare() == var14;

               try {
                  if (!var15 && (!var14.isFree(true) || !var0.canStandAt(var12 + 0.5F, var13 + 0.5F, var4))) {
                     continue;
                  }
               } catch (Throwable var17) {
                  if (!var15 && !var14.hasFloor()) {
                     continue;
                  }
               }

               float var16 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var12 + 0.5F, var13 + 0.5F);
               if (var6 == null || var16 < var7) {
                  var6 = new NPCMoveTargets.Point(var12 + 0.5F, var13 + 0.5F, var4);
                  var7 = var16;
               }
            }
         }

         return var6;
      } else {
         return null;
      }
   }

   public static boolean hasUntreatedBleeding(IsoPlayer var0) {
      return bleedingPart(var0) != null;
   }

   private static BodyPart bleedingPart(IsoPlayer var0) {
      BodyDamage var1 = var0 == null ? null : var0.getBodyDamage();
      if (var1 != null && var1.getBodyParts() != null) {
         for (BodyPart var3 : var1.getBodyParts()) {
            if (var3 != null && !var3.bandaged() && (var3.bleeding() || var3.getBleedingTime() > 0.0F)) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public static boolean isCombatBandaging(IsoPlayer var0) {
      SelfCareCoordinator.State var1 = STATES.get(var0);
      return var1 != null && var1.combatBandageOwned;
   }

   public static String combatBandageStatus(IsoPlayer var0) {
      SelfCareCoordinator.State var1 = STATES.get(var0);
      return var1 == null ? "idle" : var1.combatBandageStatus;
   }

   public static void cancelCombatBandage(IsoPlayer var0) {
      SelfCareCoordinator.State var1 = STATES.get(var0);
      if (var1 != null && var1.combatBandageOwned) {
         callLuaBoolean("NPCFW_cancelCombatBandage", var0);
         var1.combatBandageOwned = "combatBandage".equals(getVanillaSelfCareKind(var0));
         var1.combatBandageStatus = var1.combatBandageOwned ? "cancelling" : "cancelled";
         var1.combatBandageRetryAt = System.currentTimeMillis() + 500L;
      }
   }

   public static boolean tickCombatBandage(IsoPlayer var0, boolean var1) {
      if (var0 == null) {
         return false;
      } else {
         var1 &= !isDraggingCorpse(var0);
         SelfCareCoordinator.State var2 = stateFor(var0);
         long var3 = System.currentTimeMillis();
         if (var2.combatBandageOwned) {
            if (!"combatBandage".equals(getVanillaSelfCareKind(var0))) {
               var2.combatBandageOwned = false;
               var2.combatBandageStatus = "cancelling".equals(var2.combatBandageStatus) ? "cancelled" : "completed";
               var2.combatBandageRetryAt = var3 + 250L;
               return false;
            } else if (var1 && canAutoCare(var0)) {
               holdStill(var0);
               return true;
            } else {
               cancelCombatBandage(var0);
               if (var2.combatBandageOwned) {
                  holdStill(var0);
               }

               return var2.combatBandageOwned;
            }
         } else if (var1 && canAutoCare(var0) && var3 >= var2.combatBandageRetryAt && !hasAnyTimedAction(var0) && !isBusyWithHostileAnimation(var0)) {
            BodyPart var5 = bleedingPart(var0);
            if (var5 == null) {
               return false;
            } else {
               InventoryItem var6 = findBandage(var0);
               var2.combatBandageRetryAt = var3 + 500L;
               if (var6 == null) {
                  var2.combatBandageStatus = "no_supplies";
                  return false;
               } else {
                  prepareForSelfCare(var0);
                  if (!queueVanillaSelfCare(var0, "combatBandage", var6, var5, 1.0F)) {
                     var2.combatBandageStatus = "action_busy";
                     return false;
                  } else {
                     var2.combatBandageOwned = true;
                     var2.combatBandageStatus = "running";
                     holdStill(var0);
                     return true;
                  }
               }
            }
         } else {
            return false;
         }
      }
   }

   private static boolean tryBandage(IsoPlayer var0, SelfCareCoordinator.State var1) {
      BodyDamage var2 = var0.getBodyDamage();
      BodyPart var3 = findBleedingPart(var2);
      if (var3 == null) {
         return false;
      } else {
         InventoryItem var4 = findBandage(var0);
         if (var4 == null) {
            if (var0 instanceof IsoNPC) {
               GibberishBridge.emit((IsoNPC)var0, "Health|Bandage or medical item missing");
            }

            var1.bandageCooldown = 300;
            return false;
         } else {
            try {
               prepareForSelfCare(var0);
               if (queueVanillaSelfCare(var0, "bandage", var4, var3, 1.0F)) {
                  var1.bandageCooldown = 30;
                  DebugLog.log("[NPCFW] SelfCare queued bandage " + describe(var0) + " with " + var4.getFullType());
                  return true;
               }
            } catch (Throwable var6) {
               DebugLog.log("[NPCFW] SelfCare bandage failed: " + var6.getMessage());
            }

            var1.bandageCooldown = 300;
            return false;
         }
      }
   }

   private static BodyPart findBleedingPart(BodyDamage var0) {
      if (var0 != null && var0.getBodyParts() != null) {
         BodyPart var1 = null;
         BodyPart var2 = null;

         for (int var3 = 0; var3 < var0.getBodyParts().size(); var3++) {
            BodyPart var4 = var0.getBodyParts().get(var3);
            if (var4 != null && !var4.bandaged()) {
               if (var4.bleeding()) {
                  if (var4.getBleedingTime() > 0.0F) {
                     return var4;
                  }

                  if (var2 == null) {
                     var2 = var4;
                  }
               }

               if (var1 == null && isBandageableInjury(var4)) {
                  var1 = var4;
               }
            }
         }

         return var2 != null ? var2 : var1;
      } else {
         return null;
      }
   }

   private static boolean isBandageableInjury(BodyPart var0) {
      if (var0 != null && !var0.bandaged()) {
         try {
            return var0.HasInjury() || var0.stitched() || var0.getSplintFactor() > 0.0F;
         } catch (Throwable var2) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean tryDrink(IsoPlayer var0, SelfCareCoordinator.State var1, float var2) {
      ArrayList var3 = collectInventory(var0);
      SelfCareCoordinator.DrinkChoice var4 = findFluidDrink(var3);
      if (var4 != null) {
         if (var2 >= 0.45F && var0 instanceof IsoNPC) {
            GibberishBridge.emit((IsoNPC)var0, "Needs|Very thirsty or urgent water need");
         }

         try {
            float var5 = Math.max(0.05F, var2 * 2.0F);
            float var6 = Math.min(var4.amount, var5);
            float var7 = var6 / var4.amount;
            prepareForSelfCare(var0);
            if (queueVanillaSelfCare(var0, "drinkFluid", var4.item, null, var7)) {
               var1.drinkCooldown = 30;
               DebugLog.log("[NPCFW] SelfCare queued fluid drink " + describe(var0) + " from " + var4.item.getFullType());
               return true;
            }
         } catch (Throwable var9) {
            DebugLog.log("[NPCFW] SelfCare fluid drink failed: " + var9.getMessage());
         }
      }

      Food var10 = findDrinkFood(var3, var2);
      if (var10 != null) {
         if (var2 >= 0.45F && var0 instanceof IsoNPC) {
            GibberishBridge.emit((IsoNPC)var0, "Needs|Very thirsty or urgent water need");
         }

         try {
            prepareForSelfCare(var0);
            if (queueVanillaSelfCare(var0, "eat", var10, null, 1.0F)) {
               var1.drinkCooldown = 30;
               DebugLog.log("[NPCFW] SelfCare queued drink item " + describe(var0) + " from " + var10.getFullType());
               return true;
            }
         } catch (Throwable var8) {
            DebugLog.log("[NPCFW] SelfCare drink item failed: " + var8.getMessage());
         }
      }

      if (var0 instanceof IsoNPC) {
         SelfCareCoordinator.SourceTrip var11 = planAssignedWaterTrip((IsoNPC)var0, var3);
         if (var11 != null && startSourceTrip((IsoNPC)var0, var1, var11)) {
            var1.drinkCooldown = 30;
            return true;
         }
      }

      var1.drinkCooldown = 300;
      if (var2 >= 0.45F && var0 instanceof IsoNPC) {
         GibberishBridge.emit((IsoNPC)var0, "Needs|No water container carried");
      }

      return false;
   }

   private static SelfCareCoordinator.SourceTrip planAssignedWaterTrip(IsoNPC var0, ArrayList<InventoryItem> var1) {
      if (var0 != null && NPCManager.isBaseResident(var0)) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var2 == null) {
            return null;
         } else {
            InventoryItem var3 = findRefillableWaterContainer(var1);
            if (var3 != null) {
               SafehouseWaterSourceAccess.SourceCandidate var4 = SafehouseWaterSourceAccess.nearestUsableSource(
                  var2, var0, var3, null, SafehouseWaterSourceAccess.Usage.DRINKING
               );
               if (var4 != null) {
                  return new SelfCareCoordinator.SourceTrip(var4, var3);
               }
            }

            if (var1 != null) {
               HashSet var8 = new HashSet();
               if (var3 != null) {
                  var8.add(safeFullType(var3));
               }

               for (InventoryItem var6 : var1) {
                  if (var6 != var3 && isRefillableWaterContainer(var6) && var8.add(safeFullType(var6))) {
                     SafehouseWaterSourceAccess.SourceCandidate var7 = SafehouseWaterSourceAccess.nearestUsableSource(
                        var2, var0, var6, null, SafehouseWaterSourceAccess.Usage.DRINKING
                     );
                     if (var7 != null) {
                        return new SelfCareCoordinator.SourceTrip(var7, var6);
                     }
                  }
               }
            }

            SafehouseWaterSourceAccess.SourceCandidate var9 = SafehouseWaterSourceAccess.nearestUsableSource(
               var2, var0, null, SafehouseWaterSourceAccess.Usage.DRINKING
            );
            return var9 != null ? new SelfCareCoordinator.SourceTrip(var9, null) : null;
         }
      } else {
         return null;
      }
   }

   private static String safeFullType(InventoryItem var0) {
      if (var0 == null) {
         return "";
      } else {
         try {
            String var1 = var0.getFullType();
            return var1 != null ? var1 : "";
         } catch (Throwable var2) {
            return "";
         }
      }
   }

   private static InventoryItem findRefillableWaterContainer(ArrayList<InventoryItem> var0) {
      InventoryItem var1 = null;
      float var2 = 0.0F;
      boolean var3 = false;
      if (var0 == null) {
         return null;
      } else {
         for (InventoryItem var5 : var0) {
            if (isRefillableWaterContainer(var5)) {
               FluidContainer var6 = var5.getFluidContainer();
               boolean var7 = isPortableWaterCarrier(var5);
               if (var1 == null || var7 && !var3 || var7 == var3 && var6.getFreeCapacity() > var2) {
                  var1 = var5;
                  var2 = var6.getFreeCapacity();
                  var3 = var7;
               }
            }
         }

         return var1;
      }
   }

   private static boolean isPortableWaterCarrier(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = safeLower(var0.getDisplayCategory());
         String var2 = safeLower(var0.getType());
         return var1.equals("water") || var1.equals("watercontainer") || var2.contains("canteen") || var2.contains("bottle") || var2.contains("flask");
      }
   }

   private static boolean tryMaintainWater(IsoNPC var0, SelfCareCoordinator.State var1) {
      long var2 = System.currentTimeMillis();
      if (var1.waterMaintenanceAfter == 0L) {
         String var8 = var0.getNPCId();
         var1.waterMaintenanceAfter = var2 + Math.floorMod(var8 != null ? var8.hashCode() : System.identityHashCode(var0), 5000);
         return false;
      } else if (var1.drinkCooldown <= 0 && var2 >= var1.waterMaintenanceAfter && isInsideSafehouse(var0)) {
         var1.waterMaintenanceAfter = var2 + 5000L;
         InventoryItem var4 = findRefillableWaterContainer(collectInventory(var0));
         if (var4 != null && isPortableWaterCarrier(var4)) {
            FactionBase var5 = SafehouseManager.getInstance().getBaseForNPC(var0);
            SafehouseWaterSourceAccess.SourceCandidate var6 = SafehouseWaterSourceAccess.nearestUsableSource(
               var5, var0, var4, null, SafehouseWaterSourceAccess.Usage.DRINKING
            );
            if (var6 == null) {
               return false;
            } else {
               SelfCareCoordinator.SourceTrip var7 = new SelfCareCoordinator.SourceTrip(var6, var4);
               var7.fillOnly = var0.getStats().get(CharacterStat.THIRST) < 0.12F;
               return startSourceTrip(var0, var1, var7);
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static InventoryItem findDirectedRefillableWaterContainer(ArrayList<InventoryItem> var0) {
      InventoryItem var1 = null;
      float var2 = 0.0F;
      if (var0 == null) {
         return null;
      } else {
         for (InventoryItem var4 : var0) {
            FluidContainer var5;
            try {
               var5 = var4 != null ? var4.getFluidContainer() : null;
            } catch (Throwable var7) {
               continue;
            }

            if (var5 != null
               && !var5.isFull()
               && !(var5.getFreeCapacity() < 0.05F)
               && (var5.isEmpty() || isSafeDrinkFluid(var5))
               && var5.getFreeCapacity() > var2) {
               var1 = var4;
               var2 = var5.getFreeCapacity();
            }
         }

         return var1;
      }
   }

   private static boolean isRefillableWaterContainer(InventoryItem var0) {
      if (var0 != null
         && !SafehouseFoodSystem.isUsedReturnItem(var0)
         && !var0.hasTag(ItemTag.EMPTY_CAN)
         && !"TOOLS_COOKING".equals(SafehouseToolRole.storageRoleFor(var0))) {
         FluidContainer var1;
         try {
            var1 = var0.getFluidContainer();
         } catch (Throwable var3) {
            return false;
         }

         if (var1 == null || var1.isFull() || var1.getFreeCapacity() < 0.05F) {
            return false;
         } else {
            return !var1.isEmpty() && !isSafeDrinkFluid(var1) ? false : var1.getAmount() < 0.05F;
         }
      } else {
         return false;
      }
   }

   private static boolean startSourceTrip(IsoNPC var0, SelfCareCoordinator.State var1, SelfCareCoordinator.SourceTrip var2) {
      if (var0 != null && var1 != null && var2 != null && var2.source != null && var2.point != null) {
         prepareForSelfCare(var0);
         var1.sourceTrip = var2;
         if (!SafehouseWaterSourceAccess.canReachSource(var0, var2.source)) {
            NPCTask var3 = NPCMoveTargets.moveToPreciseInteractionPoint(var2.point, "selfCareAssignedWater");
            if (var3 == null) {
               var1.sourceTrip = null;
               return false;
            }

            NPCMoveTargets.markWalkOnly(var3);
            var0.getTaskRunner().addTask(var0, var3);
            var2.moveTask = var3;
         }

         setSelfCareTask(var0, var2.item != null ? "SELF_CARE_REFILLING_WATER" : "SELF_CARE_GETTING_DRINK");
         DebugLog.log(
            "[NPCFW] SelfCare assigned-water trip "
               + describe(var0)
               + " mode="
               + (var2.item != null ? "refill" : "direct")
               + " source="
               + (var2.assignment != null ? var2.assignment.key : "explicit fixture")
         );
         return true;
      } else {
         return false;
      }
   }

   private static boolean handleSourceTrip(IsoPlayer var0, SelfCareCoordinator.State var1) {
      SelfCareCoordinator.SourceTrip var2 = var1 != null ? var1.sourceTrip : null;
      if (var0 instanceof IsoNPC && var2 != null) {
         IsoNPC var3 = (IsoNPC)var0;
         if (var2.actionQueued) {
            var1.sourceTrip = null;
            boolean var6;
            if (var2.item != null) {
               FluidContainer var8 = var2.item.getFluidContainer();
               var6 = isSafeDrinkFluid(var8) && var8.getAmount() >= 0.05F;
               var1.drinkCooldown = var2.fillOnly ? 300 : (var6 ? 0 : 300);
            } else {
               Stats var9 = var0.getStats();
               var6 = var9 != null && var9.get(CharacterStat.THIRST) < 0.12F;
               var1.drinkCooldown = var6 ? 30 : 300;
            }

            clearSelfCareTask(var3);
            if (var2.directed) {
               DIRECTED_WATER_RESULTS.put(var3, var6 ? "completed" : "failed");
            }

            DebugLog.log(
               "[NPCFW] SelfCare assigned-water trip "
                  + (var6 ? "complete " : "ended without relief ")
                  + describe(var3)
                  + " mode="
                  + (var2.item != null ? "refill" : "direct")
            );
            return false;
         } else {
            FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var3);
            if ((
                  var2.assignment == null
                     || SafehouseWaterSourceAccess.isAssigned(var4, var2.assignment)
                        && SafehouseWaterSourceAccess.allows(var2.assignment, SafehouseWaterSourceAccess.Usage.DRINKING)
               )
               && SafehouseWaterSourceAccess.isSafeDrinkingSource(var2.source)) {
               if (var2.moveTask != null && var2.moveTask.isActive()) {
                  pauseJobsForSelfCare(var3);
                  setSelfCareTask(var3, var2.item != null ? "SELF_CARE_REFILLING_WATER" : "SELF_CARE_GETTING_DRINK");
                  return true;
               } else if (var2.moveTask != null && var2.moveTask.status != NPCTask.Status.COMPLETED) {
                  failSourceTrip(var3, var1, "could not reach assigned drinking source");
                  return false;
               } else if (SafehouseWaterSourceAccess.canReachSource(var3, var2.source)) {
                  prepareForSelfCare(var3);
                  Boolean var7 = callLuaBoolean("NPCFW_queueWaterSourceSelfCare", var3, var2.source, var2.item);
                  if (!Boolean.TRUE.equals(var7)) {
                     failSourceTrip(var3, var1, "vanilla water action was unavailable");
                     return false;
                  } else {
                     var2.actionQueued = true;
                     var1.drinkCooldown = 30;
                     setSelfCareTask(var3, var2.item != null ? "SELF_CARE_REFILLING_WATER" : "SELF_CARE_DRINKING_AT_SOURCE");
                     return true;
                  }
               } else if (++var2.attempts >= 2) {
                  failSourceTrip(var3, var1, "assigned drinking source was not reachable at arrival");
                  return false;
               } else {
                  NPCTask var5 = NPCMoveTargets.moveToPreciseInteractionPoint(var2.point, "selfCareAssignedWaterRetry");
                  if (var5 == null) {
                     failSourceTrip(var3, var1, "assigned drinking source has no interaction point");
                     return false;
                  } else {
                     NPCMoveTargets.markWalkOnly(var5);
                     var3.getTaskRunner().addTask(var3, var5);
                     var2.moveTask = var5;
                     return true;
                  }
               }
            } else {
               failSourceTrip(var3, var1, "assigned drinking source became unavailable");
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static void failSourceTrip(IsoNPC var0, SelfCareCoordinator.State var1, String var2) {
      if (var1 != null && var1.sourceTrip != null && var1.sourceTrip.directed) {
         DIRECTED_WATER_RESULTS.put(var0, "failed");
      }

      cancelSourceTrip(var0, var1);
      if (var1 != null) {
         var1.drinkCooldown = 300;
      }

      GibberishBridge.emit(
         var0,
         var2 != null && var2.contains("permitted") ? "Needs|Assigned water is not permitted for drinking" : "Needs|Assigned water source cannot be reached"
      );
      DebugLog.log("[NPCFW] SelfCare assigned-water trip failed " + describe(var0) + ": " + var2);
   }

   private static void cancelSourceTrip(IsoPlayer var0, SelfCareCoordinator.State var1) {
      SelfCareCoordinator.SourceTrip var2 = var1 != null ? var1.sourceTrip : null;
      if (var2 != null) {
         if (var0 instanceof IsoNPC && var2.directed && "running".equals(DIRECTED_WATER_RESULTS.get(var0))) {
            DIRECTED_WATER_RESULTS.put((IsoNPC)var0, "failed");
         }

         if (var0 instanceof IsoNPC && var2.moveTask != null) {
            IsoNPC var3 = (IsoNPC)var0;
            if (var3.getTaskRunner().getActiveTask() == var2.moveTask) {
               var3.getTaskRunner().cancelActive(var3);
            } else {
               var3.getTaskRunner().getTaskQueue().remove(var2.moveTask);
               if (var2.moveTask.isActive()) {
                  var2.moveTask.cancel();
               }
            }
         }

         var1.sourceTrip = null;
         if (var0 instanceof IsoNPC) {
            clearSelfCareTask((IsoNPC)var0);
         }
      }
   }

   private static boolean tryEat(IsoPlayer var0, SelfCareCoordinator.State var1, float var2) {
      Food var3 = findFood(collectInventory(var0), var2);
      if (var3 == null) {
         var1.eatCooldown = 300;
         if (var2 >= 0.45F && var0 instanceof IsoNPC) {
            GibberishBridge.emit((IsoNPC)var0, "Needs|No permitted food available");
         }

         return false;
      } else {
         if (var2 >= 0.45F && var0 instanceof IsoNPC) {
            GibberishBridge.emit((IsoNPC)var0, "Needs|Very hungry or urgent food need");
         }

         try {
            float var4 = hungerRelief(var3);
            float var5 = eatPercentageForHunger(var2, var4);
            prepareForSelfCare(var0, canKeepFollowingWhileEating(var0));
            if (queueVanillaSelfCare(var0, "eat", var3, null, var5)) {
               var1.eatCooldown = 30;
               DebugLog.log("[NPCFW] SelfCare queued eat " + describe(var0) + " food=" + var3.getFullType() + " portion=" + var5);
               return true;
            }
         } catch (Throwable var6) {
            DebugLog.log("[NPCFW] SelfCare eat failed: " + var6.getMessage());
         }

         var1.eatCooldown = 300;
         return false;
      }
   }

   static float eatPercentageForHunger(float var0, float var1) {
      return var1 <= 1.0E-4F ? 1.0F : Math.max(0.0F, Math.min(1.0F, var0 / var1));
   }

   private static InventoryItem findBandage(IsoPlayer var0) {
      InventoryItem var1 = null;
      float var2 = -1.0F;
      ArrayList var3 = collectInventory(var0);

      for (int var4 = 0; var4 < var3.size(); var4++) {
         InventoryItem var5 = (InventoryItem)var3.get(var4);
         if (var5 != null && !(var5.getBandagePower() <= 0.0F) && !isDirtyBandage(var5)) {
            float var6 = var5.getBandagePower();
            if (var1 == null || var6 > var2) {
               var1 = var5;
               var2 = var6;
            }
         }
      }

      return var1;
   }

   private static SelfCareCoordinator.DrinkChoice findFluidDrink(ArrayList<InventoryItem> var0) {
      SelfCareCoordinator.DrinkChoice var1 = null;

      for (int var2 = 0; var2 < var0.size(); var2++) {
         InventoryItem var3 = (InventoryItem)var0.get(var2);
         if (var3 != null && !SafehouseFoodSystem.isUsedReturnItem(var3)) {
            FluidContainer var4 = var3.getFluidContainer();
            if (isSafeDrinkFluid(var4)) {
               float var5 = var4.getAmount();
               if (!(var5 < 0.05F)
                  && (
                     var1 == null
                        || isPortableWaterCarrier(var3) && !isPortableWaterCarrier(var1.item)
                        || isPortableWaterCarrier(var3) == isPortableWaterCarrier(var1.item) && var5 < var1.amount
                  )) {
                  var1 = new SelfCareCoordinator.DrinkChoice(var3, var5);
               }
            }
         }
      }

      return var1;
   }

   private static Food findDrinkFood(ArrayList<InventoryItem> var0, float var1) {
      Food var2 = null;
      float var3 = Float.MAX_VALUE;
      Food var4 = null;
      float var5 = 0.0F;
      float var6 = Math.max(0.02F, var1 - 0.04F);

      for (int var7 = 0; var7 < var0.size(); var7++) {
         InventoryItem var8 = (InventoryItem)var0.get(var7);
         if (var8 instanceof Food) {
            Food var9 = (Food)var8;
            if (isSafeFood(var9) && !(var9.getThirstChange() >= -0.001F) && !isLikelyAlcoholic(var9)) {
               float var10 = -var9.getThirstChange();
               if (var10 >= var6 && var10 < var3) {
                  var2 = var9;
                  var3 = var10;
               }

               if (var10 > var5) {
                  var4 = var9;
                  var5 = var10;
               }
            }
         }
      }

      return var2 != null ? var2 : var4;
   }

   private static Food findFood(ArrayList<InventoryItem> var0, float var1) {
      Food var2 = null;
      float var3 = Float.MAX_VALUE;
      Food var4 = null;
      float var5 = 0.0F;
      float var6 = Math.max(0.03F, var1 - 0.05F);

      for (int var7 = 0; var7 < var0.size(); var7++) {
         InventoryItem var8 = (InventoryItem)var0.get(var7);
         if (var8 instanceof Food) {
            Food var9 = (Food)var8;
            float var10 = hungerRelief(var9);
            if (isSafeFood(var9) && !(var10 <= 0.0F) && !isLikelyAlcoholic(var9)) {
               if (var10 >= var6 && var10 < var3) {
                  var2 = var9;
                  var3 = var10;
               }

               if (var10 > var5) {
                  var4 = var9;
                  var5 = var10;
               }
            }
         }
      }

      return var2 != null ? var2 : var4;
   }

   private static boolean isSafeDrinkFluid(FluidContainer var0) {
      if (var0 == null || var0.isEmpty() || var0.isTainted()) {
         return false;
      } else {
         return !var0.isCategory(FluidCategory.Hazardous) && !var0.isCategory(FluidCategory.Alcoholic)
            ? var0.isWaterSource() || var0.isCategory(FluidCategory.Beverage)
            : false;
      }
   }

   private static boolean isSafeFood(Food var0) {
      if (var0 == null) {
         return false;
      } else if (var0.isRotten() || var0.isTainted() || var0.isPoison() || var0.getPoisonPower() > 0) {
         return false;
      } else {
         return var0.isBurnt() ? false : !var0.isbDangerousUncooked() || var0.isCooked();
      }
   }

   private static float hungerRelief(Food var0) {
      if (var0 == null) {
         return 0.0F;
      } else {
         float var1 = Math.max(0.0F, -var0.getHungerChange());
         if (var1 > 0.001F) {
            return var1;
         } else {
            String var2 = var0.getOpeningRecipe();
            return var2 != null && !var2.trim().isEmpty() ? 0.25F : 0.0F;
         }
      }
   }

   private static boolean isLikelyAlcoholic(Food var0) {
      String var1 = safeLower(var0.getFullType());
      String var2 = safeLower(var0.getType());
      return var1.contains("beer")
         || var1.contains("wine")
         || var1.contains("whiskey")
         || var1.contains("whisky")
         || var1.contains("bourbon")
         || var1.contains("vodka")
         || var1.contains("tequila")
         || var2.contains("beer")
         || var2.contains("wine")
         || var2.contains("whiskey")
         || var2.contains("whisky")
         || var2.contains("bourbon")
         || var2.contains("vodka")
         || var2.contains("tequila");
   }

   private static boolean isDirtyBandage(InventoryItem var0) {
      String var1 = safeLower(var0.getFullType());
      String var2 = safeLower(var0.getType());
      return var1.contains("dirty") || var1.contains("bloody") || var2.contains("dirty") || var2.contains("bloody");
   }

   private static ArrayList<InventoryItem> collectInventory(IsoPlayer var0) {
      ArrayList var1 = new ArrayList();
      collectInventory(var0.getInventory(), var1, 0);
      return var1;
   }

   private static void collectInventory(ItemContainer var0, ArrayList<InventoryItem> var1, int var2) {
      if (var0 != null && var2 <= 6 && var0.getItems() != null) {
         ArrayList var3 = var0.getItems();

         for (int var4 = 0; var4 < var3.size(); var4++) {
            InventoryItem var5 = (InventoryItem)var3.get(var4);
            if (var5 != null) {
               var1.add(var5);
               if (var5 instanceof InventoryContainer) {
                  ItemContainer var6 = ((InventoryContainer)var5).getInventory();
                  collectInventory(var6, var1, var2 + 1);
               }
            }
         }
      }
   }

   private static void holdStill(IsoPlayer var0) {
      try {
         NPCMovementUtil.stopMovement(var0);
      } catch (Throwable var6) {
      }

      try {
         NPCMovementUtil.exitCombatStance(var0);
      } catch (Throwable var5) {
      }

      try {
         var0.setIsAiming(false);
      } catch (Throwable var4) {
      }

      try {
         var0.setDoShove(false);
      } catch (Throwable var3) {
      }

      try {
         var0.setInitiateAttack(false);
      } catch (Throwable var2) {
      }
   }

   private static boolean canKeepFollowingWhileEating(IsoPlayer var0) {
      if (!(var0 instanceof IsoNPC)) {
         return false;
      } else {
         IsoNPC var1 = (IsoNPC)var0;
         Blackboard var2 = var1.getBlackboard();
         return NPCManager.isActivePartyMember(var1)
            && var1.getNPCData() != null
            && var1.getNPCData().directOrder == null
            && var2 != null
            && var2.getOrder() == Blackboard.OrderType.FOLLOW
            && var2.getFollowTarget() != null;
      }
   }

   private static void prepareForSelfCare(IsoPlayer var0) {
      prepareForSelfCare(var0, false);
   }

   private static void prepareForSelfCare(IsoPlayer var0, boolean var1) {
      if (!var1) {
         holdStill(var0);
      }

      if (var0 instanceof IsoNPC) {
         IsoNPC var2 = (IsoNPC)var0;
         SafehouseSocialSystem.preemptForBasicNeed(var2);
         SafehouseLeisureSystem.preemptForBasicNeed(var2);
         pauseJobsForSelfCare(var2);
         if (!var1) {
            try {
               var2.getTaskRunner().reset(var2);
            } catch (Throwable var4) {
            }
         }
      }
   }

   private static void pauseJobsForSelfCare(IsoNPC var0) {
      if (var0 != null) {
         if (SafehouseFoodSystem.hasActiveRuntimeWork(var0)) {
            SafehouseFoodSystem.tick(var0, 0.0F, true);
         }

         try {
            SafehouseLumberjackJob.pauseForExternalAction(var0, "LUMBERJACK_PAUSED_SELF_CARE");
         } catch (Throwable var7) {
         }

         try {
            SafehouseFarmCareJob.pauseForExternalAction(var0, "FARM_CARE_PAUSED_SELF_CARE");
         } catch (Throwable var6) {
         }

         try {
            SafehouseFarmProductionJob.pauseForExternalAction(var0, "FARM_PRODUCTION_PAUSED_SELF_CARE");
         } catch (Throwable var5) {
         }

         try {
            SafehouseFarmerJob.pauseForExternalAction(var0, "FARM_WATERING_PAUSED_SELF_CARE");
         } catch (Throwable var4) {
         }

         try {
            SafehouseHaulerJob.pauseForExternalAction(var0, "HAUL_PAUSED_SELF_CARE");
         } catch (Throwable var3) {
         }

         try {
            SafehouseGuardJob.pauseForExternalAction(var0, "GUARD_ARMING_PAUSED_SELF_CARE");
         } catch (Throwable var2) {
         }
      }
   }

   private static void setSelfCareTask(IsoPlayer var0, String var1) {
      if (var0 instanceof IsoNPC && ((IsoNPC)var0).getNPCData() != null) {
         ((IsoNPC)var0).getNPCData().currentSafehouseTask = var1 != null ? var1 : "SELF_CARE";
      }
   }

   private static void clearSelfCareTask(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)var0;
         if (var1.getNPCData() != null) {
            String var2 = var1.getNPCData().currentSafehouseTask;
            if (var2 != null && var2.startsWith("SELF_CARE")) {
               var1.getNPCData().currentSafehouseTask = "IDLE";
            }
         }
      }
   }

   private static String describe(IsoPlayer var0) {
      try {
         String var1 = var0.getUsername();
         if (var1 != null && !var1.isEmpty()) {
            return var1;
         }
      } catch (Throwable var2) {
      }

      return String.valueOf(var0);
   }

   private static String safeLower(String var0) {
      return var0 == null ? "" : var0.toLowerCase();
   }

   private static boolean hasAnyTimedAction(IsoPlayer var0) {
      try {
         return var0.getCharacterActions() != null && !var0.getCharacterActions().isEmpty();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static String getVanillaSelfCareKind(IsoPlayer var0) {
      String var1 = callLuaString("NPCFW_getSelfCareActionKind", var0);
      return var1 != null && !var1.isEmpty() ? var1 : null;
   }

   private static void cancelVanillaSelfCare(IsoPlayer var0) {
      callLuaBoolean("NPCFW_cancelSelfCareAction", var0);
   }

   private static boolean queueVanillaSelfCare(IsoPlayer var0, String var1, InventoryItem var2, BodyPart var3, float var4) {
      SelfCareCoordinator.State var5 = var0 instanceof IsoNPC && "eat".equals(var1) ? stateFor(var0) : null;
      if (var5 != null && var5.mealInventoryBefore == null) {
         beginMealUse((IsoNPC)var0, var5, var2);
      }

      Boolean var6 = callLuaBoolean("NPCFW_queueSelfCareAction", var0, var1, var2, var3, (double)var4);
      if (!Boolean.TRUE.equals(var6) && var5 != null) {
         settleMealUse((IsoNPC)var0, var5);
      }

      return Boolean.TRUE.equals(var6);
   }

   private static void beginMealUse(IsoNPC var0, SelfCareCoordinator.State var1, InventoryItem var2) {
      var1.mealInventoryBefore = Collections.newSetFromMap(new IdentityHashMap<>());
      var1.mealInventoryBefore.addAll(collectInventory(var0));
      var1.mealItem = var2;
      String var3 = var2 != null ? var2.getReplaceOnUse() : null;
      var1.mealReplacementType = var3 != null && var3.indexOf(46) < 0 ? var2.getModule() + "." + var3 : var3;
      var1.sharedMealUse = SafehouseFoodSystem.isSharedMeal(var2);
   }

   private static void settleMealUse(IsoNPC var0, SelfCareCoordinator.State var1) {
      if (var1.mealInventoryBefore != null) {
         boolean var2 = var0.getStats() != null && var0.getStats().get(CharacterStat.HUNGER) < 0.15F;

         for (InventoryItem var4 : collectInventory(var0)) {
            if (!var1.mealInventoryBefore.contains(var4)) {
               if (var4 instanceof Food && var1.sharedMealUse) {
                  SafehouseFoodSystem.markSharedMeal(var4);
                  if (var2) {
                     SafehouseFoodSystem.queueUsedItemReturn(var0, var4);
                  }
               } else if (SafehouseFoodSystem.isSpentMealItem(var4)
                  || !(var4 instanceof Food) && var1.mealReplacementType != null && var1.mealReplacementType.equalsIgnoreCase(var4.getFullType())) {
                  SafehouseFoodSystem.queueUsedItemReturn(var0, var4);
               }
            }
         }

         if (var1.sharedMealUse && var2) {
            SafehouseFoodSystem.queueUsedItemReturn(var0, var1.mealItem);
         }

         var1.mealInventoryBefore = null;
         var1.mealItem = null;
         var1.mealReplacementType = null;
         var1.sharedMealUse = false;
      }
   }

   private static Boolean callLuaBoolean(String var0, Object... var1) {
      Object var2 = callLuaFirst(var0, var1);
      return var2 instanceof Boolean ? (Boolean)var2 : null;
   }

   private static String callLuaString(String var0, Object... var1) {
      Object var2 = callLuaFirst(var0, var1);
      return var2 instanceof String ? (String)var2 : null;
   }

   private static Object callLuaFirst(String var0, Object... var1) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var2 = LuaManager.env.rawget(var0);
            if (var2 == null) {
               return null;
            } else {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var1);
               return var3 != null && var3.isSuccess() && var3.size() > 0 ? var3.get(0) : null;
            }
         } else {
            return null;
         }
      } catch (Throwable var4) {
         DebugLog.log("[NPCFW] SelfCare Lua call failed " + var0 + ": " + var4.getMessage());
         return null;
      }
   }

   private static final class DrinkChoice {
      final InventoryItem item;
      final float amount;

      DrinkChoice(InventoryItem var1, float var2) {
         this.item = var1;
         this.amount = var2;
      }
   }

   private static enum MedicalPhase {
      PATIENT_SEAT_MOVE,
      PATIENT_SEAT,
      PLAN,
      FETCH_MOVE,
      FETCH_TRANSFER,
      MOVE_TO_PATIENT,
      QUEUE_ACTION,
      ACTION,
      RETURN_MOVE,
      RETURN_TRANSFER;
   }

   private static final class MedicalSession {
      final IsoPlayer patient;
      IsoNPC actor;
      SelfCareCoordinator.MedicalPhase phase = SelfCareCoordinator.MedicalPhase.PLAN;
      SelfCareCoordinator.TreatmentStep step;
      SelfCareCoordinator.SupplyCandidate supply;
      SelfCareCoordinator.SupplyCandidate returnSupply;
      NPCTask pendingTask;
      final EnumSet<SelfCareCoordinator.SupplyKind> unavailable = EnumSet.noneOf(SelfCareCoordinator.SupplyKind.class);
      final ArrayList<SelfCareCoordinator.SupplyCandidate> fetchBatch = new ArrayList<>();
      final ArrayList<SelfCareCoordinator.SupplyCandidate> borrowedSupplies = new ArrayList<>();
      int attempts;
      boolean actionSeen;
      boolean directed;
      boolean allowStoredSupplies = true;
      String requestedBodyPart = "";
      boolean kitPrepared;
      boolean treatmentComplete;
      String finishReason;
      IsoObject patientSeat;
      NPCTask patientSeatMoveTask;
      boolean patientSeatQueued;
      String patientSeatOwner;
      long patientSeatDeadlineMs;
      float patientAnchorX;
      float patientAnchorY;
      int patientAnchorZ;
      boolean patientAnchored;

      MedicalSession(IsoPlayer var1, IsoNPC var2) {
         this.patient = var1;
         this.actor = var2;
      }
   }

   private static final class SourceTrip {
      final FactionBase.WaterSourceAssignment assignment;
      final IsoObject source;
      final NPCMoveTargets.Point point;
      final InventoryItem item;
      NPCTask moveTask;
      int attempts;
      boolean actionQueued;
      boolean fillOnly;
      boolean directed;

      SourceTrip(SafehouseWaterSourceAccess.SourceCandidate var1, InventoryItem var2) {
         this.assignment = var1.assignment;
         this.source = var1.object;
         this.point = var1.point;
         this.item = var2;
      }

      SourceTrip(FactionBase.WaterSourceAssignment var1, IsoObject var2, NPCMoveTargets.Point var3, InventoryItem var4) {
         this.assignment = var1;
         this.source = var2;
         this.point = var3;
         this.item = var4;
      }
   }

   private static final class State {
      int bandageCooldown = 0;
      boolean combatBandageOwned;
      String combatBandageStatus = "idle";
      long combatBandageRetryAt;
      int medicalCooldown = 0;
      int drinkCooldown = 0;
      int eatCooldown = 0;
      SelfCareCoordinator.SourceTrip sourceTrip;
      long waterMaintenanceAfter;
      Set<InventoryItem> mealInventoryBefore;
      InventoryItem mealItem;
      String mealReplacementType;
      boolean sharedMealUse;
      SelfCareCoordinator.MedicalSession medicalSession;

      void tickCooldowns() {
         if (this.bandageCooldown > 0) {
            this.bandageCooldown--;
         }

         if (this.medicalCooldown > 0) {
            this.medicalCooldown--;
         }

         if (this.drinkCooldown > 0) {
            this.drinkCooldown--;
         }

         if (this.eatCooldown > 0) {
            this.eatCooldown--;
         }
      }
   }

   private static final class SupplyCandidate {
      final SelfCareCoordinator.SupplyKind kind;
      final InventoryItem item;
      final ItemContainer source;
      final FactionBase.StorageAssignment storage;

      SupplyCandidate(SelfCareCoordinator.SupplyKind var1, InventoryItem var2, ItemContainer var3, FactionBase.StorageAssignment var4) {
         this.kind = var1;
         this.item = var2;
         this.source = var3;
         this.storage = var4;
      }
   }

   private static enum SupplyKind {
      BANDAGE,
      BURN_CLOTH,
      DISINFECTANT,
      BULLET_TOOL,
      GLASS_TOOL,
      SUTURE,
      NEEDLE,
      THREAD,
      SPLINT,
      SPLINT_SUPPORT,
      RIPPED_SHEET;
   }

   private static enum TreatmentKind {
      REMOVE_BANDAGE,
      REMOVE_BULLET,
      REMOVE_GLASS,
      CLEAN_BURN,
      DISINFECT,
      STITCH,
      REMOVE_STITCH,
      SPLINT,
      REMOVE_SPLINT,
      BANDAGE;
   }

   private static final class TreatmentStep {
      final SelfCareCoordinator.TreatmentKind kind;
      final BodyPart part;
      final InventoryItem primary;
      final InventoryItem secondary;
      final SelfCareCoordinator.SupplyKind missing;

      TreatmentStep(SelfCareCoordinator.TreatmentKind var1, BodyPart var2) {
         this(var1, var2, null, null, null);
      }

      TreatmentStep(SelfCareCoordinator.TreatmentKind var1, BodyPart var2, InventoryItem var3, InventoryItem var4) {
         this(var1, var2, var3, var4, null);
      }

      private TreatmentStep(SelfCareCoordinator.TreatmentKind var1, BodyPart var2, InventoryItem var3, InventoryItem var4, SelfCareCoordinator.SupplyKind var5) {
         this.kind = var1;
         this.part = var2;
         this.primary = var3;
         this.secondary = var4;
         this.missing = var5;
      }

      static SelfCareCoordinator.TreatmentStep missing(BodyPart var0, SelfCareCoordinator.SupplyKind var1) {
         return new SelfCareCoordinator.TreatmentStep(null, var0, null, null, var1);
      }

      boolean sameTreatment(SelfCareCoordinator.TreatmentStep var1) {
         return var1 != null && this.kind == var1.kind && this.part == var1.part;
      }
   }
}
