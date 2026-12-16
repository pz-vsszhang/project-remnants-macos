package npcfw.nav;

import java.lang.reflect.Field;
import java.util.List;
import zombie.debug.LineDrawer;

public final class PathDebugRenderer {
   private static volatile boolean enabled = false;

   private PathDebugRenderer() {
   }

   public static boolean isEnabled() {
      return enabled;
   }

   public static boolean setEnabled(boolean var0) {
      enabled = var0;
      return enabled;
   }

   public static boolean toggle() {
      enabled = !enabled;
      return enabled;
   }

   public static void draw(float var0, float var1, float var2, NavPath var3) {
      if (enabled && var3 != null && !var3.isEmpty()) {
         try {
            int var4 = (int)var2;
            int var5 = var3.getIndex();
            int var6 = var3.size();
            drawDot(var0, var1, var4, 0.0F, 1.0F, 1.0F);
            if (var5 < var6) {
               NavPath.Waypoint var7 = getWp(var3, var5);
               if (var7 != null) {
                  LineDrawer.addLine(var0, var1, var4, var7.x, var7.y, var7.z, 1.0F, 0.2F, 1.0F, 1.0F);
                  drawDot(var7.x, var7.y, var7.z, 1.0F, 0.2F, 1.0F);
               }
            }

            for (int var11 = var5; var11 + 1 < var6; var11++) {
               NavPath.Waypoint var8 = getWp(var3, var11);
               NavPath.Waypoint var9 = getWp(var3, var11 + 1);
               if (var8 != null && var9 != null) {
                  LineDrawer.addLine(var8.x, var8.y, var8.z, var9.x, var9.y, var9.z, 1.0F, 1.0F, 0.2F, 1.0F);
                  drawDot(var9.x, var9.y, var9.z, 1.0F, 1.0F, 0.2F);
               }
            }

            NavPath.Waypoint var12 = var3.getLast();
            if (var12 != null) {
               drawDot(var12.x, var12.y, var12.z, 1.0F, 0.0F, 0.0F);
            }
         } catch (Throwable var10) {
         }
      }
   }

   public static void drawTarget(float var0, float var1, float var2, float var3, float var4, float var5) {
      if (enabled
         && Float.isFinite(var0)
         && Float.isFinite(var1)
         && Float.isFinite(var2)
         && Float.isFinite(var3)
         && Float.isFinite(var4)
         && Float.isFinite(var5)) {
         try {
            int var6 = (int)var2;
            int var7 = (int)var5;
            drawDot(var0, var1, var6, 0.0F, 1.0F, 1.0F);
            LineDrawer.addLine(var0, var1, var6, var3, var4, var7, 1.0F, 0.2F, 1.0F, 1.0F);
            drawDot(var3, var4, var7, 1.0F, 0.0F, 0.0F);
         } catch (Throwable var8) {
         }
      }
   }

   public static void drawEndpoints(float var0, float var1, float var2, float var3, float var4, float var5) {
      if (enabled
         && Float.isFinite(var0)
         && Float.isFinite(var1)
         && Float.isFinite(var2)
         && Float.isFinite(var3)
         && Float.isFinite(var4)
         && Float.isFinite(var5)) {
         try {
            drawDot(var0, var1, (int)var2, 0.0F, 1.0F, 1.0F);
            drawDot(var3, var4, (int)var5, 1.0F, 0.0F, 0.0F);
         } catch (Throwable var7) {
         }
      }
   }

   private static void drawDot(float var0, float var1, int var2, float var3, float var4, float var5) {
      float var6 = 0.15F;
      LineDrawer.addLine(var0 - var6, var1, var2, var0 + var6, var1, var2, var3, var4, var5, 1.0F);
      LineDrawer.addLine(var0, var1 - var6, var2, var0, var1 + var6, var2, var3, var4, var5, 1.0F);
   }

   private static NavPath.Waypoint getWp(NavPath var0, int var1) {
      try {
         Field var2 = NavPath.class.getDeclaredField("waypoints");
         var2.setAccessible(true);
         List var3 = (List)var2.get(var0);
         if (var1 >= 0 && var1 < var3.size()) {
            return (NavPath.Waypoint)var3.get(var1);
         }
      } catch (Exception var4) {
      }

      return null;
   }
}
