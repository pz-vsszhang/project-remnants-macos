package npcfw.core;

import fmod.fmod.FMODManager;
import java.awt.Desktop;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.ai.NPCClassification;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatObservations;
import npcfw.ai.combat.CombatProfile;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.CombatTargetState;
import npcfw.ai.combat.NPCVirtualAim;
import npcfw.ai.combat.RangedFireControl;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.RangedShotSafety;
import npcfw.ai.combat.RangedWoundLocation;
import npcfw.ai.combat.RulesOfEngagement;
import npcfw.ai.combat.TargetSelector;
import npcfw.ai.leaves.ExitVehicleLeaf;
import npcfw.ai.leaves.FollowLeaf;
import npcfw.conversation.LLMConversationService;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.conversation.SpeechHints;
import npcfw.data.NPCData;
import npcfw.data.NPCDirectOrderState;
import npcfw.debug.CombatReplayRecorder;
import npcfw.debug.CombatTestRunner;
import npcfw.debug.PathfindingDebug;
import npcfw.debug.RangedCrosshairDebugRenderer;
import npcfw.debug.VehicleEntryDebug;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import npcfw.nav.NavSpeedPolicy;
import npcfw.nav.PathDebugRenderer;
import npcfw.omni.OmniRuntime;
import npcfw.omni.creator.OmniCreator;
import npcfw.omni.creator.OmniFactionEditor;
import npcfw.omni.creator.OmniPreview;
import npcfw.patch.BallisticsControllerPatch;
import npcfw.patch.BaseVehicleExitPatch;
import npcfw.patch.CombatManagerPvpPatch;
import npcfw.patch.CombatReplayPatch;
import npcfw.patch.CookingSafetyPatch;
import npcfw.patch.CraftRecipeXPPatch;
import npcfw.patch.DebugTypeWarnPatch;
import npcfw.patch.DoorToggleObserverPatch;
import npcfw.patch.FBORenderAreaHighlightsPatch;
import npcfw.patch.FBORenderCellPatch;
import npcfw.patch.IngameStateActionProgressPatch;
import npcfw.patch.IsoGameCharacterNamePatch;
import npcfw.patch.IsoGameCharacterStatsPatch;
import npcfw.patch.IsoGameCharacterWeaponReadyPatch;
import npcfw.patch.IsoMovingObjectBumpPatch;
import npcfw.patch.IsoPlayerAllPlayersDeadPatch;
import npcfw.patch.IsoPlayerDeathEventPatch;
import npcfw.patch.IsoPlayerIsJustMovedPatch;
import npcfw.patch.IsoPlayerPatch;
import npcfw.patch.ModelInstanceTexturePatch;
import npcfw.patch.NPCVisibilityPatch;
import npcfw.patch.RangedFirePatch;
import npcfw.patch.RemoteChunkAccessPatch;
import npcfw.patch.SaveQuitPlayerDBPatch;
import npcfw.patch.SwipeStatePlayerAttackGatePatch;
import npcfw.patch.UIWorldMapPlayerPatch;
import npcfw.patch.XPShortOverloadPatch;
import npcfw.patch.ZombieTargetVisibilityPatch;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.FarmingAreaScanner;
import npcfw.safehouse.FarmingCatalog;
import npcfw.safehouse.LumberAreaScanner;
import npcfw.safehouse.LumberStockpile;
import npcfw.safehouse.SafehouseAreaRenderer;
import npcfw.safehouse.SafehouseCookRequestScanner;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseSleepAnimationController;
import npcfw.safehouse.SafehouseSleepSystem;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseThreatAlert;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.safehouse.StorageAssignmentAudit;
import npcfw.safehouse.cooking.CookingStationSafety;
import npcfw.safehouse.guard.GuardArmoryScanner;
import npcfw.safehouse.guard.GuardJobConfig;
import npcfw.safehouse.leisure.LeisureTemporaryItemManager;
import npcfw.safehouse.leisure.SafehouseEquipmentReadiness;
import npcfw.speech.SpeechService;
import npcfw.tasks.NPCTask;
import npcfw.ui.NPCVanillaPresentation;
import npcfw.utils.NPCCombatAudio;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.PapaChadVehicleCompatibility;
import npcfw.vehicle.VehicleAccess;
import npcfw.vehicle.VehicleDrivingRecorder;
import org.json.JSONArray;
import org.json.JSONObject;
import se.krka.kahlua.integration.expose.LuaJavaClassExposer;
import se.krka.kahlua.vm.KahluaTable;
import zombie.AttackType;
import zombie.CombatManager;
import zombie.GameSounds;
import zombie.SandboxOptions;
import zombie.SoundManager;
import zombie.ZomboidFileSystem;
import zombie.CombatManager.HitChanceData;
import zombie.Lua.LuaEventManager;
import zombie.Lua.LuaManager;
import zombie.Lua.LuaManager.Exposer;
import zombie.ai.states.SwipeStatePlayer;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.characters.SurvivorDesc;
import zombie.characters.AttachedItems.AttachedItems;
import zombie.characters.BodyDamage.BodyPartType;
import zombie.characters.WornItems.WornItems;
import zombie.characters.skills.PerkFactory.Perk;
import zombie.characters.skills.PerkFactory.Perks;
import zombie.core.Core;
import zombie.core.skinnedmodel.DeadBodyAtlas;
import zombie.core.skinnedmodel.DeadBodyAtlas.BodyParams;
import zombie.core.skinnedmodel.DeadBodyAtlas.BodyTexture;
import zombie.core.skinnedmodel.advancedanimation.events.IAnimEventListenerBoolean;
import zombie.core.skinnedmodel.advancedanimation.events.IAnimEventListenerEnum;
import zombie.core.skinnedmodel.advancedanimation.events.IAnimEventListenerNoParam;
import zombie.core.skinnedmodel.advancedanimation.events.IAnimEventListenerString;
import zombie.core.skinnedmodel.visual.HumanVisual;
import zombie.core.skinnedmodel.visual.IHumanVisual;
import zombie.core.skinnedmodel.visual.ItemVisuals;
import zombie.core.textures.Texture;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoCamera;
import zombie.iso.IsoDirections;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoUtils;
import zombie.iso.IsoWorld;
import zombie.iso.Vector2;
import zombie.network.DesktopBrowser;
import zombie.network.fields.hit.HitInfo;
import zombie.scripting.objects.CharacterTrait;
import zombie.ui.UI3DModel;

public class NPCBootstrap {
   private static boolean initialized = false;
   private static boolean fieldOfViewDebug = false;
   private static Object lastExposer = null;
   private static Object lastEnv = null;
   private static Instrumentation instrumentation = null;
   private static final String STARTUP_LOG = "NPCFW_agent_startup.log";
   private static final String PATCH_LOG = "NPCFW_patch_log.txt";
   private static final String PATCH_ERROR_LOG = "NPCFW_patch_error.txt";
   private static Method hitChanceDataHitChanceAccessor = null;
   private static Method hitChanceDataAimPenaltyAccessor = null;
   private static final long RANGED_RETICLE_DATA_STALE_MS = 500L;
   private static final Map<IsoPlayer, NPCBootstrap.VanillaReticleData> rangedReticleData = Collections.synchronizedMap(new WeakHashMap<>());
   private static final Map<IsoGameCharacter, NPCBootstrap.PortraitEntry> portraitTextures = new WeakHashMap<>();
   private static final NPCBootstrap BRIDGE = new NPCBootstrap();

   public static void premain(String var0, Instrumentation var1) {
      System.out.println("[NPCFW] Java Agent v1.0 active.");
      instrumentation = var1;
      prepareStartupLogs();

      try {
         logBootstrap("premain started at " + new Date());
         logStartupEnvironment(var0, var1);
         setupBytecodePatches(var1);
      } catch (Throwable var3) {
         logThrowable("FATAL ERROR in premain", var3);
         writeFatalBackup(var3);
      }

      startWatcherSafely();
   }

   public static void premain(String var0) {
      premain(var0, null);
   }

   private static void prepareStartupLogs() {
      if ("true".equals(safeProperty("npcfw.agent.entryLogged"))) {
         truncateLog(new File("NPCFW_patch_log.txt"));
      } else {
         resetStartupLogs();
      }
   }

   private static void setupBytecodePatches(Instrumentation var0) {
      if (!isAsmAvailable()) {
         logBootstrap("Bytecode patches disabled because ASM is not available. Continuing without Java patches.");
      } else if (var0 == null) {
         logBootstrap("Instrumentation is null. Continuing without Java bytecode patches.");
      } else {
         boolean var1 = isRetransformSupported(var0);
         logBootstrap(
            "Instrumentation capabilities: retransform=" + var1 + " redefine=" + isRedefineSupported(var0) + " nativePrefix=" + isNativePrefixSupported(var0)
         );
         registerTransformerSafe(var0, new IsoPlayerPatch(), "IsoPlayer movement/aim", var1);
         registerTransformerSafe(var0, new ZombieTargetVisibilityPatch(), "Zombie NPC target visibility", var1);
         registerTransformerSafe(var0, new NPCVisibilityPatch(), "NPC partial visibility", var1);
         registerTransformerSafe(var0, new ModelInstanceTexturePatch(), "Stable character render textures", var1);
         registerTransformerSafe(var0, new FBORenderCellPatch(), "FBORenderCell render", var1);
         registerTransformerSafe(var0, new FBORenderAreaHighlightsPatch(), "safehouse area highlights", var1);
         registerTransformerSafe(var0, new IngameStateActionProgressPatch(), "NPC action progress bars", var1);
         registerTransformerSafe(var0, new BallisticsControllerPatch(), "BallisticsController muzzle", var1);
         registerTransformerSafe(var0, new CombatManagerPvpPatch(), "CombatManager faction PvP", var1);
         registerTransformerSafe(var0, new RangedFirePatch(), "Native firearm acknowledgement", var1);
         registerTransformerSafe(var0, new CookingSafetyPatch(), "NPC cooking heat safety", var1);
         registerTransformerSafe(var0, new CombatReplayPatch(), "Combat observations and replay capture", var1);
         registerTransformerSafe(var0, new RemoteChunkAccessPatch(), "Omni remote world access", var1);
         registerTransformerSafe(var0, new IsoGameCharacterStatsPatch(), "IsoGameCharacter vanilla stats", var1);
         registerTransformerSafe(var0, new IsoGameCharacterWeaponReadyPatch(), "IsoGameCharacter.isWeaponReady", var1);
         registerTransformerSafe(var0, new IsoGameCharacterNamePatch(), "vanilla NPC overhead names", var1);
         registerTransformerSafe(var0, new UIWorldMapPlayerPatch(), "vanilla NPC world-map players", var1);
         registerTransformerSafe(var0, new SwipeStatePlayerAttackGatePatch(), "SwipeStatePlayer AttackCollision gate", var1);
         registerTransformerSafe(var0, new IsoPlayerIsJustMovedPatch(), "IsoPlayer.isJustMoved", var1);
         registerTransformerSafe(var0, new IsoMovingObjectBumpPatch(), "dense-horde bump animation", var1);
         registerTransformerSafe(var0, new IsoPlayerDeathEventPatch(), "IsoPlayer.OnDeath", var1);
         registerTransformerSafe(var0, new IsoPlayerAllPlayersDeadPatch(), "IsoPlayer.allPlayersDead", var1);
         registerTransformerSafe(var0, new SaveQuitPlayerDBPatch(), "save-and-quit PlayerDB calls", var1);
         registerTransformerSafe(var0, new XPShortOverloadPatch(), "IsoGameCharacter.XP short AddXP overloads", var1);
         registerTransformerSafe(var0, new CraftRecipeXPPatch(), "CraftRecipe NPC XP halo", var1);
         registerTransformerSafe(var0, new DebugTypeWarnPatch(), "exact noisy DebugType warning", var1);
         registerTransformerSafe(var0, new BaseVehicleExitPatch(), "native vehicle exit cleanup", var1);
         registerTransformerSafe(var0, new DoorToggleObserverPatch(), "player/NPC door passage observer", var1);
         retransformIfLoaded(var0, "zombie.GameWindow", "GameWindow");
         retransformIfLoaded(var0, "zombie.gameStates.IngameState", "IngameState");
         retransformIfLoaded(var0, "zombie.savefile.PlayerDB", "PlayerDB");
         retransformIfLoaded(var0, "zombie.iso.fboRenderChunk.FBORenderCell", "FBORenderCell");
         retransformIfLoaded(var0, "zombie.core.skinnedmodel.model.ModelInstanceTextureCreator", "Stable character render textures");
         retransformIfLoaded(var0, "zombie.iso.fboRenderChunk.FBORenderAreaHighlights", "FBORenderAreaHighlights");
         retransformIfLoaded(var0, "zombie.core.physics.BallisticsController", "BallisticsController");
         retransformIfLoaded(var0, "zombie.CombatManager", "CombatManager");
         retransformIfLoaded(var0, "zombie.inventory.types.Food", "NPC cooking heat safety");
         retransformIfLoaded(var0, "zombie.characters.BodyDamage.BodyDamage", "Combat injuries");
         retransformIfLoaded(var0, "zombie.iso.IsoChunkMap", "IsoChunkMap");
         retransformIfLoaded(var0, "zombie.iso.IsoCell", "IsoCell");
         retransformIfLoaded(var0, "zombie.ai.states.SwipeStatePlayer", "SwipeStatePlayer");
         retransformIfLoaded(var0, "zombie.iso.IsoMovingObject", "IsoMovingObject");
         retransformIfLoaded(var0, "zombie.characters.IsoGameCharacter", "IsoGameCharacter");
         retransformIfLoaded(var0, "zombie.worldMap.UIWorldMap", "UIWorldMap");
         retransformIfLoaded(var0, "zombie.characters.IsoPlayer", "IsoPlayer");
         retransformIfLoaded(var0, "zombie.iso.LightingJNI", "NPC visibility cone");
         retransformIfLoaded(var0, "zombie.characters.IsoZombie", "IsoZombie");
         retransformIfLoaded(var0, "zombie.characters.IsoGameCharacter$XP", "IsoGameCharacter.XP");
         retransformIfLoaded(var0, "zombie.scripting.entity.components.crafting.CraftRecipe", "CraftRecipe");
         retransformIfLoaded(var0, "zombie.debug.DebugType", "DebugType");
         retransformIfLoaded(var0, "zombie.vehicles.BaseVehicle", "BaseVehicle");
         retransformIfLoaded(var0, "zombie.iso.objects.IsoDoor", "IsoDoor");
         retransformIfLoaded(var0, "zombie.iso.objects.IsoThumpable", "IsoThumpable");
      }
   }

   private static void startWatcherSafely() {
      try {
         Thread var0 = new Thread(() -> {
            try {
               while (true) {
                  Thread.sleep(1000L);

                  try {
                     Exposer var0x = LuaManager.exposer;
                     KahluaTable var1x = LuaManager.env;
                     if (var0x != null && var1x != null && (var0x != lastExposer || var1x != lastEnv)) {
                        System.out.println("[NPCFW] Lua env detected, initializing...");
                        Thread.sleep(3000L);
                        if (LuaManager.exposer == var0x && LuaManager.env == var1x) {
                           boolean var2 = injectGlobalFunctions(var0x, var1x);
                           if (var2) {
                              lastExposer = var0x;
                              lastEnv = var1x;
                           }
                        }
                     }
                  } catch (Throwable var3) {
                  }
               }
            } catch (InterruptedException var4) {
            }
         }, "NPCFW-Bootstrap-Watcher");
         var0.setDaemon(true);
         var0.start();
         logBootstrap("Bootstrap watcher started.");
      } catch (Throwable var1) {
         logThrowable("Bootstrap watcher failed to start", var1);
      }
   }

   private static boolean isAsmAvailable() {
      try {
         Class.forName("org.objectweb.asm.ClassReader");
         logBootstrap("ASM classes found on classpath.");
         return true;
      } catch (Throwable var1) {
         logThrowable("ASM classes are not available", var1);
         return false;
      }
   }

   private static void registerTransformerSafe(Instrumentation var0, ClassFileTransformer var1, String var2, boolean var3) {
      try {
         var0.addTransformer(var1, var3);
         logBootstrap(var2 + " transformer registered (canRetransform=" + var3 + ").");
      } catch (Throwable var7) {
         logThrowable(var2 + " transformer registration failed", var7);
         if (var3) {
            try {
               var0.addTransformer(var1, false);
               logBootstrap(var2 + " transformer registered with fallback canRetransform=false.");
            } catch (Throwable var6) {
               logThrowable(var2 + " fallback transformer registration failed", var6);
            }
         }
      }
   }

   private static void retransformIfLoaded(Instrumentation var0, String var1, String var2) {
      if (!isRetransformSupported(var0)) {
         logBootstrap(var2 + " retransform skipped because JVM does not support retransformation.");
      } else {
         try {
            Class var3 = Class.forName(var1);
            logBootstrap(var2 + " already loaded, attempting retransform...");
            var0.retransformClasses(var3);
            logBootstrap(var2 + " retransform completed.");
         } catch (ClassNotFoundException var4) {
            logBootstrap(var2 + " not yet loaded, will intercept on first load.");
         } catch (Throwable var5) {
            logThrowable(var2 + " retransform failed", var5);
         }
      }
   }

   private static boolean isRetransformSupported(Instrumentation var0) {
      try {
         return var0 != null && var0.isRetransformClassesSupported();
      } catch (Throwable var2) {
         logThrowable("isRetransformClassesSupported failed", var2);
         return false;
      }
   }

   private static boolean isRedefineSupported(Instrumentation var0) {
      try {
         return var0 != null && var0.isRedefineClassesSupported();
      } catch (Throwable var2) {
         logThrowable("isRedefineClassesSupported failed", var2);
         return false;
      }
   }

   private static boolean isNativePrefixSupported(Instrumentation var0) {
      try {
         return var0 != null && var0.isNativeMethodPrefixSupported();
      } catch (Throwable var2) {
         logThrowable("isNativeMethodPrefixSupported failed", var2);
         return false;
      }
   }

   private static void logStartupEnvironment(String var0, Instrumentation var1) {
      logBootstrap("agentArgs=" + var0);
      logBootstrap("user.dir=" + safeProperty("user.dir"));
      logBootstrap("user.home=" + safeProperty("user.home"));
      logBootstrap("java.version=" + safeProperty("java.version"));
      logBootstrap("java.vendor=" + safeProperty("java.vendor"));
      logBootstrap("java.home=" + safeProperty("java.home"));
      logBootstrap("java.class.version=" + safeProperty("java.class.version"));
      logBootstrap("os.name=" + safeProperty("os.name"));
      logBootstrap("os.arch=" + safeProperty("os.arch"));
      logBootstrap("os.version=" + safeProperty("os.version"));
      logBootstrap("sun.java.command=" + safeProperty("sun.java.command"));
      logBootstrap("instrumentation.present=" + (var1 != null));
      logBootstrap("startupLog.cwd=" + new File("NPCFW_agent_startup.log").getAbsolutePath());
      File var2 = getUserLogFile("NPCFW_agent_startup.log");
      if (var2 != null) {
         logBootstrap("startupLog.user=" + var2.getAbsolutePath());
      }

      try {
         CodeSource var3 = NPCBootstrap.class.getProtectionDomain().getCodeSource();
         if (var3 != null && var3.getLocation() != null) {
            logBootstrap("agent.codeSource=" + var3.getLocation());

            try {
               File var4 = new File(var3.getLocation().toURI());
               logBootstrap("agent.file=" + var4.getAbsolutePath() + " exists=" + var4.exists() + " length=" + (var4.exists() ? var4.length() : -1L));
            } catch (Throwable var5) {
               logThrowable("agent file inspection failed", var5);
            }
         } else {
            logBootstrap("agent.codeSource=<null>");
         }
      } catch (Throwable var6) {
         logThrowable("agent codeSource inspection failed", var6);
      }

      logLongProperty("java.class.path");
   }

   private static String safeProperty(String var0) {
      try {
         return System.getProperty(var0, "");
      } catch (Throwable var2) {
         return "<error:" + var2.getClass().getName() + ">";
      }
   }

   private static void logLongProperty(String var0) {
      String var1 = safeProperty(var0);
      short var2 = 900;
      if (var1.length() <= var2) {
         logBootstrap(var0 + "=" + var1);
      } else {
         logBootstrap(var0 + " length=" + var1.length());

         for (int var3 = 0; var3 < var1.length(); var3 += var2) {
            int var4 = Math.min(var1.length(), var3 + var2);
            logBootstrap(var0 + "[" + var3 + ".." + var4 + "]=" + var1.substring(var3, var4));
         }
      }
   }

   private static void resetStartupLogs() {
      truncateLog(new File("NPCFW_agent_startup.log"));
      File var0 = getUserLogFile("NPCFW_agent_startup.log");
      if (var0 != null) {
         truncateLog(var0);
      }

      truncateLog(new File("NPCFW_patch_log.txt"));
   }

   private static void logBootstrap(String var0) {
      String var1 = "[NPCFW] " + var0;

      try {
         System.out.println(var1);
      } catch (Throwable var3) {
      }

      appendLine(new File("NPCFW_agent_startup.log"), var1);
      File var2 = getUserLogFile("NPCFW_agent_startup.log");
      if (var2 != null) {
         appendLine(var2, var1);
      }

      appendLine(new File("NPCFW_patch_log.txt"), var1);
   }

   private static void logThrowable(String var0, Throwable var1) {
      String var2 = var0 + ": " + var1.getClass().getName() + ": " + var1.getMessage();
      logBootstrap(var2);

      try {
         StringWriter var3 = new StringWriter();
         PrintWriter var4 = new PrintWriter(var3);
         var1.printStackTrace(var4);
         var4.flush();
         appendRaw(new File("NPCFW_agent_startup.log"), var3.toString());
         File var5 = getUserLogFile("NPCFW_agent_startup.log");
         if (var5 != null) {
            appendRaw(var5, var3.toString());
         }

         appendRaw(new File("NPCFW_patch_log.txt"), var3.toString());
      } catch (Throwable var6) {
      }
   }

   private static void writeFatalBackup(Throwable var0) {
      try (PrintWriter var1 = new PrintWriter(new File("NPCFW_patch_error.txt"))) {
         var1.println("[NPCFW] FATAL ERROR in premain:");
         var0.printStackTrace(var1);
      } catch (Throwable var6) {
      }
   }

   private static File getUserLogFile(String var0) {
      try {
         String var1 = System.getProperty("user.home");
         if (var1 != null && !var1.trim().isEmpty()) {
            File var2 = new File(var1, "Zomboid");
            if (!var2.exists()) {
               var2.mkdirs();
            }

            return new File(var2, var0);
         } else {
            return null;
         }
      } catch (Throwable var3) {
         return null;
      }
   }

   private static void truncateLog(File var0) {
      try {
         File var1 = var0.getParentFile();
         if (var1 != null && !var1.exists()) {
            var1.mkdirs();
         }

         PrintWriter var2 = new PrintWriter(var0);
         var2.close();
      } catch (Throwable var3) {
      }
   }

   private static void appendLine(File var0, String var1) {
      appendRaw(var0, var1 + System.lineSeparator());
   }

   private static void appendRaw(File var0, String var1) {
      try {
         File var2 = var0.getParentFile();
         if (var2 != null && !var2.exists()) {
            var2.mkdirs();
         }

         try (FileWriter var3 = new FileWriter(var0, true)) {
            var3.write(var1);
         }
      } catch (Throwable var8) {
      }
   }

   private static boolean injectGlobalFunctions(LuaJavaClassExposer var0, KahluaTable var1) {
      try {
         System.out.println("[NPCFW] Injecting global Lua functions...");
         Method[] var2 = NPCBootstrap.class.getMethods();
         int var3 = 0;

         for (Method var7 : var2) {
            String var8 = var7.getName();
            if (var8.startsWith("npcfw")) {
               try {
                  var0.exposeGlobalObjectFunction(var1, BRIDGE, var7, var8);
                  var3++;
               } catch (Exception var11) {
                  System.out.println("[NPCFW]   FAILED: " + var8 + " - " + var11.getMessage());
               }
            }
         }

         try {
            LuaEventManager.AddEvent("OnNPCFWReady");
            LuaEventManager.AddEvent("OnNPCSpawned");
            LuaEventManager.AddEvent("OnNPCDied");
            LuaEventManager.AddEvent("OnNPCDamaged");
            LuaEventManager.AddEvent("OnNPCFWReloadRequested");
            LuaEventManager.AddEvent("OnNPCFWRangedReloadRequested");
            LuaEventManager.AddEvent("OnNPCFWRackRequested");
            LuaEventManager.AddEvent("OnNPCFWFireRequested");
            LuaEventManager.AddEvent("OnNPCFWVehicleEnterRequested");
            LuaEventManager.AddEvent("OnNPCFWVehicleExitRequested");
            LuaEventManager.AddEvent("OnNPCFWVehicleActionCancelRequested");
            LuaEventManager.AddEvent("OnNPCTraitsApplied");
         } catch (Exception var10) {
         }

         hookSwipeStatePlayerForNPCs();
         initialized = true;
         System.out.println("[NPCFW] Injected " + var3 + " global functions. Framework READY.");
         return true;
      } catch (Exception var12) {
         System.err.println("[NPCFW] Injection failed: " + var12.getMessage());
         var12.printStackTrace();
         return false;
      }
   }

   private static void hookSwipeStatePlayerForNPCs() {
      try {
         SwipeStatePlayer var0 = SwipeStatePlayer.instance();
         IAnimEventListenerEnum var1 = (var1x, var2x, var3x, var4x) -> {
            if (var1x instanceof IsoPlayer) {
               IsoPlayer var5x = (IsoPlayer)var1x;
               if (!var5x.isLocalPlayer() || CombatTactics.autonomous(var5x)) {
                  if (!(var1x instanceof IsoNPC) || !((IsoNPC)var1x).isAttackCollisionCancelled()) {
                     if (var1x.getVariableBoolean("NPCFWDirectRangedShot")) {
                        HandWeapon var6x = CombatManager.getInstance().getWeapon(var1x);
                        if (var6x != null && var6x.isRanged()) {
                           return;
                        }

                        var1x.clearVariable("NPCFWDirectRangedShot");
                     }

                     HandWeapon var9x = CombatManager.getInstance().getWeapon(var1x);
                     if (var9x != null) {
                        if (var9x.isRanged()) {
                           resolveRangedShot(var5x, var9x, false);
                        } else {
                           boolean var7x = var1x.get(SwipeStatePlayer.ATTACKED);
                           if (var7x) {
                              playNpcMeleeImpactSound(var1x, var9x, hasNpcGroundAttackIntent(var5x, var9x));
                           } else {
                              boolean var8x = primeNpcGroundAttack(var5x, var9x);
                              CombatManager.getInstance().attackCollisionCheck(var1x, var9x, var0, var4x != null ? (AttackType)var4x : AttackType.NONE);
                              playNpcMeleeImpactSound(var1x, var9x, var8x);
                           }
                        }
                     }
                  }
               }
            }
         };
         var0.addAnimEventListener("AttackCollisionCheck", var1, AttackType.NONE);
         IAnimEventListenerString var2 = (var0x, var1x, var2x, var3x) -> {
            if (var0x instanceof IsoPlayer) {
               IsoPlayer var4x = (IsoPlayer)var0x;
               if (!var4x.isLocalPlayer()) {
                  if (!var0x.getVariableBoolean("PlayedSwingSound")) {
                     if (!var0x.getVariableBoolean("NPCFWShoveSound")
                        && !var4x.isDoShove()
                        && !var4x.isPerformingShoveAnimation()
                        && !var4x.isPerformingStompAnimation()) {
                        var0x.setVariable("PlayedSwingSound", true);
                        HandWeapon var5x = CombatManager.getInstance().getWeapon(var0x);
                        if (var5x != null) {
                           String var6x = null;
                           if (var3x != null && !var3x.trim().isEmpty()) {
                              var6x = var5x.getSoundByID(var3x);
                           }

                           playNpcSound(var0x, var6x != null ? var6x : var5x.getSwingSound());
                        }
                     } else {
                        var0x.setVariable("PlayedSwingSound", true);
                        playNpcSound(var0x, isNpcStompSound(var4x) ? "AttackStomp" : "AttackShove");
                     }
                  }
               }
            }
         };
         var0.addAnimEventListener("PlaySwingSound", var2);
         IAnimEventListenerBoolean var3 = (var0x, var1x) -> {
            if (var1x && var0x instanceof IsoPlayer) {
               IsoPlayer var2x = (IsoPlayer)var0x;
               if (!var2x.isLocalPlayer()) {
                  if (!var0x.getVariableBoolean("PlayedSwingSound")) {
                     if (var0x.getVariableBoolean("NPCFWShoveSound") || var2x.isDoShove() || var2x.isShoveStompAnim() || var2x.isPerformingShoveAnimation()) {
                        var0x.setVariable("PlayedSwingSound", true);
                        playNpcSound(var0x, isNpcStompSound(var2x) ? "AttackStomp" : "AttackShove");
                     }
                  }
               }
            }
         };
         var0.addAnimEventListener("ShoveAnim", var3);
         IAnimEventListenerBoolean var4 = (var0x, var1x) -> {
            if (var1x && var0x instanceof IsoPlayer) {
               IsoPlayer var2x = (IsoPlayer)var0x;
               if (!var2x.isLocalPlayer()) {
                  if (!var0x.getVariableBoolean("PlayedSwingSound")) {
                     var0x.setVariable("PlayedSwingSound", true);
                     playNpcSound(var0x, "AttackStomp");
                  }
               }
            }
         };
         var0.addAnimEventListener("StompAnim", var4);
         IAnimEventListenerString var5 = (var0x, var1x, var2x, var3x) -> {
            if (var0x instanceof IsoPlayer && !((IsoPlayer)var0x).isLocalPlayer()) {
               if (!var0x.getVariableBoolean("PlayerVoiceSound")) {
                  var0x.setVariable("PlayerVoiceSound", true);
                  IsoPlayer var4x = (IsoPlayer)var0x;
                  var4x.stopPlayerVoiceSound(var3x);
                  var4x.playerVoiceSound(var3x);
               }
            }
         };
         var0.addAnimEventListener("PlayerVoiceSound", var5);
         IAnimEventListenerNoParam var6 = var0x -> {
            if (var0x instanceof IsoPlayer && !((IsoPlayer)var0x).isLocalPlayer()) {
               HandWeapon var1x = CombatManager.getInstance().getWeapon(var0x);
               if (var1x != null) {
                  var0x.playSound(var1x.getRackSound());
               }
            }
         };
         var0.addAnimEventListener("playRackSound", var6);
         IAnimEventListenerNoParam var7 = var0x -> {
            if (var0x instanceof IsoPlayer && !((IsoPlayer)var0x).isLocalPlayer()) {
               HandWeapon var1x = CombatManager.getInstance().getWeapon(var0x);
               if (var1x != null) {
                  var0x.playSound(var1x.getClickSound());
               }
            }
         };
         var0.addAnimEventListener("playClickSound", var7);
         IAnimEventListenerNoParam var8 = var0x -> {
            if (var0x instanceof IsoPlayer && !((IsoPlayer)var0x).isLocalPlayer()) {
               if (var0x.getClickSound() != null) {
                  var0x.playSound(var0x.getClickSound());
                  var0x.setRecoilDelay(10.0F);
               }
            }
         };
         var0.addAnimEventListener("WeaponEmptyCheck", var8);
         System.out.println("[NPCFW] SwipeStatePlayer hooked for NPC combat (damage + sounds + voice).");
      } catch (Exception var9) {
         System.err.println("[NPCFW] SwipeStatePlayer hook failed: " + var9.getMessage());
         var9.printStackTrace();
      }
   }

   private static boolean hasNpcGroundAttackIntent(IsoPlayer var0, HandWeapon var1) {
      if (var0 != null && var1 != null) {
         try {
            if (var0.getVariableBoolean("NPCFWWeaponGroundAttack")) {
               return true;
            }
         } catch (Throwable var4) {
         }

         try {
            if (!var0.isAimAtFloor()) {
               return false;
            }
         } catch (Throwable var6) {
            return false;
         }

         try {
            if (var0.targetOnGround != null) {
               return true;
            }
         } catch (Throwable var3) {
         }

         try {
            return var0.getAttackVars().targetOnGround.getObject() != null || findNpcStompTargetById(var0) != null;
         } catch (Throwable var5) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean primeNpcGroundAttack(IsoPlayer var0, HandWeapon var1) {
      if (var0 != null && var0.isAimAtFloor()) {
         IsoGameCharacter var2 = null;

         try {
            var2 = var0.targetOnGround;
         } catch (Throwable var13) {
         }

         if (var2 == null) {
            try {
               IsoObject var3 = var0.getAttackVars().targetOnGround.getObject();
               if (var3 instanceof IsoGameCharacter) {
                  var2 = (IsoGameCharacter)var3;
               }
            } catch (Throwable var12) {
            }
         }

         if (var2 == null) {
            var2 = findNpcStompTargetById(var0);
         }

         if (var2 != null && !var2.isDead() && CombatTargetState.isGroundAttackable(var2)) {
            float var14 = var2.getX() - var0.getX();
            float var4 = var2.getY() - var0.getY();
            float var5 = (float)Math.sqrt(var14 * var14 + var4 * var4);
            float var6 = Math.min(var5, 0.58F);
            boolean var7 = var0.getVariableBoolean("NPCFWWeaponGroundAttack") && var1 != null && !var1.isBareHands();
            boolean var8 = !var7 && (var0.isDoShove() || var0.isShoveStompAnim() || var1 == null || var1.isBareHands());

            try {
               var0.targetOnGround = var2;
            } catch (Throwable var11) {
            }

            var0.setDoShove(var8);
            var0.setAimAtFloor(true, var6);
            var0.setShoveStompAnim(var8);
            if (var7) {
               var0.setVariable("AimFloorAnim", true);
            }

            try {
               var0.getAttackVars().targetOnGround.set(var2);
               var0.getAttackVars().aimAtFloor = true;
               var0.getAttackVars().doShove = var8;
               var0.getAttackVars().targetDistance = var6;
            } catch (Throwable var10) {
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static IsoGameCharacter findNpcStompTargetById(IsoPlayer var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            String var1 = var0.getVariableString("NPCFWStompTargetId");
            if (var1 == null || var1.trim().isEmpty()) {
               return null;
            }

            int var2 = Integer.parseInt(var1.trim());
            if (IsoWorld.instance == null || IsoWorld.instance.currentCell == null) {
               return null;
            }

            for (IsoMovingObject var4 : IsoWorld.instance.currentCell.getObjectList()) {
               if (var4 instanceof IsoGameCharacter && var4.getID() == var2) {
                  return (IsoGameCharacter)var4;
               }
            }
         } catch (Throwable var5) {
         }

         return null;
      }
   }

   private static boolean isNpcStompSound(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            if (var0.getVariableBoolean("NPCFWWeaponGroundAttack")) {
               return false;
            }
         } catch (Throwable var3) {
         }

         try {
            if (var0.isPerformingStompAnimation() || var0.isShoveStompAnim()) {
               return true;
            }
         } catch (Throwable var5) {
         }

         try {
            IsoObject var1 = var0.getAttackVars().targetOnGround.getObject();
            if (var1 != null && var0.getAttackVars().targetDistance < 0.6F) {
               return true;
            }
         } catch (Throwable var2) {
         }

         try {
            return var0.isAimAtFloor() && var0.targetOnGround != null;
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   private static void playNpcMeleeImpactSound(IsoGameCharacter var0, HandWeapon var1, boolean var2) {
      if (var0 != null && var1 != null) {
         int var3 = 0;

         try {
            var3 = var0.getHitInfoList().size();
         } catch (Throwable var7) {
         }

         try {
            var3 = Math.max(var3, var0.getLastHitCount());
         } catch (Throwable var6) {
         }

         if (var3 > 0) {
            try {
               var0.getEmitter().stopSoundByName(var1.getSwingSound());
            } catch (Throwable var5) {
            }

            String var4 = resolveNpcMeleeImpactSound(var1, var2);
            NPCCombatAudio.playMeleeImpactAt(var0, var4);
         }
      }
   }

   private static long playNpcSound(IsoGameCharacter var0, String var1) {
      return NPCCombatAudio.playAt(var0, var1);
   }

   private static String resolveNpcMeleeImpactSound(HandWeapon var0, boolean var1) {
      if (var0 == null) {
         return null;
      } else {
         String var2 = null;
         if (var1) {
            try {
               var2 = nonBlankSound(var0.getHitFloorSound());
            } catch (Throwable var7) {
            }
         }

         if (var2 == null) {
            try {
               var2 = nonBlankSound(var0.getZombieHitSound());
            } catch (Throwable var6) {
            }
         }

         if (var2 == null) {
            try {
               var2 = nonBlankSound(var0.getImpactSound());
            } catch (Throwable var5) {
            }
         }

         if (var2 == null) {
            try {
               var2 = nonBlankSound(var0.getDoorHitSound());
            } catch (Throwable var4) {
            }
         }

         return var2 != null ? var2 : "BareHandsHit";
      }
   }

   private static String nonBlankSound(String var0) {
      return var0 != null && !var0.trim().isEmpty() ? var0 : null;
   }

   public boolean npcfwIsReady() {
      return initialized;
   }

   public String npcfwGetModVersion() {
      return NPCBootstrap.class.getPackage().getImplementationVersion();
   }

   public boolean npcfwOpenExternalUrl(String var1) {
      if (!"https://ko-fi.com/patricius".equals(var1) && !"https://discord.gg/KFqXt4n5VN".equals(var1)) {
         return false;
      } else {
         try {
            return DesktopBrowser.openURL(var1);
         } catch (Throwable var3) {
            System.out.println("[NPCFW] Could not open external link: " + var3.getMessage());
            return false;
         }
      }
   }

   public boolean npcfwIsNPC(Object var1) {
      return var1 instanceof IsoPlayer ? NPCController.has((IsoPlayer)var1) : var1 instanceof IsoNPC;
   }

   public boolean npcfwIsManagedRuntimeNPC(Object var1) {
      return var1 instanceof IsoNPC && NPCManager.getInstance().isManagedRuntimeNPC((IsoNPC)var1);
   }

   public KahluaTable npcfwCanTalk(Object var1, Object var2) {
      LLMConversationService.Result var3 = var1 instanceof IsoPlayer && var2 instanceof IsoNPC
         ? LLMConversationService.getInstance().canTalk((IsoPlayer)var1, (IsoNPC)var2)
         : null;
      return llmResult(var3, "REJECTED", LLMConversationService.text("NoTarget", "No valid conversation target."));
   }

   public KahluaTable npcfwStartTalk(Object var1, Object var2, String var3) {
      LLMConversationService.Result var4 = var1 instanceof IsoPlayer && var2 instanceof IsoNPC
         ? LLMConversationService.getInstance().startTalk((IsoPlayer)var1, (IsoNPC)var2, var3)
         : null;
      return llmResult(var4, "REJECTED", LLMConversationService.text("NoTarget", "No valid conversation target."));
   }

   public KahluaTable npcfwPollTalk(String var1, Object var2, Object var3) {
      LLMConversationService.Result var4 = var2 instanceof IsoPlayer && var3 instanceof IsoNPC
         ? LLMConversationService.getInstance().pollTalk(var1, (IsoPlayer)var2, (IsoNPC)var3)
         : null;
      return llmResult(var4, "INTERRUPTED", LLMConversationService.text("TargetUnavailable", "Conversation target is unavailable."));
   }

   public KahluaTable npcfwCancelTalk(String var1, Object var2, Object var3) {
      LLMConversationService.Result var4 = var2 instanceof IsoPlayer && var3 instanceof IsoNPC
         ? LLMConversationService.getInstance().cancelTalk(var1, (IsoPlayer)var2, (IsoNPC)var3)
         : null;
      return llmResult(var4, "REJECTED", LLMConversationService.text("TargetUnavailable", "Conversation target is unavailable."));
   }

   public KahluaTable npcfwStartProfileGeneration(String var1, String var2, String var3, String var4) {
      return llmResult(LLMConversationService.getInstance().startProfileGeneration(var1, var2, var3, var4), "ERROR", "");
   }

   public KahluaTable npcfwPollProfileGeneration(String var1) {
      return llmResult(LLMConversationService.getInstance().pollProfileGeneration(var1), "ERROR", "");
   }

   public boolean npcfwCancelProfileGeneration(String var1) {
      return LLMConversationService.getInstance().cancelProfileGeneration(var1);
   }

   public KahluaTable npcfwGetTalkHistory(Object var1, Object var2) {
      KahluaTable var3 = LuaManager.platform.newTable();
      if (var1 instanceof IsoPlayer && var2 instanceof IsoNPC) {
         int var4 = 1;

         for (NPCData.ConversationExchange var6 : LLMConversationService.getInstance().getTranscript((IsoPlayer)var1, (IsoNPC)var2)) {
            KahluaTable var7 = LuaManager.platform.newTable();
            var7.rawset("playerText", var6.playerText);
            var7.rawset("npcReply", var6.npcReply);
            var7.rawset("when", LLMConversationService.conversationWhen(var6));
            var7.rawset("location", var6.location.isEmpty() ? LLMConversationService.text("LocationUnknown", "location unknown") : var6.location);
            var7.rawset("provenance", "DELIVERED_DIALOGUE");
            var3.rawset((double)(var4++), var7);
         }

         return var3;
      } else {
         return var3;
      }
   }

   public KahluaTable npcfwGetTalkRelationship(Object var1, Object var2) {
      KahluaTable var3 = LuaManager.platform.newTable();
      if (var1 instanceof IsoPlayer && var2 instanceof IsoNPC) {
         NPCData.RelationshipState var4 = LLMConversationService.getInstance().getPersonalRelationship((IsoPlayer)var1, (IsoNPC)var2);
         if (var4 == null) {
            return var3;
         } else {
            var3.rawset("available", true);
            var3.rawset("trust", var4.getTrust());
            var3.rawset("warmth", var4.getWarmth());
            var3.rawset("respect", var4.getRespect());
            var3.rawset("fear", var4.getFear());
            var3.rawset("lastEvent", var4.getLastEvent());
            KahluaTable var5 = LuaManager.platform.newTable();
            int var6 = 1;

            for (NPCData.RelationshipMemory var8 : var4.getMemories()) {
               KahluaTable var9 = LuaManager.platform.newTable();
               var9.rawset("event", var8.event);
               var9.rawset("importance", var8.importance);
               var9.rawset("summary", var8.summary);
               var5.rawset((double)(var6++), var9);
            }

            var3.rawset("memories", var5);
            return var3;
         }
      } else {
         return var3;
      }
   }

   public boolean npcfwRememberPerception(Object var1, String var2, Object var3, Double var4, String var5, Double var6, Double var7, Double var8) {
      if (var1 instanceof IsoNPC && var2 != null) {
         IsoNPC var9 = (IsoNPC)var1;
         int var10 = var4 != null ? Math.max(0, var4.intValue()) : 0;
         double var11 = var6 != null ? var6 : var9.getX();
         double var13 = var7 != null ? var7 : var9.getY();
         double var15 = var8 != null ? var8 : var9.getZ();
         LLMConversationService.getInstance().rememberPerception(var9, var2, var3, var10, var5, var11, var13, var15);
         return true;
      } else {
         return false;
      }
   }

   private static KahluaTable llmResult(LLMConversationService.Result var0, String var1, String var2) {
      KahluaTable var3 = LuaManager.platform.newTable();
      var3.rawset("status", var0 != null ? var0.status : var1);
      var3.rawset("reason", var0 != null ? var0.reason : var2);
      var3.rawset("canTalk", var0 != null && "OK".equals(var0.status));
      var3.rawset("requestId", var0 != null && var0.requestId != null ? var0.requestId : "");
      var3.rawset("reply", var0 != null && var0.reply != null ? var0.reply : "");
      var3.rawset("text", var0 != null && var0.text != null ? var0.text : "");
      var3.rawset("orderId", var0 != null ? var0.orderId : "");
      var3.rawset("orderStatus", var0 != null ? var0.orderStatus : "");
      var3.rawset("orderSummary", var0 != null ? var0.orderSummary : "");
      var3.rawset("actorName", var0 != null ? var0.actorName : "");
      return var3;
   }

   private static KahluaTable speechResult(SpeechService.Reply var0) {
      KahluaTable var1 = LuaManager.platform.newTable();
      var1.rawset("status", var0.status);
      var1.rawset("reason", var0.reason);
      var1.rawset("requestId", var0.requestId);
      var1.rawset("text", var0.text);
      var1.rawset("available", var0.available);
      return var1;
   }

   public KahluaTable npcfwSpeechStatus() {
      return speechResult(SpeechService.getInstance().status());
   }

   public KahluaTable npcfwSpeechWarmup() {
      SpeechService var1 = SpeechService.getInstance();
      var1.warmup();
      return speechResult(var1.status());
   }

   public KahluaTable npcfwSpeechStart(Object var1, Object var2) {
      Object var3 = var1 instanceof IsoPlayer && var2 instanceof IsoNPC ? SpeechHints.names((IsoPlayer)var1, (IsoNPC)var2) : new ArrayList();
      return speechResult(SpeechService.getInstance().start((List<String>)var3));
   }

   public KahluaTable npcfwSpeechStop() {
      return speechResult(SpeechService.getInstance().stop());
   }

   public KahluaTable npcfwSpeechPoll(String var1) {
      return speechResult(SpeechService.getInstance().poll(var1));
   }

   public KahluaTable npcfwSpeechCancel(String var1) {
      return speechResult(SpeechService.getInstance().cancel(var1));
   }

   public KahluaTable npcfwSpeechListenStart(Object var1, Object var2) {
      Object var3 = var1 instanceof IsoPlayer && var2 instanceof IsoNPC ? SpeechHints.names((IsoPlayer)var1, (IsoNPC)var2) : new ArrayList();
      return speechResult(SpeechService.getInstance().listenStart((List<String>)var3));
   }

   public KahluaTable npcfwSpeechListenPoll() {
      return speechResult(SpeechService.getInstance().listenPoll());
   }

   public KahluaTable npcfwSpeechListenStop() {
      return speechResult(SpeechService.getInstance().listenStop());
   }

   public KahluaTable npcfwGetDirectOrderStatus(Object var1, Object var2) {
      KahluaTable var3 = LuaManager.platform.newTable();
      KahluaTable var4 = LuaManager.platform.newTable();
      var3.rawset("events", var4);
      if (var1 instanceof IsoPlayer && var2 instanceof IsoNPC) {
         IsoNPC var5 = (IsoNPC)var2;
         NPCDirectOrderController.Outcome var6 = NPCDirectOrderController.status(var5);
         var3.rawset("orderId", var6.orderId);
         var3.rawset("orderStatus", var6.orderStatus);
         var3.rawset("orderSummary", var6.orderSummary);
         var3.rawset("actorName", var6.actorName);
         if (var5.getNPCData() == null) {
            return var3;
         } else {
            int var7 = 1;

            for (NPCDirectOrderState.Event var9 : var5.getNPCData().getDirectOrderHistory()) {
               KahluaTable var10 = LuaManager.platform.newTable();
               var10.rawset("orderId", var9.orderId);
               var10.rawset("orderStatus", var9.status);
               var10.rawset("orderSummary", var9.summary);
               var10.rawset("actorName", var9.actorName);
               var4.rawset((double)(var7++), var10);
            }

            return var3;
         }
      } else {
         return var3;
      }
   }

   public boolean npcfwIsPartyAICharacter(Object var1) {
      return NPCProgression.isPartyAICharacter(var1);
   }

   public void npcfwFlushCombatSound(Object var1) {
      if (var1 instanceof IsoNPC) {
         IsoNPC var2 = (IsoNPC)var1;

         try {
            if (!var2.isPossessed()) {
               var2.updateEmitter();
            }
         } catch (Throwable var4) {
         }
      }
   }

   public boolean npcfwPlayRangedShotSound(Object var1, Object var2) {
      if (var1 instanceof IsoNPC && var2 instanceof HandWeapon) {
         IsoNPC var3 = (IsoNPC)var1;
         HandWeapon var4 = (HandWeapon)var2;
         return !var3.isPossessed() && var4.isRanged() ? NPCCombatAudio.playFirearmAt(var3, var4.getSwingSound()) != 0L : false;
      } else {
         return false;
      }
   }

   public boolean npcfwResolveRangedShot(Object var1, Object var2) {
      if (var1 instanceof IsoPlayer && var2 instanceof HandWeapon) {
         IsoPlayer var3 = (IsoPlayer)var1;
         HandWeapon var4 = (HandWeapon)var2;
         return resolveRangedShot(var3, var4, true);
      } else {
         return false;
      }
   }

   private static boolean resolveRangedShot(IsoPlayer var0, HandWeapon var1, boolean var2) {
      if (isFrameworkRangedAI(var0) && !var0.isDead()) {
         if (var0.getPrimaryHandItem() == var1 && var1.isRanged()) {
            CombatTactics.Context var3 = CombatTactics.peek(CombatTactics.blackboard(var0));
            if (var3 != null && var3.fire.pending && !var3.fire.claimed && var3.fire.weapon == var1) {
               if (!var2) {
                  var3.fire.collisionAt = System.currentTimeMillis();
               }

               if (RangedShotSafety.evaluate(var0, CombatTactics.blackboard(var0), var1) != RangedShotSafety.Result.READY) {
                  return false;
               } else if (!canResolveRangedShot(var0, var1)) {
                  return false;
               } else if ((!var2 || RangedFireControl.fallbackDue(var0, var1)) && RangedFireControl.claim(var0, var1)) {
                  boolean var4 = false;
                  boolean var5 = false;
                  boolean var6 = false;
                  HandWeapon var7 = null;

                  boolean var9;
                  try {
                     var4 = var0.isDoShove();
                     var5 = var0.isDoGrapple();
                     var6 = var0.isAimAtFloor();
                     var7 = var0.getUseHandWeapon();
                     var0.setDoShove(false);
                     var0.setDoGrapple(false);
                     var0.setAimAtFloor(false);
                     var0.setUseHandWeapon(var1);
                     var0.set(SwipeStatePlayer.LOWER_CONDITION, false);
                     var0.set(SwipeStatePlayer.ATTACKED, false);
                     CombatManager var8 = CombatManager.getInstance();

                     try {
                        var0.getAttackVars().clear();
                     } catch (Throwable var32) {
                     }

                     var8.calculateAttackVars(var0);
                     var0.getAttackVars().setWeapon(var1);
                     var0.setUseHandWeapon(var1);
                     var0.setAimAtFloor(false);
                     var0.setDoShove(false);
                     var0.setDoGrapple(false);
                     var8.attackCollisionCheck(var0, var1, SwipeStatePlayer.instance(), AttackType.NONE);
                     RangedFireControl.collisionFinished(var0);
                     return RangedFireControl.confirmed(var0, var1);
                  } catch (Throwable var33) {
                     logBootstrap("npcfwResolveRangedShot failed: " + var33.getClass().getName() + ": " + var33.getMessage());
                     var9 = false;
                  } finally {
                     try {
                        var0.setDoShove(var4);
                     } catch (Throwable var31) {
                     }

                     try {
                        var0.setDoGrapple(var5);
                     } catch (Throwable var30) {
                     }

                     try {
                        var0.setAimAtFloor(var6);
                     } catch (Throwable var29) {
                     }

                     try {
                        var0.setUseHandWeapon(var7);
                     } catch (Throwable var28) {
                     }
                  }

                  return var9;
               } else {
                  return false;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isFrameworkRangedAI(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else if (var0 instanceof IsoNPC) {
         try {
            return !((IsoNPC)var0).isPossessed();
         } catch (Throwable var2) {
            return true;
         }
      } else {
         return NPCPossession.isAIControlledOriginal(var0);
      }
   }

   public boolean npcfwRangedShotConfirmed(Object var1, Object var2) {
      return var1 instanceof IsoPlayer && var2 instanceof HandWeapon && RangedFireControl.confirmed((IsoPlayer)var1, (HandWeapon)var2);
   }

   public String npcfwRangedFireGate(Object var1, Object var2) {
      if (var1 instanceof IsoPlayer && var2 instanceof HandWeapon) {
         IsoPlayer var3 = (IsoPlayer)var1;
         if (NPCPossession.isCursorControlledCharacter(var3)) {
            return "ready";
         } else {
            RangedShotSafety.Result var4 = RangedShotSafety.evaluate(var3, CombatTactics.blackboard(var3), (HandWeapon)var2);
            return var4 == RangedShotSafety.Result.READY ? "ready" : "blocked_" + var4.name().toLowerCase(Locale.ROOT);
         }
      } else {
         return "blocked_target";
      }
   }

   private static boolean canResolveRangedShot(IsoPlayer var0, HandWeapon var1) {
      try {
         if (var1.isSelectFire() && "Safe".equals(var1.getFireMode())) {
            return false;
         } else if (var1.isJammed()) {
            return false;
         } else if (var0.isUnlimitedAmmo()) {
            return true;
         } else {
            return var1.haveChamber() ? var1.isRoundChambered() : var1.getCurrentAmmoCount() >= Math.max(1, var1.getAmmoPerShoot());
         }
      } catch (Throwable var3) {
         return false;
      }
   }

   public boolean npcfwAwardXP(Object var1, Object var2, Double var3, Boolean var4, Boolean var5) {
      return NPCProgression.awardXP(var1, var2, var3, var4, var5);
   }

   public int npcfwBeginPartyRestFromOrder(Object var1) {
      return this.npcfwBeginPartyRest(var1, null);
   }

   public int npcfwBeginPartyRest(Object var1, Object var2) {
      return !(var1 instanceof IsoPlayer) ? -1 : PartyRestCoordinator.begin((IsoPlayer)var1, var2);
   }

   public int npcfwGetPartyRestStatus(Object var1) {
      return var1 instanceof IsoPlayer ? PartyRestCoordinator.getStatus((IsoPlayer)var1) : 0;
   }

   public String npcfwGetPartyRestMessage(Object var1) {
      return var1 instanceof IsoPlayer ? PartyRestCoordinator.getMessage((IsoPlayer)var1) : "";
   }

   public void npcfwCancelPartyRest(Object var1) {
      PartyRestCoordinator.cancel(var1 instanceof IsoPlayer ? (IsoPlayer)var1 : null);
   }

   public boolean npcfwIsPartyRestActive() {
      return PartyRestCoordinator.isControlSwitchBlocked();
   }

   public void npcfwSyncPartySleep() {
      PartyRestCoordinator.update();
   }

   public boolean npcfwKickPartySleepTimeSkip(Object var1) {
      return PartyRestCoordinator.kickVanillaSleepGate(var1 instanceof IsoPlayer ? (IsoPlayer)var1 : null);
   }

   public void npcfwOrderFollow(Object var1, Object var2) {
      try {
         if (var1 instanceof IsoNPC && var2 instanceof IsoMovingObject) {
            IsoNPC var3 = (IsoNPC)var1;
            if (!NPCManager.isActivePartyMember(var3) && !NPCManager.getInstance().hasActivePartySlot()) {
               var3.setBaseResidentGuard();
               GibberishBridge.emit(var3, "Orders|Cannot perform the given player order");
            } else {
               PartyLinkManager.linkToLeader(var3, (IsoMovingObject)var2);
               var3.setOrderFollow((IsoMovingObject)var2);
            }
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwOrderFollow error: " + var4.getMessage());
      }
   }

   public void npcfwOrderGuard(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            IsoNPC var2 = (IsoNPC)var1;
            PartyLinkManager.unlink(var2);
            if (NPCManager.isActivePartyMember(var2)) {
               var2.setOrderStay();
               GibberishBridge.emit(var2, "Orders|Stay-in-place order accepted");
            } else {
               var2.setOrderGuard();
               GibberishBridge.emit(var2, "Orders|Guard order accepted");
            }
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwOrderGuard error: " + var3.getMessage());
      }
   }

   public void npcfwOrderStay(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            PartyLinkManager.unlink((IsoNPC)var1);
            ((IsoNPC)var1).setOrderStay();
            GibberishBridge.emit((IsoNPC)var1, "Orders|Stay-in-place order accepted");
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwOrderStay error: " + var3.getMessage());
      }
   }

   public void npcfwSetROE(Object var1, String var2) {
      try {
         if (var1 instanceof IsoPlayer && var2 != null) {
            setCharacterROE((IsoPlayer)var1, var2);
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetROE error: " + var4.getMessage());
      }
   }

   public String npcfwGetROE(Object var1) {
      try {
         if (var1 instanceof IsoPlayer) {
            return getCharacterROE((IsoPlayer)var1);
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwGetROE error: " + var3.getMessage());
      }

      return "mixed";
   }

   public String npcfwGetAmmoBlocker(Object var1) {
      return var1 instanceof IsoNPC ? SafehouseEquipmentReadiness.ammoBlocker((IsoNPC)var1) : "";
   }

   private static void setCharacterROE(IsoPlayer var0, String var1) {
      if (var0 != null) {
         String var2 = RulesOfEngagement.normalize(var1);
         Blackboard var3 = blackboardForPartyCharacter(var0);
         if (var3 != null) {
            var3.set("roe", var2);
         }

         RulesOfEngagement.storeOn(var0, var2);
      }
   }

   private static String getCharacterROE(IsoPlayer var0) {
      if (var0 == null) {
         return "mixed";
      } else {
         String var1 = RulesOfEngagement.storedOn(var0);
         if (var1 != null) {
            return var1;
         } else {
            Blackboard var2 = blackboardForPartyCharacter(var0);
            return var2 != null ? RulesOfEngagement.normalize(var2.getString("roe", "mixed")) : "mixed";
         }
      }
   }

   private static Blackboard blackboardForPartyCharacter(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         return ((IsoNPC)var0).getBlackboard();
      } else {
         try {
            if (var0 == NPCPossession.getOriginalPlayer() && NPCPossession.getOriginalPlayerAI() != null) {
               return NPCPossession.getOriginalPlayerAI().getBlackboard();
            }
         } catch (Throwable var2) {
         }

         return null;
      }
   }

   public void npcfwSetStance(Object var1, String var2) {
      try {
         if (!(var1 instanceof IsoPlayer)) {
            return;
         }

         IsoPlayer var3 = (IsoPlayer)var1;
         Blackboard var4 = null;
         if (var3 instanceof IsoNPC) {
            IsoNPC var5 = (IsoNPC)var3;
            var4 = var5.getBlackboard();
            if (var5.getNPCData() != null) {
               var5.getNPCData().stance = CombatStance.normalize(var2);
            }
         } else if (var3 == NPCPossession.getOriginalPlayer() && NPCPossession.getOriginalPlayerAI() != null) {
            var4 = NPCPossession.getOriginalPlayerAI().getBlackboard();
         }

         CombatStance.apply(var3, var4, var2);
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwSetStance error: " + var6.getMessage());
      }
   }

   public String npcfwGetStance(Object var1) {
      try {
         if (!(var1 instanceof IsoPlayer)) {
            return "defensive";
         } else {
            IsoPlayer var2 = (IsoPlayer)var1;
            Blackboard var3 = null;
            if (var2 instanceof IsoNPC) {
               var3 = ((IsoNPC)var2).getBlackboard();
            } else if (var2 == NPCPossession.getOriginalPlayer() && NPCPossession.getOriginalPlayerAI() != null) {
               var3 = NPCPossession.getOriginalPlayerAI().getBlackboard();
            }

            return CombatStance.get(var2, var3);
         }
      } catch (Exception var4) {
         return "defensive";
      }
   }

   public void npcfwSetCQBMode(Object var1, boolean var2) {
      try {
         if (var1 instanceof IsoPlayer) {
            CQBMode.setEnabled((IsoPlayer)var1, var2);
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetCQBMode error: " + var4.getMessage());
      }
   }

   public boolean npcfwGetCQBMode(Object var1) {
      try {
         return var1 instanceof IsoPlayer && CQBMode.isEnabled((IsoPlayer)var1);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwGetCQBMode error: " + var3.getMessage());
         return false;
      }
   }

   public String npcfwGetPartyFormation(Object var1) {
      return PartyFormation.get(var1).name();
   }

   public void npcfwSetPartyFormation(Object var1, String var2) {
      if (var1 instanceof IsoPlayer && NPCPossession.isControlledCharacter((IsoPlayer)var1)) {
         PartyFormation.parse(var2).setGroup((IsoPlayer)var1);
      }
   }

   public void npcfwOrderClear(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            ((IsoNPC)var1).clearOrder();
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwOrderClear error: " + var3.getMessage());
      }
   }

   public boolean npcfwOrderEnterVehicle(Object var1, Object var2, Double var3) {
      try {
         int var4 = var3 != null ? var3.intValue() : -1;
         if (var1 instanceof IsoNPC) {
            ((IsoNPC)var1).setOrderEnterVehicle(var2, var4);
            return true;
         }

         PlayerAIController var5 = NPCPossession.getOriginalPlayerAI();
         IsoPlayer var6 = NPCPossession.getOriginalPlayer();
         if (var5 != null && var6 != null && var1 == var6) {
            return var5.requestEnterVehicle(var2, var4);
         }
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwOrderEnterVehicle error: " + var7.getMessage());
      }

      return false;
   }

   public int npcfwOrderPartyEnterLeaderVehicle(Object var1) {
      try {
         if (var1 instanceof IsoPlayer) {
            return NPCPossession.orderFollowersIntoLeaderVehicle((IsoPlayer)var1);
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwOrderPartyEnterLeaderVehicle error: " + var3.getMessage());
      }

      return 0;
   }

   public boolean npcfwFinishVehicleEntryAction(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            ((IsoNPC)var1).finishVehicleEntryAction();
            return true;
         }

         PlayerAIController var2 = NPCPossession.getOriginalPlayerAI();
         IsoPlayer var3 = NPCPossession.getOriginalPlayer();
         if (var2 != null && var3 != null && var1 == var3) {
            var2.cancelVehicleEntryAction();
            return true;
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwFinishVehicleEntryAction error: " + var4.getMessage());
      }

      return false;
   }

   public boolean npcfwSetVehicleEntryApproachSeat(Object var1, Object var2, Double var3) {
      try {
         int var4 = var3 != null ? var3.intValue() : -1;
         if (var1 instanceof IsoNPC) {
            return ((IsoNPC)var1).setVehicleEntryApproachSeat(var2, var4);
         } else {
            PlayerAIController var5 = NPCPossession.getOriginalPlayerAI();
            IsoPlayer var6 = NPCPossession.getOriginalPlayer();
            return var5 != null && var6 != null && var1 == var6 && var5.setVehicleEntryApproachSeat(var2, var4);
         }
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwSetVehicleEntryApproachSeat error: " + var7.getMessage());
         return false;
      }
   }

   public boolean npcfwFinishVehicleExitAction(Object var1) {
      try {
         if (!(var1 instanceof IsoPlayer)) {
            return false;
         } else {
            IsoPlayer var2 = (IsoPlayer)var1;
            Blackboard var3 = blackboardForPartyCharacter(var2);
            return ExitVehicleLeaf.completeVanillaExit(var2, var3);
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwFinishVehicleExitAction error: " + var4.getMessage());
         return false;
      }
   }

   public void npcfwVehicleEntryDebug(String var1) {
      VehicleEntryDebug.log("Lua", var1);
   }

   public String npcfwGetVehicleEntryDebugPath() {
      return VehicleEntryDebug.getPath();
   }

   public boolean npcfwToggleCharacterDebug(Object var1) {
      return var1 instanceof IsoNPC && PathfindingDebug.toggle((IsoNPC)var1);
   }

   public boolean npcfwIsCharacterDebug(Object var1) {
      return var1 instanceof IsoNPC && PathfindingDebug.isEnabled((IsoNPC)var1);
   }

   public String npcfwGetCharacterDebugPath(Object var1) {
      return var1 instanceof IsoNPC ? PathfindingDebug.getPath((IsoNPC)var1) : "";
   }

   public String npcfwAuditStorageAssignments() {
      return StorageAssignmentAudit.run();
   }

   public String npcfwProbeRenderState() {
      try {
         IsoPlayer var1 = IsoPlayer.getInstance();
         if (var1 == null) {
            return "no local player";
         } else {
            IsoNPC var2 = null;
            double var3 = Double.MAX_VALUE;

            for (IsoNPC var6 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var6 != null && !var6.isDead()) {
                  double var7 = var6.DistToSquared(var1);
                  if (var7 < var3) {
                     var3 = var7;
                     var2 = var6;
                  }
               }
            }

            if (var2 == null) {
               return "no phased in npc";
            } else {
               IsoGridSquare var11 = var2.getCurrentSquare();
               int var12 = IsoPlayer.getPlayerIndex();
               StringBuilder var8 = new StringBuilder();
               var8.append("npc=")
                  .append(var2.getNPCId())
                  .append(" dist=")
                  .append(String.format("%.1f", Math.sqrt(var3)))
                  .append(" doRender=")
                  .append(var2.getDoRender())
                  .append(" sceneCulled=")
                  .append(var2.isSceneCulled())
                  .append(" invisible=")
                  .append(var2.isInvisible())
                  .append(" onScreen=")
                  .append(var2.isOnScreen())
                  .append(" alpha=")
                  .append(var2.getAlpha(var12))
                  .append(" targetAlpha=")
                  .append(var2.getTargetAlpha(var12))
                  .append(" playerIndex=")
                  .append(IsoNPC.getPlayerIndex())
                  .append(" currentNull=")
                  .append(var11 == null);
               if (var11 != null) {
                  var8.append(" sqLightInfoNull=").append(var11.getLightInfo(var12) == null).append(" sqLightingNull=").append(var11.lighting[var12] == null);
               }

               var8.append(" hasModel=").append(var2.hasActiveModel());
               String var9 = var8.toString();
               System.out.println("[NPCFW] renderProbe " + var9);
               return var9;
            }
         }
      } catch (Throwable var10) {
         return "probe err: " + var10.getMessage();
      }
   }

   public String npcfwProbeMovement() {
      try {
         IsoPlayer var1 = IsoPlayer.getInstance();
         if (var1 == null) {
            return "no local player";
         } else {
            IsoNPC var2 = null;
            double var3 = Double.MAX_VALUE;

            for (IsoNPC var6 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var6 != null && !var6.isDead()) {
                  double var7 = var6.DistToSquared(var1);
                  if (var7 < var3) {
                     var3 = var7;
                     var2 = var6;
                  }
               }
            }

            if (var2 == null) {
               return "no phased in npc";
            } else {
               IsoNPC var21 = var2;
               IsoGridSquare var22 = var2.getCurrentSquare();
               StringBuilder var23 = new StringBuilder();
               var23.append("npc=").append(var2.getNPCId()).append(" dist=").append(String.format("%.1f", Math.sqrt(var3)));
               var23.append(" sitting=")
                  .append(var2.isSittingOnFurniture())
                  .append(" sitGround=")
                  .append(var2.isSitOnGround())
                  .append(" asleep=")
                  .append(var2.isAsleep())
                  .append(" blockMove=")
                  .append(var2.isBlockMovement())
                  .append(" collidable=")
                  .append(var2.isCollidable());
               Vector2 var8 = var2.playerMoveDir;
               boolean var9 = var8 != null && var8.x * var8.x + var8.y * var8.y > 1.0E-6F;
               var23.append(" moveDir=").append(var9 ? String.format("%.2f,%.2f", var8.x, var8.y) : "zero").append(" justMoved=").append(var2.isJustMoved());
               if (var22 == null) {
                  var23.append(" currentNull=true");
                  String var24 = var23.toString();
                  System.out.println("[NPCFW] moveProbe " + var24);
                  return var24;
               } else {
                  boolean var10 = var22.haveFire() || var22.hasFireObject() || var22.hasLitCampfire();
                  boolean var11 = NavGrid.isNavigationFloor(var22);
                  var23.append(" hasStairs=").append(var22.HasStairs()).append(" fire=").append(var10).append(" navFloor=").append(var11);
                  boolean var12 = false;
                  boolean var13 = false;

                  for (int var14 = 0; var14 < 4; var14++) {
                     float var15 = var14 == 0 ? 1.0F : (var14 == 1 ? -1.0F : 0.0F);
                     float var16 = var14 == 2 ? 1.0F : (var14 == 3 ? -1.0F : 0.0F);
                     Vector2 var17 = new Vector2(var15, var16);
                     boolean var18 = NavSpeedPolicy.canSteer(var21, var17, 0.65F);
                     if (var18) {
                        var12 = true;
                     }

                     IsoGridSquare var19 = NavGrid.getSquare(
                        (int)Math.floor(var21.getX() + var15), (int)Math.floor(var21.getY() + var16), (int)Math.floor(var21.getZ())
                     );
                     if (!var18 && var19 != null && var22.getDoorTo(var19) != null && NavGrid.doorEdgeCost(var22, var19) != 0) {
                        var13 = true;
                     }
                  }

                  var23.append(" anyCardinalSteer=").append(var12).append(" closedDoorVeto=").append(var13);
                  String var25 = var23.toString();
                  System.out.println("[NPCFW] moveProbe " + var25);
                  return var25;
               }
            }
         }
      } catch (Throwable var20) {
         return "moveProbe err: " + var20.getMessage();
      }
   }

   public boolean npcfwOrderExitVehicle(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            ((IsoNPC)var1).setOrderExitVehicle();
            return true;
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwOrderExitVehicle error: " + var3.getMessage());
      }

      return false;
   }

   public boolean npcfwSwapVehicleSeats(Object var1, Object var2) {
      try {
         if (var1 instanceof IsoPlayer && var2 instanceof IsoPlayer) {
            return VehicleAccess.swapSeats((IsoPlayer)var1, (IsoPlayer)var2);
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSwapVehicleSeats error: " + var4.getMessage());
      }

      return false;
   }

   public boolean npcfwOrderDriveTo(Object var1, Double var2, Double var3, Double var4) {
      try {
         if (var1 instanceof IsoPlayer && var2 != null && var3 != null) {
            float var5 = var4 != null ? var4.floatValue() : ((IsoPlayer)var1).getZ();
            return NPCVehicleDriver.orderDriveTo((IsoPlayer)var1, var2.floatValue(), var3.floatValue(), var5);
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwOrderDriveTo error: " + var6.getMessage());
      }

      return false;
   }

   public boolean npcfwOrderFollowVehicle(Object var1, Object var2) {
      try {
         if (var1 instanceof IsoPlayer && var2 instanceof IsoPlayer) {
            IsoPlayer var3 = (IsoPlayer)var1;
            IsoPlayer var4 = (IsoPlayer)var2;
            if (var4 != this.activePartyLeader()) {
               return false;
            } else {
               boolean var5 = var3 instanceof IsoNPC ? NPCManager.isActivePartyMember((IsoNPC)var3) : NPCPossession.isAIControlledOriginal(var3);
               return var5 && NPCVehicleDriver.orderFollowVehicle(var3, var4);
            }
         } else {
            return false;
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwOrderFollowVehicle error: " + var6.getMessage());
         return false;
      }
   }

   public boolean npcfwCanOrderFollowVehicle(Object var1, Object var2) {
      try {
         return var1 instanceof IsoPlayer && var2 instanceof IsoPlayer && NPCVehicleDriver.canOrderFollowVehicle((IsoPlayer)var1, (IsoPlayer)var2);
      } catch (Exception var4) {
         return false;
      }
   }

   public boolean npcfwIsFollowingVehicle(Object var1, Object var2) {
      try {
         return var1 instanceof IsoPlayer
            && (var2 == null || var2 instanceof IsoPlayer)
            && NPCVehicleDriver.isFollowingVehicle((IsoPlayer)var1, (IsoPlayer)var2);
      } catch (Exception var4) {
         return false;
      }
   }

   public void npcfwStopDriving(Object var1) {
      try {
         if (var1 instanceof IsoPlayer) {
            NPCVehicleDriver.stopDriving((IsoPlayer)var1);
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwStopDriving error: " + var3.getMessage());
      }
   }

   public boolean npcfwIsDriving(Object var1) {
      try {
         return var1 instanceof IsoPlayer && NPCVehicleDriver.isDriving((IsoPlayer)var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwSetDrivingSpeedMode(Object var1, String var2) {
      try {
         return var1 instanceof IsoPlayer && NPCVehicleDriver.setSpeedMode((IsoPlayer)var1, var2);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetDrivingSpeedMode error: " + var4.getMessage());
         return false;
      }
   }

   public String npcfwGetDrivingSpeedMode(Object var1) {
      try {
         return var1 instanceof IsoPlayer ? NPCVehicleDriver.getSpeedMode((IsoPlayer)var1) : "max";
      } catch (Exception var3) {
         return "max";
      }
   }

   public boolean npcfwToggleVehicleDebug() {
      try {
         return NPCVehicleDriver.toggleDebug();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwSetVehicleDebug(Boolean var1) {
      try {
         return NPCVehicleDriver.setDebugEnabled(var1 != null && var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwIsVehicleDebug() {
      try {
         return NPCVehicleDriver.isDebugEnabled();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwSetVehicleOptimizedDriving(Boolean var1) {
      try {
         return NPCVehicleDriver.setOptimizedDriving(var1 == null || var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwIsVehicleOptimizedDriving() {
      try {
         return NPCVehicleDriver.isOptimizedDriving();
      } catch (Exception var2) {
         return true;
      }
   }

   public int npcfwPreparePapaChadProjectiles(Boolean var1) {
      return PapaChadVehicleCompatibility.prepareProjectiles(var1 == null || var1);
   }

   public boolean npcfwSetShowCharacterNames(Boolean var1) {
      return NPCVanillaPresentation.setCharacterNamesEnabled(var1 == null || var1);
   }

   public boolean npcfwSetNPCFatigueRate(Double var1) {
      if (var1 == null) {
         return false;
      } else {
         IsoNPC.setNPCFatigueRate(var1);
         return true;
      }
   }

   public boolean npcfwSetNPCHungerRate(Double var1) {
      if (var1 == null) {
         return false;
      } else {
         IsoNPC.setNPCHungerRate(var1);
         return true;
      }
   }

   public boolean npcfwSetNPCThirstRate(Double var1) {
      if (var1 == null) {
         return false;
      } else {
         IsoNPC.setNPCThirstRate(var1);
         return true;
      }
   }

   public boolean npcfwSetNPCSleepThreshold(Double var1) {
      if (var1 == null) {
         return false;
      } else {
         SafehouseSleepSystem.setAutoSleepThreshold(var1.floatValue());
         return true;
      }
   }

   public boolean npcfwSetNPCAutoSelfCare(Boolean var1) {
      boolean var2 = var1 == null || var1;
      SelfCareCoordinator.setAutoSelfCareEnabled(var2);
      SafehouseSleepSystem.setAutomaticSleepEnabled(var2);
      return true;
   }

   public boolean npcfwSetNPCBumpingDisabled(Boolean var1) {
      IsoMovingObjectBumpPatch.setNPCBumpingDisabled(var1 != null && var1);
      return true;
   }

   public boolean npcfwSetSafehouseAlertRadius(Double var1) {
      if (var1 == null) {
         return false;
      } else {
         SafehouseThreatAlert.setHearingRadius(var1);
         return true;
      }
   }

   public boolean npcfwToggleVehicleRoadDebug() {
      try {
         return NPCVehicleDriver.toggleRoadDebug();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwSetVehicleRoadDebug(Boolean var1) {
      try {
         return NPCVehicleDriver.setRoadDebugEnabled(var1 != null && var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwIsVehicleRoadDebug() {
      try {
         return NPCVehicleDriver.isRoadDebugEnabled();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwTogglePathfindingDebug() {
      try {
         return PathDebugRenderer.toggle();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwSetPathfindingDebug(Boolean var1) {
      try {
         return PathDebugRenderer.setEnabled(var1 != null && var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwIsPathfindingDebug() {
      try {
         return PathDebugRenderer.isEnabled();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwPathfindingCancelProbe(Object var1, String var2) {
      try {
         if (!(var1 instanceof IsoPlayer)) {
            return false;
         } else {
            PathfindingDebug.cancelProbe((IsoPlayer)var1, var2);
            return true;
         }
      } catch (Exception var4) {
         return false;
      }
   }

   public boolean npcfwToggleFieldOfViewDebug() {
      fieldOfViewDebug = !fieldOfViewDebug;
      return fieldOfViewDebug;
   }

   public boolean npcfwIsFieldOfViewDebug() {
      return fieldOfViewDebug;
   }

   public KahluaTable npcfwGetFieldOfViewDebugData() {
      if (!fieldOfViewDebug) {
         return null;
      } else {
         KahluaTable var1 = LuaManager.platform.newTable();
         IsoPlayer var2 = getActivePlayer();
         if (var2 == null) {
            return var1;
         } else {
            int var3 = 1;

            for (IsoPlayer var5 : NPCManager.getInstance().getPhasedInNPCs()) {
               var3 = addFieldOfViewDebugEntry(var1, var3, var5, var2);
            }

            if (NPCPossession.getOriginalPlayerAI() != null) {
               addFieldOfViewDebugEntry(var1, var3, NPCPossession.getOriginalPlayer(), var2);
            }

            return var1;
         }
      }
   }

   private static int addFieldOfViewDebugEntry(KahluaTable var0, int var1, IsoPlayer var2, IsoPlayer var3) {
      if (var2 != null && !var2.isDead() && !NPCPossession.isCursorControlledCharacter(var2) && (int)var2.getZ() == (int)var3.getZ()) {
         float var4 = var2.getForwardDirection().x;
         float var5 = var2.getForwardDirection().y;
         if (Float.isFinite(var4) && Float.isFinite(var5) && !(var4 * var4 + var5 * var5 < 0.001F)) {
            float[] var6 = worldToScreen(var2.getX(), var2.getY(), var2.getZ());
            if (var6 == null) {
               return var1;
            } else {
               float[] var7 = worldToScreen(var2.getX() + 1.0F, var2.getY(), var2.getZ());
               float[] var8 = worldToScreen(var2.getX(), var2.getY() + 1.0F, var2.getZ());
               if (var7 != null && var8 != null) {
                  KahluaTable var9 = LuaManager.platform.newTable();
                  var9.rawset("x", (double)var6[0]);
                  var9.rawset("y", (double)var6[1]);
                  var9.rawset("xx", (double)(var7[0] - var6[0]));
                  var9.rawset("xy", (double)(var7[1] - var6[1]));
                  var9.rawset("yx", (double)(var8[0] - var6[0]));
                  var9.rawset("yy", (double)(var8[1] - var6[1]));
                  var9.rawset("heading", Math.atan2(var5, var4));
                  var9.rawset("halfAngle", Math.acos(TargetSelector.visionDot(var2, CombatTactics.blackboard(var2))));
                  var9.rawset("range", 30.0);
                  var9.rawset("closeRange", 2.0);
                  var0.rawset(var1, var9);
                  return var1 + 1;
               } else {
                  return var1;
               }
            }
         } else {
            return var1;
         }
      } else {
         return var1;
      }
   }

   public boolean npcfwToggleRangedCrosshair() {
      try {
         return RangedCrosshairDebugRenderer.toggleVisible();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwSetRangedCrosshairVisible(Boolean var1) {
      try {
         return RangedCrosshairDebugRenderer.setVisible(var1 != null && var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwIsRangedCrosshairVisible() {
      try {
         return RangedCrosshairDebugRenderer.isVisible();
      } catch (Exception var2) {
         return false;
      }
   }

   public boolean npcfwToggleRangedCrosshairDebug() {
      return this.npcfwToggleRangedCrosshair();
   }

   public boolean npcfwSetRangedCrosshairDebug(Boolean var1) {
      return this.npcfwSetRangedCrosshairVisible(var1);
   }

   public boolean npcfwIsRangedCrosshairDebug() {
      return this.npcfwIsRangedCrosshairVisible();
   }

   public KahluaTable npcfwGetRangedCrosshairData() {
      KahluaTable var1 = LuaManager.platform.newTable();
      if (!RangedCrosshairDebugRenderer.isVisible()) {
         return var1;
      } else {
         int[] var2 = new int[]{1};

         try {
            for (IsoPlayer var4 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var4 instanceof IsoNPC) {
                  IsoNPC var5 = (IsoNPC)var4;
                  addRangedCrosshairDebugEntry(var1, var2, var5, var5.getBlackboard());
               }
            }

            PlayerAIController var7 = NPCPossession.getOriginalPlayerAI();
            IsoPlayer var8 = NPCPossession.getOriginalPlayer();
            if (var7 != null && var8 != null) {
               addRangedCrosshairDebugEntry(var1, var2, var8, var7.getBlackboard());
            }
         } catch (Throwable var6) {
         }

         return var1;
      }
   }

   public KahluaTable npcfwGetRangedCrosshairDebugData() {
      return this.npcfwGetRangedCrosshairData();
   }

   private static void addRangedCrosshairDebugEntry(KahluaTable var0, int[] var1, IsoPlayer var2, Blackboard var3) {
      try {
         if (var0 == null || var1 == null || var2 == null || var3 == null) {
            return;
         }

         if (NPCPossession.isCursorControlledCharacter(var2)) {
            return;
         }

         if (var2.isDead()) {
            return;
         }

         InventoryItem var4 = var2.getPrimaryHandItem();
         if (!(var4 instanceof HandWeapon) || !((HandWeapon)var4).isRanged()) {
            return;
         }

         HandWeapon var5 = (HandWeapon)var4;
         NPCVirtualAim.Snapshot var6 = NPCVirtualAim.snapshot(var2);
         long var7 = System.currentTimeMillis();
         boolean var9 = var6 != null && var6.active && var7 - var6.updatedAt <= 1500L;
         boolean var10 = var3.getBool("ranged.crosshairActive", false);
         long var11 = var3.getLong("ranged.crosshairUpdatedAt", 0L);
         if (var9) {
            var10 = true;
            var11 = var6.updatedAt;
         }

         if (var10 && (var11 <= 0L || var7 - var11 > 1500L)) {
            var10 = false;
         }

         if (!var10 && !var2.isAiming()) {
            return;
         }

         float var13 = var9 ? var6.worldX : var3.getFloat("ranged.crosshairX", Float.NaN);
         float var14 = var9 ? var6.worldY : var3.getFloat("ranged.crosshairY", Float.NaN);
         float var15 = var9 ? var6.worldZ : var3.getFloat("ranged.crosshairZ", var2.getZ());
         if (var10 && (!Float.isFinite(var13) || !Float.isFinite(var14))) {
            IsoMovingObject var16 = var3.getMovingObject("ranged.crosshairTarget");
            if (var16 != null) {
               var13 = var16.getX();
               var14 = var16.getY();
               var15 = var16.getZ();
            }
         }

         if (!Float.isFinite(var13) || !Float.isFinite(var14)) {
            float var30 = 1.0F;
            float var17 = 0.0F;

            try {
               if (var2.getForwardDirection() != null) {
                  var30 = var2.getForwardDirection().x;
                  var17 = var2.getForwardDirection().y;
               }
            } catch (Throwable var28) {
            }

            float var18 = (float)Math.sqrt(var30 * var30 + var17 * var17);
            if (var18 < 0.01F) {
               var30 = 1.0F;
               var17 = 0.0F;
            } else {
               var30 /= var18;
               var17 /= var18;
            }

            float var19 = 7.0F;

            try {
               var19 = Math.max(4.0F, Math.min(12.0F, var5.getMaxRange(var2)));
            } catch (Throwable var27) {
            }

            var13 = var2.getX() + var30 * var19;
            var14 = var2.getY() + var17 * var19;
            var15 = var2.getZ();
         }

         float[] var32 = var9 ? screenFromSnapshot(var6) : worldToScreen(var13, var14, var15 + 0.18F);
         float[] var34 = worldToScreen(var2.getX(), var2.getY(), var2.getZ() + 0.18F);
         if (var32 == null) {
            return;
         }

         String var35 = var9 ? var6.state : (var10 ? var3.getString("ranged.crosshairState", "aiming") : "aiming");
         float[] var36 = rangedCrosshairDebugColorFor(var35, var2);
         float var20 = var9 ? var6.screenErrorPixels : var3.getFloat("ranged.crosshairScreenError", 999.0F);
         float var21 = var9 ? var6.errorDegrees : var3.getFloat("ranged.crosshairErrorDegrees", 90.0F);
         NPCBootstrap.VanillaReticleData var22 = cachedRangedReticleDataFor(var2, var5);
         if (!var22.available) {
            var22 = readVanillaBaselineReticleData(CombatManager.getInstance(), var2, var5);
         }

         String var23 = var35 != null ? var35.toLowerCase() : "";
         boolean var24 = var23.contains("friendly")
            || var23.contains("safe")
            || var23.contains("reload")
            || var23.contains("rack")
            || var23.contains("ammo")
            || var23.contains("cannot");
         boolean var25 = var10 && !var24 && var22.hasTarget;
         KahluaTable var26 = LuaManager.platform.newTable();
         var26.rawset("id", (double)System.identityHashCode(var2));
         var26.rawset("x", (double)var32[0]);
         var26.rawset("y", (double)var32[1]);
         if (var34 != null) {
            var26.rawset("originX", (double)var34[0]);
            var26.rawset("originY", (double)var34[1]);
         }

         var26.rawset("r", (double)var36[0]);
         var26.rawset("g", (double)var36[1]);
         var26.rawset("b", (double)var36[2]);
         var26.rawset("size", (double)(12.0F + (Math.abs(System.identityHashCode(var2)) & 3)));
         var26.rawset("state", var35);
         var26.rawset("chance", (double)var22.chance);
         var26.rawset("aimPenalty", (double)var22.aimPenalty);
         var26.rawset("hasTarget", var25);
         var26.rawset("screenError", (double)var20);
         var26.rawset("errorDegrees", (double)var21);
         var0.rawset((int)(var1[0]++), var26);
      } catch (Throwable var29) {
      }
   }

   public static void refreshRangedReticleData(IsoPlayer var0, HandWeapon var1) {
      if (var0 != null && var1 != null && !NPCPossession.isCursorControlledCharacter(var0)) {
         NPCBootstrap.VanillaReticleData var2 = vanillaReticleDataFor(var0, var1);
         var2.updatedAt = System.currentTimeMillis();
         var2.weapon = var1;
         rangedReticleData.put(var0, var2);
      } else {
         clearRangedReticleData(var0);
      }
   }

   public static void clearRangedReticleData(IsoPlayer var0) {
      if (var0 != null) {
         rangedReticleData.remove(var0);
      }
   }

   public static boolean nativeReticleRejectsTarget(IsoPlayer var0, IsoMovingObject var1) {
      NPCBootstrap.VanillaReticleData var2 = rangedReticleData.get(var0);
      return var1 != null
         && var2 != null
         && var2.available
         && var2.targetId == var1.getID()
         && var2.weapon == var0.getPrimaryHandItem()
         && System.currentTimeMillis() - var2.updatedAt <= 500L
         && !var2.targetHittable;
   }

   private static NPCBootstrap.VanillaReticleData cachedRangedReticleDataFor(IsoPlayer var0, HandWeapon var1) {
      NPCBootstrap.VanillaReticleData var2 = rangedReticleData.get(var0);
      long var3 = System.currentTimeMillis();
      if (var2 != null && var2.weapon == var1 && var2.updatedAt > 0L && var3 - var2.updatedAt <= 500L) {
         return var2.copy();
      } else {
         if (var2 != null) {
            rangedReticleData.remove(var0);
         }

         return NPCBootstrap.VanillaReticleData.unavailable();
      }
   }

   private static NPCBootstrap.VanillaReticleData vanillaReticleDataFor(IsoPlayer var0, HandWeapon var1) {
      NPCBootstrap.VanillaReticleData var2 = NPCBootstrap.VanillaReticleData.unavailable();
      if (var0 != null && var1 != null) {
         boolean var3 = false;
         boolean var4 = false;
         boolean var5 = false;
         HandWeapon var6 = null;

         NPCBootstrap.VanillaReticleData var8;
         try {
            var3 = var0.isDoShove();
            var4 = var0.isDoGrapple();
            var5 = var0.isAimAtFloor();
            var6 = var0.getUseHandWeapon();
            var0.setDoShove(false);
            var0.setDoGrapple(false);
            var0.setAimAtFloor(false);
            var0.setUseHandWeapon(var1);

            try {
               var0.getAttackVars().clear();
            } catch (Throwable var41) {
            }

            try {
               var0.updateBallistics();
            } catch (Throwable var40) {
            }

            CombatManager var7 = CombatManager.getInstance();
            var7.calculateAttackVars(var0);
            var7.calculateHitInfoList(var0);
            var2 = readVanillaBaselineReticleData(var7, var0, var1);
            Blackboard var45 = CombatTactics.blackboard(var0);
            IsoMovingObject var9 = var45 == null ? null : var45.getMovingObject("bestTarget");
            var2.targetId = var9 == null ? -1 : var9.getID();
            float var10 = Float.MAX_VALUE;

            for (int var11 = 0; var11 < var0.getHitInfoList().size(); var11++) {
               HitInfo var12 = var0.getHitInfoList().get(var11);
               if (var12 != null) {
                  IsoMovingObject var13 = var12.getObject();
                  if (var13 instanceof IsoZombie || var13 instanceof IsoPlayer) {
                     if (var13 == var9) {
                        var2.targetHittable = true;
                     }

                     if (var12.distSq < var10) {
                        var10 = var12.distSq;
                        var2.chance = clamp(var12.chance, 0.0F, 100.0F);
                        var2.hasTarget = true;
                     }
                  }
               }
            }

            var2.chance = clamp(var2.chance, 0.0F, 100.0F);
            var2.aimPenalty = clamp(var2.aimPenalty, 0.0F, 100.0F);
            var2.available = true;
            return var2;
         } catch (Throwable var42) {
            var8 = NPCBootstrap.VanillaReticleData.unavailable();
         } finally {
            try {
               var0.setDoShove(var3);
            } catch (Throwable var39) {
            }

            try {
               var0.setDoGrapple(var4);
            } catch (Throwable var38) {
            }

            try {
               var0.setAimAtFloor(var5);
            } catch (Throwable var37) {
            }

            try {
               var0.setUseHandWeapon(var6);
            } catch (Throwable var36) {
            }

            try {
               var0.getAttackVars().clear();
            } catch (Throwable var35) {
            }
         }

         return var8;
      } else {
         return var2;
      }
   }

   private static NPCBootstrap.VanillaReticleData readVanillaBaselineReticleData(CombatManager var0, IsoGameCharacter var1, HandWeapon var2) {
      NPCBootstrap.VanillaReticleData var3 = NPCBootstrap.VanillaReticleData.unavailable();

      try {
         HitChanceData var4 = var0.calculateHitChanceData(var1, var2, null, 0.0F);
         if (var4 == null) {
            return var3;
         } else {
            if (hitChanceDataHitChanceAccessor == null) {
               hitChanceDataHitChanceAccessor = var4.getClass().getMethod("hitChance");
               hitChanceDataAimPenaltyAccessor = var4.getClass().getMethod("aimPenalty");
            }

            var3.chance = clamp(((Number)hitChanceDataHitChanceAccessor.invoke(var4)).floatValue(), 0.0F, 100.0F);
            var3.aimPenalty = clamp(((Number)hitChanceDataAimPenaltyAccessor.invoke(var4)).floatValue(), 0.0F, 100.0F);
            var3.available = true;
            return var3;
         }
      } catch (Throwable var5) {
         return var3;
      }
   }

   private static float[] screenFromSnapshot(NPCVirtualAim.Snapshot var0) {
      if (var0 != null && Float.isFinite(var0.screenX) && Float.isFinite(var0.screenY)) {
         try {
            int var1 = Core.getInstance().getScreenWidth();
            int var2 = Core.getInstance().getScreenHeight();
            return !(var0.screenX < -80.0F) && !(var0.screenY < -80.0F) && !(var0.screenX > var1 + 80.0F) && !(var0.screenY > var2 + 80.0F)
               ? new float[]{var0.screenX, var0.screenY}
               : null;
         } catch (Throwable var3) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static float[] worldToScreen(float var0, float var1, float var2) {
      try {
         byte var3 = 0;
         float var4 = Core.getInstance().getZoom(var3);
         if (var4 <= 0.0F || !Float.isFinite(var4)) {
            var4 = 1.0F;
         }

         float var5 = IsoUtils.XToScreen(var0, var1, var2, 0);
         float var6 = IsoUtils.YToScreen(var0, var1, var2, 0);
         var5 = (var5 - IsoCamera.getOffX(var3)) / var4 + IsoCamera.getScreenLeft(var3);
         var6 = (var6 - IsoCamera.getOffY(var3)) / var4 + IsoCamera.getScreenTop(var3);
         if (Float.isFinite(var5) && Float.isFinite(var6)) {
            int var7 = Core.getInstance().getScreenWidth();
            int var8 = Core.getInstance().getScreenHeight();
            return !(var5 < -80.0F) && !(var6 < -80.0F) && !(var5 > var7 + 80.0F) && !(var6 > var8 + 80.0F) ? new float[]{var5, var6} : null;
         } else {
            return null;
         }
      } catch (Throwable var9) {
         return null;
      }
   }

   private static float[] rangedCrosshairDebugColorFor(String var0, IsoPlayer var1) {
      if (var0 == null) {
         var0 = "";
      }

      String var2 = var0.toLowerCase();
      if (var2.contains("firing")) {
         return new float[]{0.2F, 1.0F, 0.25F};
      } else if (var2.contains("friendly") || var2.contains("safe")) {
         return new float[]{1.0F, 0.15F, 0.1F};
      } else if (!var2.contains("reload")
         && !var2.contains("rack")
         && !var2.contains("busy")
         && !var2.contains("cooldown")
         && !var2.contains("out_of_range")
         && !var2.contains("cannot")
         && !var2.contains("ammo")) {
         int var3 = Math.abs(System.identityHashCode(var1));
         switch (var3 % 6) {
            case 0:
               return new float[]{0.05F, 0.95F, 1.0F};
            case 1:
               return new float[]{0.95F, 0.25F, 1.0F};
            case 2:
               return new float[]{0.25F, 1.0F, 0.35F};
            case 3:
               return new float[]{1.0F, 0.9F, 0.15F};
            case 4:
               return new float[]{0.35F, 0.55F, 1.0F};
            default:
               return new float[]{1.0F, 0.45F, 0.15F};
         }
      } else {
         return new float[]{1.0F, 0.65F, 0.05F};
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   public boolean npcfwToggleVehicleDriveRecording(Object var1) {
      try {
         IsoPlayer var2 = var1 instanceof IsoPlayer ? (IsoPlayer)var1 : getActivePlayer();
         return VehicleDrivingRecorder.toggle(var2);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwStartVehicleDriveRecording(Object var1) {
      try {
         IsoPlayer var2 = var1 instanceof IsoPlayer ? (IsoPlayer)var1 : getActivePlayer();
         return VehicleDrivingRecorder.start(var2);
      } catch (Exception var3) {
         return false;
      }
   }

   public String npcfwStopVehicleDriveRecording() {
      try {
         return VehicleDrivingRecorder.stop();
      } catch (Exception var2) {
         return "";
      }
   }

   public boolean npcfwIsVehicleDriveRecording() {
      try {
         return VehicleDrivingRecorder.isRecording();
      } catch (Exception var2) {
         return false;
      }
   }

   public String npcfwGetVehicleDriveRecordingPath() {
      try {
         return VehicleDrivingRecorder.getLastSavedPath();
      } catch (Exception var2) {
         return "";
      }
   }

   public String npcfwGetVehicleDriveRecordingError() {
      try {
         return VehicleDrivingRecorder.getLastError();
      } catch (Exception var2) {
         return "";
      }
   }

   public boolean npcfwInit() {
      try {
         CombatTestRunner.stop("STOPPED", "WorldChanged");
         CombatReplayRecorder.stop();
         applyNPCNeedsFromSandbox();
         OmniCreator.reset();
         NPCManager.getInstance().resetForNewGame();
         SafehouseManager.getInstance().reset();
         LuaEventManager.triggerEvent("OnNPCFWReady");
         return true;
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwInit error: " + var2.getMessage());
         var2.printStackTrace();
         return false;
      }
   }

   private static void applyNPCNeedsFromSandbox() {
      NPCManager.setUnlimitedPartyMembers(sandboxBoolean("ProjectRemnants.UnlimitedPartyMembers", false));
      RangedCrosshairDebugRenderer.setVisible(sandboxBoolean("ProjectRemnants.ShowNPCCrosshair", false));
      RangedFireControl.setHitChanceBonus(sandboxNumber("ProjectRemnants.NPCHitChanceBonus", 15.0));
      RangedWoundLocation.setRandomLocations(sandboxBoolean("ProjectRemnants.RandomFirearmWounds", false));
      RangedWoundLocation.setBypassBodyPartHealth(sandboxBoolean("ProjectRemnants.BypassBodyPartHealth", false));

      for (BodyPartType var3 : BodyPartType.values()) {
         if (var3 != BodyPartType.MAX) {
            RangedWoundLocation.setDamagePercent(
               var3.index(), sandboxNumber("ProjectRemnants.FirearmDamage" + var3.name(), var3 == BodyPartType.Head ? 200.0 : 100.0)
            );
         }
      }

      IsoNPC.setNPCFatigueRate(sandboxNumber("ProjectRemnants.FatigueRate", 1.0));
      IsoNPC.setNPCHungerRate(sandboxNumber("ProjectRemnants.HungerRate", 1.0));
      IsoNPC.setNPCThirstRate(sandboxNumber("ProjectRemnants.ThirstRate", 1.0));
      SafehouseSleepSystem.setAutoSleepThreshold((float)sandboxNumber("ProjectRemnants.SleepThreshold", 0.6));
      boolean var4 = sandboxBoolean("ProjectRemnants.AutoSelfCare", true);
      SelfCareCoordinator.setAutoSelfCareEnabled(var4);
      SafehouseSleepSystem.setAutomaticSleepEnabled(var4);
      IsoMovingObjectBumpPatch.setNPCBumpingDisabled(sandboxBoolean("ProjectRemnants.DisableNPCBumping", false));
      FollowLeaf.setNormalFollowDistance(sandboxNumber("ProjectRemnants.NormalFollowDistance", 3.0));
      SafehouseThreatAlert.setHearingRadius(sandboxNumber("ProjectRemnants.SafehouseAlertRadius", 18.0));
      boolean var5 = sandboxBoolean("ProjectRemnants.EnableLLMConversations", false);
      LLMConversationService.setEnabled(var5);
      LLMConversationService.setRelationshipsEnabled(var5 && sandboxBoolean("ProjectRemnants.EnableLLMRelationships", false));
      NPCDirectOrderController.setEnabled(var5 && sandboxBoolean("ProjectRemnants.EnableLLMActions", false));
   }

   public boolean npcfwSetLLMSettings(Boolean var1, Boolean var2, Boolean var3) {
      try {
         boolean var4 = Boolean.TRUE.equals(var1);
         if (LLMConversationService.isEnabled() != var4) {
            LLMConversationService.setEnabled(var4);
         }

         LLMConversationService.setRelationshipsEnabled(var4 && Boolean.TRUE.equals(var3));
         NPCDirectOrderController.setEnabled(var4 && Boolean.TRUE.equals(var2));
         return true;
      } catch (Exception var5) {
         System.out.println("[NPCFW] Could not apply LLM settings: " + var5.getMessage());
         return false;
      }
   }

   private static double sandboxNumber(String var0, double var1) {
      try {
         Object var3 = SandboxOptions.instance.getOptionByName(var0).asConfigOption().getValueAsObject();
         return var3 instanceof Number ? ((Number)var3).doubleValue() : var1;
      } catch (Throwable var4) {
         return var1;
      }
   }

   private static boolean sandboxBoolean(String var0, boolean var1) {
      try {
         Object var2 = SandboxOptions.instance.getOptionByName(var0).asConfigOption().getValueAsObject();
         return var2 instanceof Boolean ? (Boolean)var2 : var1;
      } catch (Throwable var3) {
         return var1;
      }
   }

   public String npcfwSpawn(String var1, Double var2, Double var3) {
      return this.npcfwSpawnWithProfile(var1, var2, var3, "SURVIVOR");
   }

   public KahluaTable npcfwSpawnConfigured(String var1, Boolean var2, Double var3, Double var4, Double var5, String var6, String var7, KahluaTable var8) {
      KahluaTable var9 = LuaManager.platform.newTable();
      var9.rawset("ok", false);
      var9.rawset("error", "InvalidPlacement");
      if (var3 != null && var4 != null && var5 != null && Double.isFinite(var3) && Double.isFinite(var4) && Double.isFinite(var5) && var5 == Math.floor(var5)) {
         IsoGridSquare var10 = NavGrid.getSquare((int)Math.floor(var3), (int)Math.floor(var4), var5.intValue());
         if (NavGrid.isNavigationFloor(var10)
            && NavPath.corridorWalkable(var3.floatValue() - 0.2F, var4.floatValue(), var3.floatValue() + 0.2F, var4.floatValue(), var5.intValue())
            && NavPath.corridorWalkable(var3.floatValue(), var4.floatValue() - 0.2F, var3.floatValue(), var4.floatValue() + 0.2F, var5.intValue())) {
            String var11 = null;

            try {
               var9.rawset("error", "InvalidSettings");
               Object var12 = var8 == null ? null : var8.rawget("combatCourage");
               Object var13 = var8 == null ? null : var8.rawget("combatDiscipline");
               if (var12 != null) {
                  CombatProfile.Courage.valueOf(var12.toString());
               }

               if (var13 != null) {
                  CombatProfile.Discipline.valueOf(var13.toString());
               }

               int var14 = spawnSkill(var8, "aiming");
               int var15 = spawnSkill(var8, "reloading");
               var9.rawset("error", "SpawnFailed");
               NPCManager var16 = NPCManager.getInstance();
               NPCData var17 = var16.spawnInFaction(var1, Boolean.TRUE.equals(var2), var3.floatValue(), var4.floatValue(), var5.floatValue(), var6, var7);
               if (var17 == null) {
                  return var9;
               }

               var11 = var17.npcId;
               if (var12 != null) {
                  var17.combatCourage = var12.toString();
               }

               if (var13 != null) {
                  var17.combatDiscipline = var13.toString();
               }

               IsoNPC var18 = var16.getNPC(var17.npcId);
               if (var18 == null) {
                  throw new IllegalStateException("Spawned body unavailable");
               }

               setSpawnSkill(var18, Perks.Aiming, var14);
               setSpawnSkill(var18, Perks.Reloading, var15);
               var16.snapshotPersistentBody(var18);
               var9.rawset("ok", true);
               var9.rawset("npcId", var17.npcId);
               var9.rawset("error", null);

               try {
                  LuaEventManager.triggerEvent("OnNPCSpawned", var17.npcId);
               } catch (Exception var20) {
               }
            } catch (Exception var21) {
               if (var11 != null) {
                  NPCManager.getInstance().despawn(var11);
                  NPCManager.getInstance().removePersistentData(var11);
               }

               System.out.println("[NPCFW] Configured spawn failed: " + var21.getMessage());
            }

            return var9;
         } else {
            return var9;
         }
      } else {
         return var9;
      }
   }

   private static int spawnSkill(KahluaTable var0, String var1) {
      Object var2 = var0 == null ? null : var0.rawget(var1);
      if (var2 == null) {
         return -1;
      } else if (!(var2 instanceof Number)) {
         throw new IllegalArgumentException("Invalid skill");
      } else {
         double var3 = ((Number)var2).doubleValue();
         if (Double.isFinite(var3) && !(var3 < 0.0) && !(var3 > 10.0) && var3 == Math.floor(var3)) {
            return (int)var3;
         } else {
            throw new IllegalArgumentException("Invalid skill");
         }
      }
   }

   private static void setSpawnSkill(IsoNPC var0, Perk var1, int var2) {
      if (var2 >= 0) {
         var0.setPerkLevelDebug(var1, var2);
         var0.getXp().setXPToLevel(var1, var2);
      }
   }

   public String npcfwSpawnWithProfile(String var1, Double var2, Double var3, String var4) {
      return this.spawnFactionNPC(var1, false, var2, var3, var4, null);
   }

   public String npcfwSpawnFromDesc(Object var1, Double var2, Double var3, Double var4) {
      try {
         if (!(var1 instanceof SurvivorDesc)) {
            return null;
         } else {
            SurvivorDesc var5 = (SurvivorDesc)var1;
            float var6 = var4 != null ? var4.floatValue() : 0.0F;
            NPCData var7 = NPCManager.getInstance().spawnFromDesc(var5, var2.floatValue(), var3.floatValue(), var6);
            return var7 != null ? var7.npcId : null;
         }
      } catch (Exception var8) {
         System.out.println("[NPCFW] npcfwSpawnFromDesc error: " + var8.getMessage());
         return null;
      }
   }

   public boolean npcfwSetCharacterProfile(String var1, String var2) {
      if (var1 != null && !var1.isEmpty()) {
         NPCData var3 = NPCManager.getInstance().getNPCData(var1);
         if (var3 == null) {
            return false;
         } else {
            var3.characterProfile = NPCData.limitProfile(var2);
            return true;
         }
      } else {
         return false;
      }
   }

   public String npcfwSpawnFemale(String var1, Double var2, Double var3) {
      return this.npcfwSpawnFemaleWithProfile(var1, var2, var3, "SURVIVOR");
   }

   public String npcfwSpawnFemaleWithProfile(String var1, Double var2, Double var3, String var4) {
      return this.spawnFactionNPC(var1, true, var2, var3, var4, null);
   }

   public void npcfwDespawn(String var1) {
      try {
         NPCManager.getInstance().despawn(var1);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwDespawn error: " + var3.getMessage());
      }
   }

   public int npcfwGetCount() {
      return NPCManager.getInstance().getPhasedInCount();
   }

   public Object npcfwGetNPC(String var1) {
      NPCManager var2 = NPCManager.getInstance();
      IsoNPC var3 = var2.getNPC(var1);
      NPCData var4 = var3 == null ? var2.getNPCData(var1) : null;
      return var3 != null ? var3 : (NPCManager.isActivePartyMember(var4) ? var2.ensureAvailableForControl(var1) : null);
   }

   public Object npcfwGetPortraitTexture(Object var1) {
      if (!(var1 instanceof IsoGameCharacter)) {
         return null;
      } else {
         IsoGameCharacter var2 = (IsoGameCharacter)var1;

         try {
            NPCBootstrap.PortraitEntry var3 = portraitTextures.computeIfAbsent(var2, var0 -> new NPCBootstrap.PortraitEntry());
            long var4 = portraitEquipmentSignature(var2);
            if (var3.dirty || var3.equipmentSignature != var4) {
               BodyParams var6 = new BodyParams();
               var6.init(new NPCBootstrap.PortraitVisual(var2), IsoDirections.S, "player", "idle", 0.0F);
               var6.primaryHandItem = portraitItemModel(var2.getPrimaryHandItem());
               var6.secondaryHandItem = portraitItemModel(var2.getSecondaryHandItem());
               var6.attachedModelNames.initFrom(var2.getAttachedItems());
               var3.pending = DeadBodyAtlas.instance.getBodyTexture(var6);
               var6.Reset();
               var3.equipmentSignature = var4;
               var3.dirty = false;
            }

            Texture var8 = var3.pending != null ? var3.pending.getTexture() : null;
            if (var8 != null) {
               var3.ready = var8;
            }

            return var3.ready;
         } catch (Throwable var7) {
            return null;
         }
      }
   }

   public void npcfwInvalidatePortraitTexture(Object var1) {
      if (var1 instanceof IsoGameCharacter) {
         NPCBootstrap.PortraitEntry var2 = portraitTextures.get((IsoGameCharacter)var1);
         if (var2 != null) {
            var2.dirty = true;
         }
      }
   }

   private static String portraitItemModel(InventoryItem var0) {
      return var0 != null ? var0.getStaticModel() : null;
   }

   private static long portraitEquipmentSignature(IsoGameCharacter var0) {
      long var1 = 1469598103934665603L;
      var1 = portraitMix(var1, var0.getPrimaryHandItem());
      var1 = portraitMix(var1, var0.getSecondaryHandItem());
      WornItems var3 = var0.getWornItems();

      for (int var4 = 0; var3 != null && var4 < var3.size(); var4++) {
         var1 = portraitMix(var1, var3.get(var4).getItem());
      }

      AttachedItems var8 = var0.getAttachedItems();

      for (int var5 = 0; var8 != null && var5 < var8.size(); var5++) {
         var1 = portraitMix(var1, var8.get(var5).getItem());
      }

      return var1;
   }

   private static long portraitMix(long var0, InventoryItem var2) {
      if (var2 == null) {
         return var0 * 1099511628211L;
      } else {
         long var3 = var2.getID();
         var3 = var3 * 31L + System.identityHashCode(var2);
         String var5 = var2.getFullType();
         if (var5 != null) {
            var3 = var3 * 31L + var5.hashCode();
         }

         return (var0 ^ var3) * 1099511628211L;
      }
   }

   public String npcfwSpawnHostileWithProfile(String var1, Double var2, Double var3, String var4) {
      return this.spawnFactionNPC(var1, false, var2, var3, var4, "HOSTILE_TEST");
   }

   public String npcfwSpawnHostileFemaleWithProfile(String var1, Double var2, Double var3, String var4) {
      return this.spawnFactionNPC(var1, true, var2, var3, var4, "HOSTILE_TEST");
   }

   public String npcfwSpawnFactionWithProfile(String var1, Boolean var2, Double var3, Double var4, String var5, String var6) {
      return this.spawnFactionNPC(var1, var2 != null && var2, var3, var4, var5, var6);
   }

   private String spawnFactionNPC(String var1, boolean var2, Double var3, Double var4, String var5, String var6) {
      Object var7 = this.npcfwSpawnConfigured(var1, var2, var3, var4, 0.0, var5, var6, null).rawget("npcId");
      return var7 instanceof String ? (String)var7 : null;
   }

   public KahluaTable npcfwGetPartyMemberIds() {
      KahluaTable var1 = LuaManager.platform.newTable();
      int var2 = 1;

      try {
         for (String var4 : NPCManager.getInstance().getPartyMemberIds()) {
            if (var4 != null && !var4.isEmpty()) {
               var1.rawset(var2, var4);
               var2++;
            }
         }
      } catch (Exception var5) {
      }

      return var1;
   }

   public KahluaTable npcfwGetPlayerFactionMemberIds() {
      return this.idsToLuaTable(NPCManager.getInstance().getPlayerFactionMemberIds());
   }

   public KahluaTable npcfwGetBaseResidentIds() {
      return this.idsToLuaTable(NPCManager.getInstance().getBaseResidentIds());
   }

   public KahluaTable npcfwGetPlayerFactionRoster() {
      if (OmniFactionEditor.current() != null) {
         return OmniFactionEditor.current().roster();
      } else {
         KahluaTable var1 = LuaManager.platform.newTable();
         int var2 = 1;

         try {
            NPCManager var3 = NPCManager.getInstance();

            for (String var5 : var3.getPlayerFactionMemberIds()) {
               NPCData var6 = var3.getNPCData(var5);
               if (var6 != null && !var6.isDead) {
                  String var7 = NPCManager.assignmentNameFor(var6);
                  String var8 = NPCManager.safehouseJobNameFor(var6);
                  KahluaTable var9 = LuaManager.platform.newTable();
                  var9.rawset("npcId", var6.npcId);
                  var9.rawset("displayName", var6.displayName);
                  var9.rawset("assignment", var7);
                  var9.rawset("classification", var6.classification);
                  var9.rawset("factionId", var6.factionId != null ? var6.factionId : "");
                  var9.rawset("isPartyMember", NPCManager.isActivePartyMember(var6));
                  var9.rawset("isBaseResident", NPCManager.isBaseResident(var6));
                  var9.rawset("isLive", var3.getNPC(var6.npcId) != null);
                  var9.rawset("safehouseJob", var8);
                  var9.rawset("safehouseJobLabel", SafehouseJob.labelFor(var8));
                  var9.rawset("safehouseJobEnabled", var6.safehouseJobEnabled);
                  var9.rawset("haulerLootGround", var6.haulerLootGround);
                  var9.rawset("currentSafehouseTask", var6.currentSafehouseTask != null ? var6.currentSafehouseTask : "IDLE");
                  var9.rawset("posX", (double)var6.posX);
                  var9.rawset("posY", (double)var6.posY);
                  var9.rawset("posZ", (double)var6.posZ);
                  var1.rawset((double)var2, var9);
                  var2++;
               }
            }
         } catch (Exception var10) {
            System.out.println("[NPCFW] npcfwGetPlayerFactionRoster error: " + var10.getMessage());
         }

         return var1;
      }
   }

   public KahluaTable npcfwGetSafehouseJobDefs() {
      KahluaTable var1 = LuaManager.platform.newTable();
      int var2 = 1;

      for (SafehouseJob var6 : SafehouseJob.values()) {
         KahluaTable var7 = LuaManager.platform.newTable();
         var7.rawset("id", var6.name());
         var7.rawset("label", var6.label());
         var1.rawset((double)var2, var7);
         var2++;
      }

      return var1;
   }

   public String npcfwGetSafehouseJob(String var1) {
      try {
         return NPCManager.getInstance().getSafehouseJob(var1);
      } catch (Exception var3) {
         return SafehouseJob.NONE.name();
      }
   }

   public boolean npcfwSetSafehouseJob(String var1, String var2) {
      try {
         return NPCManager.getInstance().setSafehouseJob(var1, var2);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetSafehouseJob error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwGetHaulerLootGround(String var1) {
      try {
         NPCData var2 = this.managementMember(var1);
         return var2 != null && var2.haulerLootGround;
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwSetHaulerLootGround(String var1, boolean var2) {
      try {
         NPCData var3 = NPCManager.getInstance().getNPCData(var1);
         if (var3 == null) {
            return false;
         } else {
            var3.haulerLootGround = var2;
            return true;
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetHaulerLootGround error: " + var4.getMessage());
         return false;
      }
   }

   public KahluaTable npcfwGetGuardJobConfig(String var1) {
      KahluaTable var2 = LuaManager.platform.newTable();

      try {
         OmniFactionEditor var3 = OmniFactionEditor.current();
         GuardJobConfig var4 = var3 == null
            ? NPCManager.getInstance().getGuardJobConfig(var1)
            : (var3.member(var1) == null ? null : var3.member(var1).getGuardJobConfig());
         if (var4 == null) {
            var2.rawset("valid", false);
            return var2;
         }

         var2.rawset("valid", true);
         var2.rawset("npcId", var1 != null ? var1 : "");
         var2.rawset("focus", var4.getFocus().name());
         var2.rawset("maxPostSize", 3.0);
         var2.rawset("hasGuardPost", var4.hasGuardPost());
         if (var4.hasGuardPost()) {
            GuardJobConfig.GuardPost var5 = var4.getGuardPost();
            KahluaTable var6 = LuaManager.platform.newTable();
            var6.rawset("x1", (double)var5.getMinX());
            var6.rawset("y1", (double)var5.getMinY());
            var6.rawset("x2", (double)var5.getMaxX());
            var6.rawset("y2", (double)var5.getMaxY());
            var6.rawset("z", (double)var5.getZ());
            var6.rawset("width", (double)var5.width());
            var6.rawset("height", (double)var5.height());
            var6.rawset("tileCount", (double)var5.tileCount());
            var2.rawset("guardPost", var6);
         }

         KahluaTable var11 = LuaManager.platform.newTable();
         int var12 = 1;

         for (GuardJobConfig.RouteTile var8 : var4.getPatrolRoute()) {
            KahluaTable var9 = LuaManager.platform.newTable();
            var9.rawset("x", (double)var8.getX());
            var9.rawset("y", (double)var8.getY());
            var9.rawset("z", (double)var8.getZ());
            var11.rawset((double)var12, var9);
            var12++;
         }

         var2.rawset("patrolRoute", var11);
         var2.rawset("routeCount", (double)var4.getPatrolRoute().size());
         var2.rawset("routeClosed", var4.isPatrolRouteClosed());
         var2.rawset("selectedFirearmType", var4.getSelectedFirearmType());
         var2.rawset("requestedMagazineCount", (double)var4.getRequestedMagazineCount());
         var2.rawset("maxIssuedMagazines", 20.0);
         var2.rawset("hasIssuedFirearm", var4.hasIssuedFirearm());
         var2.rawset("issuedFirearmItemId", (double)var4.getIssuedFirearmItemId());
         var2.rawset("issuedFirearmType", var4.getIssuedFirearmType());
      } catch (Exception var10) {
         var2.rawset("valid", false);
         var2.rawset("error", NPCTranslation.text("IGUI_NPCFW_Backend_GuardConfigurationError", "Guard configuration error"));
      }

      return var2;
   }

   public KahluaTable npcfwGetGuardArmoryOptions(String var1) {
      KahluaTable var2 = LuaManager.platform.newTable();

      try {
         OmniFactionEditor var3 = OmniFactionEditor.current();
         GuardArmoryScanner.ScanResult var4 = var3 == null ? GuardArmoryScanner.scan(var1) : var3.armory(var1);
         var2.rawset("valid", var4.isValid());
         var2.rawset("status", var4.getStatus());
         var2.rawset("message", var4.getMessage());
         var2.rawset("complete", var4.isComplete());
         var2.rawset("weaponStorageCount", (double)var4.getWeaponStorageCount());
         var2.rawset("ammoStorageCount", (double)var4.getAmmoStorageCount());
         var2.rawset("loadedWeaponStorageCount", (double)var4.getLoadedWeaponStorageCount());
         var2.rawset("loadedAmmoStorageCount", (double)var4.getLoadedAmmoStorageCount());
         KahluaTable var5 = LuaManager.platform.newTable();
         int var6 = 1;

         for (GuardArmoryScanner.FirearmOption var8 : var4.getFirearms()) {
            KahluaTable var9 = LuaManager.platform.newTable();
            var9.rawset("fullType", var8.getFullType());
            var9.rawset("displayName", var8.getDisplayName());
            var9.rawset("iconName", var8.getIconName());
            var9.rawset("storageGunCount", (double)var8.getStorageGunCount());
            var9.rawset("includesIssuedWeapon", var8.includesIssuedWeapon());
            var9.rawset("ammoType", var8.getAmmoType());
            var9.rawset("magazineType", var8.getMagazineType());
            var9.rawset("externalMagazine", var8.usesExternalMagazine());
            var9.rawset("magazineCapacity", (double)var8.getMagazineCapacity());
            var9.rawset("magazineCount", (double)var8.getMagazineCount());
            var9.rawset("roundsInMagazines", (double)var8.getRoundsInMagazines());
            var9.rawset("loadedGunRounds", (double)var8.getLoadedGunRounds());
            var9.rawset("looseRounds", (double)var8.getLooseRounds());
            var9.rawset("boxedRounds", (double)var8.getBoxedRounds());
            var9.rawset("reserveRounds", (double)var8.getReserveRounds());
            var9.rawset("totalRounds", (double)var8.getTotalRounds());
            var9.rawset("guardMagazineCount", (double)var8.getGuardMagazineCount());
            var9.rawset("guardMagazineRounds", (double)var8.getGuardMagazineRounds());
            var5.rawset((double)var6, var9);
            var6++;
         }

         var2.rawset("firearms", var5);
         var2.rawset("firearmCount", (double)var4.getFirearms().size());
      } catch (Exception var10) {
         var2.rawset("valid", false);
         var2.rawset("status", "ERROR");
         var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_ArmoryInspectionFailed", "Armory inspection failed."));
         var2.rawset("firearms", LuaManager.platform.newTable());
         var2.rawset("firearmCount", 0.0);
      }

      return var2;
   }

   public boolean npcfwSetGuardFirearmSelection(String var1, String var2, Object var3) {
      try {
         GuardArmoryScanner.ScanResult var4 = GuardArmoryScanner.scan(var1);
         if (var4.isValid() && var4.find(var2) != null) {
            boolean var5 = NPCManager.getInstance().setGuardFirearmSelection(var1, var2, this.luaInt(var3));
            if (var5) {
               GuardArmoryScanner.invalidate(var1);
            }

            return var5;
         } else {
            return false;
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwSetGuardFirearmSelection error: " + var6.getMessage());
         return false;
      }
   }

   public boolean npcfwSetGuardFocus(String var1, String var2) {
      try {
         return NPCManager.getInstance().setGuardFocus(var1, var2);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetGuardFocus error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwSetGuardPostBounds(String var1, Object var2, Object var3, Object var4, Object var5, Object var6) {
      try {
         return NPCManager.getInstance()
            .setGuardPostBounds(var1, this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5), this.luaInt(var6));
      } catch (Exception var8) {
         System.out.println("[NPCFW] npcfwSetGuardPostBounds error: " + var8.getMessage());
         return false;
      }
   }

   public boolean npcfwClearGuardPost(String var1) {
      try {
         return NPCManager.getInstance().clearGuardPost(var1);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwClearGuardPost error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwSetGuardPatrolRoute(String var1, Object var2) {
      try {
         if (!(var2 instanceof KahluaTable)) {
            return false;
         } else {
            KahluaTable var3 = (KahluaTable)var2;
            int var4 = var3.len();
            if (var4 >= 0 && var4 <= 4096) {
               ArrayList var5 = new ArrayList(var4);

               for (int var6 = 1; var6 <= var4; var6++) {
                  Object var7 = var3.rawget(var6);
                  if (!(var7 instanceof KahluaTable)) {
                     return false;
                  }

                  KahluaTable var8 = (KahluaTable)var7;
                  var5.add(new GuardJobConfig.RouteTile(this.luaInt(var8.rawget("x")), this.luaInt(var8.rawget("y")), this.luaInt(var8.rawget("z"))));
               }

               return NPCManager.getInstance().setGuardPatrolRoute(var1, var5);
            } else {
               return false;
            }
         }
      } catch (Exception var9) {
         System.out.println("[NPCFW] npcfwSetGuardPatrolRoute error: " + var9.getMessage());
         return false;
      }
   }

   public boolean npcfwClearGuardPatrolRoute(String var1) {
      try {
         return NPCManager.getInstance().clearGuardPatrolRoute(var1);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwClearGuardPatrolRoute error: " + var3.getMessage());
         return false;
      }
   }

   public String npcfwGetSafehouseJobOf(Object var1) {
      try {
         if (!(var1 instanceof IsoNPC)) {
            return SafehouseJob.NONE.name();
         } else {
            NPCData var2 = ((IsoNPC)var1).getNPCData();
            return var2 != null ? NPCManager.safehouseJobNameFor(var2) : SafehouseJob.NONE.name();
         }
      } catch (Exception var3) {
         return SafehouseJob.NONE.name();
      }
   }

   public KahluaTable npcfwGetCookRequestOptions(Object var1) {
      try {
         IsoNPC var2 = this.resolveNPCForControl(var1);
         return SafehouseCookRequestScanner.scan(var2);
      } catch (Exception var5) {
         KahluaTable var3 = LuaManager.platform.newTable();
         KahluaTable var4 = LuaManager.platform.newTable();
         var3.rawset("recipes", var4);
         var3.rawset("recipeCount", 0.0);
         var3.rawset("status", "ERROR");
         var3.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_CookRequestScanFailed", "Cook request scan failed."));
         return var3;
      }
   }

   public boolean npcfwRequestCookRecipe(Object var1, String var2) {
      try {
         IsoNPC var3 = this.resolveNPCForControl(var1);
         return var3 != null && SafehouseFoodSystem.requestRecipe(var3, var2);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwRequestCookRecipe error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwRequestCookRecipe(Object var1, String var2, double var3) {
      try {
         IsoNPC var5 = this.resolveNPCForControl(var1);
         int var6 = Math.max(1, (int)Math.floor(var3));
         return var5 != null && SafehouseFoodSystem.requestRecipe(var5, var2, var6);
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwRequestCookRecipe quantity error: " + var7.getMessage());
         return false;
      }
   }

   public double npcfwGetCookRequestCapacity(Object var1, String var2) {
      try {
         IsoNPC var3 = this.resolveNPCForControl(var1);
         return var3 != null ? SafehouseFoodSystem.maxRequestQuantity(var3, var2) : 0.0;
      } catch (Exception var4) {
         return 0.0;
      }
   }

   public KahluaTable npcfwGetCookQueueStatus(Object var1) {
      try {
         IsoNPC var2 = this.resolveNPCForControl(var1);
         return SafehouseCookRequestScanner.queueStatus(var2);
      } catch (Exception var3) {
         return SafehouseCookRequestScanner.queueStatus(null);
      }
   }

   public boolean npcfwCancelCookRequest(Object var1, double var2) {
      try {
         IsoNPC var4 = this.resolveNPCForControl(var1);
         return var4 != null && SafehouseFoodSystem.cancelQueuedCookRequest(var4, (int)Math.floor(var2));
      } catch (Exception var5) {
         return false;
      }
   }

   public boolean npcfwHasActivePartySlot() {
      return NPCManager.getInstance().hasActivePartySlot();
   }

   public void npcfwRefreshTraitCompatibility() {
      for (IsoNPC var2 : NPCManager.getInstance().getPhasedInNPCs()) {
         NPCTraitCompatibility.notifyTraitsReady(var2);
      }
   }

   public boolean npcfwHasTraitNamespace(Object var1, String var2) {
      return var1 instanceof IsoGameCharacter && NPCTraitCompatibility.hasNamespace((IsoGameCharacter)var1, var2);
   }

   public boolean npcfwInstallMoreTraitsCompatibility() {
      return NPCTraitCompatibility.installMoreTraitsHooks();
   }

   public boolean npcfwMoreTraitsPlayerUpdate(Object var1) {
      return var1 instanceof IsoPlayer && NPCTraitCompatibility.runMoreTraitsPlayerUpdate((IsoPlayer)var1);
   }

   public void npcfwMoreTraitsPeriodic(String var1) {
      NPCTraitCompatibility.runMoreTraitsPeriodic(var1);
   }

   public boolean npcfwInitializeMoreTraitsCharacter(Object var1, boolean var2) {
      return var1 instanceof IsoPlayer && NPCTraitCompatibility.initializeMoreTraitsCharacter((IsoPlayer)var1, var2);
   }

   public void npcfwMoreTraitsWeaponHit(Object var1, Object var2, Object var3, double var4) {
      if (var1 instanceof IsoPlayer) {
         NPCTraitCompatibility.runMoreTraitsWeaponHit((IsoPlayer)var1, var2, var3, var4);
      }
   }

   public void npcfwMoreTraitsZombieDead(Object var1) {
      NPCTraitCompatibility.runMoreTraitsZombieDead(var1);
   }

   public boolean npcfwInstallSomewhatTraitsCompatibility() {
      return NPCTraitCompatibility.installSomewhatTraitsHooks();
   }

   public boolean npcfwSomewhatTraitsPlayerUpdate(Object var1) {
      return var1 instanceof IsoPlayer && NPCTraitCompatibility.runSomewhatTraitsUpdate((IsoPlayer)var1);
   }

   public void npcfwSomewhatTraitsStateChange(Object var1, Object var2, Object var3) {
      NPCTraitCompatibility.runSomewhatTraitsStateChange(var1, var2, var3);
   }

   public boolean npcfwInitializeSomewhatTraitsCharacter(Object var1, boolean var2) {
      return var1 instanceof IsoPlayer && NPCTraitCompatibility.initializeSomewhatTraitsCharacter((IsoPlayer)var1, var2);
   }

   public Object npcfwPartyHaul(Object actor, String op, KahluaTable data) {
      if (!(actor instanceof IsoNPC) || data == null) return "invalid";
      try {
         return PartyHaul.command((IsoNPC)actor, op, data);
      } catch (RuntimeException ex) {
         System.out.println("[NPCFW] Haul " + op + " failed: " + ex);
         return "invalid";
      }
   }

   public String npcfwBeginPartyCommand(Object var1, String var2) {
      try {
         return var1 instanceof IsoPlayer ? PartyCommandCoordinator.begin((IsoPlayer)var1, var2) : "invalid";
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwBeginPartyCommand error: " + var4.getMessage());
         return "invalid";
      }
   }

   public String npcfwBeginPartyCommandFromLeader(Object var1, String var2, Object var3) {
      try {
         return var1 instanceof IsoPlayer && var3 instanceof IsoPlayer ? PartyCommandCoordinator.begin((IsoPlayer)var1, var2, (IsoPlayer)var3) : "invalid";
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwBeginPartyCommandFromLeader error: " + var5.getMessage());
         return "invalid";
      }
   }

   public boolean npcfwCancelPartyCommand(Object var1) {
      try {
         return var1 instanceof IsoPlayer && PartyCommandCoordinator.cancel((IsoPlayer)var1, true);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwCancelPartyCommand error: " + var3.getMessage());
         return false;
      }
   }

   public String npcfwGetPartyCommand(Object var1) {
      return var1 instanceof IsoPlayer ? PartyCommandCoordinator.activeCommand((IsoPlayer)var1) : "none";
   }

   public Object npcfwBeginPartyInventoryApproach(Object var1, Object var2) {
      try {
         if (var1 instanceof IsoPlayer && var2 instanceof IsoMovingObject) {
            IsoPlayer var3 = (IsoPlayer)var1;
            IsoMovingObject var4 = (IsoMovingObject)var2;
            if (var3 == var4 || NPCPossession.isControlledCharacter(var3) || !PartyLinkManager.areLinked(var3, var4)) {
               return null;
            } else if (var3 instanceof IsoNPC) {
               IsoNPC var9 = (IsoNPC)var3;
               if (!NPCManager.isActivePartyMember(var9)) {
                  return null;
               } else {
                  Blackboard var10 = var9.getBlackboard();
                  if (var10 != null && var10.getOrder() == Blackboard.OrderType.FOLLOW && var10.getFollowTarget() != null) {
                     NPCBootstrap.PartyInventoryApproach var7 = new NPCBootstrap.PartyInventoryApproach(var3, var4, var10.getFollowTarget());
                     if (var10.getFollowTarget() != var4) {
                        var9.setOrderFollow(var4);
                     }

                     return var7;
                  } else {
                     return null;
                  }
               }
            } else {
               PlayerAIController var5 = NPCPossession.getOriginalPlayerAI();
               if (var3 == NPCPossession.getOriginalPlayer()
                  && var5 != null
                  && var5.getOrder() == PlayerAIController.Order.FOLLOW
                  && var5.getFollowTarget() != null) {
                  NPCBootstrap.PartyInventoryApproach var6 = new NPCBootstrap.PartyInventoryApproach(var3, var4, var5.getFollowTarget());
                  if (var5.getFollowTarget() != var4) {
                     var5.setOrderFollow(var4);
                  }

                  return var6;
               } else {
                  return null;
               }
            }
         } else {
            return null;
         }
      } catch (Exception var8) {
         System.out.println("[NPCFW] npcfwBeginPartyInventoryApproach error: " + var8.getMessage());
         return null;
      }
   }

   public boolean npcfwEndPartyInventoryApproach(Object var1, Object var2) {
      try {
         if (!(var2 instanceof NPCBootstrap.PartyInventoryApproach)) {
            return false;
         } else {
            NPCBootstrap.PartyInventoryApproach var3 = (NPCBootstrap.PartyInventoryApproach)var2;
            if (var1 != var3.recipient || !var3.groupId.equals(PartyLinkManager.getGroupId(var1))) {
               return false;
            } else if (var1 instanceof IsoNPC) {
               IsoNPC var7 = (IsoNPC)var1;
               Blackboard var5 = var7.getBlackboard();
               if (var5 != null && var5.getOrder() == Blackboard.OrderType.FOLLOW && var5.getFollowTarget() == var3.destination) {
                  if (var3.previousTarget != var3.destination) {
                     var7.setOrderFollow(var3.previousTarget);
                  }

                  return true;
               } else {
                  return false;
               }
            } else {
               PlayerAIController var4 = NPCPossession.getOriginalPlayerAI();
               if (var1 == NPCPossession.getOriginalPlayer()
                  && var4 != null
                  && var4.getOrder() == PlayerAIController.Order.FOLLOW
                  && var4.getFollowTarget() == var3.destination) {
                  if (var3.previousTarget != var3.destination) {
                     var4.setOrderFollow(var3.previousTarget);
                  }

                  return true;
               } else {
                  return false;
               }
            }
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwEndPartyInventoryApproach error: " + var6.getMessage());
         return false;
      }
   }

   public String npcfwGetPartyLinkGroup(Object var1) {
      try {
         Object var2 = this.resolvePartyLinkCharacter(var1);
         return PartyLinkManager.getGroupId(var2);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwGetPartyLinkGroup error: " + var3.getMessage());
         return "PLAYER";
      }
   }

   public boolean npcfwArePartyMembersLinked(Object var1, Object var2) {
      try {
         Object var3 = this.resolvePartyLinkCharacter(var1);
         Object var4 = this.resolvePartyLinkCharacter(var2);
         return PartyLinkManager.areLinked(var3, var4);
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwArePartyMembersLinked error: " + var5.getMessage());
         return false;
      }
   }

   public boolean npcfwIsPartyMemberLinkedToActive(Object var1) {
      try {
         Object var2 = this.resolvePartyLinkCharacter(var1);
         IsoPlayer var3 = this.activePartyLeader();
         return var3 != null && PartyLinkManager.isLinkedToLeader(var2, var3);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwIsPartyMemberLinkedToActive error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwLinkPartyMemberToActive(Object var1) {
      try {
         IsoNPC var2 = this.resolvePartyNPC(var1);
         IsoPlayer var3 = this.activePartyLeader();
         if (var2 != null && var3 != null && NPCManager.isActivePartyMember(var2)) {
            PartyLinkManager.linkToLeader(var2, var3);
            NPCPossession.syncPartyFollowersToActiveLeader();
            return true;
         } else {
            return false;
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwLinkPartyMemberToActive error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwUnlinkPartyMember(Object var1) {
      try {
         IsoNPC var2 = this.resolvePartyNPC(var1);
         if (var2 != null && NPCManager.isActivePartyMember(var2)) {
            PartyLinkManager.unlink(var2);
            NPCPossession.syncPartyFollowersToActiveLeader();
            return true;
         } else {
            return false;
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwUnlinkPartyMember error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwLinkPartyMemberToTarget(Object var1, Object var2) {
      try {
         Object var3 = this.resolvePartyLinkCharacter(var1);
         Object var4 = this.resolvePartyLinkCharacter(var2);
         if (var3 instanceof IsoMovingObject && var4 instanceof IsoMovingObject) {
            boolean var5 = PartyLinkManager.linkMemberToTarget(var3, var4);
            if (!var5) {
               return false;
            } else {
               NPCPossession.syncPartyFollowersToActiveLeader();
               return true;
            }
         } else {
            return false;
         }
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwLinkPartyMemberToTarget error: " + var6.getMessage());
         return false;
      }
   }

   public boolean npcfwUnlinkPartyMemberFromGroup(Object var1) {
      try {
         Object var2 = this.resolvePartyLinkCharacter(var1);
         if (!(var2 instanceof IsoMovingObject)) {
            return false;
         } else {
            boolean var3 = PartyLinkManager.unlinkMemberFromGroup(var2);
            if (!var3) {
               return false;
            } else {
               NPCPossession.syncPartyFollowersToActiveLeader();
               return true;
            }
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwUnlinkPartyMemberFromGroup error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwTogglePartyLinkBetween(Object var1, Object var2) {
      try {
         Object var3 = this.resolvePartyLinkCharacter(var1);
         Object var4 = this.resolvePartyLinkCharacter(var2);
         if (var3 instanceof IsoMovingObject && var4 instanceof IsoMovingObject) {
            IsoNPC var5 = var3 instanceof IsoNPC ? (IsoNPC)var3 : null;
            IsoNPC var6 = var4 instanceof IsoNPC ? (IsoNPC)var4 : null;
            IsoNPC var7 = var6 != null ? var6 : var5;
            IsoMovingObject var8 = var6 != null ? (IsoMovingObject)var3 : (IsoMovingObject)var4;
            if (var7 != null && NPCManager.isActivePartyMember(var7)) {
               if (PartyLinkManager.areLinked(var3, var4)) {
                  PartyLinkManager.unlinkGroupFromLeader(var7, var8);
               } else {
                  PartyLinkManager.linkGroupToLeader(var7, var8);
               }

               NPCPossession.syncPartyFollowersToActiveLeader();
               return true;
            } else {
               return false;
            }
         } else {
            return false;
         }
      } catch (Exception var9) {
         System.out.println("[NPCFW] npcfwTogglePartyLinkBetween error: " + var9.getMessage());
         return false;
      }
   }

   public boolean npcfwSyncPartyLinksToActiveLeader() {
      try {
         NPCPossession.syncPartyFollowersToActiveLeader();
         return true;
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwSyncPartyLinksToActiveLeader error: " + var2.getMessage());
         return false;
      }
   }

   public String npcfwGetAssignment(String var1) {
      try {
         NPCData var2 = NPCManager.getInstance().getNPCData(var1);
         return var2 != null ? NPCManager.assignmentNameFor(var2) : null;
      } catch (Exception var3) {
         return null;
      }
   }

   public String npcfwGetAssignmentOf(Object var1) {
      try {
         if (!(var1 instanceof IsoNPC)) {
            return null;
         } else {
            NPCData var2 = ((IsoNPC)var1).getNPCData();
            return var2 != null ? NPCManager.assignmentNameFor(var2) : null;
         }
      } catch (Exception var3) {
         return null;
      }
   }

   public boolean npcfwSetPartySafehouse(Object var1) {
      try {
         return !(var1 instanceof IsoGridSquare) ? false : this.managementSafehouses().setPlayerSafehouse((IsoGridSquare)var1) != null;
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartySafehouse error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseTiles(Object var1, Object var2) {
      try {
         return var1 instanceof IsoGridSquare && var2 instanceof IsoGridSquare
            ? this.managementSafehouses().setPlayerSafehouse((IsoGridSquare)var1, (IsoGridSquare)var2) != null
            : false;
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseTiles error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseBounds(Object var1, Object var2, Object var3, Object var4, Object var5) {
      try {
         return this.managementSafehouses()
               .setPlayerSafehouseBounds(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5))
            != null;
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseBounds error: " + var7.getMessage());
         return false;
      }
   }

   public boolean npcfwExpandPartySafehouseBounds(Object var1, Object var2, Object var3, Object var4, Object var5) {
      try {
         return this.managementSafehouses()
               .expandPlayerSafehouseBounds(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5))
            != null;
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwExpandPartySafehouseBounds error: " + var7.getMessage());
         return false;
      }
   }

   public boolean npcfwClearPartySafehouse() {
      try {
         return this.managementSafehouses().clearPlayerSafehouse();
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwClearPartySafehouse error: " + var2.getMessage());
         return false;
      }
   }

   public boolean npcfwRemoveLastPartySafehouseArea() {
      try {
         return this.managementSafehouses().removeLastPlayerSafehouseArea();
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwRemoveLastPartySafehouseArea error: " + var2.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberAreaBounds(Object var1, Object var2, Object var3, Object var4, Object var5) {
      try {
         return this.managementSafehouses()
               .setPlayerLumberAreaBounds(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5))
            != null;
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwSetPartyLumberAreaBounds error: " + var7.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberAreaEnabled(Object var1) {
      try {
         return this.managementSafehouses().setPlayerLumberAreaEnabled(Boolean.TRUE.equals(var1));
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartyLumberAreaEnabled error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberSawLogs(Object var1) {
      try {
         return this.managementSafehouses().setPlayerLumberSawLogs(Boolean.TRUE.equals(var1));
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartyLumberSawLogs error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberSettings(Object var1, Object var2, Object var3) {
      try {
         return this.managementSafehouses().setPlayerLumberSettings(Boolean.TRUE.equals(var1), this.luaInt(var2), this.luaInt(var3));
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwSetPartyLumberSettings error: " + var5.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberDropSite(Object var1, Object var2, Object var3) {
      try {
         return this.managementSafehouses().setPlayerLumberDropSite(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3));
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwSetPartyLumberDropSite error: " + var5.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberDropSiteBounds(Object var1, Object var2, Object var3, Object var4, Object var5) {
      try {
         return this.managementSafehouses()
            .setPlayerLumberDropSiteBounds(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5));
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwSetPartyLumberDropSiteBounds error: " + var7.getMessage());
         return false;
      }
   }

   public boolean npcfwClearPartyLumberDropSite() {
      try {
         return this.managementSafehouses().clearPlayerLumberDropSite();
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwClearPartyLumberDropSite error: " + var2.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyLumberStockTargets(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerLumberStockTargets(this.luaInt(var1), this.luaInt(var2));
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetPartyLumberStockTargets error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwClearPartyLumberArea() {
      try {
         return this.managementSafehouses().clearPlayerLumberArea();
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwClearPartyLumberArea error: " + var2.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyCorpseZone(Object var1, Object var2, Object var3) {
      try {
         return this.managementSafehouses().setPlayerCorpseZone(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3)) != null;
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwSetPartyCorpseZone error: " + var5.getMessage());
         return false;
      }
   }

   public boolean npcfwClearPartyCorpseZone() {
      try {
         return this.managementSafehouses().clearPlayerCorpseZone();
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwClearPartyCorpseZone error: " + var2.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingAreaBounds(Object var1, Object var2, Object var3, Object var4, Object var5) {
      try {
         return this.managementSafehouses()
               .setPlayerFarmingAreaBounds(this.luaInt(var1), this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5))
            != null;
      } catch (Exception var7) {
         System.out.println("[NPCFW] npcfwSetPartyFarmingAreaBounds error: " + var7.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingAreaEnabled(Object var1) {
      try {
         return this.managementSafehouses().setPlayerFarmingAreaEnabled(Boolean.TRUE.equals(var1));
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartyFarmingAreaEnabled error: " + var3.getMessage());
         return false;
      }
   }

   public String npcfwAddPartyFarmingAreaBounds(Object var1, Object var2, Object var3, Object var4, Object var5, Object var6) {
      try {
         FactionBase.FarmingArea var7 = this.managementSafehouses()
            .addPlayerFarmingAreaBounds(
               this.luaInt(var1), this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5), var6 != null ? var6.toString() : "AUTO"
            );
         return var7 != null && var7.areaId != null ? var7.areaId : "";
      } catch (Exception var8) {
         System.out.println("[NPCFW] npcfwAddPartyFarmingAreaBounds error: " + var8.getMessage());
         return "";
      }
   }

   public String npcfwAddPartyFarmingAreaBoundsWithLayout(Object var1, Object var2, Object var3, Object var4, Object var5, Object var6, Object var7) {
      try {
         FactionBase.FarmingArea var8 = this.managementSafehouses()
            .addPlayerFarmingAreaBounds(
               this.luaInt(var1),
               this.luaInt(var2),
               this.luaInt(var3),
               this.luaInt(var4),
               this.luaInt(var5),
               var6 != null ? var6.toString() : "AUTO",
               var7 != null ? var7.toString() : "CLASSIC_ROWS"
            );
         return var8 != null && var8.areaId != null ? var8.areaId : "";
      } catch (Exception var9) {
         System.out.println("[NPCFW] npcfwAddPartyFarmingAreaBoundsWithLayout error: " + var9.getMessage());
         return "";
      }
   }

   public boolean npcfwUpdatePartyFarmingAreaBounds(Object var1, Object var2, Object var3, Object var4, Object var5, Object var6) {
      try {
         return this.managementSafehouses()
               .updatePlayerFarmingAreaBounds(
                  var1 != null ? var1.toString() : "", this.luaInt(var2), this.luaInt(var3), this.luaInt(var4), this.luaInt(var5), this.luaInt(var6)
               )
            != null;
      } catch (Exception var8) {
         System.out.println("[NPCFW] npcfwUpdatePartyFarmingAreaBounds error: " + var8.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingAreaEnabledById(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerFarmingAreaEnabled(var1 != null ? var1.toString() : "", Boolean.TRUE.equals(var2));
      } catch (Exception var4) {
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingCropPolicyById(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerFarmingCropPolicy(var1 != null ? var1.toString() : "", var2 != null ? var2.toString() : "AUTO");
      } catch (Exception var4) {
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingWaitUntilSeedBearingById(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerFarmingWaitUntilSeedBearing(var1 != null ? var1.toString() : "", Boolean.TRUE.equals(var2));
      } catch (Exception var4) {
         return false;
      }
   }

   public boolean npcfwRemovePartyFarmingArea(Object var1) {
      try {
         return this.managementSafehouses().removePlayerFarmingArea(var1 != null ? var1.toString() : "");
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingPlotTarget(Object var1) {
      try {
         return this.managementSafehouses().setPlayerFarmingPlotTarget(this.luaInt(var1));
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartyFarmingPlotTarget error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartyFarmingCropPolicy(Object var1) {
      try {
         return this.managementSafehouses().setPlayerFarmingCropPolicy(var1 != null ? var1.toString() : "AUTO");
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartyFarmingCropPolicy error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwClearPartyFarmingArea() {
      try {
         return this.managementSafehouses().clearPlayerFarmingArea();
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwClearPartyFarmingArea error: " + var2.getMessage());
         return false;
      }
   }

   public KahluaTable npcfwGetFarmingCropDefinitions() {
      KahluaTable var1 = LuaManager.platform.newTable();

      try {
         FarmingCatalog.Snapshot var2 = FarmingCatalog.getInstance().snapshot();
         int var3 = 1;

         for (FarmingCatalog.CropDefinition var5 : var2.crops) {
            KahluaTable var6 = LuaManager.platform.newTable();
            var6.rawset("id", var5.id);
            var6.rawset("label", var5.displayName);
            var6.rawset("seedOutputType", var5.seedOutputType);
            var6.rawset("vegetableType", var5.vegetableType);
            var6.rawset("waterNeeded", (double)var5.waterNeeded);
            var6.rawset("waterMaximum", (double)var5.waterMaximum);
            var6.rawset("growsBack", var5.growsBack);
            KahluaTable var7 = LuaManager.platform.newTable();
            int var8 = 1;

            for (String var10 : var5.seedTypes) {
               var7.rawset((double)(var8++), var10);
            }

            var6.rawset("seedTypes", var7);
            var1.rawset((double)(var3++), var6);
         }

         var1.rawset("available", var2.available);
         var1.rawset("count", (double)var2.crops.size());
      } catch (Throwable var11) {
         var1.rawset("available", false);
         var1.rawset("count", 0.0);
      }

      return var1;
   }

   public boolean npcfwAssignPartySafehouseStorage(Object var1, Object var2) {
      try {
         return !(var1 instanceof ItemContainer)
            ? false
            : this.managementSafehouses().assignPlayerStorage((ItemContainer)var1, var2 != null ? var2.toString() : null);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwAssignPartySafehouseStorage error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseName(Object var1) {
      try {
         return this.managementSafehouses().setPlayerSafehouseName(var1 != null ? var1.toString() : null);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseName error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseStorageRoles(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerStorageRoles(var1 != null ? var1.toString() : null, var2 != null ? var2.toString() : null);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseStorageRoles error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseStorageItems(Object var1, Object var2, Object var3) {
      try {
         return this.managementSafehouses()
            .setPlayerStorageItemTypes(var1 != null ? var1.toString() : null, var2 != null ? var2.toString() : null, var3 != null ? var3.toString() : null);
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseStorageItems error: " + var5.getMessage());
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseStorageName(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerStorageName(var1 != null ? var1.toString() : null, var2 != null ? var2.toString() : null);
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseStorageName error: " + var4.getMessage());
         return false;
      }
   }

   public KahluaTable npcfwGetSafehouseStorageItemCatalog(Object var1) {
      KahluaTable var2 = LuaManager.platform.newTable();
      var2.rawset("available", false);
      var2.rawset("count", 0.0);

      try {
         String var3 = var1 != null ? var1.toString().trim() : "";
         FactionBase var4 = this.managementSafehouses().getPlayerBase();
         if (var4 != null && !var3.isEmpty()) {
            ItemContainer var5 = null;
            FactionBase.StorageAssignment var6 = null;

            for (FactionBase.StorageAssignment var8 : var4.storageAssignments) {
               if (var8 != null && var3.equals(var8.key)) {
                  var6 = var8;
                  var5 = SafehouseStorageAccess.resolveStorage(var8);
                  break;
               }
            }

            if (var5 != null && var5.getItems() != null) {
               var2.rawset("role", var6.role);
               var2.rawset("itemTypes", var6.itemTypes);
               var2.rawset("filterMode", var6.filterMode);
               LinkedHashMap<Object, Integer> var15 = new LinkedHashMap();
               LinkedHashMap var16 = new LinkedHashMap();

               for (InventoryItem var10 : var5.getItems()) {
                  if (var10 != null) {
                     String var11 = var10.getFullType();
                     if (var11 != null && !var11.trim().isEmpty()) {
                        var11 = var11.trim();
                        var15.merge(var11, 1, Integer::sum);
                        if (!var16.containsKey(var11)) {
                           String var12 = var10.getDisplayName();
                           var16.put(var11, var12 != null && !var12.trim().isEmpty() ? var12.trim() : var11);
                        }
                     }
                  }
               }

               KahluaTable var17 = LuaManager.platform.newTable();
               int var18 = 1;

               for (Entry var21 : var15.entrySet()) {
                  KahluaTable var13 = LuaManager.platform.newTable();
                  var13.rawset("fullType", var21.getKey());
                  var13.rawset("displayName", var16.getOrDefault(var21.getKey(), (String)var21.getKey()));
                  var13.rawset("count", (double)((Integer)var21.getValue()).intValue());
                  var13.rawset(
                     "selected",
                     SafehouseStorageAccess.hasItemFilter(var6)
                        && var6.itemTypes != null
                        && Arrays.stream(var6.itemTypes.split("[;,]"))
                           .anyMatch(var1x -> var1x != null && var1x.trim().equalsIgnoreCase((String)var21.getKey()))
                  );
                  var17.rawset((double)var18, var13);
                  var18++;
               }

               var2.rawset("available", true);
               var2.rawset("items", var17);
               var2.rawset("count", (double)var15.size());
               return var2;
            } else {
               var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_ContainerNotLoaded", "Container is not currently loaded."));
               return var2;
            }
         } else {
            var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_StorageAssignmentUnavailable", "Storage assignment is unavailable."));
            return var2;
         }
      } catch (Exception var14) {
         System.out.println("[NPCFW] npcfwGetSafehouseStorageItemCatalog error: " + var14.getMessage());
         var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_CouldNotReadContainerContents", "Could not read container contents."));
         return var2;
      }
   }

   public boolean npcfwSetPartySafehouseStorageTakingAllowed(Object var1, Object var2) {
      try {
         return this.managementSafehouses().setPlayerStorageTakingAllowed(var1 != null ? var1.toString() : null, Boolean.TRUE.equals(var2));
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseStorageTakingAllowed error: " + var4.getMessage());
         return false;
      }
   }

   public KahluaTable npcfwGetPartySafehouseStorageContents(Object var1) {
      KahluaTable var2 = LuaManager.platform.newTable();
      var2.rawset("available", false);
      var2.rawset("count", 0.0);
      var2.rawset("itemCount", 0.0);

      try {
         String var3 = var1 != null ? var1.toString().trim() : "";
         FactionBase var4 = this.managementSafehouses().getPlayerBase();
         if (var4 == null || var3.isEmpty()) {
            var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_StorageAssignmentUnavailable", "Storage assignment is unavailable."));
            return var2;
         }

         ItemContainer var5 = null;

         for (FactionBase.StorageAssignment var7 : var4.storageAssignments) {
            if (var7 != null && var3.equals(var7.key)) {
               var5 = SafehouseStorageAccess.resolveStorage(var7);
               break;
            }
         }

         if (var5 == null || var5.getItems() == null) {
            var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_ContainerNotLoaded", "Container is not currently loaded."));
            return var2;
         }

         LinkedHashMap<Object, Object[]> var15 = new LinkedHashMap();
         int var16 = 0;

         for (InventoryItem var9 : var5.getItems()) {
            if (var9 != null) {
               var16++;
               String var10 = var9.getFullType() != null ? var9.getFullType() : "";
               String var11 = var9.getDisplayName() != null
                  ? var9.getDisplayName()
                  : (var10.isEmpty() ? NPCTranslation.text("IGUI_NPCFW_Common_Item", "Item") : var10);
               String var12 = var10 + "\u0000" + var11;
               Object[] var13 = (Object[])var15.get(var12);
               if (var13 == null) {
                  var13 = new Object[]{var10, var11, 0};
                  var15.put(var12, var13);
               }

               var13[2] = (Integer)var13[2] + 1;
            }
         }

         int var17 = 1;

         for (Object[] var19 : var15.values()) {
            KahluaTable var20 = LuaManager.platform.newTable();
            var20.rawset("fullType", var19[0]);
            var20.rawset("name", var19[1]);
            var20.rawset("amount", ((Integer)var19[2]).doubleValue());
            var2.rawset((double)(var17++), var20);
         }

         var2.rawset("available", true);
         var2.rawset("count", (double)var15.size());
         var2.rawset("itemCount", (double)var16);
         var2.rawset("message", var15.isEmpty() ? NPCTranslation.text("IGUI_NPCFW_Backend_ContainerEmpty", "Container is empty.") : "");
      } catch (Throwable var14) {
         var2.rawset("message", NPCTranslation.text("IGUI_NPCFW_Backend_CouldNotInspectContainer", "Could not inspect this container."));
         System.out.println("[NPCFW] npcfwGetPartySafehouseStorageContents error: " + var14.getMessage());
      }

      return var2;
   }

   public boolean npcfwRemovePartySafehouseStorage(Object var1) {
      try {
         return this.managementSafehouses().removePlayerStorage(var1 != null ? var1.toString() : null);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwRemovePartySafehouseStorage error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwAssignPartySafehouseWaterSource(Object var1) {
      try {
         return !(var1 instanceof IsoObject) ? false : this.managementSafehouses().assignPlayerWaterSource((IsoObject)var1);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwAssignPartySafehouseWaterSource error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwRemovePartySafehouseWaterSource(Object var1) {
      try {
         return this.managementSafehouses().removePlayerWaterSource(var1 != null ? var1.toString() : null);
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwRemovePartySafehouseWaterSource error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwIsPartySafehouseWaterSourceCandidate(Object var1) {
      try {
         return !(var1 instanceof IsoObject) ? false : this.managementSafehouses().isSafehouseWaterSourceCandidate((IsoObject)var1);
      } catch (Exception var3) {
         return false;
      }
   }

   public boolean npcfwSetPartySafehouseWaterPermissions(Object var1, Object var2, Object var3, Object var4) {
      try {
         return this.managementSafehouses()
            .setPlayerWaterSourcePermissions(
               var1 != null ? var1.toString() : null, Boolean.TRUE.equals(var2), Boolean.TRUE.equals(var3), Boolean.TRUE.equals(var4)
            );
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwSetPartySafehouseWaterPermissions error: " + var6.getMessage());
         return false;
      }
   }

   public KahluaTable npcfwGetPartySafehouseBedInfo(Object var1) {
      KahluaTable var2 = LuaManager.platform.newTable();

      try {
         SafehouseManager var3 = this.managementSafehouses();
         FactionBase var4 = var3.getPlayerBase();
         SafehouseManager.BedInfo var5 = var1 instanceof IsoObject ? var3.inspectPlayerBed((IsoObject)var1) : var3.inspectPlayerBed(null);
         var2.rawset("validBed", var5.validBed);
         var2.rawset("hasSafehouse", var4 != null);
         var2.rawset("insideSafehouse", var5.insideSafehouse);
         var2.rawset("bedKey", var5.key);
         var2.rawset("capacity", (double)var5.capacity);
         KahluaTable var6 = LuaManager.platform.newTable();
         int var7 = 1;
         int var8 = 0;
         if (var4 != null) {
            NPCManager var9 = NPCManager.getInstance();

            for (FactionBase.BedAssignment var11 : var4.bedAssignments) {
               if (var11 != null) {
                  NPCData var12 = this.managementMember(var11.npcId);
                  KahluaTable var13 = LuaManager.platform.newTable();
                  var13.rawset("npcId", var11.npcId != null ? var11.npcId : "");
                  var13.rawset(
                     "displayName", var12 != null && var12.displayName != null ? var12.displayName : NPCTranslation.text("IGUI_NPCFW_Common_NPC", "NPC")
                  );
                  var13.rawset("bedKey", var11.bedKey != null ? var11.bedKey : "");
                  var13.rawset("slot", (double)(var11.slot + 1));
                  boolean var14 = var5.key.equals(var11.bedKey);
                  var13.rawset("thisBed", var14);
                  if (var14) {
                     var8++;
                  }

                  var6.rawset((double)(var7++), var13);
               }
            }
         }

         var2.rawset("assignments", var6);
         var2.rawset("assignedCount", (double)var8);
      } catch (Throwable var15) {
         var2.rawset("validBed", false);
         var2.rawset("hasSafehouse", false);
         var2.rawset("insideSafehouse", false);
         var2.rawset("bedKey", "");
         var2.rawset("capacity", 0.0);
         var2.rawset("assignedCount", 0.0);
         var2.rawset("assignments", LuaManager.platform.newTable());
         System.out.println("[NPCFW] npcfwGetPartySafehouseBedInfo error: " + var15.getMessage());
      }

      return var2;
   }

   public boolean npcfwAssignPartySafehouseBed(Object var1, Object var2) {
      try {
         return !(var1 instanceof IsoObject) ? false : this.managementSafehouses().assignPlayerBed((IsoObject)var1, var2 != null ? var2.toString() : null);
      } catch (Throwable var4) {
         System.out.println("[NPCFW] npcfwAssignPartySafehouseBed error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwUnassignPartySafehouseBed(Object var1) {
      try {
         return this.managementSafehouses().removePlayerBedAssignment(var1 != null ? var1.toString() : null);
      } catch (Throwable var3) {
         System.out.println("[NPCFW] npcfwUnassignPartySafehouseBed error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwCanOrderSafehouseSleep(Object var1) {
      try {
         return var1 instanceof IsoNPC && SafehouseSleepSystem.canRequestManualSleep((IsoNPC)var1);
      } catch (Throwable var3) {
         return false;
      }
   }

   public boolean npcfwOrderSafehouseSleep(Object var1) {
      try {
         return var1 instanceof IsoNPC && SafehouseSleepSystem.requestManualSleep((IsoNPC)var1);
      } catch (Throwable var3) {
         System.out.println("[NPCFW] npcfwOrderSafehouseSleep error: " + var3.getMessage());
         return false;
      }
   }

   public boolean npcfwStartSleepAnimationPose(Object var1, Object var2) {
      try {
         if (var1 instanceof IsoPlayer && var2 instanceof IsoObject) {
            IsoPlayer var3 = (IsoPlayer)var1;
            if (!(var3 instanceof IsoNPC)) {
               return SafehouseSleepAnimationController.startPreview(var3, (IsoObject)var2, System.currentTimeMillis());
            } else {
               SafehouseSleepSystem.SleepSpot var4 = SafehouseSleepSystem.getReservation((IsoNPC)var3);
               return var4 != null && var4.furnitureParts.contains(var2) && SafehouseSleepAnimationController.start(var3, var4, System.currentTimeMillis());
            }
         } else {
            return false;
         }
      } catch (Throwable var5) {
         System.out.println("[NPCFW] npcfwStartSleepAnimationPose error: " + var5.getMessage());
         return false;
      }
   }

   public String npcfwTickSleepAnimationPose(Object var1) {
      try {
         return !(var1 instanceof IsoPlayer)
            ? "inactive"
            : SafehouseSleepAnimationController.tick((IsoPlayer)var1, System.currentTimeMillis()).name().toLowerCase(Locale.ROOT);
      } catch (Throwable var3) {
         return "inactive";
      }
   }

   public boolean npcfwBeginSleepAnimationWake(Object var1) {
      try {
         return var1 instanceof IsoPlayer && SafehouseSleepAnimationController.beginWake((IsoPlayer)var1, System.currentTimeMillis());
      } catch (Throwable var3) {
         return false;
      }
   }

   public boolean npcfwClearSleepAnimationPose(Object var1) {
      if (!(var1 instanceof IsoPlayer)) {
         return false;
      } else {
         SafehouseSleepAnimationController.clear((IsoPlayer)var1);
         return true;
      }
   }

   public KahluaTable npcfwGetPartySafehouseSummary() {
      KahluaTable var1 = LuaManager.platform.newTable();

      try {
         FactionBase var2 = this.managementSafehouses().getPlayerBase();
         FarmingCatalog.Snapshot var3 = FarmingCatalog.getInstance().snapshot();
         var1.rawset("hasSafehouse", var2 != null);
         var1.rawset("hasLumberArea", var2 != null && var2.lumberArea != null);
         var1.rawset("hasCorpseZone", var2 != null && var2.corpseZone != null);
         var1.rawset("hasFarmingArea", var2 != null && !var2.farmingAreas.isEmpty());
         var1.rawset("farmingAreaCount", (double)(var2 != null ? var2.farmingAreas.size() : 0));
         var1.rawset("farmingCatalogAvailable", var3.available);
         var1.rawset("farmingCropCount", (double)var3.crops.size());
         var1.rawset("summary", SafehouseManager.summaryLine(var2));
         if (var2 != null) {
            var1.rawset("baseId", var2.baseId);
            var1.rawset("name", var2.name);
            var1.rawset("ownerFactionId", var2.ownerFactionId);
            var1.rawset("claimX", (double)var2.claimX);
            var1.rawset("claimY", (double)var2.claimY);
            var1.rawset("claimZ", (double)var2.claimZ);
            var1.rawset("minX", (double)var2.minX);
            var1.rawset("minY", (double)var2.minY);
            var1.rawset("minZ", (double)var2.minZ);
            var1.rawset("maxX", (double)var2.maxX);
            var1.rawset("maxY", (double)var2.maxY);
            var1.rawset("maxZ", (double)var2.maxZ);
            var1.rawset("squareCount", (double)var2.squareCount);
            var1.rawset("floorLevelCount", (double)var2.floorLevelCount);
            var1.rawset("areaCount", (double)var2.areas.size());
            var1.rawset("roomCount", (double)var2.roomCount);
            var1.rawset("containerCount", (double)var2.containerCount);
            var1.rawset("storageCount", (double)var2.storageAssignments.size());
            var1.rawset("waterSourceCount", (double)var2.waterSources.size());
            var1.rawset("bedCount", (double)var2.bedCount);
            var1.rawset("doorCount", (double)var2.doorCount);
            var1.rawset("windowCount", (double)var2.windowCount);
            var1.rawset("buildingBacked", var2.buildingBacked);
            if (var2.corpseZone != null) {
               KahluaTable var4 = LuaManager.platform.newTable();
               var4.rawset("x", (double)var2.corpseZone.x);
               var4.rawset("y", (double)var2.corpseZone.y);
               var4.rawset("z", (double)var2.corpseZone.z);
               var1.rawset("corpseZone", var4);
            }

            if (var2.lumberArea != null) {
               LumberAreaScanner.ScanResult var16 = LumberAreaScanner.getInstance().scan(var2);
               KahluaTable var5 = LuaManager.platform.newTable();
               var5.rawset("x1", (double)var2.lumberArea.minX);
               var5.rawset("y1", (double)var2.lumberArea.minY);
               var5.rawset("x2", (double)var2.lumberArea.maxX);
               var5.rawset("y2", (double)var2.lumberArea.maxY);
               var5.rawset("z", (double)var2.lumberArea.z);
               var5.rawset("enabled", var2.lumberArea.enabled);
               var5.rawset("sawLogs", var2.lumberArea.sawLogs);
               var5.rawset("hasDropSite", var2.lumberArea.hasDropSite);
               var5.rawset("dropSiteX", (double)var2.lumberArea.dropSiteX);
               var5.rawset("dropSiteY", (double)var2.lumberArea.dropSiteY);
               var5.rawset("dropSiteZ", (double)var2.lumberArea.dropSiteZ);
               var5.rawset("dropSiteX1", (double)var2.lumberArea.dropSiteMinX);
               var5.rawset("dropSiteY1", (double)var2.lumberArea.dropSiteMinY);
               var5.rawset("dropSiteX2", (double)var2.lumberArea.dropSiteMaxX);
               var5.rawset("dropSiteY2", (double)var2.lumberArea.dropSiteMaxY);
               var5.rawset("dropSiteTileCount", (double)var2.lumberArea.dropSiteTileCount());
               var5.rawset("targetLogs", (double)var2.lumberArea.targetLogs);
               var5.rawset("targetPlanks", (double)var2.lumberArea.targetPlanks);
               var5.rawset("tileCount", (double)var2.lumberArea.tileCount());
               LumberStockpile.StockSnapshot var6 = LumberStockpile.inspect(var2);
               var1.rawset("lumberArea", var5);
               var1.rawset("lumberAreaEnabled", var2.lumberArea.enabled);
               var1.rawset("lumberSawLogs", var2.lumberArea.sawLogs);
               var1.rawset("hasLumberDropSite", var2.lumberArea.hasDropSite);
               var1.rawset("lumberDropSiteX", (double)var2.lumberArea.dropSiteX);
               var1.rawset("lumberDropSiteY", (double)var2.lumberArea.dropSiteY);
               var1.rawset("lumberDropSiteZ", (double)var2.lumberArea.dropSiteZ);
               var1.rawset("lumberDropSiteX1", (double)var2.lumberArea.dropSiteMinX);
               var1.rawset("lumberDropSiteY1", (double)var2.lumberArea.dropSiteMinY);
               var1.rawset("lumberDropSiteX2", (double)var2.lumberArea.dropSiteMaxX);
               var1.rawset("lumberDropSiteY2", (double)var2.lumberArea.dropSiteMaxY);
               var1.rawset("lumberDropSiteTileCount", (double)var2.lumberArea.dropSiteTileCount());
               var1.rawset("lumberTargetLogs", (double)var2.lumberArea.targetLogs);
               var1.rawset("lumberTargetPlanks", (double)var2.lumberArea.targetPlanks);
               var1.rawset("lumberStockLogs", (double)var6.logs);
               var1.rawset("lumberStockPlanks", (double)var6.planks);
               var1.rawset("lumberStockScanComplete", var6.complete);
               var1.rawset("lumberAreaTileCount", (double)var2.lumberArea.tileCount());
               var1.rawset("lumberTreeCount", (double)var16.totalTrees);
               var1.rawset("lumberScanComplete", var16.complete);
               var1.rawset("lumberLoadedTileCount", (double)var16.loadedTiles);
               var1.rawset("lumberMissingTileCount", (double)var16.missingTiles);
               KahluaTable var7 = LuaManager.platform.newTable();
               int var8 = 1;

               for (LumberAreaScanner.TreeRef var10 : var16.trees) {
                  KahluaTable var11 = LuaManager.platform.newTable();
                  var11.rawset("x", (double)var10.x);
                  var11.rawset("y", (double)var10.y);
                  var11.rawset("z", (double)var10.z);
                  var11.rawset("size", (double)var10.size);
                  var7.rawset((double)var8, var11);
                  var8++;
               }

               var1.rawset("lumberTrees", var7);
            }

            if (!var2.farmingAreas.isEmpty()) {
               FarmingAreaScanner.ScanResult var17 = FarmingAreaScanner.getInstance().scan(var2);
               KahluaTable var19 = LuaManager.platform.newTable();
               int var23 = 1;

               for (FactionBase.FarmingArea var31 : var2.farmingAreas) {
                  if (var31 != null) {
                     KahluaTable var36 = LuaManager.platform.newTable();
                     var36.rawset("id", var31.areaId);
                     var36.rawset("index", (double)var23);
                     var36.rawset("label", NPCTranslation.text("IGUI_NPCFW_Backend_FarmNumber", "Farm %1", var23));
                     var36.rawset("x1", (double)var31.minX);
                     var36.rawset("y1", (double)var31.minY);
                     var36.rawset("x2", (double)var31.maxX);
                     var36.rawset("y2", (double)var31.maxY);
                     var36.rawset("z", (double)var31.z);
                     var36.rawset("enabled", var31.enabled);
                     var36.rawset("cropPolicy", var31.cropPolicy);
                     var36.rawset("layoutMode", var31.layoutMode);
                     var36.rawset("waitUntilSeedBearing", var31.waitUntilSeedBearing);
                     var36.rawset("tileCount", (double)var31.tileCount());
                     FarmingCatalog.CropDefinition var39 = var3.byId(var31.cropPolicy);
                     var36.rawset("cropLabel", var39 != null ? var39.displayName : NPCTranslation.text("IGUI_NPCFW_Common_Automatic", "Automatic"));
                     var36.rawset("cropIconType", var39 != null ? var39.vegetableType : "");
                     var19.rawset((double)var23, var36);
                     var23++;
                  }
               }

               var19.rawset("count", (double)(var23 - 1));
               var1.rawset("farmingAreas", var19);
               FactionBase.FarmingArea var27 = var2.primaryFarmingArea();
               KahluaTable var32 = LuaManager.platform.newTable();
               var32.rawset("id", var27.areaId);
               var32.rawset("x1", (double)var27.minX);
               var32.rawset("y1", (double)var27.minY);
               var32.rawset("x2", (double)var27.maxX);
               var32.rawset("y2", (double)var27.maxY);
               var32.rawset("z", (double)var27.z);
               var32.rawset("enabled", var27.enabled);
               var32.rawset("targetPlots", (double)var27.targetPlots);
               var32.rawset("cropPolicy", var27.cropPolicy);
               var32.rawset("layoutMode", var27.layoutMode);
               var32.rawset("waitUntilSeedBearing", var27.waitUntilSeedBearing);
               var32.rawset("tileCount", (double)var27.tileCount());
               var1.rawset("farmingArea", var32);
               var1.rawset("farmingAreaEnabled", var2.hasEnabledFarmingArea());
               var1.rawset("farmingAreaTileCount", (double)var27.tileCount());
               var1.rawset("farmingPlotTarget", (double)var17.targetPlots);
               var1.rawset("farmingCropPolicy", var27.cropPolicy);
               var1.rawset("farmingLayoutMode", var27.layoutMode);
               var1.rawset("farmingWaitUntilSeedBearing", var27.waitUntilSeedBearing);
               var1.rawset("farmingPlotDeficit", (double)var17.targetDeficit);
               var1.rawset("farmingPlotCount", (double)var17.totalPlots);
               var1.rawset("farmingEmptyFurrowCount", (double)var17.emptyFurrows);
               var1.rawset("farmingActiveCropCount", (double)var17.activeCrops);
               var1.rawset("farmingReadyCropCount", (double)var17.readyCrops);
               var1.rawset("farmingNeedsWaterCount", (double)var17.needsWater);
               var1.rawset("farmingCriticalWaterCount", (double)var17.criticalWater);
               var1.rawset("farmingDiseasedCount", (double)var17.diseased);
               var1.rawset("farmingWeedCount", (double)var17.weeds);
               var1.rawset("farmingSpentPlotCount", (double)var17.spentPlots);
               var1.rawset("farmingUnknownCropCount", (double)var17.unknownCrops);
               var1.rawset("farmingScanAvailable", var17.available);
            }

            KahluaTable var18 = LuaManager.platform.newTable();
            int var20 = 1;

            for (FactionBase.Area var28 : var2.areas) {
               KahluaTable var33 = LuaManager.platform.newTable();
               var33.rawset("x1", (double)var28.minX);
               var33.rawset("y1", (double)var28.minY);
               var33.rawset("x2", (double)var28.maxX);
               var33.rawset("y2", (double)var28.maxY);
               var18.rawset((double)var20, var33);
               var20++;
            }

            var1.rawset("areas", var18);
            KahluaTable var25 = LuaManager.platform.newTable();
            var20 = 1;

            for (FactionBase.StorageAssignment var34 : var2.storageAssignments) {
               if (var34 != null) {
                  KahluaTable var37 = LuaManager.platform.newTable();
                  ItemContainer var40 = SafehouseStorageAccess.resolveStorage(var34);
                  var37.rawset("key", var34.key);
                  var37.rawset("role", var34.role);
                  var37.rawset("label", var34.label);
                  var37.rawset("name", var34.name);
                  var37.rawset("containerType", var34.containerType);
                  var37.rawset("spriteName", var34.spriteName);
                  var37.rawset("x", (double)var34.x);
                  var37.rawset("y", (double)var34.y);
                  var37.rawset("z", (double)var34.z);
                  var37.rawset("objectIndex", (double)var34.objectIndex);
                  var37.rawset("containerIndex", (double)var34.containerIndex);
                  var37.rawset("allowTakingItems", var34.allowTakingItems);
                  var37.rawset("itemTypes", var34.itemTypes);
                  var37.rawset("filterMode", var34.filterMode);
                  var37.rawset("hasItemFilter", SafehouseStorageAccess.hasItemFilter(var34));
                  var37.rawset("valid", var40 != null);
                  if (var40 != null) {
                     try {
                        int var42 = var40.getItems() != null ? var40.getItems().size() : 0;
                        var37.rawset("itemCount", (double)var42);
                        var37.rawset("usedCapacity", (double)var40.getCapacityWeight());
                        var37.rawset("capacity", (double)var40.getCapacity());
                     } catch (Throwable var14) {
                     }
                  }

                  var25.rawset((double)var20, var37);
                  var20++;
               }
            }

            var1.rawset("storages", var25);
            KahluaTable var30 = LuaManager.platform.newTable();
            var20 = 1;

            for (FactionBase.WaterSourceAssignment var38 : var2.waterSources) {
               if (var38 != null) {
                  KahluaTable var41 = LuaManager.platform.newTable();
                  IsoObject var43 = SafehouseWaterSourceAccess.resolveSource(var38);
                  var41.rawset("key", var38.key);
                  var41.rawset("label", var38.label);
                  var41.rawset("objectName", var38.objectName);
                  var41.rawset("spriteName", var38.spriteName);
                  var41.rawset("x", (double)var38.x);
                  var41.rawset("y", (double)var38.y);
                  var41.rawset("z", (double)var38.z);
                  var41.rawset("objectIndex", (double)var38.objectIndex);
                  var41.rawset("allowCooking", var38.allowCooking);
                  var41.rawset("allowDrinking", var38.allowDrinking);
                  var41.rawset("allowBathing", var38.allowBathing);
                  var41.rawset("valid", var43 != null);
                  if (var43 != null) {
                     try {
                        var41.rawset("waterAmount", (double)var43.getFluidAmount());
                     } catch (Throwable var13) {
                     }
                  }

                  var30.rawset((double)var20, var41);
                  var20++;
               }
            }

            var1.rawset("waterSources", var30);
         }
      } catch (Exception var15) {
         var1.rawset("hasSafehouse", false);
         var1.rawset("summary", NPCTranslation.text("IGUI_NPCFW_Backend_SafehouseStatusError", "Safehouse status error."));
      }

      return var1;
   }

   public boolean npcfwRenderSafehouseAreaHighlight(Object var1, Object var2, Object var3, Object var4, Object var5, Object var6, Object var7) {
      try {
         return SafehouseAreaRenderer.queue(
            var2, this.luaInt(var1), this.luaInt(var3), this.luaFloat(var4), this.luaFloat(var5), this.luaFloat(var6), this.luaFloat(var7)
         );
      } catch (Throwable var9) {
         System.out.println("[NPCFW] npcfwRenderSafehouseAreaHighlight error: " + var9.getMessage());
         return false;
      }
   }

   private int luaInt(Object var1) {
      if (var1 instanceof Number) {
         return (int)Math.floor(((Number)var1).doubleValue());
      } else if (var1 instanceof String) {
         return (int)Math.floor(Double.parseDouble((String)var1));
      } else {
         throw new IllegalArgumentException("expected numeric Lua value, got " + var1);
      }
   }

   private float luaFloat(Object var1) {
      if (var1 instanceof Number) {
         return (float)((Number)var1).doubleValue();
      } else if (var1 instanceof String) {
         return (float)Double.parseDouble((String)var1);
      } else {
         throw new IllegalArgumentException("expected numeric Lua value, got " + var1);
      }
   }

   public boolean npcfwIsActivePartyMember(Object var1) {
      return var1 instanceof IsoNPC && NPCManager.isActivePartyMember((IsoNPC)var1);
   }

   public boolean npcfwIsPlayerFactionMember(Object var1) {
      return var1 instanceof IsoNPC && NPCManager.isPlayerFactionMember((IsoNPC)var1);
   }

   public String npcfwRecruitToPlayerFaction(Object var1, Object var2) {
      try {
         if (!(var1 instanceof IsoNPC)) {
            return null;
         } else {
            IsoNPC var3 = (IsoNPC)var1;
            if (!NPCManager.getInstance().isManagedRuntimeNPC(var3)) {
               return null;
            } else {
               if (NPCManager.getInstance().hasActivePartySlot() && var2 instanceof IsoMovingObject) {
                  PartyLinkManager.linkToLeader(var3, (IsoMovingObject)var2);
                  var3.setOrderFollow((IsoMovingObject)var2);
               } else {
                  var3.setBaseResidentIdle();
               }

               NPCData var4 = var3.getNPCData();
               return var4 != null ? NPCManager.assignmentNameFor(var4) : null;
            }
         }
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwRecruitToPlayerFaction error: " + var5.getMessage());
         return null;
      }
   }

   public boolean npcfwAddToActiveParty(Object var1, Object var2) {
      try {
         if (var1 instanceof IsoNPC && var2 instanceof IsoMovingObject) {
            IsoNPC var3 = (IsoNPC)var1;
            if (!NPCManager.isActivePartyMember(var3) && !NPCManager.getInstance().hasActivePartySlot()) {
               return false;
            } else {
               PartyLinkManager.linkToLeader(var3, (IsoMovingObject)var2);
               var3.setOrderFollow((IsoMovingObject)var2);
               return true;
            }
         } else {
            return false;
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwAddToActiveParty error: " + var4.getMessage());
         return false;
      }
   }

   public boolean npcfwSendToSafehouse(Object var1) {
      try {
         if (!(var1 instanceof IsoNPC)) {
            return false;
         } else if (SafehouseManager.getInstance().getPlayerBase() == null) {
            return false;
         } else {
            IsoNPC var2 = (IsoNPC)var1;
            if (NPCPossession.getCursorControlledPlayer() == var2) {
               return false;
            } else {
               NPCData var3 = var2.getNPCData();
               String var4 = var3 != null ? var3.safehouseJob : SafehouseJob.NONE.name();
               var2.setBaseResidentJob(var4);
               return true;
            }
         }
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwSendToSafehouse error: " + var5.getMessage());
         return false;
      }
   }

   private KahluaTable idsToLuaTable(List<String> var1) {
      KahluaTable var2 = LuaManager.platform.newTable();
      int var3 = 1;
      if (var1 != null) {
         for (String var5 : var1) {
            if (var5 != null && !var5.isEmpty()) {
               var2.rawset(var3, var5);
               var3++;
            }
         }
      }

      return var2;
   }

   public String npcfwGetClassification(String var1) {
      try {
         IsoNPC var2 = NPCManager.getInstance().getNPC(var1);
         if (var2 != null) {
            Blackboard var3 = var2.getBlackboard();
            if (var3 != null) {
               NPCClassification var4 = var3.getClassification();
               if (var4 != null) {
                  return var4.name();
               }
            }
         }

         NPCData var6 = NPCManager.getInstance().getNPCData(var1);
         return var6 != null ? var6.classification : null;
      } catch (Exception var5) {
         return null;
      }
   }

   public String npcfwGetClassificationOf(Object var1) {
      try {
         if (!(var1 instanceof IsoNPC)) {
            return null;
         } else {
            IsoNPC var2 = (IsoNPC)var1;
            Blackboard var3 = var2.getBlackboard();
            if (var3 == null) {
               return null;
            } else {
               NPCClassification var4 = var3.getClassification();
               return var4 != null ? var4.name() : null;
            }
         }
      } catch (Exception var5) {
         return null;
      }
   }

   public boolean npcfwMoveTo(String var1, Double var2, Double var3) {
      try {
         IsoNPC var4 = NPCManager.getInstance().getNPC(var1);
         if (var4 != null) {
            NPCTask var5 = new NPCTask("MoveToSmart", var2.floatValue(), var3.floatValue(), NavGrid.levelOf(var4));
            NPCController.get(var4).getTaskRunner().addTask(var4, var5);
         } else {
            NPCData var7 = NPCManager.getInstance().getNPCData(var1);
            if (var7 == null) {
               return false;
            }

            var7.hasMetaTarget = true;
            var7.metaTargetX = var2.floatValue();
            var7.metaTargetY = var3.floatValue();
         }

         return true;
      } catch (Exception var6) {
         System.out.println("[NPCFW] npcfwMoveTo error: " + var6.getMessage());
         return false;
      }
   }

   public void npcfwClearTasks(String var1) {
      try {
         IsoNPC var2 = NPCManager.getInstance().getNPC(var1);
         if (var2 != null) {
            NPCController var3 = NPCController.get(var2);
            if (var3 != null) {
               var3.getTaskRunner().reset(var2);
            }
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] npcfwClearTasks error: " + var4.getMessage());
      }
   }

   public boolean npcfwEnableCombat(String var1, Double var2) {
      try {
         IsoNPC var3 = NPCManager.getInstance().getNPC(var1);
         if (var3 == null) {
            return false;
         } else {
            if (var2 != null) {
               var2.floatValue();
            } else {
               float var10000 = 5.0F;
            }

            return true;
         }
      } catch (Exception var5) {
         System.out.println("[NPCFW] npcfwEnableCombat error: " + var5.getMessage());
         return false;
      }
   }

   public void npcfwTick() {
      if (!OmniCreator.suspended()) {
         RangedPositioning.beginFrame();
         CookingStationSafety.retryPendingShutdowns();
         LLMConversationService.getInstance().cleanupStale();
         NPCManager var1 = NPCManager.getInstance();
         var1.tickDeathCleanup();
         var1.tickVehicleSeatRestores();
         NPCPossession.protectActiveControlledPlayer();
         OmniRuntime.tick();
         PhasingSystem.getInstance().update();
         NPCPossession.enforceControlInvariants();
         CombatObservations.beginFrame(var1.getPhasedInNPCs());
         if (NPCPossession.getOriginalPlayerAI() != null) {
            CombatObservations.addObserver(NPCPossession.getOriginalPlayer());
         }

         NPCPossession.protectActiveControlledPlayer();
         PartyRestCoordinator.update();
         NPCPossession.tickOriginalPlayerAI();
         NPCVehicleDriver.tick();
         VehicleDrivingRecorder.tick(getActivePlayer());

         try {
            if (PartyRestCoordinator.isControlSwitchBlocked()) {
               IsoPlayer.numPlayers = 1;
            } else {
               int var2 = 0;

               for (int var3 = 0; var3 < IsoPlayer.players.length; var3++) {
                  IsoPlayer var4 = IsoPlayer.players[var3];
                  if (var4 != null && !NPCPossession.isAIControlledOriginal(var4) && (!(var4 instanceof IsoNPC) || ((IsoNPC)var4).isPossessed())) {
                     var2++;
                  }
               }

               if (var2 < 1) {
                  var2 = 1;
               }

               if (IsoPlayer.numPlayers != var2) {
                  IsoPlayer.numPlayers = var2;
               }
            }
         } catch (Exception var7) {
         }

         for (IsoPlayer var10 : var1.getPhasedInNPCs()) {
            if (var10 instanceof IsoNPC) {
               IsoNPC var11 = (IsoNPC)var10;
               if (!var1.isPendingVehicleSeatRestore(var11)) {
                  try {
                     var11.tickAI();
                     var1.clearTickFailure(var11);
                  } catch (Throwable var6) {
                     var1.reportTickFailure(var11, var6);
                  }

                  RangedCrosshairDebugRenderer.draw(var11, var11.getBlackboard());
               }
            }
         }

         IsoPlayer var9 = NPCPossession.getOriginalPlayerAI() != null ? NPCPossession.getOriginalPlayer() : null;
         NPCEquipmentLightSystem.update(var1.getPhasedInNPCs(), var9);
         CursorReticleGuard.tick();
         CombatTestRunner.tick(getActivePlayer());
         CombatReplayRecorder.tick(getActivePlayer());
      }
   }

   private static IsoPlayer getActivePlayer() {
      try {
         if (IsoPlayer.players != null && IsoPlayer.players.length > 0) {
            return IsoPlayer.players[0];
         }
      } catch (Exception var1) {
      }

      return null;
   }

   public void npcfwSave() {
      if (NPCManager.getInstance().isSaveBlocked()) return;
      CombatTestRunner.stop("STOPPED", "SaveInterrupted");
      OmniCreator.save();
      if (!OmniRuntime.saveIfActive()) {
         if (!NPCManager.getInstance().trySave()) return;
         SafehouseManager.getInstance().save();
      }
   }

   public void npcfwPostSave() {
      NPCPossession.postSave();
   }

   public void npcfwLoad() {
      CombatTestRunner.stop("STOPPED", "WorldChanged");
      CombatReplayRecorder.stop();
      LLMConversationService.getInstance().resetPending();
      if (!OmniRuntime.load()) {
         SafehouseManager.getInstance().load();
         NPCManager.getInstance().load();
      }

      LeisureTemporaryItemManager.sweepLoadedState();
      PartyRestCoordinator.recoverAfterLoad();
      OmniCreator.load();
   }

   public KahluaTable npcfwStartCombatTest(Object var1, KahluaTable var2) {
      Object var3 = OmniCreator.jsonValue(var2);
      JSONObject var4 = CombatTestRunner.start(
         var1 instanceof IsoPlayer ? (IsoPlayer)var1 : null, var3 instanceof JSONObject ? (JSONObject)var3 : new JSONObject()
      );
      return (KahluaTable)OmniCreator.lua(var4);
   }

   public KahluaTable npcfwCombatTestState() {
      return (KahluaTable)OmniCreator.lua(CombatTestRunner.state());
   }

   public void npcfwStopCombatTest() {
      CombatTestRunner.stop("STOPPED", "Cancelled");
   }

   public boolean npcfwOpenCombatTestResults() {
      return CombatTestRunner.openResults();
   }

   public boolean npcfwStartCombatReplay(Object var1, Double var2, Double var3, Double var4, Double var5) {
      if (!(var1 instanceof IsoPlayer) || var2 == null || var3 == null || var4 == null || var5 == null) {
         return false;
      } else {
         return CombatTestRunner.active() ? false : CombatReplayRecorder.start((IsoPlayer)var1, var2, var3, var4, var5.intValue());
      }
   }

   public boolean npcfwStartPlayerCombatReplay(Object var1) {
      return !CombatTestRunner.active() && var1 instanceof IsoPlayer && CombatReplayRecorder.startSelf((IsoPlayer)var1);
   }

   public void npcfwStopCombatReplay() {
      CombatTestRunner.stop("STOPPED", "Cancelled");
      CombatReplayRecorder.stop();
   }

   public String npcfwCombatReplayState() {
      return CombatReplayRecorder.state();
   }

   public String npcfwCombatReplayPath() {
      return CombatReplayRecorder.path();
   }

   public String npcfwCombatReplayError() {
      return CombatReplayRecorder.error();
   }

   public boolean npcfwOpenCombatReplay(Boolean var1) {
      try {
         if (!Desktop.isDesktopSupported()) {
            return false;
         } else {
            if (Boolean.TRUE.equals(var1)) {
               Path var2 = Paths.get(ZomboidFileSystem.instance.getCacheDir(), "CombatReplays");
               Files.createDirectories(var2);
               Desktop.getDesktop().open(var2.toFile());
            } else {
               Path var5 = Paths.get(NPCBootstrap.class.getProtectionDomain().getCodeSource().getLocation().toURI());
               Path var3 = var5.getParent().resolve("common/combat-replay/index.html");
               if (!Files.isRegularFile(var3)) {
                  var3 = Paths.get("mod/common/combat-replay/index.html").toAbsolutePath();
               }

               if (!Files.isRegularFile(var3)) {
                  return false;
               }

               Desktop.getDesktop().browse(var3.toUri());
            }

            return true;
         }
      } catch (Exception var4) {
         return false;
      }
   }

   public KahluaTable npcfwGetNPCMapMarkers() {
      KahluaTable var1 = LuaManager.platform.newTable();
      int var2 = 1;

      for (NPCData var4 : NPCManager.getInstance().getAllNPCData()) {
         if (!var4.isDead) {
            KahluaTable var5 = LuaManager.platform.newTable();
            var5.rawset("npcId", var4.npcId);
            var5.rawset("displayName", var4.displayName);
            var5.rawset("assignment", NPCManager.assignmentNameFor(var4));
            var5.rawset("factionId", var4.factionId != null ? var4.factionId : "");
            var5.rawset("posX", (double)var4.posX);
            var5.rawset("posY", (double)var4.posY);
            var1.rawset(var2, var5);
            var2++;
         }
      }

      return var1;
   }

   public void npcfwShutdown() {
      try {
         CombatObservations.clear();
         OmniCreator.reset();
         OmniRuntime.reset();
         LLMConversationService.getInstance().resetPending();
         SpeechService.getInstance().shutdown();
         PartyCommandCoordinator.reset();
         PartyRestCoordinator.reset();
         NPCPossession.discardForNewSession();
         System.out.println("[NPCFW] Framework shut down.");
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwShutdown error: " + var2.getMessage());
      }
   }

   public boolean npcfwPossess(Object var1) {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         System.out.println("[NPCFW] Control switch blocked during sleep.");
         return false;
      } else {
         IsoNPC var2 = this.resolveNPCForControl(var1);
         return var2 != null && NPCManager.isActivePartyMember(var2) && NPCPossession.possess(var2);
      }
   }

   private SafehouseManager managementSafehouses() {
      OmniFactionEditor var1 = OmniFactionEditor.current();
      return var1 == null ? SafehouseManager.getInstance() : var1.safehouses;
   }

   private NPCData managementMember(String var1) {
      OmniFactionEditor var2 = OmniFactionEditor.current();
      return var2 == null ? NPCManager.getInstance().getNPCData(var1) : var2.member(var1);
   }

   public KahluaTable npcfwCreatorFactionUI(String var1, String var2, KahluaTable var3) {
      return OmniCreator.factionUI(this, var1, var2, var3);
   }

   public KahluaTable npcfwCreatorCommand(String var1, KahluaTable var2) {
      Object var3 = OmniCreator.jsonValue(var2);
      JSONObject var4 = var3 instanceof JSONObject ? (JSONObject)var3 : new JSONObject();
      return (KahluaTable)OmniCreator.lua(OmniCreator.command(var1, var4));
   }

   public KahluaTable npcfwCreatorNewNPC(SurvivorDesc var1, KahluaTable var2) {
      return (KahluaTable)OmniCreator.lua(OmniCreator.createNpc(var1, var2));
   }

   public Object npcfwCreatorPreview(String var1) {
      return OmniCreator.preview(var1);
   }

   public void npcfwCreatorSetPreview(UI3DModel var1, String var2) {
      IsoNPC var3 = OmniCreator.preview(var2);
      if (var3 != null) {
         try {
            OmniPreview.setCharacter(var1, var3);
         } catch (ReflectiveOperationException var5) {
            throw new IllegalStateException("Character preview could not be updated", var5);
         }
      }
   }

   public void npcfwLogAudioState() {
      IsoPlayer var1 = IsoPlayer.players[0];
      DebugLog.log(
         "[NPCFW] Audio state: paused="
            + GameSounds.soundIsPaused
            + " disabled="
            + Core.soundDisabled
            + " volume="
            + SoundManager.instance.getSoundVolume()
            + " listeners="
            + FMODManager.instance.getNumListeners()
            + " player="
            + (var1 == null ? "none" : var1.getClass().getSimpleName() + " local=" + var1.isLocalPlayer() + " deaf=" + var1.hasTrait(CharacterTrait.DEAF))
      );
   }

   public void npcfwCreatorTick() {
      OmniCreator.tick();
   }

   public KahluaTable npcfwCreatorImport(boolean var1, KahluaTable var2) {
      Object var3 = OmniCreator.jsonValue(var2);
      return (KahluaTable)OmniCreator.lua(OmniCreator.beginImports(var1, var3 instanceof JSONArray ? (JSONArray)var3 : new JSONArray()));
   }

   public void npcfwConfigureOmni(boolean var1, double var2, double var4, double var6) {
      OmniRuntime.configure(var1, var2, var4, var6);
   }

   public String npcfwImportOmniRoster(String var1) {
      return OmniRuntime.importRoster(var1);
   }

   public String npcfwOmniStatus() {
      return OmniRuntime.status();
   }

   public String npcfwValidateOmniRemote(String var1) {
      return OmniRuntime.validateRemote(var1);
   }

   public void npcfwUnpossess() {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         System.out.println("[NPCFW] Control switch blocked during sleep.");
      } else {
         NPCPossession.revert();
      }
   }

   public boolean npcfwIsPossessing() {
      return NPCPossession.isPossessing();
   }

   public boolean npcfwIsControlledCharacter(Object var1) {
      return var1 instanceof IsoPlayer && NPCPossession.getCursorControlledPlayer() == var1;
   }

   public Object npcfwGetOriginalPlayer() {
      return NPCPossession.getOriginalPlayer();
   }

   public void npcfwOrderOriginalFollow(Object var1) {
      try {
         PlayerAIController var2 = NPCPossession.getOriginalPlayerAI();
         if (var2 != null && var1 instanceof IsoMovingObject) {
            var2.setOrderFollow((IsoMovingObject)var1);
         }
      } catch (Exception var3) {
         System.out.println("[NPCFW] npcfwOrderOriginalFollow error: " + var3.getMessage());
      }
   }

   public void npcfwOrderOriginalGuard() {
      try {
         PlayerAIController var1 = NPCPossession.getOriginalPlayerAI();
         if (var1 != null) {
            var1.setOrderGuard();
         }
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwOrderOriginalGuard error: " + var2.getMessage());
      }
   }

   public void npcfwOrderOriginalStay() {
      try {
         PlayerAIController var1 = NPCPossession.getOriginalPlayerAI();
         if (var1 != null) {
            var1.setOrderStay();
         }
      } catch (Exception var2) {
         System.out.println("[NPCFW] npcfwOrderOriginalStay error: " + var2.getMessage());
      }
   }

   public boolean npcfwTransferControl(Object var1) {
      if (PartyRestCoordinator.isControlSwitchBlocked()) {
         System.out.println("[NPCFW] Control switch blocked during sleep.");
         return false;
      } else {
         IsoNPC var2 = this.resolveNPCForControl(var1);
         return var2 != null && NPCManager.isActivePartyMember(var2) && NPCPossession.transferControl(var2);
      }
   }

   private IsoPlayer activePartyLeader() {
      try {
         IsoPlayer var1 = NPCPossession.getCursorControlledPlayer();
         if (var1 != null) {
            return var1;
         }
      } catch (Exception var3) {
      }

      try {
         return IsoPlayer.getInstance();
      } catch (Exception var2) {
         return null;
      }
   }

   private Object resolvePartyLinkCharacter(Object var1) {
      if (var1 instanceof String) {
         IsoNPC var3 = this.resolvePartyNPC(var1);
         return var3 != null ? var3 : var1;
      } else if (var1 instanceof IsoNPC) {
         IsoNPC var2 = this.resolvePartyNPC(var1);
         return var2 != null ? var2 : var1;
      } else {
         return var1;
      }
   }

   private IsoNPC resolvePartyNPC(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            IsoNPC var2 = (IsoNPC)var1;
            String var3 = var2.getNPCId();
            if (var3 != null && !var3.isEmpty()) {
               IsoNPC var4 = NPCManager.getInstance().ensureAvailableForControl(var3);
               if (var4 != null) {
                  return var4;
               }
            }

            return var2;
         }

         if (var1 instanceof String) {
            return NPCManager.getInstance().ensureAvailableForControl((String)var1);
         }
      } catch (Exception var5) {
         System.out.println("[NPCFW] resolvePartyNPC failed: " + var5.getMessage());
      }

      return null;
   }

   private IsoNPC resolveNPCForControl(Object var1) {
      try {
         if (var1 instanceof IsoNPC) {
            IsoNPC var2 = (IsoNPC)var1;
            String var3 = var2.getNPCId();
            if (var3 != null && !var3.isEmpty()) {
               IsoNPC var4 = NPCManager.getInstance().ensureAvailableForControl(var3);
               if (var4 != null) {
                  return var4;
               }
            }

            NPCManager.getInstance().ensureWorldReady(var2);
            return var2;
         }

         if (var1 instanceof String) {
            return NPCManager.getInstance().ensureAvailableForControl((String)var1);
         }
      } catch (Exception var5) {
         System.out.println("[NPCFW] resolveNPCForControl failed: " + var5.getMessage());
      }

      return null;
   }

   public void npcfwApplyTraits(String var1, KahluaTable var2) {
      try {
         IsoNPC var3 = NPCManager.getInstance().getNPC(var1);
         if (var3 == null) {
            return;
         }

         ArrayList var4 = new ArrayList();
         if (var2 != null) {
            int var5 = 1;

            while (true) {
               Object var6 = var2.rawget(var5);
               if (var6 == null) {
                  break;
               }

               String var7 = var6.toString();
               CharacterTrait var8 = NPCTraitCompatibility.resolve(var7);
               if (var8 != null) {
                  var4.add(var8);
               } else {
                  System.out.println("[NPCFW] Trait '" + var7 + "' not found or ambiguous");
               }

               var5++;
            }
         }

         resetCharacterTraits(var3);
         var3.applyTraits(var4);
         var3.applyProfessionRecipes();
         var3.applyCharacterTraitsRecipes();
         dedupeKnownRecipes(var3);
         NPCTraitCompatibility.recordApplied(var3, var3.getNPCData(), var4);
      } catch (Exception var9) {
         System.out.println("[NPCFW] npcfwApplyTraits error: " + var9.getMessage());
         var9.printStackTrace();
      }
   }

   private static void resetCharacterTraits(IsoGameCharacter var0) {
      if (var0 != null && var0.getCharacterTraits() != null) {
         try {
            for (CharacterTrait var3 : new ArrayList<>(var0.getCharacterTraits().getKnownTraits())) {
               if (var3 != null) {
                  var0.getCharacterTraits().remove(var3);
               }
            }
         } catch (Exception var4) {
            System.out.println("[NPCFW] resetCharacterTraits failed: " + var4.getMessage());
         }
      }
   }

   private static void dedupeKnownRecipes(IsoGameCharacter var0) {
      if (var0 != null && var0.getKnownRecipes() != null) {
         try {
            LinkedHashSet var1 = new LinkedHashSet<>(var0.getKnownRecipes());
            var0.getKnownRecipes().clear();
            var0.getKnownRecipes().addAll(var1);
         } catch (Exception var2) {
            System.out.println("[NPCFW] dedupeKnownRecipes failed: " + var2.getMessage());
         }
      }
   }

   private static final class PartyInventoryApproach {
      private final IsoPlayer recipient;
      private final IsoMovingObject destination;
      private final IsoMovingObject previousTarget;
      private final String groupId;

      private PartyInventoryApproach(IsoPlayer var1, IsoMovingObject var2, IsoMovingObject var3) {
         this.recipient = var1;
         this.destination = var2;
         this.previousTarget = var3;
         this.groupId = PartyLinkManager.getGroupId(var1);
      }
   }

   private static final class PortraitEntry {
      long equipmentSignature = Long.MIN_VALUE;
      boolean dirty = true;
      BodyTexture pending;
      Texture ready;
   }

   private static final class PortraitVisual implements IHumanVisual {
      private final IsoGameCharacter character;

      PortraitVisual(IsoGameCharacter var1) {
         this.character = var1;
      }

      @Override
      public HumanVisual getHumanVisual() {
         return ((IHumanVisual)this.character).getHumanVisual();
      }

      @Override
      public void getItemVisuals(ItemVisuals var1) {
         this.character.getItemVisuals(var1);
      }

      @Override
      public boolean isFemale() {
         return this.character.isFemale();
      }

      @Override
      public boolean isZombie() {
         return false;
      }

      @Override
      public boolean isSkeleton() {
         return false;
      }
   }

   private static final class VanillaReticleData {
      float chance;
      float aimPenalty;
      boolean hasTarget;
      int targetId = -1;
      boolean targetHittable;
      boolean available;
      long updatedAt;
      HandWeapon weapon;

      NPCBootstrap.VanillaReticleData copy() {
         NPCBootstrap.VanillaReticleData var1 = new NPCBootstrap.VanillaReticleData();
         var1.chance = this.chance;
         var1.aimPenalty = this.aimPenalty;
         var1.hasTarget = this.hasTarget;
         var1.targetId = this.targetId;
         var1.targetHittable = this.targetHittable;
         var1.available = this.available;
         var1.updatedAt = this.updatedAt;
         var1.weapon = this.weapon;
         return var1;
      }

      static NPCBootstrap.VanillaReticleData unavailable() {
         NPCBootstrap.VanillaReticleData var0 = new NPCBootstrap.VanillaReticleData();
         var0.chance = 0.0F;
         var0.aimPenalty = 100.0F;
         var0.hasTarget = false;
         var0.available = false;
         return var0;
      }
   }
}
