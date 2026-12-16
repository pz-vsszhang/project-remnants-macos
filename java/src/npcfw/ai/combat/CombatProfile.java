package npcfw.ai.combat;

import java.util.Locale;
import npcfw.core.IsoNPC;
import npcfw.data.NPCData;
import zombie.characters.IsoPlayer;

public final class CombatProfile {
   private CombatProfile() {
   }

   public static CombatProfile.Courage courage(String var0) {
      try {
         return CombatProfile.Courage.valueOf(var0.toUpperCase(Locale.ROOT));
      } catch (NullPointerException | IllegalArgumentException var2) {
         return CombatProfile.Courage.BALANCED;
      }
   }

   public static CombatProfile.Discipline discipline(String var0) {
      try {
         return CombatProfile.Discipline.valueOf(var0.toUpperCase(Locale.ROOT));
      } catch (NullPointerException | IllegalArgumentException var2) {
         return CombatProfile.Discipline.TRAINED;
      }
   }

   public static CombatProfile.Courage courage(IsoPlayer var0) {
      NPCData var1 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCData() : null;
      return var1 == null ? CombatProfile.Courage.BALANCED : courage(var1.combatCourage);
   }

   public static CombatProfile.Discipline discipline(IsoPlayer var0) {
      NPCData var1 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCData() : null;
      return var1 == null ? CombatProfile.Discipline.TRAINED : discipline(var1.combatDiscipline);
   }

   public static void preset(NPCData var0, String var1) {
      var0.combatCourage = "BALANCED";
      var0.combatDiscipline = "TRAINED";
      String var2 = var1 == null ? "" : var1.toUpperCase(Locale.ROOT);
      switch (var2) {
         case "CIVILIAN":
            var0.combatCourage = "CAUTIOUS";
            var0.combatDiscipline = "IMPROVISED";
            break;
         case "BANDIT":
            var0.combatCourage = "BOLD";
            var0.combatDiscipline = "IMPROVISED";
            break;
         case "MILITARY":
         case "HEAVY_ARMOR":
            var0.combatCourage = "BOLD";
            break;
         case "GUN_EXPERT":
         case "MELEE_EXPERT":
         case "GUN_AND_MELEE":
            var0.combatDiscipline = "VETERAN";
      }
   }

   public static enum Courage {
      CAUTIOUS(0.55F, 1500L, 3500L),
      BALANCED(0.45F, 1000L, 2500L),
      BOLD(0.35F, 650L, 1500L);

      public final float exposedHealth;
      public final long coverHoldMs;
      public final long flankDelayMs;

      private Courage(float nullxx, long nullxxx, long nullxxxx) {
         this.exposedHealth = nullxx;
         this.coverHoldMs = nullxxx;
         this.flankDelayMs = nullxxxx;
      }

      public float approachRange(RangedWeaponProfile var1) {
         float var2 = this == BOLD ? Math.min(5.0F, var1.near * 0.6F) : (this == BALANCED ? (var1.near + var1.far) * 0.5F : var1.far);
         return Math.min(var1.far, Math.max(3.5F, var2));
      }
   }

   public static enum Discipline {
      IMPROVISED(750L),
      TRAINED(1500L),
      VETERAN(2000L);

      public final long commitmentMs;

      private Discipline(long nullxx) {
         this.commitmentMs = nullxx;
      }
   }
}
