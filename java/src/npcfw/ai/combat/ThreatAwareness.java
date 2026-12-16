package npcfw.ai.combat;

import java.util.ArrayList;
import npcfw.ai.bt.Blackboard;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.IsoCell;
import zombie.iso.IsoMovingObject;

public final class ThreatAwareness {
   private ThreatAwareness() {
   }

   public static void update(
      IsoPlayer var0, Blackboard var1, IsoCell var2, ArrayList<IsoZombie> var3, ArrayList<IsoZombie> var4, ArrayList<IsoPlayer> var5, IsoMovingObject var6
   ) {
      ZombieThreatAwareness.update(var0, var1, var2, var3, var4, var6);
      HostileCharacterThreatAwareness.update(var0, var1, var2, var5, var6);
   }

   public static boolean hasActiveMemory(Blackboard var0) {
      return ZombieThreatAwareness.hasActiveMemory(var0) || HostileCharacterThreatAwareness.hasActiveMemory(var0);
   }

   public static boolean reportShared(IsoPlayer var0, Blackboard var1, ThreatAwareness.ContactReport var2, float var3, long var4) {
      if (var0 != null
         && var1 != null
         && var2 != null
         && var2.observedAt <= var4
         && var4 - var2.observedAt <= 3500L
         && CombatTargetState.isCombatAttackable(var2.target)) {
         IsoMovingObject var6 = var2.target;
         CombatTactics.Context var7 = CombatTactics.peek(var1);
         CombatTactics.Contact var8 = var7 == null ? null : var7.contact(var6);
         if (var8 == null || !var8.visible && var8.observedAt < var2.observedAt) {
            ThreatAwareness.MemoryPoint var9 = bestActiveMemory(var1);
            if (var9 != null && var9.target != var6 && var9.confidence >= 0.72F) {
               return false;
            } else if (var6 instanceof IsoZombie) {
               return ZombieThreatAwareness.reportShared(var1, (IsoZombie)var6, var2, var3, var4);
            } else {
               return var6 instanceof IsoPlayer ? HostileCharacterThreatAwareness.reportShared(var0, var1, (IsoPlayer)var6, var2, var3, var4) : false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static ThreatAwareness.ContactReport reportOf(Blackboard var0, IsoMovingObject var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var0);
      CombatTactics.Contact var3 = var2 != null ? var2.contact(var1) : null;
      return var3 != null && var3.confirmed
         ? new ThreatAwareness.ContactReport(var1, var3.x, var3.y, var3.z, var3.observedAt, var3.confidence, var3.uncertainty)
         : null;
   }

   public static ThreatAwareness.MemoryPoint bestActiveMemory(Blackboard var0) {
      if (var0 == null) {
         return null;
      } else {
         boolean var1 = ZombieThreatAwareness.hasActiveMemory(var0);
         boolean var2 = HostileCharacterThreatAwareness.hasActiveMemory(var0);
         if (!var1 && !var2) {
            return null;
         } else {
            float var3 = var1 ? var0.getFloat("zombieAwareness.confidence", 0.0F) : -1.0F;
            float var4 = var2 ? var0.getFloat("characterAwareness.confidence", 0.0F) : -1.0F;
            if (var4 > var3) {
               Object var6 = var0.get("characterAwareness.target");
               return new ThreatAwareness.MemoryPoint(
                  var6 instanceof IsoMovingObject ? (IsoMovingObject)var6 : null,
                  var0.getFloat("characterAwareness.x", Float.NaN),
                  var0.getFloat("characterAwareness.y", Float.NaN),
                  var0.getFloat("characterAwareness.z", Float.NaN),
                  var4,
                  var0.getLong("characterAwareness.event", 0L),
                  false
               );
            } else {
               Object var5 = var0.get("zombieAwareness.target");
               return new ThreatAwareness.MemoryPoint(
                  var5 instanceof IsoMovingObject ? (IsoMovingObject)var5 : null,
                  var0.getFloat("zombieAwareness.x", Float.NaN),
                  var0.getFloat("zombieAwareness.y", Float.NaN),
                  var0.getFloat("zombieAwareness.z", Float.NaN),
                  var3,
                  0L,
                  true
               );
            }
         }
      }
   }

   public static void clear(Blackboard var0) {
      ZombieThreatAwareness.clear(var0);
      HostileCharacterThreatAwareness.clear(var0);
   }

   public static void clearMemory(Blackboard var0, ThreatAwareness.MemoryPoint var1) {
      if (var1 != null) {
         if (var1.zombie) {
            ZombieThreatAwareness.clear(var0);
         } else {
            HostileCharacterThreatAwareness.clear(var0);
         }
      }
   }

   public static final class ContactReport {
      public final IsoMovingObject target;
      public final float x;
      public final float y;
      public final float z;
      public final float confidence;
      public final float uncertainty;
      public final long observedAt;

      public ContactReport(IsoMovingObject var1, float var2, float var3, float var4, long var5, float var7, float var8) {
         this.target = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.observedAt = var5;
         this.confidence = var7;
         this.uncertainty = var8;
      }
   }

   public static final class MemoryPoint {
      public final IsoMovingObject target;
      public final float x;
      public final float y;
      public final float z;
      public final float confidence;
      public final long revision;
      public final boolean zombie;

      private MemoryPoint(IsoMovingObject var1, float var2, float var3, float var4, float var5, long var6, boolean var8) {
         this.target = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.confidence = var5;
         this.revision = var6;
         this.zombie = var8;
      }

      public boolean isFinite() {
         return !Float.isNaN(this.x) && !Float.isNaN(this.y) && !Float.isNaN(this.z);
      }
   }
}
