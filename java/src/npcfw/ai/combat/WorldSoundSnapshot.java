package npcfw.ai.combat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import zombie.WorldSoundManager;
import zombie.WorldSoundManager.WorldSound;
import zombie.characters.IsoPlayer;

final class WorldSoundSnapshot {
   private static final long CACHE_MS = 35L;
   private static final int MAX_EVENTS = 192;
   private static final Object LOCK = new Object();
   private static final IdentityHashMap<WorldSound, WorldSoundSnapshot.Generation> GENERATIONS = new IdentityHashMap<>();
   private static volatile long capturedAt;
   private static volatile WorldSoundSnapshot.Snapshot cached = WorldSoundSnapshot.Snapshot.EMPTY;
   private static volatile Field soundListField;
   private static volatile boolean soundListLookupFailed;
   private static volatile boolean soundListFailureLogged;
   private static long nextGeneration = 1L;
   private static long captureSerial;

   private WorldSoundSnapshot() {
   }

   static List<WorldSoundSnapshot.Event> current(long var0) {
      return snapshot(var0).events;
   }

   static List<WorldSoundSnapshot.Event> playerEvents(long var0) {
      return snapshot(var0).playerEvents;
   }

   static List<WorldSoundSnapshot.Event> forSource(Object var0, long var1) {
      if (var0 == null) {
         return Collections.emptyList();
      } else {
         List var3 = snapshot(var1).bySource.get(var0);
         return var3 != null ? var3 : Collections.emptyList();
      }
   }

   static List<WorldSoundSnapshot.Event> anonymousZombieEvents(long var0) {
      return snapshot(var0).anonymousZombieEvents;
   }

   private static WorldSoundSnapshot.Snapshot snapshot(long var0) {
      WorldSoundSnapshot.Snapshot var2 = cached;
      if (var0 - capturedAt < 35L) {
         return var2;
      } else {
         synchronized (LOCK) {
            if (var0 - capturedAt < 35L) {
               return cached;
            } else {
               cached = capture();
               capturedAt = var0;
               return cached;
            }
         }
      }
   }

   private static WorldSoundSnapshot.Snapshot capture() {
      long var0 = ++captureSerial;
      WorldSoundManager var2 = WorldSoundManager.instance;
      List var3 = soundList(var2);
      if (var3.isEmpty()) {
         GENERATIONS.clear();
         return WorldSoundSnapshot.Snapshot.EMPTY;
      } else {
         ArrayList var4 = new ArrayList();
         ArrayList var5 = new ArrayList();
         ArrayList var6 = new ArrayList();
         IdentityHashMap<Object, ArrayList<Event>> var7 = new IdentityHashMap();
         synchronized (var3) {
            int var9 = Math.max(0, var3.size() - 192);

            for (int var10 = var9; var10 < var3.size(); var10++) {
               WorldSound var11 = (WorldSound)var3.get(var10);
               if (var11 != null && var11.life > 0 && var11.radius > 0) {
                  WorldSoundSnapshot.Generation var12 = GENERATIONS.get(var11);
                  if (var12 == null) {
                     var12 = new WorldSoundSnapshot.Generation(nextGeneration++, var11.life, var0);
                     GENERATIONS.put(var11, var12);
                  } else {
                     if (var12.lastSeenSerial != var0 - 1L || var11.life >= var12.lastLife) {
                        var12.value = nextGeneration++;
                     }

                     var12.lastLife = var11.life;
                     var12.lastSeenSerial = var0;
                  }

                  WorldSoundSnapshot.Event var13 = new WorldSoundSnapshot.Event(
                     var11.source,
                     var11.x,
                     var11.y,
                     var11.z,
                     var11.radius,
                     var11.volume,
                     var11.life,
                     var11.sourceIsZombie,
                     var11.sourceIsPlayer,
                     eventFingerprint(var11, var12.value),
                     var12.value
                  );
                  var4.add(var13);
                  if (var11.source != null) {
                     var7.computeIfAbsent(var11.source, var0x -> new ArrayList<>()).add(var13);
                  }

                  if (var11.source instanceof IsoPlayer) {
                     var5.add(var13);
                  }

                  if (var11.source == null && var11.sourceIsZombie) {
                     var6.add(var13);
                  }
               }
            }
         }

         GENERATIONS.values().removeIf(var2x -> var2x.lastSeenSerial != var0);
         if (var4.isEmpty()) {
            return WorldSoundSnapshot.Snapshot.EMPTY;
         } else {
            for (Entry var16 : var7.entrySet()) {
               var16.setValue(Collections.unmodifiableList((List)var16.getValue()));
            }

            return new WorldSoundSnapshot.Snapshot(
               Collections.unmodifiableList(var4), Collections.unmodifiableList(var5), Collections.unmodifiableList(var6), Collections.unmodifiableMap(var7)
            );
         }
      }
   }

   private static List<WorldSound> soundList(WorldSoundManager var0) {
      if (var0 != null && !soundListLookupFailed) {
         try {
            Field var1 = soundListField;
            if (var1 == null) {
               synchronized (LOCK) {
                  var1 = soundListField;
                  if (var1 == null) {
                     var1 = var0.getClass().getField("soundList");
                     soundListField = var1;
                  }
               }
            }

            Object var6 = var1.get(var0);
            if (var6 instanceof List) {
               return (List<WorldSound>)var6;
            } else {
               throw new IllegalStateException("WorldSoundManager.soundList is not a List");
            }
         } catch (Throwable var5) {
            soundListLookupFailed = true;
            if (!soundListFailureLogged) {
               soundListFailureLogged = true;
               System.out.println("[NPCFW] World-sound hearing disabled: " + var5.getClass().getSimpleName() + ": " + var5.getMessage());
            }

            return Collections.emptyList();
         }
      } else {
         return Collections.emptyList();
      }
   }

   private static long eventFingerprint(WorldSound var0, long var1) {
      long var3 = var1 * -7046029254386353131L;
      var3 ^= (long)System.identityHashCode(var0.source) << 32;
      var3 ^= (var0.x & 1048575L) << 40;
      var3 ^= (var0.y & 1048575L) << 20;
      var3 ^= var0.z & 1048575L;
      var3 ^= (long)var0.radius << 32 ^ var0.volume;
      var3 ^= var3 >>> 33;
      var3 *= -49064778989728563L;
      return var3 ^ var3 >>> 33;
   }

   static final class Event {
      final Object source;
      final int x;
      final int y;
      final int z;
      final int radius;
      final int volume;
      final int life;
      final boolean sourceIsZombie;
      final boolean sourceIsPlayer;
      final long fingerprint;
      final long sequence;

      Event(Object var1, int var2, int var3, int var4, int var5, int var6, int var7, boolean var8, boolean var9, long var10, long var12) {
         this.source = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.radius = var5;
         this.volume = var6;
         this.life = var7;
         this.sourceIsZombie = var8;
         this.sourceIsPlayer = var9;
         this.fingerprint = var10;
         this.sequence = var12;
      }
   }

   private static final class Generation {
      long value;
      int lastLife;
      long lastSeenSerial;

      Generation(long var1, int var3, long var4) {
         this.value = var1;
         this.lastLife = var3;
         this.lastSeenSerial = var4;
      }
   }

   private static final class Snapshot {
      static final WorldSoundSnapshot.Snapshot EMPTY = new WorldSoundSnapshot.Snapshot(
         Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyMap()
      );
      final List<WorldSoundSnapshot.Event> events;
      final List<WorldSoundSnapshot.Event> playerEvents;
      final List<WorldSoundSnapshot.Event> anonymousZombieEvents;
      final Map<Object, List<WorldSoundSnapshot.Event>> bySource;

      Snapshot(
         List<WorldSoundSnapshot.Event> var1,
         List<WorldSoundSnapshot.Event> var2,
         List<WorldSoundSnapshot.Event> var3,
         Map<Object, List<WorldSoundSnapshot.Event>> var4
      ) {
         this.events = var1;
         this.playerEvents = var2;
         this.anonymousZombieEvents = var3;
         this.bySource = var4;
      }
   }
}
