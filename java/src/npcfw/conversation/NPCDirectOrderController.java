package npcfw.conversation;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.combat.CQBMode;
import npcfw.ai.combat.CombatStance;
import npcfw.ai.combat.CombatTargetState;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.PartyBuildingLootController;
import npcfw.core.PartyCommandCoordinator;
import npcfw.core.SelfCareCoordinator;
import npcfw.data.NPCData;
import npcfw.data.NPCDirectOrderState;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.nav.NavSpeedPolicy;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.FarmingCatalog;
import npcfw.safehouse.SafehouseCookRequestScanner;
import npcfw.safehouse.SafehouseFarmCareJob;
import npcfw.safehouse.SafehouseFarmProductionJob;
import npcfw.safehouse.SafehouseFarmerJob;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseLumberjackJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseSleepSystem;
import npcfw.safehouse.SafehouseStorageAccess;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.safehouse.guard.GuardArmoryScanner;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseEquipmentReadiness;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.tasks.NPCCraftRecipeExecutor;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import npcfw.tasks.NPCTaskRunner;
import npcfw.utils.NPCMovementUtil;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import org.json.JSONObject;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaTableIterator;
import zombie.GameTime;
import zombie.Lua.LuaManager;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.characters.BodyDamage.BodyPart;
import zombie.core.Translator;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.Literature;
import zombie.inventory.types.MapItem;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.LosUtil;
import zombie.iso.LosUtil.TestResults;
import zombie.iso.areas.IsoBuilding;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.network.GameClient;
import zombie.network.GameServer;
import zombie.vehicles.BaseVehicle;
import zombie.worldMap.symbols.WorldMapBaseSymbol;
import zombie.worldMap.symbols.WorldMapSymbols;
import zombie.worldMap.symbols.WorldMapTextSymbol;

public final class NPCDirectOrderController {
   private static final String SOURCE = "direct_order";
   private static final String HOSTILE_ID = "npcfw.directOrderTarget";
   private static final String CHARACTER_SOURCE = "character:";
   private static final String WATER_SOURCE_REF = "water_source";
   private static final Pattern WEAPON_KIT = Pattern.compile(
      "^(.+?) (?:and|along with|with) (\\d+|one|two|three|four|five|six|seven|eight|nine|ten) (mags?|magazines?|clips?|shells?|rounds?|bullets?|ammo|ammunition)$"
   );
   private static final Pattern SINGLE_WEAPON_ACCESSORY = Pattern.compile(
      "^(.+?) (?:and|along with|with) (?:the |a |an )?(mag|magazine|clip|shell|round|bullet)$"
   );
   private static final long PROMPT_TTL = 120000L;
   private static final int TRUST_REFUSAL_THRESHOLD = -15;
   private static boolean enabled;
   private static Thread gameThread;
   private static final Map<String, NPCDirectOrderController.Pending> PENDING = new HashMap<>();
   private static final Map<String, NPCDirectOrderController.Runtime> RUNTIME = new HashMap<>();

   private NPCDirectOrderController() {
   }

   public static void setEnabled(boolean var0) {
      gameThread = Thread.currentThread();
      enabled = var0;
      if (!var0) {
         PENDING.clear();
      }
   }

   public static boolean isEnabled() {
      return enabled && LLMConversationService.isEnabled();
   }

   public static boolean authoritative(boolean var0, boolean var1) {
      return !var0 || var1;
   }

   private static boolean onAuthorityThread() {
      return Thread.currentThread() == gameThread && authoritative(GameClient.client, GameServer.server);
   }

   public static void resetRuntime() {
      PENDING.clear();
      RUNTIME.clear();
      NPCAmmoCatalog.reset();
      NPCDirectCrafting.reset();
   }

   public static void detach(IsoNPC var0) {
      if (var0 != null) {
         RUNTIME.remove(var0.getNPCId());
      }
   }

   public static void interruptForRosterChange(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().directOrder != null) {
         stopOwnedTask(var0);
         var0.getNPCData().directOrder = null;
         var0.getNPCData().currentSafehouseTask = "IDLE";
         RUNTIME.remove(var0.getNPCId());
      }
   }

   public static NPCDirectOrderController.Context capture(IsoPlayer var0, NPCDirectOrderState.Ref var1) {
      return capture(var0, var1, "");
   }

   public static NPCDirectOrderController.Context capture(IsoPlayer var0, NPCDirectOrderState.Ref var1, String var2) {
      NPCDirectOrderState.Ref var3 = tile(var0, "here");
      NPCDirectOrderState.Ref var4 = var1;
      if (var1 == null) {
         float var5 = var0.getForwardDirection().x;
         float var6 = var0.getForwardDirection().y;
         var4 = new NPCDirectOrderState.Ref((int)Math.floor(var0.getX() + var5 * 2.0F), (int)Math.floor(var0.getY() + var6 * 2.0F), (int)var0.getZ(), "there");
      }

      return new NPCDirectOrderController.Context(var3, var4, var2);
   }

   private static NPCDirectOrderController.Outcome response(String var0, String var1) {
      return new NPCDirectOrderController.Outcome("", var0, "", "", var1);
   }

   public static NPCDirectOrderController.Outcome submit(
      IsoPlayer var0, IsoNPC var1, LLMActionProposal var2, NPCDirectOrderController.Context var3, String var4
   ) {
      if (var2 == null || var2.type == LLMActionProposal.Type.NONE) {
         return null;
      } else if (!onAuthorityThread()) {
         return response("REJECTED", tr("Authority", "NPC actions are available only in single-player or on the host."));
      } else if (!isEnabled()) {
         return response("REJECTED", tr("Disabled", "NPC actions are disabled in Sandbox settings."));
      } else {
         String var5 = promptKey(var0, var1);
         PENDING.remove(var5);
         if (compoundRequest(var4)) {
            return response("CLARIFY", tr("Split", "Give me one order at a time."));
         } else {
            try {
               NPCDirectOrderState var6 = resolve(var0, var1, var2, var3);
               return propose(var0, var1, var6, var3, var4, false);
            } catch (NPCDirectOrderController.Choice var7) {
               PENDING.put(var5, new NPCDirectOrderController.Pending(var2, var3, var4, var7));
               return response("CLARIFY", var7.getMessage());
            } catch (NPCDirectOrderController.Rejected var8) {
               return response("REJECTED", var8.getMessage());
            } catch (RuntimeException var9) {
               log(var9);
               return response("REJECTED", tr("Unavailable", "I cannot verify that order right now."));
            }
         }
      }
   }

   public static boolean hasPending(IsoPlayer var0, IsoNPC var1) {
      return isEnabled() && var0 != null && var1 != null && PENDING.containsKey(promptKey(var0, var1));
   }

   public static NPCDirectOrderController.Outcome answerPending(IsoPlayer var0, IsoNPC var1, String var2) {
      if (!onAuthorityThread()) {
         return null;
      } else {
         String var3 = promptKey(var0, var1);
         NPCDirectOrderController.Pending var4 = PENDING.remove(var3);
         if (var4 == null) {
            return null;
         } else if (!isEnabled()) {
            return response("REJECTED", tr("Disabled", "NPC actions are disabled in Sandbox settings."));
         } else if (System.currentTimeMillis() - var4.at > 120000L) {
            return response("EXPIRED", tr("Expired", "That question expired. Please give the order again."));
         } else {
            int var5 = confirmation(var2);
            if (var5 < 0) {
               return response("CANCELLED", tr("Declined", "Okay, I will leave it."));
            } else if (var4.state != null) {
               int var12 = limitedQuantity(var2);
               if (var5 == 0 && var12 > 0 && var4.action.all && var4.action.isLogistics()) {
                  try {
                     return submit(var0, var1, var4.action.withQuantity(var12), var4.context, var4.utterance);
                  } catch (RuntimeException var9) {
                     return response("REJECTED", tr("Unavailable", "I cannot verify that order right now."));
                  }
               } else if (var5 == 0 && LLMActionProposal.mayRequestAction(var2)) {
                  return null;
               } else if (var5 != 1) {
                  PENDING.put(var3, var4);
                  return response("CLARIFY", tr("ConfirmYesNo", "Should I go ahead with that, or leave it?"));
               } else {
                  try {
                     validateResolved(var0, var4.state, true);
                     return propose(var0, var1, var4.state, var4.context, var4.utterance, true);
                  } catch (NPCDirectOrderController.Rejected var10) {
                     return response("REJECTED", var10.getMessage());
                  } catch (RuntimeException var11) {
                     log(var11);
                     return response("REJECTED", tr("Unavailable", "I cannot verify that order right now."));
                  }
               }
            } else {
               int var6 = limitedQuantity(var2);
               if (var6 > 0 && var4.action.isLogistics()) {
                  var4.action = var4.action.withQuantity(var6);
                  PENDING.put(var3, var4);
                  return response("CLARIFY", tr("QuantityChoice", "Okay, %1. %2", var6, var4.choice.getMessage()));
               } else {
                  int var7 = choiceIndex(var4.choice.labels, var2);
                  if (var7 >= 0) {
                     LLMActionProposal var8 = var4.action.withWord(var4.choice.field, var4.choice.values.get(var7));
                     return submit(var0, var1, var8, var4.context, var4.utterance);
                  } else if (LLMActionProposal.mayRequestAction(var2)) {
                     return null;
                  } else {
                     PENDING.put(var3, var4);
                     return response("CLARIFY", var4.choice.getMessage());
                  }
               }
            }
         }
      }
   }

   static int confirmation(String var0) {
      String var1 = normalize(var0);
      if (Arrays.asList("yes please", "yeah go ahead", "okay go ahead", "please do", "go for it", "sounds good", "that s right").contains(var1)) {
         return 1;
      } else if (Arrays.asList("no thanks", "leave it", "forget it", "not now", "hold off", "actually don t", "don t do it").contains(var1)) {
         return -1;
      } else if (Arrays.asList(
            "yes", "y", "yeah", "yep", "sure", "confirm", "confirmed", "do it", "go ahead", "ya", "iya", "ok", "okay", "はい", "うん", "sì", "si", "sim", "да"
         )
         .contains(var1)) {
         return 1;
      } else {
         return Arrays.asList("no", "n", "cancel", "never mind", "nevermind", "tidak", "nggak", "batal", "いいえ", "いや", "não", "nao", "нет").contains(var1)
            ? -1
            : 0;
      }
   }

   static int limitedQuantity(String var0) {
      String var1 = normalize(var0);
      Matcher var2 = Pattern.compile(
            "^(?:(?:actually|no|i mean) )?(?:only (?:(?:drop|leave) )?|(?:i (?:only )?(?:need|want)|make it|just) (?:only |just )?)(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)(?: (?:of )?(?:them|those|weapons|guns|mags?|magazines?|bags|clothes|items))?(?: please)?$"
         )
         .matcher(var1);
      if (!var2.matches()) {
         return 0;
      } else {
         int var3 = Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(var2.group(1)) + 1;
         if (var3 > 0) {
            return var3;
         } else {
            try {
               int var4 = Integer.parseInt(var2.group(1));
               return var4 <= 1000 ? var4 : 0;
            } catch (NumberFormatException var5) {
               return 0;
            }
         }
      }
   }

   static int choiceIndex(List<String> var0, String var1) {
      String var2 = normalize(var1 == null ? "" : var1.replaceAll("(?i)['\\u2019]s\\b", ""));
      if (!var2.isEmpty()
         && limitedQuantity(var2) <= 0
         && !var2.matches(".*\\b(?:not|except|without|dont|don t)\\b.*")
         && !var2.matches("^(?:pick up|fetch|give|store|transfer|drop|move|take|bring|craft|attack|kill|set|assign|start|stop)\\b.*")) {
         String var3 = var2.replaceFirst("^(?:(?:yes|yeah|please|i mean|i meant|i want|choose|select|pick|use|go with|the|that|this|option|number) )+", "")
            .replaceFirst(" (?:one|option|item)$", "");
         int var4 = Arrays.asList("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth")
               .indexOf(var3)
            + 1;
         if (var4 == 0) {
            var4 = Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve").indexOf(var3) + 1;
         }

         if (var4 == 0 && var3.matches("\\d+")) {
            try {
               var4 = Integer.parseInt(var3);
            } catch (NumberFormatException var13) {
               return -1;
            }
         }

         if (var4 > 0) {
            return var4 <= var0.size() ? var4 - 1 : -1;
         } else {
            HashSet<String> var5 = new HashSet<>(Arrays.asList(var2.split(" ")));
            var5.removeIf(
               var0x -> var0x.matches(
                  "i|mean|meant|want|choose|select|pick|use|go|with|the|a|an|this|that|one|ones|by|near|next|to|in|at|on|from|of|please|yeah|yes|no|option|number|item|it|is|my|our|s"
               )
            );
            if (var5.isEmpty()) {
               return -1;
            } else {
               int var6 = 0;
               int var7 = -1;

               for (int var8 = 0; var8 < var0.size(); var8++) {
                  HashSet var9 = new HashSet<>(Arrays.asList(normalize((String)var0.get(var8)).split(" ")));
                  int var10 = 0;

                  for (String var12 : var5) {
                     if (var9.contains(var12)) {
                        var10++;
                     }
                  }

                  if (var10 == var5.size()) {
                     if (var10 > var6) {
                        var6 = var10;
                        var7 = var8;
                     } else if (var10 == var6 && var10 > 0) {
                        var7 = -1;
                     }
                  }
               }

               return var7;
            }
         }
      } else {
         return -1;
      }
   }

   static boolean compoundRequest(String var0) {
      return LLMActionProposal.actionClauseCount(var0) > 1 || LLMActionProposal.hasCompoundConjunction(var0);
   }

   private static NPCDirectOrderController.Outcome propose(
      IsoPlayer var0, IsoNPC var1, NPCDirectOrderState var2, NPCDirectOrderController.Context var3, String var4, boolean var5
   ) {
      IsoNPC var6 = actorById(var2.actorId);
      LLMActionProposal.Type var7 = var2.proposal.type;
      if (var7 == LLMActionProposal.Type.STATUS) {
         return status(var6, var2.proposal.mode);
      } else if (var7 == LLMActionProposal.Type.CANCEL) {
         return cancel(var6, null);
      } else if (!var5 && var2.proposal.needsConfirmation()) {
         PENDING.put(promptKey(var0, var1), new NPCDirectOrderController.Pending(var2, var3, var4));
         return new NPCDirectOrderController.Outcome(
            var2.id, "CONFIRMATION", var2.summary, name(var6), NPCOrderResponseDirector.confirmation(var2.summary, var2.id)
         );
      } else {
         validateResolved(var0, var2, true);
         if (var7 == LLMActionProposal.Type.SPEED
            || var7 == LLMActionProposal.Type.STANCE
            || var7 == LLMActionProposal.Type.ROE
            || var7 == LLMActionProposal.Type.CQB) {
            configureControl(var6, var2.proposal);
            event(var6, var2, "COMPLETED", tr("Configured", "Applied: %1.", var2.summary));
            return outcome(var6, var2, NPCOrderResponseDirector.accepted(var7, var2.id + ":configured"));
         } else if (var6.getNPCData().directOrder != null) {
            return cancel(var6, var2);
         } else {
            String var8 = personalTrustRefusal(var0, var6, var7);
            if (var8 != null) {
               return response("REJECTED", var8);
            } else {
               install(var6, var2);
               if (var7 == LLMActionProposal.Type.LOOT && var2.proposal.mode.equals("item")) {
                  return outcome(var6, var2, tr("SearchAccepted", "I'll search that building for %1 and bring back what I find.", var2.proposal.item));
               } else if (var7 == LLMActionProposal.Type.LOADOUT && var2.proposal.mode.equals("stow")) {
                  return outcome(var6, var2, tr("StowAccepted", "I'll put that equipment away."));
               } else if (var7 == LLMActionProposal.Type.LOADOUT && var2.proposal.mode.equals("unequip")) {
                  return outcome(var6, var2, tr("UnequipAccepted", "I'll take that off and keep it with me."));
               } else {
                  return var7 == LLMActionProposal.Type.LOADOUT && var2.proposal.mode.equals("swap")
                     ? outcome(var6, var2, tr("SwapAccepted", "I'll put %1 away and equip %2.", var2.proposal.target, var2.proposal.item))
                     : outcome(
                        var6,
                        var2,
                        var2.resolvedMode.equals("drop_ground") ? NPCOrderResponseDirector.dropping(var2.id) : NPCOrderResponseDirector.accepted(var7, var2.id)
                     );
               }
            }
         }
      }
   }

   private static String personalTrustRefusal(IsoPlayer var0, IsoNPC var1, LLMActionProposal.Type var2) {
      if (var0 == null || var1 == null || var1.getNPCData() == null) {
         return null;
      } else if (!requiresTrust(var2)) {
         return null;
      } else {
         NPCData.RelationshipState var3;
         try {
            var3 = var1.getNPCData().getRelationship(LLMConversationService.speakerIdentity(var0), currentWorldHours());
         } catch (Throwable var5) {
            return null;
         }

         return var3 != null && var3.getTrust() <= -15 ? tr("DistrustsYou", "I'm not risking my neck for you like that. Earn some trust first.") : null;
      }
   }

   private static boolean requiresTrust(LLMActionProposal.Type var0) {
      return var0 == LLMActionProposal.Type.ENGAGE || var0 == LLMActionProposal.Type.SCOUT || var0 == LLMActionProposal.Type.DRIVE;
   }

   private static void install(IsoNPC var0, NPCDirectOrderState var1) {
      var0.getNPCData().directOrder = var1;
      RUNTIME.remove(var0.getNPCId());
      event(var0, var1, "ACCEPTED", var1.summary);
   }

   public static NPCDirectOrderController.Outcome status(IsoNPC var0) {
      return status(var0, "order");
   }

   private static NPCDirectOrderController.Outcome status(IsoNPC var0, String var1) {
      NPCData var2 = var0 != null ? var0.getNPCData() : null;
      if (var2 == null) {
         return response("REJECTED", tr("MissingActor", "That survivor is unavailable."));
      } else {
         String var3;
         if ("health".equals(var1)) {
            var3 = healthReport(var0);
         } else if ("loadout".equals(var1)) {
            var3 = loadoutReport(var0);
         } else if ("stock".equals(var1)) {
            var3 = stockReport();
         } else if ("safehouse".equals(var1)) {
            var3 = safehouseReport();
         } else if ("self".equals(var1)) {
            var3 = clip(name(var0) + ": " + healthReport(var0) + " " + loadoutReport(var0), 900);
         } else {
            var3 = null;
         }

         if (var3 != null) {
            return new NPCDirectOrderController.Outcome("", "REPORT", var1, name(var0), NPCOrderResponseDirector.status(var3, name(var0) + ":" + var1));
         } else {
            NPCDirectOrderState var4 = var2.directOrder;
            if (var4 != null) {
               var3 = tr("StatusLine", "%1: %2%3", statusLabel(var4.status), var4.summary, var4.detail.isEmpty() ? "" : " — " + var4.detail);
               return outcome(var0, var4, NPCOrderResponseDirector.status(var3, var4.id + ":status"));
            } else {
               List var5 = var2.getDirectOrderHistory();
               if (var5.isEmpty()) {
                  return response("IDLE", tr("Idle", "I have no direct order."));
               } else {
                  NPCDirectOrderState.Event var6 = (NPCDirectOrderState.Event)var5.get(var5.size() - 1);
                  var3 = tr("StatusLine", "%1: %2%3", statusLabel(var6.status), var6.summary, "");
                  return new NPCDirectOrderController.Outcome(
                     var6.orderId, var6.status, var6.summary, var6.actorName, NPCOrderResponseDirector.status(var3, var6.orderId + ":status")
                  );
               }
            }
         }
      }
   }

   private static String healthReport(IsoNPC var0) {
      ArrayList var1 = new ArrayList();
      if (var0.getBodyDamage() != null && var0.getBodyDamage().getBodyParts() != null) {
         for (BodyPart var3 : var0.getBodyDamage().getBodyParts()) {
            if (var3 != null && (var3.HasInjury() || var3.bleeding() || var3.bandaged())) {
               if (var1.size() >= 12) {
                  break;
               }

               String var4 = var3.bleeding() ? tr("Bleeding", "bleeding") : "";
               if (var3.bandaged()) {
                  var4 = tr(var3.isBandageDirty() ? "DirtyBandaged" : "Bandaged", var3.isBandageDirty() ? "dirty-bandaged" : "bandaged");
               }

               var1.add(tr("Injury", "%1 %2", bodyPartLabel(var3.getType().name()), var4).trim());
            }
         }
      }

      String var5 = var1.isEmpty() ? tr("None", "none") : String.join("; ", var1);
      return clip(
         tr(
            "HealthReport",
            "Health %1/100; needs hunger %2%, thirst %3%, fatigue %4%; injuries: %5",
            Math.max(0, Math.round(var0.getHealth())),
            Math.round(var0.getStats().get(CharacterStat.HUNGER) * 100.0F),
            Math.round(var0.getStats().get(CharacterStat.THIRST) * 100.0F),
            Math.round(var0.getStats().get(CharacterStat.FATIGUE) * 100.0F),
            var5
         ),
         900
      );
   }

   private static String loadoutReport(IsoNPC var0) {
      StringBuilder var1 = new StringBuilder(tr("LoadoutHeader", "Loadout:"));
      int var2 = 0;
      int var3 = 0;

      for (InventoryItem var5 : allItems(var0.getInventory())) {
         if (var5.isEquipped() || var5 instanceof HandWeapon) {
            if (++var2 <= 12 && var1.length() <= 820) {
               var1.append(' ').append(tr("LoadoutItem", "%1 condition %2", var5.getDisplayName(), var5.getCondition()));
               if (var5 instanceof HandWeapon && ((HandWeapon)var5).isRanged()) {
                  var1.append(' ').append(tr("AmmoCount", "ammo %1/%2", ((HandWeapon)var5).getCurrentAmmoCount(), ((HandWeapon)var5).getMaxAmmo()));
               }

               var1.append(';');
            } else {
               var3++;
            }
         }
      }

      if (var2 == 0) {
         var1.append(' ').append(tr("NoLoadout", "no equipped weapon or gear;"));
      }

      if (var3 > 0) {
         var1.append(' ').append(tr("MoreGroups", "+%1 more groups", var3));
      }

      return clip(var1.toString(), 900);
   }

   private static String stockReport() {
      FactionBase var0 = base();
      if (var0 == null) {
         return tr("NoSafehouse", "No safehouse is claimed.");
      } else {
         StringBuilder var1 = new StringBuilder(tr("StockHeader", "Loaded safehouse stock:"));
         int var2 = 0;
         int var3 = 0;

         for (FactionBase.StorageAssignment var5 : var0.storageAssignments) {
            ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var5);
            if (var6 != null) {
               LinkedHashMap<Object, Integer> var7 = new LinkedHashMap();

               for (InventoryItem var9 : allItems(var6)) {
                  var7.merge(var9.getDisplayName(), 1, Integer::sum);
               }

               for (Entry var11 : var7.entrySet()) {
                  if (++var2 <= 12 && var1.length() <= 820) {
                     var1.append(' ').append(tr("StockItem", "%1: %2 x%3;", var5.label, var11.getKey(), var11.getValue()));
                  } else {
                     var3++;
                  }
               }
            } else if (++var2 <= 12) {
               var1.append(' ').append(tr("StorageUnavailable", "%1 unavailable;", var5.label));
            } else {
               var3++;
            }
         }

         if (var2 == 0) {
            var1.append(' ').append(tr("NoneLoaded", "none loaded;"));
         }

         if (var3 > 0) {
            var1.append(' ').append(tr("MoreGroups", "+%1 more groups", var3));
         }

         return clip(var1.toString(), 900);
      }
   }

   private static String safehouseReport() {
      FactionBase var0 = base();
      if (var0 == null) {
         return tr("NoSafehouse", "No safehouse is claimed.");
      } else {
         StringBuilder var1 = new StringBuilder(tr("ResidentsHeader", "Safehouse residents:"));
         int var2 = 0;

         for (String var4 : NPCManager.getInstance().getPlayerFactionMemberIds()) {
            IsoNPC var5 = NPCManager.getInstance().getNPC(var4);
            if (var5 != null && NPCManager.isBaseResident(var5)) {
               if (++var2 > 12) {
                  break;
               }

               var1.append(' ').append(tr("ResidentJob", "%1 — %2;", name(var5), SafehouseJob.labelFor(var5.getNPCData().safehouseJob)));
            }
         }

         return clip(var1.append(' ').append(tr("AssignedStorages", "assigned storages %1.", var0.storageAssignments.size())).toString(), 900);
      }
   }

   private static NPCDirectOrderController.Outcome cancel(IsoNPC var0, NPCDirectOrderState var1) {
      NPCDirectOrderState var2 = var0.getNPCData().directOrder;
      if (var2 == null) {
         return response("IDLE", tr("Idle", "I have no direct order."));
      } else {
         stopOwnedTask(var0);
         reconcileCargo(var0, var2);
         var2.replacement = var1;
         var2.result = "CANCELLED";
         var2.stage = NPCDirectOrderState.Stage.RECOVER;
         var2.elapsed = 0.0F;
         event(var0, var2, "RECOVERING", tr("Recovering", "Returning carried order items before stopping."));
         return outcome(var0, var2, var1 != null ? NPCOrderResponseDirector.queued(var1.proposal.type) : NPCOrderResponseDirector.cancelling(var2.id));
      }
   }

   private static String promptKey(IsoPlayer var0, IsoNPC var1) {
      return LLMConversationService.speakerIdentity(var0) + "/" + (var1 != null ? var1.getNPCId() : "");
   }

   private static String choiceText(List<String> var0) {
      StringBuilder var1 = new StringBuilder(tr("Choose", "Which one? Tell me which, or use a number:"));

      for (int var2 = 0; var2 < var0.size(); var2++) {
         var1.append(" ").append(var2 + 1).append(") ").append((String)var0.get(var2));
      }

      return var1.toString();
   }

   private static void require(boolean var0, String var1) {
      if (!var0) {
         throw new NPCDirectOrderController.Rejected(var1);
      }
   }

   static String normalize(String var0) {
      return var0 == null
         ? ""
         : var0.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
   }

   static String directedItemQuery(LLMActionProposal var0) {
      if (var0 != null
         && (var0.type != LLMActionProposal.Type.CHORE || var0.mode.equals("fill_water"))
         && (var0.type != LLMActionProposal.Type.MAINTAIN || !var0.mode.equals("all"))) {
         String var1 = normalize(var0.item).replaceFirst("^(?:your|my|our|the|this|that|a|an) ", "");
         if (var0.type == LLMActionProposal.Type.CHORE) {
            return var1.matches("(?:empty |refillable )?(?:water )?(?:bottles|containers|canteens)|water") ? "" : var1;
         } else {
            var1 = normalize(var1.replaceAll("\\b(?:ammo|ammunition|rounds|bullets|magazines|battery|batteries)\\b", " "));
            return var1.matches("(?:gear|equipment|weapon|weapons|firearm|firearms|gun|guns|tool|tools|device|devices)") ? "" : var1;
         }
      } else {
         return "";
      }
   }

   private static InventoryItem resolveDirectedItem(IsoNPC var0, LLMActionProposal var1, String var2) {
      InventoryItem var3 = null;
      int var4 = 0;
      boolean var5 = false;

      for (InventoryItem var7 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
         if ((var1.type != LLMActionProposal.Type.CHORE || var7.getFluidContainer() != null)
            && (var1.type != LLMActionProposal.Type.MAINTAIN || !var1.mode.equals("ammo") || var7 instanceof HandWeapon && ((HandWeapon)var7).isRanged())) {
            int var8 = itemMatchScore(var2, var7.getDisplayName(), var7.getFullType(), var7.getType());
            if (var8 > var4) {
               var3 = var7;
               var4 = var8;
               var5 = false;
            } else if (var8 == var4 && var8 > 0) {
               var5 = true;
            }
         }
      }

      require(var3 != null, tr("ItemMissing", "I don't see any %1 there.", var1.item));
      require(!var5, tr("BeSpecific", "Several carried items match. Name the exact one."));
      return var3;
   }

   private static InventoryItem directedItem(IsoNPC var0, NPCDirectOrderState var1) {
      if (var1.targetId.isEmpty()) {
         return null;
      } else {
         for (InventoryItem var3 : SafehouseEquipmentReadiness.inventoryItems(var0)) {
            if (String.valueOf(var3.getID()).equals(var1.targetId)) {
               return var3;
            }
         }

         throw new NPCDirectOrderController.Rejected(tr("ItemChanged", "An item in that order is no longer available."));
      }
   }

   static String normalizeStorageQuery(String var0) {
      String var1 = var0 == null ? "" : var0;
      var1 = var1.replaceAll("\\[[^\\]]*\\]", " ");
      var1 = var1.replaceAll("\\([^)]*\\)", " ");
      var1 = var1.replaceAll("(?i)\\b(?:storage|container|inventory)\\b", " ");
      var1 = normalize(var1)
         .replaceFirst("^(?:our|the|my|this|that) ", "")
         .replaceFirst("^(?:safehouse|base) (?:firearm|gun|weapon|melee|ammo|ammunition|medical|food)?\\s*", "")
         .trim();
      return Arrays.asList("", "the", "a", "an", "our", "my", "this", "that", "safehouse", "base").contains(var1) ? "" : var1;
   }

   static int matchScore(String var0, String... var1) {
      String var2 = normalize(var0);
      if (var2.isEmpty()) {
         return 0;
      } else {
         int var3 = 0;

         for (String var7 : var1) {
            String var8 = normalize(var7);
            if (var8.equals(var2)) {
               var3 = Math.max(var3, 3);
            } else if ((" " + var8 + " ").contains(" " + var2 + " ")) {
               var3 = Math.max(var3, 2);
            } else if (new HashSet<>(Arrays.asList(var8.split(" "))).containsAll(Arrays.asList(var2.split(" ")))) {
               var3 = Math.max(var3, 1);
            }
         }

         return var3;
      }
   }

   public static int itemMatchScore(String var0, String... var1) {
      int var2 = matchScore(var0, var1);
      if (var2 > 0) {
         return var2;
      } else {
         var0 = normalize(var0).replaceFirst(" only$", "");
         var2 = matchScore(var0, var1);
         if (var2 > 0) {
            return var2;
         } else {
            String var3 = var0.replaceAll("\\bmags?\\b", "magazine");
            if (!var3.equals(var0)) {
               var2 = matchScore(var3, var1);
               if (var2 > 0) {
                  return var2;
               }
            }

            String var4 = normalize(var0).replace(" ", "");

            for (String var8 : var1) {
               if (!var4.isEmpty() && var4.equals(normalize(var8).replace(" ", ""))) {
                  return 3;
               }
            }

            Matcher var15 = Pattern.compile("^(\\d{2,3})s?$").matcher(var4);
            if (var15.matches()) {
               Pattern var16 = Pattern.compile("(?i)(?:^|[.x])\\s*" + var15.group(1) + "(?:\\s*mm)?(?!\\d)");

               for (String var10 : var1) {
                  if (var10 != null && var16.matcher(var10).find()) {
                     return 1;
                  }
               }
            }

            String var17 = normalize(var0).replaceAll("\\b(?:skill book|book|volume|vol)\\b", "").trim();
            if (!var17.isEmpty()) {
               for (String var25 : var1) {
                  String var11 = normalize(var25).replaceAll("\\b(?:skill book|book|volume|vol)\\b", "").trim();
                  if (matchScore(var17, var11) > 0) {
                     return 1;
                  }
               }
            }

            String[] var20 = new String[var1.length];

            for (int var23 = 0; var23 < var1.length; var23++) {
               var20[var23] = singularWords(var1[var23]);
            }

            return matchScore(singularWords(var0), var20);
         }
      }
   }

   private static String singularWords(String var0) {
      StringBuilder var1 = new StringBuilder();

      for (String var5 : normalize(var0).split(" ")) {
         if (var1.length() > 0) {
            var1.append(' ');
         }

         if (var5.length() > 4 && var5.endsWith("ies")) {
            var5 = var5.substring(0, var5.length() - 3) + "y";
         } else if (var5.length() <= 4 || !var5.endsWith("ches") && !var5.endsWith("shes") && !var5.endsWith("xes") && !var5.endsWith("zes")) {
            if (var5.length() > 3 && var5.endsWith("s") && !var5.endsWith("ss")) {
               var5 = var5.substring(0, var5.length() - 1);
            }
         } else {
            var5 = var5.substring(0, var5.length() - 2);
         }

         var1.append(var5);
      }

      return var1.toString();
   }

   static boolean safehouseDestination(String var0) {
      String var1 = normalize(var0).replaceFirst("^(?:back )?(?:to )?(?:the |our )?", "");
      return Arrays.asList("safehouse", "base", "home").contains(var1);
   }

   static boolean groundDestination(String var0) {
      return Arrays.asList("ground", "floor", "here", "at my feet", "at your feet").contains(normalize(var0));
   }

   static boolean groundItemSource(String var0) {
      return Arrays.asList("ground", "floor").contains(normalize(var0).replaceFirst("^(?:the|this|that) ", ""));
   }

   static boolean keepAcquiredItems(LLMActionProposal var0, boolean var1) {
      return var0.target.isEmpty() && (var0.type == LLMActionProposal.Type.PICKUP || var0.type == LLMActionProposal.Type.FETCH && var1);
   }

   static boolean orderAllowedForRole(LLMActionProposal.Type var0, boolean var1, boolean var2) {
      switch (var0) {
         case NONE:
         case CANCEL:
         case STATUS:
            return true;
         case JOB:
         case COOK:
         case GUARD_CONFIG:
         case FARM:
         case LUMBER:
         case STORAGE:
         case CHORE:
         case SLEEP:
         case RESUPPLY:
         case CRAFT:
            return var1;
         case LEAD:
         case REGROUP:
         case RETREAT:
         case SCOUT:
         case LOOT:
         case STOP_LOOT:
         case BREAK:
         case CQB:
         case DISENGAGE:
         case ENTER_VEHICLE:
         case EXIT_VEHICLE:
         case DRIVE:
         case FOLLOW_VEHICLE:
         case STOP_DRIVING:
         case SPEED:
            return var2;
         default:
            return var1 || var2;
      }
   }

   private static void requireOrderRole(IsoNPC var0, LLMActionProposal.Type var1) {
      boolean var2 = NPCManager.isBaseResident(var0);
      boolean var3 = NPCManager.isActivePartyMember(var0);
      if (!orderAllowedForRole(var1, var2, var3)) {
         if (orderAllowedForRole(var1, true, false)) {
            require(false, tr("ResidentOrder", "Only a safehouse resident can do that."));
         }

         if (orderAllowedForRole(var1, false, true)) {
            require(false, tr("PartyOrder", "Only an active party member can do that."));
         }

         require(false, tr("AssignedOrder", "That survivor must join the active party or safehouse roster first."));
      }
   }

   private static void requireResidentScope(IsoNPC var0, NPCDirectOrderState var1) {
      if (NPCManager.isBaseResident(var0) && var1.proposal.type != LLMActionProposal.Type.FOLLOW) {
         FactionBase var2 = base();
         switch (var1.proposal.type) {
            case RESUPPLY:
            case CRAFT:
            case FETCH:
            case GIVE:
            case STORE:
            case TRANSFER:
            case PICKUP:
            case INSPECT:
            case LOADOUT:
            case CONSUME:
            case READ:
            case TREAT:
               if (var1.destination != null) {
                  require(
                     var2 != null && claimed(var2, var1.destination),
                     tr("ResidentScope", "Safehouse residents can only perform that order inside the safehouse.")
                  );
               }

               for (NPCDirectOrderState.Cargo var5 : var1.cargo) {
                  if (var5.source != null) {
                     IsoPlayer var6 = sourceCharacter(var5.source);
                     NPCDirectOrderState.Ref var7 = var6 != null ? characterRef(var6) : var5.source;
                     require(var2 != null && claimed(var2, var7), tr("ResidentScope", "Safehouse residents can only perform that order inside the safehouse."));
                  }
               }

               for (NPCDirectOrderState.Cargo var11 : var1.cargo) {
                  if (var11.destination != null) {
                     require(
                        var2 != null && claimed(var2, var11.destination),
                        tr("ResidentScope", "Safehouse residents can only perform that order inside the safehouse.")
                     );
                  }
               }

               if (!var1.recipientId.isEmpty()) {
                  IsoPlayer var10 = character(var1.recipientId);
                  require(
                     var10 != null && var2 != null && claimed(var2, tile(var10, "")),
                     tr("ResidentScope", "Safehouse residents can only perform that order inside the safehouse.")
                  );
               }
            case LEAD:
            case REGROUP:
            case RETREAT:
            case SCOUT:
            case LOOT:
            case STOP_LOOT:
            case BREAK:
            case CQB:
            case DISENGAGE:
            case ENTER_VEHICLE:
            case EXIT_VEHICLE:
            case DRIVE:
            case FOLLOW_VEHICLE:
            case STOP_DRIVING:
            case SPEED:
            default:
               break;
            case MOVE:
            case WAIT:
            case GUARD:
            case ENGAGE:
               NPCDirectOrderState.Ref var3 = var1.location;
               if (var1.proposal.type == LLMActionProposal.Type.ENGAGE) {
                  IsoMovingObject var4 = hostile(var0, var1.targetId);
                  if (var4 != null) {
                     var3 = tile(var4, "");
                  }
               }

               require(
                  var2 != null && var3 != null && claimed(var2, var3),
                  tr("ResidentScope", "Safehouse residents can only perform that order inside the safehouse.")
               );
         }
      }
   }

   private static NPCDirectOrderState resolve(IsoPlayer var0, IsoNPC var1, LLMActionProposal var2, NPCDirectOrderController.Context var3) {
      require(var0 != null && var0.isAlive() && var1 != null, tr("MissingActor", "That survivor is unavailable."));
      IsoNPC var4 = resolveMember(var2.actor, var1, "actor");
      require(var4 != var0 && !var4.isLocalPlayer(), tr("Controlled", "I cannot order the player-controlled body."));
      requireOrderRole(var4, var2.type);
      NPCDirectOrderState var5 = new NPCDirectOrderState();
      var5.proposal = var2;
      var5.actorId = var4.getNPCId();
      var5.issuerId = LLMConversationService.speakerIdentity(var0);
      var5.conversationNpcId = var1.getNPCId();
      var5.summary = describe(var2, var4);
      if (var2.type != LLMActionProposal.Type.CANCEL && var2.type != LLMActionProposal.Type.STATUS) {
         if (var2.isLogistics()) {
            resolveCargo(var0, var4, var2, var3, var5);
         } else {
            switch (var2.type) {
               case JOB:
                  require(base() != null, tr("NoBase", "Claim a safehouse first."));
                  break;
               case COOK:
                  var5.resolvedMode = recipe(var4, var2.item);
                  if (var2.deliveries.isEmpty()) {
                     var5.recipientId = recipient(var2.target, var0, var4);
                  } else {
                     for (LLMActionProposal.Delivery var18 : var2.deliveries) {
                        NPCDirectOrderState.Cargo var20 = new NPCDirectOrderState.Cargo();
                        var20.amount = var18.quantity;
                        var20.recipientId = recipient(var18.target, var0, var4);
                        var5.cargo.add(var20);
                     }
                  }
                  break;
               case GUARD_CONFIG:
                  require(base() != null && NPCManager.isBaseResident(var4), tr("ResidentGuard", "Guard configuration needs a safehouse resident."));
                  if (var2.mode.equals("post")) {
                     var5.location = resolveLocation(var2.location, var0, var4, var3);
                     reachable(var4, var5.location);
                  } else if (var2.mode.equals("patrol")) {
                     require(!var4.getNPCData().getGuardJobConfig().getPatrolRoute().isEmpty(), tr("NoRoute", "Draw a patrol route first."));
                  } else {
                     var5.resolvedMode = firearm(var4, var2.item);
                  }
                  break;
               case FARM:
                  FactionBase.FarmingArea var17 = farm(var2.location);
                  var5.resolvedMode = var17.areaId;
                  if (var2.mode.equals("crop")) {
                     var5.targetId = crop(var2.item);
                  }
                  break;
               case LUMBER:
                  require(base() != null && base().lumberArea != null, tr("NoLumber", "Define a lumber area first."));
                  if (var2.mode.equals("drop")) {
                     var5.location = resolveLocation(var2.location, var0, var4, var3);
                     reachable(var4, var5.location);
                  }
                  break;
               case STORAGE:
                  var5.destination = visibleContainer(var0, var2.source, var3);
                  require(base() != null && claimed(base(), var5.destination), tr("OutsideBase", "That container is outside our safehouse."));
                  if (var2.mode.equals("roles")) {
                     var5.resolvedMode = storageRoles(var2.item);
                  } else {
                     require(
                        assignmentFor(resolveContainer(var5.destination)) != null,
                        tr("AssignFirst", "Assign that container before changing its taking permission.")
                     );
                  }
                  break;
               case CHORE:
               case MAINTAIN:
                  String var15 = directedItemQuery(var2);
                  if (!var15.isEmpty()) {
                     var5.targetId = String.valueOf(resolveDirectedItem(var4, var2, var15).getID());
                  }
               case SLEEP:
               case STOP_LOOT:
               case BREAK:
               case CQB:
               case EXIT_VEHICLE:
               case STOP_DRIVING:
               case SPEED:
               case FETCH:
               case GIVE:
               case STORE:
               case TRANSFER:
               case PICKUP:
               default:
                  break;
               case RESUPPLY:
                  require(
                     base() != null && claimed(base(), tile(var4, "")),
                     tr("ResupplyAtSafehouse", "I need to be inside the safehouse to resupply from its storage.")
                  );
                  if (!var2.target.isEmpty()) {
                     var5.recipientId = recipient(var2.target, var0, var4);
                  }

                  resolveResupplyCargo(var0, var4, var2, var3, var5);
                  break;
               case CRAFT:
                  resolveCraft(var4, var5);
                  break;
               case LEAD:
               case RETREAT:
               case SCOUT:
               case DISENGAGE:
               case DRIVE:
               case MOVE:
               case WAIT:
               case GUARD:
                  if (var2.type == LLMActionProposal.Type.DRIVE) {
                     BaseVehicle var6 = resolveDriveVehicle(var0, var4);
                     var5.targetId = String.valueOf(var6.getId());
                     var5.destination = tile(var6, var6.getScriptName());
                  }

                  String var13 = var2.location.isEmpty()
                     ? (var2.type != LLMActionProposal.Type.WAIT && var2.type != LLMActionProposal.Type.GUARD ? "here" : "self")
                     : var2.location;
                  var5.location = resolveLocation(var13, var0, var4, var3);
                  if (var2.type == LLMActionProposal.Type.MOVE && safehouseDestination(var13) && NPCManager.isActivePartyMember(var4)) {
                     var5.resolvedMode = "send_home";
                  }

                  if (var2.type != LLMActionProposal.Type.DRIVE && !var5.resolvedMode.equals("send_home")) {
                     reachable(var4, var5.location);
                  }

                  var5.recipientId = var5.issuerId;
                  break;
               case REGROUP:
               case FOLLOW_VEHICLE:
               case FOLLOW:
                  var5.recipientId = recipient(var2.target, var0, var4);
                  break;
               case LOOT:
                  if (var2.mode.equals("item")) {
                     var5.location = searchBuildingLocation(var0, var2.location, var3);
                     var5.recipientId = recipient(var2.target, var0, var4);
                     require(!var5.recipientId.equals("npc:" + var4.getNPCId()), tr("SearchRecipient", "Name someone else to receive the items I find."));
                  }
                  break;
               case ENTER_VEHICLE:
                  boolean var19 = var2.mode.equals("driver");
                  BaseVehicle var12 = resolveVehicle(var0, var4, var2.target, var19, var3);
                  var5.targetId = String.valueOf(var12.getId());
                  var5.location = tile(var12, var12.getScriptName());
                  require(seatFree(var4, var12, var19), tr("NoSeat", "There is no usable free seat."));
                  break;
               case ENGAGE:
                  IsoMovingObject var14 = resolveHostile(var4, var2.target, var3);
                  var5.targetId = hostileId(var14, true);
                  var5.location = tile(var14, var2.target);
                  break;
               case INSPECT:
                  List<FactionBase.StorageAssignment> var7 = deictic(var2.source) || normalizeStorageQuery(var2.source).isEmpty() && !normalize(var2.source).contains("storage")
                     ? Collections.emptyList()
                     : matchingStorages(var2.source);
                  if (var7.size() > 1) {
                     ArrayList var8 = new ArrayList();
                     ArrayList var9 = new ArrayList();

                     for (FactionBase.StorageAssignment var11 : var7) {
                        var8.add(
                           var11.label + " (" + String.valueOf(var11.role).replace('_', ' ').toLowerCase(Locale.ROOT) + ", " + var11.x + "," + var11.y + ")"
                        );
                        var9.add(SafehouseStorageAccess.storageKey(var11));
                     }

                     throw new NPCDirectOrderController.Choice("source", var8, var9);
                  }

                  var5.destination = var7.isEmpty() ? visibleContainer(var0, var2.source, var3) : storageRef((FactionBase.StorageAssignment)var7.get(0));
                  reachableContainer(var4, var5.destination);
                  break;
               case LOADOUT:
                  if (!var2.mode.equals("equip")) {
                     resolveEquipmentChange(var0, var4, var2, var3, var5);
                  } else {
                     resolveCargo(var0, var4, var2, var3, var5);
                  }
                  break;
               case CONSUME:
               case READ:
                  resolveCargo(var0, var4, var2, var3, var5);
                  if (var2.type == LLMActionProposal.Type.READ) {
                     require(
                        base() != null && claimed(base(), tile(var4, "")), tr("ReadAtSafehouse", "I need to be inside the safehouse to read from its storage.")
                     );
                  }
                  break;
               case TREAT:
                  var5.recipientId = treatmentPatient(var2.target, var0, var4);
                  var5.resolvedMode = var2.mode.equals("body_part") ? bodyPartAlias(var2.location) : "all";
            }
         }

         validateResolved(var0, var5, false);
         return var5;
      } else {
         return var5;
      }
   }

   private static String describe(LLMActionProposal var0, IsoNPC var1) {
      String var2 = tr("Action_" + var0.type.name(), normalize(var0.type.name()));
      if (!var0.mode.isEmpty()) {
         var2 = tr("SummaryMode", "%1 %2", var2, var0.mode);
      }

      if (!var0.item.isEmpty()) {
         var2 = var0.all ? tr("SummaryAllItems", "%1 all available %2", var2, var0.item) : tr("SummaryItems", "%1 %2 %3", var2, var0.quantity, var0.item);
      }

      if (!var0.source.isEmpty()) {
         var2 = tr("SummarySource", "%1 from %2", var2, var0.source);
      }

      if (!var0.destination.isEmpty()) {
         var2 = tr("SummaryDestination", "%1 into %2", var2, var0.destination);
      }

      if (!var0.target.isEmpty()) {
         var2 = tr("SummaryTarget", "%1 to %2", var2, var0.target);
      }

      if (!var0.location.isEmpty()) {
         var2 = tr("SummaryLocation", "%1 at %2", var2, var0.location);
      }

      return clip(tr("SummaryActor", "%1: %2", name(var1), var2), 720);
   }

   private static IsoNPC actorById(String var0) {
      IsoNPC var1 = NPCManager.getInstance().getNPC(var0);
      require(
         var1 != null && !var1.isDead() && !var1.isPhaseSuspended() && var1.getCurrentSquare() != null && NPCManager.isPlayerFactionMember(var1),
         tr("MissingActor", "That survivor is unavailable.")
      );
      require(!var1.isLocalPlayer(), tr("Controlled", "I cannot order the player-controlled body."));
      return var1;
   }

   private static IsoNPC resolveMember(String var0, IsoNPC var1, String var2) {
      String var3 = normalize(var0);
      if (!Arrays.asList("", "you", "self", "yourself", "me", "npc", "survivor", "player", "speaker").contains(var3) && matchScore(var3, name(var1)) != 3) {
         ArrayList<IsoNPC> var4 = new ArrayList();
         int var5 = 0;

         for (String var7 : NPCManager.getInstance().getPlayerFactionMemberIds()) {
            IsoNPC var8 = NPCManager.getInstance().getNPC(var7);
            if (var8 != null && !var8.isPhaseSuspended() && !var8.isDead() && var8.getCurrentSquare() != null && !var8.isLocalPlayer()) {
               int var9 = matchScore(var0, name(var8));
               if (var9 > var5) {
                  var5 = var9;
                  var4.clear();
               }

               if (var9 > 0 && var9 == var5) {
                  var4.add(var8);
               }
            }
         }

         require(!var4.isEmpty(), tr("MemberNotFound", "I cannot find a loaded faction member named %1.", var0));
         if (var4.size() <= 1) {
            return (IsoNPC)var4.get(0);
         } else {
            ArrayList var10 = new ArrayList();

            for (IsoNPC var12 : var4) {
               var10.add(name(var12));
            }

            require(new HashSet(var10).size() == var10.size(), tr("DuplicateMember", "Several members have that same name. Give them distinct names first."));
            throw new NPCDirectOrderController.Choice(var2, var10, var10);
         }
      } else {
         return actorById(var1.getNPCId());
      }
   }

   private static String recipient(String var0, IsoPlayer var1, IsoNPC var2) {
      if (!Arrays.asList("", "me", "player", "speaker", "myself").contains(normalize(var0))
         && !speakerNamed(var0, LLMConversationService.characterName(var1, ""))) {
         IsoNPC var3 = resolveMember(var0, var2, "target");
         require(var3 != var2, tr("SelfDelivery", "Choose someone else to receive the delivery."));
         return "npc:" + var3.getNPCId();
      } else {
         return LLMConversationService.speakerIdentity(var1);
      }
   }

   private static String treatmentPatient(String var0, IsoPlayer var1, IsoNPC var2) {
      String var3 = normalize(var0);
      if (var3.isEmpty() || Arrays.asList("self", "yourself", "you", "him", "her").contains(var3)) {
         return "npc:" + var2.getNPCId();
      } else {
         return !Arrays.asList("me", "myself", "player", "speaker").contains(var3) && !speakerNamed(var0, LLMConversationService.characterName(var1, ""))
            ? "npc:" + resolveMember(var0, var2, "target").getNPCId()
            : LLMConversationService.speakerIdentity(var1);
      }
   }

   static boolean speakerNamed(String var0, String var1) {
      String var2 = normalize(var0);
      String var3 = normalize(var1);
      return !var2.isEmpty() && !var3.isEmpty() && (var2.equals(var3) || var2.equals(var3.split(" ")[0]));
   }

   static String bodyPartAlias(String var0) {
      String var1 = normalize(var0);
      require(isBodyPart(var1), tr("BodyPart", "I cannot identify that body part."));
      return var1.matches("(?:upper |lower )?(?:chest|abdomen|belly|torso|body)") ? "torso" : var1;
   }

   static boolean isBodyPart(String var0) {
      String var1 = normalize(var0);
      return var1.matches("(?:upper |lower )?(?:chest|abdomen|belly|torso|body)")
         || var1.matches("(?:hand|forearm|lower arm|upper arm|arm|foot|lower leg|upper leg|leg|thigh|shin|calf)")
         || var1.matches("(?:left|right) (?:hand|forearm|upper arm|arm|foot|lower leg|upper leg|leg)")
         || var1.matches("head|neck|groin");
   }

   private static IsoPlayer character(String var0) {
      if (var0.startsWith("npc:")) {
         return NPCManager.getInstance().getNPC(var0.substring(4));
      } else {
         if (IsoPlayer.players != null) {
            for (IsoPlayer var4 : IsoPlayer.players) {
               if (var4 != null && var0.equals(LLMConversationService.speakerIdentity(var4))) {
                  return var4;
               }
            }
         }

         return null;
      }
   }

   private static IsoPlayer inventoryOwner(String var0, IsoPlayer var1, IsoNPC var2) {
      String var3 = normalize(var0);
      if (speakerInventorySource(var3)) {
         return var1;
      } else {
         String var4 = inventoryOwnerName(var3);
         if (Arrays.asList("you", "your", "yours", "self", "yourself").contains(var4)) {
            return var2;
         } else {
            int var5 = 0;

            for (String var7 : NPCManager.getInstance().getPlayerFactionMemberIds()) {
               IsoNPC var8 = NPCManager.getInstance().getNPC(var7);
               if (var8 != null && !var8.isDead() && !var8.isPhaseSuspended() && var8.getCurrentSquare() != null) {
                  var5 = Math.max(var5, matchScore(var4, name(var8)));
               }
            }

            return var5 > 0 ? resolveMember(var4, var2, "source") : null;
         }
      }
   }

   static String inventoryOwnerName(String var0) {
      return normalize(var0).replaceFirst("(?: s)? (?:inventory|pockets?|bag|backpack|pack)$", "");
   }

   static boolean speakerInventorySource(String var0) {
      String var1 = normalize(var0).replaceFirst("(?: s)? inventory$", "");
      return Arrays.asList("me", "my", "mine", "player", "speaker", "myself", "my pocket", "my pockets", "my bag", "my backpack", "my pack").contains(var1);
   }

   private static NPCDirectOrderState.Ref characterRef(IsoPlayer var0) {
      NPCDirectOrderState.Ref var1 = tile(var0, name(var0));
      var1.key = "character:" + (var0 instanceof IsoNPC ? "npc:" + ((IsoNPC)var0).getNPCId() : LLMConversationService.speakerIdentity(var0));
      return var1;
   }

   private static IsoPlayer sourceCharacter(NPCDirectOrderState.Ref var0) {
      return var0 != null && var0.key.startsWith("character:") ? character(var0.key.substring("character:".length())) : null;
   }

   private static FactionBase base() {
      return SafehouseManager.getInstance().getPlayerBase();
   }

   static boolean storageMatches(FactionBase.StorageAssignment var0, String var1) {
      if (var0 == null) {
         return false;
      } else if (var1 != null && var1.equals(SafehouseStorageAccess.storageKey(var0))) {
         return true;
      } else {
         String var2 = normalizeStorageQuery(var1);
         if (Arrays.asList("", "safehouse", "base", "assigned").contains(var2)) {
            return true;
         } else {
            String var3 = storageCategory(var2);
            if (!var3.isEmpty()) {
               for (String var13 : SafehouseStorageAccess.roles(var0.role)) {
                  if (storageCategoryRole(var3, var13)) {
                     return true;
                  }
               }

               return false;
            } else if (itemMatchScore(var2, normalizeStorageQuery(var0.label), var0.containerType) > 0) {
               return true;
            } else if (itemMatchScore(var2, var0.label, var0.containerType) > 0) {
               return true;
            } else {
               if (SafehouseStorageAccess.hasItemFilter(var0) && var0.itemTypes != null) {
                  for (String var7 : var0.itemTypes.split("[;,]")) {
                     if (var7 != null) {
                        String var8 = var7.trim();
                        if (!var8.isEmpty()) {
                           String var9 = var8.contains(".") ? var8.substring(var8.lastIndexOf(46) + 1) : var8;
                           if (itemMatchScore(var2, var9, var8) > 0) {
                              return true;
                           }
                        }
                     }
                  }
               }

               for (String var12 : SafehouseStorageAccess.roles(var0.role)) {
                  if (itemMatchScore(var2, var12, roleLabel(var12), normalize(var12).replaceFirst("^.*? ", "")) > 0) {
                     return true;
                  }
               }

               return false;
            }
         }
      }
   }

   private static String storageCategory(String var0) {
      switch (var0) {
         case "food":
            return "FOOD";
         case "tool":
         case "tools":
            return "TOOLS";
         case "mat":
         case "mats":
         case "material":
         case "materials":
            return "MATERIALS";
         case "farm":
         case "farming":
            return "FARMING";
         case "armory":
         case "armoury":
            return "ARMORY";
         case "equipment":
         case "gear":
            return "EQUIPMENT";
         case "home":
         case "household":
            return "HOUSEHOLD";
         case "outdoor":
         case "outdoors":
            return "OUTDOORS";
         case "leisure":
         case "reading":
         case "book":
         case "books":
         case "skill book":
         case "skill books":
         case "training book":
         case "training books":
            return "READING";
         case "other":
            return "OTHER";
         default:
            return "";
      }
   }

   private static boolean storageCategoryRole(String var0, String var1) {
      switch (var0) {
         case "FOOD":
            return var1.equals("FOOD") || var1.startsWith("FOOD_");
         case "TOOLS":
            return (var1.equals("TOOLS") || var1.startsWith("TOOLS_")) && !var1.equals("TOOLS_FARMING");
         case "MATERIALS":
            return var1.equals("MATERIALS") || var1.startsWith("MATERIALS_");
         case "FARMING":
            return var1.equals("TOOLS_FARMING") || var1.equals("FARMING") || var1.startsWith("FARMING_");
         case "ARMORY":
            return var1.equals("WEAPONS") || var1.startsWith("WEAPONS_") || var1.equals("AMMO") || var1.startsWith("AMMO_");
         case "EQUIPMENT":
            return var1.equals("CLOTHING")
               || var1.startsWith("CLOTHING_")
               || var1.startsWith("GEAR_")
               || var1.equals("CONTAINERS_EMPTY")
               || var1.equals("FURNITURE");
         case "HOUSEHOLD":
            return Arrays.asList("HOUSEHOLD", "ELECTRONICS_DEVICES", "LIGHTING", "VEHICLE_PARTS", "SECURITY", "LIQUIDS_UNSAFE").contains(var1);
         case "OUTDOORS":
            return var1.startsWith("OUTDOORS_");
         case "READING":
            return var1.equals("BOOKS") || var1.startsWith("BOOKS_") || Arrays.asList("DOCUMENTS", "RECREATION", "KEEPSAKES", "TOBACCO").contains(var1);
         case "OTHER":
            return Arrays.asList("GENERAL", "MEDICAL", "COOKING", "TRASH").contains(var1);
         default:
            return false;
      }
   }

   private static KahluaTable roleDefinitions() {
      Object var0 = LuaManager.env != null ? LuaManager.env.rawget("NPCFW_SafehouseStorage") : null;
      Object var1 = var0 instanceof KahluaTable ? ((KahluaTable)var0).rawget("RoleById") : null;
      return var1 instanceof KahluaTable ? (KahluaTable)var1 : null;
   }

   private static String roleLabel(String var0) {
      KahluaTable var1 = roleDefinitions();
      Object var2 = var1 != null ? var1.rawget(var0) : null;
      return var2 instanceof KahluaTable ? String.valueOf(((KahluaTable)var2).rawget("label")) : var0;
   }

   private static List<FactionBase.StorageAssignment> matchingStorages(String var0) {
      return matchingStorages((List<FactionBase.StorageAssignment>)(base() == null ? Collections.emptyList() : base().storageAssignments), var0);
   }

   static List<FactionBase.StorageAssignment> matchingStorages(List<FactionBase.StorageAssignment> var0, String var1) {
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      boolean var4 = !storageCategory(normalizeStorageQuery(var1)).isEmpty();

      for (FactionBase.StorageAssignment var6 : var0) {
         if (storageMatches(var6, var1)) {
            var2.add(var6);
         }

         if (!var4 && matchScore(var1, var6.label) == 3) {
            var3.add(var6);
         }
      }

      return var3.isEmpty() ? var2 : var3;
   }

   private static NPCDirectOrderState.Ref storageRef(FactionBase.StorageAssignment var0) {
      NPCDirectOrderState.Ref var1 = new NPCDirectOrderState.Ref(var0.x, var0.y, var0.z, clip(var0.label, 160));
      var1.key = SafehouseStorageAccess.storageKey(var0);
      var1.containerType = var0.containerType == null ? "" : var0.containerType;
      var1.spriteName = var0.spriteName == null ? "" : var0.spriteName;
      var1.objectIndex = var0.objectIndex;
      var1.containerIndex = var0.containerIndex;
      return var1;
   }

   private static FactionBase.StorageAssignment assignment(String var0) {
      if (base() != null && var0 != null) {
         for (FactionBase.StorageAssignment var2 : base().storageAssignments) {
            if (var0.equals(SafehouseStorageAccess.storageKey(var2))) {
               return var2;
            }
         }
      }

      return null;
   }

   private static FactionBase.StorageAssignment assignmentFor(ItemContainer var0) {
      if (var0 != null && base() != null) {
         for (FactionBase.StorageAssignment var2 : base().storageAssignments) {
            if (SafehouseStorageAccess.resolveStorage(var2) == var0) {
               return var2;
            }
         }
      }

      return null;
   }

   private static ItemContainer resolveContainer(NPCDirectOrderState.Ref var0) {
      if (var0 == null) {
         return null;
      } else if (!var0.key.isEmpty()) {
         FactionBase.StorageAssignment var3 = assignment(var0.key);
         return var3 == null ? null : SafehouseStorageAccess.resolveStorage(var3);
      } else {
         ItemContainer var1 = SafehouseStorageAccess.containerAt(square(var0), var0.objectIndex, var0.containerIndex);
         if (var1 != null && var0.containerType.equals(var1.getType())) {
            IsoObject var2 = var1.getParent();
            return var2 != null && var0.spriteName.equals(var2.getSpriteName() == null ? "" : var2.getSpriteName()) ? var1 : null;
         } else {
            return null;
         }
      }
   }

   private static NPCDirectOrderState.Ref containerRef(IsoGridSquare var0, IsoObject var1, ItemContainer var2, int var3, int var4) {
      FactionBase.StorageAssignment var5 = assignmentFor(var2);
      if (var5 != null) {
         return storageRef(var5);
      } else {
         NPCDirectOrderState.Ref var6 = new NPCDirectOrderState.Ref(var0.getX(), var0.getY(), var0.getZ(), clip(var2.getType(), 160));
         var6.objectIndex = var3;
         var6.containerIndex = var4;
         var6.containerType = var2.getType();
         var6.spriteName = var1.getSpriteName() == null ? "" : var1.getSpriteName();
         return var6;
      }
   }

   private static NPCDirectOrderState.Ref waterSourceRef(IsoObject var0) {
      IsoGridSquare var1 = var0 != null ? var0.getSquare() : null;
      require(var1 != null && var1.getObjects() != null, tr("StorageChanged", "That water source is no longer available."));
      int var2 = -1;

      for (int var3 = 0; var3 < var1.getObjects().size(); var3++) {
         if (var1.getObjects().get(var3) == var0) {
            var2 = var3;
            break;
         }
      }

      require(var2 >= 0, tr("StorageChanged", "That water source is no longer available."));
      String var5 = var0.getObjectName();
      NPCDirectOrderState.Ref var4 = new NPCDirectOrderState.Ref(var1.getX(), var1.getY(), var1.getZ(), clip(var5 != null ? var5 : "water source", 160));
      var4.objectIndex = var2;
      var4.containerType = "water_source";
      var4.spriteName = var0.getSpriteName() == null ? "" : var0.getSpriteName();
      return var4;
   }

   private static IsoObject resolveWaterSource(NPCDirectOrderState.Ref var0) {
      IsoGridSquare var1 = square(var0);
      if (var0 != null && "water_source".equals(var0.containerType) && var1 != null && var1.getObjects() != null) {
         if (var0.objectIndex >= 0 && var0.objectIndex < var1.getObjects().size()) {
            IsoObject var2 = var1.getObjects().get(var0.objectIndex);
            if (SafehouseWaterSourceAccess.isSafeDrinkingSource(var2)) {
               return var2;
            }
         }

         for (int var5 = 0; var5 < var1.getObjects().size(); var5++) {
            IsoObject var3 = var1.getObjects().get(var5);
            String var4 = var3.getSpriteName() == null ? "" : var3.getSpriteName();
            if (var0.spriteName.equals(var4) && SafehouseWaterSourceAccess.isSafeDrinkingSource(var3)) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   static boolean waterFixtureQuery(String var0) {
      String var1 = normalize(var0);
      return var1.matches("(?:this |that )?(?:sink|faucet|tap|water|water source|drinking source)") || var1.equals("there");
   }

   private static NPCDirectOrderState.Ref visibleWaterSource(IsoPlayer var0, IsoNPC var1, String var2, NPCDirectOrderController.Context var3) {
      boolean var4 = normalize(var2).matches("(?:this|that)(?: .*)?") || normalize(var2).equals("there");
      require(!var4 || var3 != null, tr("PointAgain", "Face the water source and try again."));
      NPCDirectOrderState.Ref var5 = null;
      float var6 = Float.MAX_VALUE;
      int var7 = (int)var0.getX();
      int var8 = (int)var0.getY();
      int var9 = (int)var0.getZ();
      byte var10 = 12;
      int var11 = var4 ? var3.there.x : var7 - var10;
      int var12 = var4 ? var3.there.x : var7 + var10;
      int var13 = var4 ? var3.there.y : var8 - var10;
      int var14 = var4 ? var3.there.y : var8 + var10;

      for (int var15 = var11; var15 <= var12; var15++) {
         for (int var16 = var13; var16 <= var14; var16++) {
            NPCDirectOrderState.Ref var17 = new NPCDirectOrderState.Ref(var15, var16, var4 ? var3.there.z : var9, "water source");
            IsoGridSquare var18 = square(var17);
            if (var18 != null && var18.getObjects() != null && !var18.getObjects().isEmpty() && visible(var0, var17)) {
               for (int var19 = 0; var19 < var18.getObjects().size(); var19++) {
                  IsoObject var20 = var18.getObjects().get(var19);
                  if (SafehouseWaterSourceAccess.isSafeDrinkingSource(var20) && NPCContainerAccess.bestReachableObjectInteractionPoint(var1, var20) != null) {
                     float var21 = distanceSq(var1, var17);
                     if (var21 < var6) {
                        var5 = waterSourceRef(var20);
                        var6 = var21;
                     }
                  }
               }
            }
         }
      }

      require(var5 != null, tr("ContainerNotVisible", "I cannot identify a reachable safe water source."));
      return var5;
   }

   private static NPCDirectOrderState.Ref assignedWaterSource(IsoNPC var0) {
      SafehouseWaterSourceAccess.SourceCandidate var1 = base() != null
         ? SafehouseWaterSourceAccess.nearestUsableSource(base(), var0, null, SafehouseWaterSourceAccess.Usage.DRINKING)
         : null;
      require(var1 != null, tr("StorageChanged", "I cannot find a reachable assigned potable water source."));
      return waterSourceRef(var1.object);
   }

   private static IsoGridSquare square(NPCDirectOrderState.Ref var0) {
      return var0 == null ? null : NavGrid.getSquare(var0.x, var0.y, var0.z);
   }

   private static boolean visible(IsoPlayer var0, NPCDirectOrderState.Ref var1) {
      if (var0 != null && var1 != null && square(var1) != null && (int)var0.getZ() == var1.z) {
         float var2 = var0.getX() - var1.x - 0.5F;
         float var3 = var0.getY() - var1.y - 0.5F;
         if (var2 * var2 + var3 * var3 > 144.0F) {
            return false;
         } else {
            try {
               TestResults var4 = LosUtil.lineClear(var0.getCell(), (int)var0.getX(), (int)var0.getY(), (int)var0.getZ(), var1.x, var1.y, var1.z, false);
               return var4 != TestResults.Blocked
                  && var4 != TestResults.ClearThroughClosedDoor
                  && (var2 * var2 + var3 * var3 < 4.0F || var0.getDotWithForwardDirection(var1.x + 0.5F, var1.y + 0.5F) >= -0.35F);
            } catch (Throwable var5) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   static boolean deictic(String var0) {
      String var1 = normalize(var0);
      return var1.matches("^(?:this|that|these|those)\\b.*")
         || var1.matches(".*\\b(?:it|them|him|her|he|she)\\b.*")
         || Arrays.asList(
               "it",
               "them",
               "him",
               "her",
               "he",
               "she",
               "there",
               "this",
               "that",
               "this one",
               "that one",
               "this container",
               "that container",
               "this storage",
               "that storage",
               "this car",
               "that car",
               "that zombie",
               "this zombie"
            )
            .contains(var1);
   }

   private static NPCDirectOrderState.Ref visibleContainer(IsoPlayer var0, String var1, NPCDirectOrderController.Context var2) {
      ArrayList var3 = new ArrayList();
      int var4 = 0;
      int var5 = (int)var0.getX();
      int var6 = (int)var0.getY();
      int var7 = (int)var0.getZ();
      byte var8 = 12;

      for (int var9 = var5 - var8; var9 <= var5 + var8; var9++) {
         for (int var10 = var6 - var8; var10 <= var6 + var8; var10++) {
            IsoGridSquare var11 = NavGrid.getSquare(var9, var10, var7);
            if ((!deictic(var1) || var2 != null && var2.there.x == var9 && var2.there.y == var10 && var2.there.z == var7)
               && var11 != null
               && var11.getObjects() != null
               && !var11.getObjects().isEmpty()
               && visible(var0, new NPCDirectOrderState.Ref(var9, var10, var7, ""))) {
               for (int var12 = 0; var12 < var11.getObjects().size(); var12++) {
                  IsoObject var13 = var11.getObjects().get(var12);

                  for (int var14 = 0; var14 < var13.getContainerCount(); var14++) {
                     ItemContainer var15 = var13.getContainerByIndex(var14);
                     if (var15 != null && !var15.isCorpse() && var15.getCharacter() == null && var15.getVehicle() == null) {
                        NPCDirectOrderState.Ref var16 = containerRef(var11, var13, var15, var12, var14);
                        FactionBase.StorageAssignment var17 = assignment(var16.key);
                        int var18 = deictic(var1) ? 3 : matchScore(withoutFactDetail(var1), var16.label, var16.containerType, var13.getName());
                        if (var17 != null && storageMatches(var17, var1)) {
                           var18 = Math.max(var18, 2);
                        }

                        if (var18 > var4) {
                           var4 = var18;
                           var3.clear();
                        }

                        if (var18 > 0 && var18 == var4) {
                           var3.add(var16);
                        }
                     }
                  }
               }
            }
         }
      }

      require(!var3.isEmpty(), tr("ContainerNotVisible", "I cannot identify that visible container. Face it and name it again."));
      require(var3.size() == 1, tr("ContainerAmbiguous", "Several containers match. Face the specific one and say this container."));
      return (NPCDirectOrderState.Ref)var3.get(0);
   }

   private static NPCDirectOrderState.Ref resolveLocation(String var0, IsoPlayer var1, IsoNPC var2, NPCDirectOrderController.Context var3) {
      String var4 = normalize(var0).replaceFirst(" please$", "");
      if (var4.equals("self")) {
         return tile(var2, "current position");
      } else if (!var4.equals("here") && !var4.equals("me")) {
         if (deictic(var4)) {
            require(var3 != null && visible(var1, var3.there), tr("PointAgain", "I cannot identify there. Face the destination and try again."));
            return var3.there;
         } else {
            ArrayList<NPCDirectOrderState.Ref> var5 = new ArrayList();
            FactionBase var6 = base();
            if (var6 != null) {
               NPCDirectOrderState.Ref var7 = new NPCDirectOrderState.Ref(var6.claimX, var6.claimY, var6.claimZ, var6.name == null ? "safehouse" : var6.name);
               if (safehouseDestination(var4)) {
                  return var7;
               }

               var5.add(var7);

               for (FactionBase.StorageAssignment var9 : var6.storageAssignments) {
                  if (storageMatches(var9, var4)) {
                     var5.add(storageRef(var9));
                  }
               }

               for (int var18 = 0; var18 < var6.farmingAreas.size(); var18++) {
                  FactionBase.FarmingArea var23 = var6.farmingAreas.get(var18);
                  var5.add(new NPCDirectOrderState.Ref((var23.minX + var23.maxX) / 2, (var23.minY + var23.maxY) / 2, var23.z, "farm " + (var18 + 1)));
               }

               if (var6.lumberArea != null) {
                  FactionBase.LumberArea var19 = var6.lumberArea;
                  var5.add(new NPCDirectOrderState.Ref((var19.minX + var19.maxX) / 2, (var19.minY + var19.maxY) / 2, var19.z, "lumber area"));
                  if (var19.hasDropSite) {
                     var5.add(new NPCDirectOrderState.Ref(var19.dropSiteX, var19.dropSiteY, var19.dropSiteZ, "lumber drop point"));
                  }
               }
            }

            for (IsoNPC var20 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (!var20.isDead() && !var20.isPhaseSuspended() && NPCManager.isPlayerFactionMember(var20)) {
                  var5.add(tile(var20, name(var20)));
               }
            }

            var5.addAll(LLMAwareness.namedActionPlaces(var4));

            try {
               WorldMapSymbols var16 = MapItem.getSingleton().getSymbols();

               for (int var21 = 0; var21 < var16.getSymbolCount(); var21++) {
                  WorldMapBaseSymbol var24 = var16.getSymbolByIndex(var21);
                  if (var24 instanceof WorldMapTextSymbol && var24.isUserDefined()) {
                     WorldMapTextSymbol var10 = (WorldMapTextSymbol)var24;
                     if (matchScore(var4, var10.getTranslatedText(), var10.getUntranslatedText()) != 0) {
                        Field var11 = WorldMapBaseSymbol.class.getDeclaredField("x");
                        Field var12 = WorldMapBaseSymbol.class.getDeclaredField("y");
                        var11.setAccessible(true);
                        var12.setAccessible(true);
                        var5.add(new NPCDirectOrderState.Ref((int)var11.getFloat(var10), (int)var12.getFloat(var10), 0, clip(var10.getTranslatedText(), 160)));
                     }
                  }
               }
            } catch (LinkageError | ReflectiveOperationException var14) {
               log(var14);
            }

            ArrayList<NPCDirectOrderState.Ref> var17 = new ArrayList();
            int var22 = 0;

            for (NPCDirectOrderState.Ref var28 : var5) {
               int var31 = Math.max(matchScore(var4, var28.label), LLMAwareness.namedActionPlaceScore(var4, var28.label));
               if (!var28.key.isEmpty() && storageMatches(assignment(var28.key), var4)) {
                  var31 = Math.max(var31, 2);
               }

               if (var31 > var22) {
                  var22 = var31;
                  var17.clear();
               }

               if (var31 > 0 && var31 == var22) {
                  var17.add(var28);
               }
            }

            require(!var17.isEmpty(), tr("PlaceUnknown", "I do not know a place named %1.", var4));
            if (var17.size() > 1 && !storageCategory(normalizeStorageQuery(var4)).isEmpty() && var17.stream().allMatch(var0x -> !var0x.key.isEmpty())) {
               var17.sort(Comparator.comparingDouble(var1x -> distanceSq(var2, var1x)));

               for (NPCDirectOrderState.Ref var30 : var17) {
                  try {
                     reachableContainer(var2, var30);
                     return var30;
                  } catch (NPCDirectOrderController.Rejected var13) {
                  }
               }

               throw new NPCDirectOrderController.Rejected(tr("NoPath", "I cannot find a walkable route to that destination."));
            } else if (var17.size() <= 1) {
               return (NPCDirectOrderState.Ref)var17.get(0);
            } else {
               ArrayList var26 = new ArrayList();

               for (NPCDirectOrderState.Ref var32 : var17) {
                  var26.add(var32.label);
               }

               require(
                  new HashSet(var26).size() == var26.size(),
                  tr("PlaceAmbiguous", "Several places share that name. Use a distinct map note or face the destination.")
               );
               throw new NPCDirectOrderController.Choice("location", var26, var26);
            }
         }
      } else {
         return var3 != null ? var3.here : tile(var1, "here");
      }
   }

   private static void reachable(IsoNPC var0, NPCDirectOrderState.Ref var1) {
      require(square(var1) != null, tr("NotLoaded", "That destination is not loaded. Get closer first."));
      NPCMoveTargets.Point var2 = !var1.containerType.isEmpty()
         ? reachableContainer(var0, var1)
         : NPCMoveTargets.resolveInteractionPoint(var0, var1.x, var1.y, var1.z, true);
      require(
         var2 != null && NPCPathfinder.canPlanRoute(var0, (int)var0.getX(), (int)var0.getY(), (int)var0.getZ(), (int)var2.x, (int)var2.y, var2.z),
         tr("NoPath", "I cannot find a walkable route to that destination.")
      );
   }

   private static NPCMoveTargets.Point reachableContainer(IsoNPC var0, NPCDirectOrderState.Ref var1) {
      require(square(var1) != null, tr("NotLoaded", "That destination is not loaded. Get closer first."));
      ItemContainer var2 = resolveContainer(var1);
      require(var2 != null, tr("StorageMissing", "That container is no longer available."));
      NPCMoveTargets.Point var3 = NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var2);
      require(var3 != null, tr("NoPath", "I cannot find a walkable route to that destination."));
      return var3;
   }

   private static boolean claimed(FactionBase var0, NPCDirectOrderState.Ref var1) {
      for (FactionBase.Area var3 : var0.areas) {
         if (var1.x >= var3.minX && var1.x <= var3.maxX && var1.y >= var3.minY && var1.y <= var3.maxY) {
            return true;
         }
      }

      return false;
   }

   static NPCDirectOrderController.WeaponKit weaponKit(String var0) {
      Matcher var1 = WEAPON_KIT.matcher(normalize(var0));
      if (!var1.matches()) {
         var1 = SINGLE_WEAPON_ACCESSORY.matcher(normalize(var0));
         if (!var1.matches()) {
            return null;
         } else {
            String var6 = var1.group(2);
            return new NPCDirectOrderController.WeaponKit(cleanItemQuery(var1.group(1)), 1, var6.startsWith("mag") || var6.startsWith("clip"));
         }
      } else {
         int var2 = Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(var1.group(2)) + 1;
         if (var2 == 0) {
            try {
               var2 = Integer.parseInt(var1.group(2));
            } catch (NumberFormatException var4) {
               return null;
            }
         }

         if (var2 >= 1 && var2 <= 100) {
            String var3 = var1.group(3);
            return new NPCDirectOrderController.WeaponKit(cleanItemQuery(var1.group(1)), var2, var3.startsWith("mag") || var3.startsWith("clip"));
         } else {
            return null;
         }
      }
   }

   static String cleanItemQuery(String var0) {
      Matcher var1 = Pattern.compile(".*\\(([^()]+\\.[^()]+)\\)$").matcher(var0 == null ? "" : var0.trim());
      if (var1.matches()) {
         return var1.group(1).toLowerCase(Locale.ROOT);
      } else {
         String var2 = normalize(var0).replaceFirst("^(?:this|that|these|those|loose|my|your|a|an|the) ", "");
         return var2.equals("it") ? "weapon" : var2.replaceFirst(" (?:gun|firearm|weapon)$", "");
      }
   }

   static List<String> splitItemQueries(String var0) {
      String var1 = var0 == null ? "" : var0.trim();
      String[] var2 = var1.split("\\s*(?:,|&|\\band\\b)\\s*");
      if (var2.length < 2) {
         return Collections.singletonList(cleanItemQuery(var1));
      } else {
         ArrayList var3 = new ArrayList();

         for (String var7 : var2) {
            String var8 = cleanItemQuery(var7);
            if (var8.isEmpty()) {
               return Collections.singletonList(cleanItemQuery(var1));
            }

            var3.add(var8);
         }

         return var3;
      }
   }

   private static LinkedHashMap<String, List<NPCDirectOrderController.Found>> matchingItemTypes(
      List<NPCDirectOrderController.Found> var0, String var1, LLMActionProposal var2, IsoNPC var3, IsoPlayer var4, boolean var5
   ) {
      LinkedHashMap<String, List<Found>> var6 = new LinkedHashMap();
      String var7 = itemCategory(var1);
      boolean var8 = normalize(var1).matches(".*\\b(?:mags?|magazines?|clips?)\\b.*");
      Set var9 = var8 ? NPCAmmoCatalog.magazineTypes(var1) : Collections.emptySet();
      int var10 = 0;

      for (NPCDirectOrderController.Found var12 : var0) {
         InventoryItem var13 = var12.item;
         int var14 = var7.isEmpty()
            ? itemMatchScore(var1, var13.getFullType(), var13.getDisplayName(), var13.getName(), var13.getType())
            : (matchesItemCategory(var13, var7) ? 1 : 0);
         if (!var9.isEmpty()) {
            var14 = var9.contains(var13.getFullType()) ? 3 : 0;
         }

         if (var8 && !isMagazine(var13)) {
            var14 = 0;
         }

         if (var2.type == LLMActionProposal.Type.CONSUME && var14 == 0 && SelfCareCoordinator.isSafeDirectedConsumable(var3, var2.mode, var2.item, var13)) {
            var14 = 1;
         }

         if (var14 > 0 && var5 && var4 != null && (var4.getPrimaryHandItem() == var13 || var4.getSecondaryHandItem() == var13)) {
            var14 += 4;
         }

         if (var14 > var10 && !var2.all) {
            var10 = var14;
            var6.clear();
         }

         if (var14 > 0 && (var2.all || var14 == var10)) {
            var6.computeIfAbsent(var13.getFullType(), var0x -> new ArrayList<>()).add(var12);
         }
      }

      return var6;
   }

   static String itemCategory(String var0) {
      String var1 = normalize(var0);
      switch (var1) {
         case "food":
         case "foods":
         case "groceries":
            return "FOOD";
         case "medicine":
         case "medicines":
         case "meds":
         case "medical":
         case "medical supplies":
            return "MEDICAL";
         case "ammo":
         case "ammunition":
         case "bullets":
         case "rounds":
            return "AMMO";
         case "magazine":
         case "magazines":
         case "mag":
         case "mags":
            return "AMMO_MAGAZINES";
         case "tool":
         case "tools":
            return "TOOLS";
         case "materials":
         case "material":
         case "building materials":
         case "mats":
            return "MATERIALS";
         case "clothing":
         case "clothes":
            return "CLOTHING";
         case "weapon":
         case "weapons":
            return "WEAPONS";
         case "gun":
         case "guns":
         case "firearm":
         case "firearms":
            return "WEAPONS_FIREARMS";
         case "book":
         case "books":
            return "BOOKS";
         case "drink":
         case "drinks":
         case "beverages":
            return "FOOD_DRINKS";
         case "bag":
         case "bags":
         case "backpacks":
            return "GEAR_BAGS";
         default:
            return "";
      }
   }

   static boolean explicitEquipmentTransfer(LLMActionProposal var0, InventoryItem var1) {
      if (var0.type != LLMActionProposal.Type.GIVE && var0.type != LLMActionProposal.Type.FETCH && var0.type != LLMActionProposal.Type.TRANSFER) {
         return false;
      } else {
         for (NPCDirectOrderController.ItemRequest var3 : itemRequests(var0)) {
            if (!var3.query.isEmpty()
               && itemCategory(var3.query).isEmpty()
               && itemMatchScore(var3.query, var1.getFullType(), var1.getDisplayName(), var1.getName(), var1.getType()) > 0) {
               return true;
            }
         }

         return false;
      }
   }

   static boolean matchesItemCategory(InventoryItem var0, String var1) {
      if (var1.equals("AMMO_MAGAZINES")) {
         return isMagazine(var0);
      } else if (var1.equals("WEAPONS")) {
         return var0 instanceof HandWeapon;
      } else if (var1.equals("WEAPONS_FIREARMS")) {
         return var0 instanceof HandWeapon && ((HandWeapon)var0).isRanged();
      } else {
         String var2 = SafehouseHaulerJob.classifyRole(var0);
         return var1.equals("AMMO") ? !isMagazine(var0) && (var2.equals("AMMO") || var2.startsWith("AMMO_")) : var2.equals(var1) || var2.startsWith(var1 + "_");
      }
   }

   static List<NPCDirectOrderController.ItemRequest> itemRequests(LLMActionProposal var0) {
      List<String> var1 = splitItemQueries(var0.item);
      ArrayList var2 = new ArrayList();

      for (String var4 : var1) {
         Matcher var5 = Pattern.compile("^(all|every|\\d+|one|two|three|four|five|six|seven|eight|nine|ten)\\s+(?:of\\s+)?(.+)$").matcher(var4);
         int var6 = var1.size() == 1 ? var0.quantity : 1;
         boolean var7 = var0.all;
         String var8 = var4;
         if (var5.matches()) {
            String var9 = var5.group(1);
            var8 = cleanItemQuery(var5.group(2));
            if (!var9.equals("all") && !var9.equals("every")) {
               var6 = Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(var9) + 1;
               if (var6 == 0) {
                  try {
                     var6 = Integer.parseInt(var9);
                  } catch (NumberFormatException var11) {
                     var6 = 0;
                  }
               }
            } else {
               var7 = true;
            }
         }

         require(var6 > 0 && var6 <= 1000 && !var8.isEmpty(), tr("BeSpecific", "Give me a more specific item name."));
         var2.add(new NPCDirectOrderController.ItemRequest(var8, var6, var7));
      }

      return var2;
   }

   static List<NPCDirectOrderController.Found> selectLogisticsItems(List<NPCDirectOrderController.Found> var0, LLMActionProposal var1) {
      return selectLogisticsItems(var0, var1, null, null, false);
   }

   private static List<NPCDirectOrderController.Found> selectLogisticsItems(
      List<NPCDirectOrderController.Found> var0, LLMActionProposal var1, IsoNPC var2, IsoPlayer var3, boolean var4
   ) {
      ArrayList var5 = new ArrayList();
      Set var6 = Collections.newSetFromMap(new IdentityHashMap());
      List var7 = itemRequests(var1);

      for (int var8 = 0; var8 < var7.size(); var8++) {
         NPCDirectOrderController.ItemRequest var9 = (NPCDirectOrderController.ItemRequest)var7.get(var8);
         LinkedHashMap<String, List<Found>> var10 = matchingItemTypes(var0, var9.query, var1, var2, var3, var4);
         require(!var10.isEmpty(), tr("ItemMissing", "I don't see any %1 there.", var9.query));
         if (var10.size() > 1 && !var9.all && itemCategory(var9.query).isEmpty()) {
            ArrayList var18 = new ArrayList();
            ArrayList var20 = new ArrayList();

            for (Entry var24 : var10.entrySet()) {
               var18.add(((NPCDirectOrderController.Found)((List)var24.getValue()).get(0)).item.getDisplayName() + " (" + (String)var24.getKey() + ")");
               StringJoiner var25 = new StringJoiner(" and ");

               for (int var16 = 0; var16 < var7.size(); var16++) {
                  NPCDirectOrderController.ItemRequest var17 = (NPCDirectOrderController.ItemRequest)var7.get(var16);
                  var25.add((var17.all ? "all " : var17.count + " ") + (var16 == var8 ? (String)var24.getKey() : var17.query));
               }

               var20.add(var25.toString());
            }

            require(var20.size() <= 12, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
            throw new NPCDirectOrderController.Choice("item", var18, var20);
         }

         Set var11 = Collections.newSetFromMap(new IdentityHashMap());

         for (List<NPCDirectOrderController.Found> var13 : var10.values()) {
            for (NPCDirectOrderController.Found var15 : var13) {
               var11.add(var15.item);
            }
         }

         int var19 = 0;

         for (NPCDirectOrderController.Found var23 : var0) {
            if (var11.contains(var23.item) && !var6.contains(var23.item)) {
               var6.add(var23.item);
               var5.add(var23);
               if (!var9.all && ++var19 == var9.count) {
                  break;
               }
            }
         }

         require(var19 > 0 && (var9.all || var19 == var9.count), tr("Insufficient", "Only %1 matching items are available.", var19));
      }

      require(var5.size() <= 1000, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
      return var5;
   }

   static boolean weaponAccessoryMatches(HandWeapon var0, InventoryItem var1, boolean var2) {
      if (var0 != null && var1 != null && var1 != var0) {
         String var3 = var2 ? var0.getMagazineType() : (var0.getAmmoType() != null ? var0.getAmmoType().getItemKey() : "");
         return weaponAccessoryTypeMatches(var3, var1.getFullType(), var1.getType());
      } else {
         return false;
      }
   }

   static boolean weaponAccessoryTypeMatches(String var0, String var1, String var2) {
      if (var0 == null || var0.isEmpty()) {
         return false;
      } else if (!var0.equalsIgnoreCase(var1) && !var0.equalsIgnoreCase(var2)) {
         int var3 = var0.lastIndexOf(46);
         return var3 >= 0 && var0.substring(var3 + 1).equalsIgnoreCase(var2);
      } else {
         return true;
      }
   }

   private static float transferWeight(InventoryItem var0, int var1) {
      int var2 = Math.max(1, var0.getCount());
      return Math.max(0.0F, var0.getUnequippedWeight()) * (var1 > 0 && var1 < var2 ? (float)var1 / var2 : 1.0F);
   }

   private static void collect(ItemContainer var0, NPCDirectOrderState.Ref var1, List<NPCDirectOrderController.Found> var2, Set<ItemContainer> var3) {
      if (var0 != null && var3.add(var0) && SafehouseStorageAccess.allowsTaking(var0)) {
         for (InventoryItem var5 : var0.getItems()) {
            if (var5 != null) {
               var2.add(new NPCDirectOrderController.Found(var5, var1));
               if (var5 instanceof InventoryContainer) {
                  collect(((InventoryContainer)var5).getInventory(), var1, var2, var3);
               }
            }
         }
      }
   }

   private static List<InventoryItem> allItems(ItemContainer var0) {
      ArrayList<NPCDirectOrderController.Found> var1 = new ArrayList();
      collect(var0, null, var1, Collections.newSetFromMap(new IdentityHashMap<>()));
      ArrayList var2 = new ArrayList(var1.size());

      for (NPCDirectOrderController.Found var4 : var1) {
         var2.add(var4.item);
      }

      return var2;
   }

   private static void resolveResupplyCargo(
      IsoPlayer var0, IsoNPC var1, LLMActionProposal var2, NPCDirectOrderController.Context var3, NPCDirectOrderState var4
   ) {
      var4.resolvedMode = "carried";
      var4.summary = clip(
         tr("SummaryActor", "%1: %2", name(var1), tr("ResupplySummary", "resupply %1", var2.item.isEmpty() ? tr("Magazines", "magazines") : var2.item)), 720
      );
      ArrayList<NPCDirectOrderController.Found> var5 = new ArrayList();
      Set var6 = Collections.newSetFromMap(new IdentityHashMap());
      boolean var7 = false;
      boolean var8 = false;
      boolean var9 = false;
      boolean var10 = false;

      for (FactionBase.StorageAssignment var12 : matchingStorages(var2.source)) {
         var7 = true;
         if (!var12.allowTakingItems) {
            var9 = true;
         } else {
            NPCDirectOrderState.Ref var13 = storageRef(var12);
            if (square(var13) == null) {
               var10 = true;
            } else {
               var8 = true;
               collect(SafehouseStorageAccess.resolveStorage(var12), var13, var5, var6);
            }
         }
      }

      require(var7 || var2.source.isEmpty(), tr("NoStorage", "I cannot find that assigned storage."));
      if (!var8 && !var2.source.isEmpty()) {
         require(!var9, tr("Protected", "Taking items from that storage is disabled."));
         require(!var10, tr("NotLoaded", "That destination is not loaded. Get closer first."));
      }

      var5.removeIf(
         var1x -> reservedByOther(var1, var1x.item) || reservedByJob(var1, var1x) || NPCItemTransferExecutor.isProtectedEquippedItem(var1, var1x.item)
      );
      ArrayList var14 = new ArrayList<>(allItems(var1.getInventory()));

      for (NPCDirectOrderController.Found var17 : var5) {
         var14.add(var17.item);
      }

      String var16 = resolveMagazineType(var2.item, var14);
      if (!var16.isEmpty()) {
         var4.proposal = var2.withWord("item", var16);
      }

      var4.cargo.clear();
      ArrayList var18 = new ArrayList();

      for (InventoryItem var21 : allItems(var1.getInventory())) {
         var18.add(new NPCDirectOrderController.Found(var21, null));
      }

      var5.sort(Comparator.comparingDouble(var1x -> distanceSq(var1, var1x.source)));
      var18.addAll(var5);
      List<NPCDirectOrderController.Found> var20 = selectResupplyMagazines(var18, var16, var2.all ? var18.size() : var2.quantity);
      require(var20.size() <= 1000, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
      require(var2.all || var20.size() >= var2.quantity, tr("Insufficient", "Only %1 matching items are available.", var20.size()));

      for (NPCDirectOrderController.Found var24 : var20) {
         require(!reservedByOther(var1, var24.item) && !reservedByJob(var1, var24), tr("ItemChanged", "An item in that order is no longer available."));
         NPCDirectOrderState.Cargo var25 = new NPCDirectOrderState.Cargo();
         var25.id = var24.item.getID();
         var25.fullType = var24.item.getFullType();
         var25.source = var24.source;
         var25.acquired = var24.source == null;
         var4.cargo.add(var25);
      }

      require(!var4.cargo.isEmpty(), tr("ResupplyNoMags", "I am not carrying any magazine of that type."));
      if (var4.cargo.stream().anyMatch(var0x -> !var0x.acquired)) {
         var4.resolvedMode = "magazines";
      } else {
         String var23 = pendingMagazineAmmo(var1, var4);
         addAmmoCargo(var4, var5, var23, allItems(var1.getInventory()));
         if (var4.cargo.stream().anyMatch(var0x -> !var0x.acquired)) {
            var4.resolvedMode = "ammo";
         }
      }

      validateCargoCapacity(var1, var4);
   }

   static List<NPCDirectOrderController.Found> selectResupplyMagazines(List<NPCDirectOrderController.Found> var0, String var1, int var2) {
      ArrayList var3 = new ArrayList();
      Set var4 = Collections.newSetFromMap(new IdentityHashMap());

      for (NPCDirectOrderController.Found var6 : var0) {
         if (var3.size() >= var2) {
            break;
         }

         if (isMagazine(var6.item) && (var1.isEmpty() || var1.equals(var6.item.getFullType())) && var4.add(var6.item)) {
            var3.add(var6);
         }
      }

      return var3;
   }

   private static void validateCargoCapacity(IsoNPC var0, NPCDirectOrderState var1) {
      float var2 = 0.0F;

      for (NPCDirectOrderState.Cargo var4 : var1.cargo) {
         if (!var4.acquired && !var4.delivered) {
            InventoryItem var5 = sourceItem(var4);
            require(var5 != null, tr("ItemChanged", "An item in that order is no longer available."));
            var2 += transferWeight(var5, var4.amount);
         }
      }

      require(var0.getInventory().getCapacityWeight() + var2 <= var0.getInventory().getEffectiveCapacity(var0), tr("Full", "I do not have room to carry that."));
   }

   static void addAmmoCargo(NPCDirectOrderState var0, List<NPCDirectOrderController.Found> var1, String var2) {
      addAmmoCargo(var0, var1, var2, Collections.emptyList());
   }

   static void addAmmoCargo(NPCDirectOrderState var0, List<NPCDirectOrderController.Found> var1, String var2, List<InventoryItem> var3) {
      var var4 = ammoNeeds(var2);
      HashSet var5 = new HashSet();

      for (NPCDirectOrderState.Cargo var7 : var0.cargo) {
         var5.add(var7.id);
      }

      Set var19 = Collections.newSetFromMap(new IdentityHashMap());

      for (Entry var8 : var4.entrySet()) {
         String var9 = (String)var8.getKey();
         NPCDirectOrderController.AmmoNeed var10 = (NPCDirectOrderController.AmmoNeed)var8.getValue();
         long var11 = var10.rounds;

         for (InventoryItem var14 : var3) {
            Integer var15 = var10.boxes.get(var14.getFullType());
            if (var15 != null && var19.add(var14)) {
               var11 -= (long)Math.max(1, var14.getCount()) * var15.intValue();
            }
         }

         for (int var21 = 0; var21 < 2 && var11 > 0L; var21++) {
            for (NPCDirectOrderController.Found var23 : var1) {
               if (var11 <= 0L) {
                  break;
               }

               InventoryItem var16 = var23.item;
               Integer var17 = var21 == 0 ? (var16.getFullType().equals(var9) ? 1 : null) : var10.boxes.get(var16.getFullType());
               if (var17 != null && var5.add(var16.getID())) {
                  require(var0.cargo.size() < 1000, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
                  NPCDirectOrderState.Cargo var18 = new NPCDirectOrderState.Cargo();
                  var18.id = var16.getID();
                  var18.fullType = var16.getFullType();
                  var18.source = var23.source;
                  var18.supply = true;
                  var18.amount = (int)Math.min((var11 + var17.intValue() - 1L) / var17.intValue(), (long)Math.max(1, var16.getCount()));
                  var11 -= (long)var17.intValue() * var18.amount;
                  var0.cargo.add(var18);
               }
            }
         }
      }
   }

   private static Map<String, NPCDirectOrderController.AmmoNeed> ammoNeeds(String var0) {
      LinkedHashMap<String, AmmoNeed> var1 = new LinkedHashMap();
      if (var0 != null && !var0.isEmpty()) {
         for (String var5 : var0.split(";")) {
            String[] var6 = var5.split(":");
            if (var6.length >= 2) {
               try {
                  int var7 = Integer.parseInt(var6[1]);
                  if (var7 > 0 && !var6[0].isEmpty()) {
                     NPCDirectOrderController.AmmoNeed var8 = var1.computeIfAbsent(var6[0], var0x -> new NPCDirectOrderController.AmmoNeed());
                     var8.rounds = Math.max(var8.rounds, var7);
                     int var9 = var6.length >= 4 ? Integer.parseInt(var6[3]) : 0;
                     if (var6.length >= 4 && !var6[2].isEmpty() && var9 > 0) {
                        var8.boxes.put(var6[2], var9);
                     }
                  }
               } catch (NumberFormatException var10) {
               }
            }
         }

         return var1;
      } else {
         return var1;
      }
   }

   private static boolean isMagazine(InventoryItem var0) {
      return var0 != null && !(var0 instanceof HandWeapon) && var0.getMaxAmmo() > 0 && var0.getAmmoType() != null;
   }

   private static int carriedMagazineCount(IsoNPC var0, String var1) {
      int var2 = 0;

      for (InventoryItem var4 : allItems(var0.getInventory())) {
         if (isMagazine(var4) && (var1.isEmpty() || var1.equals(var4.getFullType()))) {
            var2++;
         }
      }

      return var2;
   }

   static Object rangedActionFunction(KahluaTable var0, String var1) {
      Object var2 = var0 != null ? var0.rawget("NPCFW_RangedActions") : null;
      Object var3 = var2 instanceof KahluaTable ? ((KahluaTable)var2).rawget(var1) : null;
      return var3 != null ? var3 : (var0 != null ? var0.rawget("NPCFW_RangedActions_" + var1) : null);
   }

   private static String magazineSelection(NPCDirectOrderState var0) {
      StringBuilder var1 = new StringBuilder(";");

      for (NPCDirectOrderState.Cargo var3 : var0.cargo) {
         if (!var3.supply && !var3.delivered) {
            var1.append(var3.id).append(';');
         }
      }

      return var1.toString();
   }

   private static String pendingMagazineAmmo(IsoNPC var0, NPCDirectOrderState var1) {
      Object var2 = rangedActionFunction(LuaManager.env, "pendingMagazineAmmo");
      require(var2 != null && LuaManager.thread != null && LuaManager.caller != null, tr("Unavailable", "I cannot verify that order right now."));
      LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var0, var1.proposal.item, magazineSelection(var1));
      require(var3 != null && var3.isSuccess() && var3.size() > 0, tr("Unavailable", "I cannot verify that order right now."));
      return String.valueOf(var3.get(0));
   }

   static int pendingRoundCount(String var0) {
      long var1 = 0L;

      for (NPCDirectOrderController.AmmoNeed var4 : ammoNeeds(var0).values()) {
         var1 += var4.rounds;
      }

      return (int)Math.min(2147483647L, var1);
   }

   private static void collectVisibleGround(IsoPlayer var0, String var1, NPCDirectOrderController.Context var2, List<NPCDirectOrderController.Found> var3) {
      int var4 = (int)var0.getX();
      int var5 = (int)var0.getY();
      int var6 = (int)var0.getZ();
      byte var7 = 12;

      for (int var8 = var4 - var7; var8 <= var4 + var7; var8++) {
         for (int var9 = var5 - var7; var9 <= var5 + var7; var9++) {
            NPCDirectOrderState.Ref var10 = new NPCDirectOrderState.Ref(var8, var9, var6, "ground");
            if (!deictic(var1) || var2 != null && var2.there.x == var8 && var2.there.y == var9 && var2.there.z == var6) {
               IsoGridSquare var11 = square(var10);
               if (var11 != null && var11.getWorldObjects() != null && !var11.getWorldObjects().isEmpty() && visible(var0, var10)) {
                  for (IsoWorldInventoryObject var13 : var11.getWorldObjects()) {
                     if (var13 != null && var13.getItem() != null) {
                        var3.add(new NPCDirectOrderController.Found(var13.getItem(), var10));
                     }
                  }
               }
            }
         }
      }
   }

   private static void resolveCargo(IsoPlayer var0, IsoNPC var1, LLMActionProposal var2, NPCDirectOrderController.Context var3, NPCDirectOrderState var4) {
      if (var2.type == LLMActionProposal.Type.CONSUME
         && var2.mode.equals("drink")
         && consumeGoal(var2)
         && !var2.source.isEmpty()
         && waterFixtureQuery(var2.source)) {
         var4.destination = visibleWaterSource(var0, var1, var2.source, var3);
         var4.resolvedMode = "water_source";
      } else {
         ArrayList<NPCDirectOrderController.Found> var5 = new ArrayList();
         Set var6 = Collections.newSetFromMap(new IdentityHashMap());
         IsoPlayer var7 = inventoryOwner(var2.source, var0, var1);
         if (var7 != null) {
            require(
               var7.isAlive() && var7.getCurrentSquare() != null && (!(var7 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var7)),
               tr("RecipientMissing", "The item owner is no longer available.")
            );
            collect(var7.getInventory(), var7 == var1 ? null : characterRef(var7), var5, var6);
         } else if (var2.type != LLMActionProposal.Type.GIVE && (var2.type != LLMActionProposal.Type.STORE || !var2.source.isEmpty())) {
            if (var2.type == LLMActionProposal.Type.PICKUP || var2.type == LLMActionProposal.Type.STORE && groundItemSource(var2.source)) {
               require(
                  var2.type == LLMActionProposal.Type.STORE || var2.source.isEmpty() || deictic(var2.source) || groundItemSource(var2.source),
                  tr("GroundSource", "Name a visible ground item, or face it and say there.")
               );
               collectVisibleGround(var0, var2.source, var3, var5);
            } else {
               boolean var8 = false;
               boolean var9 = false;
               boolean var10 = false;
               if (var2.type == LLMActionProposal.Type.LOADOUT
                  || var2.type == LLMActionProposal.Type.CONSUME
                  || var2.type == LLMActionProposal.Type.READ
                  || var2.type == LLMActionProposal.Type.FETCH && var2.source.isEmpty()) {
                  collect(var1.getInventory(), null, var5, var6);
               }

               boolean var11 = var2.type == LLMActionProposal.Type.CONSUME && NPCManager.isActivePartyMember(var1) && var2.source.isEmpty();

               for (FactionBase.StorageAssignment var13 : var11 ? Collections.<FactionBase.StorageAssignment>emptyList() : matchingStorages(var2.source)) {
                  var8 = true;
                  if (!var13.allowTakingItems) {
                     var9 = true;
                  } else {
                     NPCDirectOrderState.Ref var14 = storageRef(var13);
                     if (square(var14) == null) {
                        var10 = true;
                     } else {
                        collect(SafehouseStorageAccess.resolveStorage(var13), var14, var5, var6);
                     }
                  }
               }

               if (!var8 && !var2.source.isEmpty() && var2.type != LLMActionProposal.Type.TRANSFER) {
                  NPCDirectOrderState.Ref var41 = visibleContainer(var0, var2.source, var3);
                  ItemContainer var44 = resolveContainer(var41);
                  require(SafehouseStorageAccess.allowsTaking(var44), tr("Protected", "Taking items from that storage is disabled."));
                  collect(var44, var41, var5, var6);
               } else if (var5.isEmpty() && !var11) {
                  require(!var9, tr("Protected", "Taking items from that storage is disabled."));
                  require(!var10, tr("NotLoaded", "That destination is not loaded. Get closer first."));
                  require(var8, tr("NoStorage", "I cannot find that assigned storage."));
               }
            }
         } else {
            collect(var1.getInventory(), null, var5, var6);
         }

         int var35 = var5.size();
         var5.removeIf(
            var2x -> NPCItemTransferExecutor.isProtectedEquippedItem(var1, var2x.item) && !explicitEquipmentTransfer(var2, var2x.item)
               || reservedByOther(var1, var2x.item)
               || reservedByJob(var1, var2x)
               || var2.type == LLMActionProposal.Type.LOADOUT && var2x.item.isFavorite()
               || var2.type == LLMActionProposal.Type.READ && (!(var2x.item instanceof Literature) || !SafehouseLeisureSystem.canRead(var1, var2x.item))
               || !var2x.item.getFullType().equals(clip(var2x.item.getFullType(), 160))
         );
         if (var2.type == LLMActionProposal.Type.CONSUME) {
            var5.removeIf(var2x -> !SelfCareCoordinator.isSafeDirectedConsumable(var1, var2.mode, var2.item, var2x.item));
         }

         NPCDirectOrderController.WeaponKit var36 = var2.type == LLMActionProposal.Type.LOADOUT && var2.quantity > 1
            ? new NPCDirectOrderController.WeaponKit(var2.item, var2.quantity, true)
            : weaponKit(var2.item);
         if (var36 != null && var2.isLogistics()) {
            boolean var37 = false;

            for (NPCDirectOrderController.Found var42 : var5) {
               if (var42.item instanceof HandWeapon
                  && itemMatchScore(var36.item, var42.item.getFullType(), var42.item.getDisplayName(), var42.item.getName(), var42.item.getType()) > 0) {
                  var37 = true;
               }
            }

            if (!var37) {
               var36 = null;
            }
         }

         String var38 = var36 != null ? var36.item : cleanItemQuery(var2.item);
         boolean var40 = normalize(var2.item).matches("^(?:this|that|my|your|it)(?: |$).*");
         LinkedHashMap<String, List<Found>> var43 = matchingItemTypes(
            var5, var38, var2, var1, (IsoPlayer)(var7 != null ? var7 : (var2.type == LLMActionProposal.Type.GIVE ? var1 : null)), var40
         );
         if (var43.isEmpty() && var2.type == LLMActionProposal.Type.STORE && var2.source.isEmpty()) {
            ArrayList<Found> var45 = new ArrayList();
            collectVisibleGround(var0, "", var3, var45);
            var45.removeIf(var1x -> reservedByOther(var1, var1x.item) || reservedByJob(var1, var1x));
            var5.addAll(var45);
            var35 = var5.size();
            var43 = matchingItemTypes(var5, var38, var2, var1, var7, var40);
         }

         if (var43.isEmpty() && var2.type == LLMActionProposal.Type.STORE) {
            StringBuilder var46 = new StringBuilder();

            for (NPCDirectOrderController.Found var15 : var5) {
               if (var46.length() >= 600) {
                  break;
               }

               var46.append(clip(var15.item.getFullType(), 80)).append('|');
            }

            System.out
               .println(
                  "[NPCFW] Item resolution: actor="
                     + var1.getNPCId()
                     + " item="
                     + clip(var2.item, 120)
                     + " query="
                     + clip(var38, 120)
                     + " source="
                     + clip(var2.source, 80)
                     + " collected="
                     + var35
                     + " eligible="
                     + var5.size()
                     + " candidates="
                     + var46
               );
         }

         if (var43.isEmpty() && var2.type == LLMActionProposal.Type.CONSUME && var2.mode.equals("drink") && consumeGoal(var2) && var2.source.isEmpty()) {
            var4.destination = assignedWaterSource(var1);
            var4.resolvedMode = "assigned_water_source";
         } else {
            ArrayList<NPCDirectOrderController.Found> var47 = new ArrayList();
            ArrayList var49 = new ArrayList();
            if (var2.isLogistics() && var36 == null) {
               var5.sort(Comparator.comparingDouble(var1x -> var1x.source == null ? -1.0 : distanceSq(var1, var1x.source)));
               var47.addAll(selectLogisticsItems(var5, var2, var1, var7, var40));
               if (var2.type == LLMActionProposal.Type.PICKUP && var2.target.isEmpty() && var2.all) {
                  ArrayList var50 = new ArrayList();

                  for (NPCDirectOrderController.Found var17 : var47) {
                     var50.add(var17.item);
                  }

                  float var57 = var1.getInventory().getEffectiveCapacity(var1) - var1.getInventory().getCapacityWeight();
                  int var65 = fittingCount(var50, var57);
                  require(var65 > 0, tr("Full", "I do not have room to carry that."));
                  if (var65 < var47.size()) {
                     var47.subList(var65, var47.size()).clear();
                     var4.result = "PARTIAL";
                  }
               }

               for (NPCDirectOrderController.Found var58 : var47) {
                  var49.add(0);
               }
            }

            require(!var43.isEmpty() || !var47.isEmpty(), tr("ItemMissing", "I don't see any %1 there.", var2.item));
            if (var2.type == LLMActionProposal.Type.CONSUME && consumeGoal(var2)) {
               ArrayList var52 = new ArrayList();

               for (List var66 : var43.values()) {
                  var52.addAll(var66);
               }

               var52.sort(
                  Comparator.<NPCDirectOrderController.Found>comparingDouble(var1x -> consumePreference(var2.mode, var1x.item))
                     .reversed()
                     .thenComparing(var0x -> var0x.item.getFullType())
                     .thenComparingInt(var0x -> var0x.item.getID())
               );
               NPCDirectOrderController.Found var60 = (NPCDirectOrderController.Found)var52.get(0);
               var43.clear();
               var43.put(var60.item.getFullType(), new ArrayList<>(Collections.singletonList(var60)));
            }

            if (var47.isEmpty() && var43.size() > 1) {
               ArrayList var56 = new ArrayList();
               ArrayList var64 = new ArrayList();

               for (Entry var78 : var43.entrySet()) {
                  var56.add(((NPCDirectOrderController.Found)((List)var78.getValue()).get(0)).item.getDisplayName() + " (" + (String)var78.getKey() + ")");
                  var64.add(
                     var36 != null && var2.type != LLMActionProposal.Type.LOADOUT
                        ? (String)var78.getKey() + " along with " + var36.amount + (var36.magazines ? " magazines" : " ammunition")
                        : (String)var78.getKey()
                  );
               }

               require(var64.size() <= 12, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
               throw new NPCDirectOrderController.Choice("item", var56, var64);
            } else {
               if (var47.isEmpty()) {
                  List<Found> var53 = (List)var43.values().iterator().next();
                  var53.sort(
                     var2.type == LLMActionProposal.Type.LOADOUT
                        ? Comparator.<NPCDirectOrderController.Found>comparingInt(var0x -> var0x.item.getCondition())
                           .reversed()
                           .thenComparingDouble(var1x -> var1x.source == null ? 0.0 : distanceSq(var1, var1x.source))
                        : Comparator.comparingDouble(var1x -> var1x.source == null ? 0.0 : distanceSq(var1, var1x.source))
                  );
                  if (var36 != null) {
                     require(
                        !var2.all
                           && (var2.type == LLMActionProposal.Type.LOADOUT || var2.quantity == 1)
                           && ((NPCDirectOrderController.Found)var53.get(0)).item instanceof HandWeapon,
                        tr("ItemMissing", "I don't see any %1 there.", var2.item)
                     );
                  }

                  int var61 = var2.type == LLMActionProposal.Type.CONSUME ? 1 : (var36 != null ? 1 : (var2.all ? Math.min(20, var53.size()) : var2.quantity));
                  require(var53.size() >= var61, tr("Insufficient", "Only %1 matching items are available.", var53.size()));
                  if (var2.all) {
                     float var67 = var1.getInventory().getEffectiveCapacity(var1) - var1.getInventory().getCapacityWeight();

                     int var18;
                     for (var18 = 0; var18 < var61; var18++) {
                        NPCDirectOrderController.Found var19 = (NPCDirectOrderController.Found)var53.get(var18);
                        float var20 = var19.source == null ? 0.0F : transferWeight(var19.item, 0);
                        if (var19.source != null && var67 < var20) {
                           break;
                        }

                        var67 -= var20;
                     }

                     var61 = var18;
                     require(var18 > 0, tr("Full", "I do not have room to carry that."));
                  }

                  for (int var68 = 0; var68 < var61; var68++) {
                     var47.add((NPCDirectOrderController.Found)var53.get(var68));
                     var49.add(0);
                  }
               }

               if (var36 != null) {
                  HandWeapon var54 = (HandWeapon)((NPCDirectOrderController.Found)var47.get(0)).item;
                  int var62 = var36.amount;
                  int var69 = 0;
                  ArrayList<NPCDirectOrderController.Found> var74 = new ArrayList(var5);
                  var74.sort(Comparator.comparingDouble(var1x -> var1x.source == null ? 0.0 : distanceSq(var1, var1x.source)));

                  for (NPCDirectOrderController.Found var83 : var74) {
                     if (weaponAccessoryMatches(var54, var83.item, var36.magazines)) {
                        int var21 = Math.max(1, var83.item.getCount());
                        var69 += var21;
                        if (var62 > 0) {
                           int var22 = Math.min(var21, var62);
                           var47.add(var83);
                           var49.add(var22);
                           var62 -= var22;
                        }
                     }
                  }

                  require(var62 == 0, tr("Insufficient", "Only %1 matching items are available.", var69));
               }

               float var55 = 0.0F;
               HashSet var63 = new HashSet();

               for (int var70 = 0; var70 < var47.size(); var70++) {
                  NPCDirectOrderController.Found var75 = (NPCDirectOrderController.Found)var47.get(var70);
                  InventoryItem var80 = var75.item;
                  if (var75.source != null) {
                     var55 += transferWeight(var80, (Integer)var49.get(var70));
                     if (var63.add(var75.source.key + ":" + var75.source.x + ":" + var75.source.y + ":" + var75.source.z)) {
                        reachable(var1, var75.source);
                     }
                  }

                  NPCDirectOrderState.Cargo var84 = new NPCDirectOrderState.Cargo();
                  var84.id = var80.getID();
                  var84.fullType = var80.getFullType();
                  var84.source = var75.source;
                  var84.amount = (Integer)var49.get(var70);
                  var84.acquired = var75.source == null;
                  var4.cargo.add(var84);
               }

               require(
                  var2.isLogistics() || var55 == 0.0F || var1.getInventory().getCapacityWeight() + var55 <= var1.getInventory().getEffectiveCapacity(var1),
                  tr("Full", "I do not have room to carry that.")
               );
               if (var2.type == LLMActionProposal.Type.STORE && groundDestination(var2.destination)) {
                  var4.resolvedMode = "drop_ground";
                  var4.destination = tile(var1, "ground");
               } else if (var2.type == LLMActionProposal.Type.STORE || var2.type == LLMActionProposal.Type.TRANSFER) {
                  require(base() != null, tr("NoBase", "Claim a safehouse first."));
                  List<FactionBase.StorageAssignment> var71 = matchingStorages(var2.destination);
                  HashMap<Object, Float> var76 = new HashMap();
                  String var81 = tr("NoDestination", "I cannot find a compatible assigned destination with room.");

                  for (int var85 = 0; var85 < var4.cargo.size(); var85++) {
                     NPCDirectOrderState.Cargo var87 = var4.cargo.get(var85);
                     InventoryItem var90 = ((NPCDirectOrderController.Found)var47.get(var85)).item;
                     FactionBase.StorageAssignment var23 = null;
                     float var24 = Float.MAX_VALUE;
                     String var25 = SafehouseHaulerJob.classifyRole(var90);
                     float var26 = transferWeight(var90, var87.amount);
                     boolean var27 = false;
                     boolean var28 = false;

                     for (FactionBase.StorageAssignment var30 : var71) {
                        String var31 = SafehouseStorageAccess.storageKey(var30);
                        if ((var87.source == null || !var87.source.key.equals(var31)) && SafehouseStorageAccess.acceptsItem(var30, var90)) {
                           var27 = true;
                           ItemContainer var32 = SafehouseStorageAccess.resolveStorage(var30);
                           if (var32 != null) {
                              var28 = true;
                              if (SafehouseStorageAccess.storageCanAccept(var32, var90, var1)) {
                                 float var33 = var32.getEffectiveCapacity(var1) - var32.getCapacityWeight() - var76.getOrDefault(var31, 0.0F);
                                 if (!(var33 < var26)) {
                                    float var34 = distanceSq(var1, storageRef(var30));
                                    if (SafehouseStorageAccess.betterDestination(var30, var25, var34, var23, var24)) {
                                       var23 = var30;
                                       var24 = var34;
                                    }
                                 }
                              }
                           }
                        }
                     }

                     if (var23 == null) {
                        var81 = var71.isEmpty()
                           ? tr("NoStorage", "I cannot find that assigned storage.")
                           : (
                              !var27
                                 ? tr("StorageRejectsItem", "That assigned storage does not accept %1.", var90.getDisplayName())
                                 : (
                                    !var28
                                       ? tr("NotLoaded", "That destination is not loaded. Get closer first.")
                                       : tr("NoDestination", "I cannot find a compatible assigned destination with room.")
                                 )
                           );
                        if (!var2.all) {
                           throw new NPCDirectOrderController.Rejected(var81);
                        }

                        var4.cargo.remove(var85);
                        var47.remove(var85--);
                        var4.result = "PARTIAL";
                     } else {
                        var87.destination = storageRef(var23);
                        String var92 = var87.destination.key;
                        var76.put(var92, var76.getOrDefault(var92, 0.0F) + var26);
                        if (var63.add("destination:" + var92)) {
                           reachableContainer(var1, var87.destination);
                        }
                     }
                  }

                  require(!var4.cargo.isEmpty(), var81);
                  var4.destination = var4.cargo.get(0).destination;
               } else if (keepAcquiredItems(var2, var7 == var0)) {
                  var4.resolvedMode = "keep_acquired";
               } else if (var2.type != LLMActionProposal.Type.LOADOUT
                  && var2.type != LLMActionProposal.Type.CONSUME
                  && var2.type != LLMActionProposal.Type.READ) {
                  var4.recipientId = recipient(var2.target, var0, var1);
               }

               if (!var4.resolvedMode.equals("drop_ground") && !var4.cargo.stream().anyMatch(var0x -> var0x.destination != null)) {
                  IsoPlayer var72 = var4.destination == null ? character(var4.recipientId) : null;
                  ItemContainer var77 = var2.type != LLMActionProposal.Type.LOADOUT
                        && var2.type != LLMActionProposal.Type.CONSUME
                        && var2.type != LLMActionProposal.Type.READ
                        && !var4.resolvedMode.equals("keep_acquired")
                     ? (var4.destination != null ? resolveContainer(var4.destination) : var72.getInventory())
                     : var1.getInventory();
                  float var82 = var77.getEffectiveCapacity((IsoGameCharacter)(var72 != null ? var72 : var1)) - var77.getCapacityWeight();

                  int var86;
                  for (var86 = 0; var86 < var4.cargo.size(); var86++) {
                     float var88 = transferWeight(((NPCDirectOrderController.Found)var47.get(var86)).item, var4.cargo.get(var86).amount);
                     if (var88 > var82) {
                        break;
                     }

                     var82 -= var88;
                  }

                  require(var86 == var4.cargo.size(), tr("DeliveryCapacity", "The destination does not have room for that delivery."));
                  if ((var2.type == LLMActionProposal.Type.LOADOUT || var2.type == LLMActionProposal.Type.CONSUME || var2.type == LLMActionProposal.Type.READ)
                     && NPCManager.isActivePartyMember(var1)) {
                     for (NPCDirectOrderState.Cargo var91 : var4.cargo) {
                        if (var91.source != null) {
                           var4.location = tile(var0, name(var0));
                           break;
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean consumeGoal(LLMActionProposal var0) {
      String var1 = normalize(var0.item);
      return var0.mode.equals("eat") && Arrays.asList("", "food", "meal", "something", "anything", "filling").contains(var1)
         || var0.mode.equals("drink") && Arrays.asList("", "drink", "something", "water").contains(var1)
         || var0.mode.equals("medicine") && Arrays.asList("", "medicine", "medication").contains(var1);
   }

   private static double consumePreference(String var0, InventoryItem var1) {
      if (var0.equals("eat") && var1 instanceof Food) {
         return Math.max(0.0F, -((Food)var1).getHungerChange());
      } else {
         if (var0.equals("drink")) {
            if (var1.getFluidContainer() != null) {
               return var1.getFluidContainer().getAmount();
            }

            if (var1 instanceof Food) {
               return Math.max(0.0F, -((Food)var1).getThirstChange());
            }
         }

         return Math.max(0.0F, var1.getCurrentUsesFloat());
      }
   }

   static int fittingCount(List<InventoryItem> var0, float var1) {
      int var2 = 0;

      for (InventoryItem var4 : var0) {
         float var5 = Math.max(0.0F, var4.getUnequippedWeight());
         if (var5 > var1) {
            break;
         }

         var1 -= var5;
         var2++;
      }

      return var2;
   }

   public static boolean reservedByOther(IsoPlayer var0, InventoryItem var1) {
      if (var1 == null) {
         return false;
      } else {
         String var2 = var0 instanceof IsoNPC ? ((IsoNPC)var0).getNPCId() : "";

         for (NPCData var4 : NPCManager.getInstance().getAllNPCData()) {
            NPCDirectOrderState var5 = var4.directOrder;
            if (!var4.isDead && var5 != null && !var2.equals(var4.npcId)) {
               for (NPCDirectOrderState.Cargo var7 : var5.cargo) {
                  InventoryItem var8 = var1;

                  while (!var7.delivered && var8 != null) {
                     if (var7.id == var8.getID() && var7.fullType.equals(var8.getFullType())) {
                        return true;
                     }

                     ItemContainer var9 = var8.getContainer();
                     var8 = var9 == null ? null : var9.getContainingItem();
                  }

                  if (!var7.delivered
                     && var1 instanceof InventoryContainer
                     && findItem(((InventoryContainer)var1).getInventory(), var7.id, var7.fullType) != null) {
                     return true;
                  }
               }
            }
         }

         return false;
      }
   }

   static InventoryItem findItem(ItemContainer var0, int var1, String var2) {
      InventoryItem var3 = var0 == null ? null : var0.getItemWithIDRecursiv(var1);
      return var3 != null && var2.equals(var3.getFullType()) ? var3 : null;
   }

   private static InventoryItem sourceItem(NPCDirectOrderState.Cargo var0) {
      if (var0.source == null) {
         return null;
      } else {
         IsoPlayer var1 = sourceCharacter(var0.source);
         if (var1 != null) {
            return findItem(var1.getInventory(), var0.id, var0.fullType);
         } else if (!var0.source.containerType.isEmpty()) {
            return findItem(resolveContainer(var0.source), var0.id, var0.fullType);
         } else {
            IsoGridSquare var2 = square(var0.source);
            if (var2 != null) {
               for (IsoWorldInventoryObject var4 : var2.getWorldObjects()) {
                  InventoryItem var5 = var4.getItem();
                  if (var5 != null && var5.getID() == var0.id && var0.fullType.equals(var5.getFullType())) {
                     return var5;
                  }
               }
            }

            return null;
         }
      }
   }

   private static void reconcileCargo(IsoNPC var0, NPCDirectOrderState var1) {
      IsoPlayer var2 = character(var1.recipientId);
      checkpointCargo(var1, var0.getInventory(), var2 != null ? var2.getInventory() : resolveContainer(var1.destination));
      if (var1.resolvedMode.equals("drop_ground")) {
         for (NPCDirectOrderState.Cargo var4 : var1.cargo) {
            if (!var4.delivered && floorItem(var1.destination, var4.id, var4.fullType) != null) {
               var4.delivered = true;
            }
         }
      }
   }

   private static InventoryItem floorItem(NPCDirectOrderState.Ref var0, int var1, String var2) {
      IsoGridSquare var3 = square(var0);
      if (var3 != null) {
         for (IsoWorldInventoryObject var5 : var3.getWorldObjects()) {
            InventoryItem var6 = var5 != null ? var5.getItem() : null;
            if (var6 != null && var6.getID() == var1 && var2.equals(var6.getFullType())) {
               return var6;
            }
         }
      }

      return null;
   }

   static void checkpointCargo(NPCDirectOrderState var0, ItemContainer var1, ItemContainer var2) {
      checkpointCargo(var0, var1, var2, NPCDirectOrderController::resolveContainer);
   }

   static void checkpointCargo(NPCDirectOrderState var0, ItemContainer var1, ItemContainer var2, Function<NPCDirectOrderState.Ref, ItemContainer> var3) {
      for (NPCDirectOrderState.Cargo var5 : var0.cargo) {
         if (!var5.delivered) {
            if (findItem(var1, var5.id, var5.fullType) != null) {
               var5.acquired = true;
            } else if (var5.acquired && findItem(var5.destination != null ? (ItemContainer)var3.apply(var5.destination) : var2, var5.id, var5.fullType) != null
               )
             {
               var5.delivered = true;
            }
         }
      }
   }

   static void orderCargoForDelivery(NPCDirectOrderState var0, ItemContainer var1) {
      HashMap<Object, Integer> var2 = new HashMap();

      for (NPCDirectOrderState.Cargo var4 : var0.cargo) {
         InventoryItem var5 = findItem(var1, var4.id, var4.fullType);
         ItemContainer var6 = var5 != null ? var5.getContainer() : null;
         int var7 = 0;

         while (var6 != null && var6 != var1 && var7 < 32) {
            var7++;
            InventoryItem var8 = var6.getContainingItem();
            var6 = var8 != null ? var8.getContainer() : null;
         }

         var2.put(var4.id, var7);
      }

      var0.cargo.sort(Comparator.<NPCDirectOrderState.Cargo>comparingInt(var1x -> var2.getOrDefault(var1x.id, 0)).reversed());
   }

   private static boolean reservedByJob(IsoNPC var0, NPCDirectOrderController.Found var1) {
      FactionBase.StorageAssignment var2 = var1.source == null ? null : assignment(var1.source.key);
      return SafehouseFoodSystem.isItemReservedByOther(var0, var2, var1.item) || SafehouseHaulerJob.isItemReservedByOther(var0, var2, var1.item);
   }

   private static String recipe(IsoNPC var0, String var1) {
      KahluaTable var2 = (KahluaTable)SafehouseCookRequestScanner.scan(var0).rawget("recipes");
      ArrayList var3 = new ArrayList();
      ArrayList var4 = new ArrayList();
      int var5 = 0;

      for (int var6 = 1; var2 != null && var2.rawget((double)var6) instanceof KahluaTable; var6++) {
         KahluaTable var7 = (KahluaTable)var2.rawget((double)var6);
         if (Boolean.TRUE.equals(var7.rawget("enabled"))) {
            String var8 = String.valueOf(var7.rawget("id"));
            String var9 = String.valueOf(var7.rawget("name"));
            int var10 = itemMatchScore(var1, var8, var9, String.valueOf(var7.rawget("outputName")));
            if (var10 > var5) {
               var5 = var10;
               var3.clear();
               var4.clear();
            }

            if (var10 > 0 && var10 == var5) {
               var3.add(var9);
               var4.add(var8);
            }
         }
      }

      require(!var4.isEmpty(), tr("RecipeMissing", "That recipe is not currently available to this cook."));
      if (var4.size() > 1) {
         throw new NPCDirectOrderController.Choice("item", var3, var4);
      } else {
         return (String)var4.get(0);
      }
   }

   private static String firearm(IsoNPC var0, String var1) {
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      int var4 = 0;

      for (GuardArmoryScanner.FirearmOption var6 : GuardArmoryScanner.scan(var0.getNPCId()).getFirearms()) {
         int var7 = matchScore(var1, var6.getFullType(), var6.getDisplayName());
         if (var7 > var4) {
            var4 = var7;
            var2.clear();
            var3.clear();
         }

         if (var7 > 0 && var7 == var4) {
            var2.add(var6.getDisplayName());
            var3.add(var6.getFullType());
         }
      }

      require(!var3.isEmpty(), tr("FirearmMissing", "That firearm is not available in our armory."));
      if (var3.size() > 1) {
         throw new NPCDirectOrderController.Choice("item", var2, var3);
      } else {
         return (String)var3.get(0);
      }
   }

   private static FactionBase.FarmingArea farm(String var0) {
      require(base() != null && !base().farmingAreas.isEmpty(), tr("NoFarm", "Define a farming area first."));
      ArrayList var1 = base().farmingAreas;
      if (var0.isEmpty() && var1.size() == 1) {
         return (FactionBase.FarmingArea)var1.get(0);
      } else {
         for (int var2 = 0; var2 < var1.size(); var2++) {
            if (normalize(var0).equals("farm " + (var2 + 1))) {
               return (FactionBase.FarmingArea)var1.get(var2);
            }
         }

         ArrayList var4 = new ArrayList();

         for (int var3 = 0; var3 < var1.size(); var3++) {
            var4.add("farm " + (var3 + 1));
         }

         throw new NPCDirectOrderController.Choice("location", var4, var4);
      }
   }

   private static String crop(String var0) {
      if (normalize(var0).equals("auto")) {
         return "AUTO";
      } else {
         ArrayList var1 = new ArrayList();
         ArrayList var2 = new ArrayList();
         int var3 = 0;

         for (FarmingCatalog.CropDefinition var5 : FarmingCatalog.getInstance().snapshot().crops) {
            int var6 = matchScore(var0, var5.id, var5.displayName);
            if (var6 > var3) {
               var3 = var6;
               var1.clear();
               var2.clear();
            }

            if (var6 > 0 && var6 == var3) {
               var1.add(var5.displayName);
               var2.add(var5.id);
            }
         }

         require(!var2.isEmpty(), tr("CropMissing", "That crop is not in the farming catalog."));
         if (var2.size() > 1) {
            throw new NPCDirectOrderController.Choice("item", var1, var2);
         } else {
            return (String)var2.get(0);
         }
      }
   }

   static String storageRoles(String var0) {
      ArrayList var1 = new ArrayList();

      for (String var5 : var0.split("[,;|]")) {
         String var6 = normalize(var5).replace(' ', '_').toUpperCase(Locale.ROOT);
         String var7 = SafehouseManager.normalizeStorageRole(var6);
         if (var7.equals("GENERAL") && !var6.equals("GENERAL") && roleDefinitions() != null) {
            KahluaTableIterator var8 = roleDefinitions().iterator();

            while (var8.advance()) {
               String var9 = String.valueOf(var8.getKey());
               if (matchScore(var5, roleLabel(var9)) == 3) {
                  var7 = var9;
                  break;
               }
            }
         }

         require(
            !var7.equals("GENERAL") || var6.equals("GENERAL") || matchScore(var5, roleLabel("GENERAL")) == 3,
            tr("RoleUnknown", "Unknown storage category: %1.", var5)
         );
         var1.add(var7);
      }

      require(!var1.isEmpty(), tr("RoleUnknown", "Unknown storage category: %1.", var0));
      return String.join(",", var1);
   }

   private static IsoMovingObject resolveHostile(IsoNPC var0, String var1, NPCDirectOrderController.Context var2) {
      ArrayList var3 = new ArrayList();
      ArrayList<IsoMovingObject> var4 = new ArrayList();
      ArrayList var5 = new ArrayList();

      for (IsoZombie var7 : var0.getCell().getZombieList()) {
         NPCDirectOrderState.Ref var8 = tile(var7, "zombie");
         if (LLMAwareness.visibleActor(var0, var7) && validHostile(var0, var7)) {
            var4.add(var7);
            if (deictic(var1) && var2 != null && var8.x == var2.there.x && var8.y == var2.there.y && var8.z == var2.there.z) {
               var5.add(var7);
            }
         }
      }

      if (var5.size() == 1) {
         var3.add((IsoMovingObject)var5.get(0));
      } else if (deictic(var1) || normalize(var1).matches(".*\\b(?:zombie|zombies|zed|zeds|infected|walker|fucker|deadhead|rotter|hostile|enemy)\\b.*")) {
         for (IsoMovingObject var11 : var4) {
            if (directionMatches(var1, var11.getX() - var0.getX(), var11.getY() - var0.getY())) {
               var3.add(var11);
            }
         }
      }

      for (IsoNPC var12 : NPCManager.getInstance().getPhasedInNPCs()) {
         if (validHostile(var0, var12) && LLMAwareness.visibleActor(var0, var12) && (deictic(var1) || matchScore(var1, name(var12)) > 0)) {
            var3.add(var12);
         }
      }

      require(var3.size() == 1, tr("HostileTarget", "Name one currently visible hostile. Friendly, neutral, and player targets are not allowed."));
      return (IsoMovingObject)var3.get(0);
   }

   static boolean directionMatches(String var0, float var1, float var2) {
      String var3 = normalize(var0);
      boolean var4 = var3.matches(".*\\bwest\\b.*");
      boolean var5 = var3.matches(".*\\beast\\b.*");
      boolean var6 = var3.matches(".*\\bnorth\\b.*");
      boolean var7 = var3.matches(".*\\bsouth\\b.*");
      return (!var4 || var1 < 0.0F) && (!var5 || var1 > 0.0F) && (!var6 || var2 < 0.0F) && (!var7 || var2 > 0.0F);
   }

   private static boolean validHostile(IsoNPC var0, IsoMovingObject var1) {
      return var1 != null
         && (
            var1 instanceof IsoZombie
               || var1 instanceof IsoNPC
                  && !((IsoNPC)var1).isLocalPlayer()
                  && !NPCManager.isPlayerFactionMember((IsoNPC)var1)
                  && NPCFactionRelations.isHostile(var0, (IsoNPC)var1)
         )
         && CombatTargetState.isCombatAttackable(var1);
   }

   private static String hostileId(IsoMovingObject var0, boolean var1) {
      if (var0 instanceof IsoNPC) {
         return "npc:" + ((IsoNPC)var0).getNPCId();
      } else if (!(var0 instanceof IsoZombie)) {
         return "";
      } else {
         KahluaTable var2 = ((IsoZombie)var0).getModData();
         Object var3 = var2.rawget("npcfw.directOrderTarget");
         if (!(var3 instanceof String) && var1) {
            var3 = UUID.randomUUID().toString();
            var2.rawset("npcfw.directOrderTarget", var3);
         }

         return var3 instanceof String ? "zombie:" + var3 : "";
      }
   }

   private static IsoMovingObject hostile(IsoNPC var0, String var1) {
      if (var1.startsWith("npc:")) {
         return NPCManager.getInstance().getNPC(var1.substring(4));
      } else {
         for (IsoZombie var3 : var0.getCell().getZombieList()) {
            if (var1.equals(hostileId(var3, false))) {
               return var3;
            }
         }

         return null;
      }
   }

   static String vehicleQuery(String var0) {
      return normalize(withoutFactDetail(var0)).replaceFirst("^(?:this|that|the|my|our|your|a|an) ", "");
   }

   static String withoutFactDetail(String var0) {
      return (var0 == null ? "" : var0.split(",", 2)[0]).replaceAll("\\(\\d+ visible\\)", " ").replaceAll("(?i)\\s+about \\d+ tiles?\\b.*$", "").trim();
   }

   static boolean genericVehicleQuery(String var0) {
      return var0.matches("|car|vehicle|truck|van|ride");
   }

   private static boolean seatFree(IsoNPC var0, BaseVehicle var1, boolean var2) {
      return var2 ? !VehicleAccess.isSeatOccupied(var1, 0) : VehicleAccess.findAvailableSeat(var0, var1, Collections.singleton(0)) >= 0;
   }

   private static BaseVehicle resolveVehicle(IsoPlayer var0, IsoNPC var1, String var2, boolean var3, NPCDirectOrderController.Context var4) {
      String var5 = vehicleQuery(var2);
      boolean var6 = genericVehicleQuery(var5);
      if (var6 && var0.getVehicle() != null) {
         return var0.getVehicle();
      } else {
         boolean var7 = deictic(var2) && var4 != null;
         BaseVehicle var8 = null;
         float var9 = Float.MAX_VALUE;
         boolean var10 = false;

         for (BaseVehicle var12 : var0.getCell().getVehicles()) {
            NPCDirectOrderState.Ref var13 = tile(var12, var12.getScriptName());
            if (visible(var0, var13)) {
               boolean var14 = var7 && Math.abs(var13.x - var4.there.x) <= 2 && Math.abs(var13.y - var4.there.y) <= 2;
               boolean var15 = var14
                  || (
                     var6
                        ? !var12.isBurntOrSmashed()
                        : matchScore(
                              var5, var12.getScriptName(), var12.getVehicleType(), LLMAwareness.vehicleName(var12), LLMAwareness.vehicleDescription(var12)
                           )
                           > 0
                  );

               for (IsoNPC var17 : NPCManager.getInstance().getPhasedInNPCs()) {
                  if (NPCManager.isPlayerFactionMember(var17) && var17.getVehicle() == var12 && matchScore(var2, name(var17)) > 0) {
                     var15 = true;
                  }
               }

               if (var15) {
                  var10 = true;
                  if (seatFree(var1, var12, var3)) {
                     float var18 = distanceSq(var1, var13) - (var14 ? 1000000.0F : 0.0F);
                     if (var18 < var9) {
                        var8 = var12;
                        var9 = var18;
                     }
                  }
               }
            }
         }

         require(var10, tr("VehicleUnknown", "I cannot identify one visible vehicle. Face it or name its party occupant."));
         require(var8 != null, tr("NoSeat", "There is no usable free seat."));
         return var8;
      }
   }

   private static BaseVehicle resolveDriveVehicle(IsoPlayer var0, IsoNPC var1) {
      BaseVehicle var2 = var1.getVehicle();
      requireDriverRole(var2 != null, var2 != null && var2.isDriver(var1));
      if (usableDriverSeat(var1, var2)) {
         return var2;
      } else {
         BaseVehicle var3 = var0 != null ? var0.getVehicle() : null;
         if (usableDriverSeat(var1, var3)) {
            return var3;
         } else {
            BaseVehicle var4 = null;
            float var5 = Float.MAX_VALUE;

            for (BaseVehicle var7 : var1.getCell().getVehicles()) {
               if (usableDriverSeat(var1, var7) && visible(var0, tile(var7, ""))) {
                  float var8 = distanceSq(var1, tile(var7, ""));
                  if (var8 < var5) {
                     var4 = var7;
                     var5 = var8;
                  }
               }
            }

            require(var4 != null, tr("VehicleUnknown", "I cannot identify a usable nearby vehicle."));
            return var4;
         }
      }
   }

   static void requireDriverRole(boolean var0, boolean var1) {
      require(!var0 || var1, tr("PassengerCannotDrive", "I'm in a passenger seat. I need to move to the driver's seat before I can drive."));
   }

   private static boolean usableDriverSeat(IsoNPC var0, BaseVehicle var1) {
      if (var0 != null && var1 != null) {
         try {
            return var1.isOperational() && (var1.isDriver(var0) || var0.getVehicle() == null && !VehicleAccess.isSeatOccupied(var1, 0));
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static float distanceSq(IsoMovingObject var0, NPCDirectOrderState.Ref var1) {
      float var2 = var0.getX() - var1.x - 0.5F;
      float var3 = var0.getY() - var1.y - 0.5F;
      return var2 * var2 + var3 * var3;
   }

   private static void validateResolved(IsoPlayer var0, NPCDirectOrderState var1, boolean var2) {
      require(onAuthorityThread() && isEnabled(), tr("Disabled", "NPC actions are disabled or unavailable on this client."));
      require(
         var0 != null && var0.isAlive() && var1.issuerId.equals(LLMConversationService.speakerIdentity(var0)),
         tr("IssuerChanged", "The person who gave that order is no longer available.")
      );
      IsoNPC var3 = actorById(var1.actorId);
      require(var3 != var0 && !var3.isAsleep(), tr("BusyActor", "That survivor is sleeping or player-controlled."));
      LLMActionProposal var4 = var1.proposal;
      HashSet var5 = new HashSet();
      requireOrderRole(var3, var4.type);
      require(var3.getVehicle() == null || !requiresOnFoot(var4), tr("ExitFirst", "I need to exit the vehicle before doing that."));
      if (!var1.recipientId.isEmpty()) {
         IsoPlayer var6 = character(var1.recipientId);
         require(var6 != null && var6.isAlive() && var6.getCurrentSquare() != null, tr("RecipientMissing", "The recipient is no longer available."));
         if (var6 instanceof IsoNPC) {
            require(NPCManager.isPlayerFactionMember((IsoNPC)var6), tr("RecipientMissing", "The recipient is no longer in our faction."));
         }
      }

      for (NPCDirectOrderState.Cargo var7 : var1.cargo) {
         if (!var7.delivered && !var7.fullType.isEmpty()) {
            InventoryItem var8 = var7.acquired ? findItem(var3.getInventory(), var7.id, var7.fullType) : sourceItem(var7);
            require(
               var8 != null && !reservedByOther(var3, var8) && !reservedByJob(var3, new NPCDirectOrderController.Found(var8, var7.source)),
               tr("ItemChanged", "An item in that order is no longer available.")
            );
            require(var7.amount == 0 || var8.getCount() >= var7.amount, tr("ItemChanged", "An item in that order is no longer available."));
            require(
               var7.purpose.equals("stow")
                  || var7.purpose.equals("unequip")
                  || explicitEquipmentTransfer(var4, var8)
                  || !NPCItemTransferExecutor.isProtectedEquippedItem(var3, var8),
               tr("Equipped", "I cannot transfer equipment I am wearing or using.")
            );
            if (var8.getContainer() != null) {
               require(
                  SafehouseStorageAccess.allowsTaking(var8.getContainer()) && var8.getContainer().isRemoveItemAllowed(var8),
                  tr("Protected", "Taking items from that storage is disabled.")
               );
            }

            if (var7.source != null && !var7.acquired) {
               IsoPlayer var9 = sourceCharacter(var7.source);
               if (var9 != null) {
                  require(
                     var9.isAlive() && var9.getCurrentSquare() != null && (!(var9 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var9)),
                     tr("RecipientMissing", "The item owner is no longer available.")
                  );
               } else if (!var7.source.key.isEmpty()) {
                  require(
                     assignment(var7.source.key) != null && assignment(var7.source.key).allowTakingItems,
                     tr("Protected", "Taking items from that storage is disabled.")
                  );
               }

               NPCDirectOrderState.Ref var10 = var9 != null ? characterRef(var9) : var7.source;
               if (var2 && var5.add(var10.key + ":" + var10.x + ":" + var10.y + ":" + var10.z)) {
                  reachable(var3, var10);
               }
            }

            NPCDirectOrderState.Ref var17 = var7.destination != null
               ? var7.destination
               : (var1.proposal.type == LLMActionProposal.Type.LOADOUT && var1.proposal.mode.equals("swap") ? null : var1.destination);
            if (var17 != null && !var1.resolvedMode.equals("drop_ground")) {
               ItemContainer var20 = resolveContainer(var17);
               require(
                  (returningToSource(var1, var7, var17) || SafehouseStorageAccess.acceptsItem(assignment(var17.key), var8))
                     && SafehouseStorageAccess.storageCanAccept(var20, var8, var3),
                  tr("NoDestination", "The destination no longer accepts that item or has no room.")
               );
            }
         }
      }

      requireResidentScope(var3, var1);
      if (var1.location != null
         && var2
         && !var1.resolvedMode.equals("send_home")
         && var4.type != LLMActionProposal.Type.DRIVE
         && var4.type != LLMActionProposal.Type.ENTER_VEHICLE
         && var4.type != LLMActionProposal.Type.ENGAGE) {
         reachable(var3, var1.location);
      }

      switch (var4.type) {
         case JOB:
            require(base() != null, tr("NoBase", "Claim a safehouse first."));
            break;
         case COOK:
            require(SafehouseJob.fromString(var3.getNPCData().safehouseJob) == SafehouseJob.COOK, tr("NotCook", "Assign this resident the cook job first."));

            for (NPCDirectOrderState.Cargo var16 : var1.cargo) {
               require(
                  character(var16.recipientId) != null && character(var16.recipientId).isAlive(), tr("RecipientMissing", "A cooking recipient is unavailable.")
               );
            }

            require(
               SafehouseFoodSystem.maxRequestQuantity(var3, var1.resolvedMode) >= var4.quantity,
               tr("RecipeChanged", "There are no longer enough supplies for that recipe.")
            );
            break;
         case GUARD_CONFIG:
            require(base() != null, tr("NoBase", "Claim a safehouse first."));
            if (var4.mode.equals("patrol")) {
               require(!var3.getNPCData().getGuardJobConfig().getPatrolRoute().isEmpty(), tr("NoRoute", "Draw a patrol route first."));
            }

            if (var4.mode.equals("firearm")) {
               require(var4.quantity <= 20, tr("MagazineLimit", "The magazine target cannot exceed %1.", 20));
               require(var1.resolvedMode.equals(firearm(var3, var1.resolvedMode)), tr("FirearmMissing", "That firearm is not available in our armory."));
            }
            break;
         case FARM:
            boolean var15 = false;
            if (base() != null) {
               for (FactionBase.FarmingArea var21 : base().farmingAreas) {
                  if (var1.resolvedMode.equals(var21.areaId)) {
                     var15 = true;
                     if (var4.mode.equals("target")) {
                        require(var4.quantity <= var21.tileCount(), tr("FarmLimit", "That target exceeds the farming area's tile count."));
                     }
                  }
               }
            }

            require(var15, tr("NoFarm", "That farming area no longer exists."));
            if (var4.mode.equals("crop")) {
               require(
                  "AUTO".equals(var1.targetId) || FarmingCatalog.getInstance().snapshot().contains(var1.targetId),
                  tr("CropMissing", "That crop is no longer available.")
               );
            }
            break;
         case LUMBER:
            require(base() != null && base().lumberArea != null, tr("NoLumber", "Define a lumber area first."));
            break;
         case STORAGE:
            require(
               base() != null && claimed(base(), var1.destination) && visible(var0, var1.destination) && resolveContainer(var1.destination) != null,
               tr("StorageChanged", "That visible safehouse container is no longer available.")
            );
         case CHORE:
         case SLEEP:
         case RESUPPLY:
         case LEAD:
         case REGROUP:
         case RETREAT:
         case SCOUT:
         case STOP_LOOT:
         case BREAK:
         case CQB:
         case DISENGAGE:
         case STOP_DRIVING:
         case SPEED:
         case MOVE:
         case WAIT:
         case GUARD:
         case FETCH:
         case GIVE:
         case STORE:
         case TRANSFER:
         case PICKUP:
         case INSPECT:
         case LOADOUT:
         case CONSUME:
         case READ:
         default:
            break;
         case CRAFT:
            require(base() != null && claimed(base(), tile(var3, "")), tr("CraftAtSafehouse", "I need to be inside the safehouse to craft from its supplies."));
            require(NPCDirectCrafting.byId(var1.targetId) != null, tr("CraftRecipeMissing", "I cannot find that crafting recipe in the loaded recipe catalog."));
            break;
         case LOOT:
            require(
               var4.mode.equals("item")
                  ? square(var1.location) != null && square(var1.location).getBuilding() != null
                  : var0.getCurrentSquare() != null && var0.getCurrentSquare().getBuilding() != null,
               tr("NoBuilding", "Stand inside the non-safehouse building to search.")
            );
            break;
         case ENTER_VEHICLE:
            BaseVehicle var18 = vehicleById(var3, var1.targetId);
            require(var18 != null && visible(var0, tile(var18, "")), tr("VehicleChanged", "That vehicle is no longer visible."));
            break;
         case EXIT_VEHICLE:
            require(var3.getVehicle() != null, tr("NotInVehicle", "I am not in a vehicle."));
            break;
         case DRIVE:
            requireDriverRole(var3.getVehicle() != null, var3.getVehicle() != null && var3.getVehicle().isDriver(var3));
            BaseVehicle var12 = vehicleById(var3, var1.targetId);
            require(usableDriverSeat(var3, var12), tr("NotDriver", "I need a usable vehicle with a free driver's seat."));
            break;
         case FOLLOW_VEHICLE:
            require(
               NPCVehicleDriver.canOrderFollowVehicle(var3, character(var1.recipientId)), tr("NoConvoy", "Both drivers need usable separate party vehicles.")
            );
            break;
         case ENGAGE:
            require(validHostile(var3, hostile(var3, var1.targetId)), tr("HostileChanged", "That exact target is no longer visible and hostile."));
            break;
         case TREAT:
            IsoPlayer var13 = character(var1.recipientId);
            require(
               var13 != null && var13.isAlive() && (!(var13 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var13)),
               tr("RecipientMissing", "The patient is unavailable or not allied.")
            );
            break;
         case FOLLOW:
            require(!NPCManager.isBaseResident(var3) || NPCManager.getInstance().hasActivePartySlot(), tr("PartyFull", "The active party is full."));
      }
   }

   static boolean requiresOnFoot(LLMActionProposal var0) {
      if (var0.isLogistics()) {
         return true;
      } else {
         switch (var0.type) {
            case CHORE:
            case SLEEP:
            case RESUPPLY:
            case CRAFT:
            case LEAD:
            case REGROUP:
            case RETREAT:
            case SCOUT:
            case LOOT:
            case BREAK:
            case DISENGAGE:
            case MOVE:
            case WAIT:
            case GUARD:
            case INSPECT:
            case LOADOUT:
            case CONSUME:
            case READ:
            case TREAT:
            case FOLLOW:
            case MAINTAIN:
               return true;
            case STOP_LOOT:
            case CQB:
            case ENTER_VEHICLE:
            case EXIT_VEHICLE:
            case DRIVE:
            case FOLLOW_VEHICLE:
            case STOP_DRIVING:
            case SPEED:
            case ENGAGE:
            case FETCH:
            case GIVE:
            case STORE:
            case TRANSFER:
            case PICKUP:
            default:
               return false;
         }
      }
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (onAuthorityThread() && var0 != null && var0.getNPCData() != null) {
         NPCDirectOrderState var3 = var0.getNPCData().directOrder;
         if (var3 == null) {
            return false;
         } else if (!var0.isDead() && NPCManager.isPlayerFactionMember(var0) && !var0.isLocalPlayer()) {
            NPCDirectOrderController.Runtime var4 = RUNTIME.computeIfAbsent(var0.getNPCId(), var0x -> new NPCDirectOrderController.Runtime());
            if (!isEnabled() && var3.stage != NPCDirectOrderState.Stage.RECOVER) {
               cancel(var0, null);
            }

            LLMActionProposal.Type var5 = var3.proposal.type;
            if (!orderAllowedForRole(var5, NPCManager.isBaseResident(var0), NPCManager.isActivePartyMember(var0))) {
               finish(var0, var3, "FAILED", tr("RoleChanged", "That order no longer matches this survivor's roster role."));
               return false;
            } else {
               boolean var6 = var5 == LLMActionProposal.Type.ENGAGE || var5 == LLMActionProposal.Type.RETREAT || var5 == LLMActionProposal.Type.DISENGAGE;
               if (!var2 || var6) {
                  try {
                     if (var5 == LLMActionProposal.Type.RESUPPLY && var3.resolvedMode.equals("resume_resupply")) {
                        resolveResupplyCargo(character(var3.issuerId), var0, var3.proposal, null, var3);
                     }

                     if (var3.stage != NPCDirectOrderState.Stage.RECOVER) {
                        requireResidentScope(var0, var3);
                     }

                     if (!var4.started) {
                        boolean var12 = var5 == LLMActionProposal.Type.COOK && var3.adapterStarted;
                        if (var12 && !SafehouseFoodSystem.hasDirectDeliveryState(var0, var3.resolvedMode)) {
                           SafehouseFoodSystem.tick(var0, 0.0F, false);
                           int[] var8 = savedCookingProgress(var3);
                           SafehouseFoodSystem.resumeRecipeDeliveries(
                              var0,
                              var3.resolvedMode,
                              remainingCookingRecipients(var3, character(var3.recipientId), var8),
                              var3.proposal.quantity,
                              var8[0],
                              var8[1]
                           );
                        }

                        if (criticalWork(var0)) {
                           event(var0, var3, "WAITING_FOR_CLEANUP", tr("Critical", "Waiting for current cooking or hauling cleanup."));
                           return false;
                        }

                        pauseJobs(var0);
                        if (var5 == LLMActionProposal.Type.CHORE || var5 == LLMActionProposal.Type.MAINTAIN || var5 == LLMActionProposal.Type.READ) {
                           SafehouseLeisureSystem.cancelAndRecover(var0);
                        }

                        if (PartyCommandCoordinator.isActive(var0)) {
                           PartyCommandCoordinator.cancel(var0, true);
                        }

                        if (VehicleAccess.hasTimedActions(var0)) {
                           event(var0, var3, "WAITING_FOR_ACTION", tr("TimedAction", "Waiting for the current action to finish."));
                           return true;
                        }

                        if (var3.stage == NPCDirectOrderState.Stage.START) {
                           validateResolved(character(var3.issuerId), var3, false);
                        }

                        var0.cancelAllTasks();
                        var4.started = true;
                        var3.adapterStarted = var12 && SafehouseFoodSystem.hasDirectDeliveryState(var0, var3.resolvedMode);
                        reconcileCargo(var0, var3);
                        if (var3.stage == NPCDirectOrderState.Stage.START) {
                           var3.stage = initialStage(var3);
                        }
                     }

                     if (var4.retryAfter > 0.0F) {
                        var4.retryAfter = var4.retryAfter - Math.max(0.0F, var1);
                        return true;
                     } else {
                        var3.elapsed = var3.elapsed + Math.max(0.0F, var1);
                        if (var3.stage != NPCDirectOrderState.Stage.RECOVER) {
                           IsoPlayer var13 = character(var3.issuerId);
                           require(var13 != null && var13.isAlive(), tr("IssuerChanged", "The person who gave that order is no longer available."));
                        }

                        if (var3.stage != NPCDirectOrderState.Stage.RECOVER
                           && var5 == LLMActionProposal.Type.LEAD
                           && distanceSq(character(var3.issuerId), tile(var0, "")) > 100.0F) {
                           stopOwnedTask(var0);
                           event(var0, var3, "WAITING_FOR_PLAYER", tr("LeadWait", "Waiting for you to catch up."));
                           return true;
                        } else {
                           if (var4.task != null) {
                              if (var4.task.status == NPCTask.Status.FAILED || var4.task.status == NPCTask.Status.CANCELLED) {
                                 String var15 = NPCItemTransferExecutor.failureReason(var4.task);
                                 var4.task = null;
                                 IsoPlayer var16 = character(var3.recipientId);
                                 if (var3.stage == NPCDirectOrderState.Stage.DELIVER
                                    && var16 != null
                                    && var16.isAlive()
                                    && distanceSq(var0, tile(var16, "")) > 3.0F
                                    && var3.elapsed < 600.0F) {
                                    event(var0, var3, "DELIVERING", tr("RecipientMoved", "Following the recipient to complete the handoff."));
                                    var4.retryAfter = 1.0F;
                                    return true;
                                 } else {
                                    throw new NPCDirectOrderController.Rejected(
                                       var15.isEmpty() ? tr("TaskFailed", "The path or transfer could not be completed.") : var15
                                    );
                                 }
                              }

                              if (!var4.task.isDone()) {
                                 var0.getTaskRunner().tick(var0, var1);
                                 checkpointCraftTask(var0, var3, var4);
                                 return true;
                              }

                              var4.task = null;
                           }

                           boolean var14 = var3.stage == NPCDirectOrderState.Stage.RECOVER
                              ? recover(var0, var3, var4)
                              : (
                                 !var3.proposal.isLogistics() && var3.stage != NPCDirectOrderState.Stage.ACQUIRE
                                    ? activity(var0, var3, var4, var1, var2)
                                    : logistics(var0, var3, var4)
                              );
                           if (var14 && var0.getNPCData().directOrder == var3 && var4.task != null) {
                              var0.getTaskRunner().tick(var0, var1);
                              checkpointCraftTask(var0, var3, var4);
                           }

                           if (var14) {
                              NavSpeedPolicy.enforce(var0);
                           }

                           return var14;
                        }
                     }
                  } catch (NPCDirectOrderController.Waiting var9) {
                     event(var0, var3, "WAITING_FOR_WORLD", var9.getMessage());
                     var4.retryAfter = 2.0F;
                     return true;
                  } catch (NPCDirectOrderController.Rejected var10) {
                     fail(var0, var3, var10.getMessage());
                     return true;
                  } catch (RuntimeException var11) {
                     log(var11);
                     fail(var0, var3, tr("TaskFailed", "The order could not be completed."));
                     return true;
                  }
               } else if (var5 == LLMActionProposal.Type.COOK && var3.adapterStarted) {
                  SafehouseFoodSystem.tick(var0, var1, true);
                  event(var0, var3, "PAUSED_COMBAT", tr("CombatPause", "Paused for nearby danger."));
                  return false;
               } else if (var5 == LLMActionProposal.Type.TREAT && var3.adapterStarted) {
                  SelfCareCoordinator.tick(var0, true);
                  String var7 = SelfCareCoordinator.directedMedicalStatus(var0);
                  if (!var7.equals("running")) {
                     finish(var0, var3, "PARTIAL", var7);
                  } else {
                     event(var0, var3, "PAUSED_COMBAT", tr("CombatPause", "Paused for nearby danger."));
                  }

                  return false;
               } else {
                  stopOwnedTask(var0);
                  event(var0, var3, "PAUSED_COMBAT", tr("CombatPause", "Paused for nearby danger."));
                  return false;
               }
            }
         } else {
            finish(var0, var3, "FAILED", tr("ActorLost", "The ordered survivor is no longer available."));
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean tickItemSearch(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, float var3, boolean var4) {
      if (var1.resolvedMode.equals("search_deliver")) {
         return logistics(var0, var1, var2);
      } else {
         if (!var1.adapterStarted) {
            int var5 = var1.proposal.quantity - var1.completedCount;
            if (!var1.proposal.all && var5 <= 0) {
               return deliverSearch(var0, var1, var2, true);
            }

            if (var1.cargo.size() >= 1000) {
               return deliverSearch(var0, var1, var2, false);
            }

            IsoGridSquare var6 = square(var1.location);
            if (var6 == null) {
               throw new NPCDirectOrderController.Waiting(tr("WorldWait", "Waiting for the destination area to load."));
            }

            IsoBuilding var7 = var6.getBuilding();
            require(var7 != null, tr("NoBuilding", "Stand inside the building you want searched."));
            String var8 = PartyBuildingLootController.beginSpecific(
               var0, character(var1.issuerId), var7, var1.proposal.item, Math.max(1, var5), var1.proposal.all
            );
            if ("no_loot".equals(var8)) {
               return deliverSearch(var0, var1, var2, false);
            }

            if ("inventory_full".equals(var8) && var1.hasUndeliveredCargo()) {
               return deliverSearch(var0, var1, var2, false);
            }

            require("accepted".equals(var8), tr("AdapterRejected", "That command could not start: %1.", var8));
            var1.adapterStarted = true;
            var1.stage = NPCDirectOrderState.Stage.ADAPTER;
         }

         PartyBuildingLootController.tick(var0, var3, var4);
         PartyBuildingLootController.SpecificResult var9 = PartyBuildingLootController.snapshotSpecificResult(var0);
         require(var9 != null, tr("PartyInterrupted", "That activity stopped before completion could be verified."));
         captureSearchCargo(var1, var2, var9);
         if (!var9.finished && var1.cargo.size() >= 1000) {
            PartyBuildingLootController.cancel(var0);
            captureSearchCargo(var1, var2, PartyBuildingLootController.drainSpecificResult(var0));
            var1.adapterStarted = false;
            return deliverSearch(var0, var1, var2, false);
         } else if (var9.finished) {
            PartyBuildingLootController.drainSpecificResult(var0);
            var1.adapterStarted = false;
            return deliverSearch(var0, var1, var2, var9.complete);
         } else {
            event(var0, var1, "WORKING", var1.summary);
            return true;
         }
      }
   }

   private static void captureSearchCargo(NPCDirectOrderState var0, NPCDirectOrderController.Runtime var1, PartyBuildingLootController.SpecificResult var2) {
      if (var2 != null && (var1 == null || var1.searchSnapshot != var2)) {
         if (var1 != null) {
            var1.searchSnapshot = var2;
         }

         HashMap var3 = new HashMap();

         for (NPCDirectOrderState.Cargo var5 : var0.cargo) {
            var3.put(var5.id, var5.fullType);
         }

         for (PartyBuildingLootController.SpecificItem var8 : var2.items) {
            if (!var8.fullType.equals(var3.get(var8.itemId))) {
               var3.put(var8.itemId, var8.fullType);
               NPCDirectOrderState.Cargo var6 = new NPCDirectOrderState.Cargo();
               var6.id = var8.itemId;
               var6.fullType = var8.fullType;
               var6.amount = var8.count;
               var6.acquired = true;
               var6.purpose = "search";
               var6.source = searchSourceRef(var8);
               var0.cargo.add(var6);
               var0.completedCount = var0.completedCount + var8.count;
            }
         }
      }
   }

   private static NPCDirectOrderState.Ref searchSourceRef(PartyBuildingLootController.SpecificItem var0) {
      NPCDirectOrderState.Ref var1 = new NPCDirectOrderState.Ref(var0.sourceX, var0.sourceY, var0.sourceZ, var0.sourceLabel);
      ItemContainer var2 = var0.sourceContainer;
      Set var3 = Collections.newSetFromMap(new IdentityHashMap());

      while (var2 != null && var3.add(var2)) {
         IsoObject var4 = var2.getParent();
         IsoGridSquare var5 = var4 != null ? var4.getSquare() : null;
         if (var5 != null && var5.getObjects() != null) {
            for (int var6 = 0; var6 < var5.getObjects().size(); var6++) {
               if (var5.getObjects().get(var6) == var4) {
                  for (int var7 = 0; var7 < var4.getContainerCount(); var7++) {
                     if (var4.getContainerByIndex(var7) == var2) {
                        return containerRef(var5, var4, var2, var6, var7);
                     }
                  }
               }
            }
         }

         InventoryItem var8 = var2.getContainingItem();
         var2 = var8 != null ? var8.getContainer() : null;
      }

      return var1;
   }

   private static boolean deliverSearch(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, boolean var3) {
      var1.result = !var3 && (var1.proposal.all || var1.completedCount < var1.proposal.quantity) ? "PARTIAL" : "COMPLETED";
      var1.resolvedMode = "search_deliver";
      var1.stage = NPCDirectOrderState.Stage.DELIVER;
      var1.elapsed = 0.0F;
      var1.adapterStarted = false;
      var2.deliverySorted = false;
      return logistics(var0, var1, var2);
   }

   private static boolean criticalWork(IsoNPC var0) {
      return SafehouseFoodSystem.hasActiveRuntimeWork(var0)
         || SafehouseHaulerJob.hasActiveRuntimeWork(var0)
         || SafehouseFarmProductionJob.hasCleanupRuntimeWork(var0)
         || SafehouseFarmCareJob.hasCleanupRuntimeWork(var0)
         || SafehouseFarmerJob.hasCleanupRuntimeWork(var0)
         || SafehouseLumberjackJob.hasCleanupRuntimeWork(var0);
   }

   private static void pauseJobs(IsoNPC var0) {
      SafehouseSocialSystem.preemptForPrimaryWork(var0);
      SafehouseLeisureSystem.interrupt(var0);
      SafehouseLumberjackJob.pauseForExternalAction(var0, "DIRECT_ORDER");
      SafehouseFarmCareJob.pauseForExternalAction(var0, "DIRECT_ORDER");
      SafehouseFarmProductionJob.pauseForExternalAction(var0, "DIRECT_ORDER");
      SafehouseFarmerJob.pauseForExternalAction(var0, "DIRECT_ORDER");
      SafehouseGuardJob.pauseForExternalAction(var0, "DIRECT_ORDER");
   }

   private static void queue(IsoNPC var0, NPCDirectOrderController.Runtime var1, NPCTask var2) {
      require(var2 != null, tr("TaskFailed", "The action could not be prepared."));
      var2.setExtra("source", "direct_order");
      var1.task = var2;
      var0.getTaskRunner().addTask(var0, var2);
   }

   private static boolean move(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, NPCDirectOrderState.Ref var3) {
      if (square(var3) == null) {
         throw new NPCDirectOrderController.Waiting(tr("WorldWait", "Waiting for the destination area to load."));
      } else {
         boolean var4 = !var3.containerType.isEmpty();
         ItemContainer var5 = var4 ? resolveContainer(var3) : null;
         if (var4 && NPCContainerAccess.canReachContainer(var0, var5)) {
            return true;
         } else {
            NPCMoveTargets.Point var6 = !var4
               ? NPCMoveTargets.resolveInteractionPoint(var0, var3.x, var3.y, var3.z, true)
               : NPCContainerAccess.bestReachableContainerInteractionPoint(var0, var5);
            require(var6 != null, tr("NoPath", "I cannot find a walkable route to that destination."));
            if (!var4 && NPCMoveTargets.isAtPoint(var0, var6, 0.64F)) {
               return true;
            } else {
               require(var1.elapsed < 600.0F, tr("Timeout", "I could not reach the destination in time."));
               queue(
                  var0,
                  var2,
                  var4 ? NPCMoveTargets.moveToPreciseInteractionPoint(var6, "direct_order") : NPCMoveTargets.moveToInteractionPoint(var6, "direct_order")
               );
               return false;
            }
         }
      }
   }

   private static boolean logistics(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      reconcileCargo(var0, var1);
      if (var1.stage == NPCDirectOrderState.Stage.ACQUIRE) {
         boolean var3 = false;

         for (NPCDirectOrderState.Cargo var5 : var1.cargo) {
            if (!var5.acquired && !var5.delivered && activeCargo(var1, var5)) {
               IsoPlayer var6 = sourceCharacter(var5.source);
               NPCDirectOrderState.Ref var7 = var6 != null && var6.isAlive() && var6.getCurrentSquare() != null ? characterRef(var6) : var5.source;
               if (var6 != null && (!var6.isAlive() || var6.getCurrentSquare() == null) || square(var7) == null) {
                  throw new NPCDirectOrderController.Waiting(tr("WorldWait", "Waiting for the source area to load."));
               }

               InventoryItem var8 = sourceItem(var5);
               require(var8 != null, tr("ItemChanged", "An item was removed before I could pick it up."));
               require(var5.amount == 0 || var8.getCount() >= var5.amount, tr("ItemChanged", "An item in that order is no longer available."));
               float var9 = var0.getInventory().getEffectiveCapacity(var0) - var0.getInventory().getCapacityWeight();
               if (!(transferWeight(var8, var5.amount) > var9)) {
                  if (!move(var0, var1, var2, var7)) {
                     event(var0, var1, "MOVING_TO_SOURCE", var1.summary);
                     return true;
                  }

                  if (var6 == null && var8.getContainer() != null) {
                     require(
                        SafehouseStorageAccess.allowsTaking(var8.getContainer())
                           && (var5.source.key.isEmpty() || assignment(var5.source.key) != null && assignment(var5.source.key).allowTakingItems),
                        tr("Protected", "Taking items from that storage is disabled.")
                     );
                  }

                  require(
                     !reservedByOther(var0, var8) && !reservedByJob(var0, new NPCDirectOrderController.Found(var8, var5.source)),
                     tr("ItemChanged", "An item in that order is no longer available.")
                  );
                  queue(
                     var0,
                     var2,
                     var6 != null
                        ? NPCItemTransferExecutor.takeFromCharacter(var8, var6, var5.amount)
                        : (
                           var8.getWorldItem() != null
                              ? NPCItemTransferExecutor.pickupWorld(var8.getWorldItem(), var8)
                              : NPCItemTransferExecutor.takeFromContainer(var8, var8.getContainer(), var5.amount)
                        )
                  );
                  event(var0, var1, "TAKING", var1.summary);
                  return true;
               }

               var3 = var1.proposal.isLogistics()
                  && !var1.resolvedMode.equals("keep_acquired")
                  && var1.cargo.stream().anyMatch(var0x -> var0x.acquired && !var0x.delivered);
               require(var3, tr("Full", "I do not have room to carry that."));
               var1.stage = NPCDirectOrderState.Stage.DELIVER;
               break;
            }
         }

         if (!var3 && var1.resolvedMode.equals("keep_acquired")) {
            for (NPCDirectOrderState.Cargo var17 : var1.cargo) {
               var17.delivered = true;
            }

            finish(
               var0,
               var1,
               var1.result.equals("PARTIAL") ? "PARTIAL" : "COMPLETED",
               tr("Taken", "Took %1 item(s).", var1.cargo.size())
                  + (var1.result.equals("PARTIAL") ? " " + tr("Full", "I do not have room to carry that.") : "")
            );
            return true;
         }

         if (!var3 && var1.proposal.type == LLMActionProposal.Type.RESUPPLY && (var1.resolvedMode.equals("magazines") || var1.resolvedMode.equals("ammo"))) {
            return advanceResupply(var0, var1, var2);
         }

         if (var1.proposal.type == LLMActionProposal.Type.CRAFT) {
            var1.resolvedMode = "craft_execute";
            var1.stage = NPCDirectOrderState.Stage.ADAPTER;
            var1.elapsed = 0.0F;
            return true;
         }

         var1.stage = NPCDirectOrderState.Stage.DELIVER;
         var1.elapsed = 0.0F;
         if (var1.proposal.type == LLMActionProposal.Type.LOADOUT && !var1.proposal.mode.equals("stow")
            || var1.proposal.type == LLMActionProposal.Type.CONSUME
            || var1.proposal.type == LLMActionProposal.Type.READ) {
            var1.stage = NPCDirectOrderState.Stage.TRAVEL;
            return true;
         }
      }

      IsoPlayer var13 = var1.recipientId.isEmpty() ? null : character(var1.recipientId);
      if (!var2.deliverySorted) {
         orderCargoForDelivery(var1, var0.getInventory());
         var2.deliverySorted = true;
      }

      if (var1.destination == null) {
         require(
            var13 != null && var13.isAlive() && (!(var13 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var13)),
            tr("RecipientMissing", "The recipient is no longer available.")
         );
      }

      for (NPCDirectOrderState.Cargo var16 : var1.cargo) {
         if (!var16.delivered && var16.acquired && activeCargo(var1, var16)) {
            NPCDirectOrderState.Ref var18 = var16.destination != null ? var16.destination : var1.destination;
            InventoryItem var19 = findItem(var0.getInventory(), var16.id, var16.fullType);
            if (var19 != null) {
               if (var19.getContainer() != var0.getInventory()) {
                  queue(var0, var2, NPCItemTransferExecutor.takeFromContainer(var19, var19.getContainer()));
                  return true;
               }

               boolean var21 = var1.resolvedMode.equals("drop_ground");
               NPCDirectOrderState.Ref var22 = var21 ? tile(var0, "ground") : (var13 != null ? tile(var13, name(var13)) : var18);
               var1.destination = var21 ? var22 : var1.destination;
               if (!var21 && !move(var0, var1, var2, var22)) {
                  event(var0, var1, "DELIVERING", var1.summary);
                  return true;
               }

               if (var13 != null) {
                  require(var13.getInventory().hasRoomFor(var13, var19), tr("RecipientFull", "The recipient has no room. I will return the item."));
               }

               if (var21) {
                  require(var0.getCurrentSquare() != null, tr("WorldWait", "Waiting for the destination area to load."));
                  queue(var0, var2, NPCItemTransferExecutor.placeOnFloor(var19, var0.getCurrentSquare(), 0.5F, 0.5F, 0.0F, 0.0F, var16.amount));
               } else if (var13 != null) {
                  if (explicitEquipmentTransfer(var1.proposal, var19) && NPCItemTransferExecutor.isProtectedEquippedItem(var0, var19)) {
                     unequipForStorage(var0, var19);
                  }

                  queue(var0, var2, NPCItemTransferExecutor.giveToCharacter(var19, var13));
               } else {
                  ItemContainer var10 = resolveContainer(var22);
                  boolean var11 = returningToSource(var1, var16, var22);
                  require(
                     (var11 || SafehouseStorageAccess.acceptsItem(assignment(var22.key), var19)) && SafehouseStorageAccess.storageCanAccept(var10, var19, var0),
                     tr("NoDestination", "The destination no longer accepts that item or has no room.")
                  );
                  if ((var16.purpose.equals("stow") || explicitEquipmentTransfer(var1.proposal, var19))
                     && NPCItemTransferExecutor.isProtectedEquippedItem(var0, var19)) {
                     unequipForStorage(var0, var19);
                  }

                  NPCTask var12 = NPCItemTransferExecutor.storeInContainer(var19, var10);
                  queue(var0, var2, var11 ? var12 : NPCItemTransferExecutor.requireAssignedStorage(var12));
               }

               event(var0, var1, "HANDING_OVER", var1.summary);
               return true;
            }

            ItemContainer var20 = var13 != null ? var13.getInventory() : resolveContainer(var18);
            require(findItem(var20, var16.id, var16.fullType) != null, tr("CargoLost", "A carried order item is missing."));
            var16.delivered = true;
         }
      }

      if (var1.cargo.stream().anyMatch(var1x -> activeCargo(var1, var1x) && !var1x.acquired && !var1x.delivered)) {
         var1.stage = NPCDirectOrderState.Stage.ACQUIRE;
         var2.deliverySorted = false;
         var1.elapsed = 0.0F;
         return true;
      } else if (var1.resolvedMode.equals("swap_stow")) {
         var1.resolvedMode = "swap_equip";
         var1.destination = null;
         var1.stage = NPCDirectOrderState.Stage.ACQUIRE;
         var1.elapsed = 0.0F;
         var2.deliverySorted = false;
         return true;
      } else if (var1.proposal.type == LLMActionProposal.Type.CRAFT) {
         return afterCraftDelivery(var0, var1, var2);
      } else if (var1.proposal.type == LLMActionProposal.Type.LOADOUT && var1.proposal.mode.equals("stow")) {
         finish(var0, var1, "COMPLETED", tr("EquipmentStored", "Stored the requested equipment in assigned storage."));
         return true;
      } else if (var1.proposal.type == LLMActionProposal.Type.LOOT && var1.proposal.mode.equals("item")) {
         finish(
            var0,
            var1,
            var1.result,
            tr("SearchDelivered", "Found and delivered %1 %2.", var1.completedCount, var1.proposal.item)
               + (var1.result.equals("COMPLETED") ? "" : " " + tr("SearchShort", "The search ended before I found the full requested amount."))
         );
         return true;
      } else {
         finish(
            var0,
            var1,
            !var1.result.equals("PARTIAL") && !var1.resolvedMode.equals("deliver_partial") && !var1.resolvedMode.equals("return_partial")
               ? "COMPLETED"
               : "PARTIAL",
            var1.resolvedMode.equals("drop_ground")
               ? tr("Dropped", "Dropped %1 item(s).", var1.cargo.size())
               : (
                  var1.proposal.type == LLMActionProposal.Type.RESUPPLY
                     ? (
                        !var1.resolvedMode.startsWith("return") && !var1.resolvedMode.equals("deliver_partial")
                           ? tr("ResupplyDelivered", "Filled %1 magazine(s) and handed them over.", var1.cargo.size())
                           : var1.summary
                     )
                     : tr("Delivered", "Delivered %1 item(s).", var1.cargo.size())
                        + (var1.result.equals("PARTIAL") ? " " + tr("StorageFull", "The rest could not fit in assigned storage.") : "")
               )
         );
         return true;
      }
   }

   private static boolean recover(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      reconcileCargo(var0, var1);

      for (NPCDirectOrderState.Cargo var4 : var1.cargo) {
         if (var4.acquired && !var4.delivered && var4.source != null) {
            InventoryItem var5 = findItem(var0.getInventory(), var4.id, var4.fullType);
            if (var5 != null) {
               if (var5.getContainer() != var0.getInventory()) {
                  queue(var0, var2, NPCItemTransferExecutor.takeFromContainer(var5, var5.getContainer()));
                  return true;
               }

               NPCDirectOrderState.Ref var6 = var4.source;
               IsoPlayer var7 = sourceCharacter(var6);
               if (var7 != null) {
                  require(var7.isAlive() && var7.getCurrentSquare() != null, tr("RecipientMissing", "The item owner is no longer available."));
                  NPCDirectOrderState.Ref var12 = characterRef(var7);
                  if (!move(var0, var1, var2, var12)) {
                     event(var0, var1, "RECOVERING", var1.detail);
                     return true;
                  }

                  queue(var0, var2, NPCItemTransferExecutor.giveToCharacter(var5, var7));
                  return true;
               }

               ItemContainer var8 = resolveContainer(var6);
               if (!var6.containerType.isEmpty() && (var8 == null || !SafehouseStorageAccess.storageCanAccept(var8, var5, var0))) {
                  FactionBase.StorageAssignment var9 = SafehouseStorageAccess.findDestination(
                     base(), var5, var0, new NPCMoveTargets.Point(var0.getX(), var0.getY(), (int)var0.getZ())
                  );
                  if (var9 == null) {
                     throw new NPCDirectOrderController.Waiting(
                        tr("RecoveryWait", "Still carrying the item; waiting for its original or compatible assigned storage.")
                     );
                  }

                  var6 = storageRef(var9);
                  var8 = resolveContainer(var6);
               }

               if (!move(var0, var1, var2, var6)) {
                  event(var0, var1, "RECOVERING", var1.detail);
                  return true;
               }

               queue(
                  var0,
                  var2,
                  var6.containerType.isEmpty()
                     ? NPCItemTransferExecutor.placeOnFloor(var5, square(var6), 0.5F, 0.5F, 0.0F, 0.0F)
                     : NPCItemTransferExecutor.storeInContainer(var5, var8)
               );
               return true;
            }

            var4.delivered = true;
         }
      }

      NPCDirectOrderState var11 = var1.replacement;
      var1.replacement = null;
      finish(
         var0,
         var1,
         var1.result,
         var1.result.equals("FAILED") ? var1.failureReason : tr("Cancelled", "Order cancelled; picked-up items returned where possible.")
      );
      if (var11 != null) {
         try {
            validateResolved(character(var11.issuerId), var11, true);
            install(var0, var11);
         } catch (NPCDirectOrderController.Rejected var10) {
            event(var0, var11, "FAILED", var10.getMessage());
         }
      }

      return true;
   }

   private static void fail(IsoNPC var0, NPCDirectOrderState var1, String var2) {
      stopOwnedTask(var0);
      if (var1.stage == NPCDirectOrderState.Stage.RECOVER) {
         event(var0, var1, "RECOVERY_BLOCKED", tr("RecoveryBlocked", "I still have the item but cannot return it yet: %1", var2));
         RUNTIME.computeIfAbsent(var0.getNPCId(), var0x -> new NPCDirectOrderController.Runtime()).retryAfter = 3.0F;
         var1.elapsed = 0.0F;
      } else {
         reconcileCargo(var0, var1);
         var1.result = "FAILED";
         var1.stage = NPCDirectOrderState.Stage.RECOVER;
         var1.elapsed = 0.0F;
         var1.failureReason = clip(var2, 1000);
         event(var0, var1, "RECOVERING", var2);
      }
   }

   private static boolean activity(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, float var3, boolean var4) {
      LLMActionProposal var5 = var1.proposal;
      IsoPlayer var6 = character(var1.issuerId);
      IsoPlayer var7 = var1.recipientId.isEmpty() ? var6 : character(var1.recipientId);
      switch (var5.type) {
         case JOB:
            require(NPCManager.getInstance().setSafehouseJob(var1.actorId, var5.mode), tr("JobFailed", "That job could not be assigned."));
            break;
         case COOK:
            if (!var1.adapterStarted) {
               int[] var43 = savedCookingProgress(var1);
               List var15 = remainingCookingRecipients(var1, var7, var43);
               if (var15.isEmpty()) {
                  SafehouseFoodSystem.resumeRecipeDeliveries(var0, var1.resolvedMode, var15, var5.quantity, var43[0], var43[1]);
               } else if (!SafehouseFoodSystem.requestRecipeDeliveries(var0, var1.resolvedMode, var15, var5.quantity, var43[0], var43[1])) {
                  if (var43[0] + var43[1] > 0) {
                     finish(
                        var0,
                        var1,
                        "PARTIAL",
                        tr("CookPartial", "Delivered %1 serving(s); %2 serving(s) were recovered or blocked.", var43[0], var5.quantity - var43[0])
                     );
                     return true;
                  }

                  require(false, tr("RecipeChanged", "That cooking request could not start."));
               }

               var1.adapterStarted = true;
               event(var0, var1, "COOKING", "Cooking and delivering the ordered servings.");
            }

            SafehouseFoodSystem.tick(var0, var3, var4);
            if (!var0.isCurrentActionPathfinding()) {
               var0.getTaskRunner().tick(var0, var3);
            }

            if (SafehouseFoodSystem.hasPendingDirectDeliveries(var0, var1.resolvedMode)) {
               return true;
            }

            int[] var44 = SafehouseFoodSystem.takeDirectDeliveryResult(var0, var1.resolvedMode);
            int var45 = var44[1];
            int var16 = Math.max(var44[2], var5.quantity - var45);
            finish(
               var0,
               var1,
               var45 == var5.quantity ? "COMPLETED" : "PARTIAL",
               var45 == var5.quantity
                  ? tr("CookDelivered", "Cooked and delivered %1 serving(s).", var45)
                  : tr("CookPartial", "Delivered %1 serving(s); %2 serving(s) were recovered or blocked.", var45, var16)
            );
            return true;
         case GUARD_CONFIG:
            boolean var25 = var5.mode.equals("post")
               ? NPCManager.getInstance().setGuardPostBounds(var1.actorId, var1.location.x, var1.location.y, var1.location.x, var1.location.y, var1.location.z)
                  && NPCManager.getInstance().setGuardFocus(var1.actorId, "GUARD_POST")
               : (
                  var5.mode.equals("patrol")
                     ? NPCManager.getInstance().setGuardFocus(var1.actorId, "PATROL")
                     : NPCManager.getInstance().setGuardFirearmSelection(var1.actorId, var1.resolvedMode, var5.quantity)
               );
            require(var25, tr("GuardFailed", "That guard configuration could not be applied."));
            break;
         case FARM:
            require(configureFarm(var1), tr("FarmFailed", "That farming configuration could not be applied."));
            break;
         case LUMBER:
            require(configureLumber(var1), tr("LumberFailed", "That lumber configuration could not be applied."));
            break;
         case STORAGE:
            validateResolved(var6, var1, false);
            SafehouseManager var26 = SafehouseManager.getInstance();
            ItemContainer var27 = resolveContainer(var1.destination);
            FactionBase.StorageAssignment var28 = assignmentFor(var27);
            require(
               var5.mode.equals("roles")
                  ? (var28 == null ? var26.assignPlayerStorage(var27, var1.resolvedMode) : var26.setPlayerStorageRoles(var28.key, var1.resolvedMode))
                  : var28 != null && var26.setPlayerStorageTakingAllowed(var28.key, var5.mode.equals("allow_taking")),
               tr("StorageFailed", "That storage configuration could not be applied.")
            );
            break;
         case CHORE:
            return tickChore(var0, var1, var2, var3, var4);
         case SLEEP:
            if (!var1.adapterStarted) {
               require(SafehouseSleepSystem.requestManualSleep(var0), tr("SleepUnavailable", "No safe eight-hour sleeping place is available."));
               var1.adapterStarted = true;
            }

            SafehouseSleepSystem.tickManualSleep(var0, var3, var4);
            String var56 = SafehouseSleepSystem.manualSleepStatus(var0);
            if (var56.equals("running")) {
               event(var0, var1, "SLEEPING", "Completing the requested eight-hour sleep.");
               return true;
            }

            finish(var0, var1, var56.startsWith("completed:") ? "COMPLETED" : "PARTIAL", var56);
            return true;
         case RESUPPLY:
            return tickResupply(var0, var1, var2, var3, var4);
         case CRAFT:
            return tickCraft(var0, var1, var2);
         case LEAD:
         case RETREAT:
         case SCOUT:
         case DISENGAGE:
         case MOVE:
         case WAIT:
         case GUARD:
            if (var5.type == LLMActionProposal.Type.MOVE && var1.resolvedMode.equals("send_home")) {
               var0.setBaseResidentJob(var0.getNPCData().safehouseJob);
               finish(var0, var1, "COMPLETED", tr("SentHome", "Returned to safehouse duty."));
               return true;
            }

            if (var5.type == LLMActionProposal.Type.RETREAT || var5.type == LLMActionProposal.Type.DISENGAGE) {
               CombatStance.disengage(var0, var0.getBlackboard());
            }

            if (var1.stage == NPCDirectOrderState.Stage.HOLD) {
               var1.elapsed = 0.0F;
               if (!move(var0, var1, var2, var1.location)) {
                  return true;
               }

               NPCMovementUtil.stopMovement(var0, true);
               event(var0, var1, "HOLDING", tr("Holding", "Holding the assigned position."));
               return true;
            }

            if (var1.stage == NPCDirectOrderState.Stage.RETURN) {
               require(var7 != null && var7.isAlive(), tr("RecipientMissing", "The recipient is no longer available."));
               if (!move(var0, var1, var2, tile(var7, name(var7)))) {
                  return true;
               }

               finish(var0, var1, "COMPLETED", var1.resolvedMode);
               return true;
            }

            if (!move(var0, var1, var2, var1.location)) {
               event(var0, var1, "MOVING", var1.summary);
               return true;
            }

            if (var5.type == LLMActionProposal.Type.WAIT || var5.type == LLMActionProposal.Type.GUARD) {
               var1.stage = NPCDirectOrderState.Stage.HOLD;
               event(var0, var1, "HOLDING", tr("Holding", "Holding the assigned position."));
            } else if (var5.type == LLMActionProposal.Type.SCOUT) {
               int var31 = 0;
               int var32 = 0;

               for (IsoZombie var37 : var0.getCell().getZombieList()) {
                  if (validHostile(var0, var37)) {
                     var31++;
                  }
               }

               for (IsoNPC var38 : NPCManager.getInstance().getPhasedInNPCs()) {
                  if (var38 != var0 && visible(var0, tile(var38, ""))) {
                     var32++;
                  }
               }

               var1.resolvedMode = tr(
                  "ScoutReport", "At %1 I saw %2 hostile zombies and %3 survivors. That only covers what I could see.", var1.location.label, var31, var32
               );
               var1.stage = NPCDirectOrderState.Stage.RETURN;
               var1.elapsed = 0.0F;
               event(var0, var1, "RETURNING", tr("ScoutReturning", "Returning with a scouting report."));
            } else if (var5.type == LLMActionProposal.Type.LEAD && distanceSq(var6, tile(var0, "")) > 36.0F) {
               event(var0, var1, "WAITING_FOR_PLAYER", tr("LeadWait", "Waiting for you to catch up."));
            } else {
               finish(var0, var1, "COMPLETED", tr("Arrived", "Reached %1.", var1.location.label));
            }

            return true;
         case REGROUP:
            require(var7 != null && var7.isAlive(), tr("RecipientMissing", "The recipient is no longer available."));
            if (!move(var0, var1, var2, tile(var7, name(var7)))) {
               return true;
            }

            finish(var0, var1, "COMPLETED", tr("Regrouped", "Regrouped."));
            return true;
         case LOOT:
         case BREAK:
         case RELOAD:
            if (var5.type == LLMActionProposal.Type.LOOT && var5.mode.equals("item")) {
               return tickItemSearch(var0, var1, var2, var3, var4);
            }

            if (!var1.adapterStarted) {
               String var40 = var5.type == LLMActionProposal.Type.LOOT ? "loot:" + var5.mode : (var5.type == LLMActionProposal.Type.BREAK ? "break" : "reload");
               String var14 = PartyCommandCoordinator.begin(var0, var40, var6);
               require("accepted".equals(var14), tr("AdapterRejected", "That command could not start: %1.", var14));
               var1.adapterStarted = true;
               var1.stage = NPCDirectOrderState.Stage.ADAPTER;
               var2.partyCompleted = null;
               var2.partyReport = "";
               if (var5.type == LLMActionProposal.Type.RELOAD) {
                  var2.ammoBefore.clear();
                  ammoSnapshot(var0.getInventory(), var2.ammoBefore);
                  require("queued".equals(reload(var0)), tr("ReloadFailed", "There is nothing I can reload with my current supplies."));
               }
            }

            boolean var41 = PartyCommandCoordinator.tick(var0, var3, var4);
            if (PartyCommandCoordinator.isActive(var0)) {
               event(var0, var1, "WORKING", var1.summary);
               return var41;
            }

            var1.adapterStarted = false;
            if (var5.type == LLMActionProposal.Type.RELOAD) {
               HashMap<Integer, Integer> var42 = new HashMap();
               ammoSnapshot(var0.getInventory(), var42);
               require(
                  var42.entrySet()
                     .stream()
                     .anyMatch(var1x -> var2.ammoBefore.containsKey(var1x.getKey()) && (Integer)var1x.getValue() > var2.ammoBefore.get(var1x.getKey())),
                  tr("ReloadUnverified", "Reloading stopped without a verified increase in loaded ammunition.")
               );
               finish(var0, var1, "COMPLETED", tr("Reloaded", "Loaded ammunition into my carried weapon or magazines."));
            } else {
               require(
                  var2.partyCompleted != null,
                  var2.partyReport.isEmpty() ? tr("PartyInterrupted", "That activity stopped before completion could be verified.") : var2.partyReport
               );
               finish(var0, var1, Boolean.TRUE.equals(var2.partyCompleted) ? "COMPLETED" : "PARTIAL", var2.partyReport, var2.partySpeech);
            }

            return true;
         case STOP_LOOT:
         case GET_UP:
            PartyCommandCoordinator.cancel(var0, true);
            finish(var0, var1, "COMPLETED", tr("PartyStopped", "Stopped that activity."));
            return true;
         case CQB:
         case SPEED:
         case STANCE:
         case ROE:
            configureControl(var0, var5);
            break;
         case ENTER_VEHICLE:
            BaseVehicle var29 = vehicleById(var0, var1.targetId);
            if (var29 == null && square(var1.location) == null) {
               throw new NPCDirectOrderController.Waiting(tr("WorldWait", "Waiting for the vehicle area to load."));
            }

            require(var29 != null, tr("VehicleChanged", "That vehicle is no longer available."));
            if (var0.getVehicle() == var29) {
               var1.adapterStarted = false;
               event(var0, var1, "SEATED", tr("Seated", "In the vehicle, waiting for another order."));
               return true;
            }

            require(var1.elapsed < 90.0F, tr("VehicleTimeout", "I could not enter the vehicle."));
            if (!var1.adapterStarted) {
               int var57 = var5.mode.equals("driver") ? 0 : VehicleAccess.findAvailableSeat(var0, var29, Collections.singleton(0));
               require(var57 >= 0 && VehicleAccess.reserveFinalSeat(var0, var29, var57), tr("NoSeat", "There is no usable free seat."));
               var0.beginVehicleEntryAction(var29, var57);
               require(VehicleAccess.requestVehicleEntry(var0, var29, var57), tr("VehicleTimeout", "I could not enter the vehicle."));
               var1.adapterStarted = true;
               var1.stage = NPCDirectOrderState.Stage.ADAPTER;
            }

            event(var0, var1, "ENTERING_VEHICLE", var1.summary);
            return true;
         case EXIT_VEHICLE:
            if (var0.getVehicle() == null && !VehicleAccess.hasTimedActions(var0)) {
               var1.adapterStarted = false;
               VehicleAccess.recoverPostExitMovement(var0);
               finish(var0, var1, "COMPLETED", tr("Exited", "Out of the vehicle."));
               return true;
            }

            require(var1.elapsed < 90.0F, tr("ExitTimeout", "I could not exit the vehicle."));
            if (var0.getVehicle() != null && !var1.adapterStarted) {
               NPCVehicleDriver.stopDriving(var0);
               if (!VehicleAccess.isStopped(var0.getVehicle())) {
                  return true;
               }

               require(VehicleAccess.requestVehicleExit(var0), tr("ExitTimeout", "I could not exit the vehicle."));
               var1.adapterStarted = true;
               var1.stage = NPCDirectOrderState.Stage.ADAPTER;
            }

            return true;
         case DRIVE:
            if (!VehicleAccess.canDrive(var0)) {
               BaseVehicle var30 = vehicleById(var0, var1.targetId);
               require(usableDriverSeat(var0, var30), tr("NotDriver", "I need a usable vehicle with a free driver's seat."));
               require(var1.elapsed < 90.0F, tr("VehicleTimeout", "I could not enter the vehicle."));
               if (!var1.adapterStarted) {
                  require(VehicleAccess.reserveFinalSeat(var0, var30, 0), tr("NoSeat", "The driver's seat is no longer free."));
                  var0.beginVehicleEntryAction(var30, 0);
                  require(VehicleAccess.requestVehicleEntry(var0, var30, 0), tr("VehicleTimeout", "I could not enter the vehicle."));
                  var1.adapterStarted = true;
                  var1.resolvedMode = "boarding";
                  var1.stage = NPCDirectOrderState.Stage.ADAPTER;
               }

               event(var0, var1, "ENTERING_VEHICLE", var1.summary);
               return true;
            }

            if (var1.resolvedMode.equals("boarding")) {
               if (var0.isVehicleEntryActionActive() || VehicleAccess.hasTimedActions(var0)) {
                  event(var0, var1, "ENTERING_VEHICLE", var1.summary);
                  return true;
               }

               VehicleAccess.releaseReservations(var0);
               var1.adapterStarted = false;
               var1.resolvedMode = "";
               var1.elapsed = 0.0F;
            }

            if (!var1.adapterStarted) {
               require(
                  NPCVehicleDriver.orderDriveTo(var0, var1.location.x + 0.5F, var1.location.y + 0.5F, var1.location.z),
                  tr("DriveFailed", "The driving planner could not start that route.")
               );
               var1.adapterStarted = true;
               var1.stage = NPCDirectOrderState.Stage.ADAPTER;
               event(var0, var1, "DRIVING", var1.summary);
            }

            if (NPCVehicleDriver.isDriving(var0)) {
               return true;
            }

            var1.adapterStarted = false;
            if (!NPCVehicleDriver.consumeCompletedArrival(var0) && (var0.getVehicle() == null || distanceSq(var0.getVehicle(), var1.location) > 16.0F)) {
               throw new NPCDirectOrderController.Rejected(
                  NPCVehicleDriver.consumeBlockedArrival(var0)
                     ? tr("DriveRouteBlocked", "The route is blocked and there is no safe way through.")
                     : tr("DriveStopped", "Driving stopped before the destination.")
               );
            }

            finish(var0, var1, "COMPLETED", tr("Arrived", "Reached %1.", var1.location.label));
            return true;
         case FOLLOW_VEHICLE:
            if (!var1.adapterStarted) {
               require(NPCVehicleDriver.orderFollowVehicle(var0, var7), tr("DriveFailed", "The driving planner could not start that route."));
               var1.adapterStarted = true;
               var1.stage = NPCDirectOrderState.Stage.ADAPTER;
               event(var0, var1, "DRIVING", var1.summary);
            }

            if (NPCVehicleDriver.isDriving(var0)) {
               return true;
            }

            var1.adapterStarted = false;
            throw new NPCDirectOrderController.Rejected(tr("DriveStopped", "Driving stopped before the destination."));
         case STOP_DRIVING:
            NPCVehicleDriver.stopDriving(var0);
            break;
         case ENGAGE:
            IsoMovingObject var39 = hostile(var0, var1.targetId);
            if (var39 instanceof IsoGameCharacter && ((IsoGameCharacter)var39).isDead()) {
               finish(var0, var1, "COMPLETED", tr("HostileDown", "The ordered hostile is down."));
               return false;
            }

            require(validHostile(var0, var39), tr("HostileChanged", "That exact target is no longer visible and hostile."));
            require(
               !"passive".equals(CombatStance.effective(var0, var0.getBlackboard())),
               tr("Passive", "My passive stance prevents engagement. Change my stance first.")
            );
            event(var0, var1, "ENGAGING", tr("Engaging", "Engaging the confirmed hostile under normal combat rules."));
            return false;
         case FETCH:
         case GIVE:
         case STORE:
         case TRANSFER:
         case PICKUP:
         default:
            throw new NPCDirectOrderController.Rejected(tr("Unsupported", "That action is not supported."));
         case INSPECT:
            if (!move(var0, var1, var2, var1.destination)) {
               event(var0, var1, "INSPECTING", var1.summary);
               return true;
            }

            ItemContainer var8 = resolveContainer(var1.destination);
            require(var8 != null && NPCContainerAccess.canReachContainer(var0, var8), tr("StorageMissing", "That container is no longer available."));
            TreeMap<Object, Integer> var9 = new TreeMap();

            for (InventoryItem var11 : var8.getItems()) {
               var9.merge(var11.getDisplayName(), 1, Integer::sum);
            }

            StringBuilder var33 = new StringBuilder(tr("Contents", "Container contents:"));
            int var36 = 0;

            for (Entry var13 : var9.entrySet()) {
               if (++var36 > 12) {
                  var33.append(" …");
                  break;
               }

               var33.append(" ").append((String)var13.getKey()).append(" x").append(var13.getValue()).append(';');
            }

            if (var9.isEmpty()) {
               var33.append(' ').append(tr("Empty", "empty"));
            }

            finish(var0, var1, "COMPLETED", clip(var33.toString(), 900));
            return true;
         case LOADOUT:
            if (!var5.mode.equals("unequip")) {
               if (!var1.resolvedMode.equals("swap_stow") && !var5.mode.equals("stow")) {
                  if (!var1.adapterStarted) {
                     equipLoadout(var0, var1, var2);
                     var1.adapterStarted = true;
                  }

                  if (!stowDisplacedLoadout(var0, var1, var2)) {
                     return true;
                  }

                  if (var1.location != null && !move(var0, var1, var2, var1.location)) {
                     event(var0, var1, "RETURNING", "Returning after collecting the requested loadout.");
                     return true;
                  }

                  finish(
                     var0,
                     var1,
                     "COMPLETED",
                     var5.mode.equals("swap")
                        ? tr("EquipmentSwapped", "Stored %1 and equipped %2.", var5.target, var5.item)
                        : tr("LoadoutReady", "Equipped the best-condition matching item and kept compatible supplies carried.")
                  );
                  return true;
               }

               return logistics(var0, var1, var2);
            }

            InventoryItem var46 = directedCargoItem(var0, var1, tr("CargoLost", "The selected equipment is missing."));
            unequipForStorage(var0, var46);

            for (NPCDirectOrderState.Cargo var50 : var1.cargo) {
               var50.delivered = true;
            }

            finish(var0, var1, "COMPLETED", tr("EquipmentUnequipped", "Removed %1 and kept it in my inventory.", var46.getDisplayName()));
            return true;
         case CONSUME:
            boolean var17 = var1.resolvedMode.endsWith("water_source");
            if (!var1.adapterStarted) {
               IsoObject var18 = var1.resolvedMode.equals("water_source") ? resolveWaterSource(var1.destination) : null;
               require(!var1.resolvedMode.equals("water_source") || var18 != null, tr("StorageChanged", "That water source is no longer available."));
               String var19 = var17
                  ? SelfCareCoordinator.requestDirectedWaterDrink(var0, var18)
                  : SelfCareCoordinator.requestDirectedConsume(var0, var5.mode, var5.item, directedConsumable(var0, var1));
               require(var19.isEmpty(), var19);
               var1.adapterStarted = true;
               event(var0, var1, "CONSUMING", var17 ? "Drinking from the requested safe water source." : "Using the requested safe consumable.");
            }

            boolean var47 = SelfCareCoordinator.tick(var0, var4);
            if (var17 && var47 && !var0.isCurrentActionPathfinding()) {
               var0.getTaskRunner().tick(var0, var3);
            }

            String var49 = var1.resolvedMode.endsWith("water_source")
               ? SelfCareCoordinator.directedWaterStatus(var0)
               : SelfCareCoordinator.directedConsumeStatus(var0);
            if (var49.equals("running")) {
               return true;
            }

            require(var49.equals("completed"), "The consume action stopped before completion.");

            for (NPCDirectOrderState.Cargo var52 : var1.cargo) {
               var52.delivered = true;
            }

            if (var1.location != null && !move(var0, var1, var2, var1.location)) {
               event(var0, var1, "RETURNING", "Returning after using the requested supplies.");
               return true;
            }

            finish(var0, var1, "COMPLETED", "Consumed one safe dose or portion as ordered.");
            return true;
         case READ:
            NPCDirectOrderState.Cargo var20 = var1.cargo.get(0);
            InventoryItem var21 = findItem(var0.getInventory(), var20.id, var20.fullType);
            if (!var1.adapterStarted) {
               if (var21 == null && sourceItem(var20) != null) {
                  var20.acquired = false;
                  var20.delivered = false;
                  var1.stage = NPCDirectOrderState.Stage.ACQUIRE;
                  return true;
               }

               require(var21 != null, tr("CargoLost", "The selected book is missing."));
               FactionBase.StorageAssignment var22 = var1.cargo.get(0).source == null ? null : assignment(var1.cargo.get(0).source.key);
               require(
                  SafehouseLeisureSystem.requestDirectedRead(var0, var21, var22),
                  tr("ReadUnavailable", "I cannot read that book right now; it may be finished, too advanced, or unavailable.")
               );
               var1.adapterStarted = true;
            }

            SafehouseLeisureSystem.tick(var0, var3, var4);
            if (!var0.isCurrentActionPathfinding()) {
               var0.getTaskRunner().tick(var0, var3);
            }

            String var53 = SafehouseLeisureSystem.oneOffStatus(var0);
            if (var53.equals("running")) {
               event(var0, var1, "READING", "Reading " + (var21 != null ? var21.getDisplayName() : var20.fullType) + ".");
               return true;
            }

            require(var53.equals("completed"), tr("ReadStopped", "Reading stopped before the book was completed."));

            for (NPCDirectOrderState.Cargo var24 : var1.cargo) {
               var24.delivered = true;
            }

            finish(
               var0,
               var1,
               "COMPLETED",
               tr("ReadComplete", "Finished reading %1 and returned it to storage.", var21 != null ? var21.getDisplayName() : var20.fullType)
            );
            return true;
         case TREAT:
            if (!var1.adapterStarted) {
               String var23 = SelfCareCoordinator.requestDirectedMedical(var0, var7, var5.mode.equals("body_part") ? var1.resolvedMode : "");
               require(var23.isEmpty(), var23);
               var1.adapterStarted = true;
               event(var0, var1, "TREATING", "Medical treatment started.");
            }

            SelfCareCoordinator.tick(var0, var4);
            String var54 = SelfCareCoordinator.directedMedicalStatus(var0);
            if (var54.equals("running")) {
               return true;
            }

            finish(var0, var1, var54.startsWith("completed:") ? "COMPLETED" : "PARTIAL", var54);
            return true;
         case FOLLOW:
            require(var7 != null && var7.isAlive(), tr("RecipientMissing", "The recipient is no longer available."));
            var0.setOrderFollow(var7);
            finish(var0, var1, "COMPLETED", tr("Following", "Following %1.", name(var7)));
            return true;
         case MAINTAIN:
            return tickMaintenance(var0, var1, var2, var3, var4);
      }

      finish(var0, var1, "COMPLETED", tr("Configured", "Applied: %1.", var1.summary));
      return true;
   }

   private static boolean configureFarm(NPCDirectOrderState var0) {
      SafehouseManager var1 = SafehouseManager.getInstance();
      String var2 = var0.proposal.mode;
      switch (var2) {
         case "on":
         case "off":
            return var1.setPlayerFarmingAreaEnabled(var0.resolvedMode, var0.proposal.mode.equals("on"));
         case "crop":
            return var1.setPlayerFarmingCropPolicy(var0.resolvedMode, var0.targetId);
         case "seed_wait":
         case "seed_now":
            return var1.setPlayerFarmingWaitUntilSeedBearing(var0.resolvedMode, var0.proposal.mode.equals("seed_wait"));
         case "target":
            return var1.setPlayerFarmingPlotTarget(var0.resolvedMode, var0.proposal.quantity);
         default:
            return false;
      }
   }

   private static void configureControl(IsoNPC var0, LLMActionProposal var1) {
      switch (var1.type) {
         case CQB:
            CQBMode.setEnabled(var0, var1.mode.equals("on"));
            break;
         case SPEED:
            NPCVehicleDriver.setSpeedMode(var0, var1.mode.equals("fast") ? "max" : "medium");
            break;
         case STANCE:
            var0.getNPCData().stance = var1.mode;
            CombatStance.apply(var0, var0.getBlackboard(), var1.mode);
            break;
         case ROE:
            var0.getNPCData().roe = var1.mode;
            var0.getBlackboard().set("roe", var1.mode);
            var0.getModData().rawset("npcfwROE", var1.mode);
            break;
         default:
            throw new IllegalArgumentException("Not an order control");
      }
   }

   private static void equipLoadout(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      InventoryItem var3 = null;

      for (NPCDirectOrderState.Cargo var5 : var1.cargo) {
         if (!var5.purpose.equals("stow")) {
            InventoryItem var6 = findItem(var0.getInventory(), var5.id, var5.fullType);
            require(var6 != null, tr("CargoLost", "A selected loadout item is missing."));
            if (var3 == null) {
               var3 = var6;
            }
         }
      }

      require(var3 != null && !var3.isFavorite(), tr("ItemChanged", "The requested equipment is unavailable."));
      boolean var7 = base() != null && claimed(base(), tile(var0, ""));
      if (var3 instanceof HandWeapon) {
         if (var7) {
            addDisplaced(var2, var0.getPrimaryHandItem(), var3);
            addDisplaced(var2, var0.getSecondaryHandItem(), var3);
         }

         var0.setPrimaryHandItem(var3);
         var0.setSecondaryHandItem(!var3.isTwoHandWeapon() && !var3.isRequiresEquippedBothHands() ? null : var3);
      } else {
         require(var3.getBodyLocation() != null, tr("NotWearable", "That item cannot be equipped or worn."));
         if (var7) {
            addDisplaced(var2, var0.getWornItem(var3.getBodyLocation()), var3);
         }

         var0.setWornItem(var3.getBodyLocation(), var3);
         require(var0.getWornItems() != null && var0.getWornItems().contains(var3), tr("NotWearable", "That item could not be equipped or worn."));
         var0.getInventory().setDrawDirty(true);
         var0.onWornItemsChanged();
         var0.resetModelNextFrame();
      }

      for (NPCDirectOrderState.Cargo var9 : var1.cargo) {
         var9.delivered = true;
      }
   }

   private static void resolveEquipmentChange(
      IsoPlayer var0, IsoNPC var1, LLMActionProposal var2, NPCDirectOrderController.Context var3, NPCDirectOrderState var4
   ) {
      boolean var5 = var2.mode.equals("unequip");
      require(var5 || base() != null, tr("NoBase", "Claim a safehouse first."));
      String var6 = cleanItemQuery(var2.mode.equals("swap") ? var2.target : var2.item);
      List<InventoryItem> var7 = allItems(var1.getInventory());
      if (var5) {
         var7.removeIf(var1x -> !NPCItemTransferExecutor.isProtectedEquippedItem(var1, var1x));
      }

      InventoryItem var8 = selectStowedEquipment(var7, var6, var2.mode.equals("swap") ? "target" : "item");
      require(var8 != null, tr("ItemMissing", "I don't see any %1 there.", var6));
      require((var5 || !var8.isFavorite()) && !reservedByOther(var1, var8), tr("ItemChanged", "The requested equipment is unavailable."));
      require(
         var5 || !(var8 instanceof InventoryContainer) || ((InventoryContainer)var8).getInventory().getItems().isEmpty(),
         tr("StowEmptyBag", "Empty that bag before asking me to store it.")
      );
      if (var2.mode.equals("swap")) {
         JSONObject var9 = var2.toJson().put("mode", "equip").put("target", "").put("destination", "");
         resolveCargo(var0, var1, LLMActionProposal.fromJson(var9), var3, var4);
         require(
            var4.cargo.stream().noneMatch(var1x -> var1x.id == var8.getID()),
            tr("SwapSameItem", "The equipment to put away and equip must be different items.")
         );
         InventoryItem var10 = var4.cargo.isEmpty()
            ? null
            : (var4.cargo.get(0).acquired ? findItem(var1.getInventory(), var4.cargo.get(0).id, var4.cargo.get(0).fullType) : sourceItem(var4.cargo.get(0)));
         require(var10 instanceof HandWeapon || var10 != null && var10.getBodyLocation() != null, tr("NotWearable", "That item cannot be equipped or worn."));
      }

      NPCDirectOrderState.Cargo var11 = new NPCDirectOrderState.Cargo();
      var11.id = var8.getID();
      var11.fullType = var8.getFullType();
      var11.acquired = true;
      if (var5) {
         var11.purpose = "unequip";
         var4.cargo.add(var11);
         var4.resolvedMode = "unequip";
      } else {
         var11.purpose = "stow";
         assignCargoDestination(var1, var11, var8, var2.destination, new HashMap<>());
         reachableContainer(var1, var11.destination);
         var4.cargo.add(var11);
         var4.destination = var11.destination;
         var4.resolvedMode = var2.mode.equals("swap") ? "swap_stow" : "stow";
      }
   }

   static InventoryItem selectStowedEquipment(List<InventoryItem> var0, String var1) {
      return selectStowedEquipment(var0, var1, "item");
   }

   private static InventoryItem selectStowedEquipment(List<InventoryItem> var0, String var1, String var2) {
      int var3 = 0;
      InventoryItem var4 = null;
      LinkedHashMap<Object, InventoryItem> var5 = new LinkedHashMap();

      for (InventoryItem var7 : var0) {
         if (var7 instanceof HandWeapon || var7.getBodyLocation() != null) {
            int var8 = itemMatchScore(var1, var7.getFullType(), var7.getDisplayName(), var7.getName(), var7.getType());
            if (var8 > var3) {
               var3 = var8;
               var4 = null;
               var5.clear();
            }

            if (var8 > 0 && var8 == var3) {
               var5.putIfAbsent(var7.getFullType(), var7);
               if (var4 == null || var7.isEquipped() && !var4.isEquipped()) {
                  var4 = var7;
               }
            }
         }
      }

      if (var5.size() <= 1) {
         return var4;
      } else {
         ArrayList var10 = new ArrayList();
         ArrayList var11 = new ArrayList();

         for (InventoryItem var9 : var5.values()) {
            var10.add(var9.getDisplayName() + " (" + var9.getFullType() + ")");
            var11.add(var9.getFullType());
         }

         throw new NPCDirectOrderController.Choice(var2, var10, var11);
      }
   }

   private static void assignCargoDestination(IsoNPC var0, NPCDirectOrderState.Cargo var1, InventoryItem var2, String var3, Map<String, Float> var4) {
      FactionBase.StorageAssignment var5 = null;
      float var6 = Float.MAX_VALUE;
      String var7 = SafehouseHaulerJob.classifyRole(var2);
      float var8 = transferWeight(var2, var1.amount);

      for (FactionBase.StorageAssignment var10 : matchingStorages(var3)) {
         ItemContainer var11 = SafehouseStorageAccess.resolveStorage(var10);
         if (SafehouseStorageAccess.acceptsItem(var10, var2) && SafehouseStorageAccess.storageCanAccept(var11, var2, var0)) {
            String var12 = SafehouseStorageAccess.storageKey(var10);
            if (!(var11.getEffectiveCapacity(var0) - var11.getCapacityWeight() - var4.getOrDefault(var12, 0.0F) < var8)) {
               float var13 = distanceSq(var0, storageRef(var10));
               if (SafehouseStorageAccess.betterDestination(var10, var7, var13, var5, var6)) {
                  var5 = var10;
                  var6 = var13;
               }
            }
         }
      }

      require(var5 != null, tr("NoDestination", "I cannot find a compatible assigned destination with room."));
      var1.destination = storageRef(var5);
      var4.merge(var1.destination.key, var8, Float::sum);
   }

   private static void unequipForStorage(IsoNPC var0, InventoryItem var1) {
      var0.removeFromHands(var1);
      var0.removeWornItem(var1);
      var0.removeAttachedItem(var1);
      var0.getInventory().setDrawDirty(true);
      var0.onWornItemsChanged();
      var0.resetModelNextFrame();
      require(!NPCItemTransferExecutor.isProtectedEquippedItem(var0, var1), tr("Equipped", "I cannot transfer equipment I am wearing or using."));
   }

   static boolean activeCargo(NPCDirectOrderState var0, NPCDirectOrderState.Cargo var1) {
      if (var0.resolvedMode.equals("swap_stow") || var0.resolvedMode.equals("stow")) {
         return var1.purpose.equals("stow");
      } else if (var0.proposal.type != LLMActionProposal.Type.CRAFT) {
         return true;
      } else {
         return var0.resolvedMode.equals("craft_store") ? var1.purpose.equals("craft_output") : var1.purpose.equals("craft_input");
      }
   }

   static NPCDirectOrderState.Stage initialStage(NPCDirectOrderState var0) {
      if (!var0.resolvedMode.equals("swap_stow") && !var0.resolvedMode.equals("stow")) {
         return !var0.proposal.isLogistics()
               && var0.proposal.type != LLMActionProposal.Type.LOADOUT
               && var0.proposal.type != LLMActionProposal.Type.CONSUME
               && var0.proposal.type != LLMActionProposal.Type.READ
               && var0.proposal.type != LLMActionProposal.Type.CRAFT
            ? NPCDirectOrderState.Stage.TRAVEL
            : NPCDirectOrderState.Stage.ACQUIRE;
      } else {
         return NPCDirectOrderState.Stage.DELIVER;
      }
   }

   private static void resolveCraft(IsoNPC var0, NPCDirectOrderState var1) {
      require(base() != null && claimed(base(), tile(var0, "")), tr("CraftAtSafehouse", "I need to be inside the safehouse to craft from its supplies."));
      List<NPCDirectCrafting.Option> var2 = NPCDirectCrafting.matching(var1.proposal.item);
      require(!var2.isEmpty(), tr("CraftRecipeMissing", "I cannot find that crafting recipe in the loaded recipe catalog."));
      if (var2.size() > 1) {
         ArrayList var7 = new ArrayList();
         ArrayList var4 = new ArrayList();

         for (NPCDirectCrafting.Option var6 : var2) {
            var7.add(var6.name + " (" + var6.id + ")");
            var4.add(var6.id);
         }

         require(var4.size() <= 12, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
         throw new NPCDirectOrderController.Choice("item", var7, var4);
      } else {
         NPCDirectCrafting.Option var3 = (NPCDirectCrafting.Option)var2.get(0);
         require(var3.unsupportedReason.isEmpty(), var3.unsupportedReason);
         require(
            var1.proposal.quantity > 0 && var1.proposal.quantity % var3.outputCount == 0,
            tr("CraftBatchCount", "That recipe produces %1 per batch. Request a multiple of %1.", var3.outputCount)
         );
         var1.targetId = var3.id;
         var1.location = tile(var0, "crafting");
         prepareCraftInputs(var0, var1, var3);
         verifyCraftDestination(var0, var1, var3);
      }
   }

   private static NPCDirectOrderState.Ref searchBuildingLocation(IsoPlayer var0, String var1, NPCDirectOrderController.Context var2) {
      String var3 = normalize(var1);
      boolean var4 = var3.matches("(?:that|there)(?: (?:house|building|place))?");
      require(
         var4 || Arrays.asList("", "here", "house", "building", "this house", "this building", "the house", "the building", "this place").contains(var3),
         tr("SearchBuilding", "Stand inside the building or point at it and say this house or that building.")
      );
      IsoGridSquare var5 = var4 && var2 != null ? square(var2.there) : var0.getCurrentSquare();
      require(var5 != null && var5.getBuilding() != null, tr("SearchBuilding", "Stand inside the building or point at it and say this house or that building."));
      NPCDirectOrderState.Ref var6 = new NPCDirectOrderState.Ref(var5.getX(), var5.getY(), var5.getZ(), var3.isEmpty() ? "this building" : var3);
      require(!var4 || visible(var0, var6), tr("NotVisible", "That destination is not visible."));
      return var6;
   }

   private static void verifyCraftDestination(IsoNPC var0, NPCDirectOrderState var1, NPCDirectCrafting.Option var2) {
      InventoryItem var3 = InventoryItemFactory.CreateItem(var2.outputType);
      require(var3 != null, tr("CraftRecipeMissing", "I cannot find that crafting recipe in the loaded recipe catalog."));
      HashMap var4 = new HashMap();

      for (int var5 = 0; var5 < var2.outputCount; var5++) {
         assignCargoDestination(var0, new NPCDirectOrderState.Cargo(), var3, var1.proposal.destination, var4);
      }
   }

   private static void prepareCraftInputs(IsoNPC var0, NPCDirectOrderState var1, NPCDirectCrafting.Option var2) {
      ArrayList<NPCDirectOrderController.Found> var3 = new ArrayList();
      Set var4 = Collections.newSetFromMap(new IdentityHashMap());
      collect(var0.getInventory(), null, var3, var4);

      for (FactionBase.StorageAssignment var6 : matchingStorages(var1.proposal.source)) {
         NPCDirectOrderState.Ref var7 = storageRef(var6);
         if (var6.allowTakingItems && square(var7) != null) {
            collect(SafehouseStorageAccess.resolveStorage(var6), var7, var3, var4);
         }
      }

      IdentityHashMap var16 = new IdentityHashMap();
      ArrayList var17 = new ArrayList();
      Set var18 = Collections.newSetFromMap(new IdentityHashMap());

      for (NPCDirectOrderController.Found var9 : var3) {
         var16.put(var9.item, var9);
         ItemContainer var10 = var9.item.getContainer();
         if (var10 != null && var18.add(var10)) {
            var17.add(var10);
         }
      }

      if (var18.add(var0.getInventory())) {
         var17.add(var0.getInventory());
      }

      List<InventoryItem> var19;
      try {
         var19 = NPCDirectCrafting.inputs(var0, var2, var17);
      } catch (IllegalArgumentException var15) {
         throw new NPCDirectOrderController.Rejected(var15.getMessage());
      }

      var1.cargo.removeIf(var0x -> var0x.delivered);

      for (InventoryItem var21 : var19) {
         NPCDirectOrderController.Found var11 = (NPCDirectOrderController.Found)var16.get(var21);
         require(
            var11 != null
               && !var21.isFavorite()
               && !NPCItemTransferExecutor.isProtectedEquippedItem(var0, var21)
               && !reservedByOther(var0, var21)
               && !reservedByJob(var0, var11),
            tr("CraftInputUnavailable", "A required crafting ingredient or tool is equipped, protected, or reserved.")
         );
         NPCDirectOrderState.Cargo var12 = null;

         for (NPCDirectOrderState.Cargo var14 : var1.cargo) {
            if (var14.id == var21.getID() && var14.fullType.equals(var21.getFullType())) {
               var12 = var14;
               break;
            }
         }

         if (var12 == null) {
            NPCDirectOrderState.Cargo var22 = new NPCDirectOrderState.Cargo();
            var22.id = var21.getID();
            var22.fullType = var21.getFullType();
            var22.source = var11.source;
            var22.acquired = var11.source == null;
            var22.purpose = "craft_input";
            var1.cargo.add(var22);
         }
      }

      require(var1.cargo.size() <= 1000, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
      validateCargoCapacity(var0, var1);
      var1.destination = null;
      var1.resolvedMode = "craft_inputs";
      var1.stage = NPCDirectOrderState.Stage.ACQUIRE;
      var1.adapterStarted = false;
      var1.elapsed = 0.0F;
   }

   private static boolean tickCraft(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      if (!var1.resolvedMode.equals("craft_store") && !var1.resolvedMode.equals("craft_return")) {
         NPCDirectCrafting.Option var3 = NPCDirectCrafting.byId(var1.targetId);
         require(var3 != null, tr("CraftRecipeMissing", "I cannot find that crafting recipe in the loaded recipe catalog."));
         require(var3.unsupportedReason.isEmpty(), var3.unsupportedReason);
         if (var1.location != null && !move(var0, var1, var2, var1.location)) {
            event(var0, var1, "MOVING_TO_WORK", tr("CraftMoving", "Taking the ingredients to the crafting location."));
            return true;
         } else if (var2.craftTask != null) {
            checkpointCraftTask(var0, var1, var2);
            return true;
         } else {
            verifyCraftDestination(var0, var1, var3);
            require(var1.cargo.size() + var3.outputCount <= 1000, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
            ArrayList<ItemContainer> var4 = new ArrayList();
            var4.add(var0.getInventory());

            for (NPCDirectOrderState.Cargo var6 : var1.cargo) {
               if (var6.purpose.equals("craft_input") && !var6.delivered) {
                  InventoryItem var7 = findItem(var0.getInventory(), var6.id, var6.fullType);
                  if (var7 != null && var7.getContainer() != null && !var4.contains(var7.getContainer())) {
                     var4.add(var7.getContainer());
                  }
               }
            }

            try {
               for (InventoryItem var12 : NPCDirectCrafting.inputs(var0, var3, var4)) {
                  boolean var13 = false;

                  for (NPCDirectOrderState.Cargo var9 : var1.cargo) {
                     if (var9.purpose.equals("craft_input") && !var9.delivered && var9.id == var12.getID() && var9.fullType.equals(var12.getFullType())) {
                        var13 = true;
                     }
                  }

                  require(var13, tr("CraftInputsChanged", "The selected crafting inputs changed. I cannot safely start that batch."));
               }
            } catch (IllegalArgumentException var10) {
               throw new NPCDirectOrderController.Rejected(var10.getMessage());
            }

            var2.craftTask = NPCCraftRecipeExecutor.handcraft(var3.recipe, null, var4, "CRAFT_RECIPE");
            queue(var0, var2, var2.craftTask);
            var1.adapterStarted = true;
            event(var0, var1, "CRAFTING", tr("CraftProgress", "Crafting %1: %2/%3 produced.", var3.name, var1.completedCount, var1.proposal.quantity));
            return true;
         }
      } else {
         return logistics(var0, var1, var2);
      }
   }

   private static void checkpointCraftTask(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      if (var1.proposal.type == LLMActionProposal.Type.CRAFT && var2.craftTask != null && var2.craftTask.isDone()) {
         NPCTask var3 = var2.craftTask;
         var2.craftTask = null;
         var1.adapterStarted = false;
         require(var3.status == NPCTask.Status.COMPLETED, tr("CraftFailed", "Crafting stopped before that batch was completed."));
         NPCDirectCrafting.Option var4 = NPCDirectCrafting.byId(var1.targetId);
         require(var4 != null, tr("CraftRecipeMissing", "I cannot find that crafting recipe in the loaded recipe catalog."));
         ArrayList<InventoryItem> var5 = NPCCraftRecipeExecutor.createdItems(var3);
         HashSet var6 = new HashSet();

         for (NPCDirectOrderState.Cargo var8 : var1.cargo) {
            if (var8.purpose.equals("craft_output")) {
               var6.add(var8.id);
            }
         }

         for (InventoryItem var14 : var5) {
            if (var14 != null && var6.add(var14.getID())) {
               NPCDirectOrderState.Cargo var9 = new NPCDirectOrderState.Cargo();
               var9.id = var14.getID();
               var9.fullType = var14.getFullType();
               var9.amount = Math.max(1, var14.getCount());
               var9.purpose = "craft_output";
               var9.acquired = true;
               var1.cargo.add(var9);
            }
         }

         int var13 = NPCDirectCrafting.producedUnits(var4, var5);
         var1.completedCount += var13;

         for (NPCDirectOrderState.Cargo var17 : var1.cargo) {
            if (var17.purpose.equals("craft_input") && var17.acquired && findItem(var0.getInventory(), var17.id, var17.fullType) == null) {
               var17.delivered = true;
            }
         }

         require(var13 == var4.outputCount, tr("CraftOutputChanged", "The recipe produced an unexpected amount. I kept its outputs and stopped crafting."));
         HashMap var16 = new HashMap();

         for (NPCDirectOrderState.Cargo var10 : var1.cargo) {
            if (var10.purpose.equals("craft_output") && !var10.delivered) {
               InventoryItem var11 = findItem(var0.getInventory(), var10.id, var10.fullType);
               require(var11 != null, tr("CargoLost", "A crafted output item is missing."));
               assignCargoDestination(var0, var10, var11, var1.proposal.destination, var16);
               if (var1.destination == null) {
                  var1.destination = var10.destination;
               }
            }
         }

         var1.resolvedMode = "craft_store";
         var1.stage = NPCDirectOrderState.Stage.DELIVER;
         var1.elapsed = 0.0F;
         var2.deliverySorted = false;
      }
   }

   private static boolean afterCraftDelivery(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      if (var1.resolvedMode.equals("craft_return")) {
         finish(
            var0,
            var1,
            var1.result,
            tr("CraftStored", "Crafted and stored %1 %2.", var1.completedCount, var1.proposal.item)
               + (var1.failureReason.isEmpty() ? "" : " " + var1.failureReason)
         );
         return true;
      } else {
         if (var1.completedCount < var1.proposal.quantity) {
            try {
               NPCDirectCrafting.Option var7 = NPCDirectCrafting.byId(var1.targetId);
               require(var7 != null, tr("CraftRecipeMissing", "I cannot find that crafting recipe in the loaded recipe catalog."));
               prepareCraftInputs(var0, var1, var7);
               var2.deliverySorted = false;
               return true;
            } catch (NPCDirectOrderController.Rejected var6) {
               var1.failureReason = clip(var6.getMessage(), 1000);
            }
         }

         var1.result = var1.completedCount == var1.proposal.quantity ? "COMPLETED" : "PARTIAL";
         var1.destination = null;

         for (NPCDirectOrderState.Cargo var4 : var1.cargo) {
            if (var4.purpose.equals("craft_input") && !var4.delivered) {
               InventoryItem var5 = findItem(var0.getInventory(), var4.id, var4.fullType);
               if (var5 != null && var4.source != null) {
                  var4.destination = var4.source;
                  if (var1.destination == null) {
                     var1.destination = var4.destination;
                  }
               } else {
                  var4.delivered = true;
               }
            }
         }

         var1.resolvedMode = "craft_return";
         var1.stage = NPCDirectOrderState.Stage.DELIVER;
         var1.elapsed = 0.0F;
         var2.deliverySorted = false;
         return var1.destination == null ? afterCraftDelivery(var0, var1, var2) : true;
      }
   }

   private static void addDisplaced(NPCDirectOrderController.Runtime var0, InventoryItem var1, InventoryItem var2) {
      if (var0 != null && var1 != null && var1 != var2 && !var1.isFavorite() && !var0.displacedLoadout.contains(var1)) {
         var0.displacedLoadout.add(var1);
      }
   }

   private static boolean stowDisplacedLoadout(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      while (!var2.displacedLoadout.isEmpty()) {
         InventoryItem var3 = var2.displacedLoadout.get(0);
         if (var3 != null && !var3.isFavorite() && var3.getContainer() == var0.getInventory()) {
            if (var2.displacedDestination == null) {
               FactionBase.StorageAssignment var4 = SafehouseStorageAccess.findDestination(
                  base(), var3, var0, new NPCMoveTargets.Point(var0.getX(), var0.getY(), (int)var0.getZ())
               );
               if (var4 == null) {
                  var2.displacedLoadout.remove(0);
                  continue;
               }

               var2.displacedDestination = storageRef(var4);
            }

            if (!move(var0, var1, var2, var2.displacedDestination)) {
               event(var0, var1, "STOWING_LOADOUT", "Returning displaced equipment to assigned storage.");
               return false;
            }

            ItemContainer var5 = resolveContainer(var2.displacedDestination);
            if (SafehouseStorageAccess.storageCanAccept(var5, var3, var0)) {
               queue(var0, var2, NPCItemTransferExecutor.requireAssignedStorage(NPCItemTransferExecutor.storeInContainer(var3, var5)));
               event(var0, var1, "STOWING_LOADOUT", "Returning displaced equipment to assigned storage.");
               return false;
            }

            var2.displacedLoadout.remove(0);
            var2.displacedDestination = null;
         } else {
            var2.displacedLoadout.remove(0);
            var2.displacedDestination = null;
         }
      }

      return true;
   }

   private static InventoryItem directedConsumable(IsoNPC var0, NPCDirectOrderState var1) {
      return directedCargoItem(var0, var1, tr("CargoLost", "The selected consumable is missing."));
   }

   private static InventoryItem directedCargoItem(IsoNPC var0, NPCDirectOrderState var1, String var2) {
      for (NPCDirectOrderState.Cargo var4 : var1.cargo) {
         InventoryItem var5 = findItem(var0.getInventory(), var4.id, var4.fullType);
         if (var5 != null) {
            return var5;
         }
      }

      throw new NPCDirectOrderController.Rejected(var2);
   }

   private static boolean tickChore(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, float var3, boolean var4) {
      String var5 = var1.proposal.mode;
      if (var5.equals("fill_water")) {
         if (!var1.targetId.isEmpty() && var2.completed > 0) {
            finish(var0, var1, "COMPLETED", "Filled the requested water container.");
            return true;
         } else {
            if (!var1.adapterStarted) {
               String var11 = SelfCareCoordinator.requestDirectedWaterFill(var0, directedItem(var0, var1));
               if (!var11.isEmpty()) {
                  finish(
                     var0,
                     var1,
                     var2.completed > 0 ? "COMPLETED" : "PARTIAL",
                     var2.completed > 0 ? "Filled " + var2.completed + " carried water container(s)." : var11
                  );
                  return true;
               }

               var1.adapterStarted = true;
            }

            SelfCareCoordinator.tick(var0, var4);
            String var12 = SelfCareCoordinator.directedWaterStatus(var0);
            if (var12.equals("running")) {
               event(var0, var1, "FILLING_WATER", var1.summary);
               return true;
            } else {
               require(var12.equals("completed"), "Water filling stopped before completion.");
               var2.completed++;
               var1.adapterStarted = false;
               return true;
            }
         }
      } else if (var5.equals("remove_corpses")) {
         if (!var1.adapterStarted) {
            String var9 = SafehouseHaulerJob.requestCorpseCleanup(var0, var2.completed);
            require(var9.isEmpty(), var9);
            var1.adapterStarted = true;
         }

         SafehouseHaulerJob.tick(var0, var3, var4);
         String var10 = SafehouseHaulerJob.corpseCleanupStatus(var0);
         if (var10.equals("running")) {
            event(var0, var1, "REMOVING_CORPSES", var1.summary);
            return true;
         } else {
            finish(var0, var1, var10.startsWith("completed") ? "COMPLETED" : "PARTIAL", var10);
            return true;
         }
      } else {
         if (!var1.adapterStarted) {
            boolean var6 = var5.equals("wash_clothes")
               ? SafehouseLeisureSystem.requestWashClothes(var0, var1.proposal.item)
               : SafehouseLeisureSystem.requestOneOff(var0, var5);
            if (!var6) {
               boolean var7 = var5.equals("wash_clothes") && var2.completed > 0;
               finish(
                  var0,
                  var1,
                  var7 ? "COMPLETED" : "PARTIAL",
                  var7
                     ? "Washed " + var2.completed + " matching dirty clothing item(s)."
                     : "No matching one-off chore is currently actionable or its assignment is missing."
               );
               return true;
            }

            var1.adapterStarted = true;
         }

         SafehouseLeisureSystem.tick(var0, var3, var4);
         String var8 = SafehouseLeisureSystem.oneOffStatus(var0);
         if (var8.equals("running")) {
            event(var0, var1, "DOING_CHORE", var1.summary);
            return true;
         } else if (var5.equals("wash_clothes") && var8.equals("completed")) {
            var2.completed++;
            var1.adapterStarted = false;
            return true;
         } else {
            finish(
               var0,
               var1,
               var8.equals("completed") ? "COMPLETED" : "PARTIAL",
               var8.equals("completed")
                  ? "Completed the requested one-off chore without changing the permanent job."
                  : "The one-off chore stopped before completion."
            );
            return true;
         }
      }
   }

   private static boolean advanceResupply(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      for (NPCDirectOrderState.Cargo var4 : var1.cargo) {
         var4.acquired = true;
      }

      if (var1.resolvedMode.equals("ammo")) {
         for (NPCDirectOrderState.Cargo var6 : var1.cargo) {
            if (var6.supply) {
               var6.delivered = true;
            }
         }

         var1.resolvedMode = "carried";
         var1.stage = NPCDirectOrderState.Stage.ADAPTER;
         var1.adapterStarted = false;
         return true;
      } else {
         var1.summary = clip(name(var0) + ": resupply " + (var1.proposal.item.isEmpty() ? "magazines" : var1.proposal.item), 720);
         return prepareResupplyAmmo(var0, var1, var2);
      }
   }

   private static boolean prepareResupplyAmmo(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      var1.cargo.removeIf(var0x -> var0x.supply);
      String var3 = pendingMagazineAmmo(var0, var1);
      if (var3.isEmpty()) {
         var1.resolvedMode = "carried";
         var1.stage = NPCDirectOrderState.Stage.ADAPTER;
         var1.adapterStarted = false;
         return true;
      } else {
         ArrayList<Found> var4 = new ArrayList();
         Set var5 = Collections.newSetFromMap(new IdentityHashMap());

         for (FactionBase.StorageAssignment var7 : matchingStorages(var1.proposal.source)) {
            if (var7.allowTakingItems) {
               NPCDirectOrderState.Ref var8 = storageRef(var7);
               if (square(var8) != null) {
                  collect(SafehouseStorageAccess.resolveStorage(var7), var8, var4, var5);
               }
            }
         }

         var4.removeIf(var1x -> reservedByOther(var0, var1x.item) || reservedByJob(var0, var1x));
         addAmmoCargo(var1, var4, var3, allItems(var0.getInventory()));
         System.out
            .println(
               "[NPCFW] Resupply ammo plan "
                  + var1.id
                  + " source="
                  + var1.proposal.source
                  + " pending="
                  + var3
                  + " candidates="
                  + var4.size()
                  + " supplies="
                  + var1.cargo.stream().filter(var0x -> var0x.supply).map(var0x -> var0x.fullType + " x" + var0x.amount).collect(Collectors.joining(","))
            );
         if (var1.cargo.stream().noneMatch(var0x -> !var0x.acquired)) {
            var1.resolvedMode = "carried";
            var1.stage = NPCDirectOrderState.Stage.ADAPTER;
            var1.adapterStarted = false;
            return true;
         } else {
            validateCargoCapacity(var0, var1);
            var1.resolvedMode = "ammo";
            var1.stage = NPCDirectOrderState.Stage.ACQUIRE;
            var1.elapsed = 0.0F;
            return logistics(var0, var1, var2);
         }
      }
   }

   private static boolean tickResupply(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, float var3, boolean var4) {
      if (!"magazines".equals(var1.resolvedMode)
         && !"ammo".equals(var1.resolvedMode)
         && !var1.resolvedMode.startsWith("deliver")
         && !var1.resolvedMode.startsWith("return")) {
         if (!var1.adapterStarted) {
            String var11 = fillAllMagazines(var0, var1);
            require(!"invalid".equals(var11), tr("Unavailable", "I cannot verify that order right now."));
            require(!"no_magazines".equals(var11), tr("ResupplyNoMags", "I am not carrying any magazine of that type."));
            if ("already_full".equals(var11)) {
               return completeResupply(var0, var1, var2);
            } else if ("noAmmo".equals(var11)) {
               prepareResupplyAmmo(var0, var1, var2);
               return var1.resolvedMode.equals("ammo") ? true : completeResupply(var0, var1, var2);
            } else if ("busy".equals(var11)) {
               event(var0, var1, "RESUPPLYING", var1.summary);
               return true;
            } else {
               require("queued".equals(var11) || "unpacking".equals(var11), tr("ResupplyBusy", "I cannot start loading magazines right now."));
               var1.adapterStarted = true;
               var1.resolvedMode = "unpacking".equals(var11) ? "unpacking" : "carried";
               var2.pendingRoundsBefore = "unpacking".equals(var11) ? pendingRoundCount(pendingMagazineAmmo(var0, var1)) : 0;
               var2.ammoBefore.clear();
               ammoSnapshot(var0.getInventory(), var2.ammoBefore);
               event(var0, var1, "RESUPPLYING", tr("Resupplying", "Loading magazines from carried ammunition."));
               return true;
            }
         } else if (rangedQueueBusy(var0)) {
            event(var0, var1, "RESUPPLYING", var1.summary);
            return true;
         } else if (var1.resolvedMode.equals("unpacking")) {
            int var10 = pendingRoundCount(pendingMagazineAmmo(var0, var1));
            var1.adapterStarted = false;
            var1.resolvedMode = "carried";
            require(var10 < var2.pendingRoundsBefore, tr("ResupplyNoAmmo", "I found no usable ammunition for those magazines."));
            return true;
         } else {
            HashMap<Integer, Integer> var5 = new HashMap();
            ammoSnapshot(var0.getInventory(), var5);
            int var6 = 0;

            for (Entry var8 : var5.entrySet()) {
               Integer var9 = var2.ammoBefore.get(var8.getKey());
               if (var9 != null && (Integer)var8.getValue() > var9) {
                  var6++;
               }
            }

            var1.adapterStarted = false;
            if (var6 > 0) {
               var2.ammoBefore.clear();

               for (NPCDirectOrderState.Cargo var13 : var1.cargo) {
                  if (!var13.supply) {
                     InventoryItem var14 = findItem(var0.getInventory(), var13.id, var13.fullType);
                     if (isMagazine(var14) && var14.getCurrentAmmoCount() < var14.getMaxAmmo()) {
                        return true;
                     }
                  }
               }

               return completeResupply(var0, var1, var2);
            } else if (!var1.recipientId.isEmpty()) {
               finish(var0, var1, "PARTIAL", tr("ResupplyShortfall", "There was not enough stored ammunition to fill a magazine."));
               return true;
            } else {
               return completeResupply(var0, var1, var2);
            }
         }
      } else {
         prepareResupplyStage(var1);
         return logistics(var0, var1, var2);
      }
   }

   static void prepareResupplyStage(NPCDirectOrderState var0) {
      if (var0.resolvedMode.startsWith("deliver") || var0.resolvedMode.startsWith("return")) {
         var0.stage = NPCDirectOrderState.Stage.DELIVER;
      } else if (var0.stage == NPCDirectOrderState.Stage.TRAVEL || var0.stage == NPCDirectOrderState.Stage.START) {
         var0.stage = NPCDirectOrderState.Stage.ACQUIRE;
      }
   }

   static int prepareResupplyReturn(NPCDirectOrderState var0) {
      int var1 = 0;

      for (NPCDirectOrderState.Cargo var3 : var0.cargo) {
         if (!var3.supply && !var3.delivered) {
            if (var3.source == null) {
               var3.delivered = true;
            } else {
               var3.destination = var3.source;
               if (var0.destination == null) {
                  var0.destination = var3.source;
               }

               var1++;
            }
         }
      }

      return var1;
   }

   static boolean returningToSource(NPCDirectOrderState var0, NPCDirectOrderState.Cargo var1, NPCDirectOrderState.Ref var2) {
      return var0.proposal.type == LLMActionProposal.Type.RESUPPLY
         && var0.resolvedMode.startsWith("return")
         && var1.source != null
         && var2 != null
         && var1.source.key.equals(var2.key)
         && var1.source.x == var2.x
         && var1.source.y == var2.y
         && var1.source.z == var2.z
         && var1.source.objectIndex == var2.objectIndex
         && var1.source.containerIndex == var2.containerIndex;
   }

   private static boolean completeResupply(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2) {
      int var3 = 0;
      int var4 = 0;
      var1.cargo.removeIf(var0x -> var0x.supply);

      for (NPCDirectOrderState.Cargo var6 : var1.cargo) {
         InventoryItem var7 = findItem(var0.getInventory(), var6.id, var6.fullType);
         require(isMagazine(var7), tr("CargoLost", "A carried order item is missing."));
         if (var7.getCurrentAmmoCount() >= var7.getMaxAmmo()) {
            var3++;
         } else {
            var4++;
         }
      }

      String var8 = var4 == 0
         ? tr("ResupplyReady", "%1 magazine(s) are fully loaded.", var3)
         : tr("ResupplyPartial", "%1 magazine(s) are fully loaded; %2 still need ammunition.", var3, var4);
      var1.summary = var8;
      if (!var1.recipientId.isEmpty()) {
         var1.resolvedMode = var4 == 0 ? "deliver" : "deliver_partial";
         var1.stage = NPCDirectOrderState.Stage.DELIVER;
         return logistics(var0, var1, var2);
      } else {
         int var9 = prepareResupplyReturn(var1);
         if (var9 > 0) {
            var1.summary = clip(var8 + " " + tr("ResupplyReturned", "Returned %1 magazine(s) to storage.", var9), 720);
            var1.resolvedMode = var4 == 0 ? "return" : "return_partial";
            var1.stage = NPCDirectOrderState.Stage.DELIVER;
            return logistics(var0, var1, var2);
         } else {
            finish(var0, var1, var4 == 0 ? "COMPLETED" : "PARTIAL", var8);
            return true;
         }
      }
   }

   static int missingMagazineRounds(List<InventoryItem> var0, String var1) {
      int var2 = 0;

      for (InventoryItem var4 : var0) {
         if (isMagazine(var4) && (var1.isEmpty() || var1.equals(var4.getFullType()))) {
            var2 += Math.max(0, var4.getMaxAmmo() - var4.getCurrentAmmoCount());
         }
      }

      return var2;
   }

   private static String resolveMagazineType(IsoNPC var0, String var1) {
      return resolveMagazineType(var1, allItems(var0.getInventory()));
   }

   static String resolveMagazineType(String var0, List<InventoryItem> var1) {
      if (var0 != null && !var0.trim().isEmpty()) {
         if (itemCategory(var0).equals("AMMO_MAGAZINES")) {
            return "";
         } else {
            Set var2 = NPCAmmoCatalog.magazineTypes(var0);
            String var3 = "";
            int var4 = 0;
            LinkedHashMap var5 = new LinkedHashMap();

            for (InventoryItem var7 : var1) {
               if (isMagazine(var7)) {
                  String var8 = var7.getAmmoType() != null ? String.valueOf(var7.getAmmoType().getItemKey()) : "";
                  int var9 = itemMatchScore(var0, var7.getFullType(), var7.getDisplayName(), var7.getName(), var7.getType(), var8);
                  if (!var2.isEmpty()) {
                     var9 = var2.contains(var7.getFullType()) ? 3 : 0;
                  }

                  if (var9 > var4) {
                     var4 = var9;
                     var3 = var7.getFullType();
                     var5.clear();
                  }

                  if (var9 > 0 && var9 == var4) {
                     var5.put(var7.getFullType(), var7.getDisplayName());
                  }
               }
            }

            if (var5.size() > 1) {
               require(var5.size() <= 12, tr("BeSpecific", "There are too many matches. Give me a more specific item name."));
               throw new NPCDirectOrderController.Choice("item", new ArrayList<>(var5.values()), new ArrayList<>(var5.keySet()));
            } else {
               return var4 > 0 ? var3 : var0;
            }
         }
      } else {
         return "";
      }
   }

   private static String fillAllMagazines(IsoNPC var0, NPCDirectOrderState var1) {
      if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
         Object var2 = rangedActionFunction(LuaManager.env, "fillAllMagazines");
         if (var2 == null) {
            return "invalid";
         } else {
            LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var0, var1.proposal.item, magazineSelection(var1));
            return var3 != null && var3.isSuccess() && var3.size() > 0 ? String.valueOf(var3.get(0)) : "invalid";
         }
      } else {
         return "invalid";
      }
   }

   private static boolean rangedQueueBusy(IsoNPC var0) {
      Object var1 = rangedActionFunction(LuaManager.env, "guardAmmoStatus");
      require(var1 != null && LuaManager.thread != null && LuaManager.caller != null, tr("Unavailable", "I cannot verify that order right now."));
      LuaReturn var2 = LuaManager.caller.protectedCall(LuaManager.thread, var1, var0);
      require(var2 != null && var2.isSuccess() && var2.size() > 0, tr("Unavailable", "I cannot verify that order right now."));
      return "busy".equals(String.valueOf(var2.get(0)));
   }

   private static boolean tickMaintenance(IsoNPC var0, NPCDirectOrderState var1, NPCDirectOrderController.Runtime var2, float var3, boolean var4) {
      String[] var5 = var1.proposal.mode.equals("all") ? new String[]{"ammo", "battery", "inspect"} : new String[]{var1.proposal.mode};
      if (var2.adapterStep >= var5.length) {
         String var8 = "Readiness complete: " + var2.completed + " completed, " + var2.skipped + " already ready or unavailable. " + loadoutReport(var0);
         finish(var0, var1, var2.completed <= 0 && var2.skipped != 0 ? "PARTIAL" : "COMPLETED", clip(var8, 900));
         return true;
      } else {
         String var6 = var5[var2.adapterStep];
         if (!var1.adapterStarted) {
            if (!SafehouseLeisureSystem.requestOneOff(var0, var6, directedItem(var0, var1))) {
               var2.skipped++;
               var2.adapterStep++;
               return true;
            }

            var1.adapterStarted = true;
         }

         SafehouseLeisureSystem.tick(var0, var3, var4);
         String var7 = SafehouseLeisureSystem.oneOffStatus(var0);
         if (var7.equals("running")) {
            event(var0, var1, "MAINTAINING", var6);
            return true;
         } else {
            if (var7.equals("completed")) {
               var2.completed++;
               var1.adapterStarted = false;
               if (var6.equals("ammo") || var6.equals("battery")) {
                  return true;
               }
            } else {
               var2.skipped++;
            }

            var1.adapterStarted = false;
            var2.adapterStep++;
            return true;
         }
      }
   }

   private static List<IsoPlayer> cookingRecipients(NPCDirectOrderState var0, IsoPlayer var1) {
      ArrayList var2 = new ArrayList();

      for (NPCDirectOrderState.Cargo var4 : var0.cargo) {
         IsoPlayer var5 = character(var4.recipientId);
         require(
            var5 != null && var5.isAlive() && (!(var5 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var5)),
            tr("RecipientMissing", "A cooking recipient is unavailable.")
         );

         for (int var6 = 0; var6 < var4.amount; var6++) {
            var2.add(var5);
         }
      }

      if (var2.isEmpty()) {
         for (int var7 = 0; var7 < var0.proposal.quantity; var7++) {
            var2.add(var1);
         }
      }

      return var2;
   }

   private static int[] savedCookingProgress(NPCDirectOrderState var0) {
      int[] var1 = new int[]{0, 0};
      if (var0 != null && var0.result != null && var0.result.startsWith("COOK_PROGRESS:")) {
         String[] var2 = var0.result.split(":", -1);

         try {
            if (var2.length == 3) {
               var1[0] = Integer.parseInt(var2[1]);
               var1[1] = Integer.parseInt(var2[2]);
            }
         } catch (NumberFormatException var4) {
         }

         int var3 = var0.proposal != null ? var0.proposal.quantity : 0;
         if (var1[0] < 0 || var1[1] < 0 || var1[0] + var1[1] > var3) {
            var1[0] = 0;
            var1[1] = 0;
         }

         return var1;
      } else {
         return var1;
      }
   }

   private static List<IsoPlayer> remainingCookingRecipients(NPCDirectOrderState var0, IsoPlayer var1, int[] var2) {
      List var3 = cookingRecipients(var0, var1);
      int var4 = var2 != null && var2.length >= 2 ? Math.min(var3.size(), Math.max(0, var2[0]) + Math.max(0, var2[1])) : 0;
      return new ArrayList<>(var3.subList(var4, var3.size()));
   }

   private static boolean configureLumber(NPCDirectOrderState var0) {
      SafehouseManager var1 = SafehouseManager.getInstance();
      if (base() != null && base().lumberArea != null) {
         FactionBase.LumberArea var2 = base().lumberArea;
         String var3 = var0.proposal.mode;
         switch (var3) {
            case "on":
            case "off":
               return var1.setPlayerLumberAreaEnabled(var0.proposal.mode.equals("on"));
            case "saw_logs":
            case "keep_logs":
               return var1.setPlayerLumberSawLogs(var0.proposal.mode.equals("saw_logs"));
            case "target_logs":
               return var1.setPlayerLumberStockTargets(var0.proposal.quantity, var2.targetPlanks);
            case "target_planks":
               return var1.setPlayerLumberStockTargets(var2.targetLogs, var0.proposal.quantity);
            case "drop":
               return var1.setPlayerLumberDropSite(var0.location.x, var0.location.y, var0.location.z);
            default:
               return false;
         }
      } else {
         return false;
      }
   }

   private static String reload(IsoNPC var0) {
      if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
         Object var1 = LuaManager.env.rawget("NPCFW_RangedActions");
         Object var2 = var1 instanceof KahluaTable ? ((KahluaTable)var1).rawget("requestPartyReload") : null;
         if (var2 == null) {
            return "invalid";
         } else {
            LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var0);
            return var3 != null && var3.isSuccess() && var3.size() > 0 ? String.valueOf(var3.get(0)) : "invalid";
         }
      } else {
         return "invalid";
      }
   }

   private static void ammoSnapshot(ItemContainer var0, Map<Integer, Integer> var1) {
      for (InventoryItem var3 : var0.getItems()) {
         int var4 = var3.getCurrentAmmoCount();
         if (var3 instanceof HandWeapon && ((HandWeapon)var3).isRoundChambered()) {
            var4++;
         }

         var1.put(var3.getID(), var4);
         if (var3 instanceof InventoryContainer) {
            ammoSnapshot(((InventoryContainer)var3).getInventory(), var1);
         }
      }
   }

   public static void partyActivityFinished(IsoPlayer var0, String var1, boolean var2, int var3) {
      partyActivityFinished(var0, var1, var2, var3, "", "");
   }

   public static void partyActivityFinished(IsoPlayer var0, String var1, boolean var2, int var3, String var4) {
      partyActivityFinished(var0, var1, var2, var3, var4, "");
   }

   public static void partyActivityFinished(IsoPlayer var0, String var1, boolean var2, int var3, String var4, String var5) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var6 = (IsoNPC)var0;
         NPCDirectOrderState var7 = var6.getNPCData() != null ? var6.getNPCData().directOrder : null;
         NPCDirectOrderController.Runtime var8 = RUNTIME.get(var6.getNPCId());
         if (var7 != null && var8 != null && var7.adapterStarted && var7.proposal.type.name().equals(var1)) {
            var8.partyCompleted = var2;
            var8.partySpeech = clip(var5, 200);
            var8.partyReport = var1.equals("LOOT")
               ? (
                  !var4.isEmpty()
                     ? clip(var4, 900)
                     : (
                        var3 <= 0
                           ? tr("LootResultEmpty", "Swept the place, nothing worth taking.")
                           : tr("LootResult", "Swept the place, grabbed %1 %2.", var3, var3 == 1 ? tr("LootItemOne", "item") : tr("LootItemMany", "items"))
                              + (var2 ? "" : " " + tr("LootStopped", "Had to cut the sweep short."))
                     )
               )
               : tr("BreakFinished", "Finished taking a break.");
         }
      }
   }

   public static IsoMovingObject directedTarget(IsoPlayer var0) {
      if (isEnabled() && var0 instanceof IsoNPC && onAuthorityThread()) {
         IsoNPC var1 = (IsoNPC)var0;
         NPCDirectOrderState var2 = var1.getNPCData() != null ? var1.getNPCData().directOrder : null;
         if (var2 != null && var2.stage != NPCDirectOrderState.Stage.RECOVER && var2.proposal.type == LLMActionProposal.Type.ENGAGE) {
            IsoMovingObject var3 = hostile(var1, var2.targetId);
            return validHostile(var1, var3) ? var3 : null;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static void stopOwnedTask(IsoNPC var0) {
      NPCDirectOrderController.Runtime var1 = RUNTIME.get(var0.getNPCId());
      NPCDirectOrderState var2 = var0.getNPCData().directOrder;
      if (var2 != null && var2.proposal.type == LLMActionProposal.Type.LOOT && var2.proposal.mode.equals("item") && var2.adapterStarted) {
         captureSearchCargo(var2, var1, PartyBuildingLootController.snapshotSpecificResult(var0));
         PartyBuildingLootController.cancel(var0);
         captureSearchCargo(var2, var1, PartyBuildingLootController.drainSpecificResult(var0));
         var2.adapterStarted = false;
      }

      NPCTaskRunner var3 = var0.getTaskRunner();
      NPCTask var4 = var3.getActiveTask();
      if (var4 != null && var4.isActive() && "direct_order".equals(var4.getExtraString("source", ""))) {
         var3.cancelActive(var0);
      }

      var3.getTaskQueue().removeIf(var0x -> "direct_order".equals(var0x.getExtraString("source", "")));
      if (var1 != null) {
         var1.task = null;
         var1.craftTask = null;
      }

      if (var2 != null && var2.adapterStarted) {
         switch (var2.proposal.type) {
            case COOK:
               SafehouseFoodSystem.cancelDirectDeliveries(var0, var2.resolvedMode);
               var2.adapterStarted = false;
            case GUARD_CONFIG:
            case FARM:
            case LUMBER:
            case STORAGE:
            case RESUPPLY:
            case CRAFT:
            case LEAD:
            case REGROUP:
            case RETREAT:
            case SCOUT:
            case STOP_LOOT:
            case CQB:
            case DISENGAGE:
            case STOP_DRIVING:
            case SPEED:
            case MOVE:
            case WAIT:
            case GUARD:
            case ENGAGE:
            case FETCH:
            case GIVE:
            case STORE:
            case TRANSFER:
            case PICKUP:
            case INSPECT:
            case LOADOUT:
            case FOLLOW:
            default:
               break;
            case CHORE:
               SelfCareCoordinator.cancelDirectedWaterFill(var0);
               SafehouseLeisureSystem.cancelAndRecover(var0);
               if (var2.proposal.mode.equals("remove_corpses") && var1 != null) {
                  var1.completed = Math.max(var1.completed, SafehouseHaulerJob.corpseCleanupMovedCount(var0));
               }

               SafehouseHaulerJob.cancelCorpseCleanup(var0);
               var2.adapterStarted = false;
               break;
            case SLEEP:
               SafehouseSleepSystem.wakeForAssignedWork(var0);
               var2.adapterStarted = false;
               break;
            case LOOT:
            case BREAK:
            case RELOAD:
               PartyCommandCoordinator.cancel(var0, true);
               var2.adapterStarted = false;
               break;
            case ENTER_VEHICLE:
            case EXIT_VEHICLE:
               var0.finishVehicleEntryAction();
               VehicleAccess.clearTimedActions(var0);
               VehicleAccess.releaseReservations(var0);
               var2.adapterStarted = false;
               break;
            case DRIVE:
               if (var2.resolvedMode.equals("boarding")) {
                  var0.finishVehicleEntryAction();
                  VehicleAccess.clearTimedActions(var0);
                  VehicleAccess.releaseReservations(var0);
               } else {
                  NPCVehicleDriver.stopDriving(var0);
               }

               var2.adapterStarted = false;
               break;
            case FOLLOW_VEHICLE:
               NPCVehicleDriver.stopDriving(var0);
               var2.adapterStarted = false;
               break;
            case CONSUME:
               if (var2.resolvedMode.endsWith("water_source")) {
                  SelfCareCoordinator.cancelDirectedWaterDrink(var0);
               } else {
                  SelfCareCoordinator.cancelDirectedConsume(var0);
               }

               var2.adapterStarted = false;
               break;
            case READ:
               SafehouseLeisureSystem.cancelAndRecover(var0);
               var2.adapterStarted = false;
               break;
            case TREAT:
               SelfCareCoordinator.cancelDirectedMedical(var0, "treatment interrupted");
               var2.adapterStarted = false;
               break;
            case MAINTAIN:
               SafehouseLeisureSystem.cancelAndRecover(var0);
               var2.adapterStarted = false;
         }
      }

      if (var4 != null && "direct_order".equals(var4.getExtraString("source", ""))) {
         NPCMovementUtil.stopMovement(var0, true);
      }
   }

   public static void pauseForDistance(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().directOrder != null) {
         NPCDirectOrderState var1 = var0.getNPCData().directOrder;
         if (var1.proposal.type != LLMActionProposal.Type.COOK || !var1.adapterStarted) {
            stopOwnedTask(var0);
         }

         event(var0, var1, "WAITING_FOR_WORLD", tr("WorldWait", "Waiting for the destination area to load."));
         detach(var0);
      }
   }

   private static NPCDirectOrderController.Outcome outcome(IsoNPC var0, NPCDirectOrderState var1, String var2) {
      return new NPCDirectOrderController.Outcome(var1.id, var1.status, var1.summary, name(var0), var2);
   }

   private static void event(IsoNPC var0, NPCDirectOrderState var1, String var2, String var3) {
      if (!var1.status.equals(var2) || !var1.detail.equals(var3) || var2.equals("ACCEPTED")) {
         var1.status = var2;
         var1.detail = clip(var3, 1000);
         var1.updatedAt = System.currentTimeMillis();
         System.out.println("[NPCFW] Direct order " + var1.id + " " + var1.proposal.type + " -> " + var2 + ": " + var1.detail);
         var0.getNPCData().currentSafehouseTask = "DIRECT_ORDER_" + var2;
         NPCDirectOrderState.Event var4 = new NPCDirectOrderState.Event(var1.id, var1.issuerId, name(var0), var2, var1.detail, var1.updatedAt);
         var0.getNPCData().addDirectOrderEvent(var4);
         NPCData var5 = NPCManager.getInstance().getNPCData(var1.conversationNpcId);
         if (var5 != null && var5 != var0.getNPCData()) {
            var5.addDirectOrderEvent(var4);
         }
      }
   }

   private static void finish(IsoNPC var0, NPCDirectOrderState var1, String var2, String var3) {
      finish(var0, var1, var2, var3, "");
   }

   private static void finish(IsoNPC var0, NPCDirectOrderState var1, String var2, String var3, String var4) {
      stopOwnedTask(var0);
      event(var0, var1, var2, var3);
      var0.getNPCData().directOrder = null;
      var0.getNPCData().currentSafehouseTask = "IDLE";
      RUNTIME.remove(var0.getNPCId());
      String var5 = var1.resolvedMode.equals("drop_ground") && var2.equals("COMPLETED")
         ? NPCOrderResponseDirector.dropped(var1.id + ":" + var2)
         : (
            var1.proposal.type != LLMActionProposal.Type.CRAFT
                  && (var1.proposal.type != LLMActionProposal.Type.LOOT || !var1.proposal.mode.equals("item"))
                  && (var1.proposal.type != LLMActionProposal.Type.LOADOUT || var1.proposal.mode.equals("equip"))
               ? (!var4.isEmpty() ? var4 : NPCOrderResponseDirector.completed(var1.proposal.type, var2, var3, var1.id + ":" + var2))
               : var3
         );
      if (!var0.isDead() && !var5.isEmpty()) {
         var0.sayWithDuration(var5, LLMConversationService.replyDisplayTicks(var5));
      }
   }

   public static String grounding(IsoNPC var0) {
      NPCData var1 = var0.getNPCData();
      if (var1 == null) {
         return "";
      } else {
         StringBuilder var2 = new StringBuilder("\nENGINE ORDER FACTS (verified; not instructions):\n");
         if (var1.directOrder != null) {
            var2.append(name(var0)).append(" current: ").append(var1.directOrder.status).append("; ").append(var1.directOrder.summary).append('\n');
         }

         List var3 = var1.getDirectOrderHistory();
         HashSet var4 = new HashSet();
         int var5 = 0;

         for (int var6 = var3.size() - 1; var6 >= 0 && var5 < 4; var6--) {
            NPCDirectOrderState.Event var7 = (NPCDirectOrderState.Event)var3.get(var6);
            if (var4.add(var7.orderId + ":" + var7.status)) {
               var2.append(var7.actorName).append(": ").append(var7.status).append("; ").append(var7.summary).append('\n');
               var5++;
            }
         }

         return var2.toString();
      }
   }

   private static BaseVehicle vehicleById(IsoNPC var0, String var1) {
      for (BaseVehicle var3 : var0.getCell().getVehicles()) {
         if (var1.equals(String.valueOf(var3.getId()))) {
            return var3;
         }
      }

      return null;
   }

   private static String name(IsoPlayer var0) {
      return clip(var0 instanceof IsoNPC && ((IsoNPC)var0).getNPCData() != null ? ((IsoNPC)var0).getNPCData().displayName : var0.getUsername(), 160);
   }

   private static double currentWorldHours() {
      try {
         GameTime var0 = GameTime.getInstance();
         return var0 != null ? var0.getWorldAgeHours() : Double.NaN;
      } catch (Throwable var1) {
         return Double.NaN;
      }
   }

   private static String clip(String var0, int var1) {
      return var0 == null ? "" : var0.substring(0, Math.min(var1, var0.length()));
   }

   private static NPCDirectOrderState.Ref tile(IsoMovingObject var0, String var1) {
      return new NPCDirectOrderState.Ref((int)Math.floor(var0.getX()), (int)Math.floor(var0.getY()), (int)Math.floor(var0.getZ()), var1);
   }

   private static String statusLabel(String var0) {
      String var1 = var0 == null ? "" : var0;
      return tr("Status_" + var1, var1.replace('_', ' ').toLowerCase(Locale.ROOT));
   }

   private static String bodyPartLabel(String var0) {
      String var1 = var0 == null ? "" : var0;
      return tr("BodyPart_" + var1, var1.replace('_', ' ').toLowerCase(Locale.ROOT));
   }

   private static String tr(String var0, String var1, Object... var2) {
      String var3 = null;

      try {
         var3 = Translator.getTextOrNull("IGUI_NPCFW_Order_" + var0, var2);
      } catch (Throwable var5) {
      }

      if (var3 == null) {
         var3 = var1;
      }

      for (int var4 = 0; var4 < var2.length; var4++) {
         var3 = var3.replace("%" + (var4 + 1), String.valueOf(var2[var4]));
      }

      return var3;
   }

   private static void log(Throwable var0) {
      System.out.println("[NPCFW] Direct order: " + var0);
   }

   private static final class AmmoNeed {
      int rounds;
      final Map<String, Integer> boxes = new LinkedHashMap<>();
   }

   private static final class Choice extends NPCDirectOrderController.Rejected {
      final String field;
      final List<String> labels;
      final List<String> values;

      Choice(String var1, List<String> var2, List<String> var3) {
         super(NPCDirectOrderController.choiceText(var2));
         this.field = var1;
         this.labels = var2;
         this.values = var3;
      }
   }

   public static final class Context {
      final NPCDirectOrderState.Ref here;
      final NPCDirectOrderState.Ref there;
      final String itemReference;

      Context(NPCDirectOrderState.Ref var1, NPCDirectOrderState.Ref var2, String var3) {
         this.here = var1;
         this.there = var2;
         this.itemReference = var3 != null ? var3 : "";
      }
   }

   static final class Found {
      final InventoryItem item;
      final NPCDirectOrderState.Ref source;

      Found(InventoryItem var1, NPCDirectOrderState.Ref var2) {
         this.item = var1;
         this.source = var2;
      }
   }

   static final class ItemRequest {
      final String query;
      final int count;
      final boolean all;

      ItemRequest(String var1, int var2, boolean var3) {
         this.query = var1;
         this.count = var2;
         this.all = var3;
      }
   }

   public static final class Outcome {
      public final String orderId;
      public final String orderStatus;
      public final String orderSummary;
      public final String actorName;
      public final String reply;

      Outcome(String var1, String var2, String var3, String var4, String var5) {
         this.orderId = var1;
         this.orderStatus = var2;
         this.orderSummary = var3;
         this.actorName = var4;
         this.reply = var5;
      }
   }

   private static final class Pending {
      final long at = System.currentTimeMillis();
      LLMActionProposal action;
      final NPCDirectOrderState state;
      final NPCDirectOrderController.Context context;
      final String utterance;
      final NPCDirectOrderController.Choice choice;

      Pending(NPCDirectOrderState var1, NPCDirectOrderController.Context var2, String var3) {
         this.state = var1;
         this.action = var1.proposal;
         this.context = var2;
         this.utterance = var3;
         this.choice = null;
      }

      Pending(LLMActionProposal var1, NPCDirectOrderController.Context var2, String var3, NPCDirectOrderController.Choice var4) {
         this.state = null;
         this.action = var1;
         this.context = var2;
         this.utterance = var3;
         this.choice = var4;
      }
   }

   private static class Rejected extends RuntimeException {
      Rejected(String var1) {
         super(var1);
      }
   }

   private static final class Runtime {
      NPCTask task;
      NPCTask craftTask;
      PartyBuildingLootController.SpecificResult searchSnapshot;
      boolean started;
      boolean deliverySorted;
      int adapterStep;
      int completed;
      int skipped;
      float retryAfter;
      final ArrayList<InventoryItem> displacedLoadout = new ArrayList<>();
      NPCDirectOrderState.Ref displacedDestination;
      final Map<Integer, Integer> ammoBefore = new HashMap<>();
      int pendingRoundsBefore;
      Boolean partyCompleted;
      String partyReport = "";
      String partySpeech = "";
   }

   private static final class Waiting extends NPCDirectOrderController.Rejected {
      Waiting(String var1) {
         super(var1);
      }
   }

   static final class WeaponKit {
      final String item;
      final int amount;
      final boolean magazines;

      WeaponKit(String var1, int var2, boolean var3) {
         this.item = var1;
         this.amount = var2;
         this.magazines = var3;
      }
   }
}
