package npcfw.safehouse.guard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCTranslation;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.SafehouseStorageAccess;
import zombie.entity.components.crafting.recipe.OutputMapper;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.OutputScript;
import zombie.scripting.objects.Item;

public final class GuardArmoryScanner {
   private static final long CACHE_TTL_MS = 1000L;
   private static final HashMap<String, GuardArmoryScanner.CachedScan> CACHE = new HashMap<>();

   private GuardArmoryScanner() {
   }

   public static GuardArmoryScanner.ScanResult scan(String var0) {
      String var1 = var0 != null ? var0.trim() : "";
      long var2 = System.currentTimeMillis();
      synchronized (CACHE) {
         GuardArmoryScanner.CachedScan var5 = CACHE.get(var1);
         if (var5 != null && var2 - var5.createdAtMs < 1000L) {
            return var5.result;
         }
      }

      GuardArmoryScanner.ScanResult var10 = scanUncached(var1);
      synchronized (CACHE) {
         CACHE.put(var1, new GuardArmoryScanner.CachedScan(var2, var10));
         return var10;
      }
   }

   public static void invalidate(String var0) {
      synchronized (CACHE) {
         if (var0 != null && !var0.trim().isEmpty()) {
            CACHE.remove(var0.trim());
         } else {
            CACHE.clear();
         }
      }
   }

   public static void invalidateAll() {
      synchronized (CACHE) {
         CACHE.clear();
      }
   }

   private static GuardArmoryScanner.ScanResult scanUncached(String var0) {
      return scan(SafehouseManager.getInstance().getPlayerBase(), NPCManager.getInstance().getGuardJobConfig(var0), var0);
   }

   public static GuardArmoryScanner.ScanResult scan(FactionBase var0, GuardJobConfig var1, String var2) {
      if (var1 == null) {
         return new GuardArmoryScanner.ScanResult(
            false,
            "INVALID_GUARD",
            NPCTranslation.text("IGUI_NPCFW_Backend_GuardConfigurationUnavailable", "Guard configuration is unavailable."),
            false,
            0,
            0,
            0,
            0,
            Collections.emptyList()
         );
      } else if (var0 == null) {
         return new GuardArmoryScanner.ScanResult(
            true,
            "NO_SAFEHOUSE",
            NPCTranslation.text("IGUI_NPCFW_Backend_ClaimSafehouseBeforeArmory", "Claim a safehouse before configuring an armory."),
            true,
            0,
            0,
            0,
            0,
            Collections.emptyList()
         );
      } else {
         int var3 = 0;
         int var4 = 0;
         int var5 = 0;
         int var6 = 0;
         LinkedHashSet<ItemContainer> var7 = new LinkedHashSet();
         LinkedHashSet<ItemContainer> var8 = new LinkedHashSet();

         for (FactionBase.StorageAssignment var10 : var0.getStorageAssignments()) {
            if (var10 != null) {
               boolean var11 = SafehouseStorageAccess.acceptsRole(var10, "WEAPONS_FIREARMS");
               boolean var12 = SafehouseStorageAccess.acceptsRole(var10, "AMMO_MAGAZINES");
               if (var11 || var12) {
                  ItemContainer var13 = SafehouseStorageAccess.resolveStorage(var10);
                  if (var11) {
                     var3++;
                     if (var13 != null) {
                        var5++;
                        var7.add(var13);
                     }
                  }

                  if (var12) {
                     var4++;
                     if (var13 != null) {
                        var6++;
                     }
                  }

                  if (var13 != null) {
                     var8.add(var13);
                  }
               }
            }
         }

         LinkedHashMap<String, MutableFirearmOption> var17 = new LinkedHashMap();

         for (ItemContainer var20 : var7) {
            for (InventoryItem var26 : directItems(var20)) {
               if (var26 instanceof HandWeapon) {
                  HandWeapon var14 = (HandWeapon)var26;
                  if (var14.isRanged() && var14.getCondition() > 0) {
                     GuardArmoryScanner.MutableFirearmOption var15 = optionFor(var17, var14);
                     var15.addStoredWeapon(var14);
                  }
               }
            }
         }

         includeIssuedWeapon(var2, var1, var17);
         ArrayList var19 = new ArrayList();

         for (ItemContainer var24 : var8) {
            var19.addAll(directItems(var24));
         }

         HashMap var22 = new HashMap();
         IsoNPC var25 = NPCManager.getInstance().getNPC(var2);

         for (GuardArmoryScanner.MutableFirearmOption var29 : var17.values()) {
            var29.countCompatibleSupplies(var19, var22);
            var29.countGuardSupplies(var25);
         }

         ArrayList var28 = new ArrayList();

         for (GuardArmoryScanner.MutableFirearmOption var32 : var17.values()) {
            var28.add(var32.freeze());
         }

         var28.sort(
            Comparator.comparing(GuardArmoryScanner.FirearmOption::getDisplayName, String.CASE_INSENSITIVE_ORDER)
               .thenComparing(GuardArmoryScanner.FirearmOption::getFullType, String.CASE_INSENSITIVE_ORDER)
         );
         boolean var31 = var5 == var3 && var6 == var4;
         String var16;
         String var33;
         if (var3 <= 0) {
            var33 = "NO_WEAPON_STORAGE";
            var16 = NPCTranslation.text("IGUI_NPCFW_Backend_AssignWeaponsStorage", "Assign a Weapons storage to configure guard firearms.");
         } else if (var28.isEmpty()) {
            if (var5 <= 0) {
               var33 = "ARMORY_NOT_LOADED";
               var16 = NPCTranslation.text("IGUI_NPCFW_Backend_WeaponsStorageNotLoaded", "Assigned Weapons storage is not currently loaded.");
            } else if (!var31) {
               var33 = "PARTIAL";
               var16 = NPCTranslation.text("IGUI_NPCFW_Backend_NoLoadedArmoryFirearms", "No ranged firearms found in the loaded armory storage.");
            } else {
               var33 = "EMPTY";
               var16 = NPCTranslation.text("IGUI_NPCFW_Backend_NoStoredArmoryFirearms", "No ranged firearms are stored in assigned Weapons storage.");
            }
         } else if (!var31) {
            var33 = "PARTIAL";
            var16 = NPCTranslation.text("IGUI_NPCFW_Backend_PartialArmory", "Showing loaded armory storage; one or more assignments are not loaded.");
         } else {
            var33 = "READY";
            var16 = "";
         }

         return new GuardArmoryScanner.ScanResult(true, var33, var16, var31, var3, var4, var5, var6, var28);
      }
   }

   private static List<InventoryItem> directItems(ItemContainer var0) {
      return (List<InventoryItem>)(var0 != null && var0.getItems() != null ? new ArrayList<>(var0.getItems()) : Collections.emptyList());
   }

   private static List<InventoryItem> recursiveItems(ItemContainer var0) {
      ArrayList var1 = new ArrayList();
      collectItems(var0, var1, 0);
      return var1;
   }

   private static void collectItems(ItemContainer var0, List<InventoryItem> var1, int var2) {
      if (var0 != null && var0.getItems() != null && var2 <= 4) {
         for (InventoryItem var4 : new ArrayList<>(var0.getItems())) {
            if (var4 != null) {
               var1.add(var4);
               if (var4 instanceof InventoryContainer) {
                  collectItems(((InventoryContainer)var4).getInventory(), var1, var2 + 1);
               }
            }
         }
      }
   }

   private static GuardArmoryScanner.MutableFirearmOption optionFor(Map<String, GuardArmoryScanner.MutableFirearmOption> var0, HandWeapon var1) {
      String var2 = safe(var1.getFullType());
      String var3 = normalize(var2);
      GuardArmoryScanner.MutableFirearmOption var4 = (GuardArmoryScanner.MutableFirearmOption)var0.get(var3);
      if (var4 == null) {
         var4 = new GuardArmoryScanner.MutableFirearmOption(var1);
         var0.put(var3, var4);
      }

      return var4;
   }

   private static void includeIssuedWeapon(String var0, GuardJobConfig var1, Map<String, GuardArmoryScanner.MutableFirearmOption> var2) {
      if (var1.hasIssuedFirearm()) {
         String var3 = safe(var1.getIssuedFirearmType());
         IsoNPC var4 = NPCManager.getInstance().getNPC(var0);
         InventoryItem var5 = null;
         if (var4 != null && var4.getInventory() != null) {
            var5 = var4.getInventory().getItemWithIDRecursiv(var1.getIssuedFirearmItemId());
         }

         if (!(var5 instanceof HandWeapon) || !((HandWeapon)var5).isRanged() || !var3.isEmpty() && !sameType(var5.getFullType(), var3)) {
            if (!var3.isEmpty() && !var2.containsKey(normalize(var3))) {
               Item var9 = ScriptManager.instance != null ? ScriptManager.instance.getItem(var3) : null;
               if (var9 != null && var9.isRanged()) {
                  GuardArmoryScanner.MutableFirearmOption var7 = new GuardArmoryScanner.MutableFirearmOption(var3, var9.getDisplayName(), var9.getIcon());
                  var7.includesIssuedWeapon = true;
                  var2.put(normalize(var3), var7);
               }
            } else {
               GuardArmoryScanner.MutableFirearmOption var8 = (GuardArmoryScanner.MutableFirearmOption)var2.get(normalize(var3));
               if (var8 != null) {
                  var8.includesIssuedWeapon = true;
               }
            }
         } else {
            GuardArmoryScanner.MutableFirearmOption var6 = optionFor(var2, (HandWeapon)var5);
            var6.addIssuedWeapon((HandWeapon)var5);
         }
      }
   }

   public static GuardArmoryScanner.AmmoBoxMatch matchAmmoBox(InventoryItem var0, String var1, String var2) {
      if (var0 != null && !safe(var1).isEmpty()) {
         try {
            String var3 = safe(var0.getDoubleClickRecipe());
            CraftRecipe var4 = !var3.isEmpty() && ScriptManager.instance != null ? ScriptManager.instance.getCraftRecipe(var3) : null;
            if (var4 != null && var4.getOutputs() != null) {
               int var5 = 0;

               for (OutputScript var7 : var4.getOutputs()) {
                  if (var7 != null && var7.getPossibleResultItems() != null) {
                     for (Item var9 : var7.getPossibleResultItems()) {
                        if (var9 != null && sameType(var9.getFullName(), var1)) {
                           boolean var10 = sameType(var0.getFullType(), var2);
                           OutputMapper var11 = var7.getOutputMapper();
                           if (var11 != null) {
                              for (Item var13 : var11.getPatternForResult(var9)) {
                                 if (var13 != null && sameType(var13.getFullName(), var0.getFullType())) {
                                    var10 = true;
                                    break;
                                 }
                              }
                           }

                           if (var10) {
                              var5 = Math.max(var5, var7.getIntAmount());
                           }
                        }
                     }
                  }
               }

               return var5 > 0 ? new GuardArmoryScanner.AmmoBoxMatch(var4, var5) : null;
            } else {
               return null;
            }
         } catch (Throwable var14) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static int resolveBoxYield(InventoryItem var0, String var1, String var2, Map<String, Integer> var3) {
      if (var0 != null && !var1.isEmpty()) {
         String var4 = normalize(var0.getFullType()) + ">" + normalize(var1) + ">" + normalize(var2);
         Integer var5 = (Integer)var3.get(var4);
         if (var5 != null) {
            return var5;
         } else {
            GuardArmoryScanner.AmmoBoxMatch var6 = matchAmmoBox(var0, var1, var2);
            int var7 = var6 != null ? var6.getRoundYield() : 0;
            var3.put(var4, var7);
            return var7;
         }
      } else {
         return 0;
      }
   }

   private static int stackCount(InventoryItem var0) {
      return var0 != null ? Math.max(1, var0.getCount()) : 0;
   }

   private static String ammoType(HandWeapon var0) {
      return var0 != null && var0.getAmmoType() != null ? safe(var0.getAmmoType().getItemKey()) : "";
   }

   private static String safe(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   private static String normalize(String var0) {
      return safe(var0).toLowerCase(Locale.ROOT);
   }

   private static boolean sameType(String var0, String var1) {
      return !safe(var0).isEmpty() && normalize(var0).equals(normalize(var1));
   }

   private static int saturatedAdd(int var0, long var1) {
      long var3 = Math.max(0L, (long)var0) + Math.max(0L, var1);
      return var3 >= 2147483647L ? Integer.MAX_VALUE : (int)var3;
   }

   public static final class AmmoBoxMatch {
      private final CraftRecipe recipe;
      private final int roundYield;

      private AmmoBoxMatch(CraftRecipe var1, int var2) {
         this.recipe = var1;
         this.roundYield = Math.max(0, var2);
      }

      public CraftRecipe getRecipe() {
         return this.recipe;
      }

      public int getRoundYield() {
         return this.roundYield;
      }
   }

   private static final class CachedScan {
      private final long createdAtMs;
      private final GuardArmoryScanner.ScanResult result;

      private CachedScan(long var1, GuardArmoryScanner.ScanResult var3) {
         this.createdAtMs = var1;
         this.result = var3;
      }
   }

   public static final class FirearmOption {
      private final String fullType;
      private final String displayName;
      private final String iconName;
      private final int storageGunCount;
      private final boolean includesIssuedWeapon;
      private final String ammoType;
      private final String magazineType;
      private final boolean externalMagazine;
      private final int magazineCapacity;
      private final int magazineCount;
      private final int roundsInMagazines;
      private final int loadedGunRounds;
      private final int looseRounds;
      private final int boxedRounds;
      private final int reserveRounds;
      private final int totalRounds;
      private final int guardMagazineCount;
      private final int guardMagazineRounds;

      private FirearmOption(
         String var1,
         String var2,
         String var3,
         int var4,
         boolean var5,
         String var6,
         String var7,
         boolean var8,
         int var9,
         int var10,
         int var11,
         int var12,
         int var13,
         int var14,
         int var15,
         int var16
      ) {
         this.fullType = var1;
         this.displayName = var2;
         this.iconName = var3;
         this.storageGunCount = var4;
         this.includesIssuedWeapon = var5;
         this.ammoType = var6;
         this.magazineType = var7;
         this.externalMagazine = var8;
         this.magazineCapacity = var9;
         this.magazineCount = var10;
         this.roundsInMagazines = var11;
         this.loadedGunRounds = var12;
         this.looseRounds = var13;
         this.boxedRounds = var14;
         this.reserveRounds = GuardArmoryScanner.saturatedAdd(var13, (long)var14);
         this.totalRounds = GuardArmoryScanner.saturatedAdd(GuardArmoryScanner.saturatedAdd(this.reserveRounds, (long)var11), (long)var12);
         this.guardMagazineCount = var15;
         this.guardMagazineRounds = var16;
      }

      public String getFullType() {
         return this.fullType;
      }

      public String getDisplayName() {
         return this.displayName;
      }

      public String getIconName() {
         return this.iconName;
      }

      public int getStorageGunCount() {
         return this.storageGunCount;
      }

      public boolean includesIssuedWeapon() {
         return this.includesIssuedWeapon;
      }

      public String getAmmoType() {
         return this.ammoType;
      }

      public String getMagazineType() {
         return this.magazineType;
      }

      public boolean usesExternalMagazine() {
         return this.externalMagazine;
      }

      public int getMagazineCapacity() {
         return this.magazineCapacity;
      }

      public int getMagazineCount() {
         return this.magazineCount;
      }

      public int getRoundsInMagazines() {
         return this.roundsInMagazines;
      }

      public int getLoadedGunRounds() {
         return this.loadedGunRounds;
      }

      public int getLooseRounds() {
         return this.looseRounds;
      }

      public int getBoxedRounds() {
         return this.boxedRounds;
      }

      public int getReserveRounds() {
         return this.reserveRounds;
      }

      public int getTotalRounds() {
         return this.totalRounds;
      }

      public int getGuardMagazineCount() {
         return this.guardMagazineCount;
      }

      public int getGuardMagazineRounds() {
         return this.guardMagazineRounds;
      }
   }

   private static final class MutableFirearmOption {
      private final String fullType;
      private final String displayName;
      private final String iconName;
      private HandWeapon representative;
      private HandWeapon issuedWeapon;
      private int storageGunCount;
      private boolean includesIssuedWeapon;
      private int insertedMagazineCount;
      private int insertedMagazineRounds;
      private int loadedGunRounds;
      private int countedMagazineCount;
      private int countedMagazineRounds;
      private int countedLooseRounds;
      private int countedBoxedRounds;
      private int guardMagazineCount;
      private int guardMagazineRounds;

      private MutableFirearmOption(HandWeapon var1) {
         this(
            GuardArmoryScanner.safe(var1.getFullType()),
            GuardArmoryScanner.safe(var1.getDisplayName()),
            var1.getScriptItem() != null ? GuardArmoryScanner.safe(var1.getScriptItem().getIcon()) : ""
         );
         this.representative = var1;
      }

      private MutableFirearmOption(String var1, String var2, String var3) {
         this.fullType = var1;
         this.displayName = !var2.isEmpty() ? var2 : var1;
         this.iconName = var3;
      }

      private void addStoredWeapon(HandWeapon var1) {
         if (this.representative == null) {
            this.representative = var1;
         }

         this.storageGunCount = GuardArmoryScanner.saturatedAdd(this.storageGunCount, (long)GuardArmoryScanner.stackCount(var1));
         this.countLoadedWeapon(var1);
      }

      private void addIssuedWeapon(HandWeapon var1) {
         if (this.representative == null) {
            this.representative = var1;
         }

         this.issuedWeapon = var1;
         this.includesIssuedWeapon = true;
      }

      private void countLoadedWeapon(HandWeapon var1) {
         int var2 = GuardArmoryScanner.stackCount(var1);
         if (var1.usesExternalMagazine() && var1.isContainsClip()) {
            this.insertedMagazineCount = GuardArmoryScanner.saturatedAdd(this.insertedMagazineCount, (long)var2);
            this.insertedMagazineRounds = GuardArmoryScanner.saturatedAdd(this.insertedMagazineRounds, (long)var2 * Math.max(0, var1.getCurrentAmmoCount()));
         } else {
            this.loadedGunRounds = GuardArmoryScanner.saturatedAdd(this.loadedGunRounds, (long)var2 * Math.max(0, var1.getCurrentAmmoCount()));
         }
      }

      private void countCompatibleSupplies(List<InventoryItem> var1, Map<String, Integer> var2) {
         if (this.representative != null) {
            String var3 = GuardArmoryScanner.ammoType(this.representative);
            String var4 = GuardArmoryScanner.safe(this.representative.getMagazineType());
            String var5 = GuardArmoryScanner.safe(this.representative.getAmmoBox());
            GuardArmoryScanner.SupplyTally var6 = new GuardArmoryScanner.SupplyTally();
            var6.addMagazine(this.insertedMagazineCount, 0);

            for (InventoryItem var8 : var1) {
               if (var8 != null && !(var8 instanceof HandWeapon)) {
                  String var9 = GuardArmoryScanner.safe(var8.getFullType());
                  int var10 = GuardArmoryScanner.stackCount(var8);
                  if (!var4.isEmpty() && GuardArmoryScanner.sameType(var9, var4)) {
                     var6.addMagazine(var10, Math.max(0, var8.getCurrentAmmoCount()));
                  } else if (!var3.isEmpty() && GuardArmoryScanner.sameType(var9, var3)) {
                     var6.addLooseRounds(var10);
                  } else {
                     int var11 = GuardArmoryScanner.resolveBoxYield(var8, var3, var5, var2);
                     if (var11 > 0) {
                        var6.addBoxStack(var10, var11);
                     }
                  }
               }
            }

            this.countedMagazineCount = var6.getMagazineCount();
            this.countedMagazineRounds = GuardArmoryScanner.saturatedAdd(var6.getRoundsInMagazines(), (long)this.insertedMagazineRounds);
            this.countedLooseRounds = var6.getLooseRounds();
            this.countedBoxedRounds = var6.getBoxedRounds();
         }
      }

      private void countGuardSupplies(IsoNPC var1) {
         if (var1 != null && var1.getInventory() != null && this.representative != null && this.issuedWeapon != null) {
            String var2 = GuardArmoryScanner.safe(this.representative.getMagazineType());
            if (this.issuedWeapon.usesExternalMagazine() && !var2.isEmpty()) {
               if (this.issuedWeapon.isContainsClip()) {
                  this.guardMagazineCount = 1;
                  this.guardMagazineRounds = Math.max(0, this.issuedWeapon.getCurrentAmmoCount());
               }

               for (InventoryItem var4 : GuardArmoryScanner.recursiveItems(var1.getInventory())) {
                  if (!(var4 instanceof HandWeapon) && GuardArmoryScanner.sameType(var4.getFullType(), var2)) {
                     int var5 = GuardArmoryScanner.stackCount(var4);
                     this.guardMagazineCount = GuardArmoryScanner.saturatedAdd(this.guardMagazineCount, (long)var5);
                     this.guardMagazineRounds = GuardArmoryScanner.saturatedAdd(this.guardMagazineRounds, (long)var5 * Math.max(0, var4.getCurrentAmmoCount()));
                  }
               }
            }
         }
      }

      private GuardArmoryScanner.FirearmOption freeze() {
         String var1 = GuardArmoryScanner.ammoType(this.representative);
         String var2 = this.representative != null ? GuardArmoryScanner.safe(this.representative.getMagazineType()) : "";
         boolean var3 = this.representative != null && this.representative.usesExternalMagazine();
         int var4 = this.representative != null ? Math.max(0, this.representative.getMaxAmmo()) : 0;
         return new GuardArmoryScanner.FirearmOption(
            this.fullType,
            this.displayName,
            this.iconName,
            this.storageGunCount,
            this.includesIssuedWeapon,
            var1,
            var2,
            var3,
            var4,
            this.countedMagazineCount,
            this.countedMagazineRounds,
            this.loadedGunRounds,
            this.countedLooseRounds,
            this.countedBoxedRounds,
            this.guardMagazineCount,
            this.guardMagazineRounds
         );
      }
   }

   public static final class ScanResult {
      private final boolean valid;
      private final String status;
      private final String message;
      private final boolean complete;
      private final int weaponStorageCount;
      private final int ammoStorageCount;
      private final int loadedWeaponStorageCount;
      private final int loadedAmmoStorageCount;
      private final List<GuardArmoryScanner.FirearmOption> firearms;

      private ScanResult(
         boolean var1, String var2, String var3, boolean var4, int var5, int var6, int var7, int var8, List<GuardArmoryScanner.FirearmOption> var9
      ) {
         this.valid = var1;
         this.status = var2;
         this.message = var3;
         this.complete = var4;
         this.weaponStorageCount = var5;
         this.ammoStorageCount = var6;
         this.loadedWeaponStorageCount = var7;
         this.loadedAmmoStorageCount = var8;
         this.firearms = Collections.unmodifiableList(new ArrayList<>(var9));
      }

      public boolean isValid() {
         return this.valid;
      }

      public String getStatus() {
         return this.status;
      }

      public String getMessage() {
         return this.message;
      }

      public boolean isComplete() {
         return this.complete;
      }

      public int getWeaponStorageCount() {
         return this.weaponStorageCount;
      }

      public int getAmmoStorageCount() {
         return this.ammoStorageCount;
      }

      public int getLoadedWeaponStorageCount() {
         return this.loadedWeaponStorageCount;
      }

      public int getLoadedAmmoStorageCount() {
         return this.loadedAmmoStorageCount;
      }

      public List<GuardArmoryScanner.FirearmOption> getFirearms() {
         return this.firearms;
      }

      public GuardArmoryScanner.FirearmOption find(String var1) {
         for (GuardArmoryScanner.FirearmOption var3 : this.firearms) {
            if (GuardArmoryScanner.sameType(var3.fullType, var1)) {
               return var3;
            }
         }

         return null;
      }
   }

   public static final class SupplyTally {
      private int magazineCount;
      private int roundsInMagazines;
      private int looseRounds;
      private int boxedRounds;

      public void addMagazine(int var1, int var2) {
         int var3 = Math.max(0, var1);
         this.magazineCount = GuardArmoryScanner.saturatedAdd(this.magazineCount, (long)var3);
         this.roundsInMagazines = GuardArmoryScanner.saturatedAdd(this.roundsInMagazines, (long)var3 * Math.max(0, var2));
      }

      public void addLooseRounds(int var1) {
         this.looseRounds = GuardArmoryScanner.saturatedAdd(this.looseRounds, (long)Math.max(0, var1));
      }

      public void addBoxStack(int var1, int var2) {
         this.boxedRounds = GuardArmoryScanner.saturatedAdd(this.boxedRounds, (long)Math.max(0, var1) * Math.max(0, var2));
      }

      public int getMagazineCount() {
         return this.magazineCount;
      }

      public int getRoundsInMagazines() {
         return this.roundsInMagazines;
      }

      public int getLooseRounds() {
         return this.looseRounds;
      }

      public int getBoxedRounds() {
         return this.boxedRounds;
      }

      public int getReserveRounds() {
         return GuardArmoryScanner.saturatedAdd(this.looseRounds, (long)this.boxedRounds);
      }
   }
}
