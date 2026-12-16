package npcfw.conversation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import npcfw.ai.NPCFactionRelations;
import npcfw.core.IsoNPC;
import npcfw.data.NPCData;
import npcfw.data.NPCDirectOrderState;
import npcfw.safehouse.FarmingAreaScanner;
import npcfw.vehicle.VehicleRoadGraphShadow;
import se.krka.kahlua.vm.KahluaTable;
import zombie.GameTime;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.core.properties.IsoPropertyType;
import zombie.core.properties.PropertyContainer;
import zombie.globalObjects.GlobalObject;
import zombie.globalObjects.GlobalObjectSystem;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.WeaponPart;
import zombie.iso.BuildingDef;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMetaGrid;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.LosUtil;
import zombie.iso.RoomDef;
import zombie.iso.LosUtil.TestResults;
import zombie.iso.objects.IsoBarbecue;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoFireplace;
import zombie.iso.objects.IsoGenerator;
import zombie.iso.objects.IsoRadio;
import zombie.iso.objects.IsoStove;
import zombie.iso.objects.IsoTelevision;
import zombie.iso.objects.IsoWindow;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.iso.zones.Zone;
import zombie.scripting.objects.CharacterTrait;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehiclePart;

final class LLMAwareness {
   private static final float IMMEDIATE_RADIUS = 3.0F;
   private static final float NEARBY_RADIUS = 8.0F;
   static final float WORLD_RADIUS = 12.0F;
   private static final float ACTOR_RADIUS = 16.0F;
   private static final float OBSERVE_RADIUS = 20.0F;
   private static final float CLOSE_AWARENESS_RADIUS = 3.0F;
   private static final int MAX_CONTEXT_CHARS = 2800;
   private static final long SCAN_BUDGET_NANOS = 30000000L;
   private static final Pattern CONTROL_TEXT = Pattern.compile("[\\p{Cntrl}\\p{Cf}]+");
   private static final Pattern WHITESPACE_TEXT = Pattern.compile("\\s+");
   private static final Pattern NON_WORD_TEXT = Pattern.compile("[^\\p{L}\\p{N}]+");
   private static final int[][] NEAREST_FIRST = nearestFirst((int)Math.ceil(12.0) + 1);
   private static final int MAX_WORKING = 16;
   private static final long WORKING_MEMORY_MS = 120000L;
   private static final long OBSERVE_INTERVAL_MS = 2000L;
   private static final Map<String, ArrayDeque<LLMAwareness.WorkingFact>> WORKING = new ConcurrentHashMap<>();
   private static final Map<String, Long> NEXT_OBSERVE = new ConcurrentHashMap<>();
   private static final LLMAwareness.GeoPlace[] TOWNS = new LLMAwareness.GeoPlace[]{
      new LLMAwareness.GeoPlace("West Point", 11581.0F, 6916.0F, "westpoint"),
      new LLMAwareness.GeoPlace("Valley Station", 13056.0F, 6031.0F),
      new LLMAwareness.GeoPlace("Brandenburg", 2314.0F, 6253.0F),
      new LLMAwareness.GeoPlace("Riverside", 6300.0F, 5668.0F),
      new LLMAwareness.GeoPlace("Irvington", 2729.0F, 13797.0F),
      new LLMAwareness.GeoPlace("Fallas Lake (Doe Valley)", 7348.0F, 8371.0F, "fallas lake", "doe valley"),
      new LLMAwareness.GeoPlace("Ekron", 1020.0F, 9838.0F),
      new LLMAwareness.GeoPlace("Echo Creek", 4235.0F, 11069.0F),
      new LLMAwareness.GeoPlace("Rosewood", 8446.0F, 11556.0F),
      new LLMAwareness.GeoPlace("March Ridge", 9921.0F, 12603.0F),
      new LLMAwareness.GeoPlace("Muldraugh", 11181.0F, 9725.0F),
      new LLMAwareness.GeoPlace("Louisville", 12650.0F, 2500.0F, "lv")
   };
   private static final LLMAwareness.GeoPlace[] NAMED_LANDMARKS = new LLMAwareness.GeoPlace[]{
      new LLMAwareness.GeoPlace("McCoy Logging Company", 10340.0F, 9350.0F, "mccoy logging", "mccoys"),
      new LLMAwareness.GeoPlace("West Maple Country Club", 5925.0F, 6355.0F),
      new LLMAwareness.GeoPlace("Crossroads Mall", 13935.0F, 5835.0F),
      new LLMAwareness.GeoPlace("Grand Ohio Mall", 13595.0F, 1335.0F),
      new LLMAwareness.GeoPlace("Art Gallery of Louisville", 12545.0F, 1395.0F, "art gallery"),
      new LLMAwareness.GeoPlace("Fossoil Field", 13015.0F, 1580.0F),
      new LLMAwareness.GeoPlace("Louisville State University", 12400.0F, 2300.0F, "lsu"),
      new LLMAwareness.GeoPlace("West Point Town Hall", 11940.0F, 6876.0F),
      new LLMAwareness.GeoPlace("Rosewood Fire Department", 8141.0F, 11746.0F),
      new LLMAwareness.GeoPlace("Brandenburg Fire Department", 2076.0F, 6278.0F),
      new LLMAwareness.GeoPlace("Louisville Fire Department", 13711.0F, 1782.0F),
      new LLMAwareness.GeoPlace("Muldraugh Police Department", 10638.0F, 10422.0F),
      new LLMAwareness.GeoPlace("Louisville Police Headquarters", 12541.0F, 1624.0F, "police hq"),
      new LLMAwareness.GeoPlace("Riverside Police Department", 6084.0F, 5258.0F),
      new LLMAwareness.GeoPlace("Louisville International Airport", 15348.0F, 2824.0F, "airport"),
      new LLMAwareness.GeoPlace("Irvington Speedway", 1065.0F, 13085.0F, "speedway"),
      new LLMAwareness.GeoPlace("Civil War Fort", 15446.0F, 1324.0F, "fort"),
      new LLMAwareness.GeoPlace("Sanatorium", 4104.0F, 6452.0F),
      new LLMAwareness.GeoPlace("Ekron College", 764.0F, 9836.0F, "college"),
      new LLMAwareness.GeoPlace("Onyx Drive-In Theater", 8420.0F, 12230.0F, "onyx drive in")
   };

   private LLMAwareness() {
   }

   static LLMAwareness.Snapshot capture(IsoPlayer var0, IsoNPC var1, String var2, String var3) {
      return capture(var0, var1, var2, var3, "");
   }

   static LLMAwareness.Snapshot capture(IsoPlayer var0, IsoNPC var1, String var2, String var3, String var4) {
      observePlayer(var1, var0, var2, true);
      String var5 = resolveFollowup(var3, var4);
      LLMAwareness.Query var6 = LLMAwareness.Query.of(var5);
      String var7 = name(var1, "Survivor");
      String var8 = name(var0, "Player");
      StringBuilder var9 = new StringBuilder(2400);
      if (var6.vehicleSeatQuestion()) {
         boolean var10 = "SPEAKER".equals(questionSubject(var6));
         var var11 = var10 ? var0 : var1;
         BaseVehicle var12 = var11.getVehicle();
         append(var9, "VEHICLE_SEAT_ANSWER = " + vehicleSeatAnswer(var10, var12 != null, var12 != null && var12.isDriver((IsoGameCharacter)var11)) + "\n", 2800);
      }

      boolean var18 = var6.hasWorldIntent();
      if (!var18) {
         appendMemories(var9, var1, var2, var6, 2800);
      }

      String var19 = var6.worldSearchIntent() ? "" : inventoryIntent(var3);
      if (var19.isEmpty() && (geographyIntent(var6) || localPlaceIntent(var6))) {
         String var20 = item(var1.getPrimaryHandItem());
         String var13 = item(var0.getPrimaryHandItem());
         LinkedHashSet var14 = new LinkedHashSet();
         if (!"EMPTY".equals(var20)) {
            var14.add(var20);
         }

         if (!"EMPTY".equals(var13)) {
            var14.add(var13);
         }

         if (!var14.isEmpty()) {
            append(var9, "FORBIDDEN_TERMS = " + String.join(" | ", var14) + "\n", 2800);
         }
      }

      if (!var19.isEmpty()) {
         String var21 = inventorySubject(var3);
         append(var9, "\nFACTS_FOR_THIS_REPLY (inventory; do not mention another subject):\nQUESTION_SUBJECT = " + var21 + "\n", 2800);
         append(var9, ownershipFocus(var3, var7, var8, var0, var1), 2800);
         if ("GROUP".equals(var21)) {
            append(var9, "GROUP.OTHER_PRIVATE_INVENTORIES = unknown; SELF may answer only for " + var7 + ".\n", 2800);
         }

         if ("weapon".equals(var19) || "equipment".equals(var19)) {
            var var26 = "SPEAKER".equals(var21) ? var1 : var0;
            Object var28 = "SPEAKER".equals(var21) ? var0 : var1;
            String var15 = item(var26.getPrimaryHandItem());
            if (!"EMPTY".equals(var15) && !inventoryContains((IsoPlayer)var28, var15)) {
               append(var9, "FORBIDDEN_TERMS = " + var15 + "\n", 2800);
            }
         }

         if ("SPEAKER".equals(var21)) {
            append(var9, equipment("SPEAKER", var0, var3, false) + "SPEAKER.HIDDEN_INVENTORY = unknown\n", 2800);
         } else {
            append(var9, equipment("SELF", var1, var3, true), 2800);
         }
      }

      if (var6.conditionIntent()) {
         if (var6.conditionOwnerQuestion()) {
            String var22 = observableCondition(var1);
            String var27 = observableCondition(var0);
            append(
               var9,
               "\nFACTS_FOR_THIS_REPLY (condition ownership):\nSELF.OBSERVABLE_CONDITION = " + var22 + "\nSPEAKER.OBSERVABLE_CONDITION = " + var27 + "\n",
               2800
            );
            if (var6.mentions("bleeding", "bleed") && !var22.contains("actively bleeding") && !var27.contains("actively bleeding")) {
               append(var9, "EXACT_ANSWER = Neither of us is visibly bleeding.\n", 2800);
            }
         } else {
            String var23 = questionSubject(var6);
            append(var9, "\nFACTS_FOR_THIS_REPLY (condition):\nQUESTION_SUBJECT = " + var23 + "\n", 2800);
            if ("SPEAKER".equals(var23)) {
               append(var9, "SPEAKER.OBSERVABLE_CONDITION = " + observableCondition(var0) + "\nSPEAKER.INTERNAL_NEEDS = unknown\n", 2800);
            } else if ("GROUP".equals(var23)) {
               append(
                  var9,
                  "SELF may state SELF.INTERNAL_CONDITION. Other people's internal hunger, thirst, fatigue, pain, and thoughts are unknown unless present in dialogue memory.\n",
                  2800
               );
            } else {
               append(var9, "Use SELF.INTERNAL_CONDITION and SELF.DOMINANT_CONCERN. Do not invent symptoms, causes, shaking limbs, or history.\n", 2800);
            }
         }
      }

      if (geographyIntent(var6)) {
         append(var9, geography(var1, var6), 2800);
      }

      if (localPlaceIntent(var6)) {
         String var24 = currentPlace(var1);
         append(var9, "\nFACTS_FOR_THIS_REPLY (current place):\nEXACT_ANSWER = " + spokenPlace(var24) + "\n", 2800);
      }

      long var25 = System.nanoTime();
      LLMAwareness.Scene var29 = scanScene(var0, var1, var6);
      long var30 = (System.nanoTime() - var25) / 1000L;
      String var17 = var6.vehicleSeatQuestion() ? "Current vehicle seat is authoritative; do not infer it from dialogue.\n" : var29.render(var6);
      append(var9, "\nFACTS_FOR_THIS_REPLY (visible surroundings only):\n", 2800);
      append(var9, var17, 2800);
      if (var6.vehicleIntent()) {
         append(
            var9,
            "\nFACTS_FOR_THIS_REPLY (vehicle ownership):\nSELF.VEHICLE = "
               + ownVehicle(var1)
               + "\nSPEAKER.VEHICLE = "
               + (var0.getVehicle() instanceof BaseVehicle ? "inside " + vehicleDescription(var0.getVehicle()) : "on foot")
               + "\n",
            2800
         );
         append(
            var9,
            "VEHICLE_IN_VIEW = "
               + (var29.vehicles.isEmpty() ? "none; never claim, promise, or point at a vehicle you cannot see" : var29.vehicles.size() + " visible")
               + "\n",
            2800
         );
      }

      if (var18) {
         appendMemories(var9, var1, var2, var6, 2800);
      }

      return new LLMAwareness.Snapshot(
         var9.toString(), LLMAwareness.Fingerprint.capture(var0, var1), var5, var29.debugSummary(var6, var30), var17, var29.attentionTile, var29.itemReference
      );
   }

   static String resolveFollowup(String var0, String var1) {
      LLMAwareness.Query var2 = LLMAwareness.Query.of(var0);
      LLMAwareness.Query var3 = LLMAwareness.Query.of(var1);
      String var4 = clean(var0).replaceFirst("(?i)^(?:or\\s+)?(?:i mean|i meant|actually|rather)\\s*[, :]?\\s*", "");
      if (!var4.equals(clean(var0))
         && var3.hasWorldIntent()
         && !var2.mentions("holding", "wearing", "equipped", "inventory", "carrying", "your hand", "my hand")
         && !var2.order
         && !var4.matches("(?i).*(?:around us|right now|in front|infront|behind|over there).*")) {
         return "Do you see " + var4;
      } else {
         return var2.refersBack() && !var2.hasSpecificWorldIntent() && inventoryIntent(var0).isEmpty() && var3.hasSpecificWorldIntent()
            ? clean(var1) + " " + clean(var0)
            : clean(var0);
      }
   }

   static void observe(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && IsoPlayer.players != null && IsoPlayer.players.length != 0) {
         IsoPlayer var1 = IsoPlayer.players[0];
         if (var1 != null && var1 != var0) {
            observePlayer(var0, var1, LLMConversationService.speakerIdentity(var1), false);
         }
      }
   }

   static void remember(IsoNPC var0, String var1, Object var2, int var3, String var4, double var5, double var7, double var9) {
      if (var0 != null && var0.getNPCData() != null && var1 != null && !var1.isEmpty()) {
         String var11 = var2 instanceof IsoPlayer ? LLMConversationService.speakerIdentity((IsoPlayer)var2) : "";
         String var12 = clean(var4);
         if (var12.isEmpty()) {
            var12 = humanizeEvent(var1);
         }

         if (var3 > 1) {
            var12 = var12 + " (" + var3 + ")";
         }

         if (var2 instanceof IsoPlayer) {
            var12 = name((IsoPlayer)var2, "that survivor") + ": " + var12;
         } else if (selfEvent(var1)) {
            var12 = "SELF: " + var12;
         }

         String var13 = "event:" + cleanKey(var1) + ":" + var11;
         addWorking(var0.getNPCId(), var13, var12, System.currentTimeMillis());
         if (important(var1)) {
            float var14 = permanent(var1) ? 0.0F : (shortLived(var1) ? 24.0F : 168.0F);
            var0.getNPCData().rememberPerception(var13, var11, category(var1), var12, (float)var5, (float)var7, (float)var9, worldHours(), var14);
         }
      }
   }

   static void resetRuntime() {
      WORKING.clear();
      NEXT_OBSERVE.clear();
   }

   private static void observePlayer(IsoNPC var0, IsoPlayer var1, String var2, boolean var3) {
      if (var0 != null && var1 != null && var0.getNPCData() != null) {
         float var4 = var1.getX() - var0.getX();
         float var5 = var1.getY() - var0.getY();
         if (!(Math.abs(var1.getZ() - var0.getZ()) > 0.5F)
            && !(var4 * var4 + var5 * var5 > 400.0F)
            && visible(var0, var1, var4 * var4 + var5 * var5, var1 == IsoPlayer.players[0])) {
            long var6 = System.currentTimeMillis();
            Long var8 = NEXT_OBSERVE.get(var0.getNPCId());
            if (var3 || var8 == null || var6 >= var8) {
               NEXT_OBSERVE.put(var0.getNPCId(), var6 + 2000L);
               String var9 = "Last saw "
                  + name(var1, "the speaker")
                  + " holding primary="
                  + item(var1.getPrimaryHandItem())
                  + ", secondary="
                  + item(var1.getSecondaryHandItem())
                  + ".";
               var0.getNPCData().rememberPerception("speaker.hands", var2, "gear", var9, var1.getX(), var1.getY(), var1.getZ(), worldHours(), 24.0F);
               addWorking(var0.getNPCId(), "speaker.hands", var9, var6);
               String var10 = observableCondition(var1);
               if (!"no obvious injury or distress".equals(var10)) {
                  String var11 = "Last saw " + name(var1, "the speaker") + " looking " + var10 + ".";
                  var0.getNPCData().rememberPerception("speaker.condition", var2, "health", var11, var1.getX(), var1.getY(), var1.getZ(), worldHours(), 24.0F);
                  addWorking(var0.getNPCId(), "speaker.condition", var11, var6);
               }

               if (var1.getVehicle() instanceof BaseVehicle) {
                  String var12 = "Last saw " + name(var1, "the speaker") + " inside " + vehicleName(var1.getVehicle()) + ".";
                  var0.getNPCData().rememberPerception("speaker.vehicle", var2, "vehicle", var12, var1.getX(), var1.getY(), var1.getZ(), worldHours(), 24.0F);
                  addWorking(var0.getNPCId(), "speaker.vehicle", var12, var6);
               }
            }
         }
      }
   }

   private static String equipment(String var0, IsoPlayer var1, String var2, boolean var3) {
      StringBuilder var4 = new StringBuilder();
      String var5 = inventoryIntent(var2);
      InventoryItem var6 = var1.getPrimaryHandItem();
      InventoryItem var7 = var1.getSecondaryHandItem();
      boolean var8 = "weapon".equals(var5)
         || "ammunition".equals(var5)
         || "equipment".equals(var5)
         || "all".equals(var5)
         || LLMAwareness.Query.of(var2).mentions("hold", "holding", "wield", "wielding", "hand", "hands", "pegang", "tangan");
      if (var8) {
         var4.append(handFacts(var0, equippedItem(var6), var7 != null && var7 == var6 ? "SAME AS PRIMARY (held in both hands)" : equippedItem(var7)));
      }

      ArrayList var9 = new ArrayList();
      Set var10 = Collections.newSetFromMap(new IdentityHashMap());
      IdentityHashMap var11 = new IdentityHashMap();

      try {
         if (var1.getWornItems() != null) {
            for (int var12 = 0; var12 < var1.getWornItems().size(); var12++) {
               InventoryItem var13 = var1.getWornItems().getItemByIndex(var12);
               if (var13 != null && var10.add(var13)) {
                  String var14 = humanizeIdentifier(var1.getWornItems().get(var12).getLocation().toString());
                  var9.add(var14 + "=" + equippedItem(var13));
                  var11.put(var13, "worn at " + var14);
               }
            }
         }
      } catch (Throwable var28) {
      }

      if ("clothing".equals(var5) || "equipment".equals(var5) || "all".equals(var5)) {
         var4.append(var0).append(".WORN_VISIBLE = ").append(var9.isEmpty() ? "none" : join(var9, 8)).append('\n');
      }

      if (!var3) {
         return var4.toString();
      } else {
         ArrayList<InventoryItem> var29 = new ArrayList();
         IdentityHashMap<InventoryItem, String> var30 = new IdentityHashMap();
         collectItems(var1.getInventory(), var29, var30, "main inventory", 0);
         var30.putAll(var11);
         if (var6 != null) {
            var30.put(var6, "primary hand");
         }

         if (var7 != null && var7 != var6) {
            var30.put(var7, "secondary hand");
         }

         LinkedHashMap<String, Integer> var31 = new LinkedHashMap();
         LinkedHashSet var15 = new LinkedHashSet();
         LinkedHashSet var16 = new LinkedHashSet();
         LinkedHashMap<String, LinkedHashMap<String, Integer>> var17 = new LinkedHashMap();
         String var18 = clean(var2).toLowerCase(Locale.ROOT);

         for (InventoryItem var20 : var29) {
            if (var20 != null && !var10.contains(var20) && var20 != var6 && var20 != var7) {
               String var21 = category(var20);
               if ("all".equals(var5) || "equipment".equals(var5) || matchesInventoryIntent(var20, var5)) {
                  var31.put(var21, var31.getOrDefault(var21, 0) + Math.max(1, var20.getCount()));
                  String var22 = var30.getOrDefault(var20, "main inventory");
                  LinkedHashMap<String, Integer> var23 = var17.computeIfAbsent(var22, var0x -> new LinkedHashMap());
                  String var24 = item(var20);
                  var23.put(var24, var23.getOrDefault(var24, 0) + Math.max(1, var20.getCount()));
                  String var25 = item(var20);
                  String var26 = var25.toLowerCase(Locale.ROOT);
                  boolean var27 = var26.length() >= 3 && var18.contains(var26)
                     || var20.getType() != null && var18.contains(var20.getType().toLowerCase(Locale.ROOT));
                  if (var27) {
                     var15.add(var25);
                  }

                  if (var20.IsWeapon() || var16.size() < 12 && importantItem(var20)) {
                     var16.add(var25);
                  }
               }
            }
         }

         var15.addAll(var16);
         var4.append(var0).append(".CARRIED_SUMMARY = ").append(var31.isEmpty() ? "empty" : mapSummary(var31)).append('\n');
         var4.append(var0).append(".CARRIED_SALIENT = ").append(var15.isEmpty() ? "none" : join(new ArrayList<>(var15), 12)).append('\n');
         var4.append(inventoryLocations(var0, var17));
         String var32 = inventoryAnswer(var2, var29, var30);
         if (!var32.isEmpty()) {
            var4.append(var0).append(".INVENTORY_ANSWER = ").append(var32).append('\n');
         }

         return var4.toString();
      }
   }

   static String actionInventoryFacts(IsoPlayer var0, IsoNPC var1, String var2) {
      String var3 = inventoryIntent(var2);
      LLMAwareness.Query var4 = LLMAwareness.Query.of(var2);
      return !var3.isEmpty()
            && var4.mentions(
               "fetch", "retrieve", "bring", "get", "grab", "take", "give", "store", "transfer", "pick up", "pickup", "equip", "wear", "use", "reload"
            )
         ? "FACTS_FOR_ACTION_RESOLUTION (exact current private inventories):\n" + equipment("SELF", var1, var2, true) + equipment("SPEAKER", var0, var2, true)
         : "";
   }

   static String inventorySignature(IsoPlayer var0, IsoNPC var1, String var2) {
      if (inventoryIntent(var2).isEmpty()) {
         return "";
      } else {
         String var3 = inventorySubject(var2);
         return "SPEAKER".equals(var3) ? equipment("SPEAKER", var0, var2, false) : equipment("SELF", var1, var2, true);
      }
   }

   static String relevantSceneFacts(String var0, LLMAwareness.Query var1) {
      if (!var1.hasWorldIntent()) {
         return var0;
      } else {
         boolean var2 = var1.hasSpecificWorldIntent();
         StringBuilder var3 = new StringBuilder();

         for (String var7 : var0.split("\n")) {
            if (!var7.startsWith("WORLD.SCAN_TRUNCATED = ")
               && !var7.startsWith("WORLD.STRICT = ")
               && (
                  !var2
                     || var7.startsWith("CURRENT_AREA = ")
                     || var7.startsWith("WORLD.LIGHT = ")
                     || var7.startsWith("VISIBLE_MATCH = ")
                     || var7.startsWith("EXACT_ANSWER = ")
                     || (var1.deicticIntent() || var1.lookIntent()) && var7.startsWith("SPEAKER_ATTENTION_TARGET = ")
               )) {
               var3.append(var7).append('\n');
            }
         }

         return var3.toString();
      }
   }

   static String handFacts(String var0, String var1, String var2) {
      return clean(var0) + ".PRIMARY_HAND = " + clean(var1) + "\n" + clean(var0) + ".SECONDARY_HAND = " + clean(var2) + "\n";
   }

   private static String ownershipFocus(String var0, String var1, String var2, IsoPlayer var3, IsoNPC var4) {
      String var5 = " " + clean(var0).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
      if (!var5.matches(".*\\b(hold|holding|wield|wielding|hand|hands|pegang|genggam|tangan)\\b.*")) {
         return "";
      } else {
         boolean var6 = var5.matches(".*\\b(i|me|my|mine|aku|saya|gue|gua)\\b.*");
         boolean var7 = var5.matches(".*\\b(you|your|yours|kamu|anda|kau)\\b.*");
         if (!var6 && !var7) {
            return "";
         } else {
            String var8 = item((var6 ? var3 : var4).getPrimaryHandItem());
            boolean var9 = var5.matches(".*\\b(aku|saya|gue|gua|kamu|anda|kau|pegang|punya|bawa|senjata)\\b.*");
            if (var9) {
               String var13 = var6 ? "Kamu sedang memegang " + var8 : "Aku sedang memegang " + var8;
               return "FAKTA KHUSUS: Jawaban faktual yang benar adalah '"
                  + var13
                  + ".' Sampaikan secara alami tanpa mengganti pemilik barang.\nEXACT_ANSWER = "
                  + var13
                  + ".\nREQUIRED_TERMS = "
                  + var8
                  + "\n";
            } else {
               String var10 = var6 ? "SPEAKER (" + var2 + ")" : "SELF";
               String var11 = var6 ? "SELF" : "SPEAKER";
               String var12 = var6 ? "You are holding " + var8 : "I am holding " + var8;
               return "QUESTION-SPECIFIC FACT: The latest question asks about "
                  + var10
                  + ". The correct factual answer is '"
                  + var12
                  + ".' Answer naturally without using "
                  + var11
                  + " equipment.\nEXACT_ANSWER = "
                  + var12
                  + ".\nREQUIRED_TERMS = "
                  + var8
                  + "\n";
            }
         }
      }
   }

   private static String visibleSpeaker(IsoPlayer var0) {
      StringBuilder var1 = new StringBuilder(equipment("SPEAKER", var0, "", false));
      var1.append("SPEAKER.OBSERVABLE_CONDITION = ").append(observableCondition(var0)).append('\n');
      var1.append("SPEAKER.HIDDEN_INVENTORY = unknown\n");
      var1.append("SPEAKER.INTERNAL_NEEDS = unknown\n");
      if (var0.getVehicle() instanceof BaseVehicle) {
         var1.append("SPEAKER.VEHICLE = inside ").append(vehicleName(var0.getVehicle())).append('\n');
      } else {
         var1.append("SPEAKER.VEHICLE = on foot\n");
      }

      return var1.toString();
   }

   private static String observableCondition(IsoPlayer var0) {
      boolean var1 = false;
      boolean var2 = false;
      boolean var3 = false;

      try {
         if (var0.getWornItems() != null) {
            for (int var4 = 0; var4 < var0.getWornItems().size(); var4++) {
               InventoryItem var5 = var0.getWornItems().getItemByIndex(var4);
               if (var5 instanceof Clothing) {
                  Clothing var6 = (Clothing)var5;
                  var1 |= var6.isBloody();
                  var2 |= var6.isDirty();
                  var3 |= var6.getWetness() >= 35.0F;
               }
            }
         }
      } catch (Throwable var10) {
      }

      int var11 = 0;

      try {
         if (var0.getBodyDamage() != null) {
            var11 = var0.getBodyDamage().getNumPartsBleeding();
         }
      } catch (Throwable var9) {
      }

      ArrayList var12 = new ArrayList();
      if (var11 > 0) {
         var12.add("actively bleeding");
      }

      if (var1) {
         var12.add("blood-stained");
      }

      if (var2) {
         var12.add("dirty");
      }

      if (var3) {
         var12.add("soaked");
      }

      try {
         if (var0.isAsleep()) {
            var12.add("asleep");
         }
      } catch (Throwable var8) {
      }

      try {
         if (var0.isAttacking()) {
            var12.add("fighting");
         }
      } catch (Throwable var7) {
      }

      return var12.isEmpty() ? "no obvious injury or distress" : join(var12, var12.size());
   }

   static LLMAwareness.Scene scanScene(IsoPlayer var0, IsoNPC var1, LLMAwareness.Query var2) {
      float var3 = scanRadius(var2);
      LLMAwareness.Scene var4 = new LLMAwareness.Scene(var1, var0, var2, var3);
      IsoCell var5 = var1.getCell();
      if (var5 == null) {
         return var4;
      } else {
         int var6 = (int)Math.floor(var1.getZ());
         int var7 = (int)var3;
         boolean var8 = var2.hasWorldIntent();
         long var9 = System.nanoTime() + 30000000L;
         int var11 = (int)var1.getX();
         int var12 = (int)var1.getY();

         for (int[] var16 : NEAREST_FIRST) {
            if (var16[0] * var16[0] + var16[1] * var16[1] > (var7 + 1) * (var7 + 1)) {
               break;
            }

            if (System.nanoTime() > var9) {
               var4.budgetExceeded = true;
               break;
            }

            int var17 = var11 + var16[0];
            int var18 = var12 + var16[1];
            float var19 = var17 + 0.5F - var1.getX();
            float var20 = var18 + 0.5F - var1.getY();
            float var21 = var19 * var19 + var20 * var20;
            if (!(var21 > var3 * var3) && visibleWorldTile(var1, var5, var17, var18, var6, var21, var8)) {
               IsoGridSquare var22 = var5.getGridSquare(var17, var18, var6);
               if (var22 != null) {
                  var4.addSquare(var22, var19, var20, var21);
               }
            }
         }

         if (var8 && var4.sawStairs) {
            byte var25 = 3;

            for (int var41 : new int[]{var6 - 1, var6 + 1}) {
               if (var41 >= 0) {
                  for (int var45 = (int)var1.getX() - var25; var45 <= (int)var1.getX() + var25; var45++) {
                     for (int var49 = (int)var1.getY() - var25; var49 <= (int)var1.getY() + var25; var49++) {
                        float var52 = var45 + 0.5F - var1.getX();
                        float var54 = var49 + 0.5F - var1.getY();
                        float var55 = var52 * var52 + var54 * var54;
                        if (!(var55 > 9.0F) && visibleWorldTile(var1, var5, var45, var49, var41, var55, true)) {
                           IsoGridSquare var23 = var5.getGridSquare(var45, var49, var41);
                           if (var23 != null) {
                              var4.addSquare(var23, var52, var54, var55);
                           }
                        }
                     }
                  }
               }
            }
         }

         for (IsoZombie var30 : var5.getZombieList()) {
            if (var30 != null && !var30.isDead() && !(Math.abs(var30.getZ() - var1.getZ()) > 0.5F)) {
               float var34 = var30.getX() - var1.getX();
               float var38 = var30.getY() - var1.getY();
               float var42 = var34 * var34 + var38 * var38;
               if (visibleActor(var1, var30) || lookedFor(var1, var5, var30, var2)) {
                  LLMAwareness.Located var46 = new LLMAwareness.Located("zombie", zombieDescription(var30, var0, var1), var34, var38, var42);
                  var4.zombies.add(var46);
                  var4.considerAttention(var46, var30.getCurrentSquare());
               }
            }
         }

         for (IsoMovingObject var31 : var5.getObjectList()) {
            if (var31 instanceof IsoPlayer && var31 != var1 && var31 != var0) {
               IsoPlayer var35 = (IsoPlayer)var31;
               if (var35.isAlive() && !(Math.abs(var35.getZ() - var1.getZ()) > 0.5F)) {
                  float var39 = var35.getX() - var1.getX();
                  float var43 = var35.getY() - var1.getY();
                  float var47 = var39 * var39 + var43 * var43;
                  if (visibleActor(var1, var35) || lookedFor(var1, var5, var35, var2)) {
                     LLMAwareness.Located var50 = new LLMAwareness.Located("person", visiblePerson(var1, var35, var47), var39, var43, var47);
                     var4.people.add(var50);
                     var4.considerAttention(var50, var35.getCurrentSquare());
                  }
               }
            }
         }

         try {
            for (BaseVehicle var32 : var5.getVehicles()) {
               if (var32 != null && var32 != var1.getVehicle() && var32 != var0.getVehicle()) {
                  float var36 = var32.getX() - var1.getX();
                  float var40 = var32.getY() - var1.getY();
                  float var44 = var36 * var36 + var40 * var40;
                  if (var44 <= 256.0F && visiblePoint(var1, var5, var32.getX(), var32.getY(), var32.getZ(), var44)) {
                     IsoGridSquare var48 = var5.getGridSquare((int)var32.getX(), (int)var32.getY(), (int)var32.getZ());
                     String var51 = visibleDetailAt(var1, var48, var44) ? vehicleDescription(var32) : "vehicle silhouette, details unclear";
                     LLMAwareness.Located var53 = new LLMAwareness.Located("vehicle", var51, var36, var40, var44);
                     var4.vehicles.add(var53);
                     var4.considerAttention(var53, var48);
                  }
               }
            }
         } catch (Throwable var24) {
         }

         return var4;
      }
   }

   private static String cropLabel(KahluaTable var0) {
      if (var0 == null) {
         return "";
      } else {
         String var1 = cropField(var0, "state");
         String var2 = cropField(var0, "typeOfSeed");
         if (var1.equals("plow")) {
            return "tilled soil";
         } else {
            String var3 = !var2.isEmpty() && !var2.equals("none") ? var2 + " crop" : "crop";
            if (var1.equals("dead") || var1.equals("rotten") || var1.equals("destroyed")) {
               return "dead " + var3;
            } else {
               return var1.equals("harvested") ? "harvested " + var3 : ("true".equals(cropField(var0, "hasVegetable")) ? "ripe " : "growing ") + var3;
            }
         }
      }
   }

   private static String cropField(KahluaTable var0, String var1) {
      Object var2 = var0.rawget(var1);
      return var2 == null ? "" : clean(String.valueOf(var2)).toLowerCase(Locale.ROOT);
   }

   static float scanRadius(LLMAwareness.Query var0) {
      return var0.hasWorldIntent() ? 12.0F : 3.0F;
   }

   private static String visiblePerson(IsoNPC var0, IsoPlayer var1, float var2) {
      NPCFactionRelations.Relation var3 = NPCFactionRelations.relationBetween(var0, var1);
      boolean var4 = visibleDetail(var0, var1, var2);
      StringBuilder var5 = new StringBuilder();
      if (var4 && var3 == NPCFactionRelations.Relation.FRIENDLY) {
         var5.append(name(var1, "friendly survivor"));
      } else if (!var4) {
         var5.append("human silhouette");
      } else {
         var5.append("unknown survivor");
      }

      var5.append(" (").append(var3).append(')');
      if (!var4) {
         return var5.toString();
      } else {
         String var6 = item(var1.getPrimaryHandItem());
         if (!"EMPTY".equals(var6)) {
            var5.append(", visibly holding ").append(var6);
         }

         String var7 = observableCondition(var1);
         if (!"no obvious injury or distress".equals(var7)) {
            var5.append(", looks ").append(var7);
         }

         String var8 = visibleActivity(var1);
         if (!var8.isEmpty()) {
            var5.append(", ").append(var8);
         }

         return var5.toString();
      }
   }

   private static boolean visibleDetail(IsoNPC var0, IsoPlayer var1, float var2) {
      return visibleDetailAt(var0, var1.getCurrentSquare(), var2);
   }

   private static boolean visibleDetailAt(IsoNPC var0, IsoGridSquare var1, float var2) {
      if (var2 <= 9.0F) {
         return true;
      } else {
         try {
            if (var1 != null && var1.getLightLevel(var0.getPlayerNum()) < 0.15F) {
               return false;
            }
         } catch (Throwable var4) {
         }

         return !hasTrait(var0, "short sight") || var2 <= 25.0F;
      }
   }

   private static boolean hasTrait(IsoPlayer var0, String var1) {
      try {
         if (var0.getCharacterTraits() == null || var0.getCharacterTraits().getKnownTraits() == null) {
            return false;
         }

         for (CharacterTrait var3 : var0.getCharacterTraits().getKnownTraits()) {
            if (var3 != null && clean(var3.getName()).toLowerCase(Locale.ROOT).contains(var1)) {
               return true;
            }
         }
      } catch (Throwable var4) {
      }

      return false;
   }

   private static String visibleActivity(IsoPlayer var0) {
      try {
         if (var0.isAttacking()) {
            return "fighting";
         }
      } catch (Throwable var6) {
      }

      try {
         if (var0.isAsleep()) {
            return "asleep";
         }
      } catch (Throwable var5) {
      }

      if (var0.getVehicle() instanceof BaseVehicle) {
         return "inside a vehicle";
      } else {
         if (var0 instanceof IsoNPC) {
            IsoNPC var1 = (IsoNPC)var0;

            try {
               if (var1.getCurrentTask() != null && var1.getCurrentTask().type != null) {
                  String var2 = humanizeIdentifier(var1.getCurrentTask().type);
                  if (!var2.isEmpty() && !"idle".equalsIgnoreCase(var2)) {
                     return "occupied with " + var2;
                  }
               }
            } catch (Throwable var4) {
            }

            NPCData var7 = var1.getNPCData();
            if (var7 != null) {
               String var3 = humanizeIdentifier(var7.currentSafehouseTask);
               if (!var3.isEmpty() && !"idle".equalsIgnoreCase(var3)) {
                  return "occupied with " + var3;
               }
            }
         }

         return "";
      }
   }

   private static String zombieDescription(IsoZombie var0, IsoPlayer var1, IsoNPC var2) {
      StringBuilder var3 = new StringBuilder();

      try {
         var3.append(!var0.isCrawling() && !var0.isBecomeCrawler() ? "standing zombie" : "crawling zombie");
      } catch (Throwable var6) {
         var3.append("zombie");
      }

      try {
         IsoMovingObject var4 = var0.getTarget();
         if (var4 == var2) {
            var3.append(" targeting SELF");
         } else if (var4 == var1) {
            var3.append(" targeting SPEAKER");
         } else if (var4 != null) {
            var3.append(" pursuing someone else");
         }
      } catch (Throwable var5) {
      }

      return var3.toString();
   }

   private static boolean visibleWorldTile(IsoNPC var0, IsoCell var1, int var2, int var3, int var4, float var5, boolean var6) {
      if (!lineOfSight(var0, var1, var2, var3, var4)) {
         return false;
      } else if (!(var5 <= 9.0F) && !var6) {
         try {
            return var0.getDotWithForwardDirection(var2, var3) >= -0.35F;
         } catch (Throwable var8) {
            return true;
         }
      } else {
         return true;
      }
   }

   private static boolean visible(IsoNPC var0, IsoMovingObject var1, float var2, boolean var3) {
      IsoCell var4 = var0.getCell();
      if (var4 != null && var1 != null) {
         if (!visiblePoint(var0, var4, var1.getX(), var1.getY(), var1.getZ(), var2)) {
            return false;
         } else if (!var3 && !(var2 <= 9.0F)) {
            try {
               return var0.getDotWithForwardDirection(var1.getX(), var1.getY()) >= -0.35F;
            } catch (Throwable var6) {
               return true;
            }
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean lookedFor(IsoNPC var0, IsoCell var1, IsoMovingObject var2, LLMAwareness.Query var3) {
      if (var3.hasWorldIntent() && var2 != null && !(Math.abs(var2.getZ() - var0.getZ()) > 0.5F)) {
         float var4 = var2.getX() - var0.getX();
         float var5 = var2.getY() - var0.getY();
         return var4 * var4 + var5 * var5 <= 256.0F && lineOfSight(var0, var1, var2.getX(), var2.getY(), var2.getZ());
      } else {
         return false;
      }
   }

   private static int[][] nearestFirst(int var0) {
      ArrayList<int[]> var1 = new ArrayList();

      for (int var2 = -var0; var2 <= var0; var2++) {
         for (int var3 = -var0; var3 <= var0; var3++) {
            var1.add(new int[]{var2, var3});
         }
      }

      var1.sort(Comparator.comparingInt(var0x -> var0x[0] * var0x[0] + var0x[1] * var0x[1]));
      return var1.toArray(new int[0][]);
   }

   static boolean visibleActor(IsoNPC var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null && !(Math.abs(var1.getZ() - var0.getZ()) > 0.5F)) {
         float var2 = var1.getX() - var0.getX();
         float var3 = var1.getY() - var0.getY();
         float var4 = var2 * var2 + var3 * var3;
         return var4 <= 256.0F && visible(var0, var1, var4, false);
      } else {
         return false;
      }
   }

   private static boolean visiblePoint(IsoNPC var0, IsoCell var1, float var2, float var3, float var4, float var5) {
      if (!lineOfSight(var0, var1, var2, var3, var4)) {
         return false;
      } else if (var5 <= 9.0F) {
         return true;
      } else {
         try {
            return var0.getDotWithForwardDirection(var2, var3) >= -0.35F;
         } catch (Throwable var7) {
            return true;
         }
      }
   }

   private static boolean lineOfSight(IsoPlayer var0, IsoCell var1, float var2, float var3, float var4) {
      try {
         TestResults var5 = LosUtil.lineClear(var1, (int)var0.getX(), (int)var0.getY(), (int)var0.getZ(), (int)var2, (int)var3, (int)var4, false);
         if (var5 == TestResults.Blocked || var5 == TestResults.ClearThroughClosedDoor) {
            return false;
         }
      } catch (Throwable var6) {
      }

      return true;
   }

   private static void appendMemories(StringBuilder var0, IsoNPC var1, String var2, LLMAwareness.Query var3, int var4) {
      boolean var5 = var3.memoryIntent();
      ArrayDeque<WorkingFact> var6 = WORKING.get(var1.getNPCId());
      long var7 = System.currentTimeMillis();
      if (!var5 && var6 != null) {
         synchronized (var6) {
            var6.removeIf(var2x -> var7 - var2x.observedAt > 120000L);
            if (!var6.isEmpty()) {
               ArrayList<WorkingFact> var10 = new ArrayList(var6);
               var10.removeIf(var1x -> var3.score(var1x.key + " " + var1x.detail, "memory") <= 0);
               var10.sort(
                  Comparator.<LLMAwareness.WorkingFact>comparingInt(var1x -> var3.score(var1x.key + " " + var1x.detail, "memory"))
                     .reversed()
                     .thenComparing(Comparator.<LLMAwareness.WorkingFact>comparingLong(var0x -> var0x.observedAt).reversed())
               );
               if (!var10.isEmpty()) {
                  append(var0, "RELEVANT_RECENT_PERCEPTIONS (historical, not necessarily current):\n", var4);
               }

               for (int var11 = 0; var11 < var10.size() && var11 < 2; var11++) {
                  append(var0, "- " + ((LLMAwareness.WorkingFact)var10.get(var11)).detail + "\n", var4);
               }
            }
         }
      }

      NPCData var9 = var1.getNPCData();
      if (var9 != null) {
         ArrayList<NPCData.PerceptionJournalEntry> var19 = new ArrayList<>(var9.getRelevantPerceptions(var2, worldHours(), 32));
         var19.removeIf(
            var2x -> var5
               ? !var2x.category.toLowerCase(Locale.ROOT).contains("conversation") || !usableOverheardDetail(var2x.detail)
               : var3.score(var2x.category + " " + var2x.detail, "memory") <= 0
         );
         if (var19.isEmpty()) {
            if (var5) {
               append(var0, "HEARD_DIALOGUE = no matching nearby conversation remembered.\n", var4);
            }
         } else {
            double var20 = worldHours();
            var19.sort(
               Comparator.<NPCData.PerceptionJournalEntry>comparingInt(var1x -> var3.score(var1x.category + " " + var1x.detail, "memory"))
                  .reversed()
                  .thenComparing(Comparator.<NPCData.PerceptionJournalEntry>comparingDouble(var0x -> var0x.observedWorldHours).reversed())
            );
            append(
               var0,
               var5 ? "HEARD_DIALOGUE (what was said, not proof the claims were true):\n" : "RELEVANT_MEMORY (historical evidence; not necessarily current):\n",
               var4
            );
            int var13 = var5 ? 3 : 2;

            for (int var14 = 0; var14 < var19.size() && var14 < var13; var14++) {
               NPCData.PerceptionJournalEntry var15 = (NPCData.PerceptionJournalEntry)var19.get(var14);
               float var16 = var15.confidence(var20);
               String var17 = var16 >= 0.67F ? "likely recent" : (var16 >= 0.34F ? "uncertain" : "old");
               append(
                  var0,
                  "- ["
                     + memorySource(var15.category)
                     + ", "
                     + relativeAge(var20 - var15.observedWorldHours)
                     + ", "
                     + var17
                     + "] "
                     + clean(var15.detail)
                     + memoryLocation(var1, var15)
                     + "\n",
                  var4
               );
            }
         }
      }
   }

   static boolean usableOverheardDetail(String var0) {
      String var1 = clean(var0);
      int var2 = var1.indexOf(" said to ");
      int var3 = var1.indexOf(" replied: \"");
      if (var2 > 0 && var3 >= 0) {
         String var4 = var1.substring(0, var2).trim();
         int var5 = var1.lastIndexOf(59, var3);
         String var6 = var5 >= 0 ? var1.substring(var5 + 1, var3).trim() : "Survivor";
         String var7 = var1.substring(var3 + " replied: \"".length());
         if (var7.endsWith("\".")) {
            var7 = var7.substring(0, var7.length() - 2);
         }

         var7 = LLMConversationService.sanitizeReply(var7, var6);
         return !var7.isEmpty() && LLMConversationService.replyViolation(var7, var6, var4).isEmpty();
      } else {
         return false;
      }
   }

   static String relativeAge(double var0) {
      if (var0 <= 0.1) {
         return "moments ago";
      } else if (var0 < 1.0) {
         return "less than an hour ago";
      } else if (var0 < 2.0) {
         return "about an hour ago";
      } else if (var0 < 24.0) {
         return Math.max(2L, Math.round(var0)) + " hours ago";
      } else {
         return var0 < 48.0 ? "yesterday" : Math.max(2L, Math.round(var0 / 24.0)) + " days ago";
      }
   }

   private static String memorySource(String var0) {
      String var1 = clean(var0).toLowerCase(Locale.ROOT);
      return !var1.contains("danger") && !var1.contains("guard") && !var1.contains("sound") && !var1.contains("conversation")
         ? "LAST_SEEN"
         : "HEARD_OR_WITNESSED";
   }

   private static String memoryLocation(IsoNPC var0, NPCData.PerceptionJournalEntry var1) {
      float var2 = var1.z - var0.getZ();
      if (Math.abs(var2) > 0.5F) {
         return "; remembered on floor " + Math.round(var1.z);
      } else {
         float var3 = var1.x - var0.getX();
         float var4 = var1.y - var0.getY();
         float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         if (var5 < 2.0F) {
            return "; remembered near here";
         } else {
            return var5 <= 50.0F
               ? "; remembered about " + Math.round(var5) + " tiles " + direction(var3, var4) + " of here"
               : "; remembered far " + direction(var3, var4) + " of here";
         }
      }
   }

   private static void addWorking(String var0, String var1, String var2, long var3) {
      if (var0 != null && var2 != null && !var2.isEmpty()) {
         ArrayDeque<WorkingFact> var5 = WORKING.computeIfAbsent(var0, var0x -> new ArrayDeque<>());
         synchronized (var5) {
            var5.removeIf(var3x -> var1.equals(var3x.key) || var3 - var3x.observedAt > 120000L);
            var5.addLast(new LLMAwareness.WorkingFact(var1, var2, var3));

            while (var5.size() > 16) {
               var5.removeFirst();
            }
         }
      }
   }

   private static void collectItems(ItemContainer var0, List<InventoryItem> var1, Map<InventoryItem, String> var2, String var3, int var4) {
      if (var0 != null && var4 <= 4) {
         try {
            for (InventoryItem var6 : var0.getItems()) {
               if (var6 != null) {
                  var1.add(var6);
                  var2.put(var6, var3);
                  if (var6 instanceof InventoryContainer) {
                     collectItems(((InventoryContainer)var6).getInventory(), var1, var2, var3 + " > " + item(var6), var4 + 1);
                  }
               }
            }
         } catch (Throwable var7) {
         }
      }
   }

   private static boolean inventoryContains(IsoPlayer var0, String var1) {
      if (var0 != null && var1 != null) {
         ArrayList<InventoryItem> var2 = new ArrayList();
         collectItems(var0.getInventory(), var2, new IdentityHashMap<>(), "inventory", 0);

         for (InventoryItem var4 : var2) {
            if (var1.equalsIgnoreCase(item(var4))) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static String inventoryLocations(String var0, LinkedHashMap<String, LinkedHashMap<String, Integer>> var1) {
      StringBuilder var2 = new StringBuilder();
      int var3 = 0;

      for (Entry var5 : var1.entrySet()) {
         if (!((LinkedHashMap)var5.getValue()).isEmpty() && var3++ < 4) {
            var2.append(var0)
               .append(".CARRIED[")
               .append(clean((String)var5.getKey()))
               .append("] = ")
               .append(itemCounts((LinkedHashMap<String, Integer>)var5.getValue(), 6))
               .append('\n');
         }
      }

      return var2.toString();
   }

   private static String itemCounts(LinkedHashMap<String, Integer> var0, int var1) {
      ArrayList var2 = new ArrayList();

      for (Entry<String,Integer> var4 : var0.entrySet()) {
         var2.add((String)var4.getKey() + (var4.getValue() > 1 ? " x" + var4.getValue() : ""));
         if (var2.size() >= var1) {
            break;
         }
      }

      if (var0.size() > var2.size()) {
         var2.add("and " + (var0.size() - var2.size()) + " more types");
      }

      return join(var2, var2.size());
   }

   static String inventoryIntent(String var0) {
      LLMAwareness.Query var1 = LLMAwareness.Query.of(var0);
      if (var1.mentions("medical", "medicine", "medication", "meds", "first aid", "bandage", "obat", "medis", "perban")) {
         return "medical";
      } else if (var1.mentions("ammo", "ammunition", "bullet", "bullets", "magazine", "peluru", "amunisi")) {
         return "ammunition";
      } else if (var1.mentions("gun", "guns", "weapon", "weapons", "rifle", "pistol", "senjata")) {
         return "weapon";
      } else if (var1.mentions("food", "drink", "water", "makanan", "minum", "air")) {
         return "food/water";
      } else if (var1.mentions("tool", "tools", "alat")) {
         return "tool";
      } else if (var1.mentions("clothes", "clothing", "armor", "wearing", "worn", "pakaian")) {
         return "clothing";
      } else if (var1.mentions(
         "equipment", "equipped", "gear", "loadout", "holding", "wielding", "in your hand", "in your hands", "on your hand", "in ur hand", "your hands"
      )) {
         return "equipment";
      } else {
         return var1.mentions("inventory", "carrying", "carry", "have", "backpack", "bag", "barang", "bawa", "punya", "ransel", "tas", "drop", "discard")
            ? "all"
            : "";
      }
   }

   static String inventorySubject(String var0) {
      LLMAwareness.Query var1 = LLMAwareness.Query.of(var0);
      if (var1.groupSubject()) {
         return "GROUP";
      } else {
         return var1.mentions("i", "me", "my", "mine", "myself", "aku", "saya", "gue", "gua") ? "SPEAKER" : "SELF";
      }
   }

   private static String questionSubject(LLMAwareness.Query var0) {
      if (var0.groupSubject()) {
         return "GROUP";
      } else {
         return var0.mentions("i", "me", "my", "mine", "myself", "aku", "saya", "gue", "gua") ? "SPEAKER" : "SELF";
      }
   }

   static boolean geographyIntent(String var0) {
      return geographyIntent(LLMAwareness.Query.of(var0));
   }

   static boolean roadRouteIntent(String var0) {
      return roadRouteIntent(LLMAwareness.Query.of(var0));
   }

   static String relativePlace(String var0, float var1, float var2, float var3, float var4) {
      float var5 = var3 - var1;
      float var6 = var4 - var2;
      double var7 = Math.sqrt(var5 * var5 + var6 * var6);
      if (var7 < 25.0) {
         return var0 + " is here";
      } else {
         String var9 = var7 < 100.0
            ? Math.round(var7) + " tiles"
            : (var7 < 1000.0 ? Math.round(var7 / 10.0) * 10L + " tiles" : String.format(Locale.ROOT, "%.1f km", var7 / 1000.0));
         return var0 + " is approximately " + var9 + " " + direction(var5, var6) + " of here";
      }
   }

   static String areaTag(float var0, float var1, float var2) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2)) {
         LLMAwareness.GeoPlace var3 = nearest(TOWNS, var0, var1);
         if (var3 == null) {
            return LLMConversationService.text("Floor", "floor %1", Math.round(var2));
         } else {
            double var4 = Math.sqrt(var3.distanceSquared(var0, var1));
            return var4 < 1000.0
               ? LLMConversationService.text("NearTownFloor", "near %1, floor %2", var3.name, Math.round(var2))
               : LLMConversationService.text(
                  "DistanceTownFloor",
                  "%1 km %2 of %3, floor %4",
                  String.format(Locale.ROOT, "%.1f", var4 / 1000.0),
                  translatedDirection(var0 - var3.x, var1 - var3.y),
                  var3.name,
                  Math.round(var2)
               );
         }
      } else {
         return LLMConversationService.text("LocationUnknown", "location unknown");
      }
   }

   static String landmarkLabel(String var0) {
      String var1 = clean(var0).toLowerCase(Locale.ROOT);
      switch (var1) {
         case "army":
            return "military site";
         case "bank":
            return "bank";
         case "bar":
            return "bar";
         case "baseball":
            return "baseball field";
         case "bowling":
            return "bowling alley";
         case "carrepair":
            return "auto repair shop";
         case "church":
            return "church";
         case "construction_site":
         case "constructionsite":
            return "construction site";
         case "countryclub":
            return "country club";
         case "doctor":
            return "clinic";
         case "factory":
            return "factory";
         case "fancyhotel":
         case "hotelrich":
            return "hotel";
         case "farm":
            return "farm";
         case "farmingstore":
            return "farm supply store";
         case "firedept":
            return "fire station";
         case "fossoil":
         case "gas2go":
            return "gas station";
         case "gigamart":
            return "grocery store";
         case "mccoys":
            return "McCoy Logging Company";
         case "nightclub":
            return "nightclub";
         case "nursinghome":
            return "nursing home";
         case "pharmacist":
            return "pharmacy";
         case "police":
            return "police station";
         case "prison":
            return "prison";
         case "school":
            return "school";
         case "shelter":
            return "emergency shelter";
         case "shootingrange":
            return "shooting range";
         case "spa":
            return "spa";
         case "spiffo":
            return "Spiffo's restaurant";
         case "swimmingpool":
            return "swimming pool";
         case "theatre":
            return "theater";
         case "trailerpark":
            return "trailer park";
         case "university":
            return "university";
         default:
            return "";
      }
   }

   private static String geography(IsoNPC var0, LLMAwareness.Query var1) {
      float var2 = var0.getX();
      float var3 = var0.getY();
      LLMAwareness.GeoPlace var4 = nearest(TOWNS, var2, var3);
      StringBuilder var5 = new StringBuilder(900);
      var5.append(
         "\nGEOGRAPHY_KNOWLEDGE (pre-outbreak map knowledge; approximate straight-line distances; not evidence of current routes, access, safety, occupants, or contents):\n"
      );
      if (var4 != null) {
         var5.append("GEOGRAPHY.NEAREST_TOWN = ").append(relativePlace(var4.name, var2, var3, var4.x, var4.y)).append(".\n");
      }

      if (geographyIntent(var1) && !localPlaceIntent(var1)) {
         LLMAwareness.GeoPlace var6 = mentionedPlace(var1);
         boolean var7 = roadRouteIntent(var1);
         if (var6 != null) {
            String var8 = relativePlace(var6.name, var2, var3, var6.x, var6.y);
            var5.append("GEOGRAPHY.QUESTION_TARGET = ")
               .append(var6.name)
               .append(isTown(var6) ? " is a town in Knox Country; " : " is a mapped landmark; ")
               .append(var8)
               .append(".\nEXACT_ANSWER = ")
               .append(var8)
               .append(".\n")
               .append("REQUIRED_TERMS = ")
               .append(requiredPlaceTerms(var6, var8))
               .append("\n");
         }

         if (townIntent(var1)) {
            ArrayList var14 = new ArrayList();
            Collections.addAll(var14, TOWNS);
            sortByDistance(var14, var1, var2, var3);
            if (var6 == null && var7 && !var14.isEmpty()) {
               var6 = (LLMAwareness.GeoPlace)var14.get(0);
               var5.append("GEOGRAPHY.QUESTION_TARGET = ").append(relativePlace(var6.name, var2, var3, var6.x, var6.y)).append(".\n");
            }

            appendPlaces(var5, "GEOGRAPHY.NEARBY_TOWNS", var14, var2, var3, 7, var6 != null ? var6.name : "");
         }

         String var15 = zoneIntent(var1);
         if (!var15.isEmpty()) {
            ArrayList var9 = new ArrayList();

            for (LLMAwareness.GeoPlace var13 : NAMED_LANDMARKS) {
               if (var13.matches(var1) || "all".equals(var15) || zoneMatches(var15, var13.name)) {
                  var9.add(var13);
               }
            }

            var9.addAll(zoneLandmarks(var15));
            sortByDistance(var9, var1, var2, var3);
            if (var6 == null && var7 && !var9.isEmpty()) {
               var6 = (LLMAwareness.GeoPlace)var9.get(0);
               var5.append("GEOGRAPHY.QUESTION_TARGET = ").append(relativePlace(var6.name, var2, var3, var6.x, var6.y)).append(".\n");
            }

            appendPlaces(var5, "GEOGRAPHY.LANDMARKS", var9, var2, var3, 5, var6 != null ? var6.name : "");
         }

         if (var7 && var6 != null) {
            var5.append("GEOGRAPHY.ROAD_ROUTE_TO ")
               .append(var6.name)
               .append(" = ")
               .append(VehicleRoadGraphShadow.describeRoute(var2, var3, 0.0F, var6.x, var6.y))
               .append(".\n");
         }

         return var5.toString();
      } else {
         return var5.toString();
      }
   }

   private static boolean isTown(LLMAwareness.GeoPlace var0) {
      for (LLMAwareness.GeoPlace var4 : TOWNS) {
         if (var4 == var0) {
            return true;
         }
      }

      return false;
   }

   private static String requiredPlaceTerms(LLMAwareness.GeoPlace var0, String var1) {
      Matcher var2 = Pattern.compile("approximately ([0-9.]+ (?:km|tiles)) ([a-z-]+) of here").matcher(var1);
      return var2.find() ? var0.name + " | " + var2.group(1) + " | " + var2.group(2) : var0.name;
   }

   private static boolean geographyIntent(LLMAwareness.Query var0) {
      return mentionedPlace(var0) != null
         || localPlaceIntent(var0)
         || townIntent(var0)
         || !zoneIntent(var0).isEmpty()
         || roadRouteIntent(var0)
         || var0.mentions(
            "how far",
            "distance",
            "direction",
            "map",
            "where are we",
            "what area",
            "current location",
            "berapa jauh",
            "arah",
            "peta",
            "dimana kita",
            "di mana kita",
            "lokasi kita"
         );
   }

   private static boolean localPlaceIntent(LLMAwareness.Query var0) {
      return var0.mentions(
         "where are we",
         "where am i",
         "where is this",
         "what place",
         "this place",
         "what building",
         "this building",
         "current location",
         "dimana kita",
         "di mana kita",
         "tempat apa",
         "gedung apa",
         "lokasi kita"
      );
   }

   private static boolean roadRouteIntent(LLMAwareness.Query var0) {
      return var0.mentions("drive", "driving", "route", "road", "directions", "get to", "how do we get", "how to get", "rute", "jalan", "berkendara", "cara ke");
   }

   private static boolean townIntent(LLMAwareness.Query var0) {
      return var0.mentions("town", "towns", "city", "cities", "village", "villages", "settlement", "kota", "desa");
   }

   private static String zoneIntent(LLMAwareness.Query var0) {
      if (localPlaceIntent(var0)) {
         return "";
      } else if (var0.mentions("police", "police station", "cop", "sheriff", "polisi", "kantor polisi")) {
         return "police";
      } else if (var0.mentions("fire station", "fire department", "firefighter")) {
         return "fire";
      } else if (var0.mentions("hospital", "clinic", "doctor", "medical", "pharmacy", "apotik", "rumah sakit")) {
         return "medical";
      } else if (var0.mentions("prison", "jail", "penjara")) {
         return "prison";
      } else if (var0.mentions("school", "university", "college", "sekolah", "kampus")) {
         return "education";
      } else if (var0.mentions("mall", "store", "shop", "market", "toko")) {
         return "retail";
      } else if (var0.mentions("gas station", "fuel", "gasoline", "bensin")) {
         return "fuel";
      } else if (var0.mentions("factory", "logging", "industrial", "pabrik")) {
         return "industrial";
      } else if (var0.mentions("military", "army", "militer")) {
         return "military";
      } else if (var0.mentions("hotel", "motel", "lodging")) {
         return "lodging";
      } else if (var0.mentions("airport", "airfield", "bandara")) {
         return "airport";
      } else if (var0.mentions(
         "landmark", "landmarks", "notable", "building", "buildings", "places", "locations", "point of interest", "tempat penting", "gedung"
      )) {
         return "all";
      } else {
         for (LLMAwareness.GeoPlace var4 : NAMED_LANDMARKS) {
            if (var4.matches(var0)) {
               return "all";
            }
         }

         return "";
      }
   }

   private static String currentPlace(IsoNPC var0) {
      try {
         IsoGridSquare var1 = var0.getCurrentSquare();
         String var2 = areaTag(var0.getX(), var0.getY(), var0.getZ());
         if (var1 != null && !var1.isOutside()) {
            String var6 = var0.getCurrentRoomDef() != null ? var0.getCurrentRoomDef().getName() : "";
            String var4 = placeName(var6);
            return "inside " + (var4.isEmpty() ? "an unidentified building" : var4) + " on floor " + Math.round(var0.getZ()) + ", " + var2;
         } else {
            String var3 = nearbyBuilding(var0);
            return "outdoors at street level, " + (var3.isEmpty() ? "" : "next to " + var3 + ", ") + var2;
         }
      } catch (Throwable var5) {
         return "current building unknown";
      }
   }

   private static String nearbyBuilding(IsoNPC var0) {
      try {
         IsoMetaGrid var1 = IsoWorld.instance.metaGrid;
         int var2 = (int)var0.getX();
         int var3 = (int)var0.getY();
         BuildingDef var4 = null;
         int var5 = Integer.MAX_VALUE;

         for (byte var6 = -8; var6 <= 8; var6 += 2) {
            for (byte var7 = -8; var7 <= 8; var7 += 2) {
               BuildingDef var8 = var1.getBuildingAt(var2 + var6, var3 + var7);
               if (var8 != null && var6 * var6 + var7 * var7 < var5) {
                  var4 = var8;
                  var5 = var6 * var6 + var7 * var7;
               }
            }
         }

         if (var4 == null) {
            return "";
         } else {
            String var12 = "";
            boolean var13 = false;

            for (RoomDef var9 : var4.getRooms()) {
               String var10 = clean(var9.getName()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
               if (containsAny(var10, "bedroom", "kitchen", "livingroom", "bathroom", "diningroom")) {
                  var13 = true;
               } else if (!containsAny(var10, "hall", "closet", "laundry", "garage", "basement", "attic", "storage", "shed") && var12.isEmpty()) {
                  var12 = placeName(var9.getName());
               }
            }

            return !var12.isEmpty() ? var12 : (var13 ? "a house" : "a building");
         }
      } catch (Throwable var11) {
         return "";
      }
   }

   private static String spokenPlace(String var0) {
      if (var0 == null || var0.isEmpty()) {
         return "I'm not sure where we are.";
      } else if (var0.startsWith("outdoors")) {
         String var7 = var0.substring("outdoors".length())
            .trim()
            .replaceFirst("(?i)^at street level,?\\s*", "")
            .replaceFirst("(?i),?\\s*floor\\s+\\d+\\s*$", "")
            .replaceAll("[,;]\\s*$", "")
            .trim();
         return var7.isEmpty() ? "I'm outside on the street." : "I'm outside on the street, " + var7 + ".";
      } else {
         int var1 = var0.indexOf("inside ");
         if (var1 < 0) {
            return "I'm not sure where we are.";
         } else {
            int var2 = var0.indexOf(" on floor", var1 + 7);
            String var3 = (var2 > var1 ? var0.substring(var1 + 7, var2) : var0.substring(var1 + 7)).replaceAll(",.*$", "").trim();
            String var4 = "";
            if (var2 > var1) {
               int var5 = var2 + " on floor ".length();
               int var6 = var0.indexOf(44, var5);
               var4 = (var6 > var5 ? var0.substring(var5, var6) : var0.substring(var5)).trim();
            }

            boolean var8 = var3.isEmpty() || var3.equalsIgnoreCase("an unidentified building") || var3.equalsIgnoreCase("unidentified building");
            if (var8) {
               return !var4.isEmpty() && !"0".equals(var4) ? "We're inside a building on floor " + var4 + "." : "We're inside a building, ground floor.";
            } else {
               return !var4.isEmpty() && !"0".equals(var4) ? "We're in " + var3 + " on floor " + var4 + "." : "We're in " + var3 + ".";
            }
         }
      }
   }

   private static String placeName(String var0) {
      String var1 = clean(var0).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
      switch (var1) {
         case "clothesstore":
            return "a clothing store";
         case "grocery":
         case "grocerystore":
            return "a grocery store";
         case "livingroom":
            return "a living room";
         case "diningroom":
            return "a dining room";
         case "storageunit":
            return "a storage room";
         case "medical":
         case "clinic":
            return "a clinic";
         case "pharmacy":
            return "a pharmacy";
         case "warehouse":
            return "a warehouse";
         case "garage":
            return "a garage";
         case "kitchen":
            return "a kitchen";
         case "bedroom":
            return "a bedroom";
         case "bathroom":
            return "a bathroom";
         case "shop":
            return "a shop";
         default:
            String var4 = landmarkLabel(var0);
            return var4.isEmpty() ? humanizeIdentifier(var0) : "a " + var4;
      }
   }

   private static boolean zoneMatches(String var0, String var1) {
      String var2 = clean(var1).toLowerCase(Locale.ROOT);
      if ("all".equals(var0)) {
         return true;
      } else if ("police".equals(var0)) {
         return var2.contains("police");
      } else if ("fire".equals(var0)) {
         return var2.contains("fire station") || var2.contains("fire department");
      } else if ("medical".equals(var0)) {
         return containsAny(var2, "clinic", "pharmacy", "nursing", "sanatorium");
      } else if ("prison".equals(var0)) {
         return var2.contains("prison");
      } else if ("education".equals(var0)) {
         return containsAny(var2, "school", "university", "college");
      } else if ("retail".equals(var0)) {
         return containsAny(var2, "mall", "store", "market", "shop");
      } else if ("fuel".equals(var0)) {
         return var2.contains("gas station") || var2.contains("fossoil");
      } else if ("industrial".equals(var0)) {
         return containsAny(var2, "factory", "logging", "industrial");
      } else if ("military".equals(var0)) {
         return var2.contains("military") || var2.contains("army");
      } else {
         return "lodging".equals(var0) ? var2.contains("hotel") || var2.contains("motel") : "airport".equals(var0) && var2.contains("airport");
      }
   }

   private static List<LLMAwareness.GeoPlace> zoneLandmarks(String var0) {
      ArrayList var1 = new ArrayList();

      try {
         if (IsoWorld.instance == null || IsoWorld.instance.metaGrid == null) {
            return var1;
         }

         for (Zone var3 : IsoWorld.instance.metaGrid.getZones()) {
            if (var3 != null && "ZombiesType".equals(var3.getType())) {
               String var4 = landmarkLabel(var3.getName());
               if (!var4.isEmpty() && zoneMatches(var0, var4)) {
                  float var5 = var3.getX() + var3.getWidth() / 2.0F;
                  float var6 = var3.getY() + var3.getHeight() / 2.0F;
                  if (!knownLandmarkNear(var5, var6)) {
                     LLMAwareness.GeoPlace var7 = nearest(TOWNS, var5, var6);
                     if (var7 != null && var7.distanceSquared(var5, var6) <= 2560000.0F) {
                        var4 = var7.name + " " + var4;
                     }

                     var1.add(new LLMAwareness.GeoPlace(var4, var5, var6, var3.getName()));
                  }
               }
            }
         }
      } catch (Throwable var8) {
      }

      return var1;
   }

   private static boolean knownLandmarkNear(float var0, float var1) {
      for (LLMAwareness.GeoPlace var5 : NAMED_LANDMARKS) {
         if (var5.distanceSquared(var0, var1) <= 25600.0F) {
            return true;
         }
      }

      return false;
   }

   private static LLMAwareness.GeoPlace mentionedPlace(LLMAwareness.Query var0) {
      for (LLMAwareness.GeoPlace var4 : TOWNS) {
         if (var4.matches(var0)) {
            return var4;
         }
      }

      for (LLMAwareness.GeoPlace var8 : NAMED_LANDMARKS) {
         if (var8.matches(var0)) {
            return var8;
         }
      }

      return null;
   }

   private static LLMAwareness.GeoPlace nearest(LLMAwareness.GeoPlace[] var0, float var1, float var2) {
      LLMAwareness.GeoPlace var3 = null;
      float var4 = Float.MAX_VALUE;

      for (LLMAwareness.GeoPlace var8 : var0) {
         float var9 = var8.distanceSquared(var1, var2);
         if (var9 < var4) {
            var4 = var9;
            var3 = var8;
         }
      }

      return var3;
   }

   private static void sortByDistance(List<LLMAwareness.GeoPlace> var0, LLMAwareness.Query var1, float var2, float var3) {
      var0.sort((var3x, var4) -> {
         int var5 = Boolean.compare(!var3x.matches(var1), !var4.matches(var1));
         return var5 != 0 ? var5 : Float.compare(var3x.distanceSquared(var2, var3), var4.distanceSquared(var2, var3));
      });
   }

   private static void appendPlaces(StringBuilder var0, String var1, List<LLMAwareness.GeoPlace> var2, float var3, float var4, int var5, String var6) {
      LinkedHashSet var7 = new LinkedHashSet();
      ArrayList var8 = new ArrayList();

      for (LLMAwareness.GeoPlace var10 : var2) {
         if (!var10.name.equals(var6) && var7.add(var10.name.toLowerCase(Locale.ROOT))) {
            var8.add(relativePlace(var10.name, var3, var4, var10.x, var10.y));
            if (var8.size() >= var5) {
               break;
            }
         }
      }

      if (!var8.isEmpty()) {
         var0.append(var1).append(" = ").append(join(var8, var8.size())).append(".\n");
      }
   }

   private static String inventoryAnswer(String var0, List<InventoryItem> var1, Map<InventoryItem, String> var2) {
      String var3 = inventoryIntent(var0);
      if (var3.isEmpty()) {
         return "";
      } else {
         LLMAwareness.Query var4 = LLMAwareness.Query.of(var0);
         Set var5 = Collections.newSetFromMap(new IdentityHashMap());
         LinkedHashMap<String, Integer> var6 = new LinkedHashMap();

         for (int var7 = 0; var7 < 3 && var6.size() < 12; var7++) {
            for (InventoryItem var9 : var1) {
               if (var9 != null && !var5.contains(var9)) {
                  boolean var10 = matchesInventoryIntent(var9, var3);
                  boolean var11 = var4.matchesText(item(var9) + " " + clean(var9.getType())) && (var10 || "all".equals(var3));
                  if (var7 == 0 ? var11 : (var7 == 1 ? var10 : "all".equals(var3))) {
                     var5.add(var9);
                     String var12 = (var9 instanceof HandWeapon ? equippedItem(var9) : item(var9)) + " [in " + var2.getOrDefault(var9, "main inventory") + "]";
                     var6.put(var12, var6.getOrDefault(var12, 0) + Math.max(1, var9.getCount()));
                     if (var6.size() < 12) {
                        continue;
                     }
                     break;
                  }
               }
            }
         }

         return var6.isEmpty() ? "none" : itemCounts(var6, 12);
      }
   }

   private static boolean matchesInventoryIntent(InventoryItem var0, String var1) {
      String var2 = category(var0);
      if ("all".equals(var1)) {
         return true;
      } else {
         return !"equipment".equals(var1) ? var1.equals(var2) : "weapon".equals(var2) || "clothing".equals(var2) || "container".equals(var2);
      }
   }

   private static boolean importantItem(InventoryItem var0) {
      String var1 = category(var0);
      return var0.IsFood()
         || var0.isCanBandage()
         || var0.isWaterSource()
         || "weapon".equals(var1)
         || "medical".equals(var1)
         || "tool".equals(var1)
         || "ammunition".equals(var1)
         || var0.getKeyId() >= 0;
   }

   private static String category(InventoryItem var0) {
      if (var0 == null) {
         return "other";
      } else if (var0.IsWeapon()) {
         return "weapon";
      } else if (var0.IsFood() || var0.isWaterSource()) {
         return "food/water";
      } else if (var0.isCanBandage()) {
         return "medical";
      } else {
         String var1 = clean(var0.getDisplayCategory()).toLowerCase(Locale.ROOT);
         String var2 = clean(var0.getType()).toLowerCase(Locale.ROOT);
         if (var1.contains("ammo") || var2.contains("ammo") || var2.contains("magazine")) {
            return "ammunition";
         } else if (var1.contains("medical")
            || var1.contains("firstaid")
            || var2.contains("bandage")
            || var2.contains("pills")
            || var2.contains("suture")
            || var2.contains("disinfect")
            || var2.contains("alcoholwipes")
            || var2.contains("firstaid")) {
            return "medical";
         } else if (var1.contains("tool")) {
            return "tool";
         } else if (var0.IsClothing()) {
            return "clothing";
         } else if (var0.IsInventoryContainer()) {
            return "container";
         } else {
            return var1.isEmpty() ? "other" : var1;
         }
      }
   }

   private static String ownVehicle(IsoNPC var0) {
      BaseVehicle var1 = var0.getVehicle();
      return var1 == null
         ? "on foot"
         : "inside "
            + vehicleDescription(var1)
            + "; seat index="
            + var1.getSeat(var0)
            + "; role="
            + (var1.isDriver(var0) ? "driver" : "passenger (cannot drive from this seat)");
   }

   static String vehicleSeatAnswer(boolean var0, boolean var1, boolean var2) {
      String var3 = var0 ? "You're" : "I'm";
      return var3 + (!var1 ? " on foot, not in a vehicle." : (var2 ? " in the driver's seat." : " in a passenger seat, not the driver's seat."));
   }

   static String vehicleDescription(BaseVehicle var0) {
      StringBuilder var1 = new StringBuilder(vehicleColor(var0)).append(' ').append(vehicleName(var0));

      try {
         if (var0.isEngineRunning()) {
            var1.append(", engine running");
         }

         float var2 = Math.abs(var0.getCurrentSpeedKmHour());
         var1.append(var2 >= 1.0F ? ", moving" : ", parked");
         if (var0.getDriver() != null) {
            var1.append(", occupied");
         }

         if (var0.getHeadlightsOn()) {
            var1.append(", headlights on");
         }

         int var3 = 0;
         int var4 = 0;

         for (int var5 = 0; var5 < var0.getPartCount(); var5++) {
            VehiclePart var6 = var0.getPartByIndex(var5);
            if (var6 != null) {
               if (var6.getDoor() != null && var6.getDoor().isOpen()) {
                  var3++;
               }

               if (var6.getWindow() != null && var6.getWindow().isDestroyed()) {
                  var4++;
               }
            }
         }

         if (var3 > 0) {
            var1.append(", ").append(var3).append(var3 == 1 ? " open door" : " open doors");
         }

         if (var4 > 0) {
            var1.append(", ").append(var4).append(var4 == 1 ? " broken window" : " broken windows");
         }

         if (var0.isBurntOrSmashed()) {
            var1.append(", wrecked");
         } else if (var0.getRust() >= 0.6F) {
            var1.append(", visibly worn");
         }
      } catch (Throwable var7) {
      }

      return var1.toString();
   }

   private static String vehicleColor(BaseVehicle var0) {
      try {
         float var1 = var0.getColorHue();
         float var2 = var0.getColorSaturation();
         float var3 = var0.getColorValue();
         if (var3 < 0.18F) {
            return "black";
         } else if (var2 < 0.14F) {
            return var3 > 0.78F ? "white" : "gray";
         } else {
            float var4 = var1 * 360.0F;
            if (var4 < 15.0F || var4 >= 345.0F) {
               return "red";
            } else if (var4 < 45.0F) {
               return "orange";
            } else if (var4 < 70.0F) {
               return "yellow";
            } else if (var4 < 165.0F) {
               return "green";
            } else if (var4 < 200.0F) {
               return "cyan";
            } else if (var4 < 260.0F) {
               return "blue";
            } else {
               return var4 < 300.0F ? "purple" : "pink";
            }
         }
      } catch (Throwable var5) {
         return "unknown-color";
      }
   }

   static String vehicleName(BaseVehicle var0) {
      try {
         String var1 = var0.getScriptName();
         if (var1 != null && !var1.isEmpty()) {
            return humanizeIdentifier(var1);
         }

         var1 = var0.getVehicleType();
         if (var1 != null && !var1.isEmpty()) {
            return humanizeIdentifier(var1);
         }
      } catch (Throwable var2) {
      }

      return "vehicle";
   }

   static String humanizeIdentifier(String var0) {
      String var1 = clean(var0);
      int var2 = Math.max(var1.lastIndexOf(46), var1.lastIndexOf(58));
      if (var2 >= 0 && var2 + 1 < var1.length()) {
         var1 = var1.substring(var2 + 1);
      }

      return var1.replace('_', ' ').replace('-', ' ').replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ").replaceAll("\\s+", " ").trim();
   }

   private static String item(InventoryItem var0) {
      if (var0 == null) {
         return "EMPTY";
      } else {
         try {
            String var1 = var0.getDisplayName();
            return readableName(clean(var1 != null && !var1.isEmpty() ? var1 : var0.getType()));
         } catch (Throwable var2) {
            return "unknown item";
         }
      }
   }

   static String readableName(String var0) {
      if (var0 != null && !var0.isEmpty() && var0.indexOf(32) < 0 && (var0.indexOf(46) >= 0 || var0.indexOf(95) >= 0 || var0.matches(".*[a-z][A-Z].*"))) {
         String var1 = var0.substring(var0.lastIndexOf(46) + 1).replace('_', ' ');
         return var1.replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ").trim();
      } else {
         return var0;
      }
   }

   static List<String> carriedNames(IsoGameCharacter var0) {
      ArrayList<String> var1 = new ArrayList();

      try {
         var1.add(item(var0.getPrimaryHandItem()));
         var1.add(item(var0.getSecondaryHandItem()));
         ArrayList var2 = var0.getInventory().getItems();

         for (int var3 = 0; var3 < var2.size() && var1.size() < 80; var3++) {
            var1.add(item((InventoryItem)var2.get(var3)));
         }
      } catch (Throwable var4) {
      }

      var1.removeIf(var0x -> var0x == null || var0x.isEmpty() || "EMPTY".equals(var0x));
      return new ArrayList<>(new LinkedHashSet<>(var1));
   }

   private static String equippedItem(InventoryItem var0) {
      if (var0 == null) {
         return "EMPTY";
      } else {
         StringBuilder var1 = new StringBuilder(item(var0));

         try {
            if (var0.getConditionMax() > 1) {
               var1.append(" (condition ").append(Math.max(0, var0.getCondition())).append('/').append(var0.getConditionMax());
               if (var0 instanceof HandWeapon) {
                  HandWeapon var2 = (HandWeapon)var0;
                  if (var2.isRanged()) {
                     var1.append(", ammo ").append(Math.max(0, var2.getCurrentAmmoCount())).append('/').append(Math.max(0, var2.getMaxAmmo()));
                     if (var2.usesExternalMagazine()) {
                        var1.append(var2.isContainsClip() ? ", magazine inserted" : ", no magazine");
                     }

                     if (var2.haveChamber()) {
                        var1.append(var2.isRoundChambered() ? ", round chambered" : ", chamber empty");
                     }

                     if (var2.isJammed()) {
                        var1.append(", jammed");
                     }
                  }

                  if (var2.isTwoHandWeapon() || var2.isRequiresEquippedBothHands()) {
                     var1.append(", two-handed");
                  }

                  List<WeaponPart> var3 = var2.getAllWeaponParts();
                  if (var3 != null && !var3.isEmpty()) {
                     ArrayList var4 = new ArrayList();

                     for (WeaponPart var6 : var3) {
                        if (var6 != null) {
                           var4.add(item(var6));
                        }
                     }

                     if (!var4.isEmpty()) {
                        var1.append(", attachments: ").append(join(var4, 4));
                     }
                  }
               }

               var1.append(')');
            }
         } catch (Throwable var7) {
         }

         return var1.toString();
      }
   }

   static String overheardDialogue(String var0, String var1, String var2, String var3) {
      return clipped(var0, 60)
         + " said to "
         + clipped(var1, 60)
         + ": \""
         + clipped(var2, 180)
         + "\"; "
         + clipped(var1, 60)
         + " replied: \""
         + clipped(var3, 180)
         + "\".";
   }

   static void rememberOverheardConversation(IsoNPC var0, IsoPlayer var1, IsoNPC var2, String var3, String var4, String var5) {
      if (var0 != null && var0.getNPCData() != null) {
         String var6 = overheardDialogue(name(var1, "the player"), name(var2, "the other survivor"), var4, var5);
         String var7 = "party.conversation:" + cleanKey(var2 != null ? var2.getNPCId() : "npc") + ":" + System.nanoTime();
         var0.getNPCData().rememberPerception(var7, var3, "overheard conversation", var6, var0.getX(), var0.getY(), var0.getZ(), worldHours(), 0.0F);
      }
   }

   private static String clipped(String var0, int var1) {
      String var2 = clean(var0);
      return var2.length() <= var1 ? var2 : var2.substring(0, var1);
   }

   private static String name(IsoPlayer var0, String var1) {
      try {
         if (var0.getDescriptor() != null) {
            String var2 = (clean(var0.getDescriptor().getForename()) + " " + clean(var0.getDescriptor().getSurname())).trim();
            if (!var2.isEmpty()) {
               return var2;
            }
         }

         String var4 = clean(var0.getUsername());
         if (!var4.isEmpty()) {
            return var4;
         }
      } catch (Throwable var3) {
      }

      return var1;
   }

   private static String mapSummary(Map<String, Integer> var0) {
      ArrayList var1 = new ArrayList();

      for (Entry var3 : var0.entrySet()) {
         var1.add((String)var3.getKey() + "=" + var3.getValue());
         if (var1.size() >= 10) {
            break;
         }
      }

      if (var0.size() > var1.size()) {
         var1.add("other categories=" + (var0.size() - var1.size()));
      }

      return join(var1, var1.size());
   }

   private static String join(List<String> var0, int var1) {
      StringBuilder var2 = new StringBuilder();

      for (int var3 = 0; var3 < var0.size() && var3 < var1; var3++) {
         if (var2.length() > 0) {
            var2.append(", ");
         }

         var2.append(clean((String)var0.get(var3)));
      }

      return var2.toString();
   }

   private static void append(StringBuilder var0, String var1, int var2) {
      if (var1 != null && !var1.isEmpty() && var0.length() < var2) {
         int var3 = var2 - var0.length();
         if (var1.length() <= var3) {
            var0.append(var1);
         } else {
            int var4 = var1.lastIndexOf(10, Math.max(0, var3 - 1));
            if (var4 > 0) {
               var0.append(var1, 0, var4 + 1);
            } else if (var3 > 80) {
               var0.append(var1, 0, var3 - 2).append("…\n");
            }
         }
      }
   }

   private static String clean(String var0) {
      return var0 == null ? "" : WHITESPACE_TEXT.matcher(CONTROL_TEXT.matcher(var0).replaceAll(" ")).replaceAll(" ").trim();
   }

   private static String cleanKey(String var0) {
      return clean(var0).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._|-]+", "_");
   }

   private static String humanizeEvent(String var0) {
      String var1 = var0.contains("|") ? var0.substring(var0.indexOf(124) + 1) : var0;
      return clean(var1.replace('.', ' ').replace('_', ' '));
   }

   private static String category(String var0) {
      int var1 = var0.indexOf(124);
      if (var1 > 0) {
         return clean(var0.substring(0, var1));
      } else {
         var1 = var0.indexOf(46);
         return clean(var1 > 0 ? var0.substring(0, var1) : "event");
      }
   }

   private static boolean important(String var0) {
      String var1 = var0.toLowerCase(Locale.ROOT);
      return var1.contains("started") && !var1.contains("combat")
         ? false
         : var1.contains("combat")
            || var1.contains("cqb")
            || var1.contains("danger")
            || var1.contains("health")
            || var1.contains("gear")
            || var1.contains("vehicle")
            || var1.contains("death")
            || var1.contains("killed")
            || var1.contains("injur")
            || var1.contains("loot.found")
            || var1.contains("finished")
            || var1.contains("failed")
            || var1.contains("safehouse")
            || var1.contains("party");
   }

   private static boolean selfEvent(String var0) {
      String var1 = clean(var0).toLowerCase(Locale.ROOT);
      return var1.startsWith("health|")
         || var1.startsWith("needs|")
         || var1.startsWith("gear|")
         || var1.startsWith("sleep|")
         || var1.startsWith("cook|")
         || var1.startsWith("farming|")
         || var1.startsWith("lumber|");
   }

   private static boolean permanent(String var0) {
      String var1 = var0.toLowerCase(Locale.ROOT);
      return var1.contains("death") || var1.contains("dead") || var1.contains("killed");
   }

   private static boolean shortLived(String var0) {
      String var1 = var0.toLowerCase(Locale.ROOT);
      return var1.contains("gear") || var1.contains("health") || var1.contains("injur") || var1.contains("vehicle");
   }

   private static double worldHours() {
      try {
         GameTime var0 = GameTime.getInstance();
         return var0 != null ? var0.getWorldAgeHours() : 0.0;
      } catch (Throwable var1) {
         return 0.0;
      }
   }

   static List<NPCDirectOrderState.Ref> namedActionPlaces(String var0) {
      ArrayList var1 = new ArrayList();

      for (LLMAwareness.GeoPlace[] var5 : new LLMAwareness.GeoPlace[][]{TOWNS, NAMED_LANDMARKS}) {
         for (LLMAwareness.GeoPlace var9 : var5) {
            if (NPCDirectOrderController.matchScore(var0, var9.searchNames) > 0) {
               var1.add(new NPCDirectOrderState.Ref((int)var9.x, (int)var9.y, 0, var9.name));
            }
         }
      }

      return var1;
   }

   static int namedActionPlaceScore(String var0, String var1) {
      for (LLMAwareness.GeoPlace[] var5 : new LLMAwareness.GeoPlace[][]{TOWNS, NAMED_LANDMARKS}) {
         for (LLMAwareness.GeoPlace var9 : var5) {
            if (var9.name.equals(var1)) {
               return NPCDirectOrderController.matchScore(var0, var9.searchNames);
            }
         }
      }

      return 0;
   }

   private static String doorDescription(IsoDoor var0) {
      try {
         if (var0.isDestroyed()) {
            return "destroyed doorway";
         } else {
            StringBuilder var1 = new StringBuilder(var0.IsOpen() ? "open door" : "closed door");
            if (var0.isBarricaded()) {
               var1.append(", barricaded");
            }

            return var1.toString();
         }
      } catch (Throwable var2) {
         return "door";
      }
   }

   private static String windowDescription(IsoWindow var0) {
      try {
         StringBuilder var1 = new StringBuilder(var0.isSmashed() ? "smashed window" : (var0.IsOpen() ? "open window" : "closed window"));
         if (var0.isBarricaded()) {
            var1.append(", barricaded");
         }

         return var1.toString();
      } catch (Throwable var2) {
         return "window";
      }
   }

   private static LLMAwareness.ObjectFact objectFact(IsoObject var0, LLMAwareness.Query var1) {
      if (var0 instanceof IsoGenerator) {
         IsoGenerator var10 = (IsoGenerator)var0;
         String var11 = var10.isActivated() ? "running" : "off";
         return new LLMAwareness.ObjectFact("generator", var11 + " generator" + (var10.isConnected() ? ", connected" : ", disconnected"));
      } else if (var0 instanceof IsoStove) {
         return new LLMAwareness.ObjectFact("appliance", ((IsoStove)var0).Activated() ? "stove or oven, switched on" : "stove or oven, switched off");
      } else if (var0 instanceof IsoBarbecue) {
         return new LLMAwareness.ObjectFact("appliance", ((IsoBarbecue)var0).isLit() ? "lit barbecue" : "unlit barbecue");
      } else if (var0 instanceof IsoFireplace) {
         return new LLMAwareness.ObjectFact("appliance", ((IsoFireplace)var0).isLit() ? "lit fireplace" : "unlit fireplace");
      } else if (var0 instanceof IsoRadio) {
         try {
            return new LLMAwareness.ObjectFact(
               "media",
               ((IsoRadio)var0).getDeviceData() != null && ((IsoRadio)var0).getDeviceData().getIsTurnedOn() ? "radio, switched on" : "radio, switched off"
            );
         } catch (Throwable var8) {
            return new LLMAwareness.ObjectFact("media", "radio");
         }
      } else if (!(var0 instanceof IsoTelevision)) {
         String var2 = readableObjectName(var0);
         String var3 = (var2 + " " + clean(var0.getSpriteName())).toLowerCase(Locale.ROOT);
         String var4 = semanticKind(var3);
         if (!var4.isEmpty()) {
            String var5 = canonicalKind(var4);
            if (!var2.isEmpty() && !"terrain".equals(var5)) {
               var4 = var2;
            }

            if ("water fixture".equals(var5)) {
               try {
                  var4 = var4 + (var0.hasWater() ? ", water available" : ", no water available");
               } catch (Throwable var7) {
                  var4 = var4 + ", water state unknown";
               }
            }

            return new LLMAwareness.ObjectFact(var5, var4);
         } else if (var0.isGenericCraftingSurface() || containsAny(var3, "stove", "oven", "barbecue", "radio", "television", "workbench", "sink", "grill")) {
            return new LLMAwareness.ObjectFact("workstation", objectLabel(var0, "workstation"));
         } else if (!var2.isEmpty()) {
            return new LLMAwareness.ObjectFact("object", var2);
         } else {
            return var1.matchesText(var3) ? new LLMAwareness.ObjectFact("object", objectLabel(var0, var1.target())) : null;
         }
      } else {
         try {
            return new LLMAwareness.ObjectFact(
               "media",
               ((IsoTelevision)var0).getDeviceData() != null && ((IsoTelevision)var0).getDeviceData().getIsTurnedOn()
                  ? "television, switched on"
                  : "television, switched off"
            );
         } catch (Throwable var9) {
            return new LLMAwareness.ObjectFact("media", "television");
         }
      }
   }

   static String worldContainerLabel(String var0, String var1) {
      String var2 = semanticKind(var0);
      String var3 = semanticKind(var1);
      if (var3.isEmpty() || !"container".equals(canonicalKind(var3)) && !"furniture".equals(canonicalKind(var3)) && !"appliance".equals(canonicalKind(var3))) {
         if (!var2.isEmpty()) {
            return var2;
         } else {
            String var4 = humanizeIdentifier(var1).toLowerCase(Locale.ROOT);
            if (!var4.isEmpty() && !"none".equals(var4) && !"inventory".equals(var4) && !"container".equals(var4)) {
               return var4.endsWith("container") ? var4 : var4 + " container";
            } else {
               return "container";
            }
         }
      } else {
         return var3;
      }
   }

   private static boolean containerFurnitureLabel(String var0) {
      return containsAny(
         clean(var0).toLowerCase(Locale.ROOT), "desk", "table", "counter", "refrigerator", "cabinet", "crate", "drawer", "wardrobe", "locker", "shelves"
      );
   }

   static String semanticKind(String var0) {
      var0 = " " + clean(var0).toLowerCase(Locale.ROOT) + " ";
      if (containsAny(var0, "computer", "desktop", "laptop", "monitor", "terminal")) {
         return "computer";
      } else if (containsAny(var0, "wallstud", "wall_stud", "studwall", "framing", "woodframe")) {
         return "wall framing";
      } else if (containsAny(var0, "fence")) {
         return "fence";
      } else if (containsAny(var0, "gate")) {
         return "gate";
      } else if (containsAny(var0, "barricade")) {
         return "barricade";
      } else if (containsAny(var0, "railing")) {
         return "railing";
      } else if (containsAny(var0, "wall", "walls_")) {
         return "wall";
      } else if (containsAny(var0, "mattress", "bed_", " bed", "bunk")) {
         return "bed";
      } else if (containsAny(var0, "couch", "sofa")) {
         return "couch";
      } else if (containsAny(var0, "chair")) {
         return "chair";
      } else if (containsAny(var0, "stool", "bench")) {
         return "seat";
      } else if (containsAny(var0, "desk")) {
         return "desk";
      } else if (containsAny(var0, "table")) {
         return "table";
      } else if (containsAny(var0, "counter")) {
         return "counter";
      } else if (containsAny(var0, "sink")) {
         return "sink";
      } else if (containsAny(var0, "bathtub", "bath_")) {
         return "bathtub";
      } else if (containsAny(var0, "toilet")) {
         return "toilet";
      } else if (containsAny(var0, "shower")) {
         return "shower";
      } else if (containsAny(var0, "fridge", "freezer")) {
         return "refrigerator";
      } else if (containsAny(var0, "filingcabinet", "filing_cabinet", "filing cabinet")) {
         return "filing cabinet";
      } else if (containsAny(var0, "crate")) {
         return "crate";
      } else if (containsAny(var0, "cabinet")) {
         return "cabinet";
      } else if (containsAny(var0, "drawer")) {
         return "drawer";
      } else if (containsAny(var0, "wardrobe")) {
         return "wardrobe";
      } else if (containsAny(var0, "locker")) {
         return "locker";
      } else if (containsAny(var0, "shelves", "shelf", "bookcase")) {
         return "shelves";
      } else if (containsAny(var0, "workbench")) {
         return "workbench";
      } else if (containsAny(var0, "microwave")) {
         return "microwave";
      } else if (containsAny(var0, "toaster")) {
         return "toaster";
      } else if (containsAny(var0, "washingmachine", "washing_machine", "washer")) {
         return "washing machine";
      } else if (containsAny(var0, "clothesdryer", "clothes_dryer", "dryer")) {
         return "clothes dryer";
      } else if (containsAny(var0, "vending")) {
         return "vending machine";
      } else if (containsAny(var0, "lightswitch", "light_switch")) {
         return "light switch";
      } else if (containsAny(var0, "lamp", "lighting")) {
         return "light fixture";
      } else if (containsAny(var0, "socket", "outlet")) {
         return "power outlet";
      } else if (containsAny(var0, "sidewalk", "pavement")) {
         return "sidewalk";
      } else if (containsAny(var0, "street", "road")) {
         return "road";
      } else if (containsAny(var0, "grass", "blends_natural")) {
         return "grass or natural ground";
      } else if (containsAny(var0, "forest", "tree", "vegetation_trees")) {
         return "tree or forest vegetation";
      } else {
         return containsAny(var0, "floors_", " floor") ? "floor" : "";
      }
   }

   private static String canonicalKind(String var0) {
      if (containsAny(var0, "computer")) {
         return "computer";
      } else if (containsAny(var0, "wall", "framing", "fence", "gate", "barricade", "railing")) {
         return "structure";
      } else if (containsAny(var0, "bed", "couch", "chair", "seat")) {
         return "bed";
      } else if (containsAny(var0, "desk", "table", "counter")) {
         return "furniture";
      } else if (containsAny(var0, "sink", "bathtub", "toilet", "shower")) {
         return "water fixture";
      } else if (containsAny(var0, "refrigerator", "cabinet", "crate", "drawer", "wardrobe", "locker", "shelves")) {
         return "container";
      } else if (containsAny(var0, "workbench")) {
         return "workstation";
      } else if (containsAny(var0, "microwave", "toaster", "washing machine", "dryer", "vending")) {
         return "appliance";
      } else if (containsAny(var0, "light", "outlet")) {
         return "power fixture";
      } else {
         return containsAny(var0, "sidewalk", "road", "ground", "tree", "forest", "floor") ? "terrain" : "object";
      }
   }

   private static boolean containsAny(String var0, String... var1) {
      if (var0 == null) {
         return false;
      } else {
         for (String var5 : var1) {
            if (var0.contains(var5)) {
               return true;
            }
         }

         return false;
      }
   }

   private static String objectLabel(IsoObject var0, String var1) {
      try {
         String var2 = readableObjectName(var0);
         if (!var2.isEmpty()) {
            return var2;
         }

         var2 = clean(var0.getSpriteName());
         if (!var2.isEmpty()) {
            return humanizeIdentifier(var2);
         }
      } catch (Throwable var3) {
      }

      return var1;
   }

   private static String readableObjectName(IsoObject var0) {
      try {
         PropertyContainer var1 = var0.getProperties();
         String var2 = var1 == null ? "" : clean(var1.get(IsoPropertyType.CUSTOM_NAME));
         if (!var2.isEmpty()) {
            return (clean(var1.get(IsoPropertyType.GROUP_NAME)) + " " + var2).trim();
         }
      } catch (Throwable var3) {
      }

      String var4 = clean(var0.getName());
      if (var4.isEmpty()) {
         var4 = clean(var0.getObjectName());
      }

      return !var4.equals("IsoObject") && !var4.equals("Object") && !var4.equals("WorldInventoryItem") ? var4 : "";
   }

   private static String direction(float var0, float var1) {
      double var2 = Math.atan2(var1, var0);
      String[] var4 = new String[]{"east", "southeast", "south", "southwest", "west", "northwest", "north", "northeast"};
      int var5 = (int)Math.round(var2 / (Math.PI / 4));
      return var4[Math.floorMod(var5, 8)];
   }

   private static String translatedDirection(float var0, float var1) {
      String var2 = direction(var0, var1);
      String var3 = Character.toUpperCase(var2.charAt(0)) + var2.substring(1);
      return LLMConversationService.text("Direction" + var3, var2);
   }

   static final class Fingerprint {
      final String playerId;
      final String npcId;
      final int playerVehicle;
      final int npcVehicle;
      final int playerSeat;
      final int npcSeat;
      final String playerHands;
      final String npcHands;
      final boolean playerAlive;
      final boolean npcAlive;

      private Fingerprint(IsoPlayer var1, IsoNPC var2) {
         this.playerId = LLMConversationService.speakerIdentity(var1);
         this.npcId = var2 != null ? var2.getNPCId() : "";
         this.playerVehicle = vehicleId(var1);
         this.npcVehicle = vehicleId(var2);
         this.playerSeat = vehicleSeat(var1);
         this.npcSeat = vehicleSeat(var2);
         this.playerHands = hands(var1);
         this.npcHands = hands(var2);
         this.playerAlive = var1 != null && var1.isAlive();
         this.npcAlive = var2 != null && var2.isAlive();
      }

      static LLMAwareness.Fingerprint capture(IsoPlayer var0, IsoNPC var1) {
         return new LLMAwareness.Fingerprint(var0, var1);
      }

      boolean matches(IsoPlayer var1, IsoNPC var2) {
         LLMAwareness.Fingerprint var3 = new LLMAwareness.Fingerprint(var1, var2);
         return this.playerId.equals(var3.playerId)
            && this.npcId.equals(var3.npcId)
            && this.playerVehicle == var3.playerVehicle
            && this.npcVehicle == var3.npcVehicle
            && this.playerSeat == var3.playerSeat
            && this.npcSeat == var3.npcSeat
            && this.playerHands.equals(var3.playerHands)
            && this.npcHands.equals(var3.npcHands)
            && this.playerAlive == var3.playerAlive
            && this.npcAlive == var3.npcAlive;
      }

      private static int vehicleId(IsoPlayer var0) {
         if (var0 != null && var0.getVehicle() instanceof BaseVehicle) {
            try {
               return var0.getVehicle().getId();
            } catch (Throwable var2) {
               return System.identityHashCode(var0.getVehicle());
            }
         } else {
            return -1;
         }
      }

      private static int vehicleSeat(IsoPlayer var0) {
         return var0 != null && var0.getVehicle() != null ? var0.getVehicle().getSeat(var0) : -1;
      }

      private static String hands(IsoPlayer var0) {
         return var0 == null ? "none" : itemIdentity(var0.getPrimaryHandItem()) + "|" + itemIdentity(var0.getSecondaryHandItem());
      }

      private static String itemIdentity(InventoryItem var0) {
         if (var0 == null) {
            return "EMPTY";
         } else {
            try {
               return LLMAwareness.clean(var0.getFullType()) + "#" + var0.getID();
            } catch (Throwable var2) {
               return LLMAwareness.item(var0);
            }
         }
      }

      private static boolean fighting(IsoPlayer var0) {
         if (var0 == null) {
            return false;
         } else {
            try {
               if (var0.isAttacking()) {
                  return true;
               }

               if (var0 instanceof IsoNPC) {
                  IsoNPC var1 = (IsoNPC)var0;
                  return var1.getBlackboard() != null && (var1.getBlackboard().getBool("inCombat", false) || var1.getBlackboard().getCombatTarget() != null);
               }
            } catch (Throwable var2) {
            }

            return false;
         }
      }
   }

   private static final class GeoPlace {
      final String name;
      final float x;
      final float y;
      final String[] searchNames;

      GeoPlace(String var1, float var2, float var3, String... var4) {
         this.name = var1;
         this.x = var2;
         this.y = var3;
         this.searchNames = new String[var4.length + 1];
         this.searchNames[0] = var1;
         System.arraycopy(var4, 0, this.searchNames, 1, var4.length);
      }

      boolean matches(LLMAwareness.Query var1) {
         return var1.mentions(this.searchNames);
      }

      float distanceSquared(float var1, float var2) {
         float var3 = this.x - var1;
         float var4 = this.y - var2;
         return var3 * var3 + var4 * var4;
      }
   }

   static final class Located {
      final String kind;
      final String label;
      final float dx;
      final float dy;
      final float distanceSq;
      final String reference;

      Located(String var1, String var2, float var3, float var4, float var5) {
         this(var1, var2, var3, var4, var5, "");
      }

      Located(String var1, String var2, float var3, float var4, float var5, String var6) {
         this.kind = var1;
         this.label = var2;
         this.dx = var3;
         this.dy = var4;
         this.distanceSq = var5;
         this.reference = var6;
      }

      int relevance(LLMAwareness.Query var1) {
         int var2 = "remains".equals(this.kind)
            ? 0
            : (
               "hazard".equals(this.kind) || "zombie".equals(this.kind)
                  ? 4
                  : (
                     !"person".equals(this.kind) && !"vehicle".equals(this.kind)
                        ? (!"exit".equals(this.kind) && !"container".equals(this.kind) ? ("terrain".equals(this.kind) ? 0 : 1) : 2)
                        : 3
                  )
            );
         return var1.score(this.label, this.kind) * 10 + var2;
      }

      String render() {
         return this.label + " about " + Math.max(1L, Math.round(Math.sqrt(this.distanceSq))) + " tiles " + LLMAwareness.direction(this.dx, this.dy);
      }
   }

   private static final class LocatedGroup {
      final String label;
      LLMAwareness.Located nearest;
      int count = 1;

      LocatedGroup(LLMAwareness.Located var1) {
         this.label = var1.label;
         this.nearest = var1;
      }

      void add(LLMAwareness.Located var1) {
         this.count++;
         if (var1.distanceSq < this.nearest.distanceSq) {
            this.nearest = var1;
         }
      }

      String render() {
         return this.label
            + (this.count > 1 ? " (" + this.count + " visible), nearest" : "")
            + " about "
            + Math.max(1L, Math.round(Math.sqrt(this.nearest.distanceSq)))
            + " tiles "
            + LLMAwareness.direction(this.nearest.dx, this.nearest.dy);
      }
   }

   private static final class ObjectFact {
      final String kind;
      final String label;

      ObjectFact(String var1, String var2) {
         this.kind = var1;
         this.label = var2;
      }
   }

   static final class Query {
      private static final String[] ZOMBIE_WORDS = new String[]{
         "zombie",
         "zombies",
         "zed",
         "zeds",
         "infected",
         "walker",
         "walkers",
         "undead",
         "biter",
         "biters",
         "shambler",
         "shamblers",
         "fucker",
         "fuckers",
         "deadhead",
         "deadheads",
         "rotter",
         "rotters"
      };
      private static final String[] CROP_WORDS = new String[]{
         "crop",
         "crops",
         "plant",
         "plants",
         "garden",
         "gardens",
         "vegetable",
         "vegetables",
         "seedling",
         "seedlings",
         "sprout",
         "sprouts",
         "farmland",
         "field",
         "fields",
         "corn",
         "tomato",
         "tomatoes",
         "potato",
         "potatoes",
         "carrot",
         "carrots",
         "cabbage",
         "cabbages"
      };
      private static final Pattern LOOK_START = Pattern.compile(
         "^(?:(?:hey|yo|ok|okay|so|and|um|uh|well|oh) )?(?:look at|look over|look out|look across|take a look|have a look|check out|what s that|whats that|what is that|what are those|what are these|what s this|whats this|what is this|what s over|whats over|what s in front|whats in front|what s behind|whats behind|what s out|whats out)\\b.*"
      );
      private static final Pattern THE_DEAD = Pattern.compile(
         " (?:the|any|many|more|some|those|these|of|other|few|couple) dead (?!(?:body|bodies|guy|guys|man|men|woman|women|person|people|end|battery|tired|serious|zone|weight|set|meat)\\b)"
      );
      final String normalized;
      final String singularNormalized;
      final Set<String> tokens;
      private final boolean order;
      private final boolean question;
      private final Map<String, Integer> wordPositions = new LinkedHashMap<>();

      private Query(String var1) {
         this.order = LLMActionProposal.mayRequestAction(var1);
         String var2 = LLMAwareness.clean(var1).trim().toLowerCase(Locale.ROOT);
         this.question = var2.endsWith("?")
            || var2.endsWith("？")
            || var2.matches(
               "^(?:\\*[^*]*\\*\\s*)?(?:hey |yo |so |ok |okay )?(?:is|are|was|were|do|does|did|can|could|any|anything|anyone|anybody|what|whats|what's|where|wheres|where's|who|how|see|u see|you see|ya see|ada|apa|apakah)\\b.*"
            );
         this.normalized = " " + LLMAwareness.NON_WORD_TEXT.matcher(LLMAwareness.clean(var1).toLowerCase(Locale.ROOT)).replaceAll(" ").trim() + " ";
         StringBuilder var3 = new StringBuilder(" ");

         for (String var7 : LLMAwareness.WHITESPACE_TEXT.split(this.normalized.trim())) {
            var3.append(singular(var7)).append(' ');
         }

         this.singularNormalized = var3.toString();
         this.tokens = new HashSet<>();

         for (String var11 : LLMAwareness.WHITESPACE_TEXT.split(this.normalized.trim())) {
            if (meaningful(var11)) {
               this.tokens.add(var11);
            }
         }
      }

      static LLMAwareness.Query of(String var0) {
         return new LLMAwareness.Query(var0);
      }

      boolean mentions(String... var1) {
         for (String var5 : var1) {
            if (this.mentionPosition(var5) >= 0) {
               return true;
            }
         }

         return false;
      }

      private int mentionPosition(String var1) {
         Integer var2 = this.wordPositions.get(var1);
         if (var2 != null) {
            return var2;
         } else {
            String var3 = LLMAwareness.NON_WORD_TEXT.matcher(LLMAwareness.clean(var1).toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
            int var4 = this.normalized.indexOf(" " + var3 + " ");
            if (var4 < 0 && !var3.contains(" ")) {
               var4 = this.singularNormalized.indexOf(" " + singular(var3) + " ");
            }

            this.wordPositions.put(var1, var4);
            return var4;
         }
      }

      private int firstMention(String... var1) {
         int var2 = Integer.MAX_VALUE;

         for (String var6 : var1) {
            int var7 = this.mentionPosition(var6);
            if (var7 >= 0) {
               var2 = Math.min(var2, var7);
            }
         }

         return var2 == Integer.MAX_VALUE ? -1 : var2;
      }

      boolean lookIntent() {
         return !this.order && !this.mentions("this place", "what place", "this building", "where are we", "where am i", "where is this")
            ? LOOK_START.matcher(this.normalized.trim()).matches()
               || this.mentions(
                  "in front of you",
                  "in front of us",
                  "in front of me",
                  "infront of you",
                  "infront of us",
                  "infront of me",
                  "behind you",
                  "behind us",
                  "behind me",
                  "next to you",
                  "next to us",
                  "beside you",
                  "beside us",
                  "over there",
                  "out there",
                  "right there",
                  "across the street",
                  "down the road",
                  "up the road",
                  "up ahead",
                  "ahead of us",
                  "ahead of you"
               )
            : false;
      }

      private int zombieMention() {
         int var1 = this.firstMention(ZOMBIE_WORDS);
         Matcher var2 = THE_DEAD.matcher(this.normalized);
         int var3 = var2.find() ? var2.start() : -1;
         return var1 < 0 ? var3 : (var3 < 0 ? var1 : Math.min(var1, var3));
      }

      boolean matchesText(String var1) {
         String var2 = " " + LLMAwareness.NON_WORD_TEXT.matcher(LLMAwareness.clean(var1).toLowerCase(Locale.ROOT)).replaceAll(" ") + " ";
         String[] var3 = LLMAwareness.WHITESPACE_TEXT.split(var2.trim());

         for (String var5 : this.tokens) {
            if (var2.contains(" " + var5 + " ")) {
               return true;
            }

            for (String var9 : var3) {
               if (singular(var5).equals(singular(var9))) {
                  return true;
               }
            }
         }

         return false;
      }

      int score(String var1, String var2) {
         int var3 = this.intentFor(var2) ? 8 : (this.broadWorldIntent() && !"memory".equals(var2) && !"terrain".equals(var2) ? 1 : 0);
         String var4 = " " + LLMAwareness.NON_WORD_TEXT.matcher(LLMAwareness.clean(var1).toLowerCase(Locale.ROOT)).replaceAll(" ") + " ";

         for (String var6 : this.tokens) {
            if (var4.contains(" " + var6 + " ")) {
               var3 += 2;
            }
         }

         return var3;
      }

      boolean hasWorldIntent() {
         return this.lookIntent()
            || this.asksAboutPlace()
               && (
                  this.broadWorldIntent()
                     || this.intentFor("remains")
                     || this.intentFor("vehicle")
                     || this.intentFor("person")
                     || this.intentFor("zombie")
                     || this.intentFor("exit")
                     || this.intentFor("hazard")
                     || this.intentFor("generator")
                     || this.intentFor("bed")
                     || this.intentFor("water fixture")
                     || this.intentFor("appliance")
                     || this.intentFor("media")
                     || this.intentFor("item")
                     || this.intentFor("container")
                     || this.intentFor("computer")
                     || this.intentFor("furniture")
                     || this.intentFor("structure")
                     || this.intentFor("terrain")
                     || this.intentFor("power fixture")
                     || this.intentFor("workstation")
               );
      }

      private boolean asksAboutPlace() {
         if (this.order) {
            return true;
         } else if (this.mentions(
            "do you think",
            "do u think",
            "you think",
            "do you believe",
            "do you miss",
            "do u miss",
            "you miss",
            "used to",
            "back then",
            "before all",
            "remember when",
            "do you like",
            "do u like",
            "favorite",
            "favourite",
            "we have",
            "we got",
            "in storage",
            "at the safehouse",
            "in the safehouse",
            "at base"
         )) {
            return false;
         } else {
            String var1 = this.normalized.trim().replaceFirst("^(?:hey|hi|yo|ok|okay|so|and|um|uh|well|oh)\\s+", "");
            return var1.matches(
                  "^(?:where|wheres|see|look|scan|any|anything|anyone|anybody|whose|how many|is it safe|are we safe|what about|how about|(?:is|are|was|were) (?:the|that|this|there|those|these|a|an|any)|what (?:s|is) (?:in|inside|that|this|those|these|around|here|over|out)|whats (?:in|inside|that|this|those|these|around|here|over|out)|(?:what s|whats|what is) with|what (?:do|can) (?:you|u) see|ada|apa ada|apakah ada|di mana|dimana|lihat)\\b.*"
               )
               || (this.question || var1.matches("^(?:u|you|ya) see\\b.*"))
                  && this.mentions(
                     "nearby",
                     "around",
                     "over there",
                     "in here",
                     "out there",
                     "in sight",
                     "visible",
                     "surroundings",
                     "safe here",
                     "do you see",
                     "can you see",
                     "did you see",
                     "do u see",
                     "can u see",
                     "you see",
                     "dekat",
                     "sekitar"
                  );
         }
      }

      private boolean hasSpecificWorldIntent() {
         return this.asksAboutPlace()
            && (
               this.intentFor("vehicle")
                  || this.intentFor("person")
                  || this.intentFor("zombie")
                  || this.intentFor("remains")
                  || this.intentFor("crop")
                  || this.intentFor("exit")
                  || this.intentFor("hazard")
                  || this.intentFor("generator")
                  || this.intentFor("bed")
                  || this.intentFor("water fixture")
                  || this.intentFor("appliance")
                  || this.intentFor("media")
                  || this.intentFor("item")
                  || this.intentFor("container")
                  || this.intentFor("computer")
                  || this.intentFor("furniture")
                  || this.intentFor("structure")
                  || this.intentFor("terrain")
                  || this.intentFor("power fixture")
                  || this.intentFor("workstation")
                  || (
                        this.lookIntent()
                           || this.normalized.trim().startsWith("see ")
                           || this.mentions("you see", "u see", "could you see", "did you see", "visible")
                     )
                     && !this.target().equals("surroundings")
            );
      }

      private boolean broadWorldIntent() {
         return this.mentions(
            "nearby", "around", "surrounding", "surroundings", "see", "visible", "what is here", "what's here", "dekat", "sekitar", "lihat", "ada apa"
         );
      }

      boolean worldSearchIntent() {
         return this.broadWorldIntent()
            && this.mentions("see", "visible", "nearby", "around", "surrounding", "surroundings", "here", "lihat", "dekat", "sekitar")
            && !this.mentions("have", "got", "carry", "carrying", "inventory", "backpack", "bag", "your", "yours", "punya", "bawa", "ransel", "tas");
      }

      boolean vehicleIntent() {
         return this.intentFor("vehicle");
      }

      boolean vehicleSeatQuestion() {
         if (this.mentions(
            "get in",
            "get into",
            "get inside",
            "hop in",
            "climb in",
            "hop out",
            "get out",
            "get off",
            "bail out",
            "drive to",
            "move to",
            "switch",
            "enter vehicle",
            "exit vehicle",
            "leave vehicle",
            "start driving"
         )) {
            return false;
         } else {
            boolean var1 = this.mentions(
               "seat",
               "driver",
               "passenger",
               "behind the wheel",
               "driving",
               "in the car",
               "in a car",
               "in the vehicle",
               "inside the car",
               "inside the vehicle",
               "sitting in the car"
            );
            return !var1
               ? false
               : this.mentions(
                  "are you", "am i", "are we", "which seat", "what seat", "who s driving", "whos driving", "who is driving", "who s in the", "who is in the"
               );
         }
      }

      boolean deicticIntent() {
         return this.mentions("this", "that", "these", "those", "it", "he", "him", "she", "her", "this one", "that one");
      }

      boolean refersBack() {
         return this.deicticIntent()
            || this.lookIntent()
            || this.mentions("i mean", "what about", "how about", "around us", "near us", "right now", "over there", "them", "there");
      }

      String target() {
         if (this.vehicleSeatQuestion()) {
            return "vehicle";
         } else {
            int var1 = this.firstMention("computer", "computers", "pc", "desktop", "monitor", "laptop", "terminal");
            int var2 = this.firstMention("stud", "studs", "framing", "frame");
            int var3 = this.firstMention("fence", "fences");
            int var4 = this.firstMention("gate", "gates");
            int var5 = this.firstMention("crate", "crates", "container", "containers", "cabinet", "cabinets", "locker", "lockers");
            int var6 = this.firstMention("car", "cars", "vehicle", "vehicles", "truck", "van", "mobil", "kendaraan");
            int var7 = this.zombieMention();
            int var8 = Integer.MAX_VALUE;
            String var9 = null;

            for (int var13 : new int[]{var1, var2, var3, var4, var5, var6, var7}) {
               if (var13 >= 0 && var13 < var8) {
                  var8 = var13;
               }
            }

            if (var8 == var1 && var1 >= 0) {
               var9 = "computer";
            } else if (var8 == var2 && var2 >= 0) {
               var9 = "wall framing";
            } else if (var8 == var7 && var7 >= 0) {
               var9 = "zombie";
            } else if (var8 == var6 && var6 >= 0) {
               var9 = "vehicle";
            } else if (var8 == var3 && var3 >= 0) {
               var9 = "fence";
            } else if (var8 == var4 && var4 >= 0) {
               var9 = "gate";
            } else if (var8 == var5 && var5 >= 0) {
               var9 = "container";
            }

            if (var9 != null) {
               return var9;
            } else if (this.intentFor("computer")) {
               return "computer";
            } else if (this.intentFor("container")) {
               return "container";
            } else if (this.intentFor("person")) {
               return "person";
            } else if (this.intentFor("crop")) {
               return "crop";
            } else if (this.intentFor("remains")) {
               return "dead bodies or blood";
            } else if (this.mentions("stairs", "staircase", "stairwell")) {
               return "stairs";
            } else if (this.mentions("door", "doors")) {
               return "door";
            } else if (this.mentions("window", "windows")) {
               return "window";
            } else if (this.intentFor("exit")) {
               return "exit";
            } else if (this.intentFor("hazard")) {
               return "hazard";
            } else if (this.intentFor("generator")) {
               return "generator";
            } else if (this.intentFor("water fixture")) {
               return "water fixture";
            } else if (this.intentFor("appliance")) {
               return "appliance";
            } else if (this.intentFor("media")) {
               return "radio or television";
            } else if (this.intentFor("bed")) {
               return "bed or seat";
            } else if (this.intentFor("workstation")) {
               return "workstation";
            } else if (this.intentFor("furniture")) {
               return "furniture";
            } else if (this.intentFor("structure")) {
               return "structure";
            } else if (this.intentFor("terrain")) {
               return "terrain";
            } else if (this.intentFor("power fixture")) {
               return "light or power fixture";
            } else if (this.intentFor("item")) {
               return "loose item";
            } else {
               for (String var17 : this.normalized.trim().split("\\s+")) {
                  if (meaningful(var17)
                     && !LLMAwareness.containsAny(
                        "|nearby|around|surrounding|surroundings|visible|right|now|here|see|lihat|sekitar|dekat|look|looks|looking|check|front|infront|behind|ahead|over|next|beside|across|wonder|",
                        "|" + var17 + "|"
                     )) {
                     return singular(var17);
                  }
               }

               return "surroundings";
            }
         }
      }

      boolean conditionIntent() {
         return this.question && this.mentions("okay", "ok")
            || this.mentions(
               "condition",
               "health",
               "hurt",
               "injured",
               "bleeding",
               "hungry",
               "hunger",
               "starving",
               "thirsty",
               "thirst",
               "tired",
               "fatigue",
               "exhausted",
               "rest",
               "pain",
               "sick",
               "jump",
               "climb",
               "baik-baik",
               "kondisi",
               "lapar",
               "haus",
               "lelah",
               "luka",
               "sakit"
            );
      }

      boolean conditionOwnerQuestion() {
         return this.normalized.trim().startsWith("who ") && this.conditionIntent();
      }

      boolean memoryIntent() {
         return this.mentions(
            "remember",
            "remembered",
            "said",
            "told",
            "asked",
            "talked",
            "talking",
            "conversation",
            "hear",
            "heard",
            "earlier",
            "before",
            "is that true",
            "did that happen",
            "ingat",
            "bilang",
            "katanya",
            "percakapan",
            "dengar",
            "tadi"
         );
      }

      boolean groupSubject() {
         return this.mentions("you guys", "ya guys", "all of you", "you all", "everyone", "everybody", "the group", "the party", "kalian", "semua orang");
      }

      boolean asksKnowledge() {
         return this.mentions("skill", "skills", "profession", "job", "recipe", "recipes", "good at", "know how", "keahlian", "profesi", "resep");
      }

      private boolean intentFor(String var1) {
         String var2 = var1 != null ? var1 : "";
         if ("vehicle".equals(var2)) {
            return this.mentions(
                  "car", "cars", "vehicle", "vehicles", "truck", "van", "mobil", "kendaraan", "driver", "passenger", "driving", "drive", "behind the wheel"
               )
               || this.vehicleSeatQuestion();
         } else if ("person".equals(var2)) {
            return this.mentions("person", "people", "survivor", "survivors", "man", "woman", "orang", "anyone", "anybody", "someone", "somebody")
               || this.mentions("who", "siapa") && this.worldSearchIntent();
         } else if ("zombie".equals(var2)) {
            return this.zombieMention() >= 0;
         } else if ("crop".equals(var2)) {
            return this.mentions(CROP_WORDS);
         } else if ("exit".equals(var2)) {
            return this.mentions("exit", "door", "window", "stairs", "way out", "keluar", "pintu", "jendela", "tangga");
         } else if ("hazard".equals(var2)) {
            return this.mentions("danger", "dangerous", "safe", "hazard", "fire", "glass", "bahaya", "api");
         } else if ("remains".equals(var2)) {
            return this.mentions("blood", "bloody", "corpse", "corpses", "body", "bodies", "dead body", "dead bodies", "darah", "mayat");
         } else if ("generator".equals(var2)) {
            return this.mentions("generator", "power", "electricity", "listrik");
         } else if (!"bed".equals(var2) && !"couch".equals(var2) && !"seat".equals(var2)) {
            if ("water fixture".equals(var2)) {
               return this.mentions("water", "sink", "bath", "shower", "drink", "air", "wastafel", "mandi", "minum");
            } else if ("appliance".equals(var2)) {
               return this.mentions(
                  "stove",
                  "oven",
                  "barbecue",
                  "fireplace",
                  "microwave",
                  "toaster",
                  "washer",
                  "dryer",
                  "vending machine",
                  "cook",
                  "cooking",
                  "kompor",
                  "oven",
                  "masak"
               );
            } else if ("media".equals(var2)) {
               return this.mentions("radio", "television", "tv");
            } else if ("item".equals(var2)) {
               return this.mentions("item", "weapon", "gun", "food", "tool", "supply", "barang", "senjata", "makanan", "alat");
            } else if ("container".equals(var2)) {
               return this.mentions(
                  "container",
                  "containers",
                  "crate",
                  "crates",
                  "cabinet",
                  "cabinets",
                  "storage",
                  "box",
                  "boxes",
                  "drawer",
                  "drawers",
                  "filing cabinet",
                  "locker",
                  "lockers",
                  "shelf",
                  "shelves",
                  "fridge",
                  "freezer",
                  "wardrobe",
                  "wadah",
                  "peti",
                  "lemari"
               );
            } else if ("computer".equals(var2)) {
               return this.mentions("computer", "computers", "pc", "desktop", "monitor", "laptop", "terminal");
            } else if ("furniture".equals(var2)) {
               return this.mentions("desk", "table", "counter", "furniture", "chair", "chairs", "sofa", "couch");
            } else if ("structure".equals(var2)) {
               return this.mentions(
                  "wall", "walls", "stud", "studs", "framing", "frame", "fence", "fences", "gate", "gates", "railing", "barricade", "structure"
               );
            } else if ("terrain".equals(var2)) {
               return this.mentions("ground", "floor", "road", "street", "sidewalk", "pavement", "grass", "forest", "tree", "trees", "terrain", "landscape");
            } else if ("power fixture".equals(var2)) {
               return this.mentions("light", "lights", "lamp", "lamps", "switch", "outlet", "socket", "lighting", "power fixture");
            } else {
               return !"workstation".equals(var2) && !"workbench".equals(var2)
                  ? false
                  : this.mentions("workbench", "workstation", "craft", "crafting", "work table", "kerja", "buat");
            }
         } else {
            return !this.vehicleIntent() && this.mentions("bed", "sleep", "seat", "chair", "couch", "rest", "tidur", "kursi", "istirahat");
         }
      }

      private static boolean meaningful(String var0) {
         return var0 != null && var0.length() >= 3
            ? !LLMAwareness.containsAny(
               "|the|and|that|this|what|where|which|with|have|does|there|near|you|your|are|can|could|would|about|any|hey|hello|please|all|these|those|our|how|many|much|out|else|anything|something|everything|nothing|stuff|thing|things|spot|anywhere|somewhere|see|look|looking|check|nearby|around|surroundings|visible|right|now|here|front|infront|behind|ahead|over|apa|yang|dan|itu|ini|mana|kamu|anda|ada|punya|",
               "|" + var0 + "|"
            )
            : false;
      }

      private static String singular(String var0) {
         if (var0.length() > 4 && var0.endsWith("ies")) {
            return var0.substring(0, var0.length() - 3) + "y";
         } else if (var0.length() <= 4 || !var0.endsWith("ches") && !var0.endsWith("shes") && !var0.endsWith("xes") && !var0.endsWith("zes")) {
            return var0.length() > 3 && var0.endsWith("s") && !var0.endsWith("ss") ? var0.substring(0, var0.length() - 1) : var0;
         } else {
            return var0.substring(0, var0.length() - 2);
         }
      }
   }

   static final class Scene {
      final IsoNPC npc;
      final IsoPlayer speaker;
      final LLMAwareness.Query query;
      final float scanRadius;
      final String syntheticPlace;
      final boolean attentionQuery;
      final ArrayList<LLMAwareness.Located> people = new ArrayList<>();
      final ArrayList<LLMAwareness.Located> zombies = new ArrayList<>();
      final ArrayList<LLMAwareness.Located> vehicles = new ArrayList<>();
      final ArrayList<LLMAwareness.Located> exits = new ArrayList<>();
      final ArrayList<LLMAwareness.Located> hazards = new ArrayList<>();
      final ArrayList<LLMAwareness.Located> remains = new ArrayList<>();
      final ArrayList<LLMAwareness.Located> objects = new ArrayList<>();
      int bodies;
      final Set<String> seenObjects = new HashSet<>();
      boolean dark;
      boolean sawStairs;
      boolean budgetExceeded;
      int rejectedObjects;
      LLMAwareness.Located attentionTarget;
      NPCDirectOrderState.Ref attentionTile;
      String itemReference = "";
      int attentionScore = Integer.MIN_VALUE;
      float attentionDistanceSq = Float.MAX_VALUE;

      Scene(IsoNPC var1, IsoPlayer var2, LLMAwareness.Query var3, float var4) {
         this.npc = var1;
         this.speaker = var2;
         this.query = var3;
         this.scanRadius = var4;
         this.syntheticPlace = null;
         this.attentionQuery = var3.deicticIntent() || var3.lookIntent();
      }

      Scene(String var1, LLMAwareness.Query var2, float var3) {
         this.npc = null;
         this.speaker = null;
         this.query = var2;
         this.scanRadius = var3;
         this.syntheticPlace = var1;
         this.attentionQuery = var2.deicticIntent() || var2.lookIntent();
      }

      void addSquare(IsoGridSquare var1, float var2, float var3, float var4) {
         String var5 = var1.getZ() == Math.round(this.npc.getZ()) ? "" : " on floor " + var1.getZ();

         try {
            this.dark = this.dark | var1.getLightLevel(this.npc.getPlayerNum()) < 0.2F;
         } catch (Throwable var20) {
         }

         try {
            IsoDoor var6 = var1.getIsoDoor();
            if (var6 != null) {
               this.exits.add(new LLMAwareness.Located("exit", LLMAwareness.doorDescription(var6) + var5, var2, var3, var4));
            }
         } catch (Throwable var19) {
         }

         try {
            IsoWindow var24 = var1.getWindow();
            if (var24 != null) {
               this.exits.add(new LLMAwareness.Located("exit", LLMAwareness.windowDescription(var24) + var5, var2, var3, var4));
            }
         } catch (Throwable var18) {
         }

         try {
            if (var1.HasStairs()) {
               this.sawStairs = true;
               this.exits.add(new LLMAwareness.Located("exit", "stairs" + var5, var2, var3, var4));
            }
         } catch (Throwable var17) {
         }

         try {
            GlobalObjectSystem var25 = FarmingAreaScanner.farmingSystem();
            GlobalObject var7 = var25 == null ? null : var25.getObjectAt(var1);
            String var8 = var7 == null ? "" : LLMAwareness.cropLabel(var7.getModData());
            if (!var8.isEmpty()) {
               this.addObject(new LLMAwareness.Located("crop", var8 + var5, var2, var3, var4), var1);
            }
         } catch (Throwable var16) {
         }

         try {
            if (var1.getFire() != null) {
               this.hazards.add(new LLMAwareness.Located("hazard", "fire" + var5, var2, var3, var4));
            }
         } catch (Throwable var15) {
         }

         try {
            if (var1.getBrokenGlass() != null) {
               this.hazards.add(new LLMAwareness.Located("hazard", "broken glass" + var5, var2, var3, var4));
            }
         } catch (Throwable var14) {
         }

         try {
            List var26 = var1.getDeadBodys();
            if (var26 != null && !var26.isEmpty()) {
               this.bodies = this.bodies + var26.size();
               this.remains.add(new LLMAwareness.Located("remains", "dead bodies" + var5, var2, var3, var4));
            }
         } catch (Throwable var13) {
         }

         try {
            if (var1.haveBlood()) {
               this.remains.add(new LLMAwareness.Located("remains", "blood stains" + var5, var2, var3, var4));
            }
         } catch (Throwable var12) {
         }

         try {
            if (LLMAwareness.visibleDetailAt(this.npc, var1, var4)) {
               for (IsoWorldInventoryObject var29 : var1.getWorldObjects()) {
                  if (var29 != null && var29.getItem() != null) {
                     String var31 = LLMAwareness.item(var29.getItem());
                     this.addObject(new LLMAwareness.Located("item", "loose " + var31 + var5, var2, var3, var4, var31), var1);
                  }
               }
            }
         } catch (Throwable var23) {
         }

         if (LLMAwareness.visibleDetailAt(this.npc, var1, var4)) {
            for (int var28 = 0; var28 < var1.getObjects().size(); var28++) {
               try {
                  IsoObject var30 = var1.getObjects().get(var28);
                  if (var30 != null && !(var30 instanceof IsoDoor) && !(var30 instanceof IsoWindow)) {
                     int var32 = 0;

                     try {
                        for (int var9 = 0; var9 < var30.getContainerCount(); var9++) {
                           ItemContainer var10 = var30.getContainerByIndex(var9);
                           if (var10 != null && !var10.isCorpse() && var10.getCharacter() == null && var10.getVehicle() == null) {
                              String var11 = LLMAwareness.worldContainerLabel(
                                 LLMAwareness.readableObjectName(var30) + " " + LLMAwareness.clean(var30.getSpriteName()), var10.getType()
                              );
                              this.addObject(new LLMAwareness.Located("container", var11 + ", contents uninspected" + var5, var2, var3, var4), var1);
                              var32++;
                           }
                        }
                     } catch (Throwable var21) {
                     }

                     LLMAwareness.ObjectFact var33 = LLMAwareness.objectFact(var30, this.query);
                     if (var33 == null || var32 != 0 && LLMAwareness.containerFurnitureLabel(var33.label)) {
                        if (var33 == null && var32 == 0) {
                           this.rejectedObjects++;
                        }
                     } else {
                        this.addObject(new LLMAwareness.Located(var33.kind, var33.label + var5, var2, var3, var4), var1);
                     }
                  }
               } catch (Throwable var22) {
                  this.rejectedObjects++;
               }
            }
         }
      }

      private void addObject(LLMAwareness.Located var1, IsoGridSquare var2) {
         String var3 = var1.kind + "|" + var1.label + "|" + Math.round(var1.dx) + "|" + Math.round(var1.dy);
         if (this.seenObjects.add(var3)) {
            this.objects.add(var1);
         }

         this.considerAttention(var1, var2);
      }

      private void considerAttention(LLMAwareness.Located var1, IsoGridSquare var2) {
         if (this.attentionQuery && this.speaker != null && var2 != null) {
            var var3 = this.query.mentions("in front of you", "infront of you", "ahead of you", "behind you", "next to you", "beside you")
               ? this.npc
               : this.speaker;
            float var4 = var2.getX() + 0.5F;
            float var5 = var2.getY() + 0.5F;
            float var6 = var4 - var3.getX();
            float var7 = var5 - var3.getY();
            float var8 = var6 * var6 + var7 * var7;
            if (!(var8 > Math.max(36.0F, this.scanRadius * this.scanRadius))
               && (!"terrain".equals(var1.kind) || this.query.intentFor("terrain") || this.query.matchesText(var1.label))
               && (!this.query.hasSpecificWorldIntent() || this.query.intentFor(var1.kind) || this.query.matchesText(var1.label))) {
               try {
                  label105: {
                     float var9 = var3.getDotWithForwardDirection(var4, var5);
                     if (this.query.mentions("behind you", "behind us", "behind me", "what s behind", "whats behind")
                        ? !(var9 > -0.55F)
                        : (this.query.mentions("next to you", "next to us", "beside you", "beside us") ? !(Math.abs(var9) > 0.55F) : !(var9 < 0.55F))) {
                        TestResults var10 = LosUtil.lineClear(
                           var3.getCell(), (int)var3.getX(), (int)var3.getY(), (int)var3.getZ(), var2.getX(), var2.getY(), var2.getZ(), false
                        );
                        if (var10 != TestResults.Blocked && var10 != TestResults.ClearThroughClosedDoor) {
                           break label105;
                        }

                        return;
                     }

                     return;
                  }
               } catch (Throwable var11) {
                  return;
               }

               int var12 = this.query.score(var1.label, var1.kind)
                  + (!"zombie".equals(var1.kind) && !"person".equals(var1.kind) && !"vehicle".equals(var1.kind) ? 0 : 1);
               if (var12 > this.attentionScore || var12 == this.attentionScore && var8 < this.attentionDistanceSq) {
                  this.attentionTarget = var1;
                  this.attentionTile = new NPCDirectOrderState.Ref(var2.getX(), var2.getY(), var2.getZ(), var1.label);
                  this.attentionScore = var12;
                  this.attentionDistanceSq = var8;
               }
            }
         }
      }

      String render(LLMAwareness.Query var1) {
         IdentityHashMap<Located, Integer> var2 = new IdentityHashMap();

         for (LLMAwareness.Located var4 : this.allLocated()) {
            var2.put(var4, var4.relevance(var1));
         }

         Comparator var12 = Comparator.comparingInt(var2::get).reversed().thenComparingDouble(var0 -> ((LLMAwareness.Located)var0).distanceSq);
         this.people.sort(var12);
         this.zombies.sort(var12);
         this.vehicles.sort(var12);
         this.exits.sort(var12);
         this.hazards.sort(var12);
         this.objects.sort(var12);
         StringBuilder var13 = new StringBuilder();
         var13.append("CURRENT_AREA = ").append(this.syntheticPlace == null ? LLMAwareness.currentPlace(this.npc) : this.syntheticPlace).append('\n');
         var13.append("WORLD.SCAN_RADIUS = ").append(Math.round(this.scanRadius)).append(" tiles; nearby 8 tiles are 360-degree line-of-sight aware\n");
         var13.append("WORLD.LIGHT = ").append(this.dark ? "some nearby areas are dark" : "adequately lit").append('\n');
         ArrayList<LLMAwareness.Located> var5 = new ArrayList();
         var5.addAll(this.people);
         var5.addAll(this.zombies);
         var5.addAll(this.vehicles);
         var5.addAll(this.exits);
         var5.addAll(this.hazards);
         var5.addAll(this.objects);
         if (var1.intentFor("remains")) {
            var5.addAll(this.remains);
         }

         boolean var6 = var1.hasSpecificWorldIntent();
         var5.removeIf(var3 -> var6 ? !var1.intentFor(var3.kind) && !var1.matchesText(var3.label) : (Integer)var2.get(var3) <= 0);
         if (var6 && var5.stream().anyMatch(var1x -> var1.matchesText(var1x.label))) {
            var5.removeIf(var1x -> !var1.matchesText(var1x.label));
         }

         var5.sort(Comparator.<LLMAwareness.Located>comparingInt(var1x -> var1x == this.attentionTarget ? 0 : 1).thenComparing(var12));

         for (LLMAwareness.Located var8 : var5) {
            if ("item".equals(var8.kind) && !var8.reference.isEmpty()) {
               this.itemReference = var8.reference;
               break;
            }
         }

         if (!var1.hasWorldIntent()) {
            ArrayList var15 = new ArrayList();
            var15.addAll(this.zombies);
            var15.addAll(this.hazards);
            var15.addAll(this.people);
            var15.addAll(this.vehicles);
            var15.addAll(this.exits);
            var15.addAll(this.objects);
            var15.sort(var12);
            appendLocated(var13, "WORLD.IMMEDIATE", var15, 6, "nothing notable visible within 3 tiles");
            this.appendRemains(var13);
            if (var1.order && var1.deicticIntent()) {
               var13.append("SPEAKER_ATTENTION_TARGET = ")
                  .append(this.attentionTarget != null ? this.attentionTarget.render() : "none confidently identified")
                  .append('\n');
            }

            return var13.toString();
         } else {
            boolean var14 = this.budgetExceeded && !Arrays.asList("zombie", "vehicle", "person").contains(var1.target());
            var13.append("WORLD.STRICT = true; mention only observed facts below; ")
               .append(var14 ? "unseen tile-bound objects are uncertain\n" : "not seen does not prove absent beyond this view\n")
               .append("QUERY_TARGET = ")
               .append(var1.target())
               .append('\n');
            if (this.budgetExceeded) {
               var13.append("WORLD.SCAN_TRUNCATED = true; some tiles within the scan radius remain unchecked; ")
                  .append("missing tile-bound objects may be unscanned rather than absent\n");
            }

            var13.append("SPEAKER_ATTENTION_TARGET = ")
               .append(this.attentionTarget != null ? this.attentionTarget.render() : "none confidently identified")
               .append('\n');
            var13.append("EXACT_ANSWER = ")
               .append(
                  var5.isEmpty() && var14
                     ? "I don't see " + absent(var1) + " in the scanned area, but I haven't checked every nearby tile."
                     : (var1.intentFor("remains") && !this.remains.isEmpty() ? this.remainsAnswer(var5) : exactAnswer(var1, var5))
               )
               .append('\n');
            var13.append("WORLD.CONTAINER_CONTENTS = unknown; containers were not inspected\n")
               .append("WORLD.LOCK_STATES = unknown unless a lock state is explicitly written above\n");
            appendLocated(var13, "VISIBLE_MATCH", var5, 6, "none visible in the perceived area");
            ArrayList var16 = matching(this.objects, "container");
            appendLocated(var13, "CONTAINERS", var16, 5, "none visible");
            ArrayList var9 = new ArrayList();
            var9.addAll(this.zombies);
            var9.addAll(this.hazards);

            for (LLMAwareness.Located var11 : this.people) {
               if (var11.label.contains("HOSTILE")) {
                  var9.add(var11);
               }
            }

            var9.sort(var12);
            appendLocated(var13, "THREATS", var9, 5, "none visible");
            appendLocated(var13, "EXITS", this.exits, 5, "none visible");
            this.appendRemains(var13);
            return spokenSceneFacts(var13.toString(), var1);
         }
      }

      static String spokenSceneFacts(String var0, LLMAwareness.Query var1) {
         boolean var2 = var1.mentions("where", "direction", "distance", "how far", "which way", "how close");
         boolean var3 = var1.mentions("how many", "count", "number", "exactly");
         if (!var3) {
            var0 = var0.replaceAll(" \\(\\d+ visible\\), nearest", "").replaceAll("\\b\\d+ dead bod(?:y|ies)\\b", "dead bodies");
         }

         if (!var2) {
            var0 = var0.replaceAll("(?:, nearest)? about \\d+ tiles (?:northeast|northwest|southeast|southwest|north|south|east|west)", " nearby");
         }

         return var0;
      }

      String debugSummary(LLMAwareness.Query var1, long var2) {
         int var4 = this.people.size() + this.zombies.size() + this.vehicles.size() + this.exits.size() + this.hazards.size() + this.objects.size();
         int var5 = 0;

         for (LLMAwareness.Located var7 : this.allLocated()) {
            if (var1.intentFor(var7.kind) || var1.matchesText(var7.label)) {
               var5++;
            }
         }

         return "query='"
            + LLMAwareness.clipped(var1.normalized.trim(), 180)
            + "' target='"
            + var1.target()
            + "' radius="
            + Math.round(this.scanRadius)
            + " recognized="
            + var4
            + " matches="
            + var5
            + " rejected="
            + this.rejectedObjects
            + " scan="
            + var2
            + "us";
      }

      private String remainsAnswer(List<LLMAwareness.Located> var1) {
         ArrayList<Located> var2 = new ArrayList(var1);
         var2.removeIf(var0 -> "remains".equals(var0.kind));
         return "I can see " + this.remainsSummary() + (var2.isEmpty() ? "" : "; " + locatedSummary(var2, 3)) + ".";
      }

      private void appendRemains(StringBuilder var1) {
         if (!this.remains.isEmpty()) {
            var1.append("WORLD.REMAINS = ").append(this.remainsSummary()).append("; age unknown\n");
         }
      }

      private String remainsSummary() {
         LLMAwareness.Located var1 = this.remains.get(0);
         boolean var2 = false;

         for (LLMAwareness.Located var4 : this.remains) {
            if (var4.distanceSq < var1.distanceSq) {
               var1 = var4;
            }

            var2 |= var4.label.startsWith("blood");
         }

         return (this.bodies > 0 ? this.bodies + (this.bodies == 1 ? " dead body" : " dead bodies") : "")
            + (this.bodies > 0 && var2 ? " and " : "")
            + (var2 ? "blood stains" : "")
            + ", nearest about "
            + Math.max(1L, Math.round(Math.sqrt(var1.distanceSq)))
            + " tiles "
            + LLMAwareness.direction(var1.dx, var1.dy);
      }

      private ArrayList<LLMAwareness.Located> allLocated() {
         ArrayList var1 = new ArrayList();
         var1.addAll(this.people);
         var1.addAll(this.zombies);
         var1.addAll(this.vehicles);
         var1.addAll(this.exits);
         var1.addAll(this.hazards);
         var1.addAll(this.remains);
         var1.addAll(this.objects);
         return var1;
      }

      private static ArrayList<LLMAwareness.Located> matching(List<LLMAwareness.Located> var0, String var1) {
         ArrayList var2 = new ArrayList();

         for (LLMAwareness.Located var4 : var0) {
            if (var1.equals(var4.kind)) {
               var2.add(var4);
            }
         }

         return var2;
      }

      private static String absent(LLMAwareness.Query var0) {
         String var1 = var0.target();
         return "surroundings".equals(var1) ? "anything notable" : "any " + var1;
      }

      private static String exactAnswer(LLMAwareness.Query var0, List<LLMAwareness.Located> var1) {
         return var1.isEmpty() ? "I don't see " + absent(var0) + " nearby." : "I can see " + locatedSummary(var1, 4) + ".";
      }

      private static void appendLocated(StringBuilder var0, String var1, List<LLMAwareness.Located> var2, int var3, String var4) {
         var0.append(var1).append(" = ");
         if (var2.isEmpty()) {
            var0.append(var4);
         } else {
            var0.append(locatedSummary(var2, var3));
         }

         var0.append('\n');
      }

      private static String locatedSummary(List<LLMAwareness.Located> var0, int var1) {
         LinkedHashMap<Object, LocatedGroup> var2 = new LinkedHashMap();

         for (LLMAwareness.Located var4 : var0) {
            LLMAwareness.LocatedGroup var5 = (LLMAwareness.LocatedGroup)var2.get(var4.label);
            if (var5 == null) {
               var2.put(var4.label, new LLMAwareness.LocatedGroup(var4));
            } else {
               var5.add(var4);
            }
         }

         StringBuilder var7 = new StringBuilder();
         int var8 = 0;

         for (LLMAwareness.LocatedGroup var6 : var2.values()) {
            if (var8++ >= var1) {
               break;
            }

            if (var7.length() > 0) {
               var7.append("; ");
            }

            var7.append(var6.render());
         }

         if (var2.size() > var1) {
            var7.append("; plus ").append(var2.size() - var1).append(" other visible types");
         }

         return var7.toString();
      }
   }

   static final class Snapshot {
      final String prompt;
      final LLMAwareness.Fingerprint fingerprint;
      final String effectiveQuery;
      final String debugSummary;
      final String sceneFacts;
      final NPCDirectOrderState.Ref attentionTile;
      final String itemReference;

      Snapshot(String var1, LLMAwareness.Fingerprint var2) {
         this(var1, var2, "", "", "");
      }

      Snapshot(String var1, LLMAwareness.Fingerprint var2, String var3, String var4, String var5) {
         this(var1, var2, var3, var4, var5, null, "");
      }

      Snapshot(String var1, LLMAwareness.Fingerprint var2, String var3, String var4, String var5, NPCDirectOrderState.Ref var6) {
         this(var1, var2, var3, var4, var5, var6, "");
      }

      Snapshot(String var1, LLMAwareness.Fingerprint var2, String var3, String var4, String var5, NPCDirectOrderState.Ref var6, String var7) {
         this.prompt = var1;
         this.fingerprint = var2;
         this.effectiveQuery = var3;
         this.debugSummary = var4;
         this.sceneFacts = var5;
         this.attentionTile = var6;
         this.itemReference = var7;
      }
   }

   private static final class WorkingFact {
      final String key;
      final String detail;
      final long observedAt;

      WorkingFact(String var1, String var2, long var3) {
         this.key = var1;
         this.detail = var2;
         this.observedAt = var3;
      }
   }
}
