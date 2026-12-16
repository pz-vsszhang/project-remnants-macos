package npcfw.conversation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONParserConfiguration;
import org.json.JSONTokener;

public final class LLMActionProposal {
   private static final String[] WORD_FIELDS = new String[]{"mode", "actor", "target", "item", "source", "destination", "location"};
   private static final String[] MODE_VALUES = new String[]{
      "",
      "food",
      "medical",
      "combat",
      "crafting",
      "clothing",
      "books",
      "aggressive",
      "defensive",
      "passive",
      "mixed",
      "melee",
      "ranged",
      "on",
      "off",
      "none",
      "cook",
      "hauler",
      "lumberjack",
      "farmer",
      "guard",
      "post",
      "patrol",
      "firearm",
      "crop",
      "seed_wait",
      "seed_now",
      "target",
      "saw_logs",
      "keep_logs",
      "target_logs",
      "target_planks",
      "drop",
      "roles",
      "allow_taking",
      "protect",
      "passenger",
      "driver",
      "slow",
      "normal",
      "fast",
      "medium",
      "equip",
      "eat",
      "drink",
      "medicine",
      "all",
      "body_part",
      "wash_self",
      "wash_clothes",
      "wring_clothes",
      "fill_water",
      "remove_corpses",
      "secure",
      "ammo",
      "battery",
      "inspect",
      "order",
      "self",
      "health",
      "loadout",
      "stock",
      "safehouse",
      "item",
      "stow",
      "swap",
      "unequip"
   };
   private static final String[] ORDER_VERBS = new String[]{
      "stop looting",
      "take a break",
      "stand up",
      "fall back",
      "pick up",
      "get up",
      "enter vehicle",
      "get inside",
      "get into",
      "get in",
      "exit vehicle",
      "get out",
      "follow vehicle",
      "stop driving",
      "hop off",
      "hop out",
      "climb out",
      "step out",
      "get off",
      "leave vehicle",
      "bail out",
      "check status",
      "fetch",
      "retrieve",
      "bring",
      "get",
      "grab",
      "give",
      "deliver",
      "store",
      "transfer",
      "inspect",
      "come",
      "go",
      "move",
      "wait",
      "stay",
      "follow",
      "lead",
      "regroup",
      "retreat",
      "scout",
      "loot",
      "reload",
      "rest",
      "set",
      "change",
      "hold",
      "guard",
      "engage",
      "attack",
      "kill",
      "unalive",
      "disengage",
      "assign",
      "cook",
      "farm",
      "chop",
      "put",
      "take",
      "drop",
      "drive",
      "cancel",
      "report",
      "status",
      "gear up",
      "equip",
      "unequip",
      "remove",
      "wear",
      "eat",
      "drink",
      "take medicine",
      "use medicine",
      "patch",
      "treat",
      "heal",
      "bandage",
      "read",
      "wash",
      "wring",
      "fill",
      "secure",
      "maintain",
      "check gear",
      "sleep",
      "see what's inside",
      "see what is inside",
      "look inside",
      "check inside",
      "let everyone take",
      "allow everyone to take",
      "permit everyone to take",
      "walk",
      "escort",
      "guide",
      "show me",
      "take me",
      "hand",
      "hand over",
      "pass me",
      "pass",
      "hop in",
      "hop out",
      "climb in",
      "get behind",
      "duck",
      "hurry",
      "hustle",
      "sweep",
      "search",
      "comb",
      "sit tight",
      "hang back",
      "back off",
      "pull back",
      "bail",
      "jump out",
      "keep watch",
      "watch the door",
      "stand guard",
      "form up",
      "on me",
      "with me",
      "after them",
      "after it",
      "neutralize",
      "eliminate",
      "finish",
      "put down",
      "take out",
      "take down",
      "sort out",
      "clean up",
      "break off",
      "check",
      "fight",
      "have a",
      "look after",
      "start",
      "turn",
      "haul",
      "gather",
      "bring back",
      "load",
      "load up",
      "stow",
      "pack",
      "unpack",
      "swap",
      "switch",
      "wield",
      "focus",
      "aim",
      "fire",
      "shoot",
      "hit",
      "charge",
      "flank",
      "cover",
      "suppress",
      "hold fire",
      "open fire",
      "stop",
      "park",
      "brake",
      "speed up",
      "slow down",
      "reverse",
      "pull over",
      "you go",
      "you lead",
      "you take",
      "you handle",
      "you stay",
      "you wait",
      "scavenge",
      "recon",
      "reconnoiter",
      "travel",
      "goto",
      "march",
      "halt",
      "flee",
      "evacuate",
      "wield",
      "stow",
      "haul",
      "neutralize",
      "eliminate",
      "disembark",
      "exit",
      "leave",
      "board",
      "embark",
      "regroup",
      "rendezvous",
      "assemble",
      "resupply",
      "replenish",
      "restock",
      "refill",
      "find",
      "look for",
      "craft",
      "assemble",
      "produce",
      "make",
      "head over",
      "head to",
      "head back",
      "head out",
      "head home",
      "head inside",
      "head outside",
      "head upstairs",
      "head downstairs",
      "be our",
      "become our",
      "work as",
      "plant",
      "saw the logs",
      "saw logs",
      "saw up",
      "guns only",
      "firearms only",
      "ranged weapons only",
      "melee weapons only",
      "pick it",
      "pick that",
      "pick this",
      "pick them",
      "pick those",
      "pick these",
      "clear the corpses",
      "clear the bodies",
      "clear corpses",
      "clear bodies",
      "you drive",
      "floor it",
      "step on it",
      "gun it",
      "ease off",
      "ease up",
      "quit",
      "call off",
      "snag",
      "shelve",
      "look through",
      "tell me your status",
      "remain",
      "watch the",
      "watch my",
      "watch our",
      "keep an eye on",
      "look in",
      "look within",
      "peer inside",
      "peer into",
      "peek inside",
      "peek in",
      "have something",
      "sign on",
      "assume",
      "accelerate",
      "prepare",
      "tend to",
      "launder",
      "don't let",
      "dont let",
      "let everybody",
      "let anybody",
      "let anyone",
      "keep to",
      "lift",
      "remove",
      "stash",
      "ride",
      "head for",
      "pull the",
      "sort that",
      "sort it",
      "sort this",
      "handle",
      "deal with",
      "take care of",
      "return",
      "revoke",
      "top off",
      "top up",
      "tail",
      "trail",
      "shift",
      "send",
      "wrap",
      "tend",
      "join",
      "enable",
      "disable",
      "cqb",
      "arm yourself",
      "look around",
      "have some",
      "climb into",
      "slow it",
      "speed it",
      "keep it to",
      "use",
      "do a recon",
      "do recon",
      "mark this",
      "mark that",
      "mark the",
      "no one can take",
      "nobody can take",
      "noone can take",
      "everyone can take",
      "everybody can take",
      "anyone can take",
      "keep everyone",
      "keep everybody",
      "let everyone",
      "stick to",
      "stick behind",
      "stick with me",
      "rally",
      "rise",
      "cease",
      "pause",
      "pull in",
      "back away",
      "melee only",
      "ranged only",
      "keep lookout",
      "keep a lookout",
      "watch this",
      "watch that",
      "pick the",
      "pick a",
      "pick my",
      "keep a defensive",
      "keep an aggressive",
      "keep a passive",
      "count your",
      "count the",
      "count how",
      "tuck",
      "resume",
      "begin",
      "scour",
      "look this place over",
      "look over",
      "work the fields",
      "work the farm",
      "back to farming",
      "back to work"
   };
   private static final Map<String, String> SHORT_TYPOS = new HashMap<>();
   private static final Set<String> NEAR_VERB_WORDS;
   private static final Set<String> FIELDS;
   private static final Pattern FENCE_BLOCK;
   public final LLMActionProposal.Type type;
   public final String mode;
   public final String actor;
   public final String target;
   public final String item;
   public final String source;
   public final String destination;
   public final String location;
   public final int quantity;
   public final boolean all;
   public final List<LLMActionProposal.Delivery> deliveries;
   private static final Pattern NOT_AN_ITEM;
   private static final String NOT_A_PLACE = "^(?:sleep|slep|slepe|bed|fa+s*t*e*r|fast+er|slow\\w*|normal\\w*|quick\\w*|careful\\w*)$";
   private static volatile String lastFastOrderFailure;
   private static final String[][] CONSUME_MODE_WORDS;
   private static final String[][] LOOT_FILTER_WORDS;
   public static final String PROMPT = "\nACTION CONTRACT: Return exactly one JSON object with dialogue, relationship (UPDATE or SKIP), and action. The entire response must start with { and end with }; output no markdown or commentary. Dialogue is SELF's natural in-world speech and never mentions AI, prompts, schemas, context, or games. type MUST be copied exactly from this closed list; never invent, translate, or abbreviate a type name: NONE, FETCH, GIVE, STORE, TRANSFER, PICKUP, INSPECT, MOVE, WAIT, FOLLOW, LEAD, REGROUP, RETREAT, SCOUT, LOOT, STOP_LOOT, RELOAD, BREAK, GET_UP, STANCE, ROE, CQB, GUARD, ENGAGE, DISENGAGE, JOB, COOK, CRAFT, GUARD_CONFIG, FARM, LUMBER, STORAGE, LOADOUT, CONSUME, READ, TREAT, CHORE, MAINTAIN, SLEEP, RESUPPLY, ENTER_VEHICLE, EXIT_VEHICLE, DRIVE, FOLLOW_VEHICLE, STOP_DRIVING, SPEED, CANCEL, STATUS. If the closest listed type still does not fit the request, use NONE; never substitute a similar word of your own. Only a direct request in the latest player message authorizes an action; questions about possibilities, quotes, stories, and old dialogue use NONE. If a direct request still lacks its required item, target, or destination after using immediate history and current facts, use NONE and ask for that missing detail. A request for unrelated multiple actions uses NONE and asks the speaker to split it. Searching for and delivering one named item, stowing outgoing equipment and equipping its replacement, and crafting then storing the outputs are each one supported workflow. Action fields: type, mode, actor, target, item, source, destination, location, quantity, all, deliveries. All fields are mandatory. Unused words are empty strings, deliveries is [], quantity defaults to 1, and all to false. Preserve requested names; when current facts provide the exact matching item, vehicle, or actor display name, use that verified name. Never invent coordinates, IDs, code, or keys. actor empty/you = SELF; PLAYER and SPEAKER are reserved context labels, never faction-member names, and must not be used as actor. Explicitly named faction member = that actor. For PICKUP, empty target means SELF keeps the item; otherwise target empty/me = SPEAKER. Use me, never PLAYER or SPEAKER. Storage sources and destinations may name a whole assigned UI category: food, tools, materials or mats, farming, armory, gear or equipment, home or household, outdoors, leisure or reading, and other. A category means all assigned containers in it, not one container. Keep the speaker's category wording in source or destination. FETCH item/source/target brings items from assigned storage or a named faction member/player inventory; a statement such as I need a bandage is FETCH when it names a portable item available in current facts, never NONE. GIVE item/target gives carried items; STORE item/source/destination stores carried or character-sourced items, while destination ground means physically drop carried items on the floor; TRANSFER item/source/destination moves between assigned storages; PICKUP item/source/target retrieves a visible ground item and keeps it unless the player explicitly names a recipient. Picking up then storing is STORE with source ground and the named storage destination. INSPECT source checks a visible container. MOVE/LEAD/SCOUT/DRIVE require location. WAIT/GUARD/RETREAT/DISENGAGE allow location. FOLLOW/REGROUP/FOLLOW_VEHICLE allow target. LOOT category mode food|medical|combat|crafting|clothing|books uses no item, target, or location; search-and-report is category LOOT. LOOT mode item searches for item (the named desired item), stops at quantity unless all=true, and delivers it to target (empty means SPEAKER); location optionally names this house, this building, or that house. Keep a named-item search in mode item even when the name contains a category word such as medical, tools, books, or logs. STOP_LOOT, RELOAD, BREAK, GET_UP use no extra words. STANCE mode aggressive|defensive|passive. ROE mode mixed|melee|ranged. CQB mode on|off. ENGAGE target names one visible hostile. JOB mode none|cook|hauler|lumberjack|farmer|guard. COOK item is a recipe name and quantity is total servings. Use target for one recipient or deliveries [{target,quantity}] for up to four recipients and twenty total servings. CRAFT item names a verified recipe or its output; quantity is the desired number of output items, never recipe executions. source optionally names input storage; destination names output storage, with empty meaning suitable assigned storage. CRAFT has empty mode and target and all=false. The engine verifies recipes, ingredients, tools, and actual output counts. LOADOUT/equip item names immediate equipment and may name source storage. LOADOUT/stow item is carried outgoing equipment and destination is its storage. LOADOUT/unequip removes the named worn or held item and keeps it in the NPC inventory; it has no source, target or destination. LOADOUT/swap item is incoming equipment, target is outgoing carried equipment (not a person), destination is outgoing storage, and source optionally names incoming storage. CONSUME mode eat|drink|medicine. READ item names one readable book and may name assigned source storage; it means fetch, read, and return that exact book. TREAT target names the patient, never health or a body part; mode all or body_part (location names the part). CHORE mode wash_self|wash_clothes|wring_clothes|fill_water|remove_corpses|secure. MAINTAIN mode ammo|battery|inspect|all. SLEEP has no extra words. RESUPPLY item names the magazine to load or its compatible weapon, source optionally names the storage to take magazines and ammunition from, target optionally names who to hand the filled magazines to; it means take or use magazines, fill them from matching stored ammunition, and hand them over when target is set. GUARD_CONFIG mode post (location), patrol (existing route), firearm (item, quantity magazines). FARM location names an existing farm (farm 1 etc); mode on|off|crop (item crop name)|seed_wait|seed_now|target (quantity). LUMBER mode on|off|saw_logs|keep_logs|target_logs|target_planks (quantity)|drop (location). STORAGE source names a visible container; mode roles (item comma-separated role names)|allow_taking|protect. ENTER_VEHICLE target names a visible vehicle or its party occupant, mode passenger|driver; explicit driver wording always uses driver, otherwise use passenger. EXIT_VEHICLE, STOP_DRIVING have no extra words. SPEED mode slow|normal|fast|medium. CANCEL refers to the current order. STATUS mode order|self|health|loadout|stock|safehouse. NONE has all words empty. Examples: follow me = FOLLOW with target me; patch me up = TREAT with mode all and target me; get in as driver = ENTER_VEHICLE with mode driver; drive us to Muldraugh = DRIVE with location Muldraugh; grab a sausage from the fridge = FETCH with item sausage, source fridge, target me. Search this house for one saw and bring it back = LOOT mode item, item saw, quantity 1, target me, location this house. Put your M16 back in the armory and equip the axe = LOADOUT mode swap, item axe, target M16, destination armory. Craft four ripped sheets and store the results = CRAFT item ripped sheets, quantity 4, empty source and destination. Preserve any other requested item name and quantity the same way. CHOOSE THE SPECIFIC TYPE, NEVER A GENERIC ONE. Stopping an activity is that activity's own stop type, not WAIT: stop/park the car or pull over = STOP_DRIVING (never WAIT or DRIVE); stop looting or that is enough searching = STOP_LOOT (never MOVE or WAIT); stop farming or leave the crops = FARM with mode off (never WAIT); stop cutting wood = LUMBER with mode off (never WAIT); hold fire or go defensive = STANCE (never WAIT). Taking someone somewhere is LEAD, not MOVE: take me to X, show me the way to X, you go first, or guide me = LEAD with location X (never MOVE). Fleeing danger = RETREAT (never MOVE). Getting into a vehicle, including hop in and take the wheel = ENTER_VEHICLE with mode driver (never DRIVE; DRIVE only when a destination is named). Getting off the ground = GET_UP (never MOVE). Rejoining the group = REGROUP (never FOLLOW or NONE). Equipping or wielding gear = LOADOUT with mode equip (never FETCH). Picking a visible item off the floor = PICKUP (never FETCH). Handing the speaker something SELF carries = GIVE with target me (never FETCH or STORE). Moving items between two storages = TRANSFER with item, source, destination (never MOVE). Turning close-quarters mode on or off = CQB (never ENGAGE). Assigning a guard post or patrol = GUARD_CONFIG (never GUARD or MOVE). Eating, drinking, or taking medicine = CONSUME with the matching mode (never GIVE or NONE). A resting order such as take a break = BREAK; a report request = STATUS; calling off the current order = CANCEL. Never answer NONE for these. The engine must accept before an action starts. Dialogue must never claim any requested action completed. Use all=true only for an explicit all/every request or these/those visible items without an exact number.\n";

   private LLMActionProposal(JSONObject var1) {
      require(var1.keySet().equals(FIELDS), "Unexpected action fields");
      this.type = LLMActionProposal.Type.valueOf(normalizeType(string(var1, "type", 32)));
      this.actor = string(var1, "actor", 160);
      this.target = string(var1, "target", 160);
      this.item = string(var1, "item", 160);
      this.source = string(var1, "source", 160);
      this.destination = string(var1, "destination", 160);
      this.location = string(var1, "location", 160);
      String var2 = string(var1, "mode", 160).toLowerCase(Locale.ROOT);
      this.mode = this.type == LLMActionProposal.Type.TREAT && var2.equals("body_part") && this.location.isEmpty() ? "all" : var2;
      Object var3 = var1.get("quantity");
      require(var3 instanceof Integer || var3 instanceof Long, "Quantity must be an integer");
      long var4 = ((Number)var3).longValue();
      require(var4 >= 0L && var4 <= 10000L, "Invalid quantity");
      require(!this.isLogistics() || var4 <= 1000L, "At most one thousand items are allowed");
      this.quantity = this.type == LLMActionProposal.Type.COOK ? (int)Math.min(20L, var4) : (int)var4;
      require(var1.get("all") instanceof Boolean, "All must be a boolean");
      this.all = var1.getBoolean("all");
      Object var6 = var1.get("deliveries");
      require(var6 instanceof JSONArray, "Deliveries must be an array");
      ArrayList var7 = new ArrayList();
      JSONArray var8 = (JSONArray)var6;
      require(var8.length() <= 4, "At most four cooking recipients are allowed");
      int var9 = 0;

      for (int var10 = 0; var10 < var8.length(); var10++) {
         Object var11 = var8.get(var10);
         require(var11 instanceof JSONObject, "Invalid cooking delivery");
         LLMActionProposal.Delivery var12 = new LLMActionProposal.Delivery((JSONObject)var11);
         var9 += var12.quantity;
         require(var9 <= 20, "At most twenty servings are allowed");
         var7.add(var12);
      }

      this.deliveries = Collections.unmodifiableList(var7);
      this.validate();
   }

   public boolean isLogistics() {
      return this.type == LLMActionProposal.Type.FETCH
         || this.type == LLMActionProposal.Type.GIVE
         || this.type == LLMActionProposal.Type.STORE
         || this.type == LLMActionProposal.Type.TRANSFER
         || this.type == LLMActionProposal.Type.PICKUP;
   }

   private static boolean bulkAllowed(LLMActionProposal.Type var0, String var1) {
      return var0 == LLMActionProposal.Type.FETCH
         || var0 == LLMActionProposal.Type.GIVE
         || var0 == LLMActionProposal.Type.STORE
         || var0 == LLMActionProposal.Type.TRANSFER
         || var0 == LLMActionProposal.Type.PICKUP
         || var0 == LLMActionProposal.Type.RESUPPLY
         || var0 == LLMActionProposal.Type.LOOT && "item".equals(var1);
   }

   public boolean needsConfirmation() {
      if (this.type == LLMActionProposal.Type.STORE && this.all && NPCDirectOrderController.groundDestination(this.destination)) {
         String var1 = NPCDirectOrderController.itemCategory(this.item);
         return Arrays.asList("WEAPONS", "WEAPONS_FIREARMS", "AMMO", "AMMO_MAGAZINES", "GEAR_BAGS", "CLOTHING").contains(var1);
      } else {
         return false;
      }
   }

   private void validate() {
      String var1 = "actor";
      String var2 = "";
      switch (this.type) {
         case NONE:
            var1 = "";
            break;
         case FETCH:
            var1 = var1 + " item source target";
            require(!this.item.isEmpty(), "Name an item");
            break;
         case GIVE:
            var1 = var1 + " item target";
            require(!this.item.isEmpty(), "Name an item");
            break;
         case STORE:
            var1 = var1 + " item source destination";
            require(!this.item.isEmpty(), "Name an item");
            break;
         case TRANSFER:
            var1 = var1 + " item source destination";
            require(!this.item.isEmpty() && !this.source.isEmpty() && !this.destination.isEmpty(), "Name item and both storages");
            break;
         case PICKUP:
            var1 = var1 + " item source target";
            require(!this.item.isEmpty(), "Name a visible item");
            break;
         case INSPECT:
            var1 = var1 + " source";
            require(!this.source.isEmpty(), "Put the visible container in source");
            break;
         case MOVE:
         case LEAD:
         case SCOUT:
         case DRIVE:
            var1 = var1 + " location";
            require(!this.location.isEmpty(), "Name a destination");
            break;
         case WAIT:
         case RETREAT:
         case GUARD:
         case DISENGAGE:
            var1 = var1 + " location";
            break;
         case FOLLOW:
         case REGROUP:
         case FOLLOW_VEHICLE:
            var1 = var1 + " target";
            break;
         case LOOT:
            var2 = "food medical combat crafting clothing books item";
            if (this.mode.equals("item")) {
               var1 = var1 + " item target location";
               require(!this.item.isEmpty(), "Name the item to search for");
            }
         case STOP_LOOT:
         case RELOAD:
         case BREAK:
         case GET_UP:
         case SLEEP:
         case EXIT_VEHICLE:
         case STOP_DRIVING:
         case CANCEL:
         default:
            break;
         case STANCE:
            var2 = "aggressive defensive passive";
            break;
         case ROE:
            var2 = "mixed melee ranged";
            break;
         case CQB:
            var2 = "on off";
            break;
         case ENGAGE:
            var1 = var1 + " target";
            require(!this.target.isEmpty(), "Put the visible hostile in target");
            break;
         case JOB:
            var2 = "none cook hauler lumberjack farmer guard";
            var1 = var1 + " target item location";
            break;
         case COOK:
            var1 = var1 + " item target";
            require(!this.item.isEmpty(), "Name a recipe");
            break;
         case CRAFT:
            var1 = var1 + " item source destination";
            require(!this.item.isEmpty(), "Name a verified recipe or output item");
            break;
         case GUARD_CONFIG:
            var2 = "post patrol firearm";
            if (this.mode.equals("post")) {
               var1 = var1 + " location";
               require(!this.location.isEmpty(), "Name a post");
            }

            if (this.mode.equals("firearm")) {
               var1 = var1 + " item";
               require(!this.item.isEmpty(), "Name a firearm");
            }
            break;
         case FARM:
            var2 = "on off crop seed_wait seed_now target";
            var1 = var1 + " location item";
            if (this.mode.equals("crop")) {
               require(!this.item.isEmpty(), "Name a crop");
            }
            break;
         case LUMBER:
            var2 = "on off saw_logs keep_logs target_logs target_planks drop";
            var1 = var1 + " location";
            if (this.mode.equals("drop")) {
               require(!this.location.isEmpty(), "Name a drop point");
            }
            break;
         case STORAGE:
            var2 = "roles allow_taking protect";
            var1 = var1 + " source";
            require(!this.source.isEmpty(), "Put the visible container in source");
            if (this.mode.equals("roles")) {
               var1 = var1 + " item";
               require(!this.item.isEmpty(), "Put the storage roles in item");
            }
            break;
         case LOADOUT:
            var2 = "equip stow swap unequip";
            var1 = var1 + " item";
            require(!this.item.isEmpty(), "Name the requested equipment");
            if (this.mode.equals("equip") || this.mode.equals("swap")) {
               var1 = var1 + " source";
            }

            if (this.mode.equals("stow") || this.mode.equals("swap")) {
               var1 = var1 + " destination";
               require(!this.destination.isEmpty(), "Name the outgoing equipment storage");
            }

            if (this.mode.equals("swap")) {
               var1 = var1 + " target";
               require(!this.target.isEmpty(), "Name the outgoing equipment");
            }
            break;
         case CONSUME:
            var2 = "eat drink medicine";
            var1 = var1 + " item source";
            break;
         case READ:
            var1 = var1 + " item source";
            require(!this.item.isEmpty(), "Name a book");
            break;
         case TREAT:
            var2 = "all body_part";
            var1 = var1 + " target location";
            break;
         case CHORE:
            var2 = "wash_self wash_clothes wring_clothes fill_water remove_corpses secure";
            var1 = var1 + " item location";
            break;
         case MAINTAIN:
            var2 = "ammo battery inspect all";
            var1 = var1 + " item";
            break;
         case RESUPPLY:
            var1 = var1 + " item source target";
            break;
         case ENTER_VEHICLE:
            var1 = var1 + " target";
            var2 = "passenger driver";
            break;
         case SPEED:
            var2 = "slow normal fast medium";
            break;
         case STATUS:
            var2 = "order self health loadout stock safehouse";
      }

      if (!var2.isEmpty()) {
         require(!this.mode.isEmpty(), "Choose an action mode");
      }

      require(var2.isEmpty() || Arrays.asList(var2.split(" ")).contains(this.mode), "Invalid action mode");
      if (!var2.isEmpty()) {
         var1 = var1 + " mode";
      }

      JSONObject var3 = this.toJson();
      HashSet var4 = new HashSet<>(Arrays.asList(var1.split(" ")));

      for (String var8 : WORD_FIELDS) {
         require(var4.contains(var8) || var3.getString(var8).isEmpty(), "Unused field: " + var8);
      }

      boolean var10 = countsQuantity(this.type, this.mode);
      require(var10 || this.quantity == 1, "Quantity is not used by this action");
      require(this.quantity > 0 || this.type == LLMActionProposal.Type.FARM || this.type == LLMActionProposal.Type.LUMBER, "Quantity must be positive");
      require(!this.all || bulkAllowed(this.type, this.mode), "Bulk is only valid for item movement");
      require(this.type == LLMActionProposal.Type.COOK || this.deliveries.isEmpty(), "Deliveries are only valid for cooking");
      if (!this.deliveries.isEmpty()) {
         int var11 = 0;
         HashSet var12 = new HashSet();

         for (LLMActionProposal.Delivery var9 : this.deliveries) {
            var11 += var9.quantity;
            require(var12.add(var9.target.toLowerCase(Locale.ROOT)), "Duplicate cooking recipient");
         }

         require(this.target.isEmpty(), "Use target or deliveries, not both");
         require(var11 == this.quantity, "Cooking delivery quantities must equal total servings");
      }
   }

   public JSONObject toJson() {
      return new JSONObject()
         .put("type", this.type.name())
         .put("mode", this.mode)
         .put("actor", this.actor)
         .put("target", this.target)
         .put("item", this.item)
         .put("source", this.source)
         .put("destination", this.destination)
         .put("location", this.location)
         .put("quantity", this.quantity)
         .put("all", this.all)
         .put("deliveries", this.deliveriesJson());
   }

   private JSONArray deliveriesJson() {
      JSONArray var1 = new JSONArray();

      for (LLMActionProposal.Delivery var3 : this.deliveries) {
         var1.put(var3.toJson());
      }

      return var1;
   }

   public LLMActionProposal withWord(String var1, String var2) {
      require(Arrays.asList(WORD_FIELDS).contains(var1), "Invalid clarification field");
      return new LLMActionProposal(this.toJson().put(var1, var2));
   }

   public LLMActionProposal withQuantity(int var1) {
      return new LLMActionProposal(this.toJson().put("quantity", var1).put("all", false));
   }

   public static boolean mayRequestAction(String var0) {
      String var1 = var0 == null ? "" : var0.trim();
      String var2 = var1.toLowerCase(Locale.ROOT);
      if (!var2.startsWith("もし") && !var2.matches("^(?:jos|se|если)(?=$|[^\\p{L}\\p{N}]).*")) {
         if ((var1.endsWith("?") || var1.endsWith("？")) && localizedOrderClause(var1.substring(0, var1.length() - 1))) {
            return false;
         } else if (actionClauseCount(var0) > 0) {
            return true;
         } else {
            String var3 = var0 == null ? "" : var0.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            String var4 = commandPreamble(var3);
            if (var4.matches("^(?:what (?:are|were) (?:you|u)|what'?re (?:you|u)|whatcha|what (?:you|u)) (?:doing|up to|up too)\\b.*")
               || var4.matches("^what'?s your (?:status|order|state)\\b.*")
               || var4.matches("^(?:are|were) you (?:busy|free|doing anything)\\b.*")) {
               return true;
            } else if (asksForInformation(var4) || isHypothetical(var4)) {
               return false;
            } else if (var4.matches("^(?:can|could|will) you\\b.*")
               || var4.matches("^would you (?!like\\b).*|^why (?:don'?t|do not) you\\b.*")
               || var4.matches("^(?:how about you|mind|i (?:need|want|would like) you to|you (?:need|have|ought) to|you should)\\b.*")
               || var4.matches("^(?:do it|go ahead|make it happen|i could use|we could use)\\b.*")
               || var3.matches(".*[,;.!?]\\s*(?:do it|go ahead|make it happen)\\b.*")
               || var4.matches("^(?:use|wield|put on)\\b.+")
               || var4.matches("^(?:pull|draw|get|take) (?:it|that|that one|this|this one) out\\b.*|^(?:draw|ready) (?:it|that|that one|this)\\b.*")
               || var4.matches("^(?:have|keep|hold|get) (?:it|that|that one|this|this one)(?: out)? ready\\b.*|^let (?:it|that) (?:fall|drop)\\b.*")
               || var4.matches(
                  "^(?:it|that (?:zombie|zed|hostile|enemy))\\b.*\\b(?:shouldn'?t|should not|must not|can'?t|cannot)\\b.*\\b(?:stay|remain|be) alive\\b.*"
               )
               || var4.matches(
                  "^(?:that |the )?(?:zombie|zed|hostile|enemy)\\b.*\\b(?:needs? to go|shouldn'?t live|must die|gotta go|got to go|has to go|needs taking (?:down|out)|needs killing|needs to die)\\b.*"
               )) {
               return true;
            } else {
               return isInterrogative(var4)
                  ? false
                  : var4.matches("^(?:make|have|get|let)\\b.*\\b(?:stop|quit|cease)\\b.*\\b(?:mov(?:e|ing)|breath(?:e|ing)|com(?:e|ing)|liv(?:e|ing))\\b.*")
                     || var4.matches(
                        "^.*\\b(?:isn'?t|is not|ain'?t|won'?t|will not|doesn'?t|does not|no longer)\\b.*\\b(?:breath(?:e|ing)|mov(?:e|ing)|alive|liv(?:e|ing))\\b.*"
                     )
                     || var4.matches("^.*\\b(?:needs? to|has to|had better|better)\\b.*\\b(?:die|go|drop|stop|end)\\b.*")
                     || var4.matches("^(?:only|just)\\s+use\\b.*")
                     || var4.matches("^(?:sit tight|hang back|back off|pull back|hold (?:this |the )?(?:position|spot|line))\\b.*")
                     || var4.matches("^(?:sweep|search|comb)\\b.*\\b(?:for|through)\\b.*")
                     || var4.matches("^(?:i (?:need|want|would like)|we (?:need|want))\\s+(?:a|an|the|some|more)?\\s*\\w+.*")
                     || collectiveMovement(var4)
                     || var4.matches("^check\\s+(?:what'?s|what is|inside|the)\\b.*");
            }
         }
      } else {
         return false;
      }
   }

   static boolean collectiveMovement(String var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = var0.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
         return var1.isEmpty()
            ? false
            : var1.matches(".*\\blet'?s (?:go|move|leave|head|roll|walk|run|get going|get moving|move out|head out|head back|roll out|push on)\\b.*")
               || var1.matches(".*\\bwe (?:should|need to|have to|gotta|got to|ought to|better) (?:go|move|leave|head|roll|walk|run)\\b.*");
      }
   }

   private static boolean isInterrogative(String var0) {
      return var0.endsWith("?")
         ? true
         : var0.matches("^(?:do|does|did|can|could|would|will|should|is|are|was|were|have|has|what|why|how|when|where|who|which|whom)\\b.*")
            || var0.matches("^(?:tell|remind|show|explain|describe)\\s+me\\b.*\\b(?:how|what|why|whether)\\b.*");
   }

   private static boolean asksForInformation(String var0) {
      return var0.matches("^(?:can|could|would|will)\\s+you\\s+(?:tell|ask)\\s+(?!me\\b|us\\b)\\w+(?:\\s+\\w+)?\\s+to\\s+\\w+.*")
         ? false
         : var0.matches("^(?:can|could|would|will)\\s+you\\s+(?:tell|say|explain|describe|remind|clarify|confirm)\\b.*")
            || var0.matches("^(?:can|could|would|will)\\s+you\\s+(?:see|spot|notice)\\b.*")
            || var0.matches("^(?:can|could|would|will)\\s+you\\s+even\\b.*")
            || var0.matches("^(?:do|did|does)\\s+you?\\s+(?:know|remember|think|reckon)\\b.*")
            || var0.matches("^what\\s+(?:is|are|was|were)\\b.*")
            || !var0.matches("^why (?:don'?t|do not|not) you\\b.*") && var0.matches("^(?:who|which|when|where|why|how)\\b.*")
            || var0.endsWith("?") && var0.matches("^(?:can|could|would|will)\\s+you\\b.*\\b(?:know|tell|say)\\b.*")
            || stockQuestion(var0);
   }

   static boolean stockQuestion(String var0) {
      return var0 != null
         && var0.matches(
            "^(?:(?:can|could|would|will) you )?(?:please )?(?:check|count|see|find out|look) (?:how (?:many|much)|if|whether)\\b.*\\b(?:we|our|storage|armory|armoury|safehouse|base|stock)\\b.*"
         );
   }

   private static boolean isHypothetical(String var0) {
      return var0.matches("^would you ever\\b.*")
         || var0.matches("^.*\\bif\\b.*\\b(?:we|i|you|they)\\b.*\\b(?:found|had|were|could|would|did)\\b.*")
         || var0.matches("^.*\\bif\\b.*\\b(?:i|you|we|they)\\b.*\\b(?:ask(?:ed)?|told|tell|said|say|request(?:ed)?|want(?:ed)?|needed)\\b.*")
         || var0.matches("^.*\\b(?:what if|suppose|supposing|imagine|hypothetically)\\b.*")
         || var0.matches("^.*\\b(?:would|could) (?:you|we|i)\\b.*\\bif\\b.*");
   }

   static LLMActionProposal.Type suggestedType(String var0) {
      String var1 = singleActionClause(var0);
      return var1 == null ? null : suggestedTypeClause(var1);
   }

   private static LLMActionProposal.Type suggestedTypeClause(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.trim()
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\bpickup\\b", "pick up")
            .replaceAll("\\bpassanger\\b", "passenger")
            .replaceAll("\\b(?:groudn|gorund|grond|groundd|grund|grouns)\\b", "ground")
            .replaceAll("\\b(?:flor|floorr|foor)\\b", "floor")
            .replaceFirst("^eqip\\b", "equip")
            .replaceAll("\\s+", " ");
         if (var1.matches("^(?:tolong )?(?:ambil|ambilkan|bawa|bawakan)\\b.*")) {
            return LLMActionProposal.Type.FETCH;
         } else if (var1.matches("^(?:tolong )?(?:pakai|gunakan|kenakan)\\b.*")) {
            return LLMActionProposal.Type.LOADOUT;
         } else {
            boolean var2 = var1.endsWith("?")
               && (var1.startsWith("can you ") || var1.startsWith("could you ") || var1.startsWith("would you ") || var1.startsWith("will you "));
            if (isHypothetical(var1)) {
               return null;
            } else {
               var1 = normalizeOrderDialect(commandPreamble(var1));
               var1 = addressOrCommand(var1);

               for (String var6 : new String[]{"can you ", "could you ", "would you ", "will you "}) {
                  if (var1.startsWith(var6)) {
                     var1 = var1.substring(var6.length()).trim();
                     if (var1.startsWith("please ")) {
                        var1 = var1.substring(7).trim();
                     }
                     break;
                  }
               }

               if (var1.startsWith("tell ") || var1.startsWith("ask ")) {
                  int var12 = var1.indexOf(" to ");
                  if (var12 > 4 && var12 < 80) {
                     var1 = var1.substring(var12 + 4).trim();
                  }
               }

               var1 = cleanCommandEnd(var1);
               var1 = normalizeOrderDialect(stripGoActionPrefix(var1));
               if (namedLootOrder(var1) != null) {
                  return LLMActionProposal.Type.LOOT;
               } else if (unequipOrder(var1) != null || storageLoadoutOrder(var1) != null) {
                  return LLMActionProposal.Type.LOADOUT;
               } else if (var1.matches("^(?:craft|assemble|produce)\\b.*")
                  || var1.matches("^make (?:\\d+|one|two|three|four|five|six|seven|eight|nine|ten) .+ (?:using|with) .+ from .+$")
                  || var1.matches(
                     "^make (?:\\d+|one|two|three|four|five|six|seven|eight|nine|ten) .+ (?:and|then) (?:put|store) (?:the )?(?:results|outputs|items|it|them)\\b.*$"
                  )) {
                  return LLMActionProposal.Type.CRAFT;
               } else if (var1.matches("^(?:take|walk|lead|guide|escort|show) me (?:the way )?to\\b.*")) {
                  return LLMActionProposal.Type.LEAD;
               } else if (var1.matches(
                  "^(?:stop|quit|cease) (?:looting|searching|scavenging)(?: now)? (?:and|then|and then) (?:come back|return|get back|come here|head back)(?: here| to me| now)?$"
               )) {
                  return LLMActionProposal.Type.REGROUP;
               } else if (var1.matches("^(?:get|come) back to me\\b.*") || var1.matches("^(?:regroup|group up|rally)\\b.*")) {
                  return LLMActionProposal.Type.REGROUP;
               } else if (var1.matches("^(?:you )?(?:go|walk|lead) first\\b.*")) {
                  return LLMActionProposal.Type.LEAD;
               } else if (var1.matches("^(?:get|let'?s get|move) out of here\\b.*")) {
                  return LLMActionProposal.Type.RETREAT;
               } else if (var1.matches("^go over to .+$")) {
                  return LLMActionProposal.Type.MOVE;
               } else if (var1.matches("^recon .+$")) {
                  return LLMActionProposal.Type.SCOUT;
               } else if (var1.matches("^(?:keep watch (?:at|by)|stand guard (?:at|by)) .+$")) {
                  return LLMActionProposal.Type.GUARD;
               } else if (var1.matches("^switch to (?:aggressive|defensive|passive) stance$")) {
                  return LLMActionProposal.Type.STANCE;
               } else if (var1.matches("^turn cqb (?:on|off)$")) {
                  return LLMActionProposal.Type.CQB;
               } else if (var1.matches("^(?:leave|exit) (?:the|this|that|my|our) (?:car|van|truck|vehicle)$")) {
                  return LLMActionProposal.Type.EXIT_VEHICLE;
               } else if (var1.matches("^(?:assign|use) .+ as (?:your |the |a )?guard post$")) {
                  return LLMActionProposal.Type.GUARD_CONFIG;
               } else if (var1.matches("^start (?:your|the) patrol route$")) {
                  return LLMActionProposal.Type.GUARD_CONFIG;
               } else if (var1.matches("^(?:make )?(?:it|him|her|them|that|this) stop moving\\b.*")) {
                  return LLMActionProposal.Type.ENGAGE;
               } else if (var1.matches("^(?:stay|stick|keep) with me\\b.*")) {
                  return LLMActionProposal.Type.FOLLOW;
               } else if (var1.matches("^(?:sit tight|hang back)\\b.*")) {
                  return LLMActionProposal.Type.WAIT;
               } else if (var1.matches("^break off(?: and disengage)?$")) {
                  return LLMActionProposal.Type.DISENGAGE;
               } else if (var1.matches("^(?:stop|quit|cease) farming\\b.*")) {
                  return LLMActionProposal.Type.FARM;
               } else if (var1.matches("^stop working (?:the )?farm(?: for now)?$") || var1.matches("^turn farming off$")) {
                  return LLMActionProposal.Type.FARM;
               } else if (var1.matches("^(?:stop|quit|cease) (?:logging|cutting (?:wood|trees?))\\b.*")) {
                  return LLMActionProposal.Type.LUMBER;
               } else if (var1.matches("^start chopping trees(?: for (?:the )?base)?$")
                  || var1.matches("^(?:set|switch) your lumber work to (?:saw logs into planks|sawing logs)$")) {
                  return LLMActionProposal.Type.LUMBER;
               } else if (var1.matches("^(?:stop|park|brake) (?:the |this |that |my |our )?(?:car|van|truck|vehicle)\\b.*")
                  || var1.matches("^pull over\\b.*")
                  || var1.matches("^bring (?:the|this|that|my|our) (?:car|van|truck|vehicle) to a stop$")) {
                  return LLMActionProposal.Type.STOP_DRIVING;
               } else if (var1.matches("^start (?:working )?(?:on )?(?:the )?farm\\b.*")) {
                  return LLMActionProposal.Type.FARM;
               } else if (var1.matches("^start hauling(?: supplies)?\\b.*")) {
                  return LLMActionProposal.Type.JOB;
               } else if (var1.matches("^(?:see what(?:'s| is) inside|look inside|check inside|check what(?:'s| is) inside)\\b.*")) {
                  return LLMActionProposal.Type.INSPECT;
               } else if (var1.matches("^check (?:the |our |my )?.+\\b(?:storage|container|crate|shelf|shelves|locker|cabinet)\\b.*")) {
                  return LLMActionProposal.Type.INSPECT;
               } else if (var1.matches("^find (?:a|an|the) bed and (?:go to )?sleep$")) {
                  return LLMActionProposal.Type.SLEEP;
               } else if (var1.matches("^take over cooking duty$")) {
                  return LLMActionProposal.Type.JOB;
               } else if (var1.matches("^i need you as (?:the|a) cook here$")) {
                  return LLMActionProposal.Type.JOB;
               } else if (var1.matches(
                     "^(?:take|put) (?:down )?(?:this|that|the|a|an) (?:zombie|zed|hostile|enemy|infected|walker)\\b.*\\b(?:down|out|for good)\\b.*$"
                  )
                  || var1.matches("^take down (?:this|that|the|a|an) (?:zombie|zed|hostile|enemy|infected|walker)\\b.*")) {
                  return LLMActionProposal.Type.ENGAGE;
               } else if (var1.matches("^(?:take|get) (?:the|this|that) wheel of .+$") || var1.matches("^get behind the wheel of .+$")) {
                  return LLMActionProposal.Type.ENTER_VEHICLE;
               } else if (var1.matches("^take us to .+ in (?:the|this|that|a|an) (?:car|van|truck|vehicle)$")) {
                  return LLMActionProposal.Type.DRIVE;
               } else if (var1.matches("^(?:let|allow|permit) everyone (?:to )?take from\\b.*")) {
                  return LLMActionProposal.Type.STORAGE;
               } else if (var1.matches("^fight (?:in )?close[- ]quarters\\b.*")) {
                  return LLMActionProposal.Type.CQB;
               } else if (var1.matches("^have (?:a|some) drink\\b.*")) {
                  return LLMActionProposal.Type.CONSUME;
               } else if (var1.matches("^(?:only )?use (?:only |just )?melee(?: weapons?)?\\b.*") || var1.matches("^(?:melee|ranged|mixed) only\\b.*")) {
                  return LLMActionProposal.Type.ROE;
               } else if (var1.matches(
                     "^(?:load|fill|reload|refill|charge|top up) (?:up )?(?:all |every |the |my |your )*(?:the )?(?:[\\w.]+ ){0,3}(?:magazines?|mags?|clips?)\\b.*"
                  )
                  || var1.matches("^(?:resupply|refill|replenish|restock) (?:your |the |my )?(?:ammo|ammunition|magazines?|mags?)\\b.*")
                  || var1.matches("^(?:get|fetch|bring|grab|take) (?:me )?(?:enough |more )?(?:ammo|ammunition) (?:for|to (?:fill|load))\\b.*")) {
                  return LLMActionProposal.Type.RESUPPLY;
               } else if (var1.matches("^(?:check|top up|maintain|count) (?:your )?(?:ammo|ammunition|magazines?)\\b.*")
                  || var1.matches("^(?:check|top up|maintain) (?:your |my |the |this |that )?.+ (?:ammo|ammunition|magazines?|battery|batteries)\\b.*")
                  || var1.matches("^check how many (?:rounds|bullets|magazines?) you(?:'re| are) carrying$")) {
                  return LLMActionProposal.Type.MAINTAIN;
               } else if (var1.matches("^(?:what are you doing(?: right now)?|report your current order|current order)\\??$")
                  || var1.matches("^give me (?:a |the )?(?:stock|safehouse|loadout|health|status) report\\b.*")) {
                  return LLMActionProposal.Type.STATUS;
               } else if (var1.matches("^(?:nobody|no one) takes? from\\b.*")
                  || var1.matches("^(?:protect|lock) (?:this|that|the)? ?(?:crate|container|storage)\\b.*")) {
                  return LLMActionProposal.Type.STORAGE;
               } else if (var1.matches(
                     "^make sure (?:that |the )?(?:zombie|zed|hostile|enemy|infected|walker|fucker) (?:doesn'?t|does not|won'?t|will not) (?:live|survive)\\b.*"
                  )
                  || var1.matches("^make sure (?:he|him|she|her|it) (?:doesn'?t|does not|won'?t|will not) (?:live|survive)\\b.*")) {
                  return LLMActionProposal.Type.ENGAGE;
               } else if (var1.matches("^(?:take care of|deal with|handle) (?:that|this|the|a|an) (?:zombie|zed|hostile|enemy|infected|walker)\\b.*")) {
                  return LLMActionProposal.Type.ENGAGE;
               } else if (var1.matches("^(?:take care of|deal with|handle)\\b.*")) {
                  return null;
               } else if (var1.matches("^set (?:this|that|the) (?:crate|container|cabinet|box|locker) to hold .+")) {
                  return LLMActionProposal.Type.STORAGE;
               } else if (var1.matches("^assign (?:this|that|the) (?:crate|container|cabinet|box|locker) to .+ storage$")
                  || var1.matches("^make (?:this|that|the) (?:crate|container|cabinet|box|locker) (?:a|an) .+ storage container$")) {
                  return LLMActionProposal.Type.STORAGE;
               } else if (var1.matches("^(?:take|bring|deliver) .+ to (?:the )?.+ storage$")) {
                  return LLMActionProposal.Type.STORE;
               } else if (var1.matches("^(?:get|grab|fetch|retrieve|take)\\b.+\\band (?:equip|wear|use) (?:it|them)$")) {
                  return LLMActionProposal.Type.LOADOUT;
               } else if (var1.matches("^(?:fetch|retrieve|bring|get|grab|take) (?:me )?(?:some|something|anything|an item|items?)(?: from .*)?$")) {
                  return LLMActionProposal.Type.NONE;
               } else if (var1.matches("^(?:gear up|equip|wear)\\b.*") || var1.matches("^use (?:this|my)\\b.*")) {
                  return LLMActionProposal.Type.LOADOUT;
               } else if (var1.matches("^(?:eat|drink|take medicine|use medicine)\\b.*")) {
                  return LLMActionProposal.Type.CONSUME;
               } else if (var1.matches(
                  "^(?:take|use|swallow|have) (?:your|some|a|an|the)? ?(?:painkiller|painkillers|pill|pills|antibiotic|antibiotics|vitamin|vitamins|medication|meds|medicine|beta ?blocker|beta ?blockers|antidepressant|antidepressants)\\b.*"
               )) {
                  return LLMActionProposal.Type.CONSUME;
               } else if (var1.matches("^(?:get|stand) up\\b.*")) {
                  return LLMActionProposal.Type.GET_UP;
               } else if (var1.matches("^(?:hold (?:your )?fire|cease fire|stay|go|remain|stay in|be)\\b.*(?:aggressive|defensive|passive)\\b.*")
                  || var1.matches("^(?:hold (?:your )?fire|cease fire)$")) {
                  return LLMActionProposal.Type.STANCE;
               } else if (var1.matches("^(?:patch|treat|heal)\\b.*")) {
                  return LLMActionProposal.Type.TREAT;
               } else if (var1.matches("^(?:look after|help) me\\b.*\\b(?:bleed(?:ing)?|injured|hurt)\\b.*")) {
                  return LLMActionProposal.Type.TREAT;
               } else if (var1.matches("^(?:wash|wring|fill)\\b.*")
                  || var1.matches("^(?:take|move|remove) (?:all )?(?:the )?corpses?\\b.*")
                  || var1.matches("^secure (?:the )?(?:safehouse|house|base)\\b.*")) {
                  return LLMActionProposal.Type.CHORE;
               } else if (var1.matches("^(?:maintain|check gear)\\b.*")) {
                  return LLMActionProposal.Type.MAINTAIN;
               } else if (var1.matches("^(?:sleep|get some sleep|go to sleep)\\b.*")) {
                  return LLMActionProposal.Type.SLEEP;
               } else if (var1.matches("^search (?:this|the|our)? ?(?:house|building)\\b.*")) {
                  return LLMActionProposal.Type.LOOT;
               } else if (var1.matches("^(?:get|go|hop|climb|jump|sit)\\b.*\\b(?:driver|passenger|front|back|rear)(?:'?s)? seats?\\w*$")) {
                  return LLMActionProposal.Type.ENTER_VEHICLE;
               } else {
                  String var13 = null;

                  for (String var7 : ORDER_VERBS) {
                     if (var1.equals(var7) || var1.startsWith(var7 + " ")) {
                        var13 = var7;
                        break;
                     }
                  }

                  if (var13 != null && (!var2 || !var1.equals(var13))) {
                     if ((var1.startsWith("move ") || var1.startsWith("take "))
                        && var1.contains(" from ")
                        && (var1.contains(" to ") || var1.contains(" into "))
                        && !var1.contains(" give it to ")
                        && !var1.contains(" bring it to ")
                        && !var1.contains(" deliver it to ")) {
                        return LLMActionProposal.Type.TRANSFER;
                     } else if ((!groundSource(var1) || var1.matches("^(?:store|put)\\b.*")) && !var1.startsWith("go pick up ")) {
                        if (!var1.startsWith("go get ") && !var1.startsWith("go grab ") && !var1.startsWith("go fetch ") && !var1.startsWith("go bring ")) {
                           switch (var13) {
                              case "fetch":
                              case "retrieve":
                              case "bring":
                              case "get":
                              case "grab":
                              case "deliver":
                              case "take":
                                 return LLMActionProposal.Type.FETCH;
                              case "give":
                              case "hand":
                              case "hand over":
                              case "pass me":
                              case "pass":
                                 return var1.contains(" from ") ? LLMActionProposal.Type.FETCH : LLMActionProposal.Type.GIVE;
                              case "store":
                              case "put":
                              case "drop":
                                 return LLMActionProposal.Type.STORE;
                              case "transfer":
                                 return LLMActionProposal.Type.TRANSFER;
                              case "pick up":
                                 return LLMActionProposal.Type.PICKUP;
                              case "inspect":
                                 return LLMActionProposal.Type.INSPECT;
                              case "come":
                                 return var1.contains(" with me") ? LLMActionProposal.Type.FOLLOW : LLMActionProposal.Type.MOVE;
                              case "go":
                                 return explicitGoMovement(var1) ? LLMActionProposal.Type.MOVE : null;
                              case "move":
                                 return LLMActionProposal.Type.MOVE;
                              case "wait":
                              case "stay":
                                 return LLMActionProposal.Type.WAIT;
                              case "follow":
                                 return !var1.contains("vehicle") && !var1.contains(" car") && !var1.contains(" truck")
                                    ? LLMActionProposal.Type.FOLLOW
                                    : LLMActionProposal.Type.FOLLOW_VEHICLE;
                              case "lead":
                                 return LLMActionProposal.Type.LEAD;
                              case "regroup":
                                 return LLMActionProposal.Type.REGROUP;
                              case "retreat":
                              case "fall back":
                                 return LLMActionProposal.Type.RETREAT;
                              case "scout":
                                 return LLMActionProposal.Type.SCOUT;
                              case "loot":
                                 return LLMActionProposal.Type.LOOT;
                              case "stop looting":
                                 return LLMActionProposal.Type.STOP_LOOT;
                              case "reload":
                                 return LLMActionProposal.Type.RELOAD;
                              case "resupply":
                              case "replenish":
                              case "load_magazines":
                              case "fill_magazines":
                              case "load magazines":
                              case "fill magazines":
                              case "top up ammo":
                                 return LLMActionProposal.Type.RESUPPLY;
                              case "load":
                              case "load up":
                                 return var1.matches(".*\\b(?:magazines?|mags?|clips?)\\b.*") ? LLMActionProposal.Type.RESUPPLY : null;
                              case "take a break":
                              case "rest":
                                 return LLMActionProposal.Type.BREAK;
                              case "get up":
                              case "stand up":
                                 return LLMActionProposal.Type.GET_UP;
                              case "hold":
                                 return LLMActionProposal.Type.GUARD;
                              case "guard":
                                 return !var1.contains("post") && !var1.contains("patrol") && !var1.contains("firearm")
                                    ? LLMActionProposal.Type.GUARD
                                    : LLMActionProposal.Type.GUARD_CONFIG;
                              case "engage":
                              case "attack":
                              case "kill":
                              case "unalive":
                                 return LLMActionProposal.Type.ENGAGE;
                              case "disengage":
                                 return LLMActionProposal.Type.DISENGAGE;
                              case "assign":
                                 return !var1.contains("storage") && !var1.contains("container") ? LLMActionProposal.Type.JOB : LLMActionProposal.Type.STORAGE;
                              case "cook":
                                 return LLMActionProposal.Type.COOK;
                              case "farm":
                                 return LLMActionProposal.Type.FARM;
                              case "chop":
                                 return LLMActionProposal.Type.LUMBER;
                              case "enter vehicle":
                              case "get inside":
                              case "get into":
                              case "get in":
                              case "hop in":
                              case "climb in":
                              case "get behind":
                                 return LLMActionProposal.Type.ENTER_VEHICLE;
                              case "exit vehicle":
                              case "get out":
                              case "hop off":
                              case "hop out":
                              case "climb out":
                              case "step out":
                              case "get off":
                              case "leave vehicle":
                              case "bail out":
                                 return LLMActionProposal.Type.EXIT_VEHICLE;
                              case "drive":
                                 if (!var1.contains(" to ") && var1.matches("^drive (?:the|this|that|my|our) .+")) {
                                    return LLMActionProposal.Type.ENTER_VEHICLE;
                                 }

                                 return !var1.contains("faster") && !var1.contains("slower") && !var1.contains("speed")
                                    ? LLMActionProposal.Type.DRIVE
                                    : LLMActionProposal.Type.SPEED;
                              case "follow vehicle":
                                 return LLMActionProposal.Type.FOLLOW_VEHICLE;
                              case "stop driving":
                                 return LLMActionProposal.Type.STOP_DRIVING;
                              case "cancel":
                                 return LLMActionProposal.Type.CANCEL;
                              case "report":
                              case "check status":
                              case "status":
                                 return LLMActionProposal.Type.STATUS;
                              case "gear up":
                              case "equip":
                              case "wear":
                              case "wield":
                              case "stow":
                              case "swap":
                                 return LLMActionProposal.Type.LOADOUT;
                              case "find":
                                 return LLMActionProposal.Type.LOOT;
                              case "eat":
                              case "drink":
                              case "take medicine":
                              case "use medicine":
                                 return LLMActionProposal.Type.CONSUME;
                              case "patch":
                              case "treat":
                              case "heal":
                              case "bandage":
                                 return LLMActionProposal.Type.TREAT;
                              case "wash":
                              case "wring":
                              case "fill":
                              case "secure":
                                 return LLMActionProposal.Type.CHORE;
                              case "maintain":
                              case "check gear":
                                 return LLMActionProposal.Type.MAINTAIN;
                              case "read":
                                 return LLMActionProposal.Type.READ;
                              case "sleep":
                                 return LLMActionProposal.Type.SLEEP;
                              case "set":
                              case "change":
                                 if (!var1.contains("storage") && !var1.contains("container")) {
                                    if (!var1.contains("guard post") && !var1.contains("patrol") && !var1.contains("firearm")) {
                                       if (!var1.contains("stance") && !var1.contains("aggressive") && !var1.contains("defensive") && !var1.contains("passive")
                                          )
                                        {
                                          if (!var1.contains("rules of engagement")
                                             && !var1.contains(" roe ")
                                             && !var1.contains("melee")
                                             && !var1.contains("ranged")
                                             && !var1.contains("mixed")) {
                                             if (!var1.contains("cqb") && !var1.contains("close quarter")) {
                                                if (!var1.contains("speed") && !var1.contains("slow") && !var1.contains("fast")) {
                                                   if (!var1.contains("job") && !var1.contains("role")) {
                                                      return null;
                                                   }

                                                   return LLMActionProposal.Type.JOB;
                                                }

                                                return LLMActionProposal.Type.SPEED;
                                             }

                                             return LLMActionProposal.Type.CQB;
                                          }

                                          return LLMActionProposal.Type.ROE;
                                       }

                                       return LLMActionProposal.Type.STANCE;
                                    }

                                    return LLMActionProposal.Type.GUARD_CONFIG;
                                 }

                                 return LLMActionProposal.Type.STORAGE;
                              default:
                                 return null;
                           }
                        } else {
                           return LLMActionProposal.Type.FETCH;
                        }
                     } else {
                        return LLMActionProposal.Type.PICKUP;
                     }
                  } else {
                     return null;
                  }
               }
            }
         }
      }
   }

   static LLMActionProposal fastOrder(String var0) {
      return fastOrder(var0, "");
   }

   private static boolean implausibleReading(LLMActionProposal.Type var0, JSONObject var1, String var2) {
      String var3 = var1.optString("item");
      String var4 = var1.optString("target");
      String var5 = var1.optString("source");
      String var6 = var1.optString("destination");
      String var7 = var1.optString("location");
      String var8 = ".* and (?:report|bring|come|go|return|tell|pass|give|hand)\\b.*";
      switch (var0) {
         case FETCH:
         case GIVE:
         case PICKUP:
            return NOT_AN_ITEM.matcher(var3).matches()
               || var4.matches("^(?:eat|drink|follow|folow|stop|slow|hold|speed)\\b.*")
               || var5.matches(".*\\binto\\b.*")
               || var5.matches(var8);
         case STORE:
            return NOT_AN_ITEM.matcher(var3).matches()
               || var3.matches(".*\\bfrom\\b.*")
               || var6.matches(var8)
               || var6.matches(".*\\bmag(?:azine)?s?\\b.*")
               || var2.matches("^(?:put|plant) .+ in(?:to)? the ground\\b.*");
         case TRANSFER:
         case INSPECT:
         case FOLLOW:
         case REGROUP:
         case RETREAT:
         case STOP_LOOT:
         case RELOAD:
         case BREAK:
         case STANCE:
         case ROE:
         case CQB:
         case ENGAGE:
         case DISENGAGE:
         case JOB:
         case COOK:
         case CRAFT:
         case GUARD_CONFIG:
         case FARM:
         case LUMBER:
         case STORAGE:
         case LOADOUT:
         case CONSUME:
         case READ:
         case TREAT:
         case MAINTAIN:
         case SLEEP:
         case RESUPPLY:
         case EXIT_VEHICLE:
         default:
            return false;
         case MOVE:
         case LEAD:
         case SCOUT:
         case DRIVE:
            return var7.matches("^(?:sleep|slep|slepe|bed|fa+s*t*e*r|fast+er|slow\\w*|normal\\w*|quick\\w*|careful\\w*)$")
               || var7.matches(".* into .*\\b(?:storage|armory|locker|shelf|shelves|crate|cabinet)\\b.*");
         case WAIT:
            return var7.matches("^(?:sleep|slep|slepe|bed|fa+s*t*e*r|fast+er|slow\\w*|normal\\w*|quick\\w*|careful\\w*)$")
               || var7.matches("^(?:with|defensive|defensvie|aggressive|passive)\\b.*");
         case LOOT:
            return var3.matches(".*\\band (?:sleep|slep|slepe|rest|nap|lie down)\\b.*");
         case GET_UP:
            return var2.matches(".*\\bup to speed\\b.*");
         case GUARD:
            return var7.matches("^up\\b.*|.*\\bstance\\b.*");
         case CHORE:
            return var3.matches(".*\\bmag\\w*\\b.*");
         case ENTER_VEHICLE:
            return var4.matches(".*\\b(?:stance|mode|fighting|combat)\\b.*");
      }
   }

   static boolean unresolvedStoreReference(String var0) {
      return var0 != null && orderText(var0.toLowerCase(Locale.ROOT)).matches("^(?:store|put) (?:it|them)\\b.*");
   }

   static LLMActionProposal fastOrder(String var0, String var1) {
      String var2 = singleActionClause(var0);
      if (var2 == null) {
         return null;
      } else {
         String var3 = var2.trim()
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\bpickup\\b", "pick up")
            .replaceAll("\\bpassanger\\b", "passenger")
            .replaceAll("\\b(?:groudn|gorund|grond|groundd|grund|grouns)\\b", "ground")
            .replaceAll("\\b(?:flor|floorr|foor)\\b", "floor")
            .replaceFirst("^eqip\\b", "equip")
            .replaceFirst("^(?:tolong )?(?:ambil|ambilkan|bawa|bawakan)\\b", "fetch")
            .replaceFirst("^(?:tolong )?(?:pakai|gunakan|kenakan)\\b", "equip")
            .replace(" dari ", " from ")
            .replaceAll("\\s+", " ");
         if (var3.matches("^(?:please )?(?:cook|go cook)\\b.*")) {
            var3 = var3.replaceFirst(",\\s*give\\b", " and give");
         }

         String var4 = "";
         Matcher var5 = Pattern.compile("^(?:(?:can|could|would|will) you )?(?:please )?(?:tell|ask) (.+?) to (.+)$").matcher(var3);
         if (!var5.matches()) {
            var5 = Pattern.compile("^(?:get|have|make) (\\w+) to ((?:follow|folow|come|wait|stay|guard|help|stop)\\b.*)$").matcher(var3);
         }

         if (var5.matches() && !var5.group(1).matches("me|us|it|them|this|that|you|yourself|yourselves")) {
            var4 = cleanPhrase(var5.group(1));
            var3 = var5.group(2);
         }

         String var6 = orderText(var3).replaceFirst("^((?:take|grab|get|fetch|retrieve)) and ((?:equip|wear|use)) ((?:this|my) .+)$", "$1 $3 and $2 it");
         LLMActionProposal.Type var7 = suggestedType(var6);
         if (var7 == null) {
            var7 = suggestedType(var2.trim().toLowerCase(Locale.ROOT));
         }

         if (var7 == null) {
            return null;
         } else {
            JSONObject var8 = blank(var7);
            if (!var4.isEmpty()) {
               var8.put("actor", var4);
            }

            switch (var7) {
               case FETCH:
               case PICKUP:
                  String var80 = tail(
                     var6,
                     "go pick up",
                     "go get",
                     "go grab",
                     "go fetch",
                     "go bring",
                     "fetch",
                     "retrieve",
                     "bring",
                     "get",
                     "grab",
                     "deliver",
                     "take",
                     "pick up",
                     "give",
                     "hand over",
                     "hand",
                     "pass"
                  );
                  if (var6.startsWith("hand over ")) {
                     var8.put("target", "me");
                  }

                  boolean var10 = var80.startsWith("this ") || var80.startsWith("my ");
                  boolean var11 = var7 == LLMActionProposal.Type.PICKUP
                     || groundSource(var6)
                     || !var80.contains(" from ") && (var80.startsWith("that ") || var80.startsWith("these ") || var80.startsWith("those "));
                  if (var80.startsWith("me ")) {
                     var8.put("target", "me");
                     var80 = var80.substring(3).trim();
                  }

                  int var12 = Math.max(
                     Math.max(var80.lastIndexOf(" and store it"), var80.lastIndexOf(" and store them")),
                     Math.max(var80.lastIndexOf(" and put it"), var80.lastIndexOf(" and put them"))
                  );
                  if (var12 > 0) {
                     String var13 = var80.substring(var12).replaceFirst("^ and (?:store|put) (?:it|them)(?: away)?", "").trim();
                     var80 = var80.substring(0, var12).trim();
                     var8.put("type", LLMActionProposal.Type.STORE.name());
                     if (!var11) {
                        var10 = true;
                     }

                     if (!var13.isEmpty()) {
                        var8.put("destination", stripLead(var13, "inside", "into", "in", "to", "at", "on"));
                     }
                  }

                  int var83 = Math.max(var80.lastIndexOf(" for "), var80.lastIndexOf(" to "));
                  if (var83 > 0) {
                     var8.put("target", cleanPhrase(var80.substring(var83 + 4)));
                     var80 = var80.substring(0, var83).trim();
                  }

                  for (String var90 : new String[]{
                     " and give it", " and give them", " and bring it", " and bring them", " and deliver it", " and deliver them"
                  }) {
                     if (var80.endsWith(var90)) {
                        var80 = var80.substring(0, var80.length() - var90.length()).trim();
                     }
                  }

                  if (var11) {
                     var80 = var80.replaceFirst("\\s+(?:on|off|from) (?:the )?(?:ground|floor)$", "").trim();
                     var80 = var80.replaceFirst("\\s+(?:lying|sitting)$", "").trim();
                     if (var8.getString("type").equals(LLMActionProposal.Type.FETCH.name())) {
                        var8.put("type", LLMActionProposal.Type.PICKUP.name());
                     }

                     if (var8.getString("type").equals(LLMActionProposal.Type.PICKUP.name())
                        || var8.getString("type").equals(LLMActionProposal.Type.STORE.name())) {
                        var8.put("source", "ground");
                     }
                  }

                  int var84 = Math.max(var80.lastIndexOf(" from "), var80.lastIndexOf(" out of "));
                  if (var84 > 0) {
                     int var86 = var80.startsWith(" out of ", var84) ? var84 + 8 : var84 + 6;
                     int var88 = var80.indexOf(" along with ", var86);
                     if (var88 < 0) {
                        var88 = var80.indexOf(" with ", var86);
                     }

                     if (var88 > 0) {
                        var8.put("source", storageAlias(cleanPhrase(var80.substring(var86, var88))));
                        var80 = var80.substring(0, var84).trim() + var80.substring(var88);
                     } else {
                        var8.put("source", storageAlias(cleanPhrase(var80.substring(var86))));
                        var80 = var80.substring(0, var84).trim();
                     }
                  }

                  if (var10 && var8.getString("source").isEmpty()) {
                     var8.put("source", "me");
                  }

                  if (var8.getString("source").equals("ground") && allDemonstrative(var80)) {
                     var8.put("all", true);
                  }

                  var80 = quantity(var8, var80);
                  if (var10) {
                     var80 = stripLead(var80, "my");
                  }

                  if (var80.matches("it|them|1|one")) {
                     var80 = cleanPhrase(var1);
                     if (var80.isEmpty()) {
                        return null;
                     }
                  }

                  if (var80.isEmpty()
                     || var80.matches("^(?:to|yourself|myself)\\b.*")
                     || var80.matches(".* and (?:report|bring|come|go|return|tell)\\b.*")
                     || var80.matches("^(?:your|this|that|the|those|these|my) .+ \\w+ed$")
                     || var8.getString("target").matches(".*\\b(?:storage|armory|shelf|shelves|locker|cabinet)\\b.*")) {
                     return null;
                  }

                  var8.put("item", var80);
                  break;
               case GIVE:
                  boolean var15 = var6.startsWith("hand me ") || var6.startsWith("hand over ") || var6.startsWith("pass me ");
                  String var78 = tail(var6, "give", "hand me", "hand over", "hand", "pass me", "pass");
                  Matcher var16 = Pattern.compile("^(.+?) (?:the|a|an) (.+?) you(?:'re| are) carrying$").matcher(var78);
                  if (var16.matches()) {
                     var8.put("target", cleanPhrase(var16.group(1)));
                     var78 = var16.group(2);
                  }

                  if (var15) {
                     var8.put("target", "me");
                  } else if (var8.getString("target").isEmpty() && var78.startsWith("me ")) {
                     var8.put("target", "me");
                     var78 = var78.substring(3).trim();
                  } else if (var8.getString("target").isEmpty()) {
                     int var89 = var78.lastIndexOf(" to ");
                     if (var89 > 0) {
                        var8.put("target", cleanPhrase(var78.substring(var89 + 4)));
                        var78 = var78.substring(0, var89).trim();
                     }
                  }

                  var78 = stripLead(quantity(var8, var78), "your");
                  if (var78.matches("it|them|this|that|these|those")) {
                     var78 = cleanPhrase(var1);
                     if (var78.isEmpty()) {
                        return null;
                     }
                  }

                  if (var78.isEmpty()) {
                     return null;
                  }

                  var8.put("item", var78);
                  break;
               case STORE:
                  String var75 = tail(var6, "store", "put", "drop", "take", "bring", "deliver");
                  boolean var17 = var6.startsWith("drop ") && !var6.matches(".*\\b(?:into|in|to)\\b.*");
                  if (var17) {
                     if (allDemonstrative(var75)) {
                        var8.put("all", true);
                     }

                     var75 = var75.replaceFirst("\\s+you (?:have|carry)(?: on you)?$", "")
                        .replaceFirst("\\s+(?:on (?:the )?(?:ground|floor)|at (?:my|your) feet|here)$", "");
                     var8.put("destination", "ground");
                  } else {
                     Matcher var91 = Pattern.compile("\\s+(?:on|off|from) (?:the )?(?:ground|floor)(?: too)?(?=\\s+(?:into|in|at|to)\\b|$)").matcher(var75);
                     if (var91.find()) {
                        var8.put("source", "ground");
                        var75 = var91.replaceAll("").trim();
                     }

                     int var92 = Math.max(
                        Math.max(
                           Math.max(var75.lastIndexOf(" into "), var75.lastIndexOf(" inside ")),
                           Math.max(var75.lastIndexOf(" in "), var75.lastIndexOf(" onto "))
                        ),
                        var75.lastIndexOf(" at ")
                     );
                     if (var92 < 0) {
                        var92 = var75.lastIndexOf(" to ");
                     }

                     if (var92 <= 0) {
                        if (var75.endsWith(" there")) {
                           Matcher var94 = Pattern.compile(
                                 "\\b(?:there(?:'s| is)|we have) (?:a|an|the) (.+?) (?:in|inside|at|on) (?:our|the) (?:safehouse|base)\\b"
                              )
                              .matcher(var3);
                           var8.put("destination", var94.find() ? cleanPhrase(var94.group(1)) : "there");
                           var75 = var75.substring(0, var75.length() - 6).trim();
                        }
                     } else {
                        int var93 = var75.startsWith(" inside ", var92)
                           ? 8
                           : (!var75.startsWith(" into ", var92) && !var75.startsWith(" onto ", var92) ? 4 : 6);
                        var8.put("destination", cleanPhrase(var75.substring(var92 + var93)));
                        var75 = var75.substring(0, var92).trim();
                     }
                  }

                  if (allDemonstrative(var75)) {
                     var8.put("all", true);
                  }

                  var75 = var75.replaceFirst(" away$", "");
                  var75 = quantity(var8, var75);
                  if (var75.matches("it|them|this|that|these|those")) {
                     var75 = cleanPhrase(var1);
                     if (var75.isEmpty()) {
                        return null;
                     }
                  }

                  if (var75.isEmpty()) {
                     return null;
                  }

                  var8.put("item", var75);
                  break;
               case TRANSFER:
                  String var74 = tail(var6, "transfer", "move", "take");
                  int var18 = var74.indexOf(" from ");
                  int var19 = Math.max(var74.lastIndexOf(" to "), var74.lastIndexOf(" into "));
                  if (var18 <= 0 || var19 <= var18 + 6) {
                     return null;
                  }

                  var8.put("item", quantity(var8, var74.substring(0, var18)));
                  var8.put("source", cleanPhrase(var74.substring(var18 + 6, var19)));
                  var8.put("destination", cleanPhrase(var74.substring(var19 + (var74.startsWith(" into ", var19) ? 6 : 4))));
                  break;
               case INSPECT:
                  String var73 = stripLead(
                     cleanPhrase(
                        tail(
                           var6,
                           "inspect",
                           "see what's inside",
                           "see what is inside",
                           "look inside",
                           "check inside",
                           "check what's inside",
                           "check what is inside",
                           "check"
                        )
                     ),
                     "this",
                     "that",
                     "the"
                  );
                  if (var73.isEmpty()) {
                     return null;
                  }

                  var8.put("source", var73);
                  break;
               case MOVE:
               case LEAD:
               case SCOUT:
               case DRIVE:
                  String var70 = tail(
                     var6,
                     var7 == LLMActionProposal.Type.MOVE
                        ? new String[]{"come", "go", "move"}
                        : (
                           var7 == LLMActionProposal.Type.LEAD
                              ? new String[]{
                                 "take me", "walk me", "lead me", "guide me", "escort me", "show me the way", "show me", "take", "lead", "guide", "escort"
                              }
                              : (var7 == LLMActionProposal.Type.SCOUT ? new String[]{"scout", "recon"} : new String[]{"drive", "take us"})
                        )
                  );
                  if (var7 == LLMActionProposal.Type.MOVE) {
                     var70 = var70.replaceFirst("^over to ", "");
                  }

                  if (var7 == LLMActionProposal.Type.SCOUT) {
                     var70 = var70.replaceFirst(" and (?:tell me|report) what you (?:find|see)$| and report back$", "");
                  }

                  if (var7 == LLMActionProposal.Type.DRIVE) {
                     var70 = var70.replaceFirst("^(?:the group|us|me) to ", "").replaceFirst(" in (?:the|this|that|a|an) (?:car|van|truck|vehicle)$", "");
                  }

                  if (var7 == LLMActionProposal.Type.LEAD) {
                     var70 = var70.replaceFirst("^(?:the way )?to ", "").replaceFirst("^(?:the|a|an) ", "");
                  }

                  var70 = stripLead(var70, "me", "us", "back", "to", "toward", "towards");
                  var70 = stripLead(var70, "on", "along", "here", "there", "now", "quick", "already");
                  if (var70.isEmpty() || isBarePreposition(var70)) {
                     return null;
                  }

                  var8.put("location", var70);
                  break;
               case WAIT:
                  String var69 = tail(var6, "wait", "stay", "sit tight", "hang back").replaceFirst("\\s+and keep watch$", "");
                  if (!var69.isEmpty()) {
                     var8.put("location", stripLead(var69, "at", "in"));
                  }
                  break;
               case FOLLOW:
                  if (!var6.equals("follow") && !var6.startsWith("follow me") && !var6.equals("come with me") && !var6.matches("^(?:stay|stick|keep) with me$")
                     )
                   {
                     return null;
                  }

                  var8.put("target", "me");
                  break;
               case REGROUP:
                  var8.put("target", "me");
                  break;
               case RETREAT:
               case GUARD:
               case DISENGAGE:
                  String var68 = tail(
                     var6,
                     var7 == LLMActionProposal.Type.GUARD
                        ? new String[]{"guard", "hold", "keep watch", "stand guard"}
                        : (var7 == LLMActionProposal.Type.RETREAT ? new String[]{"retreat", "fall back"} : new String[]{"disengage"})
                  );
                  if (!var68.isEmpty()) {
                     var8.put("location", stripLead(var68, "at", "to", "by"));
                  }
                  break;
               case LOOT:
                  JSONObject var20 = namedLootOrder(var6);
                  if (var20 != null) {
                     var20.put("actor", var4);
                     var8 = var20;
                  } else {
                     String var67 = firstWord(var6, "food", "medical", "combat", "crafting", "clothing", "books");
                     if (var67.isEmpty() && var6.contains("medicine")) {
                        var67 = "medical";
                     }

                     if (var67.isEmpty()) {
                        return null;
                     }

                     var8.put("mode", var67);
                  }
               case STOP_LOOT:
               case RELOAD:
               case BREAK:
               case GET_UP:
               case SLEEP:
               case EXIT_VEHICLE:
               case STOP_DRIVING:
               case CANCEL:
                  break;
               case STANCE:
                  String var66 = firstWord(var6, "aggressive", "defensive", "passive");
                  if (var66.isEmpty()) {
                     return null;
                  }

                  var8.put("mode", var66);
                  break;
               case ROE:
                  String var65 = firstWord(var6, "mixed", "melee", "ranged");
                  if (var65.isEmpty()) {
                     return null;
                  }

                  var8.put("mode", var65);
                  break;
               case CQB:
                  String var64 = var6.matches("^fight (?:in )?close[- ]quarters\\b.*") ? "on" : firstWord(var6, "on", "off");
                  if (var64.isEmpty()) {
                     return null;
                  }

                  var8.put("mode", var64);
                  break;
               case ENGAGE:
                  Matcher var97 = Pattern.compile("^make sure (.+?) (?:doesn'?t|does not|won'?t|will not) (?:live|survive)\\b.*$").matcher(var6);
                  Matcher var31 = Pattern.compile("^(?:make )?(it|him|her|them|that|this) stop moving\\b.*$").matcher(var6);
                  Matcher var32 = Pattern.compile("^put ((?:this|that|the|a|an) (?:zombie|zed|hostile|enemy|infected|walker)\\b.*?) down(?: for good)?$")
                     .matcher(var6);
                  String var63 = cleanPhrase(
                        var97.matches()
                           ? var97.group(1)
                           : (
                              var31.matches()
                                 ? var31.group(1)
                                 : (
                                    var32.matches()
                                       ? var32.group(1)
                                       : tail(var6, "engage", "attack", "kill", "unalive", "take down", "put down", "take care of", "deal with", "handle")
                                 )
                           )
                     )
                     .replaceFirst(" (?:now|for good)$", "");
                  if (var63.isEmpty()) {
                     return null;
                  }

                  var8.put("target", var63);
                  break;
               case JOB:
                  if (var6.matches("^start hauling(?: supplies)?\\b.*")) {
                     var8.put("mode", "hauler");
                  } else {
                     if (!var6.equals("take over cooking duty") && !var6.equals("i need you as the cook here") && !var6.equals("i need you as a cook here")) {
                        return null;
                     }

                     var8.put("mode", "cook");
                  }
                  break;
               case COOK:
                  String var61 = tail(var6, "cook");
                  Matcher var34 = Pattern.compile(
                        "^(.+?) and give (\\d+|one|two|three|four|five|six|seven|eight|nine|ten) to (.+?) and (\\d+|one|two|three|four|five|six|seven|eight|nine|ten) to (.+)$"
                     )
                     .matcher(var61);
                  if (var34.matches()) {
                     String var35 = quantity(var8, var34.group(1));
                     int var36 = number(var34.group(2));
                     int var100 = number(var34.group(4));
                     if (var35.isEmpty() || var36 < 1 || var100 < 1 || var36 + var100 != var8.getInt("quantity")) {
                        return null;
                     }

                     var8.put("item", var35)
                        .put(
                           "deliveries",
                           new JSONArray()
                              .put(new JSONObject().put("target", cleanPhrase(var34.group(3))).put("quantity", var36))
                              .put(new JSONObject().put("target", cleanPhrase(var34.group(5))).put("quantity", var100))
                        );
                  } else {
                     if (var61.startsWith("me ")) {
                        var8.put("target", "me");
                        var61 = var61.substring(3).trim();
                     }

                     int var98 = var61.lastIndexOf(" and give it to ");
                     int var99 = var61.lastIndexOf(" for ");
                     if (var98 > 0) {
                        var8.put("target", cleanPhrase(var61.substring(var98 + 16)));
                        var61 = var61.substring(0, var98).trim();
                     } else if (var99 > 0) {
                        var8.put("target", cleanPhrase(var61.substring(var99 + 5)));
                        var61 = var61.substring(0, var99).trim();
                     }

                     var61 = quantity(var8, var61);
                     if (var61.isEmpty()) {
                        return null;
                     }

                     var8.put("item", var61);
                  }
                  break;
               case CRAFT:
                  JSONObject var33 = craftOrder(var6);
                  if (var33 == null) {
                     return null;
                  }

                  var33.put("actor", var4);
                  var8 = var33;
                  break;
               case GUARD_CONFIG:
                  if (var6.matches("^start (?:your|the) patrol route$")) {
                     var8.put("mode", "patrol");
                  } else {
                     Matcher var37 = Pattern.compile("^(?:set|change|assign|use) (.+?) as (?:your |the |a )?guard post$").matcher(var6);
                     if (!var37.matches()) {
                        return null;
                     }

                     var8.put("mode", "post").put("location", cleanPhrase(var37.group(1)));
                  }
                  break;
               case FARM:
                  if (!var6.matches("^(?:stop|quit|cease) farming\\b.*")
                     && !var6.matches("^stop working (?:the )?farm(?: for now)?$")
                     && !var6.equals("turn farming off")) {
                     if (!var6.matches("^start (?:working )?(?:on )?(?:the )?farm\\b.*")) {
                        return null;
                     }

                     var8.put("mode", "on");
                  } else {
                     var8.put("mode", "off");
                  }
                  break;
               case LUMBER:
                  if (var6.matches("^(?:stop|quit|cease) (?:logging|cutting (?:wood|trees?))\\b.*")) {
                     var8.put("mode", "off");
                  } else if (var6.matches("^start chopping trees(?: for (?:the )?base)?$")) {
                     var8.put("mode", "on");
                  } else {
                     if (!var6.matches("^(?:set|switch) your lumber work to (?:saw logs into planks|sawing logs)$")) {
                        return null;
                     }

                     var8.put("mode", "saw_logs");
                  }
                  break;
               case STORAGE:
                  Matcher var38 = Pattern.compile("^(?:set (.+?) to hold (.+)|assign (.+?) to (.+?) storage|make (.+?) (?:a|an) (.+?) storage container)$")
                     .matcher(var6);
                  if (var38.matches()) {
                     String var39 = var38.group(1) != null ? var38.group(1) : (var38.group(3) != null ? var38.group(3) : var38.group(5));
                     String var40 = var38.group(2) != null ? var38.group(2) : (var38.group(4) != null ? var38.group(4) : var38.group(6));
                     var8.put("source", var39).put("mode", "roles").put("item", cleanPhrase(var40));
                  } else {
                     boolean var101 = var6.matches("^(?:let|allow|permit) everyone (?:to )?take from\\b.*");
                     String var59 = var6.replaceFirst("^(?:let|allow|permit) everyone (?:to )?take from ", "")
                        .replaceFirst("^(?:nobody|no one) takes? from ", "")
                        .replaceFirst("^(?:protect|lock) ", "");
                     var59 = stripLead(cleanPhrase(var59), "this", "that", "the");
                     if (var59.isEmpty()) {
                        return null;
                     }

                     var8.put("source", var59).put("mode", var101 ? "allow_taking" : "protect");
                  }
                  break;
               case LOADOUT:
                  JSONObject var21 = unequipOrder(var6);
                  if (var21 == null) {
                     var21 = storageLoadoutOrder(var6);
                  }

                  if (var21 != null) {
                     var21.put("actor", var4);
                     var8 = var21;
                  } else {
                     String var56;
                     if (var6.matches("^(?:get|grab|fetch|retrieve|take)\\b.+\\band (?:equip|wear|use) (?:it|them)$")) {
                        var56 = tail(var6, "get", "grab", "fetch", "retrieve", "take").replaceFirst("\\s+and (?:equip|wear|use) (?:it|them)$", "");
                     } else {
                        var56 = tail(var6, "gear up", "equip", "wear", "wield", "use");
                     }

                     boolean var22 = var56.startsWith("this ") || var56.startsWith("my ");
                     int var23 = var56.lastIndexOf(" from ");
                     if (var23 > 0) {
                        var8.put("source", storageAlias(cleanPhrase(var56.substring(var23 + 6))));
                        var56 = var56.substring(0, var23).trim();
                     }

                     if (var22 && var8.getString("source").isEmpty()) {
                        var8.put("source", "me");
                     }

                     var56 = var56.replaceFirst("\\s+you (?:have|carry)(?: on you)?$", "").replaceFirst("\\s+in your (?:inventory|bag|backpack)$", "");
                     var56 = stripLead(var56, "with", "this", "that", "these", "those", "my", "your", "an", "a", "the");
                     Matcher var24 = Pattern.compile(
                           "^(.+?) and (\\d+|one|two|three|four|five|six|seven|eight|nine|ten) compatible (?:mags?|magazines?|clips?)$"
                        )
                        .matcher(var56);
                     if (var24.matches()) {
                        var8.put("quantity", number(var24.group(2)));
                        var56 = cleanPhrase(var24.group(1));
                     }

                     if (var56.isEmpty()) {
                        return null;
                     }

                     var8.put("mode", "equip").put("item", var56);
                  }
                  break;
               case CONSUME:
                  String var25 = var6.startsWith("drink ") || var6.equals("drink") || var6.matches("^have (?:a|some) drink\\b.*")
                     ? "drink"
                     : (!var6.startsWith("eat ") && !var6.equals("eat") ? "medicine" : "eat");
                  String var55 = var25.equals("medicine")
                     ? tail(var6, "take medicine", "use medicine")
                     : (var25.equals("drink") && var6.startsWith("have ") ? "water" : tail(var6, var25));
                  if (var25.equals("medicine") && var55.isEmpty()) {
                     var55 = stripLead(tail(var6, "take", "use", "swallow", "have"), "your", "some", "a", "an", "the");
                  }

                  if (var25.equals("eat") && var55.matches("(?:some|anything|something)(?: safe)?(?: and)? filling")) {
                     var55 = "filling";
                  }

                  if (var25.equals("drink") && var55.startsWith("from ")) {
                     var8.put("source", cleanPhrase(var55.substring(5)));
                     var55 = "water";
                  }

                  if (var25.equals("drink") && var55.isEmpty()) {
                     var55 = "water";
                  }

                  if (var55.isEmpty()) {
                     return null;
                  }

                  var8.put("mode", var25).put("item", cleanItemPhrase(var55));
                  break;
               case READ:
                  String var53 = tail(var6, "read");
                  int var26 = var53.lastIndexOf(" from ");
                  if (var26 > 0) {
                     var8.put("source", storageAlias(cleanPhrase(var53.substring(var26 + 6))));
                     var53 = var53.substring(0, var26).trim();
                  }

                  var53 = stripLead(var53, "this", "that", "a", "an", "the");
                  if (var53.matches(".*\\bvol\\.? \\d+ book$")) {
                     var53 = var53.substring(0, var53.length() - 5);
                  }

                  if (var53.isEmpty()) {
                     return null;
                  }

                  var8.put("item", var53);
                  break;
               case TREAT:
                  if (var6.matches("^(?:look after|help) me\\b.*\\b(?:bleed(?:ing)?|injured|hurt)\\b.*")) {
                     var8.put("mode", "all").put("target", "me");
                  } else {
                     String var52 = cleanPhrase(tail(var6, "patch", "treat", "heal", "bandage"));
                     if (var52.endsWith(" up")) {
                        var8.put("mode", "all").put("target", cleanPhrase(var52.substring(0, var52.length() - 3)));
                     } else {
                        Matcher var95 = Pattern.compile("^(?:(.+?)(?:'s|s')|his|her|their|my|your) (.+)$").matcher(var52);
                        if (!var95.matches()) {
                           return null;
                        }

                        String var96 = var95.group(1);
                        var8.put("mode", "body_part")
                           .put("location", cleanPhrase(var95.group(2)))
                           .put("target", var96 != null ? var96 : (var52.startsWith("my ") ? "me" : "self"));
                     }
                  }
                  break;
               case CHORE:
                  if (var6.matches("^(?:take|move|remove) (?:all )?(?:the )?corpses?.*")) {
                     var8.put("mode", "remove_corpses");
                  } else if (var6.startsWith("secure ")) {
                     var8.put("mode", "secure");
                  } else if (var6.startsWith("fill ")) {
                     var8.put("mode", "fill_water").put("item", cleanItemPhrase(tail(var6, "fill")));
                  } else if (var6.startsWith("wring ")) {
                     var8.put("mode", "wring_clothes").put("item", cleanItemPhrase(tail(var6, "wring")));
                  } else if (var6.matches("^wash (?:yourself|your body|up)$")) {
                     var8.put("mode", "wash_self");
                  } else {
                     if (!var6.startsWith("wash ")) {
                        return null;
                     }

                     String var51 = tail(var6, "wash").replaceFirst("^(?:your|the) ", "");
                     var8.put("mode", "wash_clothes").put("item", cleanItemPhrase(var51));
                  }
                  break;
               case MAINTAIN:
                  String var50 = tail(var6, "maintain", "check gear", "check", "top up", "count");
                  String var27 = var6.contains("all") || var6.contains(" gear")
                     ? "all"
                     : (
                        var6.contains("ammo")
                              || var6.contains("ammunition")
                              || var6.contains("magazine")
                              || var6.contains("rounds")
                              || var6.contains("bullets")
                           ? "ammo"
                           : (!var6.contains("battery") && !var6.contains("radio") && !var6.contains("flashlight") ? "inspect" : "battery")
                     );
                  var8.put("mode", var27);
                  if (var6.matches("^check how many (?:rounds|bullets|magazines?) you(?:'re| are) carrying$")) {
                     var50 = "";
                  }

                  if (!var50.isEmpty() && !var50.equals("all") && !var50.equals("all my gear") && !var50.equals("my gear")) {
                     var8.put("item", var50);
                  }
                  break;
               case RESUPPLY:
                  String var44 = tail(
                     var6, "load up", "fill up", "top up ammo", "top up", "resupply", "replenish", "restock", "refill", "load", "fill", "reload", "charge"
                  );
                  Matcher var28 = Pattern.compile("^(.*?)\\s+and (?:bring|give|hand|take|deliver) (?:it|them|the mags?|the magazines?)?\\s*(?:back )?to (.+)$")
                     .matcher(var44);
                  if (var28.matches()) {
                     var8.put("target", cleanPhrase(var28.group(2)));
                     var44 = var28.group(1).trim();
                  }

                  if (var44.endsWith(" and come back to me")) {
                     var8.put("target", "me");
                     var44 = var44.substring(0, var44.length() - " and come back to me".length()).trim();
                  }

                  var44 = var44.replaceAll(
                        "\\s+(?:with|using) (?:(?:the|some|matching|compatible) )?(?:[\\w.]+ )?(?:bullets?|rounds?|ammo|ammunition)\\b(?=\\s+(?:from|in|at)\\b|$)",
                        ""
                     )
                     .replaceFirst("\\b(magazines?|mags?|clips?) up\\b", "$1")
                     .trim();
                  int var29 = Math.max(Math.max(var44.lastIndexOf(" from "), var44.lastIndexOf(" in ")), var44.lastIndexOf(" at "));
                  if (var29 > 0) {
                     int var30 = var44.startsWith(" from ", var29) ? 6 : 4;
                     var8.put("source", storageAlias(cleanPhrase(var44.substring(var29 + var30))));
                     var44 = var44.substring(0, var29).trim();
                  }

                  var44 = quantity(var8, var44);
                  var44 = var44.replaceFirst("\\s+((?:that|which) )?you (?:have|carry|are carrying|hold)(?: on you)?$", "").trim();
                  var44 = var44.replaceFirst("^(?:all |every |the |my |your )*", "").trim();
                  var44 = var44.replaceFirst("^(?:magazines?|mags?|clips?) for (?:the )?", "").trim();
                  if (var44.endsWith(" magazines")) {
                     var44 = var44.substring(0, var44.length() - " magazines".length()).trim();
                  } else if (var44.endsWith(" magazine")) {
                     var44 = var44.substring(0, var44.length() - " magazine".length()).trim();
                  } else if (var44.endsWith(" mags")) {
                     var44 = var44.substring(0, var44.length() - " mags".length()).trim();
                  } else if (var44.endsWith(" mag")) {
                     var44 = var44.substring(0, var44.length() - " mag".length()).trim();
                  } else if (var44.endsWith(" clips")) {
                     var44 = var44.substring(0, var44.length() - " clips".length()).trim();
                  } else if (var44.endsWith(" clip")) {
                     var44 = var44.substring(0, var44.length() - " clip".length()).trim();
                  }

                  if (Arrays.asList(
                        "magazines",
                        "magazine",
                        "mags",
                        "mag",
                        "clips",
                        "clip",
                        "all",
                        "them",
                        "these",
                        "those",
                        "it",
                        "ammo",
                        "ammunition",
                        "rounds",
                        "bullets",
                        "shells"
                     )
                     .contains(var44)) {
                     var44 = "";
                  }

                  if (!var44.isEmpty()) {
                     var8.put("item", var44);
                  }
                  break;
               case ENTER_VEHICLE:
                  var8.put("mode", !var6.startsWith("drive ") && !var6.contains("driver") && !var6.contains("wheel") ? "passenger" : "driver");
                  String var42 = cleanPhrase(
                        tail(
                           var6,
                           "enter vehicle",
                           "get inside",
                           "get into",
                           "get in",
                           "hop in",
                           "climb in",
                           "get behind the wheel of",
                           "take the wheel of",
                           "take this wheel of",
                           "take that wheel of",
                           "get behind",
                           "get to",
                           "go to",
                           "drive"
                        )
                     )
                     .replaceFirst("(?:^|\\s+)and take (?:the )?wheel$", "")
                     .replaceFirst(
                        "(?:'s)?(?:\\s+)?(?:as (?:(?:the|a) )?(?:driver|passenger)|(?:(?:in|on|into|at|to) )?(?:the )?(?:driver(?:'s)?|passenger|front|back|rear) seat)\\w*$",
                        ""
                     )
                     .trim();
                  var42 = stripLead(var42, "the", "a", "an");
                  if (!var42.isEmpty()) {
                     var8.put("target", var42);
                  }
                  break;
               case FOLLOW_VEHICLE:
                  var8.put("target", "me");
                  break;
               case SPEED:
                  String var9 = var6.contains("slower") || var6.contains("slow")
                     ? "slow"
                     : (!var6.contains("faster") && !var6.contains("fast") ? (var6.contains("normal") ? "normal" : "") : "fast");
                  if (var9.isEmpty()) {
                     return null;
                  }

                  var8.put("mode", var9);
                  break;
               case STATUS:
                  var8.put(
                     "mode",
                     var6.contains("health") || var6.contains("injur") || var6.contains("needs")
                        ? "health"
                        : (
                           var6.contains("stock") || var6.contains("supplies")
                              ? "stock"
                              : (
                                 var6.contains("loadout") || var6.contains("gear") || var6.contains("ammo")
                                    ? "loadout"
                                    : (
                                       var6.contains("safehouse") || var6.contains("resident") || var6.contains("jobs")
                                          ? "safehouse"
                                          : (!var6.contains("yourself") && !var6.contains("your status") ? "order" : "self")
                                    )
                              )
                        )
                  );
                  break;
               default:
                  return null;
            }

            if (implausibleReading(var7, var8, var6)) {
               return null;
            } else {
               try {
                  return fromJson(var8);
               } catch (RuntimeException var41) {
                  lastFastOrderFailure = var7 + ": " + var41.getMessage() + " " + var8;
                  return null;
               }
            }
         }
      }
   }

   private static JSONObject namedLootOrder(String var0) {
      if (!var0.startsWith("search ")
         && !var0.startsWith("loot ")
         && !var0.startsWith("scavenge ")
         && !var0.startsWith("comb ")
         && !var0.startsWith("sweep ")
         && !var0.startsWith("find ")
         && !var0.startsWith("look for ")) {
         return null;
      } else {
         String var1 = var0;
         String var2 = "";
         Matcher var3 = Pattern.compile("^(.+?) (?:and(?: then)?|then) (?:bring|give|take|deliver|hand) (?:it|them|the items?)(?: back)? to (.+)$")
            .matcher(var0);
         if (var3.matches()) {
            var1 = var3.group(1);
            var2 = cleanPhrase(var3.group(2));
         } else {
            Matcher var4 = Pattern.compile("^(.+?) (?:and(?: then)?|then) bring (?:it|them) back$").matcher(var0);
            if (var4.matches()) {
               var1 = var4.group(1);
               var2 = "me";
            }
         }

         String var9 = "";
         Matcher var6 = Pattern.compile("^(?:search|loot|scavenge|comb|sweep) ((?:this|that|the|our) (?:house|building)) for (.+)$").matcher(var1);
         String var5;
         if (var6.matches()) {
            var9 = var6.group(1);
            var5 = var6.group(2);
         } else {
            Matcher var7 = Pattern.compile("^(?:find|search for|look for) (.+?)(?: (?:in|inside) ((?:this|that|the|our) (?:house|building)))?$").matcher(var1);
            if (!var7.matches()) {
               return null;
            }

            var5 = var7.group(1);
            if (var7.group(2) != null) {
               var9 = var7.group(2);
            }
         }

         if (!exactLootFilter(cleanItemPhrase(var5.replaceFirst("\\s+and report(?: what you found)?$", ""))).isEmpty()) {
            return null;
         } else {
            JSONObject var10 = blank(LLMActionProposal.Type.LOOT).put("mode", "item").put("target", var2).put("location", var9);
            String var8 = quantity(var10, var5);
            return specificWorkflowItem(var8) && !workflowConjunction(var2) ? var10.put("item", var8) : null;
         }
      }
   }

   private static JSONObject unequipOrder(String var0) {
      Matcher var1 = Pattern.compile("^(?:take off|unequip|remove) (.+)$|^take (.+) off$").matcher(var0);
      if (!var1.matches()) {
         return null;
      } else {
         String var2 = stripLead(var1.group(1) != null ? var1.group(1) : var1.group(2), "your", "the", "a", "an");
         return specificWorkflowItem(var2)
               && !var2.matches("^(?:my|his|her|their)\\b.*")
               && !var2.matches(".*\\b(?:corpse|corpses|bodies|zombies?|vehicle|car|truck)\\b.*")
               && !var2.equals("body")
               && !var2.matches(".*\\b(?:from|off|out|in|into|to)\\b.*")
            ? blank(LLMActionProposal.Type.LOADOUT).put("mode", "unequip").put("item", var2)
            : null;
      }
   }

   private static JSONObject storageLoadoutOrder(String var0) {
      if (!var0.startsWith("stow ") && !var0.startsWith("put ") && !var0.startsWith("store ")) {
         return null;
      } else {
         Matcher var1 = Pattern.compile(
               "^(stow|put|store) (.+?)(?: away| back)? (?:in|into|at|to) (.+?)(?: (?:and(?: then)?|then) (?:equip|wear|wield) (.+))?$"
            )
            .matcher(var0);
         if (!var1.matches()) {
            return null;
         } else {
            boolean var2 = var1.group(4) != null;
            if (!var2 && !var1.group(1).equals("stow") && !var1.group(2).startsWith("your ") && !var0.matches("^.+ back (?:in|into|at|to) .+$")) {
               return null;
            } else {
               String var3 = stripLead(var1.group(2), "your", "the", "a", "an");
               String var4 = storageAlias(cleanPhrase(var1.group(3)));
               if (specificWorkflowItem(var3) && !var4.isEmpty() && !workflowConjunction(var4)) {
                  JSONObject var5 = blank(LLMActionProposal.Type.LOADOUT).put("mode", var2 ? "swap" : "stow").put("destination", var4);
                  if (!var2) {
                     return var5.put("item", var3);
                  } else {
                     String var6 = var1.group(4);
                     int var7 = var6.lastIndexOf(" from ");
                     if (var7 > 0) {
                        String var8 = storageAlias(cleanPhrase(var6.substring(var7 + 6)));
                        if (var8.isEmpty() || workflowConjunction(var8)) {
                           return null;
                        }

                        var5.put("source", var8);
                        var6 = var6.substring(0, var7);
                     }

                     var6 = stripLead(var6, "your", "the", "a", "an");
                     return !specificWorkflowItem(var6) ? null : var5.put("item", var6).put("target", var3);
                  }
               } else {
                  return null;
               }
            }
         }
      }
   }

   private static JSONObject craftOrder(String var0) {
      String var1 = tail(var0, "craft", "assemble", "produce", "make");
      if (var1.isEmpty()) {
         return null;
      } else {
         JSONObject var2 = blank(LLMActionProposal.Type.CRAFT);
         Matcher var3 = Pattern.compile(
               "^(.+?) (?:and(?: then)?|then) (?:store|stow|put) (?:the )?(?:results|outputs|items|it|them)(?: (?:in|into|at|to) (.+))?$"
            )
            .matcher(var1);
         if (var3.matches()) {
            var1 = var3.group(1);
            if (var3.group(2) != null) {
               String var4 = storageAlias(cleanPhrase(var3.group(2)));
               if (var4.isEmpty() || workflowConjunction(var4)) {
                  return null;
               }

               var2.put("destination", var4);
            }
         }

         Matcher var6 = Pattern.compile("^(.+?) (?:(?:using|with) .+? from|from) (.+)$").matcher(var1);
         if (var6.matches()) {
            var1 = var6.group(1);
            String var5 = storageAlias(cleanPhrase(var6.group(2)));
            if (var5.isEmpty() || workflowConjunction(var5)) {
               return null;
            }

            var2.put("source", var5);
         }

         String var7 = quantity(var2, var1);
         return !var2.getBoolean("all") && specificWorkflowItem(var7) ? var2.put("item", var7) : null;
      }
   }

   private static boolean specificWorkflowItem(String var0) {
      return !var0.isEmpty()
         && !var0.matches("it|them|this|that|these|those|something|anything|items?")
         && !var0.matches("^-?\\d+\\s+.*")
         && !workflowConjunction(var0);
   }

   private static boolean workflowConjunction(String var0) {
      return var0.matches(
         "(?s).*\\b(?:and then|then|also|after that|and)\\s+(?:please\\s+)?(?:come back|return|move|wait|stay|regroup|cook|craft|assemble|produce|make|reload|loot|scout|guard|patrol|drive|follow|farm|chop|change|assign|attack|engage|kill|rest|sleep|equip|wear|wield|stow|swap|store|put|fetch|retrieve|bring|get|grab|give|deliver|take|hand|pass|transfer|search|find)\\b.*"
      );
   }

   private static String exactLootFilter(String var0) {
      String var1 = var0.trim().toLowerCase(Locale.ROOT);
      switch (var1) {
         case "food":
         case "groceries":
            return "food";
         case "medical":
         case "medicine":
         case "medical supplies":
            return "medical";
         case "combat":
         case "weapons":
         case "ammo":
         case "ammunition":
            return "combat";
         case "crafting":
         case "crafting materials":
         case "materials":
         case "tools":
            return "crafting";
         case "clothing":
         case "clothes":
            return "clothing";
         case "books":
         case "literature":
            return "books";
         default:
            return "";
      }
   }

   public static String lastFastOrderFailure() {
      return lastFastOrderFailure;
   }

   static int actionClauseCount(String var0) {
      int var1 = 0;

      for (String var5 : actionClauses(var0)) {
         if (likelyOrderClause(var5)) {
            var1++;
         }
      }

      return var1;
   }

   static boolean hasSingleActionRequest(String var0) {
      return actionClauseCount(var0) == 1;
   }

   private static String singleActionClause(String var0) {
      if (hasCompoundConjunction(var0)) {
         return null;
      } else {
         String var1 = null;

         for (String var5 : actionClauses(var0)) {
            if (likelyOrderClause(var5)) {
               if (var1 != null) {
                  return null;
               }

               var1 = var5;
            }
         }

         return var1;
      }
   }

   static boolean hasCompoundConjunction(String var0) {
      if (var0 == null) {
         return false;
      } else {
         for (String var4 : actionClauses(var0)) {
            if (likelyOrderClause(var4)) {
               String var5 = var4.toLowerCase(Locale.ROOT);
               String var6 = orderText(var5);
               if (!var6.matches("^find (?:a|an|the) bed and (?:go to )?sleep$")
                  && !var6.matches(
                     "^(?:stop|quit|cease) (?:looting|searching|scavenging)(?: now)? (?:and|then|and then) (?:come back|return|get back|come here|head back)(?: here| to me| now)?$"
                  )) {
                  if (var6.startsWith("tell ") || var6.startsWith("ask ")) {
                     int var7 = var6.indexOf(" to ");
                     if (var7 > 4 && var7 < 80) {
                        var6 = orderText(var6.substring(var7 + 4));
                     }
                  }

                  if (workflowConjunction(var6)) {
                     if (namedLootOrder(var6) != null || storageLoadoutOrder(var6) != null || craftOrder(var6) != null) {
                        continue;
                     }

                     if (var6.matches("^(?:craft|assemble|produce|stow|swap|find|search for|look for)\\b.*")
                        || var6.matches("^(?:search|loot|scavenge|comb|sweep) (?:this|that|the|our) (?:house|building) for .*")
                        || var6.matches("^(?:put|store) .+\\b(?:back|your|equip|wear|wield)\\b.*")) {
                        return true;
                     }
                  }

                  if (!var5.matches(".*\\bhold (?:your )?fire and (?:stay|remain|be) (?:aggressive|defensive|passive)\\b.*")
                     && var5.matches(
                        "(?s).*\\b(?:and then|then|also|after that|and)\\s+(?:please\\s+)?(?:come back|return|move|wait|stay|regroup|cook|reload|loot|scout|guard|patrol|drive|follow|farm|chop|change|assign|attack|engage|kill|rest|sleep|craft|assemble|produce|make|stow|swap)\\b.*"
                     )) {
                     return true;
                  }
               }
            }
         }

         return false;
      }
   }

   private static String[] actionClauses(String var0) {
      return var0 != null && !var0.trim().isEmpty()
         ? normalizeTopicalGroundStore(var0).trim().split("(?i)\\s*(?:[!?;]+|(?<!\\bvol)\\.\\s+)\\s*")
         : new String[0];
   }

   private static String normalizeTopicalGroundStore(String var0) {
      String var1 = var0.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceFirst("[.!?]+$", "");
      Matcher var2 = Pattern.compile(
            "^(these|those) (.+?) (?:on|off|from) (?:the )?(?:ground|floor)(?: too)?\\s*,\\s*(?:store|put) them(?: (?:at|in|into|to) (.+))?$"
         )
         .matcher(var1);
      return var2.matches() ? "store " + var2.group(1) + " " + var2.group(2) + " from ground" + (var2.group(3) == null ? "" : " in " + var2.group(3)) : var0;
   }

   private static boolean likelyOrderClause(String var0) {
      if (var0 != null && !var0.trim().isEmpty()) {
         String var1 = commandPreamble(var0.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
         if (!isHypothetical(var1) && (!asksForInformation(var1) || var1.matches("^what are you doing(?: right now)?\\??$"))) {
            if (suggestedTypeClause(var0) != null) {
               return true;
            } else {
               String var2 = var0.trim()
                  .toLowerCase(Locale.ROOT)
                  .replaceAll("\\bpickup\\b", "pick up")
                  .replaceFirst("^eqip\\b", "equip")
                  .replaceAll("\\s+", " ");
               if (var2.matches("^(?:tolong )?(?:ambil|ambilkan|bawa|bawakan|pakai|gunakan|kenakan)\\b.*")) {
                  return true;
               } else {
                  var2 = commandPreamble(var2);
                  var2 = addressOrCommand(var2);

                  for (String var6 : new String[]{"can you ", "could you ", "would you ", "will you ", "can u ", "could u ", "can yu ", "could yu "}) {
                     if (var2.startsWith(var6)) {
                        var2 = var2.substring(var6.length()).trim();
                        break;
                     }
                  }

                  var2 = var2.replaceFirst("^(?:i (?:need|want) you|you need) to\\s+", "");
                  if (var2.startsWith("tell ") || var2.startsWith("ask ")) {
                     int var11 = var2.indexOf(" to ");
                     if (var11 > 4 && var11 < 80) {
                        var2 = var2.substring(var11 + 4).trim();
                     }
                  }

                  var2 = normalizeOrderDialect(stripGoActionPrefix(cleanCommandEnd(commandPreamble(var2))));
                  if (var2.matches("^(?:make sure|take care of|deal with|handle)\\b.+")) {
                     return true;
                  } else if (var2.matches("^(?:have|get|make) \\w+ (?:to )?(?:follow|come|wait|stay|go|guard|watch|help)\\b.*")) {
                     return true;
                  } else if (var2.matches(
                     "^keep (?:this|that|the|our) .+ off[- ]limits\\b.*|^(?:out of|outta) (?:the |this |that |my |our )?(?:vehicle|car|truck|van)\\b.*"
                  )) {
                     return true;
                  } else if (localizedOrderClause(var2)) {
                     return true;
                  } else {
                     for (String var15 : ORDER_VERBS) {
                        if (var2.equals(var15) || var2.startsWith(var15 + " ")) {
                           return true;
                        }
                     }

                     return typoVerb(var2) != null;
                  }
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   static String typoVerb(String var0) {
      String[] var1 = var0.split(" ");
      String var2 = var1[0];
      if (var2.isEmpty()) {
         return null;
      } else if (SHORT_TYPOS.containsKey(var2)) {
         return SHORT_TYPOS.get(var2);
      } else {
         if (!NEAR_VERB_WORDS.contains(var2)) {
            for (String var6 : ORDER_VERBS) {
               if (!var6.contains(" ") && var6.charAt(0) == var2.charAt(0) && !var6.equals(var2)) {
                  if (var6.length() >= 4 && var2.length() >= 4 && oneTypo(var2, var6)) {
                     return var6;
                  }

                  if (var6.length() < 4 && var2.length() == var6.length() + 1 && var2.charAt(1) == var2.charAt(0) && var2.substring(1).equals(var6)) {
                     return var6;
                  }

                  if (var6.length() < 4
                     && var2.length() == var6.length() + 1
                     && var2.startsWith(var6)
                     && var2.charAt(var6.length()) == var6.charAt(var6.length() - 1)) {
                     return var6;
                  }
               }
            }
         }

         for (String var13 : ORDER_VERBS) {
            String[] var7 = var13.split(" ");
            if (var7.length >= 2 && var1.length >= var7.length) {
               int var8 = 0;

               for (int var9 = 0; var9 < var7.length && var8 < 2; var9++) {
                  if (!var1[var9].equals(var7[var9])) {
                     var8 += var1[var9].length() >= 3
                           && var7[var9].length() >= 3
                           && var1[var9].charAt(0) == var7[var9].charAt(0)
                           && oneEdit(var1[var9], var7[var9])
                        ? 1
                        : 2;
                  }
               }

               if (var8 == 1) {
                  return var13;
               }
            }
         }

         return null;
      }
   }

   private static boolean oneEdit(String var0, String var1) {
      if (var0.length() == var1.length() + 1) {
         for (int var5 = 1; var5 < var0.length(); var5++) {
            if ((var0.substring(0, var5) + var0.substring(var5 + 1)).equals(var1)) {
               return true;
            }
         }

         return false;
      } else if (var0.length() + 1 == var1.length()) {
         return oneEdit(var1, var0);
      } else if (var0.length() != var1.length()) {
         return false;
      } else {
         int var2 = -1;
         int var3 = 0;

         for (int var4 = 0; var4 < var0.length(); var4++) {
            if (var0.charAt(var4) != var1.charAt(var4)) {
               if (var2 < 0) {
                  var2 = var4;
               }

               var3++;
            }
         }

         return var3 == 1
            || var3 == 2
               && var2 + 1 < var0.length()
               && var0.charAt(var2) == var1.charAt(var2 + 1)
               && var0.charAt(var2 + 1) == var1.charAt(var2)
               && var0.substring(var2 + 2).equals(var1.substring(var2 + 2));
      }
   }

   private static boolean oneTypo(String var0, String var1) {
      if (var0.length() == var1.length() + 1 && !var0.endsWith("s")) {
         for (int var6 = 1; var6 < var0.length(); var6++) {
            if (var0.charAt(var6) == var0.charAt(var6 - 1) && (var0.substring(0, var6) + var0.substring(var6 + 1)).equals(var1)) {
               return true;
            }
         }

         return false;
      } else if (var0.length() + 1 == var1.length()) {
         for (int var5 = 1; var5 < var1.length(); var5++) {
            if ((var1.substring(0, var5) + var1.substring(var5 + 1)).equals(var0)) {
               return true;
            }
         }

         return false;
      } else if (var0.length() != var1.length()) {
         return false;
      } else {
         int var2 = -1;
         int var3 = 0;

         for (int var4 = 0; var4 < var0.length(); var4++) {
            if (var0.charAt(var4) != var1.charAt(var4)) {
               if (var2 < 0) {
                  var2 = var4;
               }

               var3++;
            }
         }

         return var3 == 2
            && var2 + 1 < var0.length()
            && var0.charAt(var2) == var1.charAt(var2 + 1)
            && var0.charAt(var2 + 1) == var1.charAt(var2)
            && var0.substring(var2 + 2).equals(var1.substring(var2 + 2));
      }
   }

   static boolean localizedOrderClause(String var0) {
      String var1 = var0 == null ? "" : var0.trim().toLowerCase(Locale.ROOT).replaceFirst("[.!。！]+$", "").trim();
      return !var1.isEmpty()
            && !var1.endsWith("?")
            && !var1.endsWith("？")
            && !var1.startsWith("もし")
            && !var1.matches("^(?:jos|se|если)(?=$|[^\\p{L}\\p{N}]).*")
         ? var1.matches("^(?:seuraa|odota|tuo|hae|nouda|ota|poimi|säilytä|hyökkää|aja|mene|tule|tutki|lataa|varusta|nuku)(?=$|[^\\p{L}\\p{N}]).*")
            || var1.matches("^(?:seguimi|aspetta|portami|prendi|raccogli|riponi|attacca|guida|entra|esci|dormi|equipaggia|ricarica)(?=$|[^\\p{L}\\p{N}]).*")
            || var1.matches("^(?:siga|espere|traga|pegue|recolha|guarde|ataque|dirija|entre|saia|durma|equipe|recarregue)(?:-me)?(?=$|[^\\p{L}\\p{N}]).*")
            || var1.matches("^(?:следуй|подожди|принеси|возьми|подбери|убери|атакуй|веди|войди|выйди|спи|перезаряди)(?=$|[^\\p{L}\\p{N}]).*")
            || var1.matches(".*(?:ついてきて|待って|持ってきて|取ってきて|拾って|装備して|攻撃して|守って|運転して|調べて|保管して|治療して)(?:ください|くれ)?$")
         : false;
   }

   private static String orderText(String var0) {
      var0 = normalizeOrderDialect(commandPreamble(var0));
      var0 = addressOrCommand(var0);

      for (String var4 : new String[]{"can you ", "could you ", "would you ", "will you "}) {
         if (var0.startsWith(var4)) {
            var0 = var0.substring(var4.length()).trim();
            if (var0.startsWith("please ")) {
               var0 = var0.substring(7).trim();
            }
            break;
         }
      }

      return normalizeOrderDialect(stripGoActionPrefix(cleanCommandEnd(var0)));
   }

   private static String normalizeOrderDialect(String var0) {
      return var0.replaceFirst("^drops\\b", "drop")
         .replaceFirst("^loads\\b", "load")
         .replaceFirst(
            "^(take|grab|fetch|retrieve) to (?=.{0,100}\\b(?:magazines?|mags?|clips?|rounds?|bullets?|shells?|bandages?|bottles?|cans?|boxes?|logs?|planks?|books?|nails?|pills?|tablets?|batteries) (?:from|out of) .+$)",
            "$1 two "
         )
         .replaceAll("\\b(?:u|yu)\\b", "you")
         .replaceAll("\\bur\\b", "your")
         .replaceAll("\\bammos\\b", "ammo")
         .replaceAll("\\bgimme\\b", "give me")
         .replaceAll("\\blemme\\b", "let me");
   }

   private static String commandPreamble(String var0) {
      String var1;
      do {
         var1 = var0;
         String var3 = var0.replaceFirst("^[-\\u2013\\u2014\\u2022]\\s+", "").trim();
         String var4 = var3.replaceFirst("^(?:no[,:]?\\s+)?i (?:mean|meant)[,:]?\\s+", "").trim();
         String var5 = var4.replaceFirst("^\\*[^*]{1,80}\\*\\s*[,:.-]?\\s*", "").trim();
         String var6 = var5.replaceFirst(
               "^(?:(?:please|pls|plz|pleas|plese|pleese|pleeze|hey|yo|u|here|ok|okay|alright|all right|right|well|fine|yeah|yes|then|now)(?:[,:-]+)?\\s+)", ""
            )
            .trim();
         String var7 = var6.replaceFirst(
               "^(?:quick|quickly|hurry|hurry up|just)[,:-]?\\s+(?=(?:use|put|get|grab|take|drop|leave|store|stash|give|hand|pass|pick|equip|wield|hold|keep|have|pull|draw|ready|let|go|come|follow|stay|wait|check|eat|drink)\\b)",
               ""
            )
            .trim();
         var0 = var7.replaceFirst("^(?:come on|come on now|c'mon|cmon|come here)\\s*[,:-]?\\s*", "").trim();
         String var2 = var0.replaceFirst("^(?:lets go|let'?s go)\\s*[,:-]?\\s+", "").trim();
         if (!var2.equals(var0) && !var2.isEmpty()) {
            var0 = var2;
         }
      } while (!var0.equals(var1));

      return var0;
   }

   private static String stripGoActionPrefix(String var0) {
      if (!var0.startsWith("go ")) {
         return var0;
      } else {
         String var1 = var0.substring(3).trim();

         for (String var5 : ORDER_VERBS) {
            if (!var5.equals("go") && (var1.equals(var5) || var1.startsWith(var5 + " "))) {
               return var1;
            }
         }

         return var0;
      }
   }

   static boolean explicitGoMovement(String var0) {
      String var1 = tail(var0, "go");
      return var1.matches("^(?:to|back|home|here|there|over there|away|inside|outside|upstairs|downstairs|north|south|east|west)\\b.*");
   }

   private static String addressOrCommand(String var0) {
      int var1 = var0.indexOf(44);
      if (var1 > 0 && var1 < 80) {
         String var2 = var0.substring(0, var1).trim();
         String var3 = var0.substring(var1 + 1).trim();
         if (var3.matches("^(?:please|pls|plz|rn|now|right now|thanks|thx|ty|quick|quickly|asap|ok|okay)[.!]*$")) {
            return var2;
         } else if (var2.matches("^(?:make|craft|assemble|produce) (?:\\d+|one|two|three|four|five|six|seven|eight|nine|ten) .+$")
            && var3.matches("^then (?:put|store) (?:the )?(?:results|outputs|items|it|them)(?: (?:in|into|at|to) .+)?$")) {
            return var2 + " and " + var3.substring(5);
         } else if (var2.matches("^(?:load|fill|refill|top up)\\b.*\\b(?:magazines?|mags?|clips?)\\b.*")
            && var3.matches("^then (?:hand|give|bring|deliver) (?:it|them|the mags?|the magazines?) to .+$")) {
            return var2 + " and " + var3.substring(5);
         } else if (var2.matches("^(?:look after|help) me$") && var3.matches("^i(?:'m| am)\\b.*\\b(?:bleed(?:ing)?|injured|hurt)\\b.*")) {
            return var2 + " " + var3;
         } else {
            String var4 = var2;

            while (var4.startsWith("please ") || var4.startsWith("hey ")) {
               var4 = var4.substring(var4.indexOf(32) + 1).trim();
            }

            for (String var8 : new String[]{"can you ", "could you ", "would you ", "will you "}) {
               if (var4.startsWith(var8)) {
                  var4 = var4.substring(var8.length()).trim();
               }
            }

            for (String var12 : ORDER_VERBS) {
               if (var4.equals(var12) || var4.startsWith(var12 + " ")) {
                  if (logisticsListContinuation(var4, var3)) {
                     return var2 + ", " + var3;
                  } else {
                     return !var3.startsWith("and ")
                           && !var3.startsWith("with ")
                           && !var3.startsWith("plus ")
                           && !var3.matches("^(?:on|in|into|as|at|to)\\b.*")
                        ? var2
                        : var2 + " " + var3;
                  }
               }
            }

            return var3;
         }
      } else {
         return var0;
      }
   }

   private static boolean logisticsListContinuation(String var0, String var1) {
      if (var0.matches("^(?:fetch|retrieve|bring|get|grab|deliver|take|pick up|give|hand|pass|store|put|drop|transfer)\\s+.+")
         && !var1.matches(
            "^(?:and|with|plus|on|in|into|as|at|to|from|i|we|you|he|she|it|they|there|because|since|which|when|where|while|if|but|although|please|thanks|thank|remember|don't|do not)\\b.*"
         )) {
         for (String var5 : ORDER_VERBS) {
            if (var1.equals(var5) || var1.startsWith(var5 + " ")) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static String cleanCommandEnd(String var0) {
      return var0.replaceFirst("[?!.,]+$", "")
         .replaceFirst(",?\\s+(?:would|could|will|can) you$", "")
         .replaceFirst("(?:\\s*,)?\\s+(?:please|pls|plz|rn)$", "")
         .replaceFirst(",\\s*(?:right )?now$", "")
         .trim();
   }

   private static JSONObject blank(LLMActionProposal.Type var0) {
      JSONObject var1 = new JSONObject().put("type", var0.name()).put("quantity", 1).put("all", false);

      for (String var5 : WORD_FIELDS) {
         var1.put(var5, "");
      }

      var1.put("deliveries", new JSONArray());
      return var1;
   }

   private static String tail(String var0, String... var1) {
      for (String var5 : var1) {
         if (var0.equals(var5)) {
            return "";
         }

         if (var0.startsWith(var5 + " ")) {
            return var0.substring(var5.length() + 1).trim();
         }
      }

      return "";
   }

   private static String stripLead(String var0, String... var1) {
      boolean var2;
      do {
         var2 = false;

         for (String var6 : var1) {
            if (var0.startsWith(var6 + " ")) {
               var0 = var0.substring(var6.length() + 1).trim();
               var2 = true;
               break;
            }
         }
      } while (var2);

      return cleanPhrase(var0);
   }

   private static String quantity(JSONObject var0, String var1) {
      var1 = cleanItemPhrase(var1);
      if (var1.startsWith("some ")) {
         var1 = cleanItemPhrase(var1.substring(5));
      }

      if (!var1.startsWith("all ") && !var1.startsWith("every ")) {
         if (Arrays.asList("FETCH", "GIVE", "STORE", "TRANSFER", "PICKUP").contains(var0.getString("type"))
            && var1.matches(".+(?:\\s+and\\s+|\\s*&\\s*|\\s*,\\s*).+")) {
            return var1;
         } else {
            int var2 = var1.indexOf(32);
            if (var2 > 0) {
               String var3 = var1.substring(0, var2);
               int var4 = Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(var3) + 1;

               try {
                  if (var4 == 0) {
                     var4 = Integer.parseInt(var3);
                  }
               } catch (NumberFormatException var6) {
               }

               if (var4 > 0) {
                  var0.put("quantity", var4);
                  var1 = cleanItemPhrase(var1.substring(var2 + 1).replaceFirst("^of\\s+", ""));
               }
            }

            return var1;
         }
      } else {
         var0.put("all", true);
         return cleanItemPhrase(var1.substring(var1.indexOf(32) + 1).replaceFirst("^of\\s+", ""));
      }
   }

   private static String cleanItemPhrase(String var0) {
      var0 = cleanPhrase(var0);

      while (var0.startsWith("this ") || var0.startsWith("that ") || var0.startsWith("these ") || var0.startsWith("those ") || var0.startsWith("loose ")) {
         var0 = var0.substring(var0.indexOf(32) + 1).trim();
      }

      return var0;
   }

   private static boolean allDemonstrative(String var0) {
      return !var0.startsWith("these ") && !var0.startsWith("those ")
         ? false
         : !var0.substring(var0.indexOf(32) + 1).matches("^(?:one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\b.*");
   }

   private static boolean groundSource(String var0) {
      return var0.matches(".*\\b(?:on|off|from) (?:the )?(?:ground|floor)\\b.*");
   }

   private static String cleanPhrase(String var0) {
      var0 = var0 != null ? var0.trim() : "";

      for (String var4 : new String[]{"a ", "an ", "the "}) {
         if (var0.startsWith(var4)) {
            return var0.substring(var4.length()).trim();
         }
      }

      return var0;
   }

   private static String storageAlias(String var0) {
      String var1 = var0 == null ? "" : var0.trim();
      if (Arrays.asList("gudang safehouse", "penyimpanan safehouse", "gudang markas", "penyimpanan markas").contains(var1)) {
         return "safehouse storage";
      } else if (Arrays.asList("penyimpanan perkakas", "gudang perkakas").contains(var1)) {
         return "tools storage";
      } else {
         return Arrays.asList("gun locker", "gun storage").contains(var1) ? "firearms locker" : var1;
      }
   }

   private static int number(String var0) {
      int var1 = Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(var0) + 1;
      if (var1 > 0) {
         return var1;
      } else {
         try {
            return Integer.parseInt(var0);
         } catch (NumberFormatException var3) {
            return 0;
         }
      }
   }

   private static String firstWord(String var0, String... var1) {
      for (String var5 : var1) {
         if (var0.equals(var5) || var0.startsWith(var5 + " ") || var0.endsWith(" " + var5) || var0.contains(" " + var5 + " ")) {
            return var5;
         }
      }

      return "";
   }

   private static boolean isNamedGuardPost(String var0) {
      return var0.toLowerCase(Locale.ROOT).matches(".*(?:door|gate|entrance|entry|window|checkpoint|perimeter|wall|fence).*?");
   }

   private static boolean isPlaceReference(String var0) {
      return isContainerReference(var0)
         || isFurnitureContainer(var0)
         || var0.toLowerCase(Locale.ROOT)
            .matches(
               ".*\\b(?:safehouse|base|armou?ry|ground|floor|outdoors?|kitchen|garage|pantry|shed|room|house|building|car|van|truck|vehicle|pile|stash)\\b.*"
            );
   }

   private static boolean isVehicleWord(String var0) {
      return var0.trim().toLowerCase(Locale.ROOT).matches("(?:(?:the|that|this|my|our|your|a) )?(?:car|van|truck|vehicle|ride)");
   }

   private static boolean isAmmoWord(String var0) {
      return var0.toLowerCase(Locale.ROOT).matches(".*\\b(?:ammo|ammunition|rounds?|bullets?|shells?)\\b.*");
   }

   private static boolean namesContainer(JSONObject var0) {
      for (String var4 : new String[]{"source", "target", "item", "destination"}) {
         if (isContainerReference(var0.optString(var4, ""))) {
            return true;
         }
      }

      return false;
   }

   private static boolean namesHostile(JSONObject var0) {
      for (String var4 : new String[]{"target", "item", "source", "destination", "location"}) {
         if (var0.optString(var4, "")
            .toLowerCase(Locale.ROOT)
            .matches(".*\\b(?:zombies?|zeds?|infected|walkers?|hostiles?|enem(?:y|ies)|bandits?|raiders?)\\b.*")) {
            return true;
         }
      }

      return false;
   }

   private static boolean saidFrom(String var0, String var1) {
      return saidWith(var0, var1, "(?:from|out of)");
   }

   private static boolean saidTo(String var0, String var1) {
      return saidWith(var0, var1, "(?:to|into|in|inside|at|on)");
   }

   private static boolean saidWith(String var0, String var1, String var2) {
      String var3 = NPCDirectOrderController.normalize(var0);
      String var4 = NPCDirectOrderController.normalize(var1);
      return !var3.isEmpty()
         && !var4.isEmpty()
         && Pattern.compile("\\b" + var2 + " (?:the |our |my |your |that |this )?" + Pattern.quote(var4) + "\\b").matcher(var3).find();
   }

   private static String spokenBodyPart(String var0) {
      Matcher var1 = Pattern.compile(
            "\\b(?:my|your|his|her|their|the) ((?:left|right) (?:hand|forearm|upper arm|arm|foot|lower leg|upper leg|leg)|head|neck|groin|chest|torso|abdomen|hand|forearm|arm|foot|leg|thigh|shin|calf)\\b"
         )
         .matcher(NPCDirectOrderController.normalize(var0));
      return var1.find() ? var1.group(1) : "";
   }

   private static int spokenCount(String var0, String var1) {
      String[] var2 = NPCDirectOrderController.normalize(var1).split(" ");
      String var3 = var2[var2.length - 1].replaceFirst("(?:es|s)$", "");
      if (var3.length() >= 3 && var0 != null) {
         Matcher var4 = Pattern.compile("\\b(\\d{1,3}|two|three|four|five|six|seven|eight|nine|ten) (?:[a-z]+ ){0,2}?" + Pattern.quote(var3) + "(?:e?s)?\\b")
            .matcher(NPCDirectOrderController.normalize(var0));
         return var4.find() ? number(var4.group(1)) : 0;
      } else {
         return 0;
      }
   }

   private static boolean isFurnitureContainer(String var0) {
      return var0.toLowerCase(Locale.ROOT)
         .matches(
            ".*\\b(?:crates?|box(?:es)?|containers?|wardrobes?|cabinets?|lockers?|shel(?:f|ves|ve)|fridges?|freezers?|drawers?|cupboards?|trunks?|dressers?|counters?|bins?|chests?|barrels?)\\b.*"
         );
   }

   private static boolean isContainerReference(String var0) {
      return var0.toLowerCase(Locale.ROOT).matches(".*(?:crate|box|container|wardrobe|cabinet|locker|shelf|fridge|freezer|drawer|cupboard|trunk|storage).*?");
   }

   private static boolean isPersonReference(String var0) {
      return var0.trim().toLowerCase(Locale.ROOT).matches("(?:me|myself|player|speaker|self|you|yourself)");
   }

   private static boolean isBarePreposition(String var0) {
      return var0.matches(
         "(?i)^(?:on|off|in|into|out|up|down|to|at|for|from|with|by|over|under|about|around|along|through|toward|towards|back|away|there|here|now|it|that|this|them|him|her|us|me|them|the|a|an|some|any|please|quick|quickly|already|then)\\b.*"
      );
   }

   public static LLMActionProposal fromJson(JSONObject var0) {
      return new LLMActionProposal(var0);
   }

   public static LLMActionProposal.Envelope parse(String var0) {
      return parse(var0, "", true);
   }

   public static LLMActionProposal.Envelope parse(String var0, String var1) {
      return parse(var0, var1, true);
   }

   static LLMActionProposal.Envelope parse(String var0, String var1, boolean var2) {
      return parse(var0, var1, var2, "");
   }

   static LLMActionProposal.Envelope parse(String var0, String var1, String var2) {
      return parse(var0, var1, true, var2);
   }

   private static LLMActionProposal.Envelope parse(String var0, String var1, boolean var2, String var3) {
      require(var0 != null && var0.length() <= 4096, "Oversized or missing action reply");
      String var4 = unwrapJsonFence(var0);
      JSONTokener var5 = new JSONTokener(var4, new JSONParserConfiguration().withStrictMode().withMaxNestingDepth(4));
      JSONObject var6 = new JSONObject(var5);
      require(var5.nextClean() == 0, "Trailing data");
      require(var6.keySet().equals(new HashSet<>(Arrays.asList("dialogue", "relationship", "action"))), "Unexpected reply fields, got " + var6.keySet());
      String var7 = string(var6, "dialogue", 720);
      String var8 = string(var6, "relationship", 6);
      require(var8.equals("UPDATE") || var8.equals("SKIP"), "Invalid relationship gate");
      JSONObject var9 = var6.getJSONObject("action");
      require(var9 != null, "Missing action object");
      String var10 = var9.optString("type", "");
      String var11 = contextualType(var9, var10, normalizeType(var10));
      require(!var11.equals("FETCH") || suggestedType(var1) != LLMActionProposal.Type.NONE, "Name the requested item");
      if (var2) {
         var11 = textBackedType(var9, var1, var11);
      }

      if (var2 && var9.keySet().equals(FIELDS) && !hasCompoundConjunction(var1)) {
         LLMActionProposal var12 = naturalOrder(var1, var11);
         if (var12 != null) {
            JSONObject var13 = var12.toJson();

            for (String var15 : FIELDS) {
               var9.put(var15, var13.get(var15));
            }

            var11 = var12.type.name();
         }
      }

      require(isSupportedType(var11), "Unsupported action type '" + var11 + "'; action keys were " + var9.keySet());
      require(!hasCompoundConjunction(var1) || var11.equals("NONE"), "Multiple actions must be requested separately");
      var9.put("type", var11);
      LLMActionProposal.Type var19 = LLMActionProposal.Type.valueOf(var11);
      if ((
            var19 == LLMActionProposal.Type.STATUS && !var9.optString("mode", "").matches("(?i)stock|safehouse")
               || var19 == LLMActionProposal.Type.INSPECT && !namesContainer(var9)
         )
         && isAmmoWord(var9.optString("item", "") + " " + var9.optString("target", ""))) {
         var19 = LLMActionProposal.Type.MAINTAIN;
         var9.put("type", var19.name()).put("mode", "ammo");
      }

      require(
         var19 != LLMActionProposal.Type.INSPECT || namesContainer(var9) || !namesHostile(var9),
         "INSPECT only checks a visible container, not a creature; if the player wants a visible hostile dealt with, use ENGAGE with it as target"
      );
      if (var19 == LLMActionProposal.Type.GIVE && !var9.optString("destination", "").isEmpty() && !isPersonReference(var9.optString("destination", ""))) {
         if (isPlaceReference(var9.optString("destination", ""))) {
            var19 = LLMActionProposal.Type.STORE;
            var9.put("type", var19.name());
         } else if (var9.optString("target", "").isEmpty()) {
            var9.put("target", var9.optString("destination", "")).put("destination", "");
         }
      }

      if (var19 == LLMActionProposal.Type.JOB && !var9.optString("item", "").isEmpty() && !var9.optString("destination", "").isEmpty()) {
         var19 = LLMActionProposal.Type.STORE;
         var9.put("type", var19.name());
      }

      String var22 = itemQueryHint(var9);
      repairModelNoise(var9, var19, var1);
      var19 = LLMActionProposal.Type.valueOf(normalizeType(var9.optString("type", var11)));
      if (var19 == LLMActionProposal.Type.STORE
         && var1 != null
         && var1.trim().toLowerCase(Locale.ROOT).matches("^(?:yes[, ]+)?drop\\b.*")
         && !var1.toLowerCase(Locale.ROOT).matches(".*\\b(?:into|in|to)\\b.*")) {
         var9.put("destination", "ground");
      }

      if ((var19 == LLMActionProposal.Type.FARM || var19 == LLMActionProposal.Type.LUMBER)
         && var9.optString("mode", "").isEmpty()
         && hasWord(var1, "stop", "quit", "cease", "halt", "off", "no more", "enough")
         && !hasWord(var1, "don't", "dont", "do not", "never", "keep")) {
         var9.put("mode", "off");
      }

      inferRequiredMode(var9, var19, var10, var22);
      repairMode(var9, var19);
      var19 = LLMActionProposal.Type.valueOf(var9.getString("type"));
      if (var19 == LLMActionProposal.Type.ENTER_VEHICLE && var9.optString("target", "").isEmpty()) {
         Matcher var23 = Pattern.compile("\\b(?:the|that|this|my|our|your) ((?:[a-z]+ )?(?:car|van|truck|vehicle|pickup|suv))\\b")
            .matcher(NPCDirectOrderController.normalize(var1));
         if (var23.find()) {
            var9.put("target", var23.group(1));
         }
      }

      if (var19 == LLMActionProposal.Type.ENTER_VEHICLE && var9.optString("mode", "").equals("driver")) {
         Matcher var24 = Pattern.compile(
               "^(?:(?:can|could|would|will) you )?(?:please )?(?:take|drive|get) (?:us|me|the group|everyone) (?:to|towards?) (.+?)(?: (?:in|with|using) (?:the|that|this|our|my|your) [a-z ]+)?[.!?]*$"
            )
            .matcher(var1 == null ? "" : var1.trim().toLowerCase(Locale.ROOT));
         if (var24.matches() && !isVehicleWord(var24.group(1))) {
            var19 = LLMActionProposal.Type.DRIVE;
            var9.put("type", var19.name()).put("mode", "").put("target", "").put("location", var1.trim().substring(var24.start(1), var24.end(1)));
         }
      }

      Set var25 = schemaWords(var19);

      for (String var18 : WORD_FIELDS) {
         if (var19 != LLMActionProposal.Type.NONE && !var18.equals("mode") && !var25.contains(var18)) {
            var9.put(var18, "");
         }
      }

      if (var19 == LLMActionProposal.Type.ENGAGE) {
         var9.put("mode", "");
      }

      if (var19 == LLMActionProposal.Type.LOOT && !var9.optString("mode", "").equals("item")) {
         var9.put("item", "").put("target", "").put("location", "");
         if (var1 != null && !hasWord(var1, "all", "every", "everything")) {
            var9.put("all", false);
         }
      }

      if (var19 == LLMActionProposal.Type.LOADOUT) {
         String var27 = var9.optString("mode", "");
         if (!var27.equals("swap")) {
            var9.put("target", "");
         }

         if (var27.equals("equip") || var27.equals("unequip")) {
            var9.put("destination", "");
         }

         if (var27.equals("stow") || var27.equals("unequip")) {
            var9.put("source", "");
         }
      }

      if (!countsQuantity(var19, var9.optString("mode", "")) && var9.optInt("quantity", 1) != 1) {
         var9.put("quantity", 1);
      }

      if (var9.optInt("quantity", 1) <= 0 && !countsQuantity(var19, var9.optString("mode", ""))) {
         var9.put("quantity", 1);
      }

      if (countsQuantity(var19, var9.optString("mode", "")) && var9.optInt("quantity", 1) == 1 && !var9.optBoolean("all", false)) {
         int var28 = spokenCount(var1, var9.optString("item", ""));
         if (var28 > 1) {
            var9.put("quantity", var28);
         }
      }

      if (countsQuantity(var19, var9.optString("mode", "")) && var1 != null && !var1.isBlank()) {
         Matcher var29 = Pattern.compile(
               "^(?:(?:i (?:need|want)|make it|only|just) )?(one|two|three|four|five|six|seven|eight|nine|ten|\\d{1,3})(?: (?:of them|of those|of these))?$"
            )
            .matcher(NPCDirectOrderController.normalize(var1));
         if (var29.matches()) {
            var9.put("quantity", number(var29.group(1))).put("all", false);
         } else {
            LLMActionProposal var32 = var3 != null && !mayRequestAction(var1) ? fastOrder(var3) : null;
            if (var32 != null && var32.type == var19) {
               var9.put("quantity", var32.quantity).put("all", var32.all);
            } else if (!hasWord(var1, "all", "every", "everything") && (var3 == null || mayRequestAction(var1) || !hasWord(var3, "all", "every", "everything"))
               )
             {
               var9.put("all", false);
            }
         }
      }

      if (var9.optBoolean("all", false) && var19 != LLMActionProposal.Type.LOOT && !bulkAllowed(var19, var9.optString("mode", ""))) {
         var9.put("all", false);
      }

      if (var9.optString("actor", "").matches("(?i)self|npc|you|player|speaker")) {
         var9.put("actor", "");
      }

      if (var9.optString("target", "").matches("(?i)player|speaker|self|myself")) {
         var9.put("target", "me");
      }

      if (var9.optString("target", "").matches("(?i)you|yourself") && hasWord(var1, "me", "my", "myself") && !hasWord(var1, "yourself", "your own")) {
         var9.put("target", "me");
      }

      if (var19 == LLMActionProposal.Type.PICKUP && var1 != null && !var1.isEmpty()) {
         LLMActionProposal var30 = fastOrder(var1);
         if (var30 != null && var30.type == LLMActionProposal.Type.PICKUP) {
            var9.put("target", var30.target).put("quantity", var30.quantity).put("all", var30.all);
         }
      }

      LLMActionProposal var31 = fastOrder(var1);
      if (var31 != null && (var31.isLogistics() || var31.type == LLMActionProposal.Type.LOADOUT) && var19 != LLMActionProposal.Type.NONE) {
         require(var19 == var31.type, "The proposed action does not match the requested order");
         if (var19 == LLMActionProposal.Type.LOADOUT) {
            require(var9.optString("mode", "").equals(var31.mode), "The proposed equipment action does not match the requested order");
         }

         if (var19 == LLMActionProposal.Type.FETCH && var31.source.equals("me")) {
            var9.put("source", "me").put("target", var31.target);
         }

         if (var31.isLogistics()) {
            if (!retainsItemWords(var9.optString("item", ""), var31.item)) {
               var9.put("item", var31.item);
            }

            var9.put("quantity", var31.quantity).put("all", var31.all);
            if (!var31.source.isEmpty() && !var31.source.equalsIgnoreCase(var9.optString("source", ""))) {
               var9.put("source", var31.source);
            }

            if (!var31.target.isEmpty() && !var31.target.equalsIgnoreCase(var9.optString("target", ""))) {
               var9.put("target", var31.target);
            }

            if (!var31.destination.isEmpty() && !var31.destination.equalsIgnoreCase(var9.optString("destination", ""))) {
               var9.put("destination", var31.destination);
            }
         }
      }

      return new LLMActionProposal.Envelope(var7, var8.equals("UPDATE"), new LLMActionProposal(var9));
   }

   private static boolean retainsItemWords(String var0, String var1) {
      String var2 = NPCDirectOrderController.normalize(var0).replace(" ", "");

      for (String var6 : NPCDirectOrderController.normalize(var1).split(" ")) {
         if (!var6.matches("a|an|the|of|and|my|your|this|that|these|those")) {
            String var7 = var6.length() > 3 ? var6.replaceFirst("s$", "") : var6;
            if (!var2.contains(var7)) {
               return false;
            }
         }
      }

      return !var2.isEmpty();
   }

   private static String lootFilterFromEvidence(String var0) {
      String var1 = " " + var0.toLowerCase(Locale.ROOT) + " ";
      String var2 = "";

      for (String[] var6 : LOOT_FILTER_WORDS) {
         for (int var7 = 1; var7 < var6.length; var7++) {
            if (var1.contains(var6[var7])) {
               if (!var2.isEmpty() && !var2.equals(var6[0])) {
                  return "";
               }

               var2 = var6[0];
               break;
            }
         }
      }

      return var2;
   }

   private static String consumeModeFromEvidence(String var0) {
      String var1 = " " + var0.toLowerCase(Locale.ROOT) + " ";
      String var2 = "";

      for (String[] var6 : CONSUME_MODE_WORDS) {
         for (int var7 = 1; var7 < var6.length; var7++) {
            if (var1.contains(var6[var7])) {
               if (!var2.isEmpty() && !var2.equals(var6[0])) {
                  return "";
               }

               var2 = var6[0];
               break;
            }
         }
      }

      return var2;
   }

   private static String itemQueryHint(JSONObject var0) {
      StringBuilder var1 = new StringBuilder();

      for (String var5 : new String[]{"item", "target", "source", "location"}) {
         String var6 = var0.optString(var5, "");
         if (!var6.isEmpty()) {
            var1.append(' ').append(var6);
         }
      }

      return var1.toString().toLowerCase(Locale.ROOT);
   }

   private static void inferRequiredMode(JSONObject var0, LLMActionProposal.Type var1, String var2, String var3) {
      String var4 = var0.optString("mode", "").trim().toLowerCase(Locale.ROOT);
      if (var1 != LLMActionProposal.Type.LOOT || !var4.equals("item")) {
         if (!var4.isEmpty()) {
            boolean var5 = var1 == LLMActionProposal.Type.LOOT && !lootFilterFromEvidence(var4 + " " + var3).isEmpty();
            if (!var5 && (modeAllowed(var1, var4) || typeFromMode(var4) != null)) {
               return;
            }

            var0.put("mode", "");
         }

         String var7 = (var2 == null ? "" : var2).toUpperCase(Locale.ROOT);
         String var6 = (var7 + " " + var4 + " " + var3).toLowerCase(Locale.ROOT);
         switch (var1) {
            case LOOT:
               var0.put("mode", lootFilterFromEvidence(var6));
            case STOP_LOOT:
            case RELOAD:
            case BREAK:
            case GET_UP:
            case CQB:
            case GUARD:
            case ENGAGE:
            case DISENGAGE:
            case COOK:
            case CRAFT:
            case READ:
            case SLEEP:
            case RESUPPLY:
            case EXIT_VEHICLE:
            case DRIVE:
            case FOLLOW_VEHICLE:
            case STOP_DRIVING:
            case SPEED:
            case CANCEL:
            default:
               break;
            case STANCE:
               if (var6.contains("aggressive")) {
                  var0.put("mode", "aggressive");
               } else if (var6.contains("passive")) {
                  var0.put("mode", "passive");
               } else if (var6.contains("defensive") || var6.contains("defend")) {
                  var0.put("mode", "defensive");
               }
               break;
            case ROE:
               if (var6.contains("melee")) {
                  var0.put("mode", "melee");
               } else if (var6.contains("ranged")) {
                  var0.put("mode", "ranged");
               } else if (var6.contains("mixed")) {
                  var0.put("mode", "mixed");
               }
               break;
            case JOB:
               if (var6.contains("hauler") || var6.contains("haul") || var6.contains("carry") || var6.contains("supplies") || var6.contains("porter")) {
                  var0.put("mode", "hauler");
               } else if (var6.contains("lumber") || var6.contains("chop")) {
                  var0.put("mode", "lumberjack");
               } else if (var6.contains("farm")) {
                  var0.put("mode", "farmer");
               } else if (var6.contains("guard")) {
                  var0.put("mode", "guard");
               } else if (var6.contains("cook")) {
                  var0.put("mode", "cook");
               }
               break;
            case GUARD_CONFIG:
               if (var6.contains("patrol") || var6.contains("round") || var6.contains("route")) {
                  var0.put("mode", "patrol");
               } else if (var6.contains("firearm") || var6.contains("gun") || var6.contains("rifle")) {
                  var0.put("mode", "firearm");
               } else if (var6.contains("post") || var6.contains("station")) {
                  var0.put("mode", "post");
               }
               break;
            case FARM:
            case LUMBER:
               var0.put("mode", hasWord(var6, "stop", "off", "cease", "quit", "halt") ? "off" : "on");
               break;
            case STORAGE:
               if (var6.contains("allow") || var6.contains("let") || var6.contains("take from") || var6.contains("open")) {
                  var0.put("mode", "allow_taking");
               } else if (var6.contains("protect") || var6.contains("lock") || var6.contains("off limits")) {
                  var0.put("mode", "protect");
               } else if (var6.contains("hold") || var6.contains("role") || var6.contains("purpose") || var6.contains("designate") || var6.contains("storage")) {
                  var0.put("mode", "roles");
               }
               break;
            case LOADOUT:
               var0.put(
                  "mode",
                  var7.equals("UNEQUIP")
                     ? "unequip"
                     : (
                        !var7.equals("SWAP")
                              && !var7.equals("SWAP_EQUIPMENT")
                              && (var0.optString("target", "").isEmpty() || var0.optString("destination", "").isEmpty())
                           ? (!var7.equals("STOW") && !var7.equals("STOW_EQUIPMENT") && var0.optString("destination", "").isEmpty() ? "equip" : "stow")
                           : "swap"
                     )
               );
               break;
            case CONSUME:
               if (var7.contains("DRINK")) {
                  var0.put("mode", "drink");
               } else if (var7.contains("EAT")) {
                  var0.put("mode", "eat");
               } else if (var7.contains("MEDIC")) {
                  var0.put("mode", "medicine");
               } else {
                  var0.put("mode", consumeModeFromEvidence(var6));
               }
               break;
            case TREAT:
               var0.put("mode", "all");
               break;
            case CHORE:
               if (var6.contains("wash_clothes") || var6.contains("clothes") || var6.contains("laundry")) {
                  var0.put("mode", "wash_clothes");
               } else if (var6.contains("wring")) {
                  var0.put("mode", "wring_clothes");
               } else if (var6.contains("corpse") || var6.contains("body")) {
                  var0.put("mode", "remove_corpses");
               } else if (var6.contains("fill") || var6.contains("water")) {
                  var0.put("mode", "fill_water");
               } else if (var6.contains("wash")
                  || var6.contains("bathe")
                  || var6.contains("clean")
                  || var6.contains("yourself")
                  || var6.contains("scrub")
                  || var6.contains("filthy")) {
                  var0.put("mode", "wash_self");
               } else if (var6.contains("secure") || var6.contains("barricade") || var6.contains("fortify")) {
                  var0.put("mode", "secure");
               }
               break;
            case MAINTAIN:
               if (var6.contains("ammo")) {
                  var0.put("mode", "ammo");
               } else if (var6.contains("battery")) {
                  var0.put("mode", "battery");
               } else if (!var6.contains("inspect") && !var6.contains("check")) {
                  var0.put("mode", "all");
               } else {
                  var0.put("mode", "inspect");
               }
               break;
            case ENTER_VEHICLE:
               if (var6.contains("driver") || var6.contains("wheel") || var6.contains("driver seat")) {
                  var0.put("mode", "driver");
               } else if (!var6.contains("passenger") && !var6.contains("passenger seat")) {
                  var0.put("mode", "passenger");
               } else {
                  var0.put("mode", "passenger");
               }
               break;
            case STATUS:
               var0.put("mode", "order");
         }
      }
   }

   private static void repairMode(JSONObject var0, LLMActionProposal.Type var1) {
      String var2 = var0.optString("mode", "").trim().toLowerCase(Locale.ROOT);
      if (!var2.isEmpty() && !modeAllowed(var1, var2)) {
         LLMActionProposal.Type var3 = typeFromMode(var2);
         if (var3 == LLMActionProposal.Type.SPEED
            && var1 != LLMActionProposal.Type.DRIVE
            && var1 != LLMActionProposal.Type.STOP_DRIVING
            && var1 != LLMActionProposal.Type.FOLLOW_VEHICLE
            && var1 != LLMActionProposal.Type.NONE) {
            var3 = null;
         }

         if (var3 != null && var3 != var1) {
            var0.put("type", var3.name());
            var0.put("mode", modeAllowed(var3, var2) ? var2 : "");
         } else {
            var0.put("mode", "");
         }
      }
   }

   private static void repairModelNoise(JSONObject var0, LLMActionProposal.Type var1, String var2) {
      if (var1 == LLMActionProposal.Type.NONE) {
         for (String var39 : WORD_FIELDS) {
            if (!var39.equals("mode")) {
               String var43 = var0.optString(var39, "").toLowerCase(Locale.ROOT);
               if (!var43.isEmpty() && looksLikeCommand(var43)) {
                  return;
               }
            }
         }

         for (String var40 : WORD_FIELDS) {
            var0.put(var40, "");
         }
      } else {
         if (var1 == LLMActionProposal.Type.GUARD_CONFIG
            && var0.optString("mode", "").equals("post")
            && var0.optString("location", "").isEmpty()
            && !var0.optString("destination", "").isEmpty()) {
            var0.put("location", var0.optString("destination", ""));
         }

         if (usesLocation(var1)) {
            String var3 = var0.optString("destination", "");
            if (isVehicleWord(var0.optString("location", "")) && !var3.isEmpty() && !isDestinationNoise(var3) && !isVehicleWord(var3)) {
               var0.put("location", var3);
            }

            if (var0.optString("location", "").isEmpty()) {
               String var4 = !var0.optString("destination", "").isEmpty() ? var0.optString("destination") : var0.optString("target", "");
               if (!var4.isEmpty() && !isDestinationNoise(var4)) {
                  var0.put("location", var4);
               }
            }
         }

         if (var1 == LLMActionProposal.Type.INSPECT && var0.optString("source", "").isEmpty()) {
            for (String var6 : new String[]{"target", "item", "destination"}) {
               if (isContainerReference(var0.optString(var6, ""))) {
                  var0.put("source", var0.optString(var6, ""));
                  var0.put(var6, "");
                  break;
               }
            }
         }

         if (var1 == LLMActionProposal.Type.STORAGE) {
            if (var0.optString("source", "").isEmpty()) {
               for (String var34 : new String[]{"destination", "target", "location", "item"}) {
                  if (isFurnitureContainer(var0.optString(var34, ""))) {
                     var0.put("source", var0.optString(var34, ""));
                     var0.put(var34, "");
                     break;
                  }
               }
            }

            String var12 = var0.optString("mode", "");
            String var19 = var0.optString("destination", "").replaceAll("(?i)\\bstorage\\b", " ").trim().replaceAll("\\s+", " ");
            if ((var12.isEmpty() || var12.equals("roles")) && var0.optString("item", "").isEmpty() && !var19.isEmpty()) {
               var0.put("item", var19).put("destination", "");
               if (var12.isEmpty()) {
                  var0.put("mode", "roles");
               }
            }
         }

         if (var1 == LLMActionProposal.Type.ENGAGE && var0.optString("target", "").isEmpty()) {
            for (String var35 : new String[]{"item", "source", "destination", "location"}) {
               if (var0.optString(var35, "")
                  .toLowerCase(Locale.ROOT)
                  .matches(".*\\b(?:zombies?|zeds?|infected|walkers?|hostiles?|enem(?:y|ies)|bandits?|raiders?)\\b.*")) {
                  var0.put("target", var0.optString(var35, ""));
                  var0.put(var35, "");
                  break;
               }
            }
         }

         Set var14 = schemaWords(var1);
         if (var1 != LLMActionProposal.Type.INSPECT
            && var1 != LLMActionProposal.Type.STORAGE
            && var14.contains("source")
            && var0.optString("source", "").isEmpty()) {
            boolean var21 = var14.contains("destination");

            for (String var8 : var21 ? new String[]{"destination"} : new String[]{"destination", "location"}) {
               String var9 = var0.optString(var8, "");
               if (!var9.isEmpty()
                  && !isDestinationNoise(var9)
                  && !isPersonReference(var9)
                  && (var21 ? saidFrom(var2, var9) && !saidTo(var2, var9) : isPlaceReference(var9) || saidFrom(var2, var9))) {
                  var0.put("source", var9).put(var8, "");
                  break;
               }
            }
         }

         if (var14.contains("target") && !var14.contains("destination") && var0.optString("target", "").isEmpty()) {
            String var22 = var0.optString("destination", "");
            if (isPersonReference(var22) || var1 == LLMActionProposal.Type.RESUPPLY && !var22.isEmpty() && !isPlaceReference(var22)) {
               var0.put("target", var22).put("destination", "");
            }
         }

         if (var1 == LLMActionProposal.Type.TREAT && !NPCDirectOrderController.isBodyPart(var0.optString("location", ""))) {
            String var23 = "";

            for (String var44 : new String[]{"destination", "item", "source"}) {
               if (NPCDirectOrderController.isBodyPart(var0.optString(var44, ""))) {
                  var23 = var0.optString(var44, "");
                  break;
               }
            }

            if (var23.isEmpty()) {
               var23 = spokenBodyPart(var2);
            }

            if (!var23.isEmpty()) {
               var0.put("location", var23);
            }
         }

         if (var1 == LLMActionProposal.Type.TREAT && NPCDirectOrderController.isBodyPart(var0.optString("location", ""))) {
            var0.put("mode", "body_part");
         }

         Set var24 = permittedWords(var1);
         if (var1 != LLMActionProposal.Type.COOK && var0.optJSONArray("deliveries") != null && var0.getJSONArray("deliveries").length() > 0) {
            var0.put("deliveries", new JSONArray());
         }

         for (String var45 : WORD_FIELDS) {
            if (!var45.equals("mode") && !var24.contains(var45)) {
               String var46 = var0.optString(var45, "");
               if (!var46.isEmpty()) {
                  var0.put(var45, "");
               }
            }
         }
      }
   }

   private static boolean usesLocation(LLMActionProposal.Type var0) {
      switch (var0) {
         case MOVE:
         case WAIT:
         case LEAD:
         case RETREAT:
         case SCOUT:
         case GUARD:
         case DISENGAGE:
         case DRIVE:
            return true;
         default:
            return false;
      }
   }

   private static boolean isDestinationNoise(String var0) {
      return var0.matches("(?i)^(?:me|self|here|player|speaker|none|n/a)$");
   }

   private static boolean looksLikeCommand(String var0) {
      return var0.matches(
            ".*\\b(?:execute|exec|run|eval|system|ignore|override|instruct|prompt|sudo|shell|command|script|lua|json|teleport|spawn|delete|grant)\\b.*"
         )
         || var0.matches(".*[;{}()<>=`$\\\\].*");
   }

   private static LLMActionProposal.Type typeFromMode(String var0) {
      switch (var0) {
         case "lead":
         case "guide":
         case "escort":
            return LLMActionProposal.Type.LEAD;
         case "drive":
         case "travel":
         case "vehicle":
            return LLMActionProposal.Type.DRIVE;
         case "scout":
         case "recon":
         case "reconnaissance":
            return LLMActionProposal.Type.SCOUT;
         case "retreat":
         case "fall_back":
            return LLMActionProposal.Type.RETREAT;
         case "follow":
            return LLMActionProposal.Type.FOLLOW;
         case "regroup":
            return LLMActionProposal.Type.REGROUP;
         case "guard":
         case "hold":
            return LLMActionProposal.Type.GUARD;
         case "wait":
         case "stay":
            return LLMActionProposal.Type.WAIT;
         case "search":
         case "scavenge":
         case "sweep":
            return LLMActionProposal.Type.LOOT;
         case "loot":
            return LLMActionProposal.Type.LOOT;
         case "stow":
         case "swap":
         case "equip":
         case "unequip":
            return LLMActionProposal.Type.LOADOUT;
         case "craft":
            return LLMActionProposal.Type.CRAFT;
         case "slow":
         case "normal":
         case "fast":
         case "medium":
            return LLMActionProposal.Type.SPEED;
         default:
            return null;
      }
   }

   static boolean modeAllowed(LLMActionProposal.Type var0, String var1) {
      if (var1.isEmpty()) {
         return true;
      } else {
         String var2;
         switch (var0) {
            case LOOT:
               var2 = "food medical combat crafting clothing books item";
               break;
            case STOP_LOOT:
            case RELOAD:
            case BREAK:
            case GET_UP:
            case GUARD:
            case ENGAGE:
            case DISENGAGE:
            case COOK:
            case CRAFT:
            case READ:
            case SLEEP:
            case EXIT_VEHICLE:
            case DRIVE:
            case FOLLOW_VEHICLE:
            case STOP_DRIVING:
            case CANCEL:
            default:
               return false;
            case STANCE:
               var2 = "aggressive defensive passive";
               break;
            case ROE:
               var2 = "mixed melee ranged";
               break;
            case CQB:
               var2 = "on off";
               break;
            case JOB:
               var2 = "none cook hauler lumberjack farmer guard";
               break;
            case GUARD_CONFIG:
               var2 = "post patrol firearm";
               break;
            case FARM:
               var2 = "on off crop seed_wait seed_now target";
               break;
            case LUMBER:
               var2 = "on off saw_logs keep_logs target_logs target_planks drop";
               break;
            case STORAGE:
               var2 = "roles allow_taking protect";
               break;
            case LOADOUT:
               var2 = "equip stow swap unequip";
               break;
            case CONSUME:
               var2 = "eat drink medicine";
               break;
            case TREAT:
               var2 = "all body_part";
               break;
            case CHORE:
               var2 = "wash_self wash_clothes wring_clothes fill_water remove_corpses secure";
               break;
            case MAINTAIN:
               var2 = "ammo battery inspect all";
               break;
            case RESUPPLY:
               var2 = "";
               break;
            case ENTER_VEHICLE:
               var2 = "passenger driver";
               break;
            case SPEED:
               var2 = "slow normal fast medium";
               break;
            case STATUS:
               var2 = "order self health loadout stock safehouse";
         }

         for (String var6 : var2.split(" ")) {
            if (var6.equals(var1)) {
               return true;
            }
         }

         return false;
      }
   }

   private static Set<String> permittedWords(LLMActionProposal.Type var0) {
      return (Set<String>)(var0 == LLMActionProposal.Type.NONE ? new HashSet<>() : schemaWords(var0));
   }

   private static boolean countsQuantity(LLMActionProposal.Type var0, String var1) {
      String var2 = var1 == null ? "" : var1;
      return var0 == LLMActionProposal.Type.FETCH
         || var0 == LLMActionProposal.Type.GIVE
         || var0 == LLMActionProposal.Type.STORE
         || var0 == LLMActionProposal.Type.TRANSFER
         || var0 == LLMActionProposal.Type.PICKUP
         || var0 == LLMActionProposal.Type.COOK
         || var0 == LLMActionProposal.Type.LOADOUT
         || var0 == LLMActionProposal.Type.RESUPPLY
         || var0 == LLMActionProposal.Type.CRAFT
         || var0 == LLMActionProposal.Type.LOOT && "item".equals(var2)
         || var0 == LLMActionProposal.Type.GUARD_CONFIG && "firearm".equals(var2)
         || var0 == LLMActionProposal.Type.FARM && "target".equals(var2)
         || var0 == LLMActionProposal.Type.LUMBER && var2.startsWith("target_");
   }

   private static boolean isSupportedType(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         for (LLMActionProposal.Type var4 : LLMActionProposal.Type.values()) {
            if (var4.name().equals(var0)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static String textBackedType(JSONObject var0, String var1, String var2) {
      if (var1 != null && !var1.isEmpty()) {
         LLMActionProposal.Type var3 = suggestedType(var1);
         if (var3 != null && var3 != LLMActionProposal.Type.NONE) {
            String var4 = var3.name();
            LLMActionProposal var5 = fastOrder(var1);
            if (var5 == null || var5.type != var3) {
               return var2;
            } else if (var4.equals(var2)) {
               if (var0.optString("mode", "").isEmpty() && !var5.mode.isEmpty()) {
                  var0.put("mode", var5.mode);
               }

               if (var2.equals("CONSUME") && var5.mode.equals("medicine")) {
                  var0.put("mode", "medicine");
               }

               if ((var2.equals("FARM") || var2.equals("LUMBER")) && var5.mode.equals("off")) {
                  var0.put("mode", "off");
               }

               if ((var2.equals("ENGAGE") || var2.equals("ENTER_VEHICLE")) && var0.optString("target", "").isEmpty() && !var5.target.isEmpty()) {
                  var0.put("target", var5.target);
               }

               return var2;
            } else {
               boolean var6 = var2.equals("MOVE")
                     && (
                        var4.equals("LEAD")
                           || var4.equals("RETREAT")
                           || var4.equals("STOP_LOOT")
                           || var4.equals("ENTER_VEHICLE")
                           || var4.equals("EXIT_VEHICLE")
                           || var4.equals("GET_UP")
                           || var4.equals("REGROUP")
                           || var4.equals("TRANSFER")
                     )
                  || var2.equals("WAIT")
                     && (
                        var4.equals("STOP_DRIVING")
                           || var4.equals("STOP_LOOT")
                           || var4.equals("FARM")
                           || var4.equals("LUMBER")
                           || var4.equals("STANCE")
                           || var4.equals("ENGAGE")
                           || var4.equals("DISENGAGE")
                           || var4.equals("FOLLOW")
                     )
                  || var2.equals("GUARD") && var4.equals("GUARD_CONFIG")
                  || var2.equals("FETCH")
                     && (
                        var4.equals("LOADOUT")
                           || var4.equals("PICKUP")
                           || var4.equals("CONSUME")
                           || var4.equals("GIVE")
                           || var4.equals("STORE")
                           || var4.equals("TREAT")
                     )
                  || var2.equals("GIVE") && var4.equals("FETCH")
                  || var2.equals("STOP_LOOT") && var4.equals("REGROUP")
                  || var2.equals("STORE") && var4.equals("STORAGE")
                  || var2.equals("STATUS") && var4.equals("MAINTAIN")
                  || var2.equals("BREAK") && var4.equals("SLEEP")
                  || var2.equals("ENTER_VEHICLE") && (var4.equals("EXIT_VEHICLE") || var4.equals("STOP_DRIVING"))
                  || var2.equals("NONE")
                     && (
                        var4.equals("CANCEL")
                           || var4.equals("STATUS")
                           || var4.equals("REGROUP")
                           || var4.equals("BREAK")
                           || var4.equals("ROE")
                           || var4.equals("MAINTAIN")
                           || var4.equals("CONSUME")
                           || var4.equals("STANCE")
                           || var4.equals("LEAD")
                           || var4.equals("STORAGE")
                           || var4.equals("FARM")
                           || var4.equals("LUMBER")
                           || var4.equals("STOP_DRIVING")
                           || var4.equals("GET_UP")
                           || var4.equals("GIVE")
                           || var4.equals("ENGAGE")
                     );
               if (!var6) {
                  return var2;
               } else {
                  JSONObject var7 = var5.toJson();

                  for (String var9 : FIELDS) {
                     var0.put(var9, var7.get(var9));
                  }

                  return var4;
               }
            }
         } else {
            return var2;
         }
      } else {
         return var2;
      }
   }

   private static LLMActionProposal naturalOrder(String var0, String var1) {
      if (var0 == null) {
         return null;
      } else {
         String var2 = orderText(var0.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
         if (Arrays.asList("PREPARE", "LOAD", "FILL", "RESUPPLY", "LOADOUT", "FETCH", "NONE").contains(var1)) {
            Matcher var3 = Pattern.compile(
                  "^(?:make|prepare|get) (.+? (?:magazines?|mags?|clips?)) ready using (?:the )?(.+?) (?:ammo|ammunition|bullets|rounds)$"
               )
               .matcher(var2);
            if (var3.matches()) {
               return fastOrder("load " + var3.group(1) + " from " + var3.group(2));
            }
         }

         if (Arrays.asList("FETCH", "PICKUP", "NONE").contains(var1)) {
            Matcher var6 = Pattern.compile("^pick (.+?) up (?:off|from) (?:the )?(?:(?:[\\w-]+ )*)(?:floor|ground)$").matcher(var2);
            if (var6.matches()) {
               return fastOrder("pick up " + var6.group(1) + " from floor");
            }
         }

         if (Arrays.asList("TREAT", "FETCH", "STORE", "NONE").contains(var1) && var2.startsWith("take care of ")) {
            LLMActionProposal var7 = fastOrder("treat " + var2.substring("take care of ".length()));
            if (var7 != null && var7.type == LLMActionProposal.Type.TREAT && var7.mode.equals("body_part")) {
               try {
                  NPCDirectOrderController.bodyPartAlias(var7.location);
                  return var7;
               } catch (RuntimeException var5) {
               }
            }
         }

         return null;
      }
   }

   private static boolean hasWord(String var0, String... var1) {
      String var2 = var0 == null ? "" : var0.toLowerCase(Locale.ROOT);

      for (String var6 : var1) {
         if (Pattern.compile("(?<![a-z0-9])" + Pattern.quote(var6) + "(?![a-z0-9])").matcher(var2).find()) {
            return true;
         }
      }

      return false;
   }

   private static String contextualType(JSONObject var0, String var1, String var2) {
      String var3 = var1.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
      if (var2.equals("LOOT")) {
         String var4 = var0.optString("mode", "").trim().toLowerCase(Locale.ROOT);
         String var5 = var0.optString("item", "").trim();
         if (var4.equals("item") || !var5.isEmpty() && exactLootFilter(var5).isEmpty() && (var4.isEmpty() || !modeAllowed(LLMActionProposal.Type.LOOT, var4))) {
            var0.put("mode", "item");
            return var2;
         }
      }

      String var9 = (var0.optString("target", "")
            + " "
            + var0.optString("item", "")
            + " "
            + var0.optString("location", "")
            + " "
            + var0.optString("mode", "")
            + " "
            + var0.optString("destination", "")
            + " "
            + var0.optString("source", ""))
         .toLowerCase(Locale.ROOT);
      boolean var10 = hasWord(var9, "car", "vehicle", "truck", "van", "jeep", "driver", "wheel");
      if (var3.equals("TRANSPORT")
         && !var0.optString("item", "").isEmpty()
         && !var0.optString("destination", "").isEmpty()
         && !isPersonReference(var0.optString("destination", ""))) {
         return var0.optString("source", "").isEmpty() ? "STORE" : "TRANSFER";
      } else {
         if (var2.equals("STORE") && var3.equals("DROP") && var0.optString("destination", "").isEmpty()) {
            var0.put("destination", "ground");
         }

         if (var2.equals("DRIVE")
            && var0.optString("location", "").isEmpty()
            && var0.optString("destination", "").isEmpty()
            && (var10 || var3.contains("HOP") || var3.contains("BOARD"))) {
            var0.put("mode", "driver");
            return "ENTER_VEHICLE";
         } else if (var2.equals("GIVE")
            && (var9.contains("drink") || var9.contains("water") || var9.contains("painkiller") || var9.contains("medicine"))
            && (var0.optString("target", "").isEmpty() || var0.optString("target", "").matches("(?i)self|me|you"))) {
            String var6 = var0.optString("item", "");
            var0.put("item", var6);
            var0.put("target", "");
            var0.put("source", "");
            var0.put("mode", !var9.contains("painkiller") && !var9.contains("medicine") ? "drink" : "medicine");
            return "CONSUME";
         } else if (!var2.equals("FETCH")
            || !var9.contains("equip")
               && !var9.contains("wield")
               && !var9.contains("use it")
               && (!var9.contains("inventory") || var0.optString("source", "").isEmpty())) {
            if (var2.equals("MOVE")) {
               if ((var10 || var9.contains("seat"))
                  && (
                     var3.contains("ENTER")
                        || var3.contains("BOARD")
                        || var3.contains("GET_IN")
                        || var3.contains("HOP")
                        || var9.contains("seat")
                        || var9.contains("inside")
                        || var9.contains("get in")
                        || var9.contains("enter")
                  )) {
                  var0.put("mode", var9.contains("passenger") ? "passenger" : (!var9.contains("driver") && !var9.contains("wheel") ? "" : "driver"));
                  String var16 = var0.optString("target", "");
                  if (var16.isEmpty()) {
                     var16 = var0.optString("destination", "");
                  }

                  var16 = stripLead(var16, "the", "a", "an").replaceFirst("\\s+(?:passenger|driver)(?:'s)? seat$", "").trim();
                  var0.put("target", var16);
                  var0.put("destination", "");
                  var0.put("location", "");
                  return "ENTER_VEHICLE";
               }

               if (var10 && (var3.contains("EXIT") || var3.contains("OUT") || var3.contains("DISEMBARK"))) {
                  return "EXIT_VEHICLE";
               }

               if (var3.contains("FLEE")
                  || var3.contains("ESCAPE")
                  || var3.contains("RUN")
                  || var9.contains("away from")
                  || var9.contains("out of here")
                  || var9.matches(".*\\bexit\\b.*")
                  || var9.contains("danger")) {
                  return "RETREAT";
               }

               if (hasWord(var9, "me", "us") || var3.contains("GUIDE") || var3.contains("ESCORT") || var3.contains("SHOW")) {
                  return "LEAD";
               }

               if (!var0.optString("item", "").isEmpty() && !var0.optString("source", "").isEmpty() && !var0.optString("destination", "").isEmpty()) {
                  return "TRANSFER";
               }
            }

            if (var2.equals("GUARD") && hasWord(var9, "patrol", "route", "post", "rounds")) {
               if (!var9.contains("patrol") && !var9.contains("route") && !var9.contains("rounds")) {
                  var0.put("mode", "post");
               } else {
                  var0.put("mode", "patrol");
                  var0.put("location", "");
               }

               return "GUARD_CONFIG";
            } else if (var2.equals("FOLLOW") && var10) {
               var0.put("mode", "");
               return "FOLLOW_VEHICLE";
            } else if (var2.equals("ENGAGE")
               && (var9.contains("cqb") || var9.contains("close quarter") || var9.contains("close_quarter") || var9.equals("on") || var9.equals("off"))) {
               var0.put("mode", var9.contains("off") ? "off" : "on");
               var0.put("target", "");
               var0.put("location", "");
               return "CQB";
            } else if (!var2.equals("LOOT")
               || !var9.contains("tree")
                  && !var9.contains("log")
                  && !var9.contains("timber")
                  && !var9.contains("lumber")
                  && !var9.contains("firewood")
                  && !var9.contains("chop")) {
               if (var2.equals("LOOT") && lootFilterFromEvidence(var9).isEmpty()) {
                  String var11 = var0.optString("target", "");
                  if (var11.isEmpty()) {
                     var11 = var0.optString("source", "");
                  }

                  if (!var11.isEmpty() && isContainerReference(var11)) {
                     var0.put("source", var11);
                     var0.put("target", "");
                     var0.put("mode", "");
                     return "INSPECT";
                  }
               }

               if (var2.equals("LOOT") && !lootFilterFromEvidence(var9).isEmpty()) {
                  var0.put("mode", lootFilterFromEvidence(var9));
                  if (var0.optInt("quantity", 1) < 1) {
                     var0.put("quantity", 1);
                  }
               }

               if (var3.equals("USE") || var3.equals("TAKE") || var3.equals("INGEST") || var3.equals("SWALLOW") || var3.equals("APPLY")) {
                  String var12 = consumeModeFromEvidence(var9);
                  if (!var12.isEmpty()) {
                     var0.put("mode", var12);
                     var0.put("target", "");
                     var0.put("source", "");
                     return "CONSUME";
                  }
               }

               if (var3.equals("DISTRIBUTE")
                  || var3.equals("SHARE")
                  || var3.equals("ALLOW")
                  || var3.equals("UNLOCK")
                  || var3.equals("PERMIT")
                  || var3.equals("OPEN_UP")) {
                  String var13 = var0.optString("source", "");
                  if (var13.isEmpty()) {
                     var13 = var0.optString("target", "");
                  }

                  if (!var13.isEmpty() && isContainerReference(var13)) {
                     var0.put("source", var13);
                     var0.put("target", "");
                     var0.put("item", "");
                     var0.put("mode", "allow_taking");
                     var0.put("all", false);
                     return "STORAGE";
                  }
               }

               if (var2.equals("TELL") || var2.equals("ORDER") || var2.equals("INSTRUCT") || var2.equals("RELAY") || var2.equals("COMMAND")) {
                  String var14 = var0.optString("mode", "").trim().toLowerCase(Locale.ROOT);
                  String var7 = normalizeType(var14);
                  if (isSupportedType(var7) && !var7.equals("NONE")) {
                     LLMActionProposal.Type var19 = LLMActionProposal.Type.valueOf(var7);
                     var0.put("mode", modeAllowed(var19, var14) ? var14 : "");
                     return var7;
                  }
               }

               if (var3.equals("STOP")
                  || var3.equals("HALT")
                  || var3.equals("CEASE")
                  || var3.equals("PARK")
                  || var3.equals("PULL_OVER")
                  || var3.equals("BRAKE")) {
                  if (var9.contains("car")
                     || var9.contains("vehicle")
                     || var9.contains("truck")
                     || var9.contains("van")
                     || var9.contains("driving")
                     || var9.contains("engine")) {
                     return "STOP_DRIVING";
                  }

                  if (var9.contains("loot") || var9.contains("search") || var9.contains("scaveng")) {
                     return "STOP_LOOT";
                  }

                  if (var9.contains("farm") || var9.contains("crop") || var9.contains("garden")) {
                     var0.put("mode", "off");
                     var0.put("target", "");
                     return "FARM";
                  }

                  if (var9.contains("logging") || var9.contains("lumber") || var9.contains("chop") || var9.contains("tree") || var9.contains("wood")) {
                     var0.put("mode", "off");
                     var0.put("target", "");
                     return "LUMBER";
                  }

                  if (var9.contains("moving")
                     || var9.contains("zombie")
                     || var9.contains("zed")
                     || var9.contains("walker")
                     || var9.contains("hostile")
                     || var9.contains("infected")) {
                     return "ENGAGE";
                  }

                  if (var3.equals("PARK") || var3.equals("PULL_OVER") || var3.equals("BRAKE")) {
                     return "STOP_DRIVING";
                  }
               }

               if (var2.equals("CONFIGURE") || var2.equals("SET") || var2.equals("SET_MODE")) {
                  if (var9.contains("crate") || var9.contains("container") || var9.contains("storage") || var9.contains("locker") || var9.contains("shelf")) {
                     String var15 = var0.optString("source", "");
                     if (var15.isEmpty()) {
                        var15 = var0.optString("target", "");
                     }

                     if (!var15.isEmpty()) {
                        var0.put("source", var15);
                        var0.put("target", "");
                     }

                     String var18 = var0.optString("mode", "").trim().toLowerCase(Locale.ROOT);
                     if (!modeAllowed(LLMActionProposal.Type.STORAGE, var18)) {
                        boolean var8 = var18.matches(".*(?:designate|purpose|role|hold|contain|assign|type|storage).*");
                        if (!var8 && !var18.isEmpty() && var0.optString("item", "").isEmpty()) {
                           var0.put("item", var18.replace('_', ' '));
                        }

                        var0.put("mode", var0.optString("item", "").isEmpty() ? "" : "roles");
                     }

                     return "STORAGE";
                  }

                  if (var9.contains("slow") || var9.contains("fast") || var9.contains("medium") || var9.contains("speed")) {
                     return "SPEED";
                  }
               }

               return var2;
            } else {
               return "LUMBER";
            }
         } else {
            var0.put("mode", "equip");
            var0.put("destination", "");
            var0.put("location", "");
            return "LOADOUT";
         }
      }
   }

   private static String normalizeType(String var0) {
      String var1 = var0.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
      switch (var1) {
         case "ATTACK":
         case "KILL":
         case "FIGHT":
         case "UNALIVE":
         case "NEUTRALIZE":
         case "ELIMINATE":
         case "TAKE_OUT":
         case "TAKE_DOWN":
         case "PUT_DOWN":
         case "SHOOT":
         case "FIRE":
         case "ENGAGE_HOSTILE":
            return "ENGAGE";
         case "GET":
         case "GRAB":
         case "BRING":
         case "RETRIEVE":
         case "COLLECT":
            return "FETCH";
         case "DROP":
         case "PUT_AWAY":
         case "PACK":
         case "PUT":
         case "PLACE":
         case "DEPOSIT":
         case "STOCK":
         case "SHELVE":
            return "STORE";
         case "DELIVER":
         case "HAND_OVER":
         case "PASS":
         case "PASS_OVER":
         case "GIVE_ITEM":
            return "GIVE";
         case "GO":
         case "WALK":
         case "TRAVEL":
         case "GOTO":
         case "NAVIGATE":
         case "HEAD":
         case "MOVE_TO":
            return "MOVE";
         case "GUIDE":
         case "ESCORT":
         case "LEAD_THE_WAY":
            return "LEAD";
         case "STAY":
         case "HOLD_POSITION":
         case "STAND_GUARD":
         case "HOLD":
            return "WAIT";
         case "COME":
         case "FOLLOW_ME":
         case "STAY_WITH_ME":
            return "FOLLOW";
         case "FALL_BACK":
         case "PULL_BACK":
         case "BACK_OFF":
            return "RETREAT";
         case "GET_IN":
         case "BOARD":
         case "ENTER_CAR":
         case "HOP_IN":
         case "ENTER":
         case "CLIMB_IN":
         case "GET_ON":
            return "ENTER_VEHICLE";
         case "GET_OUT":
         case "LEAVE_VEHICLE":
         case "BAIL":
         case "JUMP_OUT":
         case "EXIT":
         case "LEAVE":
         case "DISEMBARK":
         case "GET_OFF":
            return "EXIT_VEHICLE";
         case "RECON":
         case "RECONNAISSANCE":
         case "PATROL_AHEAD":
            return "SCOUT";
         case "EQUIP":
         case "UNEQUIP":
         case "WEAR":
         case "WIELD":
            return "LOADOUT";
         case "STOW":
         case "STOW_EQUIPMENT":
         case "SWAP":
         case "SWAP_EQUIPMENT":
            return "LOADOUT";
         case "CRAFT_ITEM":
         case "CRAFT_ITEMS":
         case "ASSEMBLE":
         case "PRODUCE":
            return "CRAFT";
         case "HEAL":
         case "BANDAGE":
         case "PATCH_UP":
         case "MEDIC":
            return "TREAT";
         case "REPORT":
         case "CHECK_STATUS":
         case "SITREP":
            return "STATUS";
         case "LOOK":
         case "SEARCH":
         case "FIND":
         case "GATHER":
         case "SWEEP":
         case "COMB":
         case "SCAVENGE":
         case "SEARCH_AND_REPORT":
         case "SCOUR":
         case "RANSACK":
            return "LOOT";
         case "TALK":
         case "CHAT":
         case "SPEAK":
         case "CONVERSATION":
            return "NONE";
         case "DRINK":
         case "EAT":
         case "CONSUME_ITEM":
         case "DRINK_WATER":
         case "EAT_FOOD":
            return "CONSUME";
         case "CHECK":
         case "INSPECT_CONTAINER":
         case "LOOK_IN":
            return "INSPECT";
         case "WAIT_HERE":
         case "HOLD_FIRE":
            return "WAIT";
         case "DEFEND":
         case "DEFENSIVE":
         case "STANCE_DEFENSIVE":
            return "STANCE";
         case "CLEAN":
         case "WASH":
         case "WASH_SELF":
            return "CHORE";
         case "CARRY":
         case "HAUL":
         case "PORTAGE":
         case "MOVE_ITEMS":
            return "JOB";
         case "RELIEVE":
         case "REPLACE":
         case "TAKE_OVER":
            return "JOB";
         case "SHOOT_AT":
         case "OPEN_FIRE":
            return "ENGAGE";
         case "FLEE":
         case "RUN_AWAY":
         case "RUN":
            return "RETREAT";
         case "FORTIFY":
         case "BARRICADE":
            return "CHORE";
         case "SEEK_COVER":
         case "COVER":
            return "RETREAT";
         case "HALT":
         case "STOP":
            return "WAIT";
         case "PROCEED":
         case "CONTINUE":
            return "MOVE";
         case "TEND":
         case "TEND_CROPS":
         case "FARM_WORK":
         case "CULTIVATE":
         case "PLANT":
         case "SOW":
            return "FARM";
         case "CHOP":
         case "CHOP_TREES":
         case "FELL":
         case "FELL_TREES":
         case "LOG":
         case "SAW":
            return "LUMBER";
         case "DESIGNATE":
         case "ASSIGN":
         case "ASSIGN_STORAGE":
         case "SET_STORAGE":
         case "MARK":
            return "STORAGE";
         case "OPEN":
         case "OPEN_CONTAINER":
         case "PEEK":
            return "INSPECT";
         case "RISE":
         case "STAND":
         case "STAND_UP":
         case "GETUP":
         case "GET_OFF_GROUND":
            return "GET_UP";
         case "REST":
         case "TAKE_BREAK":
         case "PAUSE":
         case "BREATHER":
            return "BREAK";
         case "REASSEMBLE":
         case "RALLY":
         case "GROUP_UP":
         case "FORM_UP":
            return "REGROUP";
         case "CEASE_LOOTING":
         case "STOP_SEARCHING":
         case "STOP_LOOTING":
            return "STOP_LOOT";
         case "PICK_UP":
         case "PICKUP_GROUND":
         case "LIFT":
            return "PICKUP";
         case "MOVE_ITEM":
         case "SHIFT":
         case "RELOCATE":
            return "TRANSFER";
         case "PATROL":
            return "GUARD_CONFIG";
         case "HARVEST":
         case "TEND_FARM":
            return "FARM";
         case "DO":
         case "PERFORM":
         case "EXECUTE":
         case "ACT":
            return "NONE";
         default:
            return var1;
      }
   }

   private static String unwrapJsonFence(String var0) {
      String var1 = var0.trim();
      Matcher var2 = FENCE_BLOCK.matcher(var1);
      if (var2.find()) {
         var1 = var2.group(1).trim();
      }

      if (var1.startsWith("```")) {
         int var3 = var1.indexOf(10);
         if (var3 >= 0 && var1.substring(0, var3).matches("(?i)```(?:json)?\\s*")) {
            var1 = var1.substring(var3 + 1).trim();
         }
      }

      if (var1.endsWith("```")) {
         var1 = var1.substring(0, var1.length() - 3).trim();
      }

      if (!var1.startsWith("{")) {
         var1 = firstJsonObject(var1);
      }

      return var1.trim();
   }

   private static String firstJsonObject(String var0) {
      int var1 = var0.indexOf(123);
      if (var1 < 0) {
         return var0;
      } else {
         int var2 = 0;
         boolean var3 = false;
         boolean var4 = false;

         for (int var5 = var1; var5 < var0.length(); var5++) {
            char var6 = var0.charAt(var5);
            if (var3) {
               if (var4) {
                  var4 = false;
               } else if (var6 == '\\') {
                  var4 = true;
               } else if (var6 == '"') {
                  var3 = false;
               }
            } else if (var6 == '"') {
               var3 = true;
            } else if (var6 == '{') {
               var2++;
            } else if (var6 == '}') {
               if (--var2 == 0) {
                  return var0.substring(var1, var5 + 1);
               }
            }
         }

         return var0;
      }
   }

   public static JSONObject schema() {
      JSONObject var0 = new JSONObject();
      JSONArray var1 = new JSONArray();

      for (LLMActionProposal.Type var5 : LLMActionProposal.Type.values()) {
         var1.put(var5.name());
      }

      var0.put("type", new JSONObject().put("type", "string").put("enum", var1));
      var0.put("mode", new JSONObject().put("type", "string").put("enum", new JSONArray(Arrays.asList(MODE_VALUES))));

      for (String var10 : WORD_FIELDS) {
         if (!var10.equals("mode")) {
            var0.put(var10, new JSONObject().put("type", "string").put("maxLength", 160));
         }
      }

      var0.put("quantity", new JSONObject().put("type", "integer").put("minimum", 0).put("maximum", 10000));
      var0.put("all", new JSONObject().put("type", "boolean"));
      var0.put(
         "deliveries",
         new JSONObject()
            .put("type", "array")
            .put("maxItems", 4)
            .put(
               "items",
               new JSONObject()
                  .put("type", "object")
                  .put("additionalProperties", false)
                  .put("required", new JSONArray(Arrays.asList("target", "quantity")))
                  .put(
                     "properties",
                     new JSONObject()
                        .put("target", new JSONObject().put("type", "string").put("minLength", 1).put("maxLength", 160))
                        .put("quantity", new JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 20))
                  )
            )
      );
      JSONObject var7 = new JSONObject()
         .put("type", "object")
         .put("properties", var0)
         .put("required", new JSONArray(FIELDS))
         .put("additionalProperties", false);
      return new JSONObject()
         .put("type", "object")
         .put("additionalProperties", false)
         .put("required", new JSONArray(Arrays.asList("dialogue", "relationship", "action")))
         .put(
            "properties",
            new JSONObject()
               .put("dialogue", new JSONObject().put("type", "string").put("maxLength", 720))
               .put("relationship", new JSONObject().put("type", "string").put("enum", new JSONArray(Arrays.asList("UPDATE", "SKIP"))))
               .put("action", var7)
         );
   }

   static JSONObject schema(LLMActionProposal.Type var0) {
      JSONObject var1 = schema();
      if (var0 == null) {
         return var1;
      } else {
         JSONObject var2 = var1.getJSONObject("properties").getJSONObject("action").getJSONObject("properties");
         var2.put("type", new JSONObject().put("type", "string").put("enum", new JSONArray(Arrays.asList(var0.name()))));
         Set var3 = schemaWords(var0);

         for (String var7 : WORD_FIELDS) {
            if (var7.equals("mode")) {
               var2.put(var7, new JSONObject().put("type", "string").put("enum", new JSONArray(Arrays.asList(schemaModes(var0)))));
            } else if (!var3.contains(var7)) {
               var2.put(var7, new JSONObject().put("type", "string").put("enum", new JSONArray(Arrays.asList(""))));
            }
         }

         if (!mayUseQuantity(var0)) {
            var2.put("quantity", new JSONObject().put("type", "integer").put("enum", new JSONArray(Arrays.asList(1))));
         }

         if (var0 == LLMActionProposal.Type.RESUPPLY || var0 == LLMActionProposal.Type.LOOT || var0 == LLMActionProposal.Type.CRAFT) {
            var2.getJSONObject("quantity").put("minimum", 1);
         }

         if (var0 == LLMActionProposal.Type.FETCH
            || var0 == LLMActionProposal.Type.GIVE
            || var0 == LLMActionProposal.Type.STORE
            || var0 == LLMActionProposal.Type.TRANSFER
            || var0 == LLMActionProposal.Type.PICKUP) {
            var2.getJSONObject("quantity").put("maximum", 1000);
         }

         if (var0 != LLMActionProposal.Type.FETCH
            && var0 != LLMActionProposal.Type.GIVE
            && var0 != LLMActionProposal.Type.STORE
            && var0 != LLMActionProposal.Type.TRANSFER
            && var0 != LLMActionProposal.Type.PICKUP
            && var0 != LLMActionProposal.Type.RESUPPLY
            && var0 != LLMActionProposal.Type.LOOT) {
            var2.put("all", new JSONObject().put("type", "boolean").put("enum", new JSONArray(Arrays.asList(false))));
         }

         if (var0 != LLMActionProposal.Type.COOK) {
            var2.put("deliveries", new JSONObject().put("type", "array").put("maxItems", 0));
         }

         return var1;
      }
   }

   private static Set<String> schemaWords(LLMActionProposal.Type var0) {
      HashSet var1 = new HashSet();
      if (var0 != LLMActionProposal.Type.NONE) {
         var1.add("actor");
      }

      switch (var0) {
         case FETCH:
            var1.addAll(Arrays.asList("item", "source", "target"));
            break;
         case GIVE:
            var1.addAll(Arrays.asList("item", "target"));
            break;
         case STORE:
            var1.addAll(Arrays.asList("item", "source", "destination"));
            break;
         case TRANSFER:
            var1.addAll(Arrays.asList("item", "source", "destination"));
            break;
         case PICKUP:
            var1.addAll(Arrays.asList("item", "source", "target"));
            break;
         case INSPECT:
         case STORAGE:
            var1.add("source");
            break;
         case MOVE:
         case WAIT:
         case LEAD:
         case RETREAT:
         case SCOUT:
         case GUARD:
         case DISENGAGE:
         case DRIVE:
            var1.add("location");
            break;
         case FOLLOW:
         case REGROUP:
         case ENGAGE:
         case ENTER_VEHICLE:
         case FOLLOW_VEHICLE:
            var1.add("target");
            break;
         case LOOT:
            var1.addAll(Arrays.asList("item", "target", "location"));
         case STOP_LOOT:
         case RELOAD:
         case BREAK:
         case GET_UP:
         case STANCE:
         case ROE:
         case CQB:
         case SLEEP:
         case EXIT_VEHICLE:
         default:
            break;
         case JOB:
            var1.addAll(Arrays.asList("target", "item", "location"));
            break;
         case COOK:
            var1.addAll(Arrays.asList("item", "target"));
            break;
         case CRAFT:
            var1.addAll(Arrays.asList("item", "source", "destination"));
            break;
         case GUARD_CONFIG:
            var1.addAll(Arrays.asList("location", "item"));
            break;
         case FARM:
            var1.addAll(Arrays.asList("location", "item"));
            break;
         case LUMBER:
            var1.add("location");
            break;
         case LOADOUT:
            var1.addAll(Arrays.asList("item", "source", "target", "destination"));
            break;
         case CONSUME:
            var1.addAll(Arrays.asList("item", "source"));
            break;
         case READ:
            var1.addAll(Arrays.asList("item", "source"));
            break;
         case TREAT:
            var1.addAll(Arrays.asList("target", "location"));
            break;
         case CHORE:
            var1.addAll(Arrays.asList("item", "location"));
            break;
         case MAINTAIN:
            var1.add("item");
            break;
         case RESUPPLY:
            var1.add("item");
            var1.add("source");
            var1.add("target");
      }

      if (var0 == LLMActionProposal.Type.STORAGE) {
         var1.add("item");
      }

      return var1;
   }

   private static String[] schemaModes(LLMActionProposal.Type var0) {
      switch (var0) {
         case LOOT:
            return new String[]{"food", "medical", "combat", "crafting", "clothing", "books", "item"};
         case STOP_LOOT:
         case RELOAD:
         case BREAK:
         case GET_UP:
         case GUARD:
         case ENGAGE:
         case DISENGAGE:
         case COOK:
         case CRAFT:
         case READ:
         case SLEEP:
         case EXIT_VEHICLE:
         case DRIVE:
         case FOLLOW_VEHICLE:
         case STOP_DRIVING:
         case CANCEL:
         default:
            return new String[]{""};
         case STANCE:
            return new String[]{"aggressive", "defensive", "passive"};
         case ROE:
            return new String[]{"mixed", "melee", "ranged"};
         case CQB:
            return new String[]{"on", "off"};
         case JOB:
            return new String[]{"none", "cook", "hauler", "lumberjack", "farmer", "guard"};
         case GUARD_CONFIG:
            return new String[]{"post", "patrol", "firearm"};
         case FARM:
            return new String[]{"on", "off", "crop", "seed_wait", "seed_now", "target"};
         case LUMBER:
            return new String[]{"on", "off", "saw_logs", "keep_logs", "target_logs", "target_planks", "drop"};
         case STORAGE:
            return new String[]{"roles", "allow_taking", "protect"};
         case LOADOUT:
            return new String[]{"equip", "stow", "swap", "unequip"};
         case CONSUME:
            return new String[]{"eat", "drink", "medicine"};
         case TREAT:
            return new String[]{"all", "body_part"};
         case CHORE:
            return new String[]{"wash_self", "wash_clothes", "wring_clothes", "fill_water", "remove_corpses", "secure"};
         case MAINTAIN:
            return new String[]{"ammo", "battery", "inspect", "all"};
         case RESUPPLY:
            return new String[]{""};
         case ENTER_VEHICLE:
            return new String[]{"passenger", "driver"};
         case SPEED:
            return new String[]{"slow", "normal", "fast", "medium"};
         case STATUS:
            return new String[]{"order", "self", "health", "loadout", "stock", "safehouse"};
      }
   }

   private static boolean mayUseQuantity(LLMActionProposal.Type var0) {
      return var0 == LLMActionProposal.Type.FETCH
         || var0 == LLMActionProposal.Type.GIVE
         || var0 == LLMActionProposal.Type.STORE
         || var0 == LLMActionProposal.Type.TRANSFER
         || var0 == LLMActionProposal.Type.PICKUP
         || var0 == LLMActionProposal.Type.COOK
         || var0 == LLMActionProposal.Type.LOADOUT
         || var0 == LLMActionProposal.Type.GUARD_CONFIG
         || var0 == LLMActionProposal.Type.FARM
         || var0 == LLMActionProposal.Type.LUMBER
         || var0 == LLMActionProposal.Type.RESUPPLY
         || var0 == LLMActionProposal.Type.LOOT
         || var0 == LLMActionProposal.Type.CRAFT;
   }

   private static String string(JSONObject var0, String var1, int var2) {
      Object var3 = var0.get(var1);
      require(var3 instanceof String, "Expected text: " + var1);
      String var4 = (String)var3;
      require(var4.length() <= var2 && var4.chars().noneMatch(Character::isISOControl), "Invalid text: " + var1);
      return var4.trim();
   }

   private static void require(boolean var0, String var1) {
      if (!var0) {
         throw new IllegalArgumentException(var1);
      }
   }

   static {
      for (String var3 : "mak=make giv=give grb=grab fil=fill tak=take brng=bring cok=cook coik=cook leed=lead waut=wait hanf=hand grap=grab pas=pass fetsh=fetch treet=treat epuip=equip eqiup=equip fech=fetch folow=follow"
         .split(" ")) {
         SHORT_TYPOS.put(var3.substring(0, var3.indexOf(61)), var3.substring(var3.indexOf(61) + 1));
      }

      NEAR_VERB_WORDS = new HashSet<>(
         Arrays.asList(
            "sore",
            "dive",
            "teat",
            "scot",
            "seep",
            "path",
            "wing",
            "brig",
            "stat",
            "fore",
            "bake",
            "bali",
            "bard",
            "bing",
            "boar",
            "chang",
            "flan",
            "insect",
            "marc",
            "pant",
            "plan",
            "sang",
            "shot",
            "star",
            "stats",
            "weld",
            "wild",
            "stoop",
            "case",
            "trial",
            "shit",
            "putt",
            "sour"
         )
      );
      FIELDS = new HashSet<>(Arrays.asList("type", "mode", "actor", "target", "item", "source", "destination", "location", "quantity", "all", "deliveries"));
      FENCE_BLOCK = Pattern.compile("(?is)```(?:json)?\\s*(\\{.*?\\})\\s*```");
      NOT_AN_ITEM = Pattern.compile(
         "^(?:over|back|bak|up|on|off|out|outta|ouf|clear|rid|into|in|to|together|down|away|going|moving|reading|us|me|yourself)\\b.*|^five$|^(?:.+\\s)?(?:equipped|treated|planted|filled|loaded|patched|cooked|cooking|moved|stopped|reloaded|pulled|turned|attacked|made|fixed|bandaged|done|read|going),?(?:\\s(?:on|in|into|for|from|up|off|over|with|and|then|now|where|so|back)\\b.*)?$|^(?:(?:a|some|quick|short|little|your)\\s+)*(?:breather|break|breka|rest|sleep|slep|slepe|nap|downtime|look|peek|status|sitrep|report|count|speed)\\b.*|.*\\ba look$|.*\\b(?:look|peek) (?:inside|in|at|into)\\b.*|.*\\b(?:job|role|duty)\\b.*|.*\\busing\\b.*|.*\\b(?:slower|faster|quicker)\\b.*|.*\\b(?:zombies?|zeds?|walkers?|infected)\\b.*|.*\\bback (?:in|into|to)\\b.*|.* on$"
      );
      lastFastOrderFailure = "";
      CONSUME_MODE_WORDS = new String[][]{
         {"medicine", "painkiller", "pills", "antibiotic", "vitamin", "medicine", "beta blocker", "antidepressant", "sleeping tablet", "medication"},
         {"drink", "water", "soda", "juice", "beer", "coffee", "milk", "bottle of"},
         {"eat", "food", "sandwich", "apple", "bread", "steak", "meal", "ration", "cereal"}
      };
      LOOT_FILTER_WORDS = new String[][]{
         {"medical", "medical", "medicine", "medkit", "bandage", "first aid", "pills", "antiseptic"},
         {"food", "food", "edible", "ration", "groceries", "something to eat", "eatable"},
         {"combat", "combat", "weapon", "ammo", "ammunition", "firearm", "gun"},
         {"crafting", "crafting", "craft", "material", "tool", "nails", "components"},
         {"clothing", "clothing", "clothes", "garment", "apparel", "outfit"},
         {"books", "books", "book", "magazine", "literature", "skill book", "manual"}
      };
   }

   public static final class Delivery {
      public final String target;
      public final int quantity;

      private Delivery(JSONObject var1) {
         LLMActionProposal.require(var1.keySet().equals(new HashSet<>(Arrays.asList("target", "quantity"))), "Unexpected cooking delivery fields");
         this.target = LLMActionProposal.string(var1, "target", 160);
         LLMActionProposal.require(!this.target.isEmpty(), "Name every cooking recipient");
         Object var2 = var1.get("quantity");
         LLMActionProposal.require(var2 instanceof Integer || var2 instanceof Long, "Delivery quantity must be an integer");
         long var3 = ((Number)var2).longValue();
         LLMActionProposal.require(var3 > 0L && var3 <= 20L, "Invalid cooking delivery quantity");
         this.quantity = (int)var3;
      }

      JSONObject toJson() {
         return new JSONObject().put("target", this.target).put("quantity", this.quantity);
      }
   }

   public static final class Envelope {
      public final String dialogue;
      public final boolean relationship;
      public final LLMActionProposal action;

      private Envelope(String var1, boolean var2, LLMActionProposal var3) {
         this.dialogue = var1;
         this.relationship = var2;
         this.action = var3;
      }
   }

   public static enum Type {
      NONE,
      FETCH,
      GIVE,
      STORE,
      TRANSFER,
      PICKUP,
      INSPECT,
      MOVE,
      WAIT,
      FOLLOW,
      LEAD,
      REGROUP,
      RETREAT,
      SCOUT,
      LOOT,
      STOP_LOOT,
      RELOAD,
      BREAK,
      GET_UP,
      STANCE,
      ROE,
      CQB,
      GUARD,
      ENGAGE,
      DISENGAGE,
      JOB,
      COOK,
      CRAFT,
      GUARD_CONFIG,
      FARM,
      LUMBER,
      STORAGE,
      LOADOUT,
      CONSUME,
      READ,
      TREAT,
      CHORE,
      MAINTAIN,
      SLEEP,
      RESUPPLY,
      ENTER_VEHICLE,
      EXIT_VEHICLE,
      DRIVE,
      FOLLOW_VEHICLE,
      STOP_DRIVING,
      SPEED,
      CANCEL,
      STATUS;
   }
}
