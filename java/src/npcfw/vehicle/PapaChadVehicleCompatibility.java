package npcfw.vehicle;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatTargetState;
import npcfw.core.IsoNPC;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.LuaClosure;
import se.krka.kahlua.vm.Prototype;
import se.krka.kahlua.vm.UpValue;
import zombie.Lua.LuaManager;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.debug.DebugLog;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.pathfind.VehiclePoly;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehiclePart;

public final class PapaChadVehicleCompatibility {
   private static final String AIM_FUNCTION = "NPCFW_PapaChadTurretPrepare";
   private static final String ROOT_FUNCTION = "tankAimSystemPC";
   private static final int[] FIRE_LINES = new int[]{289, 421, 591, 678};
   private static final String[] DRIVER_WEAPON_PARTS = new String[]{
      "M1_76mm_Driver",
      "M41_76mm_Driver",
      "M60A3_105mm_Driver",
      "Cannon30mm2A42_Driver",
      "KPV14mm_Driver",
      "M1919A4_Coax_Driver",
      "M240_Coax_Driver",
      "PKT_Coax_Driver"
   };
   private static Object cachedRoot;
   private static LuaClosure fireWeapon;
   private static KahluaTable activeProjectiles;
   private static KahluaTable fireCooldowns;
   private static final Map<String, Object> VEHICLE_FIRE_COOLDOWNS = new HashMap<>();
   private static boolean resolutionWarningLogged;
   private static boolean callWarningLogged;

   private PapaChadVehicleCompatibility() {
   }

   public static boolean isActiveGunner(IsoPlayer var0) {
      if (var0 != null && !var0.isDead()) {
         Object var1 = VehicleAccess.getCurrentVehicle(var0);
         if (!VehicleAccess.hasPart(var1, "Turrent")) {
            return false;
         } else {
            int var2 = VehicleAccess.getSeat(var1, var0);
            boolean var3 = false;

            for (String var7 : DRIVER_WEAPON_PARTS) {
               if (VehicleAccess.hasPart(var1, var7)) {
                  var3 = true;
                  break;
               }
            }

            IsoGameCharacter var8 = var1 instanceof BaseVehicle ? ((BaseVehicle)var1).getCharacter(1) : null;
            return shouldControlTurret(var2, var8 != null && var8 != var0 && !var8.isDead(), var3);
         }
      } else {
         return false;
      }
   }

   static boolean shouldControlTurret(int var0, boolean var1, boolean var2) {
      return var0 == 1 || var0 == 0 && !var1 && var2;
   }

   public static boolean tick(IsoNPC var0, Blackboard var1) {
      if (!isActiveGunner(var0)) {
         return false;
      } else {
         Object var2 = VehicleAccess.getCurrentVehicle(var0);
         IsoMovingObject var3 = var1 != null ? var1.getFollowTarget() : null;
         if (shouldYieldForFollowExit(var3 instanceof IsoPlayer, var3 instanceof IsoPlayer && VehicleAccess.getCurrentVehicle((IsoPlayer)var3) == var2)) {
            return false;
         } else {
            IsoMovingObject var4 = var1 != null ? var1.getMovingObject("bestTarget") : null;
            if (CombatTargetState.isCombatAttackable(var4) && (int)var4.getZ() == (int)var0.getZ()) {
               KahluaTable var5 = chooseWeapon(var0, false);
               KahluaTable var6 = chooseWeapon(var0, true);
               float var7 = var5 != null ? (float)Math.max(0.0, number(var5.rawget("explosionRadius"))) : 0.0F;
               int var8 = var7 > 0.0F ? zombieClusterSize(var0, var4, var7) : 0;
               boolean var9 = shouldUseCoax(var6 != null, var6 != null && withinRange(var0, var4, var6), var7 > 0.0F, var8);
               KahluaTable var10 = var9 ? var6 : (var5 != null ? var5 : var6);
               if (var10 != null && withinRange(var0, var4, var10) && !unsafeExplosiveShot(var0, var4, var2, var10)) {
                  LuaReturn var11 = callGlobal("NPCFW_PapaChadTurretPrepare", var0, var4, var10);
                  if (var11 != null && var11.size() != 0 && Boolean.TRUE.equals(var11.get(0))) {
                     resolvePrivateFunctions();
                     if (fireWeapon == null) {
                        return true;
                     } else {
                        try {
                           LuaReturn var12 = fireWeaponForVehicle(var10, var2, var0);
                           if (var12 != null && var12.isSuccess()) {
                              tagFiredProjectile(var0, var2, var10);
                           } else {
                              logCallWarning();
                           }
                        } catch (Throwable var13) {
                           logCallWarning();
                        }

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
         }
      }
   }

   static boolean shouldYieldForFollowExit(boolean var0, boolean var1) {
      return var0 && !var1;
   }

   private static KahluaTable chooseWeapon(IsoPlayer var0, boolean var1) {
      LuaReturn var2 = callGlobal("NPCFW_PapaChadChooseWeapon", var0, var1);
      if (var2 != null && var2.size() > 0 && var2.get(0) instanceof KahluaTable) {
         return (KahluaTable)var2.get(0);
      } else if (var1) {
         return null;
      } else {
         var2 = callGlobal("chooseWeaponPC", VehicleAccess.getCurrentVehicle(var0));
         return var2 != null && var2.size() > 0 && var2.get(0) instanceof KahluaTable ? (KahluaTable)var2.get(0) : null;
      }
   }

   public static float targetRange(IsoPlayer var0, float var1) {
      if (!isActiveGunner(var0)) {
         return var1;
      } else {
         KahluaTable var2 = chooseWeapon(var0, false);
         KahluaTable var3 = chooseWeapon(var0, true);
         float var4 = sanitizeRange(var2 != null ? number(var2.rawget("distance")) : 0.0, var1);
         return var3 != null ? Math.max(var4, sanitizeRange(number(var3.rawget("distance")), var1)) : var4;
      }
   }

   public static float loadedExplosionRadius(IsoPlayer var0) {
      if (!isActiveGunner(var0)) {
         return 0.0F;
      } else {
         Object var1 = VehicleAccess.getCurrentVehicle(var0);
         KahluaTable var2 = chooseWeapon(var0, false);
         return var2 != null && explosiveRoundLoaded(var1, var2) ? (float)Math.max(0.0, number(var2.rawget("explosionRadius"))) : 0.0F;
      }
   }

   public static int prepareProjectiles(boolean var0) {
      resolvePrivateFunctions();
      KahluaTable var1 = findProjectileTable();
      if (var1 == null) {
         return 0;
      } else {
         int var2 = 0;

         for (int var3 = var1.len(); var3 >= 1; var3--) {
            Object var4 = var1.rawget(var3);
            if (var4 instanceof KahluaTable) {
               KahluaTable var5 = (KahluaTable)var4;
               if (Boolean.TRUE.equals(var5.rawget("isOwner"))) {
                  Object var6 = var5.rawget("npcfwShooter");
                  IsoPlayer var7 = var6 instanceof IsoPlayer ? (IsoPlayer)var6 : IsoPlayer.getInstance();
                  if (var7 != null && !var7.isDead() && var7.getCell() != null) {
                     Object var8 = VehicleAccess.getCurrentVehicle(var7);
                     if (var8 instanceof BaseVehicle) {
                        BaseVehicle var9 = (BaseVehicle)var8;
                        var5.rawset("npcfwShooter", var7);
                        var5.rawset("shooterVehicleID", (double)var9.getId());
                        moveMuzzleOutsideVehicle(var5, var9);
                        var2 += damageNextSquare(var5, var7, var9, var0);
                     }
                  }
               }
            }
         }

         return var2;
      }
   }

   private static KahluaTable findProjectileTable() {
      if (activeProjectiles == null && fireWeapon != null && fireWeapon.upvalues != null) {
         for (UpValue var3 : fireWeapon.upvalues) {
            Object var4 = var3 != null ? var3.getValue() : null;
            if (var4 instanceof KahluaTable) {
               KahluaTable var5 = (KahluaTable)var4;

               for (int var6 = var5.len(); var6 >= 1; var6--) {
                  Object var7 = var5.rawget(var6);
                  if (var7 instanceof KahluaTable
                     && ((KahluaTable)var7).rawget("currentWeapon") instanceof KahluaTable
                     && ((KahluaTable)var7).rawget("currentDistance") instanceof Number) {
                     activeProjectiles = var5;
                     return var5;
                  }
               }
            }
         }

         return null;
      } else {
         return activeProjectiles;
      }
   }

   private static void moveMuzzleOutsideVehicle(KahluaTable var0, BaseVehicle var1) {
      if (!Boolean.TRUE.equals(var0.rawget("npcfwMuzzleCleared"))) {
         var0.rawset("npcfwMuzzleCleared", Boolean.TRUE);
         VehiclePoly var2 = var1.getPolyPlusRadius();
         if (var2 != null) {
            double var3 = number(var0.rawget("startX"));
            double var5 = number(var0.rawget("startY"));
            if (var2.containsPoint((float)var3, (float)var5)) {
               double var7 = number(var0.rawget("cosDir"));
               double var9 = number(var0.rawget("sinDir"));
               double var11 = Math.sqrt(var7 * var7 + var9 * var9);
               if (!(var11 < 0.001)) {
                  var7 /= var11;
                  var9 /= var11;

                  for (double var13 = 0.1; var13 <= 12.0; var13 += 0.1) {
                     double var15 = var3 + var7 * var13;
                     double var17 = var5 + var9 * var13;
                     if (!var2.containsPoint((float)var15, (float)var17)) {
                        double var19 = var7 * (var13 + 0.15);
                        double var21 = var9 * (var13 + 0.15);
                        var0.rawset("startX", var3 + var19);
                        var0.rawset("startY", var5 + var21);
                        var0.rawset("endX", number(var0.rawget("endX")) + var19);
                        var0.rawset("endY", number(var0.rawget("endY")) + var21);
                        return;
                     }
                  }
               }
            }
         }
      }
   }

   private static int damageNextSquare(KahluaTable var0, IsoPlayer var1, BaseVehicle var2, boolean var3) {
      double var4 = number(var0.rawget("distance"));
      if (var4 <= 0.0) {
         return 0;
      } else {
         double var6 = Math.min(var4, number(var0.rawget("currentDistance")) + 1.0);
         double var8 = var6 / var4;
         int var10 = (int)Math.floor(number(var0.rawget("startX")) + (number(var0.rawget("endX")) - number(var0.rawget("startX"))) * var8);
         int var11 = (int)Math.floor(number(var0.rawget("startY")) + (number(var0.rawget("endY")) - number(var0.rawget("startY"))) * var8);
         int var12 = (int)Math.floor(number(var0.rawget("startHeight")) + (number(var0.rawget("endHeight")) - number(var0.rawget("startHeight"))) * var8);
         IsoGridSquare var13 = var1.getCell().getGridSquare(var10, var11, var12);
         if (var13 == null) {
            return 0;
         } else {
            KahluaTable var14 = hitTable(var0);
            int var15 = 0;

            for (IsoMovingObject var17 : var13.getMovingObjects()) {
               if (var17 instanceof IsoPlayer) {
                  IsoPlayer var18 = (IsoPlayer)var17;
                  if (var18 != var1
                     && !var18.isDead()
                     && var14.rawget(var18) == null
                     && VehicleAccess.getCurrentVehicle(var18) != var2
                     && shouldDamageCharacter(var18 instanceof IsoNPC, var3)) {
                     var14.rawset(var18, Boolean.TRUE);
                     var18.setHealth(0.0F);
                     if (var18.getBodyDamage() != null) {
                        var18.getBodyDamage().setOverallBodyHealth(0.0F);
                     }

                     var15++;
                  }
               }
            }

            return var15;
         }
      }
   }

   static boolean shouldDamageCharacter(boolean var0, boolean var1) {
      return var0 || var1;
   }

   private static KahluaTable hitTable(KahluaTable var0) {
      Object var1 = var0.rawget("npcfwHitCharacters");
      if (var1 instanceof KahluaTable) {
         return (KahluaTable)var1;
      } else {
         KahluaTable var2 = LuaManager.platform.newTable();
         var0.rawset("npcfwHitCharacters", var2);
         return var2;
      }
   }

   public static boolean isBlastSafe(IsoPlayer var0, IsoMovingObject var1, float var2) {
      if (var0 != null && var1 != null && !(var2 <= 0.0F)) {
         double var3 = var2 + 1.5;
         double var5 = var1.getX() - var0.getX();
         double var7 = var1.getY() - var0.getY();
         if (var5 * var5 + var7 * var7 <= var3 * var3) {
            return false;
         } else if (var0.getCell() == null) {
            return false;
         } else {
            for (IsoMovingObject var10 : var0.getCell().getObjectList()) {
               if (var10 instanceof IsoPlayer && var10 != var0) {
                  IsoPlayer var11 = (IsoPlayer)var10;
                  if (!var11.isDead() && NPCFactionRelations.isProtectedNonHostile(var0, var11)) {
                     double var12 = var1.getX() - var11.getX();
                     double var14 = var1.getY() - var11.getY();
                     if ((int)var11.getZ() == (int)var1.getZ() && var12 * var12 + var14 * var14 <= var3 * var3) {
                        return false;
                     }
                  }
               }
            }

            return true;
         }
      } else {
         return true;
      }
   }

   static float sanitizeRange(double var0, float var2) {
      return var0 > 0.0 && Double.isFinite(var0) ? (float)Math.min(var0, 100.0) : var2;
   }

   public static double explosiveClusterScore(int var0, float var1, boolean var2) {
      return Math.max(0, var0) * 100.0 - Math.sqrt(Math.max(0.0F, var1)) + (var2 ? 15.0 : 0.0);
   }

   static boolean shouldUseCoax(boolean var0, boolean var1, boolean var2, int var3) {
      return var0 && var1 && (!var2 || var3 < 2);
   }

   private static int zombieClusterSize(IsoPlayer var0, IsoMovingObject var1, float var2) {
      if (var0 != null && var1 != null && var0.getCell() != null && !(var2 <= 0.0F)) {
         float var3 = var2 * var2;
         int var4 = 0;

         for (IsoMovingObject var6 : var0.getCell().getObjectList()) {
            if (var6 instanceof IsoZombie && CombatTargetState.isCombatAttackable(var6) && (int)var6.getZ() == (int)var1.getZ()) {
               float var7 = var6.getX() - var1.getX();
               float var8 = var6.getY() - var1.getY();
               if (var7 * var7 + var8 * var8 <= var3) {
                  var4++;
               }
            }
         }

         return var4;
      } else {
         return 0;
      }
   }

   private static boolean withinRange(IsoPlayer var0, IsoMovingObject var1, KahluaTable var2) {
      double var3 = number(var2.rawget("distance"));
      if (var3 <= 0.0) {
         return false;
      } else {
         double var5 = var1.getX() - var0.getX();
         double var7 = var1.getY() - var0.getY();
         return var5 * var5 + var7 * var7 <= var3 * var3;
      }
   }

   private static boolean unsafeExplosiveShot(IsoPlayer var0, IsoMovingObject var1, Object var2, KahluaTable var3) {
      double var4 = number(var3.rawget("explosionRadius"));
      return var4 > 0.0 && explosiveRoundLoaded(var2, var3) && !isBlastSafe(var0, var1, (float)var4);
   }

   private static boolean explosiveRoundLoaded(Object var0, KahluaTable var1) {
      if (var0 instanceof BaseVehicle && var1 != null) {
         Object var2 = var1.rawget("requiredPart");
         Object var3 = var1.rawget("requiredItemHE");
         if (var2 instanceof String && var3 instanceof String) {
            try {
               VehiclePart var4 = ((BaseVehicle)var0).getPartById((String)var2);
               ItemContainer var5 = var4 != null ? var4.getItemContainer() : null;
               return var5 != null && var5.containsType((String)var3);
            } catch (Throwable var6) {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void resolvePrivateFunctions() {
      try {
         if (LuaManager.env == null) {
            return;
         }

         Object var0 = LuaManager.env.rawget("tankAimSystemPC");
         if (var0 == cachedRoot && fireWeapon != null) {
            return;
         }

         cachedRoot = var0;
         fireWeapon = null;
         activeProjectiles = null;
         fireCooldowns = null;
         VEHICLE_FIRE_COOLDOWNS.clear();
         if (!(var0 instanceof LuaClosure)) {
            return;
         }

         Set var1 = Collections.newSetFromMap(new IdentityHashMap());
         findPrivateFunctions((LuaClosure)var0, var1);
         if (fireWeapon == null && !resolutionWarningLogged) {
            resolutionWarningLogged = true;
            DebugLog.log("[NPCFW] Papachad tank firing bridge unavailable; his script layout may have changed.");
         }
      } catch (Throwable var2) {
         fireWeapon = null;
      }
   }

   private static void findPrivateFunctions(LuaClosure var0, Set<LuaClosure> var1) {
      if (var0 != null && var1.add(var0)) {
         Prototype var2 = var0.prototype;
         if (matchesPrivateFunction(var2, "fireWeaponPC", 4, FIRE_LINES)) {
            fireWeapon = var0;
         }

         UpValue[] var3 = var0.upvalues;
         if (var3 != null) {
            for (UpValue var7 : var3) {
               Object var8 = var7 != null ? var7.getValue() : null;
               if (var8 instanceof LuaClosure) {
                  LuaClosure var9 = (LuaClosure)var8;
                  findPrivateFunctions(var9, var1);
               }
            }
         }
      }
   }

   private static LuaReturn fireWeaponForVehicle(KahluaTable var0, Object var1, IsoPlayer var2) {
      String var3 = String.valueOf(var0.rawget("requiredPart"));
      short var4 = var1 instanceof BaseVehicle ? ((BaseVehicle)var1).getId() : -1;
      String var5 = var4 + "\u0000" + var3;
      KahluaTable var6 = findFireCooldowns(var3);
      Object var7 = var6 != null ? var6.rawget(var3) : null;
      if (var6 != null) {
         var6.rawset(var3, VEHICLE_FIRE_COOLDOWNS.get(var5));
      }

      LuaReturn var8;
      try {
         var8 = LuaManager.caller.protectedCall(LuaManager.thread, fireWeapon, var0, var1, var2, false);
      } finally {
         if (var6 == null) {
            var6 = findFireCooldowns(var3);
         }

         if (var6 != null) {
            Object var11 = var6.rawget(var3);
            if (var11 != null) {
               VEHICLE_FIRE_COOLDOWNS.put(var5, var11);
            }

            var6.rawset(var3, var7);
         }
      }

      return var8;
   }

   private static KahluaTable findFireCooldowns(String var0) {
      if (fireCooldowns == null && fireWeapon != null && fireWeapon.upvalues != null) {
         for (UpValue var4 : fireWeapon.upvalues) {
            Object var5 = var4 != null ? var4.getValue() : null;
            if (var5 instanceof KahluaTable && ((KahluaTable)var5).rawget(var0) instanceof Number) {
               fireCooldowns = (KahluaTable)var5;
               break;
            }
         }

         return fireCooldowns;
      } else {
         return fireCooldowns;
      }
   }

   private static void tagFiredProjectile(IsoPlayer var0, Object var1, KahluaTable var2) {
      if (var1 instanceof BaseVehicle && fireWeapon != null && fireWeapon.upvalues != null) {
         short var3 = ((BaseVehicle)var1).getId();

         for (UpValue var7 : fireWeapon.upvalues) {
            Object var8 = var7 != null ? var7.getValue() : null;
            if (var8 instanceof KahluaTable && tagMatchingProjectile((KahluaTable)var8, var2, var0.getX(), var0.getY(), var3, var0)) {
               activeProjectiles = (KahluaTable)var8;
               prepareProjectiles(false);
               return;
            }
         }
      }
   }

   static boolean tagMatchingProjectile(KahluaTable var0, KahluaTable var1, float var2, float var3, int var4) {
      return tagMatchingProjectile(var0, var1, var2, var3, var4, null);
   }

   static boolean tagMatchingProjectile(KahluaTable var0, KahluaTable var1, float var2, float var3, int var4, Object var5) {
      for (int var6 = var0.len(); var6 >= 1; var6--) {
         Object var7 = var0.rawget(var6);
         if (var7 instanceof KahluaTable) {
            KahluaTable var8 = (KahluaTable)var7;
            Object var9 = var8.rawget("currentWeapon");
            if (sameWeapon(var9, var1)
               && var8.rawget("shooterVehicleID") == null
               && !(Math.abs(number(var8.rawget("startX")) - var2) > 0.01)
               && !(Math.abs(number(var8.rawget("startY")) - var3) > 0.01)) {
               var8.rawset("shooterVehicleID", (double)var4);
               if (var5 != null) {
                  var8.rawset("npcfwShooter", var5);
               }

               return true;
            }
         }
      }

      return false;
   }

   private static boolean sameWeapon(Object var0, KahluaTable var1) {
      return var0 == var1
         ? true
         : var0 instanceof KahluaTable && String.valueOf(((KahluaTable)var0).rawget("requiredPart")).equals(String.valueOf(var1.rawget("requiredPart")));
   }

   static boolean matchesPrivateFunction(Prototype var0, String var1, int var2, int[] var3) {
      if (var0 != null && var0.numParams == var2) {
         String var4 = (var0.origin.filename() == null ? "" : var0.origin.filename()) + " " + (var0.origin.file() == null ? "" : var0.origin.file());
         if (!var4.contains("Papa_Chad_Tank_Cannon")) {
            return false;
         } else if (var1.equals(var0.name)) {
            return true;
         } else {
            int var5 = firstSourceLine(var0.lines);

            for (int var9 : var3) {
               if (Math.abs(var5 - var9) <= 2) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static int firstSourceLine(int[] var0) {
      int var1 = Integer.MAX_VALUE;
      if (var0 != null) {
         for (int var5 : var0) {
            if (var5 > 0 && var5 < var1) {
               var1 = var5;
            }
         }
      }

      return var1;
   }

   private static LuaReturn callGlobal(String var0, Object... var1) {
      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var2 = LuaManager.env.rawget(var0);
            if (var2 == null) {
               return null;
            } else {
               LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var1);
               return var3 != null && var3.isSuccess() ? var3 : null;
            }
         } else {
            return null;
         }
      } catch (Throwable var4) {
         return null;
      }
   }

   private static double number(Object var0) {
      return var0 instanceof Number ? ((Number)var0).doubleValue() : 0.0;
   }

   private static void logCallWarning() {
      if (!callWarningLogged) {
         callWarningLogged = true;
         DebugLog.log("[NPCFW] Papachad tank firing call failed; NPC turret disabled.");
      }
   }
}
