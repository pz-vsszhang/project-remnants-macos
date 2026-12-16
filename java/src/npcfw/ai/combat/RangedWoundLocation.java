package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.Arrays;
import npcfw.debug.CombatReplayRecorder;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.BodyDamage.BodyDamage;
import zombie.characters.BodyDamage.BodyPart;
import zombie.characters.BodyDamage.BodyPartType;
import zombie.core.physics.RagdollBodyPart;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;

public final class RangedWoundLocation {
   private static boolean randomLocations;
   private static boolean bypassBodyPartHealth;
   private static final float[] damageMultipliers = new float[BodyPartType.MAX.index()];
   private static final ThreadLocal<RangedWoundLocation.Impact> pending = new ThreadLocal<>();
   private static final ThreadLocal<RangedWoundLocation.Impact> active = new ThreadLocal<>();

   public static void setBypassBodyPartHealth(boolean var0) {
      bypassBodyPartHealth = var0;
   }

   public static void setDamagePercent(int var0, double var1) {
      if (var0 >= 0 && var0 < damageMultipliers.length) {
         double var3 = var0 == BodyPartType.Head.index() ? 200.0 : 100.0;
         damageMultipliers[var0] = (float)(Double.isFinite(var1) ? Math.max(0.0, Math.min(1000.0, var1)) / 100.0 : var3 / 100.0);
      }
   }

   public static float damage(BodyDamage var0, int var1, float var2, int var3) {
      return var3 == 6
            && var0 != null
            && var0.getParentChar() instanceof IsoPlayer
            && var1 >= 0
            && var1 < damageMultipliers.length
            && Float.isFinite(var2)
            && !(var2 <= 0.0F)
         ? var2 * damageMultipliers[var1]
         : var2;
   }

   public static void applyDamage(BodyDamage var0, int var1, float var2, int var3, float var4) {
      float var5 = damage(var0, var1, var2, var3);
      boolean var6 = var3 == 6
         && var0.getParentChar() instanceof IsoPlayer
         && var1 >= 0
         && var1 < damageMultipliers.length
         && Float.isFinite(var5)
         && var5 > 0.0F;
      if (var6 && bypassBodyPartHealth) {
         ArrayList var7 = var0.getBodyParts();
         float var8 = (var5 - ((BodyPart)var7.get(var1)).getHealth()) * BodyPartType.getDamageModifyer(var1);
         if (var8 > 0.0F) {
            float var9 = 0.0F;

            for (int var10 = 0; var10 < var7.size(); var10++) {
               if (var10 != var1) {
                  var9 += ((BodyPart)var7.get(var10)).getHealth() * BodyPartType.getDamageModifyer(var10);
               }
            }

            float var12 = var9 > 0.0F ? Math.min(1.0F, var8 / var9) : 0.0F;

            for (int var11 = 0; var11 < var7.size(); var11++) {
               if (var11 != var1) {
                  ((BodyPart)var7.get(var11)).ReduceHealth(((BodyPart)var7.get(var11)).getHealth() * var12);
               }
            }
         }
      }

      var0.applyDamageFromWeapon(var1, var5, var3, var4);
      if (var6) {
         var0.calculateOverallHealth();
      }
   }

   public static void setRandomLocations(boolean var0) {
      randomLocations = var0;
   }

   public static void clearPending() {
      pending.remove();
   }

   public static int bodyPart(int var0, IsoGameCharacter var1) {
      if (!randomLocations && var1 instanceof IsoPlayer) {
         switch (RagdollBodyPart.values()[var0]) {
            case BODYPART_HEAD:
               return BodyPartType.Head.index();
            case BODYPART_SPINE:
               return BodyPartType.Torso_Upper.index();
            case BODYPART_PELVIS:
               return BodyPartType.Groin.index();
            case BODYPART_LEFT_UPPER_ARM:
               return BodyPartType.UpperArm_L.index();
            case BODYPART_RIGHT_UPPER_ARM:
               return BodyPartType.UpperArm_R.index();
            case BODYPART_LEFT_LOWER_ARM:
               return BodyPartType.ForeArm_L.index();
            case BODYPART_RIGHT_LOWER_ARM:
               return BodyPartType.ForeArm_R.index();
            case BODYPART_LEFT_UPPER_LEG:
               return BodyPartType.UpperLeg_L.index();
            case BODYPART_RIGHT_UPPER_LEG:
               return BodyPartType.UpperLeg_R.index();
            case BODYPART_LEFT_LOWER_LEG:
               return BodyPartType.LowerLeg_L.index();
            case BODYPART_RIGHT_LOWER_LEG:
               return BodyPartType.LowerLeg_R.index();
            default:
               return -1;
         }
      } else {
         return RagdollBodyPart.getBodyPartType(var0);
      }
   }

   public static int resolved(int var0, HandWeapon var1, IsoGameCharacter var2, IsoGameCharacter var3) {
      pending.remove();
      if (!randomLocations && var1 != null && var1.isRanged() && var3 instanceof IsoPlayer && var0 >= 0 && var0 < RagdollBodyPart.BODYPART_COUNT.ordinal()) {
         pending.set(new RangedWoundLocation.Impact(var1, var2, var3, bodyPart(var0, var3)));
      }

      return var0;
   }

   public static float hit(IsoMovingObject var0, HandWeapon var1, IsoGameCharacter var2, float var3, boolean var4, float var5) {
      RangedWoundLocation.Impact var6 = pending.get();
      RangedWoundLocation.Impact var7 = active.get();
      pending.remove();
      active.remove();
      if (!var4 && var6 != null && var6.target == var0 && var6.weapon == var1 && var6.shooter == var2) {
         active.set(var6);
      }

      float var8;
      try {
         var8 = CombatReplayRecorder.hit(var0, var1, var2, var3, var4, var5);
      } finally {
         if (var7 == null) {
            active.remove();
         } else {
            active.set(var7);
         }
      }

      return var8;
   }

   public static int woundPart(BodyDamage var0, HandWeapon var1, int var2) {
      RangedWoundLocation.Impact var3 = active.get();
      return !randomLocations && var2 == -1 && var3 != null && var3.weapon == var1 && var3.target == var0.getParentChar() ? var3.part : var2;
   }

   static {
      Arrays.fill(damageMultipliers, 1.0F);
      damageMultipliers[BodyPartType.Head.index()] = 2.0F;
   }

   private static final class Impact {
      final HandWeapon weapon;
      final IsoGameCharacter shooter;
      final IsoGameCharacter target;
      final int part;

      Impact(HandWeapon var1, IsoGameCharacter var2, IsoGameCharacter var3, int var4) {
         this.weapon = var1;
         this.shooter = var2;
         this.target = var3;
         this.part = var4;
      }
   }
}
