package npcfw.vehicle;

import java.util.ArrayList;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;

final class VehicleRoadGridRouteProvider {
   static final String SOURCE = "autodrive-road-grid";
   private static final String LUA_FUNCTION = "NPCFW_buildAutoDriveRoadGridRoute";
   private static final int MAX_ROUTE_POINTS = 20000;
   private static final float DUPLICATE_POINT_DISTANCE_SQ = 0.0025000002F;
   private static final ThreadLocal<String> LAST_FAILURE = new ThreadLocal<>();

   private VehicleRoadGridRouteProvider() {
   }

   static VehicleRoadPath.Route plan(float var0, float var1, float var2, float var3, float var4, float var5) {
      return plan(var0, var1, var2, var3, var4, var5, null);
   }

   static VehicleRoadPath.Route plan(float var0, float var1, float var2, float var3, float var4, float var5, VehicleRouteBlockage var6) {
      LAST_FAILURE.remove();

      try {
         if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
            Object var7 = LuaManager.env.rawget("NPCFW_buildAutoDriveRoadGridRoute");
            if (var7 == null) {
               return fail("bridge-unavailable");
            } else {
               LuaReturn var8 = var6 != null
                  ? LuaManager.caller
                     .protectedCall(
                        LuaManager.thread, var7, (double)var0, (double)var1, (double)var3, (double)var4, (double)var6.x, (double)var6.y, (double)var6.radius
                     )
                  : LuaManager.caller.protectedCall(LuaManager.thread, var7, (double)var0, (double)var1, (double)var3, (double)var4);
               if (var8 == null || !var8.isSuccess()) {
                  return fail("bridge-error");
               } else if (var8.size() > 0 && var8.get(0) instanceof KahluaTable) {
                  KahluaTable var20 = (KahluaTable)var8.get(0);
                  Object var10 = var20.rawget("points");
                  if (!(var10 instanceof KahluaTable)) {
                     return fail("invalid-points");
                  } else {
                     KahluaTable var11 = (KahluaTable)var10;
                     int var12 = var11.len();
                     if (var12 >= 2 && var12 <= 20000) {
                        ArrayList var13 = new ArrayList(var12);

                        for (int var14 = 1; var14 <= var12; var14++) {
                           Object var15 = var11.rawget(var14);
                           if (!(var15 instanceof KahluaTable)) {
                              return fail("invalid-point");
                           }

                           KahluaTable var16 = (KahluaTable)var15;
                           Float var17 = finiteNumber(var16.rawget("x"));
                           Float var18 = finiteNumber(var16.rawget("y"));
                           if (var17 == null || var18 == null) {
                              return fail("invalid-coordinate");
                           }

                           addWaypoint(var13, new VehicleRoadPath.Waypoint(var17, var18, var2));
                        }

                        return var13.size() < 2
                           ? fail("duplicate-only-route")
                           : new VehicleRoadPath.Route(var13, new ArrayList<>(), true, true, "autodrive-road-grid");
                     } else {
                        return fail("invalid-point-count");
                     }
                  }
               } else {
                  String var9 = var8.size() > 1 && var8.get(1) != null ? String.valueOf(var8.get(1)) : "no-route";
                  return fail(var9);
               }
            }
         } else {
            return fail("lua-unavailable");
         }
      } catch (Throwable var19) {
         return fail("provider-exception:" + var19.getClass().getSimpleName());
      }
   }

   static String lastFailureReason() {
      return LAST_FAILURE.get();
   }

   private static VehicleRoadPath.Route fail(String var0) {
      LAST_FAILURE.set(var0 != null ? var0 : "unknown");
      return null;
   }

   private static Float finiteNumber(Object var0) {
      if (!(var0 instanceof Number)) {
         return null;
      } else {
         float var1 = ((Number)var0).floatValue();
         return Float.isFinite(var1) ? var1 : null;
      }
   }

   private static void addWaypoint(ArrayList<VehicleRoadPath.Waypoint> var0, VehicleRoadPath.Waypoint var1) {
      if (!var0.isEmpty()) {
         VehicleRoadPath.Waypoint var2 = (VehicleRoadPath.Waypoint)var0.get(var0.size() - 1);
         float var3 = var1.x - var2.x;
         float var4 = var1.y - var2.y;
         if (var3 * var3 + var4 * var4 <= 0.0025000002F) {
            return;
         }
      }

      var0.add(var1);
   }
}
