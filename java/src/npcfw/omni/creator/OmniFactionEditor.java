package npcfw.omni.creator;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import npcfw.core.NPCBootstrap;
import npcfw.core.NPCManager;
import npcfw.data.NPCData;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseJob;
import npcfw.safehouse.SafehouseManager;
import npcfw.safehouse.guard.GuardArmoryScanner;
import npcfw.safehouse.guard.GuardJobConfig;
import org.json.JSONArray;
import org.json.JSONObject;
import se.krka.kahlua.vm.KahluaTable;

public final class OmniFactionEditor {
   private static final ThreadLocal<OmniFactionEditor> CURRENT = new ThreadLocal<>();
   private static final Set<String> OPERATIONS = new HashSet<>(
      Arrays.asList(
         "npcfwGetPartySafehouseSummary",
         "npcfwSetPartySafehouseName",
         "npcfwSetPartySafehouseBounds",
         "npcfwExpandPartySafehouseBounds",
         "npcfwClearPartySafehouse",
         "npcfwRemoveLastPartySafehouseArea",
         "npcfwSetPartyLumberAreaBounds",
         "npcfwSetPartyLumberAreaEnabled",
         "npcfwSetPartyLumberSawLogs",
         "npcfwSetPartyLumberSettings",
         "npcfwSetPartyLumberDropSite",
         "npcfwSetPartyLumberDropSiteBounds",
         "npcfwSetPartyLumberStockTargets",
         "npcfwClearPartyLumberArea",
         "npcfwClearPartyLumberDropSite",
         "npcfwSetPartyCorpseZone",
         "npcfwClearPartyCorpseZone",
         "npcfwSetPartyFarmingAreaBounds",
         "npcfwAddPartyFarmingAreaBounds",
         "npcfwAddPartyFarmingAreaBoundsWithLayout",
         "npcfwClearPartyFarmingArea",
         "npcfwRemovePartyFarmingArea",
         "npcfwSetPartyFarmingAreaEnabledById",
         "npcfwSetPartyFarmingCropPolicyById",
         "npcfwSetPartyFarmingWaitUntilSeedBearingById",
         "npcfwAssignPartySafehouseStorage",
         "npcfwSetPartySafehouseStorageRoles",
         "npcfwSetPartySafehouseStorageItems",
         "npcfwSetPartySafehouseStorageName",
         "npcfwSetPartySafehouseStorageTakingAllowed",
         "npcfwRemovePartySafehouseStorage",
         "npcfwGetSafehouseStorageItemCatalog",
         "npcfwGetPartySafehouseStorageContents",
         "npcfwAssignPartySafehouseWaterSource",
         "npcfwRemovePartySafehouseWaterSource",
         "npcfwSetPartySafehouseWaterPermissions",
         "npcfwGetPartySafehouseBedInfo",
         "npcfwAssignPartySafehouseBed",
         "npcfwUnassignPartySafehouseBed",
         "npcfwGetPlayerFactionRoster",
         "npcfwGetSafehouseJob",
         "npcfwSetSafehouseJob",
         "npcfwGetHaulerLootGround",
         "npcfwSetHaulerLootGround",
         "npcfwGetNPC",
         "npcfwGetGuardJobConfig",
         "npcfwGetGuardArmoryOptions",
         "npcfwSetGuardFirearmSelection",
         "npcfwSetGuardFocus",
         "npcfwSetGuardPostBounds",
         "npcfwClearGuardPost",
         "npcfwSetGuardPatrolRoute",
         "npcfwClearGuardPatrolRoute"
      )
   );
   private final OmniProject project;
   private final JSONObject faction;
   private final Map<String, NPCData> members = new LinkedHashMap<>();
   private final Set<String> changedMembers = new HashSet<>();
   public final SafehouseManager safehouses;

   OmniFactionEditor(OmniProject var1, String var2) throws IOException {
      this.project = var1;
      this.faction = var1.find("factions", var2);
      FactionBase var3 = this.faction.getJSONArray("claims").isEmpty() ? null : OmniCreator.makeBase(this.faction, "OMNI_CREATOR/" + var2, "");
      this.safehouses = SafehouseManager.forEditor(var3, this::member);
   }

   public static OmniFactionEditor current() {
      return CURRENT.get();
   }

   public NPCData member(String var1) {
      if (var1 == null || var1.isEmpty()) {
         return null;
      } else if (this.members.containsKey(var1)) {
         return this.members.get(var1);
      } else {
         JSONObject var2;
         try {
            var2 = this.project.find("npcs", var1);
         } catch (IllegalArgumentException var6) {
            return null;
         }

         if (!this.faction.getString("id").equals(var2.optString("faction"))) {
            return null;
         } else {
            try {
               NPCData var3 = OmniCreator.decodeNpc(var2.getString("data"));
               var3.npcId = var1;
               var3.displayName = var2.getString("name");
               var3.safehouseJob = var2.optString("job", "NONE");
               var3.factionId = "OMNI_" + this.faction.getString("id").toUpperCase(Locale.ROOT);
               var3.assignment = "WORLD";
               JSONArray var4 = var2.optJSONArray("position");
               if (var4 != null) {
                  var3.setPosition(var4.getFloat(0), var4.getFloat(1), var4.getFloat(2));
               }

               OmniCreator.applyGuardAssignments(this.faction, var1, var3);
               this.members.put(var1, var3);
               return var3;
            } catch (IOException var5) {
               throw new IllegalArgumentException("INVALID_NPC_DATA: " + var1, var5);
            }
         }
      }
   }

   public KahluaTable roster() {
      JSONArray var1 = new JSONArray();

      for (Object var3 : this.project.root.getJSONArray("npcs")) {
         JSONObject var4 = (JSONObject)var3;
         if (this.faction.getString("id").equals(var4.optString("faction"))) {
            NPCData var5 = this.member(var4.getString("id"));
            if (var5 != null && !var5.isDead) {
               var1.put(
                  new JSONObject()
                     .put("npcId", var5.npcId)
                     .put("displayName", var5.displayName)
                     .put("assignment", "BASE_RESIDENT")
                     .put("classification", "INDEPENDENT")
                     .put("factionId", var5.factionId)
                     .put("isPartyMember", false)
                     .put("isBaseResident", true)
                     .put("isLive", NPCManager.getInstance().getNPC("OMNI_CREATOR/" + var5.npcId) != null)
                     .put("deployed", var4.optBoolean("deployed"))
                     .put("safehouseJob", var5.safehouseJob)
                     .put("safehouseJobLabel", SafehouseJob.labelFor(var5.safehouseJob))
                     .put("safehouseJobEnabled", var5.safehouseJobEnabled)
                     .put("haulerLootGround", var5.haulerLootGround)
                     .put("currentSafehouseTask", "IDLE")
                     .put("posX", var5.posX)
                     .put("posY", var5.posY)
                     .put("posZ", var5.posZ)
               );
            }
         }
      }

      return (KahluaTable)OmniCreator.lua(var1);
   }

   public GuardArmoryScanner.ScanResult armory(String var1) {
      NPCData var2 = this.member(var1);
      return GuardArmoryScanner.scan(this.safehouses.getPlayerBase(), var2 == null ? null : var2.getGuardJobConfig(), "OMNI_CREATOR/" + var1);
   }

   Object invoke(NPCBootstrap var1, String var2, KahluaTable var3) throws Exception {
      if (OPERATIONS.contains(var2) && CURRENT.get() == null) {
         Method var4 = null;

         for (Method var8 : NPCBootstrap.class.getMethods()) {
            if (var8.getName().equals(var2)) {
               var4 = var8;
               break;
            }
         }

         if (var4 == null) {
            throw new IllegalArgumentException("MISSING_FACTION_OPERATION");
         } else {
            Object[] var12 = new Object[var4.getParameterCount()];

            for (int var13 = 0; var13 < var12.length; var13++) {
               var12[var13] = var3.rawget(var13 + 1);
            }

            CURRENT.set(this);

            String var18;
            try {
               if (var2.equals("npcfwGetNPC")) {
                  return this.member((String)var12[0]) == null ? null : NPCManager.getInstance().getNPC("OMNI_CREATOR/" + var12[0]);
               }

               if (!var2.equals("npcfwGetSafehouseJob")) {
                  if (!var2.equals("npcfwSetSafehouseJob")
                     && !var2.equals("npcfwSetHaulerLootGround")
                     && !var2.startsWith("npcfwSetGuard")
                     && !var2.startsWith("npcfwClearGuard")) {
                     return var4.invoke(var1, var12);
                  }

                  return this.editMember(var2, var12);
               }

               NPCData var14 = this.member((String)var12[0]);
               var18 = var14 == null ? "NONE" : var14.safehouseJob;
            } finally {
               CURRENT.remove();
            }

            return var18;
         }
      } else {
         throw new IllegalArgumentException("INVALID_FACTION_OPERATION");
      }
   }

   private boolean editMember(String var1, Object[] var2) {
      String var3 = (String)var2[0];
      NPCData var4 = this.member(var3);
      if (var4 != null && !var4.isDead) {
         GuardJobConfig var5 = var4.getGuardJobConfig();
         switch (var1) {
            case "npcfwSetSafehouseJob":
               var4.safehouseJob = SafehouseJob.valueOf((String)var2[1]).name();
               var4.safehouseJobEnabled = true;
               break;
            case "npcfwSetHaulerLootGround":
               var4.haulerLootGround = Boolean.TRUE.equals(var2[1]);
               break;
            case "npcfwSetGuardFocus":
               var5.setFocus(GuardJobConfig.Focus.fromString((String)var2[1]));
               break;
            case "npcfwSetGuardPostBounds":
               var5.setGuardPost(integer(var2[1]), integer(var2[2]), integer(var2[3]), integer(var2[4]), integer(var2[5]));
               break;
            case "npcfwClearGuardPost":
               var5.clearGuardPost();
               break;
            case "npcfwSetGuardPatrolRoute":
               KahluaTable var12 = (KahluaTable)var2[1];
               if (var12.len() > 4096) {
                  return false;
               }

               ArrayList var9 = new ArrayList();

               for (int var10 = 1; var10 <= var12.len(); var10++) {
                  KahluaTable var11 = (KahluaTable)var12.rawget(var10);
                  var9.add(new GuardJobConfig.RouteTile(integer(var11.rawget("x")), integer(var11.rawget("y")), integer(var11.rawget("z"))));
               }

               var5.setPatrolRoute(var9);
               break;
            case "npcfwClearGuardPatrolRoute":
               var5.clearPatrolRoute();
               break;
            case "npcfwSetGuardFirearmSelection":
               GuardArmoryScanner.ScanResult var8 = this.armory(var3);
               if (!var8.isValid() || var8.find((String)var2[1]) == null) {
                  return false;
               }

               var5.setSelectedFirearmType((String)var2[1]);
               var5.setRequestedMagazineCount(integer(var2[2]));
               var5.clearIssuedFirearm();
               break;
            default:
               return false;
         }

         this.changedMembers.add(var3);
         return true;
      } else {
         return false;
      }
   }

   private static int integer(Object var0) {
      double var1 = ((Number)var0).doubleValue();
      if (Double.isFinite(var1) && var1 == Math.rint(var1) && !(Math.abs(var1) > 1000000.0)) {
         return (int)var1;
      } else {
         throw new IllegalArgumentException("INVALID_COORDINATE");
      }
   }

   boolean changed() {
      return this.safehouses.isEditorDirty() || !this.changedMembers.isEmpty();
   }

   void updateDeployed() {
      for (String var2 : this.changedMembers) {
         NPCData var3 = NPCManager.getInstance().getNPCData("OMNI_CREATOR/" + var2);
         if (var3 != null) {
            NPCData var4 = this.member(var2);
            var3.safehouseJob = var4.safehouseJob;
            var3.safehouseJobEnabled = var4.safehouseJobEnabled;
            var3.haulerLootGround = var4.haulerLootGround;
            var3.guardJobConfig = var4.guardJobConfig;
         }
      }
   }

   boolean save(String var1) throws IOException {
      if (!this.safehouses.isEditorDirty() && this.changedMembers.isEmpty()) {
         return false;
      } else {
         FactionBase var2 = this.safehouses.getPlayerBase();
         JSONArray var3 = new JSONArray();

         for (Object var5 : this.faction.getJSONArray("assignments")) {
            JSONObject var6 = (JSONObject)var5;
            String var7 = var6.getString("kind");
            if ((var7.equals("GUARD") || var7.equals("ROUTE")) && !this.changedMembers.contains(var6.optString("npc")) || var7.equals("KITCHEN")) {
               var3.put(var6);
            }
         }

         if (var2 == null) {
            this.faction.put("claims", new JSONArray());
            this.faction.remove("baseData");
            var3 = new JSONArray();
         } else {
            var2.baseId = "OMNI_CREATOR/" + this.faction.getString("id");
            var2.ownerFactionId = "OMNI_" + this.faction.getString("id").toUpperCase(Locale.ROOT);
            if (var1.equals("npcfwSetPartySafehouseName")) {
               this.faction.put("name", var2.name);
            }

            var2.name = this.faction.getString("name");
            JSONArray var16 = new JSONArray();

            for (FactionBase.Area var28 : var2.areas) {
               var16.put(bounds(var28.minX, var28.minY, var28.maxX, var28.maxY, var2.minZ, var2.maxZ));
            }

            this.faction.put("claims", var16);

            for (FactionBase.StorageAssignment var29 : var2.storageAssignments) {
               var3.put(
                  point("STORAGE", var29.key, var29.x, var29.y, var29.z)
                     .put("objectIndex", var29.objectIndex)
                     .put("containerIndex", var29.containerIndex)
                     .put("sprite", var29.spriteName)
                     .put("containerType", var29.containerType)
                     .put("role", var29.role)
                     .put("name", var29.name)
                     .put("allowTaking", var29.allowTakingItems)
                     .put("itemTypes", var29.itemTypes)
                     .put("filterMode", var29.filterMode)
               );
            }

            for (FactionBase.WaterSourceAssignment var30 : var2.waterSources) {
               var3.put(point("WATER", var30.key, var30.x, var30.y, var30.z).put("objectIndex", var30.objectIndex).put("sprite", var30.spriteName));
            }

            for (FactionBase.BedAssignment var31 : var2.bedAssignments) {
               var3.put(
                  point("BED", var31.bedKey + "/" + var31.slot, var31.x, var31.y, var31.z)
                     .put("objectIndex", var31.objectIndex)
                     .put("sprite", var31.spriteName)
                     .put("bedKey", var31.bedKey)
                     .put("npc", var31.npcId)
                     .put("slot", var31.slot)
               );
            }

            for (FactionBase.FarmingArea var32 : var2.farmingAreas) {
               var3.put(
                  point("FARM", var32.areaId, var32.minX, var32.minY, var32.z)
                     .put("bounds", bounds(var32.minX, var32.minY, var32.maxX, var32.maxY, var32.z, var32.z))
                     .put("crop", var32.cropPolicy)
               );
            }

            if (var2.lumberArea != null) {
               FactionBase.LumberArea var24 = var2.lumberArea;
               var3.put(
                  point("LUMBER", "lumber", var24.minX, var24.minY, var24.z)
                     .put("bounds", bounds(var24.minX, var24.minY, var24.maxX, var24.maxY, var24.z, var24.z))
               );
            }

            ByteArrayOutputStream var25 = new ByteArrayOutputStream();

            try (DataOutputStream var33 = new DataOutputStream(var25)) {
               this.safehouses.writeCheckpoint(var33);
            }

            this.faction.put("baseData", Base64.getEncoder().encodeToString(var25.toByteArray()));
         }

         for (String var26 : this.changedMembers) {
            NPCData var34 = this.member(var26);
            JSONObject var36 = this.project.find("npcs", var26);
            var36.put("data", OmniCreator.encodeNpc(var34)).put("job", var34.safehouseJob);
            GuardJobConfig var8 = var34.getGuardJobConfig();
            GuardJobConfig.GuardPost var9 = var8.getGuardPost();
            if (var9 != null) {
               var3.put(
                  point("GUARD", var26 + "/post", var9.getMinX(), var9.getMinY(), var9.getZ())
                     .put("npc", var26)
                     .put("bounds", bounds(var9.getMinX(), var9.getMinY(), var9.getMaxX(), var9.getMaxY(), var9.getZ(), var9.getZ()))
               );
            }

            List<GuardJobConfig.RouteTile> var10 = var8.getPatrolRoute();
            if (!var10.isEmpty()) {
               JSONArray var11 = new JSONArray();

               for (GuardJobConfig.RouteTile var13 : var10) {
                  var11.put(new JSONArray(new int[]{var13.getX(), var13.getY(), var13.getZ()}));
               }

               var3.put(
                  point(
                        "ROUTE",
                        var26 + "/route",
                        ((GuardJobConfig.RouteTile)var10.get(0)).getX(),
                        ((GuardJobConfig.RouteTile)var10.get(0)).getY(),
                        ((GuardJobConfig.RouteTile)var10.get(0)).getZ()
                     )
                     .put("npc", var26)
                     .put("route", var11)
               );
            }
         }

         this.faction.put("assignments", var3);

         for (Object var27 : var3) {
            JSONObject var35 = (JSONObject)var27;
            String var37 = var35.getString("kind");
            if (this.changedMembers.contains(var35.optString("npc"))
               || var37.equals("FARM") && var1.contains("FarmingAreaBounds")
               || var37.equals("LUMBER") && var1.equals("npcfwSetPartyLumberAreaBounds")) {
               this.requireInside(var35);
            }
         }

         this.faction.remove("dependencies");
         return true;
      }
   }

   private void requireInside(JSONObject var1) {
      JSONArray var2 = this.faction.getJSONArray("claims");
      JSONArray var3 = var1.getJSONArray("position");
      if (!OmniProject.contains(var2, var3.getInt(0), var3.getInt(1), var3.getInt(2))) {
         throw new IllegalArgumentException("WORK_AREA_OUTSIDE_CLAIM");
      } else {
         JSONArray var4 = var1.optJSONArray("bounds");
         if (var4 != null) {
            OmniProject.bounds(var4);
            if ((long)(var4.getInt(3) - var4.getInt(0) + 1) * (var4.getInt(4) - var4.getInt(1) + 1) > 1048576L) {
               throw new IllegalArgumentException("WORK_AREA_TOO_LARGE");
            }

            for (int var5 = var4.getInt(1); var5 <= var4.getInt(4); var5++) {
               for (int var6 = var4.getInt(0); var6 <= var4.getInt(3); var6++) {
                  if (!OmniProject.contains(var2, var6, var5, var4.getInt(2))) {
                     throw new IllegalArgumentException("WORK_AREA_OUTSIDE_CLAIM");
                  }
               }
            }
         }

         JSONArray var9 = var1.optJSONArray("route");
         if (var9 != null) {
            for (Object var7 : var9) {
               JSONArray var8 = (JSONArray)var7;
               if (!OmniProject.contains(var2, var8.getInt(0), var8.getInt(1), var8.getInt(2))) {
                  throw new IllegalArgumentException("WORK_AREA_OUTSIDE_CLAIM");
               }
            }
         }
      }
   }

   static FactionBase readBase(String var0) throws IOException {
      if (var0.length() > 16777216) {
         throw new IOException("BASE_DATA_TOO_LARGE");
      } else {
         SafehouseManager var1 = SafehouseManager.forEditor(null, var0x -> null);

         try (DataInputStream var2 = new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(var0)))) {
            var1.readCheckpoint(var2);
            if (var2.available() != 0) {
               throw new IOException("INVALID_BASE_DATA");
            }
         }

         return var1.getPlayerBase();
      }
   }

   private static JSONObject point(String var0, String var1, int var2, int var3, int var4) {
      return new JSONObject().put("kind", var0).put("id", var1).put("position", new JSONArray(new int[]{var2, var3, var4}));
   }

   private static JSONArray bounds(int var0, int var1, int var2, int var3, int var4, int var5) {
      JSONArray var6 = new JSONArray(new int[]{var0, var1, var4, var2, var3, var5});
      OmniProject.bounds(var6);
      return var6;
   }
}
