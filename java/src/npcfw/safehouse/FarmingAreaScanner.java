package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaTableIterator;
import zombie.Lua.LuaManager;
import zombie.globalObjects.CGlobalObjectSystem;
import zombie.globalObjects.CGlobalObjects;
import zombie.globalObjects.GlobalObject;
import zombie.globalObjects.GlobalObjectSystem;
import zombie.globalObjects.SGlobalObjects;

public final class FarmingAreaScanner {
   private static final FarmingAreaScanner INSTANCE = new FarmingAreaScanner();
   private static final long REFRESH_MS = 5000L;
   private static final int CHUNK_SIZE = 8;
   private final Map<FactionBase, FarmingAreaScanner.CachedBase> cache = new WeakHashMap<>();

   public static FarmingAreaScanner getInstance() {
      return INSTANCE;
   }

   private FarmingAreaScanner() {
   }

   public synchronized FarmingAreaScanner.ScanResult scan(FactionBase var1) {
      String var2 = signature(var1);
      long var3 = System.currentTimeMillis();
      FarmingAreaScanner.CachedBase var5 = this.cache.get(var1);
      if (var5 != null && var2.equals(var5.signature) && var3 < var5.refreshAfterMs) {
         return var5.result;
      } else {
         FarmingAreaScanner.ScanResult var6 = this.inspect(var1);
         this.cache.put(var1, new FarmingAreaScanner.CachedBase(var2, var6, var3 + 5000L));
         return var6;
      }
   }

   public synchronized void invalidate() {
      this.cache.clear();
   }

   private FarmingAreaScanner.ScanResult inspect(FactionBase var1) {
      FarmingCatalog.Snapshot var2 = FarmingCatalog.getInstance().snapshot();
      if (var1 != null && !var1.farmingAreas.isEmpty()) {
         GlobalObjectSystem var3 = farmingSystem();
         if (var3 == null) {
            return FarmingAreaScanner.ScanResult.unavailable(var1, var2);
         } else {
            ArrayList var4 = new ArrayList();
            FarmingAreaScanner.MutableCounts var5 = new FarmingAreaScanner.MutableCounts();
            HashSet var6 = new HashSet();
            boolean var7 = false;

            try {
               for (FactionBase.FarmingArea var9 : var1.farmingAreas) {
                  if (var9 != null && var9.enabled) {
                     var7 = true;
                     List<KahluaTable> var10 = inspectLiveArea(var9);
                     if (var10 != null) {
                        for (KahluaTable var24 : var10) {
                           int var25 = intValue(var24, "x", Integer.MIN_VALUE);
                           int var26 = intValue(var24, "y", Integer.MIN_VALUE);
                           int var27 = intValue(var24, "z", var9.z);
                           if (var25 != Integer.MIN_VALUE
                              && var26 != Integer.MIN_VALUE
                              && var27 == var9.z
                              && var25 >= var9.minX
                              && var25 <= var9.maxX
                              && var26 >= var9.minY
                              && var26 <= var9.maxY) {
                              String var28 = var25 + ":" + var26 + ":" + var27;
                              if (var6.add(var28)) {
                                 FarmingAreaScanner.PlantRef var29 = inspectPlant(var24, var25, var26, var27, var2, var9.areaId);
                                 var4.add(var29);
                                 var5.add(var29);
                              }
                           }
                        }
                     } else {
                        int var11 = Math.floorDiv(var9.minX, 8);
                        int var12 = Math.floorDiv(var9.maxX, 8);
                        int var13 = Math.floorDiv(var9.minY, 8);
                        int var14 = Math.floorDiv(var9.maxY, 8);

                        for (int var15 = var11; var15 <= var12; var15++) {
                           for (int var16 = var13; var16 <= var14; var16++) {
                              ArrayList<GlobalObject> var17 = var3.getObjectsInChunk(var15, var16);
                              if (var17 != null && !var17.isEmpty()) {
                                 for (GlobalObject var19 : var17) {
                                    if (inside(var9, var19)) {
                                       String var20 = var19.getX() + ":" + var19.getY() + ":" + var19.getZ();
                                       if (var6.add(var20)) {
                                          FarmingAreaScanner.PlantRef var21 = inspectPlant(var19, var2, var9.areaId);
                                          var4.add(var21);
                                          var5.add(var21);
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }

               return new FarmingAreaScanner.ScanResult(true, var7, 0, 0, var2.available, var2.crops.size(), var5, var4);
            } catch (Throwable var22) {
               return FarmingAreaScanner.ScanResult.unavailable(var1, var2);
            }
         }
      } else {
         return FarmingAreaScanner.ScanResult.empty(var2);
      }
   }

   private static List<KahluaTable> inspectLiveArea(FactionBase.FarmingArea var0) {
      if (var0 == null) {
         return null;
      } else {
         try {
            if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
               Object var1 = LuaManager.env.rawget("NPCFW_scanFarmerArea");
               if (var1 == null) {
                  return null;
               } else {
                  LuaReturn var2 = LuaManager.caller.protectedCall(LuaManager.thread, var1, var0.minX, var0.minY, var0.maxX, var0.maxY, var0.z);
                  if (var2 != null && var2.isSuccess() && var2.size() > 0 && var2.get(0) instanceof KahluaTable) {
                     ArrayList var3 = new ArrayList();
                     KahluaTableIterator var4 = ((KahluaTable)var2.get(0)).iterator();

                     while (var4.advance()) {
                        Object var5 = var4.getValue();
                        if (var5 instanceof KahluaTable) {
                           var3.add((KahluaTable)var5);
                        }
                     }

                     return var3;
                  } else {
                     return null;
                  }
               }
            } else {
               return null;
            }
         } catch (Throwable var6) {
            return null;
         }
      }
   }

   public static GlobalObjectSystem farmingSystem() {
      try {
         CGlobalObjectSystem var0 = CGlobalObjects.getSystemByName("farming");
         if (var0 != null) {
            return var0;
         }
      } catch (Throwable var2) {
      }

      try {
         return SGlobalObjects.getSystemByName("farming");
      } catch (Throwable var1) {
         return null;
      }
   }

   private static boolean inside(FactionBase.FarmingArea var0, GlobalObject var1) {
      return var1 != null
         && var1.getZ() == var0.z
         && var1.getX() >= var0.minX
         && var1.getX() <= var0.maxX
         && var1.getY() >= var0.minY
         && var1.getY() <= var0.maxY;
   }

   private static FarmingAreaScanner.PlantRef inspectPlant(GlobalObject var0, FarmingCatalog.Snapshot var1, String var2) {
      return inspectPlant(var0.getModData(), var0.getX(), var0.getY(), var0.getZ(), var1, var2);
   }

   private static FarmingAreaScanner.PlantRef inspectPlant(KahluaTable var0, int var1, int var2, int var3, FarmingCatalog.Snapshot var4, String var5) {
      String var6 = lower(stringValue(var0, "state", "unknown"));
      String var7 = stringValue(var0, "typeOfSeed", "none");
      int var8 = intValue(var0, "waterLvl");
      int var9 = intValue(var0, "waterNeeded");
      int var10 = intValue(var0, "waterNeededMax");
      int var11 = intValue(var0, "mildewLvl");
      int var12 = intValue(var0, "aphidLvl");
      int var13 = intValue(var0, "fliesLvl");
      int var14 = intValue(var0, "slugsLvl");
      int var15 = intValue(var0, "nbOfGrow");
      int var16 = intValue(var0, "fertilizer");
      boolean var17 = booleanValue(var0, "compost");
      boolean var18 = booleanValue(var0, "cursed");
      boolean var19 = "plow".equals(var6);
      boolean var20 = "dead".equals(var6) || "rotten".equals(var6) || "destroyed".equals(var6) || "harvested".equals(var6);
      boolean var21 = "seeded".equals(var6) && !var20;
      boolean var22 = var21 && booleanValue(var0, "hasVegetable");
      boolean var23 = var22 && booleanValue(var0, "hasSeed");
      boolean var24 = var21 && var9 > 0 && var8 < var9;
      boolean var25 = var24 && var8 < Math.max(1, (int)Math.floor(var9 / 1.3));
      boolean var26 = var21 && (var11 > 0 || var12 > 0 || var13 > 0 || var14 > 0);
      boolean var27 = var21 && booleanValue(var0, "hasWeeds");
      boolean var28 = var21 && var4.available && !var4.contains(var7);
      return new FarmingAreaScanner.PlantRef(
         var5,
         var1,
         var2,
         var3,
         var6,
         var7,
         var8,
         var9,
         var10,
         var19,
         var21,
         var22,
         var23,
         var24,
         var25,
         var26,
         var27,
         var20,
         var28,
         var11,
         var12,
         var13,
         var14,
         var15,
         var16,
         var17,
         var18
      );
   }

   private static String signature(FactionBase var0) {
      if (var0 != null && !var0.farmingAreas.isEmpty()) {
         StringBuilder var1 = new StringBuilder(var0.baseId != null ? var0.baseId : "base");

         for (FactionBase.FarmingArea var3 : var0.farmingAreas) {
            if (var3 != null) {
               var1.append('|')
                  .append(var3.areaId)
                  .append(':')
                  .append(var3.minX)
                  .append(':')
                  .append(var3.minY)
                  .append(':')
                  .append(var3.maxX)
                  .append(':')
                  .append(var3.maxY)
                  .append(':')
                  .append(var3.z)
                  .append(':')
                  .append(var3.enabled)
                  .append(':')
                  .append(var3.cropPolicy)
                  .append(':')
                  .append(var3.waitUntilSeedBearing)
                  .append(':')
                  .append(FarmingPlotLayout.normalizeMode(var3.layoutMode));
            }
         }

         return var1.toString();
      } else {
         return "none";
      }
   }

   private static String stringValue(KahluaTable var0, String var1, String var2) {
      if (var0 == null) {
         return var2;
      } else {
         Object var3 = var0.rawget(var1);
         if (var3 == null) {
            return var2;
         } else {
            String var4 = var3.toString().trim();
            return var4.isEmpty() ? var2 : var4;
         }
      }
   }

   private static int intValue(KahluaTable var0, String var1) {
      return intValue(var0, var1, 0);
   }

   private static int intValue(KahluaTable var0, String var1, int var2) {
      if (var0 == null) {
         return var2;
      } else {
         Object var3 = var0.rawget(var1);
         return var3 instanceof Number ? ((Number)var3).intValue() : var2;
      }
   }

   private static boolean booleanValue(KahluaTable var0, String var1) {
      if (var0 == null) {
         return false;
      } else {
         Object var2 = var0.rawget(var1);
         return Boolean.TRUE.equals(var2)
            || var2 instanceof Number && ((Number)var2).intValue() != 0
            || var2 instanceof String && "true".equalsIgnoreCase(((String)var2).trim());
      }
   }

   private static String lower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }

   private static final class CachedBase {
      final String signature;
      final FarmingAreaScanner.ScanResult result;
      final long refreshAfterMs;

      CachedBase(String var1, FarmingAreaScanner.ScanResult var2, long var3) {
         this.signature = var1;
         this.result = var2;
         this.refreshAfterMs = var3;
      }
   }

   private static final class MutableCounts {
      int totalPlots;
      int emptyFurrows;
      int activeCrops;
      int readyCrops;
      int needsWater;
      int criticalWater;
      int diseased;
      int weeds;
      int spentPlots;
      int unknownCrops;
      int mildewCrops;
      int aphidCrops;
      int fliesCrops;
      int slugsCrops;
      int boostableCrops;

      void add(FarmingAreaScanner.PlantRef var1) {
         this.totalPlots++;
         if (var1.emptyFurrow) {
            this.emptyFurrows++;
         }

         if (var1.active) {
            this.activeCrops++;
         }

         if (var1.ready) {
            this.readyCrops++;
         }

         if (var1.needsWater) {
            this.needsWater++;
         }

         if (var1.criticalWater) {
            this.criticalWater++;
         }

         if (var1.diseased) {
            this.diseased++;
         }

         if (var1.hasWeeds) {
            this.weeds++;
         }

         if (var1.spent) {
            this.spentPlots++;
         }

         if (var1.unknownCrop) {
            this.unknownCrops++;
         }

         if (var1.active && !var1.ready) {
            if (var1.mildewLevel > 0) {
               this.mildewCrops++;
            }

            if (var1.aphidLevel > 0) {
               this.aphidCrops++;
            }

            if (var1.fliesLevel > 0) {
               this.fliesCrops++;
            }

            if (var1.slugsLevel > 0) {
               this.slugsCrops++;
            }

            if (var1.canBoost()) {
               this.boostableCrops++;
            }
         }
      }
   }

   public static final class PlantRef {
      public final String areaId;
      public final int x;
      public final int y;
      public final int z;
      public final String state;
      public final String cropId;
      public final int waterLevel;
      public final int waterNeeded;
      public final int waterMaximum;
      public final boolean emptyFurrow;
      public final boolean active;
      public final boolean ready;
      public final boolean seedBearing;
      public final boolean needsWater;
      public final boolean criticalWater;
      public final boolean diseased;
      public final boolean hasWeeds;
      public final boolean spent;
      public final boolean unknownCrop;
      public final int mildewLevel;
      public final int aphidLevel;
      public final int fliesLevel;
      public final int slugsLevel;
      public final int growthStage;
      public final int fertilizerLevel;
      public final boolean composted;
      public final boolean cursed;

      public boolean canBoost() {
         return this.active
            && !this.ready
            && this.growthStage <= 1
            && this.fertilizerLevel < 1
            && !this.composted
            && !this.diseased
            && !this.hasWeeds
            && !this.cursed;
      }

      private PlantRef(
         String var1,
         int var2,
         int var3,
         int var4,
         String var5,
         String var6,
         int var7,
         int var8,
         int var9,
         boolean var10,
         boolean var11,
         boolean var12,
         boolean var13,
         boolean var14,
         boolean var15,
         boolean var16,
         boolean var17,
         boolean var18,
         boolean var19,
         int var20,
         int var21,
         int var22,
         int var23,
         int var24,
         int var25,
         boolean var26,
         boolean var27
      ) {
         this.areaId = var1;
         this.x = var2;
         this.y = var3;
         this.z = var4;
         this.state = var5;
         this.cropId = var6;
         this.waterLevel = var7;
         this.waterNeeded = var8;
         this.waterMaximum = var9;
         this.emptyFurrow = var10;
         this.active = var11;
         this.ready = var12;
         this.seedBearing = var13;
         this.needsWater = var14;
         this.criticalWater = var15;
         this.diseased = var16;
         this.hasWeeds = var17;
         this.spent = var18;
         this.unknownCrop = var19;
         this.mildewLevel = var20;
         this.aphidLevel = var21;
         this.fliesLevel = var22;
         this.slugsLevel = var23;
         this.growthStage = var24;
         this.fertilizerLevel = var25;
         this.composted = var26;
         this.cursed = var27;
      }
   }

   public static final class ScanResult {
      public final boolean available;
      public final boolean enabled;
      public final int targetPlots;
      public final int targetDeficit;
      public final boolean catalogAvailable;
      public final int catalogCropCount;
      public final int totalPlots;
      public final int emptyFurrows;
      public final int activeCrops;
      public final int readyCrops;
      public final int needsWater;
      public final int criticalWater;
      public final int diseased;
      public final int weeds;
      public final int spentPlots;
      public final int unknownCrops;
      public final int mildewCrops;
      public final int aphidCrops;
      public final int fliesCrops;
      public final int slugsCrops;
      public final int boostableCrops;
      public final List<FarmingAreaScanner.PlantRef> plants;

      private ScanResult(
         boolean var1, boolean var2, int var3, int var4, boolean var5, int var6, FarmingAreaScanner.MutableCounts var7, List<FarmingAreaScanner.PlantRef> var8
      ) {
         this.available = var1;
         this.enabled = var2;
         this.targetPlots = var3;
         this.targetDeficit = var4;
         this.catalogAvailable = var5;
         this.catalogCropCount = var6;
         this.totalPlots = var7.totalPlots;
         this.emptyFurrows = var7.emptyFurrows;
         this.activeCrops = var7.activeCrops;
         this.readyCrops = var7.readyCrops;
         this.needsWater = var7.needsWater;
         this.criticalWater = var7.criticalWater;
         this.diseased = var7.diseased;
         this.weeds = var7.weeds;
         this.spentPlots = var7.spentPlots;
         this.unknownCrops = var7.unknownCrops;
         this.mildewCrops = var7.mildewCrops;
         this.aphidCrops = var7.aphidCrops;
         this.fliesCrops = var7.fliesCrops;
         this.slugsCrops = var7.slugsCrops;
         this.boostableCrops = var7.boostableCrops;
         this.plants = Collections.unmodifiableList(new ArrayList<>(var8));
      }

      private static FarmingAreaScanner.ScanResult empty() {
         return empty(FarmingCatalog.getInstance().snapshot());
      }

      private static FarmingAreaScanner.ScanResult empty(FarmingCatalog.Snapshot var0) {
         return new FarmingAreaScanner.ScanResult(
            false, false, 0, 0, var0.available, var0.crops.size(), new FarmingAreaScanner.MutableCounts(), Collections.emptyList()
         );
      }

      private static FarmingAreaScanner.ScanResult unavailable(FactionBase var0, FarmingCatalog.Snapshot var1) {
         return new FarmingAreaScanner.ScanResult(
            false,
            var0 != null && var0.hasEnabledFarmingArea(),
            0,
            0,
            var1.available,
            var1.crops.size(),
            new FarmingAreaScanner.MutableCounts(),
            Collections.emptyList()
         );
      }
   }
}
