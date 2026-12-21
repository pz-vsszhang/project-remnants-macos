package npcfw.omni.creator;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.Map.Entry;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.combat.CombatProfile;
import npcfw.core.IsoNPC;
import npcfw.core.NPCBootstrap;
import npcfw.core.NPCManager;
import npcfw.core.NPCPlayerFactory;
import npcfw.core.NPCTraitCompatibility;
import npcfw.data.NPCData;
import npcfw.omni.RemoteWorldAccess;
import npcfw.omni.WorldInventory;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.guard.GuardJobConfig;
import org.json.JSONArray;
import org.json.JSONObject;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaTableIterator;
import zombie.GameTime;
import zombie.GameWindow;
import zombie.ZomboidFileSystem;
import zombie.Lua.LuaManager;
import zombie.characters.SurvivorDesc;
import zombie.characters.skills.PerkFactory;
import zombie.characters.skills.PerkFactory.Perk;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.core.Core;
import zombie.core.random.Rand;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.WeaponPart;
import zombie.iso.ChunkSaveWorker;
import zombie.iso.IsoDirections;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.WorldStreamer;
import zombie.network.GameClient;
import zombie.network.GameServer;
import zombie.scripting.ScriptManager;
import zombie.scripting.objects.CharacterTrait;
import zombie.scripting.objects.Item;

public final class OmniCreator {
   private static OmniProject project;
   private static JSONObject installed = new JSONObject();
   private static JSONObject status = new JSONObject().put("state", "IDLE");
   private static boolean editing;
   private static boolean waiting;
   private static IsoNPC preview;
   private static String previewId;
   private static final ArrayDeque<Runnable> work = new ArrayDeque<>();
   private static final ArrayDeque<OmniCreator.ImportJob> imports = new ArrayDeque<>();
   private static Map<String, byte[]> capture;
   private static JSONObject manifest;
   private static OmniProject exportProject;
   private static String exportFaction;
   private static boolean validateOnly;
   private static long captureBytes;
   private static final Map<String, String> homes = new HashMap<>();
   private static final Set<String> creatorBodies = new HashSet<>();
   private static OmniDependencies exportDependencies;

   private static Path savePath(String var0) {
      return ZomboidFileSystem.instance.getFileInCurrentSave(var0).toPath();
   }

   private static JSONObject readJson(Path var0) throws IOException {
      if (Files.size(var0) > 536870912L) {
         throw new IOException("Creator file too large");
      } else {
         return new JSONObject(Files.readString(var0, StandardCharsets.UTF_8));
      }
   }

   private static void singleplayer() {
      if (GameClient.client || GameServer.server) {
         throw new IllegalStateException("SINGLE_PLAYER_ONLY");
      }
   }

   private static OmniProject project() throws IOException {
      singleplayer();
      if (project == null) {
         project = Files.exists(savePath("NPCFW_Creator.json")) ? new OmniProject(readJson(savePath("NPCFW_Creator.json"))) : new OmniProject();
      }

      return project;
   }

   private static void saveDrafts() throws IOException {
      OmniProject.atomicWrite(savePath("NPCFW_Creator.json"), OmniProject.json(project.root));
   }

   public static boolean suspended() {
      return editing || busy() || "ERROR".equals(status.optString("state")) && !imports.isEmpty();
   }

   public static boolean busy() {
      return waiting || !work.isEmpty() || !imports.isEmpty() || "CAPTURING".equals(status.optString("state"));
   }

   public static String home(String var0) {
      return homes.get(var0);
   }

   public static JSONObject command(String var0, JSONObject var1) {
      try {
         singleplayer();
         if (var0.equals("status")) {
            return new JSONObject(status.toString()).put("busy", busy()).put("editing", editing);
         } else if (var0.equals("edit")) {
            editing = var1.optBoolean("enabled");
            if (!editing) {
               clearPreview();
            }

            return ok();
         } else if (var0.equals("retry")) {
            if (imports.isEmpty()) {
               throw new IllegalStateException("NO_PENDING_IMPORT");
            } else if (!RemoteWorldAccess.available()) {
               throw new IllegalStateException("WORLD_ACCESS_UNAVAILABLE");
            } else {
               waiting = false;
               imports.peek().started = false;
               status = new JSONObject().put("state", "IMPORTING").put("done", 0).put("total", imports.size());
               return ok();
            }
         } else if (busy()) {
            throw new IllegalStateException("CREATOR_BUSY");
         } else {
            OmniProject var2 = project();
            if (var0.equals("list")) {
               JSONObject var80 = new JSONObject(var2.root.toString());
               var80.remove("dictionary");
               var80.remove("dictionaries");

               for (Object var89 : var80.getJSONArray("npcs")) {
                  ((JSONObject)var89).remove("data");
                  ((JSONObject)var89).remove("dictionary");
               }

               return var80.put("ok", true);
            } else if (var0.equals("objects")) {
               JSONArray var79 = var1.getJSONArray("position");
               JSONArray var83 = new JSONArray();
               IsoGridSquare var88 = IsoWorld.instance.currentCell.getGridSquare(var79.getInt(0), var79.getInt(1), var79.getInt(2));
               if (var88 == null) {
                  throw new IllegalStateException("SQUARE_NOT_LOADED");
               } else {
                  for (int var109 = 0; var109 < var88.getObjects().size(); var109++) {
                     IsoObject var125 = var88.getObjects().get(var109);
                     String var134 = var125.getSprite() == null ? "" : var125.getSprite().name;
                     int var139 = Math.max(1, var125.getContainerCount());

                     for (int var142 = 0; var142 < var139; var142++) {
                        ItemContainer var144 = var125.getContainerByIndex(var142);
                        var83.put(
                           new JSONObject()
                              .put("objectIndex", var109)
                              .put("containerIndex", var142)
                              .put("sprite", var134 == null ? "" : var134)
                              .put("containerType", var144 == null ? "" : var144.getType())
                              .put("name", var125.getName() == null ? var125.getObjectName() : var125.getName())
                        );
                     }
                  }

                  return ok().put("objects", var83);
               }
            } else if (var0.equals("get")) {
               return new JSONObject(var2.find(var1.getString("kind"), var1.getString("id")).toString()).put("ok", true);
            } else if (var0.equals("inventory")) {
               JSONObject var78 = var2.find("npcs", var1.getString("id"));
               if (var78.has("loadout")) {
                  return ok().put("items", var78.getJSONArray("loadout"));
               } else {
                  IsoNPC var82 = character(var78, false);

                  JSONObject var108;
                  try {
                     JSONArray var87 = new JSONArray();

                     for (InventoryItem var124 : var82.getInventory().getItems()) {
                        String var133 = var124 == var82.getPrimaryHandItem()
                           ? "PRIMARY"
                           : (var124 == var82.getSecondaryHandItem() ? "SECONDARY" : (var82.getWornItems().contains(var124) ? "WEAR" : "NONE"));
                        var87.put(
                           new JSONObject()
                              .put("type", var124.getFullType())
                              .put("count", 1)
                              .put("equip", var133)
                              .put("data", OmniWorldSnapshot.bytes(var1x -> var124.saveWithSize(var1x, false)))
                        );
                     }

                     var108 = ok().put("items", var87);
                  } finally {
                     var82.removeFromWorld();
                     var82.removeFromSquare();
                  }

                  return var108;
               }
            } else if (var0.equals("skills")) {
               IsoNPC var77 = preview(var1.getString("id"));
               if (var77 == null) {
                  throw new IOException("PREVIEW_UNAVAILABLE");
               } else {
                  JSONArray var81 = new JSONArray();

                  for (Perk var106 : PerkFactory.PerkList) {
                     if (var106.getParent() != null && var106.getParent() != Perks.None) {
                        var81.put(new JSONObject().put("id", var106.getId()).put("name", var106.getName()).put("level", var77.getPerkLevel(var106)));
                     }
                  }

                  return ok().put("skills", var81);
               }
            } else if (var0.equals("catalog")) {
               JSONArray var76 = new JSONArray();
               String var4 = var1.optString("query").toLowerCase(Locale.ROOT);
               int var85 = Math.max(0, var1.optInt("offset"));
               int var105 = 0;
               TreeSet var123 = new TreeSet();
               TreeSet var132 = new TreeSet();

               for (Item var141 : ScriptManager.instance.getAllItems()) {
                  if (!var141.getObsolete()) {
                     String var143 = var141.getFullName();
                     String var145 = var141.getDisplayName();
                     String var146 = var141.getDisplayCategory();
                     if (var145 == null) {
                        var145 = var143;
                     }

                     if (var146 == null) {
                        var146 = "Misc";
                     }

                     String var147 = OmniDependencies.normalize(var141.getModID());
                     if (var147.isEmpty() || var147.equals("pz-vanilla")) {
                        var147 = "Base";
                     }

                     var123.add(var146);
                     var132.add(var147);
                     if ((var1.optString("category").isEmpty() || var146.equals(var1.getString("category")))
                        && (var1.optString("mod").isEmpty() || var147.equals(var1.getString("mod")))
                        && (var143.toLowerCase(Locale.ROOT).contains(var4) || var145.toLowerCase(Locale.ROOT).contains(var4))
                        && var105++ >= var85
                        && var76.length() < 100) {
                        var76.put(new JSONObject().put("type", var143).put("name", var145).put("category", var146).put("mod", var147));
                     }
                  }
               }

               return ok().put("items", var76).put("total", var105).put("categories", new JSONArray(var123)).put("mods", new JSONArray(var132));
            } else if (Arrays.asList("claim", "removeClaim", "assign", "removeAssignment").contains(var0)
               && var2.find("factions", var1.getString("id")).has("baseData")) {
               throw new IllegalStateException("USE_FACTION_MANAGEMENT");
            } else {
               OmniProject var3 = new OmniProject(var2.root);

               try {
                  label1819:
                  switch (var0) {
                     case "newFaction":
                        String var104 = UUID.randomUUID().toString();
                        JSONObject var122 = new JSONObject()
                           .put("id", var104)
                           .put("name", OmniProject.name(var1.getString("name")))
                           .put("addon", OmniProject.addonName(var1.getString("name")))
                           .put("claims", new JSONArray())
                           .put("assignments", new JSONArray())
                           .put("relations", new JSONObject().put("PLAYER", "NEUTRAL"));
                        var2.put("factions", var122);
                        saveDrafts();
                        return ok().put("id", var104);
                     case "saveFaction":
                        JSONObject var103 = var2.find("factions", var1.getString("id"));
                        var103.put("name", OmniProject.name(var1.getString("name")));
                        if (var1.has("relations")) {
                           JSONObject var121 = var1.getJSONObject("relations");

                           for (String var137 : var121.keySet()) {
                              NPCFactionRelations.Relation.valueOf(var121.getString(var137));
                           }

                           var103.put("relations", var121);
                        }
                        break;
                     case "saveNpc":
                        JSONObject var102 = var2.find("npcs", var1.getString("id"));

                        for (String var140 : new String[]{
                           "name", "profile", "faction", "job", "age", "skills", "loadout", "direction", "health", "combatCourage", "combatDiscipline"
                        }) {
                           if (var1.has(var140)) {
                              var102.put(var140, var1.get(var140));
                           }
                        }

                        validateNpc(var102);
                        var102.put("deploymentChanged", var102.optBoolean("deployed"));
                        clearPreview();
                        break;
                     case "duplicate":
                        JSONObject var101 = new JSONObject(var2.find("npcs", var1.getString("id")).toString());
                        String var119 = UUID.randomUUID().toString();
                        var101.put("id", var119).put("name", var1.optString("name", var101.getString("name"))).put("deployed", false);
                        var101.remove("position");
                        var2.put("npcs", var101);
                        saveDrafts();
                        return ok().put("id", var119);
                     case "replaceAppearance":
                        JSONObject var100 = var2.find("npcs", var1.getString("id"));
                        JSONObject var118 = var2.find("npcs", var1.getString("source"));
                        var100.remove("dependencies");
                        NPCData var129 = decodeNpc(var100.getString("data"));
                        NPCData var135 = decodeNpc(var118.getString("data"));
                        var129.survivorDescData = var135.survivorDescData;
                        var129.humanVisualData = var135.humanVisualData;
                        var129.isFemale = var135.isFemale;
                        var100.put("data", encodeNpc(var129)).put("deploymentChanged", var100.optBoolean("deployed"));
                        normalizeCharacter(var100, var118);
                        var2.remove("npcs", var118.getString("id"));
                        clearPreview();
                        break;
                     case "bulk":
                        for (Object var117 : var1.getJSONArray("ids")) {
                           JSONObject var128 = var2.find("npcs", (String)var117);
                           if (var1.has("faction")) {
                              var128.put("faction", var1.getString("faction"));
                           }

                           if (var1.has("job")) {
                              var128.put("job", var1.getString("job"));
                           }

                           validateNpc(var128);
                           var128.put("deploymentChanged", var128.optBoolean("deployed"));
                        }
                        break;
                     case "editInventory":
                        JSONObject var98 = var2.find("npcs", var1.getString("id"));
                        IsoNPC var116 = character(var98, false);

                        try {
                           OmniLoadout.edit(var116, var1);
                           storeCharacter(var98, var116);
                        } finally {
                           var116.removeFromWorld();
                           var116.removeFromSquare();
                        }

                        clearPreview();
                        break;
                     case "preset":
                        JSONObject var97 = var2.find("npcs", var1.getString("id"));
                        IsoNPC var115 = character(var97, false);

                        try {
                           JSONObject var127 = new JSONObject()
                              .put("id", UUID.randomUUID().toString())
                              .put("name", OmniProject.name(var1.getString("name")))
                              .put("data", encodeNpc(var115.getNPCData()))
                              .put("dependencies", var97.optJSONArray("dependencies"))
                              .put("preciseDependencies", var97.optBoolean("preciseDependencies"));
                           attachDictionary(var127, OmniPortability.capture());
                           var2.put("presets", var127);
                           break;
                        } finally {
                           var115.removeFromWorld();
                           var115.removeFromSquare();
                        }
                     case "copyLoadout":
                     case "applyPreset":
                        JSONObject var96 = var2.find(
                           var0.equals("applyPreset") ? "presets" : "npcs", var1.getString(var0.equals("applyPreset") ? "preset" : "source")
                        );
                        JSONArray var114 = var1.optJSONArray("ids");
                        if (var114 == null) {
                           var114 = new JSONArray().put(var1.getString("id"));
                        }

                        JSONObject var126 = new JSONObject(var96.toString()).put("name", var96.optString("name", "Preset"));
                        if (!var96.has("data")) {
                           var126 = new JSONObject(var2.find("npcs", var114.getString(0)).toString());
                           var126.put("loadout", var96.getJSONArray("loadout")).put("dictionary", var2.root.getJSONObject("dictionary"));
                        }

                        IsoNPC var9 = character(var126, false);

                        try {
                           for (Object var11 : var114) {
                              JSONObject var12 = var2.find("npcs", (String)var11);
                              IsoNPC var13 = character(var12, false);

                              try {
                                 NPCData var14 = var13.getNPCData();
                                 OmniLoadout.copy(var9.getNPCData(), var14);
                                 var12.put("data", encodeNpc(var14)).put("deploymentChanged", var12.optBoolean("deployed"));
                                 attachDictionary(var12, OmniPortability.capture());
                                 var12.remove("loadout");
                                 IsoNPC var15 = character(var12, false);

                                 try {
                                    OmniLoadout.keepAppearance(var13, var15);
                                    storeCharacter(var12, var15);
                                 } finally {
                                    var15.removeFromWorld();
                                    var15.removeFromSquare();
                                 }
                              } finally {
                                 var13.removeFromWorld();
                                 var13.removeFromSquare();
                              }
                           }
                        } finally {
                           var9.removeFromWorld();
                           var9.removeFromSquare();
                        }

                        clearPreview();
                        break;
                     case "updateDeployment":
                        JSONObject var95 = var2.find("npcs", var1.getString("id"));
                        if (!var95.optBoolean("deployed")) {
                           throw new IllegalArgumentException("NPC_NOT_DEPLOYED");
                        }

                        deployDraft(var95);
                        var95.put("deploymentChanged", false);
                        break;
                     case "claim":
                        JSONArray var94 = var1.getJSONArray("bounds");
                        OmniProject.bounds(var94);
                        JSONObject var113 = var2.find("factions", var1.getString("id"));
                        var113.remove("dependencies");
                        var113.getJSONArray("claims").put(var94);
                        break;
                     case "removeClaim":
                        var2.find("factions", var1.getString("id")).getJSONArray("claims").remove(var1.getInt("index"));
                        break;
                     case "assign":
                        JSONObject var93 = var2.find("factions", var1.getString("id"));
                        JSONObject var112 = var1.getJSONObject("assignment");
                        validateAssignment(var93, var112);
                        var112.put("id", UUID.randomUUID().toString());
                        var93.getJSONArray("assignments").put(var112);
                        break;
                     case "removeAssignment":
                        JSONArray var92 = var2.find("factions", var1.getString("id")).getJSONArray("assignments");

                        for (int var111 = 0; var111 < var92.length(); var111++) {
                           if (var92.getJSONObject(var111).getString("id").equals(var1.getString("assignment"))) {
                              var92.remove(var111);
                              break label1819;
                           }
                        }
                        break;
                     case "deploy":
                        JSONObject var91 = var2.find("npcs", var1.getString("id"));
                        JSONArray var110 = var1.getJSONArray("position");
                        if (var110.length() != 3) {
                           throw new IllegalArgumentException("INVALID_POSITION");
                        }

                        JSONObject var8 = var2.find("factions", var91.getString("faction"));
                        if (!OmniProject.contains(var8.getJSONArray("claims"), var110.getDouble(0), var110.getDouble(1), var110.getDouble(2))) {
                           throw new IllegalArgumentException("NPC_OUTSIDE_CLAIM");
                        }

                        var91.put("position", var110).put("direction", var1.optInt("direction", 0)).put("deployed", true);
                        deployDraft(var91);
                        var91.put("deploymentChanged", false);
                        break;
                     case "undeploy":
                        JSONObject var90 = var2.find("npcs", var1.getString("id"));
                        var90.put("deployed", false);
                        String var7 = "OMNI_CREATOR/" + var90.getString("id");
                        NPCManager.getInstance().despawn(var7);
                        NPCManager.getInstance().removePersistentData(var7);
                        creatorBodies.remove(var7);
                        break;
                     case "deleteNpc":
                        clearPreview();
                        JSONObject var6 = var2.find("npcs", var1.getString("id"));
                        if (var6.optBoolean("deployed")) {
                           throw new IllegalStateException("UNDEPLOY_FIRST");
                        }

                        var2.remove("npcs", var6.getString("id"));
                        break;
                     case "validate":
                     case "export":
                        startCapture(var1.getString("id"), var0.equals("validate"));
                        return ok();
                     default:
                        throw new IllegalArgumentException("UNKNOWN_CREATOR_COMMAND: " + var0);
                  }

                  saveDrafts();
                  return ok();
               } catch (Exception var74) {
                  project = var3;
                  clearPreview();
                  throw var74;
               }
            }
         }
      } catch (Exception var75) {
         System.err.println("[OmniCreator] Command failed: " + var0);
         var75.printStackTrace();
         return new JSONObject().put("ok", false).put("error", var75.getMessage() == null ? var75.getClass().getSimpleName() : var75.getMessage());
      }
   }

   public static KahluaTable factionUI(NPCBootstrap var0, String var1, String var2, KahluaTable var3) {
      KahluaTable var4 = LuaManager.platform.newTable();

      try {
         singleplayer();
         if (!editing || busy()) {
            throw new IllegalStateException("CREATOR_NOT_EDITING");
         }

         OmniFactionEditor var5 = new OmniFactionEditor(project(), var1);
         Object var11 = var5.invoke(var0, var2, var3);
         if (var5.changed()) {
            OmniProject var7 = new OmniProject(project.root);

            try {
               var5.save(var2);
               saveDrafts();
               var5.updateDeployed();
            } catch (Exception var9) {
               project = var7;
               throw var9;
            }
         }

         var4.rawset("ok", true);
         var4.rawset("value", var11);
      } catch (Exception var10) {
         Throwable var6 = var10 instanceof InvocationTargetException ? var10.getCause() : var10;
         var4.rawset("ok", false);
         var4.rawset("error", var6.getMessage() == null ? var6.toString() : var6.getMessage());
      }

      return var4;
   }

   private static JSONObject ok() {
      return new JSONObject().put("ok", true);
   }

   private static void validateAssignment(JSONObject var0, JSONObject var1) {
      String var2 = var1.getString("kind");
      if (!Arrays.asList("BED", "STORAGE", "WATER", "FARM", "LUMBER", "GUARD", "ROUTE", "KITCHEN").contains(var2)) {
         throw new IllegalArgumentException("INVALID_FACILITY");
      } else {
         JSONArray var3 = var1.getJSONArray("position");
         if (var3.length() != 3 || !OmniProject.contains(var0.getJSONArray("claims"), var3.getDouble(0), var3.getDouble(1), var3.getDouble(2))) {
            throw new IllegalArgumentException("ASSIGNMENT_OUTSIDE_CLAIM");
         } else if (Arrays.asList("BED", "GUARD", "ROUTE").contains(var2) && var1.optString("npc").isEmpty()) {
            throw new IllegalArgumentException("MEMBER_REQUIRED");
         } else {
            if (var2.equals("ROUTE")) {
               ArrayList var4 = new ArrayList();

               for (Object var6 : var1.getJSONArray("route")) {
                  JSONArray var7 = (JSONArray)var6;
                  if (!OmniProject.contains(var0.getJSONArray("claims"), var7.getDouble(0), var7.getDouble(1), var7.getDouble(2))) {
                     throw new IllegalArgumentException("ROUTE_OUTSIDE_CLAIM");
                  }

                  var4.add(new GuardJobConfig.RouteTile(var7.getInt(0), var7.getInt(1), var7.getInt(2)));
               }

               new GuardJobConfig().setPatrolRoute(var4);
            }

            if (Arrays.asList("BED", "STORAGE", "WATER", "KITCHEN").contains(var2)) {
               IsoGridSquare var12 = IsoWorld.instance.currentCell.getGridSquare(var3.getInt(0), var3.getInt(1), var3.getInt(2));
               int var13 = var1.getInt("objectIndex");
               if (var12 == null || var13 < 0 || var13 >= var12.getObjects().size()) {
                  throw new IllegalArgumentException("MISSING_FACILITY_OBJECT");
               }

               IsoObject var14 = var12.getObjects().get(var13);
               if (!Objects.equals(var14.getSpriteName(), var1.optString("sprite"))) {
                  throw new IllegalArgumentException("FACILITY_OBJECT_CHANGED");
               }

               if (var2.equals("STORAGE")) {
                  if (var14.getContainerByIndex(var1.optInt("containerIndex")) == null) {
                     throw new IllegalArgumentException("CONTAINER_REQUIRED");
                  }

                  if (!Arrays.asList("ANY", "ONLY").contains(var1.optString("filterMode", "ANY"))) {
                     throw new IllegalArgumentException("INVALID_ITEM_FILTER");
                  }

                  var1.put("role", SafehouseManager.normalizeStorageRole(var1.optString("role", "GENERAL")));
               }

               if (var2.equals("BED")) {
                  SafehouseManager.BedInfo var15 = SafehouseManager.getInstance().inspectCreatorBed(var14);
                  if (!var15.validBed || var1.optInt("slot") < 0 || var1.optInt("slot") >= var15.capacity) {
                     throw new IllegalArgumentException("INVALID_BED_SLOT");
                  }

                  IsoGridSquare var8 = IsoWorld.instance.currentCell.getGridSquare(var15.x, var15.y, var15.z);
                  var1.put("bedKey", var15.key).put("position", new JSONArray(new int[]{var15.x, var15.y, var15.z}));
                  if (var8 != var12) {
                     for (int var9 = 0; var9 < var8.getObjects().size(); var9++) {
                        IsoObject var10 = var8.getObjects().get(var9);
                        SafehouseManager.BedInfo var11 = SafehouseManager.getInstance().inspectCreatorBed(var10);
                        if (var11.validBed && var11.key.equals(var15.key)) {
                           var1.put("objectIndex", var9).put("sprite", var10.getSpriteName());
                           break;
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static void validateNpc(JSONObject var0) throws IOException {
      OmniProject.name(var0.getString("name"));
      if (var0.has("combatCourage")) {
         CombatProfile.Courage.valueOf(var0.getString("combatCourage"));
      }

      if (var0.has("combatDiscipline")) {
         CombatProfile.Discipline.valueOf(var0.getString("combatDiscipline"));
      }

      if (var0.optString("profile").length() > 2000) {
         throw new IllegalArgumentException("PROFILE_TOO_LONG");
      } else {
         if (!var0.optString("faction").isEmpty()) {
            project().find("factions", var0.getString("faction"));
         }

         if (!Arrays.asList("NONE", "HAULER", "FARMER", "COOK", "GUARD", "LUMBERJACK").contains(var0.optString("job", "NONE"))) {
            throw new IllegalArgumentException("INVALID_JOB");
         } else if (var0.optInt("age", 25) < 18 || var0.optInt("age", 25) > 100) {
            throw new IllegalArgumentException("INVALID_AGE");
         } else if (var0.optInt("direction", 0) >= 0 && var0.optInt("direction", 0) <= 7) {
            double var1 = var0.optDouble("health", 1.0);
            if (Double.isFinite(var1) && !(var1 <= 0.0) && !(var1 > 1.0)) {
               JSONObject var3 = var0.optJSONObject("skills");
               if (var3 != null) {
                  for (String var5 : var3.keySet()) {
                     if (Perks.FromString(var5) == null || Perks.FromString(var5) == Perks.MAX || var3.getInt(var5) < 0 || var3.getInt(var5) > 10) {
                        throw new IllegalArgumentException("INVALID_SKILL: " + var5);
                     }
                  }
               }

               int var10 = 0;
               JSONArray var11 = var0.optJSONArray("loadout");
               if (var11 != null) {
                  for (int var6 = 0; var6 < var11.length(); var6++) {
                     JSONObject var7 = var11.getJSONObject(var6);
                     int var8 = var7.optInt("count", 1);
                     if (var8 < 1 || var8 > 1000 || ScriptManager.instance.FindItem(var7.getString("type")) == null) {
                        throw new IllegalArgumentException("INVALID_ITEM");
                     }

                     if (!Arrays.asList("NONE", "WEAR", "PRIMARY", "SECONDARY").contains(var7.optString("equip", "NONE"))) {
                        throw new IllegalArgumentException("INVALID_EQUIPMENT_SLOT");
                     }

                     int var9 = var7.optInt("bag", -1);
                     if (var9 < -1 || var9 >= var6) {
                        throw new IllegalArgumentException("INVALID_BAG");
                     }

                     if (var9 >= 0 && !(InventoryItemFactory.CreateItem(var11.getJSONObject(var9).getString("type")) instanceof InventoryContainer)) {
                        throw new IllegalArgumentException("INVALID_BAG");
                     }

                     if (var8 > 1 && !var7.optString("equip", "NONE").equals("NONE")) {
                        throw new IllegalArgumentException("EQUIP_ONE_ITEM");
                     }

                     var10 += var8;
                  }
               }

               if (var10 > 4096) {
                  throw new IllegalArgumentException("NPC_INVENTORY_TOO_LARGE");
               }
            } else {
               throw new IllegalArgumentException("INVALID_HEALTH");
            }
         } else {
            throw new IllegalArgumentException("INVALID_DIRECTION");
         }
      }
   }

   public static JSONObject createNpc(SurvivorDesc var0, KahluaTable var1) {
      IsoNPC var2 = null;

      JSONObject var4;
      try {
         if (busy()) {
            throw new IllegalStateException("CREATOR_BUSY");
         }

         project();
         var2 = NPCPlayerFactory.createFromDesc(var0, 0.0F, 0.0F, 0.0F);
         if (var2 == null) {
            throw new IOException("CHARACTER_CREATION_FAILED");
         }

         var2.removeFromWorld();
         var2.removeFromSquare();
         IsoWorld.instance.currentCell.getObjectList().remove(var2);
         NPCData var3 = new NPCData(var0.getForename() + " " + var0.getSurname(), var0.isFemale());
         var3.outfit = "CUSTOM";
         var2.bindData(var3);
         ArrayList var12 = new ArrayList();

         for (int var5 = 1; var1 != null && var1.rawget(var5) != null; var5++) {
            CharacterTrait var6 = NPCTraitCompatibility.resolve(var1.rawget(var5).toString());
            if (var6 == null) {
               throw new IOException("UNKNOWN_TRAIT: " + var1.rawget(var5));
            }

            var12.add(var6);
         }

         var2.applyTraits(var12);
         var2.applyProfessionRecipes();
         var2.applyCharacterTraitsRecipes();
         NPCTraitCompatibility.recordApplied(var2, var3, var12);
         snapshotCharacter(var2);
         JSONObject var13 = new JSONObject()
            .put("id", var3.npcId)
            .put("name", var3.displayName)
            .put("age", 25)
            .put("profile", "")
            .put("job", "NONE")
            .put("faction", "")
            .put("deployed", false)
            .put("health", 1)
            .put("skills", new JSONObject())
            .put("data", encodeNpc(var3));
         storeCharacter(var13, var2);
         if (!project.root.has("dictionary")) {
            project.root.put("dictionary", OmniPortability.capture());
         }

         project.put("npcs", var13);
         saveDrafts();
         return ok().put("id", var3.npcId);
      } catch (Exception var10) {
         var4 = new JSONObject().put("ok", false).put("error", var10.toString());
      } finally {
         if (var2 != null) {
            var2.removeFromWorld();
            var2.removeFromSquare();
         }
      }

      return var4;
   }

   public static IsoNPC preview(String var0) {
      try {
         if (preview != null && var0.equals(previewId)) {
            return preview;
         } else {
            clearPreview();
            JSONObject var1 = project().find("npcs", var0);
            preview = character(var1, false);
            previewId = var0;
            if (var1.has("loadout")) {
               storeCharacter(var1, preview);
               saveDrafts();
            }

            return preview;
         }
      } catch (Exception var2) {
         status.put("detail", var2.toString());
         return null;
      }
   }

   private static IsoNPC character(JSONObject var0, boolean var1) throws IOException {
      if (var0.optBoolean("preciseDependencies")) {
         OmniProject.requireDependencies(var0.optJSONArray("dependencies"), new JSONArray(ZomboidFileSystem.instance.getModIDs()));
      }

      NPCData var2 = decodeNpc(var0.getString("data"));
      JSONObject var3 = dictionaryFor(var0);

      IsoNPC var4;
      try (OmniPortability var5 = new OmniPortability(var3, 0.0)) {
         var4 = NPCManager.getInstance().createCreatorPreview(var2);
      }

      try {
         var4.setUsername(var0.getString("name"));
         String[] var23 = var0.getString("name").split(" ", 2);
         if (var4.getDescriptor() != null) {
            var4.getDescriptor().setForename(var23[0]);
            var4.getDescriptor().setSurname(var23.length > 1 ? var23[1] : "");
         }

         var2.displayName = var0.getString("name");
         var2.characterProfile = var0.optString("profile");
         var2.age = var0.optInt("age", 25);
         var2.combatCourage = CombatProfile.courage(var0.optString("combatCourage", var2.combatCourage)).name();
         var2.combatDiscipline = CombatProfile.discipline(var0.optString("combatDiscipline", var2.combatDiscipline)).name();
         var4.setHealth((float)var0.optDouble("health", var2.health));
         JSONObject var6 = var0.optJSONObject("skills");
         if (var6 != null) {
            for (String var8 : var6.keySet()) {
               var4.setPerkLevelDebug(Perks.FromString(var8), var6.getInt(var8));
            }
         }

         JSONArray var24 = var0.optJSONArray("loadout");
         if (var24 != null) {
            var4.getWornItems().clear();
            var4.setPrimaryHandItem(null);
            var4.setSecondaryHandItem(null);
            var4.getInventory().clear();
            ArrayList var25 = new ArrayList();

            for (Object var10 : var24) {
               JSONObject var11 = (JSONObject)var10;

               for (int var12 = 0; var12 < var11.optInt("count", 1); var12++) {
                  InventoryItem var13;
                  if (var11.has("data")) {
                     try (OmniPortability var14 = new OmniPortability(var3, 0.0)) {
                        var13 = InventoryItem.loadItem(OmniWorldSnapshot.buffer(var11.getString("data")), IsoWorld.getWorldVersion());
                     }
                  } else {
                     var13 = InventoryItemFactory.CreateItem(var11.getString("type"));
                  }

                  if (var13 == null) {
                     throw new IOException("MISSING_ITEM: " + var11.getString("type"));
                  }

                  ItemContainer var28 = var4.getInventory();
                  int var15 = var11.optInt("bag", -1);
                  if (var15 >= 0) {
                     if (var15 >= var25.size() || !(var25.get(var15) instanceof InventoryContainer)) {
                        throw new IOException("INVALID_BAG");
                     }

                     var28 = ((InventoryContainer)var25.get(var15)).getInventory();
                  }

                  freshItemIds(var13);
                  var28.AddItem(var13);
                  if (var12 == 0) {
                     var25.add(var13);
                  }

                  String var16 = var11.optString("equip", "NONE");
                  switch (var16) {
                     case "PRIMARY":
                        var4.setPrimaryHandItem(var13);
                        break;
                     case "SECONDARY":
                        var4.setSecondaryHandItem(var13);
                        break;
                     case "WEAR":
                        if (OmniLoadout.wearLocation(var13) == null) {
                           throw new IOException("ITEM_CANNOT_BE_WORN: " + var13.getFullType());
                        }

                        var4.setWornItem(OmniLoadout.wearLocation(var13), var13);
                  }
               }
            }
         }

         if (var1) {
            for (InventoryItem var27 : var4.getInventory().getItems()) {
               freshItemIds(var27);
            }
         }

         var4.setDir(IsoDirections.fromIndex(var0.optInt("direction", 0)));
         var4.getModData().rawset("NPCFW_CreatorFacing", (double)var4.getDir().ordinal());
         snapshotCharacter(var4);
         return var4;
      } catch (Exception var22) {
         var4.removeFromWorld();
         var4.removeFromSquare();
         throw var22;
      }
   }

   private static JSONObject dictionaryFor(JSONObject var0) throws IOException {
      JSONObject var1 = var0.optJSONObject("dictionary");
      if (var1 != null) {
         return var1;
      } else {
         return var0.has("dictionaryRef")
            ? project().root.getJSONObject("dictionaries").getJSONObject(var0.getString("dictionaryRef"))
            : project().root.getJSONObject("dictionary");
      }
   }

   private static void attachDictionary(JSONObject var0, JSONObject var1) throws IOException {
      String var2 = OmniProject.digest(OmniProject.json(var1));
      JSONObject var3 = project().root.optJSONObject("dictionaries");
      if (var3 == null) {
         var3 = new JSONObject();
         project().root.put("dictionaries", var3);
      }

      var3.put(var2, var1);
      var0.put("dictionaryRef", var2);
      var0.remove("dictionary");
   }

   private static void normalizeCharacter(JSONObject var0, JSONObject var1) throws IOException {
      IsoNPC var2 = character(var0, false);

      try {
         IsoNPC var3 = character(var1, false);

         try {
            OmniLoadout.keepAppearance(var3, var2);
            var2.getModData().rawset("SPNCharCustom", var3.getModData().rawget("SPNCharCustom"));
            storeCharacter(var0, var2);
         } finally {
            var3.removeFromWorld();
            var3.removeFromSquare();
         }
      } finally {
         var2.removeFromWorld();
         var2.removeFromSquare();
      }
   }

   private static void snapshotCharacter(IsoNPC var0) throws IOException {
      NPCManager.getInstance().snapshotPersistentBody(var0);
      NPCData var1 = var0.getNPCData();
      if (var1.inventoryData == null || var1.humanVisualData == null || var1.survivorDescData == null || var1.xpData == null) {
         throw new IOException("INCOMPLETE_CHARACTER_SNAPSHOT: " + var1.displayName);
      }
   }

   private static void storeCharacter(JSONObject var0, IsoNPC var1) throws IOException {
      try (OmniDependencies var2 = new OmniDependencies().activate()) {
         snapshotCharacter(var1);
         var0.put("dependencies", var2.required()).put("preciseDependencies", true);
      }

      var0.put("data", encodeNpc(var1.getNPCData()))
         .put("deploymentChanged", var0.optBoolean("deployed"))
         .put("combatCourage", var1.getNPCData().combatCourage)
         .put("combatDiscipline", var1.getNPCData().combatDiscipline);
      attachDictionary(var0, OmniPortability.capture());
      var0.remove("loadout");
   }

   private static void freshItemIds(InventoryItem var0) {
      var0.setID(Rand.Next(2146250223) + 1233423);
      if (var0 instanceof InventoryContainer) {
         for (InventoryItem var2 : ((InventoryContainer)var0).getInventory().getItems()) {
            freshItemIds(var2);
         }
      }

      if (var0 instanceof HandWeapon) {
         for (WeaponPart var4 : ((HandWeapon)var0).getAllWeaponParts()) {
            freshItemIds(var4);
         }
      }
   }

   private static void deployDraft(JSONObject var0) throws IOException {
      if (!var0.optString("faction").isEmpty()
         && OmniProject.contains(
            project().find("factions", var0.getString("faction")).getJSONArray("claims"),
            var0.getJSONArray("position").getDouble(0),
            var0.getJSONArray("position").getDouble(1),
            var0.getJSONArray("position").getDouble(2)
         )) {
         IsoNPC var1 = character(var0, true);

         try {
            NPCData var2 = var1.getNPCData();
            String var3 = "OMNI_CREATOR/" + var0.getString("id");
            var2.npcId = var3;
            var2.factionId = factionIdentity(var0.getString("faction"));
            var2.classification = "INDEPENDENT";
            var2.assignment = "WORLD";
            var2.safehouseJob = var0.optString("job", "NONE");
            JSONArray var4 = var0.getJSONArray("position");
            var2.setPosition(var4.getFloat(0), var4.getFloat(1), var4.getFloat(2));
            NPCManager var5 = NPCManager.getInstance();
            if (var5.getNPCData(var3) != null) {
               var5.despawn(var3);
               var5.removePersistentData(var3);
            }

            var5.registerPersistentData(var2);
            creatorBodies.add(var3);
            var5.phaseIn(var3);
            IsoNPC var6 = var5.getNPC(var3);
            if (var6 != null) {
               var6.setDir(IsoDirections.fromIndex(var0.optInt("direction", 0)));
            }
         } finally {
            var1.removeFromWorld();
            var1.removeFromSquare();
         }
      } else {
         throw new IOException("NPC_OUTSIDE_CLAIM");
      }
   }

   private static void clearPreview() {
      if (preview != null) {
         preview.removeFromWorld();
         preview.removeFromSquare();
         preview = null;
         previewId = null;
      }
   }

   static String encodeNpc(NPCData var0) throws IOException {
      ByteArrayOutputStream var1 = new ByteArrayOutputStream();

      try (DataOutputStream var2 = new DataOutputStream(var1)) {
         var0.save(var2);
      }

      return "v" + NPCData.CURRENT_VERSION + ":" + Base64.getEncoder().encodeToString(var1.toByteArray());
   }

   static NPCData decodeNpc(String var0) throws IOException {
      int var1 = 24;
      if (var0.startsWith("v") && var0.indexOf(58) > 1) {
         int var2 = var0.indexOf(58);

         try {
            var1 = Integer.parseInt(var0.substring(1, var2));
         } catch (NumberFormatException var6) {
            throw new IOException("Invalid NPC record version", var6);
         }

         if (var1 < 24 || var1 > NPCData.CURRENT_VERSION) {
            throw new IOException("Unsupported NPC record version: " + var1);
         }

         var0 = var0.substring(var2 + 1);
      }

      NPCData var4;
      try (DataInputStream var8 = new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(var0)))) {
         NPCData var3 = NPCData.load(var8, var1);
         if (var8.available() != 0) {
            throw new IOException("Invalid character record");
         }

         var4 = var3;
      }

      return var4;
   }

   private static void startCapture(String var0, boolean var1) throws IOException {
      exportDependencies = new OmniDependencies();

      try (OmniDependencies var2 = exportDependencies.activate()) {
         captureFaction(var0, var1);
      }
   }

   private static void captureFaction(String var0, boolean var1) throws IOException {
      List var2 = project().validate(var0);
      if (!var2.isEmpty()) {
         throw new IllegalArgumentException(String.join("\n", var2));
      } else if (!RemoteWorldAccess.available()) {
         throw new IllegalStateException("WORLD_ACCESS_UNAVAILABLE");
      } else if (Boolean.getBoolean("npcfw.creator.itemPatch") && Boolean.getBoolean("npcfw.creator.objectPatch")) {
         exportProject = project.factionProject(var0);
         exportProject.find("factions", var0).remove("dependencies");
         exportFaction = var0;
         validateOnly = var1;
         capture = new LinkedHashMap<>();
         JSONObject var3 = exportProject.find("factions", var0);
         var3.put("addon", OmniProject.addonName(var3.getString("name")));
         new JSONArray(ZomboidFileSystem.instance.getModIDs());
         JSONObject var5 = OmniPortability.capture();

         for (Object var7 : exportProject.root.getJSONArray("npcs")) {
            JSONObject var8 = (JSONObject)var7;
            if (var8.optBoolean("deploymentChanged")) {
               throw new IOException("UPDATE_DEPLOYED_DRAFT: " + var8.getString("name"));
            }

            IsoNPC var9 = NPCManager.getInstance().getNPC("OMNI_CREATOR/" + var8.getString("id"));
            if (var9 != null) {
               snapshotCharacter(var9);
            }

            NPCData var10 = NPCManager.getInstance().getNPCData("OMNI_CREATOR/" + var8.getString("id"));
            if (var10 == null || var10.isDead) {
               throw new IOException("DEPLOYED_NPC_MISSING: " + var8.getString("name"));
            }

            NPCData var11 = decodeNpc(var8.getString("data"));
            var10.safehouseJob = var8.optString("job", "NONE");
            var10.safehouseJobEnabled = var11.safehouseJobEnabled;
            var10.haulerLootGround = var11.haulerLootGround;
            var10.guardJobConfig = var11.guardJobConfig;
            var8.put("data", encodeNpc(var10))
               .put("dictionary", var5)
               .put("position", new JSONArray(new double[]{var10.posX, var10.posY, var10.posZ}))
               .put("health", var10.health)
               .put("skills", new JSONObject());
            var8.remove("loadout");
            if (var9 != null) {
               var8.put("direction", var9.getDir().ordinal());
            }

            IsoNPC var12 = character(var8, false);

            try {
               JSONArray var13 = new JSONArray();
               OmniWorldSnapshot.inventoryContents(var12.getInventory(), var13);
               var8.put("contents", var13);
               NPCData var14 = var12.getNPCData();
               var14.vehicleX = var10.vehicleX;
               var14.vehicleY = var10.vehicleY;
               var14.vehicleSeat = var10.vehicleSeat;
               var14.vehicleRunning = var10.vehicleRunning;
               var8.put("data", encodeNpc(var14));
               var8.remove("loadout");
               var8.remove("dictionary");
               var8.remove("dictionaryRef");
               var8.remove("dependencies");
            } finally {
               var12.removeFromWorld();
               var12.removeFromSquare();
            }
         }

         var2 = exportProject.validate(var0);
         if (!var2.isEmpty()) {
            throw new IOException(String.join("\n", var2));
         } else {
            JSONArray var19 = exportProject.find("factions", var0).getJSONArray("claims");
            List<int[]> var20 = OmniWorldSnapshot.chunks(var19);
            manifest = new JSONObject()
               .put("worldVersion", IsoWorld.getWorldVersion())
               .put("gameVersion", Core.getInstance().getVersionNumber())
               .put("id", exportProject.find("factions", var0).getString("addon"))
               .put("faction", var0)
               .put("map", IsoWorld.instance.getMap())
               .put("hours", GameTime.getInstance().getWorldAgeHours())
               .put("calendar", GameTime.getInstance().getCalender().getTimeInMillis())
               .put("farmingHours", OmniWorldSnapshot.farmingHours())
               .put("claims", var19)
               .put("dependencies", exportDependencies.required())
               .put("dependencyReasons", exportDependencies.reasons())
               .put("zones", OmniWorldSnapshot.captureZones(var19));
            capture.put("project.json", OmniProject.json(exportProject.root));
            capture.put("dictionary.json", OmniProject.json(var5));
            captureBytes = capture.values().stream().mapToLong(var0x -> var0x.length).sum();
            status = new JSONObject()
               .put("dependencies", manifest.getJSONArray("dependencies"))
               .put("state", "CAPTURING")
               .put("done", 0)
               .put("total", var20.size())
               .put("objects", 0)
               .put("items", 0)
               .put("vehicles", 0)
               .put("animals", 0)
               .put("bodies", 0);

            for (Object var23 : exportProject.root.getJSONArray("npcs")) {
               status.put("items", status.getInt("items") + ((JSONObject)var23).getJSONArray("contents").length());
            }

            for (int[] var24 : var20) {
               work.add(() -> queueCapture(var24[0], var24[1], var19));
            }
         }
      } else {
         throw new IllegalStateException("CREATOR_CODECS_UNAVAILABLE");
      }
   }

   private static void queueCapture(int var0, int var1, JSONArray var2) {
      waiting = true;
      byte var3 = 8;
      if (!RemoteWorldAccess.submit(
         var0 * var3 + 0.5F,
         var1 * var3 + 0.5F,
         () -> {
            JSONObject var4;
            try (OmniDependencies var5 = exportDependencies.activate()) {
               var4 = OmniWorldSnapshot.capture(var0, var1, var2);
            }

            manifest.put("dependencies", exportDependencies.required()).put("dependencyReasons", exportDependencies.reasons());
            status.put("dependencies", manifest.getJSONArray("dependencies"));

            for (Object var6 : exportProject.find("factions", exportFaction).getJSONArray("assignments")) {
               JSONObject var7 = (JSONObject)var6;
               JSONArray var8 = var7.getJSONArray("position");
               if (Math.floorDiv(var8.getInt(0), var3) == var0 && Math.floorDiv(var8.getInt(1), var3) == var1) {
                  validateAssignment(exportProject.find("factions", exportFaction), var7);
               }
            }

            byte[] var14 = OmniProject.json(var4);
            captureBytes += var14.length;
            if (captureBytes > 536870912L) {
               throw new IOException("ARCHIVE_TOO_LARGE");
            } else {
               capture.put("chunks/" + var0 + "_" + var1 + ".json", var14);
               status.put("vehicles", status.getInt("vehicles") + var4.getJSONArray("vehicles").length())
                  .put("animals", status.getInt("animals") + var4.getJSONArray("animals").length() + var4.getInt("embeddedAnimals"));

               for (Object var17 : var4.getJSONArray("vehicles")) {
                  status.put("items", status.getInt("items") + ((JSONObject)var17).getJSONArray("contents").length());
               }

               for (Object var18 : var4.getJSONArray("tiles")) {
                  JSONObject var19 = (JSONObject)var18;
                  status.put("objects", status.getInt("objects") + var19.optInt("objects"));
                  status.put("bodies", status.getInt("bodies") + var19.optInt("bodies"));
                  if (var19.has("contents")) {
                     for (Object var10 : var19.getJSONArray("contents")) {
                        status.put("items", status.getInt("items") + ((JSONObject)var10).getJSONArray("items").length());
                     }
                  }
               }
            }
         },
         var0x -> {
            waiting = false;
            if (!var0x.isEmpty()) {
               fail(var0x);
            } else {
               status.put("done", status.getInt("done") + 1);
            }
         }
      )) {
         waiting = false;
         fail("WORLD_ACCESS_UNAVAILABLE");
      }
   }

   public static void tick() {
      if (busy() && !"ERROR".equals(status.optString("state"))) {
         try {
            IsoWorld.instance.currentCell.chunkMap[0].processAllLoadGridSquare();
            WorldStreamer.instance.updateMain();
            RemoteWorldAccess.tick();
            if (waiting || "ERROR".equals(status.optString("state"))) {
               return;
            }

            if (!work.isEmpty()) {
               work.remove().run();
               return;
            }

            if (!imports.isEmpty()) {
               tickImport(imports.peek());
               return;
            }

            if ("CAPTURING".equals(status.optString("state"))) {
               finishCapture();
            }
         } catch (Exception var1) {
            var1.printStackTrace();
            fail(var1.toString());
         }
      }
   }

   private static void finishCapture() throws IOException {
      OmniProject.validateCoverage(manifest, exportProject, capture, 8);
      if (validateOnly) {
         status.put("state", "VALIDATED");
         capture = null;
      } else {
         JSONObject var0 = exportProject.find("factions", exportFaction);
         String var1 = OmniProject.id(var0.getString("addon"));
         Path var2 = Paths.get(ZomboidFileSystem.instance.getCacheDir(), "mods", var1).toAbsolutePath().normalize();
         if (Files.exists(var2)) {
            Path var3 = var2.resolve("42/media/npcfw/creator/" + var1 + ".omni");
            if (!Files.exists(var3)) {
               throw new IOException("EXPORT_DESTINATION_IN_USE: " + var2);
            }

            JSONObject var4 = json(OmniProject.readArchive(var3), "manifest.json");
            if (!var1.equals(var4.getString("id")) || !exportFaction.equals(var4.getString("faction"))) {
               throw new IOException("EXPORT_DESTINATION_IN_USE: " + var2);
            }
         }

         Path var12 = Paths.get(ZomboidFileSystem.instance.getCacheDir(), "NPCFWCreatorExports", var1);
         Path var13 = var12.resolve("42");
         Files.createDirectories(var13.resolve("media/lua/shared"));
         Files.createDirectories(var12.resolve("common"));
         Path var5 = var13.resolve("media/npcfw/creator/" + var1 + ".omni");
         OmniProject.archive(var5, manifest, capture);
         String var6 = OmniProject.modInfo(var0.getString("name"), var1, manifest.getJSONArray("dependencies"));

         for (Path var8 : Arrays.asList(var12, var12.resolve("common"), var13)) {
            Files.writeString(var8.resolve("mod.info"), var6, StandardCharsets.UTF_8);
         }

         Files.writeString(
            var13.resolve("media/lua/shared/" + var1 + ".lua"),
            "require \"NPCFW_CreatorRegistry\"\nNPCFW_CreatorRegistry.register(\"" + var1 + "\")\n",
            StandardCharsets.UTF_8
         );
         OmniProject.readArchive(var5);
         if (Files.exists(var2)) {
            Path var14 = Paths.get(
               ZomboidFileSystem.instance.getCacheDir(),
               "NPCFWCreatorBackups",
               var1 + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"))
            );
            OmniProject.copyExport(var2, var14);

            try {
               OmniProject.copyExport(var12, var2);
            } catch (IOException var11) {
               try {
                  OmniProject.copyExport(var14, var2);
               } catch (IOException var10) {
                  var11.addSuppressed(var10);
               }

               throw var11;
            }
         } else {
            OmniProject.copyExport(var12, var2);
         }

         project.find("factions", exportFaction).put("addon", var1);
         saveDrafts();
         status.put("state", "EXPORTED").put("path", var2.toString());
         capture = null;
      }
   }

   public static void load() {
      try {
         installed = Files.exists(savePath("NPCFW_CreatorInstalled.json"))
            ? readJson(savePath("NPCFW_CreatorInstalled.json"))
            : new JSONObject()
               .put("imports", new JSONObject())
               .put("homes", new JSONObject())
               .put("bases", new JSONArray())
               .put("baseIds", new JSONArray())
               .put("relations", new JSONObject());
         if (!installed.has("baseIds")) {
            installed.put("baseIds", new JSONArray());
         }

         if (!installed.has("definitions")) {
            installed.put("definitions", new JSONObject());
         }

         homes.clear();
         JSONObject var0 = installed.getJSONObject("homes");

         for (String var2 : var0.keySet()) {
            homes.put(var2, var0.getString(var2));
         }

         for (Object var11 : installed.getJSONArray("bases")) {
            try (DataInputStream var3 = new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode((String)var11)))) {
               FactionBase var4 = FactionBase.load(var3, 19);
               if (SafehouseManager.getInstance().getBase(var4.baseId) == null) {
                  SafehouseManager.getInstance().registerFactionBase(var4);
               }
            }
         }

         JSONObject var10 = installed.getJSONObject("relations");

         for (String var13 : var10.keySet()) {
            String[] var14 = var13.split("\u0000", -1);
            if (var14.length == 2) {
               NPCFactionRelations.setRelation(var14[0], var14[1], NPCFactionRelations.Relation.valueOf(var10.getString(var13)), false);
            }
         }
      } catch (Exception var8) {
         fail(var8.toString());
         throw new IllegalStateException("Creator settlement state could not be loaded", var8);
      }
   }

   public static void save() {
      if (installed.has("imports")) {
         try {
            JSONArray var0 = new JSONArray();
            TreeSet<String> var1 = new TreeSet<>(homes.values());

            for (Object var3 : installed.getJSONArray("baseIds")) {
               var1.add((String)var3);
            }

            for (String var14 : var1) {
               FactionBase var4 = SafehouseManager.getInstance().getBase(var14);
               if (var4 != null) {
                  ByteArrayOutputStream var5 = new ByteArrayOutputStream();

                  try (DataOutputStream var6 = new DataOutputStream(var5)) {
                     var4.save(var6);
                  }

                  var0.put(Base64.getEncoder().encodeToString(var5.toByteArray()));
               }
            }

            installed.put("bases", var0).put("homes", new JSONObject(homes));
            JSONObject var13 = new JSONObject();

            for (Entry var16 : NPCFactionRelations.snapshotRelations().entrySet()) {
               if (((String)var16.getKey()).contains("OMNI_")) {
                  var13.put((String)var16.getKey(), ((NPCFactionRelations.Relation)var16.getValue()).name());
               }
            }

            installed.put("relations", var13);
            OmniProject.atomicWrite(savePath("NPCFW_CreatorInstalled.json"), OmniProject.json(installed));
         } catch (IOException var11) {
            throw new IllegalStateException("Creator settlement save failed", var11);
         }
      }
   }

   public static JSONObject beginImports(boolean var0, JSONArray var1) {
      try {
         singleplayer();
         if (imports.isEmpty() && !busy()) {
            ArrayList<OmniCreator.ImportJob> var2 = new ArrayList();
            JSONArray var3 = new JSONArray();
            HashSet var4 = new HashSet();

            for (String var6 : installed.getJSONObject("imports").keySet()) {
               JSONObject var7 = installed.getJSONObject("imports").getJSONObject(var6);
               if (var7.optBoolean("complete") && var7.has("claims")) {
                  for (Object var9 : var7.getJSONArray("claims")) {
                     var3.put(var9);
                  }
               }
            }

            for (Object var18 : var1) {
               String var20 = OmniProject.id((String)var18);
               if (var4.add(var20)) {
                  JSONObject var21 = installed.getJSONObject("imports").optJSONObject(var20);
                  if (var21 == null || !var21.optBoolean("complete")) {
                     if (!var0 && var21 == null) {
                        throw new IOException("NEW_WORLD_REQUIRED: " + var20);
                     }

                     String var22 = ZomboidFileSystem.instance.getModDir(var20);
                     if (var22 == null) {
                        throw new IOException("MISSING_ADDON: " + var20);
                     }

                     Path var10 = Paths.get(var22, "42", "media", "npcfw", "creator", var20 + ".omni");
                     if (!Files.exists(var10)) {
                        var10 = Paths.get(var22, "media", "npcfw", "creator", var20 + ".omni");
                     }

                     OmniCreator.ImportJob var11 = new OmniCreator.ImportJob();
                     var11.id = var20;
                     var11.entries = OmniProject.readArchive(var10);
                     var11.manifest = json(var11.entries, "manifest.json");
                     var11.hash = OmniProject.digest(var11.entries.get("manifest.json"));
                     if (!var20.equals(var11.manifest.getString("id"))) {
                        throw new IOException("ADDON_ID_MISMATCH");
                     }

                     if (var11.manifest.getInt("worldVersion") != IsoWorld.getWorldVersion()
                        || !var11.manifest.getString("gameVersion").equals(Core.getInstance().getVersionNumber())) {
                        throw new IOException("GAME_VERSION_MISMATCH: " + var20);
                     }

                     if (!var11.manifest.getString("map").equals(IsoWorld.instance.getMap())) {
                        throw new IOException("MAP_MISMATCH: " + var20);
                     }

                     OmniProject.requireDependencies(var11.manifest.getJSONArray("dependencies"), new JSONArray(ZomboidFileSystem.instance.getModIDs()));
                     JSONArray var12 = var11.manifest.getJSONArray("claims");

                     for (Object var14 : var12) {
                        OmniProject.bounds((JSONArray)var14);
                     }

                     if (OmniProject.overlaps(var3, var12)) {
                        throw new IOException("OVERLAPPING_ADDON_CLAIMS: " + var20);
                     }

                     for (Object var25 : var12) {
                        var3.put(var25);
                     }

                     var11.project = new OmniProject(json(var11.entries, "project.json"));
                     List var24 = var11.project.validate(var11.manifest.getString("faction"));
                     if (!var24.isEmpty()) {
                        throw new IOException(String.join("\n", var24));
                     }

                     OmniProject.validateCoverage(var11.manifest, var11.project, var11.entries, 8);
                     OmniPortability.validate(json(var11.entries, "dictionary.json"));
                     if (var21 != null && !var11.hash.equals(var21.getString("hash"))) {
                        throw new IOException("PENDING_ADDON_CHANGED: " + var20);
                     }

                     var11.journal = var21 != null
                        ? var21
                        : new JSONObject().put("complete", false).put("hash", var11.hash).put("identities", new JSONObject());
                     var11.journal.put("claims", var12);
                     var11.world = new OmniWorldSnapshot(
                        var11.journal.getJSONObject("identities"),
                        var11.manifest.getDouble("hours"),
                        var11.manifest.getLong("calendar"),
                        var11.manifest.getDouble("farmingHours"),
                        var11.manifest.getInt("worldVersion")
                     );
                     var2.add(var11);
                  }
               }
            }

            if (var2.isEmpty()) {
               return ok();
            } else if (RemoteWorldAccess.available() && Boolean.getBoolean("npcfw.creator.itemPatch") && Boolean.getBoolean("npcfw.creator.objectPatch")) {
               for (OmniCreator.ImportJob var19 : var2) {
                  installed.getJSONObject("imports").put(var19.id, var19.journal);
               }

               save();
               imports.addAll(var2);
               status = new JSONObject().put("state", "IMPORTING").put("done", 0).put("total", var2.size());
               return ok();
            } else {
               throw new IOException("CREATOR_CODECS_UNAVAILABLE");
            }
         } else {
            throw new IllegalStateException("CREATOR_BUSY");
         }
      } catch (Exception var15) {
         fail(var15.toString());
         return new JSONObject().put("ok", false).put("error", var15.toString());
      }
   }

   private static JSONObject json(Map<String, byte[]> var0, String var1) throws IOException {
      byte[] var2 = (byte[])var0.get(var1);
      if (var2 == null) {
         throw new IOException("MISSING_ARCHIVE_RECORD: " + var1);
      } else {
         return new JSONObject(new String(var2, StandardCharsets.UTF_8));
      }
   }

   private static void tickImport(OmniCreator.ImportJob var0) throws IOException {
      if (!var0.started) {
         var0.chunks.clear();
         var0.links.clear();

         for (String var2 : var0.entries.keySet()) {
            if (var2.startsWith("chunks/")) {
               var0.chunks.add(var2);

               for (Object var4 : json(var0.entries, var2).getJSONArray("vehicles")) {
                  if (((JSONObject)var4).has("towing")) {
                     var0.links.add((JSONObject)var4);
                  }
               }
            }
         }

         var0.world = new OmniWorldSnapshot(
            var0.journal.getJSONObject("identities"),
            var0.manifest.getDouble("hours"),
            var0.manifest.getLong("calendar"),
            var0.manifest.getDouble("farmingHours"),
            var0.manifest.getInt("worldVersion")
         );
         var0.world.restoreZones(var0.manifest.getJSONArray("zones"), var0.manifest.getJSONArray("claims"));
         var0.started = true;
      }

      if (!var0.chunks.isEmpty()) {
         JSONObject var6 = json(var0.entries, var0.chunks.remove());
         waiting = true;
         byte var7 = 8;
         if (!RemoteWorldAccess.submit(
            var6.getInt("cx") * var7 + 0.5F,
            var6.getInt("cy") * var7 + 0.5F,
            () -> var0.world.restore(var6, json(var0.entries, "dictionary.json"), var0.manifest.getJSONArray("claims"), var0.id),
            var0x -> {
               waiting = false;
               if (!var0x.isEmpty()) {
                  fail(var0x);
               } else {
                  save();
               }
            }
         )) {
            waiting = false;
            throw new IOException("WORLD_ACCESS_UNAVAILABLE");
         }
      } else if (!var0.links.isEmpty()) {
         JSONObject var5 = var0.links.remove();
         waiting = true;
         if (!RemoteWorldAccess.submit(var5.getFloat("x"), var5.getFloat("y"), () -> OmniWorldSnapshot.linkVehicles(var5, var0.id), var0x -> {
            waiting = false;
            if (!var0x.isEmpty()) {
               fail(var0x);
            }
         })) {
            waiting = false;
            throw new IOException("WORLD_ACCESS_UNAVAILABLE");
         }
      } else {
         installFaction(var0);
         save();
         if (!NPCManager.getInstance().trySave()) throw new IOException("NPC save failed during import");
         RemoteWorldAccess.prepareSave();
         ChunkSaveWorker.instance.SaveNow();
         GameWindow.save(true);
         var0.journal.put("complete", true);
         save();
         imports.remove();
         status.put("done", status.getInt("done") + 1);
         if (imports.isEmpty()) {
            status.put("state", "IMPORTED");
         }
      }
   }

   private static String factionIdentity(String var0) {
      return "OMNI_" + var0.toUpperCase(Locale.ROOT);
   }

   private static void installFaction(OmniCreator.ImportJob var0) throws IOException {
      JSONObject var1 = var0.project.find("factions", var0.manifest.getString("faction"));
      String var2 = var0.id + "/base";
      FactionBase var3 = makeBase(var1, var2, var0.id + "/");
      installed.getJSONObject("definitions").put(var2, new JSONObject(var1.toString()));
      if (SafehouseManager.getInstance().getBase(var2) == null) {
         SafehouseManager.getInstance().registerFactionBase(var3);
      }

      boolean var4 = false;

      for (Object var6 : installed.getJSONArray("baseIds")) {
         if (var6.equals(var2)) {
            var4 = true;
         }
      }

      if (!var4) {
         installed.getJSONArray("baseIds").put(var2);
      }

      for (Object var24 : var0.project.root.getJSONArray("npcs")) {
         JSONObject var7 = (JSONObject)var24;
         NPCData var8 = decodeNpc(var7.getString("data"));
         var8.npcId = var0.id + "/" + var7.getString("id");
         if (var8.inventoryData != null) {
            try (OmniPortability var9 = new OmniPortability(json(var0.entries, "dictionary.json"), var0.world.hoursDelta())) {
               ItemContainer var10 = new ItemContainer();
               ArrayList var11 = var10.load(ByteBuffer.wrap(var8.inventoryData), var8.inventoryVersion());
               JSONArray var12 = new JSONArray();
               OmniWorldSnapshot.inventoryContents(var10, var12);
               OmniWorldSnapshot.verifyInventory(var7.getJSONArray("contents"), var12, "NPC_INVENTORY_MISMATCH: " + var7.getString("name"));
               var0.world.adjustNpcInventory(var10, var8.npcId);
               InventoryItem var13 = at(var11, var8.primaryItemIndex);
               InventoryItem var14 = at(var11, var8.secondaryItemIndex);
               ArrayList var15 = new ArrayList();
               if (var8.wornItemIndexes != null) {
                  for (int var19 : var8.wornItemIndexes) {
                     var15.add(at(var11, var19));
                  }
               }

               ArrayList[] var28 = new ArrayList[1];
               var8.inventoryData = WorldInventory.encode(var2x -> var28[0] = var10.save(var2x));
               var8.inventoryWorldVersion = IsoWorld.getWorldVersion();
               var8.primaryItemIndex = var28[0].indexOf(var13);
               var8.secondaryItemIndex = var28[0].indexOf(var14);

               for (int var29 = 0; var29 < var15.size(); var29++) {
                  var8.wornItemIndexes[var29] = var28[0].indexOf(var15.get(var29));
               }
            }
         }

         var8.factionId = var3.ownerFactionId;
         var8.classification = "INDEPENDENT";
         var8.assignment = "WORLD";
         var8.safehouseJob = var7.optString("job", "NONE");
         var8.order = "NONE";
         var8.hasMetaTarget = false;
         var8.directOrder = null;
         JSONArray var27 = var7.getJSONArray("position");
         var8.setPosition(var27.getFloat(0), var27.getFloat(1), var27.getFloat(2));
         var8.survivalLastWorldAgeHours = GameTime.getInstance().getWorldAgeHours();
         if (NPCManager.getInstance().getNPCData(var8.npcId) != null) {
            NPCManager.getInstance().despawn(var8.npcId);
            NPCManager.getInstance().removePersistentData(var8.npcId);
         }

         NPCManager.getInstance().registerPersistentData(var8);
         homes.put(var8.npcId, var2);
         applyGuardAssignments(var1, var7.getString("id"), var8);
      }

      JSONObject var23 = var1.getJSONObject("relations");

      for (String var26 : var23.keySet()) {
         NPCFactionRelations.setRelation(
            var3.ownerFactionId, var26.equals("PLAYER") ? var26 : factionIdentity(var26), NPCFactionRelations.Relation.valueOf(var23.getString(var26)), true
         );
      }
   }

   static void applyGuardAssignments(JSONObject var0, String var1, NPCData var2) {
      for (Object var4 : var0.getJSONArray("assignments")) {
         JSONObject var5 = (JSONObject)var4;
         if (var1.equals(var5.optString("npc"))) {
            JSONArray var6 = var5.getJSONArray("position");
            if (var5.getString("kind").equals("GUARD")) {
               JSONArray var7 = var5.optJSONArray("bounds");
               var2.getGuardJobConfig()
                  .setGuardPost(
                     var6.getInt(0),
                     var6.getInt(1),
                     var7 == null ? var6.getInt(0) : var7.getInt(3),
                     var7 == null ? var6.getInt(1) : var7.getInt(4),
                     var6.getInt(2)
                  );
            }

            if (var5.getString("kind").equals("ROUTE")) {
               ArrayList var11 = new ArrayList();

               for (Object var9 : var5.getJSONArray("route")) {
                  JSONArray var10 = (JSONArray)var9;
                  var11.add(new GuardJobConfig.RouteTile(var10.getInt(0), var10.getInt(1), var10.getInt(2)));
               }

               var2.getGuardJobConfig().setPatrolRoute(var11);
            }
         }
      }
   }

   private static InventoryItem at(List<InventoryItem> var0, int var1) {
      return var1 >= 0 && var1 < var0.size() ? (InventoryItem)var0.get(var1) : null;
   }

   static FactionBase makeBase(JSONObject var0, String var1, String var2) throws IOException {
      if (var0.has("baseData")) {
         FactionBase var15 = OmniFactionEditor.readBase(var0.getString("baseData"));
         if (var15 == null) {
            throw new IOException("INVALID_BASE_DATA");
         } else {
            var15.baseId = var1;
            var15.name = var0.getString("name");
            var15.ownerFactionId = factionIdentity(var0.getString("id"));

            for (FactionBase.BedAssignment var20 : var15.bedAssignments) {
               var20.npcId = var2 + var20.npcId;
            }

            for (FactionBase.FarmingArea var21 : var15.farmingAreas) {
               var21.areaId = var2 + var21.areaId;
            }

            return var15;
         }
      } else {
         FactionBase var3 = new FactionBase();
         var3.baseId = var1;
         var3.name = var0.getString("name");
         var3.ownerFactionId = factionIdentity(var0.getString("id"));
         var3.minX = var3.minY = var3.minZ = Integer.MAX_VALUE;
         var3.maxX = var3.maxY = var3.maxZ = Integer.MIN_VALUE;

         for (Object var5 : var0.getJSONArray("claims")) {
            JSONArray var6 = (JSONArray)var5;
            var3.areas.add(new FactionBase.Area(var6.getInt(0), var6.getInt(1), var6.getInt(3), var6.getInt(4)));
            var3.minX = Math.min(var3.minX, var6.getInt(0));
            var3.minY = Math.min(var3.minY, var6.getInt(1));
            var3.minZ = Math.min(var3.minZ, var6.getInt(2));
            var3.maxX = Math.max(var3.maxX, var6.getInt(3));
            var3.maxY = Math.max(var3.maxY, var6.getInt(4));
            var3.maxZ = Math.max(var3.maxZ, var6.getInt(5));
         }

         var3.claimX = var3.minX;
         var3.claimY = var3.minY;
         var3.claimZ = var3.minZ;

         for (Object var19 : var0.getJSONArray("assignments")) {
            JSONObject var22 = (JSONObject)var19;
            JSONArray var7 = var22.getJSONArray("position");
            int var8 = var7.getInt(0);
            int var9 = var7.getInt(1);
            int var10 = var7.getInt(2);
            String var11 = var22.getString("kind");
            String var12 = var8 + "," + var9 + "," + var10 + ":" + var22.optInt("objectIndex", -1);
            if (var11.equals("BED")) {
               FactionBase.BedAssignment var13 = new FactionBase.BedAssignment();
               var13.bedKey = var22.getString("bedKey");
               var13.npcId = var2 + var22.getString("npc");
               var13.x = var8;
               var13.y = var9;
               var13.z = var10;
               var13.objectIndex = var22.optInt("objectIndex", -1);
               var13.spriteName = var22.optString("sprite");
               var13.slot = var22.optInt("slot");
               var3.bedAssignments.add(var13);
            }

            if (var11.equals("STORAGE")) {
               FactionBase.StorageAssignment var23 = new FactionBase.StorageAssignment();
               var23.key = var12 + ":" + var22.optInt("containerIndex");
               var23.x = var8;
               var23.y = var9;
               var23.z = var10;
               var23.objectIndex = var22.optInt("objectIndex", -1);
               var23.containerIndex = var22.optInt("containerIndex");
               var23.spriteName = var22.optString("sprite");
               var23.containerType = var22.optString("containerType");
               var23.role = var22.optString("role", "GENERAL");
               var23.name = var22.optString("name");
               var23.allowTakingItems = var22.optBoolean("allowTaking", true);
               var23.itemTypes = var22.optString("itemTypes");
               var23.filterMode = var22.optString("filterMode", "ANY");
               var3.storageAssignments.add(var23);
            }

            if (var11.equals("WATER")) {
               FactionBase.WaterSourceAssignment var24 = new FactionBase.WaterSourceAssignment();
               var24.key = var12;
               var24.x = var8;
               var24.y = var9;
               var24.z = var10;
               var24.objectIndex = var22.optInt("objectIndex", -1);
               var24.spriteName = var22.optString("sprite");
               var3.waterSources.add(var24);
            }

            if (var11.equals("FARM") || var11.equals("LUMBER")) {
               JSONArray var25 = var22.getJSONArray("bounds");
               if (var11.equals("FARM")) {
                  FactionBase.FarmingArea var14 = new FactionBase.FarmingArea(var25.getInt(0), var25.getInt(1), var25.getInt(3), var25.getInt(4), var10, true);
                  var14.areaId = var2 + var22.getString("id");
                  var14.cropPolicy = var22.optString("crop", "AUTO");
                  var14.layoutMode = "TEND_EXISTING";
                  var3.farmingAreas.add(var14);
               } else {
                  var3.lumberArea = new FactionBase.LumberArea(var25.getInt(0), var25.getInt(1), var25.getInt(3), var25.getInt(4), var10, true);
               }
            }
         }

         return var3;
      }
   }

   private static void fail(String var0) {
      work.clear();
      waiting = false;
      status.put("state", "ERROR").put("detail", var0);
      System.err.println("[NPCFW Omni Creator] " + var0);
   }

   public static void reset() {
      OmniDependencies.reset();
      clearPreview();
      project = null;
      installed = new JSONObject();
      status = new JSONObject().put("state", "IDLE");
      editing = false;
      waiting = false;
      work.clear();
      imports.clear();
      capture = null;
      homes.clear();
      creatorBodies.clear();
   }

   public static Object lua(Object var0) {
      if (var0 == null || var0 == JSONObject.NULL) {
         return null;
      } else if (var0 instanceof JSONObject) {
         KahluaTable var5 = LuaManager.platform.newTable();
         JSONObject var6 = (JSONObject)var0;

         for (String var4 : var6.keySet()) {
            var5.rawset(var4, lua(var6.get(var4)));
         }

         return var5;
      } else if (var0 instanceof JSONArray) {
         KahluaTable var1 = LuaManager.platform.newTable();
         JSONArray var2 = (JSONArray)var0;

         for (int var3 = 0; var3 < var2.length(); var3++) {
            var1.rawset(var3 + 1, lua(var2.get(var3)));
         }

         return var1;
      } else {
         return var0 instanceof Number ? ((Number)var0).doubleValue() : var0;
      }
   }

   public static Object jsonValue(Object var0) {
      if (!(var0 instanceof KahluaTable)) {
         return var0;
      } else {
         KahluaTable var1 = (KahluaTable)var0;
         KahluaTableIterator var2 = var1.iterator();
         boolean var3 = var1.len() > 0;
         if (!var3) {
            JSONObject var7 = new JSONObject();

            while (var2.advance()) {
               String var8 = var2.getKey().toString();
               Object var6 = jsonValue(var2.getValue());
               if (var6 instanceof JSONObject
                  && ((JSONObject)var6).isEmpty()
                  && Arrays.asList("loadout", "claims", "assignments", "ids", "route", "position", "bounds").contains(var8)) {
                  var6 = new JSONArray();
               }

               var7.put(var8, var6);
            }

            return var7;
         } else {
            JSONArray var4 = new JSONArray();

            for (int var5 = 1; var5 <= var1.len(); var5++) {
               var4.put(jsonValue(var1.rawget(var5)));
            }

            return var4;
         }
      }
   }

   private static final class ImportJob {
      String id;
      String hash;
      JSONObject manifest;
      JSONObject journal;
      Map<String, byte[]> entries;
      OmniProject project;
      OmniWorldSnapshot world;
      boolean started;
      final ArrayDeque<JSONObject> links = new ArrayDeque<>();
      final ArrayDeque<String> chunks = new ArrayDeque<>();
   }
}
