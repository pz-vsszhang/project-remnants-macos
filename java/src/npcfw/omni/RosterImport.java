package npcfw.omni;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.Predicate;
import npcfw.data.NPCData;
import org.json.JSONArray;
import org.json.JSONObject;

public final class RosterImport {
   public static final int MAX_NPCS = 10000;
   public final String scenario;
   public final String map;
   public final WorldState state = new WorldState();

   public RosterImport(String var1, String var2, Predicate<String> var3, double var4) {
      if (var1 != null && var1.length() <= 16777216) {
         JSONObject var6 = new JSONObject(var1);
         if (var6.getInt("version") != 1) {
            throw new IllegalArgumentException("Roster version must be 1");
         } else {
            this.scenario = id(var6, "scenario");
            this.map = var6.getString("map");
            if (!this.map.equals(var2)) {
               throw new IllegalArgumentException("Roster map does not match " + var2);
            } else {
               long var7 = (long)Math.floor(var4 * 60.0);
               this.state.nextDecision = var7 + 1L;
               this.state.nextEncounter = var7 + 1L;
               this.state.seed = var6.optLong("seed", this.scenario.hashCode());
               this.state.imported.add(this.scenario);
               JSONArray var9 = var6.getJSONArray("factions");
               JSONArray var10 = var6.getJSONArray("bases");
               JSONArray var11 = var6.getJSONArray("npcs");
               if (var9.length() != 0 && var9.length() <= 256 && var10.length() <= 4096 && var11.length() <= 10000) {
                  for (Object var13 : var9) {
                     JSONObject var14 = (JSONObject)var13;
                     WorldState.Faction var15 = new WorldState.Faction();
                     var15.id = id(var14, "id").toUpperCase(Locale.ROOT);
                     var15.name = name(var14);
                     if ("PLAYER".equals(var15.id)) {
                        throw new IllegalArgumentException("PLAYER is reserved");
                     }

                     var15.aggression = unit(var14, "aggression", 0.2F);
                     var15.risk = unit(var14, "risk", 0.4F);
                     JSONObject var16 = var14.optJSONObject("relations");
                     if (var16 != null) {
                        for (String var18 : var16.keySet()) {
                           String var19 = var16.getString(var18);
                           if (!Arrays.asList("FRIENDLY", "NEUTRAL", "HOSTILE").contains(var19)) {
                              throw new IllegalArgumentException("Invalid relation for " + var15.id);
                           }

                           var15.relations.put(var18.toUpperCase(Locale.ROOT), var19);
                        }
                     }

                     if (this.state.factions.put(var15.id, var15) != null) {
                        throw new IllegalArgumentException("Duplicate faction " + var15.id);
                     }
                  }

                  for (WorldState.Faction var32 : this.state.factions.values()) {
                     for (String var40 : var32.relations.keySet()) {
                        if (!"PLAYER".equals(var40) && !this.state.factions.containsKey(var40)) {
                           throw new IllegalArgumentException("Unknown faction " + var40);
                        }
                     }
                  }

                  for (Object var33 : var10) {
                     JSONObject var37 = (JSONObject)var33;
                     WorldState.Base var41 = new WorldState.Base();
                     var41.id = id(var37, "id");
                     var41.name = name(var37);
                     var41.faction = var37.getString("faction").toUpperCase(Locale.ROOT);
                     if (!this.state.factions.containsKey(var41.faction)) {
                        throw new IllegalArgumentException("Unknown base faction " + var41.id);
                     }

                     WorldState.Point var44 = point(var37.getJSONArray("position"));
                     var41.x = var44.x;
                     var41.y = var44.y;
                     var41.z = var44.z;
                     JSONArray var47 = var37.getJSONArray("bounds");
                     if (var47.length() != 4) {
                        throw new IllegalArgumentException("Invalid base bounds " + var41.id);
                     }

                     var41.minX = integer(var47, 0);
                     var41.minY = integer(var47, 1);
                     var41.maxX = integer(var47, 2);
                     var41.maxY = integer(var47, 3);
                     if (var41.minX > var41.maxX || var41.minY > var41.maxY || (long)var41.maxX - var41.minX > 2048L || (long)var41.maxY - var41.minY > 2048L) {
                        throw new IllegalArgumentException("Invalid base bounds " + var41.id);
                     }

                     if (!var41.contains(var41.x, var41.y)) {
                        throw new IllegalArgumentException("Home position outside base " + var41.id);
                     }

                     JSONArray var50 = var37.optJSONArray("storage");
                     if (var50 != null) {
                        for (Object var20 : var50) {
                           var41.storage.add(point((JSONArray)var20));
                        }
                     }

                     for (WorldState.Point var56 : var41.storage) {
                        if (!var41.contains(var56.x, var56.y)) {
                           throw new IllegalArgumentException("Storage outside base " + var41.id);
                        }
                     }

                     if (this.state.bases.put(var41.id, var41) != null) {
                        throw new IllegalArgumentException("Duplicate base " + var41.id);
                     }

                     this.state.factions.get(var41.faction).knownBases.add(var41.id);
                  }

                  for (Object var34 : var9) {
                     JSONObject var38 = (JSONObject)var34;
                     WorldState.Faction var42 = this.state.factions.get(var38.getString("id").toUpperCase(Locale.ROOT));
                     JSONArray var45 = var38.optJSONArray("knownBases");
                     if (var45 != null) {
                        for (Object var51 : var45) {
                           if (!(var51 instanceof String) || !this.state.bases.containsKey(var51)) {
                              throw new IllegalArgumentException("Unknown base in faction knowledge");
                           }

                           var42.knownBases.add((String)var51);
                        }
                     }
                  }

                  int var31 = 0;

                  for (Object var39 : var11) {
                     JSONObject var43 = (JSONObject)var39;
                     String var46 = this.scenario + "/" + id(var43, "id");
                     NPCData var49 = new NPCData(var46, name(var43), var43.optBoolean("female", false));
                     var49.factionId = var43.getString("faction").toUpperCase(Locale.ROOT);
                     var49.classification = "INDEPENDENT";
                     var49.assignment = "WORLD";
                     var49.age = var43.optInt("age", 25);
                     if (var49.age >= 18 && var49.age <= 100) {
                        var49.outfit = "CUSTOM";
                        var49.hairStyle = var43.optString("hair", "");
                        var49.beardStyle = var43.optString("beard", "");
                        WorldState.Point var52 = point(var43.getJSONArray("position"));
                        var49.setPosition(var52.x, var52.y, var52.z);
                        WorldState.Actor var55 = new WorldState.Actor(var49);
                        var55.home = var43.getString("home");
                        var55.lastHours = var4;
                        var55.nextMinute = var7 + 1L;
                        WorldState.Base var57 = this.state.bases.get(var55.home);
                        if (var57 != null && var57.faction.equals(var49.factionId)) {
                           var55.courage = unit(var43, "courage", 0.5F);
                           var55.skills = var43.optJSONObject("skills");
                           if (var55.skills == null) {
                              var55.skills = new JSONObject();
                           }

                           for (String var22 : var55.skills.keySet()) {
                              if (var55.skills.getInt(var22) < 0 || var55.skills.getInt(var22) > 10) {
                                 throw new IllegalArgumentException("Invalid skill " + var46 + ":" + var22);
                              }
                           }

                           var55.loadout = var43.optJSONArray("loadout");
                           if (var55.loadout == null) {
                              var55.loadout = new JSONArray();
                           }

                           if (var55.loadout.length() > 128) {
                              throw new IllegalArgumentException("Too many loadout entries " + var46);
                           }

                           int var58 = 0;

                           for (Object var23 : var55.loadout) {
                              JSONObject var24 = (JSONObject)var23;
                              String var25 = var24.getString("type");
                              int var26 = var24.optInt("count", 1);
                              if (var26 >= 1 && var26 <= 1000 && var3.test(var25)) {
                                 var58 += var26;
                                 var31 += var26;
                                 if (var58 <= 256 && var31 <= 100000) {
                                    String var27 = var24.optString("equip", "AUTO");
                                    if (!Arrays.asList("AUTO", "NONE", "WEAR", "PRIMARY", "SECONDARY").contains(var27)) {
                                       throw new IllegalArgumentException("Invalid equip slot " + var46);
                                    }
                                    continue;
                                 }

                                 throw new IllegalArgumentException("Roster item limit exceeded");
                              }

                              throw new IllegalArgumentException("Invalid item " + var46 + ":" + var25);
                           }

                           if (this.state.actors.put(var46, var55) != null) {
                              throw new IllegalArgumentException("Duplicate NPC " + var46);
                           }
                           continue;
                        }

                        throw new IllegalArgumentException("Invalid home for " + var46);
                     }

                     throw new IllegalArgumentException("Invalid age " + var46);
                  }
               } else {
                  throw new IllegalArgumentException("Invalid roster size");
               }
            }
         }
      } else {
         throw new IllegalArgumentException("Roster exceeds 16 MiB");
      }
   }

   private static String id(JSONObject var0, String var1) {
      String var2 = var0.getString(var1);
      if (!var2.matches("[A-Za-z0-9_.-]{1,80}")) {
         throw new IllegalArgumentException("Invalid " + var1 + ": " + var2);
      } else {
         return var2;
      }
   }

   private static String name(JSONObject var0) {
      String var1 = var0.getString("name").trim();
      if (!var1.isEmpty() && var1.length() <= 160) {
         return var1;
      } else {
         throw new IllegalArgumentException("Invalid name");
      }
   }

   private static float unit(JSONObject var0, String var1, float var2) {
      float var3 = var0.optFloat(var1, var2);
      if (Float.isFinite(var3) && !(var3 < 0.0F) && !(var3 > 1.0F)) {
         return var3;
      } else {
         throw new IllegalArgumentException("Invalid " + var1);
      }
   }

   private static WorldState.Point point(JSONArray var0) {
      if (var0.length() != 3) {
         throw new IllegalArgumentException("Position must have three coordinates");
      } else {
         WorldState.Point var1 = new WorldState.Point(var0.getFloat(0), var0.getFloat(1), integer(var0, 2));
         if (Float.isFinite(var1.x)
            && Float.isFinite(var1.y)
            && !(Math.abs(var1.x) > 1000000.0F)
            && !(Math.abs(var1.y) > 1000000.0F)
            && var1.z >= -32
            && var1.z <= 31) {
            return var1;
         } else {
            throw new IllegalArgumentException("Invalid position");
         }
      }
   }

   private static int integer(JSONArray var0, int var1) {
      Object var2 = var0.get(var1);
      if (!(var2 instanceof Number)) {
         throw new IllegalArgumentException("Expected integer coordinate");
      } else {
         double var3 = ((Number)var2).doubleValue();
         if (Double.isFinite(var3) && var3 == Math.rint(var3) && !(var3 < -2.1474836E9F) && !(var3 > 2.147483647E9)) {
            return (int)var3;
         } else {
            throw new IllegalArgumentException("Invalid integer coordinate");
         }
      }
   }
}
