package npcfw.vehicle;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import zombie.ZomboidFileSystem;
import zombie.debug.DebugLog;

public final class VehicleRoadGraphShadow {
   private static final String GRAPH_PATH = "media/npcfw/roadgraph.bin";
   private static volatile PackedRoadGraph graph;
   private static volatile boolean loadAttempted;

   private VehicleRoadGraphShadow() {
   }

   public static List<float[]> worldRoute(float var0, float var1, float var2, float var3, float var4) {
      PackedRoadGraph var5 = graph();
      if (var5 == null) {
         return Collections.emptyList();
      } else {
         VehicleRoadPath.Route var6 = var5.plan(var0, var1, var2, var3, var4).route;
         if (var6 != null && var6.size() >= 2) {
            ArrayList var7 = new ArrayList();

            for (VehicleRoadPath.Waypoint var9 : var6.waypoints) {
               var7.add(new float[]{var9.x, var9.y, var9.z});
            }

            return var7;
         } else {
            return Collections.emptyList();
         }
      }
   }

   public static String describeRoute(float var0, float var1, float var2, float var3, float var4) {
      return describeRoute(graph(), var0, var1, var2, var3, var4);
   }

   static String describeRoute(PackedRoadGraph var0, float var1, float var2, float var3, float var4, float var5) {
      if (var0 == null) {
         return "road graph unavailable; current passability unknown";
      } else {
         PackedRoadGraph.PlanResult var6 = var0.plan(var1, var2, var3, var4, var5);
         VehicleRoadPath.Route var7 = var6.route;
         if (var7 != null && var7.size() >= 2) {
            ArrayList var8 = new ArrayList();
            int var9 = Math.min(4, var7.size() - 1);

            for (int var10 = 0; var10 < var9; var10++) {
               VehicleRoadPath.Waypoint var11 = var7.get(var10 * (var7.size() - 1) / var9);
               VehicleRoadPath.Waypoint var12 = var7.get((var10 + 1) * (var7.size() - 1) / var9);
               String var13 = direction(var12.x - var11.x, var12.y - var11.y);
               if (var8.isEmpty() || !var13.equals(var8.get(var8.size() - 1))) {
                  var8.add(var13);
               }
            }

            int var14 = var0.junctionsAlong(var7).size();
            return "mapped road distance about "
               + distance(var7.totalLength)
               + "; generally head "
               + String.join(", then ", var8)
               + "; "
               + var14
               + " mapped junctions; street names unavailable; current blockages and passability unknown";
         } else {
            return "no connected road route is known from here; current passability unknown";
         }
      }
   }

   static VehicleRoadPath.Route compare(VehicleRoadPath.Route var0, float var1, float var2, float var3, float var4, float var5) {
      return compare(var0, var1, var2, var3, var4, var5, null);
   }

   static VehicleRoadPath.Route compare(VehicleRoadPath.Route var0, float var1, float var2, float var3, float var4, float var5, VehicleRouteBlockage var6) {
      PackedRoadGraph var7 = graph();
      if (var7 == null) {
         return null;
      } else {
         PackedRoadGraph.PlanResult var8 = var7.plan(var1, var2, var3, var4, var5, var6);
         VehicleRoadPath.Route var9 = var8.route;
         logComparison(var0, var9, var8, var1, var2, var4, var5);
         return var9;
      }
   }

   static List<PackedRoadGraph.JunctionMatch> junctionsAlong(VehicleRoadPath.Route var0) {
      PackedRoadGraph var1 = graph();
      return var1 != null ? var1.junctionsAlong(var0) : Collections.emptyList();
   }

   private static PackedRoadGraph graph() {
      PackedRoadGraph var0 = graph;
      if (var0 == null && !loadAttempted) {
         synchronized (VehicleRoadGraphShadow.class) {
            if (graph == null && !loadAttempted) {
               loadAttempted = true;

               try {
                  String var2 = ZomboidFileSystem.instance.getString("media/npcfw/roadgraph.bin");
                  if (var2 == null || var2.isEmpty()) {
                     var2 = ZomboidFileSystem.instance.getMediaPath("npcfw/roadgraph.bin");
                  }

                  if (var2 == null || var2.isEmpty()) {
                     return null;
                  }

                  try (FileInputStream var3 = new FileInputStream(var2)) {
                     graph = PackedRoadGraph.load(var3);
                  }

                  DebugLog.log(
                     "[NPCFW][RoadShadow] loaded own graph nodes="
                        + graph.nodeCount()
                        + " edges="
                        + graph.directedEdgeCount()
                        + " junctions="
                        + graph.junctionCount()
                        + " source="
                        + shortFingerprint(graph.fingerprint)
                  );
               } catch (Throwable var9) {
                  DebugLog.log("[NPCFW][RoadShadow] graph load failed: " + var9.getMessage());
               }

               return graph;
            } else {
               return graph;
            }
         }
      } else {
         return var0;
      }
   }

   private static void logComparison(
      VehicleRoadPath.Route var0, VehicleRoadPath.Route var1, PackedRoadGraph.PlanResult var2, float var3, float var4, float var5, float var6
   ) {
      if (VehicleDebugRenderer.isEnabled()) {
         String var7 = var1 != null ? "ok" : "none";
         String var8 = var0 != null && var0.size() >= 2 ? "ok" : "none";
         float var9 = var1 != null ? var1.totalLength : 0.0F;
         float var10 = var0 != null ? var0.totalLength : 0.0F;
         float var11 = var9 > 0.0F && var10 > 0.0F ? var9 / var10 : 0.0F;
         float var12 = endpointDistance(var1, var0);
         float var13 = meanDeviation(var1, var0);
         DebugLog.log(
            String.format(
               Locale.ROOT,
               "[NPCFW][RoadShadow] own=%s ref=%s from=(%.1f,%.1f) to=(%.1f,%.1f) candidates=%d/%d plan=%.2fms expanded=%d points=%d/%d length=%.1f/%.1f ratio=%.3f endpoint=%.1f meanDeviation=%.1f",
               var7,
               var8,
               var3,
               var4,
               var5,
               var6,
               var2.startCandidates,
               var2.finishCandidates,
               var2.planningMicros / 1000.0,
               var2.expandedNodes,
               var1 != null ? var1.size() : 0,
               var0 != null ? var0.size() : 0,
               var9,
               var10,
               var11,
               var12,
               var13
            )
         );
      }
   }

   private static float endpointDistance(VehicleRoadPath.Route var0, VehicleRoadPath.Route var1) {
      if (var0 != null && !var0.isEmpty() && var1 != null && !var1.isEmpty()) {
         VehicleRoadPath.Waypoint var2 = var0.get(var0.size() - 1);
         VehicleRoadPath.Waypoint var3 = var1.get(var1.size() - 1);
         float var4 = var2.x - var3.x;
         float var5 = var2.y - var3.y;
         return (float)Math.sqrt(var4 * var4 + var5 * var5);
      } else {
         return -1.0F;
      }
   }

   private static float meanDeviation(VehicleRoadPath.Route var0, VehicleRoadPath.Route var1) {
      if (var0 != null && var0.size() >= 2 && var1 != null && var1.size() >= 2) {
         float var2 = 0.0F;
         int var3 = 0;
         int var4 = Math.max(1, var0.size() / 80);

         for (int var5 = 0; var5 < var0.size(); var5 += var4) {
            VehicleRoadPath.Waypoint var6 = var0.get(var5);
            var2 += (float)Math.sqrt(distanceSquaredToRoute(var1, var6.x, var6.y));
            var3++;
         }

         return var3 > 0 ? var2 / var3 : -1.0F;
      } else {
         return -1.0F;
      }
   }

   private static float distanceSquaredToRoute(VehicleRoadPath.Route var0, float var1, float var2) {
      float var3 = Float.MAX_VALUE;

      for (int var4 = 0; var4 < var0.size() - 1; var4++) {
         VehicleRoadPath.Waypoint var5 = var0.get(var4);
         VehicleRoadPath.Waypoint var6 = var0.get(var4 + 1);
         float var7 = var6.x - var5.x;
         float var8 = var6.y - var5.y;
         float var9 = var7 * var7 + var8 * var8;
         float var10 = var9 > 0.001F ? clamp(((var1 - var5.x) * var7 + (var2 - var5.y) * var8) / var9, 0.0F, 1.0F) : 0.0F;
         float var11 = var5.x + var7 * var10;
         float var12 = var5.y + var8 * var10;
         float var13 = var1 - var11;
         float var14 = var2 - var12;
         var3 = Math.min(var3, var13 * var13 + var14 * var14);
      }

      return var3;
   }

   private static String shortFingerprint(String var0) {
      return var0 == null ? "unknown" : var0.substring(0, Math.min(12, var0.length()));
   }

   private static String distance(float var0) {
      return var0 < 1000.0F ? Math.round(var0 / 10.0F) * 10 + " tiles" : String.format(Locale.ROOT, "%.1f km", var0 / 1000.0F);
   }

   private static String direction(float var0, float var1) {
      double var2 = Math.atan2(var1, var0);
      String[] var4 = new String[]{"east", "southeast", "south", "southwest", "west", "northwest", "north", "northeast"};
      int var5 = (int)Math.round(var2 / (Math.PI / 4));
      return var4[(var5 + 8) % 8];
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }
}
