package npcfw.core;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.BufferOverflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.ai.NPCAssignment;
import npcfw.ai.NPCBehaviorTreeBuilder;
import npcfw.ai.NPCClassification;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatObservations;
import npcfw.ai.combat.CombatProfile;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.RulesOfEngagement;
import npcfw.conversation.LLMConversationService;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.data.NPCData;
import npcfw.nav.NavGrid;
import npcfw.omni.OmniRuntime;
import npcfw.omni.creator.OmniCreator;
import npcfw.safehouse.SafehouseFarmCareJob;
import npcfw.safehouse.SafehouseFarmProductionJob;
import npcfw.safehouse.SafehouseFarmerJob;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseLumberjackJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseSleepSystem;
import npcfw.safehouse.SafehouseWorkRestController;
import npcfw.safehouse.guard.GuardJobConfig;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.utils.NPCMovementUtil;
import npcfw.utils.NPCOutfitter;
import npcfw.utils.NameGenerator;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import zombie.GameTime;
import zombie.ZomboidFileSystem;
import zombie.characters.IsoPlayer;
import zombie.characters.SurvivorDesc;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.core.skinnedmodel.animation.AnimationPlayer;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.WeaponType;
import zombie.iso.IsoDirections;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoWorld;
import zombie.iso.fboRenderChunk.ObjectRenderInfo;
import zombie.scripting.objects.ItemBodyLocation;
import zombie.scripting.objects.ResourceLocation;
import zombie.vehicles.BaseVehicle;

public class NPCManager {
   private static final NPCManager INSTANCE = new NPCManager();
   private final HashMap<String, NPCData> allNPCData = new HashMap<>();
   private final HashMap<String, IsoNPC> phasedInNPCs = new HashMap<>();
   private final HashMap<String, NPCData> archivedNPCs = new HashMap<>();
   private static final int POOL_INITIAL_SIZE = 20;
   private static final int MAX_ACTIVE_PARTY_NPCS = 3;
   private static boolean unlimitedPartyMembers;
   private static final int FORCE_CORPSE_AFTER_TICKS = 180;
   private static final long VEHICLE_SEAT_RESTORE_RETRY_MS = 250L;
   private static final long VEHICLE_SEAT_RESTORE_TIMEOUT_MS = 15000L;
   private static final float VEHICLE_SEAT_RESTORE_RADIUS_SQ = 16.0F;
   private final ArrayList<IsoNPC> pool = new ArrayList<>();
   private final HashMap<IsoNPC, Integer> pendingDeathCleanup = new HashMap<>();
   private final HashMap<String, Long> pendingVehicleSeatRestores = new HashMap<>();
   private final HashMap<String, String> tickFailureSignatures = new HashMap<>();
   private final HashMap<String, Integer> tickFailureCounts = new HashMap<>();
   private final Set<AnimationPlayer> retiredAnimationPlayers = Collections.newSetFromMap(new WeakHashMap<>());
   private boolean poolInitialized = false;
   private long nextVehicleSeatRestoreMs;
   private static final String SAVE_FILE = "NPCFW_Data.bin";
   private static final int SAVE_MAGIC = 1313882950;
   private static final int SAVE_VERSION = 27;

   public static NPCManager getInstance() {
      return INSTANCE;
   }

   private NPCManager() {
   }

   public void initPool() {
      if (!this.poolInitialized) {
         this.pool.clear();

         for (int var1 = 0; var1 < 20; var1++) {
            IsoNPC var2 = NPCPlayerFactory.create(false, 0.0F, 0.0F, 0.0F);
            if (var2 != null) {
               this.pool.add(var2);
            }
         }

         this.poolInitialized = true;
         DebugLog.log("[NPCFW] Object pool initialized with " + this.pool.size() + " IsoNPC instances");
      }
   }

   public void resetForNewGame() {
      CombatObservations.clear();
      OmniRuntime.reset();
      DebugLog.log("[NPCFW] Resetting framework state for new game session");
      LLMConversationService.getInstance().resetPending();
      NPCTraitCompatibility.resetCharacterTicks();
      NPCEquipmentLightSystem.reset();
      PartyCommandCoordinator.reset();
      NPCVehicleDriver.reset();
      SafehouseSleepSystem.reset();
      SafehouseWorkRestController.reset();
      SafehouseSocialSystem.reset();
      SafehouseLeisureSystem.reset();
      SafehouseFoodSystem.reset();
      SafehouseHaulerJob.reset();
      SafehouseLumberjackJob.reset();
      SafehouseFarmCareJob.reset();
      SafehouseFarmProductionJob.reset();
      SafehouseFarmerJob.reset();
      SafehouseGuardJob.reset();
      NPCPossession.discardForNewSession();

      for (IsoNPC var2 : new ArrayList<>(this.phasedInNPCs.values())) {
         try {
            unregisterFromPlayersSlot(var2);
            IsoWorld.instance.currentCell.getObjectList().remove(var2);
            var2.removeFromWorld();
            var2.removeFromSquare();
         } catch (Exception var4) {
         }
      }

      for (IsoNPC var6 : new ArrayList<>(this.pendingDeathCleanup.keySet())) {
         removeRuntimeBodyFromWorld(var6);
      }

      this.allNPCData.clear();
      this.phasedInNPCs.clear();
      this.archivedNPCs.clear();
      this.pendingDeathCleanup.clear();
      this.pendingVehicleSeatRestores.clear();
      this.nextVehicleSeatRestoreMs = 0L;
      this.tickFailureSignatures.clear();
      this.tickFailureCounts.clear();
      this.retiredAnimationPlayers.clear();
      this.pool.clear();
      this.poolInitialized = false;
      this.initPool();
   }

   private IsoNPC acquireFromPool(boolean var1) {
      while (!this.pool.isEmpty()) {
         IsoNPC var3 = this.pool.remove(this.pool.size() - 1);
         if (!this.hasRetiredAnimationPlayer(var3)) {
            prepareAsRuntimeNPC(var3);
            DebugLog.log("[NPCFW] Acquired from pool. Remaining: " + this.pool.size());
            return var3;
         }

         removeRuntimeBodyFromWorld(var3);
         DebugLog.log("[NPCFW] Discarded pooled IsoNPC with a corpse-owned AnimationPlayer");
      }

      DebugLog.log("[NPCFW] Pool empty, creating new IsoNPC");
      IsoNPC var2 = NPCPlayerFactory.create(var1, 0.0F, 0.0F, 0.0F);
      prepareAsRuntimeNPC(var2);
      return var2;
   }

   private void returnToPool(IsoNPC var1) {
      if (var1 != null) {
         PartyCommandCoordinator.cancel(var1, true);
         NPCDirectOrderController.detach(var1);
         NPCEquipmentLightSystem.release(var1);
         SafehouseSocialSystem.cancel(var1);
         SafehouseSleepSystem.release(var1);
         SafehouseFoodSystem.release(var1, "cook body recycled");
         unregisterFromPlayersSlot(var1);
         if (!var1.isDead() && !var1.isOnDeathDone() && !this.hasRetiredAnimationPlayer(var1)) {
            var1.resetForPool();
            var1.removeFromWorld();
            var1.removeFromSquare();
            IsoWorld.instance.currentCell.getObjectList().remove(var1);
            if (this.pool.size() < 32) {
               this.pool.add(var1);
            }

            DebugLog.log("[NPCFW] Returned to pool. Pool size: " + this.pool.size());
         } else {
            removeRuntimeBodyFromWorld(var1);
            this.pendingDeathCleanup.remove(var1);
            DebugLog.log("[NPCFW] Discarded dead/corpse-owned IsoNPC instead of returning it to the pool");
         }
      }
   }

   public NPCData spawn(String var1, boolean var2, float var3, float var4, float var5, String var6) {
      return this.spawnInFaction(var1, var2, var3, var4, var5, var6, null);
   }

   public NPCData spawnInFaction(String var1, boolean var2, float var3, float var4, float var5, String var6, String var7) {
      try {
         if (var1 == null || var1.isEmpty() || "Survivor".equalsIgnoreCase(var1)) {
            var1 = NameGenerator.generate(var2);
         }

         if (var6 == null || var6.isEmpty()) {
            var6 = "SURVIVOR";
         }

         NPCData var8 = new NPCData(var1, var2);
         var8.setPosition(var3, var4, var5);
         var8.outfit = var6;
         CombatProfile.preset(var8, var6);
         var8.factionId = NPCFactionRelations.normalizeFactionId(var7);
         var8.assignment = NPCAssignment.WORLD.name();
         IsoNPC var9 = NPCPlayerFactory.create(var2, var3, var4, var5);
         if (var9 == null) {
            return null;
         } else {
            prepareAsRuntimeNPC(var9);
            var9.setX(var3);
            var9.setY(var4);
            var9.setZ(var5);
            var9.setFemale(var2);
            var9.setUsername(var1);
            if (var9.getDescriptor() != null) {
               String[] var10 = var1.split(" ", 2);
               var9.getDescriptor().setForename(var10[0]);
               var9.getDescriptor().setSurname(var10.length > 1 ? var10[1] : "");
               var9.getDescriptor().setVoicePrefix(var2 ? "VoiceFemale" : "VoiceMale");
            }

            IsoGridSquare var12 = IsoWorld.instance.currentCell.getGridSquare((int)var3, (int)var4, (int)var5);
            var9.setCurrent(var12);
            var9.setSceneCulled(false);
            if (!IsoWorld.instance.currentCell.getObjectList().contains(var9)) {
               var9.addToWorld();
               IsoWorld.instance.currentCell.getObjectList().add(var9);
            }

            if (var12 != null && !var12.getMovingObjects().contains(var9)) {
               var12.getMovingObjects().add(var9);
            }

            var9.bindData(var8);
            var9.setBehaviorTree(NPCBehaviorTreeBuilder.buildTree());
            this.allNPCData.put(var8.npcId, var8);
            this.phasedInNPCs.put(var8.npcId, var9);
            NPCOutfitter.outfitFromString(var9, var6);
            var9.setPerkLevelDebug(Perks.Aiming, 5);
            var9.getXp().setXPToLevel(Perks.Aiming, 5);
            var9.resetModelNextFrame();
            registerInPlayersSlot(var9);
            DebugLog.log("[NPCFW] Spawned NPC: " + var8 + " with profile " + var6 + (var8.factionId != null ? " faction=" + var8.factionId : ""));
            return var8;
         }
      } catch (Exception var11) {
         DebugLog.log("[NPCFW] Failed to spawn NPC: " + var11.getMessage());
         var11.printStackTrace();
         return null;
      }
   }

   public NPCData spawnFromDesc(SurvivorDesc var1, float var2, float var3, float var4) {
      try {
         String var5 = var1.getForename() + " " + var1.getSurname();
         NPCData var6 = new NPCData(var5, var1.isFemale());
         var6.setPosition(var2, var3, var4);
         var6.outfit = "CUSTOM";
         var6.assignment = NPCAssignment.WORLD.name();
         IsoNPC var7 = NPCPlayerFactory.createFromDesc(var1, var2, var3, var4);
         if (var7 == null) {
            return null;
         } else {
            prepareAsRuntimeNPC(var7);
            var7.setUsername(var5);
            IsoGridSquare var8 = IsoWorld.instance.currentCell.getGridSquare((int)var2, (int)var3, (int)var4);
            var7.setCurrent(var8);
            var7.setSceneCulled(false);
            if (!IsoWorld.instance.currentCell.getObjectList().contains(var7)) {
               var7.addToWorld();
               IsoWorld.instance.currentCell.getObjectList().add(var7);
            }

            if (var8 != null && !var8.getMovingObjects().contains(var7)) {
               var8.getMovingObjects().add(var7);
            }

            var7.bindData(var6);
            var7.setBehaviorTree(NPCBehaviorTreeBuilder.buildTree());
            this.allNPCData.put(var6.npcId, var6);
            this.phasedInNPCs.put(var6.npcId, var7);

            try {
               if (var1.getCharacterProfession() != null && var7.getDescriptor() != null) {
                  var7.getDescriptor().setCharacterProfession(var1.getCharacterProfession());
               }
            } catch (Exception var11) {
               DebugLog.log("[NPCFW] Profession apply failed for " + var5 + ": " + var11.getMessage());
            }

            try {
               var7.resetModelNextFrame();
            } catch (Exception var10) {
            }

            registerInPlayersSlot(var7);
            DebugLog.log(
               "[NPCFW] Spawned NPC from desc: "
                  + var5
                  + " profession="
                  + (var1.getCharacterProfession() != null ? var1.getCharacterProfession().getName() : "none")
            );
            return var6;
         }
      } catch (Exception var12) {
         DebugLog.log("[NPCFW] Failed to spawn NPC from desc: " + var12.getMessage());
         var12.printStackTrace();
         return null;
      }
   }

   public void despawn(String var1) {
      IsoNPC var2 = this.phasedInNPCs.remove(var1);
      if (var2 != null) {
         unregisterFromPlayersSlot(var2);
         this.returnToPool(var2);
      }

      this.allNPCData.remove(var1);
      DebugLog.log("[NPCFW] Despawned NPC: " + var1);
   }

   public void discardTemporaryNPC(IsoNPC var1) {
      if (var1 != null && var1.getModData().rawget("OmniCombatTest") != null) {
         String var2 = var1.getNPCId();

         try {
            if (var1.isDead() && !var1.isOnDeathDone()) {
               var1.die();
            }

            this.returnToPool(var1);
         } finally {
            removeRuntimeBodyFromWorld(var1);
            unregisterFromPlayersSlot(var1);
            this.pendingDeathCleanup.remove(var1);
            this.phasedInNPCs.remove(var2, var1);
            this.allNPCData.remove(var2);
            this.archivedNPCs.remove(var2);
         }
      }
   }

   public static void onNPCDeath(IsoNPC var0) {
      if (var0 != null) {
         INSTANCE.retireAnimationPlayer(var0);
         NPCEquipmentLightSystem.release(var0);
         SafehouseSocialSystem.cancel(var0);
         SafehouseSleepSystem.release(var0);
         SafehouseFoodSystem.release(var0, "cook died");
         NPCData var1 = var0.getNPCData();
         if (var1 != null) {
            var1.isDead = true;
            var1.posX = var0.getX();
            var1.posY = var0.getY();
            var1.posZ = var0.getZ();
            INSTANCE.phasedInNPCs.remove(var1.npcId, var0);
            INSTANCE.allNPCData.remove(var1.npcId);
            INSTANCE.archivedNPCs.put(var1.npcId, var1);
            OmniRuntime.died(var1);
         }

         INSTANCE.pendingDeathCleanup.putIfAbsent(var0, 0);
         unregisterFromPlayersSlot(var0);
         DebugLog.log("[NPCFW] NPC died: " + (var1 != null ? var1.displayName + " id=" + var1.npcId : var0.getUsername()));
      }
   }

   private void retireAnimationPlayer(IsoNPC var1) {
      try {
         if (var1 != null && var1.hasAnimationPlayer()) {
            this.retiredAnimationPlayers.add(var1.getAnimationPlayer());
         }
      } catch (Throwable var3) {
      }
   }

   private boolean hasRetiredAnimationPlayer(IsoNPC var1) {
      try {
         return var1 != null && var1.hasAnimationPlayer() && this.retiredAnimationPlayers.contains(var1.getAnimationPlayer());
      } catch (Throwable var3) {
         return false;
      }
   }

   public void tickDeathCleanup() {
      if (!this.pendingDeathCleanup.isEmpty()) {
         for (Entry var2 : new ArrayList<>(this.pendingDeathCleanup.entrySet())) {
            IsoNPC var3 = (IsoNPC)var2.getKey();
            if (var3 != null) {
               if (!var3.isDead()) {
                  this.pendingDeathCleanup.remove(var3);
               } else {
                  int var4 = (Integer)var2.getValue() + 1;
                  boolean var5 = var3.isOnDeathDone();
                  if (!var5 && var4 >= 180) {
                     try {
                        var3.die();
                        var5 = var3.isOnDeathDone();
                        DebugLog.log("[NPCFW] Forced stalled NPC corpse handoff after " + var4 + " ticks: " + var3.getUsername());
                     } catch (Throwable var7) {
                        if (var4 == 180) {
                           DebugLog.log("[NPCFW] Corpse handoff failed for " + var3.getUsername() + ": " + var7);
                           var7.printStackTrace();
                        }
                     }
                  }

                  if (!var5 && var4 < 360) {
                     this.pendingDeathCleanup.put(var3, var4);
                  } else {
                     if (!var3.isPossessed() || !NPCPossession.isControlledCharacter(var3)) {
                        clearPlayerSlotReferences(var3);
                     }

                     removeRuntimeBodyFromWorld(var3);
                     this.pendingDeathCleanup.remove(var3);
                     clampNumPlayers();
                  }
               }
            }
         }
      }
   }

   private static void removeRuntimeBodyFromWorld(IsoNPC var0) {
      if (var0 != null) {
         try {
            if (IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
               IsoWorld.instance.currentCell.getObjectList().remove(var0);
            }
         } catch (Throwable var4) {
         }

         try {
            var0.removeFromWorld();
         } catch (Throwable var3) {
         }

         try {
            var0.removeFromSquare();
         } catch (Throwable var2) {
         }
      }
   }

   public boolean isManagedRuntimeNPC(IsoNPC var1) {
      if (var1 != null && !var1.isDead() && !var1.isOnDeathDone()) {
         NPCData var2 = var1.getNPCData();
         return var2 != null && !var2.isDead && var2.npcId != null ? this.phasedInNPCs.get(var2.npcId) == var1 : false;
      } else {
         return false;
      }
   }

   private void purgeOrphanRuntimeBodies() {
      if (IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         int var1 = 0;

         for (IsoMovingObject var3 : new ArrayList<>(IsoWorld.instance.currentCell.getObjectList())) {
            if (var3 instanceof IsoNPC) {
               IsoNPC var4 = (IsoNPC)var3;
               if (!isCurrentInstance(var4) && !var4.isPossessed() && !NPCPossession.isControlledCharacter(var4) && !this.isManagedRuntimeNPC(var4)) {
                  clearPlayerSlotReferences(var4);
                  removeRuntimeBodyFromWorld(var4);
                  var1++;
               }
            }
         }

         if (var1 > 0) {
            clampNumPlayers();
            DebugLog.log("[NPCFW] Purged " + var1 + " orphan runtime NPC bod" + (var1 == 1 ? "y" : "ies"));
         }
      }
   }

   public void reportTickFailure(IsoNPC var1, Throwable var2) {
      String var3 = var1 != null && var1.getNPCId() != null ? var1.getNPCId() : "unknown-" + System.identityHashCode(var1);
      String var4 = var2 != null ? var2.getClass().getName() + ":" + var2.getMessage() : "unknown";
      String var5 = this.tickFailureSignatures.get(var3);
      int var6 = var4.equals(var5) ? this.tickFailureCounts.getOrDefault(var3, 0) + 1 : 1;
      this.tickFailureSignatures.put(var3, var4);
      this.tickFailureCounts.put(var3, var6);
      if (var6 <= 3 || var6 % 600 == 0) {
         DebugLog.log("[NPCFW] NPC tick failed id=" + var3 + " count=" + var6 + " cause=" + var4);
         if (var6 == 1 && var2 != null) {
            var2.printStackTrace();
         }
      }
   }

   public void clearTickFailure(IsoNPC var1) {
      if (var1 != null && var1.getNPCId() != null) {
         this.tickFailureSignatures.remove(var1.getNPCId());
         this.tickFailureCounts.remove(var1.getNPCId());
      }
   }

   public IsoNPC getNPC(String var1) {
      return this.phasedInNPCs.get(var1);
   }

   public NPCData getNPCData(String var1) {
      NPCData var2 = this.allNPCData.get(var1);
      return var2 != null ? var2 : this.archivedNPCs.get(var1);
   }

   public ArrayList<String> getPartyMemberIds() {
      TreeSet var1 = new TreeSet();

      for (Entry var3 : this.allNPCData.entrySet()) {
         NPCData var4 = (NPCData)var3.getValue();
         if (var4 != null && !var4.isDead) {
            IsoNPC var5 = this.phasedInNPCs.get(var3.getKey());
            if (var5 != null) {
               if (isLivePartyMember(var5)) {
                  var1.add((String)var3.getKey());
               }
            } else if (isActivePartyMember(var4)) {
               var1.add((String)var3.getKey());
            }
         }
      }

      for (Entry var7 : this.phasedInNPCs.entrySet()) {
         IsoNPC var8 = (IsoNPC)var7.getValue();
         if (var8 != null && isLivePartyMember(var8)) {
            var1.add((String)var7.getKey());
         }
      }

      return new ArrayList<>(var1);
   }

   private static boolean isLivePartyMember(IsoNPC var0) {
      return isActivePartyMember(var0);
   }

   public ArrayList<String> getPlayerFactionMemberIds() {
      TreeSet var1 = new TreeSet();

      for (Entry var3 : this.allNPCData.entrySet()) {
         NPCData var4 = (NPCData)var3.getValue();
         if (var4 != null && !var4.isDead && isPlayerFactionMember(var4)) {
            var1.add((String)var3.getKey());
         }
      }

      for (Entry var6 : this.phasedInNPCs.entrySet()) {
         IsoNPC var7 = (IsoNPC)var6.getValue();
         if (var7 != null && isPlayerFactionMember(var7)) {
            var1.add((String)var6.getKey());
         }
      }

      return new ArrayList<>(var1);
   }

   public ArrayList<String> getBaseResidentIds() {
      TreeSet var1 = new TreeSet();

      for (Entry var3 : this.allNPCData.entrySet()) {
         NPCData var4 = (NPCData)var3.getValue();
         if (var4 != null && !var4.isDead && isBaseResident(var4) && isPlayerFactionMember(var4)) {
            var1.add((String)var3.getKey());
         }
      }

      for (Entry var6 : this.phasedInNPCs.entrySet()) {
         IsoNPC var7 = (IsoNPC)var6.getValue();
         if (var7 != null && isBaseResident(var7) && isPlayerFactionMember(var7)) {
            var1.add((String)var6.getKey());
         }
      }

      return new ArrayList<>(var1);
   }

   public boolean setSafehouseJob(String var1, String var2) {
      NPCData var3 = this.getNPCData(var1);
      if (var3 != null && !var3.isDead && isPlayerFactionMember(var3)) {
         SafehouseJob var4 = SafehouseJob.fromString(var2);
         IsoNPC var5 = this.phasedInNPCs.get(var1);
         if (var4 == SafehouseJob.GUARD && !var3.getGuardJobConfig().hasGuardPost()) {
            float var6 = var5 != null ? var5.getX() : var3.posX;
            float var7 = var5 != null ? var5.getY() : var3.posY;
            float var8 = var5 != null ? var5.getZ() : var3.posZ;
            var3.getGuardJobConfig().ensureGuardPostAt(var6, var7, var8);
            var3.guardX = var6;
            var3.guardY = var7;
            var3.guardZ = var8;
         }

         var3.safehouseJob = var4.name();
         var3.safehouseJobEnabled = true;
         var3.currentSafehouseTask = "IDLE";
         if (var5 != null && isBaseResident(var3)) {
            var5.setBaseResidentJob(var4.name());
         }

         SafehouseFoodSystem.notifyMealAvailabilityChanged();
         return true;
      } else {
         return false;
      }
   }

   public String getSafehouseJob(String var1) {
      NPCData var2 = this.getNPCData(var1);
      return var2 != null ? SafehouseJob.normalizeId(var2.safehouseJob) : SafehouseJob.NONE.name();
   }

   public GuardJobConfig getGuardJobConfig(String var1) {
      NPCData var2 = this.editableGuardData(var1);
      return var2 != null ? var2.getGuardJobConfig() : null;
   }

   public boolean setGuardFocus(String var1, String var2) {
      NPCData var3 = this.editableGuardData(var1);
      GuardJobConfig.Focus var4 = GuardJobConfig.Focus.fromString(var2);
      if (var3 != null && var4 != null) {
         var3.getGuardJobConfig().setFocus(var4);
         return true;
      } else {
         return false;
      }
   }

   public boolean setGuardPostBounds(String var1, int var2, int var3, int var4, int var5, int var6) {
      NPCData var7 = this.editableGuardData(var1);
      if (var7 == null) {
         return false;
      } else {
         try {
            var7.getGuardJobConfig().setGuardPost(var2, var3, var4, var5, var6);
            return true;
         } catch (IllegalArgumentException var9) {
            return false;
         }
      }
   }

   public boolean clearGuardPost(String var1) {
      NPCData var2 = this.editableGuardData(var1);
      if (var2 == null) {
         return false;
      } else {
         var2.getGuardJobConfig().clearGuardPost();
         return true;
      }
   }

   public boolean setGuardPatrolRoute(String var1, List<GuardJobConfig.RouteTile> var2) {
      NPCData var3 = this.editableGuardData(var1);
      if (var3 == null) {
         return false;
      } else {
         try {
            var3.getGuardJobConfig().setPatrolRoute(var2);
            return true;
         } catch (IllegalArgumentException var5) {
            return false;
         }
      }
   }

   public boolean clearGuardPatrolRoute(String var1) {
      NPCData var2 = this.editableGuardData(var1);
      if (var2 == null) {
         return false;
      } else {
         var2.getGuardJobConfig().clearPatrolRoute();
         return true;
      }
   }

   public boolean setGuardFirearmSelection(String var1, String var2, int var3) {
      NPCData var4 = this.editableGuardData(var1);
      if (var4 == null) {
         return false;
      } else {
         try {
            GuardJobConfig var5 = var4.getGuardJobConfig();
            String var6 = var5.getSelectedFirearmType();
            var5.setSelectedFirearmType(var2);
            var5.setRequestedMagazineCount(var3);
            String var7 = var5.getSelectedFirearmType();
            if (var6 == null || !var6.trim().equalsIgnoreCase(var7.trim())) {
               var5.clearIssuedFirearm();
            }

            return true;
         } catch (IllegalArgumentException var8) {
            return false;
         }
      }
   }

   public boolean markGuardIssuedFirearm(String var1, int var2, String var3) {
      NPCData var4 = this.editableGuardData(var1);
      if (var4 == null) {
         return false;
      } else {
         try {
            var4.getGuardJobConfig().markIssuedFirearm(var2, var3);
            return true;
         } catch (IllegalArgumentException var6) {
            return false;
         }
      }
   }

   public boolean clearGuardIssuedFirearm(String var1) {
      NPCData var2 = this.editableGuardData(var1);
      if (var2 == null) {
         return false;
      } else {
         var2.getGuardJobConfig().clearIssuedFirearm();
         return true;
      }
   }

   private NPCData editableGuardData(String var1) {
      NPCData var2 = this.getNPCData(var1);
      return var2 != null && !var2.isDead && isPlayerFactionMember(var2) ? var2 : null;
   }

   public static String safehouseJobNameFor(NPCData var0) {
      if (var0 == null) {
         return SafehouseJob.NONE.name();
      } else {
         var0.safehouseJob = SafehouseJob.normalizeId(var0.safehouseJob);
         return var0.safehouseJob;
      }
   }

   public boolean hasActivePartySlot() {
      return unlimitedPartyMembers || this.getPartyMemberIds().size() < 3;
   }

   public static void setUnlimitedPartyMembers(boolean var0) {
      unlimitedPartyMembers = var0;
   }

   public static boolean isActivePartyMember(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0.isDead()) {
               return false;
            }
         } catch (Exception var4) {
         }

         NPCData var1 = var0.getNPCData();
         if (var1 != null) {
            return isActivePartyMember(var1);
         } else {
            try {
               Blackboard var2 = var0.getBlackboard();
               return var2 != null && var2.getClassification() != null ? var2.getClassification() == NPCClassification.COMPANION : false;
            } catch (Exception var3) {
               return false;
            }
         }
      }
   }

   public static boolean isActivePartyMember(NPCData var0) {
      return var0 != null && !var0.isDead ? isPlayerFactionMember(var0) && assignmentFor(var0) == NPCAssignment.ACTIVE_PARTY : false;
   }

   public static boolean isBaseResident(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         NPCData var1 = var0.getNPCData();
         return var1 != null && isBaseResident(var1);
      }
   }

   public static boolean isBaseResident(NPCData var0) {
      if (var0 != null && !var0.isDead) {
         NPCAssignment var1 = assignmentFor(var0);
         return var1 == NPCAssignment.BASE_RESIDENT
            || var1 == NPCAssignment.WORLD
               && OmniCreator.home(var0.npcId) != null
               && !isPlayerFactionMember(var0)
               && SafehouseManager.getInstance().getBaseForNPC(var0) != null;
      } else {
         return false;
      }
   }

   public static boolean isPlayerFactionMember(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         NPCData var1 = var0.getNPCData();
         return var1 != null ? isPlayerFactionMember(var1) : false;
      }
   }

   public static boolean isPlayerFactionMember(NPCData var0) {
      if (var0 != null && !var0.isDead) {
         String var1 = NPCFactionRelations.normalizeFactionId(var0.factionId);
         return var1 != null
            ? "PLAYER".equals(var1)
            : "PLAYER".equals(NPCFactionRelations.normalizeFactionId(var0.factionId))
               || assignmentFor(var0) == NPCAssignment.ACTIVE_PARTY
               || assignmentFor(var0) == NPCAssignment.BASE_RESIDENT;
      } else {
         return false;
      }
   }

   public static String assignmentNameFor(NPCData var0) {
      return assignmentFor(var0).name();
   }

   public static NPCAssignment assignmentFor(NPCData var0) {
      if (var0 == null) {
         return NPCAssignment.WORLD;
      } else {
         NPCClassification var1 = classificationFor(var0.classification);
         NPCAssignment var2 = NPCAssignment.fromString(var0.assignment, var1);
         var0.assignment = var2.name();
         return var2;
      }
   }

   private static NPCClassification classificationFor(String var0) {
      try {
         return NPCClassification.valueOf(defaultString(var0, "INDEPENDENT"));
      } catch (Exception var2) {
         return NPCClassification.INDEPENDENT;
      }
   }

   public Collection<IsoNPC> getPhasedInNPCs() {
      return new ArrayList<>(this.phasedInNPCs.values());
   }

   public ArrayList<NPCData> getAllNPCData() {
      return new ArrayList<>(this.allNPCData.values());
   }

   public int getPhasedInCount() {
      return this.phasedInNPCs.size();
   }

   public int getTotalCount() {
      return this.allNPCData.size();
   }

   public String getNpcId(IsoPlayer var1) {
      for (Entry var3 : this.phasedInNPCs.entrySet()) {
         if (var3.getValue() == var1) {
            return (String)var3.getKey();
         }
      }

      return null;
   }

   public void registerPersistentData(NPCData var1) {
      if (var1 != null && this.getNPCData(var1.npcId) == null) {
         this.allNPCData.put(var1.npcId, var1);
      } else {
         throw new IllegalArgumentException("Duplicate NPC identity");
      }
   }

   public void removePersistentData(String var1) {
      if (this.phasedInNPCs.containsKey(var1)) {
         throw new IllegalStateException("NPC still has a live body");
      } else {
         this.allNPCData.remove(var1);
         this.archivedNPCs.remove(var1);
      }
   }

   public ArrayList<NPCData> checkpointRecords() {
      SafehouseSocialSystem.prepareForSave();
      SafehouseLeisureSystem.prepareForSave();

      for (Entry var2 : this.phasedInNPCs.entrySet()) {
         NPCData var3 = this.allNPCData.get(var2.getKey());
         if (var3 != null) {
            this.snapshotRuntimeData((IsoNPC)var2.getValue(), var3);
            if (((IsoNPC)var2.getValue()).getInventory() != null && var3.inventoryData == null) {
               throw new IllegalStateException("Inventory snapshot failed for " + var3.npcId);
            }
         }
      }

      this.updateAllSurvivalTimes();
      TreeMap var4 = new TreeMap<>(this.archivedNPCs);
      var4.putAll(this.allNPCData);
      return new ArrayList<>(var4.values());
   }

   public void installCheckpoint(Collection<NPCData> var1, String var2) {
      NPCPossession.clearForLoad();
      repairPlayerSlotsForLoad();
      this.clearLoadedRuntimeNPCs();
      this.allNPCData.clear();
      this.archivedNPCs.clear();

      for (NPCData var4 : var1) {
         this.allNPCData.put(var4.npcId, var4);
         if (var4.isDead) {
            this.archivedNPCs.put(var4.npcId, var4);
         }
      }

      this.dropDataForExistingPlayerBodies(var2);
      this.restoreLoadedNPCs();
      repairPlayerSlotsForLoad();
      this.purgeOrphanRuntimeBodies();
      if (var2 != null && !var2.isEmpty()) {
         NPCPossession.scheduleControlRestoreAfterLoad(var2);
      }
   }

   public void snapshotPersistentBody(IsoNPC var1) {
      if (var1 != null && var1.getNPCData() != null) {
         this.snapshotRuntimeData(var1, var1.getNPCData());
      }
   }

   public IsoNPC createCreatorPreview(NPCData var1) {
      IsoNPC var2 = NPCPlayerFactory.create(var1.isFemale, var1.posX, var1.posY, var1.posZ);
      if (var2 == null) {
         throw new IllegalStateException("Character preview could not be created");
      } else {
         var2.bindData(var1);
         this.clearRuntimeEquipment(var2);
         if (!this.restoreCharacterSnapshot(var2, var1, true)) {
            var2.removeFromWorld();
            var2.removeFromSquare();
            throw new IllegalStateException("Character preview could not be restored");
         } else {
            var2.setHealth(var1.health);
            return var2;
         }
      }
   }

   public void save() {
      if (!OmniRuntime.saveIfActive()) {
         try {
            SafehouseSocialSystem.prepareForSave();
            SafehouseLeisureSystem.prepareForSave();
            String var1 = NPCPossession.getSaveRestoreNpcId();
            if (var1 == null) {
               var1 = "";
            }

            ArrayList<NPCData> var2 = new ArrayList();

            for (Entry var4 : this.phasedInNPCs.entrySet()) {
               IsoNPC var5 = (IsoNPC)var4.getValue();
               NPCData var6 = this.allNPCData.get(var4.getKey());
               if (var6 != null) {
                  if (var5.isPossessed()) {
                     DebugLog.log("[NPCFW] Snapshotting controlled NPC for restore-safe save: " + (String)var4.getKey());
                  }

                  this.snapshotRuntimeData(var5, var6);
               }
            }

            this.updateAllSurvivalTimes();

            for (NPCData var12 : this.allNPCData.values()) {
               if (var12 != null) {
                  var2.add(var12);
               }
            }

            File var11 = ZomboidFileSystem.instance.getFileInCurrentSave("NPCFW_Data.bin");

            try (DataOutputStream var13 = new DataOutputStream(new FileOutputStream(var11))) {
               var13.writeInt(1313882950);
               var13.writeInt(27);
               var13.writeInt(var2.size());
               var13.writeUTF(var1);

               for (NPCData var15 : var2) {
                  var15.save(var13);
               }
            }

            DebugLog.log("[NPCFW] Saved " + var2.size() + " NPCs." + (!var1.isEmpty() ? " Restore control=" + var1 : ""));
         } catch (Exception var9) {
            DebugLog.log("[NPCFW] Save error: " + var9.getMessage());
         }
      }
   }

   private void updateAllSurvivalTimes() {
      try {
         GameTime var1 = GameTime.getInstance();
         if (var1 == null) {
            return;
         }

         double var2 = var1.getWorldAgeHours();

         for (NPCData var5 : this.allNPCData.values()) {
            if (var5 != null && !var5.isDead) {
               var5.updateSurvivalTime(var2);
            }
         }
      } catch (Throwable var6) {
      }
   }

   public void load() {
      try {
         NPCPossession.clearForLoad();
         repairPlayerSlotsForLoad();
         File var1 = ZomboidFileSystem.instance.getFileInCurrentSave("NPCFW_Data.bin");
         if (!var1.exists()) {
            this.purgeOrphanRuntimeBodies();
            DebugLog.log("[NPCFW] No save file found, starting fresh.");
            return;
         }

         String var2 = "";
         DataInputStream var3 = new DataInputStream(new FileInputStream(var1));

         try {
            int var4 = var3.readInt();
            int var5;
            int var6;
            if (var4 == 1313882950) {
               var5 = var3.readInt();
               var6 = var3.readInt();
            } else {
               var5 = 1;
               var6 = var4;
            }

            if (var5 >= 4) {
               var2 = var3.readUTF();
            }

            this.clearLoadedRuntimeNPCs();
            this.allNPCData.clear();
            this.archivedNPCs.clear();

            for (int var7 = 0; var7 < var6; var7++) {
               NPCData var8 = NPCData.load(var3, var5);
               this.allNPCData.put(var8.npcId, var8);
               if (var8.isDead) {
                  this.archivedNPCs.put(var8.npcId, var8);
               }
            }
         } catch (Throwable var10) {
            try {
               var3.close();
            } catch (Throwable var9) {
               var10.addSuppressed(var9);
            }

            throw var10;
         }

         var3.close();
         this.dropDataForExistingPlayerBodies(var2);
         this.restoreLoadedNPCs();
         repairPlayerSlotsForLoad();
         this.purgeOrphanRuntimeBodies();
         if (var2 != null && !var2.isEmpty()) {
            NPCPossession.scheduleControlRestoreAfterLoad(var2);
         }

         DebugLog.log("[NPCFW] Loaded " + this.allNPCData.size() + " NPCs.");
      } catch (Exception var11) {
         DebugLog.log("[NPCFW] Load error: " + var11.getMessage());
      }
   }

   public void detachFromPersistence(IsoNPC var1, String var2) {
      if (var1 != null) {
         String var3 = this.getNpcId(var1);
         if (var3 == null || var3.isEmpty()) {
            var3 = var1.getNPCId();
         }

         try {
            var1.syncToData();
         } catch (Exception var5) {
         }

         if (var3 != null && !var3.isEmpty()) {
            OmniRuntime.releaseToPlayer(var3);
            this.phasedInNPCs.remove(var3);
            this.allNPCData.remove(var3);
            this.archivedNPCs.remove(var3);
            DebugLog.log("[NPCFW] Detached NPC from persistence (" + var2 + "): " + var3);
         }
      }
   }

   public void reattachRuntimeNPC(IsoNPC var1, String var2) {
      if (var1 != null) {
         NPCData var3 = var1.getNPCData();
         String var4 = var1.getNPCId();
         if (var3 == null) {
            String var5 = var1.getUsername();
            if (var5 == null || var5.isEmpty()) {
               var5 = "Survivor";
            }

            boolean var6 = false;

            try {
               var6 = var1.isFemale();
            } catch (Exception var10) {
            }

            var3 = var4 != null && !var4.isEmpty() ? new NPCData(var4, var5, var6) : new NPCData(var5, var6);
            var1.bindData(var3);
         }

         var4 = var3.npcId;
         if (var4 != null && !var4.isEmpty()) {
            var3.isDead = false;
            NPCPositionGuard.record(var3, var1.getX(), var1.getY(), var1.getZ());

            try {
               var1.syncToData();
            } catch (Exception var9) {
            }

            try {
               var1.setPhaseSuspended(false);
            } catch (Exception var8) {
            }

            if (var1.getBehaviorTree() == null) {
               var1.setBehaviorTree(NPCBehaviorTreeBuilder.buildTree());
            }

            this.allNPCData.put(var4, var3);
            this.phasedInNPCs.put(var4, var1);
            this.archivedNPCs.remove(var4);
            this.ensureWorldReady(var1);
            DebugLog.log("[NPCFW] Reattached runtime NPC (" + var2 + "): " + var4);
         }
      }
   }

   private void dropDataForExistingPlayerBodies(String var1) {
      if (IsoPlayer.players != null) {
         for (IsoPlayer var5 : IsoPlayer.players) {
            if (var5 instanceof IsoNPC) {
               IsoNPC var6 = (IsoNPC)var5;
               String var7 = var6.getNPCId();
               if (var7 != null && !var7.isEmpty()) {
                  if (this.sameNpcId(var7, var1)) {
                     NPCData var8 = this.allNPCData.get(var7);
                     if (var8 == null) {
                        var8 = this.createDataFromLoadedPlayerBody(var6);
                        if (var8 != null) {
                           this.allNPCData.put(var7, var8);
                           DebugLog.log("[NPCFW] Recreated missing restore NPC data from loaded player body: " + var7);
                        }
                     }

                     if (var8 != null) {
                        this.adoptLoadedPlayerBody(var6, var8);
                        DebugLog.log("[NPCFW] Kept restore NPC data bound to loaded player body: " + var7);
                     }
                  } else if (this.allNPCData.remove(var7) != null) {
                     OmniRuntime.releaseToPlayer(var7);
                     this.archivedNPCs.remove(var7);
                     this.phasedInNPCs.remove(var7);
                     DebugLog.log("[NPCFW] Removed NPC save data already occupied by player body: " + var7);
                  }
               }
            }
         }
      }
   }

   private boolean sameNpcId(String var1, String var2) {
      return var1 != null && var2 != null && !var1.isEmpty() && var1.equals(var2);
   }

   private NPCData createDataFromLoadedPlayerBody(IsoNPC var1) {
      if (var1 == null) {
         return null;
      } else {
         String var2 = var1.getNPCId();
         if (var2 != null && !var2.isEmpty()) {
            String var3 = var1.getUsername();
            SurvivorDesc var4 = var1.getDescriptor();
            if ((var3 == null || var3.isEmpty()) && var4 != null) {
               var3 = ((var4.getForename() != null ? var4.getForename() : "") + " " + (var4.getSurname() != null ? var4.getSurname() : "")).trim();
            }

            if (var3 == null || var3.isEmpty()) {
               var3 = "Survivor";
            }

            boolean var5 = var4 != null && var4.isFemale();
            NPCData var6 = new NPCData(var2, var3, var5);
            var6.outfit = "CUSTOM";
            NPCPositionGuard.record(var6, var1.getX(), var1.getY(), var1.getZ());
            var6.health = var1.getHealth();
            this.snapshotRuntimeData(var1, var6);
            return var6;
         } else {
            return null;
         }
      }
   }

   private void adoptLoadedPlayerBody(IsoNPC var1, NPCData var2) {
      if (var1 != null && var2 != null) {
         boolean var3 = NPCPossession.isControlledCharacter(var1);

         try {
            var2.isDead = var1.isDead();
         } catch (Exception var7) {
         }

         var2.health = var1.getHealth();
         NPCPositionGuard.record(var2, var1.getX(), var1.getY(), var1.getZ());
         var1.bindData(var2);
         var1.setBehaviorTree(NPCBehaviorTreeBuilder.buildTree());
         this.phasedInNPCs.put(var2.npcId, var1);
         this.ensureWorldReady(var1);
         if (var3) {
            try {
               var1.setPossessed(true);
            } catch (Exception var6) {
            }

            try {
               var1.setNpc(false);
            } catch (Exception var5) {
            }

            var1.playerIndex = 0;
            var1.setBlockMovement(false);
            var1.setIgnoreMovement(false);
            if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
               clearPlayerSlotReferences(var1);
               IsoPlayer.players[0] = var1;
            }

            IsoPlayer.setInstance(var1);
         }
      }
   }

   private void clearLoadedRuntimeNPCs() {
      this.pendingVehicleSeatRestores.clear();
      this.nextVehicleSeatRestoreMs = 0L;

      for (IsoNPC var2 : new ArrayList<>(this.phasedInNPCs.values())) {
         try {
            unregisterFromPlayersSlot(var2);
            this.returnToPool(var2);
         } catch (Exception var4) {
         }
      }

      this.phasedInNPCs.clear();
   }

   private void restoreLoadedNPCs() {
      for (NPCData var2 : new ArrayList<>(this.allNPCData.values())) {
         if (var2 != null && !var2.isDead && !this.phasedInNPCs.containsKey(var2.npcId) && !OmniRuntime.deferRestore(var2)) {
            this.restoreLoadedNPC(var2);
         }
      }

      this.restorePhasedInOrders();
   }

   public boolean phaseIn(String var1) {
      NPCData var2 = this.allNPCData.get(var1);
      if (var2 == null || var2.isDead) {
         return false;
      } else {
         return this.phasedInNPCs.containsKey(var1) ? true : this.restoreLoadedNPC(var2);
      }
   }

   public IsoNPC ensurePhasedIn(String var1) {
      if (var1 != null && !var1.isEmpty()) {
         IsoNPC var2 = this.phasedInNPCs.get(var1);
         if (var2 == null) {
            if (!this.phaseIn(var1)) {
               return null;
            }

            var2 = this.phasedInNPCs.get(var1);
         }

         if (var2 != null && !NPCVehicleDriver.isMetaOccupant(var2)) {
            this.ensureWorldReady(var2);
         }

         return var2;
      } else {
         return null;
      }
   }

   public IsoNPC ensureAvailableForControl(String var1) {
      if (var1 != null && !var1.isEmpty()) {
         IsoNPC var2 = this.phasedInNPCs.get(var1);
         if (var2 != null) {
            return var2;
         } else {
            NPCData var3 = this.allNPCData.get(var1);
            return isActivePartyMember(var3) && this.restoreLoadedNPC(var3, true) ? this.phasedInNPCs.get(var1) : null;
         }
      } else {
         return null;
      }
   }

   public boolean ensureWorldReady(IsoNPC var1) {
      return this.ensureWorldReady(var1, true);
   }

   public boolean ensureWorldReady(IsoNPC var1, boolean var2) {
      if (var1 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         boolean var3 = NPCPossession.isControlledCharacter(var1);
         if (var1.isDead() || var1.isOnDeathDone()) {
            return false;
         } else if (!var3 && !this.isManagedRuntimeNPC(var1)) {
            return false;
         } else {
            try {
               if (VehicleAccess.getCurrentVehicle(var1) != null) {
                  VehicleAccess.reconcilePassengerPosition(var1);
                  var1.setCurrentSquareFromPosition();
                  var1.setMovingSquareNow();
                  if (!IsoWorld.instance.currentCell.getObjectList().contains(var1)) {
                     var1.addToWorld();
                     IsoWorld.instance.currentCell.getObjectList().add(var1);
                  }

                  var1.setDoRender(true);
                  var1.setSceneCulled(false);
                  var1.setInvisible(false);
                  var1.setCollidable(false);
                  return true;
               } else {
                  IsoGridSquare var4 = var1.getCurrentSquare();
                  IsoGridSquare var5 = IsoWorld.instance
                     .currentCell
                     .getGridSquare((int)Math.floor(var1.getX()), (int)Math.floor(var1.getY()), NavGrid.levelOf(var1));
                  if (var5 == null) {
                     return false;
                  } else {
                     if (var4 != null && var4 != var5) {
                        var4.getMovingObjects().remove(var1);
                     }

                     var1.setCurrent(var5);
                     var1.setCurrentSquareFromPosition();
                     var1.setMovingSquareNow();
                     var1.ensureOnTile();
                     var5 = var1.getCurrentSquare();
                     if (var5 == null) {
                        return false;
                     } else {
                        var1.setDoRender(true);
                        var1.setSceneCulled(false);
                        var1.setInvisible(false);
                        var1.setCollidable(true);
                        if (var2) {
                           var1.setBlockMovement(false);
                        }

                        if (!IsoWorld.instance.currentCell.getObjectList().contains(var1)) {
                           var1.addToWorld();
                           IsoWorld.instance.currentCell.getObjectList().add(var1);
                        }

                        if (!var5.getMovingObjects().contains(var1)) {
                           var5.getMovingObjects().add(var1);
                        }

                        if (!VehicleAccess.hasTimedActions(var1) && !VehicleAccess.isVehicleTransitionActive(var1)) {
                           var1.resetModelNextFrame();
                        }

                        return true;
                     }
                  }
               }
            } catch (Exception var6) {
               DebugLog.log("[NPCFW] ensureWorldReady failed for " + var1 + ": " + var6.getMessage());
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static float[] localPlayerPoint() {
      try {
         IsoPlayer var0 = IsoPlayer.players != null && IsoPlayer.players.length > 0 ? IsoPlayer.players[0] : null;
         if (var0 == null) {
            var0 = IsoPlayer.getInstance();
         }

         return var0 != null && (!(var0 instanceof IsoNPC) || ((IsoNPC)var0).isPossessed()) ? new float[]{var0.getX(), var0.getY(), var0.getZ()} : null;
      } catch (Throwable var1) {
         return null;
      }
   }

   private static void applyGuardAnchor(Blackboard var0, NPCData var1) {
      float[] var2 = NPCPositionGuard.guardAnchor(var1);
      if (var2 == null) {
         var0.setGuardPosition(var1.guardX, var1.guardY, var1.guardZ);
      } else {
         var1.guardX = var2[0];
         var1.guardY = var2[1];
         var1.guardZ = var2[2];
         var0.setGuardPosition(var2[0], var2[1], var2[2]);
      }
   }

   public boolean recoverIfOffMap(IsoNPC var1, NPCData var2) {
      if (var1 == null || var2 == null || var1.isDead()) {
         return false;
      } else if (NPCPossession.isControlledCharacter(var1)) {
         return false;
      } else if (VehicleAccess.getCurrentVehicle(var1) != null) {
         return false;
      } else if (NPCPositionGuard.isUsable(var1.getX(), var1.getY(), var1.getZ())) {
         return false;
      } else {
         float[] var3 = NPCPositionGuard.recoveryPoint(var2, localPlayerPoint());
         if (var3 == null) {
            return false;
         } else {
            DebugLog.log(
               "[NPCFW] NPC "
                  + var2.npcId
                  + " was off the map at "
                  + var1.getX()
                  + ","
                  + var1.getY()
                  + ","
                  + var1.getZ()
                  + "; moved back to "
                  + var3[0]
                  + ","
                  + var3[1]
                  + ","
                  + var3[2]
            );

            try {
               NPCMovementUtil.stopMovement(var1, true);
            } catch (Throwable var5) {
            }

            var1.setX(var3[0]);
            var1.setY(var3[1]);
            var1.setZ(var3[2]);
            var2.setPosition(var3[0], var3[1], var3[2]);
            var2.hasMetaTarget = false;
            this.ensureWorldReady(var1);
            return true;
         }
      }
   }

   public void syncPhasingLocation(IsoNPC var1, NPCData var2) {
      if (var1 != null && var2 != null) {
         var1.syncToData();
         Object var3 = VehicleAccess.getCurrentVehicle(var1);
         if (var3 != null) {
            float var4 = VehicleAccess.getVehicleX(var3);
            float var5 = VehicleAccess.getVehicleY(var3);
            float var6 = VehicleAccess.getVehicleZ(var3);
            if (NPCPositionGuard.record(var2, var4, var5, var6)) {
               var2.vehicleX = var4;
               var2.vehicleY = var5;
            }

            var2.vehicleSeat = VehicleAccess.getSeat(var3, var1);
            var2.vehicleRunning = VehicleAccess.isEngineRunning(var3);
            var2.hasMetaTarget = false;
         } else if (!this.pendingVehicleSeatRestores.containsKey(var2.npcId)) {
            NPCPositionGuard.record(var2, var1.getX(), var1.getY(), var1.getZ());
            var2.vehicleX = 0.0F;
            var2.vehicleY = 0.0F;
            var2.vehicleSeat = -1;
            var2.vehicleRunning = false;
         }
      }
   }

   public void phaseOut(String var1) {
      IsoNPC var2 = this.phasedInNPCs.get(var1);
      if (var2 != null) {
         NPCData var3 = this.allNPCData.get(var1);
         if (NPCVehicleDriver.isOrderedVehicleOccupant(var2)) {
            NPCVehicleDriver.snapshotMetaSeat(var2, var3);
         } else if (NPCPossession.isControlledCharacter(var2)) {
            this.syncPhasingLocation(var2, var3);
         } else if (VehicleAccess.getCurrentVehicle(var2) != null) {
            this.syncPhasingLocation(var2, var3);
         } else if (isActivePartyMember(var3)) {
            if (!var2.isPhaseSuspended()) {
               this.snapshotRuntimeData(var2, var3);
               var2.setPhaseSuspended(true);
               var2.setBlockMovement(true);
               var2.setDoRender(false);
               var2.setSceneCulled(true);
               var2.setCollidable(false);
            }
         } else {
            if (var3 != null) {
               this.snapshotRuntimeData(var2, var3);
               if (OmniRuntime.manages(var3) && var2.getInventory() != null && var3.inventoryData == null) {
                  throw new IllegalStateException("Inventory snapshot failed for " + var1);
               }
            }

            this.phasedInNPCs.remove(var1);
            unregisterFromPlayersSlot(var2);
            this.returnToPool(var2);
            DebugLog.log("[NPCFW] Phased out NPC: " + var1);
         }
      }
   }

   private boolean restoreLoadedNPC(NPCData var1) {
      return this.restoreLoadedNPC(var1, false);
   }

   private boolean restoreLoadedNPC(NPCData var1, boolean var2) {
      try {
         if (!NPCPositionGuard.repairForRestore(var1, localPlayerPoint())) {
            DebugLog.log("[NPCFW] Cannot restore " + var1.npcId + ": no usable position to place it at");
            return false;
         } else {
            int var3 = (int)Math.floor(var1.posX);
            int var4 = (int)Math.floor(var1.posY);
            int var5 = NavGrid.levelOf(var1.posZ);
            IsoGridSquare var6 = IsoWorld.instance.currentCell.getGridSquare(var3, var4, var5);
            if (var6 == null && !var2) {
               DebugLog.log("[NPCFW] Deferring restore for " + var1.npcId + ": square not loaded at " + var3 + "," + var4 + "," + var5);
               return false;
            } else {
               IsoNPC var7 = this.acquireFromPool(var1.isFemale);
               if (var7 == null) {
                  return false;
               } else {
                  prepareAsRuntimeNPC(var7);
                  this.clearRuntimeEquipment(var7);
                  var7.setX(var1.posX);
                  var7.setY(var1.posY);
                  var7.setZ(var1.posZ);
                  var7.setFemale(var1.isFemale);
                  var7.setUsername(var1.displayName);
                  var7.setCurrent(var6);
                  if (var6 != null) {
                     var7.setSceneCulled(false);
                     if (!IsoWorld.instance.currentCell.getObjectList().contains(var7)) {
                        var7.addToWorld();
                        IsoWorld.instance.currentCell.getObjectList().add(var7);
                     }

                     if (!var6.getMovingObjects().contains(var7)) {
                        var6.getMovingObjects().add(var7);
                     }
                  }

                  var7.bindData(var1);
                  var7.setHealth(var1.health > 0.0F ? var1.health : 1.0F);
                  var7.setBehaviorTree(NPCBehaviorTreeBuilder.buildTree());
                  if (OmniRuntime.manages(var1) && var1.humanVisualData == null && !"CUSTOM".equalsIgnoreCase(var1.outfit)) {
                     NPCOutfitter.outfitFromString(var7, var1.outfit != null ? var1.outfit : "SURVIVOR");
                  }

                  boolean var8 = this.restoreCharacterSnapshot(var7, var1);
                  String var9 = var1.outfit != null && !var1.outfit.isEmpty() ? var1.outfit : "SURVIVOR";
                  if (!var8 && !"CUSTOM".equalsIgnoreCase(var9)) {
                     NPCOutfitter.outfitFromString(var7, var9);
                  }

                  prepareAsRuntimeNPC(var7);
                  this.restoreBlackboardState(var7, var1);
                  Object var10 = var7.getModData().rawget("NPCFW_CreatorFacing");
                  if (var10 instanceof Number) {
                     var7.setDir(IsoDirections.fromIndex(((Number)var10).intValue()));
                  }

                  OmniRuntime.restore(var7);
                  this.phasedInNPCs.put(var1.npcId, var7);
                  if (var6 == null) {
                     var7.setPhaseSuspended(true);
                     var7.setBlockMovement(true);
                     var7.setDoRender(false);
                     var7.setSceneCulled(true);
                     var7.setCollidable(false);
                     DebugLog.log("[NPCFW] Restored remote party control body: " + var1.npcId);
                     return true;
                  } else {
                     registerInPlayersSlot(var7);
                     if (!this.restoreVehicleSeatState(var7, var1)) {
                        this.pendingVehicleSeatRestores.put(var1.npcId, System.currentTimeMillis() + 15000L);
                        var7.setBlockMovement(true);
                        DebugLog.log("[NPCFW] Deferred NPC vehicle seat restore: " + var1.npcId + " seat=" + var1.vehicleSeat);
                     }

                     if (var1.wasSleeping) {
                        SafehouseSleepSystem.beginResumeSleep(var7, var1);
                     }

                     var7.resetModelNextFrame();
                     return true;
                  }
               }
            }
         }
      } catch (Exception var11) {
         DebugLog.log("[NPCFW] Failed to restore saved NPC " + var1.npcId + ": " + var11.getMessage());
         return false;
      }
   }

   public void beginVehicleSeatRestoreForControl(IsoNPC var1) {
      if (var1 != null && VehicleAccess.getCurrentVehicle(var1) == null) {
         NPCData var2 = var1.getNPCData();
         if (var2 != null && var2.vehicleSeat >= 0 && !this.pendingVehicleSeatRestores.containsKey(var2.npcId)) {
            this.pendingVehicleSeatRestores.put(var2.npcId, System.currentTimeMillis() + 15000L);
            var1.setBlockMovement(true);
         }
      }
   }

   private void restoreBlackboardState(IsoNPC var1, NPCData var2) {
      Blackboard var3 = var1.getBlackboard();

      try {
         var3.setClassification(NPCClassification.valueOf(defaultString(var2.classification, "INDEPENDENT")));
      } catch (Exception var10) {
         var3.setClassification(NPCClassification.INDEPENDENT);
      }

      NPCAssignment var4 = assignmentFor(var2);
      if (var4 == NPCAssignment.ACTIVE_PARTY) {
         var2.factionId = "PLAYER";
         var2.classification = NPCClassification.COMPANION.name();
         var3.setClassification(NPCClassification.COMPANION);
      } else if (var4 == NPCAssignment.BASE_RESIDENT) {
         if (NPCFactionRelations.normalizeFactionId(var2.factionId) == null) {
            var2.factionId = "PLAYER";
         }

         var2.classification = NPCClassification.FACTION.name();
         var3.setClassification(NPCClassification.FACTION);
      }

      String var5 = RulesOfEngagement.normalize(var2.roe);
      var2.roe = var5;
      var3.set("roe", var5);
      RulesOfEngagement.storeOn(var1, var5);
      CombatStance.set(var1, var3, var2.stance);

      Blackboard.OrderType var6;
      try {
         var6 = Blackboard.OrderType.valueOf(defaultString(var2.order, "NONE"));
      } catch (Exception var9) {
         var6 = Blackboard.OrderType.NONE;
      }

      SafehouseJob var7 = SafehouseJob.fromString(var2.safehouseJob);
      var2.safehouseJob = var7.name();
      if (var4 == NPCAssignment.BASE_RESIDENT) {
         var2.currentSafehouseTask = defaultString(var2.currentSafehouseTask, "IDLE");
         var6 = var2.safehouseJobEnabled && var7 == SafehouseJob.GUARD ? Blackboard.OrderType.GUARD : Blackboard.OrderType.NONE;
      }

      var3.clearVehicleOrder();
      var3.setFollowTarget(null);
      if (var6 == Blackboard.OrderType.FOLLOW && var4 == NPCAssignment.ACTIVE_PARTY) {
         IsoMovingObject var8 = this.resolveFollowTarget(var2, var1);
         if (var8 != null && var8 != var1) {
            var3.setClassification(NPCClassification.COMPANION);
            var3.setOrder(Blackboard.OrderType.FOLLOW);
            var3.setFollowTarget(var8);
         } else {
            var3.setOrder(Blackboard.OrderType.NONE);
         }
      } else if (var6 == Blackboard.OrderType.GUARD) {
         var3.setClassification(var4 == NPCAssignment.BASE_RESIDENT ? NPCClassification.FACTION : NPCClassification.COMPANION);
         var3.setOrder(Blackboard.OrderType.GUARD);
         applyGuardAnchor(var3, var2);
      } else if (var6 == Blackboard.OrderType.STAY) {
         var3.setClassification(var4 == NPCAssignment.BASE_RESIDENT ? NPCClassification.FACTION : NPCClassification.COMPANION);
         var3.setOrder(Blackboard.OrderType.STAY);
         applyGuardAnchor(var3, var2);
      } else {
         var3.setOrder(Blackboard.OrderType.NONE);
      }
   }

   private void restorePhasedInOrders() {
      for (Entry var2 : new ArrayList<>(this.phasedInNPCs.entrySet())) {
         NPCData var3 = this.allNPCData.get(var2.getKey());
         if (var3 != null) {
            this.restoreBlackboardState((IsoNPC)var2.getValue(), var3);
         }
      }
   }

   private IsoMovingObject resolveFollowTarget(NPCData var1, IsoNPC var2) {
      if (var1.followTargetNpcId != null && !var1.followTargetNpcId.isEmpty()) {
         IsoNPC var3 = this.phasedInNPCs.get(var1.followTargetNpcId);
         if (var3 != null && var3 != var2) {
            return var3;
         }
      }

      if (IsoPlayer.players != null) {
         int var5 = var1.followPlayerIndex;
         if (var5 >= 0 && var5 < IsoPlayer.players.length) {
            IsoPlayer var4 = IsoPlayer.players[var5];
            if (var4 != null && var4 != var2) {
               return var4;
            }
         }

         if (IsoPlayer.players.length > 0 && IsoPlayer.players[0] != null && IsoPlayer.players[0] != var2) {
            return IsoPlayer.players[0];
         }
      }

      return null;
   }

   private static String defaultString(String var0, String var1) {
      return var0 != null && !var0.isEmpty() ? var0 : var1;
   }

   private void snapshotRuntimeData(IsoNPC var1, NPCData var2) {
      if (var1 != null && var2 != null) {
         var1.syncToData();
         if (var1.getModData().rawget("NPCFW_CreatorFacing") != null) {
            var1.getModData().rawset("NPCFW_CreatorFacing", (double)var1.getDir().ordinal());
         }

         NPCTraitCompatibility.capture(var1, var2);
         var2.characterWorldVersion = IsoWorld.getWorldVersion();
         this.snapshotVehicleSeatState(var1, var2);
         SurvivorDesc var3 = var1.getDescriptor();
         if (var3 != null) {
            String var4 = ((var3.getForename() != null ? var3.getForename() : "") + " " + (var3.getSurname() != null ? var3.getSurname() : "")).trim();
            if (!var4.isEmpty()) {
               var2.displayName = var4;
            }

            var2.isFemale = var3.isFemale();
         }

         try {
            var2.survivorDescData = var3 != null ? writeSnapshot(var1x -> var3.save(var1x)) : null;
         } catch (Exception var12) {
            var2.survivorDescData = null;
            DebugLog.log("[NPCFW] Descriptor snapshot failed for " + var2.npcId + ": " + var12.getMessage());
         }

         try {
            var2.humanVisualData = var1.getHumanVisual() != null ? writeSnapshot(var1x -> var1.getHumanVisual().save(var1x)) : null;
         } catch (Exception var11) {
            var2.humanVisualData = null;
            DebugLog.log("[NPCFW] Visual snapshot failed for " + var2.npcId + ": " + var11.getMessage());
         }

         try {
            var2.statsData = var1.getStats() != null ? writeSnapshot(var1x -> var1.getStats().save(var1x)) : null;
         } catch (Exception var10) {
            var2.statsData = null;
            DebugLog.log("[NPCFW] Stats snapshot failed for " + var2.npcId + ": " + var10.getMessage());
         }

         try {
            var2.bodyDamageData = var1.getBodyDamage() != null ? writeSnapshot(var1x -> var1.getBodyDamage().save(var1x)) : null;
         } catch (Exception var9) {
            var2.bodyDamageData = null;
            DebugLog.log("[NPCFW] BodyDamage snapshot failed for " + var2.npcId + ": " + var9.getMessage());
         }

         try {
            var2.xpData = var1.getXp() != null ? writeSnapshot(var1x -> var1.getXp().save(var1x)) : null;
         } catch (Exception var8) {
            var2.xpData = null;
            DebugLog.log("[NPCFW] XP snapshot failed for " + var2.npcId + ": " + var8.getMessage());
         }

         try {
            var2.knowledgeData = writeSnapshot(var1::saveNPCFWKnowledge);
         } catch (Exception var7) {
            var2.knowledgeData = null;
            DebugLog.log("[NPCFW] Knowledge snapshot failed for " + var2.npcId + ": " + var7.getMessage());
         }

         try {
            var2.modDataData = var1.getModData() != null ? writeSnapshot(var1x -> var1.getModData().save(var1x)) : null;
         } catch (Exception var6) {
            var2.modDataData = null;
            DebugLog.log("[NPCFW] ModData snapshot failed for " + var2.npcId + ": " + var6.getMessage());
         }

         try {
            this.snapshotInventoryState(var1, var2);
         } catch (Exception var5) {
            var2.inventoryData = null;
            var2.wornLocations = null;
            var2.wornItemIndexes = null;
            var2.primaryItemIndex = -1;
            var2.secondaryItemIndex = -1;
            DebugLog.log("[NPCFW] Inventory snapshot failed for " + var2.npcId + ": " + var5.getMessage());
         }
      }
   }

   private void snapshotVehicleSeatState(IsoNPC var1, NPCData var2) {
      if (!NPCVehicleDriver.snapshotMetaSeat(var1, var2)) {
         var2.vehicleX = 0.0F;
         var2.vehicleY = 0.0F;
         var2.vehicleSeat = -1;
         var2.vehicleRunning = false;
         Object var3 = VehicleAccess.getCurrentVehicle(var1);
         if (var3 != null) {
            int var4 = VehicleAccess.getSeat(var3, var1);
            if (var4 >= 0) {
               var2.vehicleX = VehicleAccess.getVehicleX(var3);
               var2.vehicleY = VehicleAccess.getVehicleY(var3);
               var2.vehicleSeat = var4;
               var2.vehicleRunning = VehicleAccess.isEngineRunning(var3);
               NPCPositionGuard.record(var2, var2.vehicleX, var2.vehicleY, VehicleAccess.getVehicleZ(var3));
               var2.hasMetaTarget = false;
            }
         }
      }
   }

   private boolean restoreVehicleSeatState(IsoNPC var1, NPCData var2) {
      if (var1 != null && var2 != null && var2.vehicleSeat >= 0) {
         try {
            var1.savedVehicleX = var2.vehicleX;
            var1.savedVehicleY = var2.vehicleY;
            var1.savedVehicleSeat = (short)var2.vehicleSeat;
            var1.savedVehicleRunning = var2.vehicleRunning;
            IsoWorld.instance.currentCell.putInVehicle(var1);
            Object var3 = VehicleAccess.getCurrentVehicle(var1);
            if (var3 == null) {
               BaseVehicle var4 = this.nearestSavedVehicle(var2);
               if (var4 != null && var4.enterRSync(var2.vehicleSeat, var1, var4)) {
                  var3 = var4;
               }
            }

            if (var3 != null) {
               VehicleAccess.reconcilePassengerPosition(var1);
               var1.setCollidable(false);
               NPCVehicleDriver.repairLoadedVehicle(var3, var2.vehicleX, var2.vehicleY, var2.posZ);
               DebugLog.log("[NPCFW] Restored NPC vehicle seat: " + var2.npcId + " seat=" + var2.vehicleSeat);
               return true;
            }
         } catch (Exception var5) {
            DebugLog.log("[NPCFW] Vehicle seat restore failed for " + var2.npcId + ": " + var5.getMessage());
         }

         return false;
      } else {
         return true;
      }
   }

   private BaseVehicle nearestSavedVehicle(NPCData var1) {
      if (var1 != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         BaseVehicle var2 = null;
         float var3 = 16.0F;
         int var4 = NavGrid.levelOf(var1.posZ);

         for (BaseVehicle var6 : IsoWorld.instance.currentCell.getVehicles()) {
            if (var6 != null
               && var6.getId() != -1
               && NavGrid.levelOf(var6.getZ()) == var4
               && var6.isSeatInstalled(var1.vehicleSeat)
               && var6.getCharacter(var1.vehicleSeat) == null) {
               float var7 = var6.getX() - var1.vehicleX;
               float var8 = var6.getY() - var1.vehicleY;
               float var9 = var7 * var7 + var8 * var8;
               if (var9 <= var3) {
                  var2 = var6;
                  var3 = var9;
               }
            }
         }

         return var2;
      } else {
         return null;
      }
   }

   public boolean isPendingVehicleSeatRestore(IsoNPC var1) {
      return var1 != null && this.pendingVehicleSeatRestores.containsKey(var1.getNPCId());
   }

   public void tickVehicleSeatRestores() {
      if (!this.pendingVehicleSeatRestores.isEmpty()) {
         long var1 = System.currentTimeMillis();
         if (var1 >= this.nextVehicleSeatRestoreMs) {
            this.nextVehicleSeatRestoreMs = var1 + 250L;

            for (Entry var4 : new ArrayList<>(this.pendingVehicleSeatRestores.entrySet())) {
               String var5 = (String)var4.getKey();
               IsoNPC var6 = this.phasedInNPCs.get(var5);
               NPCData var7 = this.allNPCData.get(var5);
               if (var6 == null || var7 == null || var7.vehicleSeat < 0) {
                  this.pendingVehicleSeatRestores.remove(var5);
               } else if (VehicleAccess.getCurrentVehicle(var6) != null || this.restoreVehicleSeatState(var6, var7)) {
                  this.pendingVehicleSeatRestores.remove(var5);
                  var6.setBlockMovement(false);
               } else if (var1 >= (Long)var4.getValue()) {
                  this.pendingVehicleSeatRestores.remove(var5);
                  var7.vehicleSeat = -1;
                  var7.vehicleRunning = false;
                  var6.setBlockMovement(false);
                  DebugLog.log("[NPCFW] Saved vehicle did not load; released NPC " + var5 + " after bounded seat restore retries");
               }
            }
         }
      }
   }

   private void snapshotInventoryState(IsoNPC var1, NPCData var2) throws IOException {
      var2.inventoryData = null;
      var2.wornLocations = null;
      var2.wornItemIndexes = null;
      var2.primaryItemIndex = -1;
      var2.secondaryItemIndex = -1;
      if (var1.getInventory() != null) {
         ArrayList var3 = new ArrayList();
         var2.inventoryData = writeSnapshot(var2x -> {
            var3.clear();
            ArrayList var3x = var1.getInventory().save(var2x, var1);
            if (var3x != null) {
               var3.addAll(var3x);
            }
         });
         var2.primaryItemIndex = var3.indexOf(var1.getPrimaryHandItem());
         var2.secondaryItemIndex = var3.indexOf(var1.getSecondaryHandItem());
         ArrayList<String> var4 = new ArrayList();
         ArrayList var5 = new ArrayList();
         if (var1.getWornItems() != null) {
            var1.getWornItems().forEach(var3x -> {
               int var4x = var3.indexOf(var3x.getItem());
               if (var4x >= 0 && var3x.getLocation() != null) {
                  var4.add(var3x.getLocation().toString());
                  var5.add(var4x);
               }
            });
         }

         var2.wornLocations = var4.toArray(new String[0]);
         var2.wornItemIndexes = new int[var5.size()];

         for (int var6 = 0; var6 < var5.size(); var6++) {
            var2.wornItemIndexes[var6] = (Integer)var5.get(var6);
         }
      }
   }

   private boolean restoreCharacterSnapshot(IsoNPC var1, NPCData var2) {
      return this.restoreCharacterSnapshot(var1, var2, false);
   }

   private boolean restoreCharacterSnapshot(IsoNPC var1, NPCData var2, boolean var3) {
      int var4 = var2.characterWorldVersion > 0 ? var2.characterWorldVersion : IsoWorld.getWorldVersion();
      boolean var5 = false;
      if (var2.survivorDescData != null) {
         try {
            SurvivorDesc var6 = new SurvivorDesc(true);
            var6.load(ByteBuffer.wrap(var2.survivorDescData), var4, var1);
            var6.setInstance(var1);
            var1.setDescriptor(var6);
            var1.setFemale(var6.isFemale());
         } catch (Exception var13) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var13);
            }

            DebugLog.log("[NPCFW] Descriptor restore failed for " + var2.npcId + ": " + var13.getMessage());
         }
      }

      if (var2.humanVisualData != null && var1.getHumanVisual() != null) {
         try {
            var1.getHumanVisual().load(ByteBuffer.wrap(var2.humanVisualData), var4);
            if (var1.getDescriptor() != null && var1.getDescriptor().getHumanVisual() != null) {
               var1.getDescriptor().getHumanVisual().copyFrom(var1.getHumanVisual());
            }
         } catch (Exception var12) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var12);
            }

            DebugLog.log("[NPCFW] Visual restore failed for " + var2.npcId + ": " + var12.getMessage());
         }
      }

      if (var2.statsData != null && var1.getStats() != null) {
         try {
            var1.getStats().load(ByteBuffer.wrap(var2.statsData), var4);
         } catch (Exception var11) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var11);
            }

            DebugLog.log("[NPCFW] Stats restore failed for " + var2.npcId + ": " + var11.getMessage());
         }
      }

      if (var2.bodyDamageData != null && var1.getBodyDamage() != null) {
         try {
            var1.getBodyDamage().load(ByteBuffer.wrap(var2.bodyDamageData), var4);
         } catch (Exception var10) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var10);
            }

            DebugLog.log("[NPCFW] BodyDamage restore failed for " + var2.npcId + ": " + var10.getMessage());
         }
      }

      if (var2.xpData != null && var1.getXp() != null) {
         try {
            var1.getXp().load(ByteBuffer.wrap(var2.xpData), var4);
         } catch (Exception var9) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var9);
            }

            DebugLog.log("[NPCFW] XP restore failed for " + var2.npcId + ": " + var9.getMessage());
         }
      }

      if (var1.getModData() != null) {
         try {
            var1.getModData().wipe();
            if (var2.modDataData != null) {
               var1.getModData().load(ByteBuffer.wrap(var2.modDataData), var4);
            }
         } catch (Exception var8) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var8);
            }

            DebugLog.log("[NPCFW] ModData restore failed for " + var2.npcId + ": " + var8.getMessage());
         }
      }

      var1.clearNPCFWKnowledge();
      if (var2.knowledgeData != null) {
         try {
            var1.loadNPCFWKnowledge(ByteBuffer.wrap(var2.knowledgeData), var4);
         } catch (Exception var7) {
            if (var3) {
               throw new IllegalStateException("Character draft could not be restored", var7);
            }

            var1.clearNPCFWKnowledge();
            DebugLog.log("[NPCFW] Knowledge restore failed for " + var2.npcId + ": " + var7.getMessage());
         }
      }

      NPCTraitCompatibility.restore(var1, var2);
      if (var2.inventoryData != null) {
         var5 = this.restoreInventorySnapshot(var1, var2, var4);
      }

      return var5;
   }

   private boolean restoreInventorySnapshot(IsoNPC var1, NPCData var2, int var3) {
      try {
         this.clearRuntimeEquipment(var1);
         ArrayList var4 = var1.getInventory().load(ByteBuffer.wrap(var2.inventoryData), var3);
         if (var4 == null) {
            var4 = var1.getInventory().getItems();
         }

         this.restoreWornSlots(var1, var2, var4);
         var1.setPrimaryHandItem(this.itemAt(var4, var2.primaryItemIndex));
         var1.setSecondaryHandItem(this.itemAt(var4, var2.secondaryItemIndex));

         try {
            var1.setVariable("Weapon", WeaponType.getWeaponType(var1).getType());
         } catch (Exception var8) {
         }

         try {
            var1.getInventory().setDrawDirty(true);
         } catch (Exception var7) {
         }

         try {
            var1.onWornItemsChanged();
         } catch (Exception var6) {
         }

         return true;
      } catch (Exception var9) {
         DebugLog.log("[NPCFW] Inventory restore failed for " + var2.npcId + ": " + var9.getMessage());
         return false;
      }
   }

   private void restoreWornSlots(IsoNPC var1, NPCData var2, List<InventoryItem> var3) {
      if (var1.getWornItems() != null && var2.wornLocations != null && var2.wornItemIndexes != null) {
         int var4 = Math.min(var2.wornLocations.length, var2.wornItemIndexes.length);

         for (int var5 = 0; var5 < var4; var5++) {
            InventoryItem var6 = this.itemAt(var3, var2.wornItemIndexes[var5]);
            if (var6 != null) {
               try {
                  ItemBodyLocation var7 = ItemBodyLocation.get(ResourceLocation.of(var2.wornLocations[var5]));
                  if (var7 != null && (var1.getBodyLocationGroup() == null || var1.getBodyLocationGroup().getLocation(var7) != null)) {
                     var1.getWornItems().setItem(var7, var6);
                  }
               } catch (Exception var8) {
               }
            }
         }
      }
   }

   private InventoryItem itemAt(List<InventoryItem> var1, int var2) {
      return var1 != null && var2 >= 0 && var2 < var1.size() ? (InventoryItem)var1.get(var2) : null;
   }

   private void clearRuntimeEquipment(IsoNPC var1) {
      if (var1 != null) {
         try {
            var1.setPrimaryHandItem(null);
         } catch (Exception var7) {
         }

         try {
            var1.setSecondaryHandItem(null);
         } catch (Exception var6) {
         }

         try {
            if (var1.getWornItems() != null) {
               var1.getWornItems().clear();
            }
         } catch (Exception var5) {
         }

         try {
            if (var1.getInventory() != null) {
               var1.getInventory().clear();
            }
         } catch (Exception var4) {
         }

         try {
            var1.onWornItemsChanged();
         } catch (Exception var3) {
         }
      }
   }

   private static byte[] writeSnapshot(NPCManager.BufferWriter var0) throws IOException {
      for (short var1 = 8192; var1 <= 33554432; var1 *= 2) {
         ByteBuffer var2 = ByteBuffer.allocate(var1);

         try {
            var0.write(var2);
            byte[] var3 = new byte[var2.position()];
            var2.flip();
            var2.get(var3);
            return var3;
         } catch (BufferOverflowException var4) {
         }
      }

      throw new IOException("NPC snapshot exceeded 32MB");
   }

   public static void registerForPathfinding(IsoNPC var0) {
      registerInPlayersSlot(var0);
   }

   public static void clampNumPlayers() {
      try {
         if (PartyRestCoordinator.isControlSwitchBlocked()) {
            IsoPlayer.numPlayers = 1;
            return;
         }

         int var0 = 0;

         for (int var1 = 0; var1 < IsoPlayer.players.length; var1++) {
            IsoPlayer var2 = IsoPlayer.players[var1];
            if (var2 != null && !NPCPossession.isAIControlledOriginal(var2) && (!(var2 instanceof IsoNPC) || ((IsoNPC)var2).isPossessed())) {
               var0++;
            }
         }

         if (var0 < 1) {
            var0 = 1;
         }

         if (IsoPlayer.numPlayers != var0) {
            IsoPlayer.numPlayers = var0;
         }
      } catch (Exception var3) {
      }
   }

   public static void repairPlayerSlotsForLoad() {
      try {
         if (IsoPlayer.players == null || IsoPlayer.players.length == 0) {
            clampNumPlayers();
            return;
         }

         ArrayList var0 = new ArrayList();
         IsoPlayer var1 = null;

         try {
            var1 = IsoPlayer.getInstance();
         } catch (Exception var13) {
         }

         for (int var2 = 0; var2 < IsoPlayer.players.length; var2++) {
            IsoPlayer var3 = IsoPlayer.players[var2];
            IsoPlayer.players[var2] = null;
            if (var3 != null) {
               if (var3 instanceof IsoNPC) {
                  IsoNPC var4 = (IsoNPC)var3;
                  boolean var5 = var0.isEmpty() && (var2 == 0 || var3 == var1);
                  if (var5) {
                     try {
                        var4.setPossessed(true);
                     } catch (Exception var12) {
                     }

                     try {
                        var4.setNpc(false);
                     } catch (Exception var11) {
                     }

                     var4.playerIndex = 0;
                     var4.setBlockMovement(false);
                     var4.setIgnoreMovement(false);
                     var0.add(var4);
                     DebugLog.log("[NPCFW] Kept loaded IsoNPC as active player during load repair");
                  } else {
                     forceNonPlayerNPC(var4);
                     DebugLog.log("[NPCFW] Removed restored NPC from players[" + var2 + "] during load repair");
                  }
               } else if (!var0.contains(var3)) {
                  var0.add(var3);
               }
            }
         }

         if (var1 instanceof IsoNPC) {
            IsoNPC var15 = (IsoNPC)var1;
            if (var0.isEmpty()) {
               try {
                  var15.setPossessed(true);
               } catch (Exception var10) {
               }

               try {
                  var15.setNpc(false);
               } catch (Exception var9) {
               }

               var15.playerIndex = 0;
               var15.setBlockMovement(false);
               var15.setIgnoreMovement(false);
               var0.add(var15);
               DebugLog.log("[NPCFW] Kept current IsoNPC as active player during load repair");
            } else if (!var0.contains(var15)) {
               forceNonPlayerNPC(var15);
            }
         } else if (var1 != null && !var0.contains(var1)) {
            var0.add(0, var1);
         }

         for (int var16 = 0; var16 < var0.size() && var16 < IsoPlayer.players.length; var16++) {
            IsoPlayer var17 = (IsoPlayer)var0.get(var16);
            if (var17 instanceof IsoNPC) {
               try {
                  ((IsoNPC)var17).setPossessed(true);
               } catch (Exception var8) {
               }
            } else {
               try {
                  var17.setNpc(false);
               } catch (Exception var7) {
               }
            }

            var17.playerIndex = var16;
            var17.setBlockMovement(false);
            var17.setIgnoreMovement(false);
            IsoPlayer.players[var16] = var17;
            if (var16 == 0) {
               IsoPlayer.setInstance(var17);
            }
         }

         clampNumPlayers();
      } catch (Exception var14) {
         DebugLog.log("[NPCFW] Player slot load repair failed: " + var14.getMessage());
      }
   }

   static void clearPlayerSlotReferences(IsoPlayer var0) {
      if (var0 != null && IsoPlayer.players != null) {
         try {
            for (int var1 = 0; var1 < IsoPlayer.players.length; var1++) {
               if (IsoPlayer.players[var1] == var0) {
                  IsoPlayer.players[var1] = null;
               }
            }
         } catch (Exception var2) {
         }
      }
   }

   private static void prepareAsRuntimeNPC(IsoNPC var0) {
      if (var0 != null) {
         forceNonPlayerNPC(var0);
         var0.setDoRender(true);
         var0.setInvisible(false);
         var0.alphaForced = false;
         var0.neverDoneAlpha = false;

         for (int var1 = 0; var1 < 4; var1++) {
            var0.setAlphaAndTarget(var1, 1.0F);
            ObjectRenderInfo var2 = var0.getRenderInfo(var1);
            if (var2 != null) {
               var2.targetAlpha = 1.0F;
               var2.renderAlpha = 1.0F;
            }
         }

         clearPlayerSlotReferences(var0);
         if (isCurrentInstance(var0)) {
            IsoPlayer var3 = findFirstRealPlayer();
            if (var3 != null) {
               IsoPlayer.setInstance(var3);
            }
         }

         clampNumPlayers();
      }
   }

   private static void forceNonPlayerNPC(IsoNPC var0) {
      if (var0 != null) {
         try {
            var0.setPossessed(false);
         } catch (Exception var4) {
         }

         try {
            var0.setNpc(true);
         } catch (Exception var3) {
         }

         var0.playerIndex = 0;
         var0.setBlockMovement(false);

         try {
            NPCMovementUtil.stopMovement(var0);
            NPCMovementUtil.exitCombatStance(var0);
            var0.playerMoveDir.x = 0.0F;
            var0.playerMoveDir.y = 0.0F;
            var0.setJustMoved(false);
            var0.setIsAiming(false);
            var0.setDoShove(false);
            var0.setInitiateAttack(false);
            var0.isCharging = false;
         } catch (Exception var2) {
         }
      }
   }

   private static boolean isCurrentInstance(IsoPlayer var0) {
      try {
         return IsoPlayer.getInstance() == var0;
      } catch (Exception var2) {
         return false;
      }
   }

   private static IsoPlayer findFirstRealPlayer() {
      try {
         if (IsoPlayer.players != null) {
            for (int var0 = 0; var0 < IsoPlayer.players.length; var0++) {
               IsoPlayer var1 = IsoPlayer.players[var0];
               if (var1 != null && !(var1 instanceof IsoNPC)) {
                  return var1;
               }
            }
         }

         IsoPlayer var3 = IsoPlayer.getInstance();
         if (var3 != null && !(var3 instanceof IsoNPC)) {
            return var3;
         }
      } catch (Exception var2) {
      }

      return null;
   }

   private static void registerInPlayersSlot(IsoNPC var0) {
      clampNumPlayers();
   }

   static void unregisterFromPlayersSlot(IsoNPC var0) {
      if (var0 != null) {
         if (!var0.isDead() || !var0.isPossessed() || !NPCPossession.isControlledCharacter(var0)) {
            forceNonPlayerNPC(var0);
            if (IsoPlayer.players != null) {
               for (int var1 = 0; var1 < IsoPlayer.players.length; var1++) {
                  if (IsoPlayer.players[var1] == var0) {
                     IsoPlayer.players[var1] = null;
                     DebugLog.log("[NPCFW] Unregistered NPC from players[" + var1 + "]");
                  }
               }
            }

            if (isCurrentInstance(var0)) {
               IsoPlayer var4 = findFirstRealPlayer();
               if (var4 != null) {
                  try {
                     var4.setNpc(false);
                  } catch (Exception var3) {
                  }

                  var4.playerIndex = 0;
                  if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
                     clearPlayerSlotReferences(var4);
                     IsoPlayer.players[0] = var4;
                  }

                  IsoPlayer.setInstance(var4);
               }
            }

            clampNumPlayers();
         }
      }
   }

   @FunctionalInterface
   private interface BufferWriter {
      void write(ByteBuffer var1) throws IOException;
   }
}
