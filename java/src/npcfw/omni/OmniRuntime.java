package npcfw.omni;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Map.Entry;
import java.util.function.Consumer;
import npcfw.ai.NPCFactionRelations;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.data.NPCData;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCTask;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import npcfw.vehicle.VehicleRoadGraphShadow;
import org.json.JSONArray;
import org.json.JSONObject;
import zombie.GameTime;
import zombie.ZomboidFileSystem;
import zombie.characters.IsoPlayer;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.ItemPickerJava;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.BuildingDef;
import zombie.iso.IsoChunk;
import zombie.iso.IsoChunkMap;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMetaChunk;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.network.GameClient;
import zombie.network.GameServer;
import zombie.scripting.ScriptManager;

public final class OmniRuntime implements MetaSimulation.Environment {
   private static final OmniRuntime INSTANCE = new OmniRuntime();
   private static WorldState world = new WorldState();
   private static MetaSimulation simulation;
   private static boolean enabled;
   private static boolean loaded;
   private static boolean loading;
   private static boolean saving;
   private static boolean applyingRelations;
   private static String fault = "";
   private static String probe = "not run";
   private static long generation;
   private static long nextPhase;
   private static long nextResidentCheck;
   private static int pending;
   private static int peakBodies;
   private static float hungerRate = 1.0F;
   private static float thirstRate = 1.0F;
   private static float fatigueRate = 1.0F;
   private static final Map<String, BuildingDef> sites = new TreeMap<>();
   private static final Map<String, NPCTask> liveTasks = new HashMap<>();
   private static final Map<String, Set<String>> searched = new HashMap<>();

   private static Path path() {
      return ZomboidFileSystem.instance.getFileInCurrentSave("NPCFW_Omni.bin").toPath();
   }

   private static double hours() {
      return GameTime.getInstance().getWorldAgeHours();
   }

   private static long minute() {
      return (long)Math.floor(hours() * 60.0 + 1.0E-7);
   }

   public static void configure(boolean var0, double var1, double var3, double var5) {
      enabled = var0;
      hungerRate = (float)var1;
      thirstRate = (float)var3;
      fatigueRate = (float)var5;
   }

   public static boolean manages(NPCData var0) {
      return loaded && var0 != null && world.actors.containsKey(var0.npcId);
   }

   public static boolean canTransact() {
      return loaded && fault.isEmpty() && !saving && !loading;
   }

   public static boolean handlesPhasing(NPCData var0) {
      return manages(var0) && !controlled(world.actors.get(var0.npcId));
   }

   public static boolean deferRestore(NPCData var0) {
      return (loading || manages(var0)) && !NPCManager.isActivePartyMember(var0);
   }

   public static String home(String var0) {
      WorldState.Actor var1 = world.actors.get(var0);
      return var1 == null ? "" : var1.home;
   }

   public static boolean canSleep(NPCData var0) {
      return enabled && manages(var0) && !controlled(world.actors.get(var0.npcId));
   }

   public static boolean resting(NPCData var0) {
      WorldState.Actor var1 = var0 == null ? null : world.actors.get(var0.npcId);
      WorldState.Group var2 = var1 == null ? null : world.groups.get(var1.group);
      return canSleep(var0) && var2 != null && var2.activity == WorldState.Activity.REST;
   }

   public static void releaseToPlayer(String var0) {
      WorldState.Actor var1 = world.actors.remove(var0);
      if (var1 != null) {
         WorldState.Group var2 = world.groups.get(var1.group);
         if (var2 != null) {
            var2.members.remove(var0);
         }

         liveTasks.remove(var0);
         searched.remove(var0);
         WorldInventory.invalidate(var0);
         if (simulation != null) {
            simulation.rebuild();
         }
      }
   }

   public static boolean load() {
      loading = true;

      boolean var2;
      try {
         boolean var0 = true;
         AtomicCheckpoint var25 = AtomicCheckpoint.read(path());
         if (var25 != null || enabled) {
            if (var25 == null) {
               SafehouseManager.getInstance().load();
               if (SafehouseManager.getInstance().isSaveBlocked()) throw new IOException("Unsafe legacy safehouse import");
               NPCManager.getInstance().load();
               if (NPCManager.getInstance().isSaveBlocked()) throw new IOException("Unsafe legacy NPC import");
               world = new WorldState();
               world.seed = System.currentTimeMillis();
               world.nextDecision = minute() + 1L;
               world.nextEncounter = minute() + 1L;
            } else {
               generation = var25.generation;

               try (DataInputStream var26 = new DataInputStream(new ByteArrayInputStream(var25.payload))) {
                  int var3 = readNpcVersion(var26);
                  String var4 = var26.readUTF();
                  if (!var4.equals(IsoWorld.instance.getMap())) {
                     throw new IOException("Checkpoint belongs to a different map");
                  }

                  String var5 = var26.readUTF();
                  int var6 = var26.readInt();
                  if (var6 < 0 || var6 > 10000) {
                     throw new IOException("Invalid NPC count");
                  }

                  TreeMap var7 = new TreeMap();

                  for (int var8 = 0; var8 < var6; var8++) {
                     NPCData var9 = NPCData.load(var26, var3);
                     if (var7.put(var9.npcId, var9) != null) {
                        throw new IOException("Duplicate NPC identity");
                     }
                  }

                  int var30 = var26.readInt();
                  if (var30 < 0 || var30 > 67108864) {
                     throw new IOException("Invalid state length");
                  }

                  byte[] var31 = new byte[var30];
                  var26.readFully(var31);
                  JSONObject var10 = new JSONObject(new String(var31, StandardCharsets.UTF_8));
                  var0 = var10.optBoolean("enabled", true);
                  WorldState var11 = WorldState.read(var10, var7);
                  SafehouseManager.getInstance().readCheckpoint(var26);
                  if (var26.available() != 0) {
                     throw new IOException("Unexpected checkpoint content");
                  }

                  world = var11;
                  WorldTransfers.load(var10.getJSONArray("transfers"), var10.getLong("transferSequence"));
                  TreeMap var12 = new TreeMap();
                  JSONObject var13 = var10.getJSONObject("relations");

                  for (String var15 : var13.keySet()) {
                     var12.put(var15, NPCFactionRelations.Relation.valueOf(var13.getString(var15)));
                  }

                  NPCFactionRelations.restoreRelations(var12);
                  NPCManager.getInstance().installCheckpoint(var7.values(), var5);
               }
            }

            loaded = true;
            syncResidents();
            applyRelations();
            indexSites();
            simulation = new MetaSimulation(world, INSTANCE);
            if (!enabled || !var0) {
               simulation.suspend(hours());
            }

            for (IsoChunk var29 : new ArrayList<>(IsoChunkMap.SharedChunks.values())) {
               if (var29.loaded) {
                  WorldTransfers.reconcile(var29);
               }
            }

            if (var25 == null) {
               checkpoint();
            }

            return true;
         }

         var2 = false;
      } catch (Exception var23) {
         loaded = true;
         fail("Load stopped: " + var23);
         return true;
      } finally {
         loading = false;
      }

      return var2;
   }

   public static void checkpoint() throws IOException {
      if (!fault.isEmpty() || NPCManager.getInstance().isSaveBlocked()) throw new IOException("Unsafe NPC checkpoint");
      if (loaded && !saving) {
         saving = true;

         try {
            for (WorldState.Actor var1 : world.actors.values()) {
               IsoNPC var2 = NPCManager.getInstance().getNPC(var1.npc.npcId);
               if (var2 != null) {
                  WorldInventory.capture(var1, var2);
                  var1.lastHours = hours();
               }
            }

            ArrayList<NPCData> var15 = NPCManager.getInstance().checkpointRecords();
            ByteArrayOutputStream var16 = new ByteArrayOutputStream();

            try (DataOutputStream var17 = new DataOutputStream(var16)) {
               var17.writeInt(2);
               var17.writeInt(NPCData.CURRENT_VERSION);
               var17.writeUTF(IsoWorld.instance.getMap());
               String var3 = NPCPossession.getSaveRestoreNpcId();
               var17.writeUTF(var3 == null ? "" : var3);
               var17.writeInt(var15.size());

               for (NPCData var5 : var15) {
                  var5.save(var17);
               }

               byte[] var18 = world.json()
                  .put("enabled", enabled)
                  .put("transfers", WorldTransfers.json())
                  .put("transferSequence", WorldTransfers.sequence())
                  .put("relations", new JSONObject(NPCFactionRelations.snapshotRelations()))
                  .toString()
                  .getBytes(StandardCharsets.UTF_8);
               if (var18.length > 67108864) {
                  throw new IOException("World state exceeds 64 MiB");
               }

               var17.writeInt(var18.length);
               var17.write(var18);
               SafehouseManager.getInstance().writeCheckpoint(var17);
            }

            new AtomicCheckpoint(generation + 1L, var16.toByteArray()).write(path());
            generation++;
            WorldTransfers.committed();
         } catch (RuntimeException var13) {
            throw new IOException("Cannot serialize Omni state", var13);
         } finally {
            saving = false;
         }
      }
   }

   public static boolean saveIfActive() {
      if (!loaded || loading) {
         return false;
      } else if (!fault.isEmpty()) {
         return true;
      } else {
         try {
            RemoteWorldAccess.prepareSave();
            checkpoint();
         } catch (Exception var1) {
            fail("Save stopped: " + var1);
         }

         return true;
      }
   }

   public static String importRoster(String var0) {
      if (!enabled || !loaded || !fault.isEmpty()) {
         return result(false, "Enable Omni in a loaded single-player world first");
      } else if (GameClient.client || GameServer.server) {
         return result(false, "Single-player only");
      } else if (pending > 0) {
         return result(false, "Omni is completing a world operation; retry after it finishes");
      } else {
         RosterImport var1 = null;
         JSONObject var2 = null;
         byte[] var3 = null;
         TreeMap var4 = new TreeMap();
         Map var5 = NPCFactionRelations.snapshotRelations();

         try {
            var1 = new RosterImport(var0, IsoWorld.instance.getMap(), var0x -> ScriptManager.instance.FindItem(var0x) != null, hours());
            if (world.imported.contains(var1.scenario)) {
               return result(true, "Scenario already imported; existing identities preserved");
            } else if (NPCManager.getInstance().checkpointRecords().size() + var1.state.actors.size() > 10000) {
               throw new IllegalArgumentException("Population limit exceeded");
            } else {
               for (String var17 : var1.state.factions.keySet()) {
                  if (world.factions.containsKey(var17)) {
                     throw new IllegalArgumentException("Faction already exists: " + var17);
                  }
               }

               for (String var18 : var1.state.bases.keySet()) {
                  if (SafehouseManager.getInstance().getBase(var18) != null) {
                     throw new IllegalArgumentException("Base already exists: " + var18);
                  }
               }

               for (WorldState.Actor var19 : var1.state.actors.values()) {
                  if (NPCManager.getInstance().getNPCData(var19.npc.npcId) != null || world.dead.contains(var19.npc.npcId)) {
                     throw new IllegalArgumentException("NPC already exists: " + var19.npc.npcId);
                  }

                  for (String var9 : var19.skills.keySet()) {
                     if (Perks.FromString(var9) == null || Perks.FromString(var9) == Perks.MAX) {
                        throw new IllegalArgumentException("Unknown skill " + var9);
                     }
                  }

                  if (!IsoWorld.instance.metaGrid.isValidSquare((int)var19.npc.posX, (int)var19.npc.posY)) {
                     throw new IllegalArgumentException("NPC outside map: " + var19.npc.npcId);
                  }
               }

               for (WorldState.Actor var20 : var1.state.actors.values()) {
                  WorldInventory.get(var20);
               }

               ByteArrayOutputStream var15 = new ByteArrayOutputStream();
               SafehouseManager.getInstance().writeCheckpoint(new DataOutputStream(var15));
               var3 = var15.toByteArray();

               for (WorldState.Actor var26 : world.actors.values()) {
                  var4.put(var26.npc.npcId, var26.npc);
               }

               var2 = world.json();
               world.factions.putAll(var1.state.factions);
               world.bases.putAll(var1.state.bases);
               world.actors.putAll(var1.state.actors);

               for (WorldState.Actor var27 : var1.state.actors.values()) {
                  NPCManager.getInstance().registerPersistentData(var27.npc);
               }

               for (WorldState.Base var28 : var1.state.bases.values()) {
                  registerBase(var28);
               }

               world.imported.add(var1.scenario);
               world.seed = world.seed ^ var1.state.seed;
               MetaSimulation.formGroups(world, minute());
               applyRelations();
               simulation.rebuild();
               checkpoint();
               return result(true, "Imported " + var1.state.actors.size() + " NPCs");
            }
         } catch (Exception var11) {
            if (var1 != null) {
               for (WorldState.Actor var8 : var1.state.actors.values()) {
                  WorldInventory.invalidate(var8.npc.npcId);
               }
            }

            if (var2 != null) {
               try {
                  for (String var24 : var1.state.actors.keySet()) {
                     NPCManager.getInstance().removePersistentData(var24);
                  }

                  world = WorldState.read(var2, var4);
                  SafehouseManager.getInstance().readCheckpoint(new DataInputStream(new ByteArrayInputStream(var3)));
                  NPCFactionRelations.restoreRelations(var5);
                  simulation = new MetaSimulation(world, INSTANCE);
               } catch (Exception var10) {
                  fail("Import rollback stopped: " + var10);
               }
            }

            return result(false, var11.toString());
         }
      }
   }

   private static String result(boolean var0, String var1) {
      return new JSONObject().put("success", var0).put("message", var1).toString();
   }

   private static void registerBase(WorldState.Base var0) {
      FactionBase var1 = new FactionBase();
      var1.baseId = var0.id;
      var1.name = var0.name;
      var1.ownerFactionId = var0.faction;
      var1.claimX = (int)var0.x;
      var1.claimY = (int)var0.y;
      var1.claimZ = var0.z;
      var1.minX = var0.minX;
      var1.minY = var0.minY;
      var1.maxX = var0.maxX;
      var1.maxY = var0.maxY;
      var1.minZ = var0.z;
      var1.maxZ = var0.z;
      var1.areas.add(new FactionBase.Area(var0.minX, var0.minY, var0.maxX, var0.maxY));
      SafehouseManager.getInstance().registerFactionBase(var1);
   }

   private static void applyRelations() {
      applyingRelations = true;

      try {
         TreeSet<String> var0 = new TreeSet<>(world.factions.keySet());
         var0.add("PLAYER");

         for (String var2 : var0) {
            for (String var4 : var0) {
               WorldState.Faction var5 = world.factions.get(var2);
               String var6 = world.hostile(var2, var4) ? "HOSTILE" : (var5 == null ? "NEUTRAL" : var5.relations.getOrDefault(var4, "NEUTRAL"));
               NPCFactionRelations.setRelation(var2, var4, NPCFactionRelations.Relation.valueOf(var6), false);
            }
         }
      } finally {
         applyingRelations = false;
      }
   }

   public static void relationChanged(String var0, String var1, String var2, boolean var3) {
      if (loaded && !applyingRelations) {
         WorldState.Faction var4 = world.factions.get(var0);
         if (var4 != null) {
            var4.relations.put(var1, var2);
         }

         if (var3) {
            var4 = world.factions.get(var1);
            if (var4 != null) {
               var4.relations.put(var0, var2);
            }
         }
      }
   }

   private static void syncResidents() {
      FactionBase var0 = SafehouseManager.getInstance().getPlayerBase();
      world.bases.values().removeIf(var1x -> "PLAYER".equals(var1x.faction) && (var0 == null || !var1x.id.equals(var0.baseId)));
      if (var0 != null) {
         WorldState.Base var1 = new WorldState.Base();
         var1.id = var0.baseId;
         var1.faction = "PLAYER";
         var1.name = var0.name;
         var1.x = var0.claimX + 0.5F;
         var1.y = var0.claimY + 0.5F;
         var1.z = var0.claimZ;
         var1.minX = var0.minX;
         var1.minY = var0.minY;
         var1.maxX = var0.maxX;
         var1.maxY = var0.maxY;

         for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
            if (var3.allowTakingItems) {
               var1.storage.add(new WorldState.Point(var3.x, var3.y, var3.z));
            }
         }

         world.bases.put(var1.id, var1);
      }

      for (NPCData var6 : NPCManager.getInstance().getAllNPCData()) {
         WorldState.Actor var7 = world.actors.get(var6.npcId);
         if (var7 == null && enabled && var0 != null && NPCManager.isBaseResident(var6) && NPCManager.isPlayerFactionMember(var6)) {
            var7 = new WorldState.Actor(var6);
            var7.lastHours = hours();
            var7.nextMinute = minute() + 1L;
            var7.initialized = var6.inventoryData != null;
            var7.vitality = var6.health;
            world.actors.put(var6.npcId, var7);
            IsoNPC var4 = NPCManager.getInstance().getNPC(var6.npcId);
            if (var4 != null) {
               var7.mode = WorldState.Mode.LIVE;
               WorldInventory.capture(var7, var4);
            }
         }

         if (var7 != null) {
            var7.playerResident = NPCManager.isBaseResident(var6) && NPCManager.isPlayerFactionMember(var6);
            if (var7.playerResident) {
               var7.home = var0 == null ? "" : var0.baseId;
            }

            WorldState.Group var8 = world.groups.get(var7.group);
            if (var8 != null && (var7.playerResident || NPCManager.isActivePartyMember(var6) || !var8.faction.equals(var6.factionId))) {
               var8.members.remove(var6.npcId);
               var7.group = "";
            }
         }
      }

      MetaSimulation.formGroups(world, minute());
   }

   private static void indexSites() {
      sites.clear();
      if (IsoWorld.instance.metaGrid != null) {
         for (BuildingDef var1 : IsoWorld.instance.metaGrid.getBuildings()) {
            sites.put(var1.getX() + ":" + var1.getY(), var1);
         }
      }
   }

   public static void tick() {
      if (loaded && fault.isEmpty() && !GameClient.client && !GameServer.server) {
         long var0 = System.nanoTime();
         if (var0 >= nextResidentCheck) {
            nextResidentCheck = var0 + 10000000000L;
            syncResidents();
            if (simulation != null) {
               simulation.rebuild();
            }
         }

         if (var0 >= nextPhase) {
            nextPhase = var0 + 250000000L;
            phase();
         }

         RemoteWorldAccess.tick();
         if (!enabled) {
            if (simulation != null) {
               simulation.suspend(hours());
            }
         } else if (RemoteWorldAccess.available()) {
            if (simulation != null) {
               simulation.tick(hours(), 2000000L);
            }
         }
      }
   }

   private static void phase() {
      NPCManager var0 = NPCManager.getInstance();
      int var1 = 0;
      int var2 = 0;

      for (WorldState.Actor var4 : world.actors.values()) {
         if (var0.getNPC(var4.npc.npcId) != null && !controlled(var4)) {
            var1++;
         }
      }

      ArrayList<WorldState.Actor> var10 = new ArrayList<>(world.actors.values());
      var10.sort(
         Comparator.<WorldState.Actor>comparingDouble(var0x -> distanceToPlayer(var0x.npc.posX, var0x.npc.posY)).thenComparing(var0x -> var0x.npc.npcId)
      );

      for (WorldState.Actor var5 : var10) {
         if (!var5.npc.isDead) {
            IsoNPC var6 = var0.getNPC(var5.npc.npcId);
            if (!controlled(var5)) {
               if (var6 != null) {
                  var5.mode = WorldState.Mode.LIVE;
                  var0.syncPhasingLocation(var6, var5.npc);
                  WorldInventory.capture(var5, var6);
                  if (!INSTANCE.external(var5) && distanceToPlayer(var5.npc.posX, var5.npc.posY) > 90.0 && !visible(var6) && !combat(var6)) {
                     WorldInventory.capture(var5, var6);
                     var5.lastHours = hours();
                     var5.mode = WorldState.Mode.TRANSITION;

                     try {
                        var0.phaseOut(var5.npc.npcId);
                     } catch (Exception var8) {
                        var5.mode = WorldState.Mode.LIVE;
                        fail("Deactivation stopped: " + var8);
                        break;
                     }

                     var5.mode = var0.getNPC(var5.npc.npcId) == null ? WorldState.Mode.META : WorldState.Mode.LIVE;
                     if (var5.mode == WorldState.Mode.META) {
                        var1--;
                        liveTasks.remove(var5.npc.npcId);
                     }
                  }
               } else if (distanceToPlayer(var5.npc.posX, var5.npc.posY) <= 75.0 && var1 < 32 && var2 < 2) {
                  try {
                     WorldInventory.get(var5);
                     var5.mode = WorldState.Mode.TRANSITION;
                     if (var0.phaseIn(var5.npc.npcId)) {
                        var5.mode = WorldState.Mode.LIVE;
                        var5.lastHours = hours();
                        var1++;
                        var2++;
                     } else {
                        var5.mode = WorldState.Mode.META;
                     }
                  } catch (Exception var9) {
                     var5.mode = WorldState.Mode.META;
                     fail("Activation stopped: " + var9);
                     break;
                  }
               }
            }
         }
      }

      peakBodies = Math.max(peakBodies, var1);
   }

   private static double distanceToPlayer(float var0, float var1) {
      double var2 = Double.POSITIVE_INFINITY;
      if (IsoPlayer.players != null) {
         for (IsoPlayer var7 : IsoPlayer.players) {
            if (var7 != null && (!(var7 instanceof IsoNPC) || ((IsoNPC)var7).isPossessed())) {
               var2 = Math.min(var2, Math.hypot(var0 - var7.getX(), var1 - var7.getY()));
            }
         }
      }

      return var2;
   }

   private static boolean visible(IsoNPC var0) {
      IsoGridSquare var1 = var0.getCurrentSquare();
      if (var1 == null) {
         return false;
      } else {
         for (int var2 = 0; var2 < IsoPlayer.numPlayers; var2++) {
            if (var1.isCanSee(var2)) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean combat(IsoNPC var0) {
      return var0.getBlackboard().getBool("inCombat", false) || var0.getBlackboard().has("bestTarget");
   }

   public static void restore(IsoNPC var0) {
      WorldState.Actor var1 = world.actors.get(var0.getNPCData().npcId);
      if (var1 != null) {
         WorldInventory.restore(var1, var0);
         var1.mode = WorldState.Mode.LIVE;
      }
   }

   public static void died(NPCData var0) {
      WorldState.Actor var1 = world.actors.get(var0.npcId);
      if (var1 != null) {
         var1.activity = WorldState.Activity.DEAD;
         var1.vitality = 0.0F;
         world.dead.add(var0.npcId);
         liveTasks.remove(var0.npcId);
         world.record(minute(), var0.npcId + " died in the loaded world");
      }
   }

   @Override
   public boolean busy() {
      return pending > 0 || !fault.isEmpty();
   }

   @Override
   public int hour(long var1) {
      double var3 = GameTime.getInstance().getTimeOfDay() - hours() % 24.0;
      return (int)Math.floor((var1 / 60.0 + var3 + 48.0) % 24.0);
   }

   private static boolean controlled(WorldState.Actor var0) {
      IsoNPC var1 = NPCManager.getInstance().getNPC(var0.npc.npcId);
      return NPCManager.isActivePartyMember(var0.npc)
         || var0.npc.directOrder != null
         || var1 != null
            && (
               var1.isPossessed()
                  || NPCVehicleDriver.isMetaOccupant(var1)
                  || NPCVehicleDriver.isOrderedVehicleOccupant(var1)
                  || VehicleAccess.getCurrentVehicle(var1) != null
            );
   }

   @Override
   public boolean external(WorldState.Actor var1) {
      return controlled(var1) || var1.mode == WorldState.Mode.META && distanceToPlayer(var1.npc.posX, var1.npc.posY) <= 75.0;
   }

   @Override
   public void needs(WorldState.Actor var1, double var2) {
      try {
         WorldInventory.needs(var1, var2, hungerRate, thirstRate, fatigueRate);
         if (var1.hunger > 0.5F || var1.thirst > 0.4F) {
            WorldState.Base var4 = world.bases.get(var1.home);
            long var5 = (long)(var1.lastHours * 60.0);
            if (var4 != null && var4.contains(var1.npc.posX, var1.npc.posY) && var1.nextSupplyMinute <= var5 && !var1.pending) {
               var1.nextSupplyMinute = var5 + 60L;
               var1.pending = true;
               submit(var1.npc.posX, var1.npc.posY, () -> {
                  if (var1.mode == WorldState.Mode.META && !var1.npc.isDead) {
                     for (OmniRuntime.Source var3 : storage(var4, var1)) {
                        if (reachable(var1, var3.square) != null && WorldTransfers.take(var1, var3.object, var3.index, 4, true) > 0) {
                           break;
                        }
                     }
                  }
               }, var1x -> {
                  var1.pending = false;
                  var1.failure = var1x;
               });
            }
         }
      } catch (Exception var7) {
         fail("Needs stopped: " + var7);
      }
   }

   @Override
   public void mission(WorldState.Group var1, long var2) {
      List<WorldState.Actor> var4 = simulation.members(var1);
      if (!var4.isEmpty()) {
         for (WorldState.Actor var6 : var4) {
            if (this.external(var6)) {
               return;
            }
         }

         WorldState.Actor var14 = (WorldState.Actor)var4.get(0);
         WorldState.Base var15 = world.bases.get(var1.home);
         if (var15 != null) {
            var1.returning = false;
            var1.targetBase = "";
            var1.site = "";
            var1.siteWindow = 0;
            WorldState.Faction var7 = world.factions.get(var1.faction);
            if (var7 != null && world.random(var1.id + ":raid", var2) < var7.aggression * 0.2) {
               for (String var9 : var7.knownBases) {
                  WorldState.Base var10 = world.bases.get(var9);
                  if (var10 != null && world.hostile(var1.faction, var10.faction)) {
                     var1.targetBase = var9;
                     var1.activity = WorldState.Activity.RAID;
                     route(var1, var14, new WorldState.Point(var10.x, var10.y, var10.z), var2);
                     return;
                  }
               }
            }

            ArrayList var16 = new ArrayList();

            for (Entry var19 : sites.entrySet()) {
               BuildingDef var11 = (BuildingDef)var19.getValue();
               double var12 = Math.hypot(var11.getX() - var15.x, var11.getY() - var15.y);
               if (!(var12 > 2500.0) && !(var12 < 12.0) && world.visits.getOrDefault(var19.getKey(), 0L) <= var2 && !claimed(var11)) {
                  var16.add(var11);
               }
            }

            var16.sort(
               Comparator.<BuildingDef>comparingDouble(var1x -> Math.hypot(var1x.getX() - var15.x, var1x.getY() - var15.y))
                  .thenComparingInt(BuildingDef::getX)
                  .thenComparingInt(BuildingDef::getY)
            );
            if (var16.isEmpty()) {
               var1.activity = WorldState.Activity.DEFEND;
               var1.retryMinute = var2 + 60L;
            } else {
               BuildingDef var18 = (BuildingDef)var16.get((int)(world.random(var1.id + ":site", var2) * Math.min(24, var16.size())));
               var1.site = var18.getX() + ":" + var18.getY();
               world.visits.put(var1.site, var2 + 360L);
               var1.activity = WorldState.Activity.TRAVEL;
               route(var1, var14, new WorldState.Point(var18.getX() - 1.5F, var18.getY() - 1.5F, 0), var2);
            }
         }
      }
   }

   private static boolean claimed(BuildingDef var0) {
      for (WorldState.Base var2 : world.bases.values()) {
         if (var0.getX() <= var2.maxX && var0.getX2() >= var2.minX && var0.getY() <= var2.maxY && var0.getY2() >= var2.minY) {
            return true;
         }
      }

      return false;
   }

   private static void route(WorldState.Group var0, WorldState.Actor var1, WorldState.Point var2, long var3) {
      var0.destinationX = var2.x;
      var0.destinationY = var2.y;
      var0.destinationZ = var2.z;
      var0.route.clear();
      var0.waypoint = 0;
      if (Math.hypot(var2.x - var1.npc.posX, var2.y - var1.npc.posY) > 28.0) {
         for (float[] var6 : VehicleRoadGraphShadow.worldRoute(var1.npc.posX, var1.npc.posY, 0.0F, var2.x, var2.y)) {
            var0.route.add(new WorldState.Point(var6[0], var6[1], (int)var6[2]));
         }

         if (var0.route.isEmpty()) {
            var0.failure = "No connected road route";
            var0.activity = WorldState.Activity.IDLE;
            var0.retryMinute = var3 + 120L;
            return;
         }
      }

      var0.route.add(var2);
      var0.failure = "";
      var0.retryMinute = var3;

      for (WorldState.Actor var8 : simulation.members(var0)) {
         var8.activity = var0.activity;
      }

      world.record(var3, var0.id + " begins " + var0.activity + " to " + var2.x + "," + var2.y);
   }

   @Override
   public void travel(WorldState.Group var1, long var2) {
      List<WorldState.Actor> var4 = simulation.members(var1);
      if (!var4.isEmpty()) {
         int var5 = var1.waypoint;
         WorldState.Point var6 = var1.route.get(var5);
         if (MetaSimulation.reached(var4, var6)) {
            var1.waypoint++;
         } else {
            ArrayList<WorldState.Actor> var7 = new ArrayList();

            for (WorldState.Actor var9 : var4) {
               if (var9.mode == WorldState.Mode.META && !this.external(var9) && !MetaSimulation.reached(var9, var6)) {
                  var7.add(var9);
               }
            }

            if (!var7.isEmpty()) {
               WorldState.Actor var13 = (WorldState.Actor)var7.get(0);
               double var14 = Math.hypot(var6.x - var13.npc.posX, var6.y - var13.npc.posY);
               float var11 = var14 > 20.0 ? (float)(20.0 / var14) : 1.0F;
               WorldState.Point var12 = new WorldState.Point(
                  var13.npc.posX + (var6.x - var13.npc.posX) * var11,
                  var13.npc.posY + (var6.y - var13.npc.posY) * var11,
                  var11 < 1.0F ? (int)var13.npc.posZ : var6.z
               );
               var1.pending = true;
               submit(
                  (var13.npc.posX + var12.x) / 2.0F,
                  (var13.npc.posY + var12.y) / 2.0F,
                  () -> {
                     if (var1.waypoint == var5) {
                        LinkedHashMap<Object, Object> var7x = new LinkedHashMap();

                        for (WorldState.Actor var9x : var7) {
                           if (var9x.mode == WorldState.Mode.META
                              && !var9x.npc.isDead
                              && !this.external(var9x)
                              && world.actors.get(var9x.npc.npcId) == var9x
                              && !(Math.hypot(var9x.npc.posX - var13.npc.posX, var9x.npc.posY - var13.npc.posY) > 4.0)) {
                              NavPath var10 = NPCPathfinder.findPath(
                                 (int)var9x.npc.posX, (int)var9x.npc.posY, (int)var9x.npc.posZ, (int)var12.x, (int)var12.y, var12.z, 3000
                              );
                              if (var10 == null || var10.getLast() == null) {
                                 throw new IOException("Travel corridor is blocked");
                              }

                              if (Math.hypot(var10.getLast().x - var12.x, var10.getLast().y - var12.y) > 2.0) {
                                 throw new IOException("Destination is blocked");
                              }

                              WorldState.Point var11x = advance(var9x, var10, 20.0F);
                              var7x.put(var9x, var11x);
                           }
                        }

                        for (Entry var14x : var7x.entrySet()) {
                           WorldState.Point var16 = (WorldState.Point)var14x.getValue();
                           ((WorldState.Actor)var14x.getKey()).npc.setPosition(var16.x, var16.y, var16.z);
                        }

                        if (MetaSimulation.reached(simulation.members(var1), var6)) {
                           var1.waypoint++;
                        }

                        WorldState.Faction var13x = world.factions.get(var1.faction);
                        if (var13x != null) {
                           for (WorldState.Base var17 : world.bases.values()) {
                              if (Math.hypot(var12.x - var17.x, var12.y - var17.y) < 40.0) {
                                 var13x.knownBases.add(var17.id);
                              }
                           }
                        }
                     }
                  },
                  var3 -> {
                     var1.pending = false;
                     var1.failure = var3;
                     if (!var3.isEmpty()) {
                        var1.retryMinute = var2 + 30L;
                     }
                  }
               );
            }
         }
      }
   }

   private static WorldState.Point advance(WorldState.Actor var0, NavPath var1, float var2) {
      WorldState.Point var3 = new WorldState.Point(var0.npc.posX, var0.npc.posY, (int)var0.npc.posZ);

      for (NavPath.Waypoint var5 : var1.getWaypoints()) {
         float var6 = (float)Math.hypot(var5.x - var3.x, var5.y - var3.y) + Math.abs(var5.z - var3.z) * 3;
         if (var6 > var2) {
            if (var5.z != var3.z) {
               return var3;
            }

            float var7 = var2 / var6;
            return new WorldState.Point(var3.x + (var5.x - var3.x) * var7, var3.y + (var5.y - var3.y) * var7, var3.z);
         }

         var2 -= var6;
         var3 = new WorldState.Point(var5.x, var5.y, var5.z);
      }

      return var3;
   }

   @Override
   public void arrive(WorldState.Group var1, long var2) {
      List<WorldState.Actor> var4 = simulation.members(var1);
      if (!var4.isEmpty()) {
         WorldState.Actor var5 = (WorldState.Actor)var4.get(0);
         WorldState.Base var6 = world.bases.get(var1.home);
         if (var1.activity == WorldState.Activity.TRAVEL && !var1.returning) {
            var1.activity = WorldState.Activity.SCAVENGE;
            var1.retryMinute = var2 + 10L;

            for (WorldState.Actor var14 : var4) {
               var14.activity = WorldState.Activity.SCAVENGE;
               searched.remove(var14.npc.npcId);
            }
         } else if (var1.activity == WorldState.Activity.RETREAT && var1.route.isEmpty()) {
            if (var6 != null) {
               route(var1, var5, new WorldState.Point(var6.x, var6.y, var6.z), var2);
            }
         } else {
            if (var1.activity == WorldState.Activity.RAID) {
               WorldState.Base var7 = world.bases.get(var1.targetBase);
               boolean var8 = false;
               if (var7 != null) {
                  for (WorldState.Actor var10 : world.actors.values()) {
                     if (!var10.npc.isDead && world.hostile(var1.faction, var10.npc.factionId) && var7.contains(var10.npc.posX, var10.npc.posY)) {
                        var8 = true;
                        break;
                     }
                  }
               }

               if (var8) {
                  return;
               }
            }

            boolean var11 = false;

            for (WorldState.Actor var15 : var4) {
               if (var15.mode != WorldState.Mode.META) {
                  var11 = true;
               }
            }

            if (!var11) {
               var1.pending = true;
               submit(var5.npc.posX, var5.npc.posY, () -> {
                  for (WorldState.Actor var7x : var4) {
                     if (var7x.mode != WorldState.Mode.META || var7x.npc.isDead) {
                        return;
                     }
                  }

                  if (var1.returning) {
                     if (var6 != null) {
                        for (WorldState.Actor var16 : var4) {
                           for (OmniRuntime.Source var9 : storage(var6, var16)) {
                              if (reachable(var16, var9.square) != null && WorldTransfers.deposit(var16, var9.object, var9.index) > 0) {
                                 break;
                              }
                           }
                        }
                     }

                     var1.activity = WorldState.Activity.IDLE;
                     var1.retryMinute = var2 + 60L;
                     var1.route.clear();
                     var1.waypoint = 0;
                  } else {
                     BuildingDef var15x = sites.get(var1.site);
                     WorldState.Base var17 = world.bases.get(var1.targetBase);

                     for (WorldState.Actor var19 : var4) {
                        int var10x = 0;

                        for (OmniRuntime.Source var13 : var17 != null ? storage(var17, var19) : containers(var15x)) {
                           if (var10x >= 12) {
                              break;
                           }

                           if (reachable(var19, var13.square) != null) {
                              var10x += WorldTransfers.take(var19, var13.object, var13.index, 12 - var10x);
                           }
                        }
                     }

                     if (var15x != null && nextWindow(var1, var5, var15x, var2)) {
                        return;
                     }

                     returnHome(var1, var5, var2);
                  }
               }, var3 -> {
                  var1.pending = false;
                  var1.failure = var3;
                  if (!var3.isEmpty()) {
                     var1.retryMinute = var2 + 30L;
                  }
               });
            } else if (var1.activity != WorldState.Activity.SCAVENGE && !var1.returning) {
               var1.activity = WorldState.Activity.SCAVENGE;
               var1.retryMinute = var2 + 10L;
            } else if (!var1.returning) {
               returnHome(var1, var5, var2);
            } else if (var1.activity != WorldState.Activity.SCAVENGE) {
               var1.activity = WorldState.Activity.SCAVENGE;
               var1.retryMinute = var2 + 10L;
            } else {
               var1.activity = WorldState.Activity.IDLE;
               var1.retryMinute = var2 + 60L;
            }
         }
      }
   }

   private static boolean nextWindow(WorldState.Group var0, WorldState.Actor var1, BuildingDef var2, long var3) {
      int var5 = Math.max(1, (var2.getW() + 27) / 28);
      int var6 = Math.max(1, (var2.getH() + 27) / 28);
      int var7 = ++var0.siteWindow;
      if (var7 >= var5 * var6) {
         return false;
      } else {
         float var8 = Math.min(var2.getX2() - 1, var2.getX() + 14 + var7 % var5 * 28);
         float var9 = Math.min(var2.getY2() - 1, var2.getY() + 14 + var7 / var5 * 28);
         var0.activity = WorldState.Activity.TRAVEL;
         route(var0, var1, new WorldState.Point(var8 + 0.5F, var9 + 0.5F, 0), var3);
         return true;
      }
   }

   private static void returnHome(WorldState.Group var0, WorldState.Actor var1, long var2) {
      WorldState.Base var4 = world.bases.get(var0.home);
      if (var4 == null) {
         var0.activity = WorldState.Activity.IDLE;
      } else {
         var0.returning = true;
         var0.activity = WorldState.Activity.RETURN;
         route(var0, var1, new WorldState.Point(var4.x, var4.y, var4.z), var2);
      }
   }

   private static void submit(float var0, float var1, RemoteWorldAccess.Work var2, Consumer<String> var3) {
      pending++;
      if (!RemoteWorldAccess.submit(var0, var1, var2, var1x -> {
         pending--;
         var3.accept(var1x);
      })) {
         pending--;
         var3.accept("Remote world service unavailable");
      }
   }

   private static List<OmniRuntime.Source> containers(BuildingDef var0) {
      ArrayList var1 = new ArrayList();
      byte var2 = 8;

      for (IsoChunk var4 : RemoteWorldAccess.chunks()) {
         for (int var5 = var4.minLevel; var5 <= var4.maxLevel; var5++) {
            for (int var6 = 0; var6 < var2; var6++) {
               for (int var7 = 0; var7 < var2; var7++) {
                  IsoGridSquare var8 = var4.getGridSquare(var7, var6, var5);
                  if (var8 != null
                     && (var0 == null || var8.getX() >= var0.getX() && var8.getX() < var0.getX2() && var8.getY() >= var0.getY() && var8.getY() < var0.getY2())) {
                     addSources(var8, var1);
                  }
               }
            }
         }
      }

      var1.sort(
         Comparator.<OmniRuntime.Source>comparingInt(var0x -> var0x.square.getZ())
            .thenComparingInt(var0x -> var0x.square.getX())
            .thenComparingInt(var0x -> var0x.square.getY())
            .thenComparingInt(var0x -> var0x.object.getObjectIndex())
      );
      return var1;
   }

   private static List<OmniRuntime.Source> storage(WorldState.Base var0, WorldState.Actor var1) {
      ArrayList var2 = new ArrayList();

      for (WorldState.Point var4 : var0.storage) {
         IsoGridSquare var5 = IsoWorld.instance.currentCell.getGridSquare((int)var4.x, (int)var4.y, var4.z);
         if (var5 != null) {
            addSources(var5, var2);
         }
      }

      return var2;
   }

   private static void addSources(IsoGridSquare var0, List<OmniRuntime.Source> var1) {
      for (int var2 = 0; var2 < var0.getObjects().size(); var2++) {
         IsoObject var3 = var0.getObjects().get(var2);

         for (int var4 = 0; var4 < var3.getContainerCount(); var4++) {
            if (var3.getContainerByIndex(var4) != null) {
               var1.add(new OmniRuntime.Source(var3, var4));
            }
         }
      }
   }

   private static WorldState.Point reachable(WorldState.Actor var0, IsoGridSquare var1) {
      for (int var2 = -1; var2 <= 1; var2++) {
         for (int var3 = -1; var3 <= 1; var3++) {
            if (Math.abs(var2) + Math.abs(var3) <= 1) {
               IsoGridSquare var4 = IsoWorld.instance.currentCell.getGridSquare(var1.getX() + var2, var1.getY() + var3, var1.getZ());
               if (var4 != null
                  && NavGrid.isWalkable(var4)
                  && (var2 == 0 || var3 == 0)
                  && (var4 == var1 || !var4.isBlockedTo(var1) && !var4.isWindowBlockedTo(var1))) {
                  NavPath var5 = NPCPathfinder.findPath((int)var0.npc.posX, (int)var0.npc.posY, (int)var0.npc.posZ, var4.getX(), var4.getY(), var4.getZ(), 3000);
                  if (var5 != null && var5.getLast() != null) {
                     return new WorldState.Point(var4.getX() + 0.5F, var4.getY() + 0.5F, var4.getZ());
                  }
               }
            }
         }
      }

      return null;
   }

   @Override
   public boolean shot(WorldState.Actor var1) {
      try {
         return WorldInventory.shot(var1);
      } catch (Exception var3) {
         fail("Inventory stopped: " + var3);
         return false;
      }
   }

   @Override
   public float danger(WorldState.Actor var1) {
      IsoMetaChunk var2 = IsoWorld.instance.metaGrid.getChunkDataFromTile((int)var1.npc.posX, (int)var1.npc.posY);
      if (var2 == null) {
         return 0.0F;
      } else {
         float var3 = Math.max(0.0F, Math.min(1.0F, (var2.getZombieIntensity(false) - 0.06F) / 11.94F));
         WorldState.Base var4 = world.bases.get(var1.home);
         return var4 != null && var4.contains(var1.npc.posX, var1.npc.posY) ? var3 * 0.1F : var3;
      }
   }

   @Override
   public void death(WorldState.Actor var1, String var2, long var3) {
      try {
         WorldTransfers.corpse(var1);
      } catch (Exception var6) {
         fail("Death persistence stopped: " + var6);
      }
   }

   public static boolean tickLive(IsoNPC var0, float var1, boolean var2) {
      WorldState.Actor var3 = world.actors.get(var0.getNPCData().npcId);
      if (enabled && var3 != null && !var3.playerResident && !INSTANCE.external(var3) && fault.isEmpty()) {
         WorldState.Group var4 = world.groups.get(var3.group);
         if (var4 == null) {
            return false;
         } else if (var2) {
            NPCTask var10 = liveTasks.remove(var3.npc.npcId);
            if (var10 != null && var0.getTaskRunner().getActiveTask() == var10) {
               var0.getTaskRunner().cancelActive(var0);
            }

            if (var10 != null) {
               var0.getTaskRunner().getTaskQueue().remove(var10);
            }

            return false;
         } else {
            NPCTask var5 = liveTasks.get(var3.npc.npcId);
            if (var5 == null
               || var5.status != NPCTask.Status.PENDING && var5.status != NPCTask.Status.RUNNING
               || var0.getTaskRunner().getActiveTask() != var5 && !var0.getTaskRunner().getTaskQueue().contains(var5)) {
               liveTasks.remove(var3.npc.npcId);
               if (var4.waypoint < var4.route.size()) {
                  WorldState.Point var6 = var4.route.get(var4.waypoint);
                  if (Math.hypot(var0.getX() - var6.x, var0.getY() - var6.y) < 1.5 && (int)var0.getZ() == var6.z) {
                     for (WorldState.Actor var8 : simulation.members(var4)) {
                        IsoNPC var9 = NPCManager.getInstance().getNPC(var8.npc.npcId);
                        if (var9 != null) {
                           NPCManager.getInstance().syncPhasingLocation(var9, var8.npc);
                        }
                     }

                     if (MetaSimulation.reached(simulation.members(var4), var6)) {
                        var4.waypoint++;
                     }

                     return true;
                  }

                  var5 = new NPCTask("MoveToSmart", var6.x, var6.y, var6.z).setExtra("source", "omni");
               } else if (var4.activity == WorldState.Activity.SCAVENGE) {
                  var5 = liveLoot(var0, var3, var4);
               }

               if (var5 != null) {
                  liveTasks.put(var3.npc.npcId, var5);
                  var0.getTaskRunner().addTask(var0, var5);
                  var0.getTaskRunner().tick(var0, var1);
                  return true;
               } else {
                  return var4.activity != WorldState.Activity.RAID;
               }
            } else {
               var0.getTaskRunner().tick(var0, var1);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static NPCTask liveLoot(IsoNPC var0, WorldState.Actor var1, WorldState.Group var2) {
      if (var2.returning) {
         return liveDeposit(var0, var1, var2);
      } else if (WorldInventory.weight(var0.getInventory()) >= 12.0F) {
         return null;
      } else {
         BuildingDef var3 = sites.get(var2.site);
         WorldState.Base var4 = world.bases.get(var2.targetBase);
         if (var3 == null && var4 == null) {
            return null;
         } else {
            Set var5 = searched.computeIfAbsent(var1.npc.npcId, var0x -> new HashSet<>());
            ArrayList<OmniRuntime.Source> var6 = new ArrayList();
            if (var4 != null) {
               var6.addAll(storage(var4, var1));
            } else {
               for (int var7 = Math.max(var3.getX(), (int)var0.getX() - 20); var7 < Math.min(var3.getX2(), (int)var0.getX() + 20); var7++) {
                  for (int var8 = Math.max(var3.getY(), (int)var0.getY() - 20); var8 < Math.min(var3.getY2(), (int)var0.getY() + 20); var8++) {
                     IsoGridSquare var9 = IsoWorld.instance.currentCell.getGridSquare(var7, var8, (int)var0.getZ());
                     if (var9 != null) {
                        addSources(var9, var6);
                     }
                  }
               }
            }

            var6.sort(Comparator.comparingDouble(var1x -> Math.hypot(var0.getX() - var1x.square.getX(), var0.getY() - var1x.square.getY())));
            var0.syncToData();

            for (OmniRuntime.Source var15 : var6) {
               String var16 = var15.square.getX()
                  + ":"
                  + var15.square.getY()
                  + ":"
                  + var15.square.getZ()
                  + ":"
                  + var15.object.getObjectIndex()
                  + ":"
                  + var15.index;
               if (!var5.contains(var16)) {
                  WorldState.Point var10 = reachable(var1, var15.square);
                  if (var10 == null) {
                     var5.add(var16);
                  } else {
                     if (Math.hypot(var0.getX() - var10.x, var0.getY() - var10.y) > 1.2) {
                        return new NPCTask("MoveToSmart", var10.x, var10.y, var10.z).setExtra("source", "omni");
                     }

                     ItemContainer var11 = var15.object.getContainerByIndex(var15.index);
                     if (!var11.isExplored()) {
                        ItemPickerJava.fillContainer(var11, null);
                        var11.setExplored(true);
                        var15.square.getChunk().flagForHotSave();
                     }

                     for (InventoryItem var13 : var11.getItems()) {
                        if (WorldInventory.useful(var13) && var0.getInventory().hasRoomFor(var0, var13)) {
                           return NPCItemTransferExecutor.takeFromContainer(var13, var11).setExtra("source", "omni");
                        }
                     }

                     var5.add(var16);
                  }
               }
            }

            return null;
         }
      }
   }

   private static NPCTask liveDeposit(IsoNPC var0, WorldState.Actor var1, WorldState.Group var2) {
      WorldState.Base var3 = world.bases.get(var2.home);
      if (var3 == null) {
         return null;
      } else {
         var0.syncToData();

         for (OmniRuntime.Source var5 : storage(var3, var1)) {
            WorldState.Point var6 = reachable(var1, var5.square);
            if (var6 != null) {
               ItemContainer var7 = var5.object.getContainerByIndex(var5.index);
               int var8 = 0;
               int var9 = 0;
               int var10 = 0;

               for (InventoryItem var12 : var0.getInventory().getItems()) {
                  if (!NPCItemTransferExecutor.isProtectedEquippedItem(var0, var12)
                     && !(var12 instanceof Clothing)
                     && !(var12 instanceof InventoryContainer)
                     && (!(var12 instanceof Food) || var8++ >= 3)
                     && (var12.getFluidContainerFromSelfOrWorldItem() == null || var9++ >= 2)
                     && (!(var12 instanceof HandWeapon) || var10++ >= 1)
                     && var7.hasRoomFor(var0, var12)
                     && var7.isItemAllowed(var12)) {
                     if (Math.hypot(var0.getX() - var6.x, var0.getY() - var6.y) > 1.2) {
                        return new NPCTask("MoveToSmart", var6.x, var6.y, var6.z).setExtra("source", "omni");
                     }

                     return NPCItemTransferExecutor.storeInContainer(var12, var7).setExtra("source", "omni");
                  }
               }
            }
         }

         return null;
      }
   }

   public static void fail(String var0) {
      if (fault.isEmpty()) {
         System.err.println("[NPCFW Omni] " + var0);
      }

      fault = var0;
   }

   public static String validateRemote(String var0) {
      WorldState.Actor var1 = world.actors.get(var0);
      if (enabled
         && canTransact()
         && pending <= 0
         && var1 != null
         && !var1.npc.isDead
         && var1.mode == WorldState.Mode.META
         && !controlled(var1)
         && !(distanceToPlayer(var1.npc.posX, var1.npc.posY) < IsoChunkMap.chunkWidthInTiles + 50)) {
         probe = "loading source";
         int[][] var2 = new int[][]{null};
         TreeSet var3 = new TreeSet();
         submit(
            var1.npc.posX,
            var1.npc.posY,
            () -> {
               if (var1.mode != WorldState.Mode.META) {
                  throw new IOException("NPC became live during the probe");
               } else {
                  Set var3x = itemIds(WorldInventory.get(var1));

                  for (OmniRuntime.Source var5 : containers(null)) {
                     if (!var5.object.getContainerByIndex(var5.index).isExplored()
                        && reachable(var1, var5.square) != null
                        && WorldTransfers.take(var1, var5.object, var5.index, 1, false, true) > 0) {
                        var2[0] = new int[]{var5.square.getX(), var5.square.getY(), var5.square.getZ(), var5.object.getObjectIndex(), var5.index};
                        break;
                     }
                  }

                  if (var2[0] == null) {
                     throw new IOException("No unexplored reachable container with usable loot");
                  } else {
                     var3.addAll(itemIds(WorldInventory.get(var1)));
                     var3.removeAll(var3x);
                     if (var3.isEmpty()) {
                        throw new IOException("No transferred item identity");
                     } else {
                        probe = "prepared transfer committed; reloading source";
                     }
                  }
               }
            },
            var3x -> {
               if (!var3x.isEmpty()) {
                  probe = "FAIL: " + var3x;
               } else {
                  int[] var4 = var2[0];
                  int var5 = var4[0];
                  int var6 = var4[1];
                  int var7 = var4[2];
                  int var8 = var4[3];
                  int var9 = var4[4];
                  byte var10 = 8;
                  if (IsoChunkMap.SharedChunks.containsKey((Math.floorDiv(var5, var10) << 16) + Math.floorDiv(var6, var10))) {
                     probe = "FAIL: source retained by another chunk owner";
                  } else {
                     submit(
                        var5,
                        var6,
                        () -> {
                           IsoGridSquare var7x = IsoWorld.instance.currentCell.getGridSquare(var5, var6, var7);
                           if (var7x != null && var8 < var7x.getObjects().size()) {
                              ItemContainer var8x = var7x.getObjects().get(var8).getContainerByIndex(var9);
                              if (var8x != null && var8x.isExplored() && Collections.disjoint(itemIds(var8x), var3)) {
                                 WorldTransfers.reconcile(var7x.getChunk());
                                 WorldTransfers.reconcile(var7x.getChunk());
                                 if (!Collections.disjoint(itemIds(var8x), var3)) {
                                    throw new IOException("Repeated recovery duplicated source items");
                                 } else {
                                    AtomicCheckpoint var9x = AtomicCheckpoint.read(path());
                                    boolean var10x = false;
                                    DataInputStream var11 = new DataInputStream(new ByteArrayInputStream(var9x.payload));

                                    try {
                                       int var12 = readNpcVersion(var11);
                                       var11.readUTF();
                                       var11.readUTF();
                                       int var13 = var11.readInt();

                                       for (int var14 = 0; var14 < var13; var14++) {
                                          NPCData var15 = NPCData.load(var11, var12);
                                          if (var15.npcId.equals(var0)) {
                                             var10x = itemIds(WorldInventory.decode(var15.inventoryData, var15.inventoryVersion())).containsAll(var3);
                                             break;
                                          }
                                       }
                                    } catch (Throwable var17) {
                                       try {
                                          var11.close();
                                       } catch (Throwable var16) {
                                          var17.addSuppressed(var16);
                                       }

                                       throw var17;
                                    }

                                    var11.close();
                                    if (!var10x) {
                                       throw new IOException("Checkpoint lost the transferred items");
                                    }
                                 }
                              } else {
                                 throw new IOException("World source did not recover the prepared transfer");
                              }
                           } else {
                              throw new IOException("Source did not reload");
                           }
                        },
                        var0xx -> {
                           probe = var0xx.isEmpty()
                              ? "PASS: native unload/reload, prepared-transfer recovery, repeated replay and NPC checkpoint identities"
                              : "FAIL: " + var0xx;
                           world.record(minute(), "remote validation: " + probe);
                           System.out.println("[NPCFW Omni] " + probe);
                        }
                     );
                  }
               }
            }
         );
         return result(true, "Remote validation queued; inspect npcfwOmniStatus()");
      } else {
         return result(false, "Select an offscreen Omni NPC with no pending operation");
      }
   }

   private static Set<Integer> itemIds(ItemContainer var0) {
      TreeSet var1 = new TreeSet();

      for (InventoryItem var3 : WorldInventory.items(var0)) {
         var1.add(var3.getID());
      }

      return var1;
   }

   private static int readNpcVersion(DataInputStream var0) throws IOException {
      int var1 = var0.readInt();
      if (var1 == 1) {
         return 24;
      } else if (var1 != 2) {
         throw new IOException("Unsupported Omni checkpoint");
      } else {
         int var2 = var0.readInt();
         if (var2 >= 24 && var2 <= NPCData.CURRENT_VERSION) {
            return var2;
         } else {
            throw new IOException("Unsupported NPC data version: " + var2);
         }
      }
   }

   public static String status() {
      int var0 = 0;

      for (WorldState.Actor var2 : world.actors.values()) {
         if (var2.mode == WorldState.Mode.LIVE) {
            var0++;
         }
      }

      return new JSONObject()
         .put("enabled", enabled)
         .put("loaded", loaded)
         .put("population", world.actors.size())
         .put("dead", world.dead.size())
         .put("live", var0)
         .put("peakBodies", peakBodies)
         .put("groups", world.groups.size())
         .put("generation", generation)
         .put("pending", pending)
         .put("remote", RemoteWorldAccess.status())
         .put("fault", fault)
         .put("pendingTransfers", WorldTransfers.pendingCount())
         .put("remoteValidation", probe)
         .put("backlogMinutes", simulation == null ? 0L : simulation.backlog)
         .put("tickMillis", simulation == null ? 0.0 : simulation.lastMillis)
         .put("peakTickMillis", simulation == null ? 0.0 : simulation.peakMillis)
         .put("history", new JSONArray(world.history))
         .toString();
   }

   public static void reset() {
      RemoteWorldAccess.reset();
      WorldTransfers.reset();
      WorldInventory.reset();
      world = new WorldState();
      simulation = null;
      loaded = false;
      loading = false;
      saving = false;
      fault = "";
      probe = "not run";
      generation = 0L;
      pending = 0;
      nextPhase = 0L;
      nextResidentCheck = 0L;
      peakBodies = 0;
      sites.clear();
      liveTasks.clear();
      searched.clear();
      NPCFactionRelations.restoreRelations(Collections.emptyMap());
   }

   private static final class Source {
      final IsoObject object;
      final int index;
      final IsoGridSquare square;

      Source(IsoObject var1, int var2) {
         this.object = var1;
         this.index = var2;
         this.square = var1.getSquare();
      }
   }
}
