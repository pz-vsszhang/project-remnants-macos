package npcfw.safehouse;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import npcfw.ai.NPCFactionRelations;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCTranslation;
import npcfw.data.NPCData;
import npcfw.omni.OmniRuntime;
import npcfw.omni.creator.OmniCreator;
import npcfw.safehouse.leisure.SafehouseLeisureIndex;
import npcfw.safehouse.social.SafehouseSocialSystem;
import zombie.ZomboidFileSystem;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.entity.components.fluids.Fluid;
import zombie.entity.components.fluids.FluidCategory;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoCell;
import zombie.iso.IsoChunk;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.iso.objects.IsoBarbecue;
import zombie.iso.objects.IsoFireplace;
import zombie.iso.objects.IsoStove;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.iso.sprite.IsoSpriteGrid;
import zombie.vehicles.BaseVehicle;

public final class SafehouseManager {
   private static final SafehouseManager INSTANCE = new SafehouseManager();
   private static final String SAVE_FILE = "NPCFW_Safehouses.bin";
   private static final int SAVE_MAGIC = 1314080838;
   private static final int SAVE_VERSION = 19;
   private static final int MIN_SAFEHOUSE_Z = -32;
   private static final long FLOOR_STATS_REFRESH_MS = 2000L;
   private FactionBase playerBase;
   private boolean saveBlocked = true;

   public boolean isSaveBlocked() {
      return saveBlocked;
   }
   private Function<String, NPCData> editorMembers;
   private boolean editorDirty;
   private final SortedMap<String, FactionBase> factionBases = new TreeMap<>();
   private long nextFloorStatsRefreshMs;
   private String floorStatsAreaSignature = "";

   public static SafehouseManager getInstance() {
      return INSTANCE;
   }

   private SafehouseManager() {
   }

   public static SafehouseManager forEditor(FactionBase var0, Function<String, NPCData> var1) {
      SafehouseManager var2 = new SafehouseManager();
      var2.playerBase = var0;
      var2.editorMembers = Objects.requireNonNull(var1);
      return var2;
   }

   public boolean isEditorDirty() {
      return this.editorDirty;
   }

   private NPCData member(String var1) {
      NPCData var2 = this.editorMembers != null ? this.editorMembers.apply(var1) : NPCManager.getInstance().getNPCData(var1);
      return var2 == null || var2.isDead || this.editorMembers == null && !NPCManager.isPlayerFactionMember(var2) ? null : var2;
   }

   public void reset() {
      saveBlocked = true;
      if (this.editorMembers == null) {
         SafehouseSocialSystem.reset();
      }

      if (this.editorMembers == null) {
         SafehouseSleepSystem.reset();
      }

      SafehouseThreatAlert.reset();
      this.playerBase = null;
      this.factionBases.clear();
      this.nextFloorStatsRefreshMs = 0L;
      this.floorStatsAreaSignature = "";
      FarmingAreaScanner.getInstance().invalidate();
      FarmingCatalog.getInstance().invalidate();
   }

   public FactionBase getPlayerBase() {
      return this.playerBase;
   }

   public FactionBase getBase(String var1) {
      if (var1 == null) {
         return null;
      } else {
         return this.playerBase != null && Objects.equals(var1, this.playerBase.baseId) ? this.playerBase : this.factionBases.get(var1);
      }
   }

   public FactionBase getBaseForNPC(NPCData var1) {
      if (var1 == null) {
         return null;
      } else if (NPCManager.isPlayerFactionMember(var1)) {
         return this.playerBase;
      } else {
         FactionBase var2 = this.getBase(OmniCreator.home(var1.npcId));
         if (belongsTo(var1, var2)) {
            return var2;
         } else {
            String var3 = OmniRuntime.home(var1.npcId);
            FactionBase var4 = this.getBase(var3);
            return belongsTo(var1, var4) ? var4 : null;
         }
      }
   }

   public FactionBase getBaseForNPC(IsoPlayer var1) {
      if (var1 == null) {
         return null;
      } else {
         return var1 instanceof IsoNPC ? this.getBaseForNPC(((IsoNPC)var1).getNPCData()) : this.playerBase;
      }
   }

   private static boolean belongsTo(NPCData var0, FactionBase var1) {
      String var2 = NPCFactionRelations.normalizeFactionId(var0.factionId);
      return var1 != null && var2 != null && var2.equals(NPCFactionRelations.normalizeFactionId(var1.ownerFactionId));
   }

   public void registerFactionBase(FactionBase var1) {
      if (var1 != null && var1.baseId != null && this.getBase(var1.baseId) == null) {
         this.factionBases.put(var1.baseId, var1);
      } else {
         throw new IllegalArgumentException("Duplicate base identity");
      }
   }

   public void writeCheckpoint(DataOutputStream var1) throws IOException {
      var1.writeInt(19);
      var1.writeBoolean(this.playerBase != null);
      if (this.playerBase != null) {
         this.playerBase.save(var1);
      }

      var1.writeInt(this.factionBases.size());

      for (FactionBase var3 : this.factionBases.values()) {
         var3.save(var1);
      }
   }

   public void readCheckpoint(DataInputStream var1) throws IOException {
      int var2 = var1.readInt();
      if (var2 != 19) {
         throw new IOException("Unsupported base version " + var2);
      } else {
         FactionBase var3 = var1.readBoolean() ? FactionBase.load(var1, var2) : null;
         int var4 = var1.readInt();
         if (var4 >= 0 && var4 <= 4096) {
            TreeMap var5 = new TreeMap();

            for (int var6 = 0; var6 < var4; var6++) {
               FactionBase var7 = FactionBase.load(var1, var2);
               if (var7.baseId == null || var5.put(var7.baseId, var7) != null || var3 != null && var7.baseId.equals(var3.baseId)) {
                  throw new IOException("Duplicate base identity");
               }
            }

            this.playerBase = var3;
            this.factionBases.clear();
            this.factionBases.putAll(var5);
            saveBlocked = false;
            if (this.editorMembers == null) {
               SafehouseSocialSystem.reset();
            }

            if (this.editorMembers == null) {
               SafehouseSleepSystem.reset();
            }
         } else {
            throw new IOException("Invalid base count");
         }
      }
   }

   public boolean setPlayerSafehouseName(String var1) {
      FactionBase var2 = this.getPlayerBase();
      if (var2 != null && var1 != null) {
         String var3 = var1.replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
         if (var3.isEmpty()) {
            return false;
         } else {
            if (var3.length() > 40) {
               var3 = var3.substring(0, 40).trim();
            }

            if (var3.equals(var2.name)) {
               return true;
            } else {
               var2.name = var3;
               this.save();
               DebugLog.log("[NPCFW] Renamed player safehouse to " + var3 + ".");
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public FactionBase setPlayerSafehouse(IsoGridSquare var1) {
      return this.setPlayerSafehouse(var1, var1);
   }

   public FactionBase setPlayerSafehouse(IsoGridSquare var1, IsoGridSquare var2) {
      if (var1 != null && var2 != null) {
         if (this.editorMembers == null) {
            SafehouseSocialSystem.reset();
         }

         if (this.editorMembers == null) {
            SafehouseSleepSystem.reset();
         }

         this.playerBase = this.claimTileSelection(var1, var2, "PLAYER");
         this.save();
         DebugLog.log("[NPCFW] Set player safehouse: " + summaryLine(this.playerBase));
         return this.playerBase;
      } else {
         return null;
      }
   }

   public FactionBase setPlayerSafehouseBounds(int var1, int var2, int var3, int var4, int var5) {
      if (this.editorMembers == null) {
         SafehouseSocialSystem.reset();
      }

      if (this.editorMembers == null) {
         SafehouseSleepSystem.reset();
      }

      this.playerBase = this.claimBounds(var1, var2, var3, var4, var5, "PLAYER");
      this.save();
      DebugLog.log("[NPCFW] Set player safehouse bounds: " + summaryLine(this.playerBase));
      return this.playerBase;
   }

   public FactionBase expandPlayerSafehouseBounds(int var1, int var2, int var3, int var4, int var5) {
      if (this.playerBase == null) {
         return this.setPlayerSafehouseBounds(var1, var2, var3, var4, var5);
      } else {
         if (this.playerBase.baseId == null || this.playerBase.baseId.isEmpty()) {
            this.playerBase.baseId = "base-" + UUID.randomUUID();
         }

         String var6 = NPCFactionRelations.normalizeFactionId(this.playerBase.ownerFactionId);
         this.playerBase.ownerFactionId = var6 != null ? var6 : "PLAYER";
         if (this.playerBase.name == null || this.playerBase.name.isEmpty()) {
            this.playerBase.name = "Safehouse " + this.playerBase.claimX + "," + this.playerBase.claimY + "," + this.playerBase.claimZ;
         }

         this.playerBase.claimZ = this.clampSafehouseZ(this.playerBase.claimZ);
         boolean var7 = this.normalizeBaseAreas(this.playerBase);
         if (!this.addArea(this.playerBase, var1, var2, var3, var4)) {
            if (var7) {
               this.save();
            }

            DebugLog.log("[NPCFW] Rejected disconnected safehouse expansion.");
            return null;
         } else {
            if (this.editorMembers == null) {
               SafehouseSocialSystem.reset();
            }

            if (this.editorMembers == null) {
               SafehouseSleepSystem.reset();
            }

            this.save();
            DebugLog.log("[NPCFW] Expanded player safehouse bounds: " + summaryLine(this.playerBase));
            return this.playerBase;
         }
      }
   }

   public boolean clearPlayerSafehouse() {
      if (this.playerBase == null) {
         return false;
      } else {
         if (this.editorMembers == null) {
            SafehouseSocialSystem.reset();
         }

         if (this.editorMembers == null) {
            SafehouseSleepSystem.reset();
         }

         this.playerBase = null;
         FarmingAreaScanner.getInstance().invalidate();
         this.save();
         DebugLog.log("[NPCFW] Cleared player safehouse.");
         return true;
      }
   }

   public boolean removeLastPlayerSafehouseArea() {
      if (this.playerBase == null) {
         return false;
      } else {
         this.ensureAreaList(this.playerBase);
         if (this.playerBase.areas.isEmpty()) {
            return false;
         } else {
            if (this.editorMembers == null) {
               SafehouseSocialSystem.reset();
            }

            if (this.editorMembers == null) {
               SafehouseSleepSystem.reset();
            }

            this.playerBase.areas.remove(this.playerBase.areas.size() - 1);
            if (this.playerBase.areas.isEmpty()) {
               this.playerBase = null;
            } else {
               this.normalizeBaseAreas(this.playerBase);
            }

            this.save();
            DebugLog.log("[NPCFW] Removed last player safehouse area: " + summaryLine(this.playerBase));
            return true;
         }
      }
   }

   public FactionBase.LumberArea setPlayerLumberAreaBounds(int var1, int var2, int var3, int var4, int var5) {
      FactionBase var6 = this.getPlayerBase();
      if (var6 == null) {
         return null;
      } else {
         FactionBase.LumberArea var7 = var6.lumberArea;
         boolean var8 = var7 != null && var7.sawLogs;
         var6.lumberArea = new FactionBase.LumberArea(var1, var2, var3, var4, this.clampSafehouseZ(var5), true, var8);
         if (var7 != null) {
            var6.lumberArea.hasDropSite = var7.hasDropSite;
            var6.lumberArea.dropSiteX = var7.dropSiteX;
            var6.lumberArea.dropSiteY = var7.dropSiteY;
            var6.lumberArea.dropSiteZ = var7.dropSiteZ;
            var6.lumberArea.dropSiteMinX = var7.dropSiteMinX;
            var6.lumberArea.dropSiteMinY = var7.dropSiteMinY;
            var6.lumberArea.dropSiteMaxX = var7.dropSiteMaxX;
            var6.lumberArea.dropSiteMaxY = var7.dropSiteMaxY;
            var6.lumberArea.ensureDropSiteBounds();
            var6.lumberArea.targetLogs = var7.targetLogs;
            var6.lumberArea.targetPlanks = var7.targetPlanks;
            var6.lumberArea.logTargetReached = var7.logTargetReached;
            var6.lumberArea.plankTargetReached = var7.plankTargetReached;
         }

         LumberAreaScanner.getInstance().invalidate();
         LumberStockpile.invalidate();
         this.save();
         DebugLog.log(
            "[NPCFW] Set lumber area bounds=("
               + var6.lumberArea.minX
               + ","
               + var6.lumberArea.minY
               + ","
               + var6.lumberArea.z
               + ")-("
               + var6.lumberArea.maxX
               + ","
               + var6.lumberArea.maxY
               + ","
               + var6.lumberArea.z
               + ")"
         );
         return var6.lumberArea;
      }
   }

   public boolean setPlayerLumberAreaEnabled(boolean var1) {
      FactionBase var2 = this.getPlayerBase();
      if (var2 == null || var2.lumberArea == null) {
         return false;
      } else if (var2.lumberArea.enabled == var1) {
         return true;
      } else {
         var2.lumberArea.enabled = var1;
         LumberAreaScanner.getInstance().invalidate();
         this.save();
         DebugLog.log("[NPCFW] Lumber area " + (var1 ? "enabled." : "disabled."));
         return true;
      }
   }

   public boolean setPlayerLumberSawLogs(boolean var1) {
      FactionBase var2 = this.getPlayerBase();
      if (var2 == null || var2.lumberArea == null) {
         return false;
      } else if (var2.lumberArea.sawLogs == var1) {
         return true;
      } else {
         var2.lumberArea.sawLogs = var1;
         LumberStockpile.invalidate();
         this.save();
         DebugLog.log("[NPCFW] Lumber output set to " + (var1 ? "sawn planks." : "stored logs."));
         return true;
      }
   }

   public boolean setPlayerLumberSettings(boolean var1, int var2, int var3) {
      FactionBase var4 = this.getPlayerBase();
      if (var4 != null && var4.lumberArea != null) {
         var4.lumberArea.sawLogs = var1;
         var4.lumberArea.targetLogs = clampStockTarget(var2);
         var4.lumberArea.targetPlanks = clampStockTarget(var3);
         var4.lumberArea.logTargetReached = false;
         var4.lumberArea.plankTargetReached = false;
         LumberStockpile.invalidate();
         this.save();
         DebugLog.log(
            "[NPCFW] Lumber settings output="
               + (var1 ? "planks" : "logs")
               + " targetLogs="
               + var4.lumberArea.targetLogs
               + " targetPlanks="
               + var4.lumberArea.targetPlanks
         );
         return true;
      } else {
         return false;
      }
   }

   public boolean setPlayerLumberDropSite(int var1, int var2, int var3) {
      return this.setPlayerLumberDropSiteBounds(var1, var2, var1, var2, var3);
   }

   public boolean setPlayerLumberDropSiteBounds(int var1, int var2, int var3, int var4, int var5) {
      FactionBase var6 = this.getPlayerBase();
      if (var6 != null && var6.lumberArea != null) {
         int var7 = this.clampSafehouseZ(var5);
         int var8 = Math.min(var1, var3);
         int var9 = Math.min(var2, var4);
         int var10 = Math.max(var1, var3);
         int var11 = Math.max(var2, var4);
         long var12 = (long)(var10 - var8 + 1) * (var11 - var9 + 1);
         if (var12 > 0L && var12 <= 10000L) {
            IsoCell var14 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
            boolean var15 = false;

            for (int var16 = var9; var16 <= var11 && !var15; var16++) {
               for (int var17 = var8; var17 <= var10; var17++) {
                  IsoGridSquare var18 = var14 != null ? var14.getGridSquare(var17, var16, var7) : null;
                  if (var18 != null && var18.TreatAsSolidFloor() && !var18.isSolid() && !var18.isSolidTrans()) {
                     var15 = true;
                     break;
                  }
               }
            }

            if (!var15) {
               DebugLog.log("[NPCFW] Rejected lumber dropsite area without a usable floor.");
               return false;
            } else {
               var6.lumberArea.setDropSiteBounds(var8, var9, var10, var11, var7);
               LumberStockpile.invalidate();
               this.save();
               DebugLog.log("[NPCFW] Set lumber dropsite area=(" + var8 + "," + var9 + "," + var7 + ")-(" + var10 + "," + var11 + "," + var7 + ")");
               return true;
            }
         } else {
            DebugLog.log("[NPCFW] Rejected lumber dropsite with invalid area size.");
            return false;
         }
      } else {
         return false;
      }
   }

   public boolean clearPlayerLumberDropSite() {
      FactionBase var1 = this.getPlayerBase();
      if (var1 != null && var1.lumberArea != null && var1.lumberArea.hasDropSite) {
         var1.lumberArea.hasDropSite = false;
         var1.lumberArea.dropSiteMinX = 0;
         var1.lumberArea.dropSiteMinY = 0;
         var1.lumberArea.dropSiteMaxX = 0;
         var1.lumberArea.dropSiteMaxY = 0;
         LumberStockpile.invalidate();
         this.save();
         DebugLog.log("[NPCFW] Cleared lumber dropsite.");
         return true;
      } else {
         return false;
      }
   }

   public boolean setPlayerLumberStockTargets(int var1, int var2) {
      FactionBase var3 = this.getPlayerBase();
      if (var3 != null && var3.lumberArea != null) {
         var3.lumberArea.targetLogs = clampStockTarget(var1);
         var3.lumberArea.targetPlanks = clampStockTarget(var2);
         var3.lumberArea.logTargetReached = false;
         var3.lumberArea.plankTargetReached = false;
         LumberStockpile.invalidate();
         this.save();
         DebugLog.log("[NPCFW] Lumber stock targets logs=" + var3.lumberArea.targetLogs + " planks=" + var3.lumberArea.targetPlanks);
         return true;
      } else {
         return false;
      }
   }

   public void setLumberTargetReached(boolean var1, boolean var2) {
      FactionBase var3 = this.getPlayerBase();
      if (var3 != null && var3.lumberArea != null) {
         boolean var4 = var1 ? var3.lumberArea.plankTargetReached : var3.lumberArea.logTargetReached;
         if (var4 != var2) {
            if (var1) {
               var3.lumberArea.plankTargetReached = var2;
            } else {
               var3.lumberArea.logTargetReached = var2;
            }

            this.save();
         }
      }
   }

   public boolean clearPlayerLumberArea() {
      FactionBase var1 = this.getPlayerBase();
      if (var1 != null && var1.lumberArea != null) {
         var1.lumberArea = null;
         LumberAreaScanner.getInstance().invalidate();
         LumberStockpile.invalidate();
         this.save();
         DebugLog.log("[NPCFW] Cleared lumber area.");
         return true;
      } else {
         return false;
      }
   }

   public FactionBase.CorpseZone setPlayerCorpseZone(int var1, int var2, int var3) {
      FactionBase var4 = this.getPlayerBase();
      int var5 = this.clampSafehouseZ(var3);
      if (var4 != null && !this.isClaimedTile(var4, var1, var2)) {
         IsoCell var6 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
         IsoGridSquare var7 = var6 != null ? var6.getGridSquare(var1, var2, var5) : null;
         if (var7 != null && var7.TreatAsSolidFloor() && !var7.isSolid() && !var7.isSolidTrans()) {
            var4.corpseZone = new FactionBase.CorpseZone(var1, var2, var5);
            this.save();
            DebugLog.log("[NPCFW] Set corpse zone at " + var1 + "," + var2 + "," + var5 + ".");
            return var4.corpseZone;
         } else {
            DebugLog.log("[NPCFW] Rejected corpse zone without a usable floor.");
            return null;
         }
      } else {
         DebugLog.log("[NPCFW] Rejected corpse zone inside the safehouse.");
         return null;
      }
   }

   public boolean clearPlayerCorpseZone() {
      FactionBase var1 = this.getPlayerBase();
      if (var1 != null && var1.corpseZone != null) {
         var1.corpseZone = null;
         this.save();
         DebugLog.log("[NPCFW] Cleared corpse zone.");
         return true;
      } else {
         return false;
      }
   }

   public FactionBase.FarmingArea setPlayerFarmingAreaBounds(int var1, int var2, int var3, int var4, int var5) {
      FactionBase var6 = this.getPlayerBase();
      if (var6 == null) {
         return null;
      } else {
         FactionBase.FarmingArea var7 = var6.primaryFarmingArea();
         if (var7 == null) {
            return this.addPlayerFarmingAreaBounds(var1, var2, var3, var4, var5, "AUTO");
         } else {
            FactionBase.FarmingArea var8 = new FactionBase.FarmingArea(var1, var2, var3, var4, this.clampSafehouseZ(var5), var7.enabled);
            var8.areaId = var7.areaId;
            var8.cropPolicy = var7.cropPolicy != null ? var7.cropPolicy : "AUTO";
            var8.waitUntilSeedBearing = var7.waitUntilSeedBearing;
            var8.layoutMode = FarmingPlotLayout.normalizeMode(var7.layoutMode);
            var8.targetPlots = clampFarmingPlotTarget(var7.targetPlots, var8);
            if (this.overlapsAnotherFarmingArea(var6, var8, var8.areaId)) {
               return null;
            } else {
               var6.farmingAreas.set(0, var8);
               var6.synchronizeLegacyFarmingArea();
               FarmingAreaScanner.getInstance().invalidate();
               this.save();
               DebugLog.log(
                  "[NPCFW] Set farming area bounds=(" + var8.minX + "," + var8.minY + "," + var8.z + ")-(" + var8.maxX + "," + var8.maxY + "," + var8.z + ")"
               );
               return var8;
            }
         }
      }
   }

   public FactionBase.FarmingArea addPlayerFarmingAreaBounds(int var1, int var2, int var3, int var4, int var5, String var6) {
      return this.addPlayerFarmingAreaBounds(var1, var2, var3, var4, var5, var6, "CLASSIC_ROWS");
   }

   public FactionBase.FarmingArea addPlayerFarmingAreaBounds(int var1, int var2, int var3, int var4, int var5, String var6, String var7) {
      FactionBase var8 = this.getPlayerBase();
      if (var8 == null) {
         return null;
      } else {
         FactionBase.FarmingArea var9 = new FactionBase.FarmingArea(var1, var2, var3, var4, this.clampSafehouseZ(var5), true);
         if (var9.tileCount() > 0L && var9.tileCount() <= 2500L && !this.overlapsAnotherFarmingArea(var8, var9, null)) {
            var9.areaId = this.nextFarmingAreaId(var8);
            var9.cropPolicy = this.normalizeFarmingCropPolicy(var6);
            if (var9.cropPolicy == null) {
               return null;
            } else {
               var9.layoutMode = FarmingPlotLayout.normalizeMode(var7);
               var8.farmingAreas.add(var9);
               var8.synchronizeLegacyFarmingArea();
               FarmingAreaScanner.getInstance().invalidate();
               this.save();
               DebugLog.log(
                  "[NPCFW] Added farming area "
                     + var9.areaId
                     + " bounds=("
                     + var9.minX
                     + ","
                     + var9.minY
                     + ","
                     + var9.z
                     + ")-("
                     + var9.maxX
                     + ","
                     + var9.maxY
                     + ","
                     + var9.z
                     + ")"
               );
               return var9;
            }
         } else {
            return null;
         }
      }
   }

   public FactionBase.FarmingArea updatePlayerFarmingAreaBounds(String var1, int var2, int var3, int var4, int var5, int var6) {
      FactionBase var7 = this.getPlayerBase();
      FactionBase.FarmingArea var8 = this.findFarmingArea(var7, var1);
      if (var8 == null) {
         return null;
      } else {
         FactionBase.FarmingArea var9 = new FactionBase.FarmingArea(var2, var3, var4, var5, this.clampSafehouseZ(var6), var8.enabled);
         var9.areaId = var8.areaId;
         var9.cropPolicy = var8.cropPolicy;
         var9.waitUntilSeedBearing = var8.waitUntilSeedBearing;
         var9.layoutMode = FarmingPlotLayout.normalizeMode(var8.layoutMode);
         if (var9.tileCount() > 0L && var9.tileCount() <= 2500L && !this.overlapsAnotherFarmingArea(var7, var9, var1)) {
            int var10 = var7.farmingAreas.indexOf(var8);
            var7.farmingAreas.set(var10, var9);
            var7.synchronizeLegacyFarmingArea();
            FarmingAreaScanner.getInstance().invalidate();
            this.save();
            return var9;
         } else {
            return null;
         }
      }
   }

   public boolean setPlayerFarmingAreaEnabled(boolean var1) {
      FactionBase var2 = this.getPlayerBase();
      FactionBase.FarmingArea var3 = var2 != null ? var2.primaryFarmingArea() : null;
      return var3 != null && this.setPlayerFarmingAreaEnabled(var3.areaId, var1);
   }

   public boolean setPlayerFarmingAreaEnabled(String var1, boolean var2) {
      FactionBase var3 = this.getPlayerBase();
      FactionBase.FarmingArea var4 = this.findFarmingArea(var3, var1);
      if (var4 == null) {
         return false;
      } else if (var4.enabled == var2) {
         return true;
      } else {
         var4.enabled = var2;
         FarmingAreaScanner.getInstance().invalidate();
         this.save();
         DebugLog.log("[NPCFW] Farming area " + var4.areaId + " " + (var2 ? "enabled." : "disabled."));
         return true;
      }
   }

   public boolean setPlayerFarmingPlotTarget(int var1) {
      FactionBase var2 = this.getPlayerBase();
      FactionBase.FarmingArea var3 = var2 != null ? var2.primaryFarmingArea() : null;
      return var3 != null && this.setPlayerFarmingPlotTarget(var3.areaId, var1);
   }

   public boolean setPlayerFarmingPlotTarget(String var1, int var2) {
      FactionBase.FarmingArea var3 = this.findFarmingArea(this.getPlayerBase(), var1);
      if (var3 == null) {
         return false;
      } else {
         int var4 = clampFarmingPlotTarget(var2, var3);
         if (var3.targetPlots == var4) {
            return true;
         } else {
            var3.targetPlots = var4;
            FarmingAreaScanner.getInstance().invalidate();
            this.save();
            DebugLog.log("[NPCFW] Farming plot target=" + var4);
            return true;
         }
      }
   }

   public boolean setPlayerFarmingCropPolicy(String var1) {
      FactionBase var2 = this.getPlayerBase();
      FactionBase.FarmingArea var3 = var2 != null ? var2.primaryFarmingArea() : null;
      return var3 != null && this.setPlayerFarmingCropPolicy(var3.areaId, var1);
   }

   public boolean setPlayerFarmingCropPolicy(String var1, String var2) {
      FactionBase var3 = this.getPlayerBase();
      FactionBase.FarmingArea var4 = this.findFarmingArea(var3, var1);
      if (var4 == null) {
         return false;
      } else {
         String var5 = this.normalizeFarmingCropPolicy(var2);
         if (var5 == null) {
            return false;
         } else if (var5.equals(var4.cropPolicy)) {
            return true;
         } else {
            var4.cropPolicy = var5;
            FarmingAreaScanner.getInstance().invalidate();
            this.save();
            DebugLog.log("[NPCFW] Farming crop policy " + var4.areaId + "=" + var5);
            return true;
         }
      }
   }

   public boolean setPlayerFarmingWaitUntilSeedBearing(String var1, boolean var2) {
      FactionBase var3 = this.getPlayerBase();
      FactionBase.FarmingArea var4 = this.findFarmingArea(var3, var1);
      if (var4 == null) {
         return false;
      } else if (var4.waitUntilSeedBearing == var2) {
         return true;
      } else {
         var4.waitUntilSeedBearing = var2;
         FarmingAreaScanner.getInstance().invalidate();
         this.save();
         DebugLog.log("[NPCFW] Farming harvest policy " + var4.areaId + "=" + (var2 ? "seed-bearing" : "ripe"));
         return true;
      }
   }

   public boolean clearPlayerFarmingArea() {
      FactionBase var1 = this.getPlayerBase();
      if (var1 != null && !var1.farmingAreas.isEmpty()) {
         var1.farmingAreas.clear();
         var1.synchronizeLegacyFarmingArea();
         FarmingAreaScanner.getInstance().invalidate();
         this.save();
         DebugLog.log("[NPCFW] Cleared all farming areas.");
         return true;
      } else {
         return false;
      }
   }

   public boolean removePlayerFarmingArea(String var1) {
      FactionBase var2 = this.getPlayerBase();
      FactionBase.FarmingArea var3 = this.findFarmingArea(var2, var1);
      if (var3 == null) {
         return false;
      } else {
         var2.farmingAreas.remove(var3);
         var2.synchronizeLegacyFarmingArea();
         FarmingAreaScanner.getInstance().invalidate();
         this.save();
         DebugLog.log("[NPCFW] Removed farming area " + var1 + ".");
         return true;
      }
   }

   public boolean assignPlayerStorage(ItemContainer var1, String var2) {
      FactionBase var3 = this.getPlayerBase();
      if (var3 != null && var1 != null) {
         SafehouseManager.StorageRef var4 = this.storageRefFor(var1);
         if (var4 != null && this.isClaimedTile(var3, var4.x, var4.y)) {
            String var5 = normalizeStorageRole(var2);
            if (SafehouseStorageAccess.hasRole(var5, "COOKING") && !this.isCookingStation(var1)) {
               DebugLog.log("[NPCFW] Rejected safehouse cooking station assignment for non-cooking container.");
               return false;
            } else {
               FactionBase.StorageAssignment var6 = new FactionBase.StorageAssignment();
               var6.key = var4.key;
               var6.role = var5;
               var6.label = var4.label;
               var6.containerType = var4.containerType;
               var6.spriteName = var4.spriteName;
               var6.x = var4.x;
               var6.y = var4.y;
               var6.z = var4.z;
               var6.objectIndex = var4.objectIndex;
               var6.containerIndex = var4.containerIndex;
               int var7 = this.findStorageAssignmentIndex(var3, var4.key);
               if (var7 >= 0) {
                  FactionBase.StorageAssignment var8 = var3.storageAssignments.get(var7);
                  if (var8 != null) {
                     var6.allowTakingItems = var8.allowTakingItems;
                     var6.itemTypes = var8.itemTypes;
                     var6.filterMode = var8.filterMode;
                     var6.name = var8.name;
                  }

                  var3.storageAssignments.set(var7, var6);
               } else {
                  var3.storageAssignments.add(var6);
               }

               this.recalculateDerivedFields(var3);
               this.save();
               SafehouseLeisureIndex.invalidate();
               SafehouseFoodSystem.notifyMealAvailabilityChanged();
               DebugLog.log("[NPCFW] Assigned safehouse storage " + var6.key + " as " + var6.role);
               return true;
            }
         } else {
            DebugLog.log("[NPCFW] Rejected safehouse storage assignment outside claimed safehouse.");
            return false;
         }
      } else {
         return false;
      }
   }

   public boolean setPlayerStorageRoles(String var1, String var2) {
      FactionBase var3 = this.getPlayerBase();
      if (var3 != null && var1 != null && !var1.trim().isEmpty()) {
         int var4 = this.findStorageAssignmentIndex(var3, var1.trim());
         if (var4 < 0) {
            return false;
         } else {
            FactionBase.StorageAssignment var5 = var3.storageAssignments.get(var4);
            if (var5 == null) {
               return false;
            } else {
               String var6 = normalizeStorageRole(var2);
               ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var5);
               if (!SafehouseStorageAccess.hasRole(var6, "COOKING") || var7 != null && this.isCookingStation(var7)) {
                  if (var6.equals(var5.role)) {
                     return true;
                  } else {
                     var5.role = var6;
                     this.save();
                     SafehouseLeisureIndex.invalidate();
                     SafehouseFoodSystem.notifyMealAvailabilityChanged();
                     DebugLog.log("[NPCFW] Updated safehouse storage roles " + var1 + " => " + var6);
                     return true;
                  }
               } else {
                  DebugLog.log("[NPCFW] Rejected cooking role for non-cooking storage " + var1);
                  return false;
               }
            }
         }
      } else {
         return false;
      }
   }

   public boolean setPlayerStorageItemTypes(String var1, String var2, String var3) {
      FactionBase var4 = this.getPlayerBase();
      if (var4 != null && var1 != null && !var1.trim().isEmpty()) {
         int var5 = this.findStorageAssignmentIndex(var4, var1.trim());
         if (var5 < 0) {
            return false;
         } else {
            FactionBase.StorageAssignment var6 = var4.storageAssignments.get(var5);
            if (var6 == null) {
               return false;
            } else {
               String var7 = normalizeItemTypes(var2);
               String var8 = "ONLY".equalsIgnoreCase(var3) ? "ONLY" : "ANY";
               if (var7.isEmpty()) {
                  var8 = "ANY";
               }

               if (var7.equals(var6.itemTypes) && var8.equals(var6.filterMode)) {
                  return true;
               } else {
                  var6.itemTypes = var7;
                  var6.filterMode = var8;
                  this.save();
                  SafehouseLeisureIndex.invalidate();
                  SafehouseFoodSystem.notifyMealAvailabilityChanged();
                  DebugLog.log("[NPCFW] Updated safehouse storage items " + var1 + " => " + (var7.isEmpty() ? "<none>" : var7) + " (" + var8 + ")");
                  return true;
               }
            }
         }
      } else {
         return false;
      }
   }

   public boolean assignPlayerStorageItems(ItemContainer var1, String var2, String var3) {
      FactionBase var4 = this.getPlayerBase();
      if (var4 == null || var1 == null) {
         return false;
      } else if (!this.assignPlayerStorage(var1, "GENERAL")) {
         return false;
      } else {
         SafehouseManager.StorageRef var5 = this.storageRefFor(var1);
         return var5 == null ? false : this.setPlayerStorageItemTypes(var5.key, var2, var3);
      }
   }

   public boolean setPlayerStorageName(String var1, String var2) {
      FactionBase var3 = this.getPlayerBase();
      if (var3 != null && var1 != null && !var1.trim().isEmpty()) {
         int var4 = this.findStorageAssignmentIndex(var3, var1.trim());
         if (var4 < 0) {
            return false;
         } else {
            FactionBase.StorageAssignment var5 = var3.storageAssignments.get(var4);
            if (var5 == null) {
               return false;
            } else {
               String var6 = var2 == null ? "" : var2.trim();
               if (var6.length() > 48) {
                  var6 = var6.substring(0, 48);
               }

               if (var6.equals(var5.name != null ? var5.name : "")) {
                  return true;
               } else {
                  var5.name = var6.isEmpty() ? null : var6;
                  this.save();
                  DebugLog.log("[NPCFW] Renamed safehouse storage " + var1 + " => " + (var6.isEmpty() ? "<role label>" : var6));
                  return true;
               }
            }
         }
      } else {
         return false;
      }
   }

   private static String normalizeItemTypes(String var0) {
      if (var0 == null) {
         return "";
      } else {
         LinkedHashSet var1 = new LinkedHashSet();

         for (String var5 : var0.split("[;,]")) {
            if (var5 != null) {
               String var6 = var5.trim();
               if (!var6.isEmpty()) {
                  var1.add(var6);
               }
            }
         }

         return String.join(";", var1);
      }
   }

   public boolean setPlayerStorageTakingAllowed(String var1, boolean var2) {
      FactionBase var3 = this.getPlayerBase();
      if (var3 != null && var1 != null && !var1.trim().isEmpty()) {
         int var4 = this.findStorageAssignmentIndex(var3, var1.trim());
         if (var4 < 0) {
            return false;
         } else {
            FactionBase.StorageAssignment var5 = var3.storageAssignments.get(var4);
            if (var5 == null) {
               return false;
            } else if (var5.allowTakingItems == var2) {
               return true;
            } else {
               var5.allowTakingItems = var2;
               this.save();
               SafehouseLeisureIndex.invalidate();
               SafehouseFoodSystem.notifyMealAvailabilityChanged();
               DebugLog.log("[NPCFW] Updated safehouse storage taking permission " + var5.key + " => " + var2);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public boolean removePlayerStorage(String var1) {
      FactionBase var2 = this.getPlayerBase();
      if (var2 != null && var1 != null && !var1.trim().isEmpty()) {
         int var3 = this.findStorageAssignmentIndex(var2, var1.trim());
         if (var3 < 0) {
            return false;
         } else {
            var2.storageAssignments.remove(var3);
            this.recalculateDerivedFields(var2);
            this.save();
            SafehouseLeisureIndex.invalidate();
            SafehouseFoodSystem.notifyMealAvailabilityChanged();
            DebugLog.log("[NPCFW] Removed safehouse storage " + var1);
            return true;
         }
      } else {
         return false;
      }
   }

   public boolean assignPlayerWaterSource(IsoObject var1) {
      FactionBase var2 = this.getPlayerBase();
      if (var2 != null && var1 != null) {
         SafehouseManager.WaterSourceRef var3 = this.waterSourceRefFor(var1);
         if (var3 == null || !this.isClaimedTile(var2, var3.x, var3.y)) {
            DebugLog.log("[NPCFW] Rejected safehouse water source assignment outside claimed safehouse.");
            return false;
         } else if (!this.isWaterSource(var1)) {
            DebugLog.log("[NPCFW] Rejected safehouse water source assignment for non-water object.");
            return false;
         } else {
            FactionBase.WaterSourceAssignment var4 = new FactionBase.WaterSourceAssignment();
            var4.key = var3.key;
            var4.label = var3.label;
            var4.objectName = var3.objectName;
            var4.spriteName = var3.spriteName;
            var4.x = var3.x;
            var4.y = var3.y;
            var4.z = var3.z;
            var4.objectIndex = var3.objectIndex;
            int var5 = this.findWaterSourceAssignmentIndex(var2, var3.key);
            if (var5 >= 0) {
               FactionBase.WaterSourceAssignment var6 = var2.waterSources.get(var5);
               if (var6 != null) {
                  var4.allowCooking = var6.allowCooking;
                  var4.allowDrinking = var6.allowDrinking;
                  var4.allowBathing = var6.allowBathing;
               }

               var2.waterSources.set(var5, var4);
            } else {
               var2.waterSources.add(var4);
            }

            this.recalculateDerivedFields(var2);
            this.save();
            SafehouseFoodSystem.notifyMealAvailabilityChanged();
            DebugLog.log("[NPCFW] Assigned safehouse water source " + var4.key);
            return true;
         }
      } else {
         return false;
      }
   }

   public boolean setPlayerWaterSourcePermissions(String var1, boolean var2, boolean var3, boolean var4) {
      FactionBase var5 = this.getPlayerBase();
      if (var5 != null && var1 != null && !var1.trim().isEmpty()) {
         int var6 = this.findWaterSourceAssignmentIndex(var5, var1.trim());
         if (var6 < 0) {
            return false;
         } else {
            FactionBase.WaterSourceAssignment var7 = var5.waterSources.get(var6);
            if (var7 == null) {
               return false;
            } else if (var7.allowCooking == var2 && var7.allowDrinking == var3 && var7.allowBathing == var4) {
               return true;
            } else {
               var7.allowCooking = var2;
               var7.allowDrinking = var3;
               var7.allowBathing = var4;
               this.save();
               SafehouseFoodSystem.notifyMealAvailabilityChanged();
               DebugLog.log("[NPCFW] Updated safehouse water permissions " + var7.key + " cooking=" + var2 + " drinking=" + var3 + " bathing=" + var4);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public boolean removePlayerWaterSource(String var1) {
      FactionBase var2 = this.getPlayerBase();
      if (var2 != null && var1 != null && !var1.trim().isEmpty()) {
         int var3 = this.findWaterSourceAssignmentIndex(var2, var1.trim());
         if (var3 < 0) {
            return false;
         } else {
            var2.waterSources.remove(var3);
            this.recalculateDerivedFields(var2);
            this.save();
            SafehouseFoodSystem.notifyMealAvailabilityChanged();
            DebugLog.log("[NPCFW] Removed safehouse water source " + var1);
            return true;
         }
      } else {
         return false;
      }
   }

   public SafehouseManager.BedInfo inspectPlayerBed(IsoObject var1) {
      SafehouseManager.BedRef var2 = this.bedRefFor(var1);
      if (var2 == null) {
         return SafehouseManager.BedInfo.invalid();
      } else {
         FactionBase var3 = this.getPlayerBase();
         if (this.pruneMissingBedOwners(var3)) {
            this.save();
         }

         return new SafehouseManager.BedInfo(true, var3 != null && this.bedInsideClaim(var3, var2), var2.key, var2.capacity, var2.x, var2.y, var2.z);
      }
   }

   public SafehouseManager.BedInfo inspectCreatorBed(IsoObject var1) {
      SafehouseManager.BedRef var2 = this.bedRefFor(var1);
      return var2 == null ? SafehouseManager.BedInfo.invalid() : new SafehouseManager.BedInfo(true, false, var2.key, var2.capacity, var2.x, var2.y, var2.z);
   }

   public boolean assignPlayerBed(IsoObject var1, String var2) {
      FactionBase var3 = this.getPlayerBase();
      SafehouseManager.BedRef var4 = this.bedRefFor(var1);
      if (var3 != null && var4 != null && this.bedInsideClaim(var3, var4)) {
         String var5 = var2 != null ? var2.trim() : "";
         NPCData var6 = this.member(var5);
         if (!var5.isEmpty() && var6 != null) {
            this.normalizeBedAssignments(var3);
            int var7 = this.findBedAssignmentForNpc(var3, var5);
            if (var7 >= 0) {
               FactionBase.BedAssignment var8 = var3.bedAssignments.get(var7);
               if (var4.key.equals(var8.bedKey) && var8.slot >= 0 && var8.slot < var4.capacity) {
                  return true;
               }
            }

            boolean[] var11 = new boolean[var4.capacity];

            for (FactionBase.BedAssignment var10 : var3.bedAssignments) {
               if (var10 != null && !var5.equals(var10.npcId) && var4.key.equals(var10.bedKey) && var10.slot >= 0 && var10.slot < var11.length) {
                  var11[var10.slot] = true;
               }
            }

            int var12 = firstFreeBedSlot(var11);
            if (var12 < 0) {
               return false;
            } else {
               FactionBase.BedAssignment var13 = new FactionBase.BedAssignment();
               var13.bedKey = var4.key;
               var13.npcId = var5;
               var13.slot = var12;
               var13.x = var4.x;
               var13.y = var4.y;
               var13.z = var4.z;
               var13.objectIndex = var4.objectIndex;
               var13.spriteName = var4.spriteName;
               if (var7 >= 0) {
                  var3.bedAssignments.set(var7, var13);
               } else {
                  var3.bedAssignments.add(var13);
               }

               if (this.editorMembers == null) {
                  SafehouseSleepSystem.releaseByNpcId(var5);
               }

               this.save();
               DebugLog.log("[NPCFW] Assigned bed " + var4.key + " slot " + (var12 + 1) + " to " + var5);
               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public boolean removePlayerBedAssignment(String var1) {
      FactionBase var2 = this.getPlayerBase();
      String var3 = var1 != null ? var1.trim() : "";
      if (var2 != null && !var3.isEmpty()) {
         int var4 = this.findBedAssignmentForNpc(var2, var3);
         if (var4 < 0) {
            return false;
         } else {
            FactionBase.BedAssignment var5 = var2.bedAssignments.remove(var4);
            if (this.editorMembers == null) {
               SafehouseSleepSystem.releaseByNpcId(var3);
            }

            this.save();
            DebugLog.log("[NPCFW] Removed bed assignment " + (var5 != null ? var5.bedKey : "") + " from " + var3);
            return true;
         }
      } else {
         return false;
      }
   }

   FactionBase.BedAssignment playerBedAssignmentFor(String var1) {
      FactionBase var2 = this.getPlayerBase();
      String var3 = var1 != null ? var1.trim() : "";
      int var4 = this.findBedAssignmentForNpc(var2, var3);
      return var4 >= 0 ? var2.bedAssignments.get(var4) : null;
   }

   IsoObject resolvePlayerBedAssignment(FactionBase.BedAssignment var1) {
      if (var1 != null && var1.bedKey != null && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         FactionBase var2 = this.getPlayerBase();
         IsoGridSquare var3 = IsoWorld.instance.currentCell.getGridSquare(var1.x, var1.y, var1.z);
         if (var2 != null && var3 != null && var3.getObjects() != null) {
            ArrayList<IsoObject> var4 = new ArrayList();
            if (var1.objectIndex >= 0 && var1.objectIndex < var3.getObjects().size()) {
               var4.add(var3.getObjects().get(var1.objectIndex));
            }

            for (int var5 = 0; var5 < var3.getObjects().size(); var5++) {
               IsoObject var6 = var3.getObjects().get(var5);
               if (!var4.contains(var6)) {
                  var4.add(var6);
               }
            }

            for (IsoObject var9 : var4) {
               SafehouseManager.BedRef var7 = this.bedRefFor(var9);
               if (var7 != null && var1.bedKey.equals(var7.key) && var1.slot >= 0 && var1.slot < var7.capacity && this.bedInsideClaim(var2, var7)) {
                  return var9;
               }
            }

            return null;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static Path savePath() {
      return ZomboidFileSystem.instance.getFileInCurrentSave(SAVE_FILE).toPath();
   }

   private static FactionBase readBase(Path path) throws IOException {
      try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
         if (in.readInt() != SAVE_MAGIC) throw new IOException("Invalid safehouse header");
         int version = in.readInt();
         if (version < 1 || version > SAVE_VERSION) throw new IOException("Unsupported safehouse version " + version);
         int present = in.readUnsignedByte();
         if (present > 1) throw new IOException("Invalid safehouse flag");
         FactionBase base = present == 1 ? FactionBase.load(in, version) : null;
         if (in.read() != -1) throw new IOException("Trailing safehouse data");
         return base;
      }
   }

   public void save() {
      if (editorMembers != null) {
         editorDirty = true;
         return;
      }
      if (saveBlocked || OmniRuntime.saveIfActive()) return;
      try {
         Path file = savePath();
         Path staged = Files.createTempFile(file.getParent(), SAVE_FILE, ".tmp");
         try {
            try (FileOutputStream stream = new FileOutputStream(staged.toFile());
                 DataOutputStream out = new DataOutputStream(new BufferedOutputStream(stream))) {
               out.writeInt(SAVE_MAGIC);
               out.writeInt(SAVE_VERSION);
               out.writeBoolean(playerBase != null);
               if (playerBase != null) playerBase.save(out);
               out.flush();
               stream.getFD().sync();
            }
            readBase(staged);
            if (!Files.notExists(file)) {
               Path copy = Files.createTempFile(file.getParent(), SAVE_FILE, ".tmp");
               try {
                  Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
                  readBase(copy);
                  Files.move(copy, file.resolveSibling(SAVE_FILE + ".bak"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
               } finally {
                  Files.deleteIfExists(copy);
               }
            }
            Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } finally {
            Files.deleteIfExists(staged);
         }
      } catch (Exception failure) {
         DebugLog.log("[NPCFW] Safehouse save error: " + failure);
      }
   }

   public void load() {
      saveBlocked = true;
      try {
         Path file = savePath();
         FactionBase decoded = Files.notExists(file) ? null : readBase(file);
         boolean normalized = normalizeBaseAreas(decoded);
         reset();
         playerBase = decoded;
         saveBlocked = false;
         if (normalized) save();
         if (playerBase != null) DebugLog.log("[NPCFW] Loaded player safehouse: " + summaryLine(playerBase));
      } catch (Exception failure) {
         saveBlocked = true;
         DebugLog.log("[NPCFW] Safehouse writes blocked until clean reload: " + failure);
      }
   }

   public static String summaryLine(FactionBase var0) {
      if (var0 == null) {
         return NPCTranslation.text("IGUI_NPCFW_SafehouseSummary_None", "No safehouse set.");
      } else {
         String var1 = var0.lumberArea == null
            ? NPCTranslation.text("IGUI_NPCFW_Common_None", "none")
            : (
               var0.lumberArea.enabled
                  ? NPCTranslation.text("IGUI_NPCFW_Common_Enabled", "enabled")
                  : NPCTranslation.text("IGUI_NPCFW_Common_Disabled", "disabled")
            );
         String var2 = var0.corpseZone != null ? NPCTranslation.text("IGUI_NPCFW_Common_Set", "set") : NPCTranslation.text("IGUI_NPCFW_Common_None", "none");
         return NPCTranslation.text(
            "IGUI_NPCFW_SafehouseSummary_Line",
            "%1 owner=%2 tiles=%3 areas=%4 lumberArea=%5 farmingAreas=%6 corpseZone=%7 storages=%8 waterSources=%9 assignedBeds=%10 bounds=(%11,%12,%13)-(%14,%15,%16)",
            var0.name != null ? var0.name : NPCTranslation.text("IGUI_NPCFW_Common_Safehouse", "Safehouse"),
            var0.ownerFactionId,
            var0.squareCount,
            var0.areas.size(),
            var1,
            var0.farmingAreas.size(),
            var2,
            var0.storageAssignments.size(),
            var0.waterSources.size(),
            var0.bedAssignments.size(),
            var0.minX,
            var0.minY,
            var0.minZ,
            var0.maxX,
            var0.maxY,
            var0.maxZ
         );
      }
   }

   private FactionBase claimTileSelection(IsoGridSquare var1, IsoGridSquare var2, String var3) {
      return this.claimBounds(var1.getX(), var1.getY(), var2.getX(), var2.getY(), var1.getZ(), var3);
   }

   private FactionBase claimBounds(int var1, int var2, int var3, int var4, int var5, String var6) {
      FactionBase var7 = new FactionBase();
      var7.baseId = "base-" + UUID.randomUUID();
      var7.ownerFactionId = NPCFactionRelations.normalizeFactionId(var6);
      var7.claimX = var1;
      var7.claimY = var2;
      var7.claimZ = this.clampSafehouseZ(var5);
      var7.name = "Safehouse " + var7.claimX + "," + var7.claimY + "," + var7.claimZ;
      var7.roomCount = 0;
      var7.containerCount = 0;
      var7.bedCount = 0;
      var7.doorCount = 0;
      var7.windowCount = 0;
      var7.buildingBacked = false;
      var7.areas.clear();
      var7.areas.add(new FactionBase.Area(var1, var2, var3, var4));
      this.recalculateDerivedFields(var7);
      return var7;
   }

   private boolean addArea(FactionBase var1, int var2, int var3, int var4, int var5) {
      if (var1 == null) {
         return false;
      } else {
         this.ensureAreaList(var1);
         FactionBase.Area var6 = new FactionBase.Area(var2, var3, var4, var5);
         if (!var1.areas.isEmpty() && !this.connectsToMainArea(var1, var6)) {
            return false;
         } else {
            var1.areas.add(var6);
            this.normalizeBaseAreas(var1);
            return true;
         }
      }
   }

   private void ensureAreaList(FactionBase var1) {
      if (var1 != null && var1.areas.isEmpty()) {
         if (var1.maxX >= var1.minX && var1.maxY >= var1.minY) {
            var1.areas.add(new FactionBase.Area(var1.minX, var1.minY, var1.maxX, var1.maxY));
         }
      }
   }

   private boolean normalizeBaseAreas(FactionBase var1) {
      if (var1 == null) {
         return false;
      } else {
         int var2 = var1.areas.size();
         int var3 = var1.storageAssignments.size();
         int var4 = var1.waterSources.size();
         int var5 = var1.bedAssignments.size();
         this.ensureAreaList(var1);
         boolean var6 = var1.areas.size() != var2;
         var6 |= this.pruneDisconnectedAreas(var1);
         var6 |= this.removeOverlappingAreaTiles(var1);
         var6 |= this.normalizeFarmingAreas(var1);
         var6 |= this.normalizeBedAssignments(var1);
         if (var1.corpseZone != null && this.isClaimedTile(var1, var1.corpseZone.x, var1.corpseZone.y)) {
            var1.corpseZone = null;
            var6 = true;
         }

         if (var1.lumberArea != null) {
            var6 |= var1.lumberArea.ensureDropSiteBounds();
         }

         if (var6) {
            this.pruneDisconnectedAreas(var1);
         }

         this.recalculateDerivedFields(var1);
         var6 |= var3 != var1.storageAssignments.size();
         var6 |= var4 != var1.waterSources.size();
         return var6 | var5 != var1.bedAssignments.size();
      }
   }

   private boolean normalizeFarmingAreas(FactionBase var1) {
      if (var1 == null) {
         return false;
      } else {
         boolean var2 = false;
         if (var1.farmingAreas.isEmpty() && var1.farmingArea != null) {
            var1.farmingAreas.add(var1.farmingArea);
            var2 = true;
         }

         HashSet var3 = new HashSet();

         for (int var4 = var1.farmingAreas.size() - 1; var4 >= 0; var4--) {
            FactionBase.FarmingArea var5 = var1.farmingAreas.get(var4);
            if (var5 == null) {
               var1.farmingAreas.remove(var4);
               var2 = true;
            } else {
               String var6 = var5.areaId != null ? var5.areaId.trim() : "";
               if (var6.isEmpty() || var3.contains(var6)) {
                  var5.areaId = this.nextFarmingAreaId(var1, var3);
                  var2 = true;
               }

               var3.add(var5.areaId);
               if (var5.cropPolicy == null || var5.cropPolicy.trim().isEmpty()) {
                  var5.cropPolicy = "AUTO";
                  var2 = true;
               }

               String var7 = FarmingPlotLayout.normalizeMode(var5.layoutMode);
               if (!var7.equals(var5.layoutMode)) {
                  var5.layoutMode = var7;
                  var2 = true;
               }
            }
         }

         FactionBase.FarmingArea var8 = var1.farmingArea;
         var1.synchronizeLegacyFarmingArea();
         return var2 || var8 != var1.farmingArea;
      }
   }

   private FactionBase.FarmingArea findFarmingArea(FactionBase var1, String var2) {
      if (var1 != null && var2 != null) {
         for (FactionBase.FarmingArea var4 : var1.farmingAreas) {
            if (var4 != null && var2.equals(var4.areaId)) {
               return var4;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private String nextFarmingAreaId(FactionBase var1) {
      HashSet var2 = new HashSet();
      if (var1 != null) {
         for (FactionBase.FarmingArea var4 : var1.farmingAreas) {
            if (var4 != null && var4.areaId != null) {
               var2.add(var4.areaId);
            }
         }
      }

      return this.nextFarmingAreaId(var1, var2);
   }

   private String nextFarmingAreaId(FactionBase var1, HashSet<String> var2) {
      String var3;
      do {
         var3 = "farm-" + UUID.randomUUID();
      } while (var2 != null && var2.contains(var3));

      return var3;
   }

   private boolean overlapsAnotherFarmingArea(FactionBase var1, FactionBase.FarmingArea var2, String var3) {
      if (var1 != null && var2 != null) {
         for (FactionBase.FarmingArea var5 : var1.farmingAreas) {
            if (var5 != null
               && (var3 == null || !var3.equals(var5.areaId))
               && var5.z == var2.z
               && var2.minX <= var5.maxX
               && var5.minX <= var2.maxX
               && var2.minY <= var5.maxY
               && var5.minY <= var2.maxY) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private String normalizeFarmingCropPolicy(String var1) {
      String var2 = var1 != null ? var1.trim() : "";
      if (!var2.isEmpty() && !"AUTO".equalsIgnoreCase(var2)) {
         FarmingCatalog.Snapshot var3 = FarmingCatalog.getInstance().snapshot();
         FarmingCatalog.CropDefinition var4 = var3.byId(var2);
         return var4 != null ? var4.id : null;
      } else {
         return "AUTO";
      }
   }

   private boolean pruneDisconnectedAreas(FactionBase var1) {
      if (var1 != null && var1.areas.size() > 1) {
         boolean[] var2 = this.mainComponentMask(var1);
         boolean var3 = false;

         for (int var4 = var1.areas.size() - 1; var4 >= 1; var4--) {
            if (!var2[var4]) {
               var1.areas.remove(var4);
               var3 = true;
            }
         }

         if (var3) {
            DebugLog.log("[NPCFW] Pruned disconnected safehouse area chunk(s).");
         }

         return var3;
      } else {
         return false;
      }
   }

   private boolean removeOverlappingAreaTiles(FactionBase var1) {
      if (var1 != null && var1.areas.size() > 1) {
         if (!this.hasOverlappingAreas(var1.areas)) {
            return false;
         } else {
            HashSet var2 = new HashSet();
            ArrayList var3 = new ArrayList();

            for (FactionBase.Area var5 : var1.areas) {
               HashSet var6 = this.collectUnoccupiedTiles(var5, var2);
               if (!var6.isEmpty()) {
                  var3.addAll(this.buildAreasFromTiles(var6));
                  var2.addAll(var6);
               }
            }

            if (this.sameAreas(var1.areas, var3)) {
               return false;
            } else {
               var1.areas.clear();
               var1.areas.addAll(var3);
               DebugLog.log("[NPCFW] Normalized overlapping safehouse area chunk(s).");
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private boolean hasOverlappingAreas(ArrayList<FactionBase.Area> var1) {
      for (int var2 = 0; var2 < var1.size(); var2++) {
         FactionBase.Area var3 = (FactionBase.Area)var1.get(var2);
         if (var3 != null) {
            for (int var4 = var2 + 1; var4 < var1.size(); var4++) {
               FactionBase.Area var5 = (FactionBase.Area)var1.get(var4);
               if (var5 != null
                  && this.rangesOverlap(var3.minX, var3.maxX, var5.minX, var5.maxX)
                  && this.rangesOverlap(var3.minY, var3.maxY, var5.minY, var5.maxY)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   private HashSet<Long> collectUnoccupiedTiles(FactionBase.Area var1, HashSet<Long> var2) {
      HashSet var3 = new HashSet();
      if (var1 == null) {
         return var3;
      } else {
         for (int var4 = var1.minY; var4 <= var1.maxY; var4++) {
            for (int var5 = var1.minX; var5 <= var1.maxX; var5++) {
               long var6 = this.cellKey(var5, var4);
               if (!var2.contains(var6)) {
                  var3.add(var6);
               }
            }
         }

         return var3;
      }
   }

   private ArrayList<FactionBase.Area> buildAreasFromTiles(HashSet<Long> var1) {
      ArrayList var2 = new ArrayList();
      if (var1 != null && !var1.isEmpty()) {
         int var3 = Integer.MAX_VALUE;
         int var4 = Integer.MAX_VALUE;
         int var5 = Integer.MIN_VALUE;
         int var6 = Integer.MIN_VALUE;

         for (long var8 : var1) {
            int var10 = this.cellX(var8);
            int var11 = this.cellY(var8);
            var3 = Math.min(var3, var10);
            var4 = Math.min(var4, var11);
            var5 = Math.max(var5, var10);
            var6 = Math.max(var6, var11);
         }

         HashSet var20 = new HashSet();

         for (int var21 = var4; var21 <= var6; var21++) {
            int var9 = var3;

            while (var9 <= var5) {
               long var22 = this.cellKey(var9, var21);
               if (var1.contains(var22) && !var20.contains(var22)) {
                  int var12;
                  for (var12 = var9; var9 <= var5; var9++) {
                     long var13 = this.cellKey(var9, var21);
                     if (!var1.contains(var13) || var20.contains(var13)) {
                        break;
                     }
                  }

                  int var23 = var9 - 1;
                  int var14 = var21;
                  boolean var15 = true;

                  while (var15 && var14 + 1 <= var6) {
                     int var16 = var14 + 1;

                     for (int var17 = var12; var17 <= var23; var17++) {
                        long var18 = this.cellKey(var17, var16);
                        if (!var1.contains(var18) || var20.contains(var18)) {
                           var15 = false;
                           break;
                        }
                     }

                     if (var15) {
                        var14 = var16;
                     }
                  }

                  for (int var24 = var21; var24 <= var14; var24++) {
                     for (int var25 = var12; var25 <= var23; var25++) {
                        var20.add(this.cellKey(var25, var24));
                     }
                  }

                  var2.add(new FactionBase.Area(var12, var21, var23, var14));
               } else {
                  var9++;
               }
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   private boolean sameAreas(ArrayList<FactionBase.Area> var1, ArrayList<FactionBase.Area> var2) {
      if (var1 != null && var2 != null) {
         if (var1.size() != var2.size()) {
            return false;
         } else {
            for (int var3 = 0; var3 < var1.size(); var3++) {
               FactionBase.Area var4 = (FactionBase.Area)var1.get(var3);
               FactionBase.Area var5 = (FactionBase.Area)var2.get(var3);
               if (var4.minX != var5.minX || var4.minY != var5.minY || var4.maxX != var5.maxX || var4.maxY != var5.maxY) {
                  return false;
               }
            }

            return true;
         }
      } else {
         return var1 == var2;
      }
   }

   private boolean connectsToMainArea(FactionBase var1, FactionBase.Area var2) {
      if (var1 != null && var2 != null) {
         boolean[] var3 = this.mainComponentMask(var1);

         for (int var4 = 0; var4 < var1.areas.size(); var4++) {
            if (var3[var4] && this.areasOverlapOrShareEdge(var1.areas.get(var4), var2)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private boolean[] mainComponentMask(FactionBase var1) {
      int var2 = var1 != null ? var1.areas.size() : 0;
      boolean[] var3 = new boolean[var2];
      if (var2 == 0) {
         return var3;
      } else {
         var3[0] = true;

         boolean var4;
         do {
            var4 = false;

            for (int var5 = 1; var5 < var2; var5++) {
               if (!var3[var5]) {
                  FactionBase.Area var6 = var1.areas.get(var5);

                  for (int var7 = 0; var7 < var2; var7++) {
                     if (var3[var7] && this.areasOverlapOrShareEdge(var1.areas.get(var7), var6)) {
                        var3[var5] = true;
                        var4 = true;
                        break;
                     }
                  }
               }
            }
         } while (var4);

         return var3;
      }
   }

   private boolean areasOverlapOrShareEdge(FactionBase.Area var1, FactionBase.Area var2) {
      if (var1 != null && var2 != null) {
         boolean var3 = this.rangesOverlap(var1.minX, var1.maxX, var2.minX, var2.maxX);
         boolean var4 = this.rangesOverlap(var1.minY, var1.maxY, var2.minY, var2.maxY);
         if (var3 && var4) {
            return true;
         } else {
            boolean var5 = var3 && (var1.maxY + 1 == var2.minY || var2.maxY + 1 == var1.minY);
            boolean var6 = var4 && (var1.maxX + 1 == var2.minX || var2.maxX + 1 == var1.minX);
            return var5 || var6;
         }
      } else {
         return false;
      }
   }

   private boolean rangesOverlap(int var1, int var2, int var3, int var4) {
      return var1 <= var4 && var3 <= var2;
   }

   private long cellKey(int var1, int var2) {
      return (long)var1 << 32 ^ var2 & 4294967295L;
   }

   private int cellX(long var1) {
      return (int)(var1 >> 32);
   }

   private int cellY(long var1) {
      return (int)var1;
   }

   private void recalculateDerivedFields(FactionBase var1) {
      if (var1 != null) {
         if (var1.areas.isEmpty()) {
            var1.minX = var1.claimX;
            var1.minY = var1.claimY;
            var1.maxX = var1.claimX;
            var1.maxY = var1.claimY;
         } else {
            FactionBase.Area var2 = var1.areas.get(0);
            var1.minX = var2.minX;
            var1.minY = var2.minY;
            var1.maxX = var2.maxX;
            var1.maxY = var2.maxY;

            for (FactionBase.Area var4 : var1.areas) {
               var1.minX = Math.min(var1.minX, var4.minX);
               var1.minY = Math.min(var1.minY, var4.minY);
               var1.maxX = Math.max(var1.maxX, var4.maxX);
               var1.maxY = Math.max(var1.maxY, var4.maxY);
            }
         }

         this.refreshExistingFloorStats(var1);
         var1.buildingBacked = false;
         this.pruneStorageOutsideArea(var1);
         this.pruneWaterSourcesOutsideArea(var1);
         this.pruneBedAssignmentsOutsideArea(var1);
         var1.containerCount = var1.storageAssignments.size();
      }
   }

   private void refreshExistingFloorStats(FactionBase var1) {
      if (var1 != null && !var1.areas.isEmpty()) {
         String var2 = this.floorStatsAreaSignature(var1);
         long var3 = System.currentTimeMillis();
         boolean var5 = !var2.equals(this.floorStatsAreaSignature);
         if (var5 || var3 >= this.nextFloorStatsRefreshMs) {
            this.floorStatsAreaSignature = var2;
            this.nextFloorStatsRefreshMs = var3 + 2000L;
            SafehouseManager.FloorStats var6 = this.scanExistingFloors(var1);
            if (var6 != null) {
               var1.squareCount = var6.tileCount;
               var1.floorLevelCount = var6.levelCount;
               var1.minZ = var6.levelCount > 0 ? var6.minZ : var1.claimZ;
               var1.maxZ = var6.levelCount > 0 ? var6.maxZ : var1.claimZ;
            }
         }
      }
   }

   private SafehouseManager.FloorStats scanExistingFloors(FactionBase var1) {
      IsoCell var2 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      if (var2 == null) {
         return null;
      } else if (var1.areas.isEmpty()) {
         return new SafehouseManager.FloorStats(0, 0, var1.claimZ, var1.claimZ);
      } else {
         int var3 = Integer.MAX_VALUE;
         int var4 = Integer.MIN_VALUE;
         HashSet var5 = new HashSet();

         for (FactionBase.Area var7 : var1.areas) {
            for (int var8 = var7.minX; var8 <= var7.maxX; var8++) {
               for (int var9 = var7.minY; var9 <= var7.maxY; var9++) {
                  long var10 = this.cellKey(Math.floorDiv(var8, 8), Math.floorDiv(var9, 8));
                  if (var5.add(var10)) {
                     IsoChunk var12 = var2.getChunkForGridSquare(var8, var9, var1.claimZ);
                     if (var12 == null) {
                        return null;
                     }

                     var3 = Math.min(var3, var12.getMinLevel());
                     var4 = Math.max(var4, var12.getMaxLevel());
                  }
               }
            }
         }

         var3 = Math.max(-32, var3);
         var4 = Math.min(this.maxSafehouseZ(), var4);
         int var23 = 0;
         int var24 = Integer.MAX_VALUE;
         int var25 = Integer.MIN_VALUE;
         HashSet var26 = new HashSet();

         for (FactionBase.Area var11 : var1.areas) {
            for (int var28 = var11.minX; var28 <= var11.maxX; var28++) {
               for (int var13 = var11.minY; var13 <= var11.maxY; var13++) {
                  for (int var14 = var3; var14 <= var4; var14++) {
                     IsoGridSquare var15 = var2.getGridSquare(var28, var13, var14);
                     boolean var16 = false;

                     try {
                        var16 = var15 != null && var15.hasFloor();
                     } catch (Throwable var20) {
                        try {
                           var16 = var15 != null && var15.getFloor() != null;
                        } catch (Throwable var19) {
                        }
                     }

                     if (var16) {
                        var23++;
                        var26.add(var14);
                        var24 = Math.min(var24, var14);
                        var25 = Math.max(var25, var14);
                     }
                  }
               }
            }
         }

         if (var26.isEmpty()) {
            var24 = var1.claimZ;
            var25 = var1.claimZ;
         }

         return new SafehouseManager.FloorStats(var23, var26.size(), var24, var25);
      }
   }

   private String floorStatsAreaSignature(FactionBase var1) {
      StringBuilder var2 = new StringBuilder().append(var1.baseId != null ? var1.baseId : "").append('@').append(var1.claimZ).append('|');

      for (FactionBase.Area var4 : var1.areas) {
         var2.append(var4.minX).append(':').append(var4.minY).append(':').append(var4.maxX).append(':').append(var4.maxY).append('|');
      }

      return var2.toString();
   }

   private int clampSafehouseZ(int var1) {
      return Math.max(-32, Math.min(this.maxSafehouseZ(), var1));
   }

   private static int clampStockTarget(int var0) {
      return Math.max(0, Math.min(10000, var0));
   }

   private static int clampFarmingPlotTarget(int var0, FactionBase.FarmingArea var1) {
      if (var0 > 0 && var1 != null) {
         int var2 = (int)Math.min(10000L, Math.max(0L, var1.tileCount()));
         return Math.min(var0, var2);
      } else {
         return 0;
      }
   }

   private int maxSafehouseZ() {
      return Math.max(0, Math.min(31, IsoCell.getMaxHeight() - 1));
   }

   private SafehouseManager.BedRef bedRefFor(IsoObject var1) {
      try {
         if (this.isAssignableBedObject(var1) && var1.getSquare() != null) {
            ArrayList<IsoObject> var2 = new ArrayList();
            if (var1.hasSpriteGrid()) {
               var1.getSpriteGridObjectsIncludingSelf(var2);
            }

            if (var2.isEmpty()) {
               var2.add(var1);
            }

            ArrayList<IsoObject> var3 = new ArrayList();

            for (IsoObject var5 : var2) {
               if (this.isAssignableBedObject(var5) && var5.getSquare() != null) {
                  var3.add(var5);
               }
            }

            if (var3.isEmpty()) {
               return null;
            } else {
               IsoObject var10 = (IsoObject)var3.get(0);

               for (IsoObject var6 : var3) {
                  IsoGridSquare var7 = var6.getSquare();
                  IsoGridSquare var8 = var10.getSquare();
                  if (var7.getZ() < var8.getZ()
                     || var7.getZ() == var8.getZ() && var7.getX() < var8.getX()
                     || var7.getZ() == var8.getZ() && var7.getX() == var8.getX() && var7.getY() < var8.getY()) {
                     var10 = var6;
                  }
               }

               IsoGridSquare var12 = var10.getSquare();
               IsoSpriteGrid var13 = var1.getSpriteGrid();
               SafehouseManager.BedRef var14 = new SafehouseManager.BedRef();
               var14.x = var12.getX();
               var14.y = var12.getY();
               var14.z = var12.getZ();
               var14.objectIndex = this.objectIndexOf(var10);
               var14.spriteName = this.safeString(var10.getSpriteName());
               var14.key = "bed:" + var14.x + ":" + var14.y + ":" + var14.z;
               var14.capacity = var13 != null ? bedCapacityForGrid(var13.getWidth(), var13.getHeight()) : 1;
               var14.parts.addAll(var3);
               return var14;
            }
         } else {
            return null;
         }
      } catch (Throwable var9) {
         DebugLog.log("[NPCFW] Safehouse bed ref error: " + var9.getMessage());
         return null;
      }
   }

   public boolean isAssignableBedObject(IsoObject var1) {
      try {
         if (var1 != null && var1.hasProperty(IsoFlagType.bed) && var1.getProperties() != null) {
            String var2 = this.safeLower(var1.getProperties().get("CustomName")).trim();
            if (var2.contains("mattress")) {
               return true;
            } else {
               String var3 = " " + var2 + " ";
               return var3.contains(" bed ") || var3.contains(" beds ");
            }
         } else {
            return false;
         }
      } catch (Throwable var4) {
         return false;
      }
   }

   private boolean bedInsideClaim(FactionBase var1, SafehouseManager.BedRef var2) {
      if (var1 != null && var2 != null && !var2.parts.isEmpty()) {
         for (IsoObject var4 : var2.parts) {
            IsoGridSquare var5 = var4 != null ? var4.getSquare() : null;
            if (var5 == null || !this.isClaimedTile(var1, var5.getX(), var5.getY())) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   static int bedCapacityForGrid(int var0, int var1) {
      return var0 > 1 && var1 > 1 ? 2 : 1;
   }

   private static int firstFreeBedSlot(boolean[] var0) {
      if (var0 == null) {
         return -1;
      } else {
         for (int var1 = 0; var1 < var0.length; var1++) {
            if (!var0[var1]) {
               return var1;
            }
         }

         return -1;
      }
   }

   private int objectIndexOf(IsoObject var1) {
      if (var1 != null && var1.getSquare() != null) {
         int var2 = var1.getObjectIndex();
         if (var2 >= 0) {
            return var2;
         } else {
            for (int var3 = 0; var3 < var1.getSquare().getObjects().size(); var3++) {
               if (var1.getSquare().getObjects().get(var3) == var1) {
                  return var3;
               }
            }

            return -1;
         }
      } else {
         return -1;
      }
   }

   private SafehouseManager.StorageRef storageRefFor(ItemContainer var1) {
      try {
         if (var1.getContainingItem() != null) {
            return null;
         } else {
            String var2 = var1.getType();
            if (!"floor".equals(var2) && !"inventorymale".equals(var2) && !"inventoryfemale".equals(var2)) {
               IsoObject var3 = var1.getParent();
               if (var3 != null && !(var3 instanceof BaseVehicle)) {
                  IsoGridSquare var4 = var3.getSquare();
                  if (var4 == null) {
                     var4 = var1.getSourceGrid();
                  }

                  if (var4 == null) {
                     return null;
                  } else {
                     int var5 = var3.getObjectIndex();
                     if (var5 < 0) {
                        return null;
                     } else {
                        int var6 = var3.getContainerIndex(var1);
                        if (var6 < 0) {
                           for (int var7 = 0; var7 < var3.getContainerCount(); var7++) {
                              if (var3.getContainerByIndex(var7) == var1) {
                                 var6 = var7;
                                 break;
                              }
                           }
                        }

                        if (var6 < 0) {
                           return null;
                        } else {
                           SafehouseManager.StorageRef var9 = new SafehouseManager.StorageRef();
                           var9.x = var4.getX();
                           var9.y = var4.getY();
                           var9.z = var4.getZ();
                           var9.objectIndex = var5;
                           var9.containerIndex = var6;
                           var9.key = var9.x + ":" + var9.y + ":" + var9.z + ":" + var9.objectIndex + ":" + var9.containerIndex;
                           var9.containerType = var2;
                           var9.spriteName = this.safeString(var3.getSpriteName());
                           var9.label = this.safeContainerLabel(var1, var3, var2);
                           return var9;
                        }
                     }
                  }
               } else {
                  return null;
               }
            } else {
               return null;
            }
         }
      } catch (Throwable var8) {
         DebugLog.log("[NPCFW] Safehouse storage ref error: " + var8.getMessage());
         return null;
      }
   }

   private String safeContainerLabel(ItemContainer var1, IsoObject var2, String var3) {
      try {
         String var4 = var1.getCustomName();
         if (var4 != null && !var4.trim().isEmpty()) {
            return var4;
         }
      } catch (Throwable var6) {
      }

      try {
         String var7 = var2.getName();
         if (var7 != null && !var7.trim().isEmpty()) {
            return var7;
         }
      } catch (Throwable var5) {
      }

      return var3 != null && !var3.trim().isEmpty() ? var3 : "Container";
   }

   private SafehouseManager.WaterSourceRef waterSourceRefFor(IsoObject var1) {
      try {
         if (var1 == null) {
            return null;
         } else {
            IsoGridSquare var2 = var1.getSquare();
            if (var2 == null) {
               return null;
            } else {
               int var3 = var1.getObjectIndex();
               if (var3 < 0 && var2.getObjects() != null) {
                  for (int var4 = 0; var4 < var2.getObjects().size(); var4++) {
                     if (var2.getObjects().get(var4) == var1) {
                        var3 = var4;
                        break;
                     }
                  }
               }

               if (var3 < 0) {
                  return null;
               } else {
                  SafehouseManager.WaterSourceRef var6 = new SafehouseManager.WaterSourceRef();
                  var6.x = var2.getX();
                  var6.y = var2.getY();
                  var6.z = var2.getZ();
                  var6.objectIndex = var3;
                  var6.key = var6.x + ":" + var6.y + ":" + var6.z + ":" + var6.objectIndex;
                  var6.objectName = this.safeString(var1.getObjectName());
                  var6.spriteName = this.safeString(var1.getSpriteName());
                  var6.label = this.safeWaterSourceLabel(var1, var6.objectName, var6.spriteName);
                  return var6;
               }
            }
         }
      } catch (Throwable var5) {
         DebugLog.log("[NPCFW] Safehouse water source ref error: " + var5.getMessage());
         return null;
      }
   }

   private String safeWaterSourceLabel(IsoObject var1, String var2, String var3) {
      try {
         String var4 = var1.getName();
         if (var4 != null && !var4.trim().isEmpty()) {
            return var4.trim();
         }
      } catch (Throwable var5) {
      }

      if (var2 != null && !var2.trim().isEmpty()) {
         return var2.trim();
      } else {
         return var3 != null && !var3.trim().isEmpty() ? var3.trim() : NPCTranslation.text("IGUI_NPCFW_Cooking_WaterSource", "Water Source");
      }
   }

   public boolean isSafehouseWaterSourceCandidate(IsoObject var1) {
      return this.isWaterSource(var1);
   }

   private boolean isWaterSource(IsoObject var1) {
      if (var1 == null) {
         return false;
      } else {
         String var2 = this.waterSourceIdentityText(var1);
         if (this.isRejectedWaterSourceObject(var1, var2)) {
            return false;
         } else {
            try {
               if (var1.hasWater()) {
                  return true;
               }
            } catch (Throwable var7) {
            }

            try {
               if (!var1.hasFluid()) {
                  return false;
               }
            } catch (Throwable var6) {
            }

            try {
               Fluid var3 = var1.getPrimaryFluid();
               if (this.isWaterFluid(var3)) {
                  return true;
               }
            } catch (Throwable var5) {
            }

            try {
               FluidContainer var8 = var1.getFluidContainer();
               if (var8 != null && var8.isWaterSource()) {
                  return true;
               }
            } catch (Throwable var4) {
            }

            return false;
         }
      }
   }

   private String waterSourceIdentityText(IsoObject var1) {
      return var1 == null
         ? ""
         : this.safeLower(var1.getObjectName())
            + " "
            + this.safeLower(var1.getName())
            + " "
            + this.safeLower(var1.getSpriteName())
            + " "
            + this.safeLower(var1.getTileName());
   }

   private boolean isWaterFluid(Fluid var1) {
      return var1 == null ? false : var1 == Fluid.Water || var1 == Fluid.TaintedWater || var1 == Fluid.CarbonatedWater || var1.isCategory(FluidCategory.Water);
   }

   private boolean isRejectedWaterSourceObject(IsoObject var1, String var2) {
      if (var1 instanceof IsoWorldInventoryObject) {
         return true;
      } else {
         return !(var1 instanceof IsoStove) && !(var1 instanceof IsoBarbecue) && !(var1 instanceof IsoFireplace)
            ? this.containsAny(
               var2, "oven", "stove", "microwave", "barbecue", "bbq", "grill", "fireplace", "campfire", "fridge", "freezer", "refrigerator", "washer", "dryer"
            )
            : true;
      }
   }

   public static String normalizeStorageRole(String var0) {
      if (var0 != null && !var0.trim().isEmpty()) {
         LinkedHashSet var1 = new LinkedHashSet();
         String[] var2 = var0.split("[,;|]");

         for (String var6 : var2) {
            String var7 = var6 != null ? var6.trim().toUpperCase(Locale.ROOT) : "";
            String var8;
            switch (var7) {
               case "FOOD":
               case "FOOD_GENERAL":
               case "FOOD_READY":
               case "FOOD_COOKED":
               case "FOOD_FRESH":
               case "FOOD_PANTRY":
               case "FOOD_DRINKS":
               case "FOOD_ALCOHOL":
               case "MEDICAL":
               case "WEAPONS":
               case "WEAPONS_MELEE":
               case "WEAPONS_FIREARMS":
               case "AMMO":
               case "AMMO_MAGAZINES":
               case "MATERIALS":
               case "MATERIALS_GENERAL":
               case "MATERIALS_WOOD":
               case "MATERIALS_FASTENERS":
               case "MATERIALS_METAL":
               case "MATERIALS_ELECTRICAL":
               case "MATERIALS_TEXTILE":
               case "MATERIALS_ADHESIVE":
               case "MATERIALS_MASONRY":
               case "MATERIALS_PAINT":
               case "MATERIALS_FUEL":
               case "TOOLS":
               case "TOOLS_GENERAL":
               case "TOOLS_BUILDING":
               case "TOOLS_MECHANICS":
               case "TOOLS_METALWORK":
               case "TOOLS_FARMING":
               case "TOOLS_COOKING":
               case "TOOLS_TAILORING":
               case "FARMING_SEEDS":
               case "FARMING_SUPPLIES":
               case "BOOKS":
               case "CLOTHING":
               case "CLOTHING_PROTECTIVE":
               case "GEAR_BAGS":
               case "COOKING":
               case "TRASH":
               case "VEHICLE_PARTS":
               case "HOUSEHOLD":
               case "ELECTRONICS_DEVICES":
               case "LIGHTING":
               case "SECURITY":
               case "LIQUIDS_UNSAFE":
               case "CONTAINERS_EMPTY":
               case "GEAR_CONTAINERS":
               case "FURNITURE":
               case "OUTDOORS_FISHING":
               case "OUTDOORS_TRAPPING":
               case "OUTDOORS_CAMPING":
               case "FARMING_FEED":
               case "FARMING_COMPOST":
               case "BOOKS_TRAINING":
               case "BOOKS_RECIPES":
               case "DOCUMENTS":
               case "RECREATION":
               case "KEEPSAKES":
               case "TOBACCO":
               case "WEAPONS_PARTS":
                  var8 = var7;
                  break;
               case "READY_FOOD":
               case "READY_TO_EAT":
                  var8 = "FOOD_READY";
                  break;
               case "COOKED_FOOD":
               case "MEALS":
                  var8 = "FOOD_COOKED";
                  break;
               case "FRESH_FOOD":
               case "INGREDIENTS":
               case "FRESH_INGREDIENTS":
                  var8 = "FOOD_FRESH";
                  break;
               case "PANTRY":
               case "PANTRY_INGREDIENTS":
                  var8 = "FOOD_PANTRY";
                  break;
               case "DRINK":
               case "DRINKS":
               case "BEVERAGES":
                  var8 = "FOOD_DRINKS";
                  break;
               case "ALCOHOL":
               case "ALCOHOLIC":
                  var8 = "FOOD_ALCOHOL";
                  break;
               case "GENERAL_MATERIALS":
                  var8 = "MATERIALS_GENERAL";
                  break;
               case "WOOD":
               case "WOOD_MATERIALS":
               case "LUMBER":
                  var8 = "MATERIALS_WOOD";
                  break;
               case "FASTENERS":
               case "HARDWARE":
                  var8 = "MATERIALS_FASTENERS";
                  break;
               case "METAL":
               case "METAL_MATERIALS":
                  var8 = "MATERIALS_METAL";
                  break;
               case "ELECTRICAL":
               case "ELECTRONICS":
                  var8 = "MATERIALS_ELECTRICAL";
                  break;
               case "TEXTILE":
               case "TEXTILES":
               case "FABRIC":
                  var8 = "MATERIALS_TEXTILE";
                  break;
               case "ADHESIVE":
               case "ADHESIVES":
               case "GLUE":
               case "TAPE":
                  var8 = "MATERIALS_ADHESIVE";
                  break;
               case "MASONRY":
               case "STONE":
               case "GLASS":
               case "CLAY":
                  var8 = "MATERIALS_MASONRY";
                  break;
               case "PAINT":
                  var8 = "MATERIALS_PAINT";
                  break;
               case "FUEL":
                  var8 = "MATERIALS_FUEL";
                  break;
               case "GENERAL_TOOLS":
                  var8 = "TOOLS_GENERAL";
                  break;
               case "BUILDING":
               case "BUILDING_TOOLS":
               case "CONSTRUCTION":
               case "CONSTRUCTION_TOOLS":
               case "CARPENTRY":
               case "CARPENTRY_TOOLS":
                  var8 = "TOOLS_BUILDING";
                  break;
               case "MECHANICS":
               case "MECHANIC":
               case "MECHANIC_TOOLS":
               case "MECHANICS_TOOLS":
               case "VEHICLE_TOOLS":
                  var8 = "TOOLS_MECHANICS";
                  break;
               case "METALWORK":
               case "METALWORKING":
               case "METALWORK_TOOLS":
               case "METALWORKING_TOOLS":
               case "SMITHING":
               case "SMITHING_TOOLS":
                  var8 = "TOOLS_METALWORK";
                  break;
               case "FARMING":
               case "FARMING_TOOLS":
               case "WOODCUTTING":
               case "WOODCUTTING_TOOLS":
               case "FORESTRY":
               case "FORESTRY_TOOLS":
                  var8 = "TOOLS_FARMING";
                  break;
               case "SEEDS":
               case "SEED_STORAGE":
               case "FARMING_SEED":
               case "FARMING_SEED_STORAGE":
                  var8 = "FARMING_SEEDS";
                  break;
               case "FARM_SUPPLIES":
               case "FARMING_CARE":
               case "FARMING_TREATMENTS":
               case "FARMING_SUPPLY_STORAGE":
                  var8 = "FARMING_SUPPLIES";
                  break;
               case "COOKING_TOOLS":
               case "COOKWARE":
               case "KITCHEN_TOOLS":
                  var8 = "TOOLS_COOKING";
                  break;
               case "TAILORING":
               case "TAILORING_TOOLS":
               case "SEWING":
               case "SEWING_TOOLS":
                  var8 = "TOOLS_TAILORING";
                  break;
               default:
                  var8 = "GENERAL";
            }

            var1.add(var8);
         }

         if (var1.isEmpty()) {
            var1.add("GENERAL");
         }

         return String.join(",", var1);
      } else {
         return "GENERAL";
      }
   }

   private boolean isCookingStation(ItemContainer var1) {
      if (var1 == null) {
         return false;
      } else {
         try {
            String var2 = var1.getType();
            IsoObject var3 = var1.getParent();
            return !(var3 instanceof IsoBarbecue) && !(var3 instanceof IsoFireplace) ? var3 instanceof IsoStove && "stove".equalsIgnoreCase(var2) : true;
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   private int findStorageAssignmentIndex(FactionBase var1, String var2) {
      if (var1 != null && var2 != null) {
         for (int var3 = 0; var3 < var1.storageAssignments.size(); var3++) {
            FactionBase.StorageAssignment var4 = var1.storageAssignments.get(var3);
            if (var4 != null && var2.equals(var4.key)) {
               return var3;
            }
         }

         return -1;
      } else {
         return -1;
      }
   }

   private int findWaterSourceAssignmentIndex(FactionBase var1, String var2) {
      if (var1 != null && var2 != null) {
         for (int var3 = 0; var3 < var1.waterSources.size(); var3++) {
            FactionBase.WaterSourceAssignment var4 = var1.waterSources.get(var3);
            if (var4 != null && var2.equals(var4.key)) {
               return var3;
            }
         }

         return -1;
      } else {
         return -1;
      }
   }

   private int findBedAssignmentForNpc(FactionBase var1, String var2) {
      if (var1 != null && var2 != null) {
         for (int var3 = 0; var3 < var1.bedAssignments.size(); var3++) {
            FactionBase.BedAssignment var4 = var1.bedAssignments.get(var3);
            if (var4 != null && var2.equals(var4.npcId)) {
               return var3;
            }
         }

         return -1;
      } else {
         return -1;
      }
   }

   private boolean normalizeBedAssignments(FactionBase var1) {
      if (var1 != null && !var1.bedAssignments.isEmpty()) {
         HashSet var2 = new HashSet();
         HashSet var3 = new HashSet();
         boolean var4 = false;
         int var5 = 0;

         while (var5 < var1.bedAssignments.size()) {
            FactionBase.BedAssignment var6 = var1.bedAssignments.get(var5);
            String var7 = var6 != null && var6.bedKey != null ? var6.bedKey.trim() : "";
            String var8 = var6 != null && var6.npcId != null ? var6.npcId.trim() : "";
            String var9 = var7 + "#" + (var6 != null ? var6.slot : -1);
            if (var6 != null && !var7.isEmpty() && !var8.isEmpty() && var6.slot >= 0 && var6.slot <= 1 && var2.add(var8) && var3.add(var9)) {
               if (!var7.equals(var6.bedKey) || !var8.equals(var6.npcId)) {
                  var6.bedKey = var7;
                  var6.npcId = var8;
                  var4 = true;
               }

               var5++;
            } else {
               var1.bedAssignments.remove(var5);
               var4 = true;
            }
         }

         return var4;
      } else {
         return false;
      }
   }

   private boolean pruneMissingBedOwners(FactionBase var1) {
      if (var1 != null && !var1.bedAssignments.isEmpty()) {
         boolean var2 = false;

         for (int var3 = var1.bedAssignments.size() - 1; var3 >= 0; var3--) {
            FactionBase.BedAssignment var4 = var1.bedAssignments.get(var3);
            NPCData var5 = var4 != null ? this.member(var4.npcId) : null;
            if (var5 == null) {
               var1.bedAssignments.remove(var3);
               var2 = true;
            }
         }

         return var2;
      } else {
         return false;
      }
   }

   private void pruneStorageOutsideArea(FactionBase var1) {
      if (var1 != null && !var1.storageAssignments.isEmpty()) {
         for (int var2 = var1.storageAssignments.size() - 1; var2 >= 0; var2--) {
            FactionBase.StorageAssignment var3 = var1.storageAssignments.get(var2);
            if (var3 == null || !this.isClaimedTile(var1, var3.x, var3.y)) {
               var1.storageAssignments.remove(var2);
            }
         }
      }
   }

   private void pruneWaterSourcesOutsideArea(FactionBase var1) {
      if (var1 != null && !var1.waterSources.isEmpty()) {
         for (int var2 = var1.waterSources.size() - 1; var2 >= 0; var2--) {
            FactionBase.WaterSourceAssignment var3 = var1.waterSources.get(var2);
            if (var3 == null || !this.isClaimedTile(var1, var3.x, var3.y)) {
               var1.waterSources.remove(var2);
            }
         }
      }
   }

   private void pruneBedAssignmentsOutsideArea(FactionBase var1) {
      if (var1 != null && !var1.bedAssignments.isEmpty()) {
         for (int var2 = var1.bedAssignments.size() - 1; var2 >= 0; var2--) {
            FactionBase.BedAssignment var3 = var1.bedAssignments.get(var2);
            if (var3 == null || !this.isClaimedTile(var1, var3.x, var3.y)) {
               var1.bedAssignments.remove(var2);
            }
         }
      }
   }

   boolean isClaimedTile(FactionBase var1, int var2, int var3) {
      if (var1 == null) {
         return false;
      } else {
         this.ensureAreaList(var1);

         for (FactionBase.Area var5 : var1.areas) {
            if (var5 != null && var2 >= var5.minX && var2 <= var5.maxX && var3 >= var5.minY && var3 <= var5.maxY) {
               return true;
            }
         }

         return false;
      }
   }

   private String safeString(String var1) {
      return var1 != null ? var1 : "";
   }

   private String safeLower(String var1) {
      return var1 != null ? var1.toLowerCase(Locale.ROOT) : "";
   }

   private boolean containsAny(String var1, String... var2) {
      if (var1 != null && !var1.isEmpty()) {
         for (String var6 : var2) {
            if (var6 != null && !var6.isEmpty() && var1.contains(var6)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static final class BedInfo {
      public final boolean validBed;
      public final boolean insideSafehouse;
      public final String key;
      public final int capacity;
      public final int x;
      public final int y;
      public final int z;

      private BedInfo(boolean var1, boolean var2, String var3, int var4, int var5, int var6, int var7) {
         this.validBed = var1;
         this.insideSafehouse = var2;
         this.key = var3 != null ? var3 : "";
         this.capacity = Math.max(0, var4);
         this.x = var5;
         this.y = var6;
         this.z = var7;
      }

      private static SafehouseManager.BedInfo invalid() {
         return new SafehouseManager.BedInfo(false, false, "", 0, 0, 0, 0);
      }
   }

   private static final class BedRef {
      String key;
      String spriteName;
      int capacity;
      int x;
      int y;
      int z;
      int objectIndex;
      final ArrayList<IsoObject> parts = new ArrayList<>();
   }

   private static final class FloorStats {
      final int tileCount;
      final int levelCount;
      final int minZ;
      final int maxZ;

      FloorStats(int var1, int var2, int var3, int var4) {
         this.tileCount = Math.max(0, var1);
         this.levelCount = Math.max(0, var2);
         this.minZ = var3;
         this.maxZ = var4;
      }
   }

   private static final class StorageRef {
      String key;
      String label;
      String containerType;
      String spriteName;
      int x;
      int y;
      int z;
      int objectIndex;
      int containerIndex;
   }

   private static final class WaterSourceRef {
      String key;
      String label;
      String objectName;
      String spriteName;
      int x;
      int y;
      int z;
      int objectIndex;
   }
}
