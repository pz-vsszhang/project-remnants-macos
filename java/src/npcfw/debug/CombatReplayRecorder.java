package npcfw.debug;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatLocomotion;
import npcfw.ai.combat.CombatSurvival;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RangedCoverGeometry;
import npcfw.ai.combat.RangedFlanking;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.RangedWeaponProfile;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.nav.NavPath;
import org.json.JSONArray;
import org.json.JSONObject;
import zombie.ZomboidFileSystem;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.physics.BallisticsController;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.Vector3;
import zombie.vehicles.BaseVehicle;

public final class CombatReplayRecorder {
   public static final int SAMPLE_MS = 100;
   public static final int MAX_ACTORS = 128;
   private static final long MAX_MS = 900000L;
   private static final long MAX_BYTES = 134217728L;
   private static volatile CombatReplayRecorder.Session session;
   private static volatile String lastError = "";
   private static volatile String lastPath = "";
   private static volatile boolean hooksAvailable;
   private static boolean shutdownHook;

   private CombatReplayRecorder() {
   }

   public static void hooksInstalled() {
      hooksAvailable = true;
   }

   public static boolean isRecording() {
      CombatReplayRecorder.Session var0 = session;
      return var0 != null && var0.accepting;
   }

   public static String error() {
      return lastError;
   }

   public static String path() {
      return lastPath;
   }

   public static String state() {
      CombatReplayRecorder.Session var0 = session;
      return var0 == null ? "IDLE" : (!var0.done ? (var0.accepting ? "RECORDING" : "SAVING") : (var0.error.isEmpty() ? "SAVED" : "ERROR"));
   }

   public static synchronized boolean start(IsoPlayer var0, double var1, double var3, double var5, int var7) {
      return start(var0, var1, var3, var5, var7, false, null);
   }

   public static boolean startSelf(IsoPlayer var0) {
      return var0 != null && start(var0, var0.getX(), var0.getY(), var0.getZ(), 32, true, null);
   }

   static boolean startTest(IsoPlayer var0, float var1, float var2, int var3, Path var4) {
      return start(var0, var1, var2, var3, 48, false, var4);
   }

   static void testEvent(JSONObject var0) {
      CombatReplayRecorder.Session var1 = session;
      if (var1 != null && var1.accepting) {
         var1.offer(var1.event("combat_test").put("data", var0));
      }
   }

   private static synchronized boolean start(IsoPlayer var0, double var1, double var3, double var5, int var7, boolean var8, Path var9) {
      if (session != null && !session.done) {
         return false;
      } else {
         lastError = "";
         if (var0 != null
            && var0.getCell() != null
            && Double.isFinite(var1)
            && Double.isFinite(var3)
            && Double.isFinite(var5)
            && !(var5 < -32.0)
            && !(var5 > 31.0)
            && !(Math.abs(var1) > 100000.0)
            && !(Math.abs(var3) > 100000.0)
            && (var7 == 32 || var7 == 48)) {
            try {
               Class.forName("zombie.CombatManager", false, CombatReplayRecorder.class.getClassLoader());
               if (!hooksAvailable) {
                  lastError = "HOOKS_UNAVAILABLE";
                  return false;
               } else {
                  Path var10 = Paths.get(ZomboidFileSystem.instance.getCacheDir(), "CombatReplays");
                  Files.createDirectories(var10);
                  String var11 = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"));
                  Path var12 = var10.resolve((var8 ? "player-combat-" : "combat-") + var11 + ".jsonl");
                  if (var9 != null) {
                     var12 = var9.toAbsolutePath().normalize();
                     if (!var12.startsWith(var10.toAbsolutePath().normalize())) {
                        throw new IllegalArgumentException("Invalid replay path");
                     }

                     Files.createDirectories(var12.getParent());
                  }

                  CombatReplayRecorder.Session var13 = new CombatReplayRecorder.Session(
                     var12, (int)Math.floor(var1), (int)Math.floor(var3), (int)Math.floor(var5), var7, var8
                  );
                  session = var13;
                  lastPath = var12.toAbsolutePath().toString();
                  var13.startWriter();
                  if (!shutdownHook) {
                     Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                        CombatReplayRecorder.Session var0x = session;
                        if (var0x != null) {
                           var0x.finish("shutdown");

                           try {
                              var0x.thread.join(2000L);
                           } catch (InterruptedException var2) {
                              Thread.currentThread().interrupt();
                           }
                        }
                     }, "Combat replay shutdown"));
                     shutdownHook = true;
                  }

                  return true;
               }
            } catch (Exception var14) {
               lastError = var14.toString();
               return false;
            }
         } else {
            lastError = "INVALID_AREA";
            return false;
         }
      }
   }

   public static void stop() {
      CombatReplayRecorder.Session var0 = session;
      if (var0 != null) {
         var0.finish("manual");
         var0.releaseActors();
      }
   }

   public static void tick(IsoPlayer var0) {
      CombatReplayRecorder.Session var1 = session;
      if (var1 != null) {
         if (!var1.accepting) {
            var1.releaseActors();
         } else {
            try {
               if (var0 == null || var0.getCell() == null) {
                  var1.finish("world_closed");
                  return;
               }

               long var2 = var1.time();
               if (var2 >= 900000L) {
                  var1.finish("time_limit");
                  return;
               }

               if (var2 >= var1.nextSample) {
                  var1.nextSample = var2 + 100L;
                  var1.sample(var0, var2);
               }

               var1.geometry(var0.getCell());
            } catch (Throwable var4) {
               var1.fail(var4.toString());
            }
         }
      }
   }

   public static void shot(HandWeapon var0, IsoGameCharacter var1) {
      CombatReplayRecorder.Session var2 = session;
      if (var2 != null && var2.accepting && var0 != null) {
         try {
            if (!var2.includes(var1)) {
               return;
            }

            int var3 = ++var2.shots;
            var2.lastShots.put(var1, var3);
            JSONObject var4 = var2.event("shot")
               .put("shot", var3)
               .put("actor", var2.id(var1))
               .put("weapon", var0.getFullType())
               .put("at", point(var1))
               .put("range", finite(var0.getMaxRange(var1)));
            nativeDetails(var1, var4);
            var2.offer(var4);
            CombatTestRunner.shot(var1);
         } catch (Throwable var5) {
            var2.fail(var5.toString());
         }
      }
   }

   public static void trace(IsoGameCharacter var0, Vector3 var1, float var2, float var3, float var4) {
      CombatReplayRecorder.Session var5 = session;
      if (var5 != null && var5.accepting) {
         try {
            if (!var5.includes(var0) || var1 == null) {
               return;
            }

            var5.offer(
               var5.event("trace")
                  .put("actor", var5.id(var0))
                  .put("shot", var5.lastShots.getOrDefault(var0, 0))
                  .put("from", point(var1.x, var1.y, var1.z))
                  .put("to", point(var2, var3, var4))
            );
         } catch (Throwable var7) {
            var5.fail(var7.toString());
         }
      }
   }

   public static void traceRange(IsoGameCharacter var0, Vector3 var1, Vector3 var2, float var3) {
      if (isRecording() && var1 != null && var2 != null) {
         trace(var0, var1, var1.x + var2.x * var3, var1.y + var2.y * var3, var1.z + var2.z * var3);
      }
   }

   public static float hit(IsoMovingObject var0, HandWeapon var1, IsoGameCharacter var2, float var3, boolean var4, float var5) {
      CombatReplayRecorder.Session var6 = session;
      boolean var7 = false;
      float var8 = Float.NaN;
      if (var6 != null && var6.accepting) {
         try {
            var7 = var0 instanceof IsoGameCharacter && (var6.includes(var2) || var6.includes(var0));
            if (var7) {
               var8 = health(var0);
            }
         } catch (Throwable var12) {
            var6.fail(var12.toString());
         }
      }

      float var9 = var0.Hit(var1, var2, var3, var4, var5);
      if (var7 && var6.accepting) {
         try {
            CombatTestRunner.hit(var2, var0, !var4 && var1 != null && var1.isRanged());
            var6.offer(
               var6.event("hit")
                  .put("actor", var6.id(var2))
                  .put("target", var6.id(var0))
                  .put("shot", !var4 && var1 != null && var1.isRanged() ? var6.lastShots.getOrDefault(var2, 0) : 0)
                  .put("at", point(var0))
                  .put("from", point(var2))
                  .put("damage", finite(var9))
                  .put("healthBefore", finite(var8))
                  .put("healthAfter", finite(health(var0)))
                  .put("weapon", var1 == null ? "" : var1.getFullType())
                  .put("shove", var4)
            );
         } catch (Throwable var11) {
            var6.fail(var11.toString());
         }
      }

      return var9;
   }

   public static void candidate(IsoPlayer var0, RangedPositioning.Candidate var1, boolean var2, String var3) {
      CombatReplayRecorder.Session var4 = session;
      if (var4 != null && var4.accepting) {
         try {
            if (!var4.includes(var0)) {
               return;
            }

            var4.offer(
               var4.event("candidate")
                  .put("actor", var4.id(var0))
                  .put("at", point(var1.x, var1.y, var0.getZ()))
                  .put("accepted", var2)
                  .put("reason", var3)
                  .put("score", finite(var1.score))
                  .put("protection", finite(var1.protection))
                  .put("teamScore", finite(var1.teamScore))
            );
         } catch (Throwable var6) {
            var4.fail(var6.toString());
         }
      }
   }

   public static void teamwork(IsoPlayer var0, IsoPlayer var1, IsoMovingObject var2, String var3) {
      CombatReplayRecorder.Session var4 = session;
      if (var4 != null && var4.accepting) {
         try {
            if (!var4.includes(var0)) {
               return;
            }

            JSONObject var5 = var4.event("teamwork").put("actor", var4.id(var0)).put("reason", var3);
            if (var1 != null) {
               var5.put("ally", var4.id(var1));
            }

            if (var2 != null) {
               var5.put("target", var4.id(var2));
            }

            var4.offer(var5);
         } catch (Throwable var6) {
            var4.fail(var6.toString());
         }
      }
   }

   private static void nativeDetails(IsoGameCharacter var0, JSONObject var1) {
      try {
         var1.put("nativeState", var0.getCurrentStateName())
            .put("hitReaction", var0.getHitReaction())
            .put("aimDelay", finite(var0.getAimingDelay()))
            .put("recoilDelay", finite(var0.getRecoilDelay()));
         if (var0.getStats() != null) {
            var1.put("endurance", finite(var0.getStats().get(CharacterStat.ENDURANCE)));
         }

         if (var0.getBodyDamage() != null) {
            var1.put("bleedingParts", var0.getBodyDamage().getNumPartsBleeding());
         }

         BallisticsController var2 = var0.getBallisticsController();
         if (var2 != null) {
            Vector3 var3 = var2.getMuzzlePosition();
            Vector3 var4 = var2.getMuzzleDirection();
            Vector3 var5 = var2.getIsoAimingPosition();
            if (var3 != null) {
               var1.put("nativeMuzzle", point(var3.x, var3.y, var3.z));
            }

            if (var4 != null) {
               var1.put("nativeDirection", point(var4.x, var4.y, var4.z));
            }

            if (var5 != null) {
               var1.put("nativeAim", point(var5.x, var5.y, var5.z));
            }
         }
      } catch (RuntimeException var6) {
         var1.put("nativeDetailsUnavailable", true);
      }
   }

   private static Object finite(float var0) {
      return Float.isFinite(var0) ? var0 : JSONObject.NULL;
   }

   private static JSONArray point(IsoMovingObject var0) {
      return point(var0.getX(), var0.getY(), var0.getZ());
   }

   private static JSONArray point(float var0, float var1, float var2) {
      return new JSONArray().put(finite(var0)).put(finite(var1)).put(finite(var2));
   }

   private static float health(IsoMovingObject var0) {
      if (!(var0 instanceof IsoGameCharacter)) {
         return Float.NaN;
      } else {
         IsoGameCharacter var1 = (IsoGameCharacter)var0;
         return var1 instanceof IsoPlayer && var1.getBodyDamage() != null ? var1.getBodyDamage().getOverallBodyHealth() : var1.getHealth() * 100.0F;
      }
   }

   static final class Session {
      final Path file;
      int x;
      int y;
      int z;
      final int radius;
      final boolean self;
      IsoPlayer controlled;
      final long started = System.nanoTime();
      final ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(64);
      final IdentityHashMap<IsoMovingObject, String> ids = new IdentityHashMap<>();
      final IdentityHashMap<IsoGameCharacter, Integer> lastShots = new IdentityHashMap<>();
      final IdentityHashMap<IsoGameCharacter, double[]> lastPositions = new IdentityHashMap<>();
      final HashMap<String, String> tiles = new HashMap<>();
      final BufferedWriter writer;
      volatile boolean accepting = true;
      volatile boolean done;
      volatile String error = "";
      volatile String endReason = "manual";
      volatile long ended;
      long nextSample;
      long nextSweep;
      long bytes;
      int shots;
      int geometryCursor;
      boolean actorsReleased;
      Thread thread;

      Session(Path var1, int var2, int var3, int var4, int var5) throws Exception {
         this(var1, var2, var3, var4, var5, false);
      }

      Session(Path var1, int var2, int var3, int var4, int var5, boolean var6) throws Exception {
         this.self = var6;
         this.file = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.radius = var5;
         this.writer = Files.newBufferedWriter(var1, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
         JSONObject var7 = new JSONObject()
            .put("type", "header")
            .put("format", "remnants-combat-replay")
            .put("version", 1)
            .put("sampleMs", 100)
            .put("maxActors", 128)
            .put("source", "game")
            .put("mode", var6 ? "player" : "area")
            .put("created", LocalDateTime.now().toString())
            .put("area", new JSONArray().put(var2 - var5).put(var3 - var5).put(var2 + var5).put(var3 + var5))
            .put("floor", var4)
            .put("geometry", "cover_bounds")
            .put("maxMs", 900000L);
         this.writer.write(var7.toString());
         this.writer.newLine();
         this.writer.flush();
      }

      long time() {
         return Math.max(0L, (System.nanoTime() - this.started) / 1000000L);
      }

      JSONObject event(String var1) {
         return new JSONObject().put("type", var1).put("t", this.time());
      }

      boolean includes(IsoMovingObject var1) {
         return var1 != null
            && Math.abs(var1.getX() - this.x) <= this.radius
            && Math.abs(var1.getY() - this.y) <= this.radius
            && Math.abs(Math.floor(var1.getZ()) - this.z) <= 1.0;
      }

      String id(IsoMovingObject var1) {
         if (var1 == null) {
            return "";
         } else {
            String var2 = this.ids.get(var1);
            if (var2 != null) {
               return var2;
            } else if (this.ids.size() >= 4096) {
               throw new IllegalStateException("ACTOR_ID_LIMIT");
            } else {
               String var3 = var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCId() != null
                  ? "npc:" + ((IsoNPC)var1).getNPCId()
                  : "actor:" + (this.ids.size() + 1);
               this.ids.put(var1, var3);
               String var4 = var1 instanceof IsoNPC ? "npc" : (var1 instanceof IsoPlayer ? "player" : "zombie");
               String var5 = var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null
                  ? ((IsoNPC)var1).getNPCData().displayName
                  : var4 + " " + this.ids.size();
               this.offer(
                  this.event("actor")
                     .put("id", var3)
                     .put("name", var5 == null ? var4 : var5)
                     .put("kind", var4)
                     .put("faction", var1 instanceof IsoPlayer ? NPCFactionRelations.factionIdFor((IsoPlayer)var1) : "ZOMBIES")
               );
               return var3;
            }
         }
      }

      void releaseActors() {
         if (!this.actorsReleased) {
            this.controlled = null;
            this.ids.clear();
            this.lastShots.clear();
            this.lastPositions.clear();
            this.tiles.clear();
            this.actorsReleased = true;
         }
      }

      void follow(IsoPlayer var1) {
         this.controlled = var1;
         if (this.self && (Math.abs(var1.getX() - this.x) > 8.0F || Math.abs(var1.getY() - this.y) > 8.0F || (int)Math.floor(var1.getZ()) != this.z)) {
            this.x = (int)Math.floor(var1.getX());
            this.y = (int)Math.floor(var1.getY());
            this.z = (int)Math.floor(var1.getZ());
            this.geometryCursor = 0;
            this.nextSweep = 0L;
         }
      }

      void sample(IsoPlayer var1, long var2) {
         this.follow(var1);
         LinkedHashSet<IsoGameCharacter> var4 = new LinkedHashSet();
         if (this.includes(var1)) {
            var4.add(var1);
         }

         for (IsoPlayer var6 : NPCManager.getInstance().getPhasedInNPCs()) {
            if (this.includes(var6)) {
               var4.add(var6);
            }
         }

         for (IsoMovingObject var14 : var1.getCell().getObjectList()) {
            if (var14 instanceof IsoGameCharacter && this.includes(var14)) {
               var4.add((IsoGameCharacter)var14);
            }

            if (var4.size() > 128) {
               break;
            }
         }

         JSONArray var13 = new JSONArray();

         for (IsoGameCharacter var7 : var4) {
            if (var13.length() >= 128) {
               break;
            }

            JSONObject var8 = this.actor(var7);
            if (var7 == this.controlled) {
               JSONArray var9 = new JSONArray();

               for (IsoGameCharacter var11 : var4) {
                  if (var11 != var7 && var9.length() < 128 && var7.CanSee((IsoMovingObject)var11)) {
                     var9.put(this.id(var11));
                  }
               }

               var8.put("nativeVisible", var9);
            }

            var13.put(var8);
         }

         JSONArray var16 = new JSONArray();

         for (BaseVehicle var18 : var1.getCell().getVehicles()) {
            if (this.includes(var18) && var16.length() < 32) {
               var16.put(shapes(RangedCoverGeometry.vehicleShapes(var18)));
            }
         }

         this.offer(
            new JSONObject()
               .put("type", "frame")
               .put("t", var2)
               .put("actors", var13)
               .put("focus", this.id(var1))
               .put("center", CombatReplayRecorder.point((float)this.x, (float)this.y, (float)this.z))
               .put("limited", var4.size() > 128)
               .put("vehicles", var16)
         );
      }

      JSONObject actor(IsoGameCharacter var1) {
         JSONObject var2 = new JSONObject()
            .put("id", this.id(var1))
            .put("p", CombatReplayRecorder.point(var1))
            .put(
               "facing",
               new JSONArray().put(CombatReplayRecorder.finite(var1.getForwardDirection().x)).put(CombatReplayRecorder.finite(var1.getForwardDirection().y))
            )
            .put("health", CombatReplayRecorder.finite(CombatReplayRecorder.health(var1)))
            .put("dead", var1.isDead())
            .put("crouched", var1.isSneaking())
            .put("prone", var1.isOnFloor())
            .put("aiming", var1.isAiming())
            .put("running", var1.isRunning())
            .put("reloading", var1.getVariableBoolean("isLoading") || var1.getVariableBoolean("isRacking"));
         if (!(var1 instanceof IsoPlayer)) {
            return var2;
         } else {
            IsoPlayer var3 = (IsoPlayer)var1;
            boolean var4 = var3 == this.controlled || (var3 instanceof IsoNPC ? ((IsoNPC)var3).isPossessed() : !NPCPossession.isAIControlledOriginal(var3));
            var2.put("control", var4 ? "player" : "ai").put("faction", NPCFactionRelations.factionIdFor(var3));
            var2.put("decisionHealth", CombatReplayRecorder.finite(CombatTactics.healthFraction(var3)))
               .put("characterHealth", CombatReplayRecorder.finite(var3.getHealth()))
               .put("movementBlocked", var3.isBlockMovement());
            double var5 = this.time();
            double[] var7 = this.lastPositions.put(var1, new double[]{var1.getX(), var1.getY(), var1.getZ(), var5});
            float var8 = var7 == null ? 0.0F : var1.getX() - (float)var7[0];
            float var9 = var7 == null ? 0.0F : var1.getY() - (float)var7[1];
            var2.put(
                  "requestedMove",
                  var3.playerMoveDir == null
                     ? CombatReplayRecorder.point(0.0F, 0.0F, 0.0F)
                     : CombatReplayRecorder.point(var3.playerMoveDir.x, var3.playerMoveDir.y, 0.0F)
               )
               .put("displacement", CombatReplayRecorder.point(var8, var9, var7 == null ? 0.0F : var1.getZ() - (float)var7[2]))
               .put("speed", var7 != null && !(var5 <= var7[3]) ? Math.hypot(var8, var9) * 1000.0 / (var5 - var7[3]) : 0.0);
            CombatReplayRecorder.nativeDetails(var1, var2);
            if (var1.getPrimaryHandItem() instanceof HandWeapon) {
               HandWeapon var10 = (HandWeapon)var1.getPrimaryHandItem();
               var2.put("weapon", var10.getFullType())
                  .put("ammo", var10.getCurrentAmmoCount())
                  .put("chambered", var10.isRoundChambered())
                  .put("jammed", var10.isJammed())
                  .put("fireMode", var10.getFireMode())
                  .put("condition", var10.getCondition());
               if (var10.isRanged()) {
                  RangedWeaponProfile var11 = RangedWeaponProfile.of(var3, var10);
                  var2.put("range", var11.range).put("near", var11.near).put("far", var11.far);
               }
            }

            if (var4) {
               if (var3.isAiming() && var2.has("nativeAim")) {
                  var2.put("aim", var2.get("nativeAim")).put("aimSource", "native");
               }

               var2.put(
                  "action",
                  var3.getVariableBoolean("isLoading")
                     ? "reload"
                     : (
                        var3.getVariableBoolean("isRacking")
                           ? "rack"
                           : (var3.isPerformingAttackAnimation() ? "attack" : (var3.isAiming() ? "aim" : (var3.isRunning() ? "run" : "move_or_watch")))
                     )
               );
               return var2;
            } else {
               NPCVirtualAim.Snapshot var32 = NPCVirtualAim.peekSnapshot(var3);
               if (var32 != null && var32.active) {
                  var2.put("aim", CombatReplayRecorder.point(var32.worldX, var32.worldY, var32.worldZ))
                     .put("aimError", CombatReplayRecorder.finite(var32.errorDegrees));
               }

               Blackboard var33 = CombatTactics.blackboard(var3);
               CombatTactics.Context var12 = var33 == null ? null : CombatTactics.peek(var33);
               if (var12 == null) {
                  return var2;
               } else {
                  var2.put("teamwork", var12.team.reason)
                     .put("teamReportsSent", var12.team.reportsSent)
                     .put("teamReportsReceived", var12.team.reportsReceived)
                     .put("teamPositionConflicts", var12.team.reservationConflicts);
                  var2.put("locomotion", CombatLocomotion.details(var3, var12.locomotion));
                  long var13 = System.currentTimeMillis();
                  var2.put("survival", CombatSurvival.details(var3, var33, var13));
                  var2.put("pressure", var12.pressure.value(var13))
                     .put("pressureReason", var12.pressure.reason)
                     .put("pressureBearing", var12.pressure.bearing)
                     .put("pressureConfidence", var12.pressure.confidence)
                     .put("holdMs", Math.max(0L, var12.pressure.holdUntil - var13))
                     .put("suppressionRounds", var12.area.remaining)
                     .put("targetMode", var12.fire.mode.name());
                  if (var12.area.active(var13)) {
                     var2.put("suppression", CombatReplayRecorder.point(var12.area.point.x, var12.area.point.y, var12.area.point.z + var12.area.point.height));
                  }

                  var2.put("action", var12.action.name())
                     .put("reason", var12.actionReason)
                     .put("phase", var12.phase.name())
                     .put("transition", var12.transitionReason)
                     .put("fireGate", var12.fireReason)
                     .put("fireBlock", var12.fireBlock)
                     .put("routeCancellation", var12.routeCancellation)
                     .put("shotRequestMs", var12.fire.pending ? Math.max(0L, var13 - var12.fire.requestedAt) : 0L)
                     .put("nativeIncapacitated", var12.nativeSuspended)
                     .put("opportunity", var12.opportunity.result.name())
                     .put("movement", var12.movementOwner)
                     .put("order", var33.getOrder().name());
                  if (var12.selected != null) {
                     var2.put("target", this.id(var12.selected.target));
                  }

                  JSONArray var15 = new JSONArray();
                  long var16 = System.currentTimeMillis();

                  for (CombatTactics.Contact var19 : var12.contacts) {
                     if (var16 <= Math.max(var19.expiresAt, var19.alertUntil)) {
                        var15.put(
                           new JSONObject()
                              .put("id", this.id(var19.target))
                              .put("p", CombatReplayRecorder.point(var19.x, var19.y, var19.z))
                              .put("visible", var19.visible)
                              .put("source", var19.source)
                              .put("age", Math.max(0L, var16 - var19.observedAt))
                              .put("uncertainty", CombatReplayRecorder.finite(var19.uncertaintyAt(var16)))
                              .put("aimedAtObserver", var19.aimingAtObserver)
                              .put("observedRecovery", var19.recovering)
                              .put("visualAge", var19.visualAt > 0L ? Math.max(0L, var16 - var19.visualAt) : -1L)
                        );
                     }
                  }

                  var2.put("contacts", var15)
                     .put("searchStage", var12.search.stage)
                     .put("searchRejection", var12.search.rejection)
                     .put("searchMs", Math.max(0L, var12.searchDeadline - var16));
                  long var34 = 0L;

                  for (CombatTactics.Contact var21 : var12.contacts) {
                     var34 = Math.max(var34, var21.alertUntil);
                  }

                  var2.put("alertMs", Math.max(0L, var34 - var16));
                  RangedFlanking.State var35 = var12.flank;
                  var2.put(
                     "flank",
                     new JSONObject()
                        .put("stage", var35.stage.name())
                        .put("reason", var35.reason)
                        .put("intent", var35.intent.name())
                        .put("goal", new float[]{var35.x, var35.y, var35.z})
                        .put("side", var35.side)
                        .put("gate", var35.gate)
                        .put("rejection", var35.rejection)
                        .put("evaluatedAgeMs", var35.evaluatedAt == 0L ? -1L : var16 - var35.evaluatedAt)
                        .put("generated", var35.generated)
                        .put("searches", var35.searches)
                        .put("pushing", var35.pushing)
                        .put("attempts", var35.attempts)
                        .put("pushes", var35.pushes)
                        .put("remainingMs", Math.max(0L, var35.deadline - var16))
                  );
                  var2.put("advanceGate", var12.advanceReason).put("advanceGateAgeMs", var12.advanceEvaluatedAt == 0L ? -1L : var16 - var12.advanceEvaluatedAt);
                  RangedPositioning.State var36 = var12.position;
                  var2.put("coverStage", var36.stage.name()).put("coverReason", var36.reason);
                  if (var36.chosen != null) {
                     RangedPositioning.Candidate var22 = var36.chosen;
                     var2.put("cover", CombatReplayRecorder.point(var22.x, var22.y, var1.getZ()))
                        .put("peek", CombatReplayRecorder.point(var22.fireX, var22.fireY, var1.getZ()))
                        .put("protection", CombatReplayRecorder.finite(var22.protection))
                        .put("angleOnly", var22.angleOnly)
                        .put("shelterOnly", var22.shelterOnly);
                  }

                  JSONArray var37 = new JSONArray();

                  for (String var26 : new String[]{"combatFlank.path", "rangedPosition.path", "threatInvestigate.path"}) {
                     Object var27 = var33.get(var26);
                     if (var27 instanceof NavPath) {
                        NavPath var28 = (NavPath)var27;
                        List var29 = var28.getWaypoints();

                        for (int var30 = var28.getIndex(); var30 < var29.size() && var37.length() < 64; var30++) {
                           NavPath.Waypoint var31 = (NavPath.Waypoint)var29.get(var30);
                           var37.put(CombatReplayRecorder.point(var31.x, var31.y, (float)var31.z));
                        }
                        break;
                     }
                  }

                  return var2.put("route", var37);
               }
            }
         }
      }

      static JSONArray shapes(List<RangedCoverGeometry.Shape> var0) {
         JSONArray var1 = new JSONArray();

         for (RangedCoverGeometry.Shape var3 : var0) {
            if (var1.length() >= 64) {
               break;
            }

            var1.put(new JSONArray().put(var3.minX).put(var3.minY).put(var3.minZ).put(var3.maxX).put(var3.maxY).put(var3.maxZ).put(var3.protection));
         }

         return var1;
      }

      void geometry(IsoCell var1) {
         if (this.time() >= this.nextSweep) {
            long var2 = System.nanoTime() + 1500000L;
            int var4 = this.radius * 2 + 1;
            int var5 = var4 * var4;
            int var6 = var5 * 3;
            JSONArray var7 = new JSONArray();

            for (int var8 = 0; var8 < 96 && this.geometryCursor < var6; var8++) {
               int var9 = this.geometryCursor++;
               int var10 = var9 / var5;
               int var11 = this.z + (var10 == 0 ? 0 : (var10 == 1 ? -1 : 1));
               int var12 = this.x - this.radius + var9 % var4;
               int var13 = this.y - this.radius + var9 % var5 / var4;
               IsoGridSquare var14 = var1.getGridSquare(var12, var13, var11);
               JSONArray var15 = new JSONArray();
               if (var14 != null) {
                  for (int var16 = 0; var16 < Math.min(64, var14.getObjects().size()); var16++) {
                     for (Object var18 : shapes(RangedCoverGeometry.objectShapes(var14.getObjects().get(var16)))) {
                        var15.put(var18);
                     }
                  }
               }

               JSONObject var19 = new JSONObject().put("x", var12).put("y", var13).put("z", var11).put("loaded", var14 != null).put("shapes", var15);
               String var20 = var19.toString();
               String var21 = var12 + "," + var13 + "," + var11;
               if (!var15.isEmpty() || this.tiles.containsKey(var21)) {
                  if (!this.tiles.containsKey(var21) && this.tiles.size() >= 30000) {
                     this.finish("geometry_limit");
                     break;
                  }

                  if (!var20.equals(this.tiles.put(var21, var20))) {
                     var7.put(var19);
                  }
               }

               if (System.nanoTime() >= var2) {
                  break;
               }
            }

            if (!var7.isEmpty()) {
               this.offer(this.event("geometry").put("tiles", var7));
            }

            if (this.geometryCursor >= var6) {
               this.offer(this.event("mapSweep"));
               this.geometryCursor = 0;
               this.nextSweep = this.time() + 2000L;
            }
         }
      }

      void offer(JSONObject var1) {
         if (this.accepting) {
            String var2 = var1.toString();
            if (var2.length() > 1048576 || !this.queue.offer(var2)) {
               this.fail("RECORDING_QUEUE_LIMIT");
            }
         }
      }

      void fail(String var1) {
         this.error = var1;
         CombatReplayRecorder.lastError = var1;
         this.finish("error");
      }

      void finish(String var1) {
         if (this.accepting) {
            this.ended = this.time();
            this.endReason = var1;
            this.accepting = false;
         }
      }

      void startWriter() {
         this.thread = new Thread(
            () -> {
               long var1 = System.nanoTime();

               try (BufferedWriter var3 = this.writer) {
                  while (this.accepting || !this.queue.isEmpty()) {
                     String var4 = this.queue.poll(100L, TimeUnit.MILLISECONDS);
                     if (var4 != null) {
                        var3.write(var4);
                        var3.newLine();
                        this.bytes = this.bytes + (var4.getBytes(StandardCharsets.UTF_8).length + 1);
                        if (this.bytes >= 134217728L) {
                           this.finish("size_limit");
                           this.endReason = "size_limit";
                           this.queue.clear();
                           break;
                        }
                     }

                     if (System.nanoTime() - var1 >= 1000000000L) {
                        var3.flush();
                        var1 = System.nanoTime();
                     }
                  }

                  var3.write(
                     new JSONObject()
                        .put("type", "end")
                        .put("t", this.ended)
                        .put("reason", this.endReason)
                        .put("error", this.error)
                        .put("shots", this.shots)
                        .toString()
                  );
                  var3.newLine();
               } catch (Exception var13) {
                  this.fail(var13.toString());
               } finally {
                  this.done = true;
               }
            },
            "Combat replay writer"
         );
         this.thread.setDaemon(true);
         this.thread.start();
      }
   }
}
