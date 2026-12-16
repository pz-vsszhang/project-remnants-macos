package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import npcfw.core.IsoNPC;
import npcfw.nav.NPCPathfinder;
import npcfw.nav.NavGrid;
import npcfw.tasks.NPCMoveTargets;
import se.krka.kahlua.vm.KahluaTable;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoWorldInventoryObject;

public final class LumberStockpile {
   private static final String MANAGED_MARKER = "npcfwLumberStockpile";
   private static final String BASE_MARKER = "npcfwLumberStockpileBase";
   private static final float FLOOR_CAPACITY = 50.0F;
   private static final int OVERFLOW_RADIUS = 6;
   private static final int MAX_PATH_CHECKS = 12;
   private static final long STOCK_CACHE_MS = 1000L;
   private static final Map<FactionBase, LumberStockpile.CachedStock> CACHE = new WeakHashMap<>();

   private LumberStockpile() {
   }

   public static synchronized void invalidate() {
      CACHE.clear();
   }

   public static synchronized LumberStockpile.StockSnapshot inspect(FactionBase var0) {
      long var1 = System.currentTimeMillis();
      LumberStockpile.CachedStock var3 = var0 != null ? CACHE.get(var0) : null;
      if (var3 != null && var1 < var3.refreshAfterMs) {
         return var3.result;
      } else {
         LumberStockpile.StockSnapshot var4 = scanStock(var0);
         if (var0 != null) {
            CACHE.put(var0, new LumberStockpile.CachedStock(var4, var1 + 1000L));
         }

         return var4;
      }
   }

   public static LumberStockpile.TargetGate targetGate(FactionBase var0, boolean var1) {
      if (var0 != null && var0.lumberArea != null) {
         FactionBase.LumberArea var2 = var0.lumberArea;
         int var3 = Math.max(0, var1 ? var2.targetPlanks : var2.targetLogs);
         LumberStockpile.StockSnapshot var4 = inspect(var0);
         int var5 = var1 ? var4.planks : var4.logs;
         boolean var6 = var1 ? var2.plankTargetReached : var2.logTargetReached;
         if (var3 <= 0) {
            if (var6) {
               SafehouseManager.getInstance().setLumberTargetReached(var1, false);
            }

            return LumberStockpile.TargetGate.open(var5, var3, var4.complete);
         } else if (var6) {
            if (var4.complete && var5 * 2 < var3) {
               SafehouseManager.getInstance().setLumberTargetReached(var1, false);
               return LumberStockpile.TargetGate.open(var5, var3, true);
            } else {
               return LumberStockpile.TargetGate.reached(var5, var3, var4.complete);
            }
         } else if (var5 >= var3) {
            SafehouseManager.getInstance().setLumberTargetReached(var1, true);
            return LumberStockpile.TargetGate.reached(var5, var3, var4.complete);
         } else {
            return LumberStockpile.TargetGate.open(var5, var3, var4.complete);
         }
      } else {
         return LumberStockpile.TargetGate.open(0, 0, false);
      }
   }

   public static boolean hasConfiguredDropSite(FactionBase var0) {
      return var0 != null && var0.lumberArea != null && var0.lumberArea.hasDropSite;
   }

   public static boolean hasUsableConfiguredDropSite(FactionBase var0) {
      if (!hasConfiguredDropSite(var0)) {
         return false;
      } else {
         IsoCell var1 = worldCell(null);
         FactionBase.LumberArea var2 = var0.lumberArea;
         var2.ensureDropSiteBounds();

         for (int var3 = var2.dropSiteMinY; var3 <= var2.dropSiteMaxY; var3++) {
            for (int var4 = var2.dropSiteMinX; var4 <= var2.dropSiteMaxX; var4++) {
               IsoGridSquare var5 = var1 != null ? var1.getGridSquare(var4, var3, var2.dropSiteZ) : null;
               if (isUsableFloor(var5)) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   public static LumberStockpile.Placement findDropSitePlacement(IsoNPC var0, FactionBase var1, InventoryItem var2) {
      if (!hasConfiguredDropSite(var1)) {
         return null;
      } else {
         FactionBase.LumberArea var3 = var1.lumberArea;
         var3.ensureDropSiteBounds();
         return findPlacementAroundBounds(var0, var2, var3.dropSiteMinX, var3.dropSiteMinY, var3.dropSiteMaxX, var3.dropSiteMaxY, var3.dropSiteZ);
      }
   }

   public static LumberStockpile.Placement findStorageOverflowPlacement(IsoNPC var0, FactionBase.StorageAssignment var1, InventoryItem var2) {
      if (var0 != null && var1 != null && var2 != null) {
         NPCMoveTargets.Point var3 = SafehouseStorageAccess.reachableStoragePoint(var0, var1);
         int var4 = var3 != null ? (int)Math.floor(var3.x) : var1.x;
         int var5 = var3 != null ? (int)Math.floor(var3.y) : var1.y;
         int var6 = var3 != null ? var3.z : var1.z;
         return findPlacementAround(var0, var2, var4, var5, var6);
      } else {
         return null;
      }
   }

   public static boolean canStillPlace(LumberStockpile.Placement var0, InventoryItem var1) {
      return var0 != null && var1 != null && canPlaceOnSquare(var0.square, var1);
   }

   public static boolean canReachPlacement(IsoNPC var0, LumberStockpile.Placement var1) {
      if (var0 != null && var1 != null && var1.square != null) {
         IsoGridSquare var2 = var0.getCurrentSquare();
         IsoGridSquare var3 = var1.square;
         if (var2 != null && var2.getZ() == var3.getZ()) {
            int var4 = Math.abs(var2.getX() - var3.getX());
            int var5 = Math.abs(var2.getY() - var3.getY());
            if (var4 > 1 || var5 > 1) {
               return false;
            } else {
               if (var2 != var3) {
                  try {
                     if (var2.isBlockedTo(var3) || var2.isWindowTo(var3)) {
                        return false;
                     }
                  } catch (Throwable var7) {
                     return false;
                  }
               }

               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static void markPlaced(InventoryItem var0, FactionBase var1) {
      if (var0 != null) {
         try {
            KahluaTable var2 = var0.getModData();
            var2.rawset("npcfwLumberStockpile", Boolean.TRUE);
            var2.rawset("npcfwLumberStockpileBase", var1 != null && var1.baseId != null ? var1.baseId : "");
         } catch (Throwable var3) {
         }
      }
   }

   public static boolean isManagedWorldItem(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return Boolean.TRUE.equals(var0.getModData().rawget("npcfwLumberStockpile"));
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static boolean isProtectedWorldItem(FactionBase var0, IsoGridSquare var1, InventoryItem var2) {
      if ((isLog(var2) || isPlank(var2)) && var1 != null && var0 != null) {
         if (hasConfiguredDropSite(var0)) {
            FactionBase.LumberArea var3 = var0.lumberArea;
            var3.ensureDropSiteBounds();
            if (insideAreaRadius(var1, var3.dropSiteMinX, var3.dropSiteMinY, var3.dropSiteMaxX, var3.dropSiteMaxY, var3.dropSiteZ)) {
               return true;
            }
         }

         if (isManagedForBase(var2, var0) && var0.storageAssignments != null) {
            for (FactionBase.StorageAssignment var4 : var0.storageAssignments) {
               if (var4 != null && SafehouseStorageAccess.acceptsRole(var4, "MATERIALS_WOOD") && insideRadius(var1, var4.x, var4.y, var4.z)) {
                  return true;
               }
            }

            return false;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isLog(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = var0.getFullType();
         return "Base.Log".equals(var1) || var1 != null && var1.endsWith(".Log");
      }
   }

   public static boolean isPlank(InventoryItem var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = var0.getFullType();
         return "Base.Plank".equals(var1) || var1 != null && var1.endsWith(".Plank");
      }
   }

   private static LumberStockpile.Placement findPlacementAround(IsoNPC var0, InventoryItem var1, int var2, int var3, int var4) {
      return findPlacementAroundBounds(var0, var1, var2, var3, var2, var3, var4);
   }

   private static LumberStockpile.Placement findPlacementAroundBounds(IsoNPC var0, InventoryItem var1, int var2, int var3, int var4, int var5, int var6) {
      IsoCell var7 = worldCell(var0);
      if (var0 != null && var1 != null && var7 != null) {
         for (int var8 = 0; var8 <= 6; var8++) {
            ArrayList<PlacementCandidate> var9 = new ArrayList();
            int var10 = var2 - var8;
            int var11 = var3 - var8;
            int var12 = var4 + var8;
            int var13 = var5 + var8;

            for (int var14 = var11; var14 <= var13; var14++) {
               for (int var15 = var10; var15 <= var12; var15++) {
                  if (var8 <= 0 || var15 == var10 || var15 == var12 || var14 == var11 || var14 == var13) {
                     IsoGridSquare var16 = var7.getGridSquare(var15, var14, var6);
                     if (canPlaceOnSquare(var16, var1)) {
                        NPCMoveTargets.Point var17 = NPCMoveTargets.resolveInteractionPoint(var0, var15, var14, var6, true);
                        if (var17 != null) {
                           float var18 = var0.getX() - (var15 + 0.5F);
                           float var19 = var0.getY() - (var14 + 0.5F);
                           float var20 = floorWeight(var16) * 20.0F + var18 * var18 + var19 * var19;
                           var9.add(new LumberStockpile.PlacementCandidate(var16, var17, var20));
                        }
                     }
                  }
               }
            }

            var9.sort(Comparator.comparingDouble(var0x -> var0x.score));
            int var21 = Math.min(12, var9.size());

            for (int var22 = 0; var22 < var21; var22++) {
               LumberStockpile.PlacementCandidate var23 = (LumberStockpile.PlacementCandidate)var9.get(var22);
               if (hasPath(var0, var23.interactionPoint)) {
                  return placement(var23.square, var23.interactionPoint);
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static boolean hasPath(IsoNPC var0, NPCMoveTargets.Point var1) {
      int var2 = (int)Math.floor(var0.getX());
      int var3 = (int)Math.floor(var0.getY());
      int var4 = NavGrid.levelOf(var0);
      int var5 = (int)Math.floor(var1.x);
      int var6 = (int)Math.floor(var1.y);
      return var2 == var5 && var3 == var6 && var4 == var1.z || NPCPathfinder.canPlanRoute(var0, var2, var3, var4, var5, var6, var1.z);
   }

   private static LumberStockpile.Placement placement(IsoGridSquare var0, NPCMoveTargets.Point var1) {
      int var2 = var0 != null && var0.getWorldObjects() != null ? var0.getWorldObjects().size() % 16 : 0;
      int var3 = var2 % 4;
      int var4 = var2 / 4;
      float var5 = 0.16F + var3 * 0.22F;
      float var6 = 0.16F + var4 * 0.22F;
      float var7 = 0.0F;

      try {
         var7 = var0.getApparentZ(var5, var6) - var0.getZ();
      } catch (Throwable var9) {
      }

      return new LumberStockpile.Placement(var0, var1, var5, var6, var7, 0.0F);
   }

   private static boolean canPlaceOnSquare(IsoGridSquare var0, InventoryItem var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else if (!isUsableFloor(var0)) {
         return false;
      } else {
         float var2 = itemWeight(var1);
         return floorWeight(var0) + var2 <= 50.0001F;
      }
   }

   private static boolean isUsableFloor(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.TreatAsSolidFloor() && !var0.isSolid() && !var0.isSolidTrans();
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static float floorWeight(IsoGridSquare var0) {
      try {
         return var0 != null ? Math.max(0.0F, var0.getTotalWeightOfItemsOnFloor()) : Float.MAX_VALUE;
      } catch (Throwable var2) {
         return Float.MAX_VALUE;
      }
   }

   private static float itemWeight(InventoryItem var0) {
      try {
         return var0 != null ? Math.max(0.0F, var0.getUnequippedWeight()) : 0.0F;
      } catch (Throwable var2) {
         return 0.0F;
      }
   }

   private static LumberStockpile.StockSnapshot scanStock(FactionBase var0) {
      if (var0 == null) {
         return new LumberStockpile.StockSnapshot(0, 0, false);
      } else {
         HashSet var1 = new HashSet();
         int var2 = 0;
         int var3 = 0;
         if (var0.storageAssignments != null) {
            for (FactionBase.StorageAssignment var5 : var0.storageAssignments) {
               if (SafehouseStorageAccess.acceptsRole(var5, "MATERIALS_WOOD")) {
                  ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var5);
                  ArrayList<InventoryItem> var7 = new ArrayList();
                  collectItems(var6, var7, 0);

                  for (InventoryItem var9 : var7) {
                     if (var1.add(var9)) {
                        if (isLog(var9)) {
                           var2++;
                        }

                        if (isPlank(var9)) {
                           var3++;
                        }
                     }
                  }
               }
            }
         }

         IsoCell var18 = worldCell(null);
         boolean var19 = var18 != null;
         HashSet var20 = new HashSet();

         for (int[] var23 : stockAnchors(var0)) {
            for (int var10 = var23[1] - 6; var10 <= var23[1] + 6; var10++) {
               for (int var11 = var23[0] - 6; var11 <= var23[0] + 6; var11++) {
                  long var12 = squareKey(var11, var10, var23[2]);
                  if (var20.add(var12)) {
                     IsoGridSquare var14 = var18 != null ? var18.getGridSquare(var11, var10, var23[2]) : null;
                     if (var14 == null) {
                        if (var18 == null || var18.getChunkForGridSquare(var11, var10, var23[2]) == null) {
                           var19 = false;
                        }
                     } else if (var14.getWorldObjects() != null) {
                        for (IsoWorldInventoryObject var16 : new ArrayList<>(var14.getWorldObjects())) {
                           InventoryItem var17 = var16 != null ? var16.getItem() : null;
                           if (var17 != null && isProtectedWorldItem(var0, var14, var17) && var1.add(var17)) {
                              if (isLog(var17)) {
                                 var2++;
                              }

                              if (isPlank(var17)) {
                                 var3++;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return new LumberStockpile.StockSnapshot(var2, var3, var19);
      }
   }

   private static ArrayList<int[]> stockAnchors(FactionBase var0) {
      ArrayList var1 = new ArrayList();
      if (var0 != null && var0.lumberArea != null && var0.lumberArea.hasDropSite) {
         FactionBase.LumberArea var2 = var0.lumberArea;
         var2.ensureDropSiteBounds();
         byte var3 = 13;

         for (int var4 = var2.dropSiteMinY; var4 <= var2.dropSiteMaxY; var4 += var3) {
            for (int var5 = var2.dropSiteMinX; var5 <= var2.dropSiteMaxX; var5 += var3) {
               var1.add(new int[]{var5, var4, var2.dropSiteZ});
            }

            if ((var2.dropSiteMaxX - var2.dropSiteMinX) % var3 != 0) {
               var1.add(new int[]{var2.dropSiteMaxX, var4, var2.dropSiteZ});
            }
         }

         if ((var2.dropSiteMaxY - var2.dropSiteMinY) % var3 != 0) {
            int var8 = var2.dropSiteMaxY;

            for (int var9 = var2.dropSiteMinX; var9 <= var2.dropSiteMaxX; var9 += var3) {
               var1.add(new int[]{var9, var8, var2.dropSiteZ});
            }

            var1.add(new int[]{var2.dropSiteMaxX, var8, var2.dropSiteZ});
         }
      }

      if (var0 != null && var0.storageAssignments != null) {
         for (FactionBase.StorageAssignment var7 : var0.storageAssignments) {
            if (SafehouseStorageAccess.acceptsRole(var7, "MATERIALS_WOOD")) {
               var1.add(new int[]{var7.x, var7.y, var7.z});
            }
         }
      }

      return var1;
   }

   private static void collectItems(ItemContainer var0, ArrayList<InventoryItem> var1, int var2) {
      if (var0 != null && var1 != null && var2 <= 6) {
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

   private static IsoCell worldCell(IsoNPC var0) {
      IsoCell var1 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      return var1 != null ? var1 : (var0 != null ? var0.getCell() : null);
   }

   private static long squareKey(int var0, int var1, int var2) {
      return (var2 & 63L) << 58 ^ (var0 & 536870911L) << 29 ^ var1 & 536870911L;
   }

   private static boolean isManagedForBase(InventoryItem var0, FactionBase var1) {
      if (isManagedWorldItem(var0) && var1 != null) {
         try {
            Object var2 = var0.getModData().rawget("npcfwLumberStockpileBase");
            String var3 = var2 != null ? String.valueOf(var2) : "";
            String var4 = var1.baseId != null ? var1.baseId : "";
            return var4.equals(var3);
         } catch (Throwable var5) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean insideRadius(IsoGridSquare var0, int var1, int var2, int var3) {
      return var0 != null && var0.getZ() == var3 && Math.max(Math.abs(var0.getX() - var1), Math.abs(var0.getY() - var2)) <= 6;
   }

   private static boolean insideAreaRadius(IsoGridSquare var0, int var1, int var2, int var3, int var4, int var5) {
      return var0 != null && var0.getZ() == var5 && var0.getX() >= var1 - 6 && var0.getX() <= var3 + 6 && var0.getY() >= var2 - 6 && var0.getY() <= var4 + 6;
   }

   private static final class CachedStock {
      final LumberStockpile.StockSnapshot result;
      final long refreshAfterMs;

      CachedStock(LumberStockpile.StockSnapshot var1, long var2) {
         this.result = var1;
         this.refreshAfterMs = var2;
      }
   }

   public static final class Placement {
      public final IsoGridSquare square;
      public final NPCMoveTargets.Point interactionPoint;
      public final float xOffset;
      public final float yOffset;
      public final float zOffset;
      public final float rotation;

      Placement(IsoGridSquare var1, NPCMoveTargets.Point var2, float var3, float var4, float var5, float var6) {
         this.square = var1;
         this.interactionPoint = var2;
         this.xOffset = var3;
         this.yOffset = var4;
         this.zOffset = var5;
         this.rotation = var6;
      }
   }

   private static final class PlacementCandidate {
      final IsoGridSquare square;
      final NPCMoveTargets.Point interactionPoint;
      final float score;

      PlacementCandidate(IsoGridSquare var1, NPCMoveTargets.Point var2, float var3) {
         this.square = var1;
         this.interactionPoint = var2;
         this.score = var3;
      }
   }

   public static final class StockSnapshot {
      public final int logs;
      public final int planks;
      public final boolean complete;

      StockSnapshot(int var1, int var2, boolean var3) {
         this.logs = Math.max(0, var1);
         this.planks = Math.max(0, var2);
         this.complete = var3;
      }
   }

   public static final class TargetGate {
      public final boolean reached;
      public final int current;
      public final int target;
      public final boolean scanComplete;

      private TargetGate(boolean var1, int var2, int var3, boolean var4) {
         this.reached = var1;
         this.current = Math.max(0, var2);
         this.target = Math.max(0, var3);
         this.scanComplete = var4;
      }

      static LumberStockpile.TargetGate open(int var0, int var1, boolean var2) {
         return new LumberStockpile.TargetGate(false, var0, var1, var2);
      }

      static LumberStockpile.TargetGate reached(int var0, int var1, boolean var2) {
         return new LumberStockpile.TargetGate(true, var0, var1, var2);
      }
   }
}
