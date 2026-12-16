package npcfw.safehouse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaTableIterator;
import zombie.core.Core;
import zombie.core.SpriteRenderer;
import zombie.core.math.PZMath;
import zombie.core.opengl.GLStateRenderThread;
import zombie.core.opengl.VBORenderer;
import zombie.core.sprite.SpriteRenderState;
import zombie.core.textures.Texture;
import zombie.core.textures.TextureDraw.GenericDrawer;
import zombie.debug.LineDrawer;
import zombie.iso.IsoCamera;
import zombie.iso.IsoDepthHelper;
import zombie.iso.PlayerCamera;

public final class SafehouseAreaRenderer {
   private static final int MAX_RENDER_TILES = 50000;
   private static final long REQUEST_TTL_MS = 120L;
   private static final Object LOCK = new Object();
   private static final ArrayList<SafehouseAreaRenderer.RenderRequest> REQUESTS = new ArrayList<>();
   private static volatile boolean hookInstalled = false;

   private SafehouseAreaRenderer() {
   }

   public static void markHookInstalled() {
      hookInstalled = true;
   }

   public static boolean queue(Object var0, int var1, int var2, float var3, float var4, float var5, float var6) {
      if (!hookInstalled) {
         return false;
      } else if (!(var0 instanceof KahluaTable)) {
         return false;
      } else {
         long var7 = System.currentTimeMillis();
         String var9 = requestKey(var1, var2, var3, var4, var5, var6);
         synchronized (LOCK) {
            for (SafehouseAreaRenderer.RenderRequest var12 : REQUESTS) {
               if (var12.key.equals(var9) && var12.source == var0) {
                  var12.createdAtMs = var7;
                  pruneStaleLocked(var7);
                  return true;
               }
            }
         }

         SafehouseAreaRenderer.TileMask var17 = readTileMask((KahluaTable)var0);
         if (!var17.tiles.isEmpty() && var17.tiles.size() <= 50000) {
            ArrayList var18 = buildFillRects(var17);
            if (var18.isEmpty()) {
               return false;
            } else {
               SafehouseAreaRenderer.RenderRequest var19 = new SafehouseAreaRenderer.RenderRequest(
                  var1, var2, var3, var4, var5, var6, var7, var9, var0, var17, var18
               );
               synchronized (LOCK) {
                  replaceRequest(var19);
                  pruneStaleLocked(var19.createdAtMs);
                  return true;
               }
            }
         } else {
            return false;
         }
      }
   }

   public static void renderQueued() {
      if (hookInstalled) {
         int var0 = IsoCamera.frameState.playerIndex;
         long var1 = System.currentTimeMillis();
         ArrayList<SafehouseAreaRenderer.RenderRequest> var3 = new ArrayList();
         synchronized (LOCK) {
            pruneStaleLocked(var1);

            for (SafehouseAreaRenderer.RenderRequest var6 : REQUESTS) {
               if (var6.playerIndex == var0) {
                  var3.add(var6);
               }
            }
         }

         for (SafehouseAreaRenderer.RenderRequest var10 : var3) {
            SpriteRenderer.instance
               .drawGeneric(new SafehouseAreaRenderer.FillDrawer(var10.fillRects, var10.playerIndex, var10.z, var10.r, var10.g, var10.b, var10.a));
            drawOuterBoundary(var10.mask, var10.z, var10.r, var10.g, var10.b, Math.max(0.85F, Math.min(1.0F, var10.a + 0.45F)));
         }
      }
   }

   private static void replaceRequest(SafehouseAreaRenderer.RenderRequest var0) {
      for (int var1 = 0; var1 < REQUESTS.size(); var1++) {
         if (REQUESTS.get(var1).key.equals(var0.key)) {
            REQUESTS.set(var1, var0);
            return;
         }
      }

      REQUESTS.add(var0);
   }

   private static void pruneStaleLocked(long var0) {
      Iterator var2 = REQUESTS.iterator();

      while (var2.hasNext()) {
         SafehouseAreaRenderer.RenderRequest var3 = (SafehouseAreaRenderer.RenderRequest)var2.next();
         if (var0 - var3.createdAtMs > 120L) {
            var2.remove();
         }
      }
   }

   private static String requestKey(int var0, int var1, float var2, float var3, float var4, float var5) {
      return var0 + ":" + var1 + ":" + var2 + ":" + var3 + ":" + var4 + ":" + var5;
   }

   private static SafehouseAreaRenderer.TileMask readTileMask(KahluaTable var0) {
      SafehouseAreaRenderer.TileMask var1 = new SafehouseAreaRenderer.TileMask();
      int var2 = Math.max(0, var0.len());

      for (int var3 = 1; var3 <= var2; var3++) {
         addArea(var1, var0.rawget(var3));
      }

      if (!var1.tiles.isEmpty()) {
         return var1;
      } else {
         KahluaTableIterator var4 = var0.iterator();

         while (var4.advance()) {
            addArea(var1, var4.getValue());
         }

         return var1;
      }
   }

   private static void addArea(SafehouseAreaRenderer.TileMask var0, Object var1) {
      if (var1 instanceof KahluaTable) {
         KahluaTable var2 = (KahluaTable)var1;
         Integer var3 = intValue(var2.rawget("x1"));
         Integer var4 = intValue(var2.rawget("y1"));
         Integer var5 = intValue(var2.rawget("x2"));
         Integer var6 = intValue(var2.rawget("y2"));
         if (var3 != null && var4 != null && var5 != null && var6 != null) {
            int var7 = Math.min(var3, var5);
            int var8 = Math.min(var4, var6);
            int var9 = Math.max(var3, var5);
            int var10 = Math.max(var4, var6);

            for (int var11 = var8; var11 <= var10; var11++) {
               for (int var12 = var7; var12 <= var9; var12++) {
                  var0.add(var12, var11);
                  if (var0.tiles.size() > 50000) {
                     return;
                  }
               }
            }
         }
      }
   }

   private static ArrayList<SafehouseAreaRenderer.Rect> buildFillRects(SafehouseAreaRenderer.TileMask var0) {
      ArrayList var1 = new ArrayList();
      HashSet var2 = new HashSet();

      for (int var3 = var0.minY; var3 <= var0.maxY; var3++) {
         int var4 = var0.minX;

         while (var4 <= var0.maxX) {
            long var5 = cellKey(var4, var3);
            if (var0.tiles.contains(var5) && !var2.contains(var5)) {
               int var7;
               for (var7 = var4; var4 <= var0.maxX; var4++) {
                  long var8 = cellKey(var4, var3);
                  if (!var0.tiles.contains(var8) || var2.contains(var8)) {
                     break;
                  }
               }

               int var15 = var4 - 1;
               int var9 = var3;
               boolean var10 = true;

               while (var10 && var9 + 1 <= var0.maxY) {
                  int var11 = var9 + 1;

                  for (int var12 = var7; var12 <= var15; var12++) {
                     long var13 = cellKey(var12, var11);
                     if (!var0.tiles.contains(var13) || var2.contains(var13)) {
                        var10 = false;
                        break;
                     }
                  }

                  if (var10) {
                     var9 = var11;
                  }
               }

               for (int var16 = var3; var16 <= var9; var16++) {
                  for (int var17 = var7; var17 <= var15; var17++) {
                     var2.add(cellKey(var17, var16));
                  }
               }

               var1.add(new SafehouseAreaRenderer.Rect(var7, var3, var15 + 1, var9 + 1));
            } else {
               var4++;
            }
         }
      }

      return var1;
   }

   private static void drawOuterBoundary(SafehouseAreaRenderer.TileMask var0, int var1, float var2, float var3, float var4, float var5) {
      for (int var6 = var0.minY; var6 <= var0.maxY; var6++) {
         drawHorizontalRuns(var0, var6, var6, var1, var2, var3, var4, var5, -1);
         drawHorizontalRuns(var0, var6, var6 + 1, var1, var2, var3, var4, var5, 1);
      }

      for (int var7 = var0.minX; var7 <= var0.maxX; var7++) {
         drawVerticalRuns(var0, var7, var7, var1, var2, var3, var4, var5, -1);
         drawVerticalRuns(var0, var7, var7 + 1, var1, var2, var3, var4, var5, 1);
      }
   }

   private static void drawHorizontalRuns(
      SafehouseAreaRenderer.TileMask var0, int var1, int var2, int var3, float var4, float var5, float var6, float var7, int var8
   ) {
      int var9 = var0.minX;

      while (var9 <= var0.maxX) {
         if (var0.has(var9, var1) && !var0.has(var9, var1 + var8)) {
            int var10 = var9;

            while (var9 <= var0.maxX && var0.has(var9, var1) && !var0.has(var9, var1 + var8)) {
               var9++;
            }

            LineDrawer.addLine(var10, var2, var3, var9, var2, var3, var4, var5, var6, var7);
         } else {
            var9++;
         }
      }
   }

   private static void drawVerticalRuns(
      SafehouseAreaRenderer.TileMask var0, int var1, int var2, int var3, float var4, float var5, float var6, float var7, int var8
   ) {
      int var9 = var0.minY;

      while (var9 <= var0.maxY) {
         if (var0.has(var1, var9) && !var0.has(var1 + var8, var9)) {
            int var10 = var9;

            while (var9 <= var0.maxY && var0.has(var1, var9) && !var0.has(var1 + var8, var9)) {
               var9++;
            }

            LineDrawer.addLine(var2, var10, var3, var2, var9, var3, var4, var5, var6, var7);
         } else {
            var9++;
         }
      }
   }

   private static Integer intValue(Object var0) {
      if (var0 instanceof Number) {
         return (int)Math.floor(((Number)var0).doubleValue());
      } else if (var0 instanceof String) {
         try {
            return (int)Math.floor(Double.parseDouble((String)var0));
         } catch (NumberFormatException var2) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static long cellKey(int var0, int var1) {
      return (long)var0 << 32 ^ var1 & 4294967295L;
   }

   private static final class FillDrawer extends GenericDrawer {
      private final ArrayList<SafehouseAreaRenderer.Rect> rects;
      private final int playerIndex;
      private final int z;
      private final float r;
      private final float g;
      private final float b;
      private final float a;

      FillDrawer(ArrayList<SafehouseAreaRenderer.Rect> var1, int var2, int var3, float var4, float var5, float var6, float var7) {
         this.rects = var1;
         this.playerIndex = var2;
         this.z = var3;
         this.r = var4;
         this.g = var5;
         this.b = var6;
         this.a = var7;
      }

      @Override
      public void render() {
         if (this.rects != null && !this.rects.isEmpty()) {
            SpriteRenderState var1 = SpriteRenderer.instance.getRenderingState();
            int var2 = this.playerIndex;
            if (var2 < 0 || var2 >= var1.playerCamera.length || var1.playerCamera[var2] == null) {
               var2 = var1.playerIndex;
            }

            PlayerCamera var3 = var1.playerCamera[var2];
            float var4 = var3.rightClickX;
            float var5 = var3.rightClickY;
            float var6 = var3.getTOffX();
            float var7 = var3.getTOffY();
            float var8 = var3.deferedX;
            float var9 = var3.deferedY;
            float var10 = Core.getInstance().floatParamMap.get(0);
            float var11 = Core.getInstance().floatParamMap.get(1);
            float var12 = Core.getInstance().floatParamMap.get(2);
            float var13 = var10 - var3.XToIso(-var6 - var4, -var7 - var5, 0.0F);
            float var14 = var11 - var3.YToIso(-var6 - var4, -var7 - var5, 0.0F);
            var13 += var8;
            var14 += var9;
            double var15 = var3.offscreenWidth / 1920.0F;
            double var17 = var3.offscreenHeight / 1920.0F;
            Matrix4f var19 = Core.getInstance().projectionMatrixStack.alloc();
            var19.setOrtho(-((float)var15) / 2.0F, (float)var15 / 2.0F, -((float)var17) / 2.0F, (float)var17 / 2.0F, -10.0F, 10.0F);
            Core.getInstance().projectionMatrixStack.push(var19);
            GL11.glEnable(2929);
            GL11.glDepthFunc(515);
            GL11.glDepthMask(false);
            GL11.glBlendFunc(770, 771);

            for (SafehouseAreaRenderer.Rect var21 : this.rects) {
               this.renderRect(var10, var11, var12, var13, var14, var21);
            }

            VBORenderer.getInstance().flush();
            Core.getInstance().projectionMatrixStack.pop();
            GLStateRenderThread.restore();
         }
      }

      private void renderRect(float var1, float var2, float var3, float var4, float var5, SafehouseAreaRenderer.Rect var6) {
         VBORenderer var7 = VBORenderer.getInstance();
         float var8 = var6.x1;
         float var9 = var6.y1;
         float var10 = var6.x2;
         float var11 = var6.y2;
         float var12 = (var8 + var10) / 2.0F;
         float var13 = (var9 + var11) / 2.0F;
         float var14 = var12 + var13 < var1 + var2 ? -1.4E-4F : -1.0E-4F;
         float var15 = IsoDepthHelper.getSquareDepthData(PZMath.fastfloor(var1), PZMath.fastfloor(var2), var8, var9, this.z).depthStart + var14;
         float var16 = IsoDepthHelper.getSquareDepthData(PZMath.fastfloor(var1), PZMath.fastfloor(var2), var10, var9, this.z).depthStart + var14;
         float var17 = IsoDepthHelper.getSquareDepthData(PZMath.fastfloor(var1), PZMath.fastfloor(var2), var10, var11, this.z).depthStart + var14;
         float var18 = IsoDepthHelper.getSquareDepthData(PZMath.fastfloor(var1), PZMath.fastfloor(var2), var8, var11, this.z).depthStart + var14;
         Matrix4f var19 = Core.getInstance().modelViewMatrixStack.alloc();
         var19.scaling(Core.scale);
         var19.scale(1.0F);
         var19.rotate((float) (Math.PI / 6), 1.0F, 0.0F, 0.0F);
         var19.rotate((float) (Math.PI * 3.0 / 4.0), 0.0F, 1.0F, 0.0F);
         double var20 = var12 - var4;
         double var22 = var13 - var5;
         double var24 = (this.z - var3) * 2.44949F;
         var19.translate(-((float)var20), (float)var24, -((float)var22));
         var19.scale(-1.0F, 1.0F, -1.0F);
         var19.translate(0.0F, -0.71999997F, 0.0F);
         var7.cmdPushAndLoadMatrix(5888, var19);
         var7.startRun(var7.formatPositionColorUvDepth);
         var7.setMode(7);
         var7.setDepthTest(true);
         var7.setTextureID(Texture.getWhite().getTextureId());
         var7.addQuadDepth(
            var8 - var12,
            0.0F,
            var9 - var13,
            0.0F,
            0.0F,
            var15,
            var10 - var12,
            0.0F,
            var9 - var13,
            1.0F,
            0.0F,
            var16,
            var10 - var12,
            0.0F,
            var11 - var13,
            1.0F,
            1.0F,
            var17,
            var8 - var12,
            0.0F,
            var11 - var13,
            0.0F,
            1.0F,
            var18,
            this.r,
            this.g,
            this.b,
            this.a
         );
         var7.endRun();
         var7.cmdPopMatrix(5888);
      }
   }

   private static final class Rect {
      final int x1;
      final int y1;
      final int x2;
      final int y2;

      Rect(int var1, int var2, int var3, int var4) {
         this.x1 = var1;
         this.y1 = var2;
         this.x2 = var3;
         this.y2 = var4;
      }
   }

   private static final class RenderRequest {
      final int playerIndex;
      final int z;
      final float r;
      final float g;
      final float b;
      final float a;
      long createdAtMs;
      final String key;
      final Object source;
      final SafehouseAreaRenderer.TileMask mask;
      final ArrayList<SafehouseAreaRenderer.Rect> fillRects;

      RenderRequest(
         int var1,
         int var2,
         float var3,
         float var4,
         float var5,
         float var6,
         long var7,
         String var9,
         Object var10,
         SafehouseAreaRenderer.TileMask var11,
         ArrayList<SafehouseAreaRenderer.Rect> var12
      ) {
         this.playerIndex = var1;
         this.z = var2;
         this.r = var3;
         this.g = var4;
         this.b = var5;
         this.a = var6;
         this.createdAtMs = var7;
         this.key = var9;
         this.source = var10;
         this.mask = var11;
         this.fillRects = var12;
      }
   }

   private static final class TileMask {
      final HashSet<Long> tiles = new HashSet<>();
      int minX = Integer.MAX_VALUE;
      int minY = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxY = Integer.MIN_VALUE;

      void add(int var1, int var2) {
         long var3 = SafehouseAreaRenderer.cellKey(var1, var2);
         if (this.tiles.add(var3)) {
            this.minX = Math.min(this.minX, var1);
            this.minY = Math.min(this.minY, var2);
            this.maxX = Math.max(this.maxX, var1);
            this.maxY = Math.max(this.maxY, var2);
         }
      }

      boolean has(int var1, int var2) {
         return this.tiles.contains(SafehouseAreaRenderer.cellKey(var1, var2));
      }
   }
}
