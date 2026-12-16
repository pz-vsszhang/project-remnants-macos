package npcfw.ai.combat;

import java.util.ArrayList;
import zombie.characters.IsoPlayer;

public final class CombatPressure {
   public static final float CAUTION = 0.3F;
   public static final float URGENT = 0.6F;
   public static final float RELEASE = 0.2F;
   private final ArrayList<CombatPressure.Cue> cues = new ArrayList<>(8);
   public final CombatTactics.Contact direction = new CombatTactics.Contact(null);
   public long holdUntil;
   public long lastAt;
   public String reason = "quiet";
   public float bearing;
   public float confidence;
   public boolean pinned;
   private boolean latched;

   public float value(long var1) {
      float var3 = 0.0F;

      for (CombatPressure.Cue var5 : this.cues) {
         var3 += var5.strength * (float)Math.pow(0.5, Math.max(0L, var1 - var5.at) / 2000.0);
      }

      return Math.min(1.0F, var3);
   }

   public void observe(long var1, float var3, float var4, float var5, float var6, float var7, String var8, long var9) {
      if (var1 != 0L && !(var3 <= 0.0F) && Float.isFinite(var4) && Float.isFinite(var5) && Float.isFinite(var6)) {
         this.cues.removeIf(var2 -> var9 - var2.at > 8000L);
         CombatPressure.Cue var11 = null;

         for (CombatPressure.Cue var13 : this.cues) {
            if (var13.shot == var1) {
               var11 = var13;
               break;
            }
         }

         if (var11 == null || !(var11.strength >= var3)) {
            if (var11 == null) {
               if (this.cues.size() == 8) {
                  this.cues.remove(0);
               }

               this.cues.add(new CombatPressure.Cue(var1, var9, var3));
            } else {
               var11.strength = var3;
            }

            this.lastAt = var9;
            this.reason = var8;
            this.confidence = var7;
            this.direction.x = var4;
            this.direction.y = var5;
            this.direction.z = var6;
            this.direction.height = 0.55F;
            this.direction.source = "incoming_fire";
            this.direction.observedAt = var9;
            this.direction.expiresAt = var9 + 8000L;
            this.direction.confidence = var7;
            this.direction.uncertainty = var7 < 1.0F ? 6.0F : 0.15F;
            if (var3 >= 0.25F) {
               this.holdUntil = Math.max(this.holdUntil, var9 + 1250L);
            }

            if (this.value(var9) >= 0.3F) {
               this.latched = true;
            }
         }
      }
   }

   public boolean active(long var1) {
      if (var1 > this.direction.expiresAt || this.value(var1) < 0.2F && var1 >= this.holdUntil) {
         this.latched = false;
      }

      return this.latched;
   }

   public boolean urgent(long var1) {
      return this.value(var1) >= 0.6F;
   }

   public boolean blocksExposure(IsoPlayer var1, long var2) {
      return (var2 < this.holdUntil || this.urgent(var2)) && var2 - this.lastAt < CombatProfile.courage(var1).coverHoldMs;
   }

   public boolean hold(long var1) {
      return var1 < this.holdUntil || this.active(var1);
   }

   public void reset() {
      this.cues.clear();
      this.latched = this.pinned = false;
      this.lastAt = this.holdUntil = 0L;
      this.confidence = this.bearing = 0.0F;
      this.reason = "quiet";
      this.direction.expiresAt = 0L;
   }

   private static final class Cue {
      long shot;
      long at;
      float strength;

      Cue(long var1, long var3, float var5) {
         this.shot = var1;
         this.at = var3;
         this.strength = var5;
      }
   }
}
