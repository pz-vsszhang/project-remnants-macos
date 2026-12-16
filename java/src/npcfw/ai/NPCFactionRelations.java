package npcfw.ai;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import npcfw.core.IsoNPC;
import npcfw.core.NPCPossession;
import npcfw.data.NPCData;
import npcfw.omni.OmniRuntime;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoMovingObject;

public final class NPCFactionRelations {
   public static final String PLAYER_FACTION = "PLAYER";
   public static final String NEUTRAL_FACTION = "NEUTRAL";
   public static final String HOSTILE_TEST_FACTION = "HOSTILE_TEST";
   private static final Map<String, NPCFactionRelations.Relation> RELATIONS = new ConcurrentHashMap<>();
   private static final Map<IsoPlayer, Map<IsoPlayer, Long>> ATTACKERS = new WeakHashMap<>();

   private NPCFactionRelations() {
   }

   public static String normalizeFactionId(String var0) {
      return var0 != null && !var0.trim().isEmpty() ? var0.trim().toUpperCase(Locale.ROOT) : null;
   }

   public static String factionIdFor(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)var0;
         NPCData var2 = var1.getNPCData();
         String var3 = var2 != null ? normalizeFactionId(var2.factionId) : null;
         if (var3 != null) {
            return var3;
         } else {
            NPCClassification var4 = var1.getClassification();
            return var4 != NPCClassification.COMPANION && var4 != NPCClassification.FACTION ? "NEUTRAL" : "PLAYER";
         }
      } else {
         return "PLAYER";
      }
   }

   public static NPCFactionRelations.Relation relationBetween(IsoPlayer var0, IsoPlayer var1) {
      return var0 != null && var1 != null ? relationBetween(factionIdFor(var0), factionIdFor(var1)) : NPCFactionRelations.Relation.NEUTRAL;
   }

   public static NPCFactionRelations.Relation relationBetween(String var0, String var1) {
      String var2 = normalizedOrNeutral(var0);
      String var3 = normalizedOrNeutral(var1);
      if (var2.equals(var3)) {
         return NPCFactionRelations.Relation.FRIENDLY;
      } else {
         NPCFactionRelations.Relation var4 = RELATIONS.get(key(var2, var3));
         return var4 != null ? var4 : NPCFactionRelations.Relation.NEUTRAL;
      }
   }

   public static boolean isHostile(IsoPlayer var0, IsoPlayer var1) {
      return relationBetween(var0, var1) == NPCFactionRelations.Relation.HOSTILE || personallyHostile(var0, var1) || personallyHostile(var1, var0);
   }

   public static boolean allowsPlayerPassage(IsoMovingObject var0, IsoMovingObject var1) {
      if (var0 instanceof IsoPlayer && var1 instanceof IsoPlayer && var0 != var1) {
         IsoPlayer var2 = (IsoPlayer)var0;
         IsoPlayer var3 = (IsoPlayer)var1;
         return !var2.isDead() && !var3.isDead() && !isHostile(var2, var3) && relationBetween(var2, var3) == NPCFactionRelations.Relation.FRIENDLY
            ? controlledPlayer(var2) && autonomousCompanion(var3) || controlledPlayer(var3) && autonomousCompanion(var2)
            : false;
      } else {
         return false;
      }
   }

   private static boolean controlledPlayer(IsoPlayer var0) {
      if (NPCPossession.isAIControlledOriginal(var0) || var0.isNpc()) {
         return false;
      } else if (NPCPossession.isCursorControlledCharacter(var0)) {
         return true;
      } else {
         if (IsoPlayer.players != null) {
            for (IsoPlayer var4 : IsoPlayer.players) {
               if (var4 == var0) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   private static boolean autonomousCompanion(IsoPlayer var0) {
      return !controlledPlayer(var0) && (var0 instanceof IsoNPC && !((IsoNPC)var0).isPossessed() || NPCPossession.isAIControlledOriginal(var0));
   }

   public static synchronized void recordAttack(IsoPlayer var0, IsoPlayer var1) {
      if (var0 != null && var1 != null && var0 != var1 && relationBetween(var0, var1) == NPCFactionRelations.Relation.NEUTRAL) {
         long var2 = System.currentTimeMillis();
         var var4 = ATTACKERS.computeIfAbsent(var0, var0x -> new WeakHashMap<>());
         var4.entrySet().removeIf(var2x -> (Long)var2x.getValue() < var2);
         if (var4.size() >= 16 && !var4.containsKey(var1)) {
            var4.remove(Collections.min(var4.entrySet(), Entry.comparingByValue()).getKey());
         }

         var4.put(var1, var2 + 120000L);
      }
   }

   public static synchronized void forgetAttacks(IsoPlayer var0) {
      ATTACKERS.remove(var0);

      for (Map var2 : ATTACKERS.values()) {
         var2.remove(var0);
      }
   }

   private static synchronized boolean personallyHostile(IsoPlayer var0, IsoPlayer var1) {
      Map var2 = ATTACKERS.get(var0);
      if (var2 == null) {
         return false;
      } else {
         Long var3 = (Long)var2.get(var1);
         if (var3 == null) {
            return false;
         } else if (var3 >= System.currentTimeMillis()) {
            return true;
         } else {
            var2.remove(var1);
            return false;
         }
      }
   }

   public static boolean isProtectedNonHostile(IsoPlayer var0, IsoPlayer var1) {
      return var0 != null && var1 != null && !isHostile(var0, var1);
   }

   public static boolean isHostileCombatPair(IsoMovingObject var0, IsoMovingObject var1) {
      if (var0 instanceof IsoPlayer && var1 instanceof IsoPlayer) {
         IsoPlayer var2 = (IsoPlayer)var0;
         IsoPlayer var3 = (IsoPlayer)var1;
         return !hasExplicitFaction(var2) && !hasExplicitFaction(var3) ? false : isHostile(var2, var3);
      } else {
         return false;
      }
   }

   public static void setRelation(String var0, String var1, NPCFactionRelations.Relation var2, boolean var3) {
      String var4 = normalizedOrNeutral(var0);
      String var5 = normalizedOrNeutral(var1);
      NPCFactionRelations.Relation var6 = var2 != null ? var2 : NPCFactionRelations.Relation.NEUTRAL;
      RELATIONS.put(key(var4, var5), var6);
      if (var3) {
         RELATIONS.put(key(var5, var4), var6);
      }

      OmniRuntime.relationChanged(var4, var5, var6.name(), var3);
   }

   public static Map<String, NPCFactionRelations.Relation> snapshotRelations() {
      return new TreeMap<>(RELATIONS);
   }

   public static void restoreRelations(Map<String, NPCFactionRelations.Relation> var0) {
      ATTACKERS.clear();
      RELATIONS.clear();
      RELATIONS.putAll(var0);
      RELATIONS.putIfAbsent(key("PLAYER", "HOSTILE_TEST"), NPCFactionRelations.Relation.HOSTILE);
      RELATIONS.putIfAbsent(key("HOSTILE_TEST", "PLAYER"), NPCFactionRelations.Relation.HOSTILE);
   }

   private static boolean hasExplicitFaction(IsoPlayer var0) {
      if (!(var0 instanceof IsoNPC)) {
         return false;
      } else {
         NPCData var1 = ((IsoNPC)var0).getNPCData();
         return var1 != null && normalizeFactionId(var1.factionId) != null;
      }
   }

   private static String normalizedOrNeutral(String var0) {
      String var1 = normalizeFactionId(var0);
      return var1 != null ? var1 : "NEUTRAL";
   }

   private static String key(String var0, String var1) {
      return var0 + "\u0000" + var1;
   }

   static {
      setRelation("PLAYER", "HOSTILE_TEST", NPCFactionRelations.Relation.HOSTILE, true);
   }

   public static enum Relation {
      FRIENDLY,
      NEUTRAL,
      HOSTILE;
   }
}
