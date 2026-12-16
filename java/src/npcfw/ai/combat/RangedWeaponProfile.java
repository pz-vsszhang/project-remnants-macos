package npcfw.ai.combat;

import zombie.characters.IsoPlayer;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.WeaponType;

public final class RangedWeaponProfile {
   public final RangedWeaponProfile.Kind kind;
   public final float range;
   public final float near;
   public final float far;
   public final long triggerMs;
   public final long burstMs;
   public final boolean automatic;

   private RangedWeaponProfile(RangedWeaponProfile.Kind var1, float var2, float var3, float var4, long var5, long var7, boolean var9) {
      this.kind = var1;
      this.range = var2;
      this.near = var3;
      this.far = var4;
      this.triggerMs = var5;
      this.burstMs = var7;
      this.automatic = var9;
   }

   public static float effectiveRange(IsoPlayer var0, HandWeapon var1) {
      if (var0 != null && var1 != null) {
         float var2 = var1.getMaxRange(var0);
         return Float.isFinite(var2) && var2 > 0.0F ? var2 : 0.0F;
      } else {
         return 0.0F;
      }
   }

   public static RangedWeaponProfile of(IsoPlayer var0, HandWeapon var1) {
      float var2 = effectiveRange(var0, var1);
      boolean var3 = supports(var1, "Auto") || supports(var1, "Burst");
      RangedWeaponProfile.Kind var4 = RangedWeaponProfile.Kind.GENERIC;
      if (var1.getProjectileCount() > 1 || var1.getProjectileSpread() > 0.5F) {
         var4 = RangedWeaponProfile.Kind.SPREAD;
      } else if (WeaponType.getWeaponType(var1) == WeaponType.HANDGUN) {
         var4 = RangedWeaponProfile.Kind.HANDGUN;
      } else if (var1.isRackAfterShoot()) {
         var4 = RangedWeaponProfile.Kind.CYCLING;
      } else if (var3) {
         var4 = RangedWeaponProfile.Kind.AUTOMATIC;
      } else if (WeaponType.getWeaponType(var1) == WeaponType.FIREARM) {
         var4 = RangedWeaponProfile.Kind.RIFLE;
      }

      return fromStats(
         var4,
         var2,
         var1.getMinRangeRanged(),
         var1.getMinSightRange(var0),
         var1.getMaxSightRange(var0),
         var1.getRecoilDelay(var0),
         var0.getPerkLevel(Perks.Aiming),
         var3
      );
   }

   public static RangedWeaponProfile fromStats(
      RangedWeaponProfile.Kind var0, float var1, float var2, float var3, float var4, float var5, int var6, boolean var7
   ) {
      var1 = finite(var1, 0.0F);
      float var8 = var0 == RangedWeaponProfile.Kind.HANDGUN ? 0.25F : (var0 == RangedWeaponProfile.Kind.SPREAD ? 0.25F : 0.45F);
      float var9 = var0 == RangedWeaponProfile.Kind.HANDGUN ? 0.65F : (var0 == RangedWeaponProfile.Kind.SPREAD ? 0.65F : 0.85F);
      float var10 = Math.max(finite(var2, 0.0F), var1 * var8);
      float var11 = var1 * var9;
      if (Float.isFinite(var3) && var3 > 0.0F) {
         var10 = Math.max(var10, Math.min(var3, var11));
      }

      if (!var7 && Float.isFinite(var4) && var4 > 0.0F) {
         var11 = Math.min(var11, var4);
      }

      var11 = Math.min(var1, Math.max(var10, var11));
      var10 = Math.min(var10, var11);
      return new RangedWeaponProfile(var0, var1, var10, var11, 0L, 0L, var7);
   }

   public int burstRounds(int var1, boolean var2, float var3, float var4, int var5) {
      RangedWeaponProfile.FireIntent var6 = this.fireIntent(var1, var2, var3, var4);
      if (var6 == RangedWeaponProfile.FireIntent.SINGLE) {
         return 1;
      } else if (var6 == RangedWeaponProfile.FireIntent.EMERGENCY) {
         return var1;
      } else {
         int var7 = var4 <= this.near ? (var3 >= 0.5F ? 10 : 6) : (var3 < 0.25F ? 2 : 3);
         if (!var2) {
            var7 = Math.min(var7, Math.max(2, var1 / 3));
         }

         return Math.min(var1, var7);
      }
   }

   public RangedWeaponProfile.FireIntent fireIntent(int var1, boolean var2, float var3, float var4) {
      if (this.automatic && this.kind != RangedWeaponProfile.Kind.CYCLING && var1 >= 2 && Float.isFinite(var4) && !(var4 < 0.0F) && !(var4 > this.range)) {
         if (var3 >= 0.75F && var4 <= Math.min(this.far, Math.max(3.0F, this.near))) {
            return RangedWeaponProfile.FireIntent.EMERGENCY;
         } else {
            return !(var4 > this.far) && (var2 || var1 > 3) ? RangedWeaponProfile.FireIntent.CONTROLLED : RangedWeaponProfile.FireIntent.SINGLE;
         }
      } else {
         return RangedWeaponProfile.FireIntent.SINGLE;
      }
   }

   public void selectMode(HandWeapon var1, int var2) {
      if (var1.isSelectFire() && !"Safe".equalsIgnoreCase(var1.getFireMode())) {
         String var3 = var2 > 1 ? (supports(var1, "Auto") ? "Auto" : "Burst") : "Single";
         boolean var4 = var1.getFireMode() != null && var1.getFireMode().startsWith("Real");
         if (var1.getFireModePossibilities() != null) {
            for (String var6 : var1.getFireModePossibilities()) {
               if (modeIs(var6, var3)) {
                  var1.setFireMode(var4 && !var6.startsWith("Real") ? "Real" + var6 : var6);
                  return;
               }
            }
         }
      }
   }

   public static boolean modeIs(String var0, String var1) {
      return var1.equalsIgnoreCase(var0) || ("Real" + var1).equalsIgnoreCase(var0);
   }

   public static boolean automaticMode(HandWeapon var0) {
      return modeIs(var0.getFireMode(), "Auto") || modeIs(var0.getFireMode(), "Burst");
   }

   public float distancePenalty(float var1) {
      if (Float.isFinite(var1) && !(var1 > this.range) && !(var1 < 0.0F)) {
         return var1 < this.near ? (this.near - var1) * 2.0F : (var1 > this.far ? var1 - this.far : 0.0F);
      } else {
         return 20.0F;
      }
   }

   private static boolean supports(HandWeapon var0, String var1) {
      if (modeIs(var0.getFireMode(), var1)) {
         return true;
      } else {
         if (var0.getFireModePossibilities() != null) {
            for (String var3 : var0.getFireModePossibilities()) {
               if (modeIs(var3, var1)) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   private static float finite(float var0, float var1) {
      return Float.isFinite(var0) && var0 >= 0.0F ? var0 : var1;
   }

   public static enum FireIntent {
      SINGLE,
      CONTROLLED,
      EMERGENCY;
   }

   public static enum Kind {
      HANDGUN,
      SPREAD,
      CYCLING,
      AUTOMATIC,
      RIFLE,
      GENERIC;
   }
}
