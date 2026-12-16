package npcfw.omni;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import zombie.iso.ChunkSaveWorker;
import zombie.iso.IsoCell;
import zombie.iso.IsoChunk;
import zombie.iso.IsoChunkMap;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.iso.WorldStreamer;
import zombie.network.GameClient;
import zombie.network.GameServer;

public final class RemoteWorldAccess {
   public static final int MAX_CHUNKS = 25;
   private static final ThreadLocal<Integer> scope = ThreadLocal.withInitial(() -> 0);
   private static final Map<Integer, IsoChunk> leased = new LinkedHashMap<>();
   private static final Set<IsoChunk> ready = Collections.newSetFromMap(new IdentityHashMap<>());
   private static final ArrayDeque<RemoteWorldAccess.Request> queue = new ArrayDeque<>();
   private static IsoChunkMap owner;
   private static RemoteWorldAccess.Request active;
   private static long started;
   private static String fault = "";
   private static int peak;
   private static long completed;
   private static double lastWorkMillis;
   private static double peakWorkMillis;
   private static double lastLoadMillis;

   public static boolean available() {
      return Boolean.getBoolean("npcfw.remote.mapPatch")
         && Boolean.getBoolean("npcfw.remote.cellPatch")
         && !GameClient.client
         && !GameServer.server
         && fault.isEmpty();
   }

   public static boolean submit(float var0, float var1, RemoteWorldAccess.Work var2, Consumer<String> var3) {
      if (available() && queue.size() < 128) {
         byte var4 = 8;
         queue.addLast(new RemoteWorldAccess.Request(Math.floorDiv((int)Math.floor(var0), var4), Math.floorDiv((int)Math.floor(var1), var4), var2, var3));
         return true;
      } else {
         return false;
      }
   }

   public static void tick() {
      if (IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         if (!available()) {
            if (!fault.isEmpty() && !leased.isEmpty() && ready.size() == leased.size()) {
               release();
               active = null;
            }
         } else if (active == null) {
            active = queue.pollFirst();
            if (active != null) {
               started = System.nanoTime();

               try {
                  acquire();
               } catch (Exception var8) {
                  finish(var8.toString());
               }
            }
         } else if (ready.size() < leased.size()) {
            if (System.nanoTime() - started > 30000000000L) {
               fault = "Chunk loading timed out";
               active.done.accept(fault);
            }
         } else {
            String var0 = "";
            lastLoadMillis = (System.nanoTime() - started) / 1000000.0;
            long var1 = System.nanoTime();
            scope.set(scope.get() + 1);

            try {
               active.work.run();
               completed++;
            } catch (Exception var9) {
               var9.printStackTrace();
               var0 = var9.toString();
            } finally {
               scope.set(scope.get() - 1);
               lastWorkMillis = (System.nanoTime() - var1) / 1000000.0;
               peakWorkMillis = Math.max(peakWorkMillis, lastWorkMillis);
            }

            finish(var0);
         }
      }
   }

   private static void acquire() {
      IsoCell var0 = IsoWorld.instance.currentCell;
      if (owner == null) {
         owner = new IsoChunkMap(var0);
      }

      owner.worldX = active.cx;
      owner.worldY = active.cy;
      IsoChunkMap.bSettingChunk.lock();

      try {
         for (int var1 = active.cy - 2; var1 <= active.cy + 2; var1++) {
            for (int var2 = active.cx - 2; var2 <= active.cx + 2; var2++) {
               if (IsoWorld.instance.metaGrid.isValidChunk(var2, var1)) {
                  int var3 = (var2 << 16) + var1;
                  IsoChunk var4 = IsoChunkMap.SharedChunks.get(var3);
                  if (var4 == null) {
                     var4 = IsoChunkMap.chunkStore.poll();
                     if (var4 == null) {
                        var4 = new IsoChunk(var0);
                     }

                     var4.assignLoadID();
                     var4.wx = var2;
                     var4.wy = var1;
                     var4.refs.add(owner);
                     leased.put(var3, var4);
                     IsoChunkMap.SharedChunks.put(var3, var4);
                     WorldStreamer.instance.addJob(var4, var2, var1, true);
                  } else {
                     if (!var4.refs.contains(owner)) {
                        var4.refs.add(owner);
                     }

                     leased.put(var3, var4);
                     if (var4.loaded) {
                        ready.add(var4);
                     }
                  }
               }
            }
         }

         peak = Math.max(peak, leased.size());
         if (leased.isEmpty()) {
            throw new IllegalStateException("No valid chunks at destination");
         }
      } finally {
         IsoChunkMap.bSettingChunk.unlock();
      }
   }

   public static boolean accept(IsoChunkMap var0, IsoChunk var1, boolean var2) {
      boolean var3 = var0.setChunkDirect(var1, var2);
      if (leased.get((var1.wx << 16) + var1.wy) != var1) {
         return var3;
      } else {
         if (!var1.loaded) {
            scope.set(scope.get() + 1);

            try {
               var1.loaded = true;
               var1.setCache();
            } finally {
               scope.set(scope.get() - 1);
            }
         }

         return true;
      }
   }

   public static void complete(IsoChunk var0) {
      boolean var1 = leased.get((var0.wx << 16) + var0.wy) == var0;
      if (var1) {
         scope.set(scope.get() + 1);
      }

      try {
         var0.doLoadGridsquare();
         if (var1) {
            ready.add(var0);
         }

         WorldTransfers.reconcile(var0);
      } finally {
         if (var1) {
            scope.set(scope.get() - 1);
         }
      }
   }

   public static IsoGridSquare square(IsoGridSquare var0, int var1, int var2, int var3) {
      if (var0 == null && scope.get() != 0) {
         byte var4 = 8;
         IsoChunk var5 = leased.get((Math.floorDiv(var1, var4) << 16) + Math.floorDiv(var2, var4));
         if (var5 != null && var3 >= var5.minLevel && var3 <= var5.maxLevel) {
            IsoGridSquare[][] var6 = var5.squares;
            int var7 = var5.squaresIndexOfLevel(var3);
            if (var6 != null && var7 >= 0 && var7 < var6.length) {
               IsoGridSquare[] var8 = var6[var7];
               int var9 = Math.floorMod(var2, var4) * var4 + Math.floorMod(var1, var4);
               return var8 != null && var9 < var8.length ? var8[var9] : null;
            } else {
               return null;
            }
         } else {
            return null;
         }
      } else {
         return var0;
      }
   }

   public static IsoChunk chunk(IsoChunk var0, int var1, int var2) {
      return var0 == null && scope.get() != 0 ? leased.get((var1 << 16) + var2) : var0;
   }

   public static IsoChunk squareChunk(int var0, int var1) {
      if (scope.get() == 0) {
         return null;
      } else {
         byte var2 = 8;
         return leased.get((Math.floorDiv(var0, var2) << 16) + Math.floorDiv(var1, var2));
      }
   }

   public static void connectSquare(IsoGridSquare var0) {
      IsoChunk var1 = squareChunk(var0.x, var0.y);
      if (var1 != null) {
         byte var2 = 8;
         var1.setSquare(Math.floorMod(var0.x, var2), Math.floorMod(var0.y, var2), var0.z, var0);
      }
   }

   public static Collection<IsoChunk> chunks() {
      return Collections.unmodifiableCollection(leased.values());
   }

   private static void finish(String var0) {
      RemoteWorldAccess.Request var1 = active;

      try {
         release();
      } catch (Exception var3) {
         var0 = var3.toString();
         fault = var0;
      }

      active = null;
      var1.done.accept(var0);
   }

   private static void release() {
      IsoChunkMap.bSettingChunk.lock();
      scope.set(scope.get() + 1);
      RuntimeException var0 = null;

      try {
         for (IsoChunk var2 : leased.values()) {
            try {
               var2.refs.remove(owner);
               if (var2.refs.isEmpty()) {
                  IsoChunkMap.SharedChunks.remove((var2.wx << 16) + var2.wy);
                  if (ready.contains(var2) && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
                     var2.removeFromWorld();
                     ChunkSaveWorker.instance.Add(var2);
                  }
               }
            } catch (RuntimeException var7) {
               var0 = var7;
            }
         }
      } finally {
         scope.set(scope.get() - 1);
         IsoChunkMap.bSettingChunk.unlock();
         leased.clear();
         ready.clear();
      }

      if (var0 != null) {
         throw var0;
      }
   }

   public static void reset() {
      queue.clear();

      try {
         if (!leased.isEmpty()) {
            release();
         }
      } catch (RuntimeException var1) {
         System.err.println("[NPCFW Omni] Chunk cleanup failed: " + var1);
      }

      leased.clear();
      ready.clear();
      active = null;
      owner = null;
      fault = "";
      peak = 0;
      completed = 0L;
      lastWorkMillis = 0.0;
      peakWorkMillis = 0.0;
      lastLoadMillis = 0.0;
   }

   public static void prepareSave() {
      for (IsoChunk var1 : ready) {
         ChunkSaveWorker.instance.AddHotSave(var1);
      }
   }

   public static String status() {
      return "ready="
         + available()
         + ", chunks="
         + leased.size()
         + ", peak="
         + peak
         + ", queued="
         + queue.size()
         + ", completed="
         + completed
         + ", workMillis="
         + lastWorkMillis
         + ", peakWorkMillis="
         + peakWorkMillis
         + ", loadMillis="
         + lastLoadMillis
         + ", fault="
         + fault;
   }

   private static final class Request {
      final int cx;
      final int cy;
      final RemoteWorldAccess.Work work;
      final Consumer<String> done;

      Request(int var1, int var2, RemoteWorldAccess.Work var3, Consumer<String> var4) {
         this.cx = var1;
         this.cy = var2;
         this.work = var3;
         this.done = var4;
      }
   }

   public interface Work {
      void run() throws Exception;
   }
}
