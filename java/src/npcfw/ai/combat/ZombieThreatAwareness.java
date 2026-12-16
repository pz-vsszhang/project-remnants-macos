package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import npcfw.ai.bt.Blackboard;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.LosUtil;
import zombie.iso.LosUtil.TestResults;
import zombie.scripting.objects.CharacterTrait;

public final class ZombieThreatAwareness {
   public static final String KEY_ACTIVE = "zombieAwareness.active";
   public static final String KEY_TARGET = "zombieAwareness.target";
   public static final String KEY_X = "zombieAwareness.x";
   public static final String KEY_Y = "zombieAwareness.y";
   public static final String KEY_Z = "zombieAwareness.z";
   public static final String KEY_CONFIDENCE = "zombieAwareness.confidence";
   public static final String KEY_UNCERTAINTY = "zombieAwareness.uncertainty";
   public static final String KEY_SOURCE = "zombieAwareness.source";
   public static final String KEY_RETAIN_RANGE = "zombieAwareness.retainRange";
   public static final String KEY_REACT_AT = "zombieAwareness.reactAt";
   public static final String KEY_EXPIRES_AT = "zombieAwareness.expiresAt";
   public static final String KEY_LAST_UPDATED = "zombieAwareness.lastUpdated";
   private static final String GENERIC_TARGET = "suspectedZombie";
   private static final String GENERIC_X = "investigateX";
   private static final String GENERIC_Y = "investigateY";
   private static final String GENERIC_Z = "investigateZ";
   private static final long VISUAL_MEMORY_MS = 3500L;
   private static final long HEARD_MEMORY_MS = 2600L;
   private static final long CLOSE_HEARD_MEMORY_MS = 4500L;
   private static final float ACTIVE_CONFIDENCE = 0.22F;
   private static final float KEEP_CURRENT_MARGIN = 0.18F;
   private static final float MAX_MEMORY_RANGE = 18.0F;
   private static final float CLOSE_BODY_SOUND_RANGE = 2.8F;
   private static final float WALK_SOUND_RANGE = 5.6F;
   private static final float SPRINTER_SOUND_RANGE = 8.5F;
   private static final float PURSUIT_SOUND_RANGE = 12.0F;

   private ZombieThreatAwareness() {
   }

   static boolean canHearCloseThreat(IsoPlayer var0, float var1) {
      float var2 = 2.8F * humanHearingMultiplier(var0);
      return var2 > 0.0F && var1 <= var2 * var2;
   }

   public static void update(IsoPlayer var0, Blackboard var1, IsoCell var2, ArrayList<IsoZombie> var3, ArrayList<IsoZombie> var4, IsoMovingObject var5) {
      if (var0 != null && var1 != null && var2 != null) {
         long var6 = System.currentTimeMillis();
         IsoZombie var8 = bestVisibleZombie(var5, var4);
         if (var8 != null) {
            writeMemory(var1, var8, var8.getX(), var8.getY(), var8.getZ(), 1.0F, 0.15F, "seen", 18.0F, var6, var6, var6 + 3500L);
         } else {
            ZombieThreatAwareness.Memory var9 = readMemory(var1, var6);
            ZombieThreatAwareness.SoundCandidate var10 = findHeardZombie(var0, var2, var3, var9, var6);
            if (var10 != null && shouldSwitch(var9, var10, var6)) {
               long var14 = var10.distance <= 2.8F ? 4500L : 2600L;
               writeMemory(
                  var1,
                  var10.zombie,
                  var10.x,
                  var10.y,
                  var10.z,
                  var10.confidence,
                  var10.uncertainty,
                  var10.source,
                  18.0F,
                  var6,
                  var6 + var10.reactionDelayMs,
                  var6 + var14
               );
            } else {
               if (var9 != null && var9.isUsable(var0, var6)) {
                  float var11 = Math.max(0.0F, (float)(var6 - var9.lastUpdated) / 1000.0F);
                  float var12 = Math.max(0.0F, var9.confidence - var11 * 0.2F);
                  float var13 = Math.min(4.5F, var9.uncertainty + var11 * 0.35F);
                  if (var12 >= 0.11F || var6 <= var9.expiresAt) {
                     writeMemory(var1, var9.zombie, var9.x, var9.y, var9.z, var12, var13, "lost", var9.retainRange, var9.reactAt, var6, var9.expiresAt);
                     return;
                  }
               }

               clear(var1);
            }
         }
      } else {
         clear(var1);
      }
   }

   public static boolean hasActiveMemory(Blackboard var0) {
      if (var0 == null) {
         return false;
      } else {
         Object var1 = var0.get("zombieAwareness.target");
         if (!(var1 instanceof IsoZombie)) {
            return false;
         } else {
            IsoZombie var2 = (IsoZombie)var1;

            try {
               if (!var2.isAlive()) {
                  return false;
               }
            } catch (Throwable var11) {
               return false;
            }

            long var3 = System.currentTimeMillis();
            long var5 = var0.getLong("zombieAwareness.reactAt", 0L);
            long var7 = var0.getLong("zombieAwareness.expiresAt", 0L);
            float var9 = var0.getFloat("zombieAwareness.confidence", 0.0F);
            boolean var10 = var3 >= var5 && var3 <= var7 && var9 >= 0.11F;
            var0.set("zombieAwareness.active", var10);
            return var10;
         }
      }
   }

   public static void clear(Blackboard var0) {
      if (var0 != null) {
         var0.remove("zombieAwareness.active");
         var0.remove("zombieAwareness.target");
         var0.remove("zombieAwareness.x");
         var0.remove("zombieAwareness.y");
         var0.remove("zombieAwareness.z");
         var0.remove("zombieAwareness.confidence");
         var0.remove("zombieAwareness.uncertainty");
         var0.remove("zombieAwareness.source");
         var0.remove("zombieAwareness.retainRange");
         var0.remove("zombieAwareness.reactAt");
         var0.remove("zombieAwareness.expiresAt");
         var0.remove("zombieAwareness.lastUpdated");
         var0.remove("suspectedZombie");
         var0.remove("investigateX");
         var0.remove("investigateY");
         var0.remove("investigateZ");
      }
   }

   private static IsoZombie bestVisibleZombie(IsoMovingObject var0, ArrayList<IsoZombie> var1) {
      if (var0 instanceof IsoZombie) {
         IsoZombie var2 = (IsoZombie)var0;

         try {
            if (var2.isAlive()) {
               return var2;
            }
         } catch (Throwable var6) {
         }
      }

      if (var1 != null && !var1.isEmpty()) {
         IsoZombie var8 = null;
         Iterator var3 = var1.iterator();

         while (true) {
            IsoZombie var4;
            while (true) {
               if (!var3.hasNext()) {
                  return var8;
               }

               var4 = (IsoZombie)var3.next();
               if (var4 != null) {
                  try {
                     if (!var4.isAlive()) {
                        continue;
                     }
                     break;
                  } catch (Throwable var7) {
                  }
               }
            }

            if (var8 == null) {
               var8 = var4;
            }
         }
      } else {
         return null;
      }
   }

   private static ZombieThreatAwareness.Memory readMemory(Blackboard var0, long var1) {
      Object var3 = var0.get("zombieAwareness.target");
      if (!(var3 instanceof IsoZombie)) {
         return null;
      } else {
         IsoZombie var4 = (IsoZombie)var3;

         try {
            if (!var4.isAlive()) {
               return null;
            }
         } catch (Throwable var6) {
            return null;
         }

         ZombieThreatAwareness.Memory var5 = new ZombieThreatAwareness.Memory();
         var5.zombie = var4;
         var5.x = var0.getFloat("zombieAwareness.x", var4.getX());
         var5.y = var0.getFloat("zombieAwareness.y", var4.getY());
         var5.z = var0.getFloat("zombieAwareness.z", var4.getZ());
         var5.confidence = var0.getFloat("zombieAwareness.confidence", 0.0F);
         var5.uncertainty = var0.getFloat("zombieAwareness.uncertainty", 2.0F);
         var5.source = var0.getString("zombieAwareness.source", "lost");
         var5.retainRange = var0.getFloat("zombieAwareness.retainRange", 18.0F);
         var5.reactAt = var0.getLong("zombieAwareness.reactAt", var1);
         var5.expiresAt = var0.getLong("zombieAwareness.expiresAt", var1);
         var5.lastUpdated = var0.getLong("zombieAwareness.lastUpdated", var1);
         return var5;
      }
   }

   private static void writeMemory(
      Blackboard var0, IsoZombie var1, float var2, float var3, float var4, float var5, float var6, String var7, float var8, long var9, long var11, long var13
   ) {
      var5 = clamp(var5, 0.0F, 1.0F);
      var6 = clamp(var6, 0.0F, 6.0F);
      var0.set("zombieAwareness.target", var1);
      var0.set("zombieAwareness.x", var2);
      var0.set("zombieAwareness.y", var3);
      var0.set("zombieAwareness.z", var4);
      var0.set("zombieAwareness.confidence", var5);
      var0.set("zombieAwareness.uncertainty", var6);
      var0.set("zombieAwareness.source", var7);
      var0.set("zombieAwareness.retainRange", Math.max(1.0F, var8));
      var0.set("zombieAwareness.reactAt", var9);
      var0.set("zombieAwareness.lastUpdated", var11);
      var0.set("zombieAwareness.expiresAt", var13);
      boolean var15 = hasActiveMemory(var0);
      var0.set("zombieAwareness.active", var15);
      if (var15) {
         var0.set("suspectedZombie", var1);
         var0.set("investigateX", var2);
         var0.set("investigateY", var3);
         var0.set("investigateZ", var4);
      } else {
         var0.remove("suspectedZombie");
         var0.remove("investigateX");
         var0.remove("investigateY");
         var0.remove("investigateZ");
      }
   }

   static boolean reportShared(Blackboard var0, IsoZombie var1, ThreatAwareness.ContactReport var2, float var3, long var4) {
      if (var0 != null && CombatTargetState.isCombatAttackable(var1)) {
         writeMemory(
            var0,
            var1,
            var2.x,
            var2.y,
            var2.z,
            Math.min(0.85F, var2.confidence),
            Math.max(0.9F, var2.uncertainty),
            "resident_report",
            Math.max(18.0F, var3),
            var4 + 180L,
            var4,
            var2.observedAt + 3500L
         );
         CombatTactics.get(var0)
            .hear(
               var1,
               var2.x,
               var2.y,
               var2.z,
               Math.min(0.85F, var2.confidence),
               Math.max(0.9F, var2.uncertainty),
               "resident_report",
               var2.observedAt,
               var4 + 180L,
               var2.observedAt,
               var2.observedAt + 3500L
            );
         return true;
      } else {
         return false;
      }
   }

   private static boolean shouldSwitch(ZombieThreatAwareness.Memory var0, ZombieThreatAwareness.SoundCandidate var1, long var2) {
      if (var0 == null || !var0.isUsable(null, var2)) {
         return true;
      } else {
         return var0.zombie == var1.zombie ? true : var1.confidence > var0.confidence + 0.18F;
      }
   }

   private static ZombieThreatAwareness.SoundCandidate findHeardZombie(
      IsoPlayer var0, IsoCell var1, ArrayList<IsoZombie> var2, ZombieThreatAwareness.Memory var3, long var4
   ) {
      if (var2 != null && !var2.isEmpty()) {
         ZombieThreatAwareness.SoundCandidate var6 = null;

         for (IsoZombie var8 : var2) {
            if (var8 != null) {
               ZombieThreatAwareness.SoundCandidate var9 = scoreZombieSound(var0, var1, var8, var4);
               if (var9 != null) {
                  if (var3 != null && var3.zombie == var8) {
                     var9.confidence += 0.08F;
                  }

                  if (var6 == null || var9.confidence > var6.confidence) {
                     var6 = var9;
                  }
               }
            }
         }

         return var6 != null && var6.confidence >= 0.22F ? var6 : null;
      } else {
         return null;
      }
   }

   private static ZombieThreatAwareness.SoundCandidate scoreZombieSound(IsoPlayer var0, IsoCell var1, IsoZombie var2, long var3) {
      float var5 = var0.getX();
      float var6 = var0.getY();
      float var7 = var2.getX() - var5;
      float var8 = var2.getY() - var6;
      float var9 = (var2.getZ() - var0.getZ()) * 3.0F;
      float var10 = var7 * var7 + var8 * var8 + var9 * var9;
      if (var10 > 324.0F) {
         return null;
      } else {
         float var11 = (float)Math.sqrt(var10);
         boolean var12 = !lineClear(var0, var2, var1);
         float var13 = humanHearingMultiplier(var0);
         float var14 = 0.0F;
         float var15 = 2.2F;
         String var16 = "heard";

         try {
            if (var2.isZombieAttacking(var0)) {
               var14 = Math.max(var14, distanceConfidence(var11, 4.0F * var13, 0.65F, 0.95F));
               var15 = Math.min(var15, 0.6F);
               var16 = "heard_attack";
            }
         } catch (Throwable var22) {
         }

         try {
            if (var2.getTarget() == var0) {
               var14 = Math.max(var14, distanceConfidence(var11, 12.0F * var13, 0.35F, 0.85F));
               var15 = Math.min(var15, var11 <= 4.0F ? 0.8F : 1.6F);
               var16 = "heard_pursuit";
            }
         } catch (Throwable var21) {
         }

         try {
            if (var2.soundSourceTarget == var0) {
               var14 = Math.max(var14, distanceConfidence(var11, 12.0F * var13, 0.35F, 0.8F));
               var15 = Math.min(var15, 1.4F);
               var16 = "heard_pursuit";
            }
         } catch (Throwable var20) {
         }

         if (var11 <= 2.8F * var13) {
            var14 = Math.max(var14, distanceConfidence(var11, 2.8F * var13, 0.35F, 0.68F));
            var15 = Math.min(var15, 0.9F);
            var16 = "heard_close";
         }

         try {
            if (var2.isMoving()) {
               float var17 = (var2.speedType == 1 ? 8.5F : 5.6F) * var13;
               var14 = Math.max(var14, distanceConfidence(var11, var17, 0.24F, var2.speedType == 1 ? 0.65F : 0.48F));
               var15 = Math.min(var15, var2.speedType == 1 ? 1.4F : 2.1F);
               var16 = var2.speedType == 1 ? "heard_sprinter" : "heard_moving";
            }
         } catch (Throwable var19) {
         }

         ZombieThreatAwareness.SoundCandidate var23 = scoreWorldSound(var0, var1, var2, var11, var13, var3);
         if (var23 != null && var23.confidence > var14) {
            var14 = var23.confidence;
            var15 = var23.uncertainty;
            var16 = var23.source;
         }

         if (var12) {
            var14 *= 0.82F;
            var15 += 0.8F;
         }

         if (var14 < 0.22F) {
            return null;
         } else {
            ZombieThreatAwareness.SoundCandidate var18 = new ZombieThreatAwareness.SoundCandidate();
            var18.zombie = var2;
            var18.distance = var11;
            var18.confidence = clamp(var14, 0.0F, 1.0F);
            var18.uncertainty = clamp(var15, 0.4F, 5.5F);
            var18.source = var16;
            var18.reactionDelayMs = reactionDelayMs(var18.confidence, var11);
            applyAuditoryError(var18, var3);
            return var18;
         }
      }
   }

   private static ZombieThreatAwareness.SoundCandidate scoreWorldSound(IsoPlayer var0, IsoCell var1, IsoZombie var2, float var3, float var4, long var5) {
      ZombieThreatAwareness.SoundCandidate var7 = scoreWorldSoundEvents(var0, var1, var2, var3, var4, WorldSoundSnapshot.forSource(var2, var5), false);
      ZombieThreatAwareness.SoundCandidate var8 = scoreWorldSoundEvents(var0, var1, var2, var3, var4, WorldSoundSnapshot.anonymousZombieEvents(var5), true);
      if (var7 == null) {
         return var8;
      } else if (var8 == null) {
         return var7;
      } else {
         return var7.confidence >= var8.confidence ? var7 : var8;
      }
   }

   private static ZombieThreatAwareness.SoundCandidate scoreWorldSoundEvents(
      IsoPlayer var0, IsoCell var1, IsoZombie var2, float var3, float var4, List<WorldSoundSnapshot.Event> var5, boolean var6
   ) {
      ZombieThreatAwareness.SoundCandidate var7 = null;

      for (WorldSoundSnapshot.Event var9 : var5) {
         if (var9 != null && var9.radius > 0 && var9.life > 0) {
            if (var6) {
               float var10 = var9.x - var2.getX();
               float var11 = var9.y - var2.getY();
               if (var10 * var10 + var11 * var11 > 6.25F) {
                  continue;
               }
            } else if (var9.source != var2) {
               continue;
            }

            float var21 = var9.x - var0.getX();
            float var22 = var9.y - var0.getY();
            float var12 = (var9.z - var0.getZ()) * 3.0F;
            float var13 = (float)Math.sqrt(var21 * var21 + var22 * var22 + var12 * var12);
            float var14 = Math.max(1.0F, var9.radius * var4);
            if (!(var13 > var14)) {
               float var15 = 1.0F - var13 / var14;
               float var16 = clamp(var9.volume / 20.0F, 0.15F, 1.4F);
               float var17 = clamp(0.28F + var15 * 0.55F * var16, 0.0F, 0.9F);
               float var18 = clamp(2.8F - var15 * 1.8F + var3 * 0.06F, 0.7F, 4.5F);
               IsoGridSquare var19 = var1.getGridSquare(var9.x, var9.y, var9.z);
               IsoGridSquare var20 = var0.getCurrentSquare();
               if (var19 != null && var20 != null && var19.getRoom() != var20.getRoom()) {
                  var17 *= 0.85F;
                  var18 += 0.6F;
               }

               if (var7 == null || var17 > var7.confidence) {
                  var7 = new ZombieThreatAwareness.SoundCandidate();
                  var7.zombie = var2;
                  var7.x = var9.x;
                  var7.y = var9.y;
                  var7.z = var9.z;
                  var7.distance = var3;
                  var7.confidence = var17;
                  var7.uncertainty = var18;
                  var7.source = "heard_world_sound";
                  var7.reactionDelayMs = reactionDelayMs(var17, var3);
               }
            }
         }
      }

      return var7;
   }

   private static void applyAuditoryError(ZombieThreatAwareness.SoundCandidate var0, long var1) {
      if (var0.x == 0.0F && var0.y == 0.0F) {
         var0.x = var0.zombie.getX();
         var0.y = var0.zombie.getY();
         var0.z = var0.zombie.getZ();
      }

      float var3 = Math.min(var0.uncertainty, 3.0F) * 0.35F;
      if (!(var3 <= 0.05F)) {
         int var4 = (int)(var1 / 700L);
         int var5 = System.identityHashCode(var0.zombie) * 31 + var4 * 131;
         float var6 = (var5 >>> 8 & 65535) / 65535.0F;
         float var7 = (var5 >>> 1 & 32767) / 32767.0F;
         double var8 = var6 * Math.PI * 2.0;
         float var10 = var3 * (0.35F + var7 * 0.65F);
         var0.x = var0.x + (float)Math.cos(var8) * var10;
         var0.y = var0.y + (float)Math.sin(var8) * var10;
      }
   }

   private static long reactionDelayMs(float var0, float var1) {
      float var2 = 850.0F - var0 * 520.0F;
      if (var1 <= 3.0F) {
         var2 -= 160.0F;
      }

      return (long)clamp(var2, 180.0F, 900.0F);
   }

   private static float distanceConfidence(float var0, float var1, float var2, float var3) {
      if (!(var1 <= 0.1F) && !(var0 > var1)) {
         float var4 = 1.0F - var0 / var1;
         return var2 + (var3 - var2) * clamp(var4, 0.0F, 1.0F);
      } else {
         return 0.0F;
      }
   }

   private static boolean lineClear(IsoPlayer var0, IsoZombie var1, IsoCell var2) {
      try {
         TestResults var3 = LosUtil.lineClear(
            var2, (int)var0.getX(), (int)var0.getY(), (int)var0.getZ(), (int)var1.getX(), (int)var1.getY(), (int)var1.getZ(), false
         );
         return var3 != TestResults.Blocked && var3 != TestResults.ClearThroughClosedDoor;
      } catch (Throwable var4) {
         return true;
      }
   }

   private static float humanHearingMultiplier(IsoPlayer var0) {
      float var1 = 1.0F;

      try {
         if (var0.hasTrait(CharacterTrait.DEAF)) {
            return 0.0F;
         }

         if (var0.hasTrait(CharacterTrait.HARD_OF_HEARING)) {
            var1 *= 0.75F;
         }

         if (var0.hasTrait(CharacterTrait.KEEN_HEARING)) {
            var1 *= 1.35F;
         }
      } catch (Throwable var5) {
      }

      try {
         var1 *= var0.getWornItemsHearingMultiplier();
      } catch (Throwable var4) {
      }

      try {
         var1 *= var0.getWeatherHearingMultiplier();
      } catch (Throwable var3) {
      }

      return clamp(var1, 0.45F, 1.75F);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class Memory {
      IsoZombie zombie;
      float x;
      float y;
      float z;
      float confidence;
      float uncertainty;
      String source;
      float retainRange;
      long reactAt;
      long expiresAt;
      long lastUpdated;

      boolean isUsable(IsoPlayer var1, long var2) {
         if (this.zombie != null && var2 <= this.expiresAt) {
            try {
               if (!this.zombie.isAlive()) {
                  return false;
               } else {
                  if (var1 != null) {
                     float var4 = this.zombie.getX() - var1.getX();
                     float var5 = this.zombie.getY() - var1.getY();
                     float var6 = Math.max(1.0F, this.retainRange);
                     if (var4 * var4 + var5 * var5 > var6 * var6) {
                        return false;
                     }
                  }

                  return true;
               }
            } catch (Throwable var7) {
               return false;
            }
         } else {
            return false;
         }
      }
   }

   private static final class SoundCandidate {
      IsoZombie zombie;
      float x;
      float y;
      float z;
      float distance;
      float confidence;
      float uncertainty;
      String source;
      long reactionDelayMs;
   }
}
