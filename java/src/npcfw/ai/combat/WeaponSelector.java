package npcfw.ai.combat;

import java.util.ArrayList;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.nodes.MeleeCombatNode;
import npcfw.core.IsoNPC;
import npcfw.nav.NavGrid;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.vehicle.VehicleAccess;
import se.krka.kahlua.integration.LuaReturn;
import zombie.Lua.LuaManager;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;
import zombie.scripting.objects.AmmoType;

public final class WeaponSelector {
   private WeaponSelector() {
   }

   public static void enforceROE(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         enforceROE(var0, ((IsoNPC)var0).getBlackboard());
      }
   }

   public static void enforceROE(IsoPlayer var0, Blackboard var1) {
      if (var0 != null && var1 != null) {
         if (!WeaponRecovery.ownsSelection(var1) && !VehicleAccess.hasTimedActions(var0)) {
            long var2 = System.currentTimeMillis();
            if (!var0.isPerformingAttackAnimation()
               && !var0.isPerformingShoveAnimation()
               && !MeleeCombatNode.isAttackPending(var1, var2)
               && !CombatTactics.get(var1).fire.pending
               && !(var0.getMeleeDelay() > 0.0F)
               && !(var0.getRecoilDelay() > 0.0F)) {
               IsoNPC var4 = var0 instanceof IsoNPC ? (IsoNPC)var0 : null;

               try {
                  InventoryItem var5 = var0.getPrimaryHandItem();
                  HandWeapon var6 = var5 instanceof HandWeapon ? (HandWeapon)var5 : null;
                  HandWeapon var7 = var4 != null ? SafehouseGuardJob.findIssuedFirearm(var4) : null;
                  if (var7 != null && var7.getCondition() > 0 && rangedUsable(var4, var7)) {
                     if (var6 != var7 && !var4.isEquipping(var7)) {
                        equip(var0, var7);
                        return;
                     }

                     return;
                  }

                  if (var4 != null && var4.isEquipping()) {
                     return;
                  }

                  String var8 = CQBMode.appliesTo(var0, var1) ? "ranged" : RulesOfEngagement.normalize(var1.getString("roe", "mixed"));
                  if ("mixed".equals(var8) && selectMixedCombatWeapon(var0, var1, var6, var2)) {
                     return;
                  }

                  if (WeaponRecovery.failed(var1, var6)) {
                     switchToLoadedAlternative(var0, var1, var6);
                     return;
                  }

                  if ((var1.getBool("inCombat", false) || CQBMode.appliesTo(var0, var1))
                     && var6 != null
                     && var6.isRanged()
                     && var6.getCondition() > 0
                     && !CombatTactics.weaponReady(var0)) {
                     return;
                  }

                  boolean var9 = var6 != null && !var6.isRanged() && var6.getCondition() > 0;
                  boolean var10 = var6 != null && var6.isRanged() && var6.getCondition() > 0;
                  if ("mixed".equals(var8)) {
                     if (!var9 && !var10) {
                        HandWeapon var15 = findBestMelee(var0);
                        if (var15 != null) {
                           equip(var0, var15);
                           return;
                        }

                        HandWeapon var16 = findUsableRanged(var0);
                        if (var16 != null) {
                           equip(var0, var16);
                        }

                        return;
                     }

                     return;
                  }

                  if ("ranged".equals(var8)) {
                     HandWeapon var14 = findUsableRanged(var0, var1);
                     if (var10 && rangedUsable(var0, var6)) {
                        if (var14 != null && var14 != var6 && rangedScore(var0, var1, var14) > rangedScore(var0, var1, var6) + 14.0) {
                           equip(var0, var14);
                        }

                        return;
                     }

                     if (var14 != null) {
                        equip(var0, var14);
                        return;
                     }

                     return;
                  }

                  if (var9) {
                     return;
                  }

                  HandWeapon var11 = findBestMelee(var0);
                  if (var11 != null) {
                     equip(var0, var11);
                     return;
                  }

                  if (var10 && rangedUsable(var0, var6)) {
                     return;
                  }

                  HandWeapon var12 = findUsableRanged(var0, var1);
                  if (var12 != null) {
                     equip(var0, var12);
                  }
               } catch (Throwable var13) {
               }
            }
         }
      }
   }

   private static boolean selectMixedCombatWeapon(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      IsoMovingObject var5 = var1.getMovingObject("bestTarget");
      if (!var1.getBool("inCombat", false) || !CombatTargetState.isCombatAttackable(var5)) {
         return false;
      } else if (var3 >= var1.getLong("combat.weaponHoldUntil", 0L) && var3 >= var1.getLong("combat.weaponCheckAt", 0L)) {
         var1.set("combat.weaponCheckAt", var3 + 400L);
         if (!TargetSelector.canObserve(var0, var1, var5)) {
            return true;
         } else {
            float var6 = CombatMath.distance(var0, var5);
            if (var6 <= 1.25F) {
               return true;
            } else {
               boolean var7 = var2 != null && var2.isRanged() && CombatTactics.weaponReady(var0, var2);
               HandWeapon var8 = var2 != null && !var2.isRanged() && var2.getCondition() > 0 ? var2 : findBestMelee(var0);
               float var9 = CombatMath.effectiveMeleeRange(var0, var8);
               float var10 = var0.getStats() == null ? 1.0F : var0.getStats().get(CharacterStat.ENDURANCE);
               boolean var11 = var10 >= 0.45F && CombatTactics.healthFraction(var0) >= 0.65F;
               int var12 = Math.max(1, var1.getInt("enemyCount", 1));
               boolean var13 = NavGrid.levelOf(var0) == NavGrid.levelOf(var5) && !CombatMath.needsDetour(var0, var5);
               CombatTactics.Context var14 = CombatTactics.get(var1);
               boolean var15 = var14.selected != null && var14.selected.target == var5 && var14.selected.hasOpening(var3);
               boolean var16 = var5 instanceof IsoPlayer
                  && var14.selected != null
                  && var14.selected.target == var5
                  && var14.selected.visible
                  && !var14.selected.armed;
               float var17 = var5 instanceof IsoZombie ? (((IsoZombie)var5).speedType == 1 ? 1.8F : 0.75F) : 1.4F;
               boolean var18 = var2 == var8 || var15 || StaggerPressure.arrivalSeconds(var6, var17) >= 0.8F;
               boolean var19 = var8 != null
                  && var11
                  && var12 == 1
                  && var13
                  && var18
                  && var6 <= Math.max(2.5F, var9 + 0.6F)
                  && (var5 instanceof IsoZombie || var16 || var15 && var6 <= var9 + 0.35F);
               if (!var19 || var2 != var8 && var7 && !(var5 instanceof IsoZombie)) {
                  if (var2 == null || !var2.isRanged() || var2.getCondition() <= 0) {
                     if (var6 > Math.max(2.5F, var9 + 1.25F)) {
                        HandWeapon var20 = findLoadedAlternative(var0, var1, null);
                        if (var20 != null && (var5 instanceof IsoPlayer || var12 > 1 || !var11 || var6 > var9 + 3.0F)) {
                           chooseWeapon(var0, var1, var20, var3);
                           return true;
                        }
                     }

                     if ((var2 == null || var2.getCondition() <= 0) && var8 != null) {
                        chooseWeapon(var0, var1, var8, var3);
                     }
                  }

                  return !WeaponRecovery.failed(var1, var2);
               } else {
                  if (var2 != var8) {
                     chooseWeapon(var0, var1, var8, var3);
                  }

                  return true;
               }
            }
         }
      } else {
         return true;
      }
   }

   private static void chooseWeapon(IsoPlayer var0, Blackboard var1, HandWeapon var2, long var3) {
      WeaponRecovery.clear(var0, var1);
      RangedPositioning.clear(var0, var1);
      RangedFlanking.cancel(var0, var1, "weapon_switch", var3);
      NPCVirtualAim.clear(var0, var1);
      var1.set("combat.weaponHoldUntil", var3 + 1800L);
      equip(var0, var2);
   }

   private static HandWeapon findBestMelee(IsoPlayer var0) {
      HandWeapon var1 = null;

      try {
         ArrayList var2 = var0.getInventory().getAllRecurse(var0x -> var0x instanceof HandWeapon);

         for (int var3 = 0; var3 < var2.size(); var3++) {
            InventoryItem var4 = (InventoryItem)var2.get(var3);
            if (var4 instanceof HandWeapon) {
               HandWeapon var5 = (HandWeapon)var4;
               if (!var5.isRanged()
                  && !var5.isBareHands()
                  && var5.getCondition() > 0
                  && (var1 == null || var5.getMaxDamage() * var5.getDamageMod(var0) > var1.getMaxDamage() * var1.getDamageMod(var0))) {
                  var1 = var5;
               }
            }
         }
      } catch (Exception var6) {
      }

      return var1;
   }

   public static HandWeapon findUsableRanged(IsoPlayer var0) {
      return findUsableRanged(var0, null);
   }

   public static HandWeapon findUsableRanged(IsoPlayer var0, Blackboard var1) {
      return findBestRanged(var0, var1, null, false);
   }

   public static boolean switchToLoadedAlternative(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      HandWeapon var3 = findBestRanged(var0, var1, var2, true);
      if (var3 == null) {
         return false;
      } else {
         equip(var0, var3);
         return true;
      }
   }

   public static HandWeapon findLoadedAlternative(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      return "melee".equals(RulesOfEngagement.normalize(var1.getString("roe", "mixed"))) && !CQBMode.appliesTo(var0, var1)
         ? null
         : findBestRanged(var0, var1, var2, true);
   }

   private static HandWeapon findBestRanged(IsoPlayer var0, Blackboard var1, HandWeapon var2, boolean var3) {
      HandWeapon var4 = null;
      double var5 = Double.NEGATIVE_INFINITY;

      try {
         ArrayList var7 = var0.getInventory().getAllRecurse(var0x -> var0x instanceof HandWeapon);

         for (int var8 = 0; var8 < var7.size(); var8++) {
            InventoryItem var9 = (InventoryItem)var7.get(var8);
            if (var9 instanceof HandWeapon) {
               HandWeapon var10 = (HandWeapon)var9;
               if (var10 != var2 && var10.isRanged() && var10.getCondition() > 0) {
                  boolean var11 = isLoaded(var10);
                  boolean var12 = CombatTactics.weaponReady(var0, var10);
                  if (!var3 || var12) {
                     CombatTactics.Context var13 = CombatTactics.peek(var1);
                     if (!var3
                        || var13 == null
                        || var13.selected == null
                        || !var13.selected.confirmed
                        || !(Math.hypot(var13.selected.x - var0.getX(), var13.selected.y - var0.getY()) > RangedWeaponProfile.effectiveRange(var0, var10))) {
                        boolean var14 = hasReloadSupply(var0, var10);
                        if (var12 || var11 || var14) {
                           double var15 = rangedScore(var0, var1, var10, var12, var14 || var11);
                           if (var15 > var5) {
                              var4 = var10;
                              var5 = var15;
                           }
                        }
                     }
                  }
               }
            }
         }
      } catch (Exception var17) {
      }

      return var4;
   }

   public static double rangedWeaponScore(boolean var0, boolean var1, float var2, float var3, float var4, int var5, int var6, int var7, int var8, boolean var9) {
      if (!var0 && !var1) {
         return Double.NEGATIVE_INFINITY;
      } else {
         double var10 = var0 ? 45.0 : 15.0;
         if (var1) {
            var10 += 10.0;
         }

         var10 += Math.max(0.0F, var4) * 8.0 + Math.max(0, var5) * 0.1 - Math.max(0, var6) * 0.18 - Math.max(0, var7) * 0.08;
         if (Float.isFinite(var3)) {
            var10 += var2 >= var3 ? 18.0 - Math.abs(var2 * 0.6F - var3) : -(var3 - var2) * 10.0;
         }

         if (var9) {
            var10 += Math.min(8, Math.max(1, var8)) * 1.5 + Math.max(0, 18 - var6) * 0.35;
         }

         return var10;
      }
   }

   private static double rangedScore(IsoPlayer var0, Blackboard var1, HandWeapon var2) {
      return rangedScore(var0, var1, var2, CombatTactics.weaponReady(var0, var2), isLoaded(var2) || hasReloadSupply(var0, var2));
   }

   private static double rangedScore(IsoPlayer var0, Blackboard var1, HandWeapon var2, boolean var3, boolean var4) {
      float var5 = Float.NaN;
      if (var1 != null && var1.getMovingObject("bestTarget") != null) {
         float var6 = var1.getMovingObject("bestTarget").getX() - var0.getX();
         float var7 = var1.getMovingObject("bestTarget").getY() - var0.getY();
         var5 = (float)Math.sqrt(var6 * var6 + var7 * var7);
      }

      return rangedWeaponScore(
         var3,
         var4,
         RangedWeaponProfile.effectiveRange(var0, var2),
         var5,
         var2.getMaxDamage(),
         var2.getHitChance(),
         var2.getAimingTime(),
         var2.getRecoilDelay(var0),
         var2.getProjectileCount(),
         var1 != null && CQBMode.appliesTo(var0, var1)
      );
   }

   public static boolean rangedUsable(IsoPlayer var0, HandWeapon var1) {
      return isLoaded(var1) || hasReloadSupply(var0, var1);
   }

   public static boolean isLoaded(HandWeapon var0) {
      try {
         if (var0.haveChamber() && var0.isRoundChambered()) {
            return true;
         } else {
            return var0.getMagazineType() != null && !var0.getMagazineType().isEmpty()
               ? var0.isContainsClip() && var0.getCurrentAmmoCount() > 0
               : var0.getCurrentAmmoCount() > 0;
         }
      } catch (Exception var2) {
         return false;
      }
   }

   public static boolean hasReloadSupply(IsoPlayer var0, HandWeapon var1) {
      try {
         ItemContainer var2 = var0.getInventory();
         String var3 = var1.getMagazineType();
         if (var3 != null && !var3.isEmpty()) {
            InventoryItem var4 = var1.getBestMagazine(var0);
            if (var4 != null && var4.getCurrentAmmoCount() > 0) {
               return true;
            }
         }

         if (externalReloadSupply(var0, var1)) {
            return true;
         } else {
            AmmoType var7 = var1.getAmmoType();
            if (var7 == null) {
               return false;
            } else {
               String var5 = var7.getItemKey();
               return var5 != null && !var5.isEmpty() ? var2.getCountTypeRecurse(var5) > 0 : false;
            }
         }
      } catch (Exception var6) {
         return false;
      }
   }

   private static boolean externalReloadSupply(IsoPlayer var0, HandWeapon var1) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var2 = LuaManager.env.rawget("NPCFW_RangedActions_hasReloadSupply");
            if (var2 == null) {
               return false;
            } else {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var0, var1);
               return var3 != null && var3.isSuccess() && var3.size() > 0 && Boolean.TRUE.equals(var3.get(0));
            }
         } else {
            return false;
         }
      } catch (Throwable var4) {
         return false;
      }
   }

   private static void equip(IsoPlayer var0, HandWeapon var1) {
      if (var0 instanceof IsoNPC) {
         ((IsoNPC)var0).equipWithDelay(var1, 25);
      } else {
         InventoryItem var2 = var0.getPrimaryHandItem();
         var0.setPrimaryHandItem(var1);
         if (var1.isTwoHandWeapon()) {
            var0.setSecondaryHandItem(var1);
         } else if (var0.getSecondaryHandItem() == var2) {
            var0.setSecondaryHandItem(null);
         }
      }
   }

   public static boolean hasLoadedRanged(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         InventoryItem var1 = var0.getPrimaryHandItem();
         return var1 instanceof HandWeapon && ((HandWeapon)var1).isRanged() && CombatTactics.weaponReady(var0, (HandWeapon)var1);
      }
   }
}
