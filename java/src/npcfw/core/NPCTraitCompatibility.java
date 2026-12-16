package npcfw.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.data.NPCData;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.JavaFunction;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.LuaClosure;
import se.krka.kahlua.vm.UpValue;
import zombie.Lua.Event;
import zombie.Lua.LuaEventManager;
import zombie.Lua.LuaManager;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.scripting.objects.CharacterTrait;
import zombie.scripting.objects.Registries;
import zombie.scripting.objects.ResourceLocation;

public final class NPCTraitCompatibility {
   private static final String MORE_TRAITS_NAMESPACE = "ToadTraits:";
   private static final ResourceLocation MORE_TRAITS_FAST = ResourceLocation.of("ToadTraits:fast");
   private static final ResourceLocation MORE_TRAITS_GIMP = ResourceLocation.of("ToadTraits:gimp");
   private static final String[] MORE_TRAITS_PERIODIC_EVENTS = new String[]{"EveryOneMinute", "EveryTenMinutes", "EveryHours"};
   private static KahluaTable hookEnvironment;
   private static final ArrayList<LuaClosure> updateCallbacks = new ArrayList<>();
   private static final ArrayList<LuaClosure> moveCallbacks = new ArrayList<>();
   private static final ArrayList<LuaClosure> weaponHitCallbacks = new ArrayList<>();
   private static final ArrayList<LuaClosure> zombieDeadCallbacks = new ArrayList<>();
   private static final HashMap<String, ArrayList<LuaClosure>> periodicCallbacks = new HashMap<>();
   private static final Map<IsoPlayer, Double> moreTraitsTicks = new WeakHashMap<>();
   private static final Set<String> loggedCallbackErrors = new HashSet<>();
   private static LuaClosure createPlayerCallback;
   private static LuaClosure newGameCallback;
   private static final ArrayList<LuaClosure> somewhatClientCallbacks = new ArrayList<>();
   private static final ArrayList<LuaClosure> somewhatServerCallbacks = new ArrayList<>();
   private static final ArrayList<LuaClosure> somewhatStateCallbacks = new ArrayList<>();
   private static final Map<IsoPlayer, Long> somewhatClientTicks = new WeakHashMap<>();
   private static final Map<IsoPlayer, Long> somewhatServerTicks = new WeakHashMap<>();
   private static final Map<IsoPlayer, Boolean> somewhatRestlessSleep = new WeakHashMap<>();
   private static LuaClosure somewhatClientSelector;
   private static LuaClosure somewhatServerSelector;
   private static LuaClosure somewhatInjuredCallback;
   private static int somewhatClientBase = Integer.MIN_VALUE;
   private static int somewhatServerBase = Integer.MIN_VALUE;
   private static boolean somewhatInstallAttempted;
   private static final ThreadLocal<IsoPlayer> scopedPlayer = new ThreadLocal<>();
   private static final JavaFunction scopedGetPlayer = (var0, var1) -> {
      IsoPlayer var2 = scopedPlayer.get();
      return var2 == null ? var0.pushNil() : var0.push(var2);
   };
   private static final JavaFunction scopedGetOnlinePlayers = (var0, var1) -> {
      ArrayList var2 = new ArrayList(1);
      IsoPlayer var3 = scopedPlayer.get();
      if (var3 != null) {
         var2.add(var3);
      }

      return var0.push(var2);
   };
   private static final JavaFunction scopedGetPlayers = (var0, var1) -> {
      KahluaTable var2 = LuaManager.platform.newTable();
      IsoPlayer var3 = scopedPlayer.get();
      if (var3 != null) {
         var2.rawset(1.0, var3);
      }

      return var0.push(var2);
   };

   private NPCTraitCompatibility() {
   }

   public static CharacterTrait resolve(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.trim();
         if (var1.isEmpty()) {
            return null;
         } else {
            try {
               CharacterTrait var2 = CharacterTrait.get(ResourceLocation.of(var1));
               if (var2 != null) {
                  return var2;
               }
            } catch (Exception var7) {
            }

            CharacterTrait var9 = null;

            try {
               for (CharacterTrait var4 : Registries.CHARACTER_TRAIT.values()) {
                  if (var4 != null) {
                     String var5 = registryId(var4);
                     String var6 = var4.getName();
                     if (var5 != null && var1.equalsIgnoreCase(var5) || var1.equalsIgnoreCase(var6)) {
                        if (var9 != null && var9 != var4) {
                           return null;
                        }

                        var9 = var4;
                     }
                  }
               }
            } catch (Exception var8) {
            }

            return var9;
         }
      }
   }

   public static void capture(IsoGameCharacter var0, NPCData var1) {
      if (var0 != null && var1 != null && var0.getCharacterTraits() != null) {
         LinkedHashSet<String> var2 = new LinkedHashSet();

         for (CharacterTrait var4 : var0.getCharacterTraits().getKnownTraits()) {
            String var5 = registryId(var4);
            if (var5 != null) {
               var2.add(var5);
            }
         }

         if (var1.traitIds != null) {
            for (String var6 : var1.traitIds) {
               if (var6 != null && !var6.isEmpty() && resolve(var6) == null) {
                  var2.add(var6);
               }
            }
         }

         var1.traitIds = var2.toArray(new String[0]);
      }
   }

   public static void recordApplied(IsoGameCharacter var0, NPCData var1, List<CharacterTrait> var2) {
      if (var1 != null) {
         LinkedHashSet<String> var3 = new LinkedHashSet();
         if (var2 != null) {
            for (CharacterTrait var5 : var2) {
               String var6 = registryId(var5);
               if (var6 != null) {
                  var3.add(var6);
               }
            }
         }

         var1.traitIds = var3.toArray(new String[0]);
         notifyTraitsReady(var0, true);
      }
   }

   public static void restore(IsoGameCharacter var0, NPCData var1) {
      if (var0 != null && var1 != null && var1.traitIds != null && var0.getCharacterTraits() != null) {
         clear(var0);
         ArrayList var2 = new ArrayList();

         for (String var6 : var1.traitIds) {
            CharacterTrait var7 = resolve(var6);
            if (var7 != null) {
               var0.getCharacterTraits().add(var7);
            } else if (var6 != null && !var6.isEmpty()) {
               var2.add(var6);
            }
         }

         try {
            var0.applyProfessionRecipes();
            var0.applyCharacterTraitsRecipes();
            dedupeKnownRecipes(var0);
         } catch (Exception var8) {
            DebugLog.log("[NPCFW] Trait recipe restore failed for " + var1.npcId + ": " + var8.getMessage());
         }

         if (!var2.isEmpty()) {
            DebugLog.log("[NPCFW] Preserved unavailable traits for " + var1.npcId + ": " + String.join(", ", var2));
         }

         notifyTraitsReady(var0, false);
      }
   }

   public static boolean needsPlayerMoveEvent(IsoGameCharacter var0) {
      if (var0 == null) {
         return false;
      } else {
         CharacterTrait var1 = CharacterTrait.get(MORE_TRAITS_FAST);
         CharacterTrait var2 = CharacterTrait.get(MORE_TRAITS_GIMP);
         return var1 != null && var0.hasTrait(var1) || var2 != null && var0.hasTrait(var2);
      }
   }

   private static String registryId(CharacterTrait var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            ResourceLocation var1 = Registries.CHARACTER_TRAIT.getLocation(var0);
            return var1 != null ? var1.toString() : null;
         } catch (Throwable var2) {
            return null;
         }
      }
   }

   public static boolean hasNamespace(IsoGameCharacter var0, String var1) {
      if (var0 != null && var1 != null && !var1.isEmpty() && var0.getCharacterTraits() != null) {
         try {
            for (CharacterTrait var3 : var0.getCharacterTraits().getKnownTraits()) {
               String var4 = registryId(var3);
               if (var4 != null && var4.regionMatches(true, 0, var1, 0, var1.length())) {
                  return true;
               }
            }
         } catch (Throwable var5) {
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean installMoreTraitsHooks() {
      if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
         if (hookEnvironment != LuaManager.env) {
            clearHookState();
            hookEnvironment = LuaManager.env;
         }

         detachCallbacks("OnPlayerUpdate", updateCallbacks, true, true);
         captureCallbacks("OnPlayerMove", moveCallbacks, true, false);
         detachCallbacks("OnWeaponHitCharacter", weaponHitCallbacks, false, true);
         detachCallbacks("OnZombieDead", zombieDeadCallbacks, false, true);

         for (String var3 : MORE_TRAITS_PERIODIC_EVENTS) {
            ArrayList var4 = periodicCallbacks.computeIfAbsent(var3, var0 -> new ArrayList<>());
            detachCallbacks(var3, var4, true, true);
         }

         if (createPlayerCallback == null) {
            createPlayerCallback = findCallback("OnCreatePlayer", true);
         }

         if (newGameCallback == null) {
            newGameCallback = findCallback("OnNewGame", true);
         }

         IsoPlayer var5 = IsoPlayer.getInstance();
         if (var5 != null && !moreTraitsTicks.containsKey(var5)) {
            moreTraitsTicks.put(var5, globalTick(LuaManager.env));
         }

         return !updateCallbacks.isEmpty()
            || !moveCallbacks.isEmpty()
            || hasPeriodicCallbacks()
            || !weaponHitCallbacks.isEmpty()
            || !zombieDeadCallbacks.isEmpty();
      } else {
         return false;
      }
   }

   public static boolean runMoreTraitsPlayerUpdate(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         if (updateCallbacks.isEmpty()) {
            installMoreTraitsHooks();
         }

         for (LuaClosure var2 : updateCallbacks) {
            if (!isDynamicMoreTraitsSource(var2) || !dynamicInitializationComplete(var0)) {
               invokeScoped("OnPlayerUpdate", var2, var0, var0);
            }
         }

         return !updateCallbacks.isEmpty();
      }
   }

   public static void runMoreTraitsPlayerMove(IsoPlayer var0) {
      if (var0 != null && !moveCallbacks.isEmpty()) {
         for (LuaClosure var2 : moveCallbacks) {
            invokeScoped("OnPlayerMove", var2, var0, var0);
         }
      }
   }

   public static void runMoreTraitsPeriodic(String var0) {
      if (isPeriodicEvent(var0)) {
         ArrayList<LuaClosure> var1 = periodicCallbacks.get(var0);
         if (var1 != null && !var1.isEmpty()) {
            for (IsoPlayer var3 : livePlayers()) {
               for (LuaClosure var5 : var1) {
                  invokeScoped(var0, var5, var3);
               }
            }
         }
      }
   }

   public static boolean initializeMoreTraitsCharacter(IsoPlayer var0, boolean var1) {
      if (var0 == null) {
         return false;
      } else {
         installMoreTraitsHooks();
         boolean var2 = false;
         if (createPlayerCallback != null) {
            invokeScoped("OnCreatePlayer", createPlayerCallback, var0, -1.0, var0);
            var2 = true;
         }

         if (var1 && newGameCallback != null) {
            invokeScoped("OnNewGame", newGameCallback, var0, var0);
            var2 = true;
         }

         return var2;
      }
   }

   public static void runMoreTraitsWeaponHit(IsoPlayer var0, Object var1, Object var2, double var3) {
      if (var0 != null) {
         for (LuaClosure var6 : weaponHitCallbacks) {
            invokeScoped("OnWeaponHitCharacter", var6, var0, var0, var1, var2, var3);
         }
      }
   }

   public static void runMoreTraitsZombieDead(Object var0) {
      if (var0 instanceof IsoGameCharacter) {
         IsoGameCharacter var1 = ((IsoGameCharacter)var0).getAttackedBy();
         if (var1 instanceof IsoPlayer) {
            IsoPlayer var2 = (IsoPlayer)var1;

            for (LuaClosure var4 : zombieDeadCallbacks) {
               invokeScoped("OnZombieDead", var4, var2, var0);
            }
         }
      }
   }

   public static boolean installSomewhatTraitsHooks() {
      if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
         if (hookEnvironment != LuaManager.env) {
            clearHookState();
            hookEnvironment = LuaManager.env;
         }

         somewhatInstallAttempted = true;
         Event var0 = event("OnPlayerUpdate");
         if (var0 != null) {
            Iterator var1 = var0.callbacks.iterator();

            while (var1.hasNext()) {
               LuaClosure var2 = (LuaClosure)var1.next();
               if (isSomewhatClientSource(var2)) {
                  if (somewhatClientSelector == null && var2.prototype.numParams == 1 && var2.prototype.numUpvalues == 6) {
                     somewhatClientSelector = var2;
                     somewhatClientBase = minimumUpValueIndex(var2) - 2;
                  } else {
                     addIdentity(somewhatClientCallbacks, var2);
                  }

                  var1.remove();
               }
            }
         }

         Event var4 = event("OnTick");
         if (var4 != null) {
            for (LuaClosure var3 : var4.callbacks) {
               if (isSomewhatServerSource(var3)) {
                  if (var3.prototype.numParams != 0 || var3.prototype.numUpvalues != 13) {
                     addIdentity(somewhatServerCallbacks, var3);
                  } else if (somewhatServerSelector == null) {
                     somewhatServerSelector = var3;
                     somewhatServerBase = minimumUpValueIndex(var3) - 1;
                  }
               }
            }
         }

         detachSomewhatCallbacks("OnAIStateChange", somewhatStateCallbacks);
         if (somewhatInjuredCallback == null) {
            somewhatInjuredCallback = findSomewhatCallback("OnNewGame", false, "SWInjured");
         }

         return !somewhatClientCallbacks.isEmpty() && somewhatClientBase != Integer.MIN_VALUE
            || !somewhatServerCallbacks.isEmpty() && somewhatServerBase != Integer.MIN_VALUE
            || !somewhatStateCallbacks.isEmpty()
            || somewhatInjuredCallback != null;
      } else {
         return false;
      }
   }

   public static boolean runSomewhatTraitsUpdate(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         if (!somewhatInstallAttempted || hookEnvironment != LuaManager.env) {
            installSomewhatTraitsHooks();
         }

         long var1 = System.currentTimeMillis();
         boolean var3 = runSomewhatClientUpdate(var0, var1);
         if (var0 instanceof IsoNPC) {
            var3 |= runSomewhatServerUpdate(var0, var1);
         }

         return var3;
      }
   }

   public static void runSomewhatTraitsStateChange(Object var0, Object var1, Object var2) {
      if (var0 instanceof IsoPlayer) {
         IsoPlayer var3 = (IsoPlayer)var0;

         for (LuaClosure var5 : somewhatStateCallbacks) {
            invokeScoped("OnAIStateChange", var5, var3, var3, var1, var2);
         }
      }
   }

   public static boolean initializeSomewhatTraitsCharacter(IsoPlayer var0, boolean var1) {
      if (var0 == null) {
         return false;
      } else {
         installSomewhatTraitsHooks();
         if (var1 && somewhatInjuredCallback != null) {
            invokeScoped("OnNewGame", somewhatInjuredCallback, var0, var0);
            return true;
         } else {
            return false;
         }
      }
   }

   public static void resetCharacterTicks() {
      moreTraitsTicks.clear();
      somewhatClientTicks.clear();
      somewhatServerTicks.clear();
      somewhatRestlessSleep.clear();
   }

   private static void clearHookState() {
      updateCallbacks.clear();
      moveCallbacks.clear();
      weaponHitCallbacks.clear();
      zombieDeadCallbacks.clear();
      periodicCallbacks.clear();
      moreTraitsTicks.clear();
      somewhatClientCallbacks.clear();
      somewhatServerCallbacks.clear();
      somewhatStateCallbacks.clear();
      somewhatClientTicks.clear();
      somewhatServerTicks.clear();
      somewhatRestlessSleep.clear();
      loggedCallbackErrors.clear();
      createPlayerCallback = null;
      newGameCallback = null;
      somewhatClientSelector = null;
      somewhatServerSelector = null;
      somewhatInjuredCallback = null;
      somewhatClientBase = Integer.MIN_VALUE;
      somewhatServerBase = Integer.MIN_VALUE;
      somewhatInstallAttempted = false;
   }

   private static void detachCallbacks(String var0, ArrayList<LuaClosure> var1, boolean var2, boolean var3) {
      Event var4 = event(var0);
      if (var4 != null) {
         Iterator var5 = var4.callbacks.iterator();

         while (var5.hasNext()) {
            LuaClosure var6 = (LuaClosure)var5.next();
            if (var2 && isBaseMoreTraitsSource(var6) || var3 && isDynamicMoreTraitsSource(var6)) {
               addIdentity(var1, var6);
               var5.remove();
            }
         }
      }
   }

   private static void captureCallbacks(String var0, ArrayList<LuaClosure> var1, boolean var2, boolean var3) {
      Event var4 = event(var0);
      if (var4 != null) {
         for (LuaClosure var6 : var4.callbacks) {
            if (var2 && isBaseMoreTraitsSource(var6) || var3 && isDynamicMoreTraitsSource(var6)) {
               addIdentity(var1, var6);
            }
         }
      }
   }

   private static LuaClosure findCallback(String var0, boolean var1) {
      Event var2 = event(var0);
      if (var2 == null) {
         return null;
      } else {
         for (LuaClosure var4 : var2.callbacks) {
            if (isBaseMoreTraitsSource(var4) || !var1 && isDynamicMoreTraitsSource(var4)) {
               return var4;
            }
         }

         return null;
      }
   }

   private static Event event(String var0) {
      try {
         ArrayList var1 = new ArrayList();
         HashMap var2 = new HashMap();
         LuaEventManager.getEvents(var1, var2);
         return (Event)var2.get(var0);
      } catch (Throwable var3) {
         return null;
      }
   }

   private static void addIdentity(ArrayList<LuaClosure> var0, LuaClosure var1) {
      if (var1 != null) {
         for (LuaClosure var3 : var0) {
            if (var3 == var1) {
               return;
            }
         }

         var0.add(var1);
      }
   }

   private static boolean isBaseMoreTraitsSource(LuaClosure var0) {
      return "moretraits.lua".equals(sourceLeaf(var0));
   }

   private static boolean isDynamicMoreTraitsSource(LuaClosure var0) {
      String var1 = sourceLeaf(var0);
      return "moretraits-dynamic.lua".equals(var1) || "moretraitsdcc.lua".equals(var1) || "moretraitsdynamicserver.lua".equals(var1);
   }

   private static boolean isSomewhatClientSource(LuaClosure var0) {
      return "swtraitscore_client.lua".equals(sourceLeaf(var0));
   }

   private static boolean isSomewhatServerSource(LuaClosure var0) {
      return "swtraitscore_server.lua".equals(sourceLeaf(var0));
   }

   private static boolean isSomewhatSource(LuaClosure var0) {
      return isSomewhatClientSource(var0) || isSomewhatServerSource(var0);
   }

   private static void detachSomewhatCallbacks(String var0, ArrayList<LuaClosure> var1) {
      Event var2 = event(var0);
      if (var2 != null) {
         Iterator var3 = var2.callbacks.iterator();

         while (var3.hasNext()) {
            LuaClosure var4 = (LuaClosure)var3.next();
            if (isSomewhatSource(var4)) {
               addIdentity(var1, var4);
               var3.remove();
            }
         }
      }
   }

   private static LuaClosure findSomewhatCallback(String var0, boolean var1, String var2) {
      Event var3 = event(var0);
      if (var3 == null) {
         return null;
      } else {
         for (LuaClosure var5 : var3.callbacks) {
            if ((var1 ? isSomewhatClientSource(var5) : isSomewhatServerSource(var5)) && var5.prototype != null && var2.equals(var5.prototype.name)) {
               return var5;
            }
         }

         return null;
      }
   }

   private static int minimumUpValueIndex(LuaClosure var0) {
      int var1 = Integer.MAX_VALUE;
      if (var0 != null && var0.upvalues != null) {
         for (UpValue var5 : var0.upvalues) {
            if (var5 != null) {
               var1 = Math.min(var1, var5.getIndex());
            }
         }
      }

      return var1;
   }

   private static boolean runSomewhatClientUpdate(IsoPlayer var0, long var1) {
      if (somewhatClientSelector != null && !somewhatClientCallbacks.isEmpty() && cadenceElapsed(somewhatClientTicks, var0, var1)) {
         IdentityHashMap var3 = new IdentityHashMap();

         boolean var9;
         try {
            setUpValue(somewhatClientSelector, somewhatClientBase + 2, var0.isOutside(), var3);
            setUpValue(somewhatClientSelector, somewhatClientBase + 3, var0.isRunning(), var3);
            setUpValue(somewhatClientSelector, somewhatClientBase + 4, var0.isSprinting(), var3);
            setUpValue(somewhatClientSelector, somewhatClientBase + 5, Boolean.TRUE, var3);

            for (LuaClosure var5 : somewhatClientCallbacks) {
               if (!(var0 instanceof IsoNPC) || ((IsoNPC)var0).isPossessed() || !"SWFlatEarther".equals(var5.prototype.name)) {
                  invokeScoped("OnPlayerUpdate", var5, var0, var0);
               }
            }

            var9 = true;
         } finally {
            restoreUpValues(var3);
         }

         return var9;
      } else {
         return false;
      }
   }

   private static boolean runSomewhatServerUpdate(IsoPlayer var0, long var1) {
      if (somewhatServerSelector != null && !somewhatServerCallbacks.isEmpty() && cadenceElapsed(somewhatServerTicks, var0, var1)) {
         IdentityHashMap var3 = new IdentityHashMap();
         UpValue var4 = findSomewhatServerUpValue(somewhatServerBase + 7);

         boolean var10;
         try {
            setSomewhatServerUpValue(somewhatServerBase + 16, var0, var3);
            setSomewhatServerUpValue(somewhatServerBase + 6, var0.isAsleep(), var3);
            setSomewhatServerUpValue(somewhatServerBase + 7, somewhatRestlessSleep.getOrDefault(var0, Boolean.FALSE), var3);
            setSomewhatServerUpValue(somewhatServerBase + 8, var0.isOutside(), var3);
            setSomewhatServerUpValue(somewhatServerBase + 9, var0.isRunning(), var3);
            setSomewhatServerUpValue(somewhatServerBase + 10, var0.isSprinting(), var3);

            for (LuaClosure var6 : somewhatServerCallbacks) {
               invokeScoped("OnTick", var6, var0);
            }

            if (var4 != null) {
               somewhatRestlessSleep.put(var0, Boolean.TRUE.equals(var4.getValue()));
            }

            var10 = true;
         } finally {
            restoreUpValues(var3);
         }

         return var10;
      } else {
         return false;
      }
   }

   private static boolean cadenceElapsed(Map<IsoPlayer, Long> var0, IsoPlayer var1, long var2) {
      Long var4 = var0.putIfAbsent(var1, var2);
      if (var4 != null && var2 - var4 >= 5000L) {
         var0.put(var1, var2);
         return true;
      } else {
         return false;
      }
   }

   private static void setSomewhatServerUpValue(int var0, Object var1, IdentityHashMap<UpValue, Object> var2) {
      UpValue var3 = findSomewhatServerUpValue(var0);
      if (var3 != null) {
         setUpValue(var3, var1, var2);
      }
   }

   private static UpValue findSomewhatServerUpValue(int var0) {
      UpValue var1 = findUpValue(somewhatServerSelector, var0);
      if (var1 != null) {
         return var1;
      } else {
         for (LuaClosure var3 : somewhatServerCallbacks) {
            var1 = findUpValue(var3, var0);
            if (var1 != null) {
               return var1;
            }
         }

         return null;
      }
   }

   private static void setUpValue(LuaClosure var0, int var1, Object var2, IdentityHashMap<UpValue, Object> var3) {
      UpValue var4 = findUpValue(var0, var1);
      if (var4 != null) {
         setUpValue(var4, var2, var3);
      }
   }

   private static void setUpValue(UpValue var0, Object var1, IdentityHashMap<UpValue, Object> var2) {
      var2.putIfAbsent(var0, var0.getValue());
      var0.setValue(var1);
   }

   private static UpValue findUpValue(LuaClosure var0, int var1) {
      if (var0 != null && var0.upvalues != null) {
         for (UpValue var5 : var0.upvalues) {
            if (var5 != null && var5.getIndex() == var1) {
               return var5;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static void restoreUpValues(IdentityHashMap<UpValue, Object> var0) {
      for (Entry var2 : var0.entrySet()) {
         ((UpValue)var2.getKey()).setValue(var2.getValue());
      }
   }

   private static String sourceLeaf(LuaClosure var0) {
      if (var0 != null && var0.prototype != null) {
         String var1 = var0.prototype.origin.filename();
         if (var1 == null || var1.isEmpty()) {
            var1 = var0.prototype.origin.file();
         }

         if (var1 == null || var1.isEmpty()) {
            var1 = var0.prototype.name;
         }

         if (var1 == null) {
            return "";
         } else {
            var1 = var1.replace('\\', '/');
            int var2 = var1.lastIndexOf(47);
            if (var2 >= 0) {
               var1 = var1.substring(var2 + 1);
            }

            return var1.toLowerCase(Locale.ROOT).replace(" ", "");
         }
      } else {
         return "";
      }
   }

   private static boolean isPeriodicEvent(String var0) {
      if (var0 == null) {
         return false;
      } else {
         for (String var4 : MORE_TRAITS_PERIODIC_EVENTS) {
            if (var4.equals(var0)) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean hasPeriodicCallbacks() {
      for (ArrayList var1 : periodicCallbacks.values()) {
         if (!var1.isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private static boolean dynamicInitializationComplete(IsoPlayer var0) {
      try {
         Object var1 = var0.getModData().rawget("MoreTraitsDynamic");
         if (!(var1 instanceof KahluaTable)) {
            return false;
         } else {
            Object var2 = ((KahluaTable)var1).rawget("InitDelay");
            return var2 instanceof Number && ((Number)var2).doubleValue() < 0.0;
         }
      } catch (Throwable var3) {
         return false;
      }
   }

   private static Set<IsoPlayer> livePlayers() {
      Set var0 = Collections.newSetFromMap(new IdentityHashMap());

      try {
         IsoPlayer var1 = IsoPlayer.getInstance();
         if (var1 != null) {
            var0.add(var1);
         }
      } catch (Throwable var5) {
      }

      try {
         if (IsoPlayer.players != null) {
            for (IsoPlayer var4 : IsoPlayer.players) {
               if (var4 != null) {
                  var0.add(var4);
               }
            }
         }
      } catch (Throwable var6) {
      }

      for (IsoNPC var9 : NPCManager.getInstance().getPhasedInNPCs()) {
         if (var9 != null && !var9.isDead()) {
            var0.add(var9);
         }
      }

      return var0;
   }

   private static void invokeScoped(String var0, LuaClosure var1, IsoPlayer var2, Object... var3) {
      if (var1 != null && var2 != null && LuaManager.thread != null && LuaManager.caller != null) {
         KahluaTable var4 = var1.env != null ? var1.env : LuaManager.env;
         if (var4 != null) {
            Object var5 = var4.rawget("getPlayer");
            Object var6 = var4.rawget("getOnlinePlayers");
            Object var7 = var4.rawget("getPlayers");
            Object var8 = var4.rawget("internalTick");
            double var9 = moreTraitsTicks.getOrDefault(var2, 0.0);
            IsoPlayer var11 = scopedPlayer.get();
            scopedPlayer.set(var2);

            try {
               var4.rawset("getPlayer", scopedGetPlayer);
               if ("moretraitsdcc.lua".equals(sourceLeaf(var1))) {
                  var4.rawset("getOnlinePlayers", scopedGetOnlinePlayers);
               } else if ("moretraitsdynamicserver.lua".equals(sourceLeaf(var1))) {
                  var4.rawset("getPlayers", scopedGetPlayers);
               }

               var4.rawset("internalTick", var9);
               LuaReturn var12 = LuaManager.caller.protectedCall(LuaManager.thread, var1, var3);
               if (isBaseMoreTraitsSource(var1) && "OnPlayerUpdate".equals(var0)) {
                  moreTraitsTicks.put(var2, globalTick(var4));
               }

               if (!var12.isSuccess()) {
                  logCallbackErrorOnce(var0, var1, var12.getErrorString());
               }
            } catch (Throwable var16) {
               logCallbackErrorOnce(var0, var1, var16.getMessage());
            } finally {
               var4.rawset("internalTick", var8);
               var4.rawset("getPlayers", var7);
               var4.rawset("getOnlinePlayers", var6);
               var4.rawset("getPlayer", var5);
               if (var11 == null) {
                  scopedPlayer.remove();
               } else {
                  scopedPlayer.set(var11);
               }
            }
         }
      }
   }

   private static double globalTick(KahluaTable var0) {
      if (var0 == null) {
         return 0.0;
      } else {
         Object var1 = var0.rawget("internalTick");
         return var1 instanceof Number ? ((Number)var1).doubleValue() : 0.0;
      }
   }

   private static void logCallbackErrorOnce(String var0, LuaClosure var1, String var2) {
      String var3 = var0 + "|" + sourceLeaf(var1) + "|" + var2;
      if (loggedCallbackErrors.add(var3)) {
         String var4 = isSomewhatSource(var1) ? "Somewhat Traits " : "More Traits ";
         DebugLog.log("[NPCFW] " + var4 + var0 + " compatibility callback failed: " + var2);
      }
   }

   private static void clear(IsoGameCharacter var0) {
      try {
         for (CharacterTrait var3 : new ArrayList<>(var0.getCharacterTraits().getKnownTraits())) {
            if (var3 != null) {
               var0.getCharacterTraits().remove(var3);
            }
         }
      } catch (Exception var4) {
         DebugLog.log("[NPCFW] Trait reset failed: " + var4.getMessage());
      }
   }

   private static void dedupeKnownRecipes(IsoGameCharacter var0) {
      if (var0.getKnownRecipes() != null) {
         LinkedHashSet var1 = new LinkedHashSet<>(var0.getKnownRecipes());
         var0.getKnownRecipes().clear();
         var0.getKnownRecipes().addAll(var1);
      }
   }

   public static void notifyTraitsReady(IsoGameCharacter var0) {
      notifyTraitsReady(var0, false);
   }

   public static void notifyTraitsReady(IsoGameCharacter var0, boolean var1) {
      if (var0 != null) {
         try {
            LuaEventManager.triggerEvent("OnNPCTraitsApplied", var0, var1);
         } catch (Throwable var3) {
            DebugLog.log("[NPCFW] Trait compatibility hook failed: " + var3.getMessage());
         }
      }
   }
}
