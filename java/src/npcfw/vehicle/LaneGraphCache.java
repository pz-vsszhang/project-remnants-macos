package npcfw.vehicle;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;

final class LaneGraphCache {
   private static final int REGION_STRIDE = 32;
   private static final int REGION_MARGIN = 24;
   private static final int REGION_SIZE = 80;
   private static final int MAX_REGIONS = 12;
   private static final Map<LaneGraphCache.Key, LaneGraph> CACHE = new LinkedHashMap<LaneGraphCache.Key, LaneGraph>(12, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Entry<LaneGraphCache.Key, LaneGraph> var1) {
         return this.size() > 12;
      }
   };

   private LaneGraphCache() {
   }

   static synchronized LaneGraph graphAround(float var0, float var1, float var2) {
      int var3 = (int)Math.floor(var2);
      int var4 = Math.floorDiv((int)Math.floor(var0), 32);
      int var5 = Math.floorDiv((int)Math.floor(var1), 32);
      LaneGraphCache.Key var6 = new LaneGraphCache.Key(var4, var5, var3);
      LaneGraph var7 = CACHE.get(var6);
      if (var7 != null) {
         return var7;
      } else {
         int var8 = var4 * 32 - 24;
         int var9 = var5 * 32 - 24;
         RoadRaster var10 = RoadRaster.scan(var8, var9, var3, 80, 80);
         var7 = LaneGraphBuilder.build(var10);
         CACHE.put(var6, var7);
         return var7;
      }
   }

   static synchronized void clear() {
      CACHE.clear();
   }

   static synchronized int size() {
      return CACHE.size();
   }

   private static final class Key {
      final int x;
      final int y;
      final int z;

      Key(int var1, int var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }

      @Override
      public boolean equals(Object var1) {
         if (this == var1) {
            return true;
         } else if (!(var1 instanceof LaneGraphCache.Key)) {
            return false;
         } else {
            LaneGraphCache.Key var2 = (LaneGraphCache.Key)var1;
            return this.x == var2.x && this.y == var2.y && this.z == var2.z;
         }
      }

      @Override
      public int hashCode() {
         int var1 = this.x;
         var1 = 31 * var1 + this.y;
         return 31 * var1 + this.z;
      }
   }
}
