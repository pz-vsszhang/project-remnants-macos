package npcfw.safehouse;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class FactionBase {
   public static final String ITEM_FILTER_ANY = "ANY";
   public static final String ITEM_FILTER_ONLY = "ONLY";
   public String baseId;
   public String name;
   public String ownerFactionId;
   public int claimX;
   public int claimY;
   public int claimZ;
   public int minX;
   public int minY;
   public int minZ;
   public int maxX;
   public int maxY;
   public int maxZ;
   public int squareCount;
   public int floorLevelCount;
   public int roomCount;
   public int containerCount;
   public int bedCount;
   public int doorCount;
   public int windowCount;
   public boolean buildingBacked;
   public FactionBase.LumberArea lumberArea;
   public FactionBase.CorpseZone corpseZone;
   @Deprecated
   public FactionBase.FarmingArea farmingArea;
   public final ArrayList<FactionBase.FarmingArea> farmingAreas = new ArrayList<>();
   public final ArrayList<FactionBase.Area> areas = new ArrayList<>();
   public final ArrayList<FactionBase.StorageAssignment> storageAssignments = new ArrayList<>();
   public final ArrayList<FactionBase.WaterSourceAssignment> waterSources = new ArrayList<>();
   public final ArrayList<FactionBase.BedAssignment> bedAssignments = new ArrayList<>();

   public void save(DataOutputStream var1) throws IOException {
      var1.writeUTF(this.baseId != null ? this.baseId : "");
      var1.writeUTF(this.name != null ? this.name : "");
      var1.writeUTF(this.ownerFactionId != null ? this.ownerFactionId : "");
      var1.writeInt(this.claimX);
      var1.writeInt(this.claimY);
      var1.writeInt(this.claimZ);
      var1.writeInt(this.minX);
      var1.writeInt(this.minY);
      var1.writeInt(this.minZ);
      var1.writeInt(this.maxX);
      var1.writeInt(this.maxY);
      var1.writeInt(this.maxZ);
      var1.writeInt(this.squareCount);
      var1.writeInt(this.roomCount);
      var1.writeInt(this.containerCount);
      var1.writeInt(this.bedCount);
      var1.writeInt(this.doorCount);
      var1.writeInt(this.windowCount);
      var1.writeBoolean(this.buildingBacked);
      var1.writeInt(this.areas.size());

      for (FactionBase.Area var3 : this.areas) {
         var3.save(var1);
      }

      var1.writeInt(this.storageAssignments.size());

      for (FactionBase.StorageAssignment var8 : this.storageAssignments) {
         var8.save(var1);
      }

      var1.writeInt(this.waterSources.size());

      for (FactionBase.WaterSourceAssignment var9 : this.waterSources) {
         var9.save(var1);
      }

      var1.writeBoolean(this.lumberArea != null);
      if (this.lumberArea != null) {
         this.lumberArea.save(var1);
      }

      if (this.farmingAreas.isEmpty() && this.farmingArea != null) {
         this.farmingAreas.add(this.farmingArea);
      }

      this.synchronizeLegacyFarmingArea();
      var1.writeInt(this.farmingAreas.size());

      for (FactionBase.FarmingArea var10 : this.farmingAreas) {
         var10.save(var1);
      }

      var1.writeInt(this.bedAssignments.size());

      for (FactionBase.BedAssignment var11 : this.bedAssignments) {
         var11.save(var1);
      }

      var1.writeBoolean(this.corpseZone != null);
      if (this.corpseZone != null) {
         this.corpseZone.save(var1);
      }
   }

   private static int readCount(DataInputStream in) throws IOException {
      int count = in.readInt();
      if (count < 0) throw new IOException("Negative safehouse entry count");
      return count;
   }

   public static FactionBase load(DataInputStream var0, int var1) throws IOException {
      FactionBase var2 = new FactionBase();
      var2.baseId = emptyToNull(var0.readUTF());
      var2.name = emptyToNull(var0.readUTF());
      var2.ownerFactionId = emptyToNull(var0.readUTF());
      var2.claimX = var0.readInt();
      var2.claimY = var0.readInt();
      var2.claimZ = var0.readInt();
      var2.minX = var0.readInt();
      var2.minY = var0.readInt();
      var2.minZ = var0.readInt();
      var2.maxX = var0.readInt();
      var2.maxY = var0.readInt();
      var2.maxZ = var0.readInt();
      var2.squareCount = var0.readInt();
      var2.floorLevelCount = var2.squareCount > 0 ? Math.max(1, var2.maxZ - var2.minZ + 1) : 0;
      var2.roomCount = var0.readInt();
      var2.containerCount = var0.readInt();
      var2.bedCount = var0.readInt();
      var2.doorCount = var0.readInt();
      var2.windowCount = var0.readInt();
      var2.buildingBacked = var0.readBoolean();
      if (var1 >= 2) {
         int var3 = readCount(var0);

         for (int var4 = 0; var4 < var3; var4++) {
            var2.areas.add(FactionBase.Area.load(var0));
         }
      }

      if (var1 >= 3) {
         int var5 = readCount(var0);

         for (int var10 = 0; var10 < var5; var10++) {
            var2.storageAssignments.add(FactionBase.StorageAssignment.load(var0, var1));
         }
      }

      if (var1 >= 4) {
         int var6 = readCount(var0);

         for (int var11 = 0; var11 < var6; var11++) {
            var2.waterSources.add(FactionBase.WaterSourceAssignment.load(var0, var1));
         }
      }

      if (var1 >= 5 && var0.readBoolean()) {
         var2.lumberArea = FactionBase.LumberArea.load(var0, var1);
      }

      if (var1 >= 10) {
         int var7 = readCount(var0);

         for (int var12 = 0; var12 < var7; var12++) {
            var2.farmingAreas.add(FactionBase.FarmingArea.load(var0, var1));
         }
      } else if (var1 >= 8 && var0.readBoolean()) {
         FactionBase.FarmingArea var8 = FactionBase.FarmingArea.load(var0, var1);
         var8.areaId = "farm-1";
         var2.farmingAreas.add(var8);
      }

      if (var1 >= 14) {
         int var9 = readCount(var0);

         for (int var13 = 0; var13 < var9; var13++) {
            var2.bedAssignments.add(FactionBase.BedAssignment.load(var0));
         }
      }

      if (var1 >= 16 && var0.readBoolean()) {
         var2.corpseZone = FactionBase.CorpseZone.load(var0);
      }

      var2.synchronizeLegacyFarmingArea();
      return var2;
   }

   public List<FactionBase.Area> getAreas() {
      return this.areas;
   }

   public List<FactionBase.StorageAssignment> getStorageAssignments() {
      return this.storageAssignments;
   }

   public List<FactionBase.WaterSourceAssignment> getWaterSources() {
      return this.waterSources;
   }

   public List<FactionBase.BedAssignment> getBedAssignments() {
      return this.bedAssignments;
   }

   public List<FactionBase.FarmingArea> getFarmingAreas() {
      return this.farmingAreas;
   }

   public FactionBase.FarmingArea primaryFarmingArea() {
      this.synchronizeLegacyFarmingArea();
      return this.farmingArea;
   }

   public boolean hasEnabledFarmingArea() {
      for (FactionBase.FarmingArea var2 : this.farmingAreas) {
         if (var2 != null && var2.enabled) {
            return true;
         }
      }

      return false;
   }

   public void synchronizeLegacyFarmingArea() {
      this.farmingArea = this.farmingAreas.isEmpty() ? null : this.farmingAreas.get(0);
   }

   private static String emptyToNull(String var0) {
      return var0 != null && !var0.isEmpty() ? var0 : null;
   }

   public static final class Area {
      public int minX;
      public int minY;
      public int maxX;
      public int maxY;

      public Area(int var1, int var2, int var3, int var4) {
         this.minX = Math.min(var1, var3);
         this.minY = Math.min(var2, var4);
         this.maxX = Math.max(var1, var3);
         this.maxY = Math.max(var2, var4);
      }

      public void save(DataOutputStream var1) throws IOException {
         var1.writeInt(this.minX);
         var1.writeInt(this.minY);
         var1.writeInt(this.maxX);
         var1.writeInt(this.maxY);
      }

      public static FactionBase.Area load(DataInputStream var0) throws IOException {
         return new FactionBase.Area(var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt());
      }
   }

   public static final class BedAssignment {
      public String bedKey;
      public String npcId;
      public int slot;
      public int x;
      public int y;
      public int z;
      public int objectIndex;
      public String spriteName;

      public void save(DataOutputStream var1) throws IOException {
         var1.writeUTF(this.bedKey != null ? this.bedKey : "");
         var1.writeUTF(this.npcId != null ? this.npcId : "");
         var1.writeInt(this.slot);
         var1.writeInt(this.x);
         var1.writeInt(this.y);
         var1.writeInt(this.z);
         var1.writeInt(this.objectIndex);
         var1.writeUTF(this.spriteName != null ? this.spriteName : "");
      }

      public static FactionBase.BedAssignment load(DataInputStream var0) throws IOException {
         FactionBase.BedAssignment var1 = new FactionBase.BedAssignment();
         var1.bedKey = FactionBase.emptyToNull(var0.readUTF());
         var1.npcId = FactionBase.emptyToNull(var0.readUTF());
         var1.slot = var0.readInt();
         var1.x = var0.readInt();
         var1.y = var0.readInt();
         var1.z = var0.readInt();
         var1.objectIndex = var0.readInt();
         var1.spriteName = FactionBase.emptyToNull(var0.readUTF());
         return var1;
      }
   }

   public static final class CorpseZone {
      public int x;
      public int y;
      public int z;

      public CorpseZone(int var1, int var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }

      public void save(DataOutputStream var1) throws IOException {
         var1.writeInt(this.x);
         var1.writeInt(this.y);
         var1.writeInt(this.z);
      }

      public static FactionBase.CorpseZone load(DataInputStream var0) throws IOException {
         return new FactionBase.CorpseZone(var0.readInt(), var0.readInt(), var0.readInt());
      }
   }

   public static final class FarmingArea {
      public String areaId;
      public int minX;
      public int minY;
      public int maxX;
      public int maxY;
      public int z;
      public boolean enabled;
      public int targetPlots;
      public String cropPolicy = "AUTO";
      public boolean waitUntilSeedBearing;
      public String layoutMode = "CLASSIC_ROWS";

      public FarmingArea(int var1, int var2, int var3, int var4, int var5, boolean var6) {
         this.minX = Math.min(var1, var3);
         this.minY = Math.min(var2, var4);
         this.maxX = Math.max(var1, var3);
         this.maxY = Math.max(var2, var4);
         this.z = var5;
         this.enabled = var6;
      }

      public long tileCount() {
         return (long)(this.maxX - this.minX + 1) * (this.maxY - this.minY + 1);
      }

      public void save(DataOutputStream var1) throws IOException {
         var1.writeUTF(this.areaId != null ? this.areaId : "");
         var1.writeInt(this.minX);
         var1.writeInt(this.minY);
         var1.writeInt(this.maxX);
         var1.writeInt(this.maxY);
         var1.writeInt(this.z);
         var1.writeBoolean(this.enabled);
         var1.writeUTF(this.cropPolicy != null ? this.cropPolicy : "AUTO");
         var1.writeBoolean(this.waitUntilSeedBearing);
         var1.writeUTF(FarmingPlotLayout.normalizeMode(this.layoutMode));
      }

      public static FactionBase.FarmingArea load(DataInputStream var0, int var1) throws IOException {
         String var2 = var1 >= 10 ? FactionBase.emptyToNull(var0.readUTF()) : null;
         FactionBase.FarmingArea var3 = new FactionBase.FarmingArea(
            var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt(), var0.readBoolean()
         );
         var3.areaId = var2;
         if (var1 < 10) {
            var3.targetPlots = Math.max(0, var0.readInt());
         }

         if (var1 >= 9) {
            String var4 = var0.readUTF();
            var3.cropPolicy = var4 != null && !var4.trim().isEmpty() ? var4.trim() : "AUTO";
         }

         if (var1 >= 11) {
            var3.waitUntilSeedBearing = var0.readBoolean();
         }

         if (var1 >= 12) {
            var3.layoutMode = FarmingPlotLayout.normalizeMode(var0.readUTF());
         }

         return var3;
      }
   }

   public static final class LumberArea {
      public int minX;
      public int minY;
      public int maxX;
      public int maxY;
      public int z;
      public boolean enabled;
      public boolean sawLogs;
      public boolean hasDropSite;
      public int dropSiteX;
      public int dropSiteY;
      public int dropSiteZ;
      public int dropSiteMinX;
      public int dropSiteMinY;
      public int dropSiteMaxX;
      public int dropSiteMaxY;
      public int targetLogs;
      public int targetPlanks;
      public boolean logTargetReached;
      public boolean plankTargetReached;

      public LumberArea(int var1, int var2, int var3, int var4, int var5, boolean var6) {
         this(var1, var2, var3, var4, var5, var6, false);
      }

      public LumberArea(int var1, int var2, int var3, int var4, int var5, boolean var6, boolean var7) {
         this.minX = Math.min(var1, var3);
         this.minY = Math.min(var2, var4);
         this.maxX = Math.max(var1, var3);
         this.maxY = Math.max(var2, var4);
         this.z = var5;
         this.enabled = var6;
         this.sawLogs = var7;
      }

      public long tileCount() {
         return (long)(this.maxX - this.minX + 1) * (this.maxY - this.minY + 1);
      }

      public void setDropSiteBounds(int var1, int var2, int var3, int var4, int var5) {
         this.hasDropSite = true;
         this.dropSiteMinX = Math.min(var1, var3);
         this.dropSiteMinY = Math.min(var2, var4);
         this.dropSiteMaxX = Math.max(var1, var3);
         this.dropSiteMaxY = Math.max(var2, var4);
         this.dropSiteX = this.dropSiteMinX;
         this.dropSiteY = this.dropSiteMinY;
         this.dropSiteZ = var5;
      }

      public boolean ensureDropSiteBounds() {
         if (!this.hasDropSite) {
            return false;
         } else {
            boolean var1 = this.dropSiteMinX == 0
               && this.dropSiteMinY == 0
               && this.dropSiteMaxX == 0
               && this.dropSiteMaxY == 0
               && (this.dropSiteX != 0 || this.dropSiteY != 0);
            if (var1) {
               this.dropSiteMinX = this.dropSiteX;
               this.dropSiteMinY = this.dropSiteY;
               this.dropSiteMaxX = this.dropSiteX;
               this.dropSiteMaxY = this.dropSiteY;
               return true;
            } else {
               int var2 = Math.min(this.dropSiteMinX, this.dropSiteMaxX);
               int var3 = Math.min(this.dropSiteMinY, this.dropSiteMaxY);
               int var4 = Math.max(this.dropSiteMinX, this.dropSiteMaxX);
               int var5 = Math.max(this.dropSiteMinY, this.dropSiteMaxY);
               boolean var6 = var2 != this.dropSiteMinX
                  || var3 != this.dropSiteMinY
                  || var4 != this.dropSiteMaxX
                  || var5 != this.dropSiteMaxY
                  || this.dropSiteX != var2
                  || this.dropSiteY != var3;
               this.dropSiteMinX = var2;
               this.dropSiteMinY = var3;
               this.dropSiteMaxX = var4;
               this.dropSiteMaxY = var5;
               this.dropSiteX = var2;
               this.dropSiteY = var3;
               return var6;
            }
         }
      }

      public long dropSiteTileCount() {
         if (!this.hasDropSite) {
            return 0L;
         } else {
            this.ensureDropSiteBounds();
            return (long)(this.dropSiteMaxX - this.dropSiteMinX + 1) * (this.dropSiteMaxY - this.dropSiteMinY + 1);
         }
      }

      public void save(DataOutputStream var1) throws IOException {
         this.ensureDropSiteBounds();
         var1.writeInt(this.minX);
         var1.writeInt(this.minY);
         var1.writeInt(this.maxX);
         var1.writeInt(this.maxY);
         var1.writeInt(this.z);
         var1.writeBoolean(this.enabled);
         var1.writeBoolean(this.sawLogs);
         var1.writeBoolean(this.hasDropSite);
         var1.writeInt(this.dropSiteX);
         var1.writeInt(this.dropSiteY);
         var1.writeInt(this.dropSiteZ);
         var1.writeInt(this.targetLogs);
         var1.writeInt(this.targetPlanks);
         var1.writeBoolean(this.logTargetReached);
         var1.writeBoolean(this.plankTargetReached);
         var1.writeInt(this.dropSiteMinX);
         var1.writeInt(this.dropSiteMinY);
         var1.writeInt(this.dropSiteMaxX);
         var1.writeInt(this.dropSiteMaxY);
      }

      public static FactionBase.LumberArea load(DataInputStream var0, int var1) throws IOException {
         FactionBase.LumberArea var2 = new FactionBase.LumberArea(
            var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt(), var0.readBoolean(), var1 >= 6 && var0.readBoolean()
         );
         if (var1 >= 7) {
            var2.hasDropSite = var0.readBoolean();
            var2.dropSiteX = var0.readInt();
            var2.dropSiteY = var0.readInt();
            var2.dropSiteZ = var0.readInt();
            var2.targetLogs = Math.max(0, var0.readInt());
            var2.targetPlanks = Math.max(0, var0.readInt());
            var2.logTargetReached = var0.readBoolean();
            var2.plankTargetReached = var0.readBoolean();
         }

         if (var1 >= 13) {
            var2.dropSiteMinX = var0.readInt();
            var2.dropSiteMinY = var0.readInt();
            var2.dropSiteMaxX = var0.readInt();
            var2.dropSiteMaxY = var0.readInt();
         }

         var2.ensureDropSiteBounds();
         return var2;
      }
   }

   public static final class StorageAssignment {
      public String key;
      public String role;
      public String label;
      public String containerType;
      public String spriteName;
      public int x;
      public int y;
      public int z;
      public int objectIndex;
      public int containerIndex;
      public boolean allowTakingItems = true;
      public String itemTypes;
      public String filterMode = "ANY";
      public String name;

      public void save(DataOutputStream var1) throws IOException {
         var1.writeUTF(this.key != null ? this.key : "");
         var1.writeUTF(this.role != null ? this.role : "");
         var1.writeUTF(this.label != null ? this.label : "");
         var1.writeUTF(this.containerType != null ? this.containerType : "");
         var1.writeUTF(this.spriteName != null ? this.spriteName : "");
         var1.writeInt(this.x);
         var1.writeInt(this.y);
         var1.writeInt(this.z);
         var1.writeInt(this.objectIndex);
         var1.writeInt(this.containerIndex);
         var1.writeBoolean(this.allowTakingItems);
         var1.writeUTF(this.itemTypes != null ? this.itemTypes : "");
         var1.writeUTF(this.filterMode != null ? this.filterMode : "ANY");
         var1.writeUTF(this.name != null ? this.name : "");
      }

      public static FactionBase.StorageAssignment load(DataInputStream var0, int var1) throws IOException {
         FactionBase.StorageAssignment var2 = new FactionBase.StorageAssignment();
         var2.key = FactionBase.emptyToNull(var0.readUTF());
         var2.role = FactionBase.emptyToNull(var0.readUTF());
         var2.label = FactionBase.emptyToNull(var0.readUTF());
         var2.containerType = FactionBase.emptyToNull(var0.readUTF());
         var2.spriteName = FactionBase.emptyToNull(var0.readUTF());
         var2.x = var0.readInt();
         var2.y = var0.readInt();
         var2.z = var0.readInt();
         var2.objectIndex = var0.readInt();
         var2.containerIndex = var0.readInt();
         if (var1 >= 17) {
            var2.allowTakingItems = var0.readBoolean();
         }

         if (var1 >= 18) {
            var2.itemTypes = FactionBase.emptyToNull(var0.readUTF());
            String var3 = FactionBase.emptyToNull(var0.readUTF());
            var2.filterMode = "ONLY".equalsIgnoreCase(var3) ? "ONLY" : "ANY";
         }

         if (var1 >= 19) {
            var2.name = FactionBase.emptyToNull(var0.readUTF());
         }

         return var2;
      }
   }

   public static final class WaterSourceAssignment {
      public String key;
      public String label;
      public String objectName;
      public String spriteName;
      public int x;
      public int y;
      public int z;
      public int objectIndex;
      public boolean allowCooking = true;
      public boolean allowDrinking = true;
      public boolean allowBathing = true;

      public void save(DataOutputStream var1) throws IOException {
         var1.writeUTF(this.key != null ? this.key : "");
         var1.writeUTF(this.label != null ? this.label : "");
         var1.writeUTF(this.objectName != null ? this.objectName : "");
         var1.writeUTF(this.spriteName != null ? this.spriteName : "");
         var1.writeInt(this.x);
         var1.writeInt(this.y);
         var1.writeInt(this.z);
         var1.writeInt(this.objectIndex);
         var1.writeBoolean(this.allowCooking);
         var1.writeBoolean(this.allowDrinking);
         var1.writeBoolean(this.allowBathing);
      }

      public static FactionBase.WaterSourceAssignment load(DataInputStream var0, int var1) throws IOException {
         FactionBase.WaterSourceAssignment var2 = new FactionBase.WaterSourceAssignment();
         var2.key = FactionBase.emptyToNull(var0.readUTF());
         var2.label = FactionBase.emptyToNull(var0.readUTF());
         var2.objectName = FactionBase.emptyToNull(var0.readUTF());
         var2.spriteName = FactionBase.emptyToNull(var0.readUTF());
         var2.x = var0.readInt();
         var2.y = var0.readInt();
         var2.z = var0.readInt();
         var2.objectIndex = var0.readInt();
         if (var1 >= 15) {
            var2.allowCooking = var0.readBoolean();
            var2.allowDrinking = var0.readBoolean();
            var2.allowBathing = var0.readBoolean();
         }

         return var2;
      }
   }
}
