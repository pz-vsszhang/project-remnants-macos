package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.Locale;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.core.IsoNPC;
import npcfw.core.NPCBootstrap;
import npcfw.nav.NavMover;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;

public final class CombatStance {
   public static final String AGGRESSIVE = "aggressive";
   public static final String DEFENSIVE = "defensive";
   public static final String PASSIVE = "passive";
   public static final String MOD_DATA_KEY = "npcfwStance";
   private static final float DEFENSIVE_IMMEDIATE_RANGE_SQ = 5.0625F;
   private static final float DEFENSIVE_ATTACK_RANGE_SQ = 64.0F;

   private CombatStance() {
   }

   public static String get(IsoPlayer var0, Blackboard var1) {
      String var2 = normalizeOrNull(var1 != null ? var1.getString("stance", null) : null);
      if (var2 != null) {
         return var2;
      } else {
         var2 = getModDataStance(var0);
         if (var2 != null) {
            return var2;
         } else {
            IsoMovingObject var3 = var1 != null ? var1.getFollowTarget() : null;
            if (var3 instanceof IsoPlayer) {
               try {
                  Object var4 = ((IsoPlayer)var3).getModData().rawget("npcfwGroupStance");
                  var2 = normalizeOrNull(var4 != null ? var4.toString() : null);
                  if (var2 != null) {
                     return var2;
                  }
               } catch (Exception var5) {
               }
            }

            return "defensive";
         }
      }
   }

   public static String effective(IsoPlayer var0, Blackboard var1) {
      String var2 = get(var0, var1);
      if ("passive".equals(var2)) {
         return var2;
      } else if (CQBMode.appliesTo(var0, var1)) {
         return "defensive";
      } else {
         return var0 instanceof IsoNPC
               && NPCFactionRelations.relationBetween(NPCFactionRelations.factionIdFor(var0), "PLAYER") == NPCFactionRelations.Relation.HOSTILE
            ? "aggressive"
            : var2;
      }
   }

   public static void set(IsoPlayer var0, Blackboard var1, String var2) {
      String var3 = normalize(var2);
      if (var1 != null) {
         var1.set("stance", var3);
      }

      if (var0 != null) {
         try {
            var0.getModData().rawset("npcfwStance", var3);
         } catch (Exception var5) {
         }
      }
   }

   public static void apply(IsoPlayer var0, Blackboard var1, String var2) {
      String var3 = get(var0, var1);
      String var4 = normalize(var2);
      set(var0, var1, var4);
      if (!var4.equals(var3)) {
         TargetSelector.clearCombatSelection(var1);
         if (var1 != null) {
            var1.remove("targetScan.fresh");
         }
      }

      if ("passive".equals(var4)) {
         disengage(var0, var1);
      }
   }

   public static String normalize(String var0) {
      String var1 = normalizeOrNull(var0);
      return var1 != null ? var1 : "defensive";
   }

   public static boolean isPassive(IsoPlayer var0, Blackboard var1) {
      return "passive".equals(get(var0, var1));
   }

   public static boolean allowsTarget(String var0, boolean var1, boolean var2, float var3) {
      String var4 = normalize(var0);
      if ("passive".equals(var4)) {
         return false;
      } else {
         return "aggressive".equals(var4) ? true : var1 || var3 <= 5.0625F || var2 && var3 <= 64.0F;
      }
   }

   public static float engagementRange(String var0, boolean var1) {
      String var2 = normalize(var0);
      if ("passive".equals(var2)) {
         return 0.0F;
      } else if ("aggressive".equals(var2)) {
         return var1 ? 15.0F : 8.0F;
      } else {
         return var1 ? 10.0F : 5.0F;
      }
   }

   public static float engagementRange(String var0, IsoPlayer var1) {
      HandWeapon var2 = var1 != null && var1.getPrimaryHandItem() instanceof HandWeapon ? (HandWeapon)var1.getPrimaryHandItem() : null;
      boolean var3 = var2 != null && var2.isRanged();
      float var4 = engagementRange(var0, var3);
      return var4 > 0.0F && var3 ? Math.max(var4, RangedWeaponProfile.effectiveRange(var1, var2)) : var4;
   }

   public static float memoryRange(String var0) {
      String var1 = normalize(var0);
      if ("passive".equals(var1)) {
         return 0.0F;
      } else {
         return "aggressive".equals(var1) ? 10.0F : 6.0F;
      }
   }

   public static void disengage(IsoPlayer var0, Blackboard var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var1);
      ArrayList var3 = var2 != null
            && var0 != null
            && CombatTactics.autonomous(var0)
            && !"passive".equals(effective(var0, var1))
            && CombatTactics.hasAlert(var1)
         ? new ArrayList<>(var2.contacts)
         : null;
      if (var1 != null) {
         CombatTactics.clear(var0, var1);
      }

      TargetSelector.clearCombatSelection(var1);
      if (var3 != null) {
         var2.contacts.addAll(var3);
         var2.phase = CombatTactics.Phase.ALERT;
      }

      if (var1 != null) {
         var1.set("inCombat", false);
         var1.remove("combat.lastMoveDir");
         var1.remove("melee.aimStartedAt");
         var1.remove("melee.attackPendingUntil");
         var1.remove("melee.stompTarget");
         var1.remove("ranged.aimHoldTarget");
         var1.remove("ranged.aimHoldStartMs");
         var1.remove("ranged.firePendingUntil");
         var1.remove("ranged.needsReload");
         NavMover.clear(var1, "approach");
         NavMover.clear(var1, "zombieInvestigate");
         NavMover.clear(var1, "threatInvestigate");
      }

      if (var0 != null) {
         NPCVirtualAim.clear(var0, var1);
         NPCBootstrap.clearRangedReticleData(var0);
         NPCMovementUtil.clearGroundAttackState(var0);
         NPCMovementUtil.stopMovement(var0, false);
         NPCMovementUtil.exitCombatStance(var0);
         if (var0 instanceof IsoNPC) {
            ((IsoNPC)var0).interruptAutonomousCombatAttack();
         } else {
            try {
               var0.getAttackVars().clear();
            } catch (Throwable var10) {
            }

            try {
               var0.clearHitInfo();
            } catch (Throwable var9) {
            }
         }

         try {
            var0.setAttackStarted(false);
         } catch (Throwable var8) {
         }

         try {
            var0.setInitiateAttack(false);
         } catch (Throwable var7) {
         }

         try {
            var0.setDoShove(false);
         } catch (Throwable var6) {
         }

         try {
            var0.isCharging = false;
         } catch (Throwable var5) {
         }
      }
   }

   private static String getModDataStance(IsoPlayer var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            Object var1 = var0.getModData().rawget("npcfwStance");
            return normalizeOrNull(var1 != null ? var1.toString() : null);
         } catch (Exception var2) {
            return null;
         }
      }
   }

   private static String normalizeOrNull(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.trim().toLowerCase(Locale.ROOT);
         return !"aggressive".equals(var1) && !"defensive".equals(var1) && !"passive".equals(var1) ? null : var1;
      }
   }
}
