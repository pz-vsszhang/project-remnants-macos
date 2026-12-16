package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoTree;

public final class LumberAreaScanner {
   private static final LumberAreaScanner INSTANCE = new LumberAreaScanner();
   private static final long REFRESH_MS = 5000L;
   private final Map<FactionBase, LumberAreaScanner.CachedBase> cache = new WeakHashMap<>();

   private LumberAreaScanner() {
   }

   public static LumberAreaScanner getInstance() {
      return INSTANCE;
   }

   public synchronized void invalidate() {
      this.cache.clear();
   }

   public synchronized LumberAreaScanner.ScanResult scan(FactionBase var1) {
      String var2 = this.signature(var1);
      long var3 = System.currentTimeMillis();
      LumberAreaScanner.CachedBase var5 = this.cache.get(var1);
      if (var5 != null && var2.equals(var5.signature) && var3 < var5.refreshAfterMs) {
         return var5.result;
      } else {
         LumberAreaScanner.ScanResult var6 = this.scanNow(var1, var3);
         this.cache.put(var1, new LumberAreaScanner.CachedBase(var2, var6, var3 + 5000L));
         return var6;
      }
   }

   private LumberAreaScanner.ScanResult scanNow(FactionBase var1, long var2) {
      if (var1 != null && var1.lumberArea != null) {
         FactionBase.LumberArea var4 = var1.lumberArea;
         IsoCell var5 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
         if (var5 == null) {
            return LumberAreaScanner.ScanResult.unavailable(var4, var2);
         } else {
            int var6 = 0;
            int var7 = 0;
            ArrayList var8 = new ArrayList();

            for (int var9 = var4.minY; var9 <= var4.maxY; var9++) {
               for (int var10 = var4.minX; var10 <= var4.maxX; var10++) {
                  IsoGridSquare var11 = var5.getGridSquare(var10, var9, var4.z);
                  if (var11 == null) {
                     var7++;
                  } else {
                     var6++;
                     IsoTree var12 = var11.getTree();
                     if (var12 != null) {
                        var8.add(new LumberAreaScanner.TreeRef(var10, var9, var4.z, var12.getSize()));
                     }
                  }
               }
            }

            return new LumberAreaScanner.ScanResult(true, var4.enabled, var7 == 0, var4.tileCount(), var6, var7, var8.size(), var2, var8);
         }
      } else {
         return LumberAreaScanner.ScanResult.empty();
      }
   }

   private String signature(FactionBase var1) {
      if (var1 != null && var1.lumberArea != null) {
         FactionBase.LumberArea var2 = var1.lumberArea;
         StringBuilder var3 = new StringBuilder();
         var3.append(var1.baseId)
            .append('|')
            .append(var2.minX)
            .append(':')
            .append(var2.minY)
            .append(':')
            .append(var2.maxX)
            .append(':')
            .append(var2.maxY)
            .append(':')
            .append(var2.z)
            .append(':')
            .append(var2.enabled)
            .append('|');
         return var3.toString();
      } else {
         return "none";
      }
   }

   private static final class CachedBase {
      final String signature;
      final LumberAreaScanner.ScanResult result;
      final long refreshAfterMs;

      CachedBase(String var1, LumberAreaScanner.ScanResult var2, long var3) {
         this.signature = var1;
         this.result = var2;
         this.refreshAfterMs = var3;
      }
   }

   public static final class ScanResult {
      public final boolean configured;
      public final boolean enabled;
      public final boolean complete;
      public final long areaTiles;
      public final int loadedTiles;
      public final int missingTiles;
      public final int totalTrees;
      public final long scannedAtMs;
      public final List<LumberAreaScanner.TreeRef> trees;

      ScanResult(boolean var1, boolean var2, boolean var3, long var4, int var6, int var7, int var8, long var9, List<LumberAreaScanner.TreeRef> var11) {
         this.configured = var1;
         this.enabled = var2;
         this.complete = var3;
         this.areaTiles = var4;
         this.loadedTiles = var6;
         this.missingTiles = var7;
         this.totalTrees = var8;
         this.scannedAtMs = var9;
         this.trees = Collections.unmodifiableList(new ArrayList<>(var11));
      }

      static LumberAreaScanner.ScanResult empty() {
         return new LumberAreaScanner.ScanResult(false, false, true, 0L, 0, 0, 0, 0L, Collections.emptyList());
      }

      static LumberAreaScanner.ScanResult unavailable(FactionBase.LumberArea var0, long var1) {
         return new LumberAreaScanner.ScanResult(
            true, var0.enabled, false, var0.tileCount(), 0, (int)Math.min(2147483647L, var0.tileCount()), 0, var1, Collections.emptyList()
         );
      }
   }

   public static final class TreeRef {
      public final int x;
      public final int y;
      public final int z;
      public final int size;

      TreeRef(int var1, int var2, int var3, int var4) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.size = var4;
      }
   }
}
