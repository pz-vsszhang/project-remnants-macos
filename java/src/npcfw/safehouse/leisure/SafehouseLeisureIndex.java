package npcfw.safehouse.leisure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseStorageAccess;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Literature;
import zombie.inventory.types.MapItem;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoRadio;
import zombie.iso.objects.IsoTelevision;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWindow;
import zombie.seating.SeatingManager;

public final class SafehouseLeisureIndex {
   private static final WeakHashMap<FactionBase, SafehouseLeisureIndex.CachedBase> CACHE = new WeakHashMap<>();

   private SafehouseLeisureIndex() {
   }

   public static synchronized SafehouseLeisureIndex.Snapshot snapshot(FactionBase var0) {
      if (var0 == null) {
         return SafehouseLeisureIndex.Snapshot.EMPTY;
      } else {
         SafehouseLeisureIndex.CachedBase var1 = CACHE.computeIfAbsent(var0, var0x -> new SafehouseLeisureIndex.CachedBase());
         String var2 = storageSignature(var0);
         if (!var2.equals(var1.cachedStorageSignature)) {
            var1.cachedStorage = scanStorage(var0);
            var1.cachedStorageSignature = var2;
         }

         String var3 = worldSignature(var0);
         if (!var3.equals(var1.cachedWorldSignature)) {
            var1.cachedWorld = scanWorld(var0);
            var1.cachedWorldSignature = var3;
         }

         return new SafehouseLeisureIndex.Snapshot(var1.cachedStorage, var1.cachedWorld);
      }
   }

   public static synchronized void invalidate() {
      for (SafehouseLeisureIndex.CachedBase var1 : CACHE.values()) {
         var1.cachedStorage = SafehouseLeisureIndex.StoragePart.EMPTY;
         var1.cachedStorageSignature = "";
      }
   }

   public static synchronized void reset() {
      CACHE.clear();
   }

   private static SafehouseLeisureIndex.StoragePart scanStorage(FactionBase var0) {
      ArrayList var1 = new ArrayList();
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      ArrayList var4 = new ArrayList();
      ArrayList var5 = new ArrayList();
      ArrayList var6 = new ArrayList();
      Set var7 = Collections.newSetFromMap(new IdentityHashMap());

      for (FactionBase.StorageAssignment var9 : var0.storageAssignments) {
         ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var9);
         if (var10 != null && var7.add(var10)) {
            ArrayList<InventoryItem> var11 = var10.getItems();
            if (var11 != null) {
               for (InventoryItem var13 : var11) {
                  if (var13 != null) {
                     if (var13 instanceof Literature && SafehouseStorageAccess.acceptsItem(var9, var13)) {
                        var1.add(new SafehouseLeisureIndex.StoredItem(var13, var9, var10));
                     }

                     if (var13 instanceof MapItem || var13.IsMap()) {
                        var4.add(new SafehouseLeisureIndex.StoredItem(var13, var9, var10));
                     }

                     if (var13 instanceof Clothing && SafehouseStorageAccess.acceptsRole(var9, "CLOTHING_PROTECTIVE")) {
                        var5.add(new SafehouseLeisureIndex.StoredItem(var13, var9, var10));
                     }

                     if ("Base.Battery".equalsIgnoreCase(var13.getFullType())
                        && (
                           SafehouseStorageAccess.hasRole(var9, "MATERIALS_ELECTRICAL")
                              || SafehouseStorageAccess.hasRole(var9, "LIGHTING")
                              || SafehouseStorageAccess.hasRole(var9, "GENERAL")
                        )) {
                        var6.add(new SafehouseLeisureIndex.StoredItem(var13, var9, var10));
                     }

                     try {
                        if (var13.isRecordedMedia() && var13.getMediaType() == 1) {
                           var2.add(new SafehouseLeisureIndex.StoredItem(var13, var9, var10));
                        } else if (var13.isRecordedMedia() && var13.getMediaType() == 0) {
                           var3.add(new SafehouseLeisureIndex.StoredItem(var13, var9, var10));
                        }
                     } catch (Throwable var15) {
                     }
                  }
               }
            }
         }
      }

      return new SafehouseLeisureIndex.StoragePart(var1, var2, var3, var4, var5, var6);
   }

   private static SafehouseLeisureIndex.WorldPart scanWorld(FactionBase var0) {
      ArrayList var1 = new ArrayList();
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      ArrayList var4 = new ArrayList();
      ArrayList var5 = new ArrayList();
      IsoCell var6 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      if (var6 != null) {
         Set var7 = Collections.newSetFromMap(new IdentityHashMap());
         Set var8 = Collections.newSetFromMap(new IdentityHashMap());
         int var9 = Math.min(var0.minZ, var0.maxZ);
         int var10 = Math.max(var0.minZ, var0.maxZ);

         for (FactionBase.Area var12 : var0.areas) {
            if (var12 != null) {
               for (int var13 = var12.minX; var13 <= var12.maxX; var13++) {
                  for (int var14 = var12.minY; var14 <= var12.maxY; var14++) {
                     for (int var15 = var9; var15 <= var10; var15++) {
                        IsoGridSquare var16 = var6.getGridSquare(var13, var14, var15);
                        if (hasFloor(var16) && var7.add(var16) && var16.getObjects() != null) {
                           for (int var17 = 0; var17 < var16.getObjects().size(); var17++) {
                              IsoObject var18 = var16.getObjects().get(var17);
                              if (var18 != null && var8.add(var18)) {
                                 if (var18 instanceof IsoTelevision) {
                                    var1.add((IsoTelevision)var18);
                                 }

                                 if (var18 instanceof IsoRadio) {
                                    var2.add((IsoRadio)var18);
                                 }

                                 if (var18 instanceof IsoWindow) {
                                    IsoWindow var19 = (IsoWindow)var18;
                                    if (var19.isExterior() && !var19.isBarricaded()) {
                                       var3.add(var19);
                                       if (!var19.isDestroyed()) {
                                          var5.add(var19);
                                       }
                                    }
                                 }

                                 if ((var18 instanceof IsoDoor || var18 instanceof IsoThumpable && ((IsoThumpable)var18).isDoor())
                                    && isExteriorAccess(var18)
                                    && !isBarricadedOrDestroyed(var18)) {
                                    var5.add(var18);
                                 }

                                 try {
                                    if (SeatingManager.getInstance().getTilePositionCount(var18) > 0) {
                                       var4.add(var18);
                                    }
                                 } catch (Throwable var20) {
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return new SafehouseLeisureIndex.WorldPart(var1, var2, var3, var4, var5);
   }

   private static boolean isExteriorAccess(IsoObject var0) {
      IsoGridSquare var1 = var0 != null ? var0.getSquare() : null;
      IsoGridSquare var2 = null;
      if (var0 instanceof IsoDoor) {
         var2 = ((IsoDoor)var0).getOppositeSquare();
      } else if (var0 instanceof IsoThumpable) {
         IsoThumpable var3 = (IsoThumpable)var0;
         if (var3.isDoor()) {
            var2 = var3.getOppositeSquare();
         }
      }

      if (var1 != null && var2 != null) {
         try {
            return var1.isOutside() != var2.isOutside();
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isBarricadedOrDestroyed(IsoObject var0) {
      try {
         if (var0 instanceof IsoDoor) {
            IsoDoor var3 = (IsoDoor)var0;
            return var3.isDestroyed() || var3.isBarricaded();
         } else if (!(var0 instanceof IsoThumpable)) {
            return false;
         } else {
            IsoThumpable var1 = (IsoThumpable)var0;
            return var1.isDestroyed() || var1.isBarricaded();
         }
      } catch (Throwable var2) {
         return true;
      }
   }

   private static boolean hasFloor(IsoGridSquare var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.hasFloor();
         } catch (Throwable var4) {
            try {
               return var0.getFloor() != null;
            } catch (Throwable var3) {
               return false;
            }
         }
      }
   }

   private static String storageSignature(FactionBase var0) {
      StringBuilder var1 = new StringBuilder().append(var0.baseId != null ? var0.baseId : "");

      for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
         if (var3 != null) {
            var1.append('|').append(SafehouseStorageAccess.storageKey(var3));
         }
      }

      return var1.toString();
   }

   private static String worldSignature(FactionBase var0) {
      StringBuilder var1 = new StringBuilder().append(var0.baseId != null ? var0.baseId : "").append('|').append(var0.minZ).append(':').append(var0.maxZ);

      for (FactionBase.Area var3 : var0.areas) {
         if (var3 != null) {
            var1.append('|').append(var3.minX).append(':').append(var3.minY).append(':').append(var3.maxX).append(':').append(var3.maxY);
         }
      }

      for (FactionBase.StorageAssignment var5 : var0.storageAssignments) {
         if (var5 != null) {
            var1.append('|').append(SafehouseStorageAccess.storageKey(var5));
         }
      }

      return var1.toString();
   }

   private static final class CachedBase {
      SafehouseLeisureIndex.StoragePart cachedStorage = SafehouseLeisureIndex.StoragePart.EMPTY;
      String cachedStorageSignature = "";
      SafehouseLeisureIndex.WorldPart cachedWorld = SafehouseLeisureIndex.WorldPart.EMPTY;
      String cachedWorldSignature = "";
   }

   public static final class Snapshot {
      static final SafehouseLeisureIndex.Snapshot EMPTY = new SafehouseLeisureIndex.Snapshot(
         SafehouseLeisureIndex.StoragePart.EMPTY, SafehouseLeisureIndex.WorldPart.EMPTY
      );
      public final List<SafehouseLeisureIndex.StoredItem> readables;
      public final List<SafehouseLeisureIndex.StoredItem> tapes;
      public final List<SafehouseLeisureIndex.StoredItem> musicMedia;
      public final List<SafehouseLeisureIndex.StoredItem> maps;
      public final List<SafehouseLeisureIndex.StoredItem> clothing;
      public final List<SafehouseLeisureIndex.StoredItem> batteries;
      public final List<IsoTelevision> televisions;
      public final List<IsoRadio> radios;
      public final List<IsoWindow> windows;
      public final List<IsoObject> seats;
      public final List<IsoObject> exteriorAccess;

      Snapshot(SafehouseLeisureIndex.StoragePart var1, SafehouseLeisureIndex.WorldPart var2) {
         this.readables = Collections.unmodifiableList(var1.readables);
         this.tapes = Collections.unmodifiableList(var1.tapes);
         this.musicMedia = Collections.unmodifiableList(var1.musicMedia);
         this.maps = Collections.unmodifiableList(var1.maps);
         this.clothing = Collections.unmodifiableList(var1.clothing);
         this.batteries = Collections.unmodifiableList(var1.batteries);
         this.televisions = Collections.unmodifiableList(var2.televisions);
         this.radios = Collections.unmodifiableList(var2.radios);
         this.windows = Collections.unmodifiableList(var2.windows);
         this.seats = Collections.unmodifiableList(var2.seats);
         this.exteriorAccess = Collections.unmodifiableList(var2.exteriorAccess);
      }
   }

   private static final class StoragePart {
      static final SafehouseLeisureIndex.StoragePart EMPTY = new SafehouseLeisureIndex.StoragePart(
         Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList()
      );
      final List<SafehouseLeisureIndex.StoredItem> readables;
      final List<SafehouseLeisureIndex.StoredItem> tapes;
      final List<SafehouseLeisureIndex.StoredItem> musicMedia;
      final List<SafehouseLeisureIndex.StoredItem> maps;
      final List<SafehouseLeisureIndex.StoredItem> clothing;
      final List<SafehouseLeisureIndex.StoredItem> batteries;

      StoragePart(
         List<SafehouseLeisureIndex.StoredItem> var1,
         List<SafehouseLeisureIndex.StoredItem> var2,
         List<SafehouseLeisureIndex.StoredItem> var3,
         List<SafehouseLeisureIndex.StoredItem> var4,
         List<SafehouseLeisureIndex.StoredItem> var5,
         List<SafehouseLeisureIndex.StoredItem> var6
      ) {
         this.readables = var1;
         this.tapes = var2;
         this.musicMedia = var3;
         this.maps = var4;
         this.clothing = var5;
         this.batteries = var6;
      }
   }

   public static final class StoredItem {
      public final InventoryItem item;
      public final FactionBase.StorageAssignment storage;
      public final ItemContainer container;

      StoredItem(InventoryItem var1, FactionBase.StorageAssignment var2, ItemContainer var3) {
         this.item = var1;
         this.storage = var2;
         this.container = var3;
      }

      public boolean isStillStored() {
         return this.item != null && this.container != null && this.item.getContainer() == this.container && this.container.contains(this.item);
      }
   }

   private static final class WorldPart {
      static final SafehouseLeisureIndex.WorldPart EMPTY = new SafehouseLeisureIndex.WorldPart(
         Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList()
      );
      final List<IsoTelevision> televisions;
      final List<IsoRadio> radios;
      final List<IsoWindow> windows;
      final List<IsoObject> seats;
      final List<IsoObject> exteriorAccess;

      WorldPart(List<IsoTelevision> var1, List<IsoRadio> var2, List<IsoWindow> var3, List<IsoObject> var4, List<IsoObject> var5) {
         this.televisions = var1;
         this.radios = var2;
         this.windows = var3;
         this.seats = var4;
         this.exteriorAccess = var5;
      }
   }
}
