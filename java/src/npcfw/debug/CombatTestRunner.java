package npcfw.debug;

import java.awt.Desktop;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatProfile;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.RulesOfEngagement;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.data.NPCData;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import npcfw.utils.NPCOutfitter;
import npcfw.vehicle.VehicleAccess;
import org.json.JSONArray;
import org.json.JSONObject;
import zombie.GameTime;
import zombie.ZomboidFileSystem;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.skills.PerkFactory.Perk;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.core.Translator;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoDeadBody;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.network.GameClient;
import zombie.network.GameServer;
import zombie.ui.SpeedControls;

public final class CombatTestRunner {
   static final String TAG = "OmniCombatTest";
   static final String BLUE = "OMNI_TEST_BLUE";
   static final String RED = "OMNI_TEST_RED";
   private static CombatTestRunner.Run run;

   private CombatTestRunner() {
   }

   public static boolean active() {
      return run != null && run.active();
   }

   public static JSONObject state() {
      return run == null ? new JSONObject().put("state", "IDLE") : run.state();
   }

   public static JSONObject start(IsoPlayer var0, JSONObject var1) {
      if (active()) {
         return new JSONObject().put("error", "Busy");
      } else {
         try {
            CombatTestRunner.Config var2 = new CombatTestRunner.Config(var1);
            if (GameClient.client || GameServer.server) {
               throw new IllegalArgumentException("SinglePlayer");
            } else if (var0 == null || var0.isDead() || var0.getCell() == null) {
               throw new IllegalArgumentException("NoWorld");
            } else if (!CombatReplayRecorder.isRecording() && !"SAVING".equals(CombatReplayRecorder.state())) {
               validateArea(var0, var2);
               CombatTestRunner.Run var3 = new CombatTestRunner.Run(var0, var2);
               run = var3;
               var3.spawnRound();
               return var3.state();
            } else {
               throw new IllegalArgumentException("RecorderBusy");
            }
         } catch (Exception var4) {
            if (active()) {
               stop("ERROR", "SetupFailed");
            }

            System.out.println("[NPCFW] Combat test setup: " + var4);
            return new JSONObject().put("error", var4 instanceof IllegalArgumentException ? var4.getMessage() : "SetupFailed");
         }
      }
   }

   public static void stop(String var0, String var1) {
      if (active()) {
         CombatTestRunner.Run var2 = run;

         try {
            if ("RUNNING".equals(var2.phase) || "COUNTDOWN".equals(var2.phase)) {
               var2.finishRound(var1);
            }
         } catch (Exception var16) {
            if (var2.error.isEmpty()) {
               var2.error = "SaveFailed";
            }

            System.out.println("[NPCFW] Combat test stop: " + var16);
            var16.printStackTrace();
         } finally {
            try {
               var2.cleanup();
            } catch (Exception var15) {
               var2.error = "CleanupFailed";
               System.out.println("[NPCFW] Combat test cleanup: " + var15);
               var15.printStackTrace();
            }

            var2.phase = var0;
            var2.reason = var1;
            var2.observer = null;

            try {
               var2.write();
            } catch (Exception var14) {
               var2.error = "SaveFailed";
            }
         }
      }
   }

   public static void tick(IsoPlayer var0) {
      if (active()) {
         try {
            run.tick(var0);
         } catch (Exception var2) {
            System.out.println("[NPCFW] Combat test: " + var2);
            var2.printStackTrace();
            stop("ERROR", "RuntimeError");
         }
      }
   }

   public static boolean openResults() {
      try {
         if (run != null && Files.isDirectory(run.directory) && Desktop.isDesktopSupported()) {
            Desktop.getDesktop().open(run.directory.toFile());
            return true;
         } else {
            return false;
         }
      } catch (Exception var1) {
         return false;
      }
   }

   static void shot(IsoGameCharacter var0) {
      if (run != null && "RUNNING".equals(run.phase)) {
         for (CombatTestRunner.Fighter var4 : run.fighters) {
            if (var4 != null && var4.actor == var0) {
               var4.shots++;
               if (var4.firstShot < 0L) {
                  var4.firstShot = run.elapsed;
               }

               if (var0 instanceof IsoPlayer && ((IsoPlayer)var0).playerMoveDir != null && ((IsoPlayer)var0).playerMoveDir.getLengthSquared() > 1.0E-5F) {
                  var4.movingShots++;
               }
            }
         }
      }
   }

   static void hit(IsoGameCharacter var0, IsoMovingObject var1, boolean var2) {
      if (run != null && "RUNNING".equals(run.phase)) {
         for (CombatTestRunner.Fighter var6 : run.fighters) {
            if (var6 != null && var6.actor == var0) {
               if (var2) {
                  var6.hits++;
               }

               if (!run.owns(var1)) {
                  run.interference = true;
               }
            }
         }

         if (run.owns(var1) && !run.owns(var0)) {
            run.interference = true;
         }
      }
   }

   private static void validateArea(IsoPlayer var0, CombatTestRunner.Config var1) {
      for (int var2 = 0; var2 < 2; var2++) {
         IsoGridSquare var3 = var0.getCell().getGridSquare((int)Math.floor(var1.x[var2]), (int)Math.floor(var1.y[var2]), var1.z[var2]);
         if (var3 == null) {
            throw new IllegalArgumentException(var2 == 0 ? "UnloadedBlue" : "UnloadedRed");
         }

         if (!NavGrid.isNavigationFloor(var3)
            || !NavPath.corridorWalkable(var1.x[var2] - 0.2F, var1.y[var2], var1.x[var2] + 0.2F, var1.y[var2], var1.z[var2])
            || !NavPath.corridorWalkable(var1.x[var2], var1.y[var2] - 0.2F, var1.x[var2], var1.y[var2] + 0.2F, var1.z[var2])) {
            throw new IllegalArgumentException("Placement");
         }
      }

      spawnPoints(var0, var1);
   }

   static float[][] spawnPoints(IsoPlayer var0, CombatTestRunner.Config var1) {
      float[][] var2 = new float[var1.size()][3];

      for (int var3 = 0; var3 < var2.length; var3++) {
         int var4 = var1.side(var3);
         int var5 = var3 - (var4 == 0 ? 0 : var1.count[0]);
         boolean var6 = false;

         for (int var7 = 0; var7 < 65 && !var6 && (var5 != 0 || var7 <= 0); var7++) {
            float var8 = var1.x[var4];
            float var9 = var1.y[var4];
            if (var7 > 0) {
               int var10 = (var7 - 1) / 16 + 1;
               int var11 = (var7 - 1) % 16;
               var8 = (float)(var8 + Math.cos(var11 * Math.PI / 8.0) * var10);
               var9 = (float)(var9 + Math.sin(var11 * Math.PI / 8.0) * var10);
            }

            IsoGridSquare var14 = var0.getCell().getGridSquare((int)Math.floor(var8), (int)Math.floor(var9), var1.z[var4]);
            if (var14 != null
               && NavGrid.isNavigationFloor(var14)
               && NavPath.corridorWalkable(var8 - 0.2F, var9, var8 + 0.2F, var9, var1.z[var4])
               && NavPath.corridorWalkable(var8, var9 - 0.2F, var8, var9 + 0.2F, var1.z[var4])
               && NavPath.corridorWalkable(var1.x[var4], var1.y[var4], var8, var9, var1.z[var4])) {
               boolean var15 = false;

               for (int var12 = 0; var12 < var3; var12++) {
                  if (var2[var12][2] == var1.z[var4] && Math.hypot(var8 - var2[var12][0], var9 - var2[var12][1]) < 1.25) {
                     var15 = true;
                  }
               }

               for (IsoMovingObject var13 : var14.getMovingObjects()) {
                  if (var13 instanceof IsoGameCharacter && !((IsoGameCharacter)var13).isDead()) {
                     var15 = true;
                  }
               }

               if (!var15) {
                  var2[var3] = new float[]{var8, var9, var1.z[var4]};
                  var6 = true;
               }
            }
         }

         if (!var6) {
            throw new IllegalArgumentException("Placement");
         }
      }

      return var2;
   }

   static final class Config {
      final JSONObject json;
      final float[] x = new float[2];
      final float[] y = new float[2];
      final int[] z = new int[2];
      final int[] skill = new int[2];
      final int[] count = new int[2];
      final String[] weapon = new String[2];
      final String[] courage = new String[2];
      final String scenario;
      final int rounds;
      final int seconds;

      Config(JSONObject var1) {
         if (var1 == null) {
            throw new IllegalArgumentException("Settings");
         } else {
            this.json = new JSONObject(var1.toString());
            this.scenario = var1.optString("scenario", "DUEL");
            if (!List.of("DUEL", "RELOAD", "LOST_CONTACT", "FLANK", "TEAM").contains(this.scenario)) {
               throw new IllegalArgumentException("Settings");
            } else {
               this.rounds = integer(var1, "rounds", 1, 1, 20);
               this.seconds = integer(var1, "seconds", 60, 15, 180);

               for (int var2 = 0; var2 < 2; var2++) {
                  String var3 = var2 == 0 ? "blue" : "red";
                  this.count[var2] = this.scenario.equals("TEAM") ? integer(var1, var3 + "Count", 2, 1, 4) : 1;
                  this.json.put(var3 + "Count", this.count[var2]);
                  this.x[var2] = coordinate(var1, var3 + "X");
                  this.y[var2] = coordinate(var1, var3 + "Y");
                  this.z[var2] = integer(var1, var3 + "Z", 0, -32, 31);
                  this.skill[var2] = integer(var1, var3 + "Skill", 5, 0, 10);
                  this.courage[var2] = var1.optString(var3 + "Courage", var2 == 0 ? "BOLD" : "BALANCED");

                  try {
                     CombatProfile.Courage.valueOf(this.courage[var2]);
                  } catch (Exception var5) {
                     throw new IllegalArgumentException("Settings");
                  }

                  this.weapon[var2] = var1.optString(var3 + "Weapon", "Base.AssaultRifle");
                  if (this.weapon[var2].isBlank() || this.weapon[var2].length() > 200) {
                     throw new IllegalArgumentException("WeaponError");
                  }

                  this.json
                     .put(var3 + "X", this.x[var2])
                     .put(var3 + "Y", this.y[var2])
                     .put(var3 + "Z", this.z[var2])
                     .put(var3 + "Weapon", this.weapon[var2])
                     .put(var3 + "Courage", this.courage[var2])
                     .put(var3 + "Skill", this.skill[var2]);
               }

               this.json
                  .put("scenario", this.scenario)
                  .put("rounds", this.rounds)
                  .put("seconds", this.seconds)
                  .put("outfit", "MILITARY")
                  .put("discipline", "TRAINED");
               double var6 = Math.hypot(this.x[0] - this.x[1], this.y[0] - this.y[1]);
               if (var6 < 4.0 || var6 > 40.0 || Math.abs(this.z[0] - this.z[1]) > 2) {
                  throw new IllegalArgumentException("Spacing");
               }
            }
         }
      }

      private static float coordinate(JSONObject var0, String var1) {
         double var2 = var0.optDouble(var1, Double.NaN);
         if (Double.isFinite(var2) && !(Math.abs(var2) > 100000.0)) {
            return (float)var2;
         } else {
            throw new IllegalArgumentException("Markers");
         }
      }

      private static int integer(JSONObject var0, String var1, int var2, int var3, int var4) {
         double var5 = var0.has(var1) ? var0.optDouble(var1, Double.NaN) : var2;
         if (Double.isFinite(var5) && var5 == Math.floor(var5) && !(var5 < var3) && !(var5 > var4)) {
            return (int)var5;
         } else {
            throw new IllegalArgumentException("Settings");
         }
      }

      float centerX() {
         return (this.x[0] + this.x[1]) * 0.5F;
      }

      float centerY() {
         return (this.y[0] + this.y[1]) * 0.5F;
      }

      int size() {
         return this.count[0] + this.count[1];
      }

      int side(int var1) {
         return var1 < this.count[0] ? 0 : 1;
      }
   }

   static final class Fighter {
      IsoNPC actor;
      final String id;
      float x;
      float y;
      float travel;
      float healthLost;
      float lastHealth;
      float advanceDistance;
      int shots;
      int hits;
      int movingShots;
      int flankPlans;
      int flankStarts;
      int flankOpenings;
      int pushStarts;
      int coveredPushStarts;
      int coverCheckpoints;
      long firstShot = -1L;
      long firstSeen = -1L;
      long idleMs;
      long maxIdleMs;
      long flankStartedAt;
      long lastPushAt;
      boolean flankMoved;
      boolean pushing;
      String flankStage = "NONE";
      String flankReason = "idle";
      String action = "idle";
      final Map<String, Long> flankGates = new TreeMap<>();
      final Map<String, Long> advanceGates = new TreeMap<>();

      Fighter(IsoNPC var1) {
         this.actor = var1;
         this.id = var1.getNPCId();
         this.x = var1.getX();
         this.y = var1.getY();
         this.lastHealth = CombatTactics.healthFraction(var1);
      }

      void sampleHealth() {
         float var1 = CombatTactics.healthFraction(this.actor);
         this.healthLost = this.healthLost + Math.max(0.0F, this.lastHealth - var1) * 100.0F;
         this.lastHealth = var1;
      }

      void sample(long var1, long var3) {
         this.sampleHealth();
         CombatTactics.Context var5 = CombatTactics.get(this.actor.getBlackboard());
         float var6 = (float)Math.hypot(this.actor.getX() - this.x, this.actor.getY() - this.y);
         this.travel += var6;
         this.x = this.actor.getX();
         this.y = this.actor.getY();
         if (this.firstSeen < 0L && var5.selected != null && var5.selected.visible) {
            this.firstSeen = var1;
         }

         String var7 = var5.flank.stage.name();
         if (var5.flank.startedAt > 0L && var5.flank.startedAt != this.flankStartedAt) {
            this.flankPlans++;
            this.flankStartedAt = var5.flank.startedAt;
            this.flankMoved = false;
         }

         if (var7.equals("TRAVELLING") && !this.flankMoved && var6 >= 0.005F) {
            if (var5.flank.pushing) {
               this.coveredPushStarts++;
            } else {
               this.flankStarts++;
            }

            this.flankMoved = true;
         }

         if (var5.flank.pushing && var7.equals("CHECKING") && !var7.equals(this.flankStage)) {
            this.coverCheckpoints++;
         }

         if (!var5.flank.reason.equals(this.flankReason) && var5.flank.reason.equals("flank_opening")) {
            this.flankOpenings++;
         }

         boolean var8 = var5.actionReason.equals("visible_opening_advance") && var6 >= 0.005F;
         if (var8) {
            if (!this.pushing && (this.lastPushAt == 0L || var1 - this.lastPushAt >= 750L)) {
               this.pushStarts++;
            }

            this.lastPushAt = var1;
            this.advanceDistance += var6;
         }

         this.pushing = var8;
         this.flankStage = var7;
         this.flankReason = var5.flank.reason;
         this.action = var5.actionReason;
         long var9 = System.currentTimeMillis();
         this.flankGates.merge(var9 - var5.flank.evaluatedAt <= 200L ? var5.flank.gate : "not_evaluated", var3, Long::sum);
         this.advanceGates.merge(var9 - var5.advanceEvaluatedAt > 200L ? "not_evaluated" : var5.advanceReason, var3, Long::sum);
         boolean var11 = var6 < 0.005F
            && CombatTactics.weaponReady(this.actor)
            && CombatTactics.healthFraction(this.actor) >= 0.75F
            && !this.actor.isPerformingAttackAnimation()
            && !VehicleAccess.hasTimedActions(this.actor)
            && (var5.selected == null || !var5.selected.visible);
         this.idleMs = var11 ? this.idleMs + var3 : 0L;
         this.maxIdleMs = Math.max(this.maxIdleMs, this.idleMs);
      }

      JSONObject json() {
         this.sampleHealth();
         return new JSONObject()
            .put("npcId", this.id)
            .put("health", CombatTactics.healthFraction(this.actor))
            .put("weapon", this.actor.getPrimaryHandItem() == null ? "" : this.actor.getPrimaryHandItem().getFullType())
            .put("shots", this.shots)
            .put("hits", this.hits)
            .put("healthLost", this.healthLost)
            .put("movingShots", this.movingShots)
            .put("travel", this.travel)
            .put("firstShotMs", this.firstShot)
            .put("firstSeenMs", this.firstSeen)
            .put("healthyIdleMs", this.maxIdleMs)
            .put("flankPlans", this.flankPlans)
            .put("flankStarts", this.flankStarts)
            .put("flankOpenings", this.flankOpenings)
            .put("pushStarts", this.pushStarts)
            .put("flankGateMs", new JSONObject(this.flankGates))
            .put("advanceGateMs", new JSONObject(this.advanceGates))
            .put("coveredPushStarts", this.coveredPushStarts)
            .put("coverCheckpoints", this.coverCheckpoints)
            .put("advanceDistance", this.advanceDistance)
            .put("lastAction", this.action)
            .put("lastFlank", this.flankReason);
      }
   }

   private static final class Run {
      IsoPlayer observer;
      final IsoCell cell;
      final CombatTestRunner.Config config;
      final Path directory;
      final String tag;
      final CombatTestRunner.Fighter[] fighters;
      final String[] resolvedWeapons = new String[2];
      final Set<IsoGridSquare> touched = new HashSet<>();
      final JSONArray results = new JSONArray();
      final NPCFactionRelations.Relation originalRelation;
      final JSONObject environment = new JSONObject();
      String phase = "COUNTDOWN";
      String reason = "";
      String error = "";
      String replay = "";
      int round;
      long lastTick = System.currentTimeMillis();
      long elapsed;
      long countdown;
      long sampleAt;
      long savingAt;
      boolean interference;
      boolean ownsRecorder;

      Run(IsoPlayer var1, CombatTestRunner.Config var2) throws Exception {
         this.observer = var1;
         this.cell = var1.getCell();
         this.config = var2;
         this.fighters = new CombatTestRunner.Fighter[var2.size()];
         this.tag = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"));
         this.directory = Paths.get(ZomboidFileSystem.instance.getCacheDir(), "CombatReplays", "combat-test-" + this.tag);
         Files.createDirectories(this.directory);
         this.environment.put("mods", new JSONArray(ZomboidFileSystem.instance.getModIDs())).put("java", System.getProperty("java.version"));
         Path var3 = Paths.get(CombatTestRunner.class.getProtectionDomain().getCodeSource().getLocation().toURI());
         if (Files.isRegularFile(var3)) {
            MessageDigest var4 = MessageDigest.getInstance("SHA-256");

            try (InputStream var5 = Files.newInputStream(var3)) {
               byte[] var6 = new byte[16384];

               int var7;
               while ((var7 = var5.read(var6)) != -1) {
                  var4.update(var6, 0, var7);
               }
            }

            StringBuilder var12 = new StringBuilder();

            for (byte var9 : var4.digest()) {
               var12.append(String.format(Locale.ROOT, "%02x", var9 & 255));
            }

            this.environment.put("agentSha256", var12.toString());
         }

         this.originalRelation = NPCFactionRelations.relationBetween("OMNI_TEST_BLUE", "OMNI_TEST_RED");
      }

      boolean active() {
         return this.phase.equals("COUNTDOWN") || this.phase.equals("RUNNING") || this.phase.equals("SAVING");
      }

      boolean owns(Object var1) {
         for (CombatTestRunner.Fighter var5 : this.fighters) {
            if (var5 != null && var5.actor == var1) {
               return true;
            }
         }

         return false;
      }

      boolean outsideCombat() {
         for (CombatTestRunner.Fighter var4 : this.fighters) {
            if (var4 != null) {
               IsoMovingObject var5 = var4.actor.getBlackboard().getMovingObject("bestTarget");
               IsoGameCharacter var6 = var4.actor.getAttackedBy();
               if (var5 != null && !this.owns(var5) || var6 != null && var6 != var4.actor && !this.owns(var6)) {
                  return true;
               }
            }
         }

         return false;
      }

      void spawnRound() throws Exception {
         CombatTestRunner.validateArea(this.observer, this.config);
         float[][] var1 = CombatTestRunner.spawnPoints(this.observer, this.config);
         this.round++;
         this.elapsed = this.sampleAt = this.countdown = 0L;
         this.interference = false;
         this.replay = "";
         this.reason = "";
         NPCFactionRelations.setRelation("OMNI_TEST_BLUE", "OMNI_TEST_RED", NPCFactionRelations.Relation.NEUTRAL, true);

         for (int var2 = 0; var2 < this.fighters.length; var2++) {
            int var3 = this.config.side(var2);
            String var4 = Translator.getText("IGUI_NPCFW_CombatTest_" + (var3 == 0 ? "Blue" : "Red"));
            if (this.config.scenario.equals("TEAM")) {
               var4 = var4 + " " + (var2 - (var3 == 0 ? 0 : this.config.count[0]) + 1);
            }

            NPCData var5 = NPCManager.getInstance()
               .spawnInFaction(var4, false, var1[var2][0], var1[var2][1], this.config.z[var3], "MILITARY", var3 == 0 ? "OMNI_TEST_BLUE" : "OMNI_TEST_RED");
            if (var5 == null) {
               throw new IllegalStateException("Spawn failed");
            }

            IsoNPC var6 = NPCManager.getInstance().getNPC(var5.npcId);
            if (var6 == null) {
               NPCManager.getInstance().despawn(var5.npcId);
               throw new IllegalStateException("No runtime body");
            }

            this.fighters[var2] = new CombatTestRunner.Fighter(var6);
            var6.getModData().rawset("OmniCombatTest", this.tag);
            var6.setPrimaryHandItem(null);
            var6.setSecondaryHandItem(null);

            for (InventoryItem var8 : new ArrayList<>(var6.getInventory().getItems())) {
               if (!var6.isEquippedClothing(var8)) {
                  var6.getInventory().Remove(var8);
               }
            }

            String var11 = this.resolvedWeapons[var3];
            if (var11 == null && var3 == 1 && this.config.weapon[0].equals(this.config.weapon[1])) {
               var11 = this.resolvedWeapons[0];
            }

            HandWeapon var12 = NPCOutfitter.equipFirearm(var6, var11 == null ? this.config.weapon[var3] : var11);
            if (var12 == null || !CombatTactics.weaponReady(var6, var12)) {
               throw new IllegalArgumentException("WeaponError");
            }

            if (var11 != null && !var11.equals(var12.getFullType())) {
               throw new IllegalArgumentException("WeaponError");
            }

            this.resolvedWeapons[var3] = var12.getFullType();

            for (int var9 = 0; var9 < 4; var9++) {
               if (var6.getInventory().AddItem("Base.Bandage") == null) {
                  throw new IllegalStateException("Could not provision test bandages");
               }
            }

            for (InventoryItem var10 : var6.getInventory().getItems()) {
               var10.getModData().rawset("OmniCombatTest", this.tag);
            }

            var5.combatCourage = this.config.courage[var3];
            var5.combatDiscipline = "TRAINED";

            for (Perk var15 : List.of(Perks.Aiming, Perks.Reloading, Perks.Nimble)) {
               var6.setPerkLevelDebug(var15, this.config.skill[var3]);
               var6.getXp().setXPToLevel(var15, this.config.skill[var3]);
            }

            var6.getBlackboard().set("stance", "passive");
            var6.getBlackboard().set("roe", "ranged");
            RulesOfEngagement.storeOn(var6, "ranged");
            var6.getBlackboard().setOrder(Blackboard.OrderType.STAY);
            var6.setBlockMovement(true);
            this.touch(var6);
            var6.resetModelNextFrame();
         }

         this.phase = "COUNTDOWN";
         this.lastTick = System.currentTimeMillis();
         this.write();
      }

      void release() throws Exception {
         Path var1 = this.directory.resolve(String.format(Locale.ROOT, "round-%02d-%s.jsonl", this.round, this.config.scenario.toLowerCase(Locale.ROOT)));
         if (!CombatReplayRecorder.startTest(this.observer, this.config.centerX(), this.config.centerY(), this.config.z[0], var1)) {
            throw new IllegalStateException("Recorder: " + CombatReplayRecorder.error());
         } else {
            this.ownsRecorder = true;
            this.replay = var1.toString();
            NPCFactionRelations.setRelation("OMNI_TEST_BLUE", "OMNI_TEST_RED", NPCFactionRelations.Relation.HOSTILE, true);

            for (int var2 = 0; var2 < this.fighters.length; var2++) {
               int var3 = this.config.side(var2);
               IsoNPC var4 = this.fighters[var2].actor;
               IsoNPC var5 = this.fighters[var3 == 0 ? this.config.count[0] : 0].actor;
               Blackboard var6 = var4.getBlackboard();
               var4.setBlockMovement(false);
               var6.set("stance", "aggressive");
               var6.setOrder(var3 == 1 && this.config.scenario.equals("FLANK") ? Blackboard.OrderType.STAY : Blackboard.OrderType.NONE);
               var4.setDirectionAngle((float)Math.toDegrees(Math.atan2(var5.getY() - var4.getY(), var5.getX() - var4.getX())));
               if (this.config.scenario.equals("LOST_CONTACT") || this.config.scenario.equals("FLANK")) {
                  CombatTactics.Context var7 = CombatTactics.get(var6);
                  long var8 = System.currentTimeMillis();
                  var7.see(var4, var5, var5.getX(), var5.getY(), var5.getZ(), var8);
                  var7.selected = var7.contact(var5);
                  var7.forgetVisibility(var5);
               }
            }

            if (this.config.scenario.equals("RELOAD")) {
               HandWeapon var10 = (HandWeapon)this.fighters[1].actor.getPrimaryHandItem();
               var10.setCurrentAmmoCount(0);
               var10.setRoundChambered(false);
               var10.setSpentRoundChambered(false);
            }

            this.phase = "RUNNING";
            this.elapsed = this.sampleAt = 0L;
            CombatReplayRecorder.testEvent(
               new JSONObject()
                  .put("event", "round_start")
                  .put("round", this.round)
                  .put("config", this.config.json)
                  .put("blue", this.fighters[0].id)
                  .put("red", this.fighters[this.config.count[0]].id)
                  .put("teams", this.teamMembers())
            );
         }
      }

      void tick(IsoPlayer var1) throws Exception {
         long var2 = System.currentTimeMillis();
         long var4 = Math.min(250L, Math.max(0L, var2 - this.lastTick));
         this.lastTick = var2;
         if (var1 != this.observer || var1 == null || var1.isDead() || var1.getCell() != this.cell) {
            CombatTestRunner.stop("STOPPED", "WorldChanged");
         } else if (!GameTime.isGamePaused()) {
            if (SpeedControls.instance != null && SpeedControls.instance.getCurrentGameSpeed() != 1) {
               CombatTestRunner.stop("STOPPED", "SpeedChanged");
            } else if (!this.phase.equals("SAVING")) {
               for (CombatTestRunner.Fighter var9 : this.fighters) {
                  if (!var9.actor.isDead()
                     && (
                        var9.actor.getCurrentSquare() == null
                           || NPCManager.getInstance().getNPC(var9.id) != var9.actor
                           || NavGrid.getSquare((int)Math.floor(var9.actor.getX()), (int)Math.floor(var9.actor.getY()), NavGrid.levelOf(var9.actor)) == null
                           || Math.hypot(var9.actor.getX() - this.config.centerX(), var9.actor.getY() - this.config.centerY()) > 45.0
                     )) {
                     CombatTestRunner.stop("STOPPED", "LeftArea");
                     return;
                  }
               }

               this.interference = this.interference || this.outsideCombat();
               if (this.phase.equals("COUNTDOWN")) {
                  this.countdown += var4;
                  if (this.countdown >= 2000L) {
                     this.release();
                  }
               } else if (!CombatReplayRecorder.isRecording()) {
                  CombatTestRunner.stop("ERROR", "RecorderFailed");
               } else {
                  this.elapsed += var4;
                  boolean var12 = this.defeated(0);
                  boolean var13 = this.defeated(1);
                  if (!var12 && !var13) {
                     for (CombatTestRunner.Fighter var11 : this.fighters) {
                        this.touch(var11.actor);
                     }

                     if (this.elapsed - this.sampleAt >= 100L) {
                        for (CombatTestRunner.Fighter var19 : this.fighters) {
                           var19.sample(this.elapsed, this.elapsed - this.sampleAt);
                        }

                        this.sampleAt = this.elapsed;
                     }

                     if (this.elapsed >= this.config.seconds * 1000L) {
                        this.finishRound("TimeLimit");
                     }
                  } else {
                     this.finishRound(var12 ? (var13 ? "Draw" : "RedWon") : "BlueWon");
                  }
               }
            } else if ("ERROR".equals(CombatReplayRecorder.state()) || var2 - this.savingAt > 10000L) {
               CombatTestRunner.stop("ERROR", "RecorderFailed");
            } else if ("SAVED".equals(CombatReplayRecorder.state())) {
               if (this.round >= this.config.rounds) {
                  this.phase = "COMPLETE";
                  this.observer = null;
                  this.write();
               } else {
                  this.spawnRound();
               }
            }
         }
      }

      void finishRound(String var1) throws Exception {
         if (this.phase.equals("RUNNING")) {
            for (CombatTestRunner.Fighter var5 : this.fighters) {
               if (var5 != null) {
                  var5.sample(this.elapsed, Math.max(0L, this.elapsed - this.sampleAt));
               }
            }
         }

         JSONArray var7 = new JSONArray();

         for (CombatTestRunner.Fighter var6 : this.fighters) {
            if (var6 != null) {
               var7.put(var6.json());
            }
         }

         JSONObject var9 = new JSONObject()
            .put("round", this.round)
            .put("outcome", var1)
            .put("elapsedMs", this.elapsed)
            .put("replay", this.replay)
            .put("fighters", var7)
            .put("teams", this.teamMembers())
            .put("interference", this.interference);
         this.results.put(var9);
         this.reason = var1;
         if (this.ownsRecorder) {
            CombatReplayRecorder.tick(this.observer);
            CombatReplayRecorder.testEvent(new JSONObject().put("event", "round_end").put("result", var9));
            CombatReplayRecorder.stop();
            this.ownsRecorder = false;
         }

         this.phase = "SAVING";
         this.savingAt = System.currentTimeMillis();
         this.cleanup();
         this.write();
      }

      void touch(IsoNPC var1) {
         for (int var2 = (int)Math.floor(var1.getX()) - 1; var2 <= (int)Math.floor(var1.getX()) + 1; var2++) {
            for (int var3 = (int)Math.floor(var1.getY()) - 1; var3 <= (int)Math.floor(var1.getY()) + 1; var3++) {
               IsoGridSquare var4 = this.cell.getGridSquare(var2, var3, NavGrid.levelOf(var1));
               if (var4 != null) {
                  this.touched.add(var4);
               }
            }
         }
      }

      void cleanup() {
         if (this.ownsRecorder) {
            CombatReplayRecorder.stop();
            this.ownsRecorder = false;
         }

         RuntimeException var1 = null;

         for (int var2 = 0; var2 < this.fighters.length; var2++) {
            if (this.fighters[var2] != null) {
               IsoNPC var3 = this.fighters[var2].actor;

               try {
                  try {
                     this.touch(var3);
                  } finally {
                     NPCManager.getInstance().discardTemporaryNPC(var3);
                  }
               } catch (RuntimeException var17) {
                  var1 = var17;
               } finally {
                  if (NPCManager.getInstance().getNPC(this.fighters[var2].id) == null) {
                     NPCManager.getInstance().removePersistentData(this.fighters[var2].id);
                  }

                  this.fighters[var2] = null;
               }
            }
         }

         for (IsoGridSquare var21 : this.touched) {
            try {
               ArrayList var4 = var21.getStaticMovingObjects();

               for (int var5 = var4.size() - 1; var5 >= 0; var5--) {
                  IsoMovingObject var6 = (IsoMovingObject)var4.get(var5);
                  if (var6 instanceof IsoDeadBody && this.tag.equals(var6.getModData().rawget("OmniCombatTest"))) {
                     var6.removeFromWorld();
                     var6.removeFromSquare();
                  }
               }

               List var22 = var21.getObjects();

               for (int var23 = var22.size() - 1; var23 >= 0; var23--) {
                  IsoObject var7 = (IsoObject)var22.get(var23);
                  if (var7 instanceof IsoWorldInventoryObject
                     && this.tag.equals(((IsoWorldInventoryObject)var7).getItem().getModData().rawget("OmniCombatTest"))) {
                     var7.removeFromWorld();
                     var7.removeFromSquare();
                  }
               }
            } catch (RuntimeException var19) {
               var1 = var19;
            }
         }

         this.touched.clear();
         NPCFactionRelations.setRelation("OMNI_TEST_BLUE", "OMNI_TEST_RED", this.originalRelation, true);
         if (var1 != null) {
            this.error = "CleanupFailed";
            throw var1;
         }
      }

      JSONObject state() {
         JSONObject var1 = new JSONObject()
            .put("state", this.phase)
            .put("reason", this.reason)
            .put("error", this.error)
            .put("round", this.round)
            .put("rounds", this.config.rounds)
            .put("elapsedMs", this.elapsed)
            .put("seconds", this.config.seconds)
            .put("directory", this.directory.toString())
            .put("completed", this.results.length());
         var1.put("interference", this.interference);
         if (this.resolvedWeapons != null) {
            var1.put("weapons", new JSONArray(Arrays.asList(this.resolvedWeapons)));
         }

         if (this.results.length() > 0) {
            var1.put("last", this.results.getJSONObject(this.results.length() - 1));
         }

         return var1;
      }

      boolean defeated(int var1) {
         for (int var2 = 0; var2 < this.fighters.length; var2++) {
            if (this.config.side(var2) == var1 && this.fighters[var2] != null && !this.fighters[var2].actor.isDead()) {
               return false;
            }
         }

         return true;
      }

      JSONObject teamMembers() {
         JSONArray var1 = new JSONArray();
         JSONArray var2 = new JSONArray();

         for (int var3 = 0; var3 < this.fighters.length; var3++) {
            if (this.fighters[var3] != null) {
               (this.config.side(var3) == 0 ? var1 : var2).put(this.fighters[var3].id);
            }
         }

         return new JSONObject().put("blue", var1).put("red", var2);
      }

      void write() throws Exception {
         JSONObject var1 = new JSONObject()
            .put("format", "remnants-native-combat-test")
            .put("version", 3)
            .put("config", this.config.json)
            .put("status", this.state())
            .put("rounds", this.results)
            .put("environment", this.environment)
            .put(
               "metrics",
               new JSONObject()
                  .put("hits", "native ranged impacts, including individual pellets")
                  .put("healthLost", "cumulative health loss in percentage points, including bleeding")
            )
            .put("engine", "native")
            .put("arenaReset", "fighters_only; world damage persists")
            .put("gameTimeOfDay", GameTime.getInstance().getTimeOfDay());
         Path var2 = this.directory.resolve("summary.json.tmp");
         Path var3 = this.directory.resolve("summary.json");
         Files.writeString(var2, var1.toString(2), StandardCharsets.UTF_8);

         try {
            Files.move(var2, var3, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var5) {
            Files.move(var2, var3, StandardCopyOption.REPLACE_EXISTING);
         }
      }
   }
}
