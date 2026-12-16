package npcfw.omni;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.Map.Entry;

public final class MetaSimulation {
   public final WorldState world;
   private final MetaSimulation.Environment environment;
   private final PriorityQueue<MetaSimulation.Event> events = new PriorityQueue<>();
   public long steps;
   public long backlog;
   public double lastMillis;
   public double peakMillis;

   public MetaSimulation(WorldState var1, MetaSimulation.Environment var2) {
      this.world = var1;
      this.environment = var2;
      this.rebuild();
   }

   public void rebuild() {
      this.events.clear();

      for (WorldState.Actor var2 : this.world.actors.values()) {
         if (!var2.npc.isDead) {
            this.events.add(new MetaSimulation.Event(var2.nextMinute, 0, var2.npc.npcId));
         }
      }

      for (WorldState.Group var4 : this.world.groups.values()) {
         this.events.add(new MetaSimulation.Event(var4.nextMinute, 1, var4.id));
      }

      this.events.add(new MetaSimulation.Event(this.world.nextEncounter, 2, ""));
      this.events.add(new MetaSimulation.Event(this.world.nextDecision, 3, ""));
   }

   public void suspend(double var1) {
      long var3 = (long)Math.floor(var1 * 60.0 + 1.0E-7);
      long var5 = Math.max(0L, var3 - this.world.nextEncounter + 1L);
      if (var5 != 0L) {
         for (WorldState.Actor var8 : this.world.actors.values()) {
            var8.lastHours = var1;
            var8.nextMinute = var3 + 1L;
            var8.nextSupplyMinute += var5;
         }

         for (WorldState.Group var10 : this.world.groups.values()) {
            var10.nextMinute = var3 + 1L;
            var10.retryMinute += var5;
         }

         this.world.visits.replaceAll((var2, var3x) -> var3x + var5);
         this.world.nextEncounter = var3 + 1L;
         this.world.nextDecision += var5;
         this.backlog = 0L;
         this.rebuild();
      }
   }

   public static void formGroups(WorldState var0, long var1) {
      TreeMap<String, ArrayList<WorldState.Actor>> var3 = new TreeMap();

      for (WorldState.Actor var5 : var0.actors.values()) {
         if (!var5.npc.isDead && !var5.playerResident && var5.group.isEmpty() && "WORLD".equals(var5.npc.assignment)) {
            var3.computeIfAbsent(var5.home, var0x -> new ArrayList<>()).add(var5);
         }
      }

      for (Entry var13 : var3.entrySet()) {
         List var6 = (List)var13.getValue();

         for (int var7 = 0; var7 < var6.size(); var7++) {
            WorldState.Actor var8 = (WorldState.Actor)var6.get(var7);
            if (var8.group.isEmpty()) {
               WorldState.Group var9 = new WorldState.Group();
               var9.id = "group-" + ++var0.sequence;
               var9.home = (String)var13.getKey();
               var9.faction = var8.npc.factionId;
               var9.nextMinute = var1 + 1L;

               for (int var10 = var7; var10 < var6.size() && var9.members.size() < 4; var10++) {
                  WorldState.Actor var11 = (WorldState.Actor)var6.get(var10);
                  if (var11.group.isEmpty()
                     && var9.faction.equals(var11.npc.factionId)
                     && !(distance(var11, var8) > 4.0)
                     && (int)var11.npc.posZ == (int)var8.npc.posZ) {
                     var9.members.add(var11.npc.npcId);
                     var11.group = var9.id;
                  }
               }

               var0.groups.put(var9.id, var9);
            }
         }
      }
   }

   public void tick(double var1, long var3) {
      long var5 = System.nanoTime();
      long var7 = (long)Math.floor(var1 * 60.0 + 1.0E-7);
      int var9 = 0;

      while (!this.events.isEmpty() && this.events.peek().minute <= var7 && !this.environment.busy() && (var9 <= 0 || System.nanoTime() - var5 < var3)) {
         MetaSimulation.Event var10 = this.events.remove();
         long var11 = var10.minute;
         if (var10.kind == 0) {
            WorldState.Actor var13 = this.world.actors.get(var10.id);
            if (var13 == null || var13.npc.isDead) {
               continue;
            }

            this.step(var13, var11);
            var13.nextMinute = var11 + 1L;
            var10.minute = var13.nextMinute;
            if (var13.npc.isDead) {
               continue;
            }
         } else if (var10.kind == 1) {
            WorldState.Group var14 = this.world.groups.get(var10.id);
            if (var14 == null) {
               continue;
            }

            this.step(var14, var11);
            var14.nextMinute = var11 + 1L;
            var10.minute = var14.nextMinute;
         } else if (var10.kind == 2) {
            this.encounters(var11);
            this.world.nextEncounter = var11 + 1L;
            var10.minute = this.world.nextEncounter;
         } else {
            this.decisions(var11);
            this.world.nextDecision = var11 + 10L;
            var10.minute = this.world.nextDecision;
         }

         this.events.add(var10);
         var9++;
         this.steps++;
      }

      this.backlog = this.events.isEmpty() ? 0L : Math.max(0L, var7 - this.events.peek().minute);
      this.lastMillis = (System.nanoTime() - var5) / 1000000.0;
      this.peakMillis = Math.max(this.peakMillis, this.lastMillis);
   }

   private void step(WorldState.Actor var1, long var2) {
      double var4 = var2 / 60.0;
      double var6 = Math.max(0.0, var4 - var1.lastHours);
      var1.lastHours = Math.max(var1.lastHours, var4);
      if (var1.mode == WorldState.Mode.META && !this.environment.external(var1)) {
         this.environment.needs(var1, var6);
         if (var6 > 0.0 && var2 % 10L == 0L) {
            float var8 = this.environment.danger(var1);
            if (this.world.random(var1.npc.npcId + ":zombies", var2) < var8 * 0.015) {
               float var9 = (0.02F + 0.06F * (float)this.world.random(var1.npc.npcId + ":injury", var2)) * (1.0F - var1.armor * 0.6F);
               if (var1.ranged && this.environment.shot(var1)) {
                  var9 *= 0.4F;
               }

               this.damage(var1, var9, false, "zombie encounter", var2);
            }
         }

         float var10 = (var1.hunger > 0.95F ? 0.007F : 0.0F) + (var1.thirst > 0.95F ? 0.04F : 0.0F);
         if (var10 > 0.0F) {
            this.damage(var1, var10 * (float)var6, false, "exhaustion", var2);
         } else if (var1.activity == WorldState.Activity.REST && var1.hunger < 0.6F && var1.thirst < 0.6F) {
            var1.vitality = Math.min(1.0F, var1.vitality + (float)var6 * 0.008F);
            var1.injury = Math.max(0.0F, var1.injury - (float)var6 * 0.003F);
         }

         var1.npc.health = var1.vitality;
         var1.npc.updateSurvivalTime(var4);
      }
   }

   private void step(WorldState.Group var1, long var2) {
      List<WorldState.Actor> var4 = this.members(var1);
      if (!var4.isEmpty() && !var1.pending && var1.retryMinute <= var2) {
         boolean var5 = false;

         for (WorldState.Actor var7 : var4) {
            if (!this.environment.external(var7)) {
               var5 = true;
               break;
            }
         }

         if (var5) {
            if (var1.activity == WorldState.Activity.TRAVEL
               || var1.activity == WorldState.Activity.RETURN
               || var1.activity == WorldState.Activity.RETREAT
               || var1.activity == WorldState.Activity.RAID) {
               if (var1.waypoint < var1.route.size()) {
                  this.environment.travel(var1, var2);
               } else {
                  this.environment.arrive(var1, var2);
               }
            } else if (var1.activity == WorldState.Activity.SCAVENGE) {
               this.environment.arrive(var1, var2);
            }
         }
      }
   }

   private void decisions(long var1) {
      int var3 = this.environment.hour(var1);
      boolean var4 = var3 < 6 || var3 >= 22;

      for (WorldState.Actor var6 : this.world.actors.values()) {
         if (var6.playerResident && !var6.npc.isDead && var6.mode == WorldState.Mode.META) {
            var6.activity = !var4 && !(var6.fatigue > 0.8F) ? WorldState.Activity.DEFEND : WorldState.Activity.REST;
         }
      }

      for (WorldState.Group var12 : this.world.groups.values()) {
         List<WorldState.Actor> var7 = this.members(var12);
         if (!var7.isEmpty() && !var12.pending && var12.retryMinute <= var1) {
            for (WorldState.Actor var9 : var7) {
               var9.activity = var12.activity;
            }

            if (var12.activity == WorldState.Activity.IDLE || var12.activity == WorldState.Activity.REST || var12.activity == WorldState.Activity.DEFEND) {
               boolean var13 = var4;

               for (WorldState.Actor var10 : var7) {
                  if (var10.fatigue > 0.8F) {
                     var13 = true;
                  }
               }

               if (var13) {
                  var12.activity = WorldState.Activity.REST;
               } else if (this.world.random(var12.id, var1) < 0.2) {
                  var12.activity = WorldState.Activity.DEFEND;
               } else {
                  this.environment.mission(var12, var1);
               }
            }
         }
      }
   }

   private void encounters(long var1) {
      HashSet var3 = new HashSet();

      for (WorldState.Faction var5 : this.world.factions.values()) {
         for (Entry var7 : var5.relations.entrySet()) {
            if ("HOSTILE".equals(var7.getValue())) {
               var3.add(var5.id);
               var3.add((String)var7.getKey());
            }
         }
      }

      if (!var3.isEmpty()) {
         TreeMap<Long, ArrayList<WorldState.Actor>> var16 = new TreeMap();

         for (WorldState.Actor var19 : this.world.actors.values()) {
            if (var3.contains(var19.npc.factionId) && !var19.npc.isDead && !this.environment.external(var19)) {
               int var21 = (int)Math.floor(var19.npc.posX / 24.0F);
               int var8 = (int)Math.floor(var19.npc.posY / 24.0F);
               var16.computeIfAbsent(key(var21, var8), var0 -> new ArrayList<>()).add(var19);
            }
         }

         HashSet var18 = new HashSet();

         for (WorldState.Actor var22 : this.world.actors.values()) {
            if (var3.contains(var22.npc.factionId) && !var22.npc.isDead && var22.mode == WorldState.Mode.META && !this.environment.external(var22)) {
               int var23 = (int)Math.floor(var22.npc.posX / 24.0F);
               int var9 = (int)Math.floor(var22.npc.posY / 24.0F);
               WorldState.Actor var10 = null;

               for (int var11 = -1; var11 <= 1 && var10 == null; var11++) {
                  for (int var12 = -1; var12 <= 1 && var10 == null; var12++) {
                     List<WorldState.Actor> var13 = (List)var16.get(key(var23 + var11, var9 + var12));
                     if (var13 != null) {
                        for (WorldState.Actor var15 : var13) {
                           if (var15 != var22
                              && !var15.npc.isDead
                              && var15.mode == WorldState.Mode.META
                              && this.world.hostile(var22.npc.factionId, var15.npc.factionId)
                              && distance(var22, var15) < 18.0
                              && (int)var22.npc.posZ == (int)var15.npc.posZ) {
                              var10 = var15;
                              break;
                           }
                        }
                     }
                  }
               }

               if (var10 != null && var18.add(var22.npc.npcId)) {
                  this.learn(var22, var10);
                  this.learn(var10, var22);
                  boolean var24 = this.isRaid(var22, var10) || this.isRaid(var10, var22);
                  if (!(var22.vitality < 0.25F) && !(this.world.random(var22.npc.npcId + ":retreat", var1) > 0.8 + 0.19 * var22.courage)) {
                     float var26 = var22.damage;
                     if (var22.ranged) {
                        var26 = this.environment.shot(var22) ? var26 * 1.5F : 0.04F;
                     }

                     float var27 = (float)this.world.random(var22.npc.npcId + ":" + var10.npc.npcId, var1);
                     if (var27 < 0.25F + 0.6F * var22.skill) {
                        this.damage(var10, var26 * (1.0F - var10.armor * 0.7F) * (1.0F - var22.fatigue * 0.5F), var24, "faction combat", var1);
                     }
                  } else {
                     WorldState.Group var25 = this.world.groups.get(var22.group);
                     if (var25 != null && var25.activity != WorldState.Activity.RETREAT) {
                        var25.activity = WorldState.Activity.RETREAT;
                        var25.returning = true;
                        var25.route.clear();
                        var25.waypoint = 0;
                        this.world.record(var1, var25.id + " retreats");
                     }
                  }
               }
            }
         }
      }
   }

   private boolean isRaid(WorldState.Actor var1, WorldState.Actor var2) {
      WorldState.Group var3 = this.world.groups.get(var1.group);
      WorldState.Base var4 = this.world.bases.get(var2.home);
      return var3 != null
         && var3.activity == WorldState.Activity.RAID
         && var4 != null
         && var3.targetBase.equals(var4.id)
         && var4.contains(var1.npc.posX, var1.npc.posY)
         && this.world.hostile(var1.npc.factionId, var4.faction);
   }

   private void learn(WorldState.Actor var1, WorldState.Actor var2) {
      WorldState.Faction var3 = this.world.factions.get(var1.npc.factionId);
      WorldState.Base var4 = this.world.bases.get(var2.home);
      if (var3 != null && var4 != null && var4.contains(var2.npc.posX, var2.npc.posY)) {
         var3.knownBases.add(var4.id);
      }
   }

   public void damage(WorldState.Actor var1, float var2, boolean var3, String var4, long var5) {
      if (!var1.npc.isDead && var1.mode == WorldState.Mode.META && !(var2 <= 0.0F)) {
         var1.injury = Math.min(1.0F, var1.injury + var2 * 0.5F);
         var1.vitality = Math.max(var1.playerResident && !var3 ? 0.1F : 0.0F, var1.vitality - var2);
         var1.npc.health = var1.vitality;
         if (var1.vitality <= 0.0F) {
            var1.npc.isDead = true;
            var1.activity = WorldState.Activity.DEAD;
            this.world.dead.add(var1.npc.npcId);
            this.world.record(var5, var1.npc.npcId + " died: " + var4);
            this.environment.death(var1, var4, var5);
         }
      }
   }

   public List<WorldState.Actor> members(WorldState.Group var1) {
      ArrayList var2 = new ArrayList();

      for (String var4 : var1.members) {
         WorldState.Actor var5 = this.world.actors.get(var4);
         if (var5 != null && !var5.npc.isDead) {
            var2.add(var5);
         }
      }

      return var2;
   }

   public static boolean reached(WorldState.Actor var0, WorldState.Point var1) {
      return Math.hypot(var0.npc.posX - var1.x, var0.npc.posY - var1.y) < 1.5 && (int)var0.npc.posZ == var1.z;
   }

   public static boolean reached(List<WorldState.Actor> var0, WorldState.Point var1) {
      for (WorldState.Actor var3 : var0) {
         if (!reached(var3, var1)) {
            return false;
         }
      }

      return !var0.isEmpty();
   }

   private static long key(int var0, int var1) {
      return (long)var0 << 32 ^ var1 & 4294967295L;
   }

   private static double distance(WorldState.Actor var0, WorldState.Actor var1) {
      return Math.hypot(var0.npc.posX - var1.npc.posX, var0.npc.posY - var1.npc.posY);
   }

   public interface Environment {
      boolean busy();

      boolean external(WorldState.Actor var1);

      void needs(WorldState.Actor var1, double var2);

      default float danger(WorldState.Actor var1) {
         return 0.0F;
      }

      default int hour(long var1) {
         return (int)(Math.floorDiv(var1, 60) % 24L);
      }

      void mission(WorldState.Group var1, long var2);

      void travel(WorldState.Group var1, long var2);

      void arrive(WorldState.Group var1, long var2);

      boolean shot(WorldState.Actor var1);

      void death(WorldState.Actor var1, String var2, long var3);
   }

   private static final class Event implements Comparable<MetaSimulation.Event> {
      long minute;
      final int kind;
      final String id;

      Event(long var1, int var3, String var4) {
         this.minute = var1;
         this.kind = var3;
         this.id = var4;
      }

      public int compareTo(MetaSimulation.Event var1) {
         int var2 = Long.compare(this.minute, var1.minute);
         if (var2 == 0) {
            var2 = Integer.compare(this.kind, var1.kind);
         }

         return var2 != 0 ? var2 : this.id.compareTo(var1.id);
      }
   }
}
