package npcfw.ai.combat;

import java.util.ArrayList;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.LosUtil;
import zombie.iso.LosUtil.TestResults;
import zombie.iso.areas.IsoRoom;
import zombie.scripting.objects.CharacterTrait;

public final class HostileCharacterThreatAwareness {
   public static final String KEY_ACTIVE = "characterAwareness.active";
   public static final String KEY_TARGET = "characterAwareness.target";
   public static final String KEY_X = "characterAwareness.x";
   public static final String KEY_Y = "characterAwareness.y";
   public static final String KEY_Z = "characterAwareness.z";
   public static final String KEY_CONFIDENCE = "characterAwareness.confidence";
   public static final String KEY_UNCERTAINTY = "characterAwareness.uncertainty";
   public static final String KEY_SOURCE = "characterAwareness.source";
   public static final String KEY_EVENT = "characterAwareness.event";
   public static final String KEY_RETAIN_RANGE = "characterAwareness.retainRange";
   public static final String KEY_REACT_AT = "characterAwareness.reactAt";
   public static final String KEY_EXPIRES_AT = "characterAwareness.expiresAt";
   public static final String KEY_LAST_UPDATED = "characterAwareness.lastUpdated";
   private static final String KEY_NEXT_SCAN_AT = "characterAwareness.nextScanAt";
   private static final long VISUAL_MEMORY_MS = 3500L;
   private static final long HEARD_MEMORY_MS = 4200L;
   private static final long LOUD_HEARD_MEMORY_MS = 6500L;
   private static final long AUDITORY_SCAN_INTERVAL_MS = 100L;
   private static final float ACTIVE_CONFIDENCE = 0.22F;
   private static final float KEEP_CURRENT_MARGIN = 0.18F;
   private static final float VISUAL_RETAIN_RANGE = 24.0F;

   private HostileCharacterThreatAwareness() {
   }

   public static void update(IsoPlayer var0, Blackboard var1, IsoCell var2, ArrayList<IsoPlayer> var3, IsoMovingObject var4) {
      if (var0 != null && var1 != null && var2 != null) {
         long var5 = System.currentTimeMillis();
         IsoPlayer var7 = bestVisibleHostile(var0, var4, var3);
         if (var7 != null) {
            writeMemory(var1, var7, var7.getX(), var7.getY(), var7.getZ(), 1.0F, 0.15F, "seen", 0L, 24.0F, var5, var5, var5 + 3500L);
         } else {
            HostileCharacterThreatAwareness.Memory var8 = readMemory(var0, var1, var5);
            HostileCharacterThreatAwareness.HeardCandidate var9 = shouldScan(var0, var1, var5) ? findHeardHostile(var0, var2, var8, var5) : null;
            if (var9 != null && var8 != null && var9.target == var8.target && var9.eventFingerprint == var8.eventFingerprint) {
               markLastHeardPoint(var0, var1, var5);
            } else if (var9 != null && shouldSwitch(var8, var9, var5)) {
               boolean var15 = var8 != null && var8.target == var9.target;
               long var16 = var15 ? Math.min(var8.reactAt, var5 + var9.reactionDelayMs) : var5 + var9.reactionDelayMs;
               long var13 = var9.loud ? 6500L : 4200L;
               writeMemory(
                  var1,
                  var9.target,
                  var9.x,
                  var9.y,
                  var9.z,
                  var9.confidence,
                  var9.uncertainty,
                  var9.source,
                  var9.eventFingerprint,
                  var9.retainRange,
                  var16,
                  var5,
                  var5 + var13
               );
               markLastHeardPoint(var0, var1, var5);
            } else {
               if (var8 != null && var8.isUsable(var0, var5)) {
                  float var10 = Math.max(0.0F, (float)(var5 - var8.lastUpdated) / 1000.0F);
                  float var11 = Math.max(0.0F, var8.confidence - var10 * 0.16F);
                  float var12 = Math.min(6.0F, var8.uncertainty + var10 * 0.25F);
                  if (var11 >= 0.11F && var5 <= var8.expiresAt) {
                     writeMemory(
                        var1,
                        var8.target,
                        var8.x,
                        var8.y,
                        var8.z,
                        var11,
                        var12,
                        "lost",
                        var8.eventFingerprint,
                        var8.retainRange,
                        var8.reactAt,
                        var5,
                        var8.expiresAt
                     );
                     markLastHeardPoint(var0, var1, var5);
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
         Object var1 = var0.get("characterAwareness.target");
         if (!(var1 instanceof IsoPlayer)) {
            return false;
         } else {
            IsoPlayer var2 = (IsoPlayer)var1;
            if (!CombatTargetState.isCombatAttackable(var2)) {
               return false;
            } else {
               long var3 = System.currentTimeMillis();
               boolean var5 = var3 >= var0.getLong("characterAwareness.reactAt", 0L)
                  && var3 <= var0.getLong("characterAwareness.expiresAt", 0L)
                  && var0.getFloat("characterAwareness.confidence", 0.0F) >= 0.11F;
               var0.set("characterAwareness.active", var5);
               return var5;
            }
         }
      }
   }

   public static void clear(Blackboard var0) {
      if (var0 != null) {
         var0.remove("characterAwareness.active");
         var0.remove("characterAwareness.target");
         var0.remove("characterAwareness.x");
         var0.remove("characterAwareness.y");
         var0.remove("characterAwareness.z");
         var0.remove("characterAwareness.confidence");
         var0.remove("characterAwareness.uncertainty");
         var0.remove("characterAwareness.source");
         var0.remove("characterAwareness.event");
         var0.remove("characterAwareness.retainRange");
         var0.remove("characterAwareness.reactAt");
         var0.remove("characterAwareness.expiresAt");
         var0.remove("characterAwareness.lastUpdated");
      }
   }

   static boolean reportShared(IsoPlayer var0, Blackboard var1, IsoPlayer var2, ThreatAwareness.ContactReport var3, float var4, long var5) {
      if (var1 != null && validHostile(var0, var2)) {
         writeMemory(
            var1,
            var2,
            var3.x,
            var3.y,
            var3.z,
            Math.min(0.85F, var3.confidence),
            Math.max(0.9F, var3.uncertainty),
            "resident_report",
            var3.observedAt,
            Math.max(24.0F, var4),
            var5 + 180L,
            var5,
            var3.observedAt + 3500L
         );
         return true;
      } else {
         return false;
      }
   }

   public static float soundDelta(float var0, float var1, float var2, boolean var3, boolean var4) {
      float var5 = Math.max(0.0F, var1) * Math.max(0.0F, var2);
      if (var5 <= 0.01F) {
         return Float.POSITIVE_INFINITY;
      } else {
         float var6 = Math.max(0.0F, var0) / (var5 * var5);
         if (var3) {
            var6 *= 1.2F;
         }

         if (var4) {
            var6 *= 1.4F;
         }

         return var6;
      }
   }

   public static float listenerHearingMultiplier(boolean var0, boolean var1, boolean var2, float var3, float var4) {
      if (var0) {
         return 0.0F;
      } else {
         float var5 = 1.0F;
         if (var1) {
            var5 *= 0.7F;
         }

         if (var2) {
            var5 *= 1.35F;
         }

         var5 *= Math.max(0.0F, var3);
         var5 *= Math.max(0.0F, var4);
         return clamp(var5, 0.0F, 1.75F);
      }
   }

   public static float deterministicOffset(long var0, int var2, float var3) {
      long var4 = var0 ^ (var2 == 0 ? -7046029254386353131L : -4417276706812531889L);
      var4 ^= var4 >>> 33;
      var4 *= -49064778989728563L;
      var4 ^= var4 >>> 33;
      float var6 = (float)(var4 & 65535L) / 65535.0F;
      return (var6 * 2.0F - 1.0F) * Math.max(0.0F, var3);
   }

   private static IsoPlayer bestVisibleHostile(IsoPlayer var0, IsoMovingObject var1, ArrayList<IsoPlayer> var2) {
      if (var1 instanceof IsoPlayer) {
         IsoPlayer var3 = (IsoPlayer)var1;
         if (validHostile(var0, var3)) {
            return var3;
         }
      }

      if (var2 != null && !var2.isEmpty()) {
         IsoPlayer var10 = null;
         float var4 = Float.MAX_VALUE;

         for (IsoPlayer var6 : var2) {
            if (validHostile(var0, var6)) {
               float var7 = var6.getX() - var0.getX();
               float var8 = var6.getY() - var0.getY();
               float var9 = var7 * var7 + var8 * var8;
               if (var9 < var4) {
                  var10 = var6;
                  var4 = var9;
               }
            }
         }

         return var10;
      } else {
         return null;
      }
   }

   private static HostileCharacterThreatAwareness.HeardCandidate findHeardHostile(
      IsoPlayer var0, IsoCell var1, HostileCharacterThreatAwareness.Memory var2, long var3
   ) {
      float var5 = humanHearingMultiplier(var0);
      if (var5 <= 0.0F) {
         return null;
      } else {
         HostileCharacterThreatAwareness.HeardCandidate var6 = null;

         for (WorldSoundSnapshot.Event var9 : WorldSoundSnapshot.playerEvents(var3)) {
            if (var9.source instanceof IsoPlayer && var9.volume > 0) {
               IsoPlayer var10 = (IsoPlayer)var9.source;
               if (validHostile(var0, var10)) {
                  HostileCharacterThreatAwareness.HeardCandidate var11 = scoreSound(var0, var1, var10, var9, var5);
                  if (var11 != null) {
                     if (var2 != null && var2.target == var10) {
                        var11.confidence = clamp(var11.confidence + 0.08F, 0.0F, 1.0F);
                     }

                     if (var6 == null
                        || var11.confidence > var6.confidence + 0.001F
                        || Math.abs(var11.confidence - var6.confidence) <= 0.001F && var11.eventSequence > var6.eventSequence) {
                        var6 = var11;
                     }
                  }
               }
            }
         }

         return var6 != null && var6.confidence >= 0.22F ? var6 : null;
      }
   }

   private static HostileCharacterThreatAwareness.HeardCandidate scoreSound(
      IsoPlayer var0, IsoCell var1, IsoPlayer var2, WorldSoundSnapshot.Event var3, float var4
   ) {
      float var5 = var3.x - var0.getX();
      float var6 = var3.y - var0.getY();
      float var7 = (var3.z - var0.getZ()) * 3.0F;
      float var8 = var5 * var5 + var6 * var6 + var7 * var7;
      IsoGridSquare var9 = var0.getCurrentSquare();
      IsoGridSquare var10 = var1.getGridSquare(var3.x, var3.y, var3.z);
      IsoRoom var11 = var9 != null ? var9.getRoom() : null;
      IsoRoom var12 = var10 != null ? var10.getRoom() : null;
      boolean var13 = var9 != null && var10 != null;
      boolean var14 = var13 && var11 != var12;
      boolean var15 = var13 && var11 == null != (var12 == null);
      float var16 = soundDelta(var8, var3.radius, var4, var14, var15);
      if (!(var16 < 1.0F)) {
         return null;
      } else {
         float var17 = 1.0F - clamp(var16, 0.0F, 1.0F);
         float var18 = clamp(var3.volume / 20.0F, 0.05F, 1.2F);
         float var19 = clamp(0.2F + (float)Math.sqrt(var17) * 0.55F + var18 * 0.15F, 0.0F, 0.96F);
         boolean var20 = lineClear(var0, var3.x, var3.y, var3.z, var1);
         float var21 = 0.45F + (float)Math.sqrt(var16) * 1.65F;
         if (var14) {
            var21 += 0.55F;
         }

         if (!var20) {
            var21++;
         }

         var21 = clamp(var21, 0.35F, 4.8F);
         float var22 = !var20 ? Math.min(2.2F, var21 * 0.55F) : Math.min(0.8F, var21 * 0.25F);
         float var23 = var3.x + 0.5F + deterministicOffset(var3.fingerprint, 0, var22);
         float var24 = var3.y + 0.5F + deterministicOffset(var3.fingerprint, 1, var22);
         HostileCharacterThreatAwareness.HeardCandidate var25 = new HostileCharacterThreatAwareness.HeardCandidate();
         var25.target = var2;
         var25.x = var23;
         var25.y = var24;
         var25.z = var3.z;
         var25.confidence = var19;
         var25.uncertainty = var21;
         var25.eventFingerprint = var3.fingerprint;
         var25.eventSequence = var3.sequence;
         var25.retainRange = Math.max(12.0F, var3.radius * var4 + 8.0F);
         var25.loud = var3.radius >= 18 || var3.volume >= 18;
         var25.source = var25.loud ? "heard_loud_action" : "heard_hostile";
         var25.reactionDelayMs = reactionDelayMs(var19, var8);
         return var25;
      }
   }

   private static HostileCharacterThreatAwareness.Memory readMemory(IsoPlayer var0, Blackboard var1, long var2) {
      Object var4 = var1.get("characterAwareness.target");
      if (!(var4 instanceof IsoPlayer)) {
         return null;
      } else {
         IsoPlayer var5 = (IsoPlayer)var4;
         if (!validHostile(var0, var5)) {
            return null;
         } else {
            HostileCharacterThreatAwareness.Memory var6 = new HostileCharacterThreatAwareness.Memory();
            var6.target = var5;
            var6.x = var1.getFloat("characterAwareness.x", Float.NaN);
            var6.y = var1.getFloat("characterAwareness.y", Float.NaN);
            var6.z = var1.getFloat("characterAwareness.z", Float.NaN);
            var6.confidence = var1.getFloat("characterAwareness.confidence", 0.0F);
            var6.uncertainty = var1.getFloat("characterAwareness.uncertainty", 2.0F);
            var6.source = var1.getString("characterAwareness.source", "lost");
            var6.eventFingerprint = var1.getLong("characterAwareness.event", 0L);
            var6.retainRange = var1.getFloat("characterAwareness.retainRange", 24.0F);
            var6.reactAt = var1.getLong("characterAwareness.reactAt", var2);
            var6.expiresAt = var1.getLong("characterAwareness.expiresAt", var2);
            var6.lastUpdated = var1.getLong("characterAwareness.lastUpdated", var2);
            return var6.isUsable(var0, var2) ? var6 : null;
         }
      }
   }

   private static void writeMemory(
      Blackboard var0,
      IsoPlayer var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      String var7,
      long var8,
      float var10,
      long var11,
      long var13,
      long var15
   ) {
      var0.set("characterAwareness.target", var1);
      var0.set("characterAwareness.x", var2);
      var0.set("characterAwareness.y", var3);
      var0.set("characterAwareness.z", var4);
      var0.set("characterAwareness.confidence", clamp(var5, 0.0F, 1.0F));
      var0.set("characterAwareness.uncertainty", clamp(var6, 0.0F, 6.0F));
      var0.set("characterAwareness.source", var7);
      var0.set("characterAwareness.event", var8);
      var0.set("characterAwareness.retainRange", Math.max(1.0F, var10));
      var0.set("characterAwareness.reactAt", var11);
      var0.set("characterAwareness.lastUpdated", var13);
      if (!"lost".equals(var7) && !"seen".equals(var7)) {
         CombatTactics.get(var0).hear(var1, var2, var3, var4, var5, var6, var7, var8, var11, "resident_report".equals(var7) ? var8 : var13, var15);
      }

      var0.set("characterAwareness.expiresAt", var15);
      var0.set("characterAwareness.active", hasActiveMemory(var0));
   }

   private static boolean shouldSwitch(HostileCharacterThreatAwareness.Memory var0, HostileCharacterThreatAwareness.HeardCandidate var1, long var2) {
      if (var0 == null || !var0.isUsable(null, var2)) {
         return true;
      } else {
         return var0.target == var1.target ? true : var1.confidence > var0.confidence + 0.18F;
      }
   }

   private static boolean shouldScan(IsoPlayer var0, Blackboard var1, long var2) {
      long var4 = var1.getLong("characterAwareness.nextScanAt", Long.MIN_VALUE);
      if (var4 == Long.MIN_VALUE) {
         long var6 = Math.floorMod(System.identityHashCode(var0), 71);
         var4 = var2 + var6;
         var1.set("characterAwareness.nextScanAt", var4);
      }

      if (var2 < var4) {
         return false;
      } else {
         var1.set("characterAwareness.nextScanAt", var2 + 100L);
         return true;
      }
   }

   private static boolean validHostile(IsoPlayer var0, IsoPlayer var1) {
      return var0 != null && var1 != null && var1 != var0 && CombatTargetState.isCombatAttackable(var1) && NPCFactionRelations.isHostile(var0, var1);
   }

   private static long reactionDelayMs(float var0, float var1) {
      float var2 = (float)Math.sqrt(Math.max(0.0F, var1));
      float var3 = 900.0F - var0 * 560.0F;
      if (var2 <= 3.0F) {
         var3 -= 140.0F;
      }

      return (long)clamp(var3, 170.0F, 900.0F);
   }

   static float humanHearingMultiplier(IsoPlayer var0) {
      boolean var1 = false;
      boolean var2 = false;
      boolean var3 = false;
      float var4 = 1.0F;
      float var5 = 1.0F;

      try {
         var1 = var0.hasTrait(CharacterTrait.DEAF);
         var2 = var0.hasTrait(CharacterTrait.HARD_OF_HEARING);
         var3 = var0.hasTrait(CharacterTrait.KEEN_HEARING);
      } catch (Throwable var9) {
      }

      try {
         var4 = var0.getWornItemsHearingMultiplier();
      } catch (Throwable var8) {
      }

      try {
         var5 = var0.getWeatherHearingMultiplier();
      } catch (Throwable var7) {
      }

      return listenerHearingMultiplier(var1, var2, var3, var4, var5);
   }

   private static boolean lineClear(IsoPlayer var0, int var1, int var2, int var3, IsoCell var4) {
      try {
         TestResults var5 = LosUtil.lineClear(var4, (int)var0.getX(), (int)var0.getY(), (int)var0.getZ(), var1, var2, var3, false);
         return var5 != TestResults.Blocked && var5 != TestResults.ClearThroughClosedDoor;
      } catch (Throwable var6) {
         return true;
      }
   }

   private static void markLastHeardPoint(IsoPlayer var0, Blackboard var1, long var2) {
      if (var0 != null && var1 != null && var2 >= var1.getLong("characterAwareness.reactAt", Long.MAX_VALUE)) {
         try {
            var0.setLastHeardSound(
               Math.round(var1.getFloat("characterAwareness.x", var0.getX())),
               Math.round(var1.getFloat("characterAwareness.y", var0.getY())),
               Math.round(var1.getFloat("characterAwareness.z", var0.getZ()))
            );
         } catch (Throwable var5) {
         }
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class HeardCandidate {
      IsoPlayer target;
      float x;
      float y;
      float z;
      float confidence;
      float uncertainty;
      String source;
      long eventFingerprint;
      long eventSequence;
      float retainRange;
      long reactionDelayMs;
      boolean loud;
   }

   private static final class Memory {
      IsoPlayer target;
      float x;
      float y;
      float z;
      float confidence;
      float uncertainty;
      String source;
      long eventFingerprint;
      float retainRange;
      long reactAt;
      long expiresAt;
      long lastUpdated;

      boolean isUsable(IsoPlayer var1, long var2) {
         if (this.target == null || var2 > this.expiresAt || !Float.isFinite(this.x) || !Float.isFinite(this.y) || !Float.isFinite(this.z)) {
            return false;
         } else if (!CombatTargetState.isCombatAttackable(this.target)) {
            return false;
         } else if (var1 != null && !HostileCharacterThreatAwareness.validHostile(var1, this.target)) {
            return false;
         } else {
            if (var1 != null) {
               float var4 = this.x - var1.getX();
               float var5 = this.y - var1.getY();
               float var6 = (this.z - var1.getZ()) * 3.0F;
               float var7 = Math.max(1.0F, this.retainRange);
               if (var4 * var4 + var5 * var5 + var6 * var6 > var7 * var7) {
                  return false;
               }
            }

            return true;
         }
      }
   }
}
