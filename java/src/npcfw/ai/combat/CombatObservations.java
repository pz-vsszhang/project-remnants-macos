package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.core.NPCPossession;
import npcfw.debug.CombatReplayRecorder;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.BodyDamage.BodyDamage;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector3;

public final class CombatObservations {
   private static final Map<Long, ArrayList<IsoPlayer>> observers = new HashMap<>();
   private static final Set<Integer> levels = new HashSet<>();
   private static final WeakHashMap<IsoGameCharacter, CombatObservations.Shot> shots = new WeakHashMap<>();
   private static final WeakHashMap<IsoGameCharacter, CombatObservations.Shot> hits = new WeakHashMap<>();
   private static final WeakHashMap<BodyDamage, Float> woundBefore = new WeakHashMap<>();
   private static long sequence;
   private static int frameShots;
   private static boolean failed;

   private CombatObservations() {
   }

   public static void beginFrame(Iterable<? extends IsoPlayer> var0) {
      CombatTeamwork.beginFrame();
      observers.clear();
      levels.clear();
      frameShots = 0;
      long var1 = System.currentTimeMillis();
      shots.values().removeIf(var2 -> var1 - var2.at > 3000L);
      hits.values().removeIf(var2 -> var1 - var2.at > 3000L);

      for (IsoPlayer var4 : var0) {
         addObserver(var4);
      }
   }

   public static void addObserver(IsoPlayer var0) {
      if (CombatTactics.autonomous(var0)) {
         Blackboard var1 = CombatTactics.blackboard(var0);
         if (var1 != null && !"passive".equals(CombatStance.effective(var0, var1))) {
            long var2 = key((int)Math.floor(var0.getX() / 8.0F), (int)Math.floor(var0.getY() / 8.0F), (int)Math.floor(var0.getZ()));
            levels.add((int)Math.floor(var0.getZ()));
            ArrayList var4 = observers.computeIfAbsent(var2, var0x -> new ArrayList<>());
            if (!var4.contains(var0)) {
               var4.add(var0);
            }
         }
      }
   }

   public static void clear() {
      observers.clear();
      levels.clear();
      shots.clear();
      hits.clear();
      woundBefore.clear();
      frameShots = 0;
   }

   private static long key(int var0, int var1, int var2) {
      return (var0 & 2097151L) << 42 | (var1 & 2097151L) << 21 | var2 & 2097151L;
   }

   static void teamNeighbors(IsoPlayer var0, ArrayList<IsoPlayer> var1) {
      var1.clear();
      int var2 = (int)Math.floor(var0.getX() / 8.0F);
      int var3 = (int)Math.floor(var0.getY() / 8.0F);
      int var4 = (int)Math.floor(var0.getZ());
      int var5 = 0;
      int var6 = (int)(System.currentTimeMillis() / 250L) + CombatTeamwork.stableId(var0).hashCode();

      label61:
      for (int var7 = 0; var7 <= 3; var7++) {
         for (int var8 = var4 - 2; var8 <= var4 + 2; var8++) {
            for (int var9 = var2 - var7; var9 <= var2 + var7; var9++) {
               for (int var10 = var3 - var7; var10 <= var3 + var7; var10++) {
                  if (Math.max(Math.abs(var9 - var2), Math.abs(var10 - var3)) == var7) {
                     List var11 = observers.get(key(var9, var10, var8));
                     if (var11 != null) {
                        for (int var12 = 0; var12 < var11.size() && var5 < 128; var5++) {
                           IsoPlayer var13 = (IsoPlayer)var11.get(Math.floorMod(var12 + var6, var11.size()));
                           addTeamNeighbor(var0, var13, var1);
                           var12++;
                        }

                        if (var5 >= 128) {
                           break label61;
                        }
                     }
                  }
               }
            }
         }
      }

      addTeamNeighbor(var0, NPCPossession.getCursorControlledPlayer(), var1);
   }

   private static void addTeamNeighbor(IsoPlayer var0, IsoPlayer var1, ArrayList<IsoPlayer> var2) {
      if (CombatTeamwork.allies(var0, var1) && !var2.contains(var1)) {
         float var3 = teamDistance(var0, var1);
         if (!(var3 > 1024.0F)) {
            int var4 = 0;

            while (var4 < var2.size() && teamDistance(var0, (IsoPlayer)var2.get(var4)) <= var3) {
               var4++;
            }

            if (var4 < 8) {
               var2.add(var4, var1);
               if (var2.size() > 8) {
                  var2.remove(var2.size() - 1);
               }
            }
         }
      }
   }

   private static float teamDistance(IsoPlayer var0, IsoPlayer var1) {
      float var2 = var0.getX() - var1.getX();
      float var3 = var0.getY() - var1.getY();
      float var4 = (var0.getZ() - var1.getZ()) * 3.0F;
      return var2 * var2 + var3 * var3 + var4 * var4;
   }

   private static void nearby(float var0, float var1, float var2, float var3, float var4, float var5, float var6, Consumer<IsoPlayer> var7) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4) && Float.isFinite(var5)) {
         int var8 = (int)Math.floor((Math.min(var0, var2) - var6) / 8.0F);
         int var9 = (int)Math.floor((Math.max(var0, var2) + var6) / 8.0F);
         int var10 = (int)Math.floor((Math.min(var1, var3) - var6) / 8.0F);
         int var11 = (int)Math.floor((Math.max(var1, var3) + var6) / 8.0F);
         if (var9 - var8 <= 40 && var11 - var10 <= 40) {
            for (int var13 : levels) {
               if (var13 >= var4 && var13 <= var5) {
                  for (int var14 = var8; var14 <= var9; var14++) {
                     for (int var15 = var10; var15 <= var11; var15++) {
                        List<IsoPlayer> var16 = observers.get(key(var14, var15, var13));
                        if (var16 != null) {
                           for (IsoPlayer var18 : var16) {
                              var7.accept(var18);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public static void shot(HandWeapon var0, IsoGameCharacter var1) {
      CombatReplayRecorder.shot(var0, var1);

      try {
         if (var0 == null || !var0.isRanged() || var1 == null || observers.isEmpty() || frameShots++ >= 256) {
            return;
         }

         CombatObservations.Shot var2 = new CombatObservations.Shot(var0, var1);
         shots.put(var1, var2);
         float var3 = Math.min(128.0F, Math.max(0.0F, var0.getMaxRange(var1)));
         nearby(
            var2.x,
            var2.y,
            var2.x,
            var2.y,
            var2.z - 2.0F,
            var2.z + 2.0F,
            var3,
            var3x -> {
               if (var3x != var1
                  && var1 instanceof IsoPlayer
                  && !(CombatTactics.distanceSq(var2.x, var2.y, var3x.getX(), var3x.getY()) > var3 * var3)
                  && NPCFactionRelations.isHostile(var3x, (IsoPlayer)var1)) {
                  Blackboard var4x = CombatTactics.blackboard(var3x);
                  if (TargetSelector.canObserve(var3x, var4x, var1)) {
                     CombatTactics.Context var5 = CombatTactics.get(var4x);
                     var5.see(var3x, var1, var2.x, var2.y, var2.z, var2.at);
                     CombatTactics.Contact var6 = var5.contact(var1);
                     var6.firedAt = var2.at;
                     var6.firingEvidence = var2.id;
                     var6.expiresAt = Math.max(var6.expiresAt, var2.at + 12000L);
                     var6.fireX = var2.x;
                     var6.fireY = var2.y;
                     var6.fireZ = var2.z + var6.height;
                     if (var1.getDotWithForwardDirection(var3x.getX(), var3x.getY()) >= 0.85F) {
                        perceive(var3x, var2, 0.15F, var2.x, var2.y, "observed_fire", true);
                     }
                  }
               }
            }
         );
      } catch (Throwable var4) {
         failure(var4);
      }
   }

   public static void trace(IsoGameCharacter var0, Vector3 var1, float var2, float var3, float var4, IsoGridSquare var5) {
      CombatReplayRecorder.trace(var0, var1, var2, var3, var4);
      traceEvidence(var0, var1, var2, var3, var4, var5 != null);
   }

   public static void traceRange(IsoGameCharacter var0, Vector3 var1, Vector3 var2, float var3) {
      if (var1 != null && var2 != null) {
         trace(var0, var1, var1.x + var2.x * var3, var1.y + var2.y * var3, var1.z + var2.z * var3, null);
      }
   }

   public static void traceEvidence(IsoGameCharacter var0, Vector3 var1, float var2, float var3, float var4, boolean var5) {
      try {
         CombatObservations.Shot var6 = shots.get(var0);
         if (var6 == null || var1 == null || var6.traces++ >= 64 || observers.isEmpty()) {
            return;
         }

         float var7 = var1.x;
         float var8 = var1.y;
         float var9 = var1.z;
         RangedCoverGeometry.Hit var10 = RangedCoverGeometry.trace(var0.getCell(), var7, var8, var9, var2, var3, var4, false, var0.getVehicle());
         if (var10.unknown) {
            return;
         }

         if (var10.blocked) {
            var2 = var7 + (var2 - var7) * var10.distance;
            var3 = var8 + (var3 - var8) * var10.distance;
            var4 = var9 + (var4 - var9) * var10.distance;
            var5 = true;
         }

         float var11 = var2;
         float var12 = var3;
         float var13 = var4;
         boolean var14 = var5;
         nearby(
            var7,
            var8,
            var11,
            var12,
            (float)Math.floor(Math.min(var9, var13)) - 1.0F,
            (float)Math.ceil(Math.max(var9, var13)),
            3.0F,
            var9x -> {
               if (var9x != var0 && CombatTactics.autonomous(var9x)) {
                  float var10x = HostileCharacterThreatAwareness.humanHearingMultiplier(var9x);
                  boolean var11x = RangedShotSafety.intersectsCorridor(
                     var7,
                     var8,
                     var9,
                     var11,
                     var12,
                     var13,
                     var9x.getX(),
                     var9x.getY(),
                     var9x.getZ() + 0.1F,
                     var9x.getZ() + (var9x.isOnFloor() ? 0.3F : (var9x.isSneaking() ? 0.5F : 0.8F)),
                     1.5F
                  );
                  boolean var12x = var14 && Math.abs(var13 - var9x.getZ()) < 1.0F && CombatTactics.distanceSq(var11, var12, var9x.getX(), var9x.getY()) <= 9.0F;
                  if (var11x || var12x) {
                     boolean var13x = TargetSelector.canObserve(var9x, CombatTactics.blackboard(var9x), var0);
                     if (var13x || !(var10x <= 0.0F)) {
                        float var14x = var11 - var7;
                        float var15x = var12 - var8;
                        float var16 = var14x * var14x + var15x * var15x;
                        float var17 = var16 > 0.001F
                           ? Math.max(0.0F, Math.min(1.0F, ((var9x.getX() - var7) * var14x + (var9x.getY() - var8) * var15x) / var16))
                           : 0.0F;
                        if (var11x
                           && !RangedCoverGeometry.clear(
                              var9x.getCell(),
                              var7 + var14x * var17,
                              var8 + var15x * var17,
                              var9 + (var13 - var9) * var17,
                              var9x.getX(),
                              var9x.getY(),
                              var9x.getZ() + 0.4F,
                              false,
                              var9x.getVehicle()
                           )) {
                           var11x = false;
                        }

                        if (var11x) {
                           perceive(var9x, var6, 0.4F, var7, var8, "near_miss", var13x);
                        } else if (var12x && (var13x || var10x > 0.0F)) {
                           perceive(var9x, var6, 0.25F, var7, var8, "nearby_impact", var13x);
                        }
                     }
                  }
               }
            }
         );
      } catch (Throwable var15) {
         failure(var15);
      }
   }

   private static void perceive(IsoPlayer var0, CombatObservations.Shot var1, float var2, float var3, float var4, String var5, boolean var6) {
      if (!(var1.shooter instanceof IsoPlayer) || NPCFactionRelations.isHostile(var0, (IsoPlayer)var1.shooter) || "firearm_injury".equals(var5)) {
         Blackboard var7 = CombatTactics.blackboard(var0);
         if (var7 != null && CombatTactics.autonomous(var0) && !"passive".equals(CombatStance.effective(var0, var7))) {
            CombatPressure var8 = CombatTactics.get(var7).pressure;
            float var9 = (float)Math.atan2(var4 - var0.getY(), var3 - var0.getX());
            if (!var6) {
               var9 = (float)(Math.rint(var9 / (Math.PI / 4)) * (Math.PI / 4));
               var3 = var0.getX() + (float)Math.cos(var9) * 16.0F;
               var4 = var0.getY() + (float)Math.sin(var9) * 16.0F;
            }

            var8.bearing = var9;
            var8.observe(var1.id, var2, var3, var4, var6 ? var1.z : var0.getZ(), var6 ? 1.0F : 0.4F, var5, System.currentTimeMillis());
         }
      }
   }

   public static float hit(IsoMovingObject var0, HandWeapon var1, IsoGameCharacter var2, float var3, boolean var4, float var5) {
      if (!var4 && var1 != null && var1.isRanged() && var0 instanceof IsoGameCharacter) {
         CombatObservations.Shot var6 = shots.get(var2);
         if (var6 != null && var6.weapon == var1) {
            hits.put((IsoGameCharacter)var0, var6);
         }
      }

      float var8 = injuryHealth(var0);
      float var7 = RangedWoundLocation.hit(var0, var1, var2, var3, var4, var5);
      if (!var4 && injuryHealth(var0) < var8 - 0.001F) {
         injury(var0, var1);
      }

      return var7;
   }

   public static void beforeWound(BodyDamage var0) {
      try {
         if (var0 != null && CombatTactics.autonomous(var0.getParentChar() instanceof IsoPlayer ? (IsoPlayer)var0.getParentChar() : null)) {
            woundBefore.put(var0, injuryHealth(var0.getParentChar()));
         }
      } catch (Throwable var2) {
         failure(var2);
      }
   }

   public static void afterWound(BodyDamage var0, HandWeapon var1) {
      try {
         Float var2 = woundBefore.remove(var0);
         if (var2 != null && injuryHealth(var0.getParentChar()) < var2 - 0.001F) {
            injury(var0.getParentChar(), var1);
         }
      } catch (Throwable var3) {
         failure(var3);
      }
   }

   public static float injuryHealth(IsoMovingObject var0) {
      try {
         if (!(var0 instanceof IsoGameCharacter)) {
            return Float.NaN;
         } else {
            IsoGameCharacter var1 = (IsoGameCharacter)var0;
            BodyDamage var2 = var1.getBodyDamage();
            if (var2 == null) {
               return var1.getHealth();
            } else {
               float var3 = 0.0F;

               for (int var4 = 0; var4 < 17; var4++) {
                  var3 += var2.getBodyPartHealth(var4);
               }

               return var3 / 1700.0F;
            }
         }
      } catch (Throwable var5) {
         return Float.NaN;
      }
   }

   public static void injury(IsoMovingObject var0, HandWeapon var1) {
      try {
         if (!(var0 instanceof IsoPlayer) || var1 == null || !var1.isRanged()) {
            return;
         }

         CombatObservations.Shot var2 = hits.get(var0);
         if (var2 == null || var2.weapon != var1 || System.currentTimeMillis() - var2.at > 3000L) {
            return;
         }

         IsoPlayer var3 = (IsoPlayer)var0;
         boolean var4 = TargetSelector.canObserve(var3, CombatTactics.blackboard(var3), var2.shooter);
         perceive(var3, var2, 0.7F, var2.x, var2.y, "firearm_injury", var4);
      } catch (Throwable var5) {
         failure(var5);
      }
   }

   public static void simulatedInjury(IsoPlayer var0, IsoGameCharacter var1, HandWeapon var2) {
      CombatObservations.Shot var3 = shots.get(var1);
      if (var3 != null) {
         hits.put(var0, var3);
         injury(var0, var2);
      }
   }

   private static void failure(Throwable var0) {
      if (!failed) {
         failed = true;
         System.err.println("[NPCFW] Combat observation failed: " + var0);
      }
   }

   private static final class Shot {
      final long id = ++CombatObservations.sequence;
      final long at = System.currentTimeMillis();
      final float x;
      final float y;
      final float z;
      final HandWeapon weapon;
      final IsoGameCharacter shooter;
      int traces;

      Shot(HandWeapon var1, IsoGameCharacter var2) {
         this.weapon = var1;
         this.shooter = var2;
         this.x = var2.getX();
         this.y = var2.getY();
         this.z = var2.getZ();
      }
   }
}
