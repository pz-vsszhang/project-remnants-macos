package npcfw.core;

import java.util.HashMap;
import java.util.Map;
import npcfw.data.NPCData;
import npcfw.safehouse.guard.GuardJobConfig;
import zombie.debug.DebugLog;
import zombie.iso.IsoWorld;

public final class NPCPositionGuard {
   static final float SANE_LIMIT = 100000.0F;
   static final float ORIGIN_EXCLUSION = 2.0F;
   static final float MAX_PASSENGER_OFFSET = 12.0F;
   private static final long LOG_INTERVAL_MS = 5000L;
   private static volatile NPCPositionGuard.Bounds bounds;
   private static final Map<String, Long> LAST_LOG = new HashMap<>();

   private NPCPositionGuard() {
   }

   public static void useBounds(NPCPositionGuard.Bounds var0) {
      bounds = var0;
   }

   public static boolean isUsable(float var0, float var1) {
      return isUsable(var0, var1, 0.0F);
   }

   public static boolean isUsable(float var0, float var1, float var2) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2)) {
         if (Math.abs(var0) > 100000.0F || Math.abs(var1) > 100000.0F) {
            return false;
         } else if (Math.abs(var0) < 2.0F && Math.abs(var1) < 2.0F) {
            return false;
         } else if (!(var2 < -32.0F) && !(var2 >= 32.0F)) {
            NPCPositionGuard.Bounds var3 = bounds;
            return var3 == null ? engineContains(var0, var1, var2) : var3.contains((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2));
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean engineContains(float var0, float var1, float var2) {
      try {
         IsoWorld var3 = IsoWorld.instance;
         return var3 == null ? true : var3.isValidSquare((int)Math.floor(var0), (int)Math.floor(var1), (int)Math.floor(var2));
      } catch (Throwable var4) {
         return true;
      }
   }

   public static boolean record(NPCData var0, float var1, float var2, float var3) {
      if (var0 == null) {
         return false;
      } else if (var1 == var0.posX && var2 == var0.posY && var3 == var0.posZ) {
         return true;
      } else if (!isUsable(var1, var2, var3)) {
         note(var0, "ignored off-map position " + var1 + "," + var2 + "," + var3);
         return false;
      } else {
         var0.setPosition(var1, var2, var3);
         return true;
      }
   }

   public static float[] guardAnchor(NPCData var0) {
      if (var0 == null) {
         return null;
      } else if (isUsable(var0.guardX, var0.guardY, var0.guardZ)) {
         return new float[]{var0.guardX, var0.guardY, var0.guardZ};
      } else {
         GuardJobConfig var1 = var0.getGuardJobConfig();
         GuardJobConfig.GuardPost var2 = var1 != null ? var1.getGuardPost() : null;
         if (var2 != null) {
            float var3 = (var2.getMinX() + var2.getMaxX()) / 2.0F + 0.5F;
            float var4 = (var2.getMinY() + var2.getMaxY()) / 2.0F + 0.5F;
            if (isUsable(var3, var4, var2.getZ())) {
               return new float[]{var3, var4, var2.getZ()};
            }
         }

         return isUsable(var0.posX, var0.posY, var0.posZ) ? new float[]{var0.posX, var0.posY, var0.posZ} : null;
      }
   }

   public static float[] recoveryPoint(NPCData var0, float[] var1) {
      if (var0 != null) {
         if (isUsable(var0.posX, var0.posY, var0.posZ)) {
            return new float[]{var0.posX, var0.posY, var0.posZ};
         }

         float[] var2 = guardAnchor(var0);
         if (var2 != null) {
            return var2;
         }
      }

      return var1 != null && var1.length >= 3 && isUsable(var1[0], var1[1], var1[2]) ? new float[]{var1[0], var1[1], var1[2]} : null;
   }

   public static boolean repairForRestore(NPCData var0, float[] var1) {
      if (var0 == null) {
         return false;
      } else {
         if (!isUsable(var0.posX, var0.posY, var0.posZ)) {
            float[] var2 = recoveryPoint(var0, var1);
            if (var2 == null) {
               return false;
            }

            note(
               var0,
               "saved position " + var0.posX + "," + var0.posY + "," + var0.posZ + " is off the map, restoring at " + var2[0] + "," + var2[1] + "," + var2[2]
            );
            var0.setPosition(var2[0], var2[1], var2[2]);
            var0.hasMetaTarget = false;
         }

         if (var0.hasMetaTarget && !isUsable(var0.metaTargetX, var0.metaTargetY)) {
            var0.hasMetaTarget = false;
         }

         if (var0.vehicleSeat >= 0 && !isUsable(var0.vehicleX, var0.vehicleY)) {
            var0.vehicleSeat = -1;
            var0.vehicleX = 0.0F;
            var0.vehicleY = 0.0F;
            var0.vehicleRunning = false;
         }

         return true;
      }
   }

   public static boolean plausiblePassenger(float var0, float var1, float var2, float var3, float var4) {
      if (!isUsable(var2, var3, var4)) {
         return false;
      } else {
         float var5 = var2 - var0;
         float var6 = var3 - var1;
         return var5 * var5 + var6 * var6 <= 144.0F;
      }
   }

   private static void note(NPCData var0, String var1) {
      String var2 = var0 != null && var0.npcId != null ? var0.npcId : "?";
      long var3 = System.currentTimeMillis();
      synchronized (LAST_LOG) {
         Long var6 = LAST_LOG.get(var2);
         if (var6 != null && var3 - var6 < 5000L) {
            return;
         }

         LAST_LOG.put(var2, var3);
      }

      try {
         DebugLog.log("[NPCFW] " + var2 + ": " + var1);
      } catch (Throwable var8) {
      }
   }

   public interface Bounds {
      boolean contains(int var1, int var2, int var3);
   }
}
