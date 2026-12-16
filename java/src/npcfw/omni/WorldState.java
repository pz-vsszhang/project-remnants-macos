package npcfw.omni;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import npcfw.data.NPCData;
import org.json.JSONArray;
import org.json.JSONObject;

public final class WorldState {
   public final SortedMap<String, WorldState.Actor> actors = new TreeMap<>();
   public final SortedMap<String, WorldState.Faction> factions = new TreeMap<>();
   public final SortedMap<String, WorldState.Base> bases = new TreeMap<>();
   public final SortedMap<String, WorldState.Group> groups = new TreeMap<>();
   public final SortedMap<String, Long> visits = new TreeMap<>();
   public final Set<String> imported = new TreeSet<>();
   public final Set<String> dead = new TreeSet<>();
   public final ArrayDeque<String> history = new ArrayDeque<>();
   public long seed = 1L;
   public long nextEncounter;
   public long nextDecision;
   public long sequence;

   public double random(String var1, long var2) {
      long var4 = this.seed ^ var2 * -7046029254386353131L;

      for (int var6 = 0; var6 < var1.length(); var6++) {
         var4 = (var4 ^ var1.charAt(var6)) * 1099511628211L;
      }

      var4 = (var4 ^ var4 >>> 30) * -4658895280553007687L;
      var4 = (var4 ^ var4 >>> 27) * -7723592293110705685L;
      return ((var4 ^ var4 >>> 31) >>> 11) * 1.110223E-16F;
   }

   public boolean hostile(String var1, String var2) {
      WorldState.Faction var3 = this.factions.get(var1);
      WorldState.Faction var4 = this.factions.get(var2);
      return !Objects.equals(var1, var2)
         && (var3 != null && "HOSTILE".equals(var3.relations.get(var2)) || var4 != null && "HOSTILE".equals(var4.relations.get(var1)));
   }

   public void record(long var1, String var3) {
      this.history.addLast(var1 + ": " + var3);

      while (this.history.size() > 256) {
         this.history.removeFirst();
      }
   }

   public JSONObject json() {
      JSONObject var1 = new JSONObject()
         .put("version", 1)
         .put("seed", this.seed)
         .put("encounter", this.nextEncounter)
         .put("decision", this.nextDecision)
         .put("sequence", this.sequence)
         .put("imported", new JSONArray(this.imported))
         .put("dead", new JSONArray(this.dead))
         .put("history", new JSONArray(this.history));
      var1.put("visits", new JSONObject(this.visits));
      JSONArray var2 = new JSONArray();
      JSONArray var3 = new JSONArray();
      JSONArray var4 = new JSONArray();
      JSONArray var5 = new JSONArray();

      for (WorldState.Actor var7 : this.actors.values()) {
         var2.put(
            new JSONObject()
               .put("id", var7.npc.npcId)
               .put("home", var7.home)
               .put("group", var7.group)
               .put("activity", var7.activity.name())
               .put("next", var7.nextMinute)
               .put("last", var7.lastHours)
               .put("hunger", var7.hunger)
               .put("supply", var7.nextSupplyMinute)
               .put("thirst", var7.thirst)
               .put("fatigue", var7.fatigue)
               .put("vitality", var7.vitality)
               .put("injury", var7.injury)
               .put("skill", var7.skill)
               .put("damage", var7.damage)
               .put("armor", var7.armor)
               .put("courage", var7.courage)
               .put("ammunition", var7.ammunition)
               .put("ranged", var7.ranged)
               .put("resident", var7.playerResident)
               .put("initialized", var7.initialized)
               .put("loadout", var7.loadout)
               .put("skills", var7.skills)
               .put("failure", var7.failure)
         );
      }

      for (WorldState.Faction var14 : this.factions.values()) {
         var3.put(
            new JSONObject()
               .put("id", var14.id)
               .put("name", var14.name)
               .put("aggression", var14.aggression)
               .put("risk", var14.risk)
               .put("relations", new JSONObject(var14.relations))
               .put("known", new JSONArray(var14.knownBases))
         );
      }

      for (WorldState.Base var15 : this.bases.values()) {
         JSONArray var8 = new JSONArray();

         for (WorldState.Point var10 : var15.storage) {
            var8.put(var10.json());
         }

         var4.put(
            new JSONObject()
               .put("id", var15.id)
               .put("faction", var15.faction)
               .put("name", var15.name)
               .put("position", new WorldState.Point(var15.x, var15.y, var15.z).json())
               .put("bounds", new JSONArray(new int[]{var15.minX, var15.minY, var15.maxX, var15.maxY}))
               .put("storage", var8)
         );
      }

      for (WorldState.Group var16 : this.groups.values()) {
         JSONArray var17 = new JSONArray();

         for (WorldState.Point var19 : var16.route) {
            var17.put(var19.json());
         }

         var5.put(
            new JSONObject()
               .put("id", var16.id)
               .put("faction", var16.faction)
               .put("home", var16.home)
               .put("targetBase", var16.targetBase)
               .put("site", var16.site)
               .put("members", new JSONArray(var16.members))
               .put("activity", var16.activity.name())
               .put("route", var17)
               .put("waypoint", var16.waypoint)
               .put("siteWindow", var16.siteWindow)
               .put("retry", var16.retryMinute)
               .put("returning", var16.returning)
               .put("failure", var16.failure)
               .put("next", var16.nextMinute)
               .put("destination", new WorldState.Point(var16.destinationX, var16.destinationY, var16.destinationZ).json())
         );
      }

      return var1.put("actors", var2).put("factions", var3).put("bases", var4).put("groups", var5);
   }

   public static WorldState read(JSONObject var0, Map<String, NPCData> var1) {
      if (var0.getInt("version") != 1) {
         throw new IllegalArgumentException("Unsupported world state version");
      } else {
         WorldState var2 = new WorldState();
         var2.seed = var0.getLong("seed");
         var2.nextEncounter = var0.getLong("encounter");
         var2.nextDecision = var0.getLong("decision");
         var2.sequence = var0.getLong("sequence");
         JSONObject var3 = var0.optJSONObject("visits");
         if (var3 != null) {
            for (String var5 : var3.keySet()) {
               var2.visits.put(var5, var3.getLong(var5));
            }
         }

         strings(var0.getJSONArray("imported"), var2.imported);
         strings(var0.getJSONArray("dead"), var2.dead);

         for (Object var17 : var0.getJSONArray("history")) {
            var2.history.add(String.valueOf(var17));
         }

         for (Object var18 : var0.getJSONArray("factions")) {
            JSONObject var6 = (JSONObject)var18;
            WorldState.Faction var7 = new WorldState.Faction();
            var7.id = var6.getString("id");
            var7.name = var6.getString("name");
            var7.aggression = var6.getFloat("aggression");
            var7.risk = var6.getFloat("risk");
            JSONObject var8 = var6.getJSONObject("relations");

            for (String var10 : var8.keySet()) {
               var7.relations.put(var10, var8.getString(var10));
            }

            strings(var6.getJSONArray("known"), var7.knownBases);
            var2.factions.put(var7.id, var7);
         }

         for (Object var19 : var0.getJSONArray("bases")) {
            JSONObject var22 = (JSONObject)var19;
            WorldState.Base var25 = new WorldState.Base();
            var25.id = var22.getString("id");
            var25.faction = var22.getString("faction");
            var25.name = var22.getString("name");
            WorldState.Point var28 = WorldState.Point.read(var22.getJSONArray("position"));
            var25.x = var28.x;
            var25.y = var28.y;
            var25.z = var28.z;
            JSONArray var31 = var22.getJSONArray("bounds");
            var25.minX = var31.getInt(0);
            var25.minY = var31.getInt(1);
            var25.maxX = var31.getInt(2);
            var25.maxY = var31.getInt(3);

            for (Object var11 : var22.getJSONArray("storage")) {
               var25.storage.add(WorldState.Point.read((JSONArray)var11));
            }

            var2.bases.put(var25.id, var25);
         }

         for (Object var20 : var0.getJSONArray("actors")) {
            JSONObject var23 = (JSONObject)var20;
            NPCData var26 = (NPCData)var1.get(var23.getString("id"));
            if (var26 == null) {
               throw new IllegalArgumentException("Missing NPC " + var23.getString("id"));
            }

            WorldState.Actor var29 = new WorldState.Actor(var26);
            var29.home = var23.getString("home");
            var29.group = var23.getString("group");
            var29.activity = WorldState.Activity.valueOf(var23.getString("activity"));
            var29.nextMinute = var23.getLong("next");
            var29.lastHours = var23.getDouble("last");
            var29.nextSupplyMinute = var23.optLong("supply", var29.nextMinute);
            var29.hunger = var23.getFloat("hunger");
            var29.thirst = var23.getFloat("thirst");
            var29.fatigue = var23.getFloat("fatigue");
            var29.vitality = var23.getFloat("vitality");
            var29.injury = var23.getFloat("injury");
            var29.skill = var23.getFloat("skill");
            var29.damage = var23.getFloat("damage");
            var29.armor = var23.getFloat("armor");
            var29.courage = var23.getFloat("courage");
            var29.ammunition = var23.getInt("ammunition");
            var29.ranged = var23.getBoolean("ranged");
            var29.playerResident = var23.getBoolean("resident");
            var29.initialized = var23.getBoolean("initialized");
            var29.loadout = var23.getJSONArray("loadout");
            var29.skills = var23.getJSONObject("skills");
            var29.failure = var23.getString("failure");
            if (var2.dead.contains(var26.npcId)) {
               var26.isDead = true;
               var29.activity = WorldState.Activity.DEAD;
            }

            var2.actors.put(var26.npcId, var29);
         }

         for (Object var21 : var0.getJSONArray("groups")) {
            JSONObject var24 = (JSONObject)var21;
            WorldState.Group var27 = new WorldState.Group();
            var27.id = var24.getString("id");
            var27.faction = var24.getString("faction");
            var27.home = var24.getString("home");
            var27.targetBase = var24.getString("targetBase");
            var27.site = var24.getString("site");
            strings(var24.getJSONArray("members"), var27.members);
            var27.activity = WorldState.Activity.valueOf(var24.getString("activity"));
            var27.waypoint = var24.getInt("waypoint");
            var27.retryMinute = var24.getLong("retry");
            var27.siteWindow = var24.optInt("siteWindow", 0);
            var27.nextMinute = var24.optLong("next", var2.nextEncounter);
            var27.returning = var24.getBoolean("returning");
            var27.failure = var24.getString("failure");
            WorldState.Point var30 = WorldState.Point.read(var24.getJSONArray("destination"));
            var27.destinationX = var30.x;
            var27.destinationY = var30.y;
            var27.destinationZ = var30.z;

            for (Object var34 : var24.getJSONArray("route")) {
               var27.route.add(WorldState.Point.read((JSONArray)var34));
            }

            var2.groups.put(var27.id, var27);
         }

         return var2;
      }
   }

   private static void strings(JSONArray var0, Collection<String> var1) {
      for (Object var3 : var0) {
         var1.add(String.valueOf(var3));
      }
   }

   public static enum Activity {
      IDLE,
      REST,
      TRAVEL,
      SCAVENGE,
      RETURN,
      PATROL,
      RAID,
      DEFEND,
      RETREAT,
      DEAD;
   }

   public static final class Actor {
      public final NPCData npc;
      public String home = "";
      public String group = "";
      public String failure = "";
      public WorldState.Activity activity = WorldState.Activity.IDLE;
      public WorldState.Mode mode = WorldState.Mode.META;
      public long nextMinute;
      public long nextSupplyMinute;
      public double lastHours;
      public float hunger;
      public float thirst;
      public float fatigue;
      public float vitality = 1.0F;
      public float injury;
      public float skill = 0.3F;
      public float damage = 0.12F;
      public float armor;
      public float courage = 0.5F;
      public int ammunition;
      public boolean ranged;
      public boolean playerResident;
      public boolean initialized;
      public boolean pending;
      public JSONArray loadout = new JSONArray();
      public JSONObject skills = new JSONObject();

      public Actor(NPCData var1) {
         this.npc = var1;
      }
   }

   public static final class Base {
      public String id;
      public String faction;
      public String name;
      public float x;
      public float y;
      public int z;
      public int minX;
      public int minY;
      public int maxX;
      public int maxY;
      public final List<WorldState.Point> storage = new ArrayList<>();

      public boolean contains(float var1, float var2) {
         return var1 >= this.minX && var1 <= this.maxX && var2 >= this.minY && var2 <= this.maxY;
      }
   }

   public static final class Faction {
      public String id;
      public String name;
      public float aggression = 0.2F;
      public float risk = 0.4F;
      public final SortedMap<String, String> relations = new TreeMap<>();
      public final Set<String> knownBases = new TreeSet<>();
   }

   public static final class Group {
      public String id;
      public String faction;
      public String home;
      public String targetBase = "";
      public String site = "";
      public String failure = "";
      public final List<String> members = new ArrayList<>();
      public final List<WorldState.Point> route = new ArrayList<>();
      public WorldState.Activity activity = WorldState.Activity.IDLE;
      public int waypoint;
      public int siteWindow;
      public long retryMinute;
      public long nextMinute;
      public boolean pending;
      public boolean returning;
      public float destinationX;
      public float destinationY;
      public int destinationZ;
   }

   public static enum Mode {
      META,
      LIVE,
      TRANSITION;
   }

   public static final class Point {
      public final float x;
      public final float y;
      public final int z;

      public Point(float var1, float var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }

      public JSONArray json() {
         return new JSONArray().put(this.x).put(this.y).put(this.z);
      }

      public static WorldState.Point read(JSONArray var0) {
         return new WorldState.Point(var0.getFloat(0), var0.getFloat(1), var0.getInt(2));
      }
   }
}
