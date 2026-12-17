package npcfw.data;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.Map.Entry;
import npcfw.ai.combat.CombatProfile;
import npcfw.ai.combat.RulesOfEngagement;
import npcfw.core.PartyFormation;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.guard.GuardJobConfig;

public class NPCData {
   public static final int CURRENT_VERSION = 28;
   public static final int MAX_PERCEPTION_JOURNAL_ENTRIES = 32;
   public static final int MAX_RELATIONSHIP_SUBJECTS = 32;
   public static final int MAX_RELATIONSHIP_MEMORIES_PER_SUBJECT = 4;
   public static final int MAX_RELATIONSHIP_MEMORIES_TOTAL = 24;
   public static final int MAX_CHARACTER_PROFILE_CODE_POINTS = 2000;
   public String npcId;
   public String displayName;
   public String characterProfile = "";
   public String combatCourage = "BALANCED";
   public String combatDiscipline = "TRAINED";
   public boolean isFemale;
   public int age;
   public float posX;
   public float posY;
   public float posZ;
   public boolean isDead;
   public float health;
   public double hoursSurvived;
   public double survivalLastWorldAgeHours = Double.NaN;
   public String factionId;
   public String classification = "INDEPENDENT";
   public String assignment = "WORLD";
   public String order = "NONE";
   public String safehouseJob = SafehouseJob.NONE.name();
   public boolean safehouseJobEnabled = true;
   public boolean haulerLootGround = false;
   public String currentSafehouseTask = "IDLE";
   public float guardX;
   public float guardY;
   public float guardZ;
   public GuardJobConfig guardJobConfig = new GuardJobConfig();
   public String roe = "mixed";
   public String stance = "defensive";
   public String followTargetNpcId;
   public int followPlayerIndex = -1;
   public String partyLinkGroupId = "PLAYER";
   public String partyFormation = "SINGLE_FILE";
   public float vehicleX;
   public float vehicleY;
   public int vehicleSeat = -1;
   public boolean vehicleRunning;
   public boolean wasSleeping;
   public String sleepKind = "";
   public int sleepSpotX;
   public int sleepSpotY;
   public int sleepSpotZ;
   public int sleepSpotSlot = -1;
   public boolean sleepAutomatic;
   public double sleepStartedWorldHours = Double.NaN;
   public float sleepWakeHour = -1.0F;
   public boolean hasMetaTarget;
   public float metaTargetX;
   public float metaTargetY;
   public String outfit;
   public String hairStyle;
   public String beardStyle;
   public int characterWorldVersion;
   // A remote inventory may be rewritten before the rest of a legacy character.
   public int inventoryWorldVersion;

   public int inventoryVersion() {
      if (inventoryWorldVersion > 0) return inventoryWorldVersion;
      return characterWorldVersion > 0 ? characterWorldVersion : zombie.iso.IsoWorld.getWorldVersion();
   }

   public static void checkVersion(int version) throws IOException {
      if (version < 1 || version > CURRENT_VERSION) throw new IOException("Unsupported NPC version: " + version);
   }
   public byte[] survivorDescData;
   public byte[] humanVisualData;
   public byte[] statsData;
   public byte[] bodyDamageData;
   public byte[] xpData;
   public byte[] knowledgeData;
   public String[] traitIds;
   public byte[] modDataData;
   public byte[] inventoryData;
   public String[] wornLocations;
   public int[] wornItemIndexes;
   public int primaryItemIndex = -1;
   public int secondaryItemIndex = -1;
   private final ArrayList<NPCData.ConversationExchange> conversationHistory = new ArrayList<>();
   private final ArrayList<NPCData.PerceptionJournalEntry> perceptionJournal = new ArrayList<>();
   private final HashMap<String, NPCData.RelationshipState> relationships = new HashMap<>();
   public NPCDirectOrderState directOrder;
   private final ArrayList<NPCDirectOrderState.Event> directOrderHistory = new ArrayList<>();
   public HashMap<String, Object> customData;

   public void addDirectOrderEvent(NPCDirectOrderState.Event var1) {
      this.directOrderHistory.add(var1);

      while (this.directOrderHistory.size() > 20) {
         this.directOrderHistory.remove(0);
      }
   }

   public List<NPCDirectOrderState.Event> getDirectOrderHistory() {
      return Collections.unmodifiableList(this.directOrderHistory);
   }

   public boolean isDead() {
      return this.isDead;
   }

   public float getPosX() {
      return this.posX;
   }

   public float getPosY() {
      return this.posY;
   }

   public float getPosZ() {
      return this.posZ;
   }

   public String getDisplayName() {
      return this.displayName;
   }

   public void addConversationExchange(String var1, String var2, String var3) {
      this.addConversationExchange(var1, var2, var3, Double.NaN, Float.NaN, Float.NaN, Float.NaN, "");
   }

   public void addConversationExchange(String var1, String var2, String var3, double var4, float var6, float var7, float var8, String var9) {
      if (var1 != null && !var1.isEmpty() && var2 != null && var3 != null) {
         this.conversationHistory.add(new NPCData.ConversationExchange(var1, var2, var3, var4, var6, var7, var8, clip(var9, 160)));
      }
   }

   public List<NPCData.ConversationExchange> getRecentConversation(String var1, int var2) {
      if (var1 != null && var2 > 0 && !this.conversationHistory.isEmpty()) {
         ArrayList var3 = new ArrayList();

         for (int var4 = this.conversationHistory.size() - 1; var4 >= 0 && var3.size() < var2; var4--) {
            NPCData.ConversationExchange var5 = this.conversationHistory.get(var4);
            if (var1.equals(var5.playerId)) {
               var3.add(var5);
            }
         }

         Collections.reverse(var3);
         return Collections.unmodifiableList(var3);
      } else {
         return Collections.emptyList();
      }
   }

   public List<NPCData.ConversationExchange> getConversationHistory() {
      return Collections.unmodifiableList(new ArrayList<>(this.conversationHistory));
   }

   public void rememberPerception(String var1, String var2, String var3, String var4, float var5, float var6, float var7, double var8, float var10) {
      if (var1 != null && !var1.isEmpty() && var4 != null && !var4.isEmpty()) {
         for (int var11 = this.perceptionJournal.size() - 1; var11 >= 0; var11--) {
            NPCData.PerceptionJournalEntry var12 = this.perceptionJournal.get(var11);
            if (var1.equals(var12.key) && safe(var2).equals(var12.subjectId)) {
               this.perceptionJournal.remove(var11);
            }
         }

         this.perceptionJournal
            .add(new NPCData.PerceptionJournalEntry(clip(var1, 160), clip(var2, 200), clip(var3, 80), clip(var4, 512), var5, var6, var7, var8, var10));

         while (this.perceptionJournal.size() > 32) {
            this.perceptionJournal.remove(0);
         }
      }
   }

   public List<NPCData.PerceptionJournalEntry> getRelevantPerceptions(String var1, double var2, int var4) {
      if (var4 > 0 && !this.perceptionJournal.isEmpty()) {
         ArrayList var5 = new ArrayList();

         for (int var6 = this.perceptionJournal.size() - 1; var6 >= 0 && var5.size() < var4; var6--) {
            NPCData.PerceptionJournalEntry var7 = this.perceptionJournal.get(var6);
            if (!var7.isExpired(var2) && (var7.subjectId.isEmpty() || var7.subjectId.equals(safe(var1)))) {
               var5.add(0, var7);
            }
         }

         return Collections.unmodifiableList(var5);
      } else {
         return Collections.emptyList();
      }
   }

   public List<NPCData.PerceptionJournalEntry> getPerceptionJournal() {
      return Collections.unmodifiableList(new ArrayList<>(this.perceptionJournal));
   }

   public NPCData.RelationshipState getRelationship(String var1, double var2) {
      NPCData.RelationshipState var4 = this.relationships.get(safe(var1));
      return var4 != null ? var4.copyAt(var2) : new NPCData.RelationshipState(safe(var1));
   }

   public List<NPCData.RelationshipState> getRelationships(double var1) {
      ArrayList var3 = new ArrayList();

      for (NPCData.RelationshipState var5 : this.relationships.values()) {
         var3.add(var5.copyAt(var1));
      }

      return Collections.unmodifiableList(var3);
   }

   public boolean applyRelationshipUpdate(String var1, int var2, int var3, int var4, int var5, String var6, int var7, String var8, int var9, double var10) {
      String var12 = clip(var1, 200);
      if (var12.isEmpty()) {
         return false;
      } else {
         String var13 = clip(var6, 32).toUpperCase(Locale.ROOT);
         int var14 = clamp(var2, -3, 3);
         int var15 = clamp(var3, -3, 3);
         int var16 = clamp(var4, -3, 3);
         int var17 = clamp(var5, -3, 3);
         String var18 = clip(cleanOneLine(var8), 180);
         boolean var19 = var14 != 0 || var15 != 0 || var16 != 0 || var17 != 0;
         if (var19 || var7 >= 2 && !var18.isEmpty()) {
            NPCData.RelationshipState var20 = this.relationships.get(var12);
            if (var20 == null) {
               this.evictOldestRelationshipIfFull();
               var20 = new NPCData.RelationshipState(var12);
               this.relationships.put(var12, var20);
            }

            var20.materializeFear(var10);
            double var21 = validElapsed(var10, var20.lastInteractionWorldHours);
            if (!Double.isNaN(var21) && var21 <= 24.0 && var20.lastMessageHash == var9) {
               var20.lastInteractionWorldHours = var10;
               return false;
            } else {
               if (!var13.isEmpty() && !"NEUTRAL".equals(var13) && var13.equals(var20.lastEvent) && !Double.isNaN(var21) && var21 <= 12.0) {
                  var14 /= 2;
                  var15 /= 2;
                  var16 /= 2;
                  var17 /= 2;
               }

               int var23 = var20.trust;
               int var24 = var20.warmth;
               int var25 = var20.respect;
               int var26 = var20.fear;
               var20.trust = clamp(var20.trust + var14, -100, 100);
               var20.warmth = clamp(var20.warmth + var15, -100, 100);
               var20.respect = clamp(var20.respect + var16, -100, 100);
               var20.fear = clamp(var20.fear + var17, 0, 100);
               if (var20.fear != var26) {
                  var20.fearChangedWorldHours = var10;
               }

               var20.lastInteractionWorldHours = var10;
               var20.lastEvent = var13;
               var20.lastMessageHash = var9;
               boolean var27 = var23 != var20.trust || var24 != var20.warmth || var25 != var20.respect || var26 != var20.fear;
               boolean var28 = var7 >= 2 && !var18.isEmpty();
               if (var28) {
                  var20.memories.add(new NPCData.RelationshipMemory(var13, clamp(var7, 2, 3), var18, var10));

                  while (var20.memories.size() > 4) {
                     var20.memories.remove(0);
                  }

                  this.trimRelationshipMemories();
               }

               return var27 || var28;
            }
         } else {
            return false;
         }
      }
   }

   private void evictOldestRelationshipIfFull() {
      if (this.relationships.size() >= 32) {
         String var1 = null;
         double var2 = Double.POSITIVE_INFINITY;

         for (Entry var5 : this.relationships.entrySet()) {
            double var6 = ((NPCData.RelationshipState)var5.getValue()).lastInteractionWorldHours;
            if (!Double.isFinite(var6)) {
               var6 = Double.NEGATIVE_INFINITY;
            }

            if (var1 == null || var6 < var2) {
               var1 = (String)var5.getKey();
               var2 = var6;
            }
         }

         if (var1 != null) {
            this.relationships.remove(var1);
         }
      }
   }

   private void trimRelationshipMemories() {
      while (this.relationshipMemoryCount() > 24) {
         NPCData.RelationshipState var1 = null;
         int var2 = -1;
         double var3 = Double.POSITIVE_INFINITY;

         for (NPCData.RelationshipState var6 : this.relationships.values()) {
            for (int var7 = 0; var7 < var6.memories.size(); var7++) {
               double var8 = var6.memories.get(var7).worldHours;
               if (!Double.isFinite(var8)) {
                  var8 = Double.NEGATIVE_INFINITY;
               }

               if (var1 == null || var8 < var3) {
                  var1 = var6;
                  var2 = var7;
                  var3 = var8;
               }
            }
         }

         if (var1 == null) {
            return;
         }

         var1.memories.remove(var2);
      }
   }

   private int relationshipMemoryCount() {
      int var1 = 0;

      for (NPCData.RelationshipState var3 : this.relationships.values()) {
         var1 += var3.memories.size();
      }

      return var1;
   }

   public NPCData(String var1, boolean var2) {
      this.npcId = UUID.randomUUID().toString();
      this.displayName = var1;
      this.isFemale = var2;
      this.age = 25;
      this.health = 1.0F;
      this.isDead = false;
      this.customData = new HashMap<>();
   }

   public NPCData(String var1, String var2, boolean var3) {
      this.npcId = var1;
      this.displayName = var2;
      this.isFemale = var3;
      this.age = 25;
      this.health = 1.0F;
      this.isDead = false;
      this.customData = new HashMap<>();
   }

   public void setPosition(float var1, float var2, float var3) {
      this.posX = var1;
      this.posY = var2;
      this.posZ = var3;
   }

   public void updateSurvivalTime(double var1) {
      if (!Double.isNaN(var1) && !Double.isInfinite(var1)) {
         if (!Double.isNaN(this.survivalLastWorldAgeHours) && !Double.isInfinite(this.survivalLastWorldAgeHours)) {
            double var3 = var1 - this.survivalLastWorldAgeHours;
            if (var3 > 0.0) {
               this.hoursSurvived += var3;
            }

            this.survivalLastWorldAgeHours = var1;
         } else {
            this.survivalLastWorldAgeHours = var1;
         }
      }
   }

   public void setCustom(String var1, Object var2) {
      this.customData.put(var1, var2);
   }

   public Object getCustom(String var1) {
      return this.customData.get(var1);
   }

   public String getCustomString(String var1, String var2) {
      Object var3 = this.customData.get(var1);
      return var3 instanceof String ? (String)var3 : var2;
   }

   public int getCustomInt(String var1, int var2) {
      Object var3 = this.customData.get(var1);
      return var3 instanceof Number ? ((Number)var3).intValue() : var2;
   }

   public float getCustomFloat(String var1, float var2) {
      Object var3 = this.customData.get(var1);
      return var3 instanceof Number ? ((Number)var3).floatValue() : var2;
   }

   public boolean getCustomBool(String var1, boolean var2) {
      Object var3 = this.customData.get(var1);
      return var3 instanceof Boolean ? (Boolean)var3 : var2;
   }

   @Override
   public String toString() {
      return "NPCData{" + this.displayName + " (" + this.npcId + ") at " + this.posX + "," + this.posY + "}";
   }

   public void save(DataOutputStream var1) throws IOException {
      var1.writeUTF(this.npcId != null ? this.npcId : "");
      var1.writeUTF(this.displayName != null ? this.displayName : "");
      var1.writeBoolean(this.isFemale);
      var1.writeInt(this.age);
      var1.writeFloat(this.posX);
      var1.writeFloat(this.posY);
      var1.writeFloat(this.posZ);
      var1.writeBoolean(this.isDead);
      var1.writeFloat(this.health);
      var1.writeUTF(this.factionId != null ? this.factionId : "");
      var1.writeUTF(this.outfit != null ? this.outfit : "");
      var1.writeBoolean(this.hasMetaTarget);
      var1.writeFloat(this.metaTargetX);
      var1.writeFloat(this.metaTargetY);
      var1.writeUTF(this.classification != null ? this.classification : "INDEPENDENT");
      var1.writeUTF(this.assignment != null ? this.assignment : "WORLD");
      var1.writeUTF(this.order != null ? this.order : "NONE");
      var1.writeUTF(SafehouseJob.normalizeId(this.safehouseJob));
      var1.writeBoolean(this.safehouseJobEnabled);
      var1.writeUTF(this.currentSafehouseTask != null ? this.currentSafehouseTask : "IDLE");
      var1.writeFloat(this.guardX);
      var1.writeFloat(this.guardY);
      var1.writeFloat(this.guardZ);
      var1.writeUTF(RulesOfEngagement.normalize(this.roe));
      var1.writeUTF(this.stance != null ? this.stance : "defensive");
      var1.writeUTF(this.followTargetNpcId != null ? this.followTargetNpcId : "");
      var1.writeInt(this.followPlayerIndex);
      var1.writeFloat(this.vehicleX);
      var1.writeFloat(this.vehicleY);
      var1.writeInt(this.vehicleSeat);
      var1.writeBoolean(this.vehicleRunning);
      var1.writeInt(this.characterWorldVersion);
      writeBytes(var1, this.survivorDescData);
      writeBytes(var1, this.humanVisualData);
      writeBytes(var1, this.statsData);
      writeBytes(var1, this.bodyDamageData);
      writeBytes(var1, this.xpData);
      writeBytes(var1, this.inventoryData);
      this.writeWornSlots(var1);
      var1.writeInt(this.primaryItemIndex);
      var1.writeInt(this.secondaryItemIndex);
      this.getGuardJobConfig().save(var1);
      var1.writeUTF(this.partyLinkGroupId != null ? this.partyLinkGroupId : "PLAYER");
      var1.writeDouble(Math.max(0.0, this.hoursSurvived));
      var1.writeDouble(this.survivalLastWorldAgeHours);
      writeStrings(var1, this.traitIds);
      writeBytes(var1, this.modDataData);
      var1.writeBoolean(this.haulerLootGround);
      var1.writeBoolean(this.wasSleeping);
      var1.writeUTF(this.sleepKind != null ? this.sleepKind : "");
      var1.writeInt(this.sleepSpotX);
      var1.writeInt(this.sleepSpotY);
      var1.writeInt(this.sleepSpotZ);
      var1.writeInt(this.sleepSpotSlot);
      var1.writeBoolean(this.sleepAutomatic);
      var1.writeDouble(this.sleepStartedWorldHours);
      var1.writeFloat(this.sleepWakeHour);
      writeBytes(var1, this.knowledgeData);
      var1.writeInt(this.conversationHistory.size());

      for (NPCData.ConversationExchange var3 : this.conversationHistory) {
         var1.writeUTF(var3.playerId);
         var1.writeUTF(var3.playerText);
         var1.writeUTF(var3.npcReply);
      }

      var1.writeInt(this.perceptionJournal.size());

      for (NPCData.PerceptionJournalEntry var11 : this.perceptionJournal) {
         var1.writeUTF(var11.key);
         var1.writeUTF(var11.subjectId);
         var1.writeUTF(var11.category);
         var1.writeUTF(var11.detail);
         var1.writeFloat(var11.x);
         var1.writeFloat(var11.y);
         var1.writeFloat(var11.z);
         var1.writeDouble(var11.observedWorldHours);
         var1.writeFloat(var11.lifetimeHours);
      }

      var1.writeInt(this.conversationHistory.size());

      for (NPCData.ConversationExchange var12 : this.conversationHistory) {
         var1.writeDouble(var12.worldHours);
         var1.writeFloat(var12.x);
         var1.writeFloat(var12.y);
         var1.writeFloat(var12.z);
         var1.writeUTF(var12.location);
      }

      ArrayList<String> var10 = new ArrayList<>(this.relationships.keySet());
      Collections.sort(var10);
      var1.writeInt(var10.size());

      for (String var4 : var10) {
         NPCData.RelationshipState var5 = this.relationships.get(var4);
         var1.writeUTF(var5.subjectId);
         var1.writeInt(var5.trust);
         var1.writeInt(var5.warmth);
         var1.writeInt(var5.respect);
         var1.writeInt(var5.fear);
         var1.writeDouble(var5.lastInteractionWorldHours);
         var1.writeDouble(var5.fearChangedWorldHours);
         var1.writeUTF(var5.lastEvent);
         var1.writeInt(var5.lastMessageHash);
         var1.writeInt(var5.memories.size());

         for (NPCData.RelationshipMemory var7 : var5.memories) {
            var1.writeUTF(var7.event);
            var1.writeInt(var7.importance);
            var1.writeUTF(var7.summary);
            var1.writeDouble(var7.worldHours);
         }
      }

      var1.writeBoolean(this.directOrder != null);
      if (this.directOrder != null) {
         this.directOrder.save(var1);
      }

      var1.writeInt(this.directOrderHistory.size());

      for (NPCDirectOrderState.Event var15 : this.directOrderHistory) {
         var15.save(var1);
      }

      var1.writeUTF(this.characterProfile != null ? this.characterProfile : "");
      var1.writeUTF(CombatProfile.courage(this.combatCourage).name());
      var1.writeUTF(CombatProfile.discipline(this.combatDiscipline).name());
      var1.writeUTF(PartyFormation.parse(this.partyFormation).name());
      var1.writeInt(this.inventoryWorldVersion);
   }

   public static NPCData load(DataInputStream var0) throws IOException {
      return load(var0, 1);
   }

   public static NPCData load(DataInputStream var0, int var1) throws IOException {
      checkVersion(var1);
      NPCData var2 = new NPCData("", false);
      var2.npcId = var0.readUTF();
      if (var2.npcId.isBlank()) throw new IOException("Missing NPC identity");
      var2.displayName = var0.readUTF();
      var2.isFemale = var0.readBoolean();
      var2.age = var0.readInt();
      var2.posX = var0.readFloat();
      var2.posY = var0.readFloat();
      var2.posZ = var0.readFloat();
      var2.isDead = var0.readBoolean();
      var2.health = var0.readFloat();
      String var3 = var0.readUTF();
      var2.factionId = var3.isEmpty() ? null : var3;
      String var4 = var0.readUTF();
      var2.outfit = var4.isEmpty() ? null : var4;
      var2.hasMetaTarget = var0.readBoolean();
      var2.metaTargetX = var0.readFloat();
      var2.metaTargetY = var0.readFloat();
      if (var1 >= 2) {
         var2.classification = emptyToDefault(var0.readUTF(), "INDEPENDENT");
         if (var1 >= 8) {
            var2.assignment = emptyToDefault(var0.readUTF(), defaultAssignment(var2.classification));
         } else {
            var2.assignment = defaultAssignment(var2.classification);
         }

         var2.order = emptyToDefault(var0.readUTF(), "NONE");
         if (var1 >= 9) {
            var2.safehouseJob = SafehouseJob.normalizeId(var0.readUTF());
            var2.safehouseJobEnabled = var0.readBoolean();
            var2.currentSafehouseTask = emptyToDefault(var0.readUTF(), "IDLE");
         } else {
            var2.safehouseJob = defaultSafehouseJob(var2.assignment, var2.order);
            var2.safehouseJobEnabled = true;
            var2.currentSafehouseTask = "IDLE";
         }

         var2.guardX = var0.readFloat();
         var2.guardY = var0.readFloat();
         var2.guardZ = var0.readFloat();
         var2.roe = RulesOfEngagement.migrate(var0.readUTF(), var1);
         if (var1 >= 7) {
            var2.stance = emptyToDefault(var0.readUTF(), "defensive");
         }
      }

      if (var1 >= 3) {
         String var5 = var0.readUTF();
         var2.followTargetNpcId = var5.isEmpty() ? null : var5;
         var2.followPlayerIndex = var0.readInt();
         if (var1 >= 6) {
            var2.vehicleX = var0.readFloat();
            var2.vehicleY = var0.readFloat();
            var2.vehicleSeat = var0.readInt();
            var2.vehicleRunning = var0.readBoolean();
         }

         var2.characterWorldVersion = var0.readInt();
         var2.survivorDescData = readBytes(var0);
         var2.humanVisualData = readBytes(var0);
         if (var1 >= 5) {
            var2.statsData = readBytes(var0);
            var2.bodyDamageData = readBytes(var0);
         }

         var2.xpData = readBytes(var0);
         var2.inventoryData = readBytes(var0);
         var2.readWornSlots(var0);
         var2.primaryItemIndex = var0.readInt();
         var2.secondaryItemIndex = var0.readInt();
      }

      if (var1 >= 10) {
         var2.guardJobConfig = GuardJobConfig.load(var0);
      } else {
         var2.guardJobConfig = new GuardJobConfig();
         var2.migrateLegacyGuardConfiguration();
      }

      if (var1 >= 11) {
         var2.partyLinkGroupId = emptyToDefault(var0.readUTF(), "PLAYER");
      } else {
         var2.partyLinkGroupId = "PLAYER";
      }

      if (var1 >= 12) {
         var2.hoursSurvived = Math.max(0.0, var0.readDouble());
         var2.survivalLastWorldAgeHours = var0.readDouble();
      } else {
         var2.hoursSurvived = 0.0;
         var2.survivalLastWorldAgeHours = Double.NaN;
      }

      if (var1 >= 13) {
         var2.traitIds = readStrings(var0, 4096);
         var2.modDataData = readBytes(var0);
      } else {
         var2.traitIds = null;
         var2.modDataData = null;
      }

      if (var1 >= 15) {
         var2.haulerLootGround = var0.readBoolean();
      } else {
         var2.haulerLootGround = false;
      }

      if (var1 >= 16) {
         var2.wasSleeping = var0.readBoolean();
         var2.sleepKind = var0.readUTF();
         var2.sleepSpotX = var0.readInt();
         var2.sleepSpotY = var0.readInt();
         var2.sleepSpotZ = var0.readInt();
         var2.sleepSpotSlot = var0.readInt();
         var2.sleepAutomatic = var0.readBoolean();
         var2.sleepStartedWorldHours = var0.readDouble();
         var2.sleepWakeHour = var0.readFloat();
      } else {
         var2.wasSleeping = false;
         var2.sleepKind = "";
         var2.sleepSpotSlot = -1;
         var2.sleepAutomatic = false;
         var2.sleepStartedWorldHours = Double.NaN;
         var2.sleepWakeHour = -1.0F;
      }

      var2.knowledgeData = var1 >= 17 ? readBytes(var0) : null;
      if (var1 >= 18) {
         int var12 = var0.readInt();
         if (var12 < 0 || var1 < 27 && var12 > 12) {
            throw new IOException("Invalid conversation history count: " + var12);
         }

         for (int var6 = 0; var6 < var12; var6++) {
            var2.conversationHistory.add(new NPCData.ConversationExchange(var0.readUTF(), var0.readUTF(), var0.readUTF()));
         }
      }

      if (var1 >= 19) {
         int var13 = var0.readInt();
         if (var13 < 0 || var13 > 32) {
            throw new IOException("Invalid perception journal count: " + var13);
         }

         for (int var17 = 0; var17 < var13; var17++) {
            var2.perceptionJournal
               .add(
                  new NPCData.PerceptionJournalEntry(
                     var0.readUTF(),
                     var0.readUTF(),
                     var0.readUTF(),
                     var0.readUTF(),
                     var0.readFloat(),
                     var0.readFloat(),
                     var0.readFloat(),
                     var0.readDouble(),
                     var0.readFloat()
                  )
               );
         }
      }

      if (var1 >= 20) {
         int var14 = var0.readInt();
         if (var14 != var2.conversationHistory.size()) {
            throw new IOException("Invalid conversation metadata count: " + var14);
         }

         for (int var18 = 0; var18 < var14; var18++) {
            NPCData.ConversationExchange var7 = var2.conversationHistory.get(var18);
            var2.conversationHistory
               .set(
                  var18,
                  new NPCData.ConversationExchange(
                     var7.playerId, var7.playerText, var7.npcReply, var0.readDouble(), var0.readFloat(), var0.readFloat(), var0.readFloat(), var0.readUTF()
                  )
               );
         }
      }

      if (var1 < 21) {
         var2.perceptionJournal.removeIf(var0x -> "overheard conversation".equalsIgnoreCase(var0x.category));
      }

      if (var1 >= 22) {
         int var15 = var0.readInt();
         if (var15 < 0 || var15 > 32) {
            throw new IOException("Invalid relationship count: " + var15);
         }

         int var19 = 0;

         for (int var21 = 0; var21 < var15; var21++) {
            String var8 = clip(var0.readUTF(), 200);
            NPCData.RelationshipState var9 = new NPCData.RelationshipState(var8);
            var9.trust = clamp(var0.readInt(), -100, 100);
            var9.warmth = clamp(var0.readInt(), -100, 100);
            var9.respect = clamp(var0.readInt(), -100, 100);
            var9.fear = clamp(var0.readInt(), 0, 100);
            var9.lastInteractionWorldHours = var0.readDouble();
            var9.fearChangedWorldHours = var0.readDouble();
            var9.lastEvent = clip(var0.readUTF(), 32);
            var9.lastMessageHash = var0.readInt();
            int var10 = var0.readInt();
            if (var10 < 0 || var10 > 4 || var19 + var10 > 24) {
               throw new IOException("Invalid relationship memory count: " + var10);
            }

            for (int var11 = 0; var11 < var10; var11++) {
               var9.memories
                  .add(
                     new NPCData.RelationshipMemory(
                        clip(var0.readUTF(), 32), clamp(var0.readInt(), 0, 3), clip(cleanOneLine(var0.readUTF()), 180), var0.readDouble()
                     )
                  );
            }

            var19 += var10;
            if (!var8.isEmpty()) {
               var2.relationships.put(var8, var9);
            }
         }
      }

      if (var1 >= 23) {
         if (var0.readBoolean()) {
            var2.directOrder = NPCDirectOrderState.load(var0);
         }

         int var16 = var0.readInt();
         if (var16 < 0 || var16 > 20) {
            throw new IOException("Invalid direct order history count");
         }

         for (int var20 = 0; var20 < var16; var20++) {
            var2.directOrderHistory.add(NPCDirectOrderState.Event.load(var0));
         }
      }

      if (var1 >= 24) {
         var2.characterProfile = limitProfile(var0.readUTF());
      }

      if (var1 >= 25) {
         var2.combatCourage = CombatProfile.courage(var0.readUTF()).name();
         var2.combatDiscipline = CombatProfile.discipline(var0.readUTF()).name();
      }

      if (var1 >= 26) {
         var2.partyFormation = PartyFormation.parse(var0.readUTF()).name();
      }

      var2.inventoryWorldVersion = var1 >= 28 ? var0.readInt() : var2.characterWorldVersion;
      if (var2.inventoryWorldVersion < 0 || var2.characterWorldVersion < 0)
         throw new IOException("Invalid NPC world version");
      return var2;
   }

   public static String limitProfile(String var0) {
      if (var0 == null) {
         return "";
      } else {
         String var1 = var0.replace('\u0000', ' ').trim();
         int var2 = var1.codePointCount(0, var1.length());
         return var2 <= 2000 ? var1 : var1.substring(0, var1.offsetByCodePoints(0, 2000));
      }
   }

   private static String safe(String var0) {
      return var0 != null ? var0 : "";
   }

   private static int clamp(int var0, int var1, int var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static double validElapsed(double var0, double var2) {
      return Double.isFinite(var0) && Double.isFinite(var2) && !(var0 < var2) ? var0 - var2 : Double.NaN;
   }

   private static String cleanOneLine(String var0) {
      String var1 = safe(var0);
      StringBuilder var2 = new StringBuilder();
      boolean var3 = false;

      for (int var4 = 0; var4 < var1.length(); var4++) {
         char var5 = var1.charAt(var4);
         if (!Character.isISOControl(var5) && !Character.isWhitespace(var5)) {
            if (var3) {
               var2.append(' ');
            }

            var2.append(var5);
            var3 = false;
         } else {
            var3 = var2.length() > 0;
         }
      }

      return var2.toString().trim();
   }

   private static String clip(String var0, int var1) {
      String var2 = safe(var0);
      return var2.length() <= var1 ? var2 : var2.substring(0, var1);
   }

   public GuardJobConfig getGuardJobConfig() {
      if (this.guardJobConfig == null) {
         this.guardJobConfig = new GuardJobConfig();
      }

      return this.guardJobConfig;
   }

   public void migrateLegacyGuardConfiguration() {
      GuardJobConfig var1 = this.getGuardJobConfig();
      if (SafehouseJob.fromString(this.safehouseJob) == SafehouseJob.GUARD && !var1.hasGuardPost()) {
         var1.ensureGuardPostAt(this.guardX, this.guardY, this.guardZ);
      }
   }

   private static String emptyToDefault(String var0, String var1) {
      return var0 != null && !var0.isEmpty() ? var0 : var1;
   }

   private static String defaultAssignment(String var0) {
      return !"COMPANION".equals(var0) && !"FACTION".equals(var0) ? "WORLD" : "ACTIVE_PARTY";
   }

   private static String defaultSafehouseJob(String var0, String var1) {
      return "BASE_RESIDENT".equals(var0) && "GUARD".equals(var1) ? SafehouseJob.GUARD.name() : SafehouseJob.NONE.name();
   }

   private static void writeBytes(DataOutputStream var0, byte[] var1) throws IOException {
      if (var1 != null && var1.length != 0) {
         var0.writeInt(var1.length);
         var0.write(var1);
      } else {
         var0.writeInt(-1);
      }
   }

   private static byte[] readBytes(DataInputStream var0) throws IOException {
      int var1 = var0.readInt();
      if (var1 < 0) {
         return null;
      } else if (var1 > 33554432) {
         throw new IOException("NPC snapshot blob too large: " + var1);
      } else {
         byte[] var2 = new byte[var1];
         var0.readFully(var2);
         return var2;
      }
   }

   private static void writeStrings(DataOutputStream var0, String[] var1) throws IOException {
      if (var1 == null) {
         var0.writeInt(-1);
      } else {
         var0.writeInt(var1.length);

         for (String var5 : var1) {
            var0.writeUTF(var5 != null ? var5 : "");
         }
      }
   }

   private static String[] readStrings(DataInputStream var0, int var1) throws IOException {
      int var2 = var0.readInt();
      if (var2 < 0) {
         return null;
      } else if (var2 > var1) {
         throw new IOException("Invalid NPC string array count: " + var2);
      } else {
         String[] var3 = new String[var2];

         for (int var4 = 0; var4 < var2; var4++) {
            var3[var4] = var0.readUTF();
         }

         return var3;
      }
   }

   private void writeWornSlots(DataOutputStream var1) throws IOException {
      int var2 = this.wornLocations != null && this.wornItemIndexes != null ? Math.min(this.wornLocations.length, this.wornItemIndexes.length) : 0;
      var1.writeInt(var2);

      for (int var3 = 0; var3 < var2; var3++) {
         var1.writeUTF(this.wornLocations[var3] != null ? this.wornLocations[var3] : "");
         var1.writeInt(this.wornItemIndexes[var3]);
      }
   }

   private void readWornSlots(DataInputStream var1) throws IOException {
      int var2 = var1.readInt();
      if (var2 >= 0 && var2 <= 512) {
         this.wornLocations = new String[var2];
         this.wornItemIndexes = new int[var2];

         for (int var3 = 0; var3 < var2; var3++) {
            this.wornLocations[var3] = var1.readUTF();
            this.wornItemIndexes[var3] = var1.readInt();
         }
      } else {
         throw new IOException("Invalid NPC worn slot count: " + var2);
      }
   }

   public static final class ConversationExchange {
      public final String playerId;
      public final String playerText;
      public final String npcReply;
      public final double worldHours;
      public final float x;
      public final float y;
      public final float z;
      public final String location;

      public ConversationExchange(String var1, String var2, String var3) {
         this(var1, var2, var3, Double.NaN, Float.NaN, Float.NaN, Float.NaN, "");
      }

      public ConversationExchange(String var1, String var2, String var3, double var4, float var6, float var7, float var8, String var9) {
         this.playerId = var1 != null ? var1 : "";
         this.playerText = var2 != null ? var2 : "";
         this.npcReply = var3 != null ? var3 : "";
         this.worldHours = var4;
         this.x = var6;
         this.y = var7;
         this.z = var8;
         this.location = var9 != null ? var9 : "";
      }
   }

   public static final class PerceptionJournalEntry {
      public final String key;
      public final String subjectId;
      public final String category;
      public final String detail;
      public final float x;
      public final float y;
      public final float z;
      public final double observedWorldHours;
      public final float lifetimeHours;

      public PerceptionJournalEntry(String var1, String var2, String var3, String var4, float var5, float var6, float var7, double var8, float var10) {
         this.key = NPCData.safe(var1);
         this.subjectId = NPCData.safe(var2);
         this.category = NPCData.safe(var3);
         this.detail = NPCData.safe(var4);
         this.x = var5;
         this.y = var6;
         this.z = var7;
         this.observedWorldHours = var8;
         this.lifetimeHours = var10;
      }

      public boolean isExpired(double var1) {
         return this.lifetimeHours > 0.0F && var1 >= this.observedWorldHours && var1 - this.observedWorldHours > this.lifetimeHours;
      }

      public float confidence(double var1) {
         return !(this.lifetimeHours <= 0.0F) && !(var1 <= this.observedWorldHours)
            ? Math.max(0.0F, 1.0F - (float)((var1 - this.observedWorldHours) / this.lifetimeHours))
            : 1.0F;
      }
   }

   public static final class RelationshipMemory {
      public final String event;
      public final int importance;
      public final String summary;
      public final double worldHours;

      private RelationshipMemory(String var1, int var2, String var3, double var4) {
         this.event = NPCData.safe(var1);
         this.importance = var2;
         this.summary = NPCData.safe(var3);
         this.worldHours = var4;
      }
   }

   public static final class RelationshipState {
      public final String subjectId;
      private int trust;
      private int warmth;
      private int respect;
      private int fear;
      private double lastInteractionWorldHours = Double.NaN;
      private double fearChangedWorldHours = Double.NaN;
      private String lastEvent = "";
      private int lastMessageHash;
      private final ArrayList<NPCData.RelationshipMemory> memories = new ArrayList<>();

      private RelationshipState(String var1) {
         this.subjectId = NPCData.safe(var1);
      }

      public int getTrust() {
         return this.trust;
      }

      public int getWarmth() {
         return this.warmth;
      }

      public int getRespect() {
         return this.respect;
      }

      public int getFear() {
         return this.fear;
      }

      public double getLastInteractionWorldHours() {
         return this.lastInteractionWorldHours;
      }

      public String getLastEvent() {
         return this.lastEvent;
      }

      public List<NPCData.RelationshipMemory> getMemories() {
         return Collections.unmodifiableList(new ArrayList<>(this.memories));
      }

      private NPCData.RelationshipState copyAt(double var1) {
         NPCData.RelationshipState var3 = new NPCData.RelationshipState(this.subjectId);
         var3.trust = this.trust;
         var3.warmth = this.warmth;
         var3.respect = this.respect;
         var3.fear = this.effectiveFear(var1);
         var3.lastInteractionWorldHours = this.lastInteractionWorldHours;
         var3.fearChangedWorldHours = this.fearChangedWorldHours;
         var3.lastEvent = this.lastEvent;
         var3.lastMessageHash = this.lastMessageHash;
         var3.memories.addAll(this.memories);
         return var3;
      }

      private int effectiveFear(double var1) {
         double var3 = NPCData.validElapsed(var1, this.fearChangedWorldHours);
         if (this.fear > 0 && !Double.isNaN(var3)) {
            long var5 = (long)Math.floor(var3 / 24.0);
            return var5 <= 0L ? this.fear : Math.max(0, this.fear - (int)Math.min((long)this.fear, var5));
         } else {
            return this.fear;
         }
      }

      private void materializeFear(double var1) {
         int var3 = this.effectiveFear(var1);
         if (var3 != this.fear) {
            this.fear = var3;
            this.fearChangedWorldHours = var1;
         }
      }
   }
}
